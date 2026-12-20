package com.wei.workout.data

import com.wei.workout.domain.WeightUnit
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest

const val CATALOG_REVISION = "aac599224bb9780305239607ef98540b7e0ce389"
val backupJson = Json { ignoreUnknownKeys = false; encodeDefaults = true }

@Serializable
data class BackupPayload(
    val schemaVersion: Int = 1,
    val catalogRevision: String = CATALOG_REVISION,
    val createdAt: Long,
    val unit: WeightUnit,
    val customExercises: List<ExerciseEntity>,
    val routines: List<RoutineEntity>,
    val routineExercises: List<RoutineExerciseEntity>,
    val routineSets: List<RoutineSetEntity>,
    val workouts: List<WorkoutEntity>,
    val workoutExercises: List<WorkoutExerciseEntity>,
    val workoutSets: List<WorkoutSetEntity>,
)

@Serializable
private data class BackupEnvelope(val format: String = "workout-backup-v1", val payload: String, val sha256: String)

object BackupCodec {
    const val MAX_BYTES = 8 * 1024 * 1024
    private fun checksum(text: String) = MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    fun encode(payload: BackupPayload): String {
        val text = backupJson.encodeToString(payload)
        return backupJson.encodeToString(BackupEnvelope(payload = text, sha256 = checksum(text))).also {
            require(it.toByteArray().size <= MAX_BYTES) { "Backup exceeds the supported 8 MiB limit." }
        }
    }
    fun decode(text: String, builtIns: List<ExerciseEntity>): BackupPayload {
        require(text.toByteArray().size <= MAX_BYTES) { "Backup is too large." }
        val envelope = backupJson.decodeFromString<BackupEnvelope>(text)
        require(envelope.format == "workout-backup-v1") { "Unsupported backup format." }
        require(checksum(envelope.payload) == envelope.sha256) { "Backup integrity check failed." }
        return backupJson.decodeFromString<BackupPayload>(envelope.payload).also { validate(it, builtIns) }
    }
    fun validate(b: BackupPayload, builtIns: List<ExerciseEntity>) {
        require(b.schemaVersion == 1 && b.catalogRevision == CATALOG_REVISION) { "Unsupported backup/catalog version." }
        fun ids(values: List<String>): Set<String> {
            require(values.all { it.isNotBlank() && it.length <= 120 }) { "Invalid record ID." }
            require(values.toSet().size == values.size) { "Duplicate record IDs." }
            return values.toSet()
        }
        val customIds = ids(b.customExercises.map { it.id })
        require(customIds.intersect(builtIns.map { it.id }.toSet()).isEmpty()) { "Custom exercise collides with catalog." }
        require(b.customExercises.all { it.custom && it.slug == null && it.name.isNotBlank() && it.name.length <= 80 && it.notes.length <= 500 && it.defaultRestSeconds in 0..1859 })
        val exercises = (builtIns + b.customExercises).associateBy { it.id }
        val routines = ids(b.routines.map { it.id })
        val routineEx = ids(b.routineExercises.map { it.id })
        ids(b.routineSets.map { it.id })
        val workouts = ids(b.workouts.map { it.id })
        val workoutEx = ids(b.workoutExercises.map { it.id })
        ids(b.workoutSets.map { it.id })
        require(b.routines.all { it.title.isNotBlank() && it.title.length <= 80 })
        fun validOrder(entries: List<Pair<String, Int>>) = entries.all { it.second in 0..100000 } && entries.toSet().size == entries.size
        require(validOrder(b.routineExercises.map { it.routineId to it.orderIndex })) { "Invalid exercise ordering." }
        require(validOrder(b.routineSets.map { it.routineExerciseId to it.orderIndex })) { "Invalid target set ordering." }
        require(validOrder(b.workoutExercises.map { it.workoutId to it.orderIndex })) { "Invalid workout exercise ordering." }
        require(validOrder(b.workoutSets.map { it.workoutExerciseId to it.orderIndex })) { "Invalid set ordering." }
        require(b.routineExercises.all { it.routineId in routines && it.exerciseId in exercises && it.restSeconds in 0..1859 })
        val routineKinds = b.routineExercises.associate { it.id to exercises.getValue(it.exerciseId).kind }
        require(b.routineSets.all { it.routineExerciseId in routineEx && it.orderIndex >= 0 && it.values.valid(routineKinds.getValue(it.routineExerciseId)) })
        require(b.workouts.count { it.status == "ACTIVE" } <= 1) { "More than one active workout." }
        require(b.workouts.all { it.title.isNotBlank() && it.title.length <= 80 && it.startTime > 0 &&
            ((it.status == "ACTIVE" && it.endTime == null) || (it.status == "COMPLETED" && (it.endTime ?: 0) >= it.startTime)) &&
            (it.workoutRpe == null || it.workoutRpe in 1..10) })
        require(b.workoutExercises.all { it.workoutId in workouts && it.exerciseId in exercises && it.name.isNotBlank() && it.restSeconds in 0..1859 && it.orderIndex >= 0 && (it.exerciseRpe == null || it.exerciseRpe in 1..10) })
        val kinds = b.workoutExercises.associate { it.id to it.kind }
        require(b.workoutSets.all { it.workoutExerciseId in workoutEx && it.orderIndex >= 0 && it.values.valid(kinds.getValue(it.workoutExerciseId)) && (!it.completed || it.completedAt != null) })
        val sessions = b.workouts.associateBy { it.id }
        val occurrences = b.workoutExercises.associateBy { it.id }
        require(b.workoutSets.all { set ->
            val workout = sessions.getValue(occurrences.getValue(set.workoutExerciseId).workoutId)
            (workout.status != "COMPLETED" || set.completed) &&
                if (set.completed) set.completedAt!! >= workout.startTime && (workout.endTime == null || set.completedAt <= workout.endTime)
                else set.completedAt == null
        }) { "Set completion timestamps do not match their workout." }
        require(b.routines.all { r -> b.routineExercises.any { it.routineId == r.id } } &&
            b.routineExercises.all { ex -> b.routineSets.any { it.routineExerciseId == ex.id } }) { "Routine has no target sets." }
        require(b.workouts.filter { it.status == "COMPLETED" }.all { w ->
            b.workoutExercises.any { ex -> ex.workoutId == w.id && b.workoutSets.any { it.workoutExerciseId == ex.id && it.completed } }
        }) { "Completed workout has no completed sets." }
    }
}
