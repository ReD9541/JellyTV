package app.jellytv.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

class ApiException(val code: Int, msg: String) : Exception(msg)

/**
 * Like runCatching, for work that waits. When the page it belongs to has closed it stops there, instead of
 * treating that as a failed request and carrying on.
 */
suspend inline fun <T> attempt(block: () -> T): Result<T> {
    val r = try { Result.success(block()) } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
    currentCoroutineContext().ensureActive()
    return r
}

/** Waits for the answer; if whoever asked has gone, the request is dropped. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private suspend fun Call.await(): Response = suspendCancellableCoroutine { c ->
    c.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) { if (c.isActive) c.resumeWithException(e) }
        override fun onResponse(call: Call, response: Response) = c.resume(response) { response.close() }
    })
}

object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .dispatcher(Dispatcher().apply { maxRequestsPerHost = 20 })
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val quick = client.newBuilder().connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(3, TimeUnit.SECONDS).build()

    private val JSON = "application/json".toMediaType()

    suspend fun call(
        url: String,
        method: String = "GET",
        body: Any? = null,
        headers: Map<String, String> = emptyMap(),
    ): Pair<String, Response> = withContext(Dispatchers.IO) {
        val b = Request.Builder().url(url)
        headers.forEach { (k, v) -> b.header(k, v) }
        val rb = when (body) {
            null -> if (method == "GET" || method == "DELETE") null else "".toRequestBody(JSON)
            else -> body.toString().toRequestBody(JSON)
        }
        b.method(method, rb)
        client.newCall(b.build()).await().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                val msg = runCatching { JSONObject(text).optString("message") }.getOrNull()
                throw ApiException(r.code, msg?.takeIf { it.isNotBlank() } ?: "HTTP ${r.code}")
            }
            text to r
        }
    }

    /**
     * Try every base URL in parallel; return the first one (in priority order) whose probe path answers.
     * LAN is listed first, so at home you always get the fast direct path.
     */
    suspend fun pickReachable(urls: List<String>, probe: String): String? = coroutineScope {
        val answers = urls.map { base ->
            async {
                attempt { quick.newCall(Request.Builder().url(base.trimEnd('/') + probe).build()).await().use { it.isSuccessful } }.getOrDefault(false)
            }
        }
        // Don't wait for the later ones once an earlier one has answered.
        urls.zip(answers).firstOrNull { it.second.await() }?.first?.trimEnd('/').also { coroutineContext.cancelChildren() }
    }
}

fun String.obj() = JSONObject(this)
fun String.arr() = JSONArray(this)
fun JSONArray?.objs(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }
fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { getString(it) }
fun JSONObject.str(k: String): String? = optStringOrNull(k)
