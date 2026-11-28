package fr.corsicajack.seekmind

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fr.corsicajack.seekmind.core.designsystem.theme.Spacing
import fr.corsicajack.seekmind.lock.LockScreen
import fr.corsicajack.seekmind.navigation.ContentWidth
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The lock screen in every display variant, and the content width on large screens (ticket M6-08). */
@RunWith(AndroidJUnit4::class)
class AppScreensVariantsTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun theLockScreen() = compose.inEveryVariant(check = {
        compose.onNode(hasText(context.getString(R.string.app_lock_unlock)) and hasClickAction()).assertIsDisplayed()
    }) {
        LockScreen(onUnlock = {})
    }

    /** docs/specs/ui-ux.md §5: on a large screen the content is limited to 640 dp, centred. */
    @Test
    fun theContentIsLimitedOnALargeScreen() {
        compose.setContent {
            Box(modifier = Modifier.requiredWidth(1_200.dp)) {
                ContentWidth { Box(modifier = Modifier.fillMaxWidth().testTag(CONTENT_TAG)) }
            }
        }
        compose.onNodeWithTag(CONTENT_TAG).assertWidthIsEqualTo(Spacing.maxContentWidth)
    }

    /** On a phone the content takes the whole width. */
    @Test
    fun theContentFillsAPhone() {
        compose.setContent {
            Box(modifier = Modifier.requiredWidth(360.dp)) {
                ContentWidth { Box(modifier = Modifier.fillMaxWidth().testTag(CONTENT_TAG)) }
            }
        }
        compose.onNodeWithTag(CONTENT_TAG).assertWidthIsEqualTo(360.dp)
    }

    private companion object {
        const val CONTENT_TAG = "content"
    }
}
