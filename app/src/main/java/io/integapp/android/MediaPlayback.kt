package io.integapp.android

import android.media.MediaPlayer
import android.view.Surface
import androidx.compose.foundation.AndroidEmbeddedExternalSurface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileInputStream

private enum class Playback { Idle, Preparing, Playing, Paused, Failed }

/** Main-thread ownership. A tap is the only way to create a player or resume playback. */
private class LocalPlayback(
    private val lifecycle: Lifecycle,
    private val store: IntegStore,
    private val app: MiniApp,
    private val widget: MediaWidget
) {
    companion object {
        // Bound native decoders and surfaces even in a long card with several players.
        private var active: LocalPlayback? = null
    }

    var player by mutableStateOf<MediaPlayer?>(null)
        private set
    var state by mutableStateOf(Playback.Idle)
        private set
    var aspect by mutableStateOf(16f / 9f)
        private set
    private var visible = false
    private val foreground get() = visible && lifecycle.currentState == Lifecycle.State.RESUMED

    fun visibilityChanged(shown: Boolean) {
        visible = shown
        if (!shown && player != null) release()
    }

    fun release(failed: Boolean = false) {
        val previous = player
        player = null
        if (active === this) active = null
        state = if (failed) Playback.Failed else Playback.Idle
        previous?.release()
    }

    fun pause() {
        when (state) {
            Playback.Preparing -> release()
            Playback.Playing -> guarded {
                checkNotNull(player).pause()
                state = Playback.Paused
            }
            else -> Unit
        }
    }

    fun toggle() {
        if (!foreground) return
        when (state) {
            Playback.Preparing, Playback.Playing -> pause()
            Playback.Paused -> guarded { start(checkNotNull(player)) }
            Playback.Idle, Playback.Failed -> guarded {
                active?.release()
                active = this
                player = MediaPlayer()
                state = Playback.Preparing
            }
        }
    }

    private fun guarded(action: () -> Unit) {
        try {
            action()
        } catch (_: Exception) {
            release(failed = true)
        }
    }

    private fun start(current: MediaPlayer) {
        if (!foreground) return release()
        current.start()
        state = Playback.Playing
    }

    private fun videoSize(width: Int, height: Int) {
        require(width in 1..2048 && height in 1..2048 && width * height <= 2_097_152)
        // Keep a malformed, extremely narrow frame from requesting an oversized texture.
        aspect = (width.toFloat() / height).coerceIn(1f / 8, 8f)
    }

    private fun prepared(current: MediaPlayer) {
        if (player !== current) return
        guarded {
            val tracks = current.trackInfo
            val video = tracks.any { it.trackType == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_VIDEO }
            require(video == (widget.kind == "video"))
            if (video) videoSize(current.videoWidth, current.videoHeight)
            else require(tracks.any { it.trackType == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO })
            start(current)
        }
    }

    private fun bind(current: MediaPlayer, surface: Surface?, input: FileInputStream, length: Long) {
        if (player !== current) return
        if (surface != null) {
            current.setSurface(surface)
            current.setOnVideoSizeChangedListener { mp, width, height ->
                if (player === mp && width > 0 && height > 0) guarded { videoSize(width, height) }
            }
        }
        current.setOnPreparedListener(::prepared)
        current.setOnCompletionListener { if (player === it) release() }
        current.setOnErrorListener { mp, _, _ ->
            if (player === mp) release(failed = true)
            true
        }
        current.setDataSource(input.fd, 0L, length)
        current.prepareAsync()
    }

    suspend fun prepare(current: MediaPlayer, surface: Surface?) {
        try {
            withContext(Dispatchers.IO) {
                val path = checkNotNull(widget.path)
                require(validMediaPath(widget.kind, path))
                val file = checkNotNull(store.dataFile(app, path))
                FileInputStream(file).use { input ->
                    require(input.matchesMedia(widget.kind, path))
                    val length = input.channel.size()
                    // setDataSource duplicates the checked descriptor; close ours on success or cancellation.
                    withContext(Dispatchers.Main.immediate) { bind(current, surface, input, length) }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (player === current) release(failed = true)
        }
    }
}

@Composable
internal fun WidgetHost.MediaPlayback(widget: MediaWidget) {
    val lifecycle = checkNotNull(LocalView.current.findViewTreeLifecycleOwner()).lifecycle
    val session = remember(lifecycle, store, app, widget.kind, widget.path) {
        LocalPlayback(lifecycle, store, app, widget)
    }
    DisposableEffect(session) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> session.pause()
                Lifecycle.Event.ON_DESTROY -> session.release()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            session.release()
        }
    }
    Column(
        Modifier.fillMaxWidth().onGloballyPositioned { session.visibilityChanged(!it.boundsInWindow().isEmpty) },
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val current = session.player
        if (widget.kind == "video") {
            Box(
                Modifier.fillMaxWidth().widthIn(min = 220.dp).height(220.dp).background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                if (current != null) key(current) {
                    // Embedded texture follows the LazyColumn clip. No surface is allocated before Play.
                    AndroidEmbeddedExternalSurface(Modifier.aspectRatio(session.aspect)) {
                        onSurface { surface, _, _ ->
                            surface.onDestroyed { if (session.player === current) session.release() }
                            session.prepare(current, surface)
                        }
                    }
                }
            }
        } else if (current != null) {
            LaunchedEffect(current) { session.prepare(current, null) }
        }
        val action = when (session.state) {
            Playback.Preparing -> R.string.media_cancel_preparing
            Playback.Playing -> R.string.media_pause
            Playback.Paused -> R.string.media_resume
            Playback.Failed -> R.string.media_retry
            Playback.Idle -> R.string.media_play
        }
        val canStop = session.state == Playback.Playing || session.state == Playback.Preparing
        OutlinedButton(enabled = enabled || canStop, onClick = session::toggle) { Text(stringResource(action)) }
        if (session.state == Playback.Failed) {
            Text(stringResource(R.string.media_unavailable), color = MaterialTheme.colorScheme.error)
        }
    }
}
