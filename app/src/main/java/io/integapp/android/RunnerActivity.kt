package io.integapp.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.util.AtomicFile
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.CharacterCodingException
import java.util.UUID

// Android matches document tasks by component and URI, not extras. Keep an installation's
// editor separate from the host task, even for older pinned shortcuts that clear the host stack.
internal fun runnerIntent(context: Context, instance: String): Intent =
    Intent(context, RunnerActivity::class.java)
        .setData("integapp://runner/$instance".toUri())
        .setFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra(EXTRA_INSTANCE, instance)

class RunnerActivity : LocalizedActivity() {
    private val host by lazy { HostState.get(this) }
    private val store by lazy { IntegStore.get(this) }
    private val app by lazy { intent.getStringExtra(EXTRA_INSTANCE)?.let(store::find) }
    private var layout by mutableStateOf<NativeLayout?>(null)
    private val fields = mutableStateMapOf<String, TextFieldValue>()
    private var overLimitField by mutableStateOf<String?>(null)
    private val drafts = mutableMapOf<String, String>()
    private var draftId: String? = null
    private fun draftFile(id: String) = AtomicFile(File(cacheDir, "runner-drafts/$id.json"))
    private var pending by mutableStateOf<Pending?>(null)
    private var activeWidget by mutableIntStateOf(-1)
    private var status by mutableStateOf<RunnerStatus?>(null)
    private var busy by mutableStateOf(true)
    private var layoutJob: Job? = null
    private val debugger = ScriptDebugger()
    private var lan by mutableStateOf<LanDebugState>(LanDebugState.Off)
    private var lanJob: Job? = null
    private var preview by mutableStateOf<Bitmap?>(null)

