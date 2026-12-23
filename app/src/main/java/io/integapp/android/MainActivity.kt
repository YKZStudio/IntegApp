package io.integapp.android

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

const val EXTRA_INSTANCE = "io.integapp.android.INSTANCE"
internal const val ACTION_OPEN_MINIAPP = "io.integapp.android.OPEN_MINIAPP"

class MainActivity : LocalizedActivity() {
    private val model: LibraryModel by viewModels()

    private var statusMessage by mutableStateOf<UiText?>(null)
    private val binderReceived = Shizuku.OnBinderReceivedListener { runOnUiThread { model.refreshServices() } }
    private val binderDied = Shizuku.OnBinderDeadListener { runOnUiThread { model.refreshServices() } }
    private val shizukuResult = Shizuku.OnRequestPermissionResultListener { code, result ->
        if (code == SHIZUKU_REQUEST) onAuthorization(Service.Shizuku, result)
    }

    private val openDocument = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri?.scheme == "content") model.install {
            contentResolver.openInputStream(uri) ?: throw PackageError(message(R.string.error_selected_file))
        }
    }
    private val openCatalog = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri?.scheme == "content") model.importCatalog {
            contentResolver.openInputStream(uri) ?: throw PackageError(message(R.string.error_selected_catalog))
        }
    }
    private val openModule = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri?.scheme == "content") model.importModule {
            contentResolver.openInputStream(uri) ?: throw PackageError(message(R.string.error_selected_file))
        }
    }
    private val saveBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri?.scheme == "content") model.exportBackup(uri, full = false)
    }
    private val saveFullBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri?.scheme == "content") model.exportBackup(uri, full = true)
    }
    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri?.scheme == "content") model.previewBackup(uri)
    }
    private val systemPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        model.host.record("Permissions", if (granted) "Android permission granted" else "Android permission denied")
        model.refreshAuthorization()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Shizuku.addBinderReceivedListener(binderReceived)
        Shizuku.addBinderDeadListener(binderDied)
        Shizuku.addRequestPermissionResultListener(shizukuResult)
        setContent {
            IntegTheme(model.host) {
                LibraryScreen(
                    model = model,
                    onImport = { openDocument.launch(arrayOf("*/*")) },
                    onCatalogImport = { openCatalog.launch(arrayOf("*/*")) },
                    onOpen = { openMiniApp(it.instance) },
                    onPin = { pinShortcut(it) },
                    onGrant = { app, capability, enabled ->
                        if (model.setGrant(app, capability, enabled) && enabled) {
                            capability.androidPermission?.let { permission ->
                                if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                                    systemPermission.launch(permission)
                                }
                            }
                        }
                    },
                    systemGranted = { capability ->
                        when (capability) {
                            Capability.Shizuku -> model.services[Service.Shizuku] == ServiceState.Granted
                            Capability.Dhizuku -> model.services[Service.Dhizuku] == ServiceState.Granted
                            Capability.Root -> model.host.rootEnabled.value
                            else -> hasSystemCapability(this, capability)
                        }
                    },
                    settings = { modifier, openDeveloper ->
                        SettingsScreen(model.host, model.modules, model.services, statusMessage, modifier,
                            busy = model.busy,
                            onExportBackup = { full ->
                                val date = java.time.LocalDate.now()
                                if (full) saveFullBackup.launch("IntegApp-full-$date.zip")
                                else saveBackup.launch("IntegApp-$date.zip")
                            },
                            onImportBackup = { openBackup.launch(arrayOf("*/*")) },
                            onImportModule = { openModule.launch(arrayOf("*/*")) },
                            onRefresh = model::refreshServices, onRequest = ::request, onManager = ::openManager,
                            rootBusy = model.rootBusy, onRoot = model::setRoot, onOpenDeveloper = openDeveloper, onLanguage = { language ->
                                if (model.host.language != language) {
                                    model.host.language = language
                                    recreate()
                                }
                            })
                    },
                    onSystemSettings = {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                    }
                )
                Installer(model)
                model.restorePlan?.let { RestoreReview(it, model::cancelRestore, model::restoreBackup, model.busy, model.restoreError) }
            }
        }
        if (savedInstanceState == null) receiveShortcut(intent)
    }

    override fun onResume() {
        super.onResume()
        model.refreshLocale(resources.configuration.locales[0])
        model.refreshAuthorization()
        model.refreshServices()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveShortcut(intent)
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderReceived)
        Shizuku.removeBinderDeadListener(binderDied)
        Shizuku.removeRequestPermissionResultListener(shizukuResult)
        super.onDestroy()
    }

    private fun request(service: Service) {
        model.host.record("Permissions", "Requested ${service.label} authorization for IntegApp")
        statusMessage = null
        val failure = runCatching {
            when (service) {
                Service.Shizuku -> Services.requestShizuku(SHIZUKU_REQUEST)
                Service.Dhizuku -> Services.requestDhizuku(this) { result ->
                    runOnUiThread { if (!isDestroyed) onAuthorization(service, result) }
                }
            }
        }.exceptionOrNull()
        if (failure != null) {
            statusMessage = (failure as? PackageError)?.text ?: message(R.string.error_auth_request)
            model.host.record("Permissions", "${service.label} authorization request failed")
            model.refreshServices()
        }
    }

    private fun onAuthorization(service: Service, result: Int) {
        val granted = result == PackageManager.PERMISSION_GRANTED
        statusMessage = if (granted) message(R.string.service_authorized, service.label) else message(R.string.service_denied, service.label)
        model.host.record("Permissions", "${service.label} authorization ${if (granted) "granted" else "denied"}")
        model.refreshServices()
    }

    private fun openManager(service: Service) {
        val intent = packageManager.getLaunchIntentForPackage(service.packageName)
        if (intent == null || runCatching { startActivity(intent) }.isFailure) {
            statusMessage = message(R.string.service_open_hint, service.label)
        }
    }

    companion object {
        private const val SHIZUKU_REQUEST = 4301
    }

    private fun receiveShortcut(intent: Intent) {
        if (intent.action != ACTION_OPEN_MINIAPP) return
        val instance = intent.getStringExtra(EXTRA_INSTANCE) ?: return
        if (model.store.find(instance) == null) {
            Toast.makeText(this, R.string.shortcut_removed, Toast.LENGTH_SHORT).show()
        } else {
            openMiniApp(instance)
        }
    }

    private fun openMiniApp(instance: String) {
        startActivity(runnerIntent(this, instance))
    }

    private fun pinShortcut(app: MiniApp) {
        val manager = getSystemService(ShortcutManager::class.java)
        if (manager?.isRequestPinShortcutSupported != true) {
            model.report(message(R.string.shortcut_not_supported))
            return
        }
        if (manager.pinnedShortcuts.any { it.id == app.instance && it.isEnabled }) {
            model.report(message(R.string.shortcut_exists))
            return
        }
        val shortcutIntent = Intent(this, MainActivity::class.java)
            .setAction(ACTION_OPEN_MINIAPP)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_INSTANCE, app.instance)
        val bitmap = app.iconFile?.let { BitmapFactory.decodeFile(it.path) }
        val icon = bitmap?.let { Icon.createWithBitmap(it) } ?: Icon.createWithResource(this, R.drawable.ic_integapp)
        val shortcut = ShortcutInfo.Builder(this, app.instance)
            .setShortLabel(app.name)
            .setIcon(icon)
            .setIntent(shortcutIntent)
            .build()
        val requested = runCatching { manager.requestPinShortcut(shortcut, null) }.getOrDefault(false)
        model.host.record("Shortcuts", if (requested) "Requested pinned shortcut" else "Pinned shortcut request failed", app)
        model.report(if (requested) message(R.string.shortcut_confirm) else message(R.string.shortcut_request_error))
    }
}

