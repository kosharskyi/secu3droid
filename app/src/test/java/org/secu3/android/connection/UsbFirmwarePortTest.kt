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

import com.hoho.android.usbserial.driver.UsbSerialPort
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class UsbFirmwarePortTest {
    private val port = Proxy.newProxyInstance(
        UsbSerialPort::class.java.classLoader, arrayOf(UsbSerialPort::class.java)
    ) { _, _, _ -> null } as UsbSerialPort

    @Test fun cancellationClosesBlockedOpeningWithoutStartingOperation() = runBlocking {
        val opening = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val started = AtomicBoolean(false)
        val job = launch(Dispatchers.IO) {
            UsbFirmwareConnection.withPort({ install ->
                check(install(port))
                opening.countDown()
                check(closed.await(5, TimeUnit.SECONDS))
                port
            }, { closed.countDown() }) { started.set(true) }
        }
        check(opening.await(5, TimeUnit.SECONDS))
        job.cancelAndJoin()
        assertEquals(0L, closed.count)
        assertFalse(started.get())
    }

    @Test fun operationFailureClosesPort() = runBlocking {
        val closed = AtomicBoolean(false)
        val error = runCatching {
            UsbFirmwareConnection.withPort({ install -> check(install(port)); port },
                { closed.set(true) }) { throw java.io.IOException("operation failed") }
        }.exceptionOrNull()
        assertTrue(error is java.io.IOException)
        assertTrue(closed.get())
    }
}
