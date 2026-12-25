package app.jellytv.data

import android.net.Uri
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject

/** [status]: 1 not here, 2 or 3 requested, 4 partly here, 5 here. */
data class SeasonInfo(val number: Int, val episodes: Int, val status: Int)

data class SeerrTitle(
    val tmdbId: Int,
    val mediaType: String,              // movie / tv
    val title: String,
    val year: String?,
    val overview: String?,
    val poster: String?,
    val backdrop: String?,
    val rating: Double?,
    val status: Int,                    // media status, see [statusLabel]
    val mediaId: Int?,                  // Seerr's internal media id (needed for admin delete)
    val seasonInfo: List<SeasonInfo> = emptyList(),
    val runtime: Int? = null,
    val genres: List<String> = emptyList(),
    val genreIds: List<Pair<Int, String>> = emptyList(),
    val cast: List<Credit> = emptyList(),
    val crew: List<Credit> = emptyList(),
    val collection: Ref? = null,
    val trailerKey: String? = null,
    val studios: List<Ref> = emptyList(),      // production companies (films) or networks (series)
    val popularity: Double = 0.0,
    val tagline: String? = null,
) {
    val posterUrl get() = poster?.let { "https://image.tmdb.org/t/p/w342$it" }
    val backdropUrl get() = backdrop?.let { "https://image.tmdb.org/t/p/w1280$it" }
    val seasons get() = seasonInfo.map { it.number }
    val statusLabel get() = when (status) {
        2 -> "Requested"; 3 -> "Downloading"; 4 -> "Partial"; 5 -> "Available"; 6 -> "Blocklisted"; 7 -> "Deleted"
        else -> null
    }
    val requestable get() = status <= 1 || status == 7 || 
        (mediaType == "tv" && status in 2..4 && (seasonInfo.isEmpty() || seasonInfo.any { it.status <= 1 })) // lists don't say which seasons
    val askLabel get() = if (mediaType != "tv") "Request" else if (status in 2..4) "Request more seasons" else "Request seasons"

    companion object {
        fun from(o: JSONObject): SeerrTitle? {
            val type = o.str("mediaType") ?: if (o.has("firstAirDate")) "tv" else if (o.has("releaseDate")) "movie" else null
            if (type != "movie" && type != "tv") return null
            val info = o.optJSONObject("mediaInfo")
            val here = info?.optJSONArray("seasons").objs().associate { it.optInt("seasonNumber") to it.optInt("status") }
            val asked = info?.optJSONArray("requests").objs().filter { it.optInt("status") != 3 }
                .flatMap { it.optJSONArray("seasons").objs() }.map { it.optInt("seasonNumber") }.toSet()
            return SeerrTitle(
                tmdbId = o.getInt("id"), mediaType = type,
                title = o.str("title") ?: o.str("name") ?: "?",
                year = (o.str("releaseDate") ?: o.str("firstAirDate"))?.take(4),
                overview = o.str("overview"), poster = o.str("posterPath"), backdrop = o.str("backdropPath"),
                rating = o.optDouble("voteAverage").takeIf { !it.isNaN() && it > 0 },
                status = info?.optInt("status") ?: 1, mediaId = info?.optInt("id")?.takeIf { it > 0 },
                seasonInfo = o.optJSONArray("seasons").objs().filter { it.optInt("seasonNumber") > 0 }.map {
                    val n = it.optInt("seasonNumber")
                    val s = here[n]?.takeIf { st -> st in 2..5 } ?: 1
                    SeasonInfo(n, it.optInt("episodeCount"), if (s == 1 && n in asked) 2 else s)
                },
                runtime = o.optInt("runtime").takeIf { it > 0 },
                genres = o.optJSONArray("genres").objs().map { it.optString("name") },
                genreIds = o.optJSONArray("genres").objs().map { it.optInt("id") to it.optString("name") },
                cast = o.optJSONObject("credits")?.optJSONArray("cast").objs().take(24).map(Credit::cast),
                crew = (o.optJSONArray("createdBy").objs().map { Credit(it.optInt("id"), it.optString("name"), "Creator", it.str("profilePath")) } +
                    o.optJSONObject("credits")?.optJSONArray("crew").objs()
                        .filter { it.optString("job") in setOf("Director", "Screenplay", "Writer", "Original Music Composer") }
                        .map { Credit(it.optInt("id"), it.optString("name"), it.optString("job"), it.str("profilePath")) })
                    .distinctBy { it.id to it.role }.take(8),
                collection = o.optJSONObject("collection")?.let { Ref(it.optInt("id"), it.optString("name"), it.str("posterPath")) },
                trailerKey = o.optJSONArray("relatedVideos").objs()
                    .sortedByDescending { it.optString("type") == "Trailer" }
                    .firstOrNull { it.optString("site") == "YouTube" }?.str("key"),
                studios = (o.optJSONArray("networks").objs() + o.optJSONArray("productionCompanies").objs())
                    .map { Ref(it.optInt("id"), it.optString("name"), it.str("logoPath")) }.take(4),
                popularity = o.optDouble("popularity", 0.0),
                tagline = o.str("tagline"),
            )
        }
    }
}

