package io.integapp.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStreamReader
import java.nio.charset.CharacterCodingException

class RunnerActivity : LocalizedActivity() {
    private val host by lazy { HostState.get(this) }
    private val store by lazy { IntegStore.get(this) }
    private val app by lazy { intent.getStringExtra(EXTRA_INSTANCE)?.let(store::find) }
    private var layout by mutableStateOf<NativeLayout?>(null)
    private var fields by mutableStateOf<Map<String, String>>(emptyMap())
    private var pending by mutableStateOf<Pending?>(null)
    private var activeWidget by mutableIntStateOf(-1)
    private var status by mutableStateOf<String?>(null)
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
        if (restoredAction != null) pending = Pending(restoredAction, savedInstanceState?.getString("target"))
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
                    }
                }
                ContentPage { modifier ->
                    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                            Column(
                                Modifier.fillMaxSize().layoutOutline(guides = true).verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(13.dp)
                            ) {
                                patch?.title?.let { Text(it, style = MaterialTheme.typography.headlineMedium) }
                                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                                if (activeWidget < 0) status?.let { OperationStatus(it) }
                                val reveal = remember { MutableTransitionState(false) }
                                reveal.targetState = layout != null
                                AnimatedVisibility(
                                    visibleState = reveal,
                                    enter = fadeIn(tween(120.scaled(LocalDeveloperTools.current.animatorScale))),
                                    label = "Integrated app"
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
                                        layout?.widgets.orEmpty().forEachIndexed { index, original ->
                                            if (index + 1 in patch?.hidden.orEmpty()) return@forEachIndexed
                                            val widget = original.withModuleLabel(patch?.labels?.get(index + 1))
                                            Box(Modifier.layoutOutline()) {
                                                when (widget) {
                                                    is NativeWidget.Text -> Text(widget.value, style = if (widget.heading) {
                                                        MaterialTheme.typography.headlineMedium
                                                    } else MaterialTheme.typography.bodyLarge)
                                                    is NativeWidget.Picture -> app?.let { AppPicture(store, it, widget) }
                                                    is NativeWidget.Input -> OutlinedTextField(
                                                        value = fields[widget.id].orEmpty(),
                                                        onValueChange = { value -> setValue(widget.id, value.take(INPUT_LIMIT)) },
                                                        readOnly = busy,
                                                        label = { Text(widget.label) },
                                                        singleLine = widget.lines == 1,
                                                        minLines = widget.lines,
                                                        modifier = Modifier.fillMaxWidth()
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
                                                status?.let { OperationStatus(it) }
                                                if (widget is NativeWidget.Button && widget.action == NativeAction.Camera) {
                                                    preview?.let {
                                                        Image(it.asImageBitmap(), contentDescription = stringResource(R.string.camera_preview), modifier = Modifier.fillMaxWidth())
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (tools.scriptDebugger) ScriptDebuggerPanel(
                            allowed = app?.debuggable == true,
                            state = debugState,
                            lan = lan,
                            execute = { console(it, remote = false) },
                            modifier = Modifier.fillMaxHeight(.32f)
                        )
                    }
                }
            }
        }
    }

    override fun onStop() {
        stopLan()
        super.onStop()
    }

    private fun startLan() {
        if (app?.debuggable != true || !host.developerTools.value.scriptDebugger || lanJob != null) return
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
        outState.putBundle("fields", Bundle().apply { fields.forEach { (id, value) -> putString(id, value) } })
        pending?.let {
            outState.putString("pending", it.action.name)
            outState.putString("target", it.target)
        }
    }

    private fun loadLayout(restored: Bundle?) {
        val current = app
        if (current == null || !current.isNative) {
            status = if (current == null) getString(R.string.runner_uninstalled) else getString(R.string.runner_legacy)
            host.record("Runtime", "Native layout unavailable", current)
            busy = false
            return
        }
        layoutJob = lifecycleScope.launch {
            try {
                val (content, initial) = withContext(Dispatchers.IO) {
                    val loaded = NativeLayout.load(File(current.assets, current.entry), current.permissions, current.assets)
                    loaded to loaded.fields.mapValues { (id, field) ->
                        val value = restored?.getString(id) ?: field.key?.let { store.storage(current, "get", it, null) }
                        value.orEmpty().take(INPUT_LIMIT)
                    }
                }
                layout = content
                fields = initial
                host.record("Runtime", "Native interface launched", current)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                status = (error as? PackageError)?.text?.resolve(this@RunnerActivity) ?: getString(R.string.runner_layout_failed)
                host.record("Runtime", "Could not launch native interface", current)
            } finally {
                busy = false
            }
        }
    }

    private fun setValue(id: String, value: String) {
        fields = fields + (id to value)
    }

    private fun run(button: NativeWidget.Button) {
        if (busy || pending != null) return
        val action = button.action
        val target = button.target
        val content = fields[target].orEmpty()
        complete(action) { current ->
            action.permission?.let { requireAllowed(current, it) }
            when (action) {
                NativeAction.Save, NativeAction.Restore -> {
                    val field = checkNotNull(layout?.fields?.get(target))
                    val key = checkNotNull(field.key)
                    if (action == NativeAction.Save) {
                        withContext(Dispatchers.IO) { store.storage(current, "set", key, content) }
                        getString(R.string.runner_saved)
                    } else {
                        val value = withContext(Dispatchers.IO) { store.storage(current, "get", key, null) }
                        setValue(field.id, value.orEmpty().take(INPUT_LIMIT))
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
                    pending = Pending(action, target)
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
        val initial = fields
        val debugging = current.debuggable && host.developerTools.value.scriptDebugger
        val result = withContext(Dispatchers.IO) {
            if (debugging) debugScript(store, current, id, steps, initial, debugger)
            else executeScript(store, current, steps, initial)
        }
        fields = result.fields
        return result.status ?: getString(R.string.runner_script_done)
    }

    private fun console(command: String, remote: Boolean): String {
        val current = app
        if (current?.debuggable != true || !host.developerTools.value.scriptDebugger) return ConsoleDenied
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

    private fun complete(action: NativeAction, operation: suspend (MiniApp) -> String?) {
        val current = app ?: return
        lifecycleScope.launch {
            layoutJob?.join()
            busy = true
            status = null
            try {
                if (layout == null) throw PackageError(message(R.string.runner_layout_pending))
                if (!store.isCurrent(current)) throw PackageError(message(R.string.runner_uninstalled))
                val message = operation(current)
                status = message
                host.record(action.category, "${action.wire} · ${if (message == null) "Requested" else "Succeeded"}", current)
            } catch (_: ScriptDebugStopped) {
                status = getString(R.string.debugger_stopped)
                host.record("Debug", "Script run stopped", current)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                status = (error as? PackageError)?.text?.resolve(this@RunnerActivity) ?: getString(R.string.runner_action_failed)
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
                val value = fields[target].orEmpty()
                withContext(Dispatchers.IO) {
                    val stream = contentResolver.openOutputStream(uri, "wt") ?: throw PackageError(message(R.string.error_file_write))
                    stream.bufferedWriter(Charsets.UTF_8).use { it.write(value) }
                }
                getString(R.string.runner_file_written)
            }
        }
    }

    private fun cancel(action: NativeAction, message: String) {
        status = message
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
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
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

    private data class Pending(val action: NativeAction, val target: String?)
}

@Composable
private fun OperationStatus(message: String) {
    Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

private val NativeAction.category: String
    get() = when (this) {
        NativeAction.OpenFile, NativeAction.SaveFile -> "Files"
        NativeAction.ShizukuInfo, NativeAction.DhizukuInfo, NativeAction.RootInfo -> "Services"
        else -> "Runtime"
    }
