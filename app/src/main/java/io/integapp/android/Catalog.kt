package io.integapp.android

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal data class CatalogApp(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val url: String,
    val sha256: String? = null
)

internal class Catalog(context: Context) {
    private val prefs = context.getSharedPreferences("catalog", Context.MODE_PRIVATE)
    fun entries(): List<CatalogApp> {
        val saved = prefs.getString("index", null)?.let { runCatching { parseCatalog(it) }.getOrNull() }.orEmpty()
        return saved.sortedBy { it.name }
    }

    fun importFrom(input: InputStream): List<CatalogApp> = merge(parseCatalog(input.readCatalogText()))

    fun previewMerge(incoming: List<CatalogApp>): String = encodeCatalog((incoming + entries()).distinctBy { it.id })

    fun merge(incoming: List<CatalogApp>): List<CatalogApp> {
        val encoded = previewMerge(incoming)
        if (!prefs.edit().putString("index", encoded).commit()) throw PackageError(message(R.string.error_catalog_save))
        return entries()
    }
}

internal const val CATALOG_LIMIT = 512 * 1024

internal fun encodeCatalog(apps: List<CatalogApp>): String {
    if (apps.size > 200) throw PackageError(message(R.string.error_catalog_count))
    val json = JSONArray()
    apps.forEach {
        json.put(JSONObject().put("id", it.id).put("name", it.name).put("version", it.version)
            .put("description", it.description).put("url", it.url).put("sha256", it.sha256))
    }
    val encoded = JSONObject().put("format", 1).put("apps", json).toString()
    if (encoded.toByteArray().size > CATALOG_LIMIT) throw PackageError(message(R.string.error_catalog_size))
    return encoded
}
private val sha256Pattern = Regex("[0-9a-fA-F]{64}")

internal fun parseCatalog(text: String): List<CatalogApp> {
    val index = JSONObject(text)
    if (index.opt("format") != 1) throw PackageError(message(R.string.error_catalog_format))
    val apps = index.getJSONArray("apps")
    if (apps.length() !in 1..200) throw PackageError(message(R.string.error_catalog_json_count))
    val entries = List(apps.length()) { position ->
        val item = apps.getJSONObject(position)
        val id = item.textField("id", 80)
        if (!packageId.matches(id)) throw PackageError(message(R.string.error_catalog_id))
        val address = item.textField("url", 2048)
        catalogUrl(address)
        val checksum = item.textField("sha256", 64, optional = true).ifEmpty { null }
        if (checksum != null && !sha256Pattern.matches(checksum)) throw PackageError(message(R.string.error_catalog_checksum))
        CatalogApp(id, item.textField("name", 48), item.textField("version", 40),
            item.textField("description", 240, optional = true), address, checksum?.lowercase())
    }
    if (entries.distinctBy { it.id }.size != entries.size) throw PackageError(message(R.string.error_catalog_duplicate))
    return entries
}

private fun InputStream.readCatalogText(): String {
    val buffer = ByteArray(8192)
    val output = java.io.ByteArrayOutputStream()
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        if (output.size() + count > CATALOG_LIMIT) throw PackageError(message(R.string.error_catalog_size))
        output.write(buffer, 0, count)
    }
    return output.toByteArray().decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
}

internal fun catalogUrl(value: String): URL {
    val parsed = runCatching { java.net.URI(value) }.getOrNull()
    if (parsed == null || !parsed.scheme.equals("https", ignoreCase = true) || parsed.host.isNullOrBlank() ||
        parsed.userInfo != null || parsed.fragment != null || (parsed.port != -1 && parsed.port !in 1..65535)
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
