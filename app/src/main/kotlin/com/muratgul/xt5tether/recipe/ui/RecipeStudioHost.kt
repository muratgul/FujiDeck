package com.muratgul.xt5tether.recipe.ui

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.muratgul.xt5tether.recipe.data.RecipeStudioStore
import com.muratgul.xt5tether.recipe.data.RecipeStudioTab
import com.muratgul.xt5tether.recipe.domain.model.ConnectionState
import com.muratgul.xt5tether.recipe.domain.model.RecipeDiffCalculator
import com.muratgul.xt5tether.recipe.ui.components.RecipeDiffSheet
import com.muratgul.xt5tether.recipe.ui.components.RecipeFoldersSheet
import com.muratgul.xt5tether.recipe.ui.components.RecipeTextImportSheet
import com.muratgul.xt5tether.recipe.ui.components.SlotPickerBottomSheet
import com.muratgul.xt5tether.recipe.ui.screens.CameraScreen
import com.muratgul.xt5tether.recipe.ui.screens.EditorScreen
import com.muratgul.xt5tether.recipe.ui.screens.LibraryScreen
import com.muratgul.xt5tether.recipe.ui.screens.MyRecipesScreen
import com.muratgul.xt5tether.recipe.ui.share.RecipeShareCardGenerator
import com.muratgul.xt5tether.recipe.ui.theme.DarkroomColors

/**
 * Self-contained Recipe Studio host embedded cleanly inside FujiDeck.
 * Includes full Bluetooth LE C1-C7 slot read/write/backup (CameraScreen) + MyRecipes + Library + Editor.
 */
