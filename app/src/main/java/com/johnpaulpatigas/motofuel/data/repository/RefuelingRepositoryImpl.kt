package com.johnpaulpatigas.motofuel.data.repository

import com.johnpaulpatigas.motofuel.data.local.DataExporter
import com.johnpaulpatigas.motofuel.data.local.MotoFuelPreferences
import com.johnpaulpatigas.motofuel.data.local.UnsupportedBackupSchemaException
import com.johnpaulpatigas.motofuel.data.local.isSupportedBackupSchema
import com.johnpaulpatigas.motofuel.data.local.RefuelingDao
import com.johnpaulpatigas.motofuel.data.local.RefuelingEntity
import com.johnpaulpatigas.motofuel.data.model.EstimationResult
import com.johnpaulpatigas.motofuel.data.model.RefuelingRecord
import com.johnpaulpatigas.motofuel.engine.EstimationEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Repository implementation connecting Room DAO and EstimationEngine.
 */
class RefuelingRepositoryImpl(
    private val dao: RefuelingDao,
    private val engine: EstimationEngine = EstimationEngine(),
    private val preferences: MotoFuelPreferences,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default
) : RefuelingRepository {

    override fun observeFuelSnapshot(
        tankCapacityLiters: Double,
        targetKmLiters: Double
    ): Flow<FuelSnapshot> {
        return dao.getAllChronological().map { entities ->
            val records = engine.computeDerivedRecords(entities)
            val estimation = engine.evaluate(
                records = records,
                tankCapacityLiters = tankCapacityLiters,
                targetKmLiters = targetKmLiters
            )
            FuelSnapshot(records = records, estimation = estimation)
        }.flowOn(dispatcher)
    }

    override fun getDerivedRecords(): Flow<List<RefuelingRecord>> {
        return observeFuelSnapshot().map { it.records }
    }

    override fun getEstimationResult(
        tankCapacityLiters: Double,
        targetKmLiters: Double
    ): Flow<EstimationResult> {
        return observeFuelSnapshot(
            tankCapacityLiters = tankCapacityLiters,
            targetKmLiters = targetKmLiters
        ).map { it.estimation }
    }

    override suspend fun validateAndAdd(
        odometerKm: Double,
        litersAdded: Double,
        pricePerLiter: Double?
    ): ValidationResult = withContext(dispatcher) {
        if (odometerKm <= 0.0) {
            return@withContext ValidationResult.Error("Odometer reading must be greater than 0 km.")
        }
        if (litersAdded <= 0.0) {
            return@withContext ValidationResult.Error("Fuel added must be greater than 0 liters.")
        }
        if (pricePerLiter != null && pricePerLiter < 0.0) {
            return@withContext ValidationResult.Error("Fuel price cannot be negative.")
        }

        val existingEntities = dao.getAllChronologicalList()
        if (existingEntities.isNotEmpty()) {
            val maxOdometerKm = existingEntities.maxOf { it.odometerKm }
            if (odometerKm <= maxOdometerKm) {
                return@withContext ValidationResult.Error(
                    "Odometer reading ($odometerKm km) cannot be less than or equal to the highest recorded odometer reading ($maxOdometerKm km)."
                )
            }
        }

        dao.insert(
            RefuelingEntity(
                odometerKm = odometerKm,
                litersAdded = litersAdded,
                pricePerLiter = pricePerLiter
            )
        )
        ValidationResult.Success
    }

    override suspend fun validateAndUpdate(
        id: Long,
        odometerKm: Double,
        litersAdded: Double,
        pricePerLiter: Double?
    ): ValidationResult = withContext(dispatcher) {
        if (odometerKm <= 0.0) {
            return@withContext ValidationResult.Error("Odometer reading must be greater than 0 km.")
        }
        if (litersAdded <= 0.0) {
            return@withContext ValidationResult.Error("Fuel added must be greater than 0 liters.")
        }
        if (pricePerLiter != null && pricePerLiter < 0.0) {
            return@withContext ValidationResult.Error("Fuel price cannot be negative.")
        }

        val target = dao.getById(id) ?: return@withContext ValidationResult.Error("Record not found.")
        val allRecords = dao.getAllChronologicalList()

        // Check chronological consistency with adjacent records
        val targetIndex = allRecords.indexOfFirst { it.id == id }
        if (targetIndex > 0) {
            val prev = allRecords[targetIndex - 1]
            if (odometerKm <= prev.odometerKm) {
                return@withContext ValidationResult.Error("Odometer reading ($odometerKm km) cannot be less than or equal to previous record (${prev.odometerKm} km).")
            }
        }
        if (targetIndex >= 0 && targetIndex < allRecords.size - 1) {
            val next = allRecords[targetIndex + 1]
            if (odometerKm >= next.odometerKm) {
                return@withContext ValidationResult.Error("Odometer reading ($odometerKm km) cannot be greater than or equal to subsequent record (${next.odometerKm} km).")
            }
        }

        dao.update(
            target.copy(
                odometerKm = odometerKm,
                litersAdded = litersAdded,
                pricePerLiter = pricePerLiter
            )
        )
        ValidationResult.Success
    }

    override suspend fun deleteRecord(id: Long) = withContext(dispatcher) {
        dao.deleteById(id)
        Unit
    }

    override suspend fun deleteAllRecords() = withContext(dispatcher) {
        dao.deleteAll()
        Unit
    }

    override suspend fun exportDataJson(): String = withContext(dispatcher) {
        val entities = dao.getAllChronologicalList()
        val settings = DataExporter.settingsDtoFromPreferences(preferences)
        DataExporter.exportBackup(entities, settings)
    }

    override suspend fun importDataJson(jsonStr: String): ValidationResult = withContext(dispatcher) {
        try {
            val parsed = DataExporter.parseBackup(jsonStr)
            if (!isSupportedBackupSchema(parsed.schemaVersion)) {
                return@withContext ValidationResult.Error(
                    "Import failed: Backup schema version ${parsed.schemaVersion} is not supported."
                )
            }
            val imported = parsed.records
            if (imported.isEmpty()) {
                return@withContext ValidationResult.Error("No valid refueling records found in imported JSON file.")
            }
            for (i in 1 until imported.size) {
                if (imported[i].odometerKm <= imported[i - 1].odometerKm) {
                    return@withContext ValidationResult.Error(
                        "Import failed: Odometer reading at entry #${i + 1} (${imported[i].odometerKm} km) is not greater than previous entry (${imported[i - 1].odometerKm} km)."
                    )
                }
            }
            dao.replaceAllRecords(imported)
            parsed.settings?.let { backupSettings ->
                DataExporter.applyImportedSettings(preferences, backupSettings)
            }
            ValidationResult.Success
        } catch (e: UnsupportedBackupSchemaException) {
            ValidationResult.Error(e.message ?: "Import failed: Unsupported backup schema version.")
        } catch (e: Exception) {
            ValidationResult.Error("Failed to parse JSON file: ${e.localizedMessage}")
        }
    }
}
