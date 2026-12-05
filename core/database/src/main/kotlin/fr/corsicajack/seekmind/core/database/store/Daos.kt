package fr.corsicajack.seekmind.core.database.store

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteQuery
import fr.corsicajack.seekmind.core.database.schema.CaptureEntity
import fr.corsicajack.seekmind.core.database.schema.ChunkEntity
import fr.corsicajack.seekmind.core.database.schema.EmbeddingEntity

internal const val INDEX_GENERATION = "index_generation"
internal const val MODEL_ID = "model_id"
internal const val INT8_SCALE = "int8_scale"

/** Row types read by the DAOs. */
internal data class SummaryRow(
    val id: Long,
    val first_seen_at: Long,
    val last_seen_at: Long,
    val seen_count: Int,
    val package_name: String,
    val window_title: String?,
    val url: String?,
    val preview: String,
    val text_source: Int,
)

internal data class HashRow(val id: Long, val simhash: Long, val first_seen_at: Long, val last_seen_at: Long)

internal data class StatsRow(val count: Int, val oldest: Long?)

internal data class LexicalResult(val id: Long, val rank: Double, val snip: String)

internal data class PendingRow(
    val id: Long,
    val capture_id: Long,
    val start_offset: Int,
    val end_offset: Int,
    val attempts: Int,
    val window_title: String?,
    val text: String,
)

internal class BinaryResult(
    val id: Long,
    val capture_id: Long,
    val first_seen_at: Long,
    val last_seen_at: Long,
    val package_name: String,
    val vec_bin: ByteArray,
    val vec_i8: ByteArray,
)

internal class Int8Result(val id: Long, val capture_id: Long, val vec_i8: ByteArray)

internal class FragmentResult(val id: Long, val capture_id: Long, val start_offset: Int, val end_offset: Int)

internal class LastIdsResult(val captureId: Long, val embeddingId: Long, val lastSeenAt: Long)

@Dao
internal abstract class CaptureDao {
    @Insert
    abstract suspend fun insertCapture(capture: CaptureEntity): Long

    @Insert
    abstract suspend fun insertChunks(chunks: List<ChunkEntity>)

    @Transaction
    open suspend fun insert(capture: CaptureEntity, chunks: (Long) -> List<ChunkEntity>): Long {
        val id = insertCapture(capture)
        insertChunks(chunks(id))
        return id
    }

    @Transaction
    open suspend fun insertAll(items: List<Pair<CaptureEntity, (Long) -> List<ChunkEntity>>>): List<Long> =
        items.map { (capture, chunks) ->
            val id = insertCapture(capture)
            insertChunks(chunks(id))
            id
        }

    @Query("UPDATE capture SET last_seen_at = :seenAt, seen_count = seen_count + 1 WHERE id = :id")
    abstract suspend fun touch(id: Long, seenAt: Long): Int

    @Query(
        "SELECT id, simhash, first_seen_at, last_seen_at FROM capture WHERE package_name = :pkg ORDER BY last_seen_at DESC LIMIT :limit",
    )
    abstract suspend fun recentHashes(pkg: String, limit: Int): List<HashRow>

    @Query("SELECT text FROM capture WHERE package_name = :pkg ORDER BY last_seen_at DESC LIMIT :limit")
    abstract suspend fun recentTexts(pkg: String, limit: Int): List<String>

    @Query("SELECT * FROM capture WHERE id = :id")
    abstract suspend fun get(id: Long): CaptureEntity?

    @Query("SELECT * FROM capture WHERE id IN (:ids)")
    abstract suspend fun getAll(ids: List<Long>): List<CaptureEntity>

    @Query(
        """
        SELECT e.id, e.capture_id, k.start_offset, k.end_offset
        FROM embedding e JOIN chunk k ON k.id = e.chunk_id
        WHERE e.id IN (:embeddingIds)
        """,
    )
    abstract suspend fun fragments(embeddingIds: List<Long>): List<FragmentResult>

    /** Three lookups at the end of a primary key or of idx_capture_last_seen: no scan. */
    @Query(
        """
        SELECT (SELECT COALESCE(MAX(id), 0) FROM capture) AS captureId,
               (SELECT COALESCE(MAX(id), 0) FROM embedding) AS embeddingId,
               (SELECT COALESCE(MAX(last_seen_at), 0) FROM capture) AS lastSeenAt
        """,
    )
    abstract suspend fun lastIds(): LastIdsResult

    @Query(
        """
        SELECT id, first_seen_at, last_seen_at, seen_count, package_name, window_title, url,
               substr(text, 1, :previewChars) AS preview, text_source
        FROM capture
        WHERE (:pkg IS NULL OR package_name = :pkg)
        ORDER BY last_seen_at DESC, id DESC
        LIMIT :limit
        """,
    )
    abstract suspend fun firstPage(pkg: String?, limit: Int, previewChars: Int): List<SummaryRow>

    // Row values: the order (last_seen_at, id) is total, so a page never skips a capture seen at the
    // same millisecond as the last one of the previous page.
    @Query(
        """
        SELECT id, first_seen_at, last_seen_at, seen_count, package_name, window_title, url,
               substr(text, 1, :previewChars) AS preview, text_source
        FROM capture
        WHERE (last_seen_at, id) < (:beforeAt, :beforeId) AND (:pkg IS NULL OR package_name = :pkg)
        ORDER BY last_seen_at DESC, id DESC
        LIMIT :limit
        """,
    )
    abstract suspend fun nextPage(
        beforeAt: Long,
        beforeId: Long,
        pkg: String?,
        limit: Int,
        previewChars: Int,
    ): List<SummaryRow>

