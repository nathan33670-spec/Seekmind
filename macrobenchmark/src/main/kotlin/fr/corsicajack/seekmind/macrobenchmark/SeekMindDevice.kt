package fr.corsicajack.seekmind.macrobenchmark

import android.Manifest
import android.app.UiAutomation
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern

/**
 * Drives the minified SeekMind from outside its process, as a user would (ticket M10-04): the screens are
 * found by their English texts, the language of the CI emulators. Nothing here reads SeekMind's classes
 * or database: the build under test is the shrunk and renamed one.
 */
class SeekMindDevice {
    init {
        // Before the first UiAutomation: otherwise SeekMind's accessibility service is suppressed.
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
    }

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    val device: UiDevice = UiDevice.getInstance(instrumentation)

    fun shell(command: String): String = device.executeShellCommand(command)

    /** A fresh install as far as SeekMind knows: no data, service off. */
    fun reset() {
        disableService()
        shell("am force-stop $FIXTURE")
        shell("pm clear $APP")
    }

    fun enableService() {
        shell("settings put secure enabled_accessibility_services $SERVICE")
        shell("settings put secure accessibility_enabled 1")
    }

    /**
     * A new SeekMind process, service bound again: what is kept in memory only, such as the screens the OCR
     * has already read (OcrPolicy's memo, which never reads the same screen twice in a row), starts empty.
     */
    fun restart() {
        disableService()
        shell("am force-stop $APP")
        enableService()
    }

    fun disableService() {
        shell("settings delete secure enabled_accessibility_services")
        shell("settings put secure accessibility_enabled 0")
    }

    fun launch() {
        val context = instrumentation.context
        val intent = checkNotNull(context.packageManager.getLaunchIntentForPackage(APP)) { "$APP is not installed" }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        check(device.wait(Until.hasObject(By.pkg(APP).depth(0)), TIMEOUT_MS)) { "SeekMind did not start" }
    }

    /**
     * The whole onboarding (docs/specs/ui-ux.md §3.1): introduction skipped, disclosure read to the end and
     * accepted, the four families kept, the service turned on from the shell, no lock, no language pack.
     */
    fun completeOnboarding() {
        click(By.text("Skip"))

        // « I agree » is enabled once the end of the text has been shown, and the hint above it disappears
        // then: the hint is the signal, the enabled state of the text node inside the button is not.
        await(By.text(DISCLOSURE_TITLE))
        var scrolls = 0
        while (device.hasObject(SCROLL_HINT)) {
            check(++scrolls <= MAX_SCROLLS) { "The disclosure did not reach its end; ${screen()}" }
            await(By.scrollable(true).pkg(APP)).scroll(Direction.DOWN, 1f)
            device.waitForIdle()
        }
        click(ACCEPT)

        await(By.text("What do you want to remember?"))
        click(By.text("Continue"))

        await(By.text("Open the settings"))
        enableService()
        await(By.text("Memorisation is on"))
        click(By.text("Continue"))

        // The lock is offered only on a phone with a screen lock, the pack only when no language of the
        // phone is French: each is left for later when shown, until the search screen.
        repeat(OPTIONAL_STEPS + 1) {
            if (firstShown(SEARCH_FIELD, OPTIONAL_STEP) == SEARCH_FIELD) return
            val title = await(OPTIONAL_STEP).text
            click(By.text("Later").pkg(APP))
            device.wait(Until.gone(By.text(title).pkg(APP)), TIMEOUT_MS)
        }
        error("The onboarding did not end; ${screen()}")
    }

    /** Opens a screen of the fixture app and waits until it shows [marker]. */
    fun openFixture(activity: String, marker: BySelector) {
        shell("am start -W -n $FIXTURE/.$activity")
        await(marker)
        // A screen is read once it has stayed still for CaptureConfig.quietMs (1.5 s, docs/specs/capture.md),
        // and nothing outside the app tells when: the screen stays shown twice that long, then the search
        // decides, with its own attempts.
        device.waitForIdle()
        SystemClock.sleep(SCREEN_SHOWN_MS)
    }

