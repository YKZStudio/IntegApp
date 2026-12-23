package io.integapp.android

import android.Manifest
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipFile

enum class Capability(
    val key: String,
    @get:androidx.annotation.StringRes val label: Int,
    @get:androidx.annotation.StringRes val description: Int
) {
    Https("https", R.string.permission_https, R.string.permission_https_help),
    Camera("camera", R.string.permission_camera, R.string.permission_camera_help),
    Notifications("notifications", R.string.permission_notifications, R.string.permission_notifications_help),
    Clipboard("clipboard", R.string.permission_clipboard, R.string.permission_clipboard_help),
    ReadFile("fileRead", R.string.permission_read_file, R.string.permission_read_file_help),
    WriteFile("fileWrite", R.string.permission_write_file, R.string.permission_write_file_help),
    Shizuku("shizuku", R.string.permission_shizuku, R.string.permission_shizuku_help),
    Root("root", R.string.permission_root, R.string.permission_root_help),
    Dhizuku("dhizuku", R.string.permission_dhizuku, R.string.permission_dhizuku_help);

    val androidPermission: String?
        get() = when (this) {
            Camera -> Manifest.permission.CAMERA
            Notifications -> if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else null
            else -> null
        }
}

data class MiniApp(
    val format: Int,
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val entry: String,
    val permissions: Set<Capability>,
    val directory: File,
    val instance: String,
    val icon: String?,
    val debuggable: Boolean = true,
    // Keep the shortcut/notification instance stable, but invalidate stale editors on update.
    val revision: String = instance,
    val author: String = "",
    val signer: String? = null,
    val dataVersion: Int = 1,
    val changelog: String = ""
) {
    val assets get() = File(directory, "files")
    val isNative get() = format == 2
    val iconFile get() = icon?.let { File(assets, it) }
}

internal class PackageError(val text: UiText) : Exception()

internal val packageId = Regex("[a-z][a-z0-9]*(?:[.-][a-z0-9]+)+")
private val packageSegment = Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}")

internal fun validPackagePath(path: String): Boolean =
    path.length in 1..200 && path.split('/').all { packageSegment.matches(it) }

private fun fileExtension(path: String): String = path.substringAfterLast('.', "").lowercase()

internal fun packageFileLimit(path: String): Long = when {
    path == "manifest.json" -> MANIFEST_LIMIT
    path.startsWith("data/") -> PACKED_RESOURCE_LIMIT
    fileExtension(path) in setOf("json", "png", "txt") -> 8 * MIB
    else -> throw PackageError(message(R.string.error_package_extensions))
}

internal fun JSONObject.textField(key: String, max: Int, optional: Boolean = false): String {
    if (optional && !has(key)) return ""
    val value = opt(key) as? String ?: throw PackageError(message(R.string.error_manifest_string, key))
    if ((!optional && value.isBlank()) || value.length > max || value.any {
            it.isISOControl() || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069'
        }) {
        throw PackageError(message(R.string.error_manifest_characters, key))
    }
    return value.trim()
}

internal const val STORAGE_ENTRIES = 512
internal const val STORAGE_LIMIT = 4 * MIB
internal const val STORAGE_KEY_LIMIT = 100
internal const val STORAGE_VALUE_LIMIT = 65_536

class IntegStore private constructor(private val context: Context) {
    private val root = File(context.filesDir, "miniapps").apply { mkdirs() }
    private val locale: java.util.Locale get() {
        val prefs = context.getSharedPreferences("host", Context.MODE_PRIVATE)
        val language = AppLanguage.fromPreference(prefs?.getString(AppLanguage.PreferenceKey, null))
        return language.tag?.let(java.util.Locale::forLanguageTag) ?: java.util.Locale.getDefault()
    }

    @Synchronized
    fun all(): List<MiniApp> = root.listFiles().orEmpty()
        .filter { it.isDirectory && packageId.matches(it.name) }
        .mapNotNull { record -> runCatching { openRecord(record) }.getOrNull() }
        .sortedWith(compareBy({ it.name.lowercase() }, { it.id }))

