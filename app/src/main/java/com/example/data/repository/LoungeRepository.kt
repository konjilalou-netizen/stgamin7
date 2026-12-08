package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.core.firebase.OperationType
import com.example.core.firebase.handleFirestoreError
import com.example.core.model.BarItem
import com.example.core.model.ConsolePlatform
import com.example.core.model.GamingStation
import com.example.core.model.SessionBarOrder
import com.example.core.model.SessionRecord
import com.example.core.model.StationStatus
import com.example.core.model.VenueProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class LoungeRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUid: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        if (expectedUid != null) {
            check(uid == expectedUid) { "Signed-in user changed; refusing cross-user write." }
        }
        return uid
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)
    private fun stationsCol(uid: String) = userDoc(uid).collection("stations")
    private fun barItemsCol(uid: String) = userDoc(uid).collection("barItems")
    private fun sessionsCol(uid: String) = userDoc(uid).collection("sessions")

    // --- Real-time Observers ---

    fun observeProfile(userId: String): Flow<VenueProfile?> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid"
        emitAll(
            userDoc(uid).snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            VenueProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeStations(userId: String): Flow<List<GamingStation>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/stations"
        emitAll(
            stationsCol(uid)
                .orderBy("sortOrder", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        GamingStation::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeBarItems(userId: String): Flow<List<BarItem>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/barItems"
        emitAll(
            barItemsCol(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        BarItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.nameFr.lowercase() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeSessions(userId: String): Flow<List<SessionRecord>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/sessions"
        emitAll(
            sessionsCol(uid)
                .orderBy("completedAt", Query.Direction.DESCENDING)
                .limit(100)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SessionRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    // --- Profile Bootstrap & Update ---

    suspend fun ensureVenueProfile(userId: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val docRef = userDoc(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "venueName" to "Crown Gaming Lounge",
                    "language" to "ar",
                    "ps5HourlyRateDa" to 300L,
                    "ps4HourlyRateDa" to 200L,
                    "xboxHourlyRateDa" to 250L,
                    "roundingStepDa" to 5L,
                    "autoPowerPlug" to true,
                    "desktopBridgeUrl" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateVenueProfile(
        userId: String,
        venueName: String,
        language: String,
        ps5Rate: Long,
        ps4Rate: Long,
        xboxRate: Long,
        roundingStepDa: Long,
        autoPowerPlug: Boolean,
        desktopBridgeUrl: String
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val cleanName = venueName.trim().ifBlank { "Crown Gaming Lounge" }.take(80)
            val cleanLang = if (language == "fr") "fr" else "ar"
            val cleanStep = if (roundingStepDa in listOf(1L, 5L, 10L, 50L)) roundingStepDa else 5L
            val payload = mapOf(
                "venueName" to cleanName,
                "language" to cleanLang,
                "ps5HourlyRateDa" to ps5Rate.coerceIn(0L, 100_000L),
                "ps4HourlyRateDa" to ps4Rate.coerceIn(0L, 100_000L),
                "xboxHourlyRateDa" to xboxRate.coerceIn(0L, 100_000L),
                "roundingStepDa" to cleanStep,
                "autoPowerPlug" to autoPowerPlug,
                "desktopBridgeUrl" to desktopBridgeUrl.trim().take(300),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            userDoc(uid).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateLanguage(userId: String, language: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val cleanLang = if (language == "fr") "fr" else "ar"
            userDoc(uid).update(
                mapOf(
                    "language" to cleanLang,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Station CRUD ---

    suspend fun addStation(
        userId: String,
        name: String,
        label: String,
        platform: ConsolePlatform,
        hourlyRateDa: Long,
        ipAddress: String,
        macAddress: String,
        xboxLiveId: String,
        psnCredential: String,
        psnAccountId: String = "",
        rpKey: String = "",
        powerOnUrl: String,
        powerOffUrl: String,
        streamUrl: String,
        sortOrder: Long
    ): Result<String> {
        var docPath = "users/$userId/stations"
        return try {
            val uid = requireUserId(userId)
            val cleanName = name.trim().take(40)
            require(cleanName.isNotBlank()) { "Station name cannot be blank" }
            val docRef = stationsCol(uid).document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "name" to cleanName,
                "label" to label.trim().take(60),
                "platform" to platform.code,
                "hourlyRateDa" to hourlyRateDa.coerceIn(0L, 100_000L),
                "status" to StationStatus.AVAILABLE.code,
                "currentGame" to "",
                "customerName" to "",
                "sessionStartEpochMs" to 0L,
                "pauseStartEpochMs" to 0L,
                "accumulatedPausedMs" to 0L,
                "barTotalDa" to 0L,
                "barOrders" to emptyList<Map<String, Any>>(),
                "ipAddress" to ipAddress.trim().take(64),
                "macAddress" to macAddress.trim().take(32),
                "xboxLiveId" to xboxLiveId.trim().take(64),
                "psnCredential" to psnCredential.trim().take(128),
                "psnAccountId" to psnAccountId.trim().take(64),
                "rpKey" to rpKey.trim().take(64),
                "powerOnUrl" to powerOnUrl.trim().take(300),
                "powerOffUrl" to powerOffUrl.trim().take(300),
                "streamUrl" to streamUrl.trim().take(300),
                "sortOrder" to sortOrder.coerceIn(0L, 10_000L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateStationConfig(
        userId: String,
        stationId: String,
        name: String,
        label: String,
        platform: ConsolePlatform,
        hourlyRateDa: Long,
        ipAddress: String,
        macAddress: String,
        xboxLiveId: String,
        psnCredential: String,
        psnAccountId: String = "",
        rpKey: String = "",
        powerOnUrl: String,
        powerOffUrl: String,
        streamUrl: String
    ): Result<Unit> {
        val docPath = "users/$userId/stations/$stationId"
        return try {
            val uid = requireUserId(userId)
            require(stationId.isNotBlank()) { "Station ID must not be blank" }
            val cleanName = name.trim().take(40)
            require(cleanName.isNotBlank()) { "Station name cannot be blank" }
            val payload = mapOf(
                "name" to cleanName,
                "label" to label.trim().take(60),
                "platform" to platform.code,
                "hourlyRateDa" to hourlyRateDa.coerceIn(0L, 100_000L),
                "ipAddress" to ipAddress.trim().take(64),
                "macAddress" to macAddress.trim().take(32),
                "xboxLiveId" to xboxLiveId.trim().take(64),
                "psnCredential" to psnCredential.trim().take(128),
                "psnAccountId" to psnAccountId.trim().take(64),
                "rpKey" to rpKey.trim().take(64),
                "powerOnUrl" to powerOnUrl.trim().take(300),
                "powerOffUrl" to powerOffUrl.trim().take(300),
                "streamUrl" to streamUrl.trim().take(300),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            stationsCol(uid).document(stationId).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveStationPairingKeys(
        userId: String,
        stationId: String,
        psnAccountId: String,
        psnCredential: String,
        rpKey: String,
        macAddress: String
    ): Result<Unit> {
        val docPath = "users/$userId/stations/$stationId"
        return try {
            val uid = requireUserId(userId)
            require(stationId.isNotBlank()) { "Station ID must not be blank" }
            val payload = buildMap<String, Any> {
                put("psnAccountId", psnAccountId.trim().take(64))
                put("psnCredential", psnCredential.trim().take(128))
                put("rpKey", rpKey.trim().take(64))
                if (macAddress.isNotBlank()) {
                    put("macAddress", macAddress.trim().take(32))
                }
                put("updatedAt", FieldValue.serverTimestamp())
            }
            stationsCol(uid).document(stationId).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteStation(userId: String, stationId: String): Result<Unit> {
        val docPath = "users/$userId/stations/$stationId"
        return try {
            val uid = requireUserId(userId)
            require(stationId.isNotBlank()) { "Station ID must not be blank" }
            stationsCol(uid).document(stationId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- Session Lifecycle ---

    suspend fun startSession(
        userId: String,
        stationId: String,
        gameName: String,
        customerName: String,
        startEpochMs: Long
    ): Result<Unit> {
        val docPath = "users/$userId/stations/$stationId"
        return try {
            val uid = requireUserId(userId)
            require(stationId.isNotBlank()) { "Station ID must not be blank" }
            val payload = mapOf(
                "status" to StationStatus.ACTIVE.code,
                "currentGame" to gameName.trim().take(80),
                "customerName" to customerName.trim().take(80),
                "sessionStartEpochMs" to startEpochMs.coerceAtLeast(1L),
                "pauseStartEpochMs" to 0L,
                "accumulatedPausedMs" to 0L,
                "barTotalDa" to 0L,
                "barOrders" to emptyList<Map<String, Any>>(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            stationsCol(uid).document(stationId).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun pauseSession(
        userId: String,
        stationId: String,
        pauseEpochMs: Long
    ): Result<Unit> {
        val docPath = "users/$userId/stations/$stationId"
        return try {
            val uid = requireUserId(userId)
            val payload = mapOf(
                "status" to StationStatus.PAUSED.code,
                "pauseStartEpochMs" to pauseEpochMs.coerceAtLeast(1L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            stationsCol(uid).document(stationId).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun resumeSession(
        userId: String,
        station: GamingStation,
        nowEpochMs: Long
    ): Result<Unit> {
        val docPath = "users/$userId/stations/${station.id}"
        return try {
            val uid = requireUserId(userId)
            val pausedDelta = if (station.pauseStartEpochMs > 0L) {
                (nowEpochMs - station.pauseStartEpochMs).coerceAtLeast(0L)
            } else 0L
            val newAccumulated = (station.accumulatedPausedMs + pausedDelta).coerceAtLeast(0L)
            val payload = mapOf(
                "status" to StationStatus.ACTIVE.code,
                "pauseStartEpochMs" to 0L,
                "accumulatedPausedMs" to newAccumulated,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            stationsCol(uid).document(station.id).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun transferSession(
        userId: String,
        fromStation: GamingStation,
        toStationId: String
    ): Result<Unit> {
        val docPath = "users/$userId/stations/${fromStation.id}->$toStationId"
        return try {
            val uid = requireUserId(userId)
            val batch = db.batch()
            val targetRef = stationsCol(uid).document(toStationId)
            val sourceRef = stationsCol(uid).document(fromStation.id)

            batch.update(
                targetRef,
                mapOf(
                    "status" to fromStation.status,
                    "currentGame" to fromStation.currentGame.take(80),
                    "customerName" to fromStation.customerName.take(80),
                    "sessionStartEpochMs" to fromStation.sessionStartEpochMs,
                    "pauseStartEpochMs" to fromStation.pauseStartEpochMs,
                    "accumulatedPausedMs" to fromStation.accumulatedPausedMs,
                    "barTotalDa" to fromStation.barTotalDa,
                    "barOrders" to fromStation.barOrders.take(30).map { it.toFirestoreMap() },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                sourceRef,
                mapOf(
                    "status" to StationStatus.AVAILABLE.code,
                    "currentGame" to "",
                    "customerName" to "",
                    "sessionStartEpochMs" to 0L,
                    "pauseStartEpochMs" to 0L,
                    "accumulatedPausedMs" to 0L,
                    "barTotalDa" to 0L,
                    "barOrders" to emptyList<Map<String, Any>>(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addBarOrderToStation(
        userId: String,
        station: GamingStation,
        item: BarItem,
        quantityToAdd: Long
    ): Result<Unit> {
        val docPath = "users/$userId/stations/${station.id}"
        return try {
            val uid = requireUserId(userId)
            require(quantityToAdd > 0L) { "Quantity must be positive" }
            val existingOrders = station.barOrders.toMutableList()
            val idx = existingOrders.indexOfFirst { it.itemId == item.id }
            if (idx >= 0) {
                val cur = existingOrders[idx]
                existingOrders[idx] = cur.copy(quantity = cur.quantity + quantityToAdd)
            } else if (existingOrders.size < 30) {
                existingOrders.add(
                    SessionBarOrder(
                        itemId = item.id,
                        nameAr = item.nameAr,
                        nameFr = item.nameFr,
                        unitPriceDa = item.priceDa,
                        quantity = quantityToAdd
                    )
                )
            }
            val newBarTotal = existingOrders.sumOf { it.unitPriceDa * it.quantity }.coerceAtMost(10_000_000L)
            val newStock = (item.stockQuantity - quantityToAdd).coerceAtLeast(0L)

            val batch = db.batch()
            batch.update(
                stationsCol(uid).document(station.id),
                mapOf(
                    "barTotalDa" to newBarTotal,
                    "barOrders" to existingOrders.map { it.toFirestoreMap() },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (item.id.isNotBlank()) {
                batch.update(
                    barItemsCol(uid).document(item.id),
                    mapOf(
                        "stockQuantity" to newStock,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun finishSessionAndRecord(
        userId: String,
        station: GamingStation,
        durationMinutes: Long,
        playCostDa: Long,
        barCostDa: Long
    ): Result<Unit> {
        val docPath = "users/$userId/sessions"
        return try {
            val uid = requireUserId(userId)
            val safePlay = playCostDa.coerceIn(0L, 10_000_000L)
            val safeBar = barCostDa.coerceIn(0L, 10_000_000L)
            val total = safePlay + safeBar

            val batch = db.batch()
            val sessionRef = sessionsCol(uid).document()
            val sessionPayload = mapOf(
                "userId" to uid,
                "stationId" to station.id.ifBlank { "unknown" }.take(128),
                "stationName" to station.name.ifBlank { "POST" }.take(40),
                "platform" to station.platformEnum.code,
                "gameName" to station.currentGame.take(80),
                "customerName" to station.customerName.take(80),
                "durationMinutes" to durationMinutes.coerceIn(0L, 100_000L),
                "playCostDa" to safePlay,
                "barCostDa" to safeBar,
                "totalCostDa" to total,
                "completedAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp()
            )
            batch.set(sessionRef, sessionPayload)

            batch.update(
                stationsCol(uid).document(station.id),
                mapOf(
                    "status" to StationStatus.AVAILABLE.code,
                    "currentGame" to "",
                    "customerName" to "",
                    "sessionStartEpochMs" to 0L,
                    "pauseStartEpochMs" to 0L,
                    "accumulatedPausedMs" to 0L,
                    "barTotalDa" to 0L,
                    "barOrders" to emptyList<Map<String, Any>>(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    // --- Bar Inventory CRUD ---

    suspend fun addBarItem(
        userId: String,
        nameAr: String,
        nameFr: String,
        category: String,
        priceDa: Long,
        stockQuantity: Long
    ): Result<Unit> {
        var docPath = "users/$userId/barItems"
        return try {
            val uid = requireUserId(userId)
            val cleanAr = nameAr.trim().ifBlank { nameFr.trim() }.take(60)
            val cleanFr = nameFr.trim().ifBlank { nameAr.trim() }.take(60)
            require(cleanAr.isNotBlank() && cleanFr.isNotBlank()) { "Item name cannot be blank" }
            val safeCategory = if (category in listOf("DRINK", "SNACK", "COFFEE")) category else "DRINK"
            val docRef = barItemsCol(uid).document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "nameAr" to cleanAr,
                "nameFr" to cleanFr,
                "category" to safeCategory,
                "priceDa" to priceDa.coerceIn(0L, 100_000L),
                "stockQuantity" to stockQuantity.coerceIn(0L, 100_000L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateBarStock(userId: String, itemId: String, newQuantity: Long): Result<Unit> {
        val docPath = "users/$userId/barItems/$itemId"
        return try {
            val uid = requireUserId(userId)
            barItemsCol(uid).document(itemId).update(
                mapOf(
                    "stockQuantity" to newQuantity.coerceIn(0L, 100_000L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBarItem(userId: String, itemId: String): Result<Unit> {
        val docPath = "users/$userId/barItems/$itemId"
        return try {
            val uid = requireUserId(userId)
            barItemsCol(uid).document(itemId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteSessionRecord(userId: String, sessionId: String): Result<Unit> {
        val docPath = "users/$userId/sessions/$sessionId"
        return try {
            val uid = requireUserId(userId)
            sessionsCol(uid).document(sessionId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
