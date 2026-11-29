package fr.corsicajack.seekmind.engine.capture.status

import android.content.Context
import android.os.Build
import android.security.advancedprotection.AdvancedProtectionManager
import androidx.annotation.RequiresApi
import fr.corsicajack.seekmind.core.common.SmLog
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf

/**
 * Whether the system forbids enabling SeekMind's service (docs/05-conformite-play-store.md §9, risk R-05):
 * from Android 17, Advanced Protection revokes the accessibility services that are not accessibility
 * tools, and they cannot be turned back on while it stays on. Android 16 has the mode but does not touch
 * accessibility services: there, as on older versions, nothing is blocked. Followed as it changes, so
 * turning the mode off in the system settings unblocks the activation without restarting SeekMind.
 */
class AdvancedProtectionState(private val context: Context) {
    val blocked: Flow<Boolean> =
        if (Build.VERSION.SDK_INT >= BLOCKING_SDK) advancedProtection().distinctUntilChanged() else flowOf(false)

    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    private fun advancedProtection(): Flow<Boolean> = callbackFlow {
        // Null where the system has no such service (some builds of Android 16 and later).
        val manager: AdvancedProtectionManager? = context.getSystemService(AdvancedProtectionManager::class.java)
        val callback = AdvancedProtectionManager.Callback { enabled -> trySend(enabled) }
        val registered = manager != null && guarded("register") {
            manager.registerAdvancedProtectionCallback(context.mainExecutor, callback)
            true
        }
        // Unknown counts as not blocked: the activation screen stays as it is on any other phone.
        trySend(manager != null && guarded("query") { manager.isAdvancedProtectionEnabled })
        awaitClose { if (registered) manager.unregisterAdvancedProtectionCallback(callback) }
    }

    /**
     * The query permission is a normal one, granted at install. A refusal, or any other failure of this
     * recent platform API on a given build, is logged and read as `false`: the capture status never fails
     * because of it.
     */
    private inline fun guarded(event: String, block: () -> Boolean): Boolean = try {
        block()
    } catch (e: RuntimeException) {
        SmLog.w(TAG, "advanced_protection_$event", e)
        false
    }

    companion object {
        /** Android 17: the first version where Advanced Protection revokes accessibility services. */
        const val BLOCKING_SDK = Build.VERSION_CODES.CINNAMON_BUN

        private const val TAG = "AdvancedProtection"
    }
}
