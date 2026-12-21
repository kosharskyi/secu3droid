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
