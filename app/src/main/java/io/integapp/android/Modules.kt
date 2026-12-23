package io.integapp.android

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.ByteArrayOutputStream

internal const val MODULE_LIMIT = 65_536
internal const val MAX_MODULES = 20

internal data class HostModulePatch(val homeTitle: String? = null, val hideCatalog: Boolean = false)
internal data class AppModulePatch(
    val id: String,
    val version: String,
    val title: String?,
    val labels: Map<Int, String>,
    val hidden: Set<Int>
)
internal data class ModuleDefinition(
    val id: String,
    val name: String,
    val host: HostModulePatch?,
    val apps: List<AppModulePatch>
)
internal data class InstalledModule(val definition: ModuleDefinition, val encoded: String, val enabled: Boolean)

internal class Modules private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("modules", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(read())
    val entries = current.asStateFlow()

    fun import(input: InputStream) {
        val output = ByteArrayOutputStream()
        input.use { it.copyLimited(output, MODULE_LIMIT.toLong(), message(R.string.module_invalid)) }
        val encoded = output.toByteArray().decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
        val def = parseModule(encoded)
        // Never hold the UI switches' monitor while waiting on a document provider.
        synchronized(this) {
            if (current.value.any { it.definition.id == def.id }) throw PackageError(message(R.string.module_duplicate))
            if (current.value.size >= MAX_MODULES) throw PackageError(message(R.string.module_limit))
            save(current.value + InstalledModule(def, encoded, false))
        }
    }

    @Synchronized
    fun setEnabled(id: String, enabled: Boolean) {
        save(current.value.map { if (it.definition.id == id) it.copy(enabled = enabled) else it })
    }

    @Synchronized
    fun remove(id: String) = save(current.value.filterNot { it.definition.id == id })

    fun previewMerge(restored: List<InstalledModule>): List<InstalledModule> {
        val ids = restored.map { it.definition.id }.toSet()
        val merged = current.value.filterNot { it.definition.id in ids } + restored
        if (merged.size > MAX_MODULES) throw PackageError(message(R.string.module_limit))
        return merged
    }

    @Synchronized
    fun merge(restored: List<InstalledModule>) = save(previewMerge(restored), durable = true)

    private fun save(list: List<InstalledModule>, durable: Boolean = false) {
        val records = JSONArray(list.map {
            JSONObject().put("definition", it.encoded).put("enabled", it.enabled)
        })
        if (durable) {
            check(prefs.edit().putString("list", records.toString()).commit())
        } else {
            prefs.edit { putString("list", records.toString()) }
        }
        current.value = list
    }

    private fun read(): List<InstalledModule> = runCatching {
        val records = JSONArray(prefs.getString("list", "[]"))
        (0 until minOf(records.length(), MAX_MODULES)).mapNotNull { index ->
            runCatching {
                val item = records.getJSONObject(index)
                val encoded = item.getString("definition")
                InstalledModule(parseModule(encoded), encoded, item.getBoolean("enabled"))
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    companion object {
        private var instance: Modules? = null

        @Synchronized
        fun get(context: Context): Modules = instance ?: Modules(context.applicationContext).also { instance = it }
    }
}

internal fun parseModule(source: String): ModuleDefinition = try {
    // Some legacy patches address more than 512 widgets. Keep the existing byte cap.
    val root = readBoundedJson(source, MODULE_LIMIT) as JSONObject
    require(root.opt("format") == 1)
    val id = root.textField("id", 80)
    require(packageId.matches(id))
    val name = root.textField("name", 48)
    val host = if (!root.has("host")) null else root.getJSONObject("host").let {
        val value = it.opt("hideCatalog") ?: false
        require(value is Boolean)
        HostModulePatch(it.textField("homeTitle", 48, optional = true).ifEmpty { null }, value)
    }
    val targets = if (root.has("apps")) root.getJSONArray("apps") else JSONArray()
    require(targets.length() <= 20)
    val apps = List(targets.length()) { index ->
        val item = targets.getJSONObject(index)
        val target = item.textField("id", 80)
        require(packageId.matches(target))
        val version = item.textField("version", 40)
        val labels = if (item.has("labels")) item.getJSONObject("labels") else JSONObject()
        val byIndex = labels.keys().asSequence().associate { key ->
            val number = key.toIntOrNull()
            require(number != null && number > 0 && number.toString() == key)
            number to labels.textField(key, 240)
        }
        val hidden = if (item.has("hideWidgets")) item.getJSONArray("hideWidgets") else JSONArray()
        val hiddenIndexes = List(hidden.length()) { i ->
            val number = hidden.opt(i) as? Int
            require(number != null && number > 0)
            number
        }.toSet()
        AppModulePatch(target, version, item.textField("title", 48, true).ifEmpty { null }, byIndex, hiddenIndexes)
    }
    require((host != null || apps.isNotEmpty()) && apps.map { it.id to it.version }.distinct().size == apps.size)
    ModuleDefinition(id, name, host, apps)
} catch (_: Exception) {
    throw PackageError(message(R.string.module_invalid))
}

internal fun List<InstalledModule>.hostModulePatch(): HostModulePatch {
    var result = HostModulePatch()
    for (module in this) {
        val patch = module.definition.host
        if (!module.enabled || patch == null) continue
        result = HostModulePatch(patch.homeTitle ?: result.homeTitle, result.hideCatalog || patch.hideCatalog)
    }
    return result
}

internal fun List<InstalledModule>.appModulePatch(app: MiniApp): AppModulePatch? {
    if (!app.debuggable) return null
    return asSequence().filter { it.enabled }.flatMap { it.definition.apps.asSequence() }
        .filter { it.id == app.id && it.version == app.version }.reduceOrNull { previous, next ->
            next.copy(title = next.title ?: previous.title, labels = previous.labels + next.labels,
                hidden = previous.hidden + next.hidden)
        }
}

internal fun NativeWidget.withModuleLabel(label: String?): NativeWidget {
    if (label == null) return this
    return when (this) {
        is StyledWidget -> copy(content = content.withModuleLabel(label))
        is WidgetGroup -> copy(label = label)
        is WidgetSpace -> this
        is DisplayWidget -> copy(label = label)
        is MediaWidget -> copy(label = label)
        is NativeWidget.Text -> copy(value = label, source = null)
        is NativeWidget.Input -> copy(label = label)
        is NativeWidget.Button -> copy(label = label)
        is NativeWidget.Picture -> copy(label = label)
        is NativeWidget.Control -> copy(label = label)
        is NativeWidget.Card -> copy(label = label)
        is NativeWidget.Collection -> copy(label = label)
        is NativeWidget.Progress -> copy(label = label)
        is NativeWidget.Dialog -> copy(label = label)
        is NativeWidget.Markdown -> copy(text = label, source = null)
        NativeWidget.Divider -> this
    }
}
