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
package org.secu3.android.domain.firmware

import android.hardware.usb.UsbManager
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.secu3.android.R
import org.secu3.android.ui.firmwaretools.FirmwareToolsViewModel
import org.junit.Assert.*
import org.junit.Test
import org.secu3.android.connection.UsbFirmwareConnection
import org.secu3.android.connection.UsbSerialTransport

class FirmwareFileStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = context.contentResolver
    private val firmware = FirmwareImage()
    private val files = FirmwareFileStore(firmware)

    @Test fun eepromUsesExactRawLengthRegardlessOfNameAndPreservesOriginalBytes() = runBlocking {
        val file = File.createTempFile("eeprom-", ".hex", context.cacheDir)
        val uri = Uri.fromFile(file)
        try {
            for (size in listOf(4095, 4097)) {
                file.writeBytes(ByteArray(size))
                assertEquals(FirmwareFileResult.Invalid, files.readForWrite(resolver, uri, FirmwareMemory.Eeprom))
            }
            for (bytes in listOf(ByteArray(4096) { -1 }, ByteArray(4096) { it.toByte() })) {
                file.writeBytes(bytes)
                val selected = files.readForWrite(resolver, uri, FirmwareMemory.Eeprom) as FirmwareFileResult.Eeprom
                assertEquals(file.name, selected.name)
                assertEquals(FirmwareMemory.Eeprom, selected.memory)
                assertEquals(FirmwareFileResult.Invalid, files.readForWrite(resolver, uri, FirmwareMemory.Flash))
                file.writeBytes(byteArrayOf(1))
                selected.preparedBytes().fill(0)
                assertArrayEquals(bytes, selected.preparedBytes())
                val dump = FirmwareDump(FirmwareMemory.Eeprom, selected.preparedBytes())
                assertFalse(files.save(resolver, uri, dump, FirmwareExportFormat.Hex))
                assertFalse(files.save(resolver, uri, FirmwareDump(FirmwareMemory.Flash, bytes), FirmwareExportFormat.Bin))
                assertArrayEquals(byteArrayOf(1), file.readBytes())
                assertTrue(files.save(resolver, uri, dump, FirmwareExportFormat.Bin))
                assertArrayEquals(bytes, file.readBytes())
            }
        } finally {
            file.delete()
        }
    }

    @Test fun eepromSelectionIsBoundBeforeThePickerAndSurvivesRecreation() = runBlocking {
        val transport = UsbSerialTransport(context.getSystemService(UsbManager::class.java)!!)
        val session = FirmwareTransferSession(UsbFirmwareConnection(transport), firmware, files, transport)
        val input = File.createTempFile("raw-", ".hex", context.cacheDir)
        val uri = Uri.fromFile(input)
        try {
            input.writeBytes(ByteArray(4096) { -1 })
            withContext(Dispatchers.Main) {
                val vm = FirmwareToolsViewModel(context, transport, session)
                assertEquals(FirmwareMemory.Flash, vm.state.value.writeMemory)
                vm.setPreserveCalibrations(true)
                vm.setWriteMemory(FirmwareMemory.Eeprom)
                assertTrue(vm.beginSelection())
                vm.setWriteMemory(FirmwareMemory.Flash)
                assertFalse(vm.beginSelection())
                assertEquals(FirmwareMemory.Eeprom, vm.state.value.writeMemory)
                vm.selectionResult(null)
                assertTrue(vm.beginSelection())
                vm.selectionResult(null, launchFailed = true)
                assertEquals(R.string.firmware_picker_failed, vm.state.value.error)
                assertTrue(vm.beginSelection())
                vm.selectionResult(uri)
                withTimeout(5000) { vm.state.first { !it.loading } }
                assertNull(vm.state.value.error)
                assertNull(vm.state.value.file)
                assertEquals(input.name, vm.state.value.fileName)
                val restored = FirmwareToolsViewModel(context, transport, session)
                val state = restored.state.value
                assertEquals(FirmwareMemory.Eeprom, state.writeMemory)
                assertEquals(input.name, state.fileName)
                assertTrue(state.preserveCalibrations)
                assertEquals(FirmwareMemory.Eeprom, session.selectedFile?.memory)
                restored.setWriteMemory(FirmwareMemory.Flash)
                assertNull(restored.state.value.fileName)
                assertTrue(restored.state.value.preserveCalibrations)
                assertNull(session.selectedFile)
                restored.setWriteMemory(FirmwareMemory.Eeprom)
                assertTrue(restored.beginSelection())
                restored.selectionResult(uri)
                withTimeout(5000) { restored.state.first { !it.loading } }
                assertTrue(restored.beginSelection())
                restored.selectionResult(Uri.parse("content://missing.firmware.test/invalid"))
                withTimeout(5000) { restored.state.first { !it.loading } }
                assertNull(session.selectedFile)
                assertEquals(R.string.firmware_unreadable, restored.state.value.error)
                assertTrue(restored.canLeave())
            }
            input.writeBytes(ByteArray(4095))
            withContext(Dispatchers.Main) {
                val vm = FirmwareToolsViewModel(context, transport, session)
                vm.setWriteMemory(FirmwareMemory.Eeprom)
                assertTrue(vm.beginSelection())
                vm.selectionResult(uri)
                withTimeout(5000) { vm.state.first { !it.loading } }
                assertEquals(R.string.firmware_invalid_eeprom, vm.state.value.error)
                assertNull(session.selectedFile)
                vm.setWriteMemory(FirmwareMemory.Flash)
                assertNull(vm.state.value.error)
            }
        } finally { input.delete() }
    }

    @Test fun retryKeepsEepromTargetAndNeverEncodesAsHex() = runBlocking {
        val transport = UsbSerialTransport(context.getSystemService(UsbManager::class.java)!!)
        val session = FirmwareTransferSession(UsbFirmwareConnection(transport), firmware, files, transport)
        val bytes = ByteArray(4096) { (it * 7).toByte() }
        val file = File.createTempFile("eeprom-retry-", ".bin", context.cacheDir)
        try {
            session.saveDump(resolver, Uri.parse("content://missing.firmware.test/output"),
                FirmwareExportFormat.Bin, FirmwareDump(FirmwareMemory.Eeprom, bytes))
            assertEquals(FirmwareTransferState.SaveFailed(FirmwareMemory.Eeprom), session.state.value)
            session.retrySave(resolver, Uri.fromFile(file), FirmwareExportFormat.Hex)
            assertEquals(FirmwareTransferState.SaveFailed(FirmwareMemory.Eeprom), session.state.value)
            assertEquals(0L, file.length())
            session.retrySave(resolver, Uri.fromFile(file), FirmwareExportFormat.Bin)
            assertEquals(FirmwareTransferState.Saved(FirmwareMemory.Eeprom), session.state.value)
            assertArrayEquals(bytes, file.readBytes())
        } finally {
            file.delete()
        }
    }
}
