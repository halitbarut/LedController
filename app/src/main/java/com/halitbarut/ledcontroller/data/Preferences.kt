package com.halitbarut.ledcontroller.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore("ledcontroller")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class Settings(
    val server: Server?,
    val theme: ThemeMode,
    val dynamicColor: Boolean,
    val favoriteEffects: List<String>,
    val favoriteColors: List<String>,
)

/** Everything the app remembers. The file is private to the app and left out of backups. */
class Preferences(private val context: Context) {
    val settings: Flow<Settings> = context.dataStore.data.map { stored ->
        Settings(
            server = stored[SERVER]?.let { Json.decodeFromString<Server>(it) },
            theme = ThemeMode.entries.find { it.name == stored[THEME] } ?: ThemeMode.SYSTEM,
            dynamicColor = stored[DYNAMIC_COLOR] ?: true,
            favoriteEffects = stored[EFFECTS]?.toItems() ?: DEFAULT_EFFECTS,
            favoriteColors = stored[COLORS]?.toItems() ?: emptyList(),
        )
    }

    suspend fun setServer(server: Server?) {
        context.dataStore.edit { if (server == null) it.remove(SERVER) else it[SERVER] = Json.encodeToString(server) }
    }

    suspend fun setTheme(theme: ThemeMode) {
        context.dataStore.edit { it[THEME] = theme.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[DYNAMIC_COLOR] = enabled }
    }

    suspend fun toggleEffect(id: String) {
        context.dataStore.edit { it[EFFECTS] = (it[EFFECTS]?.toItems() ?: DEFAULT_EFFECTS).toggle(id) }
    }

    suspend fun toggleColor(color: String) {
        context.dataStore.edit { it[COLORS] = it[COLORS]?.toItems().orEmpty().toggle(color) }
    }

    private companion object {
        val SERVER = stringPreferencesKey("server")
        val THEME = stringPreferencesKey("theme")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val EFFECTS = stringPreferencesKey("favorite_effects")
        val COLORS = stringPreferencesKey("favorite_colors")
        val DEFAULT_EFFECTS = listOf("crossfade_7")

        fun String.toItems() = split(",").filter(String::isNotEmpty)
        fun List<String>.toggle(item: String) = (if (item in this) this - item else this + item).joinToString(",")
    }
}
