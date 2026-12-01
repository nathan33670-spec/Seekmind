plugins {
    alias(libs.plugins.seekmind.android.application)
    alias(libs.plugins.seekmind.android.compose)
    alias(libs.plugins.seekmind.hilt)
    alias(libs.plugins.seekmind.app.guards)
    alias(libs.plugins.kotlin.serialization)
}

// AdMob application id (docs/04-prerequis.md §3). Google's public sample id is used unless the
// `seekmind.admob.appId` property is provided; a `release` build of the ads variant refuses it (M11-05).
val admobAppId: String = providers.gradleProperty("seekmind.admob.appId")
    .getOrElse("ca-app-pub-3940256099942544~3347511713")

// Rewarded ad unit (docs/specs/monetisation.md §3.3): Google's public test unit unless the
// `seekmind.admob.rewardedUnitId` property is provided.
val admobRewardedUnitId: String = providers.gradleProperty("seekmind.admob.rewardedUnitId")
    .getOrElse("ca-app-pub-3940256099942544/5224354917")

// The privacy policy, opened from Settings → À propos (docs/04-prerequis.md §2.1): a build parameter, so that
// another site can replace GitHub Pages without touching the code.
val privacyPolicyUrl: String = providers.gradleProperty("seekmind.privacyPolicyUrl")
    .getOrElse("https://nathan33670-spec.github.io/Seekmind/confidentialite.html")

android {
    namespace = "fr.corsicajack.seekmind"

    defaultConfig {
        applicationId = "fr.corsicajack.seekmind"
        // Each bundle uploaded to Play needs a new version code: the bundle workflow passes its run number.
        versionCode = providers.gradleProperty("seekmind.versionCode").map(String::toInt).getOrElse(1)
        // The release workflow passes the version of its tag (v1.2.3 → 1.2.3).
        versionName = providers.gradleProperty("seekmind.versionName").getOrElse("0.1.0")
        buildConfigField("String", "PRIVACY_POLICY_URL", "\"$privacyPolicyUrl\"")
        // The end-to-end tests that replace a binding (@HiltAndroidTest) run apart, with the Hilt test
        // application (docs/06-qualite-tests-ci.md §4): -Pseekmind.hiltTests=true.
        if (providers.gradleProperty("seekmind.hiltTests").orNull == "true") {
            testInstrumentationRunner = "fr.corsicajack.seekmind.SeekMindHiltTestRunner"
        }
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    // Two variants of the same code (ADR-0009). Variant-specific code lives only in src/ads and src/offline.
    flavorDimensions += "network"
    productFlavors {
        create("ads") {
            dimension = "network"
            manifestPlaceholders["admobAppId"] = admobAppId
            buildConfigField("String", "ADMOB_REWARDED_UNIT_ID", "\"$admobRewardedUnitId\"")
        }
        create("offline") {
            dimension = "network"
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            ndk {
                abiFilters += "x86_64" // CI emulators
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
            ndk {
                abiFilters += "x86_64" // CI emulators: :macrobenchmark drives this minified build there
            }
        }
        // The baseline profile is generated on this build (ticket M10-04): `release` without R8, so that the
        // profile names the classes and methods as the sources do, and R8 rewrites them for each release.
        create("nonMinifiedBenchmark") {
            initWith(getByName("release"))
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
            ndk {
                abiFilters += "x86_64"
            }
        }
    }

    buildFeatures {
        buildConfig = true
    }

    androidResources {
        // Embedding models are memory-mapped from the APK: they must stay uncompressed.
        noCompress += "onnx"
    }
    // The licence test vectors (testdata/tokens), read by the instrumented test of LinkActivity (M8-05).
    sourceSets.getByName("androidTest").assets.directories += rootProject.file("testdata/tokens").path
    // The multilingual model, downloaded on demand from Google Play (docs/specs/embeddings.md §5.2).
    assetPacks += ":modelpack_multi"
}

// A release build of the ads variant never ships Google's test ad ids (ticket M11-05): the production ids are
// build properties, and a missing one falls back to a test id, which this check refuses. The development
// builds of the CI (`ci`, `bundle` for the internal track) state that test ids are fine with
// -Pseekmind.admob.allowTestIds=true; nothing else lifts the check.
val googleTestPublisher = "ca-app-pub-3940256099942544"
val allowTestAdIds = providers.gradleProperty("seekmind.admob.allowTestIds").orNull == "true"
val verifyAdMobIds = tasks.register("verifyAdsReleaseAdMobIds") {
    group = "verification"
    description = "Fails if the ads release build carries Google's test ad ids."
    val ids = mapOf("seekmind.admob.appId" to admobAppId, "seekmind.admob.rewardedUnitId" to admobRewardedUnitId)
    val allowed = allowTestAdIds
    val testPublisher = googleTestPublisher
    doLast {
        val test = ids.filterValues { it.startsWith(testPublisher) }.keys
        if (test.isNotEmpty() && !allowed) {
            throw GradleException(
                "The ads release build carries Google's test ad ids (${test.joinToString()}): pass the production " +
                    "ids, or -Pseekmind.admob.allowTestIds=true for a development build that is never published.",
            )
        }
    }
}
// On the tasks that produce something publishable only, the bundle and the APK: the manifest check
// (:app:verifyAdsReleaseManifest, AGENTS.md §4) still runs without the production ids.
tasks.matching { it.name in setOf("packageAdsReleaseBundle", "packageAdsRelease") }.configureEach {
    dependsOn(verifyAdMobIds)
}

// A release bundle never ships a missing or altered pack (ticket M4-06).
tasks.matching { it.name.matches(Regex("bundle.*Release|package.*ReleaseBundle")) }.configureEach {
    dependsOn(":modelpack_multi:verifyModel")
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:model"))
    implementation(project(":core:database"))
    implementation(project(":core:designsystem"))

    implementation(project(":engine:privacy"))
    implementation(project(":engine:capture"))
    implementation(project(":engine:ocr"))
    implementation(project(":engine:index"))
    implementation(project(":engine:embedding"))
    implementation(project(":engine:search"))
    implementation(project(":engine:source"))
    implementation(project(":engine:monetization"))
    "adsImplementation"(project(":engine:ads"))

    implementation(project(":feature:onboarding"))
    implementation(project(":feature:search"))
    implementation(project(":feature:journal"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:paywall"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.work.runtime)

    testImplementation(project(":core:testing"))
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(project(":core:testing"))
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.truth)
    androidTestImplementation(libs.kotlinx.coroutines.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4.accessibility)
}
