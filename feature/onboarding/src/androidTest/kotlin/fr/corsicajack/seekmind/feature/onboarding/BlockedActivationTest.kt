package fr.corsicajack.seekmind.feature.onboarding

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import fr.corsicajack.seekmind.core.designsystem.theme.SeekMindTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Advanced Protection on (Android 17+): an explanation, no way to the settings (ticket M10-08). */
@RunWith(AndroidJUnit4::class)
class BlockedActivationTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun theActivationScreenExplainsAndOnlyLetsTheUserGoOn() {
        val events = mutableListOf<String>()
        compose.setContent {
            SeekMindTheme(dynamicColor = false) {
                OnboardingScreen(
                    state = OnboardingUiState(OnboardingStep.ACTIVATE, serviceBlocked = true),
                    familyApps = emptyMap(),
                    onNextIntro = {},
                    onSkipIntro = {},
                    onAccept = {},
                    onRefuse = {},
                    onToggleFamily = {},
                    onConfirmFamilies = {},
                    onOpenSettings = { events += "settings" },
                    onHelp = { events += "help" },
                    onContinueAfterConfirmation = {},
                    onChooseLock = {},
                    onLeave = { events += "leave" },
                    onContinueBlocked = { events += "continue" },
                )
            }
        }
        compose.onNodeWithText(context.getString(R.string.onboarding_blocked_title)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.onboarding_activate_open)).assertDoesNotExist()
        compose.onNodeWithTag(BLOCKED_CONTINUE_TAG).performScrollTo().performClick()
        assertThat(events).containsExactly("continue")
    }
}
