package com.muratgul.xt5tether.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muratgul.xt5tether.ptp.CameraControlState
import com.muratgul.xt5tether.ptp.CameraPropState
import com.muratgul.xt5tether.service.CameraRemoteCommand
import kotlinx.coroutines.delay

@Composable
fun CameraTelemetryPill(
    cameraState: CameraControlState,
    shutterAngleLabel: String? = null,
    activeLutLabel: String? = null,
    anamorphicLabel: String? = null,
    modifier: Modifier = Modifier
) {
    var elapsedRecSec by remember(cameraState.isRecordingVideo, cameraState.recordingStartedAtMs) {
        mutableLongStateOf(0L)
    }
    LaunchedEffect(cameraState.isRecordingVideo, cameraState.recordingStartedAtMs) {
        val started = cameraState.recordingStartedAtMs
        if (!cameraState.isRecordingVideo || started == null) {
            elapsedRecSec = 0L
            return@LaunchedEffect
        }
        while (true) {
            elapsedRecSec = ((System.currentTimeMillis() - started) / 1000L).coerceAtLeast(0L)
            delay(500L)
        }
    }

    val hasAny = cameraState.batteryPercent != null ||
        cameraState.remainingShots != null ||
        cameraState.freeSpaceMb != null ||
        cameraState.isRecordingVideo ||
        shutterAngleLabel != null ||
        activeLutLabel != null ||
        anamorphicLabel != null
    if (!hasAny) return

    Surface(
        color = Color(0xC80B0F14),
        shape = RoundedCornerShape(999.dp),
        modifier = modifier.border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(999.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (cameraState.isRecordingVideo) {
                val mm = elapsedRecSec / 60L
                val ss = elapsedRecSec % 60L
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFEF4444))
                    )
                    Text(
                        text = "REC %02d:%02d".format(mm, ss),
                        color = Color(0xFFFCA5A5),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            cameraState.batteryPercent?.let { pct ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.BatteryStd,
                        contentDescription = null,
                        tint = if (pct <= 20) Color(0xFFEF4444) else Color(0xFF4ADE80),
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "$pct%",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            val shots = cameraState.remainingShots
            val freeMb = cameraState.freeSpaceMb
            if (shots != null || freeMb != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SdStorage,
                        contentDescription = null,
                        tint = Color(0xFF93C5FD),
                        modifier = Modifier.size(13.dp)
                    )
                    val label = buildString {
                        if (shots != null) append("${shots} kare")
                        if (shots != null && freeMb != null) append(" • ")
                        if (freeMb != null) {
                            if (freeMb >= 1024L) append("${"%.1f".format(freeMb / 1024.0)}GB")
                            else append("${freeMb}MB")
                        }
                    }
                    Text(
                        text = label,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            if (shutterAngleLabel != null) {
                Text(
                    text = shutterAngleLabel,
                    color = Color(0xFFFDE047),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace
                )
            }
            if (activeLutLabel != null) {
                Text(
                    text = "LUT:$activeLutLabel",
                    color = Color(0xFFC084FC),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace
                )
            }
            if (anamorphicLabel != null) {
                Text(
                    text = anamorphicLabel,
                    color = Color(0xFF38BDF8),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
fun AfTargetOverlay(
    afX: Float?,
    afY: Float?,
    afLocked: Boolean,
    touchFocusMode: Boolean,
    modifier: Modifier = Modifier
) {
    if (afX == null && afY == null && !touchFocusMode) return
    Box(modifier = modifier.fillMaxSize()) {
        if (afX != null && afY != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = (afX.coerceIn(0.05f, 0.95f)) * size.width
                val cy = (afY.coerceIn(0.05f, 0.95f)) * size.height
                val half = 34.dp.toPx()
                val arm = 12.dp.toPx()
                val stroke = 2.dp.toPx()
                val color = if (afLocked) Color(0xFF22C55E) else Color(0xFFF59E0B)

                // Top-left bracket
                drawLine(color, Offset(cx - half, cy - half), Offset(cx - half + arm, cy - half), stroke)
                drawLine(color, Offset(cx - half, cy - half), Offset(cx - half, cy - half + arm), stroke)
                // Top-right bracket
                drawLine(color, Offset(cx + half, cy - half), Offset(cx + half - arm, cy - half), stroke)
                drawLine(color, Offset(cx + half, cy - half), Offset(cx + half, cy - half + arm), stroke)
                // Bottom-left bracket
                drawLine(color, Offset(cx - half, cy + half), Offset(cx - half + arm, cy + half), stroke)
                drawLine(color, Offset(cx - half, cy + half), Offset(cx - half, cy + half - arm), stroke)
                // Bottom-right bracket
                drawLine(color, Offset(cx + half, cy + half), Offset(cx + half - arm, cy + half), stroke)
                drawLine(color, Offset(cx + half, cy + half), Offset(cx + half, cy + half - arm), stroke)
            }
        }
        if (touchFocusMode) {
            Surface(
                color = Color(0xCC0F172A),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 56.dp)
                    .border(1.dp, Color(0xFF38BDF8), RoundedCornerShape(999.dp))
            ) {
                Text(
                    text = "DOKUNARAK ODAKLAMA AKTİF — Ekrana dokunun",
                    color = Color(0xFF7DD3FC),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }
    }
}

private enum class ActiveControlPicker {
    SHUTTER, APERTURE, ISO, EV, WB, KELVIN, FILM_SIM
}

@Composable
fun CameraRemoteControlDock(
    cameraState: CameraControlState,
    touchFocusMode: Boolean,
    onToggleTouchFocus: () -> Unit,
    onSendCommand: (CameraRemoteCommand) -> Unit,
    modifier: Modifier = Modifier
) {
    var activePicker by remember { mutableStateOf<ActiveControlPicker?>(null) }

    val selectedProp: Pair<String, CameraPropState?> = when (activePicker) {
        ActiveControlPicker.SHUTTER -> "Enstantane" to cameraState.shutter
        ActiveControlPicker.APERTURE -> "Diyafram" to cameraState.aperture
        ActiveControlPicker.ISO -> "ISO" to cameraState.iso
        ActiveControlPicker.EV -> "Pozlama Telafisi" to cameraState.exposureBias
        ActiveControlPicker.WB -> "Beyaz Dengesi" to cameraState.whiteBalance
        ActiveControlPicker.KELVIN -> "Kelvin (K)" to cameraState.kelvin
        ActiveControlPicker.FILM_SIM -> "Film Simulation" to cameraState.filmSimulation
        null -> "" to null
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Expandable horizontal value picker for the tapped parameter
        AnimatedVisibility(visible = activePicker != null && selectedProp.second != null) {
            val (title, prop) = selectedProp
            if (prop != null) {
                Surface(
                    color = Color(0xDE0B0F14),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "$title (${prop.currentLabel})",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (prop.isWritable) "Seç" else "Salt Okunur",
                                color = Color(0xFF94A3B8),
                                fontSize = 10.sp
                            )
                        }
                        if (prop.options.isEmpty()) {
                            Text(
                                text = "Bu ayar için kamera seçenek listesi sunmadı.",
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        } else {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(prop.options, key = { it.rawValue }) { opt ->
                                    val isSelected = opt.rawValue == prop.currentValue
                                    Surface(
                                        color = if (isSelected) Color(0xFF0284C7) else Color(0x28FFFFFF),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.clickable(enabled = prop.isWritable) {
                                            onSendCommand(CameraRemoteCommand.SetProperty(prop, opt.rawValue))
                                        }
                                    ) {
                                        Text(
                                            text = opt.label,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Main compact exposure + trigger strip
        Surface(
            color = Color(0xD80B0F14),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0x2FFFFFFF), RoundedCornerShape(14.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    cameraState.shutter?.let {
                        ParamChip(
                            label = "SS",
                            value = it.currentLabel,
                            selected = activePicker == ActiveControlPicker.SHUTTER,
                            onClick = {
                                activePicker = if (activePicker == ActiveControlPicker.SHUTTER) null else ActiveControlPicker.SHUTTER
                            }
                        )
                    }
                    cameraState.aperture?.let {
                        ParamChip(
                            label = "F",
                            value = it.currentLabel,
                            selected = activePicker == ActiveControlPicker.APERTURE,
                            onClick = {
                                activePicker = if (activePicker == ActiveControlPicker.APERTURE) null else ActiveControlPicker.APERTURE
                            }
                        )
                    }
                    cameraState.iso?.let {
                        ParamChip(
                            label = "ISO",
                            value = it.currentLabel,
                            selected = activePicker == ActiveControlPicker.ISO,
                            onClick = {
                                activePicker = if (activePicker == ActiveControlPicker.ISO) null else ActiveControlPicker.ISO
                            }
                        )
                    }
                    cameraState.exposureBias?.let {
                        ParamChip(
                            label = "EV",
                            value = it.currentLabel,
                            selected = activePicker == ActiveControlPicker.EV,
                            onClick = {
                                activePicker = if (activePicker == ActiveControlPicker.EV) null else ActiveControlPicker.EV
                            }
                        )
                    }
                    cameraState.whiteBalance?.let {
                        ParamChip(
                            label = "WB",
                            value = it.currentLabel,
                            selected = activePicker == ActiveControlPicker.WB,
                            onClick = {
                                activePicker = if (activePicker == ActiveControlPicker.WB) null else ActiveControlPicker.WB
                            }
                        )
                    }
                    cameraState.kelvin?.let {
                        ParamChip(
                            label = "K",
                            value = it.currentLabel,
                            selected = activePicker == ActiveControlPicker.KELVIN,
                            onClick = {
                                activePicker = if (activePicker == ActiveControlPicker.KELVIN) null else ActiveControlPicker.KELVIN
                            }
                        )
                    }
                    cameraState.filmSimulation?.let {
                        ParamChip(
                            label = "SIM",
                            value = it.currentLabel,
                            selected = activePicker == ActiveControlPicker.FILM_SIM,
                            onClick = {
                                activePicker = if (activePicker == ActiveControlPicker.FILM_SIM) null else ActiveControlPicker.FILM_SIM
                            }
                        )
                    }

                    // Touch-to-Focus toggle
                    Surface(
                        color = if (touchFocusMode) Color(0xFF0284C7) else Color(0x22FFFFFF),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.clickable { onToggleTouchFocus() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CenterFocusStrong,
                                contentDescription = "Dokunarak Odakla",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Text("AF", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (cameraState.faceEyeAfSupported) {
                        Surface(
                            color = if (cameraState.faceEyeAfEnabled) Color(0xFF059669) else Color(0x22FFFFFF),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.clickable {
                                onSendCommand(CameraRemoteCommand.SetFaceEyeAf(!cameraState.faceEyeAfEnabled))
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Face,
                                    contentDescription = "Yüz/Göz AF",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text("Yüz", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                // Remote Shutter Release button
                if (cameraState.remoteShutterSupported) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .border(2.dp, Color.White, CircleShape)
                            .padding(4.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable { onSendCommand(CameraRemoteCommand.TriggerShutter) }
                    )
                }

                // Remote Video Record button
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .border(2.dp, Color(0xFFEF4444), CircleShape)
                        .padding(5.dp)
                        .clip(if (cameraState.isRecordingVideo) RoundedCornerShape(4.dp) else CircleShape)
                        .background(Color(0xFFEF4444))
                        .clickable { onSendCommand(CameraRemoteCommand.ToggleVideoRecord) }
                )
            }
        }
    }
}

@Composable
private fun ParamChip(
    label: String,
    value: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) Color(0xFF0284C7) else Color(0x22FFFFFF),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                color = if (selected) Color(0xFFE0F2FE) else Color(0xFF94A3B8),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = value,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}
