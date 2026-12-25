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

import android.hardware.usb.UsbDevice
import com.hoho.android.usbserial.driver.UsbSerialPort
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.secu3.android.domain.firmware.BootLoader
import org.secu3.android.models.packets.base.InputPacket
import org.secu3.android.models.RawPacket
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.models.packets.out.OpCompNc
import org.secu3.android.models.packets.out.ChangeModePacket
import org.secu3.android.utils.Task
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

internal enum class BootLoaderStartMode { Software, Manual }

internal enum class FirmwareFailure { Open, Start, Signature, Operation, Exit }
internal class FirmwareConnectionException(val stage: FirmwareFailure, cause: Exception) : IOException(cause)

@Singleton
internal class UsbFirmwareConnection @Inject constructor(private val transport: UsbSerialTransport) {
    /** The caller owns the operation until the block returns. No implicit ECU restart on failure. */
    suspend fun <T> withBootLoader(
        device: UsbDevice,
        mode: BootLoaderStartMode,
        onMode: (BootLoaderStartMode) -> Unit,
        onOpened: () -> Unit = {},
        operation: suspend (BootLoader) -> T,
    ): T =
        withPort({ install -> transport.open(device, install) }, transport::close) { port ->
            onOpened()
            val read: (ByteArray, Int) -> Int = { buffer, timeout -> port.read(buffer, timeout) }
            fun send(bytes: ByteArray) = transport.write(port, bytes)
            val actualMode = firmwareStage(FirmwareFailure.Start) {
                val selected = if (mode == BootLoaderStartMode.Software) bootstrap(::send, read) else mode
                if (drainStartup(read)) BootLoaderStartMode.Manual else selected
            }
            onMode(actualMode)
            val loader = BootLoader(::send, read)
            completeOperation(loader, actualMode, operation)
        }

    companion object {
        private suspend inline fun <T> firmwareStage(stage: FirmwareFailure, block: () -> T): T {
            return try {
                block()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: FirmwareConnectionException) {
                throw e
            } catch (e: Exception) {
                throw FirmwareConnectionException(stage, e)
            }
        }

        internal suspend fun readSignature(loader: BootLoader): String =
            firmwareStage(FirmwareFailure.Signature) { loader.signature() }

        internal suspend fun <T> completeOperation(
            loader: BootLoader, mode: BootLoaderStartMode, operation: suspend (BootLoader) -> T,
        ): T {
            val result = firmwareStage(FirmwareFailure.Operation) { operation(loader) }
            if (mode == BootLoaderStartMode.Software) firmwareStage(FirmwareFailure.Exit) { loader.exit() }
            return result
        }

        internal suspend fun <T> withPort(
            open: ((UsbSerialPort) -> Boolean) -> UsbSerialPort,
            close: (UsbSerialPort) -> Unit,
            operation: suspend (UsbSerialPort) -> T,
        ): T = withContext(Dispatchers.IO) {
            currentCoroutineContext().ensureActive()
            val lock = Any()
            var opening = true
            var expired = false
            var candidate: UsbSerialPort? = null
            val watchdog = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                try {
                    delay(5000)
                } finally {
                    val target = synchronized(lock) {
                        if (!opening) null else {
                            expired = true
                            candidate
                        }
                    }
                    target?.let(close)
                }
            }
            val port = try {
                open { endpoint ->
                    synchronized(lock) {
                        if (expired) false else {
                            candidate = endpoint
                            true
                        }
                    }
                }.also { endpoint ->
                    val valid = synchronized(lock) { opening = false; !expired }
                    if (!valid) {
                        close(endpoint)
                        currentCoroutineContext().ensureActive()
                        throw IOException("USB opening timed out")
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: FirmwareConnectionException) {
                throw e
            } catch (e: Exception) {
                throw FirmwareConnectionException(FirmwareFailure.Open, e)
            } finally {
                synchronized(lock) { opening = false }
                watchdog.cancel()
            }
            try {
                currentCoroutineContext().ensureActive()
                operation(port)
            } finally {
                close(port)
            }
        }

        /** Discard stale input until a quiet read, retaining the one-time manual-start notification. */
        internal suspend fun drainStartup(read: (ByteArray, Int) -> Int): Boolean {
            val receiver = PacketReceiver()
            val buffer = ByteArray(1024)
            val deadline = System.nanoTime() + 500_000_000L
            var manual = false
            while (System.nanoTime() < deadline) {
                currentCoroutineContext().ensureActive()
                val count = read(buffer, 50)
                if (count < 0 || count > buffer.size) throw IOException("Invalid USB read")
                if (count == 0) return manual
                for (i in 0 until count) {
                    val frame = receiver.receive(buffer[i].toInt() and 255) ?: continue
                    if (frame[1] != OpCompNc.DESCRIPTOR.code || frame.size != 6) continue
                    val packet = RawPacket(frame).parse() as? OpCompNc ?: continue
                    if (packet.isManualBootLoaderStart) manual = true
                }
            }
            throw IOException("USB input did not become idle")
        }

        internal suspend fun bootstrap(send: (ByteArray) -> Unit, read: (ByteArray, Int) -> Int): BootLoaderStartMode {
            val receiver = PacketReceiver()
            fun packet(payload: IntArray) {
                val frame = intArrayOf(0x21) + payload
                val crc = PacketReceiver.calculateChecksum(payload.copyOfRange(1, payload.size))
                val encoded = PacketReceiver.escapeTx(frame + crc[1] + crc[0]) + 0x0d
                send(encoded.map(Int::toByte).toByteArray())
            }
            suspend fun awaitPacket(seconds: Long, match: (InputPacket) -> Boolean): InputPacket {
                val deadline = System.nanoTime() + seconds * 1_000_000_000L
                val buffer = ByteArray(1024)
                while (System.nanoTime() < deadline) {
                    currentCoroutineContext().ensureActive()
                    val count = read(buffer, 200)
                    if (count < 0 || count > buffer.size) throw IOException("Invalid USB read")
                    for (i in 0 until count) {
                        val frame = receiver.receive(buffer[i].toInt() and 255) ?: continue
                        if (frame[1] != FirmwareInfoPacket.DESCRIPTOR.code && frame[1] != OpCompNc.DESCRIPTOR.code) continue
                        if (frame[1] == OpCompNc.DESCRIPTOR.code && frame.size != 6) continue
                        val parsed = RawPacket(frame).parse() ?: continue
                        if (parsed is OpCompNc && parsed.isManualBootLoaderStart) return parsed
                        if (match(parsed)) return parsed
                    }
                }
                throw IOException("ECU response timed out")
            }
            currentCoroutineContext().ensureActive()
            packet(ChangeModePacket.getPacket(Task.Secu3ReadFirmwareInfo).pack())
            val firmware = awaitPacket(5) { it is FirmwareInfoPacket }
            if (firmware is OpCompNc) return BootLoaderStartMode.Manual
            if (!(firmware as FirmwareInfoPacket).isATMEGA1284) throw IOException("Unsupported ECU platform")
            currentCoroutineContext().ensureActive()
            packet(intArrayOf('i'.code, 'l'.code))
            delay(100)
            val confirmation = awaitPacket(8) { it is OpCompNc && it.isBootLoaderConfirmation }
            if (confirmation is OpCompNc && confirmation.isManualBootLoaderStart) {
                return BootLoaderStartMode.Manual
            }
            delay(100)
            return BootLoaderStartMode.Software
        }

    }
}
