package fr.corsicajack.seekmind.engine.embedding.catalog

import fr.corsicajack.seekmind.engine.embedding.ExpectedFile

/**
 * The digests a language pack must match before it is installed or activated (docs/specs/embeddings.md
 * §5.2), copied from `engine/embedding/model.lock.json`; `PackLockTest` fails when they drift apart.
 */
object PackLock {
    const val MODEL_FILE = "model.onnx"
    const val VOCABULARY_FILE = "vocab.bin"
    const val MANIFEST_FILE = "MODEL_MANIFEST.json"

    /** `fr`: the bundled model; also the files of the test pack of the automated tests. */
    val FR: Map<String, ExpectedFile> = mapOf(
        MODEL_FILE to ExpectedFile("4e785a189ecc85cb1f9efe59746eca690d67fe08eb38ae755f0782de103102d3", 37_646_632),
        VOCABULARY_FILE to ExpectedFile("0557a5c99733bee4feca5ab59e0b7d462c8d4c8f58aec83b5a67c724aa6ef496", 502_306),
    )

    val MULTI: Map<String, ExpectedFile> = mapOf(
        MODEL_FILE to ExpectedFile("c9391bd927dbf1aadedde96db8ad660034be110d04de4eb4ee6ec323d5dab618", 118_330_479),
        VOCABULARY_FILE to ExpectedFile("7ac81a2015fe21c833d36b44df0c066bd8e6f56b30055ae3eb318994f8b21dce", 4_081_365),
    )

    /** By catalogue id. */
    val byModel: Map<String, Map<String, ExpectedFile>> = mapOf("fr" to FR, "multi" to MULTI)
}
