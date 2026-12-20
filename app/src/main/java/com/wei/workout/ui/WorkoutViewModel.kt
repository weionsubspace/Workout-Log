package com.wei.workout.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.wei.workout.WorkoutApplication
import com.wei.workout.data.*
import com.wei.workout.domain.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class AppData(
    val exercises: List<ExerciseEntity> = emptyList(), val routines: List<RoutineWithExercises> = emptyList(),
    val workouts: List<WorkoutWithExercises> = emptyList(), val unit: WeightUnit = WeightUnit.LB,
    val timer: RestTimerEntity? = null, val ready: Boolean = false,
) { val active get() = workouts.firstOrNull { it.workout.status == "ACTIVE" } }

sealed interface RestoreState {
    data object Closed : RestoreState
    data class Preview(val backup: BackupPayload) : RestoreState
    data class Applying(val backup: BackupPayload) : RestoreState
}

class WorkoutViewModel(application: Application, private val savedState: SavedStateHandle) : AndroidViewModel(application) {
    private val repo = (application as WorkoutApplication).repository
    val data = combine(repo.dao.observeExercises(), repo.dao.observeRoutines(), repo.dao.observeWorkouts(), repo.unit, repo.dao.observeTimer()) {
        ex, routines, workouts, unit, timer -> AppData(ex, routines, workouts, unit, timer, ex.isNotEmpty())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppData())
    val message = MutableStateFlow<String?>(null)
    val undo = MutableStateFlow<WorkoutSetEntity?>(null)
    val screen: StateFlow<String> = savedState.getStateFlow("screen", "Workout")
    val routineDraftText: StateFlow<String> = savedState.getStateFlow("routineDraft", "")
    private val mutableRestore = MutableStateFlow<RestoreState>(RestoreState.Closed)
    val restoreState: StateFlow<RestoreState> = mutableRestore.asStateFlow()
    val busy = MutableStateFlow(false)
    private val commands = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    init {
        viewModelScope.launch {
            for (command in commands) {
                busy.value = true
                try { command() } catch (e: CancellationException) { throw e }
                catch (e: Exception) { message.value = e.message ?: "Couldn't save the change. Please try again." }
                finally { busy.value = false }
            }
        }
        launch { repo.seed() }
    }
    private fun launch(block: suspend () -> Unit) { commands.trySend(block) }
    fun navigate(destination: String) { savedState["screen"] = destination }
    fun setRoutineDraft(draft: RoutineDraft?) { savedState["routineDraft"] = draft?.let { Json.encodeToString(it) } ?: "" }
    fun start(routineId: String?) = launch { repo.start(routineId); navigate("Logger") }
    fun addExercise(id: String) = launch { repo.addExercise(requireNotNull(data.value.active).workout.id, id) }
    fun addSet(id: String) = launch { repo.addSet(id) }
    fun changeSet(id: String, before: SetValues, after: SetValues) = launch {
        val edits = buildList {
            if (before.weightKg != after.weightKg) add(SetEdit.Weight(after.weightKg))
            if (before.reps != after.reps) add(SetEdit.Reps(after.reps))
            if (before.durationSeconds != after.durationSeconds) add(SetEdit.Duration(after.durationSeconds))
            if (before.distanceMeters != after.distanceMeters) add(SetEdit.Distance(after.distanceMeters))
        }
        repo.changeSet(id, edits)
    }
    fun complete(id: String, done: Boolean) = launch { repo.completeSet(id, done) }
    fun setRest(id: String, seconds: Int) = launch { repo.setRest(id, seconds) }
    fun exerciseRpe(id: String, value: Int?) = launch { repo.exerciseRpe(id, value) }
    fun workoutRpe(id: String, value: Int?) = launch { repo.workoutRpe(id, value) }
    fun timer(action: String) = launch { repo.changeTimer(action) }
    fun remaining(timer: RestTimerEntity) = repo.remaining(timer)
    fun deleteSet(id: String) = launch { undo.value = repo.deleteSet(id) }
    fun undo() = launch { undo.value?.let { repo.undoDelete(it) }; undo.value = null }
    fun finish(id: String) = launch { repo.finish(id); undo.value = null; navigate("Progress") }
    fun discard(id: String) = launch { repo.discard(id); undo.value = null; navigate("Workout") }
    fun saveRoutine(draft: RoutineDraft) = launch { repo.saveRoutine(draft); setRoutineDraft(null); navigate("Plans") }
    fun custom(name: String, muscle: String, equipment: String, kind: MovementKind, notes: String) = launch {
        repo.saveCustom(name, muscle, equipment, kind, notes); navigate("Bank")
    }
    fun setUnit(unit: WeightUnit) = launch { repo.setUnit(unit) }
    fun export(uri: Uri) = launch {
        val text = BackupCodec.encode(repo.backup())
        withContext(Dispatchers.IO) {
            requireNotNull(getApplication<Application>().contentResolver.openOutputStream(uri, "wt")) { "Cannot open backup destination." }
                .bufferedWriter().use { it.write(text) }
        }
        message.value = "Backup saved."
    }
    fun inspectRestore(uri: Uri) = launch {
        val text = withContext(Dispatchers.IO) {
            requireNotNull(getApplication<Application>().contentResolver.openInputStream(uri)).use {
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = it.read(buffer)
                    if (count < 0) break
                    require(output.size() + count <= BackupCodec.MAX_BYTES) { "Backup is too large." }
                    output.write(buffer, 0, count)
                }
                output.toString("UTF-8")
            }
        }
        val backup = repo.decodeBackup(text)
        if (mutableRestore.value !is RestoreState.Applying) mutableRestore.value = RestoreState.Preview(backup)
    }
    fun cancelRestore() {
        if (mutableRestore.value is RestoreState.Preview) mutableRestore.value = RestoreState.Closed
    }
    fun confirmRestore() {
        val preview = mutableRestore.value as? RestoreState.Preview ?: return
        mutableRestore.value = RestoreState.Applying(preview.backup)
        launch {
            try {
                repo.restore(preview.backup)
                mutableRestore.value = RestoreState.Closed
                undo.value = null
                setRoutineDraft(null)
                navigate("Workout")
                message.value = "Backup restored. Rest timer is stopped."
            } catch (e: Exception) {
                mutableRestore.value = preview
                throw e
            }
        }
    }
}
