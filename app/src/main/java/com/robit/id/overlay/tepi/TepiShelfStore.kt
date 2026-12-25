package com.robit.id.overlay.tepi

import android.os.Handler
import android.os.Looper
import java.util.UUID

/**
 * In-memory Shelf (Rak) store tracking incoming/outgoing files and shared items
 * with progress, Cancel (Batal), and Retry (Ulangi) actions synchronized to
 * the expanded island via TepiStateHub.shelf.
 */
object TepiShelfStore {
    private val main = Handler(Looper.getMainLooper())
    private val items = ArrayList<TepiShelfItem>()
    private val activeRunnables = HashMap<String, Runnable>()

    fun all(): List<TepiShelfItem> = synchronized(items) { items.toList() }

    fun addItem(title: String, subtitle: String = "", incoming: Boolean = true, initialProgress: Int = 0): TepiShelfItem {
        val item = TepiShelfItem(
            id = UUID.randomUUID().toString().take(8),
            title = title,
            subtitle = subtitle,
            incoming = incoming,
            progress = initialProgress.coerceIn(0, 100),
            status = if (initialProgress >= 100) TepiTransferStatus.COMPLETED else TepiTransferStatus.TRANSFERRING,
        )
        synchronized(items) {
            items.add(0, item)
            if (items.size > 12) items.removeAt(items.lastIndex)
        }
        publish()
        return item
    }

    fun updateProgress(id: String, progress: Int, status: TepiTransferStatus? = null) {
        synchronized(items) {
            val idx = items.indexOfFirst { it.id == id }
            if (idx < 0) return
            val cur = items[idx]
            val p = progress.coerceIn(0, 100)
            val nextStatus = status ?: if (p >= 100) TepiTransferStatus.COMPLETED else TepiTransferStatus.TRANSFERRING
            items[idx] = cur.copy(progress = p, status = nextStatus, updatedAt = System.currentTimeMillis())
        }
        publish()
    }

    fun cancel(id: String) {
        activeRunnables.remove(id)?.let { main.removeCallbacks(it) }
        synchronized(items) {
            val idx = items.indexOfFirst { it.id == id }
            if (idx < 0) return
            items[idx] = items[idx].copy(status = TepiTransferStatus.CANCELLED, updatedAt = System.currentTimeMillis())
        }
        publish()
    }

    fun retry(id: String) {
        val item = synchronized(items) {
            val idx = items.indexOfFirst { it.id == id }
            if (idx < 0) return
            val next = items[idx].copy(progress = 0, status = TepiTransferStatus.TRANSFERRING, updatedAt = System.currentTimeMillis())
            items[idx] = next
            next
        }
        publish()
        simulateProgress(item.id)
    }

    fun remove(id: String) {
        activeRunnables.remove(id)?.let { main.removeCallbacks(it) }
        synchronized(items) { items.removeAll { it.id == id } }
        publish()
    }

    fun clearCompleted() {
        synchronized(items) { items.removeAll { it.status == TepiTransferStatus.COMPLETED || it.status == TepiTransferStatus.CANCELLED } }
        publish()
    }

    fun enqueueDemoTransfer(title: String = "ROBIT_Catatan.pdf", incoming: Boolean = true) {
        val item = addItem(title, if (incoming) "Dari Laptop • 2.4 MB" else "Ke Laptop • 2.4 MB", incoming, 8)
        simulateProgress(item.id)
    }

    private fun simulateProgress(id: String) {
        activeRunnables.remove(id)?.let { main.removeCallbacks(it) }
        val r = object : Runnable {
            override fun run() {
                val cur = synchronized(items) { items.firstOrNull { it.id == id } } ?: run {
                    activeRunnables.remove(id)
                    return
                }
                if (cur.status != TepiTransferStatus.TRANSFERRING) {
                    activeRunnables.remove(id)
                    return
                }
                val next = (cur.progress + 14).coerceAtMost(100)
                updateProgress(id, next, if (next >= 100) TepiTransferStatus.COMPLETED else TepiTransferStatus.TRANSFERRING)
                if (next < 100) {
                    main.postDelayed(this, 650L)
                } else {
                    activeRunnables.remove(id)
                }
            }
        }
        activeRunnables[id] = r
        main.postDelayed(r, 650L)
    }

    private fun publish() {
        TepiStateHub.updateShelf(all())
    }
}
