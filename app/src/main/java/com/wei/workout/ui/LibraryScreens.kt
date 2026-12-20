package com.wei.workout.ui

import android.graphics.Paint
import android.graphics.Picture
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.caverock.androidsvg.SVG
import com.wei.workout.data.ExerciseEntity
import com.wei.workout.domain.MovementKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun ExerciseBank(
    exercises: List<ExerciseEntity>,
    guide: (String) -> Unit,
    add: (ExerciseEntity) -> Unit,
    create: () -> Unit,
    canAdd: Boolean,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val matches = remember(exercises, query) {
        val terms = query.trim().split(Regex("\\s+")).filter(String::isNotEmpty)
        exercises.filter { exercise ->
            val searchable = listOf(exercise.name, exercise.muscle, exercise.secondaryMuscles, exercise.equipment).joinToString(" ")
            terms.all { searchable.contains(it, ignoreCase = true) }
        }.sortedBy { it.name.lowercase() }
    }
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("${exercises.count { !it.custom }} built-in · ${exercises.count { it.custom }} custom", style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("Search name, muscle or equipment") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(onClick = create, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("+ New exercise") }
        }
        item { Text("${matches.size} matching exercises", style = MaterialTheme.typography.labelMedium) }
        if (matches.isEmpty()) item { Text("No matches. Try another search or add a custom exercise.") }
        items(matches, key = { it.id }) { exercise ->
            Card(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable { guide(exercise.id) }.padding(16.dp)) {
                        Text(exercise.name, style = MaterialTheme.typography.titleMedium)
                        Text("${exercise.muscle} · ${exercise.equipment}", style = MaterialTheme.typography.bodySmall)
                        Text(if (exercise.custom) "Custom exercise" else "Offline movement guide", style = MaterialTheme.typography.labelSmall)
                    }
                    if (canAdd) IconButton(onClick = { add(exercise) }, modifier = Modifier.padding(end = 8.dp)) {
                        Icon(Icons.Outlined.Add, "Add ${exercise.name}")
                    }
                }
            }
        }
    }
}

private sealed interface GuideFrames {
    data object Loading : GuideFrames
    data class Ready(val pictures: List<Picture>) : GuideFrames
    data object Unavailable : GuideFrames
}

@Composable
fun ExerciseGuide(ex: ExerciseEntity) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val motionAllowed = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
    var playing by rememberSaveable(ex.id) { mutableStateOf(motionAllowed) }
    var resumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var frame by remember(ex.id) { mutableIntStateOf(0) }
    var showLicense by rememberSaveable { mutableStateOf(false) }
    val frames by produceState<GuideFrames>(GuideFrames.Loading, ex.slug) {
        value = withContext(Dispatchers.IO) {
            val slug = ex.slug
            if (slug == null || !slug.matches(Regex("[a-z0-9-]+"))) GuideFrames.Unavailable
            else try {
                GuideFrames.Ready((1..3).map { number ->
                    context.assets.open("guide/$slug/frame-$number.svg").use { SVG.getFromInputStream(it).renderToPicture() }
                })
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { GuideFrames.Unavailable }
        }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ -> resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(playing, resumed, frames) {
        if (playing && resumed && frames is GuideFrames.Ready) {
            while (true) { delay(650); frame = (frame + 1) % 4 }
        }
    }
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Text(ex.name, style = MaterialTheme.typography.headlineMedium)
            Text("${ex.muscle} · ${ex.equipment}")
        }
        item {
            when (val state = frames) {
                GuideFrames.Loading -> CircularProgressIndicator()
                GuideFrames.Unavailable -> Text(if (ex.custom) "No animation is attached to this custom exercise." else "This movement guide could not be loaded.")
                is GuideFrames.Ready -> {
                    val ink = MaterialTheme.colorScheme.onSurface.toArgb()
                    val picture = state.pictures[listOf(0, 1, 2, 1)[frame]]
                    Canvas(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .semantics { contentDescription = "${ex.name} movement demonstration in three poses" }) {
                        drawIntoCanvas { canvas ->
                            val native = canvas.nativeCanvas
                            val layer = native.saveLayer(0f, 0f, size.width, size.height, Paint().apply {
                                colorFilter = PorterDuffColorFilter(ink, PorterDuff.Mode.SRC_IN)
                            })
                            val scale = minOf(size.width / picture.width, size.height / picture.height)
                            native.translate((size.width - picture.width * scale) / 2, (size.height - picture.height * scale) / 2)
                            native.scale(scale, scale)
                            native.drawPicture(picture)
                            native.restoreToCount(layer)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (playing) "Movement loop" else "Paused", style = MaterialTheme.typography.labelMedium)
                        FilledTonalButton(onClick = { playing = !playing }) { Text(if (playing) "Pause" else "Play") }
                    }
                }
            }
        }
        if (ex.secondaryMuscles.isNotBlank()) item {
            Text("Secondary muscles", style = MaterialTheme.typography.titleMedium)
            Text(ex.secondaryMuscles)
        }
        item {
            Text(if (ex.custom) "Your notes" else "Instructions", style = MaterialTheme.typography.titleMedium)
            Text(ex.notes.ifBlank { if (ex.custom) "No notes added." else "Written instructions are not included in this exercise catalog." })
        }
        if (!ex.custom) item {
            Text("Artwork by Bryl Lim and Everkinetic. Licensed under CC BY-SA 4.0.", style = MaterialTheme.typography.bodySmall)
            Text("Adapted as a looping sequence with theme recoloring.", style = MaterialTheme.typography.bodySmall)
            ex.sourceChanges?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            TextButton(onClick = { showLicense = true }) { Text("Read artwork license offline") }
            TextButton(onClick = { uriHandler.openUri("https://github.com/bryllim/workout-guide") }) { Text("Workout Guide source") }
            ex.sourceUrl?.let { source -> TextButton(onClick = { uriHandler.openUri(source) }) { Text("Original pose source") } }
        }
    }
    if (showLicense) {
        val license by produceState<String?>(null) {
            value = withContext(Dispatchers.IO) {
                try { context.assets.open("licenses/LICENSE-ASSETS").bufferedReader().use { it.readText() } }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { "License file unavailable. Artwork is licensed under CC BY-SA 4.0." }
            }
        }
        AlertDialog(onDismissRequest = { showLicense = false }, title = { Text("CC BY-SA 4.0") },
            text = { Text(license ?: "Loading license…", modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall) },
            confirmButton = { TextButton(onClick = { showLicense = false }) { Text("Close") } })
    }
}

