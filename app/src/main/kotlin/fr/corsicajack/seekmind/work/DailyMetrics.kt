package fr.corsicajack.seekmind.work

import fr.corsicajack.seekmind.core.common.Clock
import fr.corsicajack.seekmind.core.database.DatabaseState
import fr.corsicajack.seekmind.core.database.store.MetricsStore
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Provider

/**
 * Adds to the counters of the day in `metric_daily` (architecture §11): constant keys and numbers only,
 * never content (INV-07). Nothing is counted while the database is not open; zero values are left out.
 */
class DailyMetrics @Inject constructor(private val database: Provider<DatabaseState>, private val clock: Clock) {
    suspend fun add(counters: Map<String, Long>) {
        val metrics = (database.get() as? DatabaseState.Ready)?.database?.metrics ?: return
        add(metrics, clock.nowMillis(), ZoneId.systemDefault(), counters)
    }

    companion object {
        /** Each run of the embedding batches, of the daily maintenance, of a worker of a library (M10-01). */
        const val WAKE_EMBEDDING = "wake_embedding"
        const val WAKE_MAINTENANCE = "wake_maintenance"
        const val WAKE_OTHER = "wake_other_work"

        /** The elapsed time of the embedding batches and the fragments they embedded (M10-01). */
        const val EMBEDDING_MS = "work_embedding_ms"
        const val EMBEDDING_CHUNKS = "work_embedding_chunks"

        /** The local day of [now], YYYY-MM-DD, as `metric_daily` keys its rows. */
        fun day(now: Long, zone: ZoneId): String = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()

        suspend fun add(metrics: MetricsStore, now: Long, zone: ZoneId, counters: Map<String, Long>) {
            // One transaction for all the counters of a capture or of a run (M10-01).
            metrics.incrementAll(day(now, zone), counters.filterValues { it > 0 })
        }
    }
}
