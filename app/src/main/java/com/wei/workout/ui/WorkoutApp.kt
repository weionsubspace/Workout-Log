package com.wei.workout.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wei.workout.data.*
import com.wei.workout.domain.*
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun WorkoutApp(vm: WorkoutViewModel) {
    val data by vm.data.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val undo by vm.undo.collectAsStateWithLifecycle()
    val restore by vm.restoreState.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val screen by vm.screen.collectAsStateWithLifecycle()
    var bankReturn by rememberSaveable { mutableStateOf("Logger") }
    var detailReturn by rememberSaveable { mutableStateOf("Bank") }
    var detailId by rememberSaveable { mutableStateOf("") }
    var historyId by rememberSaveable { mutableStateOf("") }
    val draftText by vm.routineDraftText.collectAsStateWithLifecycle()
    var confirmDiscard by remember { mutableStateOf(false) }
    var confirmDraft by remember { mutableStateOf(false) }
    var errorShown by remember { mutableStateOf<String?>(null) }
    val snack = remember { SnackbarHostState() }
    val screenState = rememberSaveableStateHolder()
    val draft = remember(draftText) { draftText.takeIf { it.isNotBlank() }?.let { Json.decodeFromString<RoutineDraft>(it) } }
    fun setDraft(next: RoutineDraft) { vm.setRoutineDraft(next) }
    fun openBank(caller: String) { bankReturn = caller; vm.navigate("Bank") }
    fun openDetail(id: String, caller: String) { detailId = id; detailReturn = caller; vm.navigate("Guide") }
    fun back() {
        when (screen) {
            "Guide" -> vm.navigate(detailReturn)
            "Custom" -> vm.navigate("Bank")
            "Bank" -> vm.navigate(bankReturn)
            "Routine" -> confirmDraft = true
            "Finish" -> vm.navigate("Logger")
            "History" -> vm.navigate("Progress")
            else -> vm.navigate("Workout")
        }
    }
    BackHandler(screen !in listOf("Workout", "Plans", "Progress")) { back() }
    LaunchedEffect(message) { message?.let { errorShown = it; vm.message.value = null } }
    LaunchedEffect(undo?.id) {
        if (undo != null && snack.showSnackbar("Set removed", "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) vm.undo()
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::export) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::inspectRestore) }
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    MaterialTheme(colorScheme = if (dark) darkColorScheme(primary = androidx.compose.ui.graphics.Color(0xFFB1D49E))
        else lightColorScheme(primary = androidx.compose.ui.graphics.Color(0xFF356B32))) {
        Scaffold(snackbarHost = { SnackbarHost(snack) }, topBar = {
            TopAppBar(title = { Text(when (screen) { "Bank" -> "Exercise bank"; "Logger" -> data.active?.workout?.title ?: "Workout"; "Guide" -> "Exercise guide"; "Routine" -> "Edit routine"; else -> screen }) },
                navigationIcon = { if (screen !in listOf("Workout", "Plans", "Progress")) IconButton(onClick = ::back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                actions = {
                    if (screen in listOf("Workout", "Plans", "Progress")) IconButton(onClick = { vm.navigate("Settings") }) { Icon(Icons.Outlined.Settings, "Settings") }
                    if (screen == "Logger" && data.active != null) {
                        TextButton(onClick = { confirmDiscard = true }) { Text("Discard") }
                        TextButton(onClick = { vm.navigate("Finish") }) { Text("Finish") }
                    }
                })
        }, bottomBar = {
            if (screen in listOf("Workout", "Plans", "Progress")) Column {
                if (data.active != null) FilledTonalButton(onClick = { vm.navigate("Logger") }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Text("Resume ${data.active!!.workout.title}") }
                NavigationBar {
                    listOf("Workout" to Icons.Outlined.FitnessCenter, "Plans" to Icons.Outlined.CalendarMonth, "Progress" to Icons.Outlined.BarChart).forEach { (name, icon) ->
                        NavigationBarItem(selected = screen == name, onClick = { vm.navigate(name) }, icon = { Icon(icon, null) }, label = { Text(name) })
                    }
                }
            }
        }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                if (!data.ready) Column(Modifier.padding(24.dp)) { CircularProgressIndicator(); Text("Loading your exercise bank…") }
                else screenState.SaveableStateProvider(screen) { when (screen) {
                    "Workout" -> Home(data, start = { vm.start(it) }, bank = { openBank("Workout") })
                    "Plans" -> RoutineList(data, create = { setDraft(RoutineDraft()); vm.navigate("Routine") }, edit = { routine ->
                        setDraft(RoutineDraft(routine.routine.id, routine.routine.title, routine.exercises.sortedBy { it.exercise.orderIndex }.map { entry ->
                            DraftExercise(entry.exercise.id, data.exercises.first { it.id == entry.exercise.exerciseId }, entry.exercise.restSeconds, entry.sets.sortedBy { it.orderIndex }.map { it.values })
                        })); vm.navigate("Routine")
                    }, start = { vm.start(it) })
                    "Routine" -> draft?.let { RoutineEditor(it, data.unit, ::setDraft, { openBank("Routine") }, { vm.saveRoutine(it) }, busy) }
                    "Bank" -> ExerciseBank(data.exercises, guide = { openDetail(it, "Bank") }, add = { ex ->
                        when (bankReturn) {
                            "Routine" -> { draft?.let { setDraft(it.copy(exercises = it.exercises + DraftExercise(exercise = ex))) }; vm.navigate("Routine") }
                            "Logger" -> { vm.addExercise(ex.id); vm.navigate("Logger") }
                            else -> openDetail(ex.id, "Bank")
                        }
                    }, create = { screenState.removeState("Custom"); vm.navigate("Custom") }, canAdd = bankReturn in listOf("Routine", "Logger"))
                    "Guide" -> data.exercises.firstOrNull { it.id == detailId }?.let { ExerciseGuide(it) }
                    "Custom" -> CustomExerciseForm(busy) { name, muscle, equipment, kind, notes -> vm.custom(name, muscle, equipment, kind, notes) }
                    "Logger" -> data.active?.let { Logger(it, data, vm, { openBank("Logger") }, { openDetail(it, "Logger") }) }
                        ?: Text("No active workout. Start one from Workout.", Modifier.padding(24.dp))
                    "Finish" -> data.active?.let { Finish(it, data.unit, vm, { vm.navigate("Logger") }, { vm.finish(it.workout.id) }, busy) }
                        ?: Column(Modifier.padding(24.dp)) {
                            Text("There is no active workout to finish.")
                            TextButton(onClick = { vm.navigate("Progress") }) { Text("View workout history") }
                        }
                    "Progress" -> HistoryList(data) { historyId = it; vm.navigate("History") }
                    "History" -> data.workouts.firstOrNull { it.workout.id == historyId }?.let { WorkoutHistory(it, data.unit) }
                    "Settings" -> SettingsScreen(data.unit, vm::setUnit, { export.launch("workout-backup.json") }, { import.launch(arrayOf("application/json", "text/plain")) })
                } }
            }
        }
        errorShown?.let { AlertDialog(onDismissRequest = { errorShown = null }, title = { Text("Workout") }, text = { Text(it) }, confirmButton = { TextButton(onClick = { errorShown = null }) { Text("OK") } }) }
        if (confirmDiscard) AlertDialog(onDismissRequest = { confirmDiscard = false }, title = { Text("Discard this workout?") }, text = { Text("Its sets and rest timer will be removed. Completed history is kept.") },
            confirmButton = { TextButton(onClick = { data.active?.let { vm.discard(it.workout.id) }; confirmDiscard = false }) { Text("Discard") } }, dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep workout") } })
        if (confirmDraft) AlertDialog(onDismissRequest = { confirmDraft = false }, title = { Text("Leave the routine editor?") }, text = { Text("Unsaved edits will be discarded.") },
            confirmButton = { TextButton(onClick = { vm.setRoutineDraft(null); vm.navigate("Plans"); confirmDraft = false }) { Text("Discard edits") } }, dismissButton = { TextButton(onClick = { confirmDraft = false }) { Text("Keep editing") } })
        val restoreBackup = when (val state = restore) {
            RestoreState.Closed -> null
            is RestoreState.Preview -> state.backup
            is RestoreState.Applying -> state.backup
        }
        restoreBackup?.let { backup ->
            val applying = restore is RestoreState.Applying
            AlertDialog(onDismissRequest = vm::cancelRestore,
                properties = DialogProperties(dismissOnBackPress = !applying, dismissOnClickOutside = !applying),
                title = { Text(if (applying) "Restoring backup" else "Replace local data?") },
                text = {
                    if (applying) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator()
                        Text("Replacing local data. Please wait until restoration finishes.")
                    } else Text("Verified backup: ${backup.workouts.size} workouts, ${backup.routines.size} routines, ${backup.customExercises.size} custom exercises. Replaces current data and stops the rest timer. This cannot be undone.")
                },
                confirmButton = { TextButton(enabled = !busy && !applying, onClick = vm::confirmRestore) { Text(if (applying) "Restoring…" else "Replace data") } },
                dismissButton = { TextButton(enabled = !applying, onClick = vm::cancelRestore) { Text("Cancel") } })
        }
    }
}

@Composable private fun Home(data: AppData, start: (String?) -> Unit, bank: () -> Unit) {
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Text("Ready when you are.", style = MaterialTheme.typography.headlineLarge) }
        item { Text("Your training stays on this device.") }
        item { Button(onClick = { start(null) }, enabled = data.active == null, modifier = Modifier.fillMaxWidth()) { Text("Start empty workout") } }
        item { OutlinedButton(onClick = bank, modifier = Modifier.fillMaxWidth()) { Text("Browse ${data.exercises.size} exercises") } }
        item { Text("Your routines", style = MaterialTheme.typography.titleLarge) }
        if (data.routines.isEmpty()) item { Text("Create your first routine in Plans, or start an empty workout.") }
        items(data.routines, key = { it.routine.id }) { r -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
            Text(r.routine.title, style = MaterialTheme.typography.titleMedium); Text("${r.exercises.size} exercises")
            TextButton(onClick = { start(r.routine.id) }, enabled = data.active == null) { Text("Start workout") }
        } } }
    }
}

