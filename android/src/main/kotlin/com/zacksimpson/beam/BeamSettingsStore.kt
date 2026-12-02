package com.zacksimpson.beam

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first

private val PAGE_TITLE_KEY = stringPreferencesKey("beam_page_title")
private val STRIP_METADATA_KEY = booleanPreferencesKey("beam_strip_metadata")

/**
 * the page title shown on a link's recipient-facing page (and its link
 * preview card, e.g. in iMessage) - stored locally so the Settings screen has
 * something to show without a network round trip, and pushed to the server
 * whenever it changes.
 */
class BeamSettingsStore(private val dataStore: DataStore<Preferences>) {

    suspend fun readPageTitle(): String? = dataStore.data.first()[PAGE_TITLE_KEY]

    suspend fun writePageTitle(pageTitle: String) {
        dataStore.edit { prefs -> prefs[PAGE_TITLE_KEY] = pageTitle }
    }

    suspend fun readStripMetadata(): Boolean = dataStore.data.first()[STRIP_METADATA_KEY] ?: true

    suspend fun writeStripMetadata(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[STRIP_METADATA_KEY] = enabled }
    }
}
