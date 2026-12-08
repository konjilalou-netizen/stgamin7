package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.ArabicStrings
import com.example.core.i18n.FrenchStrings
import com.example.core.i18n.LocalAppStrings
import com.example.core.model.GamingStation
import com.example.core.model.VenueProfile
import com.example.data.repository.LoungeRepository
import com.example.hardware.ConsoleHardwareController
import com.example.hardware.PairingKeyVault
import com.example.ui.theme.CrimsonStop
import com.example.ui.theme.EmeraldToast
import com.example.ui.theme.NeonPink
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.LoungeViewModel
import com.example.ui.viewmodel.UiState
import com.google.firebase.firestore.FirebaseFirestore

enum class AppTab {
    HOME, POSTES, STOCK, REPORTS, ADMIN
}

@Composable
fun CrownGamingApp(
    currentUserId: String,
    userEmail: String?,
    onSignOut: () -> Unit
) {
    // Parameterized ViewModel keyed by currentUserId so account switches dispose listeners cleanly
    val viewModel: LoungeViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                LoungeViewModel(
                    repository = LoungeRepository(db),
                    hardwareController = ConsoleHardwareController(app.applicationContext),
                    pairingKeyVault = PairingKeyVault(app.applicationContext),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val stationsState by viewModel.stationsState.collectAsStateWithLifecycle()
    val barItemsState by viewModel.barItemsState.collectAsStateWithLifecycle()
    val sessionsState by viewModel.sessionsState.collectAsStateWithLifecycle()
    val nowEpochMs by viewModel.nowEpochMs.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val compactGridMode by viewModel.compactGridMode.collectAsStateWithLifecycle()
    val scanningLan by viewModel.scanningLan.collectAsStateWithLifecycle()
    val hasScannedLan by viewModel.hasScannedLan.collectAsStateWithLifecycle()
    val discoveredConsoles by viewModel.discoveredConsoles.collectAsStateWithLifecycle()
    val pingStatuses by viewModel.pingStatuses.collectAsStateWithLifecycle()
    val hardwareFeedback by viewModel.hardwareFeedback.collectAsStateWithLifecycle()
    val lanDiagnostics by viewModel.lanDiagnostics.collectAsStateWithLifecycle()
    val nativeSessionStates by viewModel.nativeSessionStates.collectAsStateWithLifecycle()
    val consoleTelemetry by viewModel.consoleTelemetry.collectAsStateWithLifecycle()
    val pairingInProgress by viewModel.pairingInProgress.collectAsStateWithLifecycle()
    val toast by viewModel.toast.collectAsStateWithLifecycle()

    val profile = (profileState as? UiState.Success)?.data ?: VenueProfile(userId = currentUserId)
    val stations = (stationsState as? UiState.Success)?.data.orEmpty()
    val barItems = (barItemsState as? UiState.Success)?.data.orEmpty()
    val sessions = (sessionsState as? UiState.Success)?.data.orEmpty()

    val appLanguage = AppLanguage.fromCode(profile.language)
    val strings = if (appLanguage == AppLanguage.FRENCH) FrenchStrings else ArabicStrings

    // Default directly to Postes (the core gaming control screen from the user's screenshot)
    var currentTab by remember { mutableStateOf(AppTab.POSTES) }

    // Modal state holders
    var showAddStationDialog by remember { mutableStateOf(false) }
    var editingStation by remember { mutableStateOf<GamingStation?>(null) }
    var startingStation by remember { mutableStateOf<GamingStation?>(null) }
    var showQuickStartDialog by remember { mutableStateOf(false) }
    var barOrderStation by remember { mutableStateOf<GamingStation?>(null) }
    var transferStation by remember { mutableStateOf<GamingStation?>(null) }
    var checkoutStation by remember { mutableStateOf<GamingStation?>(null) }
    var monitorStationId by remember { mutableStateOf<String?>(null) }
    var pairingStationId by remember { mutableStateOf<String?>(null) }

    // BackHandler returns from secondary tabs to Postes cleanly
    BackHandler(enabled = currentTab != AppTab.POSTES) {
        currentTab = AppTab.POSTES
    }

    CompositionLocalProvider(
        LocalAppStrings provides strings,
        LocalLayoutDirection provides appLanguage.layoutDirection
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBackground)
        ) {
            val isExpanded = maxWidth >= 840.dp

            val navItems = listOf(
                Triple(AppTab.HOME, strings.tabHome, Icons.Default.Home),
                Triple(AppTab.POSTES, strings.tabPostes, Icons.Default.SportsEsports),
                Triple(AppTab.STOCK, strings.tabStock, Icons.Default.ShoppingBag),
                Triple(AppTab.REPORTS, strings.tabReports, Icons.Default.BarChart),
                Triple(AppTab.ADMIN, strings.tabAdmin, Icons.Default.Person)
            )

            val contentSlot: @Composable (Modifier) -> Unit = { contentMod ->
                when (currentTab) {
                    AppTab.HOME -> HomeDashboardScreen(
                        profile = profile,
                        stations = stations,
                        sessions = sessions,
                        nowEpochMs = nowEpochMs,
                        onOpenPostes = { currentTab = AppTab.POSTES },
                        onAddStation = { showAddStationDialog = true },
                        onOpenMonitor = { st -> monitorStationId = st.id },
                        modifier = contentMod
                    )

                    AppTab.POSTES -> PostesScreen(
                        profile = profile,
                        stationsState = stationsState,
                        nowEpochMs = nowEpochMs,
                        searchQuery = searchQuery,
                        selectedFilter = selectedFilter,
                        compactGridMode = compactGridMode,
                        pingStatuses = pingStatuses,
                        onSearchChange = viewModel::setSearchQuery,
                        onFilterChange = viewModel::setFilter,
                        onToggleCompactGrid = viewModel::toggleCompactGridMode,
                        onToggleLanguage = viewModel::toggleLanguage,
                        onAddStationClick = { showAddStationDialog = true },
                        onQuickStartClick = { showQuickStartDialog = true },
                        onStartStationSession = { st -> startingStation = st },
                        onEditStation = { st -> editingStation = st },
                        onOpenBarOrder = { st -> barOrderStation = st },
                        onOpenScreenMonitor = { st -> monitorStationId = st.id },
                        onPowerOnStation = viewModel::powerOnStation,
                        onPowerOffStation = viewModel::powerOffStation,
                        onTogglePause = viewModel::togglePauseSession,
                        onOpenTransfer = { st -> transferStation = st },
                        onOpenCheckout = { st -> checkoutStation = st },
                        modifier = contentMod
                    )

                    AppTab.STOCK -> StockManagementScreen(
                        barItems = barItems,
                        onAddItem = viewModel::addBarItem,
                        onAdjustStock = viewModel::adjustBarStock,
                        onDeleteItem = viewModel::deleteBarItem,
                        modifier = contentMod
                    )

                    AppTab.REPORTS -> ReportsScreen(
                        sessions = sessions,
                        onDeleteSession = viewModel::deleteSessionRecord,
                        modifier = contentMod
                    )

                    AppTab.ADMIN -> AdminSettingsScreen(
                        profile = profile,
                        userEmail = userEmail,
                        onSaveProfile = viewModel::saveVenueProfile,
                        onBuildExportJson = viewModel::buildCrossPlatformConfigJson,
                        onCopyNotified = { msg -> viewModel.showToast(msg) },
                        onSignOut = onSignOut,
                        modifier = contentMod
                    )
                }
            }

            if (isExpanded) {
                // Adaptive Desktop / Tablet / Foldable NavigationRail layout
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    NavigationRail(
                        containerColor = ObsidianElevated,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.height(12.dp))
                        navItems.forEach { (tab, label, icon) ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = NeonPink,
                                    selectedTextColor = NeonPink,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted,
                                    indicatorColor = NeonPink.copy(alpha = 0.16f)
                                ),
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        contentSlot(Modifier.fillMaxSize())
                        ToastBannerOverlay(
                            toast = toast,
                            onDismiss = viewModel::dismissToast,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(16.dp)
                        )
                    }
                }
            } else {
                // Compact Handheld Layout matching the screenshot's 5-tab bottom bar + green toast banner
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        contentSlot(Modifier.fillMaxSize())
                        ToastBannerOverlay(
                            toast = toast,
                            onDismiss = viewModel::dismissToast,
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }

                    CrownBottomNavBar(
                        items = navItems,
                        currentTab = currentTab,
                        onSelectTab = { currentTab = it }
                    )
                }
            }
        }

        // --- Dialogs & Live Screen Monitor ---

        if (showAddStationDialog || editingStation != null) {
            AddEditStationDialog(
                existing = editingStation,
                profile = profile,
                nextIndex = stations.size + 1,
                scanningLan = scanningLan,
                hasScannedLan = hasScannedLan,
                discoveredConsoles = discoveredConsoles,
                onScanLan = viewModel::scanLanForConsoles,
                onDismiss = {
                    showAddStationDialog = false
                    editingStation = null
                },
                onDelete = { st -> viewModel.deleteStation(st) },
                onSave = { name, label, platform, rate, ip, mac, xboxId, psnCred, psnAccId, rpKey, onUrl, offUrl, streamUrl ->
                    val target = editingStation
                    if (target == null) {
                        viewModel.addStation(
                            name, label, platform, rate, ip, mac, xboxId, psnCred, psnAccId, rpKey, onUrl, offUrl, streamUrl
                        )
                    } else {
                        viewModel.updateStationConfig(
                            target.id, name, label, platform, rate, ip, mac, xboxId, psnCred, psnAccId, rpKey, onUrl, offUrl, streamUrl
                        )
                    }
                }
            )
        }

        if (showQuickStartDialog || startingStation != null) {
            StartSessionDialog(
                stations = stations,
                preselectedStation = startingStation,
                defaultAutoPower = profile.autoPowerPlug,
                onDismiss = {
                    showQuickStartDialog = false
                    startingStation = null
                },
                onStart = { st, game, customer, triggerPower ->
                    viewModel.startSession(st, game, customer, triggerPower)
                }
            )
        }

        barOrderStation?.let { st ->
            val liveStation = stations.firstOrNull { it.id == st.id } ?: st
            BarOrderDialog(
                station = liveStation,
                barItems = barItems,
                onAddOrder = { item, qty -> viewModel.addBarOrder(liveStation, item, qty) },
                onDismiss = { barOrderStation = null }
            )
        }

        transferStation?.let { st ->
            val liveStation = stations.firstOrNull { it.id == st.id } ?: st
            TransferStationDialog(
                sourceStation = liveStation,
                allStations = stations,
                onTransfer = { target -> viewModel.transferSession(liveStation, target) },
                onDismiss = { transferStation = null }
            )
        }

        checkoutStation?.let { st ->
            val liveStation = stations.firstOrNull { it.id == st.id } ?: st
            CheckoutReceiptDialog(
                station = liveStation,
                nowEpochMs = nowEpochMs,
                roundingStepDa = profile.roundingStepDa,
                defaultAutoPowerOff = profile.autoPowerPlug,
                onConfirm = { autoOff -> viewModel.finishSession(liveStation, autoOff) },
                onDismiss = { checkoutStation = null }
            )
        }

        monitorStationId?.let { id ->
            val liveStation = stations.firstOrNull { it.id == id }
            if (liveStation != null) {
                ScreenControlModal(
                    station = liveStation,
                    nowEpochMs = nowEpochMs,
                    pingStatus = pingStatuses[liveStation.id],
                    consoleTelemetry = consoleTelemetry[liveStation.id],
                    hardwareFeedback = hardwareFeedback,
                    lanDiagnostics = lanDiagnostics,
                    scanningLan = scanningLan,
                    nativeSessionState = nativeSessionStates[liveStation.id],
                    hardwareController = viewModel.hardwareController,
                    onPowerOn = { viewModel.powerOnStation(liveStation) },
                    onPowerOff = { viewModel.powerOffStation(liveStation) },
                    onWakeConsole = { viewModel.wakeConsole(liveStation) },
                    onPing = { viewModel.pingStation(liveStation) },
                    onRefreshTelemetry = { viewModel.refreshStationTelemetry(liveStation) },
                    onScanLan = viewModel::scanLanForConsoles,
                    onOpenPairing = { pairingStationId = liveStation.id },
                    onStartNativeStream = { codec -> viewModel.startNativeChiakiStream(liveStation, codec) },
                    onStopNativeStream = { viewModel.stopNativeChiakiStream(liveStation.id) },
                    onToggleNativeMute = { viewModel.toggleNativeAudioMute(liveStation.id) },
                    onSendNativeStandby = { viewModel.sendNativeConsoleStandby(liveStation) },
                    onEditNetwork = {
                        monitorStationId = null
                        editingStation = liveStation
                    },
                    onDismiss = {
                        viewModel.stopNativeChiakiStream(liveStation.id)
                        monitorStationId = null
                    }
                )
            } else {
                monitorStationId = null
            }
        }

        pairingStationId?.let { id ->
            val liveStation = stations.firstOrNull { it.id == id }
            if (liveStation != null) {
                PlayStationPairingDialog(
                    station = liveStation,
                    pairingInProgress = pairingInProgress,
                    onRegisterWithPin = { psnAccId, pin ->
                        viewModel.registerPlayStationWithPin(liveStation, psnAccId, pin) { ok ->
                            if (ok) pairingStationId = null
                        }
                    },
                    onSaveManualKeys = { psnAccId, psnCred, rpKey ->
                        viewModel.saveManualPairingKeys(liveStation, psnAccId, psnCred, rpKey) { ok ->
                            if (ok) pairingStationId = null
                        }
                    },
                    onDismiss = { pairingStationId = null }
                )
            } else {
                pairingStationId = null
            }
        }
    }
}

@Composable
private fun ToastBannerOverlay(
    toast: com.example.ui.viewmodel.BannerToast?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = toast != null,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier
    ) {
        if (toast != null) {
            Surface(
                color = if (toast.isError) CrimsonStop else EmeraldToast,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onDismiss() }
                    .testTag("status_toast_banner")
            ) {
                Text(
                    text = toast.message,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (toast.isError) Color.White else Color(0xFF042219),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                )
            }
        }
    }
}

@Composable
private fun CrownBottomNavBar(
    items: List<Triple<AppTab, String, ImageVector>>,
    currentTab: AppTab,
    onSelectTab: (AppTab) -> Unit
) {
    Surface(
        color = ObsidianElevated,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            HorizontalDivider(color = SurfaceBorder.copy(alpha = 0.7f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(66.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                items.forEach { (tab, label, icon) ->
                    val selected = currentTab == tab
                    val tint = if (selected) NeonPink else TextMuted
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable { onSelectTab(tab) }
                            .testTag("nav_tab_${tab.name.lowercase()}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = label,
                            tint = tint,
                            modifier = Modifier.size(23.dp)
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .width(22.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (selected) NeonPink else Color.Transparent)
                        )
                    }
                }
            }
        }
    }
}
