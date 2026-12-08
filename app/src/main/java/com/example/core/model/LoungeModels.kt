package com.example.core.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ConsolePlatform(val code: String, val displayName: String) {
    PS5("PS5", "PlayStation 5"),
    PS4("PS4", "PlayStation 4"),
    XBOX("XBOX", "Xbox Series / One");

    companion object {
        fun fromCode(raw: String?): ConsolePlatform =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: PS5
    }
}

enum class StationStatus(val code: String) {
    AVAILABLE("AVAILABLE"),
    ACTIVE("ACTIVE"),
    PAUSED("PAUSED");

    companion object {
        fun fromCode(raw: String?): StationStatus =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: AVAILABLE
    }
}

enum class BarCategory(val code: String) {
    DRINK("DRINK"),
    SNACK("SNACK"),
    COFFEE("COFFEE");

    companion object {
        fun fromCode(raw: String?): BarCategory =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: DRINK
    }
}

@Keep
@IgnoreExtraProperties
data class SessionBarOrder(
    val itemId: String = "",
    val nameAr: String = "",
    val nameFr: String = "",
    val unitPriceDa: Long = 0L,
    val quantity: Long = 1L
) {
    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "itemId" to itemId,
        "nameAr" to nameAr,
        "nameFr" to nameFr,
        "unitPriceDa" to unitPriceDa,
        "quantity" to quantity
    )
}

@Keep
@IgnoreExtraProperties
data class VenueProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val venueName: String = "Crown Gaming Lounge",
    val language: String = "ar",
    val ps5HourlyRateDa: Long = 300L,
    val ps4HourlyRateDa: Long = 200L,
    val xboxHourlyRateDa: Long = 250L,
    val roundingStepDa: Long = 5L,
    val autoPowerPlug: Boolean = true,
    val desktopBridgeUrl: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun defaultRateFor(platform: ConsolePlatform): Long = when (platform) {
        ConsolePlatform.PS5 -> ps5HourlyRateDa
        ConsolePlatform.PS4 -> ps4HourlyRateDa
        ConsolePlatform.XBOX -> xboxHourlyRateDa
    }
}

@Keep
@IgnoreExtraProperties
data class GamingStation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "POST 1",
    val label: String = "Poste 1",
    val platform: String = ConsolePlatform.PS5.code,
    val hourlyRateDa: Long = 300L,
    val status: String = StationStatus.AVAILABLE.code,
    val currentGame: String = "",
    val customerName: String = "",
    val sessionStartEpochMs: Long = 0L,
    val pauseStartEpochMs: Long = 0L,
    val accumulatedPausedMs: Long = 0L,
    val barTotalDa: Long = 0L,
    val barOrders: List<SessionBarOrder> = emptyList(),
    val ipAddress: String = "",
    val macAddress: String = "",
    val xboxLiveId: String = "",
    val psnCredential: String = "",
    val psnAccountId: String = "",
    val rpKey: String = "",
    val powerOnUrl: String = "",
    val powerOffUrl: String = "",
    val streamUrl: String = "",
    val sortOrder: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val platformEnum: ConsolePlatform
        get() = ConsolePlatform.fromCode(platform)

    val statusEnum: StationStatus
        get() = StationStatus.fromCode(status)

    fun hasPlayStationPairingKeys(): Boolean =
        psnCredential.isNotBlank() && rpKey.isNotBlank()

    fun effectiveElapsedMs(nowEpochMs: Long): Long {
        if (statusEnum == StationStatus.AVAILABLE || sessionStartEpochMs <= 0L) return 0L
        val referenceNow = if (statusEnum == StationStatus.PAUSED && pauseStartEpochMs > 0L) {
            pauseStartEpochMs
        } else {
            nowEpochMs
        }
        return (referenceNow - sessionStartEpochMs - accumulatedPausedMs).coerceAtLeast(0L)
    }

    fun calculatePlayCostDa(nowEpochMs: Long, roundingStepDa: Long): Long {
        val elapsedMs = effectiveElapsedMs(nowEpochMs)
        if (elapsedMs <= 0L) return 0L
        val exactMinutes = (elapsedMs / 60_000.0).coerceAtLeast(1.0)
        val rawCost = (exactMinutes / 60.0) * hourlyRateDa.toDouble()
        val step = roundingStepDa.coerceAtLeast(1L).toDouble()
        return (kotlin.math.ceil(rawCost / step) * step).toLong()
    }

    fun calculateDurationMinutes(nowEpochMs: Long): Long {
        val elapsedMs = effectiveElapsedMs(nowEpochMs)
        if (elapsedMs <= 0L) return 0L
        return ((elapsedMs + 59_999L) / 60_000L).coerceAtLeast(1L)
    }
}

@Keep
@IgnoreExtraProperties
data class BarItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val nameAr: String = "",
    val nameFr: String = "",
    val category: String = BarCategory.DRINK.code,
    val priceDa: Long = 0L,
    val stockQuantity: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val categoryEnum: BarCategory
        get() = BarCategory.fromCode(category)

    fun localizedName(isArabic: Boolean): String =
        if (isArabic) nameAr.ifBlank { nameFr } else nameFr.ifBlank { nameAr }
}

@Keep
@IgnoreExtraProperties
data class SessionRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val stationId: String = "",
    val stationName: String = "",
    val platform: String = ConsolePlatform.PS5.code,
    val gameName: String = "",
    val customerName: String = "",
    val durationMinutes: Long = 0L,
    val playCostDa: Long = 0L,
    val barCostDa: Long = 0L,
    val totalCostDa: Long = 0L,
    @ServerTimestamp val completedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val platformEnum: ConsolePlatform
        get() = ConsolePlatform.fromCode(platform)
}

fun formatElapsedHms(elapsedMs: Long): String {
    val totalSeconds = (elapsedMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return String.format("%02d:%02d:%02d", hours, minutes, seconds)
}
