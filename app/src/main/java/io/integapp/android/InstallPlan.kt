package io.integapp.android

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.util.Locale

internal const val MIB = 1024L * 1024
internal const val GIB = 1024 * MIB
internal const val PACKAGE_LIMIT = 2 * GIB
internal const val EXTRACT_LIMIT = 4 * GIB
internal const val PACKED_RESOURCE_LIMIT = GIB
internal const val DOWNLOAD_LIMIT = 16 * GIB
internal const val MANIFEST_LIMIT = MIB
internal const val PACKAGE_ENTRY_LIMIT = 16_384
private const val INSTALL_OPTION_LIMIT = 64
private const val DOWNLOAD_ENTRY_LIMIT = 256

internal data class InstallOption(val id: String, val label: String, val enabledByDefault: Boolean)
internal data class InstallResource(val path: String, val url: String, val bytes: Long, val digest: String, val option: String?)
internal data class InstallPlan(
    val app: MiniApp,
    val license: String?,
    val options: List<InstallOption>,
    val resources: List<InstallResource>,
    val migrations: List<Migration> = emptyList(),
    val update: AppUpdate? = null
) {
    val addedPermissions get() = app.permissions - update?.previous?.permissions.orEmpty()
    val needsTrust get() = update != null && update.previous.signer == null
    val downgrade get() = update != null && (update.order < 0 || app.dataVersion < update.previous.dataVersion)

    fun accepts(consent: InstallConsent): Boolean = addedPermissions.containsAll(consent.grants) &&
        (!downgrade || consent.allowDowngrade) && (!needsTrust || consent.trustReplacement)

    fun selectedResources(selection: Set<String>) = resources.filter { it.option == null || it.option in selection }
}

internal val localKey = Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,79}")

internal fun readManifest(assets: File): JSONObject {
    val file = File(assets, "manifest.json")
    if (!file.isFile || file.length() !in 1..MANIFEST_LIMIT) throw PackageError(message(R.string.error_manifest_missing))
    return try {
        val text = file.readBytes().decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
        readBoundedJson(text) as? JSONObject ?: throw PackageError(message(R.string.error_manifest_json))
    } catch (_: org.json.JSONException) {
        throw PackageError(message(R.string.error_manifest_json))
    } catch (_: java.nio.charset.CharacterCodingException) {
        throw PackageError(message(R.string.error_manifest_json))
    }
}

internal fun readInstallPlan(app: MiniApp): InstallPlan {
    val manifest = readManifest(app.assets)
    val license = manifest.optJSONObject("license")?.let { item ->
        val title = item.textField("title", 100)
        val path = item.textField("file", 200)
        if (!validPackagePath(path) || !path.endsWith(".txt", ignoreCase = true)) throw PackageError(message(R.string.error_license_path))
        val file = File(app.assets, path)
        if (!file.isFile || file.length() !in 1..65536) throw PackageError(message(R.string.error_license_size))
        val body = file.readText().trim()
        if (body.isBlank()) throw PackageError(message(R.string.error_license_empty))
        "$title\n\n$body"
    }
    if (manifest.has("license") && license == null) throw PackageError(message(R.string.error_license_type))
    val options = manifest.optionalArray("options", INSTALL_OPTION_LIMIT).map { item ->
        val id = item.textField("id", 80)
        if (!localKey.matches(id)) throw PackageError(message(R.string.error_option_id))
        val default = if (item.has("default")) item.get("default") as? Boolean
            ?: throw PackageError(message(R.string.error_option_default)) else false
        InstallOption(id, item.textField("label", 120), default)
    }
    val optionIds = options.map { it.id }.toSet()
    if (optionIds.size != options.size) throw PackageError(message(R.string.error_option_duplicate))
    val resources = manifest.optionalArray("downloads", DOWNLOAD_ENTRY_LIMIT).map { item ->
        val path = item.textField("path", 190)
        val url = item.textField("url", 2048)
        val bytes = when (val size = item.opt("bytes")) {
            is Int -> size.toLong()
            is Long -> size
            else -> 0
        }
        val digest = item.textField("sha256", 64).lowercase()
        val option = item.textField("option", 80, optional = true).ifEmpty { null }
        if (!validPackagePath(path) || bytes !in 1..DOWNLOAD_LIMIT || !digest.matches(Regex("[a-f0-9]{64}")) ||
            (option != null && option !in optionIds)
        ) throw PackageError(message(R.string.error_download_entry))
        catalogUrl(url)
        InstallResource(path, url, bytes, digest, option)
    }
    val paths = resources.map { it.path }.toSet()
    if (paths.size != resources.size || paths.any { path ->
            path.substringBeforeLast('/', "").let { parent ->
                generateSequence(parent) { it.substringBeforeLast('/', "") }.takeWhile { it.isNotEmpty() }.any { it in paths }
            }
        }
    ) throw PackageError(message(R.string.error_download_paths))
    if (resources.sumOf { it.bytes } > DOWNLOAD_LIMIT) {
        throw PackageError(message(R.string.error_download_total, sizeLabel(DOWNLOAD_LIMIT)))
    }
    verifyPackageSignature(app, manifest)
    return InstallPlan(app, license, options, resources, readMigrations(manifest))
}

internal fun sizeLabel(bytes: Long): String {
    val (unit, label) = when {
        bytes >= GIB -> GIB to "GiB"
        bytes >= MIB -> MIB to "MiB"
        bytes >= 1024 -> 1024L to "KiB"
        else -> 1L to "B"
    }
    return if (bytes % unit == 0L) "${bytes / unit} $label"
    else String.format(Locale.ROOT, "%.1f %s", bytes.toDouble() / unit, label)
}

private fun JSONObject.optionalArray(key: String, cap: Int): List<JSONObject> {
    if (!has(key)) return emptyList()
    val array = getJSONArray(key)
    if (array.length() > cap) throw PackageError(message(R.string.error_manifest_entries, key))
    return List(array.length(), array::getJSONObject)
}

internal data class InstallProgress(val message: UiText, val bytes: Long = 0, val total: Long? = null)
internal data class InstallLogEntry(val time: String, val message: String)

internal class InstallHistory(context: Context) {
    private val prefs = context.getSharedPreferences("install_history", Context.MODE_PRIVATE)

    var entries: List<InstallLogEntry> = runCatching {
        val rows = JSONArray(prefs.getString("entries", "[]"))
        List(rows.length().coerceAtMost(120)) { index ->
            val row = rows.getJSONObject(index)
            InstallLogEntry(row.getString("time"), row.getString("message"))
        }
    }.getOrDefault(emptyList())
        private set

    fun record(message: String) {
        entries = (listOf(InstallLogEntry(Instant.now().toString(), message)) + entries).take(120)
        val rows = JSONArray(entries.map { JSONObject().put("time", it.time).put("message", it.message) })
        prefs.edit { putString("entries", rows.toString()) }
    }

    fun clear() {
        prefs.edit { remove("entries") }
        entries = emptyList()
    }
}