private val muscleOptions = listOf("Chest", "Back", "Upper Back", "Lower Back", "Lats", "Shoulders", "Rear Delts", "Legs", "Quads", "Hamstrings", "Glutes", "Calves", "Adductors", "Hips", "Posterior Chain", "Arms", "Biceps", "Triceps", "Forearms", "Core", "Full body", "Mobility")
private val equipmentOptions = listOf("Barbell", "Dumbbell", "Machine", "Cable", "Bodyweight", "Kettlebell", "Resistance Band", "Bench", "Box", "Chair", "Doorway", "Plate", "Pull-up Bar", "Stability Ball", "Towel", "Wall", "Cardio", "Other")
private fun kindLabel(kind: MovementKind) = when (kind) {
    MovementKind.WEIGHT_REPS -> "Weight and reps"
    MovementKind.BODYWEIGHT_REPS -> "Bodyweight reps"
    MovementKind.ASSISTED_BODYWEIGHT -> "Assistance and reps"
    MovementKind.DURATION -> "Duration"
    MovementKind.DISTANCE_DURATION -> "Distance and duration"
}

@Composable
fun CustomExerciseForm(busy: Boolean, save: (String, String, String, MovementKind, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var muscle by rememberSaveable { mutableStateOf(muscleOptions.first()) }
    var equipment by rememberSaveable { mutableStateOf("Dumbbell") }
    var kind by rememberSaveable { mutableStateOf(MovementKind.WEIGHT_REPS) }
    var notes by rememberSaveable { mutableStateOf("") }
    val valid = name.isNotBlank() && name.length <= 80 && notes.length <= 500
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Text("New exercise", style = MaterialTheme.typography.headlineMedium); Text("Save it to your bank for any workout or routine.") }
        item { OutlinedTextField(name, { name = it.take(80) }, label = { Text("Exercise name") }, singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !busy) }
        item { ChoiceField("Tracking", kindLabel(kind), MovementKind.entries, ::kindLabel, !busy) { kind = it } }
        item { ChoiceField("Primary muscle", muscle, muscleOptions, { it }, !busy) { muscle = it } }
        item { ChoiceField("Equipment", equipment, equipmentOptions, { it }, !busy) { equipment = it } }
        item { OutlinedTextField(notes, { notes = it.take(500) }, label = { Text("Notes or form reminders, optional") }, minLines = 3, supportingText = { Text("${notes.length}/500") }, modifier = Modifier.fillMaxWidth(), enabled = !busy) }
        item { Button(onClick = { save(name, muscle, equipment, kind, notes) }, enabled = valid && !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Saving…" else "Save to exercise bank") } }
    }
}

@Composable
private fun <T> ChoiceField(label: String, value: String, options: List<T>, name: (T) -> String, enabled: Boolean, select: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Box {
            OutlinedButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                Text(value, Modifier.weight(1f)); Icon(Icons.Outlined.ArrowDropDown, null)
            }
            DropdownMenu(expanded, { expanded = false }, modifier = Modifier.heightIn(max = 320.dp)) {
                options.forEach { option -> DropdownMenuItem(text = { Text(name(option)) }, onClick = { select(option); expanded = false }) }
            }
        }
    }
}
