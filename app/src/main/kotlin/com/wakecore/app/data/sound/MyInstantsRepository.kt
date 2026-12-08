package com.wakecore.app.data.sound

import android.content.Context
import com.wakecore.app.domain.model.SoundItem
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody

enum class MemeCategory(val labelRu: String, val pathSegment: String?) {
    TRENDING("Тренды", null), MEMES("Мемы", "memes"), VIRAL("Вирусные", "viral"),
    GAMES("Игры", "games"), SFX("SFX", "sound effects"), ANIME("Аниме", "anime & manga"), PRANKS("Пранки", "pranks")
}

object MyInstantsRepository {
    private val base = "https://www.myinstants.com/".toHttpUrl()
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).build()

    suspend fun fetchFeed(region: String, category: MemeCategory): Result<List<OnlineMemeSound>> {
        val url = category.pathSegment?.let { base.newBuilder().addPathSegments("en/categories")
            .addPathSegment(it).addPathSegment("").build() }
            ?: base.resolve(if (region.equals("ru", true)) "/ru/index/ru/" else "/en/index/us/")!!
        return request(url.toString()) { MyInstantsParser.parseHtml(it.string(), category.labelRu) }
    }

    suspend fun search(query: String, region: String): Result<List<OnlineMemeSound>> {
        val language = if (region.equals("ru", true)) "ru" else "en"
        val url = base.newBuilder().addPathSegments("$language/search/").addQueryParameter("name", query.trim()).build()
        return request(url.toString()) { MyInstantsParser.parseHtml(it.string()) }
    }

    suspend fun downloadAndCache(context: Context, sound: OnlineMemeSound): Result<SoundItem> =
        request(sound.mp3Url) { body -> SoundCacheManager(context).cacheOnline(sound, body.byteStream()) }

    private suspend fun <T> request(url: String, read: (ResponseBody) -> T): Result<T> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(url).header("User-Agent",
                "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36").build()
            suspendCancellableCoroutine { continuation ->
                val call = client.newCall(request)
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) = continuation.resume(Result.failure(e))
                    override fun onResponse(call: Call, response: Response) {
                        val result = runCatching {
                            response.use {
                                if (!it.isSuccessful) throw IOException("MyInstants: HTTP " + it.code)
                                read(it.body ?: throw IOException("Пустой ответ MyInstants"))
                            }
                        }
                        continuation.resume(result)
                    }
                })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
