package com.muratgul.xt5tether.recipe.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.muratgul.xt5tether.recipe.camera.CameraConnectionManager
import com.muratgul.xt5tether.recipe.data.importer.FujiPhotoExifParser
import com.muratgul.xt5tether.recipe.data.importer.RecipeTextParser
import com.muratgul.xt5tether.recipe.data.library.CuratedXT5Recipes
import com.muratgul.xt5tether.recipe.data.serialization.RecipeJsonCodec
import com.muratgul.xt5tether.recipe.domain.model.CameraSlot
import com.muratgul.xt5tether.recipe.domain.model.ConnectionState
import com.muratgul.xt5tether.recipe.domain.model.DiscoveredCamera
import com.muratgul.xt5tether.recipe.domain.model.ProtocolLogEntry
import com.muratgul.xt5tether.recipe.domain.model.Recipe
import com.muratgul.xt5tether.recipe.domain.model.RecipeFolder
import com.muratgul.xt5tether.recipe.domain.model.SlotAssignment
import com.muratgul.xt5tether.recipe.domain.model.TransportType
import com.muratgul.xt5tether.recipe.ui.screens.CameraBackupUiModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class RecipeStudioTab {
    CAMERA,
    MY_RECIPES,
    LIBRARY,
    EDITOR
}

data class PendingSlotWrite(
    val slot: CameraSlot,
    val recipe: Recipe
)

private data class StoredBackup(
    val id: String,
    val label: String,
    val cameraModel: String,
    val createdAt: Long,
    val slots: Map<CameraSlot, SlotAssignment>
)

/**
 * Process-scoped state, BLE camera slot coordinator, and atomic JSON persistence
 * for FujiDeck's integrated Recipe Studio. Completely independent of FujiDeck's Tether service.
 */
object RecipeStudioStore {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var initialized = false
    private var appContext: Context? = null
    @Volatile private var manager: CameraConnectionManager? = null

    val curatedLibrary: List<Recipe> = CuratedXT5Recipes.all

    private val _selectedTransport = MutableStateFlow(TransportType.BLUETOOTH_LE)
    val selectedTransport: StateFlow<TransportType> = _selectedTransport.asStateFlow()

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _discoveredCameras = MutableStateFlow<List<DiscoveredCamera>>(emptyList())
    val discoveredCameras: StateFlow<List<DiscoveredCamera>> = _discoveredCameras.asStateFlow()

    private val _cameraSlots = MutableStateFlow<Map<CameraSlot, SlotAssignment>>(emptyMap())
    val cameraSlots: StateFlow<Map<CameraSlot, SlotAssignment>> = _cameraSlots.asStateFlow()

    private val _selectedSlot = MutableStateFlow(CameraSlot.C1)
    val selectedSlot: StateFlow<CameraSlot> = _selectedSlot.asStateFlow()

    private val _protocolLogs = MutableStateFlow<List<ProtocolLogEntry>>(emptyList())
    val protocolLogs: StateFlow<List<ProtocolLogEntry>> = _protocolLogs.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _hasBlePermissions = MutableStateFlow(false)
    val hasBlePermissions: StateFlow<Boolean> = _hasBlePermissions.asStateFlow()

    private val _userRecipes = MutableStateFlow<List<Recipe>>(emptyList())
    val userRecipes: StateFlow<List<Recipe>> = _userRecipes.asStateFlow()

    private val _recipeFolders = MutableStateFlow<List<RecipeFolder>>(emptyList())
    val recipeFolders: StateFlow<List<RecipeFolder>> = _recipeFolders.asStateFlow()

    private val _storedBackups = MutableStateFlow<List<StoredBackup>>(emptyList())
    private val _backupUiModels = MutableStateFlow<List<CameraBackupUiModel>>(emptyList())
    val backupUiModels: StateFlow<List<CameraBackupUiModel>> = _backupUiModels.asStateFlow()

    private val _editingRecipe = MutableStateFlow<Recipe?>(null)
    val editingRecipe: StateFlow<Recipe?> = _editingRecipe.asStateFlow()

    private val _recipeAwaitingSlotPick = MutableStateFlow<Recipe?>(null)
    val recipeAwaitingSlotPick: StateFlow<Recipe?> = _recipeAwaitingSlotPick.asStateFlow()

