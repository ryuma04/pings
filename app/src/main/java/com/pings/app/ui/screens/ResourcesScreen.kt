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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pings.app.model.EmergencyRecord
import com.pings.app.model.RecordKind
import com.pings.app.model.RecordStatus
import com.pings.app.model.ResourceMatch
import com.pings.app.ui.components.MatchCard
import com.pings.app.ui.components.RecordCard
import com.pings.app.ui.theme.PingsColors
import com.pings.app.ui.theme.SpaceGrotesk
import com.pings.app.ui.theme.SpaceMono

@Composable
fun ResourcesScreen(
    records: List<EmergencyRecord>,
    matches: List<ResourceMatch>,
    onOpenCreate: (RecordKind) -> Unit,
    onStatusChange: (String, RecordStatus) -> Unit
) {
    var tab by remember { mutableStateOf("MATCHED") }
    val needs = remember(records) { records.filter { it.kind == RecordKind.RESOURCE_NEED } }
    val offers = remember(records) { records.filter { it.kind == RecordKind.RESOURCE_OFFER } }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(PingsColors.Background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("RESOURCES", fontFamily = SpaceMono, fontSize = 11.sp, color = PingsColors.TextSecondary)
                    Text(
                        "${matches.size} auto-matched offline",
                        fontFamily = SpaceGrotesk,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 20.sp,
                        color = PingsColors.TextDisplay
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { onOpenCreate(RecordKind.RESOURCE_NEED) },
                        colors = ButtonDefaults.buttonColors(containerColor = PingsColors.TextDisplay, contentColor = Color.Black),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("+ NEED", fontFamily = SpaceMono, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { onOpenCreate(RecordKind.RESOURCE_OFFER) },
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("+ OFFER", fontFamily = SpaceMono, fontSize = 10.sp, color = PingsColors.TextPrimary)
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(PingsColors.Surface)
                    .border(1.dp, PingsColors.Border, RoundedCornerShape(8.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    "MATCHED" to "MATCH (${matches.size})",
                    "NEEDS" to "NEEDS (${needs.size})",
                    "OFFERS" to "OFFERS (${offers.size})"
                ).forEach { (key, label) ->
                    val sel = tab == key
                    Text(
                        text = label,
                        fontFamily = SpaceMono,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center,
                        color = if (sel) Color.Black else PingsColors.TextSecondary,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (sel) PingsColors.TextDisplay else Color.Transparent)
                            .clickable { tab = key }
                            .padding(vertical = 8.dp)
                    )
                }
            }
        }

        when (tab) {
            "MATCHED" -> {
                if (matches.isEmpty()) {
                    item {
                        EmptyResourceBox("No matching open NEED + OFFER pairs yet. Post a matching category offline to auto-pair.")
                    }
                } else {
                    items(matches, key = { it.matchId }) { m ->
                        MatchCard(
                            match = m,
                            onClaimPair = {
                                onStatusChange(m.need.recordId, RecordStatus.CLAIMED)
                                onStatusChange(m.offer.recordId, RecordStatus.CLAIMED)
                            },
                            onFulfillPair = {
                                onStatusChange(m.need.recordId, RecordStatus.FULFILLED)
                                onStatusChange(m.offer.recordId, RecordStatus.FULFILLED)
                            }
                        )
                    }
                }
            }
            "NEEDS" -> {
                if (needs.isEmpty()) item { EmptyResourceBox("No resource requests posted yet.") }
                else items(needs, key = { it.recordId }) { rec ->
                    RecordCard(rec) { s -> onStatusChange(rec.recordId, s) }
                }
            }
            else -> {
                if (offers.isEmpty()) item { EmptyResourceBox("No resource offers posted yet.") }
                else items(offers, key = { it.recordId }) { rec ->
                    RecordCard(rec) { s -> onStatusChange(rec.recordId, s) }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun EmptyResourceBox(message: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, PingsColors.Border, RoundedCornerShape(10.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("[EMPTY]", fontFamily = SpaceMono, fontSize = 11.sp, color = PingsColors.TextSecondary)
        Spacer(Modifier.height(6.dp))
        Text(message, fontFamily = SpaceGrotesk, fontSize = 12.sp, color = PingsColors.TextMuted, textAlign = TextAlign.Center)
    }
}
