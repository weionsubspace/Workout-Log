package com.wei.workout.data

import androidx.room.*
import com.wei.workout.domain.MovementKind
import com.wei.workout.domain.SetValues
import com.wei.workout.domain.WeightUnit
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "exercises")
data class ExerciseEntity(
    @PrimaryKey val id: String,
    val name: String,
    val muscle: String,
    val equipment: String,
    val kind: MovementKind,
    val secondaryMuscles: String = "",
    val slug: String? = null,
    val custom: Boolean = false,
    val notes: String = "",
    val defaultRestSeconds: Int = 90,
    val sourceUrl: String? = null,
    val sourceChanges: String? = null,
)

@Serializable
@Entity(tableName = "routines")
data class RoutineEntity(@PrimaryKey val id: String, val title: String)

@Serializable
@Entity(tableName = "routine_exercises", foreignKeys = [
    ForeignKey(entity = RoutineEntity::class, parentColumns = ["id"], childColumns = ["routineId"], onDelete = ForeignKey.CASCADE),
    ForeignKey(entity = ExerciseEntity::class, parentColumns = ["id"], childColumns = ["exerciseId"], onDelete = ForeignKey.RESTRICT),
], indices = [Index("routineId"), Index("exerciseId")])
data class RoutineExerciseEntity(
    @PrimaryKey val id: String, val routineId: String, val exerciseId: String,
    val orderIndex: Int, val restSeconds: Int,
)

@Serializable
@Entity(tableName = "routine_sets", foreignKeys = [
    ForeignKey(entity = RoutineExerciseEntity::class, parentColumns = ["id"], childColumns = ["routineExerciseId"], onDelete = ForeignKey.CASCADE),
], indices = [Index("routineExerciseId")])
data class RoutineSetEntity(
    @PrimaryKey val id: String, val routineExerciseId: String, val orderIndex: Int,
    @Embedded val values: SetValues,
)

@Serializable
@Entity(tableName = "workouts", indices = [Index("startTime")])
data class WorkoutEntity(
    @PrimaryKey val id: String, val title: String, val startTime: Long,
    val endTime: Long? = null, val status: String = "ACTIVE", val workoutRpe: Int? = null,
)

@Serializable
@Entity(tableName = "workout_exercises", foreignKeys = [
    ForeignKey(entity = WorkoutEntity::class, parentColumns = ["id"], childColumns = ["workoutId"], onDelete = ForeignKey.CASCADE),
    ForeignKey(entity = ExerciseEntity::class, parentColumns = ["id"], childColumns = ["exerciseId"], onDelete = ForeignKey.RESTRICT),
], indices = [Index("workoutId"), Index("exerciseId")])
data class WorkoutExerciseEntity(
    @PrimaryKey val id: String, val workoutId: String, val exerciseId: String,
    val orderIndex: Int, val name: String, val muscle: String, val equipment: String,
    val kind: MovementKind, val restSeconds: Int, val exerciseRpe: Int? = null,
)

@Serializable
@Entity(tableName = "workout_sets", foreignKeys = [
    ForeignKey(entity = WorkoutExerciseEntity::class, parentColumns = ["id"], childColumns = ["workoutExerciseId"], onDelete = ForeignKey.CASCADE),
], indices = [Index("workoutExerciseId")])
data class WorkoutSetEntity(
    @PrimaryKey val id: String, val workoutExerciseId: String, val orderIndex: Int,
    @Embedded val values: SetValues, val completed: Boolean = false, val completedAt: Long? = null,
)

@Entity(tableName = "rest_timer")
data class RestTimerEntity(
    @PrimaryKey val id: Int = 1, val workoutId: String, val exerciseId: String, val setId: String,
    val name: String, val deadlineElapsedMs: Long, val pausedSeconds: Int? = null, val bootCount: Int,
)

@Entity(tableName = "restored_preferences")
data class RestoredPreferencesEntity(@PrimaryKey val id: Int = 1, val unit: WeightUnit)

data class RoutineExerciseWithSets(
    @Embedded val exercise: RoutineExerciseEntity,
    @Relation(parentColumn = "id", entityColumn = "routineExerciseId") val sets: List<RoutineSetEntity>,
)
data class RoutineWithExercises(
    @Embedded val routine: RoutineEntity,
    @Relation(parentColumn = "id", entityColumn = "routineId", entity = RoutineExerciseEntity::class)
    val exercises: List<RoutineExerciseWithSets>,
)
data class WorkoutExerciseWithSets(
    @Embedded val exercise: WorkoutExerciseEntity,
    @Relation(parentColumn = "id", entityColumn = "workoutExerciseId") val sets: List<WorkoutSetEntity>,
)
data class WorkoutWithExercises(
    @Embedded val workout: WorkoutEntity,
    @Relation(parentColumn = "id", entityColumn = "workoutId", entity = WorkoutExerciseEntity::class)
    val exercises: List<WorkoutExerciseWithSets>,
)
