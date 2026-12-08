package com.example.hardware

import android.media.MediaCodecList
import android.util.Log
import android.view.Surface
import androidx.annotation.Keep
import com.example.core.model.ConsolePlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * PlayStation DualSense / DualShock button bitmask matching libchiaki's ChiakiControllerButton.
 */
object ChiakiButtons {
    const val CROSS = 1 shl 0
    const val MOON = 1 shl 1      // Circle
    const val BOX = 1 shl 2       // Square
    const val PYRAMID = 1 shl 3   // Triangle
    const val DPAD_LEFT = 1 shl 4
    const val DPAD_RIGHT = 1 shl 5
    const val DPAD_UP = 1 shl 6
    const val DPAD_DOWN = 1 shl 7
    const val L1 = 1 shl 8
    const val R1 = 1 shl 9
    const val L3 = 1 shl 10
    const val R3 = 1 shl 11
    const val OPTIONS = 1 shl 12
    const val SHARE = 1 shl 13
    const val TOUCHPAD = 1 shl 14
    const val PS = 1 shl 15
}

/**
 * PlayStation touchpad dimensions used by DualShock 4 / DualSense protocol.
 */
object ChiakiTouchpadSpec {
    const val MAX_X = 1919
    const val MAX_Y = 941
}

enum class ChiakiVideoCodec(val code: String, val mimeType: String) {
    H264("H264", "video/avc"),
    HEVC("HEVC", "video/hevc");
}

data class ChiakiTouchPoint(
    val active: Boolean = false,
    val id: Int = 0,
    val x: Int = 0, // 0..1919
    val y: Int = 0  // 0..941
) {
    fun clamped(): ChiakiTouchPoint = copy(
        x = x.coerceIn(0, ChiakiTouchpadSpec.MAX_X),
        y = y.coerceIn(0, ChiakiTouchpadSpec.MAX_Y)
    )
}

data class ChiakiControllerState(
    val buttons: Int = 0,
    val l2State: Int = 0, // 0..255
    val r2State: Int = 0, // 0..255
    val leftX: Short = 0,  // -32767..32767
    val leftY: Short = 0,  // -32767..32767
    val rightX: Short = 0, // -32767..32767
    val rightY: Short = 0, // -32767..32767
    val touch1: ChiakiTouchPoint = ChiakiTouchPoint(),
    val touch2: ChiakiTouchPoint = ChiakiTouchPoint()
) {
    fun normalized(): ChiakiControllerState = copy(
        l2State = l2State.coerceIn(0, 255),
        r2State = r2State.coerceIn(0, 255),
        touch1 = touch1.clamped(),
        touch2 = touch2.clamped()
    )
}

data class ChiakiRegistResult(
    val ok: Boolean,
    val registKeyHex: String = "",
    val rpKeyHex: String = "",
    val consoleMac: String = "",
    val hostName: String = "",
    val errorMessage: String = ""
)

enum class NativeStreamState {
    UNAVAILABLE_NO_NDK_SO,
    IDLE,
    CONNECTING,
    STREAMING,
    RECONNECTING,
    DISCONNECTED,
    ERROR
}

data class StationStreamSessionState(
    val stationId: String,
    val state: NativeStreamState = NativeStreamState.IDLE,
    val codec: ChiakiVideoCodec = ChiakiVideoCodec.H264,
    val isMuted: Boolean = false,
    val framesLost: Long = 0L,
    val framesRecovered: Long = 0L,
    val audioActive: Boolean = false,
    val sessionGeneration: Long = 0L,
    val lastError: String? = null
)

private data class ActiveNativeSessionRecord(
    val stationId: String,
    val handle: Long,
    val audioOutput: ChiakiAudioOutput,
    val codec: ChiakiVideoCodec
)

/**
 * Per-station callback target held as a JNI GlobalRef inside `chiaki_jni.cpp` so native threads
 * report real session disconnects, codec errors, and packet-loss counters back to Kotlin.
 */
@Keep
interface ChiakiNativeEventListener {
    @Keep
    fun onSessionConnected(stationId: String)

    @Keep
    fun onSessionQuit(stationId: String, reason: String)

    @Keep
    fun onVideoStats(stationId: String, framesLost: Int, frameRecovered: Boolean)
}

