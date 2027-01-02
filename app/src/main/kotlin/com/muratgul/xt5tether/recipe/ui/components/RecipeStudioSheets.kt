package com.muratgul.xt5tether.recipe.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muratgul.xt5tether.recipe.data.importer.RecipeTextParser
import com.muratgul.xt5tether.recipe.domain.model.CameraSlot
import com.muratgul.xt5tether.recipe.domain.model.RecipeFolder
import com.muratgul.xt5tether.recipe.domain.model.SlotAssignment
import com.muratgul.xt5tether.recipe.ui.theme.DarkroomColors

/**
 * Paste any FujiXWeekly / Instagram / Reddit recipe text and preview parsed fields before saving.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeTextImportSheet(
    onImportText: (rawText: String, openInEditor: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var rawText by remember { mutableStateOf("") }
    val preview = remember(rawText) {
        if (rawText.isBlank()) null else RecipeTextParser.parse(rawText).getOrNull()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DarkroomColors.Surface,
        contentColor = DarkroomColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Metinden Tarif İçe Aktar",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                TextButton(
                    onClick = {
                        clipboard.getText()?.text?.let { rawText = it }
                    }
                ) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Yapıştır")
                }
            }

            Text(
                text = "FujiXWeekly, Instagram veya notlarınızdan kopyaladığınız tarif metnini yapıştırın; X-T5 ayarları otomatik algılanır.",
                style = MaterialTheme.typography.bodySmall,
                color = DarkroomColors.TextSecondary
            )

            OutlinedTextField(
                value = rawText,
                onValueChange = { rawText = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp),
                placeholder = {
                    Text("Örn:\nReggie's Portra\nFilm Simulation: Classic Chrome\nDynamic Range: DR-Auto\nGrain Effect: Weak, Small\nWhite Balance: Auto, +2 Red & -4 Blue\nHighlight: -1\nShadow: -1...")
                }
            )

            if (preview != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = DarkroomColors.FujiGreenContainer,
                    border = BorderStroke(1.dp, DarkroomColors.FujiGreen.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Algılandı: ${preview.recipe.name} (${preview.matchedFields.size} ayar)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = DarkroomColors.FujiGreen
                        )
                        Text(
                            text = "${preview.recipe.filmSimulation.displayName} • ${preview.recipe.formattedWhiteBalance()} • ${preview.recipe.dynamicRange.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = DarkroomColors.TextPrimary
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onImportText(rawText, true)
                        onDismiss()
                    },
                    enabled = preview != null,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Düzenleyerek Aç")
                }
                Button(
                    onClick = {
                        onImportText(rawText, false)
                        onDismiss()
                    },
                    enabled = preview != null,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = DarkroomColors.FujiGreen)
                ) {
                    Text("Tariflerime Kaydet")
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * 7-Slot (C1–C7) Recipe Folders / Loadout manager sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeFoldersSheet(
    folders: List<RecipeFolder>,
    cameraSlots: Map<CameraSlot, SlotAssignment>,
    isCameraConnected: Boolean,
    isBusy: Boolean,
    onCreateFromCameraSlots: (name: String, description: String) -> Unit,
    onApplyFolder: (RecipeFolder) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newName by remember { mutableStateOf("") }
    var newDesc by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DarkroomColors.Surface,
        contentColor = DarkroomColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "C1–C7 Slot Klasörleri (Setler)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Kameranızdaki 7 özel slotu tek bir tema klasörü olarak kaydedin (örn. Sokak, Gezi, Portre) ve istediğiniz zaman tek dokunuşla geri yükleyin.",
                style = MaterialTheme.typography.bodySmall,
                color = DarkroomColors.TextSecondary
            )

            // Save current camera slots as a folder
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = DarkroomColors.SurfaceElevated,
                border = BorderStroke(1.dp, DarkroomColors.Border)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Mevcut X-T5 Slotlarından Klasör Oluştur (${cameraSlots.size}/7 dolu)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Klasör adı (örn. Sokak & Gece)") }
                    )
                    OutlinedTextField(
                        value = newDesc,
                        onValueChange = { newDesc = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Kısa not (isteğe bağlı)") }
                    )
                    Button(
                        onClick = {
                            onCreateFromCameraSlots(newName, newDesc)
                            newName = ""
                            newDesc = ""
                        },
                        enabled = cameraSlots.isNotEmpty() && newName.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = DarkroomColors.FujiGreen)
                    ) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Kameradan Klasör Kaydet")
                    }
                }
            }

            if (folders.isEmpty()) {
                Text(
                    text = "Henüz kayıtlı bir C1–C7 klasörünüz yok.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DarkroomColors.TextMuted
                )
            } else {
                folders.forEach { folder ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = DarkroomColors.SurfaceElevated,
                        border = BorderStroke(1.dp, DarkroomColors.Border)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = folder.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (folder.description.isNotBlank()) {
                                        Text(
                                            text = folder.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DarkroomColors.TextSecondary
                                        )
                                    }
                                }
                                IconButton(onClick = { onDeleteFolder(folder.id) }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Sil",
                                        tint = DarkroomColors.TextMuted
                                    )
                                }
                            }
                            Text(
                                text = folder.slots.entries.sortedBy { it.key.index }
                                    .joinToString(" • ") { "${it.key.code}: ${it.value.name}" },
                                style = MaterialTheme.typography.bodySmall,
                                color = DarkroomColors.TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Button(
                                onClick = {
                                    onApplyFolder(folder)
                                    onDismiss()
                                },
                                enabled = isCameraConnected && !isBusy,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = DarkroomColors.FujiGreen)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Tüm Seti Kameraya Yükle (${folder.filledSlotCount} Slot)")
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

