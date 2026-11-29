package fr.corsicajack.seekmind.core.designsystem

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import fr.corsicajack.seekmind.core.designsystem.text.DateFormats
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import org.junit.Test
import org.junit.runner.RunWith

/** Dates in the order and the clock of the locale and of the phone (docs/specs/ui-ux.md §6, ticket M6-08). */
@RunWith(AndroidJUnit4::class)
class DateFormatsTest {
    private val at = LocalDateTime.of(2026, 11, 3, 21, 12)

    @Test
    fun frenchIn24Hours() {
        val formats = DateFormats(Locale.FRANCE, is24Hour = true)
        assertThat(at.format(formats.time)).isEqualTo("21:12")
        assertThat(at.format(formats.weekdayAndTime)).isEqualTo("mardi 21:12")
        assertThat(
            LocalDate.of(2026, 11, 3).format(formats.weekdayAndDay(withYear = false)),
        ).isEqualTo("mardi 3 novembre")
        assertThat(LocalDate.of(2025, 11, 3).format(formats.weekdayAndDay(withYear = true))).contains("2025")
    }

    @Test
    fun americanEnglishIn12Hours() {
        val formats = DateFormats(Locale.US, is24Hour = false)
        val time = at.format(formats.time)
        assertThat(time).startsWith("9:12")
        assertThat(time).contains("PM")
        // The month comes before the day in American English: never a fixed « d MMM ».
        assertThat(at.format(formats.dayAndTime)).startsWith("Nov 3")
        assertThat(at.format(formats.weekdayAndTime)).startsWith("Tuesday")
    }

    @Test
    fun theClockFollowsThePhoneSetting() {
        assertThat(at.format(DateFormats(Locale.US, is24Hour = true).time)).isEqualTo("21:12")
        assertThat(at.format(DateFormats(Locale.FRANCE, is24Hour = false).time)).contains("9:12")
    }
}
