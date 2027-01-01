package com.pings.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import com.pings.app.model.EmergencyRecord
import com.pings.app.model.RecordKind
import com.pings.app.model.RecordPriority
import com.pings.app.model.RecordStatus
import com.pings.app.model.SyncState
import com.pings.app.model.TransportStatus
import com.pings.app.ui.components.NetworkStatusStrip
import com.pings.app.ui.components.RecordCard
import com.pings.app.ui.components.SosHoldButton
import com.pings.app.ui.theme.PingsColors
import com.pings.app.ui.theme.SpaceGrotesk
import com.pings.app.ui.theme.SpaceMono

@Composable
fun FeedScreen(
    records: List<EmergencyRecord>,
    transportStatus: TransportStatus,
    peerCount: Int,
    onHoldSos: () -> Unit,
    onOpenCreate: (RecordKind) -> Unit,
    onStatusChange: (String, RecordStatus) -> Unit,
    onSeedDemo: () -> Unit,
    onStopAlarm: () -> Unit
) {
    var filter by remember { mutableStateOf("ALL") }
    val pendingCount = records.count { it.syncState != SyncState.SYNCED }
    val activeSos = records.firstOrNull {
        it.kind == RecordKind.SOS && it.priority == RecordPriority.CRITICAL && it.status == RecordStatus.OPEN
    }
    val filtered = remember(records, filter) {
        when (filter) {
            "SOS" -> records.filter { it.kind == RecordKind.SOS }
            "NEEDS" -> records.filter { it.kind == RecordKind.RESOURCE_NEED }
            "OFFERS" -> records.filter { it.kind == RecordKind.RESOURCE_OFFER }
            "ADVISORY" -> records.filter { it.kind == RecordKind.ADVISORY }
            else -> records
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(PingsColors.Background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            NetworkStatusStrip(transportStatus, peerCount, pendingCount)
        }

        if (activeSos != null) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(PingsColors.SignalRed)
                        .padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("ACTIVE SOS BROADCAST", fontFamily = SpaceMono, fontSize = 10.sp, color = Color.White, fontWeight = FontWeight.Bold)
                        Text(
                            "MUTE",
                            fontFamily = SpaceMono,
                            fontSize = 10.sp,
                            color = Color.White,
                            modifier = Modifier
                                .border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                                .clickable { onStopAlarm() }
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(activeSos.title, fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White)
                    Text(
                        "${activeSos.originLabel} · ${activeSos.hopCount} hop(s) · Path: ${activeSos.relayPath.joinToString(" -> ")}",
                        fontFamily = SpaceMono,
                        fontSize = 9.sp,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                }
            }
        }

        // Hero SOS & quick compose block
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(PingsColors.Surface)
                    .border(1.dp, PingsColors.Border, RoundedCornerShape(12.dp))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "${records.count { it.status == RecordStatus.OPEN }}",
                        fontFamily = SpaceMono,
                        fontWeight = FontWeight.Bold,
                        fontSize = 36.sp,
                        color = PingsColors.TextDisplay
                    )
                    Text(
                        text = "OPEN LOCAL RECORDS",
                        fontFamily = SpaceMono,
                        fontSize = 10.sp,
                        color = PingsColors.TextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onOpenCreate(RecordKind.RESOURCE_NEED) },
                            colors = ButtonDefaults.buttonColors(containerColor = PingsColors.TextDisplay, contentColor = Color.Black),
                            shape = RoundedCornerShape(6.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text("+ NEED", fontFamily = SpaceMono, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = { onOpenCreate(RecordKind.RESOURCE_OFFER) },
                            shape = RoundedCornerShape(6.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text("+ OFFER", fontFamily = SpaceMono, fontSize = 10.sp, color = PingsColors.TextPrimary)
                        }
                    }
                }
                SosHoldButton(onTriggered = onHoldSos)
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("ALL", "SOS", "NEEDS", "OFFERS", "ADV").forEach { f ->
                    val filterKey = if (f == "ADV") "ADVISORY" else f
                    val sel = filterKey == filter
                    Text(
                        text = f,
                        fontFamily = SpaceMono,
                        fontSize = 10.sp,
                        maxLines = 1,
                        softWrap = false,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        color = if (sel) Color.Black else PingsColors.TextSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (sel) PingsColors.TextDisplay else PingsColors.Surface)
                            .border(1.dp, if (sel) PingsColors.TextDisplay else PingsColors.Border, RoundedCornerShape(999.dp))
                            .clickable { filter = filterKey }
                            .padding(horizontal = 11.dp, vertical = 6.dp)
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, PingsColors.Border, RoundedCornerShape(10.dp))
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("[NO RECORDS YET]", fontFamily = SpaceMono, fontSize = 12.sp, color = PingsColors.TextSecondary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Hold SOS, post a need/offer, or load a sample disaster scenario.",
                        fontFamily = SpaceGrotesk,
                        fontSize = 12.sp,
                        color = PingsColors.TextMuted
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = onSeedDemo, shape = RoundedCornerShape(6.dp)) {
                        Text("LOAD DEMO SCENARIO", fontFamily = SpaceMono, fontSize = 10.sp, color = PingsColors.TextPrimary)
                    }
                }
            }
        } else {
            items(filtered, key = { it.recordId }) { rec ->
                RecordCard(
                    record = rec,
                    onAction = { newStatus -> onStatusChange(rec.recordId, newStatus) }
                )
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}
