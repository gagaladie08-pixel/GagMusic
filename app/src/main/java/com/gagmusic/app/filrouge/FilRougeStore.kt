package com.gagmusic.app.filrouge

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer

data class Passage(val text: String, val vector: FloatArray)

/** A database of its own: the main one keeps its version, so branches without Fil Rouge still open it. */
class FilRougeStore(context: Context, name: String = "FilRouge.db") : SQLiteOpenHelper(context, name, null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE analyses (model TEXT NOT NULL, track TEXT NOT NULL, hash TEXT NOT NULL, PRIMARY KEY(model,track))")
        db.execSQL("CREATE TABLE passages (model TEXT NOT NULL, track TEXT NOT NULL, idx INTEGER NOT NULL, text TEXT NOT NULL, vector BLOB NOT NULL, PRIMARY KEY(model,track,idx))")
        db.execSQL("CREATE TABLE threads (id TEXT PRIMARY KEY, name TEXT NOT NULL, theme TEXT NOT NULL, model TEXT NOT NULL, tracks TEXT NOT NULL, created INTEGER NOT NULL, listened INTEGER NOT NULL, kept INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    /** Track id to lyrics hash, for everything this model has already read. */
    fun analyzed(model: EmbedModel): Map<String, String> = readableDatabase
        .rawQuery("SELECT track,hash FROM analyses WHERE model=?", arrayOf(model.name)).use { c ->
            HashMap<String, String>().apply { while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
        }

    fun save(model: EmbedModel, track: String, hash: String, passages: List<Passage>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("passages", "model=? AND track=?", arrayOf(model.name, track))
            passages.forEachIndexed { index, passage ->
                val bytes = ByteBuffer.allocate(passage.vector.size * 4)
                bytes.asFloatBuffer().put(passage.vector)
                db.insert("passages", null, ContentValues().apply {
                    put("model", model.name); put("track", track); put("idx", index)
                    put("text", passage.text); put("vector", bytes.array())
                })
            }
            db.insertWithOnConflict("analyses", null, ContentValues().apply {
                put("model", model.name); put("track", track); put("hash", hash)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun forEachPassage(model: EmbedModel, track: String? = null, action: (String, Passage) -> Unit) {
        val where = "model=?" + if (track != null) " AND track=?" else ""
        val arguments = listOfNotNull(model.name, track).toTypedArray()
        readableDatabase.rawQuery("SELECT track,text,vector FROM passages WHERE $where ORDER BY track,idx", arguments).use { c ->
            while (c.moveToNext()) {
                val floats = ByteBuffer.wrap(c.getBlob(2)).asFloatBuffer()
                action(c.getString(0), Passage(c.getString(1), FloatArray(floats.remaining()).also { floats.get(it) }))
            }
        }
    }

    fun forget(model: EmbedModel) {
        writableDatabase.delete("passages", "model=?", arrayOf(model.name))
        writableDatabase.delete("analyses", "model=?", arrayOf(model.name))
    }

    fun threads(): List<FilThread> = readableDatabase
        .rawQuery("SELECT id,name,theme,model,tracks,created,listened,kept FROM threads ORDER BY created DESC", null).use { c ->
            val out = ArrayList<FilThread>()
            while (c.moveToNext()) {
                val array = JSONArray(c.getString(4))
                val tracks = (0 until array.length()).map { i ->
                    array.getJSONObject(i).let { ThreadTrack(it.getString("id"), it.getString("excerpt"), it.getDouble("score").toFloat()) }
                }
                val model = EmbedModel.entries.firstOrNull { it.name == c.getString(3) } ?: EmbedModel.E5_SMALL
                out += FilThread(c.getString(0), c.getString(1), c.getString(2), model, tracks, c.getLong(5), c.getLong(6), c.getInt(7) == 1)
            }
            out
        }

    fun saveThread(thread: FilThread) {
        val tracks = JSONArray()
        thread.tracks.forEach { tracks.put(JSONObject().put("id", it.trackId).put("excerpt", it.excerpt).put("score", it.score.toDouble())) }
        writableDatabase.insertWithOnConflict("threads", null, ContentValues().apply {
            put("id", thread.id); put("name", thread.name); put("theme", thread.theme); put("model", thread.model.name)
            put("tracks", tracks.toString()); put("created", thread.createdAt); put("listened", thread.listenedAt); put("kept", if (thread.kept) 1 else 0)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteThread(id: String) { writableDatabase.delete("threads", "id=?", arrayOf(id)) }
}
