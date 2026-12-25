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
package org.secu3.android.utils.logger

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Serializes logger controls and writes without tying the worker to a screen or service. */
internal class LoggerCommandQueue(
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onFailure: (Exception) -> Unit,
) {
    private data class Command(
        val run: suspend () -> Unit,
        val fail: (Throwable) -> Unit = {},
    )

    private val commands = Channel<Command>(Channel.UNLIMITED)
    private val worker: Job = scope.launch(dispatcher) {
        for (command in commands) {
            try {
                currentCoroutineContext().ensureActive()
                command.run()
            } catch (cancelled: CancellationException) {
                command.fail(cancelled)
                throw cancelled
            } catch (failure: Exception) {
                command.fail(failure)
                runCatching { onFailure(failure) }
            }
        }
    }.also { worker ->
        worker.invokeOnCompletion { cause ->
            val failure = cause as? CancellationException
                ?: CancellationException("Logger command queue closed")
            commands.close(failure)
            while (true) {
                val command = commands.tryReceive().getOrNull() ?: break
                command.fail(failure)
            }
        }
    }

    fun post(command: suspend () -> Unit) {
        val result = commands.trySend(Command(run = command))
        if (result.isFailure) {
            runCatching { onFailure(IllegalStateException("Logger command queue is unavailable", result.exceptionOrNull())) }
        }
    }

    suspend fun <T> await(command: suspend () -> T): T {
        val result = CompletableDeferred<T>()
        commands.send(
            Command(
                run = { result.complete(command()) },
                fail = { result.completeExceptionally(it) },
            ),
        )
        return result.await()
    }

    /** Test and orderly-shutdown hook: drain accepted work before joining the worker. */
    suspend fun closeAndJoin() {
        commands.close()
        worker.join()
    }
}
