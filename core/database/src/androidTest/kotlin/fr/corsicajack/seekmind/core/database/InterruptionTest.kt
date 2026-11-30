package fr.corsicajack.seekmind.core.database

import android.database.sqlite.SQLiteFullException
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import fr.corsicajack.seekmind.core.database.store.NewCapture
import fr.corsicajack.seekmind.core.database.store.NewChunk
import fr.corsicajack.seekmind.core.model.SearchFilters
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A write interrupted halfway leaves nothing (ticket M10-06): a capture and its fragments are one
 * transaction (docs/specs/stockage.md §4). The interruption is a full database, made with
 * `PRAGMA max_page_count`: the capture row fits, its many fragments do not. It also checks the class
 * SQLCipher throws, which the capture pipeline counts as STORAGE_FULL.
 */
@RunWith(AndroidJUnit4::class)
class InterruptionTest {
    private val test = TestDatabase("interruption")

    @After
    fun clean() = test.delete()

    @Test
    fun aCaptureInterruptedByAFullDatabaseLeavesNothing() = runBlocking<Unit> {
        val handle = test.handle()
        val db = handle.room.openHelper.writableDatabase
        val pages = db.query("PRAGMA page_count").use {
            it.moveToFirst()
            it.getLong(0)
        }
        // On the writing connection: a transaction holds it.
        db.beginTransaction()
        try {
            db.query("PRAGMA max_page_count = ${pages + 2}").use { it.moveToFirst() }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        val text = "A fictional note about the lighthouse keeper"
        val error = assertThrows(SQLiteFullException::class.java) {
            runBlocking { handle.captures.insert(capture(text), List(FRAGMENTS) { NewChunk(it, 0, text.length) }) }
        }
        assertThat(error).isInstanceOf(SQLiteFullException::class.java)
        assertThat(handle.captures.stats().captureCount).isEqualTo(0)
        assertThat(handle.search.lexical("lighthouse", SearchFilters(), 10)).isEmpty()
        assertThat(
            db.query("SELECT COUNT(*) FROM chunk").use {
                it.moveToFirst()
                it.getLong(0)
            },
        ).isEqualTo(0)

        // Space again: the same capture is stored whole.
        db.beginTransaction()
        try {
            db.query("PRAGMA max_page_count = $NO_LIMIT").use { it.moveToFirst() }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        val id = handle.captures.insert(capture(text), List(FRAGMENTS) { NewChunk(it, 0, text.length) })
        assertThat(handle.search.lexical("lighthouse", SearchFilters(), 10).map { it.captureId }).containsExactly(id)
    }

    private fun capture(text: String) = NewCapture(
        firstSeenAt = AT,
        lastSeenAt = AT,
        packageName = "com.example.notes",
        activityName = null,
        windowTitle = null,
        url = null,
        text = text,
        textSource = 0,
        simhash = 1,
    )

    private companion object {
        const val AT = 1_700_000_000_000L
        const val FRAGMENTS = 5_000
        const val NO_LIMIT = 1_073_741_823L
    }
}
