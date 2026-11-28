package fr.corsicajack.seekmind.feature.search

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fr.corsicajack.seekmind.core.model.Capture
import fr.corsicajack.seekmind.core.model.MatchKind
import fr.corsicajack.seekmind.core.model.SearchHit
import fr.corsicajack.seekmind.core.model.Snippet
import fr.corsicajack.seekmind.core.model.SourceLevel
import fr.corsicajack.seekmind.core.model.SourceRef
import fr.corsicajack.seekmind.core.model.TextSource
import fr.corsicajack.seekmind.feature.search.detail.CaptureDetailScreen
import fr.corsicajack.seekmind.feature.search.detail.CaptureDetailState
import fr.corsicajack.seekmind.feature.search.detail.DETAIL_TEXT_TAG
import fr.corsicajack.seekmind.feature.search.detail.TextMarks
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The search, its results and the detail of a capture, in light and dark, at 100 % and 200 % (ticket M6-08). */
@RunWith(AndroidJUnit4::class)
class SearchVariantsTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun search(state: SearchUiState, check: () -> Unit) = compose.inEveryVariant(check = { check() }) {
        SearchScreen(
            state = state,
            zone = ZONE,
            now = { NOW },
            onQueryChange = {},
            onSearch = {},
            onPeriod = {},
            onApp = {},
            onRemoveUnderstood = {},
            onRetry = {},
            onOpenResult = {},
            onOpenSource = {},
            onReset = {},
        )
    }

    @Test
    fun idleWithRecentSearches() = search(SearchUiState(recent = listOf("tarte aux pommes"))) {
        compose.onNode(hasText("tarte aux pommes")).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun results() =
        search(SearchUiState(query = "tarte", phase = SearchPhase.RESULTS, results = listOf(hit(1), hit(2)))) {
            compose.onNodeWithTag(SEARCH_RESULTS_TAG).assertIsDisplayed()
        }

    @Test
    fun noResult() = search(SearchUiState(query = "zzz", phase = SearchPhase.NO_RESULT)) {
        compose.onNodeWithTag(SEARCH_RESULTS_TAG).assertDoesNotExist()
    }

    @Test
    fun theDetailOfACapture() = compose.inEveryVariant(check = {
        compose.onNodeWithTag(DETAIL_TEXT_TAG).performScrollTo().assertIsDisplayed()
        compose.onNode(hasText(context.getString(R.string.detail_delete))).performScrollTo().assertIsDisplayed()
    }) {
        CaptureDetailScreen(
            state = CaptureDetailState(
                loading = false,
                capture = CAPTURE,
                appLabel = "Notes",
                highlights = TextMarks.highlights(CAPTURE.text, listOf("tarte")),
                links = listOf(LINK),
                source = SourceRef(SourceLevel.APP_ONLY, "intent:#Intent;end", "Notes"),
            ),
            zone = ZONE,
            onOpenSource = {},
            onOpenLink = {},
            onDelete = {},
        )
    }

    private companion object {
        const val NOW = 1_794_441_600_000L
        const val LINK = "https://exemple.fr/tarte"
        val ZONE: ZoneId = ZoneId.of("Europe/Paris")

        fun hit(id: Long) = SearchResultItem(
            SearchHit(
                captureId = id,
                score = 1.0,
                packageName = "com.example.notes",
                windowTitle = "Recettes",
                url = null,
                firstSeenAt = NOW,
                lastSeenAt = NOW - id * 86_400_000L * 3,
                snippet = Snippet("Recette de la tarte aux pommes", listOf(14..18)),
                textSource = 1,
                matchedBy = setOf(MatchKind.LEXICAL),
                similarCount = 0,
            ),
            appLabel = "Notes",
            source = SourceRef(SourceLevel.APP_ONLY, "intent:#Intent;end", "Notes"),
        )

        val CAPTURE = Capture(
            id = 7,
            firstSeenAt = NOW - 3_600_000,
            lastSeenAt = NOW,
            seenCount = 3,
            packageName = "com.example.notes",
            activityName = null,
            windowTitle = "Recettes",
            url = null,
            text = "Recette de la tarte aux pommes\nVoir $LINK",
            textSource = TextSource.TREE,
            charCount = 50,
            simhash = 0,
        )
    }
}
