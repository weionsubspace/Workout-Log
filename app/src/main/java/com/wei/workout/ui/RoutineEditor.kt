package com.wei.workout.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wei.workout.data.DraftExercise
import com.wei.workout.data.RoutineDraft
import com.wei.workout.domain.SetValues
import com.wei.workout.domain.WeightUnit
import com.wei.workout.domain.durationLabel

@Composable
fun RoutineEditor(
    draft: RoutineDraft,
    unit: WeightUnit,
    change: (RoutineDraft) -> Unit,
    add: () -> Unit,
    save: () -> Unit,
    busy: Boolean,
) {
    var restId by remember { mutableStateOf<String?>(null) }
    fun updateExercise(id: String, update: (DraftExercise) -> DraftExercise) {
        change(draft.copy(exercises = draft.exercises.map { if (it.id == id) update(it) else it }))
    }
    fun move(index: Int, target: Int) {
        if (target !in draft.exercises.indices) return
        val reordered = draft.exercises.toMutableList()
        val entry = reordered.removeAt(index)
        reordered.add(target, entry)
        change(draft.copy(exercises = reordered))
    }
    val valid = draft.title.isNotBlank() && draft.title.length <= 80 && draft.exercises.isNotEmpty() &&
        draft.exercises.all { entry -> entry.sets.isNotEmpty() && entry.sets.all { it.valid(entry.exercise.kind) } }
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            OutlinedTextField(draft.title, { change(draft.copy(title = it.take(80))) }, label = { Text("Routine name") },
                singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
            Text("Changes apply to future workouts that use this routine. Active workouts keep their existing sets.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        }
        if (draft.exercises.isEmpty()) item { Text("Add your first exercise to build this routine.") }
        itemsIndexed(draft.exercises, key = { _, entry -> entry.id }) { index, entry ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(entry.exercise.name, style = MaterialTheme.typography.titleLarge)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(entry.exercise.muscle, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        IconButton(onClick = { move(index, index - 1) }, enabled = index > 0 && !busy) { Icon(Icons.Outlined.ArrowUpward, "Move ${entry.exercise.name} up") }
                        IconButton(onClick = { move(index, index + 1) }, enabled = index < draft.exercises.lastIndex && !busy) { Icon(Icons.Outlined.ArrowDownward, "Move ${entry.exercise.name} down") }
                    }
                    TextButton(onClick = { restId = entry.id }, enabled = !busy) { Text("Rest · ${durationLabel(entry.restSeconds)}") }
                    if (entry.exercise.equipment == "Dumbbell") Text("Weight per dumbbell; unilateral reps per side", style = MaterialTheme.typography.labelSmall)
                    entry.sets.forEachIndexed { setIndex, values ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${setIndex + 1}", modifier = Modifier.width(20.dp))
                            ValuesEditor(entry.exercise.kind, values, unit, { next ->
                                updateExercise(entry.id) { current -> current.copy(sets = current.sets.mapIndexed { n, old -> if (n == setIndex) next else old }) }
                            }, Modifier.weight(1f))
                            IconButton(onClick = { updateExercise(entry.id) { current -> current.copy(sets = current.sets.filterIndexed { n, _ -> n != setIndex }) } }, enabled = !busy) {
                                Icon(Icons.Outlined.Delete, "Remove ${entry.exercise.name} set ${setIndex + 1}")
                            }
                        }
                    }
                    if (entry.sets.isEmpty()) Text("Add a target set before saving.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { updateExercise(entry.id) { current -> current.copy(sets = current.sets + (current.sets.lastOrNull() ?: SetValues.defaults(current.exercise.kind))) } }, enabled = !busy) { Text("+ Add set") }
                    TextButton(onClick = { change(draft.copy(exercises = draft.exercises.filterNot { it.id == entry.id })) }, enabled = !busy) { Text("Remove exercise") }
                }
            }
        }
        item { OutlinedButton(onClick = add, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("+ Add exercise") } }
        item { Button(onClick = save, enabled = valid && !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Saving…" else "Save routine") } }
    }
    restId?.let { id ->
        draft.exercises.firstOrNull { it.id == id }?.let { entry ->
            RestDialog(entry.restSeconds, { restId = null }) { seconds -> updateExercise(id) { it.copy(restSeconds = seconds) } }
        }
    }
}
