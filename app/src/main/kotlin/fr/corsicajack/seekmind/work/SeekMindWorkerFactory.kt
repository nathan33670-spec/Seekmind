package fr.corsicajack.seekmind.work

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import fr.corsicajack.seekmind.core.common.Clock
import fr.corsicajack.seekmind.core.common.SmLog
import fr.corsicajack.seekmind.core.database.DatabaseState
import fr.corsicajack.seekmind.core.database.maintenance.MaintenanceWorker
import fr.corsicajack.seekmind.core.database.settings.SettingsRepository
import fr.corsicajack.seekmind.core.model.config.IndexConfig
import fr.corsicajack.seekmind.core.model.port.ThermalGovernor
import fr.corsicajack.seekmind.di.ApplicationScope
import fr.corsicajack.seekmind.engine.embedding.codec.VectorCodec
import fr.corsicajack.seekmind.engine.embedding.engine.SharedEmbeddingEngineProvider
import fr.corsicajack.seekmind.engine.index.embedding.EmbeddingBatchRunner
import fr.corsicajack.seekmind.engine.index.embedding.EmbeddingWorker
import javax.inject.Inject
import javax.inject.Provider
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Builds the workers of SeekMind with their dependencies from the Hilt graph. */
class SeekMindWorkerFactory @Inject constructor(
    private val database: Provider<DatabaseState>,
    private val settings: SettingsRepository,
    private val clock: Clock,
    private val embeddings: Provider<SharedEmbeddingEngineProvider>,
    private val codec: VectorCodec,
    private val governor: Provider<ThermalGovernor>,
    private val indexConfig: IndexConfig,
    private val metrics: DailyMetrics,
    @ApplicationScope private val scope: CoroutineScope,
) : WorkerFactory() {
    private fun ready() = (database.get() as? DatabaseState.Ready)?.database

    /**
     * WorkManager asks for a worker at each of its runs: each one is a wake-up of the process, counted by
     * kind (ticket M10-01). A worker of a library (the ads SDK's, for instance) is built by WorkManager's
     * default factory, after this one answers null, and counted as [DailyMetrics.WAKE_OTHER].
     */
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? {
        val wake = when (workerClassName) {
            MaintenanceWorker::class.java.name -> DailyMetrics.WAKE_MAINTENANCE
            EmbeddingWorker::class.java.name -> DailyMetrics.WAKE_EMBEDDING
            else -> DailyMetrics.WAKE_OTHER
        }
        scope.launch {
            try {
                metrics.add(mapOf(wake to 1L))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A diagnostic never stops a worker.
                SmLog.w(TAG, "wake_count_failed", e)
            }
        }
        return worker(appContext, workerClassName, workerParameters)
    }

    private fun worker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? = when (workerClassName) {
        MaintenanceWorker::class.java.name -> MaintenanceWorker(
            appContext,
            workerParameters,
            database::get,
            settings,
            clock,
        )

        EmbeddingWorker::class.java.name -> EmbeddingWorker(
            appContext,
            workerParameters,
            runner = {
                ready()?.let { handle ->
                    EmbeddingBatchRunner(handle.vectors, embeddings.get(), codec, governor.get(), clock, indexConfig)
                }
            },
            pendingCount = { ready()?.vectors?.pendingCount() ?: 0 },
            reported = { report ->
                metrics.add(
                    mapOf(
                        DailyMetrics.EMBEDDING_MS to report.durationMs,
                        DailyMetrics.EMBEDDING_CHUNKS to report.embedded.toLong(),
                    ),
                )
            },
        )

        else -> null
    }

    private companion object {
        const val TAG = "Workers"
    }
}