internal fun hasSystemCapability(context: Context, capability: Capability): Boolean {
    val permission = capability.androidPermission
    if (permission != null &&
        ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
    ) return false
    return when (capability) {
        Capability.Notifications -> context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true
        Capability.Camera -> context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
        Capability.Root -> HostState.get(context).rootEnabled.value
        else -> true
    }
}

internal class LibraryModel(application: Application) : AndroidViewModel(application) {
    val store = IntegStore.get(application)
    val host = HostState.get(application)
    val modules = Modules.get(application)
    private val catalog = Catalog(application)
    var catalogApps by mutableStateOf(catalog.entries())
        private set
    var rootBusy by mutableStateOf(false)
        private set
    var services by mutableStateOf<Map<Service, ServiceState>>(emptyMap())
        private set
    private var serviceRefresh: Job? = null
    var apps by mutableStateOf(store.all())
        private set
    var busy by mutableStateOf(false)
        private set
    var notice by mutableStateOf<Pair<Int, UiText>?>(null)
        private set
    var authorizationRevision by mutableIntStateOf(0)
        private set

    private var lastLocale: java.util.Locale? = null
    fun refreshLocale(locale: java.util.Locale) {
        if (lastLocale != null && lastLocale != locale) apps = store.all()
        lastLocale = locale
    }

