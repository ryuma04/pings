package com.pings.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import com.pings.app.model.GuideEntry
import com.pings.app.model.TransportStatus
import com.pings.app.ui.components.TagChip
import com.pings.app.ui.theme.PingsColors
import com.pings.app.ui.theme.SpaceGrotesk
import com.pings.app.ui.theme.SpaceMono

@Composable
fun GuideNodeScreen(
    nodeId: String,
    nodeLabel: String,
    transportStatus: TransportStatus,
    guides: List<GuideEntry>,
    onSaveLabel: (String) -> Unit,
    onBleToggle: (Boolean) -> Unit,
    onUdpToggle: (Boolean) -> Unit,
    onWifiAwareToggle: (Boolean) -> Unit,
    onRequestPermissions: () -> Unit,
    onSeedDemo: () -> Unit,
    onClearAll: () -> Unit
) {
    var labelDraft by remember(nodeLabel) { mutableStateOf(nodeLabel) }
    var expandedGuideId by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(PingsColors.Background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("NODE IDENTITY", fontFamily = SpaceMono, fontSize = 11.sp, color = PingsColors.TextSecondary)
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(PingsColors.Surface)
                    .border(1.dp, PingsColors.Border, RoundedCornerShape(10.dp))
                    .padding(14.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("ID: $nodeId", fontFamily = SpaceMono, fontSize = 12.sp, color = PingsColors.OkGreen)
                    TagChip("v1.0 MVP")
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = labelDraft,
                        onValueChange = { labelDraft = it },
                        label = { Text("Display Name", fontFamily = SpaceGrotesk) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = PingsColors.TextPrimary,
                            unfocusedBorderColor = PingsColors.Border,
                            focusedTextColor = PingsColors.TextDisplay,
                            unfocusedTextColor = PingsColors.TextDisplay
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { onSaveLabel(labelDraft) },
                        colors = ButtonDefaults.buttonColors(containerColor = PingsColors.TextDisplay, contentColor = Color.Black),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.height(50.dp)
                    ) {
                        Text("SAVE", fontFamily = SpaceMono, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            Text("RADIO TRANSPORTS", fontFamily = SpaceMono, fontSize = 11.sp, color = PingsColors.TextSecondary)
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(PingsColors.Surface)
                    .border(1.dp, PingsColors.Border, RoundedCornerShape(10.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RadioRow("BLE Multi-Hop Mesh", transportStatus.bleDetail, transportStatus.bleEnabled, onBleToggle)
                RadioRow("UDP Hotspot / LAN", transportStatus.udpDetail, transportStatus.udpEnabled, onUdpToggle)
                RadioRow(
                    "Wi-Fi Aware (NAN)",
                    transportStatus.wifiAwareDetail,
                    transportStatus.wifiAwareEnabled && transportStatus.wifiAwareSupported,
                    onWifiAwareToggle,
                    enabled = transportStatus.wifiAwareSupported
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onRequestPermissions, shape = RoundedCornerShape(6.dp), modifier = Modifier.weight(1f)) {
                        Text("CHECK PERMS", fontFamily = SpaceMono, fontSize = 10.sp, color = PingsColors.TextPrimary)
                    }
                    OutlinedButton(onClick = onSeedDemo, shape = RoundedCornerShape(6.dp), modifier = Modifier.weight(1f)) {
                        Text("LOAD DEMO", fontFamily = SpaceMono, fontSize = 10.sp, color = PingsColors.TextPrimary)
                    }
                }
                OutlinedButton(onClick = onClearAll, shape = RoundedCornerShape(6.dp), modifier = Modifier.fillMaxWidth()) {
                    Text("CLEAR LOCAL STORAGE", fontFamily = SpaceMono, fontSize = 10.sp, color = PingsColors.SignalRed)
                }
            }
        }

        item {
            Text("OFFLINE SURVIVAL GUIDES (${guides.size})", fontFamily = SpaceMono, fontSize = 11.sp, color = PingsColors.TextSecondary)
            Text("Zero ML weight — bundled JSON field checklists", fontFamily = SpaceGrotesk, fontSize = 11.sp, color = PingsColors.TextMuted)
        }

        items(guides, key = { it.id }) { guide ->
            val open = expandedGuideId == guide.id
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(PingsColors.Surface)
                    .border(1.dp, PingsColors.Border, RoundedCornerShape(10.dp))
                    .clickable { expandedGuideId = if (open) null else guide.id }
                    .padding(14.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TagChip(guide.category)
                    Text(if (open) "−" else "+", fontFamily = SpaceMono, fontSize = 16.sp, color = PingsColors.TextSecondary)
                }
                Spacer(Modifier.height(6.dp))
                Text(guide.title, fontFamily = SpaceGrotesk, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = PingsColors.TextDisplay)
                if (guide.summary.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(guide.summary, fontFamily = SpaceGrotesk, fontSize = 12.sp, color = PingsColors.TextSecondary)
                }
                AnimatedVisibility(visible = open) {
                    Column(modifier = Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        guide.steps.forEachIndexed { idx, step ->
                            Text(
                                text = "${idx + 1}. $step",
                                fontFamily = SpaceGrotesk,
                                fontSize = 12.sp,
                                color = PingsColors.TextPrimary
                            )
                        }
                        if (guide.sourceManual.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(guide.sourceManual, fontFamily = SpaceMono, fontSize = 9.sp, color = PingsColors.TextMuted)
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun RadioRow(
    title: String,
    detail: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = PingsColors.TextDisplay)
            Text(detail, fontFamily = SpaceMono, fontSize = 10.sp, color = PingsColors.TextMuted)
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(checkedTrackColor = PingsColors.OkGreen)
        )
    }
}
