package com.johnpaulpatigas.motofuel.data.local

import com.johnpaulpatigas.motofuel.data.model.AppTheme
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray

/**
 * Exports and imports MotoFuel backups as JSON (schema v2 with settings; legacy v1 array supported on import).
 */
object DataExporter {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    fun exportBackup(
        entities: List<RefuelingEntity>,
        settings: MotoFuelSettingsBackupDto?
    ): String {
        val backup = MotoFuelBackupV2(
            settings = settings,
            records = entities.map { entity ->
                RefuelingRecordBackupDto(
                    id = entity.id,
                    odometerKm = entity.odometerKm,
                    litersAdded = entity.litersAdded,
                    pricePerLiter = entity.pricePerLiter,
                    timestamp = entity.timestamp
                )
            }
        )
        return json.encodeToString(MotoFuelBackupV2.serializer(), backup)
    }

    fun parseBackup(jsonString: String): ParsedFuelBackup {
        val trimmed = jsonString.trim()
        if (trimmed.isEmpty()) {
            return ParsedFuelBackup(records = emptyList(), settings = null, schemaVersion = SCHEMA_VERSION)
        }

        val element = json.parseToJsonElement(trimmed)
        return when (element) {
            is JsonArray -> ParsedFuelBackup(
                records = decodeLegacyRecordArray(element),
                settings = null,
                schemaVersion = LEGACY_BACKUP_SCHEMA_VERSION
            )
            else -> {
                val backup = json.decodeFromJsonElement(MotoFuelBackupV2.serializer(), element)
                if (backup.schemaVersion != SCHEMA_VERSION) {
                    throw UnsupportedBackupSchemaException(backup.schemaVersion)
                }
                ParsedFuelBackup(
                    records = backup.records.mapNotNull { it.toEntityOrNull() }.sortedForFuelIntervals(),
                    settings = backup.settings?.toImportedSettings(),
                    schemaVersion = backup.schemaVersion
                )
            }
        }
    }

    private fun decodeLegacyRecordArray(array: JsonArray): List<RefuelingEntity> {
        val legacyRecords = json.decodeFromJsonElement(
            ListSerializer(RefuelingRecordBackupDto.serializer()),
            array
        )
        return legacyRecords.mapNotNull { it.toEntityOrNull() }.sortedForFuelIntervals()
    }

    private fun RefuelingRecordBackupDto.toEntityOrNull(): RefuelingEntity? {
        if (odometerKm <= 0.0 || litersAdded <= 0.0) return null
        return RefuelingEntity(
            odometerKm = odometerKm,
            litersAdded = litersAdded,
            pricePerLiter = pricePerLiter,
            timestamp = timestamp
        )
    }

    private fun MotoFuelSettingsBackupDto.toImportedSettings(): ImportedBackupSettings {
        val theme = appTheme?.let { name ->
            try {
                AppTheme.valueOf(name)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        return ImportedBackupSettings(
            appTheme = theme,
            tankCapacityLiters = tankCapacityLiters,
            targetKmLiters = targetKmLiters
        )
    }

    fun settingsDtoFromPreferences(preferences: MotoFuelPreferences): MotoFuelSettingsBackupDto {
        return MotoFuelSettingsBackupDto(
            appTheme = preferences.appTheme.name,
            tankCapacityLiters = preferences.tankCapacityLiters,
            targetKmLiters = preferences.targetKmLiters
        )
    }

    fun applyImportedSettings(preferences: MotoFuelPreferences, settings: ImportedBackupSettings) {
        settings.appTheme?.let { preferences.appTheme = it }
        settings.tankCapacityLiters?.let { preferences.tankCapacityLiters = it }
        settings.targetKmLiters?.let { preferences.targetKmLiters = it }
    }
}