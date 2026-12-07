package com.gagmusic.app.playback

import java.util.UUID

/**
 * The queue, without audio.
 *
 * Needed for two reasons that have nothing to do with the phone: the queue's gestures and
 * its new visuals have to be tried somewhere without a music library (the web preview, a
 * fresh install, a reviewer's emulator), and the automated tests need deterministic
 * navigation that does not depend on a real decoder. It is strictly additive: the Media3
 * player remains the only source of sound, and this one is only selected when the user
 * turns on "Mode démo" or when the player could not start.
 *
 * It lives for the whole process, so rotating the screen or leaving a screen and coming
 * back keeps the same queue and the same position — which is also what the real service
 * does.
 */
/** What a queue rebuild produced: the visible queue, and a token for the player screen. */
data class PlaybackStart(val ui: com.gagmusic.app.PlaybackUi, val token: String)

class SandboxPlayer {
    private var items: List<String> = emptyList()
    private var index: Int = 0
    private var playing = false
    private var shuffle = false
    private var repeatMode = 0
    /** Clock reference: playback position is `base + elapsed` while playing. */
    private var basePosition: Long = 0
    private var startedAt: Long = 0
    private var durations: Map<String, Long> = emptyMap()
    private var token = UUID.randomUUID().toString()

    data class Snapshot(
        val items: List<String>, val index: Int, val positionMs: Long, val durationMs: Long,
        val playing: Boolean, val shuffle: Boolean, val repeatMode: Int, val token: String,
    )

    fun setDurations(known: Map<String, Long>) { durations = known }

    fun snapshot(): Snapshot {
        val id = items.getOrNull(index)
        val duration = id?.let { durations[it] } ?: 0L
        val raw = basePosition + if (playing) System.currentTimeMillis() - startedAt else 0
        val position = if (duration > 0) raw.coerceIn(0, duration) else raw.coerceAtLeast(0)
        return Snapshot(items, index, position, duration, playing, shuffle, repeatMode, token)
    }

    private fun tick() {
        // Fold the elapsed time into the base so pausing never loses or gains milliseconds.
        basePosition = snapshot().positionMs
        startedAt = System.currentTimeMillis()
        token = UUID.randomUUID().toString()
    }

    /** Advances automatically when the current track reaches its end. */
    fun poll() {
        val s = snapshot()
        if (playing && s.durationMs > 0 && s.positionMs >= s.durationMs) {
            if (repeatMode == REPEAT_ONE) seek(0) else if (index < items.lastIndex) jump(index + 1, 0) else if (repeatMode == REPEAT_ALL) jump(0, 0) else { tick(); playing = false }
        }
    }

    fun play(ids: List<String>, startAt: Int = 0) {
        items = ids.distinct()
        index = startAt.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        basePosition = 0; startedAt = System.currentTimeMillis(); playing = items.isNotEmpty(); token = UUID.randomUUID().toString()
    }

    fun append(ids: List<String>, at: Int) {
        if (items.isEmpty()) return play(ids, 0)
        val position = at.coerceIn(0, items.size)
        items = items.toMutableList().also { list -> list.addAll(position, ids) }
        token = UUID.randomUUID().toString()
    }

    fun move(from: Int, to: Int) {
        if (from !in items.indices || to !in items.indices || from == to) return
        val current = items.getOrNull(index)
        items = items.toMutableList().also { it.add(to, it.removeAt(from)) }
        // The playing row follows its own track, exactly like Media3's moveMediaItem.
        index = items.indexOf(current).coerceAtLeast(0)
        token = UUID.randomUUID().toString()
    }

    fun remove(at: Int) {
        if (at !in items.indices) return
        val wasCurrent = at == index
        items = items.toMutableList().also { it.removeAt(at) }
        if (wasCurrent) { index = index.coerceAtMost((items.size - 1).coerceAtLeast(0)); basePosition = 0; startedAt = System.currentTimeMillis() }
        else if (at < index) index -= 1
        if (items.isEmpty()) playing = false
        token = UUID.randomUUID().toString()
    }

    fun jump(newIndex: Int, positionMs: Long = 0) {
        if (newIndex !in items.indices) return
        index = newIndex; basePosition = positionMs; startedAt = System.currentTimeMillis()
        playing = true; token = UUID.randomUUID().toString()
    }

    fun seek(positionMs: Long) { basePosition = positionMs.coerceAtLeast(0); startedAt = System.currentTimeMillis(); token = UUID.randomUUID().toString() }
    fun toggle() { tick(); playing = !playing }
    fun next() { if (index < items.lastIndex) jump(index + 1) else seek(0) }
    fun previous() { if (basePosition > 3_000 || index == 0) seek(0) else jump(index - 1) }
    fun setShuffle(on: Boolean) { shuffle = on; token = UUID.randomUUID().toString() }
    fun setRepeat(mode: Int) { repeatMode = mode; token = UUID.randomUUID().toString() }
    fun stop() { items = emptyList(); index = 0; playing = false; basePosition = 0; token = UUID.randomUUID().toString() }
    fun clear() = stop()

    companion object {
        const val REPEAT_OFF = 0
        const val REPEAT_ONE = 1
        const val REPEAT_ALL = 2
    }
}
