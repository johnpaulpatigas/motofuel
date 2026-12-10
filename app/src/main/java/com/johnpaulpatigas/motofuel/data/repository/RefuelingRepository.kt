package com.johnpaulpatigas.motofuel.data.repository

import com.johnpaulpatigas.motofuel.data.model.EstimationResult
import com.johnpaulpatigas.motofuel.data.model.RefuelingRecord
import kotlinx.coroutines.flow.Flow

sealed class ValidationResult {
    object Success : ValidationResult()
    data class Error(val message: String) : ValidationResult()
}

/**
 * Repository interface for managing refueling logs and running estimation.
 */
interface RefuelingRepository {
    fun observeFuelSnapshot(
        tankCapacityLiters: Double = 0.0,
        targetKmLiters: Double = 0.0
    ): Flow<FuelSnapshot>

    fun getDerivedRecords(): Flow<List<RefuelingRecord>>
    fun getEstimationResult(
        tankCapacityLiters: Double = 0.0,
        targetKmLiters: Double = 0.0
    ): Flow<EstimationResult>

    suspend fun validateAndAdd(
        odometerKm: Double,
        litersAdded: Double,
        pricePerLiter: Double? = null
    ): ValidationResult

    suspend fun validateAndUpdate(
        id: Long,
        odometerKm: Double,
        litersAdded: Double,
        pricePerLiter: Double? = null
    ): ValidationResult
    suspend fun deleteRecord(id: Long)
    suspend fun deleteAllRecords()

    suspend fun exportDataJson(): String
    suspend fun importDataJson(jsonStr: String): ValidationResult
}
