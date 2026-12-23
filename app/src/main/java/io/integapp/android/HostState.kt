package io.integapp.android

import android.content.Context
import androidx.core.content.edit
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

internal enum class Appearance(@get:androidx.annotation.StringRes val label: Int) {
    System(R.string.appearance_system), Light(R.string.appearance_light), Dark(R.string.appearance_dark)
}

internal data class DebugEvent(
    val time: String,
    val event: String,
    val detail: String,
    val instance: String?
)

internal data class DeveloperTools(
    val layoutBorders: Boolean = false,
    val scriptDebugger: Boolean = false,
    val showTouches: Boolean = false,
    val pointerLocation: Boolean = false,
    val showDraws: Boolean = false,
    val windowScale: Float = 1f,
    val transitionScale: Float = 1f,
    val animatorScale: Float = 1f
)

internal class HostState private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("host", Context.MODE_PRIVATE)
    private val currentAppearance = MutableStateFlow(
        Appearance.entries.find { it.name == prefs.getString("appearance", null) } ?: Appearance.System
    )
    private val currentAccent = MutableStateFlow(
        ThemeColor.entries.find { it.name == prefs.getString("accent", null) } ?: ThemeColor.Iris
    )
    var language: AppLanguage
        get() = AppLanguage.fromPreference(prefs.getString(AppLanguage.PreferenceKey, null))
        set(value) { prefs.edit { putString(AppLanguage.PreferenceKey, value.name) } }

    val accent = currentAccent.asStateFlow()
    private val currentCustom = MutableStateFlow(Color(prefs.getInt("customColor", 0xFF5142B7.toInt())))
    val customColor = currentCustom.asStateFlow()

    fun setCustomColor(color: Color) {
        prefs.edit {
            putInt("customColor", color.toArgb())
            putString("accent", ThemeColor.Custom.name)
        }
        currentCustom.value = color
        currentAccent.value = ThemeColor.Custom
    }

    fun setAccent(option: ThemeColor) {
        prefs.edit { putString("accent", option.name) }
        currentAccent.value = option
    }

    private val currentRootEnabled = MutableStateFlow(prefs.getBoolean("rootEnabled", false))
    val rootEnabled = currentRootEnabled.asStateFlow()

    fun setRootEnabled(enabled: Boolean) {
        prefs.edit { putBoolean("rootEnabled", enabled) }
        currentRootEnabled.value = enabled
    }

    // Style persists independently of developer permissions and never enables debugging.
    private val currentDebugButton = MutableStateFlow(prefs.readDebugButton())
    val debugButton = currentDebugButton.asStateFlow()

    @Synchronized
    fun setDebugButton(style: DebugButtonStyle) {
        if (!currentDeveloperMode.value || currentDebugButton.value == style) return
        prefs.edit { writeDebugButton(style) }
        currentDebugButton.value = style
    }

    private val currentDeveloperMode = MutableStateFlow(prefs.getBoolean("debug", false))
    private val currentDeveloperTools = MutableStateFlow(
        if (currentDeveloperMode.value) DeveloperTools(
            layoutBorders = prefs.getBoolean("layoutBorders", false),
            scriptDebugger = prefs.getBoolean("scriptDebugger", false),
            showTouches = prefs.getBoolean("showTouches", false),
            pointerLocation = prefs.getBoolean("pointerLocation", false),
            showDraws = prefs.getBoolean("showDraws", false),
            windowScale = prefs.getFloat("windowScale", 1f),
            transitionScale = prefs.getFloat("transitionScale", 1f),
            animatorScale = prefs.getFloat("animatorScale", 1f)
        ) else DeveloperTools()
    )
    private val history = MutableStateFlow(readHistory())

    val appearance = currentAppearance.asStateFlow()
    val developerMode = currentDeveloperMode.asStateFlow()
    val developerTools = currentDeveloperTools.asStateFlow()
    val events = history.asStateFlow()

    @Synchronized
    fun setAppearance(appearance: Appearance) {
        prefs.edit { putString("appearance", appearance.name) }
        currentAppearance.value = appearance
    }

    @Synchronized
    fun setDeveloperMode(enabled: Boolean) {
        if (currentDeveloperMode.value == enabled) return
        prefs.edit {
            putBoolean("debug", enabled)
            if (!enabled) {
                remove("layoutBorders")
                remove("scriptDebugger")
                remove("showTouches")
                remove("pointerLocation")
                remove("showDraws")
                remove("windowScale")
                remove("transitionScale")
                remove("animatorScale")
            }
        }
        if (!enabled) currentDeveloperTools.value = DeveloperTools()
        currentDeveloperMode.value = enabled
        if (enabled) record("Debug", "Developer mode enabled")
    }

    @Synchronized
    fun setDeveloperTools(tools: DeveloperTools) {
        if (!currentDeveloperMode.value) return
        prefs.edit {
            putBoolean("layoutBorders", tools.layoutBorders)
            putBoolean("scriptDebugger", tools.scriptDebugger)
            putBoolean("showTouches", tools.showTouches)
            putBoolean("pointerLocation", tools.pointerLocation)
            putBoolean("showDraws", tools.showDraws)
            putFloat("windowScale", tools.windowScale)
            putFloat("transitionScale", tools.transitionScale)
            putFloat("animatorScale", tools.animatorScale)
        }
        currentDeveloperTools.value = tools
    }

    @Synchronized
    fun record(event: String, detail: String, app: MiniApp? = null) {
        if (!currentDeveloperMode.value) return
        val label = app?.let { "${it.id} · $detail" } ?: detail
        val entry = DebugEvent(Instant.now().toString(), event, label, app?.instance)
        save((listOf(entry) + history.value).take(250))
    }

    @Synchronized
    fun clear(instance: String?) {
        save(if (instance == null) emptyList() else history.value.filterNot { it.instance == instance })
    }

    private fun save(events: List<DebugEvent>) {
        val encoded = JSONArray()
        events.forEach { entry ->
            encoded.put(JSONObject().put("time", entry.time).put("event", entry.event)
                .put("detail", entry.detail).put("instance", entry.instance))
        }
        prefs.edit { putString("history", encoded.toString()) }
        history.value = events
    }

    private fun readHistory(): List<DebugEvent> = runCatching {
        val values = JSONArray(prefs.getString("history", "[]"))
        (0 until minOf(values.length(), 250)).map { i ->
            val item = values.getJSONObject(i)
            DebugEvent(item.getString("time"), item.getString("event"), item.getString("detail"),
                item.opt("instance") as? String)
        }
    }.getOrDefault(emptyList())

    companion object {
        private var state: HostState? = null

        @Synchronized
        fun get(context: Context): HostState =
            state ?: HostState(context.applicationContext).also { state = it }
    }
}

internal fun logText(events: List<DebugEvent>, category: String?, query: String): String {
    val term = query.trim()
    return events.asSequence()
        .filter { category == null || it.event == category }
        .map { "${it.time}  [${it.event}]  ${it.detail}" }
        .filter { it.contains(term, ignoreCase = true) }
        .joinToString("\n")
}

internal fun mergeLogEvents(debug: List<DebugEvent>, installs: List<InstallLogEntry>): List<DebugEvent> =
    (debug.map { event ->
        val category = when (event.event) {
            "调试" -> "Debug"
            "授权" -> "Permissions"
            "运行" -> "Runtime"
            "文件" -> "Files"
            "服务" -> "Services"
            "快捷方式" -> "Shortcuts"
            "安装" -> "Packages"
            else -> event.event
        }
        event.copy(event = category)
    } + installs.map { DebugEvent(it.time, "Installation", it.message, null) })
        .sortedByDescending { runCatching { Instant.parse(it.time) }.getOrNull() }
