package fr.corsicajack.seekmind.feature.paywall

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The credits sheet in light and dark, at 100 % and 200 % (ticket M6-08). */
@RunWith(AndroidJUnit4::class)
class CreditsSheetVariantsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun withAnAdReady() = compose.inEveryVariant(check = {
        compose.onNodeWithTag(CREDITS_AD_TAG).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(CREDITS_CODE_TAG).performScrollTo().assertIsDisplayed()
    }) {
        CreditsSheetContent(CreditsSheetState(AdButton.READY), dailyFreeCredits = 5, onWatch = {}, onCode = {})
    }

    @Test
    fun withoutAds() = compose.inEveryVariant(check = {
        compose.onNodeWithTag(CREDITS_CODE_TAG).performScrollTo().assertIsDisplayed()
    }) {
        CreditsSheetContent(CreditsSheetState(AdButton.ABSENT), dailyFreeCredits = 5, onWatch = {}, onCode = {})
    }
}
