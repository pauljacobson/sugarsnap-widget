package com.sugarsnap.widget.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

object NightscoutClient {
    private const val TIMEOUT_MS = 10_000
    internal const val MAX_RESPONSE_BYTES = 64 * 1024 // 64 KB cap for a single entry response

    suspend fun fetchLatest(settings: GlucoseSettings): Result<GlucoseReading> =
        withContext(Dispatchers.IO) {
            runCatching {
                val endpoint = NightscoutApi.buildCurrentEntryUrl(
                    baseUrl = settings.nightscoutUrl,
                    accessToken = settings.accessToken
                )
                val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = TIMEOUT_MS
                    readTimeout = TIMEOUT_MS
                    // Prevent automatic redirects from leaking API-SECRET or ?token= to other hosts.
                    instanceFollowRedirects = false
                    setRequestProperty("Accept", "application/json")

                    val secretHeader = NightscoutApi.normalizeApiSecretHeader(settings.apiSecret)
                    if (secretHeader.isNotEmpty()) {
                        setRequestProperty("API-SECRET", secretHeader)
                    }
                }

                try {
                    val code = connection.responseCode
                    if (code in 300..399) {
                        throw IOException("Nightscout returned redirect HTTP $code; enter the final HTTPS URL directly.")
                    }
                    if (code !in 200..299) {
                        throw IOException("Nightscout returned HTTP $code")
                    }
                    val body = connection.inputStream.use { stream ->
                        readBoundedUtf8(stream, MAX_RESPONSE_BYTES)
                    }
                    NightscoutApi.parseCurrentEntry(body)
                        ?: throw IOException("No glucose entries returned by Nightscout")
                } finally {
                    connection.disconnect()
                }
            }
        }

    internal fun readBoundedUtf8(stream: InputStream, maxBytes: Int): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        var totalRead = 0
        while (true) {
            val count = stream.read(buffer)
            if (count == -1) break
            totalRead += count
            if (totalRead > maxBytes) {
                throw IOException("Nightscout response exceeded ${maxBytes / 1024} KB limit")
            }
            output.write(buffer, 0, count)
        }
        return output.toString(Charsets.UTF_8.name())
    }
}
