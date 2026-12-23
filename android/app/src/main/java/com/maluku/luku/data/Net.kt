package com.maluku.luku.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object Net {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val JSON = "application/json; charset=utf-8".toMediaType()

    /** Korte geheugen-cache voor catalogi (Home vroeg dezelfde lijst 2x op: banner + rij). */
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, JSONObject>>()

    /**
     * Internetvraag die echt stopt als er niet meer op gewacht wordt (bijv. na 15 s bij een trage add-on).
     * Met execute() liep de vraag door tot 45 s, ook als niemand er nog op wachtte.
     */
    private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { runCatching { cancel() } }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) cont.resume(response) else response.close()
            }
        })
    }

    suspend fun getJson(url: String): JSONObject {
        val req = Request.Builder().url(url).header("User-Agent", "TeyfeyLuku/0.1").build()
        val res = client.newCall(req).await()
        return withContext(Dispatchers.IO) {
            res.use {
                if (!it.isSuccessful) throw IOException("HTTP ${it.code} bij ${shortUrl(url)}")
                lees(it.body?.string())
            }
        }
    }

    /** Zoals [getJson], maar onthoudt het antwoord [maxAgeMs] lang (voor catalogi). */
    suspend fun getJsonCached(url: String, maxAgeMs: Long = 5 * 60_000L): JSONObject {
        cache[url]?.let { (t, j) -> if (System.currentTimeMillis() - t < maxAgeMs) return j }
        val j = getJson(url)
        if (cache.size > 200) cache.clear()
        cache[url] = System.currentTimeMillis() to j
        return j
    }

    suspend fun postJson(url: String, body: JSONObject): JSONObject {
        val req = Request.Builder().url(url)
            .post(body.toString().toRequestBody(JSON))
            .header("User-Agent", "TeyfeyLuku/0.1")
            .build()
        val res = client.newCall(req).await()
        return withContext(Dispatchers.IO) {
            res.use {
                val text = it.body?.string() ?: "{}"
                if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                lees(text)
            }
        }
    }

    /** Onleesbaar of leeg antwoord: gewone zin in plaats van computertaal. */
    private fun lees(text: String?): JSONObject = try {
        JSONObject(text ?: "{}")
    } catch (e: org.json.JSONException) {
        throw IOException("antwoord was niet te lezen")
    }

    private fun shortUrl(url: String) = url.substringAfter("://").substringBefore("/")
}
