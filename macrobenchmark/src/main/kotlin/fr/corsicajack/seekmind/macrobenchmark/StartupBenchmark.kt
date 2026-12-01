package fr.corsicajack.seekmind.macrobenchmark

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Cold start up to the search field (ENF-PERF-06, ticket M10-04), on the minified build: without any
 * ahead-of-time compilation, and with the baseline profile shipped in the APK. The search screen reports
 * itself drawn (`ReportDrawn`): `timeToFullDisplayMs` is the figure of ENF-PERF-06, 1.5 s on the average
 * phone. The CI emulators give indicative figures; the reference one is measured on the test phone (M10-01).
 */
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    private val seekMind = SeekMindDevice()

    @Before
    fun setUp() {
        // The search screen is the start screen once the onboarding is done.
        seekMind.reset()
        seekMind.launch()
        seekMind.completeOnboarding()
        seekMind.disableService()
    }

    @After
    fun tearDown() = seekMind.reset()

    @Test
    fun coldStartWithoutCompilation() = coldStart(CompilationMode.None())

    @Test
    fun coldStartWithBaselineProfile() = coldStart(CompilationMode.Partial(BaselineProfileMode.Require))

    private fun coldStart(compilation: CompilationMode) = rule.measureRepeated(
        packageName = SeekMindDevice.APP,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = compilation,
        startupMode = StartupMode.COLD,
        iterations = ITERATIONS,
        setupBlock = { pressHome() },
    ) {
        startActivityAndWait()
        device.wait(Until.hasObject(By.clazz("android.widget.EditText").pkg(SeekMindDevice.APP)), TIMEOUT_MS)
    }

    private companion object {
        const val ITERATIONS = 5
        const val TIMEOUT_MS = 10_000L
    }
}
