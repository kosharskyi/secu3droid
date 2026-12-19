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