@Composable
fun RecipeStudioHost(
    activeTab: RecipeStudioTab,
    onSelectTab: (RecipeStudioTab) -> Unit,
    onRequestBlePermissions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        RecipeStudioStore.ensureInitialized(context)
    }

    val selectedTransport by RecipeStudioStore.selectedTransport.collectAsState()
    val connectionState by RecipeStudioStore.connectionState.collectAsState()
    val discoveredCameras by RecipeStudioStore.discoveredCameras.collectAsState()
    val cameraSlots by RecipeStudioStore.cameraSlots.collectAsState()
    val selectedSlot by RecipeStudioStore.selectedSlot.collectAsState()
    val protocolLogs by RecipeStudioStore.protocolLogs.collectAsState()
    val isBusy by RecipeStudioStore.isBusy.collectAsState()
    val hasBlePermissions by RecipeStudioStore.hasBlePermissions.collectAsState()
    val backups by RecipeStudioStore.backupUiModels.collectAsState()
    val userRecipes by RecipeStudioStore.userRecipes.collectAsState()
    val recipeFolders by RecipeStudioStore.recipeFolders.collectAsState()
    val editingRecipe by RecipeStudioStore.editingRecipe.collectAsState()
    val recipeAwaitingSlotPick by RecipeStudioStore.recipeAwaitingSlotPick.collectAsState()
    val pendingSlotWrite by RecipeStudioStore.pendingSlotWrite.collectAsState()

    val isCameraConnected = connectionState is ConnectionState.Connected

    var showTextImportSheet by remember { mutableStateOf(false) }
    var showFoldersSheet by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        RecipeStudioStore.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            var displayName = "Fotoğraf Tarifi"
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                }
            }
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) {
                RecipeStudioStore.importRecipeFromPhotoBytes(bytes, displayName)
            } else {
                RecipeStudioStore.showToast("Seçilen dosya okunamadı.")
            }
        }.onFailure { err ->
            RecipeStudioStore.showToast("Dosya okuma hatası: ${err.message}")
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = DarkroomColors.Background,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = DarkroomColors.SurfaceElevated,
                    contentColor = DarkroomColors.TextPrimary,
                    actionColor = DarkroomColors.FujiGreen,
                    shape = RoundedCornerShape(12.dp)
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkroomColors.Background)
                .padding(innerPadding)
        ) {
            when (activeTab) {
                RecipeStudioTab.CAMERA -> CameraScreen(
                    selectedTransport = selectedTransport,
                    connectionState = connectionState,
                    discoveredCameras = discoveredCameras,
                    cameraSlots = cameraSlots,
                    selectedSlot = selectedSlot,
                    userRecipes = userRecipes,
                    backups = backups,
                    protocolLogs = protocolLogs,
                    isBusy = isBusy,
                    hasBlePermissions = hasBlePermissions,
                    onSelectTransport = RecipeStudioStore::selectTransport,
                    onRequestBlePermissions = onRequestBlePermissions,
                    onScanCameras = RecipeStudioStore::scanCameras,
                    onConnectCamera = RecipeStudioStore::connectCamera,
                    onConnectDemo = RecipeStudioStore::connectDemoXT5,
                    onDisconnect = RecipeStudioStore::disconnectCamera,
                    onSelectSlot = RecipeStudioStore::selectSlot,
                    onRefreshSlots = RecipeStudioStore::refreshAllSlots,
                    onRequestWriteRecipeToSlot = RecipeStudioStore::writeRecipeToSlotDirect,
                    onSaveSlotToMyRecipes = RecipeStudioStore::saveCameraSlotToMyRecipes,
                    onCreateBackup = RecipeStudioStore::createCameraBackup,
                    onRestoreBackup = RecipeStudioStore::restoreCameraBackup,
                    onDeleteBackup = RecipeStudioStore::deleteCameraBackup,
                    onClearLogs = RecipeStudioStore::clearLogs,
                    onTriggerBleWifiHandoff = RecipeStudioStore::triggerBleWifiHandoff,
                    onCopyDiagnostics = RecipeStudioStore::showToast
                )

                RecipeStudioTab.MY_RECIPES -> MyRecipesScreen(
                    recipes = userRecipes,
                    isCameraConnected = isCameraConnected,
                    cameraSlots = cameraSlots,
                    onCreateNew = {
                        RecipeStudioStore.openNewRecipeEditor()
                        onSelectTab(RecipeStudioTab.EDITOR)
                    },
                    onEditRecipe = { recipe ->
                        RecipeStudioStore.openRecipeInEditor(recipe)
                        onSelectTab(RecipeStudioTab.EDITOR)
                    },
                    onDuplicateRecipe = RecipeStudioStore::duplicateRecipe,
                    onDeleteRecipe = RecipeStudioStore::deleteRecipe,
                    onToggleFavorite = RecipeStudioStore::toggleFavorite,
                    onSendToCamera = RecipeStudioStore::startPickSlotForRecipe,
                    onSendToSlot = null,
                    onExportJson = RecipeStudioStore::exportRecipeJson,
                    onImportJson = RecipeStudioStore::importRecipesFromJson,
                    folderCount = recipeFolders.size,
                    onOpenFolders = { showFoldersSheet = true },
                    onOpenTextImport = { showTextImportSheet = true },
                    onOpenPhotoImport = {
                        photoPickerLauncher.launch(arrayOf("image/jpeg", "image/*", "*/*"))
                    },
                    onShareCard = { recipe ->
                        RecipeShareCardGenerator.shareRecipeCard(context, recipe)
                            .onFailure { err ->
                                RecipeStudioStore.showToast("Kart paylaşılamadı: ${err.message}")
                            }
                    }
                )

                RecipeStudioTab.LIBRARY -> LibraryScreen(
                    libraryRecipes = RecipeStudioStore.curatedLibrary,
                    isCameraConnected = isCameraConnected,
                    onSaveToMyRecipes = RecipeStudioStore::copyLibraryRecipeToMyRecipes,
                    onSendToCamera = RecipeStudioStore::startPickSlotForRecipe,
                    onEditCopy = { recipe ->
                        RecipeStudioStore.openLibraryCopyInEditor(recipe)
                        onSelectTab(RecipeStudioTab.EDITOR)
                    }
                )

                RecipeStudioTab.EDITOR -> EditorScreen(
                    initialRecipe = editingRecipe,
                    isCameraConnected = isCameraConnected,
                    onSaveRecipe = { recipe ->
                        RecipeStudioStore.saveRecipe(recipe, alsoSendToCamera = false)
                        onSelectTab(RecipeStudioTab.MY_RECIPES)
                    },
                    onSaveAndSendToCamera = { recipe ->
                        RecipeStudioStore.saveRecipe(recipe, alsoSendToCamera = true)
                    },
                    onCancel = {
                        onSelectTab(RecipeStudioTab.MY_RECIPES)
                    }
                )
            }
        }
    }

    if (showTextImportSheet) {
        RecipeTextImportSheet(
            onImportText = { raw, openInEditor ->
                val ok = RecipeStudioStore.importRecipeFromText(raw, openInEditor)
                if (ok && openInEditor) {
                    onSelectTab(RecipeStudioTab.EDITOR)
                }
            },
            onDismiss = { showTextImportSheet = false }
        )
    }

    if (showFoldersSheet) {
        RecipeFoldersSheet(
            folders = recipeFolders,
            cameraSlots = cameraSlots,
            isCameraConnected = isCameraConnected,
            isBusy = isBusy,
            onCreateFromCameraSlots = RecipeStudioStore::saveCurrentSlotsAsFolder,
            onApplyFolder = RecipeStudioStore::applyFolderToCamera,
            onDeleteFolder = RecipeStudioStore::deleteFolderById,
            onDismiss = { showFoldersSheet = false }
        )
    }

    val awaitingRecipe = recipeAwaitingSlotPick
    if (awaitingRecipe != null) {
        SlotPickerBottomSheet(
            recipe = awaitingRecipe,
            isCameraConnected = isCameraConnected,
            cameraSlots = cameraSlots,
            onSelectSlot = { slot ->
                RecipeStudioStore.selectSlotForPendingRecipe(slot, awaitingRecipe)
            },
            onDismiss = RecipeStudioStore::dismissSlotPicker
        )
    }

    val pendingWrite = pendingSlotWrite
    if (pendingWrite != null) {
        val currentSlotRecipe = cameraSlots[pendingWrite.slot]?.recipe
        val diffs = remember(currentSlotRecipe, pendingWrite.recipe) {
            RecipeDiffCalculator.computeDiff(currentSlotRecipe, pendingWrite.recipe)
        }
        RecipeDiffSheet(
            slot = pendingWrite.slot,
            currentRecipe = currentSlotRecipe,
            targetRecipe = pendingWrite.recipe,
            diffs = diffs,
            isWriting = isBusy,
            onConfirmWrite = RecipeStudioStore::confirmPendingSlotWrite,
            onDismiss = RecipeStudioStore::dismissPendingSlotWrite
        )
    }
}
