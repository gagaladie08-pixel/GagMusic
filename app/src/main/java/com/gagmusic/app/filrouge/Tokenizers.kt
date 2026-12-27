package com.gagmusic.app.filrouge

import android.util.JsonReader
import android.util.JsonToken
import java.io.File
import java.text.Normalizer

interface TextTokenizer {
    /** Token ids with the start and end markers, never longer than [maxLength]. */
    fun encode(text: String, maxLength: Int = 512): LongArray
}

private const val SPACE = '\u2581'

private fun clean(text: String): String = text.replace(Regex("[\\s\\p{Cc}]+"), " ").trim()

private fun codePoints(text: String): List<String> {
    val out = ArrayList<String>(text.length)
    var i = 0
    while (i < text.length) {
        val n = Character.charCount(text.codePointAt(i))
        out += text.substring(i, i + n)
        i += n
    }
    return out
}

private fun wrap(body: List<Int>, start: Int, end: Int, maxLength: Int): LongArray {
    val kept = body.take(maxLength - 2)
    return LongArray(kept.size + 2) { i -> (if (i == 0) start else if (i == kept.size + 1) end else kept[i - 1]).toLong() }
}

/** SentencePiece unigram, as used by XLM-Roberta (e5): the best-scoring split of each word. */
class UnigramTokenizer(
    private val ids: Map<String, Int>,
    private val scores: FloatArray,
    private val unknown: Int,
    private val start: Int,
    private val end: Int,
) : TextTokenizer {
    private val longest = ids.keys.maxOfOrNull { it.length } ?: 1
    private val unknownScore = (scores.minOrNull() ?: 0f) - 10f

    override fun encode(text: String, maxLength: Int): LongArray {
        val out = ArrayList<Int>()
        val normalized = clean(Normalizer.normalize(text, Normalizer.Form.NFKC))
        for (word in normalized.split(' ')) {
            if (word.isEmpty()) continue
            segment(SPACE + word, out)
            if (out.size >= maxLength) break
        }
        return wrap(out, start, end, maxLength)
    }

    private fun segment(word: String, out: MutableList<Int>) {
        val n = word.length
        val best = FloatArray(n + 1) { Float.NEGATIVE_INFINITY }
        val from = IntArray(n + 1)
        val token = IntArray(n + 1)
        best[0] = 0f
        for (i in 0 until n) {
            if (best[i] == Float.NEGATIVE_INFINITY) continue
            val step = Character.charCount(word.codePointAt(i))
            var single = false
            var j = i + 1
            while (j <= minOf(n, i + longest)) {
                val id = ids[word.substring(i, j)]
                if (id != null) {
                    if (j == i + step) single = true
                    val score = best[i] + scores[id]
                    if (score > best[j]) { best[j] = score; from[j] = i; token[j] = id }
                }
                j++
            }
            if (!single) {
                val score = best[i] + unknownScore
                if (score > best[i + step]) { best[i + step] = score; from[i + step] = i; token[i + step] = unknown }
            }
        }
        val path = ArrayList<Int>()
        var at = n
        while (at > 0) { path += token[at]; at = from[at] }
        // Consecutive unknown characters count as one unknown token.
        for (k in path.indices.reversed()) if (path[k] != unknown || out.lastOrNull() != unknown) out += path[k]
    }
}

