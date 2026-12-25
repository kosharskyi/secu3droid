/*
 *    SecuDroid  - An open source, free manager for SECU-3 engine control unit
 *    Copyright (C) 2026 Vitalii O. Kosharskyi. Ukraine, Kyiv
 *
 *    SECU-3  - An open source, free engine control unit
 *    Copyright (C) 2007-2026 Alexey A. Shabelnikov. Ukraine, Kyiv
 *
 *    This program is free software: you can redistribute it and/or modify
 *    it under the terms of the GNU General Public License as published by
 *    the Free Software Foundation, either version 3 of the License, or
 *    (at your option) any later version.
 *
 *    This program is distributed in the hope that it will be useful,
 *    but WITHOUT ANY WARRANTY; without even the implied warranty of
 *    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *    GNU General Public License for more details.
 *
 *    You should have received a copy of the GNU General Public License
 *    along with this program.  If not, see <http://www.gnu.org/licenses/>.
 *
 *    contacts:
 *                    http://secu-3.org
 *                    email: vetalkosharskiy@gmail.com
 */
package org.secu3.android.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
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
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val manager: Secu3ConnectionManager,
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
}

data class HomeUiState(
    val connectionStatus: ConnectionState = Disconnected,
    val usbSessionLocked: Boolean = false,
    val firmwareAvailable: Boolean = false,
    val dialog: HomeDialog? = null,
)
