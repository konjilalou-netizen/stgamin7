package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.i18n.LocalAppStrings
import com.example.core.model.BarItem
import com.example.core.model.ConsolePlatform
import com.example.core.model.GamingStation
import com.example.core.model.StationStatus
import com.example.core.model.VenueProfile
import com.example.core.model.formatElapsedHms
import com.example.hardware.ChiakiNativeBridge
import com.example.hardware.DiscoveredConsole
import com.example.ui.theme.CrimsonStop
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.EmeraldActiveBg
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NeonPink
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.NeonVioletBright
import com.example.ui.theme.NeonVioletContainer
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddEditStationDialog(
    existing: GamingStation?,
    profile: VenueProfile,
    nextIndex: Int,
    scanningLan: Boolean,
    hasScannedLan: Boolean,
    discoveredConsoles: List<DiscoveredConsole>,
    onScanLan: () -> Unit,
    onDismiss: () -> Unit,
    onDelete: ((GamingStation) -> Unit)? = null,
    onSave: (
        name: String,
        label: String,
        platform: ConsolePlatform,
        hourlyRateDa: Long,
        ipAddress: String,
        macAddress: String,
        xboxLiveId: String,
        psnCredential: String,
        psnAccountId: String,
        rpKey: String,
        powerOnUrl: String,
        powerOffUrl: String,
        streamUrl: String
    ) -> Unit
) {
    val strings = LocalAppStrings.current
    var name by remember { mutableStateOf(existing?.name ?: "POST $nextIndex") }
    var label by remember { mutableStateOf(existing?.label ?: "Poste $nextIndex") }
    var platform by remember { mutableStateOf(existing?.platformEnum ?: ConsolePlatform.PS5) }
    var hourlyRateText by remember {
        mutableStateOf((existing?.hourlyRateDa ?: profile.defaultRateFor(platform)).toString())
    }
    var ipAddress by remember { mutableStateOf(existing?.ipAddress ?: "") }
    var macAddress by remember { mutableStateOf(existing?.macAddress ?: "") }
    var xboxLiveId by remember { mutableStateOf(existing?.xboxLiveId ?: "") }
    var psnCredential by remember { mutableStateOf(existing?.psnCredential ?: "") }
    var psnAccountId by remember { mutableStateOf(existing?.psnAccountId ?: "") }
    var rpKey by remember { mutableStateOf(existing?.rpKey ?: "") }
    var powerOnUrl by remember { mutableStateOf(existing?.powerOnUrl ?: "") }
    var powerOffUrl by remember { mutableStateOf(existing?.powerOffUrl ?: "") }
    var streamUrl by remember { mutableStateOf(existing?.streamUrl ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        titleContentColor = TextPrimary,
        textContentColor = TextPrimary,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (existing == null) strings.addStationTitle else strings.editStationTitle,
                    style = MaterialTheme.typography.titleLarge
                )
                if (existing != null && onDelete != null) {
                    IconButton(
                        onClick = {
                            onDelete(existing)
                            onDismiss()
                        },
                        modifier = Modifier.testTag("delete_station_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = strings.delete,
                            tint = CrimsonStop
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Automatic LAN Discovery Card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianElevated,
                    border = BorderStroke(1.dp, NeonViolet.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Button(
                            onClick = onScanLan,
                            enabled = !scanningLan,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NeonVioletContainer),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dialog_scan_lan_button")
                        ) {
                            if (scanningLan) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = NeonVioletBright
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(strings.scanningLan, color = TextPrimary)
                            } else {
                                Icon(Icons.Default.Radar, contentDescription = null, tint = EmeraldActive)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(strings.scanLanButton, color = TextPrimary)
                            }
                        }

                        if (discoveredConsoles.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = strings.lanDevicesFound,
                                style = MaterialTheme.typography.labelMedium,
                                color = EmeraldActive
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                discoveredConsoles.forEach { device ->
                                    FilterChip(
                                        selected = ipAddress == device.ipAddress,
                                        onClick = {
                                            ipAddress = device.ipAddress
                                            platform = device.platform
                                            if (existing == null) {
                                                hourlyRateText = profile.defaultRateFor(device.platform).toString()
                                            }
                                            if (device.platform == ConsolePlatform.XBOX && device.hostId.isNotBlank()) {
                                                xboxLiveId = device.hostId
                                            }
                                        },
                                        label = {
                                            val suffix = if (device.hostId.isNotBlank()) " (${device.hostId.take(8)})" else ""
                                            Text("${device.platform.code} · ${device.ipAddress}$suffix")
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = EmeraldActiveBg,
                                            selectedLabelColor = EmeraldActive
                                        )
                                    )
                                }
                            }
                        } else if (hasScannedLan && !scanningLan) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = strings.noLanDevicesFound,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                }

                // Platform selector chips
                Text(
                    text = strings.platformLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ConsolePlatform.entries.forEach { p ->
                        val selected = platform == p
                        FilterChip(
                            selected = selected,
                            onClick = {
                                platform = p
                                if (existing == null) {
                                    hourlyRateText = profile.defaultRateFor(p).toString()
                                }
                            },
                            label = { Text(p.code, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeonViolet,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("platform_chip_${p.code.lowercase()}")
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text(strings.stationNameLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("station_name_input")
                )

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it.take(60) },
                    label = { Text(strings.stationLabelField) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = hourlyRateText,
                    onValueChange = { hourlyRateText = it.filter(Char::isDigit).take(6) },
                    label = { Text(strings.hourlyRateLabel) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("station_rate_input")
                )

                HorizontalDivider(color = SurfaceBorder)
                Text(
                    text = strings.networkSectionTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = NeonVioletBright
                )

                OutlinedTextField(
                    value = ipAddress,
                    onValueChange = { ipAddress = it.take(64) },
                    label = { Text(strings.ipAddressLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = macAddress,
                    onValueChange = { macAddress = it.take(32) },
                    label = { Text(strings.macAddressLabel) },
                    placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (platform == ConsolePlatform.XBOX) {
                    OutlinedTextField(
                        value = xboxLiveId,
                        onValueChange = { xboxLiveId = it.take(64) },
                        label = { Text(strings.xboxLiveIdLabel) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("station_xbox_live_id_input")
                    )
                } else {
                    OutlinedTextField(
                        value = psnCredential,
                        onValueChange = { psnCredential = it.take(128) },
                        label = { Text(strings.psnCredentialLabel) },
                        supportingText = {
                            Text(
                                text = strings.psnCredentialHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("station_psn_credential_input")
                    )
                    OutlinedTextField(
                        value = psnAccountId,
                        onValueChange = { psnAccountId = it.take(64) },
                        label = { Text(strings.psnAccountIdLabel) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("station_psn_account_id_input")
                    )

                    OutlinedTextField(
                        value = rpKey,
                        onValueChange = { rpKey = it.take(64) },
                        label = { Text(strings.rpKeyLabel) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("station_rp_key_input")
                    )
                }

                // Quick Local Stream Presets (RTSP / MediaMTX WebRTC)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val host = ipAddress.ifBlank { "192.168.1.60" }
                            streamUrl = "rtsp://$host:554/stream1"
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(strings.rtspPreset, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            val host = ipAddress.ifBlank { "192.168.1.60" }
                            streamUrl = "http://$host:8889/stream"
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(strings.webStreamPreset, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }

                OutlinedTextField(
                    value = streamUrl,
                    onValueChange = { streamUrl = it.take(300) },
                    label = { Text(strings.streamUrlLabel) },
                    placeholder = { Text("rtsp://192.168.1.60:554/stream1") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("station_stream_url_input")
                )

                HorizontalDivider(color = SurfaceBorder.copy(alpha = 0.6f))
                Text(
                    text = strings.tvPlugOptionalNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )

                // Optional TV Smart Plug Presets (Shelly & Tasmota)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val host = ipAddress.ifBlank { "192.168.1.100" }
                            powerOnUrl = "http://$host/relay/0?turn=on"
                            powerOffUrl = "http://$host/relay/0?turn=off"
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(strings.shellyPreset, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            val host = ipAddress.ifBlank { "192.168.1.100" }
                            powerOnUrl = "http://$host/cm?cmnd=Power%20On"
                            powerOffUrl = "http://$host/cm?cmnd=Power%20Off"
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(strings.tasmotaPreset, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }

                OutlinedTextField(
                    value = powerOnUrl,
                    onValueChange = { powerOnUrl = it.take(300) },
                    label = { Text(strings.powerOnUrlLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = powerOffUrl,
                    onValueChange = { powerOffUrl = it.take(300) },
                    label = { Text(strings.powerOffUrlLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val rate = hourlyRateText.toLongOrNull() ?: profile.defaultRateFor(platform)
                    if (name.isNotBlank()) {
                        onSave(
                            name,
                            label,
                            platform,
                            rate,
                            ipAddress,
                            macAddress,
                            xboxLiveId,
                            psnCredential,
                            psnAccountId,
                            rpKey,
                            powerOnUrl,
                            powerOffUrl,
                            streamUrl
                        )
                        onDismiss()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                modifier = Modifier.testTag("save_station_button")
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StartSessionDialog(
    stations: List<GamingStation>,
    preselectedStation: GamingStation?,
    defaultAutoPower: Boolean,
    onDismiss: () -> Unit,
    onStart: (station: GamingStation, gameName: String, customerName: String, triggerPower: Boolean) -> Unit
) {
    val strings = LocalAppStrings.current
    val availableStations = remember(stations) {
        stations.filter { it.statusEnum == StationStatus.AVAILABLE }
    }
    var selectedStation by remember {
        mutableStateOf(preselectedStation ?: availableStations.firstOrNull())
    }
    var gameName by remember { mutableStateOf("FC 25") }
    var customerName by remember { mutableStateOf("") }
    var triggerPower by remember { mutableStateOf(defaultAutoPower) }

    val quickGames = listOf("FC 25", "eFootball", "GTA V", "Call of Duty", "Tekken 8", "Fortnite")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        titleContentColor = TextPrimary,
        textContentColor = TextPrimary,
        title = {
            Text(text = strings.startSessionTitle, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (preselectedStation == null) {
                    Text(
                        text = strings.selectStation,
                        style = MaterialTheme.typography.labelLarge,
                        color = TextSecondary
                    )
                    if (availableStations.isEmpty()) {
                        Text(
                            text = strings.noAvailableStations,
                            color = CrimsonStop,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            availableStations.forEach { st ->
                                FilterChip(
                                    selected = selectedStation?.id == st.id,
                                    onClick = { selectedStation = st },
                                    label = { Text("${st.name} (${st.platform})") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = NeonViolet,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianElevated,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "${preselectedStation.name} · ${preselectedStation.platform} · ${preselectedStation.hourlyRateDa} ${strings.perHourSuffix}",
                            style = MaterialTheme.typography.titleSmall,
                            color = NeonVioletBright,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickGames.forEach { preset ->
                        FilterChip(
                            selected = gameName.equals(preset, ignoreCase = true),
                            onClick = { gameName = preset },
                            label = { Text(preset) }
                        )
                    }
                }

                OutlinedTextField(
                    value = gameName,
                    onValueChange = { gameName = it.take(80) },
                    label = { Text(strings.gameNameLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("start_game_input")
                )

                OutlinedTextField(
                    value = customerName,
                    onValueChange = { customerName = it.take(80) },
                    label = { Text(strings.customerNameLabel) },
                    placeholder = { Text(strings.walkInCustomer) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("start_customer_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = strings.autoTriggerPower,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = triggerPower,
                        onCheckedChange = { triggerPower = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = EmeraldActive)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val target = selectedStation
                    if (target != null) {
                        onStart(target, gameName, customerName, triggerPower)
                        onDismiss()
                    }
                },
                enabled = selectedStation != null,
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldActive, contentColor = Color(0xFF042219)),
                modifier = Modifier.testTag("confirm_start_session_button")
            ) {
                Text(strings.confirmStart, fontWeight = FontWeight.Bold)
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
fun BarOrderDialog(
    station: GamingStation,
    barItems: List<BarItem>,
    onAddOrder: (BarItem, Long) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    var selectedItem by remember { mutableStateOf(barItems.firstOrNull()) }
    var quantity by remember { mutableLongStateOf(1L) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        titleContentColor = TextPrimary,
        textContentColor = TextPrimary,
        title = { Text("${strings.addBarOrderTitle} · ${station.name}") },
        text = {
            if (barItems.isEmpty()) {
                Text(strings.emptyStockHint, color = TextSecondary)
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    barItems.forEach { item ->
                        val isSelected = selectedItem?.id == item.id
                        Surface(
                            onClick = { selectedItem = item },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) NeonVioletContainer else ObsidianElevated,
                            border = BorderStroke(1.dp, if (isSelected) NeonVioletBright else SurfaceBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.localizedName(strings.isArabic),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "${strings.inStockLabel}: ${item.stockQuantity}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (item.stockQuantity <= 3L) CrimsonStop else TextSecondary
                                    )
                                }
                                Text(
                                    text = "${item.priceDa} ${strings.currency}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = NeonPink
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        IconButton(onClick = { if (quantity > 1L) quantity-- }) {
                            Icon(Icons.Default.Remove, contentDescription = "Decrease", tint = TextPrimary)
                        }
                        Text(
                            text = quantity.toString(),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 20.dp)
                        )
                        IconButton(onClick = { if (quantity < 20L) quantity++ }) {
                            Icon(Icons.Default.Add, contentDescription = "Increase", tint = TextPrimary)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (barItems.isNotEmpty()) {
                Button(
                    onClick = {
                        selectedItem?.let {
                            onAddOrder(it, quantity)
                            onDismiss()
                        }
                    },
                    enabled = selectedItem != null,
                    colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                    modifier = Modifier.testTag("confirm_bar_order_button")
                ) {
                    Text(strings.save)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.close, color = TextSecondary)
            }
        }
    )
}

@Composable
fun TransferStationDialog(
    sourceStation: GamingStation,
    allStations: List<GamingStation>,
    onTransfer: (GamingStation) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val targets = remember(allStations, sourceStation.id) {
        allStations.filter { it.id != sourceStation.id && it.statusEnum == StationStatus.AVAILABLE }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        titleContentColor = TextPrimary,
        textContentColor = TextPrimary,
        title = { Text("${strings.transferTitle} (${sourceStation.name})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(strings.transferHint, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                if (targets.isEmpty()) {
                    Text(strings.noAvailableStations, color = CrimsonStop)
                } else {
                    targets.forEach { target ->
                        Surface(
                            onClick = {
                                onTransfer(target)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = ObsidianElevated,
                            border = BorderStroke(1.dp, SurfaceBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${target.name} · ${target.platform}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "${target.hourlyRateDa} ${strings.perHourSuffix}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = NeonVioletBright
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancel, color = TextSecondary)
            }
        }
    )
}

@Composable
fun CheckoutReceiptDialog(
    station: GamingStation,
    nowEpochMs: Long,
    roundingStepDa: Long,
    defaultAutoPowerOff: Boolean,
    onConfirm: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    var autoPowerOff by remember { mutableStateOf(defaultAutoPowerOff) }

    val elapsedMs = station.effectiveElapsedMs(nowEpochMs)
    val durationMin = station.calculateDurationMinutes(nowEpochMs)
    val playCostDa = station.calculatePlayCostDa(nowEpochMs, roundingStepDa)
    val barCostDa = station.barTotalDa
    val grandTotal = playCostDa + barCostDa

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        titleContentColor = TextPrimary,
        textContentColor = TextPrimary,
        title = { Text("${strings.checkoutTitle} · ${station.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ReceiptRow(
                    label = strings.playedDurationLabel,
                    value = "${formatElapsedHms(elapsedMs)} ($durationMin ${strings.minutesShort})"
                )
                ReceiptRow(
                    label = "${strings.playFeeLabel} (${station.hourlyRateDa} ${strings.perHourSuffix})",
                    value = "$playCostDa ${strings.currency}"
                )
                ReceiptRow(
                    label = strings.barFeeLabel,
                    value = "$barCostDa ${strings.currency}"
                )

                if (station.barOrders.isNotEmpty()) {
                    Column(
                        modifier = Modifier.padding(start = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        station.barOrders.forEach { order ->
                            val itemName = if (strings.isArabic) order.nameAr else order.nameFr
                            Text(
                                text = "• ${order.quantity}× $itemName (${order.unitPriceDa * order.quantity} ${strings.currency})",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                }

                HorizontalDivider(color = SurfaceBorder)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.grandTotalLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "$grandTotal ${strings.currency}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = NeonPink
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = strings.autoPowerOffCheckout,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = autoPowerOff,
                        onCheckedChange = { autoPowerOff = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = CrimsonStop)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(autoPowerOff)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonStop, contentColor = Color.White),
                modifier = Modifier.testTag("confirm_checkout_button")
            ) {
                Text(strings.confirmCheckout, fontWeight = FontWeight.Bold)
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
private fun ReceiptRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
    }
}

@Composable
fun PlayStationPairingDialog(
    station: GamingStation,
    pairingInProgress: Boolean,
    onRegisterWithPin: (psnAccountIdBase64: String, pin8Digits: String) -> Unit,
    onSaveManualKeys: (psnAccountId: String, psnCredential: String, rpKey: String) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val nativeLoaded = ChiakiNativeBridge.isNativeLibraryLoaded
    var psnAccountId by remember(station.id) { mutableStateOf(station.psnAccountId) }
    var pin8Digits by remember(station.id) { mutableStateOf("") }
    var psnCredential by remember(station.id) { mutableStateOf(station.psnCredential) }
    var rpKey by remember(station.id) { mutableStateOf(station.rpKey) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        titleContentColor = TextPrimary,
        textContentColor = TextPrimary,
        title = {
            Text(
                text = "${strings.pairConsoleTitle} · ${station.name}",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = strings.pairingPinHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                val accountIdValid = psnAccountId.isBlank() ||
                    com.example.hardware.PsnAccountIdCodec.isValidBase64AccountId(psnAccountId)

                OutlinedTextField(
                    value = psnAccountId,
                    onValueChange = { psnAccountId = it.take(64) },
                    label = { Text(strings.psnAccountIdLabel) },
                    isError = !accountIdValid,
                    supportingText = if (!accountIdValid) {
                        { Text("Base64 (8 bytes)", color = CrimsonStop) }
                    } else null,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pairing_psn_account_id_input")
                )

                if (nativeLoaded) {
                    OutlinedTextField(
                        value = pin8Digits,
                        onValueChange = { pin8Digits = it.filter(Char::isDigit).take(8) },
                        label = { Text(strings.pairingPinLabel) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pairing_pin_input")
                    )

                    Button(
                        onClick = { onRegisterWithPin(psnAccountId, pin8Digits) },
                        enabled = !pairingInProgress &&
                            pin8Digits.length == 8 &&
                            psnAccountId.isNotBlank() &&
                            accountIdValid &&
                            station.ipAddress.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldActive, contentColor = Color(0xFF042219)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("pairing_register_pin_button")
                    ) {
                        if (pairingInProgress) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text(strings.pairConsoleAction, fontWeight = FontWeight.Bold)
                        }
                    }

                    HorizontalDivider(color = SurfaceBorder)
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianElevated,
                        border = BorderStroke(1.dp, SurfaceBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = strings.nativeEnginePendingDesc,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = psnCredential,
                    onValueChange = { psnCredential = it.take(128) },
                    label = { Text(strings.psnCredentialLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pairing_regist_key_input")
                )

                OutlinedTextField(
                    value = rpKey,
                    onValueChange = { rpKey = it.take(64) },
                    label = { Text(strings.rpKeyLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pairing_rp_key_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSaveManualKeys(psnAccountId, psnCredential, rpKey)
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                modifier = Modifier.testTag("pairing_save_keys_button")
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
