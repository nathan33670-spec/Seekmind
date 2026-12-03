package fr.corsicajack.seekmind.macrobenchmark

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import java.util.regex.Pattern
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The minified build works end to end (ticket M10-04, docs/06-qualite-tests-ci.md §4.3): onboarding,
 * capture of the fixture's screens by the accessibility service, keyword and semantic search on the
 * encrypted database. It goes through every library that R8 could break: Hilt and Compose (every screen),
 * Room and SQLCipher (storage), ML Kit (the text of an image), ONNX Runtime (the query vector) and
 * WorkManager (maintenance scheduled at start).
 */
@RunWith(AndroidJUnit4::class)
class MinifiedAppTest {
    private val seekMind = SeekMindDevice()

    @Before
    fun setUp() = seekMind.reset()

    @After
    fun tearDown() = seekMind.reset()

    @Test
    fun aScreenSeenIsFoundAgain() {
        seekMind.launch()
        seekMind.completeOnboarding()

        val plain = { seekMind.openFixture("PlainTextActivity", By.textContains("zanzibar")) }
        plain()
        // The result shows the captured text, which the query alone does not contain.
        seekMind.searchUntilFound("plain", "zanzibar", By.textContains("SEEKMIND_FIXTURE_PLAIN"), plain)

        // Text only visible as pixels: stored through the OCR of ML Kit. The sparse plain screen may have used
        // an OCR, and the policy allows the next one only after its minimal interval (OcrConfig.minIntervalMs,
        // docs/specs/ocr.md §5), as in E2E-05: a known rule rather than an arbitrary delay.
        SystemClock.sleep(OCR_MIN_INTERVAL_MS)
        val image = {
            seekMind.openFixture(
                "ImageTextActivity",
                By.pkg(SeekMindDevice.FIXTURE),
                SeekMindDevice.OCR_SCREEN_SHOWN_MS,
            )
        }
        image()
        // The recognizer is warmed up when the service connects (ocr §4), and the image screen is shown no longer
        // than a user glancing at it. If it is left before its screenshot came, no image was had: the screen leaves
        // the OCR's memo and is read at its next visit (ocr §5), which a search that finds nothing makes. A screen
        // whose OCR ran stays in the memo and is not read again: a real miss of the OCR still fails the test.
        seekMind.searchUntilFound("image", "4821", By.textContains("SEEKMIND IMAGE"), image)

        // The other screens, which use Compose, Hilt and Room on paths that the search does not take.
        seekMind.openTab("Journal")
        seekMind.awaitShown(By.text("SeekMind test fixtures"))
        seekMind.openTab("Settings")
        seekMind.awaitShown(By.text(Pattern.compile("Memorisation|Security|Activation")))
        // The credits sheet: opening it prepares an ad in the ads variant (docs/specs/monetisation.md §3), which
        // this test does not request; the offline variant has the same sheet without any ad.
        if (!seekMind.hasInternetPermission()) {
            seekMind.openTab("Search")
            seekMind.click(By.desc(Pattern.compile(".*\\d+ search(es)? left.*")))
            seekMind.awaitShown(By.text("Keep searching"))
        }

        seekMind.failIfBroken()
    }

    private companion object {
        /** OcrConfig.minIntervalMs of the build under test, which this test cannot read. */
        const val OCR_MIN_INTERVAL_MS = 5_000L
    }
}
