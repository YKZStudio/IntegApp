package io.integapp.android

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import kotlinx.coroutines.CancellationException

private const val MAX_SOURCES = 5
private const val MAX_PENDING = 20

private data class CatalogSource(val url: String, val keys: Set<String>)

private fun downloadCatalog(url: String): List<CatalogApp> =
    downloadHttps(url, CATALOG_LIMIT.toLong()) { parseCatalog(it.readCatalogText()) }

internal class Catalog(context: Context) {
    private val prefs = context.getSharedPreferences("catalog", Context.MODE_PRIVATE)

    private fun read(key: String) = prefs.getString(key, null)?.let {
        runCatching { parseCatalog(it) }.getOrNull()
    }.orEmpty()

    fun entries() = read("index").sortedBy { it.name }
    fun pending() = read("pending")
    fun urls() = sources().map { it.url }

    // Subscriptions are local state, never read from an imported catalog or backup.
    private fun sources(): List<CatalogSource> = runCatching {
        val list = JSONArray(prefs.getString("sources", null) ?: "[]")
        require(list.length() <= MAX_SOURCES)
        List(list.length()) { i ->
            val item = list.getJSONObject(i)
            val url = item.getString("url")
            catalogUrl(url)
            val keys = item.getJSONArray("keys")
            CatalogSource(url, List(keys.length()) { keys.getString(it) }.toSet())
        }
    }.getOrDefault(emptyList())

    private fun SharedPreferences.Editor.save(sources: List<CatalogSource>? = null) {
        if (sources != null) putString("sources", JSONArray(sources.map {
            JSONObject().put("url", it.url).put("keys", JSONArray(it.keys))
        }).toString())
        if (!commit()) throw PackageError(message(R.string.error_catalog_save))
    }

    fun forgetSource(url: String) = prefs.edit().save(sources().filterNot { it.url == url })

    fun importFrom(input: InputStream) = merge(parseCatalog(input.readCatalogText()))

    fun importLink(address: String, fetch: (String) -> List<CatalogApp> = ::downloadCatalog): List<CatalogApp> {
        val url = address.trim()
        catalogUrl(url)
        val sources = urls()
        if (sources.size >= MAX_SOURCES && url !in sources) throw PackageError(message(R.string.catalog_source_limit))
        return publish(fetch(url), url)
    }

    fun previewMerge(incoming: List<CatalogApp>): String {
        val current = entries().associateBy { it.key }
        if (incoming.any { !it.official && current[it.key]?.official == true }) {
            throw PackageError(message(R.string.catalog_protected))
        }
        return encodeCatalog((incoming + current.values).distinctBy { it.key })
    }

    fun merge(incoming: List<CatalogApp>) = publish(incoming, null)

    private fun publish(incoming: List<CatalogApp>, source: String?, remaining: List<CatalogApp>? = null): List<CatalogApp> {
        val encoded = previewMerge(incoming)
        val keys = incoming.map { it.key }.toSet()
        val sources = sources().map {
            it.copy(keys = if (source == it.url) it.keys + keys else it.keys - keys)
        }.toMutableList()
        if (source != null && sources.none { it.url == source }) sources.add(CatalogSource(source, keys))
        val editor = prefs.edit().putString("index", encoded)
        if (remaining != null) editor.setPending(remaining)
        editor.save(sources)
        return entries()
    }

    /** Refresh each source independently; a broken feed keeps its last good entries. A source
     * may add new IDs, but never take over an ID published by a different source or a file. */
    fun refresh(fetch: (String) -> List<CatalogApp> = ::downloadCatalog): Int {
        var failures = 0
        for (source in sources()) {
            try {
                val installed = entries().associateBy { it.key }
                val incoming = fetch(source.url).filter { app ->
                    val current = installed[app.key]
                    current == null || (app.key in source.keys && compareAppVersions(app.version, current.version) >= 0)
                }
                if (incoming.isNotEmpty()) publish(incoming, source.url)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failures++
            }
        }
        return failures
    }

    private fun SharedPreferences.Editor.setPending(queue: List<CatalogApp>) {
        if (queue.isEmpty()) remove("pending") else putString("pending", encodeCatalog(queue))
    }

    fun submit(text: String) {
        val entry = parseSubmission(text)
        val queue = pending()
        if (queue.size >= MAX_PENDING) throw PackageError(message(R.string.catalog_pending_limit))
        if (queue.any { it.key == entry.key }) throw PackageError(message(R.string.error_catalog_duplicate))
        val encoded = encodeCatalog(queue + entry)
        prefs.edit().putString("pending", encoded).save()
    }

    fun review(entry: CatalogApp, accept: Boolean): List<CatalogApp> {
        val queue = pending()
        require(entry in queue && entry.sha256 != null)
        val remaining = queue - entry
        if (accept) return publish(listOf(entry), null, remaining)
        prefs.edit().apply { setPending(remaining) }.save()
        return entries()
    }
}
