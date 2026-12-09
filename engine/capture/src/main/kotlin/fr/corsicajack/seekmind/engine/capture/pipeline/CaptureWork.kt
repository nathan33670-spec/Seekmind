package fr.corsicajack.seekmind.engine.capture.pipeline

/**
 * The work of one capture, by stage (ticket M10-01, docs/specs/capture.md §6.2): elapsed milliseconds and
 * runs of the tree reading (step 4), the secure-window probe (step 6 without its OCR) and the OCR. Numbers
 * only, never content (INV-07). A stage the capture did not reach counts nothing.
 */
data class CaptureWork(
    val treeMs: Long = 0,
    val treeRuns: Long = 0,
    val probeMs: Long = 0,
    val probeRuns: Long = 0,
    val ocrMs: Long = 0,
    val ocrRuns: Long = 0,
) {
    val isEmpty: Boolean get() = treeRuns == 0L && probeRuns == 0L && ocrRuns == 0L

    /** The `metric_daily` counters it adds to, the zero ones left out. */
    fun counters(): Map<String, Long> = mapOf(
        TREE_MS to treeMs,
        TREE_RUNS to treeRuns,
        PROBE_MS to probeMs,
        PROBE_RUNS to probeRuns,
        OCR_MS to ocrMs,
        OCR_RUNS to ocrRuns,
    ).filterValues { it > 0 }

    companion object {
        const val TREE_MS = "work_tree_ms"
        const val TREE_RUNS = "work_tree_runs"
        const val PROBE_MS = "work_probe_ms"
        const val PROBE_RUNS = "work_probe_runs"
        const val OCR_MS = "work_ocr_ms"
        const val OCR_RUNS = "work_ocr_runs"
    }
}