/**
 * Multi-session JNI bridge for libchiaki (chiaki-ng, AGPL-3.0).
 *
 * Key engineering guarantees:
 * - Isolated per-station handles (`ConcurrentHashMap<stationId, ActiveNativeSessionRecord>`) so
 *   controlling POST 1 can never leak commands or surfaces to POST 2.
 * - Strict 8-byte binary PSN Account ID decoding via `PsnAccountIdCodec` prior to JNI registration.
 * - Full video (H.264 / HEVC via AMediaCodec) + audio (`ChiakiAudioSink` -> `ChiakiAudioOutput` AudioTrack)
 *   + controller (buttons, triggers, dual analog sticks, multi-touch touchpad) + Rest Mode standby.
 * - Zero fake streams or simulated success when `libchiaki_jni.so` is not bundled in the APK.
 */
object ChiakiNativeBridge {
    private const val TAG = "ChiakiNativeBridge"
    private const val LIB_NAME = "chiaki_jni"
    const val MAX_CONCURRENT_SESSIONS = 2

    val isNativeLibraryLoaded: Boolean

    private val sessions = ConcurrentHashMap<String, ActiveNativeSessionRecord>()
    private val generationCounter = java.util.concurrent.atomic.AtomicLong(0L)

    private val _stationStates = MutableStateFlow<Map<String, StationStreamSessionState>>(emptyMap())
    val stationStates: StateFlow<Map<String, StationStreamSessionState>> = _stationStates.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val nativeEventListener = object : ChiakiNativeEventListener {
        override fun onSessionConnected(stationId: String) {
            updateStationState(stationId) { current ->
                current.copy(
                    state = NativeStreamState.STREAMING,
                    audioActive = sessions[stationId]?.audioOutput?.isConfigured == true,
                    lastError = null
                )
            }
        }

        override fun onSessionQuit(stationId: String, reason: String) {
            safeLog(true, "Native Chiaki session quit for $stationId: $reason")
            val isError = reason.isNotBlank() && !reason.equals("stopped", ignoreCase = true)
            _lastError.value = if (isError) reason else null
            updateStationState(stationId) { current ->
                current.copy(
                    state = if (isError) NativeStreamState.DISCONNECTED else NativeStreamState.IDLE,
                    audioActive = false,
                    lastError = reason.ifBlank { null }
                )
            }
            // Release AudioTrack cleanly on unexpected remote disconnect
            sessions[stationId]?.audioOutput?.release()
        }

        override fun onVideoStats(stationId: String, framesLost: Int, frameRecovered: Boolean) {
            if (framesLost <= 0 && !frameRecovered) return
            updateStationState(stationId) { current ->
                current.copy(
                    framesLost = current.framesLost + framesLost.coerceAtLeast(0),
                    framesRecovered = current.framesRecovered + if (frameRecovered) 1L else 0L,
                    audioActive = sessions[stationId]?.audioOutput?.isConfigured == true
                )
            }
        }
    }

    private fun safeLog(isWarn: Boolean, msg: String) {
        try {
            if (isWarn) Log.w(TAG, msg) else Log.i(TAG, msg)
        } catch (_: RuntimeException) {
            // Pure JVM unit test without Android Log shim
        }
    }

    init {
        isNativeLibraryLoaded = try {
            System.loadLibrary(LIB_NAME)
            safeLog(false, "Loaded native $LIB_NAME (libchiaki) successfully")
            true
        } catch (e: UnsatisfiedLinkError) {
            safeLog(false, "Native $LIB_NAME not bundled in this APK: ${e.message}")
            false
        }
    }

    /**
     * Checks device hardware decoder support for HEVC (H.265) safely on Android.
     */
    fun supportsHardwareHevc(): Boolean {
        return try {
            val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            codecList.codecInfos.any { info ->
                !info.isEncoder && info.supportedTypes.any { it.equals("video/hevc", ignoreCase = true) }
            }
        } catch (_: Exception) {
            false
        }
    }

    fun isStationStreaming(stationId: String): Boolean {
        if (!isNativeLibraryLoaded) return false
        val st = _stationStates.value[stationId]?.state
        return sessions.containsKey(stationId) &&
            (st == NativeStreamState.STREAMING || st == NativeStreamState.CONNECTING || st == NativeStreamState.RECONNECTING)
    }

    fun activeSessionCount(): Int = sessions.size

    fun getStationState(stationId: String): StationStreamSessionState {
        return _stationStates.value[stationId] ?: StationStreamSessionState(
            stationId = stationId,
            state = if (isNativeLibraryLoaded) NativeStreamState.IDLE else NativeStreamState.UNAVAILABLE_NO_NDK_SO
        )
    }

