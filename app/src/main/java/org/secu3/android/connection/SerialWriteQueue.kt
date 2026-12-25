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
package org.secu3.android.connection

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

enum class WriteOutcome { Written, Failed, Cancelled }

/** A transport-local FIFO whose writes stay bound to the endpoint captured by the sender. */
internal class SerialWriteQueue<E>(
    scope: CoroutineScope,
    private val isCurrentEndpoint: (E) -> Boolean,
    private val write: (E, ByteArray) -> Unit,
    private val afterWrite: suspend () -> Unit = {},
    private val onFailure: (Exception) -> Unit,
) {
    private data class Entry<E>(val endpoint: E, val bytes: ByteArray, val result: CompletableDeferred<WriteOutcome>)

    private val entries = Channel<Entry<E>>(
        Channel.UNLIMITED,
        onUndeliveredElement = { it.result.complete(WriteOutcome.Cancelled) },
    )

    init {
        scope.launch {
            for (entry in entries) {
                try {
                    if (!isCurrentEndpoint(entry.endpoint)) {
                        entry.result.complete(WriteOutcome.Cancelled)
                        continue
                    }
                    write(entry.endpoint, entry.bytes)
                    entry.result.complete(WriteOutcome.Written)
                    afterWrite()
                } catch (cancelled: CancellationException) {
                    entry.result.complete(WriteOutcome.Cancelled)
                    throw cancelled
                } catch (failure: Exception) {
                    entry.result.complete(WriteOutcome.Failed)
                    onFailure(failure)
                }
            }
        }.invokeOnCompletion { entries.cancel() }
    }

    /** Null means rejected synchronously. An accepted write belongs to the queue, not its observer. */
    fun enqueue(endpoint: E?, bytes: ByteArray): Deferred<WriteOutcome>? {
        if (endpoint == null || !isCurrentEndpoint(endpoint)) return null
        val result = CompletableDeferred<WriteOutcome>()
        return if (entries.trySend(Entry(endpoint, bytes.copyOf(), result)).isSuccess) result else null
    }
}
