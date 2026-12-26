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

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import org.secu3.android.models.RawPacket
import org.secu3.android.models.packets.base.InputPacket
import org.secu3.android.models.packets.input.FirmwareInfoPacket

/** Replaces physical I/O while exercising the real transport parser and manager event contract. */
internal class ConnectionTestDriver(
    private val manager: Secu3ConnectionManager,
    val connection: Connection<*>,
) {
    @Suppress("UNCHECKED_CAST")
    val packets = field(Connection::class.java, "_packets").get(connection) as MutableSharedFlow<InputPacket>

    fun select(transport: String): Job = synchronized(manager) {
        require(transport == if (connection is UsbConnection) "USB" else "BLUETOOTH")
        manager.stopConnection()
        (field(Connection::class.java, "connectionJob").get(connection) as? Job)?.cancel()
        clearFirmware()
        val runJob = Job()
        set("connectionJob", runJob)
        set("isRunning", true)
        set("currentConnectionState", Connecting)
        Secu3ConnectionManager::class.java.getDeclaredMethod("selectConnection", Connection::class.java, Boolean::class.javaPrimitiveType)
            .apply { isAccessible = true }.invoke(manager, connection, false)
        if (connection is BtConnection) publish(Connected)
        return runJob
    }

    fun installEndpoint(endpoint: Any) { set("endpoint", endpoint); set("isRunning", true) }
    suspend fun emit(raw: RawPacket) {
        val job = field(Connection::class.java, "connectionJob").get(connection) as? Job ?: return
        connection.receivePacket(job, raw)
    }

    fun publish(state: ConnectionState, end: ConnectionEvent.End? = null) = synchronized(manager) {
        synchronized(field(Connection::class.java, "connectionLock").get(connection)) {
            if (state != Connected || end != null) clearFirmware()
            set("currentConnectionState", state)
            if (end == ConnectionEvent.End.STOPPED) set("isRunning", false)
            enqueueEventLocked(ConnectionEvent(state, firmware(), end))
        }
        drainPendingEvents()
    }
    fun fail(state: ConnectionState, end: ConnectionEvent.End? = null): Unit = synchronized(manager) {
        val lock = field(Connection::class.java, "connectionLock").get(connection)
        val endpoint: Any?
        synchronized(lock) {
            if (!connection.isRunning) return
            clearFirmware()
            set("currentConnectionState", state)
            endpoint = Connection::class.java.getDeclaredMethod("detachCurrentEndpoint")
                .apply { isAccessible = true }.invoke(connection)
            if (end == ConnectionEvent.End.STOPPED) set("isRunning", false)
            enqueueEventLocked(ConnectionEvent(state, firmware(), end))
        }
        if (endpoint != null) {
            Connection::class.java.getDeclaredMethod("closeEndpoint", Any::class.java)
                .apply { isAccessible = true }.invoke(connection, endpoint)
        }
        drainPendingEvents()
    }
    suspend fun emitEvent(event: ConnectionEvent) {
        publish(event.state, event.end)
    }

    private fun enqueueEventLocked(event: ConnectionEvent) {
        Connection::class.java.getDeclaredMethod("enqueueEventLocked", ConnectionEvent::class.java)
            .apply { isAccessible = true }.invoke(connection, event)
    }

    private fun drainPendingEvents() {
        Secu3ConnectionManager::class.java.getDeclaredMethod("drainPendingEvents", Connection::class.java)
            .apply { isAccessible = true }.invoke(manager, connection)
    }

    private fun clearFirmware() { set("firmware", null) }
    private fun firmware() = field(Connection::class.java, "firmware").get(connection) as FirmwareInfoPacket?

    fun shutdown() {
        (field(Connection::class.java, "scope").get(connection) as CoroutineScope).cancel()
        (field(Connection::class.java, "backgroundScope").get(connection) as CoroutineScope).cancel()
    }

    private fun set(name: String, value: Any?) = field(Connection::class.java, name).set(connection, value)
    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
}
