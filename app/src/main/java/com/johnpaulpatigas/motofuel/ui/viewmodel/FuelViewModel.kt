package com.johnpaulpatigas.motofuel.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.johnpaulpatigas.motofuel.data.local.MotoFuelPreferences
import com.johnpaulpatigas.motofuel.data.model.AppTheme
import com.johnpaulpatigas.motofuel.data.model.RefuelingRecord
import com.johnpaulpatigas.motofuel.data.repository.RefuelingRepository
import com.johnpaulpatigas.motofuel.data.repository.ValidationResult
import com.johnpaulpatigas.motofuel.util.BoundedUtf8Read
import com.johnpaulpatigas.motofuel.util.MAX_BACKUP_IMPORT_BYTES
import com.johnpaulpatigas.motofuel.util.readUtf8WithByteLimit
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private data class SettingsConfig(
    val tankCapacityLiters: Double,
    val targetKmLiters: Double
)

/**
 * ViewModel managing MotoFuel UI state and user interactions.
 */
@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class FuelViewModel @Inject constructor(
    private val repository: RefuelingRepository,
    private val preferences: MotoFuelPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        FuelUiState(
            appTheme = preferences.appTheme
        )
    )
    val uiState: StateFlow<FuelUiState> = _uiState.asStateFlow()

    private val _settingsConfig = MutableStateFlow(
        SettingsConfig(
            tankCapacityLiters = preferences.tankCapacityLiters,
            targetKmLiters = preferences.targetKmLiters
        )
    )

    init {
        viewModelScope.launch {
            _settingsConfig
                .flatMapLatest { settings ->
                    repository.observeFuelSnapshot(
                        tankCapacityLiters = settings.tankCapacityLiters,
                        targetKmLiters = settings.targetKmLiters
                    )
                }
                .collect { snapshot ->
                    _uiState.update { currentState ->
                        currentState.copy(
                            records = snapshot.records,
                            estimation = snapshot.estimation
                        )
                    }
                }
        }
    }

    fun setAppTheme(theme: AppTheme) {
        preferences.appTheme = theme
        _uiState.update { it.copy(appTheme = theme) }
    }

    private fun applyPreferencesFromStorage() {
        _settingsConfig.update {
            SettingsConfig(
                tankCapacityLiters = preferences.tankCapacityLiters,
                targetKmLiters = preferences.targetKmLiters
            )
        }
        _uiState.update { it.copy(appTheme = preferences.appTheme) }
    }

    fun updateMotorcycleSpecsAndTarget(capacityStr: String, targetStr: String) {
        val cap = capacityStr.trim().toDoubleOrNull() ?: 0.0
        val target = targetStr.trim().toDoubleOrNull() ?: 0.0

        preferences.tankCapacityLiters = cap
        preferences.targetKmLiters = target

        _settingsConfig.update {
            it.copy(
                tankCapacityLiters = cap,
                targetKmLiters = target
            )
        }
    }

    fun openAddDialog() {
        _uiState.update { it.copy(isAddDialogOpen = true, validationError = null) }
    }

    fun closeAddDialog() {
        _uiState.update { it.copy(isAddDialogOpen = false, validationError = null) }
    }

    fun openEditDialog(record: RefuelingRecord) {
        _uiState.update { it.copy(recordToEdit = record, validationError = null) }
    }

    fun closeEditDialog() {
        _uiState.update { it.copy(recordToEdit = null, validationError = null) }
    }

    fun openDeleteDialog(record: RefuelingRecord) {
        _uiState.update { it.copy(recordToDelete = record) }
    }

    fun closeDeleteDialog() {
        _uiState.update { it.copy(recordToDelete = null) }
    }

    fun dismissUserMessage() {
        _uiState.update { it.copy(userMessage = null) }
    }

    fun addRecord(odometerStr: String, litersStr: String, priceStr: String? = null) {
        val odometer = odometerStr.trim().toDoubleOrNull()
        val liters = litersStr.trim().toDoubleOrNull()
        val price = priceStr?.trim()?.toDoubleOrNull()

        if (odometer == null || liters == null) {
            _uiState.update { it.copy(validationError = "Please enter valid numbers for both fields.") }
            return
        }

        viewModelScope.launch {
            when (val result = repository.validateAndAdd(odometer, liters, price)) {
                is ValidationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isAddDialogOpen = false,
                            validationError = null,
                            userMessage = "Refueling record saved."
                        )
                    }
                }
                is ValidationResult.Error -> {
                    _uiState.update { it.copy(validationError = result.message) }
                }
            }
        }
    }

    fun updateRecord(id: Long, odometerStr: String, litersStr: String, priceStr: String? = null) {
        val odometer = odometerStr.trim().toDoubleOrNull()
        val liters = litersStr.trim().toDoubleOrNull()
        val price = priceStr?.trim()?.toDoubleOrNull()

        if (odometer == null || liters == null) {
            _uiState.update { it.copy(validationError = "Please enter valid numbers for both fields.") }
            return
        }

        viewModelScope.launch {
            when (val result = repository.validateAndUpdate(id, odometer, liters, price)) {
                is ValidationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            recordToEdit = null,
                            validationError = null,
                            userMessage = "Refueling record updated."
                        )
                    }
                }
                is ValidationResult.Error -> {
                    _uiState.update { it.copy(validationError = result.message) }
                }
            }
        }
    }

    fun confirmDeleteRecord() {
        val record = _uiState.value.recordToDelete ?: return
        viewModelScope.launch {
            repository.deleteRecord(record.id)
            _uiState.update {
                it.copy(
                    recordToDelete = null,
                    userMessage = "Record deleted. Estimates recalculated."
                )
            }
        }
    }

    fun openClearAllDialog() {
        _uiState.update { it.copy(isClearAllDialogOpen = true) }
    }

    fun closeClearAllDialog() {
        _uiState.update { it.copy(isClearAllDialogOpen = false) }
    }

    fun confirmClearAllData() {
        viewModelScope.launch {
            repository.deleteAllRecords()
            _uiState.update {
                it.copy(
                    isClearAllDialogOpen = false,
                    userMessage = "All records cleared from local database."
                )
            }
        }
    }

    fun exportDataToUri(context: android.content.Context, uri: android.net.Uri) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val json = repository.exportDataJson()
                val outputStream = context.contentResolver.openOutputStream(uri)
                    ?: run {
                        _uiState.update { it.copy(userMessage = "Export failed: Could not write to the selected file.") }
                        return@launch
                    }
                outputStream.use { stream ->
                    stream.write(json.toByteArray(Charsets.UTF_8))
                }
                _uiState.update { it.copy(userMessage = "Data successfully exported!") }
            } catch (e: Exception) {
                _uiState.update { it.copy(userMessage = "Export failed: ${e.localizedMessage}") }
            }
        }
    }

    fun stageImportFromUri(context: android.content.Context, uri: android.net.Uri) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val readResult = context.contentResolver.openInputStream(uri)?.use { inputStream ->
                    readUtf8WithByteLimit(inputStream, MAX_BACKUP_IMPORT_BYTES)
                }

                val content = when (readResult) {
                    null -> ""
                    BoundedUtf8Read.TooLarge -> {
                        _uiState.update {
                            it.copy(
                                userMessage = "Import failed: Backup file exceeds ${MAX_BACKUP_IMPORT_BYTES / (1024 * 1024)} MB limit."
                            )
                        }
                        return@launch
                    }
                    is BoundedUtf8Read.Ok -> readResult.text
                }

                if (content.isBlank()) {
                    _uiState.update { it.copy(userMessage = "Import failed: The selected file is empty.") }
                    return@launch
                }

                _uiState.update { it.copy(pendingImportJson = content) }
            } catch (e: Exception) {
                _uiState.update { it.copy(userMessage = "Import failed: ${e.localizedMessage}") }
            }
        }
    }

    fun closeImportDialog() {
        _uiState.update { it.copy(pendingImportJson = null) }
    }

    fun confirmImportFromPendingBackup() {
        val json = _uiState.value.pendingImportJson ?: return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                when (val result = repository.importDataJson(json)) {
                    is ValidationResult.Success -> {
                        applyPreferencesFromStorage()
                        _uiState.update {
                            it.copy(
                                pendingImportJson = null,
                                userMessage = "Data successfully imported! All estimates recalculated."
                            )
                        }
                    }
                    is ValidationResult.Error -> {
                        _uiState.update {
                            it.copy(
                                pendingImportJson = null,
                                userMessage = result.message
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        pendingImportJson = null,
                        userMessage = "Import failed: ${e.localizedMessage}"
                    )
                }
            }
        }
    }
}
