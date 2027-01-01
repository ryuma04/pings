package com.pings.app.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pings.app.model.EmergencyRecord
import com.pings.app.model.Geohash
import com.pings.app.model.PriorityClassifier
import com.pings.app.model.RecordCategory
import com.pings.app.model.RecordKind
import com.pings.app.model.RecordPriority
import com.pings.app.model.RecordStatus
import com.pings.app.model.ResourceMatch
import com.pings.app.model.SyncState
import com.pings.app.model.TransportStatus
import com.pings.app.ui.theme.PingsColors
import com.pings.app.ui.theme.SpaceGrotesk
import com.pings.app.ui.theme.SpaceMono
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StatusPill(
    label: String,
    active: Boolean,
    accent: Color = PingsColors.OkGreen
) {
    val borderColor = if (active) accent.copy(alpha = 0.7f) else PingsColors.Border
    val textColor = if (active) accent else PingsColors.TextMuted
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) accent.copy(alpha = 0.08f) else PingsColors.Surface)
            .border(1.dp, borderColor, RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(textColor)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            fontFamily = SpaceMono,
            fontSize = 9.sp,
            color = textColor,
            maxLines = 1
        )
    }
}

@Composable
fun NetworkStatusStrip(
    status: TransportStatus,
    peerCount: Int,
    pendingSyncCount: Int
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StatusPill("BLE", status.bleActive)
        StatusPill("UDP", status.udpActive)
        if (status.wifiAwareSupported) {
            StatusPill("NAN", status.wifiAwareActive)
        }
        StatusPill(
            label = if (status.isOnline) "ONLINE" else "OFFLINE",
            active = status.isOnline,
            accent = if (status.isOnline) PingsColors.OkGreen else PingsColors.WarnAmber
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = "${peerCount}P · ${pendingSyncCount}Q",
            fontFamily = SpaceMono,
            fontSize = 10.sp,
            color = PingsColors.TextSecondary
        )
    }
}

@Composable
fun TagChip(text: String, color: Color = PingsColors.TextSecondary, border: Color = PingsColors.Border) {
    Text(
        text = text,
        fontFamily = SpaceMono,
        fontSize = 9.sp,
        color = color,
        modifier = Modifier
            .border(1.dp, border, RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        maxLines = 1
    )
}

@Composable
fun RecordCard(
    record: EmergencyRecord,
    onAction: ((RecordStatus) -> Unit)? = null
) {
    val isCritical = record.priority == RecordPriority.CRITICAL && record.status == RecordStatus.OPEN
    val borderColor = if (isCritical) PingsColors.SignalRed else PingsColors.Border
    val bgColor = if (isCritical) PingsColors.SignalRedSoft else PingsColors.Surface

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TagChip(
                text = record.kind.label,
                color = if (isCritical) Color(0xFFFF4D54) else PingsColors.TextPrimary,
                border = if (isCritical) PingsColors.SignalRed else PingsColors.Border
            )
            TagChip(record.category.label.uppercase())
            TagChip(
                text = "${record.status.label} v${record.version}",
                color = when (record.status) {
                    RecordStatus.FULFILLED -> PingsColors.OkGreen
                    RecordStatus.CLAIMED -> PingsColors.WarnAmber
                    else -> PingsColors.TextSecondary
                }
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = when (record.syncState) {
                    SyncState.SYNCED -> "SYNCED"
                    SyncState.RELAYED -> "RELAYED"
                    SyncState.LOCAL_ONLY -> "PENDING"
                },
                fontFamily = SpaceMono,
                fontSize = 9.sp,
                color = if (record.syncState == SyncState.SYNCED) PingsColors.OkGreen else PingsColors.TextMuted
            )
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = record.title,
            fontFamily = SpaceGrotesk,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            color = PingsColors.TextDisplay
        )

        if (record.details.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = record.details,
                fontFamily = SpaceGrotesk,
                fontSize = 13.sp,
                color = PingsColors.TextSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val qtyPrefix = if (record.quantity.isNotBlank()) "${record.quantity} · " else ""
            val batPart = if (record.batteryPct in 0..100) " · ${record.batteryPct}%" else ""
            Text(
                text = "$qtyPrefix${record.originLabel}$batPart",
                fontFamily = SpaceMono,
                fontSize = 10.sp,
                color = PingsColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${record.hopCount}H · ${formatTime(record.updatedAt)}",
                fontFamily = SpaceMono,
                fontSize = 10.sp,
                color = PingsColors.TextMuted
            )
        }

        if (record.claimedByLabel != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "CLAIMED BY ${record.claimedByLabel.uppercase()}",
                fontFamily = SpaceMono,
                fontSize = 9.sp,
                color = PingsColors.WarnAmber
            )
        }

        if (onAction != null && !record.status.isTerminal) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (record.status == RecordStatus.OPEN) {
                    OutlinedButton(
                        onClick = { onAction(RecordStatus.CLAIMED) },
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("CLAIM", fontFamily = SpaceMono, fontSize = 10.sp, color = PingsColors.TextPrimary)
                    }
                }
                OutlinedButton(
                    onClick = { onAction(RecordStatus.FULFILLED) },
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text(
                        if (record.kind == RecordKind.SOS) "RESOLVE" else "FULFILLED",
                        fontFamily = SpaceMono,
                        fontSize = 10.sp,
                        color = PingsColors.OkGreen
                    )
                }
            }
        }
    }
}

