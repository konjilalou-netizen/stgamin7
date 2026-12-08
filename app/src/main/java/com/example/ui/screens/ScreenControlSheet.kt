package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.PowerOff
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.i18n.LocalAppStrings
import com.example.core.model.ConsolePlatform
import com.example.core.model.GamingStation
import com.example.core.model.formatElapsedHms
import com.example.hardware.ChiakiNativeBridge
import com.example.hardware.ChiakiVideoCodec
import com.example.hardware.ConsoleHardwareController
import com.example.hardware.ConsoleLiveTelemetry
import com.example.hardware.ConsolePowerState
import com.example.hardware.LanDiagnosticEntry
import com.example.hardware.LiveScreenMonitorView
import com.example.hardware.NativeStreamState
import com.example.hardware.PingStatus
import com.example.hardware.StationStreamSessionState
import kotlinx.coroutines.delay
import com.example.ui.theme.AmberPause
import com.example.ui.theme.AmberPauseBg
import com.example.ui.theme.CrimsonStop
import com.example.ui.theme.CrimsonStopBg
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.EmeraldActiveBg
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.NeonVioletBright
import com.example.ui.theme.NeonVioletContainer
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ScreenControlModal(
    station: GamingStation,
    nowEpochMs: Long,
    pingStatus: PingStatus?,
    consoleTelemetry: ConsoleLiveTelemetry?,
    hardwareFeedback: String?,
    lanDiagnostics: List<LanDiagnosticEntry>,
    scanningLan: Boolean,
    nativeSessionState: StationStreamSessionState?,
    hardwareController: ConsoleHardwareController,
    onPowerOn: () -> Unit,
    onPowerOff: () -> Unit,
    onWakeConsole: () -> Unit,
    onPing: () -> Unit,
    onRefreshTelemetry: () -> Unit,
    onScanLan: () -> Unit,
    onOpenPairing: () -> Unit,
    onStartNativeStream: (ChiakiVideoCodec) -> Unit,
    onStopNativeStream: () -> Unit,
    onToggleNativeMute: () -> Unit,
    onSendNativeStandby: () -> Unit,
    onEditNetwork: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    var isFullscreen by remember { mutableStateOf(false) }
    var showGamepadOverlay by remember { mutableStateOf(false) }
    var showLanLab by remember { mutableStateOf(true) }
    var selectedCodec by remember(station.id) { mutableStateOf(ChiakiVideoCodec.H264) }

    val isPlayStation = station.platformEnum == ConsolePlatform.PS5 || station.platformEnum == ConsolePlatform.PS4
    val nativeLoaded = ChiakiNativeBridge.isNativeLibraryLoaded
    val hevcSupported = remember { ChiakiNativeBridge.supportsHardwareHevc() }
    val isNativeStreamingThisStation = nativeLoaded && nativeSessionState != null &&
        (nativeSessionState.state == NativeStreamState.STREAMING ||
            nativeSessionState.state == NativeStreamState.CONNECTING ||
            nativeSessionState.state == NativeStreamState.RECONNECTING)

    LaunchedEffect(station.id, station.ipAddress) {
        if (station.ipAddress.isNotBlank()) {
            onPing()
            while (true) {
                delay(5000L)
                onRefreshTelemetry()
            }
        }
    }

    DisposableEffect(station.id) {
        onDispose {
            onStopNativeStream()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        if (isFullscreen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                LiveScreenMonitorView(
                    stationId = station.id,
                    platform = station.platformEnum,
                    streamUrl = station.streamUrl,
                    isFullscreen = true,
                    onToggleFullscreen = { isFullscreen = false },
                    nativeSessionState = nativeSessionState,
                    showGamepadOverlay = showGamepadOverlay && isNativeStreamingThisStation,
                    onToggleGamepad = { showGamepadOverlay = !showGamepadOverlay },
                    onControllerStateChange = { state ->
                        ChiakiNativeBridge.sendControllerState(station.id, state)
                    },
                    onToggleNativeMute = onToggleNativeMute,
                    onReconnectNative = { onStartNativeStream(selectedCodec) },
                    streamEngine = hardwareController.streamEngine,
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else {
            Surface(
                color = ObsidianBackground,
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Top Modal Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${station.name} · ${station.platform}",
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary
                            )
                            Text(
                                text = strings.monitorTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconButton(
                                onClick = onEditNetwork,
                                modifier = Modifier.testTag("monitor_edit_network_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = strings.editStationTitle,
                                    tint = TextSecondary
                                )
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("monitor_close_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = strings.close,
                                    tint = TextPrimary
                                )
                            }
                        }
                    }

                    // Live Screen Surface (Per-station Native libchiaki SurfaceView if compiled + streaming, or RTSP/HLS/MJPEG, or honest status)
                    LiveScreenMonitorView(
                        stationId = station.id,
                        platform = station.platformEnum,
                        streamUrl = station.streamUrl,
                        isFullscreen = false,
                        onToggleFullscreen = { isFullscreen = true },
                        nativeSessionState = nativeSessionState,
                        showGamepadOverlay = showGamepadOverlay && isNativeStreamingThisStation,
                        onToggleGamepad = { showGamepadOverlay = !showGamepadOverlay },
                        onControllerStateChange = { state ->
                            ChiakiNativeBridge.sendControllerState(station.id, state)
                        },
                        onToggleNativeMute = onToggleNativeMute,
                        onReconnectNative = { onStartNativeStream(selectedCodec) },
                        streamEngine = hardwareController.streamEngine,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                    )

                    // Native Chiaki In-App Stream Controls — ONLY displayed when libchiaki_jni.so is genuinely loaded in the APK
                    if (isPlayStation && nativeLoaded) {
                        if (station.platformEnum == ConsolePlatform.PS5 && hevcSupported && !isNativeStreamingThisStation) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ChiakiVideoCodec.entries.forEach { codec ->
                                    val selected = selectedCodec == codec
                                    OutlinedButton(
                                        onClick = { selectedCodec = codec },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) EmeraldActive else SurfaceBorder
                                        ),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = if (selected) EmeraldActiveBg else ObsidianElevated,
                                            contentColor = if (selected) EmeraldActive else TextSecondary
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp)
                                            .testTag("codec_select_${codec.code.lowercase()}")
                                    ) {
                                        Text(codec.code, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (isNativeStreamingThisStation) onStopNativeStream() else onStartNativeStream(selectedCodec)
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isNativeStreamingThisStation) CrimsonStop else EmeraldActive,
                                    contentColor = if (isNativeStreamingThisStation) Color.White else Color(0xFF042219)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("native_chiaki_stream_toggle_button")
                            ) {
                                Icon(
                                    imageVector = if (isNativeStreamingThisStation) Icons.Default.Stop else Icons.Default.PlayArrow,
                                    contentDescription = null
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isNativeStreamingThisStation) strings.stopNativeStream else strings.startNativeStream,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (isNativeStreamingThisStation) {
                                OutlinedButton(
                                    onClick = { showGamepadOverlay = !showGamepadOverlay },
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, NeonVioletBright),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = if (showGamepadOverlay) NeonVioletContainer else ObsidianElevated,
                                        contentColor = TextPrimary
                                    ),
                                    modifier = Modifier
                                        .height(52.dp)
                                        .testTag("toggle_gamepad_overlay_button")
                                ) {
                                    Icon(Icons.Default.SportsEsports, contentDescription = strings.toggleGamepadLabel)
                                }
                            }
                        }

                        if (isNativeStreamingThisStation) {
                            Text(
                                text = strings.changeGameViaGamepadHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                            OutlinedButton(
                                onClick = onSendNativeStandby,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, AmberPause.copy(alpha = 0.7f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = AmberPauseBg,
                                    contentColor = AmberPause
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("native_console_standby_button")
                            ) {
                                Icon(Icons.Default.Bedtime, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(strings.sendConsoleStandby, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // Live Network Telemetry & Pairing Status Strip
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, SurfaceBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    val online = pingStatus?.reachable == true
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(if (online) EmeraldActive else CrimsonStop)
                                    )
                                    Column {
                                        Text(
                                            text = station.ipAddress.ifBlank { "IP --" },
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = TextPrimary
                                        )
                                        val powerLabel = when (consoleTelemetry?.powerState) {
                                            ConsolePowerState.AWAKE -> strings.powerStateAwake
                                            ConsolePowerState.STANDBY -> strings.powerStateStandby
                                            ConsolePowerState.OFFLINE -> strings.offlineLabel
                                            else -> when {
                                                pingStatus == null -> "--"
                                                pingStatus.reachable -> "${strings.onlineLabel} · ${pingStatus.latencyMs}ms"
                                                else -> strings.offlineLabel
                                            }
                                        }
                                        val latencyPart = if (pingStatus?.reachable == true && consoleTelemetry?.powerState != null && consoleTelemetry.powerState != ConsolePowerState.OFFLINE) {
                                            " · ${pingStatus.latencyMs}ms"
                                        } else ""
                                        Text(
                                            text = "$powerLabel$latencyPart",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = when {
                                                consoleTelemetry?.powerState == ConsolePowerState.AWAKE || pingStatus?.reachable == true -> EmeraldActive
                                                consoleTelemetry?.powerState == ConsolePowerState.STANDBY -> AmberPause
                                                else -> TextSecondary
                                            }
                                        )
                                    }
                                }

                                Text(
                                    text = formatElapsedHms(station.effectiveElapsedMs(nowEpochMs)),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldActive
                                )
                            }

                            val detectedGame = consoleTelemetry?.runningAppName.orEmpty()
                            if (detectedGame.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = ObsidianElevated,
                                    border = BorderStroke(1.dp, NeonVioletBright.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.SportsEsports,
                                            contentDescription = strings.liveRunningGameLabel,
                                            tint = NeonVioletBright,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = strings.liveRunningGameLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextSecondary
                                            )
                                            Text(
                                                text = detectedGame,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            if (isPlayStation) {
                                val paired = station.hasPlayStationPairingKeys()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (paired) EmeraldActiveBg else AmberPauseBg,
                                        border = BorderStroke(
                                            1.dp,
                                            if (paired) EmeraldActive.copy(alpha = 0.7f) else AmberPause.copy(alpha = 0.7f)
                                        )
                                    ) {
                                        Text(
                                            text = if (paired) strings.pairedStatusBadge else strings.unpairedStatusBadge,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (paired) EmeraldActive else AmberPause,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = onOpenPairing,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, NeonVioletBright.copy(alpha = 0.7f)),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = NeonVioletContainer,
                                            contentColor = TextPrimary
                                        ),
                                        modifier = Modifier
                                            .height(42.dp)
                                            .testTag("open_ps_pairing_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Key,
                                            contentDescription = null,
                                            tint = NeonVioletBright,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = strings.pairConsoleAction,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Real LAN Hardware Controls Grid (2x2: Network Power ON, Safe Power OFF, Wake DDP/Xbox, Ping)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onPowerOn,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldActiveBg,
                                contentColor = EmeraldActive
                            ),
                            border = BorderStroke(1.dp, EmeraldActive.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .testTag("hardware_power_on_button")
                        ) {
                            Icon(Icons.Default.Power, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.networkPowerOn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        Button(
                            onClick = onPowerOff,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CrimsonStopBg,
                                contentColor = CrimsonStop
                            ),
                            border = BorderStroke(1.dp, CrimsonStop.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .testTag("hardware_power_off_button")
                        ) {
                            Icon(Icons.Default.PowerOff, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.networkPowerOff, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    Text(
                        text = strings.powerOffStandbyHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onWakeConsole,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AmberPauseBg,
                                contentColor = AmberPause
                            ),
                            border = BorderStroke(1.dp, AmberPause.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .testTag("hardware_wake_button")
                        ) {
                            Icon(Icons.Default.PowerSettingsNew, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.wakeConsole, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        OutlinedButton(
                            onClick = onPing,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, SurfaceBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = ObsidianElevated,
                                contentColor = TextPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .testTag("hardware_ping_button")
                        ) {
                            Icon(Icons.Default.NetworkCheck, contentDescription = null, tint = NeonViolet)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.pingDevice, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    // Official External Remote App Launcher (Xbox only; PlayStation uses embedded libchiaki engine)
                    if (!isPlayStation) {
                        Button(
                            onClick = {
                                hardwareController.launchOfficialRemoteApp(context, station.platformEnum)
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NeonViolet,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("launch_official_remote_app_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = strings.openXboxApp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (!hardwareFeedback.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = NeonVioletContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = hardwareFeedback,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    // Live Raw LAN Diagnostics Lab (LAN Test Lab)
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, SurfaceBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Terminal,
                                        contentDescription = null,
                                        tint = EmeraldActive,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = strings.lanDiagnosticsTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { showLanLab = !showLanLab },
                                    modifier = Modifier.testTag("toggle_lan_lab_button")
                                ) {
                                    Icon(
                                        imageVector = if (showLanLab) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = strings.lanDiagnosticsTitle,
                                        tint = TextSecondary
                                    )
                                }
                            }

                            if (showLanLab) {
                                OutlinedButton(
                                    onClick = onScanLan,
                                    enabled = !scanningLan,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, EmeraldActive.copy(alpha = 0.6f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = ObsidianElevated,
                                        contentColor = EmeraldActive
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("lan_lab_scan_button")
                                ) {
                                    if (scanningLan) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = EmeraldActive
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(strings.scanningLan)
                                    } else {
                                        Icon(Icons.Default.Radar, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(strings.scanLanNow, fontWeight = FontWeight.Bold)
                                    }
                                }

                                HorizontalDivider(color = SurfaceBorder.copy(alpha = 0.7f))

                                if (lanDiagnostics.isEmpty()) {
                                    Text(
                                        text = strings.lanDiagnosticsEmpty,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        lanDiagnostics.take(12).forEach { entry ->
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = ObsidianElevated,
                                                border = BorderStroke(
                                                    0.8.dp,
                                                    if (entry.ok) EmeraldActive.copy(alpha = 0.4f)
                                                    else CrimsonStop.copy(alpha = 0.35f)
                                                ),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = entry.protocol,
                                                            fontFamily = JetBrainsMonoFontFamily,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (entry.ok) EmeraldActive else CrimsonStop
                                                        )
                                                        Text(
                                                            text = entry.timestamp,
                                                            fontFamily = JetBrainsMonoFontFamily,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = TextSecondary
                                                        )
                                                    }
                                                    Text(
                                                        text = entry.detail,
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = TextPrimary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
