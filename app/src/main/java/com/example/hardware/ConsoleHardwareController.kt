package com.example.hardware

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiManager
import android.util.Log
import com.example.core.model.ConsolePlatform
import com.example.core.model.GamingStation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class ConsolePowerState {
    AWAKE,
    STANDBY,
    OFFLINE,
    UNKNOWN
}

data class DiscoveredConsole(
    val ipAddress: String,
    val name: String,
    val platform: ConsolePlatform,
    val hostId: String = "",
    val systemVersion: String = "",
    val powerState: ConsolePowerState = ConsolePowerState.UNKNOWN,
    val runningAppName: String = "",
    val runningAppTitleId: String = "",
    val rawPacket: String = ""
)

data class ConsoleLiveTelemetry(
    val ipAddress: String,
    val platform: ConsolePlatform,
    val powerState: ConsolePowerState = ConsolePowerState.UNKNOWN,
    val runningAppName: String = "",
    val runningAppTitleId: String = "",
    val hostName: String = "",
    val hostId: String = "",
    val systemVersion: String = "",
    val checkedAtEpochMs: Long = System.currentTimeMillis()
)

data class HardwareCommandResult(
    val ok: Boolean,
    val detail: String,
    val latencyMs: Long? = null,
    val verifiedPowerState: ConsolePowerState = ConsolePowerState.UNKNOWN,
    val diagnosticLog: String = ""
)

data class PingStatus(
    val reachable: Boolean,
    val latencyMs: Long = -1L,
    val checkedAtEpochMs: Long = System.currentTimeMillis()
)

data class LanDiagnosticEntry(
    val timestamp: String,
    val protocol: String,
    val ok: Boolean,
    val detail: String
)

/**
 * Pure parser for Sony PlayStation DDP (`SRCH * HTTP/1.1` reply on UDP 987 / 9302).
 * Extracts status line (`200 Ok` -> AWAKE, `620 Server Standby` -> STANDBY),
 * `host-type`, `host-name`, `host-id`, `system-version`, `running-app-name`, and `running-app-titleid`.
 */
object PlayStationDdpParser {
    fun parseHeaders(raw: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        raw.lineSequence().forEach { line ->
            val sep = line.indexOf(':')
            if (sep > 0) {
                val key = line.substring(0, sep).trim().lowercase(Locale.US)
                val value = line.substring(sep + 1).trim()
                result[key] = value
            }
        }
        return result
    }

    fun parseStatusCode(raw: String): Int {
        val firstLine = raw.lineSequence().firstOrNull()?.trim().orEmpty()
        // Example: "HTTP/1.1 200 Ok" or "HTTP/1.1 620 Server Standby"
        val parts = firstLine.split(Regex("\\s+"))
        return parts.getOrNull(1)?.toIntOrNull() ?: -1
    }

    fun parseTelemetry(
        ipAddress: String,
        rawPacket: String,
        fallbackPlatform: ConsolePlatform
    ): ConsoleLiveTelemetry {
        val headers = parseHeaders(rawPacket)
        val statusCode = parseStatusCode(rawPacket)
        val rawType = headers["host-type"].orEmpty()
        val platform = when {
            rawType.contains("PS5", ignoreCase = true) -> ConsolePlatform.PS5
            rawType.contains("PS4", ignoreCase = true) -> ConsolePlatform.PS4
            else -> fallbackPlatform
        }
        val powerState = when (statusCode) {
            200 -> ConsolePowerState.AWAKE
            620 -> ConsolePowerState.STANDBY
            else -> ConsolePowerState.UNKNOWN
        }
        return ConsoleLiveTelemetry(
            ipAddress = ipAddress,
            platform = platform,
            powerState = powerState,
            runningAppName = headers["running-app-name"].orEmpty(),
            runningAppTitleId = headers["running-app-titleid"].orEmpty(),
            hostName = headers["host-name"]?.ifBlank { null } ?: "${platform.code} ($ipAddress)",
            hostId = headers["host-id"].orEmpty(),
            systemVersion = headers["system-version"].orEmpty()
        )
    }

