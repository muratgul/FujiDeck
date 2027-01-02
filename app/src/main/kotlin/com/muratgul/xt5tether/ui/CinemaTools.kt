package com.muratgul.xt5tether.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt

data class CinemaMonitorConfig(
    val activeLut: Lut3D? = null,
    val lutIntensity: Float = 1f,
    val scopeMode: ScopeMode = ScopeMode.NONE,
    val anamorphicRatio: Float = 1.0f,
    val zebraIre: Int = 95,
    val peakingThreshold: Int = 48,
    val peakingColorArgb: Int = AndroidColor.argb(220, 16, 185, 129),
    val showShutterAngle: Boolean = false,
    val projectFps: Int = 24
)

fun computeShutterAngleLabel(shutterLabel: String?, projectFps: Int): String? {
    if (shutterLabel.isNullOrBlank() || shutterLabel == "AUTO" || shutterLabel == "BULB") return null
    val seconds = when {
        shutterLabel.startsWith("1/") -> {
            val denom = shutterLabel.removePrefix("1/").removeSuffix("s").toDoubleOrNull() ?: return null
            if (denom <= 0.0) return null else 1.0 / denom
        }
        shutterLabel.endsWith("s") -> shutterLabel.removeSuffix("s").toDoubleOrNull() ?: return null
        else -> return null
    }
    val angle = (seconds * projectFps * 360.0).coerceIn(1.0, 360.0)
    return String.format(Locale.US, "%.0f°", angle)
}

@Composable
fun ScopeOverlayCard(
    scopeMode: ScopeMode,
    analysis: LiveViewAnalysis,
    onCycleScope: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (scopeMode == ScopeMode.NONE) return
    Surface(
        color = Color(0xCC0B0F14),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(10.dp))
            .clickable { onCycleScope() }
    ) {
        Column(
            modifier = Modifier.padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "${scopeMode.label} (Dokun: Değiştir)",
                color = Color(0xFF94A3B8),
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
            when (scopeMode) {
                ScopeMode.HISTOGRAM -> {
                    Canvas(modifier = Modifier.size(width = 148.dp, height = 56.dp)) {
                        val bins = analysis.histogramBins
                        if (bins.isNotEmpty()) {
                            val barW = size.width / bins.size.toFloat()
                            bins.forEachIndexed { idx, value ->
                                val barH = (value.coerceIn(0f, 1f) * size.height)
                                drawRect(
                                    color = Color(0xCC38BDF8),
                                    topLeft = Offset(idx * barW, size.height - barH),
                                    size = Size((barW - 1f).coerceAtLeast(1f), barH)
                                )
                            }
                        }
                    }
                }
                ScopeMode.WAVEFORM -> {
                    analysis.waveformBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Waveform",
                            contentScale = ContentScale.FillBounds,
                            filterQuality = FilterQuality.None,
                            modifier = Modifier.size(width = 156.dp, height = 72.dp)
                        )
                    }
                }
                ScopeMode.RGB_PARADE -> {
                    analysis.paradeBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "RGB Parade",
                            contentScale = ContentScale.FillBounds,
                            filterQuality = FilterQuality.None,
                            modifier = Modifier.size(width = 168.dp, height = 72.dp)
                        )
                    }
                }
                ScopeMode.VECTORSCOPE -> {
                    analysis.vectorscopeBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Vectorscope",
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.None,
                            modifier = Modifier.size(104.dp)
                        )
                    }
                }
                ScopeMode.NONE -> Unit
            }
        }
    }
}

@Composable
fun CinemaToolsDialog(
    config: CinemaMonitorConfig,
    availableLuts: List<Lut3D>,
    lutImportNotice: String?,
    onConfigChange: (CinemaMonitorConfig) -> Unit,
    onImportCubeClick: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sinema & Monitör Araçları") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 3D LUT section
                Text("3D LUT (.cube)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ChoiceChip(
                        label = "Yok",
                        selected = config.activeLut == null,
                        onClick = { onConfigChange(config.copy(activeLut = null)) }
                    )
                    availableLuts.forEach { lut ->
                        ChoiceChip(
                            label = lut.name,
                            selected = config.activeLut?.name == lut.name,
                            onClick = { onConfigChange(config.copy(activeLut = lut)) }
                        )
                    }
                }
                OutlinedButton(
                    onClick = onImportCubeClick,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Özel .cube LUT İçe Aktar")
                }
                if (!lutImportNotice.isNullOrBlank()) {
                    Text(lutImportNotice, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                }
                if (config.activeLut != null) {
                    Text("LUT Şiddeti: %${(config.lutIntensity * 100).roundToInt()}", fontSize = 12.sp)
                    Slider(
                        value = config.lutIntensity,
                        onValueChange = { onConfigChange(config.copy(lutIntensity = it)) },
                        valueRange = 0f..1f
                    )
                }

                // Scopes section
                Text("Canlı Skop", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ScopeMode.entries.forEach { mode ->
                        ChoiceChip(
                            label = mode.label,
                            selected = config.scopeMode == mode,
                            onClick = { onConfigChange(config.copy(scopeMode = mode)) }
                        )
                    }
                }

                // Anamorphic de-squeeze
                Text("Anamorfik De-squeeze", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(1.0f to "1.0×", 1.25f to "1.25×", 1.33f to "1.33×", 1.5f to "1.5×", 1.8f to "1.8×", 2.0f to "2.0×")
                        .forEach { (ratio, label) ->
                            ChoiceChip(
                                label = label,
                                selected = config.anamorphicRatio == ratio,
                                onClick = { onConfigChange(config.copy(anamorphicRatio = ratio)) }
                            )
                        }
                }

                // Zebra IRE threshold
                Text("Zebra Eşiği: ${config.zebraIre} IRE", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                Slider(
                    value = config.zebraIre.toFloat(),
                    onValueChange = { onConfigChange(config.copy(zebraIre = it.roundToInt())) },
                    valueRange = 70f..100f
                )

                // Focus Peaking sensitivity
                Text("Focus Peaking Hassasiyeti", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(72 to "Düşük", 48 to "Orta", 28 to "Yüksek").forEach { (thr, lbl) ->
                        ChoiceChip(
                            label = lbl,
                            selected = config.peakingThreshold == thr,
                            onClick = { onConfigChange(config.copy(peakingThreshold = thr)) }
                        )
                    }
                }

                // Shutter Angle toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Shutter Angle Göster (${config.projectFps}fps)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("Enstantaneyi sinema derecesine çevirir", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = config.showShutterAngle,
                        onCheckedChange = { onConfigChange(config.copy(showShutterAngle = it)) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Tamam") }
        }
    )
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}
