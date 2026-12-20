package com.wei.workout.domain

import kotlinx.serialization.Serializable
import kotlin.math.round

@Serializable
enum class MovementKind { WEIGHT_REPS, BODYWEIGHT_REPS, ASSISTED_BODYWEIGHT, DURATION, DISTANCE_DURATION }

sealed interface SetEdit {
    data class Weight(val kilograms: Double?) : SetEdit
    data class Reps(val count: Int?) : SetEdit
    data class Duration(val seconds: Int?) : SetEdit
    data class Distance(val meters: Double?) : SetEdit
    fun applyTo(values: SetValues): SetValues = when (this) {
        is Weight -> values.copy(weightKg = kilograms)
        is Reps -> values.copy(reps = count)
        is Duration -> values.copy(durationSeconds = seconds)
        is Distance -> values.copy(distanceMeters = meters)
    }
}

@Serializable
enum class WeightUnit {
    LB, KG;
    fun toKg(value: Double) = if (this == LB) value * 0.45359237 else value
    fun fromKg(value: Double) = if (this == LB) value / 0.45359237 else value
    val label get() = name.lowercase()
}

@Serializable
data class SetValues(
    val weightKg: Double? = null,
    val reps: Int? = null,
    val durationSeconds: Int? = null,
    val distanceMeters: Double? = null,
) {
    fun valid(kind: MovementKind): Boolean {
        if (weightKg?.let { !it.isFinite() || it !in 0.0..5000.0 } == true) return false
        if (reps?.let { it !in 0..10000 } == true) return false
        if (durationSeconds?.let { it !in 0..86400 } == true) return false
        if (distanceMeters?.let { !it.isFinite() || it !in 0.0..1_000_000.0 } == true) return false
        return when (kind) {
            MovementKind.WEIGHT_REPS, MovementKind.ASSISTED_BODYWEIGHT -> weightKg != null && (reps ?: 0) > 0 && durationSeconds == null && distanceMeters == null
            MovementKind.BODYWEIGHT_REPS -> (reps ?: 0) > 0 && weightKg == null && durationSeconds == null && distanceMeters == null
            MovementKind.DURATION -> (durationSeconds ?: 0) > 0 && weightKg == null && reps == null && distanceMeters == null
            MovementKind.DISTANCE_DURATION -> (durationSeconds ?: 0) > 0 && (distanceMeters ?: 0.0) > 0 && weightKg == null && reps == null
        }
    }

    companion object {
        fun defaults(kind: MovementKind) = when (kind) {
            MovementKind.WEIGHT_REPS, MovementKind.ASSISTED_BODYWEIGHT -> SetValues(weightKg = 0.0, reps = 10)
            MovementKind.BODYWEIGHT_REPS -> SetValues(reps = 10)
            MovementKind.DURATION -> SetValues(durationSeconds = 30)
            MovementKind.DISTANCE_DURATION -> SetValues(durationSeconds = 300, distanceMeters = 1000.0)
        }
    }
}

fun volume(kind: MovementKind, values: SetValues, completed: Boolean, warmUp: Boolean = false): Double =
    if (kind == MovementKind.WEIGHT_REPS && completed && !warmUp && values.valid(kind))
        (values.weightKg ?: 0.0) * (values.reps ?: 0) else 0.0

fun estimatedOneRepMax(kind: MovementKind, values: SetValues): Double? =
    if (kind == MovementKind.WEIGHT_REPS && values.valid(kind) && values.reps in 1..12)
        values.weightKg!! * (1 + values.reps!! / 30.0) else null

fun displayNumber(value: Double): String = (round(value * 100) / 100).toString().removeSuffix(".0")
fun durationLabel(seconds: Int) = "%d:%02d".format(seconds.coerceAtLeast(0) / 60, seconds.coerceAtLeast(0) % 60)
