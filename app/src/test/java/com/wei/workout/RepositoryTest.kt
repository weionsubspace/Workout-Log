package com.wei.workout

import android.content.Context
import android.provider.Settings
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.wei.workout.data.*
import com.wei.workout.domain.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = WorkoutApplication::class)
class RepositoryTest {
    private lateinit var context: Context
    private lateinit var db: WorkoutDatabase
    private lateinit var repo: WorkoutRepository
    @Before fun setup() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, WorkoutDatabase::class.java).allowMainThreadQueries().build()
        repo = WorkoutRepository(db, context); repo.seed(); repo.setUnit(WeightUnit.LB)
    }
    @After fun close() { db.close() }
    private suspend fun bench() = db.dao().exercises().first { it.id == "exercise-bench-press" }
    private suspend fun session(): Pair<String, WorkoutSetEntity> {
        val id = repo.start(null); repo.addExercise(id, bench().id)
        return id to db.dao().workoutSets().single()
    }
    @Test fun catalogAndAllOfflineFramesArePresent() = runBlocking {
        assertEquals(302, db.dao().exercises().size)
        db.dao().exercises().forEach { ex ->
            for (frame in 1..3) context.assets.open("guide/${ex.slug}/frame-$frame.svg").use { assertTrue(it.read() >= 0) }
        }
        repo.saveCustom("My lift", "Chest", "Dumbbell", MovementKind.WEIGHT_REPS, "A note")
        repo.seed(); assertEquals(303, db.dao().exercises().size)
    }
    @Test fun routineEditsCannotRewriteAnActiveWorkout() = runBlocking {
        val ex = bench(); val draft = RoutineDraft(title = "Upper A", exercises = listOf(DraftExercise(exercise = ex, restSeconds = 120), DraftExercise(exercise = ex, restSeconds = 60)))
        repo.saveRoutine(draft); val id = repo.start(draft.id)
        val occurrences = db.dao().workoutExercises().sortedBy { it.orderIndex }
        assertEquals(2, occurrences.map { it.id }.toSet().size)
        repo.setRest(occurrences.first().id, 180); repo.exerciseRpe(occurrences.first().id, 8)
        repo.saveRoutine(draft.copy(title = "Changed", exercises = draft.exercises.take(1)))
        assertEquals("Upper A", db.dao().workout(id)!!.title)
        assertEquals(2, db.dao().workoutExercises().size)
        assertEquals(60, db.dao().occurrence(occurrences.last().id)!!.restSeconds)
        assertNull(db.dao().occurrence(occurrences.last().id)!!.exerciseRpe)
    }
    @Test fun fieldEditsMergeAndFinishOmitsUncheckedSets() = runBlocking {
        val (id, set) = session()
        repo.changeSet(set.id, listOf(SetEdit.Weight(62.5)))
        repo.changeSet(set.id, listOf(SetEdit.Reps(8)))
        assertEquals(SetValues(weightKg = 62.5, reps = 8), db.dao().set(set.id)!!.values)
        repo.addSet(set.workoutExerciseId)
        repo.completeSet(set.id, true); repo.workoutRpe(id, 7); repo.finish(id)
        assertEquals(1, db.dao().workoutSets().size)
        assertEquals("COMPLETED", db.dao().workout(id)!!.status)
        assertEquals(7, db.dao().workout(id)!!.workoutRpe)
        assertNull(db.dao().timer())
    }
    @Test fun startingTwiceCannotCreateTwoActiveSessions() = runBlocking {
        val results = coroutineScope { listOf(async { runCatching { repo.start(null) } }, async { runCatching { repo.start(null) } }).awaitAll() }
        assertEquals(1, results.count { it.isSuccess })
        assertEquals(1, db.dao().workouts().size)
    }
    @Test fun deleteAddUndoPreservesUniqueSetOrderAndCancelsTimer() = runBlocking {
        val (_, set) = session(); repo.completeSet(set.id, true)
        assertNotNull(db.dao().timer())
        val deleted = repo.deleteSet(set.id); assertNull(db.dao().timer())
        repo.addSet(set.workoutExerciseId); repo.undoDelete(deleted)
        assertEquals(2, db.dao().workoutSets().map { it.orderIndex }.toSet().size)
        assertTrue(db.dao().set(set.id)!!.completed)
    }
    @Test fun backupRestoresDataAndRejectsCorruptionBeforeWrites() = runBlocking {
        val (id, set) = session(); repo.completeSet(set.id, true); repo.finish(id); repo.setUnit(WeightUnit.KG)
        val backup = repo.backup(); val encoded = BackupCodec.encode(backup)
        val decoded = repo.decodeBackup(encoded)
        repo.start(null); repo.setUnit(WeightUnit.LB); repo.restore(decoded)
        assertEquals(1, db.dao().workouts().size); assertEquals(WeightUnit.KG, repo.unit.first())
        assertTrue(runCatching { repo.decodeBackup(encoded.replace("Empty workout", "Tampered workout")) }.isFailure)
        val invalid = backup.copy(workoutSets = backup.workoutSets.map { it.copy(workoutExerciseId = "missing") })
        assertTrue(runCatching { repo.restore(invalid) }.isFailure)
        assertEquals(id, db.dao().workouts().single().id)
    }
    @Test fun malformedCompletionAndOrderingAreRejected() = runBlocking {
        val (id, set) = session(); repo.completeSet(set.id, true); repo.finish(id)
        val backup = repo.backup(); val originals = db.dao().exercises().filterNot { it.custom }
        val invalid = listOf(
            backup.copy(workoutSets = backup.workoutSets.map { it.copy(completed = false, completedAt = null) }),
            backup.copy(workoutSets = backup.workoutSets.map { it.copy(completedAt = -1L) }),
            backup.copy(workoutSets = backup.workoutSets.map { it.copy(completedAt = 0L) }),
            backup.copy(workouts = backup.workouts.map { it.copy(endTime = -1L) }),
            backup.copy(workouts = backup.workouts.map { it.copy(endTime = 0L) }),
            backup.copy(workoutSets = backup.workoutSets.map { it.copy(orderIndex = Int.MAX_VALUE) }),
            backup.copy(workoutSets = backup.workoutSets + backup.workoutSets.first().copy(id = "duplicate-order")),
        )
        invalid.forEach { assertTrue(runCatching { BackupCodec.validate(it, originals) }.isFailure) }
    }
    @Test fun backupRoundTripsAWorkoutAcrossBackwardWallClockAdjustment() = runBlocking {
        val (id, set) = session()
        val beforeClockAdjustment = db.dao().workout(id)!!.copy(startTime = System.currentTimeMillis() + 3_600_000L)
        db.dao().putWorkout(beforeClockAdjustment)
        repo.completeSet(set.id, true)
        repo.finish(id)
        val backup = repo.backup()
        assertTrue(backup.workouts.single().endTime!! < beforeClockAdjustment.startTime)
        assertTrue(backup.workoutSets.single().completedAt!! < beforeClockAdjustment.startTime)
        val decoded = repo.decodeBackup(BackupCodec.encode(backup))
        repo.restore(decoded)
        assertEquals(backup.workouts, db.dao().workouts())
        assertEquals(backup.workoutSets, db.dao().workoutSets())
    }
    @Test fun backupPreservesASetTimestampLaterThanFinishAfterClockAdjustment() = runBlocking {
        val (id, set) = session()
        repo.completeSet(set.id, true)
        val completedBeforeClockAdjustment = db.dao().set(set.id)!!.copy(completedAt = System.currentTimeMillis() + 3_600_000L)
        db.dao().putSet(completedBeforeClockAdjustment)
        repo.finish(id)
        val backup = repo.backup()
        assertTrue(completedBeforeClockAdjustment.completedAt!! > backup.workouts.single().endTime!!)
        assertEquals(backup, repo.decodeBackup(BackupCodec.encode(backup)))
    }
    @Test fun extendingRestAfterRebootStartsANewCountdown() = runBlocking {
        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, 1)
        val (_, set) = session()
        repo.completeSet(set.id, true)
        assertEquals(90, repo.remaining(db.dao().timer()!!))
        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, 2)
        assertEquals(0, repo.remaining(db.dao().timer()!!))
        repo.changeTimer("plus")
        assertEquals(15, repo.remaining(db.dao().timer()!!))
        repo.changeTimer("pause")
        assertEquals(15, db.dao().timer()!!.pausedSeconds)
        repo.changeTimer("plus")
        assertEquals(30, repo.remaining(db.dao().timer()!!))
        repo.changeTimer("pause")
        assertNull(db.dao().timer()!!.pausedSeconds)
        assertEquals(30, repo.remaining(db.dao().timer()!!))
    }
    @Test fun pausedTimerCanResumeAfterRebootWithoutRevivingOldDeadline() = runBlocking {
        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, 1)
        val (_, set) = session()
        repo.completeSet(set.id, true)
        repo.changeTimer("pause")
        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, 2)
        repo.changeTimer("pause")
        assertNull(db.dao().timer()!!.pausedSeconds)
        assertEquals(0, repo.remaining(db.dao().timer()!!))
        repo.changeTimer("plus")
        assertEquals(15, repo.remaining(db.dao().timer()!!))
    }
    @Test fun preferenceFailureDoesNotPartiallyFailRestore() = runBlocking {
        val (id, set) = session(); repo.completeSet(set.id, true); repo.finish(id)
        val backup = repo.backup().copy(unit = WeightUnit.KG)
        val failedDisk = object : UnitPreferences {
            override val unit = MutableStateFlow(WeightUnit.LB)
            override suspend fun write(value: WeightUnit) { throw java.io.IOException("Disk write failed") }
        }
        val restoring = WorkoutRepository(db, context, failedDisk)
        restoring.restore(backup)
        assertEquals(id, db.dao().workouts().single().id)
        assertEquals(WeightUnit.KG, restoring.unit.first())
        assertEquals(WeightUnit.KG, db.dao().restoredPreferences()!!.unit)
        repo.seed()
        assertNull(db.dao().restoredPreferences())
        assertEquals(WeightUnit.KG, repo.unit.first())
    }
    @Test fun savedSessionSurvivesDatabaseReopen() = runBlocking {
        val name = "restart-test.db"; context.deleteDatabase(name)
        var fileDb = Room.databaseBuilder(context, WorkoutDatabase::class.java, name).allowMainThreadQueries().build()
        val first = WorkoutRepository(fileDb, context); first.seed(); val id = first.start(null)
        first.addExercise(id, "exercise-bench-press")
        val set = fileDb.dao().workoutSets().single(); first.changeSet(set.id, listOf(SetEdit.Weight(50.0))); fileDb.close()
        fileDb = Room.databaseBuilder(context, WorkoutDatabase::class.java, name).allowMainThreadQueries().build()
        try { assertEquals("ACTIVE", fileDb.dao().workout(id)!!.status); assertEquals(50.0, fileDb.dao().set(set.id)!!.values.weightKg!!, 0.0) }
        finally { fileDb.close(); context.deleteDatabase(name) }
    }
}
