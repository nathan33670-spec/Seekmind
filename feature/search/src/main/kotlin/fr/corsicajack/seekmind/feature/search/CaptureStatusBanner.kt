package fr.corsicajack.seekmind.feature.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import fr.corsicajack.seekmind.core.designsystem.component.StatusBanner
import fr.corsicajack.seekmind.core.designsystem.text.rememberDateFormats
import fr.corsicajack.seekmind.core.designsystem.theme.Spacing
import fr.corsicajack.seekmind.core.model.CaptureStatus
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay

/** Test tag of the capture status banner. */
const val SEARCH_STATUS_TAG = "search_status"

/** How often « Dernière mémorisation il y a … » reads the clock again. */
const val LAST_CAPTURE_TICK_MS = 60_000L

/**
 * The banner at the top of the search when memorisation is not active (docs/specs/ui-ux.md §3.2,
 * EF-CAP-05): paused → « Reprendre »; service turned off → « Réactiver », and the troubleshooting page;
 * service blocked by Advanced Protection → an explanation, without action;
 * consent missing → « Activer la mémorisation », only when [canEnable] (the disclosure exists).
 * Nothing when active or not known yet.
 */
@Composable
fun CaptureStatusBanner(
    status: CaptureStatus?,
    now: Long,
    zone: ZoneId,
    canEnable: Boolean,
    onAction: (StatusAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (status) {
        null, is CaptureStatus.Active -> Unit

        is CaptureStatus.Paused -> StatusBanner(
            message = status.until?.let { stringResource(R.string.search_status_paused_until, endOf(it, now, zone)) }
                ?: stringResource(R.string.search_status_paused),
            actionLabel = stringResource(R.string.search_status_resume),
            onAction = { onAction(StatusAction.RESUME) },
            modifier = modifier.testTag(SEARCH_STATUS_TAG),
        )

        CaptureStatus.ServiceDisabled -> Column(
            modifier = modifier.testTag(SEARCH_STATUS_TAG),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            StatusBanner(
                message = stringResource(R.string.search_status_disabled),
                actionLabel = stringResource(R.string.search_status_reactivate),
                onAction = { onAction(StatusAction.REACTIVATE) },
            )
            TextButton(onClick = { onAction(StatusAction.HELP) }) {
                Text(stringResource(R.string.search_status_help))
            }
        }

        // No « Réactiver »: the settings would not let the user turn the service on (M10-08).
        CaptureStatus.ServiceBlocked -> StatusBanner(
            message = stringResource(R.string.search_status_blocked),
            actionLabel = null,
            onAction = {},
            modifier = modifier.testTag(SEARCH_STATUS_TAG),
        )

        CaptureStatus.ConsentMissing -> StatusBanner(
            message = stringResource(R.string.search_status_consent),
            actionLabel = if (canEnable) stringResource(R.string.search_status_enable) else null,
            onAction = { onAction(StatusAction.ENABLE) },
            modifier = modifier.testTag(SEARCH_STATUS_TAG),
        )
    }
}

/**
 * « Dernière mémorisation il y a 2 min » when memorisation is active and something was remembered. The
 * duration follows the time: [clock] is read again every minute and whenever the screen comes back.
 */
@Composable
fun LastCaptureLine(status: CaptureStatus?, clock: () -> Long, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(clock()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(LAST_CAPTURE_TICK_MS)
            now = clock()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { now = clock() }
    val at = (status as? CaptureStatus.Active)?.lastCaptureAt ?: return
    val text = when (val elapsed = Elapsed.between(at, now)) {
        Elapsed.JustNow -> stringResource(R.string.search_last_capture_now)
        is Elapsed.Minutes -> pluralStringResource(R.plurals.search_last_capture_minutes, elapsed.count, elapsed.count)
        is Elapsed.Hours -> pluralStringResource(R.plurals.search_last_capture_hours, elapsed.count, elapsed.count)
        is Elapsed.Days -> pluralStringResource(R.plurals.search_last_capture_days, elapsed.count, elapsed.count)
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/** « 14:30 » the same day, the date and time otherwise. */
@Composable
private fun endOf(until: Long, now: Long, zone: ZoneId): String {
    val formats = rememberDateFormats()
    val end = Instant.ofEpochMilli(until).atZone(zone)
    val sameDay = end.toLocalDate() == Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return end.format(if (sameDay) formats.time else formats.shortDateAndTime)
}