    /**
     * Sony DDP `WAKEUP * HTTP/1.1` expects `user-credential` as an unsigned 64-bit decimal integer
     * parsed from the hex `rp_regist_key` returned during Chiaki registration (`strtoull(key, NULL, 16)`).
     * Accepts either hex `rp_regist_key` (e.g. `1a2b3c4d`) or an already-converted decimal credential.
     */
    fun formatWakeupUserCredential(rawCredential: String): String {
        val cleaned = rawCredential.trim().removePrefix("0x").removePrefix("0X")
        if (cleaned.isEmpty()) return ""
        val isHexWithLetters = cleaned.matches(Regex("[0-9a-fA-F]{1,16}")) &&
            cleaned.any { it in 'a'..'f' || it in 'A'..'F' }
        val isStandard8CharHex = cleaned.length == 8 && cleaned.matches(Regex("[0-9a-fA-F]{8}"))
        if (isHexWithLetters || isStandard8CharHex) {
            return cleaned.toULongOrNull(16)?.toString() ?: cleaned
        }
        return cleaned
    }
}

class ConsoleHardwareController(
    private val appContext: Context,
    val streamEngine: ConsoleStreamEngine = DefaultConsoleStreamEngine()
) {
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .writeTimeout(4, TimeUnit.SECONDS)
        .build()

    private fun nowTime(): String =
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

    /**
     * Real LAN Auto-Discovery Scanner for PS5 (UDP 9302), PS4 (UDP 987), and Xbox (UDP 5050).
     */
    suspend fun scanLanConsoles(): Pair<List<DiscoveredConsole>, List<LanDiagnosticEntry>> =
        withContext(Dispatchers.IO) {
            val found = LinkedHashMap<String, DiscoveredConsole>()
            val logs = mutableListOf<LanDiagnosticEntry>()
            val wifiManager = appContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val multicastLock = try {
                wifiManager?.createMulticastLock("CrownGamingLanDiscovery")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            } catch (e: Exception) {
                Log.w(TAG, "MulticastLock unavailable: ${e.message}")
                null
            }

            try {
                queryPlayStationDdp(9302, "00030010", ConsolePlatform.PS5, found, logs)
                queryPlayStationDdp(987, "00020020", ConsolePlatform.PS4, found, logs)
                queryXboxDiscovery(found, logs)
            } finally {
                try {
                    if (multicastLock?.isHeld == true) multicastLock.release()
                } catch (_: Exception) {
                }
            }
            found.values.toList() to logs
        }

    /**
     * Queries a single station's real power state and active game telemetry via unicast LAN protocol:
     * - PS5: DDP SRCH on UDP 9302 (`status-code`, `running-app-name`, `running-app-titleid`)
     * - PS4: DDP SRCH on UDP 987 (`status-code`, `running-app-name`, `running-app-titleid`)
     * - Xbox: UDP 5050 probe + ping reachability (running game is not exposed over local UDP)
     */
    suspend fun queryConsoleTelemetry(station: GamingStation): ConsoleLiveTelemetry =
        withContext(Dispatchers.IO) {
            val ip = station.ipAddress.trim()
            if (ip.isBlank()) {
                return@withContext ConsoleLiveTelemetry(
                    ipAddress = "",
                    platform = station.platformEnum,
                    powerState = ConsolePowerState.UNKNOWN
                )
            }
            when (station.platformEnum) {
                ConsolePlatform.PS5 -> querySinglePlayStationDdp(ip, 9302, "00030010", ConsolePlatform.PS5)
                ConsolePlatform.PS4 -> querySinglePlayStationDdp(ip, 987, "00020020", ConsolePlatform.PS4)
                ConsolePlatform.XBOX -> {
                    val liveId = probeSingleXbox(ip)
                    if (liveId != null) {
                        ConsoleLiveTelemetry(
                            ipAddress = ip,
                            platform = ConsolePlatform.XBOX,
                            powerState = ConsolePowerState.AWAKE,
                            hostName = "Xbox ($ip)",
                            hostId = liveId
                        )
                    } else {
                        val ping = pingConsole(ip)
                        ConsoleLiveTelemetry(
                            ipAddress = ip,
                            platform = ConsolePlatform.XBOX,
                            powerState = if (ping.reachable) ConsolePowerState.AWAKE else ConsolePowerState.OFFLINE
                        )
                    }
                }
            }
        }

    private fun querySinglePlayStationDdp(
        ipAddress: String,
        port: Int,
        ddpVersion: String,
        platform: ConsolePlatform
    ): ConsoleLiveTelemetry {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket().apply { soTimeout = 1000 }
            val payload = "SRCH * HTTP/1.1\ndevice-discovery-protocol-version:$ddpVersion\n"
                .toByteArray(Charsets.UTF_8)
            val target = InetAddress.getByName(ipAddress)
            socket.send(DatagramPacket(payload, payload.size, target, port))
            val buffer = ByteArray(2048)
            val packet = DatagramPacket(buffer, buffer.size)
            socket.receive(packet)
            val responseText = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
            PlayStationDdpParser.parseTelemetry(ipAddress, responseText, platform)
        } catch (_: Exception) {
            ConsoleLiveTelemetry(
                ipAddress = ipAddress,
                platform = platform,
                powerState = ConsolePowerState.OFFLINE
            )
        } finally {
            socket?.close()
        }
    }

    private fun probeSingleXbox(ipAddress: String): String? {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket().apply { soTimeout = 900 }
            val discoveryPacket = hexToBytes("dd00000a000000000000000400000002")
            val target = InetAddress.getByName(ipAddress)
            socket.send(DatagramPacket(discoveryPacket, discoveryPacket.size, target, 5050))
            val buffer = ByteArray(2048)
            val packet = DatagramPacket(buffer, buffer.size)
            socket.receive(packet)
            if (packet.length >= 4 && packet.data[0] == 0xDD.toByte() && packet.data[1] == 0x01.toByte()) {
                val printable = String(packet.data, 0, packet.length, Charsets.UTF_8)
                Regex("[A-Z0-9]{16}").find(printable)?.value.orEmpty()
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            socket?.close()
        }
    }

    private fun queryPlayStationDdp(
        port: Int,
        ddpVersion: String,
        fallbackPlatform: ConsolePlatform,
        outMap: MutableMap<String, DiscoveredConsole>,
        logs: MutableList<LanDiagnosticEntry>
    ) {
        var socket: DatagramSocket? = null
        var replyCount = 0
        try {
            socket = DatagramSocket().apply {
                broadcast = true
                soTimeout = 1100
            }
            val payload = "SRCH * HTTP/1.1\ndevice-discovery-protocol-version:$ddpVersion\n"
                .toByteArray(Charsets.UTF_8)
            val broadcastAddr = InetAddress.getByName("255.255.255.255")
            socket.send(DatagramPacket(payload, payload.size, broadcastAddr, port))

            val buffer = ByteArray(2048)
            val deadline = System.currentTimeMillis() + 1200L
            while (System.currentTimeMillis() < deadline) {
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                    val ip = packet.address.hostAddress ?: continue
                    val responseText = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
                    val telemetry = PlayStationDdpParser.parseTelemetry(ip, responseText, fallbackPlatform)
                    outMap[ip] = DiscoveredConsole(
                        ipAddress = ip,
                        name = telemetry.hostName,
                        platform = telemetry.platform,
                        hostId = telemetry.hostId,
                        systemVersion = telemetry.systemVersion,
                        powerState = telemetry.powerState,
                        runningAppName = telemetry.runningAppName,
                        runningAppTitleId = telemetry.runningAppTitleId,
                        rawPacket = responseText.take(280)
                    )
                    replyCount++
                    val appSuffix = if (telemetry.runningAppName.isNotBlank()) {
                        " · app=${telemetry.runningAppName}"
                    } else ""
                    logs.add(
                        LanDiagnosticEntry(
                            timestamp = nowTime(),
                            protocol = "${telemetry.platform.code} DDP:$port",
                            ok = true,
                            detail = "${telemetry.hostName} @ $ip [${telemetry.powerState.name}]$appSuffix"
                        )
                    )
                } catch (_: SocketTimeoutException) {
                    break
                }
            }
            if (replyCount == 0) {
                logs.add(
                    LanDiagnosticEntry(
                        timestamp = nowTime(),
                        protocol = "${fallbackPlatform.code} DDP:$port",
                        ok = false,
                        detail = "SRCH broadcast sent → no reply on subnet"
                    )
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "PS DDP scan on port $port failed: ${e.message}")
            logs.add(
                LanDiagnosticEntry(
                    timestamp = nowTime(),
                    protocol = "${fallbackPlatform.code} DDP:$port",
                    ok = false,
                    detail = e.localizedMessage ?: "Socket error"
                )
            )
        } finally {
            socket?.close()
        }
    }

    private fun queryXboxDiscovery(
        outMap: MutableMap<String, DiscoveredConsole>,
        logs: MutableList<LanDiagnosticEntry>
    ) {
        var socket: DatagramSocket? = null
        var replyCount = 0
        try {
            socket = DatagramSocket().apply {
                broadcast = true
                soTimeout = 1000
            }
            val discoveryPacket = hexToBytes("dd00000a000000000000000400000002")
            val broadcastAddr = InetAddress.getByName("255.255.255.255")
            socket.send(DatagramPacket(discoveryPacket, discoveryPacket.size, broadcastAddr, 5050))

            val buffer = ByteArray(2048)
            val deadline = System.currentTimeMillis() + 1100L
            while (System.currentTimeMillis() < deadline) {
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                    val ip = packet.address.hostAddress ?: continue
                    if (packet.length >= 4 && packet.data[0] == 0xDD.toByte() && packet.data[1] == 0x01.toByte()) {
                        val printable = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        val liveIdMatch = Regex("[A-Z0-9]{16}").find(printable)?.value.orEmpty()
                        outMap[ip] = DiscoveredConsole(
                            ipAddress = ip,
                            name = "Xbox ($ip)",
                            platform = ConsolePlatform.XBOX,
                            hostId = liveIdMatch,
                            powerState = ConsolePowerState.AWAKE,
                            rawPacket = "Xbox SmartGlass Reply (${packet.length} bytes, liveId=$liveIdMatch)"
                        )
                        replyCount++
                        logs.add(
                            LanDiagnosticEntry(
                                timestamp = nowTime(),
                                protocol = "XBOX UDP:5050",
                                ok = true,
                                detail = "Xbox @ $ip (LiveID=${liveIdMatch.ifBlank { "N/A" }})"
                            )
                        )
                    }
                } catch (_: SocketTimeoutException) {
                    break
                }
            }
            if (replyCount == 0) {
                logs.add(
                    LanDiagnosticEntry(
                        timestamp = nowTime(),
                        protocol = "XBOX UDP:5050",
                        ok = false,
                        detail = "SmartGlass probe sent → no reply on subnet"
                    )
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Xbox UDP discovery failed: ${e.message}")
            logs.add(
                LanDiagnosticEntry(
                    timestamp = nowTime(),
                    protocol = "XBOX UDP:5050",
                    ok = false,
                    detail = e.localizedMessage ?: "Socket error"
                )
            )
        } finally {
            socket?.close()
        }
    }

    /**
     * Unified Power ON sequence: TV Smart Plug HTTP ON (if configured) + Verified Console Wake.
     */
    suspend fun powerOnStation(station: GamingStation): HardwareCommandResult = withContext(Dispatchers.IO) {
        val actions = mutableListOf<String>()
        var anyVerifiedSuccess = false
        var finalPowerState = ConsolePowerState.UNKNOWN

        if (station.powerOnUrl.isNotBlank()) {
            val plugRes = triggerSmartPlug(station.powerOnUrl)
            if (plugRes.ok) {
                anyVerifiedSuccess = true
                actions.add("TV Plug ON (${plugRes.detail})")
            } else {
                actions.add("TV Plug ERR (${plugRes.detail})")
            }
        }

        if (station.ipAddress.isNotBlank() || station.macAddress.isNotBlank()) {
            val wakeRes = wakeConsole(station)
            finalPowerState = wakeRes.verifiedPowerState
            if (wakeRes.ok) {
                anyVerifiedSuccess = true
            }
            actions.add(wakeRes.detail)
        }

        if (actions.isEmpty()) {
            HardwareCommandResult(
                ok = false,
                detail = "Configure TV Smart Plug URL, IP, MAC, or PSN/Xbox ID first"
            )
        } else {
            HardwareCommandResult(
                ok = anyVerifiedSuccess,
                detail = actions.joinToString(" • "),
                verifiedPowerState = finalPowerState
            )
        }
    }

    /**
     * Safe Power OFF sequence: Controls ONLY the separate TV/Monitor Smart Plug (NEVER cuts
     * PlayStation/Xbox console AC power, protecting SSD/file system) and optionally sends
     * Desktop Bridge standby webhook.
     */
    suspend fun powerOffStation(
        station: GamingStation,
        desktopBridgeUrl: String
    ): HardwareCommandResult = withContext(Dispatchers.IO) {
        val actions = mutableListOf<String>()
        var anySuccess = false

        if (station.powerOffUrl.isNotBlank()) {
            val plugRes = triggerSmartPlug(station.powerOffUrl)
            if (plugRes.ok) {
                anySuccess = true
                actions.add("TV Screen OFF (${plugRes.detail})")
            } else {
                actions.add("TV Plug ERR (${plugRes.detail})")
            }
        }

        if (desktopBridgeUrl.isNotBlank()) {
            notifyDesktopBridge(desktopBridgeUrl, "CONSOLE_STANDBY", station)
            anySuccess = true
            actions.add("Bridge Standby Sent")
        }

        if (actions.isEmpty()) {
            HardwareCommandResult(
                ok = false,
                detail = "Configure separate TV Smart Plug OFF URL (never cut console AC power) or use Rest Mode during Chiaki session"
            )
        } else {
            HardwareCommandResult(
                ok = anySuccess,
                detail = actions.joinToString(" • ")
            )
        }
    }

    /**
     * Real Smart Plug HTTP request (Shelly, Tasmota, Sonoff LAN) strictly for TV/Monitor power.
     */
    suspend fun triggerSmartPlug(url: String): HardwareCommandResult = withContext(Dispatchers.IO) {
        val trimmed = url.trim()
        if (trimmed.isBlank()) {
            return@withContext HardwareCommandResult(false, "TV Smart Plug URL not configured")
        }
        val start = System.currentTimeMillis()
        try {
            val request = Request.Builder().url(trimmed).get().build()
            httpClient.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - start
                if (response.isSuccessful) {
                    HardwareCommandResult(true, "HTTP ${response.code} (${latency}ms)", latency)
                } else {
                    HardwareCommandResult(false, "HTTP ${response.code}", latency)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Smart plug request failed for $trimmed: ${e.message}")
            HardwareCommandResult(false, e.localizedMessage ?: "LAN unreachable")
        }
    }

    /**
     * Sends real Wake-on-LAN (UDP 9) + platform-specific wake packets AND verifies whether the
     * console actually wakes up (never treating UDP transmission alone as verified wake success).
     */
    suspend fun wakeConsole(station: GamingStation): HardwareCommandResult = withContext(Dispatchers.IO) {
        val sentNotes = mutableListOf<String>()

        if (station.macAddress.isNotBlank()) {
            try {
                sendWakeOnLan(station.macAddress)
                sentNotes.add("WoL UDP:9")
            } catch (e: Exception) {
                Log.w(TAG, "WoL failed: ${e.message}")
            }
        }

        if (station.ipAddress.isNotBlank()) {
            try {
                when (station.platformEnum) {
                    ConsolePlatform.PS5 -> {
                        if (station.psnCredential.isBlank()) {
                            return@withContext HardwareCommandResult(
                                ok = false,
                                detail = "PS5 Wake requires PSN RegistKey (pair console first)",
                                verifiedPowerState = ConsolePowerState.UNKNOWN
                            )
                        }
                        sendPlayStationWake(station.ipAddress, 9302, "00030010", station.psnCredential)
                        sentNotes.add("PS5 DDP:9302")
                    }
                    ConsolePlatform.PS4 -> {
                        if (station.psnCredential.isBlank()) {
                            return@withContext HardwareCommandResult(
                                ok = false,
                                detail = "PS4 Wake requires PSN RegistKey (pair console first)",
                                verifiedPowerState = ConsolePowerState.UNKNOWN
                            )
                        }
                        sendPlayStationWake(station.ipAddress, 987, "00020020", station.psnCredential)
                        sentNotes.add("PS4 DDP:987")
                    }
                    ConsolePlatform.XBOX -> {
                        if (station.xboxLiveId.isBlank()) {
                            return@withContext HardwareCommandResult(
                                ok = false,
                                detail = "Xbox Wake requires 16-char Xbox Live Device ID",
                                verifiedPowerState = ConsolePowerState.UNKNOWN
                            )
                        }
                        sendXboxPowerOn(station.ipAddress, station.xboxLiveId)
                        sentNotes.add("Xbox UDP:5050")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Console UDP wake failed: ${e.message}")
                return@withContext HardwareCommandResult(
                    ok = false,
                    detail = "Wake socket error: ${e.localizedMessage ?: "LAN error"}",
                    verifiedPowerState = ConsolePowerState.OFFLINE
                )
            }
        }

        if (sentNotes.isEmpty()) {
            return@withContext HardwareCommandResult(
                ok = false,
                detail = "Configure IP, MAC, PSN RegistKey, or Xbox Live ID first"
            )
        }

        // Actively verify console state after sending wake packet instead of assuming success
        if (station.ipAddress.isBlank()) {
            return@withContext HardwareCommandResult(
                ok = false,
                detail = "Sent ${sentNotes.joinToString("+")} (unverified: set Console IP to confirm wake)",
                verifiedPowerState = ConsolePowerState.UNKNOWN
            )
        }

        var latestState = ConsolePowerState.OFFLINE
        repeat(3) { attempt ->
            delay(if (attempt == 0) 900L else 1300L)
            val telemetry = queryConsoleTelemetry(station)
            latestState = telemetry.powerState
            if (latestState == ConsolePowerState.AWAKE) {
                return@withContext HardwareCommandResult(
                    ok = true,
                    detail = "Verified AWAKE via ${sentNotes.joinToString(" + ")}",
                    verifiedPowerState = ConsolePowerState.AWAKE
                )
            }
        }

        val statusNote = when (latestState) {
            ConsolePowerState.STANDBY -> "Packet sent (${sentNotes.joinToString("+")}), still in STANDBY — check Rest Mode network wake settings & RegistKey"
            else -> "Packet sent (${sentNotes.joinToString("+")}), console did not respond on LAN"
        }
        HardwareCommandResult(
            ok = false,
            detail = statusNote,
            verifiedPowerState = latestState
        )
    }

    /**
     * Real LAN reachability & latency measurement (ICMP + TCP console port fallback).
     */
    suspend fun pingConsole(ipAddress: String): PingStatus = withContext(Dispatchers.IO) {
        val ip = ipAddress.trim()
        if (ip.isBlank()) return@withContext PingStatus(reachable = false)
        val start = System.currentTimeMillis()
        try {
            val addr = InetAddress.getByName(ip)
            if (addr.isReachable(1200)) {
                return@withContext PingStatus(
                    reachable = true,
                    latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                )
            }
            val ports = intArrayOf(9295, 9302, 987, 2869, 80, 554)
            for (port in ports) {
                val t0 = System.currentTimeMillis()
                try {
                    Socket().use { socket ->
                        socket.connect(InetSocketAddress(ip, port), 500)
                        return@withContext PingStatus(
                            reachable = true,
                            latencyMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                        )
                    }
                } catch (_: Exception) {
                }
            }
            PingStatus(reachable = false)
        } catch (_: Exception) {
            PingStatus(reachable = false)
        }
    }

    suspend fun notifyDesktopBridge(
        bridgeUrl: String,
        event: String,
        station: GamingStation
    ) = withContext(Dispatchers.IO) {
        val trimmed = bridgeUrl.trim()
        if (trimmed.isBlank()) return@withContext
        try {
            val bodyJson = JSONObject().apply {
                put("event", event)
                put("stationId", station.id)
                put("stationName", station.name)
                put("platform", station.platform)
                put("status", station.status)
                put("ipAddress", station.ipAddress)
                put("currentGame", station.currentGame)
                put("customerName", station.customerName)
                put("timestampMs", System.currentTimeMillis())
            }.toString()
            val req = Request.Builder()
                .url(trimmed)
                .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().close()
        } catch (e: Exception) {
            Log.d(TAG, "Desktop bridge webhook skipped: ${e.message}")
        }
    }

    /**
     * Launches external Chiaki-ng / PSPlay / PS Remote Play or Xbox App if installed.
     */
    fun launchChiakiOrNativeEngine(context: Context, platform: ConsolePlatform): Boolean {
        val candidatePackages = when (platform) {
            ConsolePlatform.PS5, ConsolePlatform.PS4 -> listOf(
                "io.github.streetpea.chiaki",
                "com.metallic.chiaki",
                "com.grill.psplay",
                "com.playstation.remoteplay"
            )
            ConsolePlatform.XBOX -> listOf(
                "com.microsoft.xboxone.smartglass"
            )
        }
        for (pkg in candidatePackages) {
            try {
                val intent = context.packageManager.getLaunchIntentForPackage(pkg)
                if (intent != null) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    return true
                }
            } catch (_: Exception) {
            }
        }
        return launchOfficialRemoteApp(context, platform)
    }

    fun launchOfficialRemoteApp(context: Context, platform: ConsolePlatform): Boolean {
        val packageName = when (platform) {
            ConsolePlatform.PS5, ConsolePlatform.PS4 -> "com.playstation.remoteplay"
            ConsolePlatform.XBOX -> "com.microsoft.xboxone.smartglass"
        }
        return try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                true
            } else {
                val storeIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=$packageName")
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(storeIntent)
                false
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to launch $packageName: ${e.message}")
            false
        }
    }

    private fun sendWakeOnLan(macStr: String) {
        val cleanMac = macStr.replace("-", ":").split(":")
        require(cleanMac.size == 6) { "Invalid MAC address" }
        val macBytes = ByteArray(6) { idx -> cleanMac[idx].toInt(16).toByte() }
        val magicPacket = ByteArray(6 + 16 * 6)
        for (i in 0 until 6) magicPacket[i] = 0xFF.toByte()
        for (i in 6 until magicPacket.size step 6) {
            System.arraycopy(macBytes, 0, magicPacket, i, 6)
        }
        DatagramSocket().use { socket ->
            socket.broadcast = true
            val packet = DatagramPacket(
                magicPacket,
                magicPacket.size,
                InetAddress.getByName("255.255.255.255"),
                9
            )
            socket.send(packet)
        }
    }

    private fun sendPlayStationWake(
        ipAddress: String,
        port: Int,
        ddpVersion: String,
        psnCredential: String
    ) {
        val wakeupCred = PlayStationDdpParser.formatWakeupUserCredential(psnCredential)
        val sb = StringBuilder().apply {
            append("WAKEUP * HTTP/1.1\n")
            append("client-type:a\n")
            append("auth-type:C\n")
            append("model:m\n")
            append("app-type:r\n")
            if (wakeupCred.isNotBlank()) {
                append("user-credential:").append(wakeupCred).append('\n')
            }
            append("device-discovery-protocol-version:").append(ddpVersion).append('\n')
        }
        val bytes = sb.toString().toByteArray(Charsets.UTF_8)
        DatagramSocket().use { socket ->
            val target = InetAddress.getByName(ipAddress)
            socket.send(DatagramPacket(bytes, bytes.size, target, port))
        }
    }

    private fun sendXboxPowerOn(ipAddress: String, liveId: String) {
        val cleanId = liveId.trim().uppercase(Locale.US)
        val idBytes = cleanId.toByteArray(Charsets.US_ASCII)
        val payloadStream = ByteArrayOutputStream().apply {
            write(0x00)
            write(idBytes.size)
            write(idBytes)
            write(0x00)
        }
        val payload = payloadStream.toByteArray()
        val header = byteArrayOf(
            0xDD.toByte(), 0x02,
            0x00, payload.size.toByte(),
            0x00, 0x00, 0x00, 0x00
        )
        val fullPacket = header + payload
        DatagramSocket().use { socket ->
            val target = InetAddress.getByName(ipAddress)
            repeat(3) {
                socket.send(DatagramPacket(fullPacket, fullPacket.size, target, 5050))
            }
        }
    }

    private fun hexToBytes(hex: String): ByteArray {
        val len = hex.length
        val out = ByteArray(len / 2)
        var i = 0
        while (i < len) {
            out[i / 2] = ((Character.digit(hex[i], 16) shl 4) + Character.digit(hex[i + 1], 16)).toByte()
            i += 2
        }
        return out
    }

    companion object {
        private const val TAG = "ConsoleHardware"
    }
}
