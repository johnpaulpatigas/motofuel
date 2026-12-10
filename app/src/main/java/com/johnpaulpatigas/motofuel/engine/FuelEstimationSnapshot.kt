package com.johnpaulpatigas.motofuel.engine

import com.johnpaulpatigas.motofuel.data.model.EstimationResult
import com.johnpaulpatigas.motofuel.data.model.RefuelingRecord

/** Derived refueling rows and summary estimation from one RLS pass. */
data class FuelEstimationSnapshot(
    val records: List<RefuelingRecord>,
    val estimation: EstimationResult
)