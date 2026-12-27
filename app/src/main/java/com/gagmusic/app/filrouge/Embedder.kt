package com.gagmusic.app.filrouge

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.Closeable
import java.io.File
import java.nio.LongBuffer
import kotlin.math.sqrt

/** Runs one model on the phone and returns unit vectors, so that a dot product is a cosine similarity. */
class Embedder(val model: EmbedModel, directory: File) : Closeable {
    private val environment = OrtEnvironment.getEnvironment()
    private val tokenizer = TokenizerLoader.load(model, File(directory, "tokenizer.json"))
    private val session: OrtSession = environment.createSession(
        File(directory, model.files.first().substringAfterLast('/')).absolutePath,
        OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) },
    )

    fun query(text: String) = embed(model.queryPrefix + text)
    fun passage(text: String) = embed(model.passagePrefix + text)

    private fun embed(text: String): FloatArray {
        val ids = tokenizer.encode(text)
        val shape = longArrayOf(1, ids.size.toLong())
        val inputs = HashMap<String, OnnxTensor>()
        try {
            inputs["input_ids"] = OnnxTensor.createTensor(environment, LongBuffer.wrap(ids), shape)
            inputs["attention_mask"] = OnnxTensor.createTensor(environment, LongBuffer.wrap(LongArray(ids.size) { 1L }), shape)
            if ("token_type_ids" in session.inputNames) {
                inputs["token_type_ids"] = OnnxTensor.createTensor(environment, LongBuffer.wrap(LongArray(ids.size)), shape)
            }
            session.run(inputs).use { result ->
                val pooled = result.get("sentence_embedding").orElse(null) as OnnxTensor?
                if (pooled != null) {
                    val buffer = pooled.floatBuffer
                    return unit(FloatArray(buffer.remaining()).also { buffer.get(it) })
                }
                // e5: average the token vectors (there is no padding, every token counts).
                val hidden = result.get(0) as OnnxTensor
                val size = hidden.info.shape.last().toInt()
                val buffer = hidden.floatBuffer
                val sum = FloatArray(size)
                for (token in ids.indices) for (i in 0 until size) sum[i] += buffer.get()
                return unit(sum)
            }
        } finally {
            inputs.values.forEach { it.close() }
        }
    }

    private fun unit(vector: FloatArray): FloatArray {
        var total = 0f
        for (v in vector) total += v * v
        val norm = sqrt(total).coerceAtLeast(1e-9f)
        for (i in vector.indices) vector[i] /= norm
        return vector
    }

    override fun close() { session.close() }
}
