package fr.corsicajack.seekmind.work

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import fr.corsicajack.seekmind.core.common.SmLog

/**
 * The worker factory WorkManager is configured with: it reads the factory of the Hilt graph ([graph]) only
 * when a worker is built, not when WorkManager starts. In the Hilt test application, a job planned by an
 * earlier process can start WorkManager's job service before the test rule creates the graph: the
 * configuration must not need the graph then. Until the graph exists, a worker is declined (null), and
 * WorkManager's default factory handles that run; WorkManager plans it again. In the application, the
 * graph exists from `Application.onCreate`, so every worker comes from the graph.
 */
class LazyWorkerFactory(private val graph: () -> WorkerFactory) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? {
        val factory = try {
            graph()
        } catch (e: IllegalStateException) {
            // Hilt's "component was not created": the exception class only (INV-07).
            SmLog.w(TAG, "worker_graph_not_ready", e)
            return null
        }
        return factory.createWorker(appContext, workerClassName, workerParameters)
    }

    private companion object {
        const val TAG = "Workers"
    }
}
