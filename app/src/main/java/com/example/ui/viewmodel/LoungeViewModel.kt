package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.ArabicStrings
import com.example.core.i18n.FrenchStrings
import com.example.core.model.BarItem
import com.example.core.model.ConsolePlatform
import com.example.core.model.GamingStation
import com.example.core.model.SessionRecord
import com.example.core.model.StationStatus
import com.example.core.model.VenueProfile
import com.example.data.repository.LoungeRepository
import com.example.hardware.ChiakiNativeBridge
import com.example.hardware.ChiakiVideoCodec
import com.example.hardware.ConsoleHardwareController
import com.example.hardware.ConsoleLiveTelemetry
import com.example.hardware.ConsolePowerState
import com.example.hardware.DiscoveredConsole
import com.example.hardware.HardwareCommandResult
import com.example.hardware.LanDiagnosticEntry
import com.example.hardware.PairingKeyVault
import com.example.hardware.PingStatus
import com.example.hardware.StationStreamSessionState
import com.example.hardware.StoredPairingCredentials
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class StationFilter {
    ALL, AVAILABLE, ACTIVE, PAUSED
}

data class BannerToast(
    val message: String,
    val isError: Boolean = false
)

class LoungeViewModel(
    private val repository: LoungeRepository,
    val hardwareController: ConsoleHardwareController,
    private val pairingKeyVault: PairingKeyVault,
    val currentUserId: String
) : ViewModel() {

    // Live 1-second clock for real-time hour/minute/second play timers & DA fees
    private val _nowEpochMs = MutableStateFlow(System.currentTimeMillis())
    val nowEpochMs: StateFlow<Long> = _nowEpochMs.asStateFlow()

    // Filter & layout UI state
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow(StationFilter.ALL)
    val selectedFilter: StateFlow<StationFilter> = _selectedFilter.asStateFlow()

    private val _compactGridMode = MutableStateFlow(false)
    val compactGridMode: StateFlow<Boolean> = _compactGridMode.asStateFlow()

    // LAN auto-discovery & live ping statuses
    private val _scanningLan = MutableStateFlow(false)
    val scanningLan: StateFlow<Boolean> = _scanningLan.asStateFlow()

    private val _discoveredConsoles = MutableStateFlow<List<DiscoveredConsole>>(emptyList())
    val discoveredConsoles: StateFlow<List<DiscoveredConsole>> = _discoveredConsoles.asStateFlow()

    private val _hasScannedLan = MutableStateFlow(false)
    val hasScannedLan: StateFlow<Boolean> = _hasScannedLan.asStateFlow()

    private val _pingStatuses = MutableStateFlow<Map<String, PingStatus>>(emptyMap())
    val pingStatuses: StateFlow<Map<String, PingStatus>> = _pingStatuses.asStateFlow()

    private val _hardwareFeedback = MutableStateFlow<String?>(null)
    val hardwareFeedback: StateFlow<String?> = _hardwareFeedback.asStateFlow()

    private val _lanDiagnostics = MutableStateFlow<List<LanDiagnosticEntry>>(emptyList())
    val lanDiagnostics: StateFlow<List<LanDiagnosticEntry>> = _lanDiagnostics.asStateFlow()

    val nativeSessionStates: StateFlow<Map<String, StationStreamSessionState>> =
        ChiakiNativeBridge.stationStates

    private val _consoleTelemetry = MutableStateFlow<Map<String, ConsoleLiveTelemetry>>(emptyMap())
    val consoleTelemetry: StateFlow<Map<String, ConsoleLiveTelemetry>> = _consoleTelemetry.asStateFlow()

    private val _pairingInProgress = MutableStateFlow(false)
    val pairingInProgress: StateFlow<Boolean> = _pairingInProgress.asStateFlow()

    // Bottom emerald toast banner (matches screenshot)
    private val _toast = MutableStateFlow<BannerToast?>(null)
    val toast: StateFlow<BannerToast?> = _toast.asStateFlow()

    // Firestore streams with mandatory two-tier Flow error unwrapping
    val profileState: StateFlow<UiState<VenueProfile>> = repository.observeProfile(currentUserId)
        .map<VenueProfile?, UiState<VenueProfile>> { profile ->
            UiState.Success(profile ?: VenueProfile(userId = currentUserId))
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing profile", root)
            emit(UiState.Error(root.message ?: "Failed to load venue profile"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    val stationsState: StateFlow<UiState<List<GamingStation>>> = repository.observeStations(currentUserId)
        .map<List<GamingStation>, UiState<List<GamingStation>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing stations", root)
            emit(UiState.Error(root.message ?: "Failed to load gaming stations"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    val barItemsState: StateFlow<UiState<List<BarItem>>> = repository.observeBarItems(currentUserId)
        .map<List<BarItem>, UiState<List<BarItem>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing bar items", root)
            emit(UiState.Error(root.message ?: "Failed to load stock"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    val sessionsState: StateFlow<UiState<List<SessionRecord>>> = repository.observeSessions(currentUserId)
        .map<List<SessionRecord>, UiState<List<SessionRecord>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing sessions", root)
            emit(UiState.Error(root.message ?: "Failed to load reports"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    init {
        // Bootstrap venue profile document if first sign-in
        viewModelScope.launch {
            repository.ensureVenueProfile(currentUserId)
        }
        // Start 1-second real-time ticker
        viewModelScope.launch {
            while (true) {
                _nowEpochMs.value = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    private fun currentStrings() =
        if (currentProfile().language == "fr") FrenchStrings else ArabicStrings

    fun currentProfile(): VenueProfile =
        (profileState.value as? UiState.Success)?.data ?: VenueProfile(userId = currentUserId)

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setFilter(filter: StationFilter) {
        _selectedFilter.value = filter
    }

    fun toggleCompactGridMode() {
        _compactGridMode.value = !_compactGridMode.value
    }

    fun dismissToast() {
        _toast.value = null
    }

    fun showToast(message: String, isError: Boolean = false) {
        _toast.value = BannerToast(message, isError)
        viewModelScope.launch {
            delay(3600L)
            if (_toast.value?.message == message) {
                _toast.value = null
            }
        }
    }

    fun toggleLanguage() {
        val nextLang = if (currentProfile().language == "fr") AppLanguage.ARABIC.code else AppLanguage.FRENCH.code
        viewModelScope.launch {
            repository.updateLanguage(currentUserId, nextLang)
                .onFailure { showToast(it.localizedMessage ?: "Error", isError = true) }
        }
    }

    fun saveVenueProfile(
        venueName: String,
        language: String,
        ps5Rate: Long,
        ps4Rate: Long,
        xboxRate: Long,
        roundingStepDa: Long,
        autoPowerPlug: Boolean,
        desktopBridgeUrl: String
    ) {
        viewModelScope.launch {
            repository.updateVenueProfile(
                userId = currentUserId,
                venueName = venueName,
                language = language,
                ps5Rate = ps5Rate,
                ps4Rate = ps4Rate,
                xboxRate = xboxRate,
                roundingStepDa = roundingStepDa,
                autoPowerPlug = autoPowerPlug,
                desktopBridgeUrl = desktopBridgeUrl
            ).onSuccess {
                val strings = if (language == "fr") FrenchStrings else ArabicStrings
                showToast(strings.save)
            }.onFailure {
                showToast(it.localizedMessage ?: "Failed to save settings", isError = true)
            }
        }
    }

    private fun appendDiagnostics(entries: List<LanDiagnosticEntry>) {
        if (entries.isEmpty()) return
        _lanDiagnostics.update { current ->
            (entries + current).take(40)
        }
    }

    private fun nowTimeLabel(): String =
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

    // --- LAN Discovery & Hardware Control ---

    fun scanLanForConsoles() {
        if (_scanningLan.value) return
        viewModelScope.launch {
            _scanningLan.value = true
            val (found, logs) = hardwareController.scanLanConsoles()
            _discoveredConsoles.value = found
            appendDiagnostics(logs)
            _hasScannedLan.value = true
            _scanningLan.value = false
        }
    }

    fun pingStation(station: GamingStation) {
        if (station.ipAddress.isBlank()) return
        viewModelScope.launch {
            val status = hardwareController.pingConsole(station.ipAddress)
            _pingStatuses.update { it + (station.id to status) }
            val msg = if (status.reachable) {
                "${station.name}: ${status.latencyMs}ms"
            } else {
                "${station.name}: ${currentStrings().offlineLabel}"
            }
            _hardwareFeedback.value = msg
            appendDiagnostics(
                listOf(
                    LanDiagnosticEntry(
                        timestamp = nowTimeLabel(),
                        protocol = "PING ${station.ipAddress}",
                        ok = status.reachable,
                        detail = if (status.reachable) "${station.name} reachable in ${status.latencyMs}ms" else "${station.name} unreachable"
                    )
                )
            )
            // Also refresh live DDP power state & running-app-name telemetry
            refreshStationTelemetry(station)
        }
    }

    fun refreshStationTelemetry(station: GamingStation) {
        if (station.ipAddress.isBlank()) return
        viewModelScope.launch {
            val telemetry = hardwareController.queryConsoleTelemetry(station)
            _consoleTelemetry.update { it + (station.id to telemetry) }
            if (telemetry.powerState == ConsolePowerState.AWAKE && telemetry.runningAppName.isNotBlank()) {
                appendDiagnostics(
                    listOf(
                        LanDiagnosticEntry(
                            timestamp = nowTimeLabel(),
                            protocol = "${station.platform} DDP",
                            ok = true,
                            detail = "${station.name} AWAKE · ${telemetry.runningAppName}"
                        )
                    )
                )
            }
        }
    }

    fun powerOnStation(station: GamingStation) {
        viewModelScope.launch {
            val res: HardwareCommandResult = hardwareController.powerOnStation(station)
            _hardwareFeedback.value = "${station.name}: ${res.detail}"
            appendDiagnostics(
                listOf(
                    LanDiagnosticEntry(
                        timestamp = nowTimeLabel(),
                        protocol = "POWER ON (${station.platform})",
                        ok = res.ok,
                        detail = "${station.name} → ${res.detail}"
                    )
                )
            )
            showToast("${station.name} • ${res.detail}", isError = !res.ok)
        }
    }

    fun powerOffStation(station: GamingStation) {
        val bridgeUrl = currentProfile().desktopBridgeUrl
        viewModelScope.launch {
            val res: HardwareCommandResult = hardwareController.powerOffStation(station, bridgeUrl)
            _hardwareFeedback.value = "${station.name}: ${res.detail}"
            appendDiagnostics(
                listOf(
                    LanDiagnosticEntry(
                        timestamp = nowTimeLabel(),
                        protocol = "POWER OFF (${station.platform})",
                        ok = res.ok,
                        detail = "${station.name} → ${res.detail}"
                    )
                )
            )
            showToast("${station.name} • ${res.detail}", isError = !res.ok)
        }
    }

    fun triggerSmartPlugPower(station: GamingStation, turnOn: Boolean) {
        val url = if (turnOn) station.powerOnUrl else station.powerOffUrl
        viewModelScope.launch {
            val res: HardwareCommandResult = hardwareController.triggerSmartPlug(url)
            _hardwareFeedback.value = "${station.name}: ${res.detail}"
            appendDiagnostics(
                listOf(
                    LanDiagnosticEntry(
                        timestamp = nowTimeLabel(),
                        protocol = if (turnOn) "TV PLUG ON" else "TV PLUG OFF",
                        ok = res.ok,
                        detail = "${station.name} → ${res.detail}"
                    )
                )
            )
            showToast("${station.name} • ${res.detail}", isError = !res.ok)
        }
    }

    fun wakeConsole(station: GamingStation) {
        viewModelScope.launch {
            val res = hardwareController.wakeConsole(station)
            _hardwareFeedback.value = "${station.name}: ${res.detail}"
            appendDiagnostics(
                listOf(
                    LanDiagnosticEntry(
                        timestamp = nowTimeLabel(),
                        protocol = "WAKE ${station.platform}",
                        ok = res.ok,
                        detail = "${station.name} → ${res.detail}"
                    )
                )
            )
            showToast("${station.name} • ${res.detail}", isError = !res.ok)
        }
    }

    fun loadStoredPairingCredentials(station: GamingStation): StoredPairingCredentials? {
        val vaultCreds = pairingKeyVault.load(station.id)
        if (vaultCreds != null && vaultCreds.isComplete()) return vaultCreds
        if (station.hasPlayStationPairingKeys()) {
            val synced = StoredPairingCredentials(
                stationId = station.id,
                psnAccountIdBase64 = station.psnAccountId,
                registKeyHex = station.psnCredential,
                rpKeyHex = station.rpKey,
                consoleMac = station.macAddress
            )
            pairingKeyVault.save(synced)
            return synced
        }
        return null
    }

    fun registerPlayStationWithPin(
        station: GamingStation,
        psnAccountIdBase64: String,
        pin8Digits: String,
        onFinished: (Boolean) -> Unit
    ) {
        if (_pairingInProgress.value) return
        viewModelScope.launch {
            _pairingInProgress.value = true
            val reg = ChiakiNativeBridge.registerConsole(
                hostIp = station.ipAddress,
                platform = station.platformEnum,
                psnAccountIdBase64 = psnAccountIdBase64,
                pin8Digits = pin8Digits
            )
            if (reg.ok) {
                // Save encrypted locally in AndroidKeyStore vault first
                pairingKeyVault.save(
                    StoredPairingCredentials(
                        stationId = station.id,
                        psnAccountIdBase64 = psnAccountIdBase64.trim(),
                        registKeyHex = reg.registKeyHex,
                        rpKeyHex = reg.rpKeyHex,
                        consoleMac = reg.consoleMac.ifBlank { station.macAddress },
                        hostName = reg.hostName
                    )
                )
                repository.saveStationPairingKeys(
                    userId = currentUserId,
                    stationId = station.id,
                    psnAccountId = psnAccountIdBase64,
                    psnCredential = reg.registKeyHex,
                    rpKey = reg.rpKeyHex,
                    macAddress = reg.consoleMac.ifBlank { station.macAddress }
                ).onSuccess {
                    appendDiagnostics(
                        listOf(
                            LanDiagnosticEntry(
                                timestamp = nowTimeLabel(),
                                protocol = "RP REGIST (${station.platform})",
                                ok = true,
                                detail = "${station.name} paired (${reg.hostName.ifBlank { station.ipAddress }})"
                            )
                        )
                    )
                    showToast("${station.name} • ${currentStrings().pairedStatusBadge}")
                    onFinished(true)
                }.onFailure { err ->
                    showToast(err.localizedMessage ?: "Failed to save pairing keys", isError = true)
                    onFinished(false)
                }
            } else {
                appendDiagnostics(
                    listOf(
                        LanDiagnosticEntry(
                            timestamp = nowTimeLabel(),
                            protocol = "RP REGIST (${station.platform})",
                            ok = false,
                            detail = "${station.name} → ${reg.errorMessage}"
                        )
                    )
                )
                showToast(reg.errorMessage, isError = true)
                onFinished(false)
            }
            _pairingInProgress.value = false
        }
    }

    fun saveManualPairingKeys(
        station: GamingStation,
        psnAccountId: String,
        psnCredential: String,
        rpKey: String,
        onFinished: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            if (psnCredential.isNotBlank() && rpKey.isNotBlank()) {
                pairingKeyVault.save(
                    StoredPairingCredentials(
                        stationId = station.id,
                        psnAccountIdBase64 = psnAccountId.trim(),
                        registKeyHex = psnCredential.trim(),
                        rpKeyHex = rpKey.trim(),
                        consoleMac = station.macAddress
                    )
                )
            }
            repository.saveStationPairingKeys(
                userId = currentUserId,
                stationId = station.id,
                psnAccountId = psnAccountId,
                psnCredential = psnCredential,
                rpKey = rpKey,
                macAddress = station.macAddress
            ).onSuccess {
                showToast("${station.name} ✓")
                onFinished(true)
            }.onFailure { err ->
                showToast(err.localizedMessage ?: "Failed to save pairing keys", isError = true)
                onFinished(false)
            }
        }
    }

    fun startNativeChiakiStream(
        station: GamingStation,
        codec: ChiakiVideoCodec = ChiakiVideoCodec.H264
    ) {
        if (!ChiakiNativeBridge.isNativeLibraryLoaded) return
        val creds = loadStoredPairingCredentials(station)
        if (station.ipAddress.isBlank() || creds == null || !creds.isComplete()) {
            showToast("${station.name} • ${currentStrings().unpairedStatusBadge}", isError = true)
            return
        }
        viewModelScope.launch {
            val started = ChiakiNativeBridge.startNativeSession(
                stationId = station.id,
                hostIp = station.ipAddress,
                platform = station.platformEnum,
                registKeyHex = creds.registKeyHex,
                rpKeyHex = creds.rpKeyHex,
                codec = codec
            )
            if (started) {
                appendDiagnostics(
                    listOf(
                        LanDiagnosticEntry(
                            timestamp = nowTimeLabel(),
                            protocol = "CHIAKI ${codec.code}",
                            ok = true,
                            detail = "${station.name} @ ${station.ipAddress} streaming (video+audio)"
                        )
                    )
                )
            } else {
                val reason = ChiakiNativeBridge.getStationState(station.id).lastError
                    ?: ChiakiNativeBridge.lastError.value
                    ?: "Stream failed to connect"
                appendDiagnostics(
                    listOf(
                        LanDiagnosticEntry(
                            timestamp = nowTimeLabel(),
                            protocol = "CHIAKI ${codec.code}",
                            ok = false,
                            detail = "${station.name} → $reason"
                        )
                    )
                )
                showToast(reason, isError = true)
            }
        }
    }

    fun toggleNativeAudioMute(stationId: String) {
        val currentMuted = ChiakiNativeBridge.getStationState(stationId).isMuted
        ChiakiNativeBridge.setAudioMuted(stationId, !currentMuted)
    }

    fun stopNativeChiakiStream(stationId: String) {
        ChiakiNativeBridge.stopNativeSession(stationId)
    }

    fun sendNativeConsoleStandby(station: GamingStation) {
        if (!ChiakiNativeBridge.isNativeLibraryLoaded) return
        viewModelScope.launch {
            val ok = ChiakiNativeBridge.sendConsoleStandby(station.id)
            appendDiagnostics(
                listOf(
                    LanDiagnosticEntry(
                        timestamp = nowTimeLabel(),
                        protocol = "STANDBY (${station.platform})",
                        ok = ok,
                        detail = if (ok) "${station.name} → Rest Mode sent" else "${station.name} → Standby failed (start stream first)"
                    )
                )
            )
            showToast(
                if (ok) "${station.name} • Rest Mode ✓" else "${station.name} • Standby failed",
                isError = !ok
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        ChiakiNativeBridge.stopAllSessions()
    }

    // --- Station CRUD ---

    fun addStation(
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
    ) {
        val currentCount = (stationsState.value as? UiState.Success)?.data?.size?.toLong() ?: 0L
        viewModelScope.launch {
            repository.addStation(
                userId = currentUserId,
                name = name,
                label = label,
                platform = platform,
                hourlyRateDa = hourlyRateDa,
                ipAddress = ipAddress,
                macAddress = macAddress,
                xboxLiveId = xboxLiveId,
                psnCredential = psnCredential,
                psnAccountId = psnAccountId,
                rpKey = rpKey,
                powerOnUrl = powerOnUrl,
                powerOffUrl = powerOffUrl,
                streamUrl = streamUrl,
                sortOrder = currentCount
            ).onSuccess {
                showToast("$name ✓")
            }.onFailure {
                showToast(it.localizedMessage ?: "Failed to add station", isError = true)
            }
        }
    }

    fun updateStationConfig(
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
    ) {
        viewModelScope.launch {
            repository.updateStationConfig(
                userId = currentUserId,
                stationId = stationId,
                name = name,
                label = label,
                platform = platform,
                hourlyRateDa = hourlyRateDa,
                ipAddress = ipAddress,
                macAddress = macAddress,
                xboxLiveId = xboxLiveId,
                psnCredential = psnCredential,
                psnAccountId = psnAccountId,
                rpKey = rpKey,
                powerOnUrl = powerOnUrl,
                powerOffUrl = powerOffUrl,
                streamUrl = streamUrl
            ).onSuccess {
                showToast("$name ✓")
            }.onFailure {
                showToast(it.localizedMessage ?: "Failed to update station", isError = true)
            }
        }
    }

    fun deleteStation(station: GamingStation) {
        stopNativeChiakiStream(station.id)
        pairingKeyVault.remove(station.id)
        viewModelScope.launch {
            repository.deleteStation(currentUserId, station.id)
                .onSuccess { showToast("${station.name} ✕") }
                .onFailure { showToast(it.localizedMessage ?: "Delete failed", isError = true) }
        }
    }

    // --- Session Lifecycle ---

    fun startSession(
        station: GamingStation,
        gameName: String,
        customerName: String,
        triggerPower: Boolean
    ) {
        val strings = currentStrings()
        val finalCustomer = customerName.trim().ifBlank { strings.walkInCustomer }
        val finalGame = gameName.trim().ifBlank { "Free Play" }
        val now = System.currentTimeMillis()
        val bridgeUrl = currentProfile().desktopBridgeUrl

        viewModelScope.launch {
            repository.startSession(
                userId = currentUserId,
                stationId = station.id,
                gameName = finalGame,
                customerName = finalCustomer,
                startEpochMs = now
            ).onSuccess {
                showToast(strings.sessionStartedToast(station.name))
                if (triggerPower) {
                    if (station.powerOnUrl.isNotBlank()) {
                        launch { hardwareController.triggerSmartPlug(station.powerOnUrl) }
                    }
                    if (station.ipAddress.isNotBlank() || station.macAddress.isNotBlank()) {
                        launch { hardwareController.wakeConsole(station) }
                    }
                }
                if (bridgeUrl.isNotBlank()) {
                    launch {
                        hardwareController.notifyDesktopBridge(
                            bridgeUrl = bridgeUrl,
                            event = "SESSION_START",
                            station = station.copy(
                                status = StationStatus.ACTIVE.code,
                                currentGame = finalGame,
                                customerName = finalCustomer
                            )
                        )
                    }
                }
            }.onFailure {
                showToast(it.localizedMessage ?: "Failed to start session", isError = true)
            }
        }
    }

    fun togglePauseSession(station: GamingStation) {
        val strings = currentStrings()
        val now = System.currentTimeMillis()
        val bridgeUrl = currentProfile().desktopBridgeUrl

        viewModelScope.launch {
            if (station.statusEnum == StationStatus.ACTIVE) {
                repository.pauseSession(currentUserId, station.id, now)
                    .onSuccess {
                        showToast(strings.sessionPausedToast(station.name))
                        if (bridgeUrl.isNotBlank()) {
                            launch {
                                hardwareController.notifyDesktopBridge(bridgeUrl, "SESSION_PAUSE", station)
                            }
                        }
                    }
                    .onFailure { showToast(it.localizedMessage ?: "Pause failed", isError = true) }
            } else if (station.statusEnum == StationStatus.PAUSED) {
                repository.resumeSession(currentUserId, station, now)
                    .onSuccess {
                        showToast(strings.sessionResumedToast(station.name))
                        if (bridgeUrl.isNotBlank()) {
                            launch {
                                hardwareController.notifyDesktopBridge(bridgeUrl, "SESSION_RESUME", station)
                            }
                        }
                    }
                    .onFailure { showToast(it.localizedMessage ?: "Resume failed", isError = true) }
            }
        }
    }

    fun transferSession(fromStation: GamingStation, toStation: GamingStation) {
        val strings = currentStrings()
        viewModelScope.launch {
            repository.transferSession(currentUserId, fromStation, toStation.id)
                .onSuccess {
                    showToast(strings.sessionTransferredToast(fromStation.name, toStation.name))
                }
                .onFailure { showToast(it.localizedMessage ?: "Transfer failed", isError = true) }
        }
    }

    fun addBarOrder(station: GamingStation, item: BarItem, quantity: Long) {
        viewModelScope.launch {
            repository.addBarOrderToStation(currentUserId, station, item, quantity)
                .onSuccess {
                    val label = item.localizedName(currentStrings().isArabic)
                    showToast("+$quantity $label → ${station.name}")
                }
                .onFailure { showToast(it.localizedMessage ?: "Order failed", isError = true) }
        }
    }

    fun finishSession(
        station: GamingStation,
        triggerPowerOff: Boolean
    ) {
        val strings = currentStrings()
        val profile = currentProfile()
        val now = System.currentTimeMillis()
        val durationMin = station.calculateDurationMinutes(now)
        val playCost = station.calculatePlayCostDa(now, profile.roundingStepDa)
        val barCost = station.barTotalDa
        val total = playCost + barCost

        viewModelScope.launch {
            repository.finishSessionAndRecord(
                userId = currentUserId,
                station = station,
                durationMinutes = durationMin,
                playCostDa = playCost,
                barCostDa = barCost
            ).onSuccess {
                showToast(strings.sessionEndedToast(station.name, total))
                if (triggerPowerOff && station.powerOffUrl.isNotBlank()) {
                    launch { hardwareController.triggerSmartPlug(station.powerOffUrl) }
                }
                if (profile.desktopBridgeUrl.isNotBlank()) {
                    launch {
                        hardwareController.notifyDesktopBridge(
                            profile.desktopBridgeUrl,
                            "SESSION_STOP",
                            station
                        )
                    }
                }
            }.onFailure {
                showToast(it.localizedMessage ?: "Checkout failed", isError = true)
            }
        }
    }

    // --- Stock CRUD ---

    fun addBarItem(
        nameAr: String,
        nameFr: String,
        category: String,
        priceDa: Long,
        stockQuantity: Long
    ) {
        viewModelScope.launch {
            repository.addBarItem(currentUserId, nameAr, nameFr, category, priceDa, stockQuantity)
                .onSuccess { showToast("${if (currentStrings().isArabic) nameAr else nameFr} ✓") }
                .onFailure { showToast(it.localizedMessage ?: "Failed to add item", isError = true) }
        }
    }

    fun adjustBarStock(item: BarItem, delta: Long) {
        val next = (item.stockQuantity + delta).coerceAtLeast(0L)
        viewModelScope.launch {
            repository.updateBarStock(currentUserId, item.id, next)
                .onFailure { showToast(it.localizedMessage ?: "Stock update failed", isError = true) }
        }
    }

    fun deleteBarItem(item: BarItem) {
        viewModelScope.launch {
            repository.deleteBarItem(currentUserId, item.id)
                .onFailure { showToast(it.localizedMessage ?: "Delete failed", isError = true) }
        }
    }

    fun deleteSessionRecord(record: SessionRecord) {
        viewModelScope.launch {
            repository.deleteSessionRecord(currentUserId, record.id)
                .onFailure { showToast(it.localizedMessage ?: "Delete failed", isError = true) }
        }
    }

    /**
     * Generates a portable JSON integration manifest so Windows/Linux/macOS desktop companions
     * or an existing app codebase can seamlessly merge with the exact same Firestore collections.
     */
    fun buildCrossPlatformConfigJson(databaseId: String): String {
        val profile = currentProfile()
        return JSONObject().apply {
            put("app", "Crown Gaming Control")
            put("schemaVersion", 1)
            put("supportedClients", org.json.JSONArray(listOf("Android", "Windows", "Linux", "macOS")))
            put("firestoreDatabaseId", databaseId)
            put("ownerUid", currentUserId)
            put("venueName", profile.venueName)
            put("desktopBridgeUrl", profile.desktopBridgeUrl)
            put("collections", JSONObject().apply {
                put("profile", "users/$currentUserId")
                put("stations", "users/$currentUserId/stations")
                put("barItems", "users/$currentUserId/barItems")
                put("sessions", "users/$currentUserId/sessions")
            })
        }.toString(2)
    }

    companion object {
        private const val TAG = "LoungeVM"
    }
}
