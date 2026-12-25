package com.baer.hado.feed

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Reads one app's widget feed. Read-only: it only ever sends GET /api/widget. */
class FeedClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        // A redirect is a sign-in page, not a feed; following it would carry the request elsewhere.
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
) {
    data class Answer(val status: FeedStatus, val json: String? = null)

    fun fetch(kind: FeedKind, address: String, token: String): Answer {
        val request = try {
            Request.Builder()
                .url("${address.trimEnd('/')}/api/widget")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .build()
        } catch (_: IllegalArgumentException) {
            return Answer(FeedStatus.NOT_SET_UP)
        }
        return try {
            client.newCall(request).execute().use { response ->
                when {
                    response.code == 401 -> Answer(FeedStatus.BAD_TOKEN)
                    // 403 comes from the proxy in front of the app: away from home, without the VPN.
                    response.code == 403 -> Answer(FeedStatus.UNREACHABLE)
                    // 429: the app is holding this address off for a minute after wrong tokens. The next read tells.
                    response.code == 429 || response.code in 500..599 -> Answer(FeedStatus.UNREACHABLE)
                    !response.isSuccessful -> Answer(FeedStatus.NO_FEED)
                    else -> {
                        val source = response.body?.source() ?: return Answer(FeedStatus.NO_FEED)
                        if (source.request(MAX_BYTES + 1)) return Answer(FeedStatus.NO_FEED)
                        val json = source.readUtf8()
                        val good = when (kind) {
                            FeedKind.PEOPLE -> FeedParser.people(json) != null
                            FeedKind.MONEY -> FeedParser.money(json) != null
                        }
                        if (good) Answer(FeedStatus.OK, json) else Answer(FeedStatus.NO_FEED)
                    }
                }
            }
        } catch (_: IOException) {
            Answer(FeedStatus.UNREACHABLE)
        }
    }

    private companion object {
        const val MAX_BYTES = 512L * 1024
    }
}
