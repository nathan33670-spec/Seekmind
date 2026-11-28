package fr.corsicajack.seekmind.core.designsystem.text

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Date and time formats of the user's locale and of the phone's 12/24-hour setting (docs/specs/ui-ux.md §6):
 * the order of the fields and the separators come from the locale, never from a fixed pattern, so that
 * « mardi 21:12 » reads « Tuesday 9:12 PM » in American English.
 */
@Immutable
class DateFormats(private val locale: Locale, is24Hour: Boolean) {
    private val clock = if (is24Hour) "Hm" else "hm"

    /** « 21:12 ». */
    val time: DateTimeFormatter = pattern(clock)

    /** « mardi 21:12 ». */
    val weekdayAndTime: DateTimeFormatter = pattern("EEEE$clock")

    /** « 3 nov. 21:12 ». */
    val dayAndTime: DateTimeFormatter = pattern("dMMM$clock")

    /** « 3 nov. 2026, 21:12 ». */
    val dateAndTime: DateTimeFormatter = pattern("yMMMd$clock")

    /** « 03/11/2026 21:12 ». */
    val shortDateAndTime: DateTimeFormatter = pattern("yMd$clock")

    /** « 3 nov. 2026 ». */
    val date: DateTimeFormatter = pattern("yMMMd")

    /** « mardi 3 novembre », with the year when [withYear]. */
    fun weekdayAndDay(withYear: Boolean): DateTimeFormatter = if (withYear) weekdayDayYear else weekdayDay

    private val weekdayDay = pattern("EEEEdMMMM")
    private val weekdayDayYear = pattern("EEEEdMMMMy")

    private fun pattern(skeleton: String): DateTimeFormatter =
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
}

/** The [DateFormats] of the current configuration, read again when the locale or the 12/24-hour setting changes. */
@Composable
fun rememberDateFormats(): DateFormats {
    val locale = LocalConfiguration.current.locales[0]
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
    return remember(locale, is24Hour) { DateFormats(locale, is24Hour) }
}
