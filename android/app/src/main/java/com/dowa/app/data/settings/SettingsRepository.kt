package com.dowa.app.data.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.documentfile.provider.DocumentFile
import com.dowa.app.data.model.Quality
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "dowa_settings")

data class UserSettings(
    val directoryUri: String? = null,
    /** adb reverse default: phone's localhost:3000 tunnels to the Mint PC. */
    val serverUrl: String = "http://localhost:3000",
    val apiKey: String = "",
    val quality: Quality = Quality.BEST,
) {
    val isConfigured: Boolean
        get() = !directoryUri.isNullOrBlank() && serverUrl.isNotBlank() && apiKey.isNotBlank()
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val DIRECTORY_URI = stringPreferencesKey("directory_uri")
        val SERVER_URL = stringPreferencesKey("server_url")
        val API_KEY = stringPreferencesKey("api_key")
        val QUALITY = stringPreferencesKey("quality")
    }

    val settings: Flow<UserSettings> = context.settingsDataStore.data
        .catch { cause ->
            if (cause is IOException) emit(emptyPreferences()) else throw cause
        }
        .map { prefs ->
            UserSettings(
                directoryUri = prefs[Keys.DIRECTORY_URI],
                serverUrl = prefs[Keys.SERVER_URL] ?: "http://localhost:3000",
                apiKey = prefs[Keys.API_KEY] ?: "",
                quality = prefs[Keys.QUALITY]
                    ?.let { raw -> runCatching { Quality.valueOf(raw) }.getOrNull() }
                    ?: Quality.BEST,
            )
        }

    suspend fun current(): UserSettings = settings.first()

    suspend fun setServerUrl(url: String) {
        context.settingsDataStore.edit { it[Keys.SERVER_URL] = url.trim() }
    }

    suspend fun setApiKey(key: String) {
        context.settingsDataStore.edit { it[Keys.API_KEY] = key.trim() }
    }

    suspend fun setQuality(quality: Quality) {
        context.settingsDataStore.edit { it[Keys.QUALITY] = quality.name }
    }

    /**
     * Persists read+write access to the SAF tree across reboots, then stores
     * the URI. Old grants are intentionally NOT released — an in-flight
     * download may still be writing into the previous folder.
     */
    suspend fun saveDirectory(uri: Uri) {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        context.settingsDataStore.edit { it[Keys.DIRECTORY_URI] = uri.toString() }
    }

    /** Human-readable folder name for the dashboard card (null if grant lost). */
    fun folderDisplayName(uriString: String): String? = runCatching {
        DocumentFile.fromTreeUri(context, Uri.parse(uriString))?.name
    }.getOrNull()
}