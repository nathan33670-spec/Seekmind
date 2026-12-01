package fr.corsicajack.seekmind.engine.embedding.runtime

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtException
import fr.corsicajack.seekmind.core.common.SmLog

/**
 * The environment of ONNX Runtime, with its telemetry turned off (INV-08). Its telemetry provider is
 * removed from the manifest (architecture §10.2); this covers a future version that would start its
 * telemetry from the native library, at the first inference, rather than from the provider.
 */
internal object OrtEnvironments {
    private const val TAG = "OrtEnvironments"

    fun get(): OrtEnvironment = OrtEnvironment.getEnvironment().also { environment ->
        try {
            environment.setTelemetry(false)
        } catch (e: OrtException) {
            // Without the native telemetry, the call has nothing to turn off: the class name only.
            SmLog.w(TAG, "ort_telemetry_off_failed", e)
        }
    }
}
