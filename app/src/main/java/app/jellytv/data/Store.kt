package app.jellytv.data

import app.jellytv.BuildConfig
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty
import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

/** How much video to ask the server for. Anything smaller already plays as it is. [mbps] 0 means the file untouched. */
data class Quality(val mbps: Int, val width: Int, val label: String) {
    val bitrate get() = if (mbps == 0) 400_000_000 else mbps * 1_000_000
}
val QUALITIES = listOf(Quality(0, 0, "Original"), Quality(80, 3840, "4K, 80 Mbps"), Quality(40, 3840, "4K, 40 Mbps"), Quality(20, 3840, "4K, 20 Mbps"),
    Quality(12, 1920, "1080p, 12 Mbps"), Quality(8, 1920, "1080p, 8 Mbps"), Quality(4, 1280, "720p, 4 Mbps"), Quality(2, 854, "480p, 2 Mbps"))
fun quality(mbps: Int) = QUALITIES.firstOrNull { it.mbps == mbps } ?: QUALITIES[0]

/** A Jellyfin user known to this device (shown on the "Who's watching?" screen). */
data class Profile(
    val id: String,
    val name: String,
    val hasImage: Boolean = false,
    // Filled once the user has signed in on this device:
    val token: String? = null,
    val seerrCookie: String? = null,
    val pinHash: String? = null,
    val pinSalt: String? = null,
    val isAdmin: Boolean = false,
    /** Whether Jellyfin lets this account delete media. */
    val mayDelete: Boolean = false,
) {
    val signedIn get() = token != null
    val hasPin get() = pinHash != null
    /** Follows Jellyfin's own permission, unless this build names the one account that may delete. */
    val canDelete get() = if (BuildConfig.DELETE_ONLY_FOR.isEmpty()) mayDelete else name.equals(BuildConfig.DELETE_ONLY_FOR, ignoreCase = true)

    fun toJson() = JSONObject().apply {
        put("id", id); put("name", name); put("hasImage", hasImage); put("isAdmin", isAdmin); put("mayDelete", mayDelete)
        token?.let { put("token", it) }
        seerrCookie?.let { put("seerrCookie", it) }
        pinHash?.let { put("pinHash", it) }
        pinSalt?.let { put("pinSalt", it) }
    }

    companion object {
        fun from(o: JSONObject) = Profile(
            id = o.getString("id"), name = o.getString("name"),
            hasImage = o.optBoolean("hasImage"), isAdmin = o.optBoolean("isAdmin"), mayDelete = o.optBoolean("mayDelete"),
            token = o.optStringOrNull("token"), seerrCookie = o.optStringOrNull("seerrCookie"),
            pinHash = o.optStringOrNull("pinHash"), pinSalt = o.optStringOrNull("pinSalt"),
        )
    }
}

fun JSONObject.optStringOrNull(k: String): String? =
    if (has(k) && !isNull(k)) optString(k).takeIf { it.isNotEmpty() } else null

/**
 * Everything the app remembers, in app-private storage (sandboxed per app on Android).
 * PINs are stored only as salted SHA-256 hashes.
 */
class Store(ctx: Context) {
    private val p: SharedPreferences = ctx.getSharedPreferences(BuildConfig.STORE, Context.MODE_PRIVATE)

    val deviceId: String = p.getString("deviceId", null) ?: UUID.randomUUID().toString().also {
        p.edit().putString("deviceId", it).apply()
    }

    /** Jellyfin addresses tried in order: first that answers wins (home LAN first, then remote). */
    var jellyfinUrls: List<String>
        get() = p.getString("jfUrls", null)?.split("\n")?.filter { it.isNotBlank() } ?: DEFAULT_JELLYFIN
        set(v) = p.edit().putString("jfUrls", v.joinToString("\n")).apply()

    var seerrUrls: List<String>
        get() = p.getString("seerrUrls", null)?.split("\n")?.filter { it.isNotBlank() } ?: DEFAULT_SEERR
        set(v) = p.edit().putString("seerrUrls", v.joinToString("\n")).apply()

    var configured: Boolean
        get() = p.getBoolean("configured", false)
        set(v) = p.edit().putBoolean("configured", v).apply()

    /** What the server calls itself, from its last answer. */
    var serverName: String
        get() = p.getString("serverName", "")!!
        set(v) = p.edit().putString("serverName", v).apply()

    /** A name chosen in Settings; empty means the server's own. */
    var customName: String
        get() = p.getString("customName", "")!!
        set(v) = p.edit().putString("customName", v).apply()

    /** "" for the built-in icon or initials, "initials", "symbol:Name", or a picture's address. */
    var serverIcon: String
        get() = p.getString("serverIcon", "")!!
        set(v) = p.edit().putString("serverIcon", v).apply()

    fun profiles(): List<Profile> {
        val arr = JSONArray(p.getString("profiles", "[]"))
        return (0 until arr.length()).map { Profile.from(arr.getJSONObject(it)) }
    }

    private fun saveProfiles(list: List<Profile>) {
        p.edit().putString("profiles", JSONArray(list.map { it.toJson() }).toString()).apply()
    }

    fun upsert(profile: Profile) {
        val list = profiles().toMutableList()
        val i = list.indexOfFirst { it.id == profile.id }
        if (i >= 0) list[i] = profile else list += profile
        saveProfiles(list)
    }