/** A person in a cast/crew list. */
data class Credit(val id: Int, val name: String, val role: String, val profile: String?) {
    val photoUrl get() = profile?.let { "https://image.tmdb.org/t/p/w185$it" }
    companion object {
        fun cast(o: JSONObject) = Credit(o.optInt("id"), o.optString("name"), o.optString("character"), o.str("profilePath"))
    }
}

data class Ref(val id: Int, val name: String, val image: String?) {
    val imageUrl get() = image?.let { "https://image.tmdb.org/t/p/w300$it" }
}

data class SeerrPerson(
    val id: Int, val name: String, val bio: String?, val birthday: String?, val deathday: String?,
    val place: String?, val profile: String?, val department: String?,
) {
    val photoUrl get() = profile?.let { "https://image.tmdb.org/t/p/w342$it" }
}

data class SeerrCollection(val id: Int, val name: String, val overview: String?, val poster: String?, val backdrop: String?, val parts: List<SeerrTitle>) {
    val posterUrl get() = poster?.let { "https://image.tmdb.org/t/p/w342$it" }
    val backdropUrl get() = backdrop?.let { "https://image.tmdb.org/t/p/w1280$it" }
}

data class SeerrRequest(
    val id: Int, val status: Int, val title: SeerrTitle?, val requestedBy: String, val createdAt: String,
) {
    val statusLabel get() = when (status) { 1 -> "Pending approval"; 2 -> "Approved"; 3 -> "Declined"; 4 -> "Failed"; 5 -> "Completed"; else -> "?" }
}

data class SeerrUser(val id: Int, val name: String, val isAdmin: Boolean)

/** Jellyseerr / Seerr REST client using the Jellyfin-login session cookie. */
class Seerr(val base: String, var cookie: String? = null) {

    private fun h() = cookie?.let { mapOf("Cookie" to it) } ?: emptyMap()
    private suspend fun get(path: String) = Http.call("$base/api/v1$path", headers = h()).first

    /** Signs in with the same Jellyfin username/password; returns the session cookie. */
    suspend fun login(username: String, password: String): String {
        val (_, resp) = Http.call("$base/api/v1/auth/jellyfin", "POST",
            JSONObject().put("username", username).put("password", password))
        val c = resp.headers("Set-Cookie").map { it.substringBefore(";") }.firstOrNull { it.startsWith("connect.sid=") }
            ?: throw ApiException(500, "Jellyseerr gave no session")
        cookie = c
        return c
    }

    suspend fun me(): SeerrUser = get("/auth/me").obj().let {
        // permission bit 2 = ADMIN
        SeerrUser(it.getInt("id"), it.str("displayName") ?: it.optString("username"), (it.optInt("permissions") and 2) != 0)
    }

    private fun results(json: String) = json.obj().optJSONArray("results").objs().mapNotNull(SeerrTitle::from)

    suspend fun trending() = results(get("/discover/trending?page=1"))
    suspend fun popularMovies() = results(get("/discover/movies?page=1"))
    suspend fun popularTv() = results(get("/discover/tv?page=1"))
    suspend fun upcomingMovies() = results(get("/discover/movies/upcoming?page=1"))
    suspend fun upcomingTv() = results(get("/discover/tv/upcoming?page=1"))
    suspend fun search(q: String) = results(get("/search?query=${Uri.encode(q)}&page=1"))

    suspend fun details(type: String, tmdbId: Int): SeerrTitle? =
        SeerrTitle.from(get("/$type/$tmdbId").obj().put("mediaType", type))

    suspend fun recommendations(type: String, tmdbId: Int) =
        attempt { results(get("/$type/$tmdbId/recommendations?page=1")) }.getOrDefault(emptyList())

    suspend fun similar(type: String, tmdbId: Int) =
        attempt { results(get("/$type/$tmdbId/similar?page=1")) }.getOrDefault(emptyList())

    suspend fun collection(id: Int): SeerrCollection = get("/collection/$id").obj().let { o ->
        SeerrCollection(o.getInt("id"), o.optString("name"), o.str("overview"), o.str("posterPath"), o.str("backdropPath"),
            o.optJSONArray("parts").objs().mapNotNull { SeerrTitle.from(it.put("mediaType", "movie")) }.sortedBy { it.year ?: "9999" })
    }

    suspend fun person(id: Int): SeerrPerson = get("/person/$id").obj().let { o ->
        SeerrPerson(o.getInt("id"), o.optString("name"), o.str("biography"), o.str("birthday"), o.str("deathday"),
            o.str("placeOfBirth"), o.str("profilePath"), o.str("knownForDepartment"))
    }

