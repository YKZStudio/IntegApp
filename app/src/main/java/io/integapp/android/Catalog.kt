package io.integapp.android

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal const val CATALOG_LIMIT = 512 * 1024
internal const val SUBMISSION_LIMIT = 32 * 1024
private val sha256Pattern = Regex("[0-9a-fA-F]{64}")

internal data class CatalogRelease(val version: String, val notes: String, val date: String = "")

internal data class CatalogApp(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val url: String,
    val sha256: String? = null,
    val author: String = "",
    val category: String = "",
    val screenshots: List<String> = emptyList(),
    val history: List<CatalogRelease> = emptyList(),
    val isModule: Boolean = false,
    val signature: String? = null
) {
    val type get() = if (isModule) "module" else "app"
    val key get() = "$type:$id"
    // Never copy a trust bit from JSON, the queue, a backup, or even a data class copy.
    val official by lazy { signature != null && verifyCatalogSignature(this) }

    fun matches(term: String) = listOf(name, id, description, author, category, version).any {
        it.contains(term.trim(), ignoreCase = true)
    }

    fun hasUpdate(installed: String?) = !isModule && installed != null && compareAppVersions(version, installed) > 0
}

internal fun encodeCatalog(apps: List<CatalogApp>): String {
    if (apps.size > 200) throw PackageError(message(R.string.error_catalog_count))
    val json = JSONArray()
    apps.forEach { app ->
        val item = JSONObject().put("id", app.id).put("name", app.name).put("version", app.version)
            .put("description", app.description).put("url", app.url).put("sha256", app.sha256)
        if (app.isModule) item.put("type", "module")
        if (app.author.isNotEmpty()) item.put("author", app.author)
        if (app.category.isNotEmpty()) item.put("category", app.category)
        if (app.screenshots.isNotEmpty()) item.put("screenshots", JSONArray(app.screenshots))
        if (app.history.isNotEmpty()) item.put("history", JSONArray(app.history.map {
            JSONObject().put("version", it.version).put("date", it.date).put("notes", it.notes)
        }))
        if (app.signature != null) item.put("signature", app.signature)
        json.put(item)
    }
    val encoded = JSONObject().put("format", 1).put("apps", json).toString()
    if (encoded.toByteArray().size > CATALOG_LIMIT) throw PackageError(message(R.string.error_catalog_size))
    return encoded
}

private fun catalogJson(text: String, max: Int): JSONObject {
    if (text.length > max || text.toByteArray().size > max) throw PackageError(message(R.string.error_catalog_size))
    return readBoundedJson(text.removePrefix("\uFEFF")) as JSONObject
}

internal fun parseCatalog(text: String): List<CatalogApp> = parseCatalogJson {
    val index = catalogJson(text, CATALOG_LIMIT)
    if (index.opt("format") != 1) throw PackageError(message(R.string.error_catalog_format))
    val apps = index.getJSONArray("apps")
    if (apps.length() !in 1..200) throw PackageError(message(R.string.error_catalog_json_count))
    val entries = List(apps.length()) { parseEntry(apps.getJSONObject(it)) }
    if (entries.distinctBy { it.key }.size != entries.size) throw PackageError(message(R.string.error_catalog_duplicate))
    entries
}

internal fun parseSubmission(text: String): CatalogApp = parseCatalogJson {
    val item = catalogJson(text, SUBMISSION_LIMIT)
    val entry = if (item.has("apps")) parseCatalog(text).single() else parseEntry(item)
    if (entry.sha256 == null) throw PackageError(message(R.string.error_catalog_checksum))
    entry
}

private inline fun <T> parseCatalogJson(block: () -> T): T = try {
    block()
} catch (error: PackageError) {
    throw error
} catch (_: Exception) {
    throw PackageError(message(R.string.catalog_import_error))
}

private fun parseEntry(item: JSONObject): CatalogApp {
    val id = item.textField("id", 80)
    if (!packageId.matches(id)) throw PackageError(message(R.string.error_catalog_id))
    val isModule = when (item.opt("type")) {
        null, "app" -> false
        "module" -> true
        else -> throw PackageError(message(R.string.catalog_import_error))
    }
    val address = item.textField("url", 2048)
    catalogUrl(address)
    val checksum = item.textField("sha256", 64, optional = true).ifEmpty { null }
    if (checksum == null && isModule || checksum != null && !sha256Pattern.matches(checksum)) {
        throw PackageError(message(R.string.error_catalog_checksum))
    }
    val screenshots = if (item.has("screenshots")) item.getJSONArray("screenshots") else JSONArray()
    val history = if (item.has("history")) item.getJSONArray("history") else JSONArray()
    require(screenshots.length() <= 6 && history.length() <= 20)
    val app = CatalogApp(
        id, item.textField("name", 48), item.textField("version", 40),
        item.textField("description", 240, true), address, checksum?.lowercase(),
        item.textField("author", 80, true), item.textField("category", 40, true),
        List(screenshots.length()) { index ->
            val image = screenshots.opt(index) as? String ?: throw PackageError(message(R.string.error_url))
            catalogUrl(image)
            image
        },
        List(history.length()) { index ->
            val release = history.getJSONObject(index)
            CatalogRelease(release.textField("version", 40), release.textField("notes", 480, true), release.textField("date", 24, true))
        },
        isModule, if (item.has("signature")) item.textField("signature", 684) else null
    )
    if (app.signature != null && !app.official) throw PackageError(message(R.string.catalog_bad_signature))
    return app
}

internal fun InputStream.readCatalogText(): String {
    val output = ByteArrayOutputStream()
    copyLimited(output, CATALOG_LIMIT.toLong(), message(R.string.error_catalog_size))
    return output.toByteArray().decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
}

internal fun catalogUrl(value: String): URL {
    val parsed = if (value.length <= 2048) runCatching { java.net.URI(value) }.getOrNull() else null
    if (parsed == null || !parsed.scheme.equals("https", ignoreCase = true) || parsed.host.isNullOrBlank() ||
        parsed.userInfo != null || parsed.rawAuthority?.contains('@') == true || parsed.fragment != null ||
        (parsed.port != -1 && parsed.port !in 1..65535)
    ) throw PackageError(message(R.string.error_url))
    return parsed.toURL()
}

internal fun <T> downloadHttps(address: String, limit: Long, handle: (InputStream) -> T): T {
    var url = catalogUrl(address.trim())
    repeat(6) {
        val connection = url.openConnection() as HttpsURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        try {
            when (val status = connection.responseCode) {
                200 -> {
                    if (connection.contentLengthLong > limit) throw PackageError(message(R.string.error_transfer_size))
                    return connection.inputStream.use(handle)
                }
                301, 302, 303, 307, 308 -> {
                    val location = connection.getHeaderField("Location") ?: throw PackageError(message(R.string.error_redirect_location))
                    url = catalogUrl(URL(url, location).toExternalForm())
                }
                else -> throw PackageError(message(R.string.error_http, status))
            }
        } finally {
            connection.disconnect()
        }
    }
    throw PackageError(message(R.string.error_redirect_count))
}