    suspend fun registerConsole(
        hostIp: String,
        platform: ConsolePlatform,
        psnAccountIdBase64: String,
        pin8Digits: String
    ): ChiakiRegistResult = withContext(Dispatchers.IO) {
        if (!isNativeLibraryLoaded) {
            return@withContext ChiakiRegistResult(
                ok = false,
                errorMessage = "libchiaki_jni.so is not compiled in this APK. Build via Android NDK / GitHub Actions."
            )
        }
        val cleanIp = hostIp.trim()
        if (cleanIp.isBlank()) {
            return@withContext ChiakiRegistResult(ok = false, errorMessage = "Console IP address is required")
        }
        val accountIdBytes = PsnAccountIdCodec.decodeBase64To8Bytes(psnAccountIdBase64)
            ?: return@withContext ChiakiRegistResult(
                ok = false,
                errorMessage = "Invalid PSN Account ID: must be Base64 decoding to exactly 8 bytes"
            )
        val cleanPin = pin8Digits.filter(Char::isDigit)
        if (cleanPin.length != 8) {
            return@withContext ChiakiRegistResult(ok = false, errorMessage = "PIN must be exactly 8 digits")
        }
        val isPs5 = platform == ConsolePlatform.PS5
        try {
            val raw = nativeRegisterConsole(
                hostIp = cleanIp,
                isPs5 = isPs5,
                psnAccountIdBytes = accountIdBytes,
                pin = cleanPin.toInt()
            )
            // Expected native output: "OK|<registKeyHex>|<rpKeyHex>|<mac>|<hostName>" or "ERR|<reason>"
            val parts = raw.split("|")
            if (parts.firstOrNull() == "OK" && parts.size >= 4) {
                ChiakiRegistResult(
                    ok = true,
                    registKeyHex = parts.getOrElse(1) { "" },
                    rpKeyHex = parts.getOrElse(2) { "" },
                    consoleMac = parts.getOrElse(3) { "" },
                    hostName = parts.getOrElse(4) { "" }
                )
            } else {
                ChiakiRegistResult(
                    ok = false,
                    errorMessage = parts.getOrElse(1) { raw.ifBlank { "Registration failed" } }
                )
            }
        } catch (e: Exception) {
            ChiakiRegistResult(ok = false, errorMessage = e.localizedMessage ?: "JNI registration error")
        }
    }

    suspend fun startNativeSession(
        stationId: String,
        hostIp: String,
        platform: ConsolePlatform,
        registKeyHex: String,
        rpKeyHex: String,
        codec: ChiakiVideoCodec = ChiakiVideoCodec.H264,
        width: Int = 1280,
        height: Int = 720,
        fps: Int = 60,
        bitrateKbps: Int = 10000
    ): Boolean = withContext(Dispatchers.IO) {
        if (!isNativeLibraryLoaded) {
            updateStationState(stationId) {
                it.copy(
                    state = NativeStreamState.UNAVAILABLE_NO_NDK_SO,
                    lastError = "libchiaki_jni.so not loaded"
                )
            }
            return@withContext false
        }

        // Prevent duplicate session for the exact same station
        if (sessions.containsKey(stationId)) {
            stopNativeSession(stationId)
        }

        // Respect device hardware MediaCodec concurrency budget
        if (sessions.size >= MAX_CONCURRENT_SESSIONS) {
            val oldestId = sessions.keys.firstOrNull { it != stationId }
            if (oldestId != null) {
                safeLog(false, "Releasing oldest native session $oldestId to respect concurrent decoder limit")
                stopNativeSession(oldestId)
            }
        }

        val effectiveCodec = if (codec == ChiakiVideoCodec.HEVC && platform == ConsolePlatform.PS5 && supportsHardwareHevc()) {
            ChiakiVideoCodec.HEVC
        } else {
            ChiakiVideoCodec.H264
        }

        val audioOutput = ChiakiAudioOutput()
        _lastError.value = null
        updateStationState(stationId) {
            StationStreamSessionState(
                stationId = stationId,
                state = NativeStreamState.CONNECTING,
                codec = effectiveCodec,
                isMuted = false,
                framesLost = 0L,
                framesRecovered = 0L,
                audioActive = false,
                lastError = null
            )
        }

        val handle = nativeStartSession(
            stationId = stationId,
            hostIp = hostIp.trim(),
            isPs5 = platform == ConsolePlatform.PS5,
            registKeyHex = registKeyHex.trim(),
            rpKeyHex = rpKeyHex.trim(),
            useHevc = effectiveCodec == ChiakiVideoCodec.HEVC,
            width = width,
            height = height,
            fps = fps,
            bitrateKbps = bitrateKbps,
            audioOutput = audioOutput,
            eventListener = nativeEventListener
        )

        if (handle != 0L) {
            val gen = generationCounter.incrementAndGet()
            sessions[stationId] = ActiveNativeSessionRecord(
                stationId = stationId,
                handle = handle,
                audioOutput = audioOutput,
                codec = effectiveCodec
            )
            // Stay in CONNECTING until native CHIAKI_EVENT_CONNECTED fires onSessionConnected()
            updateStationState(stationId) {
                it.copy(
                    state = NativeStreamState.CONNECTING,
                    codec = effectiveCodec,
                    sessionGeneration = gen,
                    lastError = null
                )
            }
            true
        } else {
            audioOutput.release()
            val reason = "Failed to initialize libchiaki session for $hostIp"
            _lastError.value = reason
            updateStationState(stationId) {
                it.copy(
                    state = NativeStreamState.ERROR,
                    audioActive = false,
                    lastError = reason
                )
            }
            false
        }
    }

