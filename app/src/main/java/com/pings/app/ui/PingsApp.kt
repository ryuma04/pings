package com.pings.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pings.app.model.RecordKind
import com.pings.app.ui.components.CreateRecordSheet
import com.pings.app.ui.screens.FeedScreen
import com.pings.app.ui.screens.GuideNodeScreen
import com.pings.app.ui.screens.RelaySyncScreen
import com.pings.app.ui.screens.ResourcesScreen
import com.pings.app.ui.theme.PingsColors
import com.pings.app.ui.theme.SpaceGrotesk
import com.pings.app.ui.theme.SpaceMono
import kotlinx.coroutines.delay

@Composable
fun PingsApp(vm: PingsViewModel) {
    val records by vm.records.collectAsState()
    val matches by vm.matches.collectAsState()
    val relayLogs by vm.relayLogs.collectAsState()
    val peers by vm.peers.collectAsState()
    val transportStatus by vm.transportStatus.collectAsState()
    val banner by vm.statusBanner.collectAsState()
    val isSyncing by vm.isSyncing.collectAsState()
    val syncEndpoint by vm.syncEndpoint.collectAsState()
    val autoSync by vm.autoSync.collectAsState()
    val nodeLabel by vm.nodeLabel.collectAsState()

    var currentTab by remember { mutableStateOf(0) }
    var createSheetKind by remember { mutableStateOf<RecordKind?>(null) }

    val requiredPerms = remember {
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
                add(Manifest.permission.BLUETOOTH_ADVERTISE)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        vm.meshHub.start()
        vm.startMeshService()
    }

    LaunchedEffect(Unit) {
        vm.meshHub.start()
        permLauncher.launch(requiredPerms)
    }

    LaunchedEffect(banner) {
        if (banner != null) {
            delay(3200L)
            vm.dismissBanner()
        }
    }

    Scaffold(
        containerColor = PingsColors.Background,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PingsColors.Background)
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(PingsColors.SignalRed)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "PINGS",
                            fontFamily = SpaceGrotesk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            letterSpacing = 3.sp,
                            color = PingsColors.TextDisplay
                        )
                    }
                    Text(
                        text = "${nodeLabel.uppercase()} · +REPORT",
                        fontFamily = SpaceMono,
                        fontSize = 10.sp,
                        color = PingsColors.TextSecondary,
                        modifier = Modifier
                            .border(1.dp, PingsColors.Border, androidx.compose.foundation.shape.RoundedCornerShape(999.dp))
                            .clickable { createSheetKind = RecordKind.ADVISORY }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                if (banner != null) {
                    Text(
                        text = banner.orEmpty(),
                        fontFamily = SpaceMono,
                        fontSize = 10.sp,
                        color = PingsColors.OkGreen,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF0A1F16))
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(PingsColors.Border))
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PingsColors.Background)
                    .navigationBarsPadding()
            ) {
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(PingsColors.Border))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp, horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    listOf("FEED", "RESOURCES", "RELAY", "GUIDE").forEachIndexed { idx, label ->
                        val active = currentTab == idx
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { currentTab = idx }
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = label,
                                fontFamily = SpaceMono,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 10.sp,
                                textAlign = TextAlign.Center,
                                color = if (active) PingsColors.TextDisplay else PingsColors.TextMuted
                            )
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(if (active) PingsColors.SignalRed else Color.Transparent)
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when (currentTab) {
                0 -> FeedScreen(
                    records = records,
                    transportStatus = transportStatus,
                    peerCount = peers.size,
                    onHoldSos = { vm.triggerQuickSos() },
                    onOpenCreate = { kind -> createSheetKind = kind },
                    onStatusChange = { id, status -> vm.updateStatus(id, status) },
                    onSeedDemo = { vm.seedDemoData() },
                    onStopAlarm = { vm.stopAlarm() }
                )
                1 -> ResourcesScreen(
                    records = records,
                    matches = matches,
                    onOpenCreate = { kind -> createSheetKind = kind },
                    onStatusChange = { id, status -> vm.updateStatus(id, status) }
                )
                2 -> RelaySyncScreen(
                    records = records,
                    peers = peers,
                    logs = relayLogs,
                    transportStatus = transportStatus,
                    syncEndpoint = syncEndpoint,
                    autoSync = autoSync,
                    isSyncing = isSyncing,
                    onSyncNow = { vm.syncNow() },
                    onSaveEndpoint = { vm.saveSyncEndpoint(it) },
                    onAutoSyncChange = { vm.setAutoSync(it) },
                    onSendGossip = { vm.sendGossipNow() },
                    onSimulateMultiHop = { vm.simulateMultiHopSos() },
                    onSimulateConflict = { vm.simulateConflictMerge() },
                    onToggleHotspot = { vm.toggleHotspotPortal(it) }
                )
                else -> GuideNodeScreen(
                    nodeId = vm.identity.nodeId,
                    nodeLabel = nodeLabel,
                    transportStatus = transportStatus,
                    guides = vm.guides,
                    onSaveLabel = { vm.saveNodeLabel(it) },
                    onBleToggle = { vm.setBleEnabled(it) },
                    onUdpToggle = { vm.setUdpEnabled(it) },
                    onWifiAwareToggle = { vm.setWifiAwareEnabled(it) },
                    onRequestPermissions = { permLauncher.launch(requiredPerms) },
                    onSeedDemo = { vm.seedDemoData() },
                    onClearAll = { vm.clearAllData() }
                )
            }
        }
    }

    createSheetKind?.let { kind ->
        CreateRecordSheet(
            initialKind = kind,
            onDismiss = { createSheetKind = null },
            onSubmit = { k, cat, title, details, qty, critical ->
                vm.createRecord(k, cat, title, details, qty, critical)
                createSheetKind = null
            }
        )
    }
}
