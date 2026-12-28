package com.gagmusic.app.playback

/**
 * The visible queue, as pure values so the tricky parts can be tested without a player.
 *
 * A queue holds media ids, and the same id can legitimately appear twice (a track added
 * on purpose, "lire ensuite" moving a row that was already further down). Compose needs a
 * key per row, and that key must survive a move: keying by index makes every row a new
 * item the moment its position changes, which kills the reorder animation and the row
 * state. The token keeps the id but adds which occurrence of it this row is.
 */
data class QueueEntry(val id: String, val token: String)

fun queueEntries(ids: List<String>): List<QueueEntry> {
    val seen = HashMap<String, Int>()
    return ids.map { id ->
        val occurrence = seen[id] ?: 0
        seen[id] = occurrence + 1
        QueueEntry(id, "$id#$occurrence")
    }
}

/** The queue after moving one row; used by the drag preview and by the tests. */
fun queueMove(ids: List<String>, from: Int, to: Int): List<String> {
    if (from !in ids.indices || to !in ids.indices || from == to) return ids
    val copy = ids.toMutableList()
    copy.add(to, copy.removeAt(from))
    return copy
}

/**
 * When each row is expected to start playing, in epoch milliseconds.
 *
 * The rows already played (and the one playing) have no start time; the row right after
 * the current one starts when the current track ends, and the following ones add up from
 * there. This is what turns an anonymous list into "this song comes at 23:47".
 *
 * @param durationsMs duration of every row, in the queue's order.
 * @param positionMs where the current track is right now.
 */
fun queueStartTimes(durationsMs: List<Long>, currentIndex: Int, positionMs: Long, nowMs: Long): List<Long?> {
    val result = MutableList<Long?>(durationsMs.size) { null }
    if (currentIndex !in durationsMs.indices) return result
    var time = nowMs + (durationsMs[currentIndex] - positionMs).coerceAtLeast(0)
    for (index in currentIndex + 1 until durationsMs.size) {
        result[index] = time
        time += durationsMs[index].coerceAtLeast(0)
    }
    return result
}

/**
 * Rows that repeat a track already kept in the queue.
 *
 * The row playing right now is never removed — losing the song you are listening to while
 * "cleaning duplicates" would be the worst possible outcome. For every other id the first
 * row wins, so the queue keeps its order.
 */
fun queueDuplicateIndices(ids: List<String>, currentIndex: Int): List<Int> {
    if (ids.isEmpty()) return emptyList()
    val keep = HashMap<String, Int>()
    if (currentIndex in ids.indices) keep[ids[currentIndex]] = currentIndex
    ids.forEachIndexed { index, id -> if (id !in keep) keep[id] = index }
    return ids.indices.filter { keep[ids[it]] != it }
}

/** Shuffle as a real order: the current row first, every other row mixed behind it. */
fun queueShuffledOrder(size: Int, currentIndex: Int, random: kotlin.random.Random = kotlin.random.Random): List<Int> =
    if (currentIndex !in 0 until size) (0 until size).shuffled(random)
    else listOf(currentIndex) + (0 until size).filter { it != currentIndex }.shuffled(random)

/** Back to the order before shuffle; rows added since then stay at the end. */
fun queueRestoredOrder(ids: List<String>, original: List<String>): List<Int> {
    val rank = HashMap<String, Int>()
    original.forEachIndexed { index, id -> rank.putIfAbsent(id, index) }
    return ids.indices.sortedBy { rank[ids[it]] ?: Int.MAX_VALUE }
}
