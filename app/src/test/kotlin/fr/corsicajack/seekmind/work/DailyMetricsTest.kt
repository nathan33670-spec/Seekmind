package fr.corsicajack.seekmind.work

import com.google.common.truth.Truth.assertThat
import fr.corsicajack.seekmind.core.database.store.MetricsStore
import fr.corsicajack.seekmind.engine.capture.pipeline.CaptureWork
import fr.corsicajack.seekmind.feature.settings.Counters
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** The diagnostic counters of M10-01: the day they go to, and the keys the Diagnostic screen reads. */
class DailyMetricsTest {
    private class Metrics : MetricsStore {
        val rows = mutableMapOf<Pair<String, String>, Long>()

        override suspend fun increment(day: String, key: String, by: Long) {
            rows.merge(day to key, by, Long::plus)
        }

        override suspend fun day(day: String): Map<String, Long> = emptyMap()

        override suspend fun range(fromDay: String, toDay: String): Map<String, Map<String, Long>> = emptyMap()

        override suspend fun deleteBefore(beforeDay: String): Int = 0
    }

    private val paris = ZoneId.of("Europe/Paris")

    @Test
    fun `counters go to the local day, zero values are left out`() {
        val metrics = Metrics()
        // 23:30 UTC on 8 December is 00:30 on 9 December in Paris.
        val now = ZonedDateTime.of(2026, 12, 8, 23, 30, 0, 0, ZoneId.of("UTC")).toInstant().toEpochMilli()
        runBlocking {
            DailyMetrics.add(metrics, now, paris, mapOf(DailyMetrics.WAKE_EMBEDDING to 1L, "work_ocr_ms" to 0L))
            DailyMetrics.add(metrics, now, paris, mapOf(DailyMetrics.WAKE_EMBEDDING to 1L))
        }
        assertThat(metrics.rows).containsExactly("2026-12-09" to DailyMetrics.WAKE_EMBEDDING, 2L)
    }

    @Test
    fun `the Diagnostic screen reads the keys the pipeline and the workers write`() {
        val written = CaptureWork(treeMs = 1, treeRuns = 1, probeMs = 2, probeRuns = 1, ocrMs = 3, ocrRuns = 1)
            .counters() + mapOf(DailyMetrics.EMBEDDING_MS to 4L, DailyMetrics.WAKE_OTHER to 5L)
        val counters = Counters.of(written)
        assertThat(listOf(counters.treeMs, counters.probeMs, counters.ocrMs, counters.embeddingMs))
            .containsExactly(1L, 2L, 3L, 4L).inOrder()
        assertThat(counters.wakes).isEqualTo(5)
        listOf(DailyMetrics.WAKE_EMBEDDING, DailyMetrics.WAKE_MAINTENANCE, DailyMetrics.WAKE_OTHER).forEach {
            assertThat(it).startsWith(Counters.WAKE_PREFIX)
        }
    }
}
