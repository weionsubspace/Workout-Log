package com.wei.workout

import com.wei.workout.domain.WeightUnit
import com.wei.workout.ui.NumericRequest
import org.junit.Assert.*
import org.junit.Test

class NumericPickerTest {
    @Test fun newSetsCanSelectCommonLoadsInEitherUnit() {
        for (unit in WeightUnit.entries) {
            val request = NumericRequest.weight(0.0, unit) {}
            val options = request.values()
            for (load in listOf(0.25, 0.5, 1.0, 2.0, 8.0, 12.0, 16.0, 24.0, 45.0, 137.5)) {
                assertTrue("$load ${unit.label} must be selectable", load in options)
            }
        }
    }

    @Test fun selectingCurrentConvertedWeightPreservesItsPrecision() {
        val converted = WeightUnit.LB.fromKg(8.0)
        var selected = -1.0
        val request = NumericRequest.weight(converted, WeightUnit.LB) { selected = it }
        val options = request.values()
        request.apply(options.single { it == converted })
        assertEquals(converted, selected, 0.0)
        assertEquals(options.distinct().sorted(), options)
    }
}
