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
package org.secu3.android.domain.parameters

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A preloaded page may observe its data, but may read the ECU only after it is displayed. */
internal class ParameterPageReadGate {
    private val activePage = MutableStateFlow<ParameterPage?>(null)
    private val readMutex = Mutex()

    fun activate(page: ParameterPage) {
        activePage.value = page
    }

    fun deactivate() {
        activePage.value = null
    }

    fun isActive(page: ParameterPage): Boolean = activePage.value == page

    suspend fun <T> readOnce(page: ParameterPage, receive: suspend () -> T): T? =
        readMutex.withLock {
            if (isActive(page)) receive() else null
        }

    /** Cancels an unfinished read when the page hides, and retries when it becomes active again. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun <T> read(
        page: ParameterPage,
        onStarted: () -> Unit = {},
        receive: suspend () -> T,
    ): Flow<T> = activePage.transformLatest { currentPage ->
        if (currentPage == page) {
            // ECU requests change its streaming mode. Finish cancellation cleanup before
            // allowing another page (or the next Functions request) to change that mode.
            readMutex.withLock {
                onStarted()
                emit(receive())
            }
        }
    }.buffer(0).take(1)
}
