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
 * configuration must not need the graph then. In that test application only ([graphMayBeLate]), a worker
 * asked for before the graph exists is declined (null): WorkManager's default factory cannot build it, and
 * that run fails; a periodic work runs again at its next period, a one-time work waits until it is planned
 * again. In the application, the graph exists from `Application.onCreate`: a graph that cannot be read
 * there is a real fault, thrown and not hidden.
 */
class LazyWorkerFactory(private val graphMayBeLate: Boolean, private val graph: () -> WorkerFactory) :
    WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? {
        val factory = try {
            graph()
        } catch (e: IllegalStateException) {
            if (!graphMayBeLate) throw e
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
