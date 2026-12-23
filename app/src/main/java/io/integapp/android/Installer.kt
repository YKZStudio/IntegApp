package io.integapp.android

import android.os.Bundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun Installer(model: LibraryModel) {
    val progress by model.installProgress.collectAsState()
    val active = progress
    when {
        active != null -> AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            title = { Text(stringResource(R.string.install_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(active.message.resolve())
                    if (active.total == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else LinearProgressIndicator(
                        progress = { (active.bytes.toDouble() / active.total).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (active.bytes > 0 || active.total != null) Text(
                        sizeLabel(active.bytes) + (active.total?.let { " / ${sizeLabel(it)}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {}
        )
        model.installPlan != null -> InstallReview(checkNotNull(model.installPlan), model::cancelInstall, model::finishInstall)
    }
}

private class InstallChecks(selected: Set<String>, accepted: Boolean = false, initial: InstallConsent = InstallConsent()) {
    var selected by mutableStateOf(selected)
    var accepted by mutableStateOf(accepted)
    var consent by mutableStateOf(initial)
}

// rememberSaveable inputs invalidate live state, but are not checked when restoring a Bundle.
private fun installChecksSaver(instance: String) = Saver<InstallChecks, Bundle>(
    save = { checks ->
        Bundle().apply {
            putString("instance", instance)
            putStringArrayList("selected", ArrayList(checks.selected))
            putBoolean("accepted", checks.accepted)
            putBoolean("downgrade", checks.consent.allowDowngrade)
            putBoolean("trusted", checks.consent.trustReplacement)
            putStringArrayList("grants", ArrayList(checks.consent.grants.map { it.key }))
        }
    },
    restore = { state ->
        if (state.getString("instance") != instance) null
        else InstallChecks(state.getStringArrayList("selected").orEmpty().toSet(), state.getBoolean("accepted"),
            InstallConsent(
                Capability.entries.filterTo(mutableSetOf()) { it.key in state.getStringArrayList("grants").orEmpty() },
                state.getBoolean("downgrade"), state.getBoolean("trusted")
            ))
    }
)

@Composable
private fun InstallReview(plan: InstallPlan, cancel: () -> Unit, finish: (Set<String>, Boolean, InstallConsent) -> Unit) {
    val checks = rememberSaveable(plan.app.instance, saver = installChecksSaver(plan.app.instance)) {
        InstallChecks(plan.options.filter { it.enabledByDefault }.map { it.id }.toSet())
    }
    val selected = checks.selected
    val accepted = checks.accepted
    val resources = plan.selectedResources(selected)
    AlertDialog(
        onDismissRequest = cancel,
        title = { Text(plan.app.name) },
        text = {
            Column(
                Modifier.heightIn(max = 470.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(stringResource(R.string.install_version_id, plan.app.version, plan.app.id), style = MaterialTheme.typography.bodySmall)
                val update = plan.update
                val action = when {
                    plan.downgrade -> R.string.install_downgrade
                    update?.order == 0 -> R.string.install_reinstall
                    else -> R.string.install_update
                }
                if (update != null) {
                    Text("${stringResource(action)} · ${update.previous.version} → ${plan.app.version}",
                        style = MaterialTheme.typography.titleMedium)
                }
                if (plan.app.description.isNotBlank()) Text(plan.app.description)
                if (plan.app.author.isNotBlank()) Text("${stringResource(R.string.install_author)} · ${plan.app.author}")
                SelectionContainer {
                    Text(plan.app.signer?.let { stringResource(R.string.install_signed, it) }
                        ?: stringResource(R.string.install_unsigned), style = MaterialTheme.typography.bodySmall)
                }
                if (plan.app.changelog.isNotBlank()) {
                    Text(stringResource(R.string.install_changes), style = MaterialTheme.typography.titleMedium)
                    Text(plan.app.changelog)
                }
                if (update != null) {
                    Text(stringResource(R.string.install_data_kept, update.previous.dataVersion, plan.app.dataVersion))
                    val context = LocalContext.current
                    if (update.retained.isNotEmpty()) Text(stringResource(R.string.install_retained,
                        update.retained.joinToString { context.getString(it.label) }))
                    if (plan.needsTrust) InstallCheck(stringResource(R.string.install_trust_source),
                        checks.consent.trustReplacement) { checks.consent = checks.consent.copy(trustReplacement = it) }
                    if (plan.downgrade) InstallCheck(stringResource(R.string.install_allow_downgrade),
                        checks.consent.allowDowngrade) { checks.consent = checks.consent.copy(allowDowngrade = it) }
                }
                if (plan.addedPermissions.isNotEmpty()) {
                    Text(stringResource(R.string.install_new_grants), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.install_grant_help), style = MaterialTheme.typography.bodySmall)
                    for (capability in plan.addedPermissions) {
                        val granted = checks.consent.grants
                        InstallCheck("${stringResource(capability.label)} · ${stringResource(capability.description)}",
                            capability in granted) { enabled ->
                            checks.consent = checks.consent.copy(grants = if (enabled) granted + capability else granted - capability)
                        }
                    }
                }
                if (plan.options.isNotEmpty()) {
                    Text(stringResource(R.string.install_options), style = MaterialTheme.typography.titleMedium)
                    for (option in plan.options) {
                        val bytes = plan.resources.filter { it.option == option.id }.sumOf { it.bytes }
                        InstallCheck(
                            if (bytes > 0) "${option.label} · ${sizeLabel(bytes)}" else option.label,
                            option.id in selected
                        ) { checked ->
                            checks.selected = if (checked) checks.selected + option.id else checks.selected - option.id
                        }
                    }
                }
                if (plan.resources.isNotEmpty()) {
                    Text(stringResource(R.string.install_data_size, sizeLabel(resources.sumOf { it.bytes })), style = MaterialTheme.typography.titleMedium)
                    val hosts = resources.map { catalogUrl(it.url).host }.distinct()
                    if (hosts.isNotEmpty()) Text(hosts.joinToString(), style = MaterialTheme.typography.bodySmall)
                }
                plan.license?.let { license ->
                    Text(stringResource(R.string.install_license), style = MaterialTheme.typography.titleMedium)
                    SelectionContainer { Text(license, style = MaterialTheme.typography.bodySmall) }
                    InstallCheck(stringResource(R.string.install_accept_license), accepted) { checks.accepted = it }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = (plan.license == null || accepted) && plan.accepts(checks.consent),
                onClick = { finish(selected, accepted, checks.consent) }) {
                Text(stringResource(when {
                    plan.downgrade -> R.string.install_downgrade
                    plan.update?.order == 0 -> R.string.install_reinstall
                    plan.update != null -> R.string.install_update
                    resources.isNotEmpty() -> R.string.install_download_action
                    else -> R.string.install_action
                }))
            }
        },
        dismissButton = { TextButton(onClick = cancel) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun InstallCheck(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked, onCheckedChange = null)
        Text(label, modifier = Modifier.weight(1f))
    }
}

