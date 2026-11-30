plugins {
    alias(libs.plugins.seekmind.android.test)
}

// Black-box tests of the minified build (ticket M10-04, docs/06-qualite-tests-ci.md §4.3): they drive the
// `benchmark` APK of :app (release, shrunk and renamed by R8, signed with the debug key) from their own
// process, with UI Automator, and share none of its classes.
android {
    targetProjectPath = ":app"
    defaultConfig {
        // CI emulators: the startup figures are indicative there, the test phone gives the reference ones.
        testInstrumentationRunnerArguments["androidx.benchmark.suppressErrors"] = "EMULATOR,LOW-BATTERY,UNLOCKED"
    }
    experimentalProperties["android.experimental.self-instrumenting"] = true

    flavorDimensions += "network"
    productFlavors {
        create("ads") { dimension = "network" }
        create("offline") { dimension = "network" }
    }

    buildTypes {
        create("benchmark") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
        // BaselineProfileGenerator runs on the build of :app with the same name: release without R8.
        create("nonMinifiedBenchmark") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }
}

// Only the `benchmark` builds of :app are tested here; its debug build has the instrumented suites.
androidComponents {
    beforeVariants { it.enable = it.buildType == "benchmark" || it.buildType == "nonMinifiedBenchmark" }
}

dependencies {
    implementation(libs.androidx.test.runner)
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.truth)
    // UI Automator asks for an older coroutines; the version of the rest of the project is used.
    implementation(libs.kotlinx.coroutines.core)
}