    private val openFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        finishFileAction(NativeAction.OpenFile, uri)
    }
    private val saveFile = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        finishFileAction(NativeAction.SaveFile, uri)
    }
    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (pending?.action == NativeAction.Camera) {
            pending = null
            if (bitmap == null) {
                cancel(NativeAction.Camera, getString(R.string.camera_cancelled))
            } else {
                complete(NativeAction.Camera) { current ->
                    requireAllowed(current, Capability.Camera)
                    preview = bitmap
                    getString(R.string.camera_shown)
                }
            }
        }
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        activeWidget = savedInstanceState?.getInt("widget", -1) ?: -1
        val restoredAction = NativeAction.entries.find { it.name == savedInstanceState?.getString("pending") }
        if (restoredAction != null) {
            pending = Pending(restoredAction, savedInstanceState?.getString("target"), savedInstanceState?.getString("writeText"))
        }
        draftId = savedInstanceState?.getString("draftId")?.takeIf { id ->
            runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)
        }
        loadLayout(savedInstanceState?.getBundle("fields"))
        setContent {
            IntegTheme(host, allowDiagnostics = app?.debuggable == true) {
                val tools by host.developerTools.collectAsState()
                val debugState by debugger.state.collectAsState()
                val modules by Modules.get(this).entries.collectAsState()
                val patch = app?.let { modules.appModulePatch(it) }
                LaunchedEffect(tools.scriptDebugger) {
                    if (!tools.scriptDebugger) {
                        stopLan()
                        debugger.stop()
                    } else {
                        host.record("Debug", "Console mounted · debuggable=${app?.debuggable == true}", app)
                    }
                }
                var consoleExpanded by rememberSaveable { mutableStateOf(true) }
                ContentPage { modifier ->
                    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                            val content = layout
                            val hidden = patch?.hidden.orEmpty()
                            val widgets = content?.widgets.orEmpty()
                            val visibleIndices = remember(content, hidden) {
                                if (hidden.isEmpty()) null else widgets.indices.filterNot { it + 1 in hidden }
                            }
                            val alpha by animateFloatAsState(
                                targetValue = if (content != null) 1f else 0f,
                                animationSpec = tween(120.scaled(tools.animatorScale)),
                                label = "Integrated app"
                            )
                            // Reserve the same space while idle, running and showing a result.
                            // Neither progress nor feedback should move the next tap target.
                            val lineHeight = MaterialTheme.typography.bodySmall.lineHeight
                            val feedbackHeight = minOf(maxHeight * 0.3f, with(LocalDensity.current) { lineHeight.toDp() * 2 + 16.dp })
                            // Keep tall editors scrollable inside the viewport, even with a very large lines value.
                            val inputHeight = (maxHeight - feedbackHeight).coerceAtLeast(56.dp)
                            val visibleInputLines = (inputHeight / 28.dp).toInt().coerceAtLeast(1)
                            LazyColumn(
                                Modifier.fillMaxSize().padding(bottom = feedbackHeight).layoutOutline(guides = true),
                                verticalArrangement = Arrangement.spacedBy(13.dp)
                            ) {
                                patch?.title?.let { title ->
                                    item("title") { Text(title, style = MaterialTheme.typography.headlineMedium) }
                                }
                                items(
                                    count = visibleIndices?.size ?: widgets.size,
                                    key = { visibleIndices?.get(it) ?: it },
                                    contentType = { widgets[visibleIndices?.get(it) ?: it].javaClass }
                                ) { position ->
                                    val index = visibleIndices?.get(position) ?: position
                                    val widget = widgets[index].withModuleLabel(patch?.labels?.get(index + 1))
                                    Column(Modifier.graphicsLayer { this.alpha = alpha }) {
                                        Box(Modifier.layoutOutline()) {
                                            when (widget) {
                                                is NativeWidget.Text -> Text(widget.value, style = if (widget.heading) {
                                                    MaterialTheme.typography.headlineMedium
                                                } else MaterialTheme.typography.bodyLarge)
                                                is NativeWidget.Picture -> app?.let { AppPicture(store, it, widget) }
                                                is NativeWidget.Input -> OutlinedTextField(
                                                    value = fields.getValue(widget.id),
                                                    onValueChange = { editValue(widget.id, it) },
                                                    readOnly = busy,
                                                    isError = overLimitField == widget.id,
                                                    supportingText = if (overLimitField == widget.id) {
                                                        {
                                                            Text(
                                                                stringResource(R.string.runner_input_limit, INPUT_LIMIT),
                                                                Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                                                            )
                                                        }
                                                    } else null,
                                                    label = { Text(widget.label) },
                                                    singleLine = widget.lines == 1,
                                                    minLines = minOf(widget.lines, visibleInputLines),
                                                    modifier = Modifier.fillMaxWidth().heightIn(max = inputHeight)
                                                )
                                                is NativeWidget.Button -> Button(
                                                    onClick = {
                                                        activeWidget = index
                                                        run(widget)
                                                    },
                                                    shapes = ButtonDefaults.shapes(),
                                                    enabled = !busy && pending == null
                                                ) { Text(widget.label) }
                                            }
                                        }
                                        if (index == activeWidget) {
                                            if (widget is NativeWidget.Button && widget.action == NativeAction.Camera) {
                                                preview?.let {
                                                    Image(it.asImageBitmap(), contentDescription = stringResource(R.string.camera_preview), modifier = Modifier.fillMaxWidth())
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            Box(
                                Modifier.align(Alignment.BottomStart).fillMaxWidth().height(feedbackHeight),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (busy) {
                                    LinearProgressIndicator(Modifier.fillMaxWidth())
                                } else {
                                    status?.text?.let { OperationStatus(it) }
                                }
                            }
                        }
                        if (ConsolePolicy.mounted(tools.scriptDebugger)) ScriptDebuggerPanel(
                            allowed = ConsolePolicy.active(tools.scriptDebugger, app?.debuggable == true),
                            state = debugState,
                            lan = lan,
                            expanded = consoleExpanded,
                            onExpandedChange = { consoleExpanded = it },
                            execute = { console(it, remote = false) },
                            // Weighted on purpose: the pane keeps its share of the column
                            // even when the integrated app layout is taller than the screen.
                            modifier = if (consoleExpanded) Modifier.weight(ConsoleWeight) else Modifier
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // A task in Recents can outlive uninstall or replacement by a new instance.
        val current = app
        if (current == null || !store.isCurrent(current)) {
            Toast.makeText(this, R.string.runner_uninstalled, Toast.LENGTH_SHORT).show()
            if (isTaskRoot) finishAndRemoveTask() else finish()
        }
    }

    override fun onStop() {
        stopLan()
        super.onStop()
    }

    private fun startLan() {
        if (!ConsolePolicy.active(host.developerTools.value.scriptDebugger, app?.debuggable == true) || lanJob != null) return
        lan = LanDebugState.Starting
        lanJob = lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    serveLanDebugger(
                        applicationContext,
                        execute = { command -> withContext(Dispatchers.Main) { console(command, remote = true) } },
                        ready = { state -> withContext(Dispatchers.Main) { lan = state } }
                    )
                }
                lan = LanDebugState.Off
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                lan = LanDebugState.Failed((failure as? PackageError)?.text ?: message(R.string.debugger_lan_failed))
            } finally {
                lanJob = null
            }
        }
    }

    private fun stopLan() {
        lanJob?.cancel()
        lan = LanDebugState.Off
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("widget", activeWidget)
        if (drafts.isNotEmpty()) {
            val id = draftId ?: UUID.randomUUID().toString()
            val file = draftFile(id)
            try {
                val output = file.startWrite()
                try {
                    output.bufferedWriter().apply { write(JSONObject(drafts).toString()); flush() }
                    file.finishWrite(output)
                } catch (error: IOException) {
                    file.failWrite(output)
                    throw error
                }
                draftId = id
                outState.putString("draftId", id)
            } catch (_: IOException) {
                host.record("Runtime", "Could not save unsaved input", app)
            }
        } else {
            draftId?.let { outState.putString("draftId", it) }
        }
        pending?.let {
            outState.putString("pending", it.action.name)
            outState.putString("target", it.target)
            // One bounded field (at most 16 KiB), independent of the evictable draft cache.
            outState.putString("writeText", it.writeText)
        }
    }

    override fun onDestroy() {
        if (isFinishing) draftId?.let { draftFile(it).delete() }
        super.onDestroy()
    }

    private fun loadLayout(restored: Bundle?) {
        val current = app
        if (current == null || !current.isNative) {
            status = RunnerStatus(getString(if (current == null) R.string.runner_uninstalled else R.string.runner_legacy))
            host.record("Runtime", "Native layout unavailable", current)
            busy = false
            return
        }
        layoutJob = lifecycleScope.launch {
            try {
                val (content, initial, edited) = withContext(Dispatchers.IO) {
                    val loaded = NativeLayout.load(File(current.assets, current.entry), current.permissions, current.assets)
                    val savedDraft = draftId?.let { id ->
                        runCatching {
                            draftFile(id).openRead().bufferedReader().use { JSONObject(it.readText()) }
                        }.getOrNull()
                    }
                    val stored = if (loaded.fields.values.any { it.key != null }) store.storageSnapshot(current) else JSONObject()
                    val edited = buildMap {
                        for (id in loaded.fields.keys) {
                            val draft = savedDraft?.opt(id) as? String ?: restored?.getString(id)
                            if (draft != null) put(id, draft.takeUtf16(INPUT_LIMIT))
                        }
                    }
                    val initial = loaded.fields.mapValues { (id, field) ->
                        val value = edited[id] ?: field.key?.let { (stored.opt(it) as? String).orEmpty().takeUtf16(INPUT_LIMIT) }.orEmpty()
                        TextFieldValue(value)
                    }
                    Triple(loaded, initial, edited)
                }
                fields.putAll(initial)
                drafts.putAll(edited)
                layout = content
                host.record("Runtime", "Native interface launched", current)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                status = RunnerStatus((error as? PackageError)?.text?.resolve(this@RunnerActivity) ?: getString(R.string.runner_layout_failed))
                host.record("Runtime", "Could not launch native interface", current)
            } finally {
                busy = false
            }
        }
    }

    private fun editValue(id: String, proposed: TextFieldValue) {
        val previous = fields.getValue(id)
        val edit = inputEdit(previous, proposed)
        fields[id] = edit.value
        if (edit.rejected) {
            overLimitField = id
        } else if (edit.value.text != previous.text) {
            overLimitField = null
            drafts[id] = edit.value.text
        }
        status = status?.afterEdit(id, previous, edit)
    }

    private fun setValue(id: String, value: String) {
        if (overLimitField == id) overLimitField = null
        fields[id] = TextFieldValue(value)
        drafts[id] = value
    }

    private fun run(button: NativeWidget.Button) {
        if (busy || pending != null) return
        val action = button.action
        val target = button.target
        val snapshot = fields[target]?.text
        val save = if (action == NativeAction.Save && target != null && snapshot != null) SavedInput(target, snapshot) else null
        complete(action, save) { current ->
            action.permission?.let { requireAllowed(current, it) }
            val content = if (action.needsField) checkNotNull(snapshot) else ""
            when (action) {
                NativeAction.Save, NativeAction.Restore -> {
                    val field = checkNotNull(layout?.fields?.get(target))
                    val key = checkNotNull(field.key)
                    if (action == NativeAction.Save) {
                        withContext(Dispatchers.IO) { store.storage(current, "set", key, content) }
                        getString(R.string.runner_saved)
                    } else {
                        val value = withContext(Dispatchers.IO) { store.storage(current, "get", key, null) }
                        setValue(field.id, value.orEmpty().takeUtf16(INPUT_LIMIT))
                        getString(R.string.runner_read)
                    }
                }
                NativeAction.Script -> runScript(current, checkNotNull(button.script))
                NativeAction.RootInfo -> withContext(Dispatchers.IO) {
                    getString(R.string.runner_root, RootAccess.uid())
                }
                NativeAction.Benchmark -> {
                    startActivity(Intent(this, BenchmarkActivity::class.java))
                    getString(R.string.runner_benchmark)
                }
                NativeAction.Copy -> {
                    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(current.name, content))
                    getString(R.string.runner_copied)
                }
                NativeAction.Notify -> {
                    postNotification(current, checkNotNull(button.text))
                    getString(R.string.runner_notified)
                }
                NativeAction.Camera, NativeAction.OpenFile, NativeAction.SaveFile -> {
                    pending = Pending(action, target, writeText = if (action == NativeAction.SaveFile) content else null)
                    try {
                        when (action) {
                            NativeAction.Camera -> takePhoto.launch(null)
                            NativeAction.OpenFile -> openFile.launch(arrayOf("text/*"))
                            NativeAction.SaveFile -> saveFile.launch("IntegApp.txt")
                            else -> error("invalid picker action")
                        }
                    } catch (failure: Exception) {
                        pending = null
                        throw failure
                    }
                    null
                }
                NativeAction.ShizukuInfo, NativeAction.DhizukuInfo -> withContext(Dispatchers.IO) {
                    Services.read(this@RunnerActivity, if (action == NativeAction.ShizukuInfo) Service.Shizuku else Service.Dhizuku)
                }
            }
        }
    }

    private suspend fun runScript(current: MiniApp, id: String): String {
        val steps = checkNotNull(layout?.scripts?.get(id))
        val initial = fields.mapValues { it.value.text }
        val debugging = ConsolePolicy.active(host.developerTools.value.scriptDebugger, current.debuggable)
        val result = withContext(Dispatchers.IO) {
            if (debugging) debugScript(store, current, id, steps, initial, debugger)
            else executeScript(store, current, steps, initial)
        }
        for ((id, value) in result.fields) if (fields[id]?.text != value) setValue(id, value)
        return result.status ?: getString(R.string.runner_script_done)
    }

    private fun console(command: String, remote: Boolean): String {
        val current = app
        if (current == null || !ConsolePolicy.active(host.developerTools.value.scriptDebugger, current.debuggable)) return ConsoleDenied
        val parts = command.trim().split(Regex("\\s+"), limit = 2)
        val argument = parts.getOrNull(1).orEmpty()
        val verb = parts.first().lowercase(java.util.Locale.ROOT)
        if (argument.isNotEmpty() && verb in setOf("help", "app", "scripts", "widgets", "clear")) {
            return "Unexpected arguments. Type help."
        }
        return when (verb) {
            "help" -> "app · widgets · scripts · script ID · run ID · clear · lan on|off|status\n" + debugger.command("help")
            "app" -> "${current.id} · version ${current.version} · format ${current.format}"
            "widgets" -> layout?.widgets?.mapIndexed { index, widget -> "${index + 1}  ${widget.javaClass.simpleName}" }
                ?.joinToString("\n").orEmpty().ifEmpty { "No widgets loaded." }
            "scripts" -> layout?.scripts?.keys?.sorted()?.joinToString("\n").orEmpty().ifEmpty { "No scripts loaded." }
            "script" -> layout?.scripts?.get(argument)?.mapIndexed { index, step ->
                "${index + 1}  ${step.op.wire} ${step.target.ifEmpty { step.name }}".trimEnd()
            }?.joinToString("\n") ?: "Usage: script ID (type scripts to list IDs)."
            "run" -> when {
                argument !in layout?.scripts.orEmpty() -> "Usage: run ID (type scripts to list IDs)."
                busy || pending != null -> "Error: app is busy."
                else -> {
                    activeWidget = -1
                    complete(NativeAction.Script) { runScript(it, argument) }
                    "Running $argument."
                }
            }
            "lan" -> if (remote) "Permission denied: manage this port on the device." else when (argument) {
                "on" -> if (lanJob == null) { startLan(); "Opening LAN port…" } else "LAN port is active or starting."
                "off" -> { stopLan(); "LAN port closed." }
                "status" -> (lan as? LanDebugState.Ready)?.let {
                    "LAN ${it.address}:${it.port}\nToken: ${it.token}\nTLS fingerprint: ${it.fingerprint}"
                } ?: "LAN port unavailable."
                else -> "Usage: lan on|off|status"
            }
            "clear" -> ""
            else -> debugger.command(command)
        }
    }

    private fun complete(action: NativeAction, save: SavedInput? = null, operation: suspend (MiniApp) -> String?) {
        val current = app ?: return
        lifecycleScope.launch {
            layoutJob?.join()
            busy = true
            status = null
            try {
                if (layout == null) throw PackageError(message(R.string.runner_layout_pending))
                if (!store.isCurrent(current)) throw PackageError(message(R.string.runner_uninstalled))
                val message = operation(current)
                status = message?.let { RunnerStatus.success(it, save, fields) }
                host.record(action.category, "${action.wire} · ${if (message == null) "Requested" else "Succeeded"}", current)
            } catch (_: ScriptDebugStopped) {
                status = RunnerStatus(getString(R.string.debugger_stopped))
                host.record("Debug", "Script run stopped", current)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                status = RunnerStatus((error as? PackageError)?.text?.resolve(this@RunnerActivity) ?: getString(R.string.runner_action_failed))
                host.record(action.category, "${action.wire} · Failed (${error.javaClass.simpleName})", current)
            } finally {
                busy = false
            }
        }
    }

    private fun requireAllowed(current: MiniApp, capability: Capability) {
        if (capability !in store.grants(current)) {
            host.record("Permissions", "Denied disabled capability: ${capability.key}", current)
            throw PackageError(message(R.string.runner_enable_permission, message(capability.label)))
        }
        if (!hasSystemCapability(this, capability)) {
            host.record("Permissions", "Android did not grant ${capability.key}", current)
            throw PackageError(message(R.string.runner_check_permission))
        }
    }

    private fun finishFileAction(action: NativeAction, uri: Uri?) {
        val request = pending ?: return
        if (request.action != action) return
        pending = null
        if (uri == null) {
            cancel(action, getString(R.string.runner_file_cancelled))
            return
        }
        complete(action) { current ->
            requireAllowed(current, checkNotNull(action.permission))
            if (uri.scheme != "content") throw PackageError(message(R.string.runner_document_required))
            val target = checkNotNull(request.target)
            if (action == NativeAction.OpenFile) {
                val value = withContext(Dispatchers.IO) { readText(uri) }
                setValue(target, value)
                getString(R.string.runner_file_read)
            } else {
                val value = request.writeText ?: throw PackageError(message(R.string.runner_file_snapshot_missing))
                withContext(Dispatchers.IO) {
                    val stream = contentResolver.openOutputStream(uri, "wt") ?: throw PackageError(message(R.string.error_file_write))
                    stream.bufferedWriter(Charsets.UTF_8).use { it.write(value) }
                }
                getString(R.string.runner_file_written)
            }
        }
    }

    private fun cancel(action: NativeAction, message: String) {
        status = RunnerStatus(message)
        host.record(action.category, "${action.wire} · Canceled", app)
    }

    private fun readText(uri: Uri): String {
        val stream = contentResolver.openInputStream(uri) ?: throw PackageError(message(R.string.error_file_read))
        try {
            return InputStreamReader(stream, Charsets.UTF_8.newDecoder()).use { reader ->
                val buffer = CharArray(INPUT_LIMIT + 1)
                var count = 0
                while (count < buffer.size) {
                    val read = reader.read(buffer, count, buffer.size - count)
                    if (read < 0) break
                    count += read
                }
                if (count > INPUT_LIMIT) throw PackageError(message(R.string.error_file_text_size))
                String(buffer, 0, count)
            }
        } catch (_: CharacterCodingException) {
            throw PackageError(message(R.string.error_file_encoding))
        }
    }

    private fun postNotification(app: MiniApp, body: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(app.instance, app.name, NotificationManager.IMPORTANCE_DEFAULT))
        if (manager.getNotificationChannel(app.instance)?.importance == NotificationManager.IMPORTANCE_NONE) {
            throw PackageError(message(R.string.error_notifications_disabled))
        }
        val open = Intent(this, MainActivity::class.java)
            .setAction(ACTION_OPEN_MINIAPP)
            .setData("integapp://notification/${app.instance}".toUri())
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_INSTANCE, app.instance)
        val pending = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE)
        manager.notify(app.instance, 1, Notification.Builder(this, app.instance)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(app.name)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build())
    }

    private data class Pending(val action: NativeAction, val target: String?, val writeText: String?)
}

/** Share of the runner column that the expanded debug console keeps. */
private const val ConsoleWeight = 0.42f

@Composable
private fun OperationStatus(message: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Text(
            message,
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall
        )
    }
}

private val NativeAction.category: String
    get() = when (this) {
        NativeAction.OpenFile, NativeAction.SaveFile -> "Files"
        NativeAction.ShizukuInfo, NativeAction.DhizukuInfo, NativeAction.RootInfo -> "Services"
        else -> "Runtime"
    }