@Composable
fun MatchCard(
    match: ResourceMatch,
    onClaimPair: () -> Unit,
    onFulfillPair: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(PingsColors.Surface)
            .border(1.dp, PingsColors.OkGreen.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TagChip(
                text = "MATCH · ${match.need.category.label.uppercase()}",
                color = PingsColors.OkGreen,
                border = PingsColors.OkGreen.copy(alpha = 0.6f)
            )
            Text(
                text = "${Geohash.formatDistance(match.distanceMeters)} · ${match.score}% FIT",
                fontFamily = SpaceMono,
                fontSize = 10.sp,
                color = PingsColors.OkGreen
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "NEED: ${match.need.title}",
            fontFamily = SpaceGrotesk,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            color = PingsColors.TextDisplay
        )
        Text(
            text = "${match.need.quantity.ifBlank { "Unspecified" }} · ${match.need.originLabel}",
            fontFamily = SpaceMono,
            fontSize = 10.sp,
            color = PingsColors.TextSecondary
        )
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(PingsColors.Border)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "OFFER: ${match.offer.title}",
            fontFamily = SpaceGrotesk,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            color = PingsColors.TextPrimary
        )
        Text(
            text = "${match.offer.quantity.ifBlank { "Available" }} · ${match.offer.originLabel}",
            fontFamily = SpaceMono,
            fontSize = 10.sp,
            color = PingsColors.TextSecondary
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onClaimPair,
                colors = ButtonDefaults.buttonColors(containerColor = PingsColors.TextPrimary, contentColor = Color.Black),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.weight(1f).height(36.dp)
            ) {
                Text("CLAIM PAIR", fontFamily = SpaceMono, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onFulfillPair,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.weight(1f).height(36.dp)
            ) {
                Text("MARK HANDED", fontFamily = SpaceMono, fontSize = 10.sp, color = PingsColors.OkGreen)
            }
        }
    }
}

