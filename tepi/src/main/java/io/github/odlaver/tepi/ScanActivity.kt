package io.github.odlaver.tepi

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

// QR from the island
class ScanActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) { finish(); return }
        if (!Scan.available(this)) {
            Toast.makeText(this, getString(R.string.qr_unavailable), Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        Scan.qr(this, { raw -> raw?.let { Listener.instance?.scanned(it) } }) { finish() }
    }
}
