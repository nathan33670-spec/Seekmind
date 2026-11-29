package fr.corsicajack.seekmind.feature.onboarding

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fr.corsicajack.seekmind.core.model.AppFamily
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Every step of the welcome flow in light and dark, at 100 % and 200 % (ticket M6-08): the automatic
 * accessibility checks pass, and the step's main action can still be reached.
 */
@RunWith(AndroidJUnit4::class)
class OnboardingVariantsTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /**
     * [scrolls]: the action is inside the scrolling content of the step; otherwise it stays fixed below a
     * scrolling text (disclosure, families) and must be on screen as it is.
     */
    private fun step(step: OnboardingStep, action: Int, scrolls: Boolean = true, blocked: Boolean = false) =
        compose.inEveryVariant(check = {
            val node = compose.onNode(hasText(context.getString(action)) and hasClickAction())
            if (scrolls) node.performScrollTo()
            node.assertIsDisplayed()
        }) {
            OnboardingScreen(
                state = OnboardingUiState(step, families = AppFamily.entries.toSet(), serviceBlocked = blocked),
                familyApps = emptyMap(),
                onNextIntro = {},
                onSkipIntro = {},
                onAccept = {},
                onRefuse = {},
                onToggleFamily = {},
                onConfirmFamilies = {},
                onOpenSettings = {},
                onHelp = {},
                onContinueAfterConfirmation = {},
                onChooseLock = {},
                onLeave = {},
            )
        }

    @Test
    fun intro() = step(OnboardingStep.INTRO, R.string.onboarding_next)

    @Test
    fun disclosure() = step(OnboardingStep.DISCLOSURE, R.string.onboarding_disclosure_refuse, scrolls = false)

    @Test
    fun families() = step(OnboardingStep.FAMILIES, R.string.onboarding_continue, scrolls = false)

    @Test
    fun activate() = step(OnboardingStep.ACTIVATE, R.string.onboarding_activate_open)

    @Test
    fun activationBlockedByAdvancedProtection() =
        step(OnboardingStep.ACTIVATE, R.string.onboarding_continue, blocked = true)

    @Test
    fun confirmed() = step(OnboardingStep.CONFIRMED, R.string.onboarding_continue)

    @Test
    fun lock() = step(OnboardingStep.LOCK, R.string.onboarding_lock_enable)

    @Test
    fun languagePack() = step(OnboardingStep.LANGUAGE_PACK, R.string.onboarding_pack_download)
}