    fun refreshAuthorization() {
        authorizationRevision++
    }

    fun refreshServices() {
        serviceRefresh?.cancel()
        serviceRefresh = viewModelScope.launch {
            services = withContext(Dispatchers.IO) {
                Service.entries.associateWith { Services.status(getApplication(), it) }
            }
        }
    }

    fun importModule(open: () -> InputStream) {
        if (busy || restorePlan != null || installPlan != null) return
        busy = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { modules.import(open()) }
                report(message(R.string.module_imported))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                report((error as? PackageError)?.text ?: message(R.string.module_invalid))
            } finally {
                busy = false
            }
        }
    }

    fun report(message: UiText) {
        notice = (notice?.first ?: 0) + 1 to message
    }

    private val history = InstallHistory(application)
    private val english = application.withLanguage(AppLanguage.English).resources
    var installHistory by mutableStateOf(history.entries)
        private set
    var installPlan by mutableStateOf<InstallPlan?>(null)
        private set
    private val currentProgress = MutableStateFlow<InstallProgress?>(null)
    val installProgress = currentProgress.asStateFlow()
    private val progress: (InstallProgress) -> Unit = { currentProgress.value = it }

    private fun logInstall(message: String) {
        history.record(message)
        installHistory = history.entries
    }

    fun clearInstallHistory() {
        history.clear()
        installHistory = history.entries
    }

    fun install(open: () -> InputStream) = prepareInstall {
        open().use { store.prepare(it, null, progress) }
    }

    fun install(entry: CatalogApp) = prepareInstall {
        if (entry.sha256 == null) throw PackageError(message(R.string.error_package_checksum))
        downloadHttps(entry.url, PACKAGE_LIMIT) { store.prepare(it, entry, progress) }
    }

    private fun prepareInstall(load: () -> InstallPlan) {
        if (busy || installPlan != null || restorePlan != null) return
        busy = true
        currentProgress.value = InstallProgress(message(R.string.install_preparing))
        logInstall("Started reading app package")
        viewModelScope.launch {
            // Cancellation can discard the result on the way back to the main thread.
            var staged: InstallPlan? = null
            try {
                val plan = withContext(Dispatchers.IO) { load().also { staged = it } }
                installPlan = plan
                staged = null
                logInstall("Validated ${plan.app.name} ${plan.app.version}")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val reason = (error as? PackageError)?.text ?: message(R.string.install_prepare_error)
                logInstall("Could not prepare installation · ${reason.resolve(english)}")
                report(reason)
            } finally {
                staged?.let { it.discardStaging() }
                busy = false
                currentProgress.value = null
            }
        }
    }

    private suspend fun InstallPlan.discardStaging() {
        withContext(NonCancellable + Dispatchers.IO) { app.directory.deleteRecursively() }
    }

    override fun onCleared() {
        cancelRestore()
        // An unconfirmed review belongs to this model, which survives rotation.
        val plan = installPlan ?: return
        CoroutineScope(Dispatchers.IO).launch { plan.discardStaging() }
    }

    fun cancelInstall() {
        if (busy) return
        val plan = installPlan ?: return
        installPlan = null
        busy = true
        logInstall("Canceled installation of ${plan.app.name}")
        viewModelScope.launch {
            try {
                plan.discardStaging()
            } finally {
                busy = false
            }
        }
    }

    fun finishInstall(selection: Set<String>, accepted: Boolean, consent: InstallConsent) {
        if (busy) return
        val plan = installPlan ?: return
        if ((plan.license != null && !accepted) || !plan.accepts(consent)) return
        installPlan = null
        busy = true
        currentProgress.value = InstallProgress(message(R.string.install_installing, plan.app.name))
        if (plan.license != null) logInstall("Accepted license for ${plan.app.name}")
        if (plan.options.isNotEmpty()) logInstall("Installation options · ${selection.sorted().joinToString().ifEmpty { "None" }}")
        viewModelScope.launch {
            try {
                var lastPhase: UiText? = null
                val app = withContext(Dispatchers.IO) {
                    store.finish(plan, selection, accepted, consent) { update ->
                        if (lastPhase != update.message) {
                            lastPhase = update.message
                            viewModelScope.launch { logInstall(update.message.resolve(english)) }
                        }
                        progress(update)
                    }
                }
                apps = withContext(Dispatchers.IO) { store.all() }
                refreshAuthorization()
                val old = plan.update?.previous
                host.record("Packages", if (old == null) "Native app package installed" else "Updated from ${old.version}", app)
                logInstall("Installation complete · ${app.name} ${old?.let { it.version + " → " }.orEmpty()}${app.version}")
                report(message(if (old == null) R.string.install_success else R.string.update_success, app.name))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val reason = (error as? PackageError)?.text ?: message(R.string.install_finish_error)
                logInstall("Installation failed · ${reason.resolve(english)}")
                report(reason)
            } finally {
                plan.discardStaging()
                busy = false
                currentProgress.value = null
            }
        }
    }

    var restorePlan by mutableStateOf<RestorePlan?>(null)
        private set

    private fun transfer(fallback: () -> UiText, action: suspend () -> Unit) {
        if (busy || installPlan != null || restorePlan != null) return
        busy = true
        viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                report((error as? PackageError)?.text ?: fallback())
            } finally {
                busy = false
            }
        }
    }

    fun exportBackup(uri: Uri, full: Boolean) = transfer({ message(R.string.backup_write_error) }) {
        val entries = catalogApps
        val extra = if (full) FullBackup(modules.entries.value, store::grants, store::installedOptions, store::validatePackage) else null
        val (count, legacyCount) = withContext(Dispatchers.IO) {
            val installed = store.backupApps()
            val output = checkNotNull(getApplication<Application>().contentResolver.openOutputStream(uri, "wt"))
            writeBackup(output, installed, entries, extra, store::storageSnapshot) to installed.count { !it.isNative }
        }
        val summary = message(R.string.backup_saved, count, entries.size, extra?.modules?.size ?: 0)
        report(if (full && legacyCount > 0) message(R.string.backup_legacy_summary, summary, legacyCount) else summary)
    }

    fun previewBackup(uri: Uri) = transfer({ message(R.string.backup_invalid) }) {
        restoreError = null
        var staged: DataBackup? = null
        try {
            restorePlan = withContext(Dispatchers.IO) {
                val app = getApplication<Application>()
                checkNotNull(app.contentResolver.openInputStream(uri)).use { input ->
                    staged = readBackup(input, app.cacheDir, store::newStaging) {
                        store.validateStaged(it, null, allowExisting = true)
                    }
                }
                RestorePlan(checkNotNull(staged), store.all().associateBy { it.id })
            }
            staged = null
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { staged?.discard() }
        }
    }

    fun cancelRestore() {
        val plan = restorePlan ?: return
        restorePlan = null
        CoroutineScope(Dispatchers.IO).launch { plan.backup.discard() }
    }

    var restoreError by mutableStateOf<UiText?>(null)
        private set

    fun restoreBackup(selection: RestoreSelection) {
        if (busy || installPlan != null) return
        val plan = restorePlan ?: return
        busy = true
        restoreError = null
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { plan.preflight(selection, modules, catalog) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // Keep the review open so the user can deselect the conflicting group.
                restoreError = (error as? PackageError)?.text ?: message(R.string.backup_invalid)
                return@launch
            } finally {
                busy = false
            }
            if (restorePlan === plan) commitRestore(plan, selection)
        }
    }

    private fun commitRestore(plan: RestorePlan, selection: RestoreSelection) {
        restorePlan = null
        var restored = 0
        var merged = 0
        var moduleCount = 0
        fun failed() = message(R.string.backup_restore_error, restored, merged, moduleCount)
        transfer(::failed) {
            try {
                if (selection.catalog && plan.backup.catalog.isNotEmpty()) {
                    catalogApps = withContext(Dispatchers.IO) { catalog.merge(plan.backup.catalog) }
                    merged = plan.backup.catalog.size
                }
                withContext(Dispatchers.IO) {
                    for (saved in plan.backup.apps) {
                        if (saved.id !in selection.apps) continue
                        plan.restore(store, saved, selection)
                        restored++
                    }
                    if (selection.modules) {
                        modules.merge(plan.backup.modules)
                        moduleCount = plan.backup.modules.size
                    }
                }
                report(message(R.string.backup_restored, restored, merged, moduleCount))
            } catch (error: PackageError) {
                throw PackageError(message(R.string.backup_stop_reason, failed(), error.text))
            } finally {
                apps = withContext(NonCancellable + Dispatchers.IO) {
                    plan.backup.discard()
                    store.all()
                }
                refreshAuthorization()
            }
        }
    }

    var catalogSources by mutableStateOf(catalog.urls())
        private set
    var catalogPending by mutableStateOf(catalog.pending())
        private set

    fun importCatalog(open: () -> InputStream) = updateCatalog { open().use(catalog::importFrom) }

    fun importCatalog(url: String) = updateCatalog { catalog.importLink(url) }

    fun forgetCatalogSource(url: String) = updateCatalog({ message(R.string.catalog_source_removed) }) {
        catalog.forgetSource(url)
        catalog.entries()
    }

    fun submitCatalog(text: String) = updateCatalog({ message(R.string.catalog_submitted) }) {
        catalog.submit(text)
        catalog.entries()
    }

    fun reviewCatalog(entry: CatalogApp, accept: Boolean) = updateCatalog({
        message(if (accept) R.string.catalog_accepted else R.string.catalog_rejected)
    }) { catalog.review(entry, accept) }

    fun checkCatalogUpdates() {
        var failed = 0
        updateCatalog({
            val versions = apps.associate { it.id to it.version }
            val count = catalogApps.count { it.hasUpdate(versions[it.id]) }
            message(R.string.catalog_checked, count, catalogSources.size - failed, failed)
        }) {
            failed = catalog.refresh()
            catalog.entries()
        }
    }

    private fun updateCatalog(
        success: () -> UiText = { message(R.string.catalog_import_success) },
        load: () -> List<CatalogApp>
    ) = transfer({ message(R.string.catalog_import_error) }) {
        val (entries, sources, pending) = withContext(Dispatchers.IO) {
            Triple(load(), catalog.urls(), catalog.pending())
        }
        catalogApps = entries
        catalogSources = sources
        catalogPending = pending
        report(success())
    }

    fun setRoot(enabled: Boolean) {
        if (rootBusy) return
        if (!enabled) {
            host.setRootEnabled(false)
            refreshAuthorization()
            return
        }
        rootBusy = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { RootAccess.uid() }
                host.setRootEnabled(true)
                refreshAuthorization()
                report(message(R.string.root_authorized))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                report((error as? PackageError)?.text ?: message(R.string.root_check_failed))
            } finally {
                rootBusy = false
            }
        }
    }

    fun setGrant(app: MiniApp, capability: Capability, enabled: Boolean): Boolean {
        return try {
            store.setGrant(app, capability, enabled)
            host.record("Permissions", "${capability.key} · ${if (enabled) "Enabled" else "Revoked"}", app)
            refreshAuthorization()
            true
        } catch (_: Exception) {
            report(message(R.string.grant_save_error))
            false
        }
    }

    fun uninstall(app: MiniApp) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    store.uninstall(app)
                    val context = getApplication<Application>()
                    runCatching {
                        context.getSystemService(ShortcutManager::class.java)
                            ?.disableShortcuts(listOf(app.instance), context.withLanguage(host.language).getString(R.string.shortcut_removed))
                    }
                    runCatching {
                        context.getSystemService(NotificationManager::class.java)
                            ?.deleteNotificationChannel(app.instance)
                    }
                }
                apps = withContext(Dispatchers.IO) { store.all() }
                host.record("Packages", "App uninstalled", app)
                report(message(R.string.uninstall_success, app.name))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                report(message(R.string.uninstall_failed))
            } finally {
                busy = false
            }
        }
    }
}
