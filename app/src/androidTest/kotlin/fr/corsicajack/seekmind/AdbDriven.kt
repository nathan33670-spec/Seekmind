package fr.corsicajack.seekmind

/**
 * A test that is one step of a scenario driven from `adb` (scripts/e2e/), not a test of its own: it is
 * left out of the instrumented suites and run by its script only (ticket M10-06).
 */
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.CLASS)
annotation class AdbDriven