    @Query("SELECT package_name FROM capture GROUP BY package_name ORDER BY MAX(last_seen_at) DESC")
    abstract suspend fun packages(): List<String>

    @Query("DELETE FROM capture WHERE id = :id")
    abstract suspend fun deleteOne(id: Long): Int

    @Query("DELETE FROM capture WHERE package_name = :pkg")
    abstract suspend fun deleteByPackageRows(pkg: String): Int

    @Query("DELETE FROM capture WHERE first_seen_at <= :to AND last_seen_at >= :from")
    abstract suspend fun deleteByRangeRows(from: Long, to: Long): Int

    @Query(
        "INSERT INTO meta(key, value) VALUES ('$INDEX_GENERATION', '1') " +
            "ON CONFLICT(key) DO UPDATE SET value = CAST(value AS INTEGER) + 1",
    )
    abstract suspend fun bumpGeneration()

    /** A deletion and the generation increment, in one transaction. */
    @Transaction
    open suspend fun deleting(delete: suspend () -> Int) {
        if (delete() > 0) bumpGeneration()
    }

    @Query("SELECT count(*) AS count, min(first_seen_at) AS oldest FROM capture")
    abstract suspend fun stats(): StatsRow

    @RawQuery
    abstract suspend fun pragmaLong(query: SupportSQLiteQuery): Long

    @RawQuery
    abstract suspend fun lexical(query: SupportSQLiteQuery): List<LexicalResult>
}

@Dao
internal abstract class VectorDao {
    @Query(
        """
        SELECT k.id, k.capture_id, k.start_offset, k.end_offset, k.attempts, c.window_title, c.text
        FROM chunk k JOIN capture c ON c.id = k.capture_id
        WHERE k.state = 0
        ORDER BY k.id DESC
        LIMIT :limit
        """,
    )
    abstract suspend fun pending(limit: Int): List<PendingRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertEmbeddings(rows: List<EmbeddingEntity>)

    @Query("UPDATE chunk SET state = 1 WHERE id IN (:chunkIds)")
    abstract suspend fun markEmbedded(chunkIds: List<Long>)

    /**
     * Saves the rows of the model of meta.model_id only (all of them before the first reset): a batch
     * computed with a model that was replaced meanwhile is dropped, its chunks stay pending. The number
     * of rows saved.
     */
    @Transaction
    open suspend fun save(rows: List<EmbeddingEntity>): Int {
        val current = modelId()
        val kept = if (current == null) rows else rows.filter { it.modelId == current }
        if (kept.isEmpty()) return 0
        insertEmbeddings(kept)
        markEmbedded(kept.map { it.chunkId })
        return kept.size
    }

    @Query(
        "UPDATE chunk SET attempts = attempts + 1, state = CASE WHEN attempts + 1 >= :maxAttempts THEN 2 ELSE state END WHERE id = :id",
    )
    abstract suspend fun markFailed(id: Long, maxAttempts: Int)

    @Query(
        """
        SELECT e.id, e.capture_id, c.first_seen_at, c.last_seen_at, c.package_name, e.vec_bin, e.vec_i8
        FROM embedding e JOIN capture c ON c.id = e.capture_id
        WHERE e.id > :after
        ORDER BY e.id
        LIMIT :limit
        """,
    )
    abstract suspend fun binaryAfter(after: Long, limit: Int): List<BinaryResult>

    @Query("SELECT id, capture_id, vec_i8 FROM embedding WHERE id IN (:ids)")
    abstract suspend fun int8(ids: List<Long>): List<Int8Result>

    @Query("SELECT count(*) FROM chunk WHERE state = 0")
    abstract suspend fun pendingCount(): Int

    @Query("DELETE FROM embedding")
    abstract suspend fun deleteEmbeddings()

    @Query("UPDATE chunk SET state = 0, attempts = 0")
    abstract suspend fun resetChunks()

    @Query(
        "INSERT INTO meta(key, value) VALUES ('$MODEL_ID', :modelId) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
    )
    abstract suspend fun setModelId(modelId: String)

    @Query("SELECT CAST(value AS INTEGER) FROM meta WHERE key = '$MODEL_ID'")
    abstract suspend fun modelId(): Int?

    @Query("SELECT value FROM meta WHERE key = '$INT8_SCALE'")
    abstract suspend fun int8Scale(): String?

    @Query(
        "INSERT INTO meta(key, value) VALUES ('$INT8_SCALE', :scale) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
    )
    abstract suspend fun setInt8Scale(scale: String)

    @Query(
        "INSERT INTO meta(key, value) VALUES ('$INDEX_GENERATION', '1') " +
            "ON CONFLICT(key) DO UPDATE SET value = CAST(value AS INTEGER) + 1",
    )
    abstract suspend fun bumpGeneration()

    @Transaction
    open suspend fun reset(modelId: Int) {
        deleteEmbeddings()
        resetChunks()
        setModelId(modelId.toString())
        bumpGeneration()
    }

    @Query("SELECT CAST(value AS INTEGER) FROM meta WHERE key = '$INDEX_GENERATION'")
    abstract suspend fun generation(): Long?
}
