package io.integapp.android

import android.opengl.GLSurfaceView
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.util.Locale

class BenchmarkActivity : LocalizedActivity() {
    private lateinit var surface: GLSurfaceView
    private lateinit var renderer: OrbitRenderer
    private var level by mutableStateOf(Load.Light)
    private var running by mutableStateOf(false)
    private var result by mutableStateOf<FrameReport?>(null)
    private var device by mutableStateOf("")
    private var interrupted by mutableStateOf(false)
    private var generation = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        renderer = OrbitRenderer(
            onDevice = { name -> runOnUiThread { device = name ?: getString(R.string.benchmark_unknown_renderer) } },
            onReport = { token, report -> runOnUiThread {
                if (generation == token && running) {
                    result = report
                    if (report.finished) {
                        running = false
                        surface.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                    }
                }
            } }
        )
        surface = GLSurfaceView(this).apply {
            // Keep the preview above the window so it does not clear Compose's background.
            setZOrderOnTop(true)
            setEGLConfigChooser(8, 8, 8, 0, 16, 0)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
            holder.setFixedSize(480, 320)
            contentDescription = getString(R.string.benchmark_preview)
        }
        setContent {
            IntegTheme(HostState.get(this)) {
                ContentPage { modifier ->
                    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.benchmark_title), style = MaterialTheme.typography.headlineMedium)
                        AndroidView(factory = { surface }, modifier = Modifier.fillMaxWidth().aspectRatio(1.5f))
                        Text(stringResource(R.string.benchmark_resolution, level.rings))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Load.entries.forEach { option ->
                                FilterChip(selected = level == option, enabled = !running, label = { Text(stringResource(option.label)) },
                                    onClick = { level = option; configure(false) })
                            }
                        }
                        Button(onClick = { configure(!running) }) {
                            Text(if (running) stringResource(R.string.benchmark_stop) else stringResource(R.string.benchmark_start))
                        }
                        val sample = result
                        Text(when {
                            sample?.finished == true -> stringResource(R.string.benchmark_done)
                            sample != null -> stringResource(R.string.benchmark_sampling, sample.nanos / 1_000_000_000L)
                            running -> stringResource(R.string.benchmark_warming)
                            interrupted -> stringResource(R.string.benchmark_interrupted)
                            else -> stringResource(R.string.benchmark_explainer)
                        }, style = MaterialTheme.typography.titleMedium)
                        if (sample != null) {
                            Text(String.format(Locale.ROOT, "%.1f FPS", sample.fps), style = MaterialTheme.typography.headlineLarge)
                            Text(stringResource(R.string.benchmark_frame_times, sample.meanMs, sample.worstNanos / 1e6))
                            Text(stringResource(R.string.benchmark_frames, sample.frames))
                        }
                        if (device.isNotEmpty()) Text(device, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    private fun configure(start: Boolean) {
        interrupted = running && !start
        running = start
        result = null
        val token = ++generation
        val selected = level
        surface.queueEvent { renderer.configure(selected, token, start) }
        surface.renderMode = if (start) GLSurfaceView.RENDERMODE_CONTINUOUSLY else GLSurfaceView.RENDERMODE_WHEN_DIRTY
        surface.requestRender()
    }

    override fun onResume() {
        super.onResume()
        surface.onResume()
    }

    override fun onPause() {
        if (running) configure(false)
        surface.onPause()
        super.onPause()
    }
}
