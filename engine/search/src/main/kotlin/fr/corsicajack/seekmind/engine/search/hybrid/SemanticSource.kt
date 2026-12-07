package fr.corsicajack.seekmind.engine.search.hybrid

import fr.corsicajack.seekmind.core.model.SearchFilters
import fr.corsicajack.seekmind.core.model.port.EmbeddingEngineProvider
import fr.corsicajack.seekmind.engine.search.vector.SemanticHit
import fr.corsicajack.seekmind.engine.search.vector.VectorIndex

/** The semantic branch of the hybrid search (docs/specs/recherche.md §6, §9). */
interface SemanticSource {
    /** False without an embedding engine: the search is keyword only, in a single emission. Cheap. */
    fun isConfigured(): Boolean

    /**
     * False before the first vector, and while the stored vectors are of another model than the active one
     * (docs/specs/embeddings.md §7). May load the index and the engine: called in the semantic branch, never
     * before the keyword results.
     */
    suspend fun hasVectors(): Boolean

    /** The vector of the query (`query: ` prefix added by the engine). */
    suspend fun queryVector(text: String): FloatArray

    suspend fun search(query: FloatArray, filters: SearchFilters): List<SemanticHit>
}

/**
 * [SemanticSource] on the active embedding engine and the in-memory vector index. [storedModelId] reads
 * `meta.model_id`, the model of the stored vectors: until they are computed again for the active model (after
 * an update that changes it, ADR-0013), the search is keyword only. Null: not checked (tests).
 */
class VectorSemanticSource(
    private val engines: EmbeddingEngineProvider?,
    private val index: VectorIndex,
    private val storedModelId: (suspend () -> Int?)? = null,
) : SemanticSource {
    override fun isConfigured(): Boolean = engines != null

    override suspend fun hasVectors(): Boolean {
        if (index.isEmpty()) return false
        val stored = storedModelId ?: return true
        val active = checkNotNull(engines) { "no embedding engine" }.use { it.modelId }
        return stored() == active
    }

    override suspend fun queryVector(text: String): FloatArray =
        checkNotNull(engines) { "no embedding engine" }.use { it.embedQuery(text) }

    override suspend fun search(query: FloatArray, filters: SearchFilters): List<SemanticHit> =
        index.search(query, filters)
}