    private val _pendingSlotWrite = MutableStateFlow<PendingSlotWrite?>(null)
    val pendingSlotWrite: StateFlow<PendingSlotWrite?> = _pendingSlotWrite.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    fun ensureInitialized(context: Context) {
        val ctx = context.applicationContext
        refreshBlePermissionState(ctx)
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            appContext = ctx
            initialized = true
            val cm = CameraConnectionManager(ctx, scope)
            manager = cm
            scope.launch { cm.selectedTransport.collect { _selectedTransport.value = it } }
            scope.launch { cm.connectionState.collect { _connectionState.value = it } }
            scope.launch { cm.discoveredCameras.collect { _discoveredCameras.value = it } }
            scope.launch { cm.cameraSlots.collect { _cameraSlots.value = it } }
            scope.launch { cm.protocolLogs.collect { _protocolLogs.value = it } }
            scope.launch { cm.isBusy.collect { _isBusy.value = it } }
            loadFromDisk(ctx)
        }
    }

    fun refreshBlePermissionState(context: Context) {
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
        _hasBlePermissions.value = granted
    }

    private fun storageDir(ctx: Context): File = File(ctx.filesDir, "recipes").apply { mkdirs() }

    private fun loadFromDisk(ctx: Context) {
        val dir = storageDir(ctx)
        val recipesFile = File(dir, "recipes.json")
        if (recipesFile.exists()) {
            RecipeJsonCodec.decodeRecipeList(recipesFile.readText()).onSuccess { loaded ->
                _userRecipes.value = loaded
            }
        } else {
            val starters = curatedLibrary.take(3).map {
                it.copy(id = UUID.randomUUID().toString(), isBuiltIn = false)
            }
            _userRecipes.value = starters
            persistRecipes(starters)
        }

        val foldersFile = File(dir, "folders.json")
        if (foldersFile.exists()) {
            RecipeJsonCodec.decodeFolderList(foldersFile.readText()).onSuccess { loaded ->
                _recipeFolders.value = loaded
            }
        }

        val backupsFile = File(dir, "backups.json")
        if (backupsFile.exists()) {
            runCatching { decodeBackups(backupsFile.readText()) }.onSuccess { list ->
                _storedBackups.value = list
                _backupUiModels.value = list.map { it.toUiModel() }
            }
        }
    }

    private fun atomicWrite(file: File, content: String) {
        scope.launch {
            runCatching {
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeText(content, Charsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.writeText(content, Charsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }

    private fun persistRecipes(list: List<Recipe>) {
        val ctx = appContext ?: return
        RecipeJsonCodec.encodeRecipeList(list).onSuccess { json ->
            atomicWrite(File(storageDir(ctx), "recipes.json"), json)
        }
    }

    private fun persistFolders(list: List<RecipeFolder>) {
        val ctx = appContext ?: return
        RecipeJsonCodec.encodeFolderList(list).onSuccess { json ->
            atomicWrite(File(storageDir(ctx), "folders.json"), json)
        }
    }

    private fun persistBackups(list: List<StoredBackup>) {
        val ctx = appContext ?: return
        runCatching { encodeBackups(list) }.onSuccess { json ->
            atomicWrite(File(storageDir(ctx), "backups.json"), json)
        }
    }

    private fun StoredBackup.toUiModel(): CameraBackupUiModel = CameraBackupUiModel(
        id = id,
        label = label,
        cameraModel = cameraModel,
        createdAt = createdAt,
        slotCount = slots.size
    )

    private fun encodeBackups(list: List<StoredBackup>): String = JSONArray().apply {
        list.forEach { b ->
            put(
                JSONObject().apply {
                    put("id", b.id)
                    put("label", b.label)
                    put("cameraModel", b.cameraModel)
                    put("createdAt", b.createdAt)
                    put("slotsJson", RecipeJsonCodec.encodeSlotAssignments(b.slots).getOrDefault("[]"))
                }
            )
        }
    }.toString(2)

    private fun decodeBackups(raw: String): List<StoredBackup> {
        val arr = JSONArray(raw.trim())
        return List(arr.length()) { i ->
            val obj = arr.getJSONObject(i)
            val slots = RecipeJsonCodec.decodeSlotAssignments(obj.optString("slotsJson", "[]"))
                .getOrDefault(emptyMap())
            StoredBackup(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                label = obj.optString("label", "Yedek"),
                cameraModel = obj.optString("cameraModel").ifBlank { obj.optString("modelName", "FUJIFILM X-T5") },
                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                slots = slots
            )
        }
    }

    fun showToast(message: String) {
        _snackbarMessages.tryEmit(message)
    }

    // --- BLE / Camera Connection Actions ---

    fun selectTransport(type: TransportType) {
        manager?.selectTransport(type)
    }

    fun selectSlot(slot: CameraSlot) {
        _selectedSlot.value = slot
    }

    fun scanCameras() {
        val cm = manager ?: return
        scope.launch {
            val found = cm.scanForCameras()
            if (found.isEmpty()) {
                showToast("Kamera bulunamadı. Makinede Bluetooth'un açık olduğundan emin olun.")
            } else {
                showToast("${found.size} cihaz bulundu.")
            }
        }
    }

    fun connectCamera(camera: DiscoveredCamera) {
        val cm = manager ?: return
        scope.launch {
            cm.connectToCamera(camera).onSuccess { info ->
                showToast("Bağlandı: ${info.modelName}")
            }.onFailure { err ->
                showToast("Bağlantı hatası: ${err.message}")
            }
        }
    }

    fun connectDemoXT5() {
        val cm = manager ?: return
        scope.launch {
            cm.connectDemoXT5().onSuccess { info ->
                showToast("Demo bağlandı: ${info.modelName}")
            }.onFailure { err ->
                showToast("Demo hatası: ${err.message}")
            }
        }
    }

    fun disconnectCamera() {
        val cm = manager ?: return
        scope.launch {
            cm.disconnect()
            showToast("Kamera bağlantısı kesildi.")
        }
    }

    fun refreshAllSlots() {
        val cm = manager ?: return
        scope.launch {
            cm.refreshAllSlots().onSuccess { slots ->
                showToast("${slots.size} slot kameradan okundu.")
            }.onFailure { err ->
                showToast("Slotlar okunamadı: ${err.message}")
            }
        }
    }

    fun writeRecipeToSlotDirect(slot: CameraSlot, recipe: Recipe) {
        val cm = manager ?: return
        scope.launch {
            cm.writeRecipeToSlot(slot, recipe).onSuccess {
                showToast("${slot.code} slotuna yazıldı: ${recipe.name}")
            }.onFailure { err ->
                showToast("${slot.code} yazılamadı: ${err.message}")
            }
        }
    }

    fun saveCameraSlotToMyRecipes(recipe: Recipe) {
        val copy = recipe.copy(
            id = UUID.randomUUID().toString(),
            isBuiltIn = false,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        val updated = listOf(copy) + _userRecipes.value
        _userRecipes.value = updated
        persistRecipes(updated)
        showToast("Tariflerime kaydedildi: ${copy.name}")
    }

    fun createCameraBackup(label: String) {
        val slots = _cameraSlots.value
        if (slots.isEmpty()) {
            showToast("Yedeklenecek slot bulunamadı. Önce kameraya bağlanıp slotları okuyun.")
            return
        }
        val model = (_connectionState.value as? ConnectionState.Connected)?.info?.modelName ?: "FUJIFILM X-T5"
        val backup = StoredBackup(
            id = UUID.randomUUID().toString(),
            label = label.trim().ifEmpty { "X-T5 Yedek" },
            cameraModel = model,
            createdAt = System.currentTimeMillis(),
            slots = slots
        )
        val updated = listOf(backup) + _storedBackups.value
        _storedBackups.value = updated
        _backupUiModels.value = updated.map { it.toUiModel() }
        persistBackups(updated)
        showToast("Yedek oluşturuldu: ${backup.label} (${slots.size} slot)")
    }

    fun restoreCameraBackup(backupId: String) {
        val cm = manager ?: return
        val backup = _storedBackups.value.firstOrNull { it.id == backupId } ?: return
        scope.launch {
            cm.restoreAllSlots(backup.slots).onSuccess { count ->
                showToast("${backup.label} geri yüklendi ($count slot).")
            }.onFailure { err ->
                showToast("Geri yükleme hatası: ${err.message}")
            }
        }
    }

    fun deleteCameraBackup(backupId: String) {
        val updated = _storedBackups.value.filterNot { it.id == backupId }
        _storedBackups.value = updated
        _backupUiModels.value = updated.map { it.toUiModel() }
        persistBackups(updated)
        showToast("Yedek silindi.")
    }

    fun clearLogs() {
        manager?.clearLogs()
    }

    fun triggerBleWifiHandoff() {
        val cm = manager ?: return
        scope.launch {
            cm.triggerBleWifiHandoff().onSuccess {
                showToast("BLE -> Wi-Fi geçiş komutu gönderildi.")
            }.onFailure { err ->
                showToast("Wi-Fi geçiş hatası: ${err.message}")
            }
        }
    }

    // --- Recipe Library & Editor Actions ---

    fun openNewRecipeEditor() {
        _editingRecipe.value = null
    }

    fun openRecipeInEditor(recipe: Recipe) {
        _editingRecipe.value = recipe
    }

    fun openLibraryCopyInEditor(recipe: Recipe) {
        val copy = recipe.copy(
            id = UUID.randomUUID().toString(),
            name = "${recipe.name} (Özel)",
            isBuiltIn = false,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        _editingRecipe.value = copy
    }

    fun saveRecipe(recipe: Recipe, alsoSendToCamera: Boolean = false) {
        val now = System.currentTimeMillis()
        val updated = recipe.copy(updatedAt = now, isBuiltIn = false)
        val current = _userRecipes.value.toMutableList()
        val idx = current.indexOfFirst { it.id == updated.id }
        if (idx >= 0) {
            current[idx] = updated
        } else {
            current.add(0, updated)
        }
        _userRecipes.value = current
        _editingRecipe.value = updated
        persistRecipes(current)
        showToast("Kaydedildi: ${updated.name}")
        if (alsoSendToCamera) {
            _recipeAwaitingSlotPick.value = updated
        }
    }

    fun duplicateRecipe(recipe: Recipe) {
        val copy = recipe.copy(
            id = UUID.randomUUID().toString(),
            name = "${recipe.name} (Kopya)",
            isFavorite = false,
            isBuiltIn = false,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        val updated = listOf(copy) + _userRecipes.value
        _userRecipes.value = updated
        persistRecipes(updated)
        showToast("Kopyalandı: ${copy.name}")
    }

    fun deleteRecipe(recipe: Recipe) {
        val updated = _userRecipes.value.filterNot { it.id == recipe.id }
        _userRecipes.value = updated
        persistRecipes(updated)
        showToast("Silindi: ${recipe.name}")
    }

    fun toggleFavorite(recipe: Recipe) {
        val updated = _userRecipes.value.map {
            if (it.id == recipe.id) it.copy(isFavorite = !it.isFavorite, updatedAt = System.currentTimeMillis()) else it
        }
        _userRecipes.value = updated
        persistRecipes(updated)
    }

    fun copyLibraryRecipeToMyRecipes(recipe: Recipe) {
        val copy = recipe.copy(
            id = UUID.randomUUID().toString(),
            isBuiltIn = false,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        val updated = listOf(copy) + _userRecipes.value
        _userRecipes.value = updated
        persistRecipes(updated)
        showToast("Tariflerime eklendi: ${copy.name}")
    }

    fun exportRecipeJson(recipe: Recipe): String {
        return RecipeJsonCodec.encodeRecipe(recipe).getOrElse { "{}" }
    }

    fun importRecipesFromJson(rawJson: String) {
        RecipeJsonCodec.decodeRecipeList(rawJson).onSuccess { parsed ->
            val fresh = parsed.map {
                it.copy(
                    id = UUID.randomUUID().toString(),
                    isBuiltIn = false,
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                )
            }
            val updated = fresh + _userRecipes.value
            _userRecipes.value = updated
            persistRecipes(updated)
            showToast("${fresh.size} tarif JSON'dan içe aktarıldı.")
        }.onFailure { err ->
            showToast("JSON ayrıştırılamadı: ${err.message}")
        }
    }

    fun importRecipeFromText(rawText: String, openInEditor: Boolean): Boolean {
        val res = RecipeTextParser.parse(rawText)
        return res.fold(
            onSuccess = { parsed ->
                val recipe = parsed.recipe.copy(id = UUID.randomUUID().toString())
                if (openInEditor) {
                    _editingRecipe.value = recipe
                    showToast("${parsed.matchedFields.size} parametre okundu — Editörde açıldı.")
                } else {
                    val updated = listOf(recipe) + _userRecipes.value
                    _userRecipes.value = updated
                    persistRecipes(updated)
                    showToast("İçe aktarıldı (${parsed.matchedFields.size} parametre): ${recipe.name}")
                }
                true
            },
            onFailure = { err ->
                showToast(err.message ?: "Metin ayrıştırılamadı.")
                false
            }
        )
    }

    fun importRecipeFromPhotoBytes(bytes: ByteArray, displayName: String) {
        FujiPhotoExifParser.parseBytes(bytes, displayName).onSuccess { parsed ->
            val recipe = parsed.recipe.copy(id = UUID.randomUUID().toString())
            val updated = listOf(recipe) + _userRecipes.value
            _userRecipes.value = updated
            persistRecipes(updated)
            showToast("Fotoğraftan içe aktarıldı (${parsed.detectedTagsCount} parametre): ${recipe.name}")
        }.onFailure { err ->
            showToast("EXIF okunamadı: ${err.message}")
        }
    }

    // --- Slot Picker, Diff & Folders ---

    fun startPickSlotForRecipe(recipe: Recipe) {
        if (_connectionState.value !is ConnectionState.Connected) {
            showToast("Önce 'BLE Slot' sekmesinden kameraya Bluetooth ile bağlanın.")
            return
        }
        _recipeAwaitingSlotPick.value = recipe
    }

    fun dismissSlotPicker() {
        _recipeAwaitingSlotPick.value = null
    }

    fun selectSlotForPendingRecipe(slot: CameraSlot, recipe: Recipe) {
        _recipeAwaitingSlotPick.value = null
        _pendingSlotWrite.value = PendingSlotWrite(slot = slot, recipe = recipe)
    }

    fun dismissPendingSlotWrite() {
        _pendingSlotWrite.value = null
    }

    fun confirmPendingSlotWrite() {
        val pending = _pendingSlotWrite.value ?: return
        val cm = manager ?: return
        scope.launch {
            cm.writeRecipeToSlot(pending.slot, pending.recipe).onSuccess {
                _pendingSlotWrite.value = null
                showToast("${pending.slot.code} slotuna kameraya yazıldı: ${pending.recipe.name}")
            }.onFailure { err ->
                showToast("${pending.slot.code} yazma hatası: ${err.message}")
            }
        }
    }

    fun saveCurrentSlotsAsFolder(name: String, description: String) {
        val slotsMap = _cameraSlots.value.mapValues { it.value.recipe }
        if (slotsMap.isEmpty()) {
            showToast("Önce BLE ile kameraya bağlanıp C1–C7 slotlarını okuyun.")
            return
        }
        val folder = RecipeFolder(
            name = name.trim().ifEmpty { "C1–C7 Seti" },
            description = description.trim(),
            slots = slotsMap
        )
        val updated = listOf(folder) + _recipeFolders.value
        _recipeFolders.value = updated
        persistFolders(updated)
        showToast("Klasör kaydedildi: ${folder.name} (${folder.filledSlotCount} slot)")
    }

    fun applyFolderToCamera(folder: RecipeFolder) {
        val cm = manager ?: return
        if (_connectionState.value !is ConnectionState.Connected) {
            showToast("Önce 'BLE Slot' sekmesinden kameraya bağlanın.")
            return
        }
        val now = System.currentTimeMillis()
        val assignments = folder.slots.mapValues { (slot, recipe) ->
            SlotAssignment(slot = slot, recipe = recipe, lastSyncedAt = now, isModifiedLocally = false)
        }
        scope.launch {
            cm.restoreAllSlots(assignments).onSuccess { count ->
                showToast("${folder.name} kameraya yüklendi ($count slot).")
            }.onFailure { err ->
                showToast("Klasör yüklenemedi: ${err.message}")
            }
        }
    }

    fun deleteFolderById(folderId: String) {
        val target = _recipeFolders.value.firstOrNull { it.id == folderId } ?: return
        val updated = _recipeFolders.value.filterNot { it.id == folderId }
        _recipeFolders.value = updated
        persistFolders(updated)
        showToast("Klasör silindi: ${target.name}")
    }
}
