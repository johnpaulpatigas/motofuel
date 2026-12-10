package com.johnpaulpatigas.motofuel.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity representing a single refueling log persisted on device.
 *
 * Each record stores the user-entered odometer reading (km) and fuel added (L),
 * alongside the creation timestamp used to break ties at the same odometer reading.
 */
@Entity(
    tableName = "refueling_records",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["odometerKm"])
    ]
)
data class RefuelingEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val odometerKm: Double,
    val litersAdded: Double,
    val pricePerLiter: Double? = null,
    val timestamp: Long = System.currentTimeMillis()
)

/** Primary ordering for intervals, validation, and display: odometer, then log time. */
fun List<RefuelingEntity>.sortedForFuelIntervals(): List<RefuelingEntity> {
    return sortedWith(compareBy<RefuelingEntity> { it.odometerKm }.thenBy { it.timestamp })
}

/** Room queries already use this order; avoid copying when the list matches. */
fun List<RefuelingEntity>.sortedForFuelIntervalsIfNeeded(): List<RefuelingEntity> {
    if (size < 2) return this
    for (index in 1 until size) {
        val previous = this[index - 1]
        val current = this[index]
        if (current.odometerKm < previous.odometerKm) {
            return sortedForFuelIntervals()
        }
        if (current.odometerKm == previous.odometerKm && current.timestamp < previous.timestamp) {
            return sortedForFuelIntervals()
        }
    }
    return this
}
