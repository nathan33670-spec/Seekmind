package fr.corsicajack.seekmind.feature.onboarding

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.unit.Density
import fr.corsicajack.seekmind.core.designsystem.theme.SeekMindTheme

/** Light and dark theme, at 100 % and 200 % font size (docs/specs/ui-ux.md §5, ticket M6-08). */
enum class DisplayVariant(val dark: Boolean, val fontScale: Float) {
    LIGHT(false, 1f),
    DARK(true, 1f),
    LARGE_FONT(false, 2f),
    LARGE_FONT_DARK(true, 2f),
}

/**
 * Shows [content] in every [DisplayVariant], one after the other. From Android 14, where Compose offers them,
 * the automatic accessibility checks (contrast, touch targets, labels) run on each; [check] then asserts what
 * must stay reachable in that variant. Call it once per test: it sets the content.
 */
fun ComposeContentTestRule.inEveryVariant(check: (DisplayVariant) -> Unit = {}, content: @Composable () -> Unit) {
    val checks = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    if (checks) enableAccessibilityChecks()
    var variant by mutableStateOf(DisplayVariant.LIGHT)
    setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, variant.fontScale)) {
            SeekMindTheme(darkTheme = variant.dark, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) { content() }
            }
        }
    }
    DisplayVariant.entries.forEach { next ->
        variant = next
        waitForIdle()
        if (checks) onRoot().tryPerformAccessibilityChecks()
        check(next)
    }
}