    // Unlike the library UI, a backup must never silently omit an unreadable installation.
    @Synchronized
    internal fun backupApps(): List<MiniApp> = checkNotNull(root.listFiles())
        .filter { it.isDirectory && packageId.matches(it.name) }
        .map { directory ->
            try {
                openRecord(directory)
            } catch (_: Exception) {
                throw PackageError(message(R.string.backup_damaged, directory.name))
            }
        }.sortedBy { it.id }

    @Synchronized
    fun find(instance: String): MiniApp? = all().find { it.instance == instance }

    internal fun prepare(input: InputStream, expected: CatalogApp?, progress: (InstallProgress) -> Unit): InstallPlan {
        val staging = newStaging()
        try {
            val digest = expected?.sha256?.let { MessageDigest.getInstance("SHA-256") }
            val archive = File(staging, "archive.zip")
            archive.outputStream().buffered().use {
                input.copyLimited(it, PACKAGE_LIMIT, message(R.string.error_package_size, sizeLabel(PACKAGE_LIMIT)), digest) { bytes ->
                    progress(InstallProgress(message(R.string.install_reading), bytes))
                }
            }
            if (digest != null && digest.hexDigest() != expected.sha256) {
                throw PackageError(message(R.string.error_package_checksum))
            }
            progress(InstallProgress(message(R.string.install_unpacking)))
            val files = File(staging, "files").apply { mkdir() }
            unpack(archive, files)
            check(archive.delete())
            return validateStaged(staging, expected, allowExisting = false)
        } catch (error: Exception) {
            staging.deleteRecursively()
            throw error
        }
    }

    internal fun newStaging(): File = File(root, ".import-${UUID.randomUUID()}").also {
        if (!it.mkdir()) throw PackageError(message(R.string.error_install_directory))
    }

    internal fun validateStaged(staging: File, expected: CatalogApp?, allowExisting: Boolean): InstallPlan {
        File(staging, "instance").writeText(UUID.randomUUID().toString())
        val app = openRecord(staging)
        if (!app.isNative) throw PackageError(message(R.string.error_package_native_format))
        if (expected != null && (app.id != expected.id || app.version != expected.version)) {
            throw PackageError(message(R.string.error_package_identity))
        }
        val plan = validatePackage(app)
        // Backup previews must never turn an offline restore into a package replacement.
        return if (allowExisting) plan else reviewReplacement(plan)
    }

    @Synchronized
    internal fun reviewReplacement(plan: InstallPlan): InstallPlan {
        val live = File(root, plan.app.id)
        if (!live.exists()) return plan
        val previous = openRecord(live)
        val options = readObject(File(live, "install.json")).optJSONObject("options")
        return plan.updating(previous, grants(previous), options)
    }

    internal fun validatePackage(app: MiniApp): InstallPlan {
        NativeLayout.load(File(app.assets, app.entry), app.permissions, app.assets, locale)
        app.iconFile?.let { icon ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(icon.path, bounds)
            if (bounds.outMimeType != "image/png" ||
                bounds.outWidth !in 1..512 || bounds.outHeight !in 1..512
            ) throw PackageError(message(R.string.error_package_icon_size))
        }
        return readInstallPlan(app)
    }

    internal fun finish(
        plan: InstallPlan,
        selection: Set<String>,
        accepted: Boolean,
        consent: InstallConsent = InstallConsent(),
        progress: (InstallProgress) -> Unit
    ): MiniApp {
        if (!plan.accepts(consent)) throw PackageError(message(R.string.error_update_consent))
        if (plan.license != null && !accepted) throw PackageError(message(R.string.error_install_license))
        if (selection.any { id -> plan.options.none { it.id == id } }) throw PackageError(message(R.string.error_install_option))
        val app = plan.app
        val required = plan.selectedResources(selection)
        if (required.isNotEmpty() && required.sumOf { it.bytes } > root.usableSpace) {
            throw PackageError(message(R.string.error_download_space))
        }
        val resourceDir = File(app.directory, "downloads")
        try {
            for ((index, item) in required.withIndex()) {
                val label = message(R.string.install_downloading, index + 1, required.size, item.path)
                progress(InstallProgress(label, total = item.bytes))
                val dest = File(resourceDir, item.path)
                dest.parentFile?.mkdirs()
                val hash = MessageDigest.getInstance("SHA-256")
                val length = downloadHttps(item.url, item.bytes) { input ->
                    dest.outputStream().buffered().use {
                        input.copyLimited(it, item.bytes, message(R.string.error_download_size_mismatch), hash) { bytes ->
                            progress(InstallProgress(label, bytes, item.bytes))
                        }
                    }
                }
                if (length != item.bytes || hash.hexDigest() != item.digest) {
                    throw PackageError(message(R.string.error_download_verification, item.path))
                }
            }
            progress(InstallProgress(message(R.string.install_writing)))
            return commitInstallation(plan, selection, consent)
        } catch (error: Exception) {
            resourceDir.deleteRecursively()
            throw error
        }
    }

