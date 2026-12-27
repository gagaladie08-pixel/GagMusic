package com.gagmusic.app.filrouge

/** The two on-device models that can be compared. Only one is active at a time, each with its own index. */
enum class EmbedModel(
    val label: String,
    val sizeLabel: String,
    private val repo: String,
    /** Pinned, so that an update of the repository cannot change what phones download. */
    val revision: String,
    val files: List<String>,
    val queryPrefix: String,
    val passagePrefix: String,
    /** How far under the best song a result may score and still belong to the thread. To be tuned on real songs. */
    val margin: Float,
) {
    E5_SMALL(
        "multilingual-e5-small", "environ 135 Mo", "Xenova/multilingual-e5-small", "761b726dd34fb83930e26aab4e9ac3899aa1fa78",
        listOf("onnx/model_quantized.onnx", "tokenizer.json"),
        "query: ", "passage: ", 0.04f,
    ),
    GEMMA(
        "EmbeddingGemma 300M", "environ 330 Mo", "onnx-community/embeddinggemma-300m-ONNX", "5090578d9565bb06545b4552f76e6bc2c93e4a66",
        listOf("onnx/model_quantized.onnx", "onnx/model_quantized.onnx_data", "tokenizer.json"),
        "task: search result | query: ", "title: none | text: ", 0.10f,
    );

    fun url(file: String) = "https://huggingface.co/$repo/resolve/$revision/$file"
    val folder: String get() = name.lowercase(java.util.Locale.ROOT)
}
