package fr.corsicajack.seekmind.core.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import fr.corsicajack.seekmind.core.database.key.AndroidKeystoreWrapper
import fr.corsicajack.seekmind.core.database.key.DbKeyStore
import fr.corsicajack.seekmind.core.database.store.AppRule
import fr.corsicajack.seekmind.core.database.store.AppRuleMode
import fr.corsicajack.seekmind.core.database.store.CreditMovement
import fr.corsicajack.seekmind.core.database.store.CreditReason
import fr.corsicajack.seekmind.core.database.store.NewCapture
import fr.corsicajack.seekmind.core.database.store.NewChunk
import fr.corsicajack.seekmind.core.model.SearchFilters
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/**
 * An update of the application (ticket M10-06, ENF-REL-01): the database written by the version before
 * is opened by the new process with the same key, through a new key store and opener, as after an
 * update from Google Play. Nothing is lost: captures and their full-text index, balance, application
 * rules. Each schema change adds its migration to [MigrationTest]; this test then keeps checking that
 * the data comes through.
 */
@RunWith(AndroidJUnit4::class)
class UpdateTest {
    private val previous = TestDatabase("update")

    @After
    fun clean() = previous.delete()

    @Test
    fun theDatabaseOfThePreviousVersionOpensWithItsData() = runBlocking<Unit> {
        val before = previous.handle()
        val text = "A fictional note about the harbour market"
        val id = before.captures.insert(
            NewCapture(
                firstSeenAt = AT,
                lastSeenAt = AT,
                packageName = "com.example.notes",
                activityName = null,
                windowTitle = "Notes",
                url = null,
                text = text,
                textSource = 0,
                simhash = 7,
            ),
            listOf(NewChunk(0, 0, text.length)),
        )
        before.monetization.append(CreditMovement(AT, 10, CreditReason.WELCOME, null))
        before.monetization.append(CreditMovement(AT + 1, -1, CreditReason.SEARCH, "harbour"))
        before.appRules.set(AppRule("com.example.chat", AppRuleMode.EXCLUDED, AT))
        previous.closeAll()

        // The new process: its own key store and opener on the same files.
        val keyStore = DbKeyStore(
            File(previous.context.noBackupFilesDir, "update.key"),
            AndroidKeystoreWrapper("seekmind.db.kek.test.update"),
        )
        val state = DatabaseOpener(previous.context, keyStore, "update.db").open()
        assertThat(state).isInstanceOf(DatabaseState.Ready::class.java)
        val after = (state as DatabaseState.Ready).database
        try {
            assertThat(after.captures.get(id)?.text).isEqualTo(text)
            assertThat(after.search.lexical("harbour", SearchFilters(), 10).map { it.captureId }).containsExactly(id)
            assertThat(after.monetization.balance()).isEqualTo(9)
            assertThat(after.appRules.get("com.example.chat")?.mode).isEqualTo(AppRuleMode.EXCLUDED)
        } finally {
            after.close()
        }
    }

    private companion object {
        const val AT = 1_700_000_000_000L
    }
}
