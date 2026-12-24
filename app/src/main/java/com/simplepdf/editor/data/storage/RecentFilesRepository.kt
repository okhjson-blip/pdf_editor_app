package com.simplepdf.editor.data.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.simplepdf.editor.domain.model.RecentFileItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.recentFilesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "simple_pdf_recent_files"
)

class RecentFilesRepository(
    private val context: Context
) {
    private val json = Json { ignoreUnknownKeys = true }

    val recentFiles: Flow<List<RecentFileItem>> = context.recentFilesDataStore.data.map { prefs ->
        val raw = prefs[KEY_RECENT_LIST] ?: return@map emptyList()
        runCatching { json.decodeFromString<List<RecentFileItem>>(raw) }
            .getOrDefault(emptyList())
            .sortedByDescending { it.lastOpenedEpochMs }
    }

    suspend fun recordOpened(item: RecentFileItem) {
        context.recentFilesDataStore.edit { prefs ->
            val existing = prefs[KEY_RECENT_LIST]?.let {
                runCatching { json.decodeFromString<List<RecentFileItem>>(it) }.getOrDefault(emptyList())
            }.orEmpty()

            val updated = (listOf(item) + existing.filterNot { it.uriString == item.uriString })
                .take(MAX_ITEMS)
            prefs[KEY_RECENT_LIST] = json.encodeToString(updated)
        }
    }

    suspend fun remove(uriString: String) {
        context.recentFilesDataStore.edit { prefs ->
            val existing = prefs[KEY_RECENT_LIST]?.let {
                runCatching { json.decodeFromString<List<RecentFileItem>>(it) }.getOrDefault(emptyList())
            }.orEmpty()
            val updated = existing.filterNot { it.uriString == uriString }
            prefs[KEY_RECENT_LIST] = json.encodeToString(updated)
        }
    }

    companion object {
        private val KEY_RECENT_LIST = stringPreferencesKey("recent_files_json")
        private const val MAX_ITEMS = 20
    }
}
