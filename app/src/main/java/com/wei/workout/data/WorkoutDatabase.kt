package com.wei.workout.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkoutDao {
    @Query("SELECT * FROM exercises ORDER BY name COLLATE NOCASE") fun observeExercises(): Flow<List<ExerciseEntity>>
    @Transaction @Query("SELECT * FROM routines ORDER BY title") fun observeRoutines(): Flow<List<RoutineWithExercises>>
    @Transaction @Query("SELECT * FROM workouts ORDER BY startTime DESC") fun observeWorkouts(): Flow<List<WorkoutWithExercises>>
    @Query("SELECT * FROM rest_timer WHERE id = 1") fun observeTimer(): Flow<RestTimerEntity?>
    @Query("SELECT * FROM restored_preferences WHERE id = 1") fun observeRestoredPreferences(): Flow<RestoredPreferencesEntity?>
    @Query("SELECT * FROM restored_preferences WHERE id = 1") suspend fun restoredPreferences(): RestoredPreferencesEntity?
    @Upsert suspend fun putRestoredPreferences(value: RestoredPreferencesEntity)
    @Query("DELETE FROM restored_preferences") suspend fun clearRestoredPreferences()
    @Query("SELECT * FROM exercises") suspend fun exercises(): List<ExerciseEntity>
    @Query("SELECT * FROM routines") suspend fun routines(): List<RoutineEntity>
    @Query("SELECT * FROM routine_exercises") suspend fun routineExercises(): List<RoutineExerciseEntity>
    @Query("SELECT * FROM routine_sets") suspend fun routineSets(): List<RoutineSetEntity>
    @Query("SELECT * FROM workouts") suspend fun workouts(): List<WorkoutEntity>
    @Query("SELECT * FROM workout_exercises") suspend fun workoutExercises(): List<WorkoutExerciseEntity>
    @Query("SELECT * FROM workout_sets") suspend fun workoutSets(): List<WorkoutSetEntity>
    @Query("SELECT * FROM rest_timer WHERE id = 1") suspend fun timer(): RestTimerEntity?
    @Query("SELECT * FROM exercises WHERE id = :id") suspend fun exercise(id: String): ExerciseEntity?
    @Query("SELECT * FROM workout_sets WHERE id = :id") suspend fun set(id: String): WorkoutSetEntity?
    @Query("SELECT * FROM workout_exercises WHERE id = :id") suspend fun occurrence(id: String): WorkoutExerciseEntity?
    @Query("SELECT * FROM workouts WHERE id = :id") suspend fun workout(id: String): WorkoutEntity?
    @Transaction @Query("SELECT * FROM routines WHERE id = :id") suspend fun routine(id: String): RoutineWithExercises?
    @Upsert suspend fun putExercise(value: ExerciseEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun seed(values: List<ExerciseEntity>)
    @Upsert suspend fun putRoutine(value: RoutineEntity)
    @Upsert suspend fun putRoutineExercise(value: RoutineExerciseEntity)
    @Upsert suspend fun putRoutineSet(value: RoutineSetEntity)
    @Upsert suspend fun putWorkout(value: WorkoutEntity)
    @Upsert suspend fun putOccurrence(value: WorkoutExerciseEntity)
    @Upsert suspend fun putSet(value: WorkoutSetEntity)
    @Upsert suspend fun putTimer(value: RestTimerEntity)
    @Query("DELETE FROM rest_timer") suspend fun clearTimer()
    @Query("DELETE FROM workout_sets WHERE id = :id") suspend fun deleteSet(id: String)
    @Query("DELETE FROM workout_sets WHERE completed = 0 AND workoutExerciseId IN (SELECT id FROM workout_exercises WHERE workoutId = :workoutId)") suspend fun deleteIncomplete(workoutId: String)
    @Query("DELETE FROM workout_exercises WHERE workoutId = :workoutId AND id NOT IN (SELECT workoutExerciseId FROM workout_sets)") suspend fun deleteEmptyOccurrences(workoutId: String)
    @Query("DELETE FROM workouts WHERE id = :id") suspend fun deleteWorkout(id: String)
    @Query("DELETE FROM routine_exercises WHERE routineId = :id") suspend fun clearRoutineExercises(id: String)
    @Query("DELETE FROM workouts") suspend fun clearWorkouts()
    @Query("DELETE FROM routines") suspend fun clearRoutines()
    @Query("DELETE FROM exercises WHERE custom = 1") suspend fun clearCustomExercises()
}

@Database(entities = [ExerciseEntity::class, RoutineEntity::class, RoutineExerciseEntity::class,
    RoutineSetEntity::class, WorkoutEntity::class, WorkoutExerciseEntity::class,
    WorkoutSetEntity::class, RestTimerEntity::class, RestoredPreferencesEntity::class], version = 1, exportSchema = true)
abstract class WorkoutDatabase : RoomDatabase() { abstract fun dao(): WorkoutDao }
