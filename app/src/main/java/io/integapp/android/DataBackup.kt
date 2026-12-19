package io.integapp.android

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.CheckedInputStream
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

private const val FULL_VERSION = 2
private const val FULL_LIMIT = 2 * GIB
private const val FULL_ENTRIES = 32_768

internal data class FullBackup(
    val modules: List<InstalledModule>,
    val grants: (MiniApp) -> Set<Capability>,
    val options: (MiniApp) -> Set<String>,
    val validate: (MiniApp) -> InstallPlan
)
internal data class SavedPackage(val plan: InstallPlan, val options: Set<String>, val grants: Set<Capability>)
internal data class AppBackup(
    val id: String, val version: String, val values: Map<String, String>, val bundle: SavedPackage? = null,
    val legacyDataOnly: Boolean = false
)
internal data class DataBackup(
    val apps: List<AppBackup>, val catalog: List<CatalogApp>, val modules: List<InstalledModule> = emptyList()
) {
    fun discard() = apps.forEach { it.bundle?.plan?.app?.directory?.deleteRecursively() }
}
internal data class RestoreSelection(
    val apps: Set<String>, val grants: Set<String>, val licenses: Set<String>,
    val catalog: Boolean, val modules: Boolean
)

// A version label is not proof of package identity. Compare immutable installed assets on IO.
private fun sameAssets(a: MiniApp, b: MiniApp): Boolean {
    fun files(app: MiniApp) = app.assets.walkTopDown().onFail { _, error -> throw error }
        .filter { it.isFile }.associateBy { it.relativeTo(app.assets).invariantSeparatorsPath }
    fun hash(file: File): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest()
    }
    if (a.version != b.version || a.permissions != b.permissions) return false
    val left = files(a)
    val right = files(b)
    return left.isNotEmpty() && left.keys == right.keys && left.all { (name, file) ->
        val other = right.getValue(name)
        file.length() == other.length() && hash(file).contentEquals(hash(other))
    }
}

internal class RestorePlan(val backup: DataBackup, val targets: Map<String, MiniApp>) {
    // ViewModel retains this identity across rotation but not across new previews.
    val reviewId = java.util.UUID.randomUUID().toString()
    val grantTargets = backup.apps.mapNotNull { saved ->
        val app = saved.bundle?.plan?.app ?: return@mapNotNull null
        val target = targets[saved.id]
        saved.id.takeIf { app.permissions.isNotEmpty() && (target == null || sameAssets(target, app)) }
    }.toSet()

    fun preflight(selection: RestoreSelection, modules: Modules, catalog: Catalog) {
        if (selection.modules) modules.previewMerge(backup.modules)
        if (selection.catalog) catalog.previewMerge(backup.catalog)
    }

    fun restore(store: IntegStore, saved: AppBackup, selection: RestoreSelection) {
        check(saved.id in selection.apps)
        val existing = targets[saved.id]
        val bundle = saved.bundle
        val target = existing ?: checkNotNull(bundle).plan.app
        if (existing == null && bundle?.plan?.license != null) check(saved.id in selection.licenses)
        val grants = if (saved.id in selection.grants) {
            check(saved.id in grantTargets)
            checkNotNull(bundle).grants
        } else null
        store.restoreData(target, saved, grants)
        if (existing == null) {
            checkNotNull(bundle)
            store.commitInstallation(bundle.plan, bundle.options)
        }
    }

    // A different version may use a different storage schema. Let the user opt in explicitly.
    val defaults = backup.apps.filter { !it.legacyDataOnly && it.bundle == null && targets[it.id]?.version == it.version }.map { it.id }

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

private fun checkLimit(ok: Boolean) {
    if (!ok) throw PackageError(message(R.string.backup_limit))
}

private class BackupWriter(private val zip: ZipOutputStream) {
    private var entries = 0
    private var total = 0L
    private var data = 0L

    private fun start(path: String, size: Long) {
        total += size
        checkLimit(++entries <= FULL_ENTRIES && total <= FULL_LIMIT)
        zip.putNextEntry(ZipEntry(path))
    }

    fun text(path: String, text: String, limit: Long, userData: Boolean = false) {
        val bytes = text.toByteArray()
        if (userData) data += bytes.size
        checkLimit(bytes.size <= limit && data <= BACKUP_DATA_LIMIT)
        start(path, bytes.size.toLong())
        zip.write(bytes)
        zip.closeEntry()
    }

    private fun file(path: String, file: File, size: Long, sha256: String? = null) {
        require(file.isFile && file.length() == size)
        start(path, size)
        val hash = sha256?.let { MessageDigest.getInstance("SHA-256") }
        val copied = file.inputStream().use { it.copyLimited(zip, size, message(R.string.backup_write_error), hash) }
        require(copied == size && hash?.hexDigest() == sha256)
        zip.closeEntry()
    }

