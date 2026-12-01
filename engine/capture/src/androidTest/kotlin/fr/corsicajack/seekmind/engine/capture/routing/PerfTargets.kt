package fr.corsicajack.seekmind.engine.capture.routing

import androidx.test.platform.app.InstrumentationRegistry

/**
 * Whether the performance targets are asserted (ticket M10-04, docs/06-qualite-tests-ci.md §6): on the test
 * phone, with the instrumentation argument `seekmind.enforcePerf=true`. On the shared CI emulators they are
 * measured and logged only.
 */
internal object PerfTargets {
    fun enforced(): Boolean = InstrumentationRegistry.getArguments().getString("seekmind.enforcePerf") == "true"
}
