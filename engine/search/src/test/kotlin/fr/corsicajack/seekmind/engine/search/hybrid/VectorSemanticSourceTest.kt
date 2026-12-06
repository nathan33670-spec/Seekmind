package fr.corsicajack.seekmind.engine.search.hybrid

import com.google.common.truth.Truth.assertThat
import fr.corsicajack.seekmind.core.model.config.EmbeddingConfig
import fr.corsicajack.seekmind.core.model.config.SearchConfig
import fr.corsicajack.seekmind.core.model.port.EmbeddingEngine
import fr.corsicajack.seekmind.core.model.port.EmbeddingEngineProvider
import fr.corsicajack.seekmind.core.testing.TestVectors
import fr.corsicajack.seekmind.engine.embedding.codec.VectorCodec
import fr.corsicajack.seekmind.engine.search.vector.FakeVectorStore
import fr.corsicajack.seekmind.engine.search.vector.VectorIndex
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** The semantic branch and the model of the stored vectors (docs/specs/embeddings.md §7, ADR-0013). */
class VectorSemanticSourceTest {
    private val codec = VectorCodec(EmbeddingConfig().int8Scale)
    private val store = FakeVectorStore(codec)
    private var stored: Int? = ACTIVE

    private object Engines : EmbeddingEngineProvider {
        override suspend fun <T> use(block: suspend (EmbeddingEngine) -> T): T = block(Engine)
    }

    private object Engine : EmbeddingEngine {
        override val modelId = ACTIVE
        override val dimensions = TestVectors.DIMENSIONS

        override suspend fun embedPassages(texts: List<String>) = texts.map { TestVectors.unit(1) }

        override suspend fun embedQuery(text: String) = TestVectors.unit(1)

        override fun close() = Unit
    }

    private fun TestScope.source() = VectorSemanticSource(
        Engines,
        VectorIndex(store, SearchConfig(), codec, StandardTestDispatcher(testScheduler)),
        storedModelId = { stored },
    )

    @Test
    fun vectorsOfTheActiveModelAreSearched() = runTest {
        store.add(10, TestVectors.unit(2))
        assertThat(source().hasVectors()).isTrue()
    }

    @Test
    fun vectorsOfAnotherModelAreNeverSearched() = runTest {
        // After an update that changed the bundled model, until the vectors are computed again.
        store.add(10, TestVectors.unit(2))
        stored = 1
        assertThat(source().hasVectors()).isFalse()
    }

    @Test
    fun noVectorNoSearch() = runTest {
        assertThat(source().hasVectors()).isFalse()
    }

    private companion object {
        const val ACTIVE = 3
    }
}
