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

@Singleton
internal class UsbFirmwareConnection @Inject constructor(private val transport: UsbSerialTransport) {
    /** The caller owns the operation until the block returns. No implicit ECU restart on failure. */
    suspend fun <T> withBootLoader(device: UsbDevice, operation: suspend (BootLoader) -> T): T =
        withPort({ install -> transport.open(device, install) }, transport::close) { port ->
            val read: (ByteArray, Int) -> Int = { buffer, timeout -> port.read(buffer, timeout) }
            fun send(bytes: ByteArray) = transport.write(port, bytes)
            bootstrap(::send, read)
            val loader = BootLoader(::send, read)
            loader.signature()
            operation(loader)
        }

    companion object {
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

        internal suspend fun bootstrap(send: (ByteArray) -> Unit, read: (ByteArray, Int) -> Int) {
            val receiver = PacketReceiver()
            fun packet(payload: IntArray) {
                val frame = intArrayOf(0x21) + payload
                val crc = PacketReceiver.calculateChecksum(payload.copyOfRange(1, payload.size))
                val encoded = PacketReceiver.escapeTx(frame + crc[1] + crc[0]) + 0x0d
                send(encoded.map(Int::toByte).toByteArray())
            }
            suspend fun awaitPacket(match: (InputPacket) -> Boolean): InputPacket {
                val deadline = System.nanoTime() + 5_000_000_000L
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
                        if (match(parsed)) return parsed
                    }
                }
                throw IOException("ECU response timed out")
            }
            currentCoroutineContext().ensureActive()
            packet(ChangeModePacket.getPacket(Task.Secu3ReadFirmwareInfo).pack())
            val firmware = awaitPacket { it is FirmwareInfoPacket } as FirmwareInfoPacket
            if (!firmware.isATMEGA1284) throw IOException("Unsupported ECU platform")
            currentCoroutineContext().ensureActive()
            packet(intArrayOf('i'.code, 'l'.code))
            awaitPacket { it is OpCompNc && it.isBootLoaderConfirmation }
            delay(100)
        }
    }
}
