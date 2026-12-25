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
import android.hardware.usb.UsbManager
import android.util.Log
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UsbSerialTransport @Inject constructor(private val usbManager: UsbManager) {
    private val lock = Any()
    private var reservedPort: UsbSerialPort? = null
    private var opening = false
    private var closing = false
    private val closeLock = Any()

    fun attachedDevicesSnapshot(): Result<List<UsbDevice>> = runCatching { usbManager.deviceList.values.toList() }

    fun samePhysicalDevice(first: UsbDevice, second: UsbDevice): Boolean =
        first.deviceId == second.deviceId && first.deviceName == second.deviceName &&
            first.vendorId == second.vendorId && first.productId == second.productId

    fun attachedDevice(device: UsbDevice): UsbDevice? = attachedDevicesSnapshot().getOrNull()?.firstOrNull {
        samePhysicalDevice(it, device)
    }

    fun supportsSerialConnection(device: UsbDevice): Boolean = runCatching {
        UsbSerialProber.getDefaultProber().probeDevice(device)?.ports?.isNotEmpty() == true
    }.getOrDefault(false)

    fun hasUsbPermission(device: UsbDevice): Boolean =
        try { usbManager.hasPermission(device) } catch (_: SecurityException) { false }

    fun open(device: UsbDevice, install: (UsbSerialPort) -> Boolean): UsbSerialPort {
        val attached = attachedDevice(device) ?: throw IllegalStateException("No USB devices found")
        val driver = UsbSerialProber.getDefaultProber().probeDevice(attached)
            ?: throw IllegalStateException("No suitable driver found for device")
        val port = driver.ports.firstOrNull() ?: throw IllegalStateException("No serial ports found for USB device")
        return openPort(port) {
            if (!hasUsbPermission(attached)) throw SecurityException("USB permission is no longer granted")
            val connection = usbManager.openDevice(attached)
                ?: throw IllegalStateException("Could not open connection to USB device")
            try {
                if (!install(port)) throw IOException("USB connection is no longer current")
                port.open(connection)
                port.setParameters(115200, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            } catch (failure: Exception) {
                synchronized(closeLock) { connection.close() }
                throw failure
            }
        }
    }

    internal fun openPort(port: UsbSerialPort, open: () -> Unit): UsbSerialPort {
        synchronized(lock) {
            if (reservedPort != null) throw IOException("USB serial port is in use")
            reservedPort = port
            opening = true
            closing = false
        }
        try {
            open()
            synchronized(lock) {
                if (closing) throw IOException("USB connection was stopped while opening")
                opening = false
            }
            return port
        } catch (failure: Throwable) {
            // A watchdog close can finish before the driver finishes opening.
            synchronized(closeLock) {
                if (port.isOpen) closePort(port)
                synchronized(lock) { reservedPort = null }
            }
            throw failure
        }
    }

    fun close(port: UsbSerialPort) {
        synchronized(closeLock) {
            synchronized(lock) {
                if (reservedPort !== port || closing) return
                closing = true
            }
            closePort(port)
            synchronized(lock) {
                if (!opening) reservedPort = null
            }
        }
    }

    fun write(port: UsbSerialPort, bytes: ByteArray) = port.write(bytes, 1000)

    private fun closePort(port: UsbSerialPort) {
        try {
            port.close()
        } catch (failure: Exception) {
            Log.e(javaClass.simpleName, "Error while closing USB port: ${failure.message}")
        }
    }
}