    internal fun commitInstallation(
        plan: InstallPlan, selection: Set<String>, consent: InstallConsent = InstallConsent()
    ): MiniApp {
        if (!plan.accepts(consent)) throw PackageError(message(R.string.error_update_consent))
        val app = plan.app
        check(app.directory.parentFile == root && app.directory.name.startsWith(".import-"))
        val options = JSONObject()
        plan.options.forEach { options.put(it.id, it.id in selection) }
        val record = File(app.directory, "install.json")
        writeObject(record, JSONObject().put("options", options).put("acceptedLicense", plan.license != null))
        val saved = readObject(record)
        val flags = saved.optJSONObject("options")
        if (saved.opt("acceptedLicense") != (plan.license != null) || flags == null ||
            flags.length() != plan.options.size || plan.options.any { flags.opt(it.id) != (it.id in selection) }
        ) throw PackageError(message(R.string.error_install_save))
        return synchronized(this) {
            val destination = File(root, app.id)
            if (File(root, ".rollback-${app.id}").exists()) throw PackageError(message(R.string.error_update_recovery))
            val update = plan.update
            if (update == null) {
                if (destination.exists()) throw PackageError(message(R.string.error_package_already_installed))
                // Restored packages may already have explicitly reviewed offline grants.
                if (consent.grants.isNotEmpty()) replaceGrants(app, consent.grants)
                if (!app.directory.renameTo(destination)) throw PackageError(message(R.string.error_install_save))
                return@synchronized app.copy(directory = destination)
            }
            val old = update.previous
            if (old.directory != destination || !isCurrent(old)) throw PackageError(message(R.string.error_app_removed))
            if (old.signer != null && old.signer != app.signer) throw PackageError(message(R.string.error_author_changed))
            // Snapshot only under the store lock, after all downloads. A revocation during
            // review wins, and an old editor cannot write through the new revision.
            val retained = grants(old).intersect(update.retained).intersect(app.permissions)
            val values = migrateData(storageSnapshot(old), update.migrations)
            val data = values.keys().asSequence().associateWith { values.getString(it) }
            restoreData(app, AppBackup(app.id, app.version, data), retained + consent.grants)
            File(app.directory, "revision").writeText(app.revision)
            File(app.directory, "instance").writeText(old.instance)
            UpdateFiles(destination).replace(app.directory) {
                openRecord(destination, verifyingPromotion = true).also {
                    check(it.instance == old.instance && it.revision == app.revision && it.signer == app.signer)
                    check(it.version == app.version && it.permissions == app.permissions)
                }
            }
        }
    }

    @Synchronized
    internal fun installedOptions(app: MiniApp): Set<String> {
        check(isCurrent(app))
        val values = readObject(File(app.directory, "install.json")).optJSONObject("options") ?: return emptySet()
        return values.keys().asSequence().filter { values.opt(it) == true }.toSet()
    }

    init {
        root.listFiles()?.filter { it.name.startsWith(".rollback-") }?.forEach { pending ->
            val id = pending.name.removePrefix(".rollback-")
            if (packageId.matches(id)) runCatching { UpdateFiles(File(root, id)).recover() }
        }
        root.listFiles()?.filter { it.name.startsWith(".import-") || it.name.startsWith(".removed-") }
            ?.forEach { it.deleteRecursively() }
    }

    @Synchronized
    internal fun option(app: MiniApp, id: String): String {
        check(isCurrent(app))
        return readObject(File(app.directory, "install.json")).optJSONObject("options")?.opt(id)?.toString().orEmpty()
    }

