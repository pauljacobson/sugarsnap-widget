package com.sugarsnap.widget.data

import org.json.JSONArray
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest

data class GlucoseReading(
    val sgv: Int,
    val direction: String,
    val timestampMillis: Long
)

enum class GlucoseRange {
    STALE,
    LOW,
    IN_RANGE,
    HIGH,
    URGENT_HIGH
}

object GlucoseFormatter {
    const val STALE_THRESHOLD_MINUTES = 15L

    fun ageMinutes(
        timestampMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): Long? {
        if (timestampMillis <= 0L) return null
        return ((nowMillis - timestampMillis) / 60_000L).coerceAtLeast(0L)
    }

    fun isStale(
        timestampMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val minutes = ageMinutes(timestampMillis, nowMillis) ?: return true
        return minutes > STALE_THRESHOLD_MINUTES
    }

    fun formatAge(
        timestampMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val minutes = ageMinutes(timestampMillis, nowMillis) ?: return "Tap to load"
        return when {
            minutes == 0L -> "<1m ago"
            minutes < 60L -> "${minutes}m ago"
            minutes % 60L == 0L -> "${minutes / 60L}h ago"
            else -> "${minutes / 60L}h ${minutes % 60L}m ago"
        }
    }

    fun classifyReading(
        sgv: Int,
        isStale: Boolean,
        low: Int,
        high: Int,
        urgentHigh: Int
    ): GlucoseRange = when {
        isStale || sgv <= 0 -> GlucoseRange.STALE
        sgv < low -> GlucoseRange.LOW
        sgv <= high -> GlucoseRange.IN_RANGE
        sgv <= urgentHigh -> GlucoseRange.HIGH
        else -> GlucoseRange.URGENT_HIGH
    }

    fun directionToArrow(direction: String): String = when (direction) {
        "DoubleUp" -> "↑↑"
        "SingleUp" -> "↑"
        "FortyFiveUp" -> "↗"
        "Flat" -> "→"
        "FortyFiveDown" -> "↘"
        "SingleDown" -> "↓"
        "DoubleDown" -> "↓↓"
        else -> "•"
    }

    fun directionLabel(direction: String): String = when (direction) {
        "DoubleUp" -> "rising rapidly"
        "SingleUp" -> "rising"
        "FortyFiveUp" -> "rising slowly"
        "Flat" -> "steady"
        "FortyFiveDown" -> "falling slowly"
        "SingleDown" -> "falling"
        "DoubleDown" -> "falling rapidly"
        else -> "no trend"
    }
}

object NightscoutApi {
    private val SHA1_HEX_REGEX = Regex("^[0-9a-fA-F]{40}$")
    private val TOKEN_PARAM_REGEX = Regex("([?&]token=)[^&\\s]+", RegexOption.IGNORE_CASE)
    private val URL_QUERY_REGEX = Regex("(https?://[^\\s?]+)\\?[^\\s]+", RegexOption.IGNORE_CASE)
    private const val CURRENT_ENTRIES_PATH = "/api/v1/entries/current.json"

    fun normalizeBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""

        val withScheme = if ("://" in trimmed) {
            trimmed
        } else {
            "https://$trimmed"
        }

        return withScheme
            .trimEnd('/')
            .removeSuffix(CURRENT_ENTRIES_PATH)
            .removeSuffix("/api/v1/entries")
            .removeSuffix("/api/v1")
            .trimEnd('/')
    }

    /**
     * Validates that the Nightscout base URL uses HTTPS, has a valid host,
     * and does not contain embedded credentials, query parameters, or fragments.
     */
    fun validateBaseUrl(rawUrl: String, allowBlank: Boolean = false): String? {
        val normalized = normalizeBaseUrl(rawUrl)
        if (normalized.isEmpty()) {
            return if (allowBlank) null else "Enter a Nightscout URL first."
        }

        val uri = try {
            URI(normalized)
        } catch (_: Exception) {
            return "Enter a valid Nightscout HTTPS URL."
        }

        val scheme = uri.scheme?.lowercase()
        if (scheme != "https") {
            return "Nightscout URL must use https://."
        }
        if (uri.host.isNullOrBlank()) {
            return "Nightscout URL must include a valid hostname."
        }
        if (!uri.rawUserInfo.isNullOrEmpty()) {
            return "Do not embed credentials in the Nightscout URL."
        }
        if (!uri.rawQuery.isNullOrEmpty() || !uri.rawFragment.isNullOrEmpty()) {
            return "Enter only the base Nightscout URL (put tokens in the Access Token field)."
        }
        return null
    }

    fun buildCurrentEntryUrl(baseUrl: String, accessToken: String = ""): String {
        val validationError = validateBaseUrl(baseUrl, allowBlank = false)
        require(validationError == null) { validationError ?: "Invalid Nightscout URL" }

        val normalized = normalizeBaseUrl(baseUrl)
        val endpoint = "$normalized$CURRENT_ENTRIES_PATH"
        val cleanToken = accessToken.trim()
        if (cleanToken.isEmpty()) return endpoint

        val encodedToken = URLEncoder.encode(cleanToken, Charsets.UTF_8.name())
        return "$endpoint?token=$encodedToken"
    }

    /**
     * Nightscout expects the API-SECRET HTTP header as a lowercase 40-char SHA-1 hex digest.
     * If the user already supplied a SHA-1 hash, normalize to lowercase; otherwise hash it.
     */
    fun normalizeApiSecretHeader(rawSecret: String): String {
        val trimmed = rawSecret.trim()
        if (trimmed.isEmpty()) return ""
        if (SHA1_HEX_REGEX.matches(trimmed)) return trimmed.lowercase()

        val digest = MessageDigest.getInstance("SHA-1")
            .digest(trimmed.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
    }

    /**
     * Redacts query parameters (such as ?token=...) from exception messages before displaying in UI.
     */
    fun sanitizeErrorMessage(message: String?): String {
        if (message.isNullOrBlank()) return "Unknown error"
        return message
            .replace(TOKEN_PARAM_REGEX, "$1[REDACTED]")
            .replace(URL_QUERY_REGEX, "$1?[REDACTED]")
    }

    fun parseCurrentEntry(jsonBody: String): GlucoseReading? {
        val array = JSONArray(jsonBody)
        if (array.length() == 0) return null

        val entry = array.getJSONObject(0)
        if (!entry.has("sgv") || !entry.has("date")) return null

        val sgv = entry.getInt("sgv")
        val direction = entry.optString("direction", "NONE").ifBlank { "NONE" }
        val dateMillis = entry.getLong("date")
        if (sgv <= 0 || dateMillis <= 0L) return null

        return GlucoseReading(
            sgv = sgv,
            direction = direction,
            timestampMillis = dateMillis
        )
    }
}
