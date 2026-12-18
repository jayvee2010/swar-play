package com.swarplay.core

import java.net.URI

/**
 * Where and how to upload a session-history export to the companion backend in `backend/`.
 *
 * Only `http://` and `https://` URLs with a host are accepted; trailing slashes are stripped
 * so [sessionsEndpoint] is always well formed.
 */
data class UploadTarget(val baseUrl: String, val token: String? = null) {
    val sessionsEndpoint: String get() = "$baseUrl/api/v1/sessions"

    init {
        val uri = try {
            URI(baseUrl)
        } catch (e: Exception) {
            throw IllegalArgumentException("backend URL is not a valid URL")
        }
        require(uri.scheme == "http" || uri.scheme == "https") {
            "backend URL must start with http:// or https://"
        }
        require(!uri.host.isNullOrBlank()) { "backend URL must include a host" }
    }

    companion object {
        /**
         * Parses user input from the home screen. Returns null for a blank or invalid URL;
         * a blank token becomes null. Token text is never logged.
         */
        fun parse(rawUrl: String, rawToken: String = ""): UploadTarget? {
            val url = rawUrl.trim().trimEnd('/')
            if (url.isEmpty()) return null
            val token = rawToken.trim().ifEmpty { null }
            return runCatching { UploadTarget(url, token) }.getOrNull()
        }
    }
}

/** What happened when a history document was posted to the backend. */
data class UploadOutcome(
    val accepted: Boolean,
    val added: Int = 0,
    val duplicates: Int = 0,
    val total: Int = 0,
    val message: String
)

/**
 * Turns the backend's HTTP status and response body into an [UploadOutcome].
 * Pure Kotlin so every response shape is unit tested without a network.
 */
object UploadResponse {
    fun parse(statusCode: Int, body: String): UploadOutcome {
        val fields = runCatching { MiniJson.parse(body) }.getOrNull() as? Map<*, *>
        return when (statusCode) {
            200, 201 -> {
                val added = fields?.int("added")
                val duplicates = fields?.int("duplicates")
                val total = fields?.int("total")
                if (added == null || duplicates == null || total == null) {
                    UploadOutcome(
                        accepted = false,
                        message = "Backend answered HTTP $statusCode but the response was not understood."
                    )
                } else {
                    UploadOutcome(
                        accepted = true,
                        added = added,
                        duplicates = duplicates,
                        total = total,
                        message = "Uploaded to backend: $added new, $duplicates duplicate(s), $total stored in total."
                    )
                }
            }
            400 -> UploadOutcome(
                accepted = false,
                message = "Backend rejected the history: ${fields?.text("error") ?: "invalid payload"}."
            )
            401 -> UploadOutcome(false, message = "Backend requires a valid token (HTTP 401).")
            413 -> UploadOutcome(false, message = "Backend rejected the history as too large (HTTP 413).")
            else -> UploadOutcome(false, message = "Unexpected backend response (HTTP $statusCode).")
        }
    }

    private fun Map<*, *>.int(key: String): Int? = when (val raw = get(key)) {
        is Long -> if (raw in Int.MIN_VALUE..Int.MAX_VALUE) raw.toInt() else null
        else -> null
    }

    private fun Map<*, *>.text(key: String): String? = get(key) as? String
}