    @Synchronized
    internal fun dataFile(app: MiniApp, path: String): File? {
        check(isCurrent(app))
        if (!validPackagePath(path)) throw PackageError(message(R.string.error_package_data_path))
        return listOf(File(app.directory, "downloads/$path"), File(app.assets, "data/$path")).firstOrNull { it.isFile }
    }

    private fun openRecord(record: File, verifyingPromotion: Boolean = false): MiniApp {
        if (!record.name.startsWith(".import-")) {
            // Failed recovery must not expose an uncommitted candidate in the library.
            if (!verifyingPromotion && File(root, ".rollback-${record.name}").exists()) {
                throw PackageError(message(R.string.error_update_recovery))
            }
            RestoreFiles(record).recover()
        }
        val manifest = readManifest(File(record, "files"))
        val format = manifest.opt("format") as? Int
        if (format != 1 && format != 2) throw PackageError(message(R.string.error_package_format))
        val id = manifest.textField("id", 80)
        if (!packageId.matches(id)) throw PackageError(message(R.string.error_package_id))
        if (!record.name.startsWith(".import-") && id != record.name) {
            throw PackageError(message(R.string.error_package_id_mismatch))
        }
        val entry = manifest.textField("entry", 200)
        val entryTypes = if (format == 2) setOf("json") else setOf("html", "htm")
        if (!validPackagePath(entry) || entry == "manifest.json" || fileExtension(entry) !in entryTypes) {
            throw PackageError(message(R.string.error_package_entry))
        }
        val icon = manifest.textField("icon", 200, optional = true).ifEmpty { null }
        if (icon != null && (!validPackagePath(icon) || fileExtension(icon) != "png")) {
            throw PackageError(message(R.string.error_package_icon_file))
        }
        val permissions = if (manifest.has("permissions")) {
            val values = manifest.optJSONArray("permissions")
                ?: throw PackageError(message(R.string.error_package_permissions_type))
            if (values.length() > Capability.entries.size) throw PackageError(message(R.string.error_package_permission_count))
            buildSet {
                for (i in 0 until values.length()) {
                    val capability = Capability.entries.find { it.key == values.opt(i) }
                        ?: throw PackageError(message(R.string.error_package_permission_unknown))
                    if (!add(capability)) throw PackageError(message(R.string.error_package_permission_duplicate))
                }
            }
        } else emptySet()
        val debuggable = if (manifest.has("debuggable")) {
            (manifest.opt("debuggable") as? Boolean) ?: throw PackageError(message(R.string.package_debuggable_boolean))
        } else true
        val instance = File(record, "instance").readText()
        if (UUID.fromString(instance).toString() != instance) throw PackageError(message(R.string.error_install_record))
        val revision = File(record, "revision").takeIf { it.exists() }?.readText() ?: instance
        if (UUID.fromString(revision).toString() != revision) throw PackageError(message(R.string.error_install_record))
        val language = locale
        fun translated(key: String, max: Int, optional: Boolean = false): String {
            if (!manifest.has(key) && optional) return ""
            val raw = manifest.opt(key)
            val selected = localizedText(raw, language) ?: throw PackageError(message(R.string.error_manifest_string, key))
            val texts = if (raw is JSONObject) raw.keys().asSequence().map { raw.getString(it) } else sequenceOf(selected)
            for (text in texts) {
                val line = if (key == "changelog") text.replace('\n', ' ') else text
                JSONObject().put(key, line).textField(key, max, optional)
            }
            return selected.trim()
        }
        return MiniApp(
            format, id, translated("name", 48), manifest.textField("version", 40),
            translated("description", 240, optional = true),
            entry, permissions, record, instance, icon, debuggable, revision,
            manifest.textField("author", 100, optional = true), signingFingerprint(manifest),
            manifest.dataVersion(), translated("changelog", 4096, optional = true)
        )
    }

