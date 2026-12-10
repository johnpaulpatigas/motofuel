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
    val settings: ImportedBackupSettings?
)

const val SCHEMA_VERSION = 2