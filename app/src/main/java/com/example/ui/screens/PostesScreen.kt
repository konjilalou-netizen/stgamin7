package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerOff
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.i18n.LocalAppStrings
import com.example.core.model.ConsolePlatform
import com.example.core.model.GamingStation
import com.example.core.model.StationStatus
import com.example.core.model.VenueProfile
import com.example.core.model.formatElapsedHms
import com.example.hardware.PingStatus
import com.example.ui.theme.AmberPause
import com.example.ui.theme.AmberPauseBg
import com.example.ui.theme.CrimsonStop
import com.example.ui.theme.CrimsonStopBg
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.EmeraldActiveBg
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NeonPink
import com.example.ui.theme.NeonPinkSoft
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.NeonVioletBright
import com.example.ui.theme.NeonVioletContainer
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.PlatformPs4Indigo
import com.example.ui.theme.PlatformPs5Blue
import com.example.ui.theme.PlatformXboxGreen
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.StationFilter
import com.example.ui.viewmodel.UiState

@Composable
fun PostesScreen(
    profile: VenueProfile,
    stationsState: UiState<List<GamingStation>>,
    nowEpochMs: Long,
    searchQuery: String,
    selectedFilter: StationFilter,
    compactGridMode: Boolean,
    pingStatuses: Map<String, PingStatus>,
    onSearchChange: (String) -> Unit,
    onFilterChange: (StationFilter) -> Unit,
    onToggleCompactGrid: () -> Unit,
    onToggleLanguage: () -> Unit,
    onAddStationClick: () -> Unit,
    onQuickStartClick: () -> Unit,
    onStartStationSession: (GamingStation) -> Unit,
    onEditStation: (GamingStation) -> Unit,
    onOpenBarOrder: (GamingStation) -> Unit,
    onOpenScreenMonitor: (GamingStation) -> Unit,
    onPowerOnStation: (GamingStation) -> Unit,
    onPowerOffStation: (GamingStation) -> Unit,
    onTogglePause: (GamingStation) -> Unit,
    onOpenTransfer: (GamingStation) -> Unit,
    onOpenCheckout: (GamingStation) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val allStations = (stationsState as? UiState.Success)?.data.orEmpty()

    val filteredStations = remember(allStations, searchQuery, selectedFilter) {
        val q = searchQuery.trim().lowercase()
        allStations.filter { st ->
            val matchesFilter = when (selectedFilter) {
                StationFilter.ALL -> true
                StationFilter.AVAILABLE -> st.statusEnum == StationStatus.AVAILABLE
                StationFilter.ACTIVE -> st.statusEnum == StationStatus.ACTIVE
                StationFilter.PAUSED -> st.statusEnum == StationStatus.PAUSED
            }
            val matchesQuery = q.isBlank() ||
                st.name.lowercase().contains(q) ||
                st.label.lowercase().contains(q) ||
                st.platform.lowercase().contains(q) ||
                st.currentGame.lowercase().contains(q) ||
                st.customerName.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF190E33), ObsidianBackground, ObsidianBackground)
                )
            )
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        // Top Bar matching screenshot: Language button (start), Crown Gaming crest (center), Neon Purple '+' FAB (end)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                onClick = onToggleLanguage,
                shape = CircleShape,
                color = SurfaceCard,
                border = BorderStroke(1.dp, SurfaceBorder),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("top_language_toggle")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = "Language",
                            tint = TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (strings.isArabic) "FR" else "AR",
                            style = MaterialTheme.typography.labelSmall,
                            color = NeonVioletBright,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Crown Gaming Logo Crest
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_launcher_crown_1796492784422),
                    contentDescription = strings.appBrand,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "CROWN",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        letterSpacing = 1.6.sp,
                        color = TextPrimary
                    )
                    Text(
                        text = "GAMING",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 9.sp,
                        letterSpacing = 2.4.sp,
                        color = Color(0xFF7DD3FC)
                    )
                }
            }

            // Neon Violet '+' button
            Surface(
                onClick = onAddStationClick,
                shape = CircleShape,
                color = NeonViolet,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("add_station_fab")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = strings.addStationTitle,
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Screen Title & Venue Name
        Text(
            text = strings.postesTitle,
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary
        )
        Text(
            text = profile.venueName,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Search Input Bar matching screenshot
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            singleLine = true,
            placeholder = {
                Text(
                    text = strings.searchPlaceholder,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = TextSecondary
                )
            },
            shape = RoundedCornerShape(18.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = ObsidianElevated,
                unfocusedContainerColor = ObsidianElevated,
                focusedBorderColor = NeonViolet,
                unfocusedBorderColor = SurfaceBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("stations_search_input")
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Filter Chips Row matching screenshot (Tous / Disponibles / En cours / En pause)
        val filterItems = listOf(
            StationFilter.ALL to strings.filterAll,
            StationFilter.AVAILABLE to strings.filterAvailable,
            StationFilter.ACTIVE to strings.filterActive,
            StationFilter.PAUSED to strings.filterPaused
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(filterItems) { (filter, label) ->
                val selected = selectedFilter == filter
                Surface(
                    onClick = { onFilterChange(filter) },
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) NeonVioletContainer else ObsidianElevated,
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) NeonVioletBright else SurfaceBorder
                    ),
                    modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = NeonVioletBright,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) TextPrimary else TextSecondary
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Summary & Quick Actions Row ("1 / 1 poste" + Grid toggle + "+ Démarrer")
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = strings.stationCountFormat(filteredStations.size, allStations.size),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = onToggleCompactGrid,
                    modifier = Modifier.testTag("toggle_grid_mode_button")
                ) {
                    Icon(
                        imageVector = if (compactGridMode) Icons.Default.ViewAgenda else Icons.Default.GridView,
                        contentDescription = "Toggle layout",
                        tint = NeonVioletBright
                    )
                }

                TextButton(
                    onClick = onQuickStartClick,
                    modifier = Modifier.testTag("quick_start_session_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = NeonVioletBright,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = strings.startAction,
                        style = MaterialTheme.typography.titleSmall,
                        color = NeonVioletBright
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Main Station List / Grid Content
        when (stationsState) {
            is UiState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = NeonViolet)
                }
            }

            is UiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stationsState.message,
                        color = CrimsonStop,
                        textAlign = TextAlign.Center
                    )
                }
            }

            is UiState.Success -> {
                if (filteredStations.isEmpty()) {
                    EmptyStationsCard(
                        onAddStation = onAddStationClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                } else if (compactGridMode) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 165.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 104.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(filteredStations, key = { it.id }) { station ->
                            CompactStationCard(
                                station = station,
                                nowEpochMs = nowEpochMs,
                                roundingStepDa = profile.roundingStepDa,
                                onStart = { onStartStationSession(station) },
                                onOpenMonitor = { onOpenScreenMonitor(station) },
                                onPowerOn = { onPowerOnStation(station) },
                                onPowerOff = { onPowerOffStation(station) },
                                onCheckout = { onOpenCheckout(station) }
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(bottom = 104.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(filteredStations, key = { it.id }) { station ->
                            HeroStationCard(
                                station = station,
                                nowEpochMs = nowEpochMs,
                                roundingStepDa = profile.roundingStepDa,
                                pingStatus = pingStatuses[station.id],
                                onStart = { onStartStationSession(station) },
                                onEdit = { onEditStation(station) },
                                onOpenBar = { onOpenBarOrder(station) },
                                onOpenMonitor = { onOpenScreenMonitor(station) },
                                onPowerOn = { onPowerOnStation(station) },
                                onPowerOff = { onPowerOffStation(station) },
                                onTogglePause = { onTogglePause(station) },
                                onTransfer = { onOpenTransfer(station) },
                                onCheckout = { onOpenCheckout(station) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroStationCard(
    station: GamingStation,
    nowEpochMs: Long,
    roundingStepDa: Long,
    pingStatus: PingStatus?,
    onStart: () -> Unit,
    onEdit: () -> Unit,
    onOpenBar: () -> Unit,
    onOpenMonitor: () -> Unit,
    onPowerOn: () -> Unit,
    onPowerOff: () -> Unit,
    onTogglePause: () -> Unit,
    onTransfer: () -> Unit,
    onCheckout: () -> Unit
) {
    val strings = LocalAppStrings.current
    val status = station.statusEnum
    val isRunning = status == StationStatus.ACTIVE || status == StationStatus.PAUSED
    val elapsedMs = station.effectiveElapsedMs(nowEpochMs)
    val playCostDa = station.calculatePlayCostDa(nowEpochMs, roundingStepDa)
    val totalCostDa = playCostDa + station.barTotalDa
    val durationMin = station.calculateDurationMinutes(nowEpochMs)

    val borderColor = when (status) {
        StationStatus.ACTIVE -> EmeraldActive.copy(alpha = 0.7f)
        StationStatus.PAUSED -> AmberPause.copy(alpha = 0.75f)
        StationStatus.AVAILABLE -> SurfaceBorder
    }

    val platformAccent = when (station.platformEnum) {
        ConsolePlatform.PS5 -> PlatformPs5Blue
        ConsolePlatform.PS4 -> PlatformPs4Indigo
        ConsolePlatform.XBOX -> PlatformXboxGreen
    }

    val backdropRes = if (station.platformEnum == ConsolePlatform.XBOX) {
        R.drawable.img_backdrop_xbox_1796492787681
    } else {
        R.drawable.img_backdrop_ps5_1796492786470
    }

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = SurfaceCard,
        border = BorderStroke(1.2.dp, borderColor),
        shadowElevation = 8.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("station_card_${station.id}")
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Subtle gaming lounge backdrop artwork matching the screenshot's card atmosphere
            Image(
                painter = painterResource(id = backdropRes),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = if (isRunning) 0.34f else 0.18f,
                modifier = Modifier.matchParentSize()
            )
            // Deep gradient overlay for razor-sharp text legibility
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                ObsidianBackground.copy(alpha = 0.78f),
                                ObsidianBackground.copy(alpha = 0.62f),
                                ObsidianBackground.copy(alpha = 0.92f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                // Header Row: Console Icon + Name + Platform Subtitle + Status Pill + Settings
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ObsidianElevated.copy(alpha = 0.9f),
                            border = BorderStroke(1.dp, platformAccent.copy(alpha = 0.5f)),
                            modifier = Modifier.size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.SportsEsports,
                                    contentDescription = station.platform,
                                    tint = NeonVioletBright,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = station.name,
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = buildString {
                                        append(station.platform)
                                        if (station.label.isNotBlank()) {
                                            append(" · ")
                                            append(station.label)
                                        }
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (pingStatus != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(if (pingStatus.reachable) EmeraldActive else CrimsonStop)
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusBadgePill(status = status)
                        IconButton(
                            onClick = onEdit,
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("station_edit_${station.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = strings.editStationTitle,
                                tint = TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (isRunning) {
                    // Game · Customer Row + Rate Pill
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${station.currentGame.ifBlank { "Session" }} · ${station.customerName.ifBlank { strings.walkInCustomer }}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = NeonPinkSoft,
                            border = BorderStroke(1.dp, NeonPink.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "${station.hourlyRateDa} ${strings.perHourSuffix}",
                                style = MaterialTheme.typography.labelSmall,
                                color = NeonPink,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Centered Glowing Live Timer Pill matching screenshot
                    val timerAccent = if (status == StationStatus.PAUSED) AmberPause else EmeraldActive
                    val timerBg = if (status == StationStatus.PAUSED) AmberPauseBg else EmeraldActiveBg

                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = timerBg.copy(alpha = 0.92f),
                            border = BorderStroke(1.5.dp, timerAccent)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Timer,
                                    contentDescription = strings.realTimeLabel,
                                    tint = timerAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "${formatElapsedHms(elapsedMs)} · $durationMin ${strings.minutesShort}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = TextPrimary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Billing Breakdown Row ("Jeux: 150 DA · Bar: 0 DA" & Pink "Total: 150 DA")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${strings.gamesLabel}: $playCostDa ${strings.currency} · ${strings.barLabel}: ${station.barTotalDa} ${strings.currency}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        Text(
                            text = "${strings.totalLabel}: $totalCostDa ${strings.currency}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = NeonPink
                        )
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // 5 Rounded Square Tactile Action Buttons matching screenshot
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StationActionButton(
                            icon = Icons.Default.AddShoppingCart,
                            contentDescription = strings.addBarOrderTitle,
                            tint = TextPrimary,
                            borderColor = SurfaceBorder.copy(alpha = 0.9f),
                            containerColor = ObsidianElevated.copy(alpha = 0.85f),
                            testTag = "station_bar_${station.id}",
                            onClick = onOpenBar
                        )
                        StationActionButton(
                            icon = Icons.Default.SportsEsports,
                            contentDescription = strings.monitorTitle,
                            tint = NeonVioletBright,
                            borderColor = NeonViolet,
                            containerColor = NeonVioletContainer.copy(alpha = 0.85f),
                            testTag = "station_monitor_${station.id}",
                            onClick = onOpenMonitor
                        )
                        StationActionButton(
                            icon = if (status == StationStatus.PAUSED) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = strings.statusPaused,
                            tint = AmberPause,
                            borderColor = AmberPause.copy(alpha = 0.85f),
                            containerColor = AmberPauseBg.copy(alpha = 0.85f),
                            testTag = "station_pause_${station.id}",
                            onClick = onTogglePause
                        )
                        StationActionButton(
                            icon = Icons.Default.SwapHoriz,
                            contentDescription = strings.transferTitle,
                            tint = TextPrimary,
                            borderColor = SurfaceBorder.copy(alpha = 0.9f),
                            containerColor = ObsidianElevated.copy(alpha = 0.85f),
                            testTag = "station_transfer_${station.id}",
                            onClick = onTransfer
                        )
                        StationActionButton(
                            icon = Icons.Default.Stop,
                            contentDescription = strings.checkoutTitle,
                            tint = CrimsonStop,
                            borderColor = CrimsonStop.copy(alpha = 0.85f),
                            containerColor = CrimsonStopBg.copy(alpha = 0.85f),
                            testTag = "station_stop_${station.id}",
                            onClick = onCheckout
                        )
                    }
                } else {
                    // Available State: Clear rate info + Start Session & Monitor/Hardware buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (station.ipAddress.isNotBlank()) {
                                "${strings.readyToPlay} · ${station.ipAddress}"
                            } else {
                                strings.readyToPlay
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        Text(
                            text = "${station.hourlyRateDa} ${strings.perHourSuffix}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelLarge,
                            color = NeonVioletBright
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onStart,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NeonViolet,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("station_start_${station.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = strings.confirmStart,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        StationActionButton(
                            icon = Icons.Default.SportsEsports,
                            contentDescription = strings.monitorTitle,
                            tint = NeonVioletBright,
                            borderColor = NeonViolet,
                            containerColor = NeonVioletContainer.copy(alpha = 0.85f),
                            testTag = "station_monitor_${station.id}",
                            onClick = onOpenMonitor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Quick Direct Hardware Control Bar on EVERY station card (Power ON / Power OFF / View Screen)
                StationQuickHardwareBar(
                    stationId = station.id,
                    onPowerOn = onPowerOn,
                    onPowerOff = onPowerOff,
                    onViewScreen = onOpenMonitor
                )
            }
        }
    }
}

@Composable
private fun StationQuickHardwareBar(
    stationId: String,
    onPowerOn: () -> Unit,
    onPowerOff: () -> Unit,
    onViewScreen: () -> Unit
) {
    val strings = LocalAppStrings.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            onClick = onPowerOn,
            shape = RoundedCornerShape(14.dp),
            color = EmeraldActiveBg.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, EmeraldActive.copy(alpha = 0.65f)),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("station_power_on_$stationId")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PowerSettingsNew,
                    contentDescription = strings.powerOn,
                    tint = EmeraldActive,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = strings.powerOn,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = EmeraldActive,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Surface(
            onClick = onPowerOff,
            shape = RoundedCornerShape(14.dp),
            color = CrimsonStopBg.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, CrimsonStop.copy(alpha = 0.65f)),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("station_power_off_$stationId")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PowerOff,
                    contentDescription = strings.powerOff,
                    tint = CrimsonStop,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = strings.powerOff,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = CrimsonStop,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Surface(
            onClick = onViewScreen,
            shape = RoundedCornerShape(14.dp),
            color = NeonVioletContainer.copy(alpha = 0.9f),
            border = BorderStroke(1.dp, NeonVioletBright.copy(alpha = 0.7f)),
            modifier = Modifier
                .weight(1.1f)
                .height(48.dp)
                .testTag("station_view_screen_$stationId")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Tv,
                    contentDescription = strings.viewScreenAction,
                    tint = NeonVioletBright,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = strings.viewScreenAction,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CompactStationCard(
    station: GamingStation,
    nowEpochMs: Long,
    roundingStepDa: Long,
    onStart: () -> Unit,
    onOpenMonitor: () -> Unit,
    onPowerOn: () -> Unit,
    onPowerOff: () -> Unit,
    onCheckout: () -> Unit
) {
    val strings = LocalAppStrings.current
    val status = station.statusEnum
    val isRunning = status != StationStatus.AVAILABLE
    val elapsed = station.effectiveElapsedMs(nowEpochMs)
    val total = station.calculatePlayCostDa(nowEpochMs, roundingStepDa) + station.barTotalDa

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = SurfaceCard,
        border = BorderStroke(
            1.2.dp,
            when (status) {
                StationStatus.ACTIVE -> EmeraldActive
                StationStatus.PAUSED -> AmberPause
                StationStatus.AVAILABLE -> SurfaceBorder
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { if (isRunning) onOpenMonitor() else onStart() }
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = station.name,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                StatusBadgePill(status = status)
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "${station.platform} · ${station.hourlyRateDa} ${strings.perHourSuffix}",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            if (isRunning) {
                Text(
                    text = formatElapsedHms(elapsed),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = if (status == StationStatus.PAUSED) AmberPause else EmeraldActive,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$total ${strings.currency}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = NeonPink,
                        fontSize = 13.sp
                    )
                    IconButton(onClick = onCheckout, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = strings.checkoutTitle,
                            tint = CrimsonStop,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else {
                Text(
                    text = strings.readyToPlay,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onPowerOn,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("compact_power_on_${station.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.PowerSettingsNew,
                        contentDescription = strings.powerOn,
                        tint = EmeraldActive,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onPowerOff,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("compact_power_off_${station.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.PowerOff,
                        contentDescription = strings.powerOff,
                        tint = CrimsonStop,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onOpenMonitor,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("compact_view_screen_${station.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Tv,
                        contentDescription = strings.viewScreenAction,
                        tint = NeonVioletBright,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun StatusBadgePill(status: StationStatus) {
    val strings = LocalAppStrings.current
    val (label, color, bg) = when (status) {
        StationStatus.ACTIVE -> Triple(strings.statusActive, EmeraldActive, EmeraldActiveBg)
        StationStatus.PAUSED -> Triple(strings.statusPaused, AmberPause, AmberPauseBg)
        StationStatus.AVAILABLE -> Triple(strings.statusAvailable, TextSecondary, ObsidianElevated)
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
        border = BorderStroke(1.dp, color.copy(alpha = 0.7f))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = color,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun StationActionButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    borderColor: Color,
    containerColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.3.dp, borderColor),
        modifier = Modifier
            .size(54.dp)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(23.dp)
            )
        }
    }
}

@Composable
private fun EmptyStationsCard(
    onAddStation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, SurfaceBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.SportsEsports,
                    contentDescription = null,
                    tint = NeonVioletBright,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = strings.emptyStationsTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = strings.emptyStationsDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(18.dp))
                Button(
                    onClick = onAddStation,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                    modifier = Modifier.testTag("empty_add_station_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.addStationTitle)
                }
            }
        }
    }
}