/** BPE with byte fallback, as used by EmbeddingGemma. */
class BpeTokenizer(
    private val vocab: Map<String, Int>,
    private val ranks: Map<String, Int>,
    private val unknown: Int,
    private val start: Int,
    private val end: Int,
) : TextTokenizer {
    override fun encode(text: String, maxLength: Int): LongArray {
        val prepared = clean(text).replace(' ', SPACE)
        val out = ArrayList<Int>()
        var from = 0
        while (from < prepared.length && out.size < maxLength) {
            var to = from
            while (to < prepared.length && prepared[to] == SPACE) to++
            while (to < prepared.length && prepared[to] != SPACE) to++
            merge(prepared.substring(from, to), out)
            from = to
        }
        return wrap(out, start, end, maxLength)
    }

    private fun merge(chunk: String, out: MutableList<Int>) {
        val parts = ArrayList<String>()
        for (symbol in codePoints(chunk)) {
            if (symbol in vocab) parts += symbol
            else for (byte in symbol.toByteArray(Charsets.UTF_8)) parts += "<0x%02X>".format(byte.toInt() and 0xFF)
        }
        while (parts.size > 1) {
            var best = Int.MAX_VALUE
            var at = -1
            for (i in 0 until parts.size - 1) {
                val rank = ranks[parts[i] + " " + parts[i + 1]] ?: continue
                if (rank < best) { best = rank; at = i }
            }
            if (at < 0) break
            parts[at] = parts[at] + parts[at + 1]
            parts.removeAt(at + 1)
        }
        for (part in parts) out += vocab[part] ?: unknown
    }
}

/** Streams a Hugging Face tokenizer.json: these files are too large to load as one JSON tree. */
object TokenizerLoader {
    fun load(model: EmbedModel, file: File): TextTokenizer {
        val vocab = HashMap<String, Int>(350_000)
        val scores = ArrayList<Float>()
        val ranks = HashMap<String, Int>()
        val added = HashMap<String, Int>()
        var unknownId = 3
        var unknownToken: String? = null
        JsonReader(file.bufferedReader()).use { reader ->
            reader.beginObject()
            while (reader.hasNext()) when (reader.nextName()) {
                "added_tokens" -> {
                    reader.beginArray()
                    while (reader.hasNext()) {
                        var id = -1
                        var content = ""
                        reader.beginObject()
                        while (reader.hasNext()) when (reader.nextName()) {
                            "id" -> id = reader.nextInt()
                            "content" -> content = reader.nextString()
                            else -> reader.skipValue()
                        }
                        reader.endObject()
                        added[content] = id
                    }
                    reader.endArray()
                }
                "model" -> {
                    reader.beginObject()
                    while (reader.hasNext()) when (reader.nextName()) {
                        "unk_id" -> if (reader.peek() == JsonToken.NULL) reader.nextNull() else unknownId = reader.nextInt()
                        "unk_token" -> if (reader.peek() == JsonToken.NULL) reader.nextNull() else unknownToken = reader.nextString()
                        "vocab" -> if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                            reader.beginArray()
                            while (reader.hasNext()) {
                                reader.beginArray()
                                vocab[reader.nextString()] = scores.size
                                scores += reader.nextDouble().toFloat()
                                reader.endArray()
                            }
                            reader.endArray()
                        } else {
                            reader.beginObject()
                            while (reader.hasNext()) vocab[reader.nextName()] = reader.nextInt()
                            reader.endObject()
                        }
                        "merges" -> {
                            reader.beginArray()
                            while (reader.hasNext()) {
                                // Older files write "a b", newer ones ["a","b"].
                                val pair = if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                                    reader.beginArray()
                                    val joined = reader.nextString() + " " + reader.nextString()
                                    reader.endArray()
                                    joined
                                } else reader.nextString()
                                ranks[pair] = ranks.size
                            }
                            reader.endArray()
                        }
                        else -> reader.skipValue()
                    }
                    reader.endObject()
                }
                else -> reader.skipValue()
            }
            reader.endObject()
        }
        return when (model) {
            EmbedModel.E5_SMALL -> UnigramTokenizer(vocab, scores.toFloatArray(), unknownId, added["<s>"] ?: 0, added["</s>"] ?: 2)
            EmbedModel.GEMMA -> BpeTokenizer(vocab, ranks, unknownToken?.let { vocab[it] ?: added[it] } ?: unknownId, added["<bos>"] ?: 2, added["<eos>"] ?: 1)
        }
    }
}