    fun bundle(app: MiniApp, full: FullBackup) {
        require(app.isNative && packageId.matches(app.id))
        val prefix = "packages/${app.id}/"
        val options: Set<String>
        val grants: Set<Capability>
        val plan: InstallPlan
        try {
            options = full.options(app)
            grants = full.grants(app)
            require(File(app.assets, app.entry).isFile)
            plan = full.validate(app)
            require(plan.options.map { it.id }.containsAll(options) && app.permissions.containsAll(grants))
        } catch (error: Exception) {
            throw PackageError(message(R.string.backup_damaged, app.id)).apply { initCause(error) }
        }
        val state = JSONObject().put("options", JSONArray(options.toList())).put("grants", JSONArray(grants.map { it.key }))
        text(prefix + "state.json", state.toString(), 16 * 1024L)
        var count = 0
        for (asset in app.assets.walkTopDown().onFail { _, error -> throw error }.filter { it.isFile }) {
            val path = asset.relativeTo(app.assets).invariantSeparatorsPath
            require(validPackagePath(path) && asset.length() <= packageFileLimit(path))
            checkLimit(++count <= PACKAGE_ENTRY_LIMIT)
            file(prefix + "files/$path", asset, asset.length())
        }
        for (resource in plan.selectedResources(options)) {
            val path = "downloads/${resource.path}"
            try {
                file(prefix + path, File(app.directory, path), resource.bytes, resource.digest)
            } catch (error: IllegalArgumentException) {
                throw PackageError(message(R.string.backup_damaged, app.id)).apply { initCause(error) }
            }
        }
    }
}

internal fun writeBackup(
    output: OutputStream, apps: List<MiniApp>, catalog: List<CatalogApp>,
    full: FullBackup? = null, snapshot: (MiniApp) -> JSONObject
): Int {
    val index = JSONArray()
    ZipOutputStream(output.buffered()).use { zip ->
        val writer = BackupWriter(zip)
        for (app in apps) {
            val data = snapshot(app)
            // Legacy WebView apps cannot be reinstalled. Keep their non-empty data only.
            if (data.length() == 0 && (full == null || !app.isNative)) continue
            checkLimit(index.length() < BACKUP_APPS)
            val record = JSONObject().put("id", app.id).put("version", app.version)
            if (data.length() > 0) {
                val encoded = data.toString()
                storageValues(encoded)
                writer.text("apps/${app.id}.json", encoded, STORAGE_LIMIT, userData = true)
            }
            if (full != null) {
                record.put("data", data.length() > 0)
                if (app.isNative) writer.bundle(app, full) else record.put("legacyDataOnly", true)
            }
            index.put(record)
        }
        if (catalog.isNotEmpty()) writer.text("catalog.json", encodeCatalog(catalog), CATALOG_LIMIT.toLong(), true)
        if (index.length() == 0 && catalog.isEmpty() && full?.modules.isNullOrEmpty()) {
            throw PackageError(message(R.string.backup_empty))
        }
        val manifest = JSONObject().put("format", BACKUP_FORMAT).put("version", if (full == null) BACKUP_VERSION else FULL_VERSION)
            .put("apps", index).put("catalog", catalog.isNotEmpty())
        if (full != null) {
            checkLimit(full.modules.size <= MAX_MODULES)
            val modules = JSONArray()
            for (module in full.modules) {
                val id = module.definition.id
                writer.text("modules/$id.json", module.encoded, MODULE_LIMIT.toLong())
                modules.put(JSONObject().put("id", id).put("enabled", module.enabled))
            }
            manifest.put("modules", modules)
        }
        // Writing the index last prevents interrupted exports from looking complete.
        writer.text("backup.json", manifest.toString(), INDEX_LIMIT, userData = full == null)
    }
    return index.length()
}

private class BackupReader(private val zip: ZipFile) {
    private val entries = zip.entries().asSequence().associateBy { it.name }.toMutableMap()
    private var data = 0L
    init {
        require(entries.size == zip.size())
        var total = 0L
        for (entry in entries.values) {
            require(!entry.isDirectory && entry.name.length <= 300 && entry.size in 0..FULL_LIMIT)
            total += entry.size
            checkLimit(total <= FULL_LIMIT)
        }
    }

    fun complete() = require(entries.isEmpty())

    private fun copy(path: String, output: OutputStream, limit: Long, resource: InstallResource? = null) {
        val entry = requireNotNull(entries.remove(path))
        require(entry.size in 0..limit)
        val crc = CRC32()
        val hash = resource?.let { MessageDigest.getInstance("SHA-256") }
        val size = CheckedInputStream(zip.getInputStream(entry), crc).use {
            it.copyLimited(output, entry.size, message(R.string.backup_invalid), hash)
        }
        require(size == entry.size && crc.value == entry.crc)
        if (resource != null) require(size == resource.bytes && hash?.hexDigest() == resource.digest)
    }

    fun text(path: String, limit: Long, userData: Boolean = false): String {
        val size = requireNotNull(entries[path]).size
        require(size in 1..limit)
        if (userData) data += size
        checkLimit(data <= BACKUP_DATA_LIMIT)
        val buffer = ByteArrayOutputStream(size.toInt())
        copy(path, buffer, limit)
        return buffer.toByteArray().decodeToString(throwOnInvalidSequence = true)
    }

