package com.wei.workout

import com.wei.workout.domain.*
import org.junit.Assert.*
import org.junit.Test

class TrainingTest {
    @Test fun unitsRoundTripWithoutDisplayRounding() {
        for (value in listOf(0.0, 2.5, 45.0, 137.5, 500.0)) assertEquals(value, WeightUnit.LB.fromKg(WeightUnit.LB.toKg(value)), 0.0000001)
    }
    @Test fun timedAndAssistedSetsDoNotInflateVolume() {
        assertEquals(400.0, volume(MovementKind.WEIGHT_REPS, SetValues(weightKg = 50.0, reps = 8), true), 0.0)
        assertEquals(0.0, volume(MovementKind.ASSISTED_BODYWEIGHT, SetValues(weightKg = 50.0, reps = 8), true), 0.0)
        assertEquals(0.0, volume(MovementKind.WEIGHT_REPS, SetValues(weightKg = 50.0, reps = 8), false), 0.0)
        assertEquals(0.0, volume(MovementKind.WEIGHT_REPS, SetValues(weightKg = 50.0, reps = 8), true, true), 0.0)
        assertNull(estimatedOneRepMax(MovementKind.WEIGHT_REPS, SetValues(weightKg = 50.0, reps = 20)))
    }
    @Test fun eachMovementKindRejectsHiddenOrMissingFields() {
        MovementKind.entries.forEach { assertTrue(SetValues.defaults(it).valid(it)) }
        assertFalse(SetValues(durationSeconds = 30, weightKg = 20.0).valid(MovementKind.DURATION))
        assertFalse(SetValues(reps = 10).valid(MovementKind.WEIGHT_REPS))
        assertFalse(SetValues(durationSeconds = 60).valid(MovementKind.DISTANCE_DURATION))
        assertFalse(SetValues(weightKg = Double.NaN, reps = 8).valid(MovementKind.WEIGHT_REPS))
    }
}
