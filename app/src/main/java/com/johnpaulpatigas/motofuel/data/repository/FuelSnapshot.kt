package com.johnpaulpatigas.motofuel.data.repository

import com.johnpaulpatigas.motofuel.data.model.EstimationResult
import com.johnpaulpatigas.motofuel.data.model.RefuelingRecord

/**
 * Derived records and estimation computed from the same raw entity list.
 */
data class FuelSnapshot(
    val records: List<RefuelingRecord>,
    val estimation: EstimationResult
)