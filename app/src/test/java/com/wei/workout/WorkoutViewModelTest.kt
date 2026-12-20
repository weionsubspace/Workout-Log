package com.wei.workout

import android.net.Uri
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.wei.workout.data.BackupCodec
import com.wei.workout.data.DraftExercise
import com.wei.workout.data.RoutineDraft
import com.wei.workout.ui.RestoreState
import com.wei.workout.ui.WorkoutViewModel
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = WorkoutApplication::class)
class WorkoutViewModelTest {
    private lateinit var app: WorkoutApplication
    private lateinit var activity: ActivityController<MainActivity>
    private lateinit var vm: WorkoutViewModel
    private val tasks = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Before fun setup() {
        app = ApplicationProvider.getApplicationContext()
        activity = Robolectric.buildActivity(MainActivity::class.java).setup()
        vm = ViewModelProvider(activity.get())[WorkoutViewModel::class.java]
        await { !vm.busy.value }
        runBlocking { app.repository.seed() }
    }

    @After fun close() {
        tasks.cancel()
        activity.close()
        app.database.close()
    }

    private fun await(condition: () -> Boolean) {
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(10)
        }
        assertTrue("Timed out waiting for the operation", condition())
    }

    private fun blockDatabase(): Pair<CompletableDeferred<Unit>, Job> {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val job = tasks.launch {
            app.database.withTransaction { entered.complete(Unit); release.await() }
        }
        runBlocking { withTimeout(5000) { entered.await() } }
        return release to job
    }

    @Test fun finishingDuringActivityRecreationNavigatesTheCurrentScreen() {
        val id = runBlocking {
            val id = app.repository.start(null)
            app.repository.addExercise(id, "exercise-bench-press")
            app.repository.completeSet(app.database.dao().workoutSets().single().id, true)
            id
        }
        vm.navigate("Finish")
        val (release, blocked) = blockDatabase()
        try {
            vm.finish(id)
            activity.recreate()
            val current = ViewModelProvider(activity.get())[WorkoutViewModel::class.java]
            assertSame(vm, current)
            release.complete(Unit)
            await { current.screen.value == "Progress" }
            assertEquals("COMPLETED", runBlocking { app.database.dao().workout(id)!!.status })
        } finally { release.complete(Unit); runBlocking { blocked.join() } }
    }

    @Test fun savingRoutineDuringRecreationClearsTheCurrentDraft() {
        val bench = runBlocking { app.database.dao().exercise("exercise-bench-press")!! }
        val draft = RoutineDraft(title = "Upper A", exercises = listOf(DraftExercise(exercise = bench)))
        vm.setRoutineDraft(draft)
        vm.navigate("Routine")
        val (release, blocked) = blockDatabase()
        try {
            vm.saveRoutine(draft)
            activity.recreate()
            val current = ViewModelProvider(activity.get())[WorkoutViewModel::class.java]
            assertSame(vm, current)
            release.complete(Unit)
            await { current.screen.value == "Plans" }
            assertEquals("", current.routineDraftText.value)
            assertEquals("Upper A", runBlocking { app.database.dao().routine(draft.id)!!.routine.title })
        } finally { release.complete(Unit); runBlocking { blocked.join() } }
    }

    private fun previewEmptyBackup() {
        val text = runBlocking { BackupCodec.encode(app.repository.backup()) }
        runBlocking { app.repository.start(null) }
        val file = File(app.cacheDir, "restore-test.json").apply { writeText(text) }
        vm.inspectRestore(Uri.fromFile(file))
        await { vm.restoreState.value is RestoreState.Preview }
    }

    @Test fun restoreCannotBeCancelledOrStartedTwiceOnceAccepted() {
        previewEmptyBackup()
        val (release, blocked) = blockDatabase()
        try {
            vm.confirmRestore()
            val applying = vm.restoreState.value
            assertTrue(applying is RestoreState.Applying)
            vm.cancelRestore()
            vm.confirmRestore()
            assertSame(applying, vm.restoreState.value)
            activity.recreate()
            assertSame(applying, ViewModelProvider(activity.get())[WorkoutViewModel::class.java].restoreState.value)
            release.complete(Unit)
            await { vm.restoreState.value == RestoreState.Closed && !vm.busy.value }
            assertTrue(runBlocking { app.database.dao().workouts().isEmpty() })
            assertEquals("Workout", vm.screen.value)
        } finally { release.complete(Unit); runBlocking { blocked.join() } }
    }

    @Test fun failedRestoreKeepsExistingDataAndReturnsToCancellablePreview() {
        previewEmptyBackup()
        runBlocking {
            app.database.withTransaction {
                app.database.openHelper.writableDatabase.execSQL("CREATE TRIGGER abort_restore BEFORE DELETE ON workouts BEGIN SELECT RAISE(ABORT, 'injected restore failure'); END")
            }
        }
        vm.confirmRestore()
        await { vm.restoreState.value is RestoreState.Preview && !vm.busy.value }
        assertEquals(1, runBlocking { app.database.dao().workouts().size })
        vm.cancelRestore()
        assertEquals(RestoreState.Closed, vm.restoreState.value)
    }
}
