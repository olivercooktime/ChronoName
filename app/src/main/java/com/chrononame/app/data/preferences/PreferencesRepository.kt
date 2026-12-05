package com.chrononame.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.chrononame.app.domain.model.BrowseMode
import com.chrononame.app.domain.model.NamingConfig
import com.chrononame.app.domain.model.NamingDefaults
import com.chrononame.app.domain.model.SaveMode
import com.chrononame.app.domain.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "chrono_name_preferences",
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val DATE_PATTERN = stringPreferencesKey("date_pattern")
        val PREFIX = stringPreferencesKey("prefix")
        val SUFFIX = stringPreferencesKey("suffix")
        val BROWSE_MODE = stringPreferencesKey("browse_mode")
        val SAVE_MODE = stringPreferencesKey("save_mode")
        val GRID_COLUMNS = intPreferencesKey("grid_columns")
    }

    val preferencesFlow: Flow<UserPreferences> = context.userPreferencesDataStore.data.map { prefs ->
        val browseMode = prefs[Keys.BROWSE_MODE]?.let { raw ->
            runCatching { BrowseMode.valueOf(raw) }.getOrNull()
        } ?: BrowseMode.RECENT

        val saveMode = prefs[Keys.SAVE_MODE]?.let { raw ->
            runCatching { SaveMode.valueOf(raw) }.getOrNull()
        } ?: SaveMode.RENAME_ORIGINAL

        val columns = (prefs[Keys.GRID_COLUMNS] ?: NamingDefaults.DEFAULT_GRID_COLUMNS)
            .coerceIn(NamingDefaults.MIN_GRID_COLUMNS, NamingDefaults.MAX_GRID_COLUMNS)

        UserPreferences(
            naming = NamingConfig(
                datePattern = prefs[Keys.DATE_PATTERN] ?: NamingDefaults.DEFAULT_DATE_PATTERN,
                prefix = prefs[Keys.PREFIX] ?: NamingDefaults.DEFAULT_PREFIX,
                suffix = prefs[Keys.SUFFIX] ?: NamingDefaults.DEFAULT_SUFFIX,
            ),
            browseMode = browseMode,
            saveMode = saveMode,
            gridColumns = columns,
        )
    }

    suspend fun updateNamingConfig(config: NamingConfig) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[Keys.DATE_PATTERN] = config.datePattern
            prefs[Keys.PREFIX] = config.prefix
            prefs[Keys.SUFFIX] = config.suffix
        }
    }

    suspend fun updateBrowseMode(mode: BrowseMode) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[Keys.BROWSE_MODE] = mode.name
        }
    }

    suspend fun updateSaveMode(mode: SaveMode) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[Keys.SAVE_MODE] = mode.name
        }
    }

    suspend fun updateGridColumns(columns: Int) {
        val clamped = columns.coerceIn(NamingDefaults.MIN_GRID_COLUMNS, NamingDefaults.MAX_GRID_COLUMNS)
        context.userPreferencesDataStore.edit { prefs ->
            prefs[Keys.GRID_COLUMNS] = clamped
        }
    }
}
