package fr.corsicajack.seekmind.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.corsicajack.seekmind.core.designsystem.component.ContentWidth
import fr.corsicajack.seekmind.core.designsystem.theme.Spacing
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** docs/specs/ui-ux.md §5 (ticket M6-08): on a large screen the content is limited to 640 dp, centred. */
@RunWith(AndroidJUnit4::class)
class ContentWidthTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(width: Int) = compose.setContent {
        Box(modifier = Modifier.requiredWidth(width.dp)) {
            ContentWidth { Box(modifier = Modifier.fillMaxWidth().testTag(CONTENT_TAG)) }
        }
    }

    @Test
    fun theContentIsLimitedOnALargeScreen() {
        show(1_200)
        compose.onNodeWithTag(CONTENT_TAG).assertWidthIsEqualTo(Spacing.maxContentWidth)
    }

    @Test
    fun theContentFillsAPhone() {
        show(360)
        compose.onNodeWithTag(CONTENT_TAG).assertWidthIsEqualTo(360.dp)
    }

    private companion object {
        const val CONTENT_TAG = "content"
    }
}
