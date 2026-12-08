package com.example.hardware

import com.example.core.model.ConsolePlatform
import com.example.core.model.GamingStation

/**
 * Pluggable stream & remote-control engine contract.
 * Designed so native NDK engines (such as libchiaki / chiaki-ng for PS4/PS5
 * or OpenXbox WebRTC for Xbox) can be bound directly when exporting to Android Studio
 * without modifying any UI screens or ViewModel state flows.
 */
enum class ScreenStreamKind {
    NONE,
    RTSP_OR_HLS,
    HTTP_SNAPSHOT,
    IN_APP_WEB_STREAM
}

interface ConsoleStreamEngine {
    fun resolveStreamKind(streamUrl: String): ScreenStreamKind
    fun supportedNativeEngines(platform: ConsolePlatform): List<String>
    fun supportsEmbeddedNativeDecoder(): Boolean = false
}

class DefaultConsoleStreamEngine : ConsoleStreamEngine {
    override fun resolveStreamKind(streamUrl: String): ScreenStreamKind {
        val url = streamUrl.trim()
        if (url.isBlank()) return ScreenStreamKind.NONE
        val lower = url.lowercase()
        return when {
            lower.startsWith("rtsp://") ||
                lower.contains(".m3u8") ||
                lower.endsWith(".mp4") ||
                lower.endsWith(".ts") ||
                lower.endsWith(".flv") -> ScreenStreamKind.RTSP_OR_HLS

            (lower.startsWith("http://") || lower.startsWith("https://")) &&
                (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") ||
                    lower.contains("snapshot") || lower.contains("capture") || lower.contains("mjpg")) ->
                ScreenStreamKind.HTTP_SNAPSHOT

            lower.startsWith("http://") || lower.startsWith("https://") ->
                ScreenStreamKind.IN_APP_WEB_STREAM

            else -> ScreenStreamKind.RTSP_OR_HLS
        }
    }

    override fun supportedNativeEngines(platform: ConsolePlatform): List<String> = when (platform) {
        ConsolePlatform.PS5, ConsolePlatform.PS4 -> listOf("libchiaki (NDK/JNI)", "Chiaki-ng", "PSPlay", "PS Remote Play")
        ConsolePlatform.XBOX -> listOf("Xbox xHome (WebRTC)", "Xbox App")
    }

    override fun supportsEmbeddedNativeDecoder(): Boolean = ChiakiNativeBridge.isNativeLibraryLoaded
}

fun GamingStation.hasAnyPowerOrWakeTarget(): Boolean =
    powerOnUrl.isNotBlank() || powerOffUrl.isNotBlank() || ipAddress.isNotBlank() || macAddress.isNotBlank()
