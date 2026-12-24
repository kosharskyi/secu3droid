package org.secu3.android.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import org.secu3.android.connection.ConnectionState
import org.secu3.android.connection.Connected
import org.secu3.android.connection.Disconnected
import org.secu3.android.connection.Connecting
import org.secu3.android.connection.Reconnecting
import org.secu3.android.connection.ConnectionAttempt
import org.secu3.android.connection.UsbAwaitingEcu
import org.secu3.android.connection.UsbReconnecting
import org.secu3.android.connection.UsbReconnectingAwaitingEcu
import org.secu3.android.connection.Secu3ConnectionManager
import org.secu3.android.R
import org.secu3.android.network.releases.ReleaseRepository
import org.secu3.android.ui.messages.UiMessageDuration
import org.secu3.android.ui.messages.UiMessageQueue
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val manager: Secu3ConnectionManager,
    private val repository: ReleaseRepository,
    private val uiMessageQueue: UiMessageQueue,
) : ViewModel() {
    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState = _uiState.asStateFlow()
    private val _returnToStart = MutableStateFlow(false)
    val returnToStart = _returnToStart.asStateFlow()
    val firmwareInfo = manager.firmwareInfo
    val isConnectionRunning get() = manager.isConnectionRunning
    val isUsbSessionLocked get() = manager.isUsbReady

    init {
        viewModelScope.launch {
            manager.connectionStateFlow.collect { status ->
                val mapped = when (status) {
                    UsbAwaitingEcu, UsbReconnecting, UsbReconnectingAwaitingEcu -> Connecting
                    is ConnectionAttempt -> Connecting
                    else -> status.takeIf { it == Connected || it == Connecting || it == Reconnecting } ?: Disconnected
                }
                _uiState.value = _uiState.value.copy(
                    connectionStatus = mapped,
                    usbSessionLocked = manager.isUsbReady,
                    firmwareAvailable = status == Connected && manager.firmwareInfo.value != null,
                )
            }
        }
        releaseTask {
            repository.availableRelease.collect { release ->
                _uiState.value = _uiState.value.copy(releaseTag = release?.tagName)
            }
        }
        releaseTask {
            withContext(Dispatchers.IO) { repository.refresh() }
            _uiState.value = _uiState.value.copy(releaseChecked = true)
        }
        viewModelScope.launch {
            manager.firmwareInfo.collect { firmware ->
                _uiState.value = _uiState.value.copy(
                    firmwareAvailable = firmware != null && _uiState.value.connectionStatus == Connected && manager.isConnected,
                )
            }
        }
    }
    fun requestExit() { if (!isUsbSessionLocked) _uiState.value = _uiState.value.copy(dialog = HomeDialog.EXIT) }
    fun dismissDialog() { _uiState.value = _uiState.value.copy(dialog = null) }
    fun confirmExit() {
        if (isUsbSessionLocked || _returnToStart.value) return
        dismissDialog()
        manager.cancelConnection()
        _returnToStart.value = true
    }
    fun consumeReturnToStart() {
        _returnToStart.value = false
    }
    fun requestDiagnostics() { _uiState.value = _uiState.value.copy(dialog = HomeDialog.DIAGNOSTICS) }

    suspend fun pendingBannerTag(): String? = try {
        repository.pendingBannerTag()
    } catch (_: IOException) {
        uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG)
        null
    }

    fun markShown(tag: String) = releaseTask { repository.markShown(tag) }

    private fun releaseTask(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (_: IOException) {
                uiMessageQueue.publish(R.string.preferences_storage_error, UiMessageDuration.LONG)
            }
        }
    }
}

data class HomeUiState(
    val connectionStatus: ConnectionState = Disconnected,
    val usbSessionLocked: Boolean = false,
    val firmwareAvailable: Boolean = false,
    val dialog: HomeDialog? = null,
    val releaseTag: String? = null,
    val releaseChecked: Boolean = false,
)
