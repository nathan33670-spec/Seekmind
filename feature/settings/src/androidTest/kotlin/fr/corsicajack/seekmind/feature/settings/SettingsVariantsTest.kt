package fr.corsicajack.seekmind.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fr.corsicajack.seekmind.core.database.store.StorageStats
import fr.corsicajack.seekmind.core.model.AppFamily
import fr.corsicajack.seekmind.core.model.CaptureStatus
import fr.corsicajack.seekmind.core.model.Delivery
import fr.corsicajack.seekmind.core.model.Entitlement
import fr.corsicajack.seekmind.core.model.ModelSpec
import fr.corsicajack.seekmind.core.model.PackState
import fr.corsicajack.seekmind.engine.privacy.AppStatus
import fr.corsicajack.seekmind.engine.privacy.AppStatusReason
import fr.corsicajack.seekmind.engine.privacy.apps.SensitiveApps
import fr.corsicajack.seekmind.feature.settings.help.ServiceHelpScreen
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Every section of Settings, the list of applications and the troubleshooting page, in light and dark, at
 * 100 % and 200 % (ticket M6-08): the automatic accessibility checks pass, and every section can be reached.
 */
@RunWith(AndroidJUnit4::class)
class SettingsVariantsTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    private val titles = listOf(
        R.string.settings_memorisation_title,
        R.string.settings_apps_title,
        R.string.settings_data_title,
        R.string.settings_security_title,
        R.string.settings_languages_title,
        R.string.settings_history_title,
        R.string.settings_activation_title,
        R.string.settings_diagnostic_title,
        R.string.settings_about_title,
    )

    @Test
    fun everySection() = compose.inEveryVariant(check = {
        titles.forEach { title ->
            compose.onNode(hasText(context.getString(title)) and heading).performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithTag(WIPE_ROW_TAG).performScrollTo().assertIsDisplayed()
    }) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            MemorisationSettingsSection(
                state = MemorisationUiState(CaptureStatus.Active(null), consented = true),
                zone = ZoneId.of("UTC"),
                onPause = {},
                onResume = {},
                onActivate = {},
                onReadDisclosure = {},
                onWithdraw = {},
                onDismissWipeOffer = {},
                onWipe = {},
            )
            AppsSettingsSection(enabledFamilies = setOf(AppFamily.BROWSERS), onToggleFamily = {}, onOpenApps = {})
            DataSettingsSection(
                state = DataUiState(90, 500L * 1024 * 1024, StorageStats(12, 4_096, 0L), listOf(NOTES), null),
                zone = ZoneId.of("UTC"),
                onRetention = {},
                onBudget = {},
                onDeletePeriod = {},
                onDeleteApp = {},
                onMessageShown = {},
                onWipe = {},
            )
            SecuritySettingsSection(
                state = SecurityUiState(lockEnabled = true, graceMs = 5 * 60_000L, deviceSecure = true),
                onLockEnabledChange = {},
                onGraceChange = {},
            )
            LanguageSettingsSection(
                state = LanguageUiState(
                    rows = listOf(
                        LanguageRow(FR, PackState.Installed, true),
                        LanguageRow(MULTI, PackState.Downloading(0.4f), false),
                    ),
                    importsFiles = false,
                    pendingFragments = 120,
                    confirming = null,
                    error = null,
                ),
                onDownload = {},
                onConfirmDownload = {},
                onImport = { _, _ -> },
                onUse = {},
                onConfirmUse = {},
                onCancelUse = {},
                onRemove = {},
                onErrorShown = {},
            )
            HistorySettingsSection(state = HistoryUiState(enabled = true, cleared = false), onEnabledChange = {
            }, onClear = {})
            ActivationSettingsSection(
                state = ActivationUiState(Entitlement.Free(7), input = "", busy = false, message = null),
                onInputChange = {},
                onPaste = {},
                onActivate = {},
                onRemove = {},
                privacyOptionsRequired = true,
            )
            DiagnosticSettingsSection(
                state = DiagnosticUiState(
                    today = Counters.of(mapOf("capture_stored" to 12L, "capture_dropped_password_field" to 2L)),
                    lastWeek = Counters.of(mapOf("capture_stored" to 80L)),
                    pendingFragments = 3,
                ),
                onShare = {},
            )
            AboutSettingsSection(version = "0.1.0", onPrivacyPolicy = {}, licences = "")
        }
    }

    @Test
    fun theListOfApplications() = compose.inEveryVariant(check = {
        compose.onNodeWithTag(appSwitchTag(VAULT.packageName)).performScrollTo().assertIsDisplayed()
    }) {
        AppsListScreen(
            state = AppsUiState(
                enabledFamilies = AppFamily.entries.toSet(),
                apps = listOf(
                    AppRow(NOTES, AppStatus(AppStatusReason.FAMILY_ENABLED, AppFamily.OTHER, null)),
                    AppRow(BANK, AppStatus(AppStatusReason.SOFT_LIST, null, SensitiveApps.Level.SOFT)),
                    AppRow(VAULT, AppStatus(AppStatusReason.STRICT_LIST, null, SensitiveApps.Level.STRICT)),
                ),
                query = "",
                pendingInclude = null,
            ),
            onQueryChange = {},
            onSetRemembered = { _, _ -> },
            onConfirmInclude = {},
            onCancelInclude = {},
        )
    }

    @Test
    fun theTroubleshootingPage() = compose.inEveryVariant(check = {
        compose.onNode(hasText(context.getString(R.string.settings_help_other)) and heading)
            .performScrollTo()
            .assertIsDisplayed()
    }) {
        ServiceHelpScreen()
    }

    private companion object {
        val NOTES = InstalledApp("com.example.notes", "Notes")
        val BANK = InstalledApp("com.example.mybank", "Ma banque")
        val VAULT = InstalledApp("com.example.vault", "Coffre")
        val FR = ModelSpec("fr", 1, setOf("fr"), 37_000_000, Delivery.BUNDLED, null)
        val MULTI = ModelSpec("multi", 2, emptySet(), 118_000_000, Delivery.PACK, "modelpack_multi")
    }
}
