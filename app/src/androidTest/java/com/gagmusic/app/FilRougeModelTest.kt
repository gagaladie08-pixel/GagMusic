package com.gagmusic.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gagmusic.app.filrouge.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Downloads the real models: only runs when asked with -e filrouge models. */
@RunWith(AndroidJUnit4::class)
class FilRougeModelTest {
    @Test fun e5() = check(EmbedModel.E5_SMALL)
    @Test fun gemma() = check(EmbedModel.GEMMA)

    private fun check(model: EmbedModel) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("filrouge") == "models")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.filesDir, "test-${model.folder}").apply { mkdirs() }
        try {
            model.files.forEach { file ->
                OkHttpClient().newCall(Request.Builder().url(model.url(file.path)).build()).execute().use { response ->
                    assertTrue("${file.path} : ${response.code}", response.isSuccessful)
                    File(directory, file.name).outputStream().use { response.body!!.byteStream().copyTo(it) }
                }
                assertTrue("${file.name} : contenu inattendu", file.matches(File(directory, file.name)))
            }
            val reference = JSONObject(instrumentation.context.assets.open("filrouge_ids.json").bufferedReader().readText())
            val tokenizer = TokenizerLoader.load(model, File(directory, "tokenizer.json"))
            val texts = reference.getJSONArray("texts")
            val wrong = (0 until texts.length()).mapNotNull { i ->
                val expected = reference.getJSONArray(model.name).getJSONArray(i).let { a -> List(a.length()) { a.getLong(it) } }
                val got = tokenizer.encode(texts.getString(i)).toList()
                if (got == expected) null else "${texts.getString(i)}\n attendu $expected\n obtenu  $got"
            }
            assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
            Embedder(model, directory).use { engine ->
                val query = engine.query("une rupture amoureuse, la personne qu'on aime est partie")
                val sad = listOf(
                    "Since you left me I cry every night, our love is over",
                    "네가 떠난 뒤로 나는 매일 밤 울어, 우리 사랑은 끝났어",
                    "Desde que me dejaste lloro cada noche, nuestro amor terminó",
                )
                val party = "We're dancing all night, turn the music up, the party never stops"
                val off = dot(query, engine.passage(party))
                sad.forEach {
                    val score = dot(query, engine.passage(it))
                    android.util.Log.i("FilRouge", "${model.name} $score vs $off : $it")
                    assertTrue("$it : $score <= $off", score > off)
                }
            }
        } finally {
            directory.deleteRecursively()
        }
    }
}