    /** Everything a person acted in (or directed/wrote), most popular first. */
    suspend fun personCredits(id: Int): Pair<List<SeerrTitle>, List<SeerrTitle>> {
        val o = get("/person/$id/combined_credits").obj()
        // Talk, news and reality shows, and appearances as themselves, crowd out real roles.
        val noise = setOf(10767, 10763, 10764)
        fun list(k: String) = o.optJSONArray(k).objs()
            .filterNot { c ->
                val g = c.optJSONArray("genreIds")
                val ch = c.optString("character").lowercase()
                (g != null && (0 until g.length()).any { g.optInt(it) in noise }) ||
                    ch.contains("himself") || ch.contains("herself") || ch.contains("themselves") || ch == "self"
            }
            .mapNotNull { c -> SeerrTitle.from(c)?.let { it to c.optInt("voteCount") } }
            .distinctBy { it.first.mediaType to it.first.tmdbId }
            .sortedByDescending { it.second }.map { it.first }
        return list("cast") to list("crew")
    }

    suspend fun genres(type: String): List<Pair<Int, String>> =
        attempt { get("/genres/$type").arr().objs().map { it.optInt("id") to it.optString("name") } }.getOrDefault(emptyList())

    /** kind = genre | studio | network. */
    suspend fun browse(kind: String, type: String, id: Int, page: Int = 1): List<SeerrTitle> {
        val base = if (type == "tv") "/discover/tv" else "/discover/movies"
        return when (kind) {
            "studio" -> results(get("/discover/movies/studio/$id?page=$page"))
            "network" -> results(get("/discover/tv/network/$id?page=$page"))
            else -> attempt { results(get("$base?genre=$id&page=$page")) }
                .getOrElse { results(get("$base/genre/$id?page=$page")) }
        }
    }

    /** Search results for people only. */
    suspend fun searchPerson(name: String): Credit? = attempt {
        get("/search?query=${Uri.encode(name)}&page=1").obj().optJSONArray("results").objs()
            .firstOrNull { it.optString("mediaType") == "person" }
            ?.let { Credit(it.optInt("id"), it.optString("name"), it.optString("knownForDepartment"), it.str("profilePath")) }
    }.getOrNull()

    /** Asks for a title; for a series, the given seasons. */
    suspend fun request(t: SeerrTitle, seasons: List<Int>) {
        val body = JSONObject().put("mediaType", t.mediaType).put("mediaId", t.tmdbId)
        if (t.mediaType == "tv") body.put("seasons", JSONArray(seasons))
        Http.call("$base/api/v1/request", "POST", body, h())
    }

    suspend fun version(): String? = attempt { get("/status").obj().str("version") }.getOrNull()

    suspend fun requests(mine: SeerrUser?): List<SeerrRequest> = coroutineScope {
        val who = if (mine != null && !mine.isAdmin) "&requestedBy=${mine.id}" else ""
        val list = get("/request?take=40&skip=0&sort=added&filter=all$who").obj().optJSONArray("results").objs()
        list.map { r ->
            async {
                val media = r.optJSONObject("media")
                val type = media?.str("mediaType")
                val tmdb = media?.optInt("tmdbId") ?: 0
                val title = if (type != null && tmdb > 0) attempt { details(type, tmdb) }.getOrNull() else null
                SeerrRequest(
                    r.getInt("id"), r.optInt("status"), title,
                    r.optJSONObject("requestedBy")?.let { it.str("displayName") ?: it.str("username") } ?: "",
                    r.optString("createdAt").take(10),
                )
            }
        }.awaitAll()
    }

    suspend fun cancelRequest(id: Int) { Http.call("$base/api/v1/request/$id", "DELETE", null, h()) }
    suspend fun approve(id: Int) { Http.call("$base/api/v1/request/$id/approve", "POST", JSONObject(), h()) }
    suspend fun decline(id: Int) { Http.call("$base/api/v1/request/$id/decline", "POST", JSONObject(), h()) }

    /** Admin: remove the files through Radarr/Sonarr (so they are not re-downloaded), then clear the entry. */
    suspend fun deleteMedia(mediaId: Int) {
        // Fails harmlessly when the title isn't in Radarr/Sonarr any more.
        attempt { Http.call("$base/api/v1/media/$mediaId/file", "DELETE", null, h()) }
        Http.call("$base/api/v1/media/$mediaId", "DELETE", null, h())
    }

    /** Finds Seerr's media entry for a TMDB id (used when deleting from the Jellyfin side). */
    suspend fun mediaIdFor(type: String, tmdbId: Int): Int? = attempt { details(type, tmdbId)?.mediaId }.getOrNull()
}
