package io.github.odlaver.tepi

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import java.io.FileInputStream

// One file between phone and laptop
class Move(val key: String, val name: String, val size: Long, val sending: Boolean, val peer: String) {
    // Paused: the laptop still offers it
    enum class State { Queued, Running, Paused, Failed }

    @Volatile var state = State.Queued
    @Volatile var sent = 0L
    @Volatile var stop = false

    // Reason text, once failed
    @Volatile var why = 0

    // Null when it cannot start over
    @Volatile var again: (() -> Unit)? = null
    var end: () -> Unit = {}

    // Bar position, eased while drawing
    var drawn = 0f

    val busy get() = state == State.Queued || state == State.Running
    val frac get() = if (size <= 0) 0f else (sent.toFloat() / size).coerceIn(0f, 1f)
}

// Files on their way, main thread
class Transfers(private val changed: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())

    @Volatile var list: List<Move> = emptyList()
        private set

    val current get() = list.firstOrNull { it.state == Move.State.Running } ?: list.firstOrNull { it.busy }

    fun of(key: String) = list.firstOrNull { it.key == key }

    fun add(m: Move) = swap { l -> l.filterNot { it.key == m.key } + m }

    fun set(m: Move, to: Move.State, why: Int = 0) {
        if (to != Move.State.Running) m.sent = 0
        m.why = why
        m.state = to
        swap { it }
    }

    // Done, cancelled, or dismissed
    fun drop(m: Move) {
        val idle = m.state != Move.State.Running
        m.stop = true
        // A running worker lets go itself
        if (idle) m.end()
        swap { l -> l.filterNot { it === m } }
    }

    private fun swap(edit: (List<Move>) -> List<Move>) { main.post { list = edit(list); changed() } }
}

// Open file; survives its sender's grant
class Parcel(val name: String, val size: Long, val mime: String, val uri: Uri?, private val fd: ParcelFileDescriptor, val item: Long = 0L) {
    val repeats = seek(OsConstants.SEEK_CUR)

    fun stream(): FileInputStream {
        if (repeats) seek(OsConstants.SEEK_SET)
        return FileInputStream(fd.fileDescriptor)
    }

    fun close() { try { fd.close() } catch (_: Exception) { } }

    // Pipes cannot go back
    private fun seek(from: Int) = try { Os.lseek(fd.fileDescriptor, 0, from); true } catch (_: Exception) { false }
}
