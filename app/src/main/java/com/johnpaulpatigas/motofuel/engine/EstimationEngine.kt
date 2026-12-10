package com.johnpaulpatigas.motofuel.engine

import com.johnpaulpatigas.motofuel.data.local.RefuelingEntity
import com.johnpaulpatigas.motofuel.data.local.sortedForFuelIntervals
import com.johnpaulpatigas.motofuel.data.local.sortedForFuelIntervalsIfNeeded
import com.johnpaulpatigas.motofuel.data.model.EstimationResult
import com.johnpaulpatigas.motofuel.data.model.RefuelingRecord
import com.johnpaulpatigas.motofuel.data.model.ReliabilityLevel
import com.johnpaulpatigas.motofuel.data.model.TrendPoint
import kotlin.math.max
import kotlin.math.sqrt

/**
 * On-device fuel economy estimation engine.
 *
 * Implements online Recursive Least Squares (RLS) estimation with exponential forgetting,
 * robust Huber loss gain attenuation, and CUSUM sequential change detection.
 *
 * Models fuel economy dynamically without requiring full-tank-to-full-tank fillups,
 * absorbing partial tank fill inventory noise.
 */
class EstimationEngine(
    private val rlsEngine: RecursiveLeastSquaresEngine = RecursiveLeastSquaresEngine()
) {

    private data class EntityDerivation(
        val records: List<RefuelingRecord>,
        /** One RLS state per valid interval observation, in chronological order. */
        val rlsStates: List<RlsState>
    )

    private data class EntityFingerprint(
        val id: Long,
        val odometerKm: Double,
        val litersAdded: Double,
        val pricePerLiter: Double?,
        val timestamp: Long
    )

    private val derivationCacheLock = Any()
    private var cachedFingerprints: List<EntityFingerprint>? = null
    private var cachedDerivation: EntityDerivation? = null

    internal fun clearDerivationCacheForTests() {
        synchronized(derivationCacheLock) {
            cachedFingerprints = null
            cachedDerivation = null
        }
    }

    /**
     * Derives UI records and runs RLS once over valid intervals.
     */
    fun computeFuelSnapshot(
        entities: List<RefuelingEntity>,
        tankCapacityLiters: Double = 0.0,
        targetKmLiters: Double = 0.0
    ): FuelEstimationSnapshot {
        val derived = deriveFromEntities(entities)
        val estimation = evaluate(
            records = derived.records,
            tankCapacityLiters = tankCapacityLiters,
            targetKmLiters = targetKmLiters,
            precomputedRlsStates = derived.rlsStates
        )
        return FuelEstimationSnapshot(derived.records, estimation)
    }

    /**
     * Enriches raw database entities with interval distance and progressive RLS fuel economy.
     * Records are sorted by odometer (then timestamp) so intervals match distance traveled.
     */
    fun computeDerivedRecords(entities: List<RefuelingEntity>): List<RefuelingRecord> {
        return deriveFromEntities(entities).records
    }

    private fun deriveFromEntities(entities: List<RefuelingEntity>): EntityDerivation {
        val sorted = entities.sortedForFuelIntervalsIfNeeded()
        val fingerprints = sorted.map { it.toFingerprint() }

        synchronized(derivationCacheLock) {
            val previousFingerprints = cachedFingerprints
            val previousDerivation = cachedDerivation

            if (previousFingerprints != null && previousDerivation != null) {
                when {
                    fingerprints == previousFingerprints -> return previousDerivation
                    fingerprints.size == previousFingerprints.size + 1 &&
                        fingerprints.dropLast(1) == previousFingerprints -> {
                        val appended = appendEntityDerivation(previousDerivation, sorted.last())
                        cachedFingerprints = fingerprints
                        cachedDerivation = appended
                        return appended
                    }
                }
            }

            val full = deriveFromEntitiesFull(sorted)
            cachedFingerprints = fingerprints
            cachedDerivation = full
            return full
        }
    }

    private fun deriveFromEntitiesFull(sorted: List<RefuelingEntity>): EntityDerivation {
        if (sorted.isEmpty()) {
            return EntityDerivation(records = emptyList(), rlsStates = emptyList())
        }

        val result = mutableListOf<RefuelingRecord>()
        val rlsStates = mutableListOf<RlsState>()
        var currentState = RlsState()

        for (i in sorted.indices) {
            val current = sorted[i]
            if (i == 0) {
                result.add(current.toBaselineRecord())
            } else {
                val (record, nextState, intervalState) = deriveIntervalRecord(
                    previous = sorted[i - 1],
                    current = current,
                    rlsState = currentState
                )
                if (intervalState != null) {
                    rlsStates.add(intervalState)
                    currentState = intervalState
                }
                result.add(record)
            }
        }

        return EntityDerivation(records = result, rlsStates = rlsStates)
    }

    private fun appendEntityDerivation(
        previousDerivation: EntityDerivation,
        newEntity: RefuelingEntity
    ): EntityDerivation {
        val priorRecords = previousDerivation.records
        if (priorRecords.isEmpty()) {
            return deriveFromEntitiesFull(listOf(newEntity))
        }

        val previousEntity = priorRecords.last()
        val priorOdometerEntity = RefuelingEntity(
            id = previousEntity.id,
            odometerKm = previousEntity.odometerKm,
            litersAdded = previousEntity.litersAdded,
            pricePerLiter = previousEntity.pricePerLiter,
            timestamp = previousEntity.timestamp
        )
        val priorRlsState = previousDerivation.rlsStates.lastOrNull() ?: RlsState()
        val (record, _, intervalState) = deriveIntervalRecord(
            previous = priorOdometerEntity,
            current = newEntity,
            rlsState = priorRlsState
        )

        return EntityDerivation(
            records = priorRecords + record,
            rlsStates = if (intervalState != null) {
                previousDerivation.rlsStates + intervalState
            } else {
                previousDerivation.rlsStates
            }
        )
    }

    private fun deriveIntervalRecord(
        previous: RefuelingEntity,
        current: RefuelingEntity,
        rlsState: RlsState
    ): Triple<RefuelingRecord, RlsState, RlsState?> {
        val intervalKm = max(0.0, current.odometerKm - previous.odometerKm)
        var state = rlsState
        var intervalState: RlsState? = null

        val currentKmL = if (intervalKm > 0.0 && current.litersAdded > 0.0) {
            state = rlsEngine.update(state, intervalKm, current.litersAdded)
            intervalState = state
            if (state.theta > 0.0) state.theta else null
        } else {
            null
        }

        val record = RefuelingRecord(
            id = current.id,
            odometerKm = current.odometerKm,
            litersAdded = current.litersAdded,
            pricePerLiter = current.pricePerLiter,
            timestamp = current.timestamp,
            intervalKm = intervalKm,
            currentKmLiters = currentKmL
        )
        return Triple(record, state, intervalState)
    }

    private fun RefuelingEntity.toBaselineRecord(): RefuelingRecord {
        return RefuelingRecord(
            id = id,
            odometerKm = odometerKm,
            litersAdded = litersAdded,
            pricePerLiter = pricePerLiter,
            timestamp = timestamp,
            intervalKm = null,
            currentKmLiters = null
        )
    }

    private fun RefuelingEntity.toFingerprint(): EntityFingerprint {
        return EntityFingerprint(
            id = id,
            odometerKm = odometerKm,
            litersAdded = litersAdded,
            pricePerLiter = pricePerLiter,
            timestamp = timestamp
        )
    }

    /**
     * Compute full estimation summary powered by Recursive Least Squares (RLS),
     * including current adaptive economy, uncertainty margins, full tank range, and CUSUM change signals.
     */
    fun evaluate(
        records: List<RefuelingRecord>,
        tankCapacityLiters: Double = 0.0,
        targetKmLiters: Double = 0.0,
        precomputedRlsStates: List<RlsState>? = null
    ): EstimationResult {
        if (records.isEmpty()) {
            return EstimationResult(
                reliability = ReliabilityLevel.INSUFFICIENT_DATA,
                tankCapacityLiters = tankCapacityLiters,
                targetKmLiters = targetKmLiters
            )
        }

        val totalFuelAdded = records.sumOf { it.litersAdded }
        val recordCount = records.size
        val totalSpendCost = records.sumOf { (it.pricePerLiter ?: 0.0) * it.litersAdded }

        if (records.size == 1) {
            val baseline = records.first()
            return EstimationResult(
                reliability = ReliabilityLevel.INSUFFICIENT_DATA,
                totalDistanceKm = 0.0,
                totalFuelConsumedLiters = 0.0,
                totalFuelAddedLiters = baseline.litersAdded,
                recordCount = 1,
                intervalCount = 0,
                totalSpendCost = totalSpendCost,
                tankCapacityLiters = tankCapacityLiters,
                targetKmLiters = targetKmLiters
            )
        }

        // Filter valid interval observations
        val intervals = records.drop(1).filter {
            (it.intervalKm ?: 0.0) > 0.0 && it.litersAdded > 0.0
        }

        if (intervals.isEmpty()) {
            return EstimationResult(
                reliability = ReliabilityLevel.INSUFFICIENT_DATA,
                totalFuelAddedLiters = totalFuelAdded,
                recordCount = recordCount,
                intervalCount = 0,
                totalSpendCost = totalSpendCost,
                tankCapacityLiters = tankCapacityLiters,
                targetKmLiters = targetKmLiters
            )
        }

        val totalDistanceKm = intervals.sumOf { it.intervalKm ?: 0.0 }

        // Observations (distance km, fuel added L)
        val observations = intervals.map { Pair(it.intervalKm ?: 0.0, it.litersAdded) }

        val effectiveRlsEngine = rlsEngine
        val rlsStates = if (precomputedRlsStates != null && precomputedRlsStates.size == intervals.size) {
            precomputedRlsStates
        } else {
            effectiveRlsEngine.processSequence(observations)
        }
        val finalRlsState = rlsStates.lastOrNull() ?: RlsState()

        val predictedKmLiters = if (finalRlsState.sampleCount > 0 && finalRlsState.theta > 0.0) {
            finalRlsState.theta
        } else null

        val totalFuelConsumed = if (predictedKmLiters != null && predictedKmLiters > 0.0) {
            totalDistanceKm / predictedKmLiters
        } else {
            0.0
        }

        val uncertaintyMargin = if (finalRlsState.sampleCount >= 2) {
            finalRlsState.marginOfError95
        } else null

        // Run CUSUM sequential change detector on RLS innovation sequence
        val cusumDetector = CusumTrendDetector(kappa = 0.75, thresholdH = 5.0)
        var cusumState = CusumState()
        val cusumStates = mutableListOf<CusumState>()

        for (k in observations.indices) {
            val (dist, fuel) = observations[k]
            val priorRlsState = if (k > 0) rlsStates[k - 1] else RlsState()

            val priorTheta = if (k > 0) {
                rlsStates[k - 1].theta
            } else if (effectiveRlsEngine.initialThetaPrior > 0.0) {
                effectiveRlsEngine.initialThetaPrior
            } else {
                dist / fuel
            }

            val priorP = priorRlsState.covariance
            val priorNeff = priorRlsState.effectiveSampleSize
            val priorRss = priorRlsState.residualSumOfSquares

            val priorVarEst = if (priorNeff > 1.0) priorRss / (priorNeff - 1.0) else 100.0
            val innovationVar = max(1e-4, priorVarEst * (1.0 + fuel * fuel * priorP))
            val innovationError = dist - (priorTheta * fuel)

            cusumState = cusumDetector.update(cusumState, innovationError, innovationVar)
            cusumStates.add(cusumState)
        }
        val finalCusumState = cusumStates.lastOrNull() ?: CusumState()

        // Current RLS estimator drives full-tank range
        val estimatedRangeKm = if (tankCapacityLiters > 0.0 && predictedKmLiters != null && predictedKmLiters > 0.0) {
            predictedKmLiters * tankCapacityLiters
        } else null

        val efficiencyVsTarget = if (targetKmLiters > 0.0 && predictedKmLiters != null) {
            predictedKmLiters - targetKmLiters
        } else null

        val recordsWithPrice = records.filter { (it.pricePerLiter ?: 0.0) > 0.0 && it.litersAdded > 0.0 }
        val totalSpendWithPrice = recordsWithPrice.sumOf { (it.pricePerLiter ?: 0.0) * it.litersAdded }
        val totalLitersWithPrice = recordsWithPrice.sumOf { it.litersAdded }
        val avgPricePerLiter = if (totalLitersWithPrice > 0.0) totalSpendWithPrice / totalLitersWithPrice else null

        val costPerKm = if (avgPricePerLiter != null && predictedKmLiters != null && predictedKmLiters > 0.0) {
            avgPricePerLiter / predictedKmLiters
        } else null

        // Extract recent predictions for stability evaluation
        val recentPredictions = rlsStates.takeLast(5).map { it.theta }.filter { it > 0.0 }

        // Determine multi-factor statistical reliability level
        val reliability = determineReliabilityLevel(
            intervalCount = intervals.size,
            totalDistanceKm = totalDistanceKm,
            predictedKmLiters = predictedKmLiters,
            standardError = finalRlsState.standardError,
            marginOfError = uncertaintyMargin,
            recentPredictions = recentPredictions
        )

        // Build trend points for UI charts
        val trendPoints = mutableListOf<TrendPoint>()

        for (idx in intervals.indices) {
            val record = intervals[idx]
            val rlsStateAtIdx = rlsStates.getOrNull(idx)

            trendPoints.add(
                TrendPoint(
                    odometerKm = record.odometerKm,
                    rlsPredictedKmLiters = rlsStateAtIdx?.theta
                )
            )
        }

        return EstimationResult(
            reliability = reliability,
            predictedKmLiters = predictedKmLiters,
            uncertaintyMargin = uncertaintyMargin,
            efficiencyChangeSignal = finalCusumState.signal,
            totalDistanceKm = totalDistanceKm,
            totalFuelConsumedLiters = totalFuelConsumed,
            totalFuelAddedLiters = totalFuelAdded,
            recordCount = recordCount,
            intervalCount = intervals.size,
            trendPoints = trendPoints,
            tankCapacityLiters = tankCapacityLiters,
            estimatedRangeKm = estimatedRangeKm,
            targetKmLiters = targetKmLiters,
            efficiencyVsTarget = efficiencyVsTarget,
            totalSpendCost = totalSpendCost,
            costPerKm = costPerKm
        )
    }

    private fun determineReliabilityLevel(
        intervalCount: Int,
        totalDistanceKm: Double,
        predictedKmLiters: Double?,
        standardError: Double?,
        marginOfError: Double?,
        recentPredictions: List<Double>
    ): ReliabilityLevel {
        if (intervalCount < 1 || totalDistanceKm < 20.0 || predictedKmLiters == null || predictedKmLiters <= 0.0) {
            return ReliabilityLevel.INSUFFICIENT_DATA
        }

        val relativeSe = if (standardError != null && standardError > 0.0) standardError / predictedKmLiters else 1.0
        val relativeMoe = if (marginOfError != null && marginOfError > 0.0) marginOfError / predictedKmLiters else 1.0

        val recentCoeffVar = if (recentPredictions.size >= 3) {
            val mean = recentPredictions.average()
            if (mean > 0.0) {
                val variance = recentPredictions.sumOf { (it - mean) * (it - mean) } / recentPredictions.size
                sqrt(variance) / mean
            } else 1.0
        } else 1.0

        return when {
            intervalCount >= 5 && totalDistanceKm >= 300.0 && relativeMoe <= 0.25 && relativeSe <= 0.10 && recentCoeffVar <= 0.08 -> {
                ReliabilityLevel.HIGH
            }
            intervalCount >= 2 && totalDistanceKm >= 100.0 && relativeSe <= 0.25 -> {
                ReliabilityLevel.MEDIUM
            }
            else -> {
                ReliabilityLevel.LOW
            }
        }
    }
}