@Composable private fun RoutineList(data: AppData, create: () -> Unit, edit: (RoutineWithExercises) -> Unit, start: (String) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Routines", style = MaterialTheme.typography.headlineMedium); Text("Build reusable workouts. Scheduled plans follow in the next milestone.") }
        item { Button(onClick = create) { Text("New routine") } }
        items(data.routines, key = { it.routine.id }) { r -> Card(Modifier.fillMaxWidth().clickable { edit(r) }) { Column(Modifier.padding(16.dp)) {
            Text(r.routine.title, style = MaterialTheme.typography.titleLarge); Text("${r.exercises.size} exercises · ${r.exercises.sumOf { it.sets.size }} sets")
            Row { TextButton(onClick = { edit(r) }) { Text("Edit") }; TextButton(onClick = { start(r.routine.id) }, enabled = data.active == null) { Text("Start") } }
        } } }
    }
}

@Composable private fun Logger(workout: WorkoutWithExercises, data: AppData, vm: WorkoutViewModel, add: () -> Unit, guide: (String) -> Unit) {
    var rest by remember { mutableStateOf<WorkoutExerciseEntity?>(null) }
    var effort by remember { mutableStateOf<WorkoutExerciseEntity?>(null) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text("Changes save automatically. Use Back to minimize.", style = MaterialTheme.typography.bodySmall) }
        data.timer?.takeIf { it.workoutId == workout.workout.id }?.let { timer -> item { RestTimer(timer, vm) } }
        items(workout.exercises.sortedBy { it.exercise.orderIndex }, key = { it.exercise.id }) { entry ->
            val ex = entry.exercise
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(ex.name, style = MaterialTheme.typography.titleLarge); Text(ex.muscle, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { guide(ex.exerciseId) }) { Text("View movement guide") }
                if (ex.equipment == "Dumbbell") Text("Weight per dumbbell; unilateral reps per side", style = MaterialTheme.typography.labelSmall)
                if (ex.kind == MovementKind.ASSISTED_BODYWEIGHT) Text("Weight is assistance", style = MaterialTheme.typography.labelSmall)
                TextButton(onClick = { rest = ex }) { Text("Rest · ${durationLabel(ex.restSeconds)}") }
                entry.sets.sortedBy { it.orderIndex }.forEachIndexed { index, set -> key(set.id) {
                    SwipeSet(index + 1, { vm.deleteSet(set.id) }) {
                        ValuesEditor(ex.kind, set.values, data.unit, { vm.changeSet(set.id, set.values, it) }, Modifier.weight(1f))
                        Checkbox(checked = set.completed, onCheckedChange = { vm.complete(set.id, it) })
                    }
                } }
                TextButton(onClick = { vm.addSet(ex.id) }) { Text("+ Add set") }
                TextButton(onClick = { effort = ex }) { Text("Exercise RPE · ${ex.exerciseRpe ?: "Optional"}", style = MaterialTheme.typography.labelMedium) }
            } }
        }
        item { Button(onClick = add, modifier = Modifier.fillMaxWidth()) { Text("+ Add exercise") } }
    }
    rest?.let { ex -> RestDialog(ex.restSeconds, { rest = null }) { vm.setRest(ex.id, it) } }
    effort?.let { ex -> RpeDialog(ex.exerciseRpe, "Exercise RPE", { effort = null }) { vm.exerciseRpe(ex.id, it) } }
}

