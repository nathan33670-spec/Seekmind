package fr.corsicajack.seekmind

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.EntryPointAccessors
import fr.corsicajack.seekmind.core.database.DatabaseState
import fr.corsicajack.seekmind.core.database.settings.Consent
import fr.corsicajack.seekmind.core.database.settings.DISCLOSURE_VERSION
import fr.corsicajack.seekmind.core.model.AppFamily
import fr.corsicajack.seekmind.core.model.SearchFilters
import fr.corsicajack.seekmind.di.CaptureEntryPoint
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * E2E-18 (docs/06-qualite-tests-ci.md §4.2, ticket M10-06): the process is killed, the system starts the
 * service again, and it captures. An instrumentation stops the package at its start and at its end, so the
 * death of the process is played by scripts/e2e/process-death.sh; this class holds the two steps that need
 * the application's graph:
 * - [prepare]: consent and the fixture's family only (« messageries », see [CaptureHarness]), no pause, no rule
 *   for the fixture — nothing restored at the end;
 * - [verify]: the screen opened after the death (seen from argument `since`, epoch ms) is stored, and the
 *   one opened before it (seen before argument `before`) is still there; the device clock gives whole
 *   seconds, so the two bounds overlap by up to one second; then the settings are reset.
 */
@AdbDriven
@RunWith(AndroidJUnit4::class)
class ProcessDeathE2ETest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val graph = EntryPointAccessors.fromApplication(context, CaptureEntryPoint::class.java)

    private fun database() = (graph.database() as DatabaseState.Ready).database

    @Test
    fun prepare() = runBlocking<Unit> {
        database().appRules.remove(CaptureHarness.FIXTURE)
        graph.settings().acceptConsent(
            Consent(DISCLOSURE_VERSION, System.currentTimeMillis()),
            setOf(AppFamily.MESSAGING),
        )
        graph.settings().setPausedUntil(null)
    }

    @Test
    fun verify() = runBlocking<Unit> {
        fun argument(name: String) =
            checkNotNull(InstrumentationRegistry.getArguments().getString(name)) { "argument $name" }.toLong()
        val before = argument("before")
        val since = argument("since")
        try {
            assertThat(seen(BEFORE).filter { it.lastSeenAt < before }).isNotEmpty()
            val after = seen(AFTER).filter { it.lastSeenAt >= since }
            assertThat(after).isNotEmpty()
            assertThat(after.all { it.packageName == CaptureHarness.FIXTURE }).isTrue()
        } finally {
            graph.settings().reset()
        }
    }

    private suspend fun seen(marker: String) = database().search.let { search ->
        search.captures(search.lexical("\"$marker\"", SearchFilters(), LIMIT).map { it.captureId })
    }

    private companion object {
        /** PlainTextActivity, opened before the death; EditableActivity, after (another screen: no deduplication). */
        const val BEFORE = "SEEKMIND_FIXTURE_PLAIN"
        const val AFTER = "SEEKMIND_FIXTURE_EDITABLE"
        const val LIMIT = 50
    }
}
