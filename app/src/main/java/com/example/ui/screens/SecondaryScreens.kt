package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.i18n.LocalAppStrings
import com.example.core.model.BarCategory
import com.example.core.model.BarItem
import com.example.core.model.GamingStation
import com.example.core.model.SessionRecord
import com.example.core.model.StationStatus
import com.example.core.model.VenueProfile
import com.example.core.model.formatElapsedHms
import com.example.ui.theme.AmberPause
import com.example.ui.theme.CrimsonStop
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.EmeraldActiveBg
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NeonPink
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.NeonVioletBright
import com.example.ui.theme.NeonVioletContainer
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private fun isToday(ts: Timestamp?): Boolean {
    if (ts == null) return true
    val calNow = Calendar.getInstance()
    val calItem = Calendar.getInstance().apply { time = ts.toDate() }
    return calNow.get(Calendar.YEAR) == calItem.get(Calendar.YEAR) &&
        calNow.get(Calendar.DAY_OF_YEAR) == calItem.get(Calendar.DAY_OF_YEAR)
}

@Composable
fun HomeDashboardScreen(
    profile: VenueProfile,
    stations: List<GamingStation>,
    sessions: List<SessionRecord>,
    nowEpochMs: Long,
    onOpenPostes: () -> Unit,
    onAddStation: () -> Unit,
    onOpenMonitor: (GamingStation) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val activeStations = stations.filter { it.statusEnum != StationStatus.AVAILABLE }
    val todaySessions = sessions.filter { isToday(it.completedAt ?: it.createdAt) }
    val todayRevenueDa = todaySessions.sumOf { it.totalCostDa }
    val liveRunningDa = activeStations.sumOf {
        it.calculatePlayCostDa(nowEpochMs, profile.roundingStepDa) + it.barTotalDa
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF190E33), ObsidianBackground))
            )
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = strings.homeWelcome,
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )
            Text(
                text = profile.venueName,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = EmeraldActiveBg,
                border = BorderStroke(1.dp, EmeraldActive.copy(alpha = 0.6f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.CloudDone, contentDescription = null, tint = EmeraldActive, modifier = Modifier.size(16.dp))
                    Text(
                        text = strings.crossPlatformBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldActive
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KpiCard(
                    label = strings.activeNowLabel,
                    value = "${activeStations.size} / ${stations.size}",
                    accent = EmeraldActive,
                    modifier = Modifier.weight(1f)
                )
                KpiCard(
                    label = strings.todayRevenueLabel,
                    value = "$todayRevenueDa ${strings.currency}",
                    accent = NeonPink,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KpiCard(
                    label = strings.runningTotalLabel,
                    value = "$liveRunningDa ${strings.currency}",
                    accent = NeonVioletBright,
                    modifier = Modifier.weight(1f)
                )
                KpiCard(
                    label = strings.completedSessionsLabel,
                    value = todaySessions.size.toString(),
                    accent = AmberPause,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Text(
                text = strings.quickActionsTitle,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onOpenPostes,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Default.SportsEsports, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.tabPostes)
                }
                OutlinedButton(
                    onClick = onAddStation,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, SurfaceBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Default.Radar, contentDescription = null, tint = EmeraldActive)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.quickAddStation, color = TextPrimary)
                }
            }
        }

        if (activeStations.isNotEmpty()) {
            item {
                Text(
                    text = strings.filterActive,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
            }
            items(activeStations, key = { it.id }) { st ->
                val elapsed = st.effectiveElapsedMs(nowEpochMs)
                val total = st.calculatePlayCostDa(nowEpochMs, profile.roundingStepDa) + st.barTotalDa
                Surface(
                    onClick = { onOpenMonitor(st) },
                    shape = RoundedCornerShape(18.dp),
                    color = SurfaceCard,
                    border = BorderStroke(1.dp, EmeraldActive.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "${st.name} · ${st.platform}",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Text(
                                text = "${st.currentGame} · ${st.customerName}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = formatElapsedHms(elapsed),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldActive
                            )
                            Text(
                                text = "$total ${strings.currency}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = NeonPink
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = value,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                color = accent
            )
        }
    }
}

@Composable
fun StockManagementScreen(
    barItems: List<BarItem>,
    onAddItem: (nameAr: String, nameFr: String, category: String, priceDa: Long, stock: Long) -> Unit,
    onAdjustStock: (BarItem, Long) -> Unit,
    onDeleteItem: (BarItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    var showAddDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBackground)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = strings.stockTitle,
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )
            Button(
                onClick = { showAddDialog = true },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                modifier = Modifier.testTag("add_bar_item_button")
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(4.dp))
                Text(strings.addProductTitle)
            }
        }
        Spacer(modifier = Modifier.height(14.dp))

        if (barItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.LocalCafe,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(strings.emptyStockHint, color = TextSecondary)
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 104.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(barItems, key = { it.id }) { item ->
                    val lowStock = item.stockQuantity <= 3L
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = SurfaceCard,
                        border = BorderStroke(
                            1.dp,
                            if (lowStock) CrimsonStop.copy(alpha = 0.6f) else SurfaceBorder
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.localizedName(strings.isArabic),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "${item.priceDa} ${strings.currency} · ${if (lowStock) strings.lowStockLabel else strings.inStockLabel}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (lowStock) CrimsonStop else NeonPink
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { onAdjustStock(item, -1L) }) {
                                    Icon(Icons.Default.Remove, contentDescription = "Minus", tint = TextPrimary)
                                }
                                Text(
                                    text = item.stockQuantity.toString(),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                IconButton(onClick = { onAdjustStock(item, 1L) }) {
                                    Icon(Icons.Default.Add, contentDescription = "Plus", tint = EmeraldActive)
                                }
                                IconButton(onClick = { onDeleteItem(item) }) {
                                    Icon(Icons.Default.Delete, contentDescription = strings.delete, tint = CrimsonStop)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddBarItemDialog(
            onDismiss = { showAddDialog = false },
            onSave = { ar, fr, cat, price, qty ->
                onAddItem(ar, fr, cat, price, qty)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun AddBarItemDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, Long, Long) -> Unit
) {
    val strings = LocalAppStrings.current
    var nameAr by remember { mutableStateOf("") }
    var nameFr by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(BarCategory.DRINK) }
    var priceText by remember { mutableStateOf("100") }
    var qtyText by remember { mutableStateOf("20") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        titleContentColor = TextPrimary,
        textContentColor = TextPrimary,
        title = { Text(strings.addProductTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nameAr,
                    onValueChange = { nameAr = it.take(60) },
                    label = { Text(strings.productNameAr) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = nameFr,
                    onValueChange = { nameFr = it.take(60) },
                    label = { Text(strings.productNameFr) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        BarCategory.DRINK to strings.categoryDrink,
                        BarCategory.SNACK to strings.categorySnack,
                        BarCategory.COFFEE to strings.categoryCoffee
                    ).forEach { (cat, label) ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeonViolet,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it.filter(Char::isDigit).take(6) },
                        label = { Text(strings.priceDaLabel) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it.filter(Char::isDigit).take(5) },
                        label = { Text(strings.stockQtyLabel) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val ar = nameAr.ifBlank { nameFr }
                    val fr = nameFr.ifBlank { nameAr }
                    if (ar.isNotBlank()) {
                        onSave(
                            ar,
                            fr,
                            category.code,
                            priceText.toLongOrNull() ?: 0L,
                            qtyText.toLongOrNull() ?: 0L
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet)
            ) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancel, color = TextSecondary)
            }
        }
    )
}

@Composable
fun ReportsScreen(
    sessions: List<SessionRecord>,
    onDeleteSession: (SessionRecord) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val todaySessions = remember(sessions) {
        sessions.filter { isToday(it.completedAt ?: it.createdAt) }
    }
    val todayTotal = todaySessions.sumOf { it.totalCostDa }
    val allTimeTotal = sessions.sumOf { it.totalCostDa }
    val playTotal = sessions.sumOf { it.playCostDa }
    val barTotal = sessions.sumOf { it.barCostDa }
    val dateFormatter = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBackground)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = strings.reportsTitle,
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard(
                    label = strings.revenueToday,
                    value = "$todayTotal ${strings.currency}",
                    accent = EmeraldActive,
                    modifier = Modifier.weight(1f)
                )
                KpiCard(
                    label = strings.revenueAllTime,
                    value = "$allTimeTotal ${strings.currency}",
                    accent = NeonPink,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard(
                    label = strings.playRevenue,
                    value = "$playTotal ${strings.currency}",
                    accent = NeonVioletBright,
                    modifier = Modifier.weight(1f)
                )
                KpiCard(
                    label = strings.barRevenue,
                    value = "$barTotal ${strings.currency}",
                    accent = AmberPause,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            Text(
                text = strings.recentSessions,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        }
        if (sessions.isEmpty()) {
            item {
                Text(strings.noSessionsYet, color = TextSecondary)
            }
        } else {
            items(sessions, key = { it.id }) { rec ->
                val ts = rec.completedAt ?: rec.createdAt ?: Timestamp.now()
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SurfaceCard,
                    border = BorderStroke(1.dp, SurfaceBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${rec.stationName} (${rec.platform}) · ${rec.gameName}",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Text(
                                text = "${rec.customerName} · ${rec.durationMinutes} ${strings.minutesShort} · ${dateFormatter.format(ts.toDate())}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                            Text(
                                text = "${strings.gamesLabel}: ${rec.playCostDa} · ${strings.barLabel}: ${rec.barCostDa} ${strings.currency}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${rec.totalCostDa} ${strings.currency}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = NeonPink
                            )
                            IconButton(onClick = { onDeleteSession(rec) }) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = strings.delete,
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminSettingsScreen(
    profile: VenueProfile,
    userEmail: String?,
    onSaveProfile: (
        venueName: String,
        language: String,
        ps5Rate: Long,
        ps4Rate: Long,
        xboxRate: Long,
        roundingStepDa: Long,
        autoPowerPlug: Boolean,
        desktopBridgeUrl: String
    ) -> Unit,
    onBuildExportJson: (String) -> String,
    onCopyNotified: (String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val strings = LocalAppStrings.current

    var venueName by remember(profile.venueName) { mutableStateOf(profile.venueName) }
    var language by remember(profile.language) { mutableStateOf(profile.language) }
    var ps5Rate by remember(profile.ps5HourlyRateDa) { mutableStateOf(profile.ps5HourlyRateDa.toString()) }
    var ps4Rate by remember(profile.ps4HourlyRateDa) { mutableStateOf(profile.ps4HourlyRateDa.toString()) }
    var xboxRate by remember(profile.xboxHourlyRateDa) { mutableStateOf(profile.xboxHourlyRateDa.toString()) }
    var roundingStep by remember(profile.roundingStepDa) { mutableStateOf(profile.roundingStepDa) }
    var autoPowerPlug by remember(profile.autoPowerPlug) { mutableStateOf(profile.autoPowerPlug) }
    var desktopBridgeUrl by remember(profile.desktopBridgeUrl) { mutableStateOf(profile.desktopBridgeUrl) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBackground)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = strings.adminTitle,
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary
        )

        // Venue Name & Language
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, SurfaceBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(strings.venueSettingsSection, style = MaterialTheme.typography.titleSmall, color = NeonVioletBright)
                OutlinedTextField(
                    value = venueName,
                    onValueChange = { venueName = it.take(80) },
                    label = { Text(strings.venueNameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(strings.languageSection, style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(
                        selected = language == "ar",
                        onClick = { language = "ar" },
                        label = { Text("العربية (RTL)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonViolet,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("admin_lang_ar")
                    )
                    FilterChip(
                        selected = language == "fr",
                        onClick = { language = "fr" },
                        label = { Text("Français (LTR)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonViolet,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("admin_lang_fr")
                    )
                }
            }
        }

        // Default Hourly Rates & Rounding
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, SurfaceBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(strings.defaultRatesSection, style = MaterialTheme.typography.titleSmall, color = NeonVioletBright)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ps5Rate,
                        onValueChange = { ps5Rate = it.filter(Char::isDigit).take(6) },
                        label = { Text("PS5") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = ps4Rate,
                        onValueChange = { ps4Rate = it.filter(Char::isDigit).take(6) },
                        label = { Text("PS4") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = xboxRate,
                        onValueChange = { xboxRate = it.filter(Char::isDigit).take(6) },
                        label = { Text("Xbox") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(strings.roundingSection, style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1L, 5L, 10L, 50L).forEach { step ->
                        FilterChip(
                            selected = roundingStep == step,
                            onClick = { roundingStep = step },
                            label = {
                                Text(if (step == 1L) strings.exactRounding else "$step ${strings.currency}")
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeonVioletContainer,
                                selectedLabelColor = TextPrimary
                            )
                        )
                    }
                }

                HorizontalDivider(color = SurfaceBorder)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.automationSection, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Text(strings.autoPowerToggleDesc, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                    Switch(
                        checked = autoPowerPlug,
                        onCheckedChange = { autoPowerPlug = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = EmeraldActive)
                    )
                }
            }
        }

        // Cross-Platform Windows / Linux / macOS Integration Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, EmeraldActive.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Devices, contentDescription = null, tint = EmeraldActive)
                    Text(
                        text = strings.crossPlatformSection,
                        style = MaterialTheme.typography.titleSmall,
                        color = EmeraldActive
                    )
                }
                Text(
                    text = strings.crossPlatformDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = desktopBridgeUrl,
                    onValueChange = { desktopBridgeUrl = it.take(300) },
                    label = { Text(strings.desktopBridgeLabel) },
                    placeholder = { Text("http://192.168.1.10:8090/api/crown-event") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        val dbId = context.getString(R.string.firestore_database_id)
                        val json = onBuildExportJson(dbId)
                        clipboard.setText(AnnotatedString(json))
                        onCopyNotified(strings.syncConfigCopied)
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, EmeraldActive.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("copy_cross_platform_config_button")
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, tint = EmeraldActive)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.copySyncConfig, color = EmeraldActive)
                }
            }
        }

        Button(
            onClick = {
                onSaveProfile(
                    venueName,
                    language,
                    ps5Rate.toLongOrNull() ?: 300L,
                    ps4Rate.toLongOrNull() ?: 200L,
                    xboxRate.toLongOrNull() ?: 250L,
                    roundingStep,
                    autoPowerPlug,
                    desktopBridgeUrl
                )
            },
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("save_admin_settings_button")
        ) {
            Text(strings.save, fontWeight = FontWeight.Bold)
        }

        // Account & Sign Out
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, SurfaceBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(strings.accountSection, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Text(
                        text = userEmail ?: "Google Account",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
                OutlinedButton(
                    onClick = onSignOut,
                    border = BorderStroke(1.dp, CrimsonStop),
                    modifier = Modifier.testTag("sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = CrimsonStop)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.signOutLabel, color = CrimsonStop)
                }
            }
        }

        Spacer(modifier = Modifier.height(92.dp))
    }
}