    /** Merge a user list from the server without wiping local sign-in data. */
    fun mergeServerUsers(users: List<Profile>) {
        val list = profiles().toMutableList()
        for (u in users) {
            val i = list.indexOfFirst { it.id == u.id }
            if (i >= 0) list[i] = list[i].copy(name = u.name, hasImage = u.hasImage)
            else list += u
        }
        saveProfiles(list)
    }

    fun profile(id: String) = profiles().firstOrNull { it.id == id }

    fun setPin(id: String, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        profile(id)?.let { upsert(it.copy(pinSalt = salt, pinHash = hash(salt, pin))) }
    }

    fun checkPin(profile: Profile, pin: String) =
        profile.pinHash != null && profile.pinSalt != null && hash(profile.pinSalt, pin) == profile.pinHash

    fun signOut(id: String) {
        profile(id)?.let { upsert(it.copy(token = null, seerrCookie = null, pinHash = null, pinSalt = null)) }
    }

    /** The address Jellyseerr last answered on. */
    var lastSeerr: String
        get() = p.getString("lastSeerr", "")!!
        set(v) = p.edit().putString("lastSeerr", v).apply()

    /** Chosen [Quality], by its Mbps, on the home network and over the internet. */
    var homeMbps: Int
        get() = p.getInt("homeMbps", 0)
        set(v) = p.edit().putInt("homeMbps", v).apply()
    var remoteMbps: Int
        get() = p.getInt("remoteMbps", 20)
        set(v) = p.edit().putInt("remoteMbps", v).apply()

    /** Interface size in percent; 100 is the standard Google TV layout. */
    var uiScale: Int
        get() = p.getInt("uiScale", 90)
        set(v) = p.edit().putInt("uiScale", v).apply()

    var holdTipSeen: Boolean
        get() = p.getBoolean("holdTipSeen", false)
        set(v) = p.edit().putBoolean("holdTipSeen", v).apply()

    fun recentSearches(profile: String): List<String> =
        p.getString("recent_$profile", null)?.split("\n")?.filter { it.isNotBlank() }.orEmpty()

    fun rememberSearch(profile: String, q: String) {
        // Drop the half-typed versions of the same search.
        val rest = recentSearches(profile).filterNot { q.startsWith(it, true) || it.equals(q, true) }
        p.edit().putString("recent_$profile", (listOf(q) + rest).take(8).joinToString("\n")).apply()
    }

    /** Settings that belong to one person. Observable, so changes show at once. */
    fun prefs(profile: String) = Prefs(p, profile)

    var lastProfileId: String?
        get() = p.getString("lastProfile", null)
        set(v) = p.edit().putString("lastProfile", v).apply()

    private fun hash(salt: String, pin: String): String =
        MessageDigest.getInstance("SHA-256").digest("$salt:$pin".toByteArray())
            .joinToString("") { "%02x".format(it) }

    companion object {
        private fun list(s: String) = s.split(" ").filter { it.isNotBlank() }
        val DEFAULT_JELLYFIN = list(BuildConfig.JELLYFIN)
        val DEFAULT_SEERR = list(BuildConfig.JELLYSEERR)
    }
}

class Prefs(private val p: SharedPreferences, private val profile: String) {
    private inner class Pref<T : Any>(private val name: String, default: T) : ReadWriteProperty<Any?, T> {
        @Suppress("UNCHECKED_CAST")
        private var now by mutableStateOf((p.all["$name@$profile"] as? T) ?: default)
        override fun getValue(thisRef: Any?, property: KProperty<*>) = now
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            now = value
            p.edit().apply { if (value is Boolean) putBoolean("$name@$profile", value) else if (value is Int) putInt("$name@$profile", value) else putString("$name@$profile", value.toString()) }.apply()
        }
    }

    var theme: String by Pref("theme", "contract")            // contract, haruki, neutral
    var brightness: String by Pref("brightness", "auto")      // auto, day, night
    var fullMotion: Boolean by Pref("fullMotion", true)
    var bannerTurns: Boolean by Pref("bannerTurns", true)
    var showClock: Boolean by Pref("showClock", true)
    /** Tabs left out of the top bar, by name. */
    private var hidden: String by Pref("hiddenTabs", "")
    val hiddenTabs get() = hidden.split(",").filter { it.isNotEmpty() }.toSet()
    fun showTab(name: String, show: Boolean) { hidden = (if (show) hiddenTabs - name else hiddenTabs + name).joinToString(",") }
    var intro: String by Pref("intro", "button")              // button, auto, off
    var next: String by Pref("next", "countdown")             // countdown, ask, off
    var skipSeconds: Int by Pref("skipSeconds", 10)
    var audio: String by Pref("audio", "original")            // original, or a language
    var subs: String by Pref("subs", "eng")                   // off, forced, or a language
    var subSize: String by Pref("subSize", "medium")          // small, medium, large
    var subBox: Boolean by Pref("subBox", false)

    /** What was last picked in the player for one show; it wins over the defaults above. */
    fun forShow(kind: String, show: String): String? = p.getString("$kind@$profile@$show", null)
    fun setForShow(kind: String, show: String, value: String) = p.edit().putString("$kind@$profile@$show", value).apply()

    /** Arrived requests this person has already opened. */
    var opened: Set<String>
        get() = p.getStringSet("opened@$profile", null).orEmpty()
        set(v) = p.edit().putStringSet("opened@$profile", v).apply()
}
