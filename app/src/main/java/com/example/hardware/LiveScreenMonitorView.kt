package com.example.hardware

import android.annotation.SuppressLint
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.TvOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.core.i18n.LocalAppStrings
import com.example.core.model.ConsolePlatform
import com.example.ui.theme.CrimsonStop
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun LiveScreenMonitorView(
    stationId: String,
    platform: ConsolePlatform,
    streamUrl: String,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    nativeSessionState: StationStreamSessionState? = null,
    showGamepadOverlay: Boolean = false,
    onToggleGamepad: (() -> Unit)? = null,
    onControllerStateChange: (ChiakiControllerState) -> Unit = {},
    onToggleNativeMute: () -> Unit = {},
    onReconnectNative: () -> Unit = {},
    streamEngine: ConsoleStreamEngine = DefaultConsoleStreamEngine(),
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val trimmedUrl = streamUrl.trim()
    val kind = remember(trimmedUrl, streamEngine) { streamEngine.resolveStreamKind(trimmedUrl) }
    val nativeActive = ChiakiNativeBridge.isNativeLibraryLoaded &&
        nativeSessionState != null &&
        (nativeSessionState.state == NativeStreamState.STREAMING ||
            nativeSessionState.state == NativeStreamState.CONNECTING ||
            nativeSessionState.state == NativeStreamState.RECONNECTING)
    val nativeFault = ChiakiNativeBridge.isNativeLibraryLoaded &&
        nativeSessionState != null &&
        (nativeSessionState.state == NativeStreamState.ERROR ||
            nativeSessionState.state == NativeStreamState.DISCONNECTED) &&
        !nativeSessionState.lastError.isNullOrBlank()

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(if (isFullscreen) 0.dp else 18.dp))
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        if (nativeActive && nativeSessionState != null) {
            NativeChiakiSurfaceViewer(
                stationId = stationId,
                sessionState = nativeSessionState,
                isFullscreen = isFullscreen,
                showGamepadOverlay = showGamepadOverlay,
                onToggleGamepad = onToggleGamepad,
                onControllerStateChange = onControllerStateChange,
                onToggleMute = onToggleNativeMute,
                onReconnect = onReconnectNative,
                onToggleFullscreen = onToggleFullscreen
            )
            return@Box
        }

        if (nativeFault && nativeSessionState != null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianBackground)
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.TvOff,
                    contentDescription = strings.offlineLabel,
                    tint = CrimsonStop,
                    modifier = Modifier.size(36.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = nativeSessionState.lastError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(10.dp))
                IconButton(
                    onClick = onReconnectNative,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(SurfaceCard)
                        .testTag("native_error_reconnect_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = strings.reconnectStream,
                        tint = EmeraldActive
                    )
                }
            }
            return@Box
        }

        when (kind) {
            ScreenStreamKind.NONE -> {
                val (title, desc) = when {
                    platform == ConsolePlatform.XBOX ->
                        strings.xboxNativePendingTitle to strings.xboxNativePendingDesc
                    ChiakiNativeBridge.isNativeLibraryLoaded ->
                        strings.nativeEngineReadyTitle to strings.nativeEngineReadyDesc
                    else ->
                        strings.nativeEnginePendingTitle to strings.nativeEnginePendingDesc
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(SurfaceCard)
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.TvOff,
                        contentDescription = strings.noStreamConfigured,
                        tint = TextSecondary,
                        modifier = Modifier.size(38.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }

            ScreenStreamKind.HTTP_SNAPSHOT -> {
                HttpSnapshotStreamViewer(
                    url = trimmedUrl,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen
                )
            }

            ScreenStreamKind.IN_APP_WEB_STREAM -> {
                InAppWebStreamViewer(
                    url = trimmedUrl,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen
                )
            }

            ScreenStreamKind.RTSP_OR_HLS -> {
                ExoLiveVideoViewer(
                    url = trimmedUrl,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen
                )
            }
        }
    }
}

