package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.SportsMatch
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "sltvbd_prefs")

class PreferencesRepository(private val context: Context) {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val matchListType = Types.newParameterizedType(List::class.java, SportsMatch::class.java)
    private val matchListAdapter = moshi.adapter<List<SportsMatch>>(matchListType)

    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val CACHED_MATCHES = stringPreferencesKey("cached_matches_json")
    }

    val isDarkTheme: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.DARK_THEME] ?: true
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DARK_THEME] = enabled
        }
    }

    suspend fun saveCachedMatches(matches: List<SportsMatch>) {
        val json = runCatching { matchListAdapter.toJson(matches) }.getOrNull() ?: return
        context.dataStore.edit { prefs ->
            prefs[Keys.CACHED_MATCHES] = json
        }
    }

    suspend fun getCachedMatches(): List<SportsMatch> {
        val json = context.dataStore.data.map { it[Keys.CACHED_MATCHES] }.first() ?: return emptyList()
        return runCatching { matchListAdapter.fromJson(json).orEmpty() }.getOrDefault(emptyList())
    }
}
