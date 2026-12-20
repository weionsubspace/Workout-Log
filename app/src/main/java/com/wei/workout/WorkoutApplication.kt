package com.wei.workout

import android.app.Application
import androidx.room.Room
import com.wei.workout.data.WorkoutDatabase
import com.wei.workout.data.WorkoutRepository

class WorkoutApplication : Application() {
    val database by lazy { Room.databaseBuilder(this, WorkoutDatabase::class.java, "workouts.db").build() }
    val repository by lazy { WorkoutRepository(database, this) }
}
