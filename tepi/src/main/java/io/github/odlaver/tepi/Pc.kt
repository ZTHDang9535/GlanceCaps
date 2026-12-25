package io.github.odlaver.tepi

import android.annotation.TargetApi
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

// brief: key is whole; cut: detail isn't
class AgentAsk(val id: Int, val agent: String, val project: String, val tool: String, val key: String, val note: String, val detail: String, val flags: List<String>, val brief: Boolean, val cut: Boolean)
class AgentRun(val project: String, val state: String, val activity: String)

// Tepi on the laptop, over Wi-Fi
class Pc(private val context: Context, private val vault: Vault, private val prefs: Prefs, private val changed: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val rng = SecureRandom()
    // Guards the poll thread and its state
    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
    private val gate = Object()
    @Volatile private var on = false
    @Volatile private var epoch = 0
    private var thread: Thread? = null
    private var poll: HttpURLConnection? = null
    private var lit = false
    // One sender: pushes keep their order
    private val out = Executors.newSingleThreadExecutor()
    private val files = Executors.newSingleThreadExecutor()
    private val sending = Executors.newSingleThreadExecutor()
    private val iconsSent = HashSet<String>()
    // Offers by id|name|size; taken guards both
    private val taken = HashSet<String>()
    private val tries = HashMap<String, Int>()
    @Volatile private var lastLevel = -1
    @Volatile private var lastCharging = false

    @Volatile var asks: List<AgentAsk> = emptyList()
        private set
    @Volatile var runs: List<AgentRun> = emptyList()
        private set
    @Volatile var online = false
        private set

    // Files under way, both directions
    val moves = Transfers { changed() }

    // Laptop file in; null when failed
    var onFile: ((Move, Uri?) -> Unit)? = null

    // File sent; null when failed
    var onSent: ((Move, Parcel?) -> Unit)? = null

    val host get() = prefs.str("pc.host", "")
    val name get() = prefs.str("pc.name", "")
    val paired get() = vault.has("pc.key") && host.isNotEmpty()
    // Off with the master switch
    val linked get() = on && paired
    var sendNotifs: Boolean
        get() = prefs.bool("pc.notifs", true)
        set(v) = prefs.set("pc.notifs", v)
    var sendOtp: Boolean
        get() = prefs.bool("pc.otp", true)
        set(v) = prefs.set("pc.otp", v)

    private fun key() = vault.get("pc.key")?.let { Base64.decode(it, Base64.NO_WRAP) }

    // Same derivation as the laptop
    private fun derive(code: String): ByteArray {
        val spec = PBEKeySpec(code.replace("-", "").uppercase().toCharArray(), "tepi.phone.v1".toByteArray(), 60000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun sub(k: ByteArray, label: String): ByteArray {
        val m = Mac.getInstance("HmacSHA256")
        m.init(SecretKeySpec(k, "HmacSHA256"))
        return m.doFinal(label.toByteArray())
    }

    private fun mac(k: ByteArray, text: String): String {
        val m = Mac.getInstance("HmacSHA256")
        m.init(SecretKeySpec(sub(k, "mac"), "HmacSHA256"))
        return m.doFinal(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun seal(k: ByteArray, plain: String): String {
        val iv = ByteArray(16).also { rng.nextBytes(it) }
        val c = Cipher.getInstance("AES/CBC/PKCS5Padding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(sub(k, "enc"), "AES"), IvParameterSpec(iv))
        return Base64.encodeToString(iv + c.doFinal(plain.toByteArray()), Base64.NO_WRAP)
    }

    private fun open(k: ByteArray, text: String): String {
        val all = Base64.decode(text, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/CBC/PKCS5Padding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(sub(k, "enc"), "AES"), IvParameterSpec(all, 0, 16))
        return String(c.doFinal(all, 16, all.size - 16))
    }

    // Signed, sealed POST; null on any failure
    private fun call(k: ByteArray, host: String, path: String, body: JSONObject, timeout: Int = 8000, gen: Int = 0): JSONObject? {
        return try {
            val text = seal(k, body.toString())
            val time = System.currentTimeMillis().toString()
            val nonce = ByteArray(16).also { rng.nextBytes(it) }.joinToString("") { "%02x".format(it) }
            val c = URL("http://$host$path").openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 5000
            c.readTimeout = timeout
            c.doOutput = true
            c.setRequestProperty("X-Tepi-Time", time)
            c.setRequestProperty("X-Tepi-Nonce", nonce)
            c.setRequestProperty("X-Tepi-Mac", mac(k, "POST\n$path\n$time\n$nonce\n$text"))
            // Long poll only: stop() cuts it
            if (gen > 0) synchronized(gate) { if (gen != epoch) return null; poll = c }
            c.outputStream.use { it.write(text.toByteArray()) }
            try {
                // Stopped while connecting: nothing was cut
                if (gen > 0 && gen != epoch) return null
                if (c.responseCode != 200) return null
                val reply = c.inputStream.use { it.readBytes().toString(Charsets.US_ASCII) }
                val got = c.getHeaderField("X-Tepi-Mac") ?: return null
                if (!MessageDigest.isEqual(got.toByteArray(), mac(k, "reply\n$nonce\n$reply").toByteArray())) return null
                JSONObject(open(k, reply))
            } finally {
                c.disconnect()
            }
        } catch (_: Exception) { null }
    }

    // Same Wi-Fi only
    fun pair(hostPort: String, code: String): Boolean {
        val h = hostPort.trim()
        val ip = h.substringBefore(':')
        if (!isLan(ip)) return false
        val k = derive(code)
        val r = call(k, h, "/phone/pair", JSONObject().put("device", Build.MODEL)) ?: return false
        if (!r.optBoolean("ok")) return false
        vault.put("pc.key", Base64.encodeToString(k, Base64.NO_WRAP))
        prefs.set("pc.host", h)
        prefs.set("pc.name", r.optString("pc"))
        // The master switch starts it later
        if (prefs.enabled) start()
        return true
    }

    // Several laptop addresses: first that answers
    fun pairAny(hosts: List<String>, code: String): Boolean = hosts.any { pair(it, code) }

    // tepi://pair?a=ip:port,ip:port&c=CODE, private addresses only
    fun parseLink(raw: String?): Pair<List<String>, String>? {
        if (raw == null) return null
        val uri = try { Uri.parse(raw.trim()) } catch (_: Exception) { return null }
        if (uri.scheme != "tepi" || uri.host != "pair") return null
        val code = uri.getQueryParameter("c")?.trim()?.uppercase() ?: return null
        if (!Regex("^[A-Z0-9]{4}-?[A-Z0-9]{4}-?[A-Z0-9]{4}$").matches(code)) return null
        val hosts = (uri.getQueryParameter("a") ?: "").split(',').map { it.trim() }.filter { h ->
            val port = h.substringAfter(':', "").toIntOrNull()
            isLan(h.substringBefore(':')) && port != null && port in 1..65535
        }.take(3)
        return if (hosts.isEmpty()) null else hosts to code
    }

    fun forget() {
        stop()
        vault.put("pc.key", null)
        prefs.set("pc.host", "")
        prefs.set("pc.name", "")
        shareTarget(false)
        synchronized(iconsSent) { iconsSent.clear() }
        synchronized(taken) { taken.clear(); tries.clear() }
        asks = emptyList(); runs = emptyList()
        for (m in moves.list) moves.drop(m)
        main.post { changed() }
    }

    // "Send to laptop" only while paired
    private fun shareTarget(on: Boolean) {
        val state = if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        try {
            context.packageManager.setComponentEnabledSetting(ComponentName(context, SendActivity::class.java), state, PackageManager.DONT_KILL_APP)
        } catch (_: Exception) { }
    }

    fun start() {
        if (!paired) return
        synchronized(gate) {
            if (on) return
            on = true
            epoch++
            // A thread still leaving takes over
            if (thread == null) thread = Thread({ serve() }, "pc").apply { isDaemon = true; start() }
        }
        shareTarget(true)
    }

    fun stop() {
        synchronized(gate) {
            on = false
            epoch++
            online = false
            thread?.interrupt()
            // Closing a socket can block
            poll?.let { c -> Thread({ c.disconnect() }, "cut").start() }
            poll = null
        }
        asks = emptyList()
        runs = emptyList()
    }

    // Screen lit: poll now, skip any pause
    fun wake() {
        synchronized(gate) { lit = true; gate.notifyAll() }
    }

    // The one poll thread, across quick restarts
    private fun serve() {
        while (true) {
            val gen = synchronized(gate) {
                if (!on) { thread = null; return }
                // Left over from the last stop
                Thread.interrupted()
                epoch
            }
            try { loop(gen) } catch (_: InterruptedException) { }
        }
    }

    // True on change; old epochs never write
    private fun mark(gen: Int, up: Boolean): Boolean = synchronized(gate) {
        if (gen != epoch || online == up) false else { online = up; true }
    }

    private fun loop(gen: Int) {
        var since = -1
        var fails = 0
        while (gen == epoch) {
            // Nothing can be shown; let Wi-Fi sleep
            synchronized(gate) {
                while (gen == epoch && Power.idle(120_000L)) gate.wait()
                lit = false
            }
            val k = key()
            if (k == null) {
                synchronized(gate) { if (gen == epoch) { on = false; online = false } }
                return
            }
            val r = call(k, host, "/phone/events", JSONObject().put("since", since), 32000, gen)
            if (r == null) {
                fails++
                if (mark(gen, false)) main.post { changed() }
                // Laptop gone: its questions go too
                if (fails == 3) {
                    since = -1
                    main.post { if (gen == epoch && asks.isNotEmpty()) { asks = emptyList(); changed() } }
                }
                // Slower retries when saving power
                val pause = when { fails < 3 -> 3000L; Power.low(prefs) || !Power.screenOn -> 60_000L; else -> 15_000L }
                synchronized(gate) { if (gen == epoch && !lit) gate.wait(pause) }
                continue
            }
            if (gen != epoch) return
            // Back in reach: battery again
            if (mark(gen, true) && lastLevel >= 0) send(JSONObject().put("battery", JSONObject().put("level", lastLevel).put("charging", lastCharging)))
            fails = 0
            since = r.optInt("v", since)
            val s = r.optJSONObject("s") ?: JSONObject()
            val a = s.optJSONArray("approvals") ?: JSONArray()
            val newAsks = (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                val fl = o.optJSONArray("flags")
                val long = o.optBoolean("truncated")
                val short = o.optString("key")
                val full = o.optString("detail")
                // Before 2.6.6 laptops sent a summary
                val brief = !long && (o.has("cut") || full.isEmpty() || full == short)
                AgentAsk(o.optInt("id"), o.optString("agent"), o.optString("project"), o.optString("tool"), short, o.optString("note"),
                    full, if (fl == null) emptyList() else (0 until fl.length()).map { fl.optString(it) }, brief, o.optBoolean("cut", long))
            }
            val ss = s.optJSONArray("sessions") ?: JSONArray()
            val newRuns = (0 until ss.length()).map { i -> ss.getJSONObject(i).let { AgentRun(it.optString("project"), it.optString("state"), it.optString("activity")) } }
            main.post { if (gen == epoch) { asks = newAsks; runs = newRuns; changed() } }
            offers(r.optJSONArray("o") ?: JSONArray())
        }
    }

    // New offers start once, withdrawn ones go
    private fun offers(list: JSONArray) {
        val all = (0 until list.length()).map { list.getJSONObject(it) }.associateBy { "${it.optInt("id")}|${it.optString("name")}|${it.optLong("size")}" }
        val fresh = synchronized(taken) {
            taken.retainAll(all.keys)
            tries.keys.retainAll(all.keys)
            all.filterKeys { taken.add(it) }
        }
        for (m in moves.list) if (!m.sending && m.key !in all && m.state != Move.State.Failed) moves.drop(m)
        for ((offer, o) in fresh) {
            val id = o.optInt("id")
            val old = moves.of(offer)
            val m = old ?: Move(offer, o.optString("name").ifEmpty { "file" }, o.optLong("size"), false, name)
            m.again = { if (synchronized(taken) { tries.remove(offer); offer in taken }) queue(m, id) else moves.drop(m) }
            if (old == null) moves.add(m)
            queue(m, id)
        }
    }

    private fun queue(m: Move, id: Int) {
        moves.set(m, Move.State.Queued)
        files.execute { pull(m, id) }
    }

    // Up to three tries, one per answer
    private fun failed(m: Move) {
        // Cancelled here: the offer stays taken
        if (m.stop) return
        val last = synchronized(taken) {
            if (m.key !in taken) { moves.drop(m); return }
            val n = (tries[m.key] ?: 0) + 1
            tries[m.key] = n
            if (n < 3) taken.remove(m.key)
            n == 3
        }
        if (last) lost(m, R.string.move_cut) else moves.set(m, Move.State.Paused)
    }

    private fun lost(m: Move, why: Int) {
        moves.set(m, Move.State.Failed, why)
        main.post { onFile?.invoke(m, null) }
    }

    // seen: the whole request was on screen
    fun decide(id: Int, decision: String, seen: Boolean = false) {
        val body = JSONObject().put("id", id).put("decision", decision)
        if (seen) body.put("seen", "all")
        out.execute { key()?.let { call(it, host, "/phone/decide", body) } }
        asks = asks.filterNot { it.id == id }
        changed()
    }

    // Fire and forget; dropped while away
    private fun send(body: JSONObject) {
        if (!linked) return
        val gen = epoch
        out.execute { if (gen == epoch) key()?.let { call(it, host, "/phone/push", body) } }
    }

    // Every 5%, plug changes, low end
    fun battery(level: Int, charging: Boolean) {
        if (level < 0) return
        val moved = lastLevel < 0 || kotlin.math.abs(level - lastLevel) >= 5 || charging != lastCharging || (level <= 20 && level != lastLevel)
        lastLevel = level
        lastCharging = charging
        if (moved && online) send(JSONObject().put("battery", JSONObject().put("level", level).put("charging", charging)))
    }

    fun notif(key: String, pkg: String, app: String, title: String, text: String, icon: Bitmap?) {
        if (!linked || !sendNotifs || !online) return
        val n = JSONObject().put("key", key).put("pkg", pkg).put("app", app).put("title", title.take(120)).put("text", text.take(400))
        // App icon once per app
        if (icon != null && synchronized(iconsSent) { iconsSent.add(pkg) }) {
            val small = Bitmap.createScaledBitmap(icon, 64, 64, true)
            val png = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            n.put("icon", Base64.encodeToString(png, Base64.NO_WRAP))
        }
        send(JSONObject().put("notif", n))
    }

    fun removed(key: String) {
        if (linked && sendNotifs && online) send(JSONObject().put("removed", key))
    }

    fun otp(app: String, code: String) {
        if (linked && sendOtp) send(JSONObject().put("otp", JSONObject().put("app", app).put("code", code)))
    }

    // Phone to laptop, one file after another
    fun put(p: Parcel) {
        val m = Move("out:" + System.nanoTime(), p.name, p.size, true, name)
        m.end = { p.close() }
        if (p.repeats) m.again = { moves.set(m, Move.State.Queued); post(m, p) }
        moves.add(m)
        post(m, p)
    }

    private fun post(m: Move, p: Parcel) = sending.execute {
        if (m.stop) return@execute
        moves.set(m, Move.State.Running)
        val ok = m.size <= MAX && try { p.stream().use { push(m, it) } } catch (_: Exception) { false }
        when {
            ok -> { p.close(); moves.drop(m); main.post { onSent?.invoke(m, p) } }
            m.stop -> p.close()
            else -> {
                if (!p.repeats) p.close()
                moves.set(m, Move.State.Failed, if (m.size > MAX) R.string.move_big else if (online) R.string.move_cut else R.string.move_away)
                main.post { onSent?.invoke(m, null) }
            }
        }
    }

    private fun push(m: Move, s: java.io.InputStream): Boolean {
        val k = key() ?: return false
        val id = ByteArray(12).also { rng.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val buf = ByteArray(CHUNK)
        var off = 0L
        do {
            var n = 0
            while (n < CHUNK) { val r = s.read(buf, n, CHUNK - n); if (r <= 0) break; n += r }
            val body = JSONObject().put("id", id).put("name", m.name).put("size", m.size).put("offset", off).put("data", Base64.encodeToString(buf, 0, n, Base64.NO_WRAP))
            var r: JSONObject? = null
            for (attempt in 0 until 3) { if (m.stop) return false; r = call(k, host, "/phone/put", body, 20000); if (r != null) break }
            if (r == null || !r.optBoolean("ok") || (n == 0 && m.size > 0)) return false
            off += n
            m.sent = off
        } while (off < m.size)
        return true
    }

    // Chunks into a stream; true when whole
    private fun fetch(k: ByteArray, id: Int, m: Move, os: java.io.OutputStream): Boolean {
        var off = 0L
        while (true) {
            var r: JSONObject? = null
            for (attempt in 0 until 3) { if (m.stop) return false; r = call(k, host, "/phone/get", JSONObject().put("id", id).put("offset", off), 20000); if (r != null) break }
            if (r == null || !r.optBoolean("ok")) return false
            val data = Base64.decode(r.optString("data"), Base64.NO_WRAP)
            os.write(data)
            off += data.size
            m.sent = off
            if (r.optBoolean("done")) return off == m.size
        }
    }

    // Android 8 and 9: into the shelf
    private fun pullOld(k: ByteArray, m: Move, id: Int): Uri? {
        val dir = java.io.File(context.cacheDir, "in").apply { mkdirs() }
        val tmp = java.io.File(dir, m.name.replace('/', '_'))
        try {
            if (!tmp.outputStream().use { fetch(k, id, m, it) }) return null
            val shelf = Shelf(context)
            return shelf.addFile(Uri.fromFile(tmp), m.peer.ifEmpty { host })?.let { shelf.uriOf(it) }
        } catch (_: Exception) { return null } finally { tmp.delete() }
    }

    // Into Download/Tepi, visible once whole
    @TargetApi(29)
    private fun pullNew(k: ByteArray, m: Move, id: Int): Uri? {
        val res = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, m.name)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Tepi")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = try { res.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) } catch (_: Exception) { null } ?: return null
        val ok = try {
            res.openOutputStream(uri)?.use { fetch(k, id, m, it) } == true &&
                res.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null) > 0
        } catch (_: Exception) { false }
        if (!ok) try { res.delete(uri, null, null) } catch (_: Exception) { }
        return if (ok) uri else null
    }

    // Laptop to phone
    private fun pull(m: Move, id: Int) {
        if (m.stop) return
        val k = key() ?: return
        if (m.size > MAX) { lost(m, R.string.move_big); return }
        if (Environment.getExternalStorageDirectory().usableSpace < m.size + SPARE) { lost(m, R.string.move_full); return }
        moves.set(m, Move.State.Running)
        val uri = if (Build.VERSION.SDK_INT < 29) pullOld(k, m, id) else pullNew(k, m, id)
        if (uri == null) { failed(m); return }
        moves.drop(m)
        main.post { onFile?.invoke(m, uri) }
    }

    // Private ranges only; never the internet
    private fun isLan(ip: String): Boolean {
        val p = ip.split('.').mapNotNull { it.toIntOrNull() }
        if (p.size != 4) return false
        return p[0] == 10 || (p[0] == 192 && p[1] == 168) || (p[0] == 172 && p[1] in 16..31)
    }

    companion object {
        const val MAX = 500L * 1024 * 1024
        private const val SPARE = 50L * 1024 * 1024
        const val CHUNK = 384 * 1024
    }
}
