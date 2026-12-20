package com.wei.workout.ui

import android.widget.NumberPicker
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.wei.workout.domain.*
import kotlin.math.roundToInt

data class NumericRequest(val title: String, val value: Double, val min: Double, val max: Double,
    val step: Double, val apply: (Double) -> Unit) {
    fun values(): List<Double> =
        (List(((max - min) / step).toInt() + 1) { min + it * step } + value).distinct().sorted()

    companion object {
        fun weight(value: Double, unit: WeightUnit, assistance: Boolean = false, apply: (Double) -> Unit) =
            NumericRequest("${if (assistance) "Assistance" else "Weight"} (${unit.label})", value, 0.0, maxOf(1000.0, value), 0.25, apply)
    }
}

@Composable fun NumericDialog(request: NumericRequest, dismiss: () -> Unit) {
    val values = remember(request) { request.values() }
    var index by remember(request) { mutableIntStateOf(values.indexOf(request.value)) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(request.title) },
        text = { Wheel(values.map(::displayNumber), index, request.title) { index = it } },
        confirmButton = { TextButton(onClick = { request.apply(values[index]); dismiss() }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } })
}

@Composable private fun Wheel(labels: List<String>, selected: Int, label: String, onSelect: (Int) -> Unit) {
    val callback by rememberUpdatedState(onSelect)
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    AndroidView(modifier = Modifier.width(120.dp).height(180.dp), factory = { context ->
        val themed = android.view.ContextThemeWrapper(context, if (dark) android.R.style.Theme_Material_Dialog_Alert else android.R.style.Theme_Material_Light_Dialog_Alert)
        NumberPicker(themed).apply {
            minValue = 0; maxValue = labels.lastIndex; displayedValues = labels.toTypedArray()
            wrapSelectorWheel = false; descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
            contentDescription = label
            setOnValueChangedListener { _, _, next -> callback(next) }
        }
    }, update = { if (it.value != selected) it.value = selected })
}

@Composable fun RestDialog(seconds: Int, dismiss: () -> Unit, apply: (Int) -> Unit) {
    var minutes by remember { mutableIntStateOf(seconds / 60) }
    var remainder by remember { mutableIntStateOf(seconds % 60) }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Rest for this exercise") }, text = {
        Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("Minutes"); Wheel((0..30).map(Int::toString), minutes, "Minutes") { minutes = it } }
            Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("Seconds"); Wheel((0..59).map { "%02d".format(it) }, remainder, "Seconds") { remainder = it } }
        }
    }, confirmButton = { TextButton(onClick = { apply(minutes * 60 + remainder); dismiss() }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } })
}

@Composable fun RpeDialog(value: Int?, label: String, dismiss: () -> Unit, apply: (Int?) -> Unit) {
    var selected by remember { mutableIntStateOf(value ?: 0) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(label) }, text = {
        Column { Text("Optional · 1 is very easy, 10 is maximum effort."); Wheel(listOf("Not rated") + (1..10).map(Int::toString), selected, label) { selected = it } }
    }, confirmButton = { TextButton(onClick = { apply(selected.takeIf { it > 0 }); dismiss() }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } })
}

@Composable fun ValuesEditor(kind: MovementKind, values: SetValues, unit: WeightUnit, onChange: (SetValues) -> Unit, modifier: Modifier = Modifier) {
    var request by remember { mutableStateOf<NumericRequest?>(null) }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (kind == MovementKind.WEIGHT_REPS || kind == MovementKind.ASSISTED_BODYWEIGHT) {
            val displayed = unit.fromKg(values.weightKg ?: 0.0)
            OutlinedButton(modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp), onClick = {
                request = NumericRequest.weight(displayed, unit, kind == MovementKind.ASSISTED_BODYWEIGHT) {
                    onChange(values.copy(weightKg = if (it == displayed) values.weightKg else unit.toKg(it)))
                }
            }) { Text("${displayNumber(displayed)} ${unit.label}") }
        }
        if (kind in listOf(MovementKind.WEIGHT_REPS, MovementKind.BODYWEIGHT_REPS, MovementKind.ASSISTED_BODYWEIGHT)) {
            OutlinedButton(modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp), onClick = {
                request = NumericRequest("Reps", (values.reps ?: 10).toDouble(), 1.0, maxOf(200.0, (values.reps ?: 10).toDouble()), 1.0) { onChange(values.copy(reps = it.toInt())) }
            }) { Text("${values.reps} reps") }
        }
        if (kind in listOf(MovementKind.DURATION, MovementKind.DISTANCE_DURATION)) {
            OutlinedButton(modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp), onClick = {
                request = NumericRequest("Duration (seconds)", (values.durationSeconds ?: 30).toDouble(), 1.0, maxOf(7200.0, (values.durationSeconds ?: 30).toDouble()), 1.0) { onChange(values.copy(durationSeconds = it.toInt())) }
            }) { Text(durationLabel(values.durationSeconds ?: 0)) }
        }
        if (kind == MovementKind.DISTANCE_DURATION) {
            OutlinedButton(modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp), onClick = {
                request = NumericRequest("Distance (meters)", values.distanceMeters ?: 1000.0, 10.0, 100000.0, 10.0) { onChange(values.copy(distanceMeters = it)) }
            }) { Text("${displayNumber(values.distanceMeters ?: 0.0)} m") }
        }
    }
    request?.let { NumericDialog(it) { request = null } }
}

@Composable fun SwipeSet(number: Int, delete: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val width = with(LocalDensity.current) { 64.dp.toPx() }
    var offset by remember { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.errorContainer)) {
        if (offset < -width / 2) IconButton(onClick = delete, modifier = Modifier.align(Alignment.CenterEnd).size(56.dp)) {
            Icon(Icons.Outlined.Delete, "Delete set $number", tint = MaterialTheme.colorScheme.error)
        }
        Row(Modifier.offset { IntOffset(offset.roundToInt(), 0) }.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
            .pointerInput(width) { detectHorizontalDragGestures(
                onDragEnd = { offset = if (offset < -width / 2) -width else 0f },
                onDragCancel = { offset = 0f },
                onHorizontalDrag = { change, drag -> change.consume(); offset = (offset + drag).coerceIn(-width, 0f) }
            ) }, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { offset = if (offset == 0f) -width else 0f }, contentPadding = PaddingValues(0.dp), modifier = Modifier.width(44.dp)) { Text("$number") }
            content()
        }
    }
}
