package io.integapp.android

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

private const val BACKUP_FORMAT = "io.integapp.backup"
private const val BACKUP_VERSION = 1
private const val BACKUP_APPS = 256
private const val BACKUP_DATA_LIMIT = 16 * MIB
private const val BACKUP_FILE_LIMIT = 18 * MIB
private const val INDEX_LIMIT = 128 * 1024L

internal data class AppBackup(val id: String, val version: String, val values: Map<String, String>)
internal data class DataBackup(val apps: List<AppBackup>, val catalog: List<CatalogApp>)
internal data class RestorePlan(val backup: DataBackup, val targets: Map<String, MiniApp>) {
    // A different version may use a different storage schema. Let the user opt in explicitly.
    val defaults = backup.apps.filter { targets[it.id]?.version == it.version }.map { it.id }

    // Resolve only against the instances shown to the user, never a later reinstall of the same ID.
    fun selected(ids: Set<String>): List<Pair<MiniApp, AppBackup>> = backup.apps.mapNotNull { saved ->
        if (saved.id in ids) targets[saved.id]?.let { it to saved } else null
    }
}

// The store is a flat string map. Bound its size as we parse, before allocating an
// arbitrary object tree. Android's JSONObject would silently overwrite duplicate keys.
private fun storageValues(source: String): Map<String, String> {
    val reader = JSONTokener(source)
    fun string(): String {
        require(reader.nextClean() == '"')
        return reader.nextString('"')
    }
    val values = linkedMapOf<String, String>()
    require(reader.nextClean() == '{')
    while (true) {
        require(values.size < STORAGE_ENTRIES)
        val key = string()
        require(key.isNotBlank() && key.length <= STORAGE_KEY_LIMIT && key !in values)
        require(reader.nextClean() == ':')
        val value = string()
        require(value.length <= STORAGE_VALUE_LIMIT)
        values[key] = value
        val separator = reader.nextClean()
        if (separator == '}') break
        require(separator == ',')
    }
    require(reader.nextClean() == '\u0000')
    require(JSONObject(values).toString().toByteArray().size <= STORAGE_LIMIT)
    return values
}

/** Only saved key/value data and catalog entries travel. Never copy a package directory or preferences. */
internal fun writeBackup(
    output: OutputStream,
    apps: List<MiniApp>,
    catalog: List<CatalogApp>,
    snapshot: (MiniApp) -> JSONObject
): Int {
    val index = JSONArray()
    var total = 0L
    ZipOutputStream(output.buffered()).use { zip ->
        fun put(path: String, text: String, limit: Long) {
            val bytes = text.toByteArray()
            total += bytes.size
            if (bytes.size > limit || total > BACKUP_DATA_LIMIT) throw PackageError(message(R.string.backup_limit))
            zip.putNextEntry(ZipEntry(path))
            zip.write(bytes)
            zip.closeEntry()
        }
        for (app in apps) {
            val data = snapshot(app)
            if (data.length() == 0) continue
            if (index.length() >= BACKUP_APPS) throw PackageError(message(R.string.backup_limit))
            val encoded = data.toString()
            storageValues(encoded)
            put("apps/${app.id}.json", encoded, STORAGE_LIMIT)
            index.put(JSONObject().put("id", app.id).put("version", app.version))
        }
        if (catalog.isNotEmpty()) put("catalog.json", encodeCatalog(catalog), CATALOG_LIMIT.toLong())
        if (index.length() == 0 && catalog.isEmpty()) throw PackageError(message(R.string.backup_empty))
        // Write the index last so an interrupted export cannot look like a smaller valid backup.
        val manifest = JSONObject().put("format", BACKUP_FORMAT).put("version", BACKUP_VERSION)
            .put("apps", index).put("catalog", catalog.isNotEmpty())
        put("backup.json", manifest.toString(), INDEX_LIMIT)
    }
    return index.length()
}

/** Validate the entire archive before presenting a restore. No archive path is used as a local filename. */
internal fun readBackup(input: InputStream, cacheDir: File): DataBackup {
    val temp = File.createTempFile("integ-backup-", ".zip", cacheDir)
    try {
        temp.outputStream().buffered().use { input.copyLimited(it, BACKUP_FILE_LIMIT, message(R.string.backup_limit)) }
        return ZipFile(temp).use { zip ->
            require(zip.size() in 2..BACKUP_APPS + 2)
            val entries = zip.entries().asSequence().associateBy { it.name }.toMutableMap()
            require(entries.size == zip.size())
            var total = 0L
            fun read(path: String, limit: Long): String {
                val entry = requireNotNull(entries.remove(path))
                require(entry.size in 1..limit)
                total += entry.size
                if (total > BACKUP_DATA_LIMIT) throw PackageError(message(R.string.backup_limit))
                val buffer = ByteArrayOutputStream(entry.size.toInt())
                zip.getInputStream(entry).use { it.copyLimited(buffer, entry.size, message(R.string.backup_invalid)) }
                val bytes = buffer.toByteArray()
                require(bytes.size.toLong() == entry.size && CRC32().apply { update(bytes) }.value == entry.crc)
                return bytes.decodeToString(throwOnInvalidSequence = true)
            }
            val index = JSONObject(read("backup.json", INDEX_LIMIT))
            require(index.opt("format") == BACKUP_FORMAT)
            if (index.opt("version") != BACKUP_VERSION) throw PackageError(message(R.string.backup_version))
            val records = index.getJSONArray("apps")
            require(records.length() <= BACKUP_APPS)
            val apps = List(records.length()) { position ->
                val item = records.getJSONObject(position)
                val id = item.textField("id", 80)
                require(packageId.matches(id))
                val version = item.textField("version", 40)
                AppBackup(id, version, storageValues(read("apps/$id.json", STORAGE_LIMIT)))
            }
            val catalog = when (index.opt("catalog")) {
                true -> parseCatalog(read("catalog.json", CATALOG_LIMIT.toLong()))
                false -> emptyList()
                else -> error("Invalid catalog flag")
            }
            require(entries.isEmpty() && (apps.isNotEmpty() || catalog.isNotEmpty()))
            DataBackup(apps, catalog)
        }
    } catch (_: StackOverflowError) {
        // Android's JSONObject parser has no nesting guard on older releases.
        throw PackageError(message(R.string.backup_invalid))
    } finally {
        temp.delete()
    }
}
