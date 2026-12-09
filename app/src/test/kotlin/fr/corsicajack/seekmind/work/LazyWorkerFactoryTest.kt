package fr.corsicajack.seekmind.work

import android.content.Context
import android.content.ContextWrapper
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * WorkManager may ask for its configuration before the Hilt graph exists: in the Hilt test application,
 * a job planned by an earlier process starts the job service before the test rule creates the graph. The
 * factory reads the graph only when a worker is built, and declines while the graph is not there.
 */
class LazyWorkerFactoryTest {
    private var lookups = 0

    @Test
    fun `building the factory does not read the graph`() {
        LazyWorkerFactory(graphMayBeLate = true) {
            lookups++
            error("The component was not created.")
        }
        assertThat(lookups).isEqualTo(0)
    }

    @Test
    fun `a worker asked for before the graph exists is declined, never thrown`() {
        val factory = LazyWorkerFactory(graphMayBeLate = true) { error("The component was not created.") }
        assertThat(factory.createWorker(CONTEXT, "any.Worker", PARAMS)).isNull()
    }

    @Test
    fun `in the application, a graph that cannot be read is thrown, not hidden`() {
        val factory = LazyWorkerFactory(graphMayBeLate = false) { error("broken graph") }
        val thrown = runCatching { factory.createWorker(CONTEXT, "any.Worker", PARAMS) }.exceptionOrNull()
        assertThat(thrown).isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `once the graph exists, the graph's factory builds the worker`() {
        val asked = mutableListOf<String>()
        val graph = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ): ListenableWorker? {
                asked += workerClassName
                return null
            }
        }
        val factory = LazyWorkerFactory(graphMayBeLate = true) {
            lookups++
            graph
        }
        factory.createWorker(CONTEXT, "a.Worker", PARAMS)
        factory.createWorker(CONTEXT, "b.Worker", PARAMS)
        assertThat(asked).containsExactly("a.Worker", "b.Worker").inOrder()
        assertThat(lookups).isEqualTo(2)
    }

    private companion object {
        /** Placeholders: on the JVM these Android classes are stubs, and no factory here reads them. */
        val CONTEXT: Context = allocate(ContextWrapper::class.java)
        val PARAMS: WorkerParameters = allocate(WorkerParameters::class.java)

        @Suppress("UNCHECKED_CAST")
        fun <T> allocate(type: Class<T>): T {
            val field = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe")
            field.isAccessible = true
            val unsafe = field.get(null)
            return unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, type) as T
        }
    }
}
