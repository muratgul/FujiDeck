package com.muratgul.xt5tether.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Tune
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

private val GlassBg = Color(0xDE0A0E14)
private val GlassBorder = Color(0x2BFFFFFF)
private val AccentCyan = Color(0xFF0EA5E9)
private val AccentCyanSoft = Color(0xFF38BDF8)
private val AccentRed = Color(0xFFEF4444)
private val AccentGreen = Color(0xFF22C55E)
private val AccentAmber = Color(0xFFF59E0B)
private val MutedText = Color(0xFF94A3B8)

@Composable
fun CameraTelemetryPill(
    cameraState: CameraControlState,
    shutterAngleLabel: String? = null,
    activeLutLabel: String? = null,
    anamorphicLabel: String? = null,
    onOpenCinemaTools: (() -> Unit)? = null,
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
        anamorphicLabel != null ||
        onOpenCinemaTools != null
    if (!hasAny) return

    Surface(
        color = GlassBg,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier.border(1.dp, GlassBorder, RoundedCornerShape(999.dp))
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            if (cameraState.isRecordingVideo) {
                val mm = elapsedRecSec / 60L
                val ss = elapsedRecSec % 60L
                Surface(
                    color = Color(0x38EF4444),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.border(1.dp, Color(0x88EF4444), RoundedCornerShape(999.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(AccentRed)
                        )
                        Text(
                            text = "REC %02d:%02d".format(mm, ss),
                            color = Color(0xFFFECACA),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
            cameraState.batteryPercent?.let { pct ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.BatteryStd,
                        contentDescription = null,
                        tint = when {
                            pct <= 20 -> AccentRed
                            pct <= 40 -> AccentAmber
                            else -> AccentGreen
                        },
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "$pct%",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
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
                        if (shots != null) append("$shots")
                        if (shots != null && freeMb != null) append(" • ")
                        if (freeMb != null) {
                            if (freeMb >= 1024L) append("${"%.0f".format(freeMb / 1024.0)}G")
                            else append("${freeMb}M")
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
                    text = activeLutLabel,
                    color = Color(0xFFC084FC),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace
                )
            }
            if (anamorphicLabel != null) {
                Text(
                    text = anamorphicLabel,
                    color = AccentCyanSoft,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace
                )
            }
            if (onOpenCinemaTools != null) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(14.dp)
                        .background(GlassBorder)
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onOpenCinemaTools() }
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = "Sinema & LUT Araçları",
                        tint = AccentCyanSoft,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "LUT/Skop",
                        color = AccentCyanSoft,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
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
    onDismissTouchFocus: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (afX == null && afY == null && !touchFocusMode) return
    val bracketScale by animateFloatAsState(
        targetValue = if (afLocked) 1.0f else 1.18f,
        animationSpec = tween(durationMillis = 180),
        label = "af_scale"
    )

    Box(modifier = modifier.fillMaxSize()) {
        if (afX != null && afY != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = (afX.coerceIn(0.03f, 0.97f)) * size.width
                val cy = (afY.coerceIn(0.03f, 0.97f)) * size.height
                val half = 30.dp.toPx() * bracketScale
                val arm = 11.dp.toPx()
                val stroke = 2.2.dp.toPx()
                val color = if (afLocked) AccentGreen else AccentAmber

                // Corner brackets
                drawLine(color, Offset(cx - half, cy - half), Offset(cx - half + arm, cy - half), stroke)
                drawLine(color, Offset(cx - half, cy - half), Offset(cx - half, cy - half + arm), stroke)

                drawLine(color, Offset(cx + half, cy - half), Offset(cx + half - arm, cy - half), stroke)
                drawLine(color, Offset(cx + half, cy - half), Offset(cx + half, cy - half + arm), stroke)

                drawLine(color, Offset(cx - half, cy + half), Offset(cx - half + arm, cy + half), stroke)
                drawLine(color, Offset(cx - half, cy + half), Offset(cx - half, cy + half - arm), stroke)

                drawLine(color, Offset(cx + half, cy + half), Offset(cx + half - arm, cy + half), stroke)
                drawLine(color, Offset(cx + half, cy + half), Offset(cx + half, cy + half - arm), stroke)

                // Crisp center reticle dot
                drawCircle(color = color, radius = 2.5.dp.toPx(), center = Offset(cx, cy))
            }
        }
        if (touchFocusMode) {
            Surface(
                color = GlassBg,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 56.dp)
                    .border(1.dp, AccentCyanSoft.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "AF Dokunma Açık — Netlemek için dokunun",
                        color = Color(0xFFE0F2FE),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Surface(
                        color = Color(0x33FFFFFF),
                        shape = CircleShape,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { onDismissTouchFocus() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Kapat",
                                tint = Color.White,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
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
        // Expandable horizontal value picker
        AnimatedVisibility(
            visible = activePicker != null && selectedProp.second != null,
            enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
            exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom)
        ) {
            val (title, prop) = selectedProp
            if (prop != null) {
                Surface(
                    color = GlassBg,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, GlassBorder, RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = title.uppercase(),
                                    color = MutedText,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                )
                                Text(
                                    text = prop.currentLabel,
                                    color = AccentCyanSoft,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            Surface(
                                color = Color(0x22FFFFFF),
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clickable { activePicker = null }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Kapat",
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                        if (prop.options.isEmpty()) {
                            Text(
                                text = "Kamera bu ayar için değiştirilebilir liste sunmadı (fiziksel kadrandan ayarlayın).",
                                color = MutedText,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            )
                        } else {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                items(prop.options, key = { it.rawValue }) { opt ->
                                    val isSelected = opt.rawValue == prop.currentValue
                                    Surface(
                                        color = if (isSelected) AccentCyan else Color(0x1FFFFFFF),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .border(
                                                1.dp,
                                                if (isSelected) AccentCyanSoft else Color(0x1FFFFFFF),
                                                RoundedCornerShape(10.dp)
                                            )
                                            .clickable(enabled = prop.isWritable) {
                                                onSendCommand(CameraRemoteCommand.SetProperty(prop, opt.rawValue))
                                            }
                                    ) {
                                        Text(
                                            text = opt.label,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Main cinema exposure & trigger dock
        Surface(
            color = GlassBg,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, GlassBorder, RoundedCornerShape(18.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    cameraState.shutter?.let {
                        ExposureCell(
                            label = "SS",
                            value = it.currentLabel,
                            selected = activePicker == ActiveControlPicker.SHUTTER,
                            onClick = {
                                activePicker = if (activePicker == ActiveControlPicker.SHUTTER) null else ActiveControlPicker.SHUTTER
                            }
                        )
                    }
                    cameraState.aperture?.let {
                        ExposureCell(
                            label = "F",
                            value = it.currentLabel,
                            selected = activePicker == ActiveControlPicker.APERTURE,
                            onClick = {
                                activePicker = if (activePicker == ActiveControlPicker.APERTURE) null else ActiveControlPicker.APERTURE
                            }
                        )
                    }
                    cameraState.iso?.let {
                        ExposureCell(
                            label = "ISO",
                            value = it.currentLabel,
                            selected = activePicker == ActiveControlPicker.ISO,
                            onClick = {
                                activePicker = if (activePicker == ActiveControlPicker.ISO) null else ActiveControlPicker.ISO
                            }
                        )
                    }
                    cameraState.exposureBias?.let {
                        ExposureCell(
                            label = "EV",
                            value = it.currentLabel,
                            selected = activePicker == ActiveControlPicker.EV,
                            onClick = {
                                activePicker = if (activePicker == ActiveControlPicker.EV) null else ActiveControlPicker.EV
                            }
                        )
                    }
                    cameraState.whiteBalance?.let {
                        ExposureCell(
                            label = "WB",
                            value = it.currentLabel,
                            selected = activePicker == ActiveControlPicker.WB,
                            onClick = {
                                activePicker = if (activePicker == ActiveControlPicker.WB) null else ActiveControlPicker.WB
                            }
                        )
                    }
                    cameraState.kelvin?.let {
                        ExposureCell(
                            label = "K",
                            value = it.currentLabel,
                            selected = activePicker == ActiveControlPicker.KELVIN,
                            onClick = {
                                activePicker = if (activePicker == ActiveControlPicker.KELVIN) null else ActiveControlPicker.KELVIN
                            }
                        )
                    }
                    cameraState.filmSimulation?.let {
                        ExposureCell(
                            label = "SIM",
                            value = it.currentLabel,
                            selected = activePicker == ActiveControlPicker.FILM_SIM,
                            onClick = {
                                activePicker = if (activePicker == ActiveControlPicker.FILM_SIM) null else ActiveControlPicker.FILM_SIM
                            }
                        )
                    }

                    // Touch-to-Focus toggle pill
                    Surface(
                        color = if (touchFocusMode) AccentCyan else Color(0x1CFFFFFF),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .border(
                                1.dp,
                                if (touchFocusMode) AccentCyanSoft else Color.Transparent,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { onToggleTouchFocus() }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.CenterFocusStrong,
                                contentDescription = "Dokunarak Odakla",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                            Text("AF", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (cameraState.faceEyeAfSupported) {
                        Surface(
                            color = if (cameraState.faceEyeAfEnabled) Color(0xFF059669) else Color(0x1CFFFFFF),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.clickable {
                                onSendCommand(CameraRemoteCommand.SetFaceEyeAf(!cameraState.faceEyeAfEnabled))
                            }
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Face,
                                    contentDescription = "Yüz/Göz AF",
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text("YÜZ", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Vertical divider before hardware triggers
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(30.dp)
                        .background(GlassBorder)
                )

                // Remote Shutter Release button (tactile dual-ring)
                if (cameraState.remoteShutterSupported) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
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
                        .size(38.dp)
                        .clip(CircleShape)
                        .border(2.dp, AccentRed, CircleShape)
                        .padding(5.dp)
                        .clip(if (cameraState.isRecordingVideo) RoundedCornerShape(5.dp) else CircleShape)
                        .background(AccentRed)
                        .clickable { onSendCommand(CameraRemoteCommand.ToggleVideoRecord) }
                )
            }
        }
    }
}

@Composable
private fun ExposureCell(
    label: String,
    value: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) Color(0x330EA5E9) else Color(0x14FFFFFF),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .border(
                1.dp,
                if (selected) AccentCyanSoft else Color.Transparent,
                RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                color = if (selected) AccentCyanSoft else MutedText,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp
            )
            Text(
                text = value,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}
