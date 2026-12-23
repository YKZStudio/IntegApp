package io.integapp.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

@Composable
internal fun CatalogDetails(app: CatalogApp, model: LibraryModel, pending: Boolean, installed: Boolean, close: () -> Unit) {
    val canImportModule = app.isModule && !installed && !pending
    AlertDialog(
        onDismissRequest = close,
        title = { Text(app.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${app.id} · v${app.version}")
                Text(stringResource(if (app.official) R.string.catalog_verified else R.string.catalog_unverified))
                if (pending && model.catalogApps.any { it.key == app.key }) {
                    Text(stringResource(R.string.catalog_replace), color = MaterialTheme.colorScheme.error)
                }
                if (app.isModule) Text(stringResource(R.string.catalog_module_help))
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(app.url, style = MaterialTheme.typography.bodySmall)
                        app.sha256?.let { Text("SHA-256\n$it", style = MaterialTheme.typography.bodySmall) }
                    }
                }
                if (app.screenshots.isNotEmpty()) CatalogScreenshots(app.screenshots)
                if (app.history.isNotEmpty()) {
                    SectionLabel(stringResource(R.string.catalog_history))
                    app.history.forEach { release ->
                        Column {
                            Text("v${release.version}  ${release.date}", style = MaterialTheme.typography.titleSmall)
                            if (release.notes.isNotBlank()) Text(release.notes, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (pending) {
                TextButton(enabled = !model.busy, onClick = { model.reviewCatalog(app, true); close() }) {
                    Text(stringResource(R.string.catalog_accept))
                }
            } else if (canImportModule) {
                TextButton(enabled = !model.busy, onClick = {
                    model.importModule {
                        downloadHttps(app.url, MODULE_LIMIT.toLong()) { verifyCatalogModule(app, it) }
                    }
                    close()
                }) { Text(stringResource(R.string.module_import)) }
            } else TextButton(onClick = close) { Text(stringResource(R.string.close)) }
        },
        dismissButton = {
            if (pending || canImportModule) FlowRow {
                if (pending) {
                    TextButton(enabled = !model.busy, onClick = { model.reviewCatalog(app, false); close() }) {
                        Text(stringResource(R.string.catalog_reject), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = close) { Text(stringResource(R.string.cancel)) }
            }
        }
    )
}

private const val SCREENSHOT_LIMIT = 2L * 1024 * 1024
private val imageRequests = Semaphore(2)

internal fun screenshotSample(width: Int, height: Int): Int {
    require(width in 1..4096 && height in 1..4096 && width * height <= 8_388_608)
    var sample = 1
    while (maxOf(width, height) > 1024 * sample) sample *= 2
    return sample
}

private fun loadScreenshot(url: String): Bitmap {
    val bytes = downloadHttps(url, SCREENSHOT_LIMIT) { input ->
        val output = ByteArrayOutputStream()
        input.copyLimited(output, SCREENSHOT_LIMIT, message(R.string.error_transfer_size))
        output.toByteArray()
    }
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    require(options.outMimeType in setOf("image/png", "image/jpeg", "image/webp"))
    options.inSampleSize = screenshotSample(options.outWidth, options.outHeight)
    options.inJustDecodeBounds = false
    return checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options))
}

@Composable
private fun CatalogScreenshots(urls: List<String>) {
    var selected by remember(urls) { mutableStateOf<String?>(null) }
    SectionLabel(stringResource(R.string.catalog_screenshots))
    urls.forEachIndexed { index, url ->
        TextButton(onClick = { selected = if (selected == url) null else url }) {
            Text(stringResource(R.string.catalog_preview, index + 1, catalogUrl(url).host))
        }
    }
    selected?.let { url ->
        key(url) {
            val result by produceState<Result<Bitmap>?>(null) {
                value = withContext(Dispatchers.IO) { imageRequests.withPermit { runCatching { loadScreenshot(url) } } }
            }
            val bitmap = result?.getOrNull()
            when {
                result == null -> CircularProgressIndicator()
                bitmap == null -> Text(stringResource(R.string.catalog_image_error))
                else -> Image(bitmap.asImageBitmap(), stringResource(R.string.catalog_screenshots), Modifier.fillMaxWidth().heightIn(max = 440.dp))
            }
        }
    }
}