    private fun unpack(archive: File, files: File) {
        val paths = mutableSetOf<String>()
        var total = 0L
        ZipFile(archive).use { zip ->
            if (zip.size() > PACKAGE_ENTRY_LIMIT) throw PackageError(message(R.string.error_package_entry_count, PACKAGE_ENTRY_LIMIT))
            val entries = zip.entries().toList()
            for (entry in entries) {
                val path = entry.name.removeSuffix("/")
                if (!validPackagePath(path) || !paths.add(path)) {
                    throw PackageError(message(R.string.error_package_paths))
                }
                if (entry.isDirectory) continue
                val limit = packageFileLimit(path)
                if (entry.size !in 0..limit || entry.size > EXTRACT_LIMIT - total) {
                    throw PackageError(message(R.string.error_package_extract_size))
                }
                total += entry.size
            }
            if (total > files.usableSpace) throw PackageError(message(R.string.error_package_extract_space))
            for (entry in entries) {
                val target = File(files, entry.name.removeSuffix("/"))
                if (entry.isDirectory) {
                    if (!target.mkdirs() && !target.isDirectory) throw PackageError(message(R.string.error_package_path_conflict))
                    continue
                }
                if (target.exists()) throw PackageError(message(R.string.error_package_path_conflict))
                target.parentFile?.mkdirs()
                val sizeError = message(R.string.error_package_extract_mismatch)
                val crc = java.util.zip.CRC32()
                val extracted = java.util.zip.CheckedInputStream(zip.getInputStream(entry), crc).use { source ->
                    target.outputStream().use { output ->
                        source.copyLimited(output, entry.size, sizeError)
                    }
                }
                if (extracted != entry.size || crc.value != entry.crc) throw PackageError(sizeError)
            }
        }
    }

    @Synchronized
    fun grants(app: MiniApp): Set<Capability> {
        if (!isCurrent(app)) return emptySet()
        val values = readObject(File(app.directory, "grants.json")).optJSONArray("values")
            ?: return emptySet()
        return app.permissions.filterTo(mutableSetOf()) { capability ->
            (0 until values.length()).any { values.opt(it) == capability.key }
        }
    }

    @Synchronized
    fun setGrant(app: MiniApp, capability: Capability, enabled: Boolean) {
        check(isCurrent(app) && capability in app.permissions)
        val updated = grants(app).toMutableSet().apply {
            if (enabled) add(capability) else remove(capability)
        }
        replaceGrants(app, updated)
    }

    @Synchronized
    internal fun replaceGrants(app: MiniApp, updated: Set<Capability>) {
        check(isCurrent(app) && app.permissions.containsAll(updated))
        writeObject(File(app.directory, "grants.json"), JSONObject().put("values", JSONArray(updated.map { it.key })))
        check(grants(app) == updated)
    }

    @Synchronized
    fun storage(app: MiniApp, operation: String, key: String, value: String?): String? {
        check(isCurrent(app))
        if (key.isBlank() || key.length > STORAGE_KEY_LIMIT) throw PackageError(message(R.string.error_storage_key))
        val file = File(app.directory, "storage.json")
        val values = readObject(file)
        if (operation == "get") return values.opt(key) as? String
        if (operation == "set") {
            if (value == null || value.length > STORAGE_VALUE_LIMIT) throw PackageError(message(R.string.error_storage_value))
            values.put(key, value)
        } else if (operation == "remove") {
            values.remove(key)
        } else {
            throw PackageError(message(R.string.error_storage_operation))
        }
        saveStorage(file, values)
        return null
    }

    @Synchronized
    internal fun editScriptData(app: MiniApp, edit: (JSONObject) -> Unit) {
        check(isCurrent(app))
        val file = File(app.directory, "storage.json")
        val values = readObject(file)
        val before = values.toString()
        edit(values)
        if (before != values.toString()) saveStorage(file, values)
    }

    @Synchronized
    internal fun storageSnapshot(app: MiniApp): JSONObject {
        check(isCurrent(app))
        return readObject(File(app.directory, "storage.json"))
    }

    internal fun readScriptData(app: MiniApp): String = storageSnapshot(app).toString()

    @Synchronized
    internal fun commitScriptData(app: MiniApp, original: String, updated: JSONObject) {
        if (!isCurrent(app)) throw PackageError(message(R.string.error_app_removed))
        if (original == updated.toString()) return
        val file = File(app.directory, "storage.json")
        if (readObject(file).toString() != original) {
            throw PackageError(message(R.string.debugger_data_changed))
        }
        saveStorage(file, updated)
    }