@Composable
private fun NativeChiakiSurfaceViewer(
    stationId: String,
    sessionState: StationStreamSessionState,
    isFullscreen: Boolean,
    showGamepadOverlay: Boolean,
    onToggleGamepad: (() -> Unit)?,
    onControllerStateChange: (ChiakiControllerState) -> Unit,
    onToggleMute: () -> Unit,
    onReconnect: () -> Unit,
    onToggleFullscreen: () -> Unit
) {
    val isLive = sessionState.state == NativeStreamState.STREAMING
    var activeSurface by remember { mutableStateOf<android.view.Surface?>(null) }

    // Guarantee Surface is bound even when reconnecting to a new native handle
    LaunchedEffect(stationId, sessionState.sessionGeneration, activeSurface) {
        val surface = activeSurface
        if (surface != null && surface.isValid) {
            ChiakiNativeBridge.attachSurface(stationId, surface)
        }
    }

    val badge = buildString {
        append("CHIAKI ")
        append(sessionState.codec.code)
        if (sessionState.framesLost > 0L) {
            append(" · -${sessionState.framesLost}f")
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                android.view.SurfaceView(ctx).apply {
                    holder.addCallback(object : android.view.SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: android.view.SurfaceHolder) {
                            activeSurface = holder.surface
                            ChiakiNativeBridge.attachSurface(stationId, holder.surface)
                        }

                        override fun surfaceChanged(
                            holder: android.view.SurfaceHolder,
                            format: Int,
                            width: Int,
                            height: Int
                        ) {
                            activeSurface = holder.surface
                            ChiakiNativeBridge.attachSurface(stationId, holder.surface)
                        }

                        override fun surfaceDestroyed(holder: android.view.SurfaceHolder) {
                            activeSurface = null
                            ChiakiNativeBridge.attachSurface(stationId, null)
                        }
                    })
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (sessionState.state == NativeStreamState.CONNECTING || sessionState.state == NativeStreamState.RECONNECTING) {
            CircularProgressIndicator(
                color = EmeraldActive,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        if (showGamepadOverlay && isLive) {
            ConsoleGamepadOverlay(
                onStateChanged = onControllerStateChange,
                modifier = Modifier.fillMaxSize()
            )
        }

        StreamOverlayControls(
            isLive = isLive,
            isMuted = sessionState.isMuted,
            isFullscreen = isFullscreen,
            showMuteButton = true,
            showGamepadButton = isLive && onToggleGamepad != null,
            gamepadActive = showGamepadOverlay,
            badgeText = badge,
            onToggleMute = onToggleMute,
            onToggleGamepad = onToggleGamepad ?: {},
            onReconnect = onReconnect,
            onToggleFullscreen = onToggleFullscreen,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
        )
    }
}

/**
 * In-app WebView stream player supporting LAN WebRTC (MediaMTX http://<ip>:8889/stream)
 * or local web streams inside Crown Gaming.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun InAppWebStreamViewer(
    url: String,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit
) {
    var reloadKey by remember { mutableIntStateOf(0) }
    var isLoaded by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setBackgroundColor(android.graphics.Color.BLACK)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                            isLoaded = true
                        }
                    }
                    loadUrl(url)
                }
            },
            update = { webView ->
                if (webView.tag != "$url#$reloadKey") {
                    webView.tag = "$url#$reloadKey"
                    isLoaded = false
                    webView.loadUrl(url)
                }
            },
            onRelease = { webView ->
                webView.stopLoading()
                webView.destroy()
            },
            modifier = Modifier.fillMaxSize()
        )

        if (!isLoaded) {
            CircularProgressIndicator(
                color = EmeraldActive,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        StreamOverlayControls(
            isLive = isLoaded,
            isMuted = false,
            isFullscreen = isFullscreen,
            showMuteButton = false,
            badgeText = "WEB LIVE",
            onToggleMute = {},
            onReconnect = { reloadKey++ },
            onToggleFullscreen = onToggleFullscreen,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
        )
    }
}

@Composable
private fun HttpSnapshotStreamViewer(
    url: String,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    var frameTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(url) {
        while (true) {
            delay(1000L)
            frameTick++
        }
    }

    val separator = if (url.contains("?")) "&" else "?"
    val framedUrl = "$url${separator}_t=$frameTick"

    Box(modifier = Modifier.fillMaxSize()) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(framedUrl)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .diskCachePolicy(CachePolicy.DISABLED)
                .crossfade(false)
                .build(),
            contentDescription = strings.liveScreenTitle,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )
        StreamOverlayControls(
            isLive = true,
            isMuted = true,
            isFullscreen = isFullscreen,
            showMuteButton = false,
            badgeText = "MJPEG",
            onToggleMute = {},
            onReconnect = { frameTick++ },
            onToggleFullscreen = onToggleFullscreen,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ExoLiveVideoViewer(
    url: String,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    var reconnectKey by remember { mutableIntStateOf(0) }
    var isMuted by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val exoPlayer = remember(url, reconnectKey) {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = true
            volume = if (isMuted) 0f else 1f
        }
    }

    DisposableEffect(exoPlayer, url, reconnectKey) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    errorMessage = null
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                errorMessage = error.localizedMessage ?: "Stream connection error"
            }
        }
        exoPlayer.addListener(listener)

        try {
            val mediaItem = MediaItem.fromUri(Uri.parse(url))
            when {
                url.startsWith("rtsp://", ignoreCase = true) -> {
                    val rtspSource = RtspMediaSource.Factory()
                        .setForceUseRtpTcp(true)
                        .setTimeoutMs(6000L)
                        .createMediaSource(mediaItem)
                    exoPlayer.setMediaSource(rtspSource)
                }
                url.contains(".m3u8", ignoreCase = true) -> {
                    val httpFactory = DefaultHttpDataSource.Factory()
                        .setAllowCrossProtocolRedirects(true)
                    val hlsSource = HlsMediaSource.Factory(httpFactory)
                        .createMediaSource(mediaItem)
                    exoPlayer.setMediaSource(hlsSource)
                }
                else -> {
                    exoPlayer.setMediaItem(mediaItem)
                }
            }
            exoPlayer.prepare()
        } catch (e: Exception) {
            isBuffering = false
            errorMessage = e.localizedMessage ?: "Invalid stream URL"
        }

        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(isMuted, exoPlayer) {
        exoPlayer.volume = if (isMuted) 0f else 1f
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                view.player = exoPlayer
            },
            modifier = Modifier.fillMaxSize()
        )

        if (isBuffering && errorMessage == null) {
            CircularProgressIndicator(
                color = EmeraldActive,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        if (errorMessage != null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianBackground.copy(alpha = 0.88f))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.TvOff,
                    contentDescription = strings.offlineLabel,
                    tint = CrimsonStop,
                    modifier = Modifier.size(36.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
            }
        }

        StreamOverlayControls(
            isLive = errorMessage == null && !isBuffering,
            isMuted = isMuted,
            isFullscreen = isFullscreen,
            showMuteButton = true,
            badgeText = "LIVE",
            onToggleMute = { isMuted = !isMuted },
            onReconnect = {
                errorMessage = null
                isBuffering = true
                reconnectKey++
            },
            onToggleFullscreen = onToggleFullscreen,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
        )
    }
}

@Composable
private fun StreamOverlayControls(
    isLive: Boolean,
    isMuted: Boolean,
    isFullscreen: Boolean,
    showMuteButton: Boolean,
    showGamepadButton: Boolean = false,
    gamepadActive: Boolean = false,
    badgeText: String,
    onToggleMute: () -> Unit,
    onToggleGamepad: () -> Unit = {},
    onReconnect: () -> Unit,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color.Black.copy(alpha = 0.65f))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isLive) EmeraldActive else CrimsonStop)
                )
                Text(
                    text = if (isLive) badgeText else "CONNECTING",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White
                )
            }
        }

        if (showGamepadButton) {
            IconButton(
                onClick = onToggleGamepad,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (gamepadActive) EmeraldActive.copy(alpha = 0.78f) else Color.Black.copy(alpha = 0.6f))
                    .testTag("stream_gamepad_toggle_button")
            ) {
                Icon(
                    imageVector = Icons.Default.SportsEsports,
                    contentDescription = strings.toggleGamepadLabel,
                    tint = Color.White
                )
            }
        }

        if (showMuteButton) {
            IconButton(
                onClick = onToggleMute,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .testTag("stream_mute_button")
            ) {
                Icon(
                    imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = "Mute",
                    tint = Color.White
                )
            }
        }

        IconButton(
            onClick = onReconnect,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.6f))
                .testTag("stream_reconnect_button")
        ) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = strings.reconnectStream,
                tint = Color.White
            )
        }

        IconButton(
            onClick = onToggleFullscreen,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.6f))
                .testTag("stream_fullscreen_button")
        ) {
            Icon(
                imageVector = if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                contentDescription = if (isFullscreen) strings.exitFullscreen else strings.fullscreen,
                tint = Color.White
            )
        }
    }
}
