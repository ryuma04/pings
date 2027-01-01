package com.pings.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pings.app.hotspot.HotspotPortalServer
import com.pings.app.model.EmergencyRecord
import com.pings.app.model.PeerInfo
import com.pings.app.model.RelayLogEntry
import com.pings.app.model.SyncState
import com.pings.app.model.TransportStatus
import com.pings.app.ui.components.QrPreviewBox
import com.pings.app.ui.components.TagChip
import com.pings.app.ui.components.formatTime
import com.pings.app.ui.theme.PingsColors
import com.pings.app.ui.theme.SpaceGrotesk
import com.pings.app.ui.theme.SpaceMono

@Composable
fun RelaySyncScreen(
    records: List<EmergencyRecord>,
    peers: List<PeerInfo>,
    logs: List<RelayLogEntry>,
    transportStatus: TransportStatus,
    syncEndpoint: String,
    autoSync: Boolean,
    isSyncing: Boolean,
    onSyncNow: () -> Unit,
    onSaveEndpoint: (String) -> Unit,
    onAutoSyncChange: (Boolean) -> Unit,
    onSendGossip: () -> Unit,
    onSimulateMultiHop: () -> Unit,
    onSimulateConflict: () -> Unit,
    onToggleHotspot: (Boolean) -> Unit
) {
    var endpointDraft by remember(syncEndpoint) { mutableStateOf(syncEndpoint) }
    val stored = records.size
    val relayed = records.count { it.hopCount > 0 }
    val pending = records.count { it.syncState != SyncState.SYNCED }
    val synced = records.count { it.syncState == SyncState.SYNCED }

    val qrBitmap = remember(transportStatus.hotspotActive, transportStatus.hotspotUrl) {
        val url = transportStatus.hotspotUrl
        if (transportStatus.hotspotActive && !url.isNullOrBlank()) {
            HotspotPortalServer.generateQrBitmap(url, 320)
        } else null
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(PingsColors.Background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("RELAY & GATEWAY SYNC", fontFamily = SpaceMono, fontSize = 11.sp, color = PingsColors.TextSecondary)
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("STORED", "$stored", Modifier.weight(1f))
                StatTile("RELAYED", "$relayed", Modifier.weight(1f))
                StatTile("PENDING", "$pending", Modifier.weight(1f), if (pending > 0) PingsColors.WarnAmber else PingsColors.TextDisplay)
                StatTile("SYNCED", "$synced", Modifier.weight(1f), PingsColors.OkGreen)
            }
        }

        // Gateway Cloud Sync card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(PingsColors.Surface)
                    .border(1.dp, PingsColors.Border, RoundedCornerShape(10.dp))
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("CLOUD GATEWAY BRIDGE", fontFamily = SpaceMono, fontSize = 10.sp, color = PingsColors.TextSecondary)
                    TagChip(
                        text = if (transportStatus.isOnline) "ONLINE" else "OFFLINE",
                        color = if (transportStatus.isOnline) PingsColors.OkGreen else PingsColors.WarnAmber
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(transportStatus.lastSyncMessage, fontFamily = SpaceGrotesk, fontSize = 12.sp, color = PingsColors.TextPrimary)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = endpointDraft,
                    onValueChange = { endpointDraft = it },
                    label = { Text("Sync Server URL", fontFamily = SpaceGrotesk) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PingsColors.TextPrimary,
                        unfocusedBorderColor = PingsColors.Border,
                        focusedTextColor = PingsColors.TextDisplay,
                        unfocusedTextColor = PingsColors.TextDisplay
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Auto-sync when online", fontFamily = SpaceGrotesk, fontSize = 13.sp, color = PingsColors.TextPrimary)
                    Switch(
                        checked = autoSync,
                        onCheckedChange = onAutoSyncChange,
                        colors = SwitchDefaults.colors(checkedTrackColor = PingsColors.OkGreen)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onSaveEndpoint(endpointDraft); onSyncNow() },
                        enabled = !isSyncing,
                        colors = ButtonDefaults.buttonColors(containerColor = PingsColors.TextDisplay, contentColor = Color.Black),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f).height(40.dp)
                    ) {
                        Text(if (isSyncing) "SYNCING..." else "SYNC NOW", fontFamily = SpaceMono, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onSendGossip,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.height(40.dp)
                    ) {
                        Text("GOSSIP", fontFamily = SpaceMono, fontSize = 10.sp, color = PingsColors.TextPrimary)
                    }
                }
            }
        }

        // Hotspot Zero-Install Web Portal card (NanoHTTPD)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(PingsColors.Surface)
                    .border(1.dp, PingsColors.Border, RoundedCornerShape(10.dp))
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("HOTSPOT WEB PORTAL", fontFamily = SpaceMono, fontSize = 10.sp, color = PingsColors.TextSecondary)
                        Text(
                            "Zero-install SOS board + APK share (NanoHTTPD)",
                            fontFamily = SpaceGrotesk,
                            fontSize = 12.sp,
                            color = PingsColors.TextPrimary
                        )
                    }
                    Switch(
                        checked = transportStatus.hotspotActive,
                        onCheckedChange = onToggleHotspot,
                        colors = SwitchDefaults.colors(checkedTrackColor = PingsColors.OkGreen)
                    )
                }
                if (transportStatus.hotspotActive && !transportStatus.hotspotUrl.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    QrPreviewBox(bitmap = qrBitmap, url = transportStatus.hotspotUrl)
                }
            }
        }

        // Demo Simulator tools for shortlisting live pitch
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(PingsColors.Surface)
                    .border(1.dp, PingsColors.Border, RoundedCornerShape(10.dp))
                    .padding(14.dp)
            ) {
                Text("DEMO SIMULATOR (1-DEVICE TEST)", fontFamily = SpaceMono, fontSize = 10.sp, color = PingsColors.TextSecondary)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onSimulateMultiHop,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f).height(38.dp)
                    ) {
                        Text("SIM 3-HOP SOS", fontFamily = SpaceMono, fontSize = 9.sp, color = PingsColors.SignalRed)
                    }
                    OutlinedButton(
                        onClick = onSimulateConflict,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f).height(38.dp)
                    ) {
                        Text("SIM CRDT MERGE", fontFamily = SpaceMono, fontSize = 9.sp, color = PingsColors.OkGreen)
                    }
                }
            }
        }

        item {
            Text("NEARBY PEERS (${peers.size})", fontFamily = SpaceMono, fontSize = 10.sp, color = PingsColors.TextSecondary)
        }
        if (peers.isEmpty()) {
            item {
                Text("No peers discovered yet. Open Pings on a second phone or run the demo simulator.", fontFamily = SpaceGrotesk, fontSize = 12.sp, color = PingsColors.TextMuted)
            }
        } else {
            items(peers.take(10), key = { it.nodeId }) { peer ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(PingsColors.Surface)
                        .border(1.dp, PingsColors.Border, RoundedCornerShape(8.dp))
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(peer.label, fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = PingsColors.TextDisplay)
                        Text(peer.nodeId, fontFamily = SpaceMono, fontSize = 10.sp, color = PingsColors.TextMuted)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        TagChip(peer.transport)
                        Text(formatTime(peer.lastSeenAt), fontFamily = SpaceMono, fontSize = 10.sp, color = PingsColors.TextMuted)
                    }
                }
            }
        }

        item {
            Text("HOP & SYNC LOG (${logs.size})", fontFamily = SpaceMono, fontSize = 10.sp, color = PingsColors.TextSecondary)
        }
        items(logs.take(30), key = { "${it.id}_${it.timestamp}" }) { entry ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, PingsColors.Border, RoundedCornerShape(6.dp))
                    .padding(10.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${entry.direction} · ${entry.transport}", fontFamily = SpaceMono, fontSize = 9.sp, color = PingsColors.OkGreen)
                    Text(formatTime(entry.timestamp), fontFamily = SpaceMono, fontSize = 9.sp, color = PingsColors.TextMuted)
                }
                Spacer(Modifier.height(2.dp))
                Text(entry.summary, fontFamily = SpaceGrotesk, fontSize = 12.sp, color = PingsColors.TextPrimary)
                Text("PATH: ${entry.hopPath}", fontFamily = SpaceMono, fontSize = 9.sp, color = PingsColors.TextMuted)
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = PingsColors.TextDisplay) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(PingsColors.Surface)
            .border(1.dp, PingsColors.Border, RoundedCornerShape(8.dp))
            .padding(10.dp)
    ) {
        Text(label, fontFamily = SpaceMono, fontSize = 8.sp, color = PingsColors.TextMuted, maxLines = 1)
        Text(value, fontFamily = SpaceMono, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = valueColor)
    }
}
