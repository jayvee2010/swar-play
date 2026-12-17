package com.swarplay.data

import com.swarplay.core.UploadOutcome
import com.swarplay.core.UploadResponse
import com.swarplay.core.UploadTarget
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Blocking HTTP upload of a session-history document to the backend in `backend/`.
 *
 * Uses [HttpURLConnection] so no networking dependency is added. Call from a background
 * thread; the home screen wraps it in a plain thread and reports the outcome on the UI thread.
 * The payload is the same aggregate-only export document the user can share manually.
 */
class BackendUploader {
    fun upload(target: UploadTarget, payload: String): UploadOutcome {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(target.sessionsEndpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                target.token?.let { setRequestProperty("Authorization", "Bearer $it") }
            }
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            UploadResponse.parse(status, body)
        } catch (e: IOException) {
            UploadOutcome(accepted = false, message = "Could not reach backend: ${e.message ?: "network error"}.")
        } catch (e: IllegalArgumentException) {
            UploadOutcome(accepted = false, message = "Backend URL is not valid.")
        } catch (e: SecurityException) {
            UploadOutcome(accepted = false, message = "Network permission missing.")
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        const val CONNECT_TIMEOUT_MS = 5_000
        const val READ_TIMEOUT_MS = 10_000
    }
}
