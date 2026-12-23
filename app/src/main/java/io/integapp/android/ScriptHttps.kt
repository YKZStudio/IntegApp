package io.integapp.android

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

private const val MAX_REQUESTS = 4
private const val RESPONSE_BYTES = 32 * 1024
internal typealias ScriptConnection = (URL) -> HttpsURLConnection
internal fun openScriptConnection(url: URL) = url.openConnection() as HttpsURLConnection

internal fun scriptUrl(value: String): URL {
    if (value.length > 2048 || value.any { it.isISOControl() || it.isWhitespace() } || '\\' in value) {
        throw PackageError(message(R.string.error_url))
    }
    return catalogUrl(value)
}

internal fun scriptBody(value: String): ByteArray = value.toByteArray().also {
    if (it.size > 8192) throw PackageError(message(R.string.error_script_body))
}

/** One budget per run, including loop iterations. Do not reuse catalog credentials or follow redirects. */
internal class ScriptHttps(
    private val granted: () -> Boolean,
    private val connect: ScriptConnection = ::openScriptConnection,
    private val checkRunning: () -> Unit = {}
) {
    private var requests = 0

    private fun requireGrant() {
        checkRunning()
        if (!granted()) throw PackageError(message(R.string.runner_enable_permission, message(Capability.Https.label)))
    }

    fun request(address: String, body: String?): String {
        if (++requests > MAX_REQUESTS) throw PackageError(message(R.string.error_script_requests, MAX_REQUESTS))
        val url = scriptUrl(address)
        val payload = body?.let(::scriptBody)
        requireGrant()
        val start = System.nanoTime()
        fun checkpoint() {
            checkRunning()
            if (System.nanoTime() - start > 12_000_000_000L) throw PackageError(message(R.string.error_script_network))
        }
        try {
            val connection = connect(url)
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = 5_000
                connection.readTimeout = 5_000
                connection.requestMethod = if (payload == null) "GET" else "POST"
                connection.setRequestProperty("Accept-Encoding", "identity")
                if (payload != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    connection.setFixedLengthStreamingMode(payload.size)
                    connection.outputStream.use { it.write(payload) }
                }
                val status = connection.responseCode
                if (status !in 200..299) throw PackageError(message(R.string.error_http, status))
                if (connection.contentLengthLong > RESPONSE_BYTES) throw PackageError(message(R.string.error_script_response))
                val output = ByteArrayOutputStream()
                connection.inputStream.use { input ->
                    val buffer = ByteArray(4096)
                    while (true) {
                        checkpoint()
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (output.size() + count > RESPONSE_BYTES) throw PackageError(message(R.string.error_script_response))
                        output.write(buffer, 0, count)
                    }
                }
                checkpoint()
                requireGrant()
                val text = output.toByteArray().decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
                if (text.length > INPUT_LIMIT) throw PackageError(message(R.string.error_script_response))
                return text
            } finally {
                connection.disconnect()
            }
        } catch (_: IOException) {
            checkRunning()
            throw PackageError(message(R.string.error_script_network))
        }
    }
}
