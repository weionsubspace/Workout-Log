package com.wei.workout.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.wei.workout.domain.WeightUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

interface UnitPreferences {
    val unit: Flow<WeightUnit>
    suspend fun write(value: WeightUnit)
}

class DataStoreUnitPreferences(private val context: Context) : UnitPreferences {
    private val key = stringPreferencesKey("weight_unit")
    override val unit = context.preferences.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }.map { preferences -> preferences[key]?.let { value -> WeightUnit.entries.firstOrNull { it.name == value } } ?: WeightUnit.LB }
    override suspend fun write(value: WeightUnit) { context.preferences.edit { it[key] = value.name } }
}
