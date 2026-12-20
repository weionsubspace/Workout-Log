package com.wei.workout.data

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.withTransaction
import com.wei.workout.domain.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.Serializable
import java.util.UUID

val Context.preferences by preferencesDataStore("workout_preferences")
fun newId(): String = UUID.randomUUID().toString()

@Serializable data class RoutineDraft(val id: String = newId(), val title: String = "", val exercises: List<DraftExercise> = emptyList())
@Serializable data class DraftExercise(val id: String = newId(), val exercise: ExerciseEntity, val restSeconds: Int = exercise.defaultRestSeconds,
    val sets: List<SetValues> = listOf(SetValues.defaults(exercise.kind)))

class WorkoutRepository(private val db: WorkoutDatabase, private val context: Context,
    private val preferences: UnitPreferences = DataStoreUnitPreferences(context)) {
    val dao = db.dao()
    val unit = combine(preferences.unit, dao.observeRestoredPreferences()) { preference, restored ->
        restored?.unit ?: preference
    }
    suspend fun setUnit(value: WeightUnit) {
        preferences.write(value)
        dao.clearRestoredPreferences()
    }
    private suspend fun projectRestoredPreferences() {
        val pending = dao.restoredPreferences() ?: return
        try { setUnit(pending.unit) }
        catch (e: CancellationException) { throw e }
        catch (_: java.io.IOException) { /* Room retains the authoritative unit until the next projection. */ }
    }
    suspend fun seed() {
        val entries = context.assets.open("exercises.json").bufferedReader().use { Json.decodeFromString<List<ExerciseEntity>>(it.readText()) }
        require(entries.size == 302 && entries.map { it.id }.toSet().size == 302)
        dao.seed(entries)
        projectRestoredPreferences()
    }
    suspend fun saveCustom(name: String, muscle: String, equipment: String, kind: MovementKind, notes: String) {
        val clean = name.trim().replace(Regex("\\s+"), " ")
        require(clean.isNotBlank() && clean.length <= 80) { "Enter a name of 1–80 characters." }
        require(muscle.isNotBlank() && equipment.isNotBlank() && notes.length <= 500)
        db.withTransaction {
            require(dao.exercises().none { it.name.equals(clean, true) }) { "An exercise with this name already exists." }
            dao.putExercise(ExerciseEntity(newId(), clean, muscle.trim(), equipment.trim(), kind, custom = true, notes = notes.trim()))
        }
    }
    suspend fun saveRoutine(draft: RoutineDraft) = db.withTransaction {
        require(draft.title.isNotBlank() && draft.title.length <= 80 && draft.exercises.isNotEmpty()) { "A routine needs a name and at least one exercise." }
        require(draft.exercises.all { ex -> ex.restSeconds in 0..1859 && ex.sets.isNotEmpty() && ex.sets.all { it.valid(ex.exercise.kind) } }) { "Each exercise needs valid target sets." }
        dao.putRoutine(RoutineEntity(draft.id, draft.title.trim()))
        dao.clearRoutineExercises(draft.id)
        draft.exercises.forEachIndexed { index, ex ->
            dao.putRoutineExercise(RoutineExerciseEntity(ex.id, draft.id, ex.exercise.id, index, ex.restSeconds))
            ex.sets.forEachIndexed { n, values -> dao.putRoutineSet(RoutineSetEntity(newId(), ex.id, n, values)) }
        }
    }
    suspend fun start(routineId: String?): String = db.withTransaction {
        require(dao.workouts().none { it.status == "ACTIVE" }) { "Resume or discard your active workout first." }
        val routine = routineId?.let { requireNotNull(dao.routine(it)) }
        val workout = WorkoutEntity(newId(), routine?.routine?.title ?: "Empty workout", System.currentTimeMillis())
        dao.putWorkout(workout)
        routine?.exercises?.sortedBy { it.exercise.orderIndex }?.forEach { entry ->
            val ex = requireNotNull(dao.exercise(entry.exercise.exerciseId))
            addExerciseInternal(workout.id, ex, entry.exercise.restSeconds, entry.sets.sortedBy { it.orderIndex }.map { it.values })
        }
        workout.id
    }
    private suspend fun requireActive(workoutId: String) {
        require(dao.workout(workoutId)?.status == "ACTIVE") { "This workout is no longer active." }
    }
    private suspend fun addExerciseInternal(workoutId: String, ex: ExerciseEntity, rest: Int, values: List<SetValues>) {
        val order = (dao.workoutExercises().filter { it.workoutId == workoutId }.maxOfOrNull { it.orderIndex } ?: -1) + 1
        val occurrence = WorkoutExerciseEntity(newId(), workoutId, ex.id, order, ex.name, ex.muscle, ex.equipment, ex.kind, rest)
        dao.putOccurrence(occurrence)
        values.forEachIndexed { index, value -> dao.putSet(WorkoutSetEntity(newId(), occurrence.id, index, value)) }
    }
    suspend fun addExercise(workoutId: String, exerciseId: String) = db.withTransaction {
        requireActive(workoutId)
        val ex = requireNotNull(dao.exercise(exerciseId))
        addExerciseInternal(workoutId, ex, ex.defaultRestSeconds, listOf(SetValues.defaults(ex.kind)))
    }
    suspend fun addSet(occurrenceId: String) = db.withTransaction {
        val ex = requireNotNull(dao.occurrence(occurrenceId)); requireActive(ex.workoutId)
        val last = dao.workoutSets().filter { it.workoutExerciseId == occurrenceId }.maxByOrNull { it.orderIndex }
        dao.putSet(WorkoutSetEntity(newId(), occurrenceId, (last?.orderIndex ?: -1) + 1, last?.values ?: SetValues.defaults(ex.kind)))
    }
    suspend fun changeSet(id: String, edits: List<SetEdit>) = db.withTransaction {
        val set = requireNotNull(dao.set(id)); val ex = requireNotNull(dao.occurrence(set.workoutExerciseId)); requireActive(ex.workoutId)
        val values = edits.fold(set.values) { current, edit -> edit.applyTo(current) }
        require(values.valid(ex.kind)) { "Enter valid values for this exercise." }
        dao.putSet(set.copy(values = values))
    }
    suspend fun setRest(id: String, seconds: Int) = db.withTransaction {
        require(seconds in 0..1859)
        val ex = requireNotNull(dao.occurrence(id)); requireActive(ex.workoutId)
        dao.putOccurrence(ex.copy(restSeconds = seconds))
    }
    suspend fun exerciseRpe(id: String, rpe: Int?) = db.withTransaction {
        require(rpe == null || rpe in 1..10)
        val ex = requireNotNull(dao.occurrence(id)); requireActive(ex.workoutId); dao.putOccurrence(ex.copy(exerciseRpe = rpe))
    }
    suspend fun workoutRpe(id: String, rpe: Int?) = db.withTransaction {
        requireActive(id); require(rpe == null || rpe in 1..10)
        dao.putWorkout(requireNotNull(dao.workout(id)).copy(workoutRpe = rpe))
    }
    private fun bootCount() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
    fun remaining(timer: RestTimerEntity): Int = if (timer.bootCount != bootCount()) 0 else timer.pausedSeconds
        ?: ((timer.deadlineElapsedMs - SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0)
    suspend fun completeSet(id: String, done: Boolean) = db.withTransaction {
        val set = requireNotNull(dao.set(id)); val ex = requireNotNull(dao.occurrence(set.workoutExerciseId)); requireActive(ex.workoutId)
        require(!done || set.values.valid(ex.kind)) { "Complete the required set values first." }
        dao.putSet(set.copy(completed = done, completedAt = if (done) System.currentTimeMillis() else null))
        if (done) {
            dao.clearTimer()
            if (ex.restSeconds > 0) dao.putTimer(RestTimerEntity(workoutId = ex.workoutId, exerciseId = ex.id, setId = id,
                name = ex.name, deadlineElapsedMs = SystemClock.elapsedRealtime() + ex.restSeconds * 1000L, bootCount = bootCount()))
        } else if (dao.timer()?.setId == id) dao.clearTimer()
    }
    suspend fun changeTimer(action: String) = db.withTransaction {
        val timer = dao.timer() ?: return@withTransaction
        val remaining = remaining(timer)
        val currentBoot = bootCount()
        when (action) {
            "skip" -> dao.clearTimer()
            "pause" -> dao.putTimer(timer.copy(pausedSeconds = if (timer.pausedSeconds == null) remaining else null,
                deadlineElapsedMs = SystemClock.elapsedRealtime() + remaining * 1000L, bootCount = currentBoot))
            else -> {
                val seconds = (remaining + if (action == "plus") 15 else -15).coerceIn(0, 1859)
                dao.putTimer(timer.copy(deadlineElapsedMs = SystemClock.elapsedRealtime() + seconds * 1000L,
                    pausedSeconds = if (timer.pausedSeconds != null) seconds else null, bootCount = currentBoot))
            }
        }
    }
    suspend fun deleteSet(id: String): WorkoutSetEntity = db.withTransaction {
        val set = requireNotNull(dao.set(id)); val ex = requireNotNull(dao.occurrence(set.workoutExerciseId)); requireActive(ex.workoutId)
        if (dao.timer()?.setId == id) dao.clearTimer()
        dao.deleteSet(id); set
    }
    suspend fun undoDelete(set: WorkoutSetEntity) = db.withTransaction {
        val ex = dao.occurrence(set.workoutExerciseId) ?: return@withTransaction
        requireActive(ex.workoutId)
        dao.workoutSets().filter { it.workoutExerciseId == ex.id && it.orderIndex >= set.orderIndex }
            .forEach { dao.putSet(it.copy(orderIndex = it.orderIndex + 1)) }
        dao.putSet(set)
    }
    suspend fun finish(id: String) = db.withTransaction {
        requireActive(id)
        val occurrenceIds = dao.workoutExercises().filter { it.workoutId == id }.map { it.id }.toSet()
        require(dao.workoutSets().any { it.workoutExerciseId in occurrenceIds && it.completed }) { "Complete at least one set before saving." }
        dao.deleteIncomplete(id); dao.deleteEmptyOccurrences(id)
        dao.putWorkout(requireNotNull(dao.workout(id)).copy(status = "COMPLETED", endTime = System.currentTimeMillis()))
        dao.clearTimer()
    }
    suspend fun discard(id: String) = db.withTransaction { requireActive(id); dao.clearTimer(); dao.deleteWorkout(id) }
    suspend fun backup(): BackupPayload {
        val effectiveUnit = unit.first()
        return db.withTransaction {
        BackupPayload(createdAt = System.currentTimeMillis(), unit = effectiveUnit, customExercises = dao.exercises().filter { it.custom },
            routines = dao.routines(), routineExercises = dao.routineExercises(), routineSets = dao.routineSets(),
            workouts = dao.workouts(), workoutExercises = dao.workoutExercises(), workoutSets = dao.workoutSets())
        }
    }
    suspend fun decodeBackup(text: String) = BackupCodec.decode(text, dao.exercises().filterNot { it.custom })
    suspend fun restore(b: BackupPayload) {
        BackupCodec.validate(b, dao.exercises().filterNot { it.custom })
        db.withTransaction {
            dao.clearTimer(); dao.clearWorkouts(); dao.clearRoutines(); dao.clearCustomExercises()
            b.customExercises.forEach { dao.putExercise(it) }; b.routines.forEach { dao.putRoutine(it) }
            b.routineExercises.forEach { dao.putRoutineExercise(it) }; b.routineSets.forEach { dao.putRoutineSet(it) }
            b.workouts.forEach { dao.putWorkout(it) }; b.workoutExercises.forEach { dao.putOccurrence(it) }; b.workoutSets.forEach { dao.putSet(it) }
            dao.putRestoredPreferences(RestoredPreferencesEntity(unit = b.unit))
        }
        projectRestoredPreferences()
    }
}