    private fun saveStorage(file: File, values: JSONObject) {
        if (values.length() > STORAGE_ENTRIES || values.toString().toByteArray().size > STORAGE_LIMIT) {
            throw PackageError(message(R.string.error_storage_full))
        }
        writeObject(file, values)
    }

    @Synchronized
    internal fun restoreData(app: MiniApp, saved: AppBackup, grants: Set<Capability>?) {
        if (app.id != saved.id || !isCurrent(app)) throw PackageError(message(R.string.error_app_removed))
        if (grants != null) check(app.permissions.containsAll(grants))
        // Resolve any interrupted AtomicFile writes before renaming the live files. Do not
        // parse the old JSON: a restore should still be able to repair a damaged store.
        fun settle(name: String) {
            val path = File(app.directory, name)
            try {
                AtomicFile(path).openRead().close()
            } catch (missing: FileNotFoundException) {
                if (path.exists()) throw missing
            }
            check(!File(app.directory, "$name.bak").exists())
        }
        settle("storage.json")
        if (grants != null) settle("grants.json")
        RestoreFiles(app.directory).replace(grants != null) { staged ->
            val data = File(staged, "storage.json")
            saveStorage(data, JSONObject(saved.values))
            // AtomicFile.finishWrite may log a failed rename instead of throwing.
            val stored = readObject(data)
            check(data.isFile && stored.length() == saved.values.size && saved.values.all { (k, v) -> stored.opt(k) == v })
            if (grants != null) {
                val file = File(staged, "grants.json")
                val keys = grants.map { it.key }
                writeObject(file, JSONObject().put("values", JSONArray(keys)))
                val actual = readObject(file).optJSONArray("values")
                check(actual != null && actual.length() == keys.size && keys.indices.all { actual.opt(it) == keys[it] })
            }
        }
    }

    @Synchronized
    fun uninstall(app: MiniApp) {
        if (!isCurrent(app)) throw PackageError(message(R.string.error_app_removed))
        val removed = File(root, ".removed-${app.instance}")
        if (!app.directory.renameTo(removed)) throw PackageError(message(R.string.error_app_remove))
        removed.deleteRecursively()
    }

    @Synchronized
    internal fun isCurrent(app: MiniApp): Boolean =
        runCatching {
            val revision = File(app.directory, "revision")
            File(app.directory, "instance").readText() == app.instance &&
                (if (revision.exists()) revision.readText() else app.instance) == app.revision &&
                !File(app.directory, ".restore-undo").exists() && !File(root, ".rollback-${app.id}").exists()
        }.getOrDefault(false)

    private fun readObject(path: File): JSONObject =
        try {
            AtomicFile(path).openRead().bufferedReader().use { JSONObject(it.readText()) }
        } catch (missing: FileNotFoundException) {
            if (path.exists() || File(path.path + ".bak").exists()) throw missing
            JSONObject()
        }

    private fun writeObject(path: File, value: JSONObject) {
        val file = AtomicFile(path)
        val output = file.startWrite()
        try {
            output.write(value.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(output)
        } catch (failure: Exception) {
            file.failWrite(output)
            throw failure
        }
    }

    companion object {
        private var store: IntegStore? = null

        @Synchronized
        fun get(context: Context): IntegStore =
            store ?: IntegStore(context.applicationContext).also { store = it }
    }
}

internal fun MessageDigest.hexDigest() = digest().joinToString("") { "%02x".format(it) }

internal fun InputStream.copyLimited(
    output: OutputStream,
    max: Long,
    message: UiText,
    digest: MessageDigest? = null,
    progress: (Long) -> Unit = {}
): Long {
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    var last = 0L
    while (true) {
        val size = read(buffer)
        if (size < 0) {
            progress(total)
            return total
        }
        total += size
        if (total > max) throw PackageError(message)
        output.write(buffer, 0, size)
        digest?.update(buffer, 0, size)
        val now = System.nanoTime() / 1_000_000
        if (now - last >= 350) {
            progress(total)
            last = now
        }
    }
}
