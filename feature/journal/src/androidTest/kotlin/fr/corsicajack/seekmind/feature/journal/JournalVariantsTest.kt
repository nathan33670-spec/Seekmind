package fr.corsicajack.seekmind.feature.journal

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The journal in light and dark, at 100 % and 200 % (ticket M6-08). */
@RunWith(AndroidJUnit4::class)
class JournalVariantsTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(state: JournalUiState, check: () -> Unit) = compose.inEveryVariant(check = { check() }) {
        JournalScreen(
            state = state,
            zone = ZONE,
            today = { TODAY },
            onLoadMore = {},
            onFilter = {},
            onDelete = {},
            onUndo = {},
            onCommit = {},
            onDeleteDay = {},
        )
    }

    @Test
    fun daysAndLines() = show(
        JournalUiState(
            days = listOf(
                JournalDay(TODAY, listOf(entry(1, TODAY), entry(2, TODAY))),
                JournalDay(TODAY.minusDays(9), listOf(entry(3, TODAY.minusDays(9)))),
            ),
            apps = listOf(JournalApp("com.example.notes", "Notes")),
            loading = false,
            endReached = true,
        ),
    ) {
        compose.onNodeWithTag(JOURNAL_LIST_TAG).assertIsDisplayed()
        compose.onNode(hasText("Liste de courses 1")).assertIsDisplayed()
    }

    @Test
    fun empty() = show(JournalUiState(loading = false, endReached = true)) {}

    private companion object {
        val ZONE: ZoneId = ZoneId.of("Europe/Paris")
        val TODAY: LocalDate = LocalDate.of(2026, 11, 3)

        fun entry(id: Long, day: LocalDate) = JournalEntry(
            captureId = id,
            lastSeenAt = day.atTime(21, 12).atZone(ZONE).toInstant().toEpochMilli() - id * 60_000L,
            packageName = "com.example.notes",
            appLabel = "Notes",
            headline = "Liste de courses $id",
        )
    }
}
