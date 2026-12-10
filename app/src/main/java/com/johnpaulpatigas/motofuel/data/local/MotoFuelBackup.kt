package com.johnpaulpatigas.motofuel.data.local

import com.johnpaulpatigas.motofuel.data.model.AppTheme
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RefuelingRecordBackupDto(
    val id: Long = 0,
    val odometerKm: Double,
    val litersAdded: Double,
    val pricePerLiter: Double? = null,
    val timestamp: Long
)

@Serializable
data class MotoFuelSettingsBackupDto(
    val appTheme: String? = null,
    val tankCapacityLiters: Double? = null,
    val targetKmLiters: Double? = null
)

@Serializable
data class MotoFuelBackupV2(
    @SerialName("schemaVersion")
    val schemaVersion: Int = SCHEMA_VERSION,
    val settings: MotoFuelSettingsBackupDto? = null,
    val records: List<RefuelingRecordBackupDto> = emptyList()
)

data class ImportedBackupSettings(
    val appTheme: AppTheme?,
    val tankCapacityLiters: Double?,
    val targetKmLiters: Double?
)

data class ParsedFuelBackup(
    val records: List<RefuelingEntity>,
    val settings: ImportedBackupSettings?,
    val schemaVersion: Int
)

/** Legacy import: top-level JSON array of records (pre–schema v2). */
const val LEGACY_BACKUP_SCHEMA_VERSION = 1

const val SCHEMA_VERSION = 2

fun isSupportedBackupSchema(version: Int): Boolean {
    return version == SCHEMA_VERSION || version == LEGACY_BACKUP_SCHEMA_VERSION
}

class UnsupportedBackupSchemaException(
    foundVersion: Int
) : Exception(
    "Import failed: Backup schema version $foundVersion is not supported. This app supports versions " +
        "$LEGACY_BACKUP_SCHEMA_VERSION (legacy array) and $SCHEMA_VERSION."
)