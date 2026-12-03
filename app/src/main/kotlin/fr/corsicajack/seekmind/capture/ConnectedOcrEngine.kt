package fr.corsicajack.seekmind.capture

import android.graphics.Bitmap
import fr.corsicajack.seekmind.core.common.SmLog
import fr.corsicajack.seekmind.core.model.OcrOutcome
import fr.corsicajack.seekmind.core.model.port.OcrEngine
import fr.corsicajack.seekmind.engine.capture.pipeline.ConnectedService
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * One text recognizer for the process, closed when the service disconnects (docs/specs/ocr.md §4) and
 * created again at the next recognition. Closing waits for the running recognitions
 * ([fr.corsicajack.seekmind.engine.ocr.recognition.MlKitOcrEngine.close]).
 *
 * At each connection, the recognizer is created and warmed up in [scope] ([warmUp]): the first recognition
 * loads the models, several seconds on a slow phone, and a screen left before its screenshot would not be
 * read (ticket M10-04, docs/specs/ocr.md §4).
 */
class ConnectedOcrEngine<E>(
    connected: ConnectedService,
    private val create: () -> E,
    private val close: (E) -> Unit,
    scope: CoroutineScope? = null,
    warmUp: suspend (E) -> Unit = {},
) : OcrEngine where E : OcrEngine {
    private val lock = Any()
    private var engine: E? = null

    init {
        if (scope != null) {
            connected.onConnected {
                // Created here, not in the coroutine: a disconnection that comes first still finds it and
                // closes it.
                val engine = current()
                scope.launch {
                    try {
                        val start = System.nanoTime()
                        warmUp(engine)
                        SmLog.i(TAG, "ocr_warm_up", "ms" to (System.nanoTime() - start) / 1_000_000)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // The class name only (INV-07); the first real recognition loads the models instead.
                        SmLog.w(TAG, "ocr_warm_up_failed", e)
                    }
                }
            }
        }
        connected.onDisconnected {
            val current = synchronized(lock) { engine.also { engine = null } }
            current?.let(close)
        }
    }

    override suspend fun recognize(bitmap: Bitmap): OcrOutcome = current().recognize(bitmap)

    private fun current(): E = synchronized(lock) { engine ?: create().also { engine = it } }

    private companion object {
        const val TAG = "ConnectedOcrEngine"
    }
}
