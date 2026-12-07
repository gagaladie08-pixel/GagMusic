package com.gagmusic.app.ui

/**
 * Which remembered state belongs to which list screen.
 *
 * Every track list used to share one key, `"track_list"`: open a twelve-track album,
 * come back to the eight-hundred-track library, and the library was placed where the
 * album had been. The key has to follow the screen, not the component.
 *
 * A playlist is identified by its id and an artist's collection by the artist's id, so two
 * different playlists keep two different positions — and renaming one does not reset it.
 * Kept as a pure function so the mapping can be tested without composing anything.
 */
object ListScreenKeys {
    const val LIBRARY = "track_list"
    const val FAVORITES = "track_list:favorites"
    const val HISTORY = "track_list:history"
    const val HIDDEN = "track_list:hidden"
    const val ALBUM = "track_list:album"
    const val PLAYLIST = "track_list:playlist"
    const val ARTIST = "track_list:artist"

    /** A playlist by id: renaming it must not throw its scroll position away. */
    fun playlist(id: String): String = "$PLAYLIST:$id"

    /** An artist's own collection by artist id, not by the displayed name. */
    fun artist(id: String): String = "$ARTIST:$id"
}
