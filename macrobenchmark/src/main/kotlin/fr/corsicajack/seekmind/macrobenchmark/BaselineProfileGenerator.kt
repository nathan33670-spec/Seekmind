package fr.corsicajack.seekmind.macrobenchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import java.util.regex.Pattern
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates the baseline profile of SeekMind (ticket M10-04, docs/specs/ui-ux.md §7): the cold start up to
 * the search screen, then a first search, whose query vector loads the embedding model. It runs on the
 * `nonMinifiedBenchmark` build, release without R8, so that the profile names the classes as the sources do:
 * R8 rewrites it for each release. Run on an emulator of API 33 or later (`device-tests`, job
 * `emulator-minified`); the profile it writes, `BaselineProfileGenerator_generate-baseline-prof.txt` among the
 * additional test outputs, is copied to `app/src/main/baseline-prof.txt`. It is generated again when the
 * start or the search changes.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    private val seekMind = SeekMindDevice()

    @Before
    fun setUp() {
        seekMind.reset()
        seekMind.launch()
        seekMind.completeOnboarding()
        seekMind.disableService()
    }

    @After
    fun tearDown() = seekMind.reset()

    @Test
    fun generate() = rule.collect(packageName = SeekMindDevice.APP) {
        pressHome()
        startActivityAndWait()
        val field = checkNotNull(device.wait(Until.findObject(SEARCH_FIELD), TIMEOUT_MS)) { "No search field" }
        field.text = QUERY
        device.pressEnter()
        // Nothing is remembered here: the search ends on « Nothing found », after the query vector.
        device.wait(
            Until.hasObject(By.text(Pattern.compile("Nothing found|.*left.*")).pkg(SeekMindDevice.APP)),
            TIMEOUT_MS,
        )
    }

    private companion object {
        val SEARCH_FIELD = By.clazz("android.widget.EditText").pkg(SeekMindDevice.APP)
        const val QUERY = "lighthouse"
        const val TIMEOUT_MS = 15_000L
    }
}
