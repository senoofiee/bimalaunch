package com.ren42377.bimalaunch.security

import java.net.URI
import java.net.URLEncoder

/**
 * Normalizes user-entered Bimasoft portal URLs and applies optional examkey query parameters.
 */
object UrlSanitizer {

    private val EXPLICIT_SCHEME_WITH_SLASHES = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.*")
    private val NON_HTTP_COLON_SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:(?!//|\\d+([/?#]|$)).*")

    /**
     * Normalizes a raw user-entered URL by trimming whitespace and prepending https://
     * when no explicit scheme is supplied. Non-HTTP schemes such as ftp:// are preserved
     * so [isValidWebUrl] rejects them properly.
     */
    fun normalizeBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return ""
        }
        if (EXPLICIT_SCHEME_WITH_SLASHES.matches(trimmed) ||
            NON_HTTP_COLON_SCHEME.matches(trimmed)
        ) {
            return trimmed
        }
        return "https://$trimmed"
    }

    /**
     * Returns true when [rawUrl] normalizes to a syntactically valid http or https URL with a host.
     */
    fun isValidWebUrl(rawUrl: String): Boolean {
        val normalized = normalizeBaseUrl(rawUrl)
        if (normalized.isEmpty() || normalized.any { it.isWhitespace() }) {
            return false
        }
        return try {
            val uri = URI(normalized)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host
            (scheme == "http" || scheme == "https") && !host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Builds the final launch URL for [ExamActivity], appending the examkey query parameter
     * before any URL fragment (#...) only when [examKey] is non-blank and not already present.
     */
    fun buildExamLaunchUrl(baseUrl: String, examKey: String): String {
        val normalized = normalizeBaseUrl(baseUrl)
        val trimmedKey = examKey.trim()
        if (normalized.isEmpty() || trimmedKey.isEmpty()) {
            return normalized
        }
        val uri = try {
            URI(normalized)
        } catch (_: Exception) {
            return normalized
        }
        val existingQuery = uri.rawQuery
        val hasExamKey = existingQuery
            ?.split("&")
            ?.any { param ->
                val parts = param.split("=", limit = 2)
                parts[0].equals("examkey", ignoreCase = true) &&
                    parts.getOrNull(1)?.isNotBlank() == true
            } == true
        if (hasExamKey) {
            return normalized
        }

        val hashIndex = normalized.indexOf('#')
        val withoutFragment = if (hashIndex >= 0) normalized.substring(0, hashIndex) else normalized
        val fragmentSuffix = if (hashIndex >= 0) normalized.substring(hashIndex) else ""

        val encodedKey = URLEncoder.encode(trimmedKey, Charsets.UTF_8.name())
        val separator = when {
            existingQuery.isNullOrEmpty() && !withoutFragment.endsWith("?") -> "?"
            withoutFragment.endsWith("?") || withoutFragment.endsWith("&") -> ""
            else -> "&"
        }
        return "$withoutFragment${separator}examkey=$encodedKey$fragmentSuffix"
    }

    /**
     * Extracts a compact host label for display inside dropdown items.
     */
    fun extractDisplayHost(url: String): String {
        val normalized = normalizeBaseUrl(url)
        return try {
            val uri = URI(normalized)
            val host = uri.host
            if (!host.isNullOrBlank()) host else normalized
        } catch (_: Exception) {
            normalized
        }
    }
}