@Composable private fun RestTimer(timer: RestTimerEntity, vm: WorkoutViewModel) {
    var seconds by remember(timer) { mutableIntStateOf(vm.remaining(timer)) }
    LaunchedEffect(timer) { while (true) { seconds = vm.remaining(timer); delay(250) } }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(12.dp)) {
            Text(timer.name); Text(if (seconds == 0) "Rest complete" else durationLabel(seconds), style = MaterialTheme.typography.headlineMedium)
            Text("In-app timer · background alerts coming next", style = MaterialTheme.typography.labelSmall)
            Row { TextButton(onClick = { vm.timer("minus") }) { Text("−15s") }; TextButton(onClick = { vm.timer("pause") }) { Text(if (timer.pausedSeconds == null) "Pause" else "Resume") }; TextButton(onClick = { vm.timer("plus") }) { Text("+15s") }; TextButton(onClick = { vm.timer("skip") }) { Text("Skip") } }
        }
    }
}

@Composable private fun Finish(w: WorkoutWithExercises, unit: WeightUnit, vm: WorkoutViewModel, back: () -> Unit, save: () -> Unit, busy: Boolean) {
    var effort by remember { mutableStateOf(false) }
    val sets = w.exercises.flatMap { it.sets }; val completed = sets.count { it.completed }
    val volumeKg = w.exercises.sumOf { ex -> ex.sets.sumOf { volume(ex.exercise.kind, it.values, it.completed) } }
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text("How was your workout?", style = MaterialTheme.typography.headlineMedium) }
        item { Text("$completed completed sets · ${displayNumber(unit.fromKg(volumeKg))} ${unit.label} volume") }
        item { OutlinedButton(onClick = { effort = true }) { Text("Workout RPE · ${w.workout.workoutRpe ?: "Optional"}") } }
        items(w.exercises, key = { it.exercise.id }) { Text("${it.exercise.name}: ${it.exercise.exerciseRpe?.let { "$it/10" } ?: "Not rated"}") }
        if (sets.size > completed) item { Text("${sets.size - completed} unfinished sets will be omitted. They will not be marked complete.") }
        item { Button(onClick = save, enabled = completed > 0 && !busy, modifier = Modifier.fillMaxWidth()) { Text("Save workout") } }
        item { TextButton(onClick = back) { Text("Return to logging") } }
    }
    if (effort) RpeDialog(w.workout.workoutRpe, "Workout RPE", { effort = false }) { vm.workoutRpe(w.workout.id, it) }
}

