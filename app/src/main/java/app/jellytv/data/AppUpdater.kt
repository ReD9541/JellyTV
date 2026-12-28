package app.jellytv.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Updates the app from inside the app. [feed] is the address of a GitHub "latest release" answer, or a file that looks like one.
 * Android only accepts an update signed with the same key as the installed copy, so a swapped file can't get in.
 * The same file is used in every one of these apps.
 */
class AppUpdater private constructor(ctx: Context, private val feed: String, private val headers: Map<String, String> = emptyMap()) {
    data class Release(val version: String, val notes: String, val url: String, val sha256: String?)

    private val app = ctx.applicationContext
    private val scope = MainScope() // goes on if you leave the page
    private val saved = app.getSharedPreferences("updater", Context.MODE_PRIVATE)
    val installed: String = app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()

    /** A newer version, once one has been found. */
    var ready by mutableStateOf<Release?>(null); private set
    /** What's going on or went wrong, for the screen; null when there is nothing to say. */
    var status by mutableStateOf<String?>(null); private set
    var busy by mutableStateOf(false); private set
    var auto by mutableStateOf(saved.getBoolean("auto", true)); private set
    fun setAutomatic(on: Boolean) { auto = on; saved.edit().putBoolean("auto", on).apply() }

    /** The row in Settings: what it does, what it says underneath, and pressing it. */
    val title get() = ready?.let { "Update to version ${it.version}" } ?: "Check for updates"
    val note get() = status ?: ready?.notes?.lines()?.filter { it.startsWith("- ") }?.joinToString(" ") { it.drop(2) }?.ifEmpty { null } ?: "You have version $installed"
    fun press() { scope.launch { if (ready != null) install() else check() } }

    /** Looks once a day when the app opens, and only speaks up if there is something newer. */
    fun daily(say: (String) -> Unit) { scope.launch { if (checkDaily()) say("Version ${ready?.version} is ready. You can install it in Settings") } }

    private suspend fun check() = work("Checking…") {
        val r = withContext(Dispatchers.IO) { latest() }
        saved.edit().putLong("checked", System.currentTimeMillis()).apply()
        ready = r.takeIf { newer(it.version, installed) }
        if (ready == null) "This is the newest version" else null
    }

    private suspend fun checkDaily(): Boolean {
        if (!auto || busy || System.currentTimeMillis() - saved.getLong("checked", 0) in 0..DAY) return false
        check()
        if (ready == null) status = null
        return ready != null
    }

    /** Downloads the newer version and hands it to Android, which asks before installing it. */
    private suspend fun install() {
        val r = ready ?: return
        work("Downloading…") {
            withContext(Dispatchers.IO) {
                val file = File(app.cacheDir, "update.apk")
                try { download(r, file); handOver(file) } finally { file.delete() }
            }
            "Installing. The app closes when it's done; then open it again"
        }
    }

    private suspend fun work(what: String, block: suspend () -> String?) {
        if (busy) return
        busy = true; status = what
        try { status = block() } catch (e: CancellationException) { status = null; throw e }
        catch (e: Exception) { status = "Didn't work: ${e.message ?: "no answer"}" }
        finally { busy = false }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000; readTimeout = 30_000
        setRequestProperty("User-Agent", "app-updater") // GitHub wants one; the usual one names the device
        // Only for the server itself, never for wherever the file is.
        if (URL(url).host == URL(feed).host) headers.forEach { (k, v) -> setRequestProperty(k, v) }
        if (responseCode != 200) { disconnect(); throw Exception(if (responseCode == 404) "nothing published yet" else "the server said $responseCode") }
    }

    private fun latest(): Release {
        val text = open(feed).run { try { inputStream.bufferedReader().readText() } finally { disconnect() } }
        val o = runCatching { JSONObject(text) }.getOrElse { throw Exception("nothing published yet") }
        val assets = o.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name").endsWith(".apk") }
            ?: throw Exception("the release has no app in it")
        return Release(o.getString("tag_name").removePrefix("v"), o.optString("body").trim(), apk.getString("browser_download_url"),
            apk.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"))
    }

    private fun download(r: Release, to: File) {
        val c = open(r.url)
        val sum = MessageDigest.getInstance("SHA-256")
        try {
            val size = c.contentLengthLong
            var done = 0L; var shown = -1L
            c.inputStream.use { from -> to.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = from.read(buf); if (n < 0) break
                    out.write(buf, 0, n); sum.update(buf, 0, n); done += n
                    val percent = if (size > 0) done * 100 / size else 0
                    if (percent != shown) { shown = percent; status = "Downloading, $percent%" }
                }
            } }
            if (size > 0 && done != size) throw Exception("the download stopped early")
        } finally { c.disconnect() }
        if (r.sha256 != null && sum.digest().joinToString("") { "%02x".format(it) } != r.sha256) throw Exception("the file arrived damaged")
    }

    private fun handOver(file: File) {
        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(app.packageName)
        params.setSize(file.length())
        val id = installer.createSession(params)
        val action = "${app.packageName}.UPDATE"
        val answer = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        @Suppress("DEPRECATION") val ask = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                        runCatching { app.startActivity(ask!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            .onFailure { status = "Android didn't open its install question" }
                        return // the real answer comes after this
                    }
                    PackageInstaller.STATUS_SUCCESS -> status = null
                    PackageInstaller.STATUS_FAILURE_ABORTED -> status = "Not installed. Choose it again when you're ready"
                    PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                        status = "Android refused it: this copy was signed with another key"
                    else -> status = "Didn't install: ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Android gave no reason"}"
                }
                runCatching { app.unregisterReceiver(this) }
            }
        }
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(answer, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("UnspecifiedRegisterReceiverFlag") app.registerReceiver(answer, IntentFilter(action))
        try {
            installer.openSession(id).use { s ->
                s.openWrite("app", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out) }; s.fsync(out) }
                // Android fills in its answer, so it has to be allowed to change this.
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                s.commit(PendingIntent.getBroadcast(app, id, Intent(action).setPackage(app.packageName), flags).intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }; runCatching { app.unregisterReceiver(answer) }
            throw e
        }
    }

    companion object {
        @Volatile private var one: AppUpdater? = null
        fun of(ctx: Context, feed: String, headers: Map<String, String> = emptyMap()) = one ?: AppUpdater(ctx, feed, headers).also { one = it }

        private const val DAY = 20 * 3600_000L

        /** 1.10.0 is newer than 1.9.3. Words such as -native don't count. */
        fun newer(a: String, b: String): Boolean {
            fun parts(v: String) = v.substringBefore("-").split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
            val x = parts(a); val y = parts(b)
            for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
            return false
        }
    }
}
