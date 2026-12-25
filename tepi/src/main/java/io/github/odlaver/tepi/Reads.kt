package io.github.odlaver.tepi

// What Tepi reads per permission
class Reads : Page() {
    override fun build() {
        header(getString(R.string.reads))
        note(getString(R.string.reads_intro))
        val never = group()
        row(never, getString(R.string.reads_never_title), getString(R.string.reads_never), icon = Icon.Shield)
        label(getString(R.string.reads_each))
        val g = group()
        for ((title, body, file) in listOf(
            Triple(R.string.perm_listener, R.string.reads_listener, "Listener.kt"),
            Triple(R.string.perm_access, R.string.reads_access, "Access.kt"),
            Triple(R.string.perm_overlay, R.string.reads_overlay, "Island.kt"),
            Triple(R.string.lyrics_online, R.string.reads_lyrics, "Lyrics.kt"),
            Triple(R.string.lock_lyrics, R.string.reads_lock, "LockLyrics.kt"),
            Triple(R.string.shelf, R.string.reads_shelf, "Shelf.kt"),
        )) row(g, getString(title), getString(body)) { web("$SRC/$file") }
        note(getString(R.string.reads_code))
    }

    private companion object {
        const val SRC = "https://github.com/odlaver/tepi-android/blob/main/app/src/main/java/io/github/odlaver/tepi"
    }
}
