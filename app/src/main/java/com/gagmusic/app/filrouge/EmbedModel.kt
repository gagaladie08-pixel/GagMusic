package com.gagmusic.app.filrouge

/** The two on-device models that can be compared. Only one is active at a time, each with its own index. */
enum class EmbedModel(
    val label: String,
    val sizeLabel: String,
    private val repo: String,
    val files: List<String>,
    val queryPrefix: String,
    val passagePrefix: String,
    /** How far under the best song a result may score and still belong to the thread. To be tuned on real songs. */
    val margin: Float,
) {
    E5_SMALL(
        "multilingual-e5-small", "environ 135 Mo", "Xenova/multilingual-e5-small",
        listOf("onnx/model_quantized.onnx", "tokenizer.json"),
        "query: ", "passage: ", 0.04f,
    ),
    GEMMA(
        "EmbeddingGemma 300M", "environ 330 Mo", "onnx-community/embeddinggemma-300m-ONNX",
        listOf("onnx/model_quantized.onnx", "onnx/model_quantized.onnx_data", "tokenizer.json"),
        "task: search result | query: ", "title: none | text: ", 0.10f,
    );

    fun url(file: String) = "https://huggingface.co/$repo/resolve/main/$file"
    val folder: String get() = name.lowercase(java.util.Locale.ROOT)
}
