package com.zacksimpson.beam

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.thelightphone.sdk.LightMedia
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class LinkedMedia(val itemId: Long, val isVideo: Boolean)

@Serializable
private data class Registry(val entries: Map<String, LinkedMedia> = emptyMap())

private val REGISTRY_KEY = stringPreferencesKey("beam_link_registry")
private val json = Json { ignoreUnknownKeys = true }

/**
 * remembers which local photo/video a share token came from, purely so the links
 * screen can show a thumbnail - the server itself never learns this. lost on
 * reinstall or if the app's storage is cleared; the links screen just has no
 * thumbnail for that row then, same as it does for a video today.
 */
class BeamLinkRegistry(private val dataStore: DataStore<Preferences>) {

    suspend fun record(token: String, item: LightMedia.Item) {
        val entry = LinkedMedia(itemId = item.id, isVideo = item is LightMedia.Item.Video)
        dataStore.edit { prefs ->
            val updated = readRegistry(prefs).entries + (token to entry)
            prefs[REGISTRY_KEY] = json.encodeToString(Registry.serializer(), Registry(updated))
        }
    }

    /** a stand-in Item carrying just enough (its id) for decoding a thumbnail or opening
     *  the viewer - real name/size/date aren't known here and aren't needed for either.
     *  null if this token's upload wasn't made by this install. */
    suspend fun lookupItem(token: String): LightMedia.Item? {
        val entry = readRegistry(dataStore.data.first()).entries[token] ?: return null
        return if (entry.isVideo) {
            LightMedia.Item.Video(id = entry.itemId, name = "", sizeBytes = 0, dateAddedEpochSeconds = 0)
        } else {
            LightMedia.Item.Image(id = entry.itemId, name = "", sizeBytes = 0, dateAddedEpochSeconds = 0)
        }
    }

    private fun readRegistry(prefs: Preferences): Registry {
        val raw = prefs[REGISTRY_KEY] ?: return Registry()
        return try {
            json.decodeFromString(Registry.serializer(), raw)
        } catch (_: Exception) {
            Registry()
        }
    }
}