private fun dateLabel(epoch: Long) = DateTimeFormatter.ofPattern("MMM d, yyyy · HH:mm").format(Instant.ofEpochMilli(epoch).atZone(ZoneId.systemDefault()))
@Composable private fun HistoryList(data: AppData, open: (String) -> Unit) {
    val history = data.workouts.filter { it.workout.status == "COMPLETED" }
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("${history.size} completed workouts", style = MaterialTheme.typography.headlineMedium) }
        if (history.isEmpty()) item { Text("Complete your first workout to see your history here.") }
        items(history, key = { it.workout.id }) { w -> Card(Modifier.fillMaxWidth().clickable { open(w.workout.id) }) { Column(Modifier.padding(16.dp)) {
            Text(w.workout.title, style = MaterialTheme.typography.titleLarge); Text(dateLabel(w.workout.startTime)); Text("${w.exercises.sumOf { it.sets.size }} sets · RPE ${w.workout.workoutRpe ?: "Not rated"}")
        } } }
    }
}
@Composable private fun WorkoutHistory(w: WorkoutWithExercises, unit: WeightUnit) {
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text(w.workout.title, style = MaterialTheme.typography.headlineMedium); Text(dateLabel(w.workout.startTime)) }
        items(w.exercises.sortedBy { it.exercise.orderIndex }, key = { it.exercise.id }) { ex -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
            Text(ex.exercise.name, fontWeight = FontWeight.Bold)
            ex.sets.sortedBy { it.orderIndex }.forEachIndexed { n, set ->
                val v = set.values
                Text("${n + 1}. " + listOfNotNull(v.weightKg?.let { "${displayNumber(unit.fromKg(it))} ${unit.label}" }, v.reps?.let { "$it reps" }, v.durationSeconds?.let(::durationLabel), v.distanceMeters?.let { "${displayNumber(it)} m" }).joinToString(" × "))
            }
            Text("Exercise RPE: ${ex.exercise.exerciseRpe ?: "Not rated"}")
        } } }
    }
}
@Composable private fun SettingsScreen(unit: WeightUnit, changeUnit: (WeightUnit) -> Unit, export: () -> Unit, restore: () -> Unit) {
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Text("Weight units", style = MaterialTheme.typography.titleLarge); Row { WeightUnit.entries.forEach { value -> FilterChip(selected = unit == value, onClick = { changeUnit(value) }, label = { Text(value.label) }, modifier = Modifier.padding(end = 8.dp)) } } }
        item { Text("Local backup", style = MaterialTheme.typography.titleLarge); Text("Save routines, workouts, custom exercises and units. Choose a location you control.") }
        item { Button(onClick = export) { Text("Create backup") }; OutlinedButton(onClick = restore) { Text("Restore backup") } }
        item { Text("Health Connect", style = MaterialTheme.typography.titleLarge); Text("Not connected. Export support is planned for the next milestone.") }
        item { Text("Exercise artwork", style = MaterialTheme.typography.titleLarge); Text("Workout Guide by Bryl Lim and Everkinetic · CC BY-SA 4.0. Credits and original sources are available in every movement guide. All 302 guides work offline.") }
    }
}