    /**
     * Searches [query] from SeekMind until a result shows [expected]. The capture is asynchronous and
     * nothing outside the app tells when it is stored, so a search that finds nothing is repeated after
     * the screen has been shown again.
     */
    fun searchUntilFound(step: String, query: String, expected: BySelector, showAgain: () -> Unit) {
        // A BySelector is changed in place by pkg(): built once, before the attempts.
        val result = expected.pkg(APP)
        val screens = mutableListOf<String>()
        repeat(SEARCH_ATTEMPTS) { attempt ->
            launch()
            val field = await(SEARCH_FIELD)
            field.click()
            field.text = query
            device.pressEnter()
            val found = device.wait(Until.hasObject(result), TIMEOUT_MS) == true
            failIfBroken()
            if (found) {
                // How many attempts the step needed, without any text: a trend to watch before M10-01.
                Log.i(BENCH_TAG, "m10_04_search step=$step attempts=${attempt + 1}")
                return
            }
            screens += screen()
            showAgain()
        }
        error("No result for « $query » after $SEARCH_ATTEMPTS attempts; ${screens.joinToString(" / ")}")
    }

    /** The states that only a broken build reaches: unreadable database, failed search. */
    fun failIfBroken() {
        for (text in BROKEN) check(!device.hasObject(By.text(text))) { "SeekMind shows « $text »" }
    }

    /** The first of [selectors] that the screen shows, within the usual time. */
    private fun firstShown(vararg selectors: BySelector): BySelector {
        val end = SystemClock.uptimeMillis() + TIMEOUT_MS
        while (SystemClock.uptimeMillis() < end) {
            selectors.firstOrNull { device.wait(Until.hasObject(it), POLL_MS) == true }?.let { return it }
        }
        error("None of $selectors shown; ${screen()}")
    }

    /** A tab of the navigation bar, by its label. */
    fun openTab(label: String) {
        // After a search the keyboard may still cover the navigation bar: back closes it first.
        if (device.wait(Until.hasObject(By.text(label).pkg(APP)), POLL_MS) != true) device.pressBack()
        click(By.text(label).pkg(APP))
    }

    fun awaitShown(selector: BySelector) {
        await(selector.pkg(APP))
        failIfBroken()
    }

    /** The ads variant asks for INTERNET; the offline one has no network permission at all (INV-01). */
    fun hasInternetPermission(): Boolean {
        val info = instrumentation.context.packageManager.getPackageInfo(APP, PackageManager.GET_PERMISSIONS)
        return info.requestedPermissions.orEmpty().contains(Manifest.permission.INTERNET)
    }

    private fun await(selector: BySelector): UiObject2 =
        checkNotNull(device.wait(Until.findObject(selector), TIMEOUT_MS)) { "Not shown: $selector; ${screen()}" }

    /** What the screen shows, for the message of a failed wait: its package and its texts. */
    private fun screen(): String {
        val texts = device.findObjects(By.text(Pattern.compile(".+"))).mapNotNull { it.text }
        return "screen of ${device.currentPackageName}: $texts"
    }

    fun click(selector: BySelector) = await(selector).click()

    companion object {
        const val APP = "fr.corsicajack.seekmind"
        const val FIXTURE = "fr.corsicajack.seekmind.fixture"
        const val SERVICE = "$APP/fr.corsicajack.seekmind.engine.capture.SeekMindAccessibilityService"

        private const val DISCLOSURE_TITLE = "SeekMind needs to read what is shown on your screen"
        private val ACCEPT = By.text("I agree").pkg(APP)
        private val SCROLL_HINT = By.text("Scroll to the end of the text to agree.").pkg(APP)
        private val SEARCH_FIELD = By.clazz("android.widget.EditText").pkg(APP)
        private val OPTIONAL_STEP = By.pkg(APP).text(
            Pattern.compile("Protect SeekMind.*|Search in other languages"),
        )
        private const val OPTIONAL_STEPS = 2
        private const val POLL_MS = 250L
        private const val BENCH_TAG = "SeekMindBench"
        private const val SCREEN_SHOWN_MS = 3_000L
        private val BROKEN = listOf(
            "Your memory cannot be opened",
            "The search failed",
            "The search could not be completed",
        )

        private const val TIMEOUT_MS = 15_000L
        private const val MAX_SCROLLS = 20
        private const val SEARCH_ATTEMPTS = 4
    }
}
