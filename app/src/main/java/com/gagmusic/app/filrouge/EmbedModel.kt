package com.gagmusic.app.filrouge

/** A file to download, with what it must contain: a damaged copy is never kept. */
data class ModelFile(val path: String, val size: Long, val sha256: String) {
    val name: String get() = path.substringAfterLast('/')

    fun matches(file: java.io.File): Boolean {
        if (file.length() != size) return false
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == sha256
    }
}

/** The two on-device models that can be compared. Only one is active at a time, each with its own index. */
enum class EmbedModel(
    val label: String,
    val sizeLabel: String,
    private val repo: String,
    /** Pinned, so that an update of the repository cannot change what phones download. */
    val revision: String,
    val files: List<ModelFile>,
    val queryPrefix: String,
    val passagePrefix: String,
    /** How far under the best song a result may score and still belong to the thread. To be tuned on real songs. */
    val margin: Float,
) {
    E5_SMALL(
        "multilingual-e5-small", "environ 135 Mo", "Xenova/multilingual-e5-small", "761b726dd34fb83930e26aab4e9ac3899aa1fa78",
        listOf(
            ModelFile("onnx/model_quantized.onnx", 118308185L, "f80102d3f2a1229f387d3c81909990d8945513e347b0eab049f7de3c6f98c193"),
            ModelFile("tokenizer.json", 17082730L, "0b44a9d7b51c3c62626640cda0e2c2f70fdacdc25bbbd68038369d14ebdf4c39"),
        ),
        "query: ", "passage: ", 0.04f,
    ),
    GEMMA(
        "EmbeddingGemma 300M", "environ 330 Mo", "onnx-community/embeddinggemma-300m-ONNX", "5090578d9565bb06545b4552f76e6bc2c93e4a66",
        listOf(
            ModelFile("onnx/model_quantized.onnx", 567874L, "172efde319fe1542dc41f31be6154910b05b78f7a861c265c4600eec906bd6d8"),
            ModelFile("onnx/model_quantized.onnx_data", 308890624L, "705626e28e4c23c82ade34566b4197d97f534c12275fa406dfb71e9937d388c0"),
            ModelFile("tokenizer.json", 20323312L, "4dda02faaf32bc91031dc8c88457ac272b00c1016cc679757d1c441b248b9c47"),
        ),
        "task: search result | query: ", "title: none | text: ", 0.10f,
    );

    fun url(file: String) = "https://huggingface.co/$repo/resolve/$revision/$file"
    val folder: String get() = name.lowercase(java.util.Locale.ROOT)
}