    fun attachSurface(stationId: String, surface: Surface?) {
        if (!isNativeLibraryLoaded) return
        val record = sessions[stationId] ?: return
        nativeSetSurface(record.handle, surface)
    }

    fun sendControllerState(stationId: String, state: ChiakiControllerState) {
        if (!isNativeLibraryLoaded) return
        val record = sessions[stationId] ?: return
        val normalized = state.normalized()
        nativeSetControllerState(
            sessionHandle = record.handle,
            buttons = normalized.buttons,
            l2 = normalized.l2State,
            r2 = normalized.r2State,
            leftX = normalized.leftX,
            leftY = normalized.leftY,
            rightX = normalized.rightX,
            rightY = normalized.rightY,
            touch1Active = normalized.touch1.active,
            touch1Id = normalized.touch1.id,
            touch1X = normalized.touch1.x,
            touch1Y = normalized.touch1.y,
            touch2Active = normalized.touch2.active,
            touch2Id = normalized.touch2.id,
            touch2X = normalized.touch2.x,
            touch2Y = normalized.touch2.y
        )
    }

    fun setAudioMuted(stationId: String, muted: Boolean) {
        val record = sessions[stationId]
        record?.audioOutput?.setMuted(muted)
        updateStationState(stationId) { it.copy(isMuted = muted) }
    }

    suspend fun sendConsoleStandby(stationId: String): Boolean = withContext(Dispatchers.IO) {
        if (!isNativeLibraryLoaded) return@withContext false
        val record = sessions[stationId] ?: return@withContext false
        nativeSendStandby(record.handle)
    }

    fun stopNativeSession(stationId: String) {
        val record = sessions.remove(stationId)
        if (record != null) {
            record.audioOutput.release()
            if (isNativeLibraryLoaded) {
                nativeStopSession(record.handle)
            }
        }
        updateStationState(stationId) {
            it.copy(
                state = if (isNativeLibraryLoaded) NativeStreamState.IDLE else NativeStreamState.UNAVAILABLE_NO_NDK_SO,
                audioActive = false
            )
        }
    }

    fun stopAllSessions() {
        val ids = sessions.keys.toList()
        ids.forEach { stopNativeSession(it) }
    }

    private fun updateStationState(
        stationId: String,
        transform: (StationStreamSessionState) -> StationStreamSessionState
    ) {
        _stationStates.update { map ->
            val current = map[stationId] ?: StationStreamSessionState(
                stationId = stationId,
                state = if (isNativeLibraryLoaded) NativeStreamState.IDLE else NativeStreamState.UNAVAILABLE_NO_NDK_SO
            )
            map + (stationId to transform(current))
        }
    }

    // --- JNI External Symbols (implemented in app/src/main/cpp/chiaki_jni.cpp) ---

    private external fun nativeRegisterConsole(
        hostIp: String,
        isPs5: Boolean,
        psnAccountIdBytes: ByteArray,
        pin: Int
    ): String

    private external fun nativeStartSession(
        stationId: String,
        hostIp: String,
        isPs5: Boolean,
        registKeyHex: String,
        rpKeyHex: String,
        useHevc: Boolean,
        width: Int,
        height: Int,
        fps: Int,
        bitrateKbps: Int,
        audioOutput: ChiakiAudioOutput,
        eventListener: ChiakiNativeEventListener
    ): Long

    private external fun nativeSetSurface(sessionHandle: Long, surface: Surface?)

    private external fun nativeSetControllerState(
        sessionHandle: Long,
        buttons: Int,
        l2: Int,
        r2: Int,
        leftX: Short,
        leftY: Short,
        rightX: Short,
        rightY: Short,
        touch1Active: Boolean,
        touch1Id: Int,
        touch1X: Int,
        touch1Y: Int,
        touch2Active: Boolean,
        touch2Id: Int,
        touch2X: Int,
        touch2Y: Int
    )

    private external fun nativeSendStandby(sessionHandle: Long): Boolean

    private external fun nativeStopSession(sessionHandle: Long)
}
