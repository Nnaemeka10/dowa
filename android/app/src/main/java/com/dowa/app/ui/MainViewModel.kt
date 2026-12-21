package com.dowa.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dowa.app.DowaApp
import com.dowa.app.R
import com.dowa.app.data.api.ApiClient
import com.dowa.app.data.api.ApiErrorMessages
import com.dowa.app.data.db.DownloadEntity
import com.dowa.app.data.model.Quality
import com.dowa.app.data.settings.UserSettings
import com.dowa.app.util.Intents
import com.dowa.app.work.EnqueueResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ConnectionStatus(val ok: Boolean, val text: String)

data class MainUiState(
    val settings: UserSettings = UserSettings(),
    val folderName: String? = null,
    val history: List<DownloadEntity> = emptyList(),
    val pendingShareUrl: String? = null,
    val testingConnection: Boolean = false,
    val connectionResult: ConnectionStatus? = null,
    val batteryExempt: Boolean = false,
    val message: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app: Application get() = getApplication()
    private val container = (application as DowaApp).container
    private val settings = container.settings
    private val repository = container.repository
    private val scheduler = container.scheduler

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settings.settings.collect { current ->
                val folderName = withContext(Dispatchers.IO) {
                    current.directoryUri?.let { settings.folderDisplayName(it) }
                }
                _uiState.update { it.copy(settings = current, folderName = folderName) }
                maybeStartPending()
            }
        }
        viewModelScope.launch {
            repository.history.collect { list ->
                _uiState.update { it.copy(history = list) }
            }
        }
        refreshBatteryStatus()
    }

    /** Called from onCreate AND onNewIntent (singleTask re-delivery). */
    fun onSharedUrl(url: String?) {
        if (url.isNullOrBlank()) return
        _uiState.update { it.copy(pendingShareUrl = url) }
        maybeStartPending()
    }

    /** The promised auto-start: pending link + completed setup → enqueue. */
    private fun maybeStartPending() {
        val url = _uiState.value.pendingShareUrl ?: return
        if (!_uiState.value.settings.isConfigured) return
        _uiState.update { it.copy(pendingShareUrl = null) }
        viewModelScope.launch {
            val message = when (scheduler.enqueue(url)) {
                is EnqueueResult.Started -> R.string.download_started
                EnqueueResult.AlreadyActive -> R.string.already_queue
                EnqueueResult.NotConfigured -> R.string.finish_setup
                EnqueueResult.Missing -> R.string.start_failed
            }
            showMessage(app.getString(message))
        }
    }

    fun onFolderPicked(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            runCatching { settings.saveDirectory(uri) }
                .onSuccess { showMessage(app.getString(R.string.folder_saved)) }
                .onFailure { showMessage(app.getString(R.string.folder_error)) }
        }
    }

    fun saveServerSettings(url: String, key: String, quality: Quality) {
        viewModelScope.launch {
            val normalized = runCatching { ApiClient.normalizeBaseUrl(url) }.getOrNull()
            if (normalized == null) {
                showMessage(app.getString(R.string.invalid_url))
                return@launch
            }
            settings.setServerUrl(normalized)
            settings.setApiKey(key)
            settings.setQuality(quality)
            showMessage(app.getString(R.string.settings_saved))
        }
    }

    /** Tests the TYPED values so the user can verify before saving. */
    fun testConnection(url: String, key: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(testingConnection = true, connectionResult = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching { ApiClient.createApi(url, key).health() }
            }
            val status = result.fold(
                onSuccess = { health ->
                    if (health.status == "ok") {
                        ConnectionStatus(true, app.getString(R.string.connection_ok, health.ytDlpVersion ?: "?"))
                    } else {
                        ConnectionStatus(false, app.getString(R.string.connection_degraded))
                    }
                },
                onFailure = { ConnectionStatus(false, ApiErrorMessages.from(it)) },
            )
            _uiState.update { it.copy(testingConnection = false, connectionResult = status) }
        }
    }

    fun retry(entryId: Long) {
        viewModelScope.launch {
            val message = when (scheduler.retry(entryId)) {
                is EnqueueResult.Started -> R.string.download_started
                EnqueueResult.AlreadyActive -> R.string.already_queue
                EnqueueResult.NotConfigured -> R.string.finish_setup
                EnqueueResult.Missing -> R.string.start_failed
            }
            showMessage(app.getString(message))
        }
    }

    fun open(entry: DownloadEntity) {
        val uri = entry.fileUri ?: return
        if (!Intents.openVideo(app, uri)) showMessage(app.getString(R.string.no_player))
    }

    fun delete(entryId: Long) {
        viewModelScope.launch {
            repository.delete(entryId)
            showMessage(app.getString(R.string.delete_done))
        }
    }

    fun clearCompleted() {
        viewModelScope.launch {
            repository.clearCompleted()
            showMessage(app.getString(R.string.cleared_done))
        }
    }

    fun refreshBatteryStatus() {
        _uiState.update { it.copy(batteryExempt = Intents.isIgnoringBatteryOptimizations(app)) }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }

    private fun showMessage(text: String) {
        _uiState.update { it.copy(message = text) }
    }
}