/** Guarded 3-second hold-to-SOS circular control with progress ring. */
@Composable
fun SosHoldButton(onTriggered: () -> Unit) {
    var holding by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    val animProgress by animateFloatAsState(targetValue = progress, label = "sosRing")

    LaunchedEffect(holding) {
        if (holding) {
            val steps = 30
            for (i in 1..steps) {
                delay(80L)
                if (!holding) break
                progress = i / steps.toFloat()
            }
            if (holding && progress >= 0.99f) {
                holding = false
                progress = 0f
                onTriggered()
            }
        } else {
            progress = 0f
        }
    }

    Box(
        modifier = Modifier
            .size(84.dp)
            .clip(CircleShape)
            .background(PingsColors.SignalRedSoft)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        holding = true
                        tryAwaitRelease()
                        holding = false
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(80.dp)) {
            drawArc(
                color = PingsColors.SignalRed.copy(alpha = 0.25f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = 6.dp.toPx())
            )
            drawArc(
                color = PingsColors.SignalRed,
                startAngle = -90f,
                sweepAngle = 360f * animProgress,
                useCenter = false,
                style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "SOS",
                fontFamily = SpaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = PingsColors.SignalRed
            )
            Text(
                text = if (holding) "HOLD..." else "HOLD 2.4S",
                fontFamily = SpaceMono,
                fontSize = 7.sp,
                color = PingsColors.TextPrimary
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreateRecordSheet(
    initialKind: RecordKind,
    onDismiss: () -> Unit,
    onSubmit: (RecordKind, RecordCategory, String, String, String, Boolean) -> Unit
) {
    var kind by remember { mutableStateOf(initialKind) }
    val categories = when (kind) {
        RecordKind.SOS -> RecordCategory.sosCategories
        RecordKind.RESOURCE_NEED, RecordKind.RESOURCE_OFFER -> RecordCategory.resourceCategories
        RecordKind.ADVISORY -> RecordCategory.advisoryCategories
    }
    var category by remember(kind) { mutableStateOf(categories.first()) }
    var title by remember { mutableStateOf("") }
    var details by remember { mutableStateOf("") }
    var quantity by remember { mutableStateOf("") }
    var manualCritical by remember { mutableStateOf(kind == RecordKind.SOS) }

    val autoCritical = PriorityClassifier.classify("$title $details", kind, category, manualCritical) ==
        com.pings.app.model.RecordPriority.CRITICAL

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = PingsColors.TextPrimary,
        unfocusedBorderColor = PingsColors.Border,
        focusedTextColor = PingsColors.TextDisplay,
        unfocusedTextColor = PingsColors.TextDisplay,
        focusedContainerColor = PingsColors.Background,
        unfocusedContainerColor = PingsColors.Background
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = PingsColors.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "BROADCAST PACKET",
                fontFamily = SpaceMono,
                fontSize = 11.sp,
                color = PingsColors.TextSecondary
            )
            Spacer(Modifier.height(10.dp))

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RecordKind.entries.forEach { k ->
                    val sel = k == kind
                    Text(
                        text = k.label,
                        fontFamily = SpaceMono,
                        fontSize = 10.sp,
                        color = if (sel) Color.Black else PingsColors.TextSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (sel) PingsColors.TextDisplay else PingsColors.SurfaceRaised)
                            .clickable { kind = k; manualCritical = k == RecordKind.SOS }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text("CATEGORY", fontFamily = SpaceMono, fontSize = 10.sp, color = PingsColors.TextMuted)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                categories.forEach { c ->
                    val sel = c == category
                    Text(
                        text = c.label.uppercase(),
                        fontFamily = SpaceMono,
                        fontSize = 10.sp,
                        color = if (sel) Color.White else PingsColors.TextSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (sel) PingsColors.SignalRed else PingsColors.SurfaceRaised)
                            .clickable { category = c }
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Short headline", fontFamily = SpaceGrotesk) },
                placeholder = { Text("e.g. Need 20L water / आग / trapped", fontFamily = SpaceGrotesk) },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            if (kind == RecordKind.RESOURCE_NEED || kind == RecordKind.RESOURCE_OFFER) {
                OutlinedTextField(
                    value = quantity,
                    onValueChange = { quantity = it },
                    label = { Text("Quantity", fontFamily = SpaceGrotesk) },
                    placeholder = { Text("e.g. 25 Liters / 2 Kits / 4 Beds", fontFamily = SpaceGrotesk) },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
            }
            OutlinedTextField(
                value = details,
                onValueChange = { details = it },
                label = { Text("Landmark / details", fontFamily = SpaceGrotesk) },
                maxLines = 3,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = if (autoCritical) "PRIORITY: CRITICAL (LOCKED)" else "Mark as Critical",
                        fontFamily = SpaceMono,
                        fontSize = 10.sp,
                        color = if (autoCritical) PingsColors.SignalRed else PingsColors.TextSecondary
                    )
                    Text(
                        text = "Auto-detects English & 9 Indian languages",
                        fontFamily = SpaceGrotesk,
                        fontSize = 11.sp,
                        color = PingsColors.TextMuted
                    )
                }
                Switch(
                    checked = autoCritical || manualCritical,
                    onCheckedChange = { manualCritical = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = PingsColors.SignalRed)
                )
            }

            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    val finalTitle = title.ifBlank { "${category.label} ${kind.label}" }
                    onSubmit(kind, category, finalTitle, details, quantity, manualCritical || autoCritical)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (autoCritical) PingsColors.SignalRed else PingsColors.TextDisplay,
                    contentColor = if (autoCritical) Color.White else Color.Black
                ),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().height(46.dp)
            ) {
                Text("TRANSMIT TO MESH", fontFamily = SpaceMono, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun QrPreviewBox(bitmap: Bitmap?, url: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(PingsColors.SurfaceRaised)
            .border(1.dp, PingsColors.Border, RoundedCornerShape(10.dp))
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Hotspot portal QR code",
                modifier = Modifier
                    .size(160.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White)
                    .padding(6.dp)
            )
            Spacer(Modifier.height(10.dp))
        }
        Text(
            text = url,
            fontFamily = SpaceMono,
            fontSize = 12.sp,
            color = PingsColors.OkGreen
        )
        Text(
            text = "Open on any phone on same hotspot to post SOS or download APK",
            fontFamily = SpaceGrotesk,
            fontSize = 11.sp,
            color = PingsColors.TextSecondary
        )
    }
}

fun formatTime(epochMs: Long): String {
    return try {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMs))
    } catch (_: Exception) {
        "--:--"
    }
}