    // Only validated relative paths inside a fresh private staging directory can become files.
    fun bundle(id: String, version: String, staging: File, validate: (File) -> InstallPlan): SavedPackage {
        val prefix = "packages/$id/"
        val state = JSONObject(text(prefix + "state.json", 16 * 1024L))
        val files = entries.keys.filter { it.startsWith(prefix + "files/") }
        require(files.size in 1..PACKAGE_ENTRY_LIMIT)
        for (name in files) {
            val path = name.removePrefix(prefix + "files/")
            require(validPackagePath(path))
            val target = File(staging, "files/$path")
            target.parentFile?.mkdirs()
            require(target.createNewFile())
            target.outputStream().use { copy(name, it, packageFileLimit(path)) }
        }
        val plan = validate(staging)
        require(plan.app.id == id && plan.app.version == version && plan.app.isNative)
        fun keys(field: String, permitted: Set<String>): Set<String> {
            val array = state.getJSONArray(field)
            require(array.length() <= permitted.size)
            return buildSet {
                for (i in 0 until array.length()) {
                    val key = array.opt(i) as? String ?: error("Invalid key")
                    require(key in permitted && add(key))
                }
            }
        }
        val options = keys("options", plan.options.map { it.id }.toSet())
        val grants = keys("grants", plan.app.permissions.map { it.key }.toSet())
        for (resource in plan.selectedResources(options)) {
            val path = "downloads/${resource.path}"
            val target = File(staging, path)
            target.parentFile?.mkdirs()
            require(target.createNewFile())
            target.outputStream().use { copy(prefix + path, it, resource.bytes, resource) }
        }
        return SavedPackage(plan, options, plan.app.permissions.filterTo(mutableSetOf()) { it.key in grants })
    }

    fun modules(records: JSONArray): List<InstalledModule> {
        require(records.length() <= MAX_MODULES)
        return List(records.length()) { i ->
            val item = records.getJSONObject(i)
            val id = item.textField("id", 80)
            require(packageId.matches(id))
            val encoded = text("modules/$id.json", MODULE_LIMIT.toLong())
            val definition = parseModule(encoded)
            require(definition.id == id)
            InstalledModule(definition, encoded, item.opt("enabled") as Boolean)
        }
    }
}

/** The caller owns staged packages only after the entire archive passes validation. */
internal fun readBackup(
    input: InputStream, cacheDir: File,
    stage: () -> File = { error("Missing staging directory") },
    validate: (File) -> InstallPlan = { error("Missing package validator") }
): DataBackup {
    val temp = File.createTempFile("integ-backup-", ".zip", cacheDir)
    val pending = mutableListOf<File>()
    try {
        temp.outputStream().buffered().use { input.copyLimited(it, FULL_LIMIT + 32 * MIB, message(R.string.backup_limit)) }
        val result = ZipFile(temp).use { zip ->
            checkLimit(zip.size() in 2..FULL_ENTRIES)
            val reader = BackupReader(zip)
            val source = reader.text("backup.json", INDEX_LIMIT)
            val index = JSONObject(source)
            require(index.opt("format") == BACKUP_FORMAT)
            val full = when (index.opt("version")) {
                BACKUP_VERSION -> false
                FULL_VERSION -> true
                else -> throw PackageError(message(R.string.backup_version))
            }
            if (!full) checkLimit(temp.length() <= BACKUP_FILE_LIMIT && zip.size() <= BACKUP_APPS + 2)
            val records = index.getJSONArray("apps")
            checkLimit(records.length() <= BACKUP_APPS)
            val seenIds = mutableSetOf<String>()
            val apps = List(records.length()) { position ->
                val item = records.getJSONObject(position)
                val id = item.textField("id", 80)
                require(packageId.matches(id) && seenIds.add(id))
                val version = item.textField("version", 40)
                val values = if (!full || (item.opt("data") as Boolean)) {
                    storageValues(reader.text("apps/$id.json", STORAGE_LIMIT, true))
                } else emptyMap()
                val legacy = item.has("legacyDataOnly")
                if (legacy) require(full && item.opt("legacyDataOnly") == true && values.isNotEmpty())
                val bundle = if (full && !legacy) reader.bundle(id, version, stage().also { pending.add(it) }, validate) else null
                AppBackup(id, version, values, bundle, legacy)
            }
            val catalog = when (index.opt("catalog")) {
                true -> parseCatalog(reader.text("catalog.json", CATALOG_LIMIT.toLong(), true))
                false -> emptyList()
                else -> error("Invalid catalog flag")
            }
            val modules = if (full) reader.modules(index.getJSONArray("modules")) else emptyList()
            reader.complete()
            require(apps.isNotEmpty() || catalog.isNotEmpty() || modules.isNotEmpty())
            DataBackup(apps, catalog, modules)
        }
        pending.clear()
        return result
    } catch (_: StackOverflowError) {
        throw PackageError(message(R.string.backup_invalid))
    } finally {
        temp.delete()
        pending.forEach { it.deleteRecursively() }
    }
}
