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

import android.Manifest
import android.app.ActivityManager
import android.os.Bundle
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.hardware.usb.UsbConfiguration
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Parcel
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runEmptyComposeUiTest
import androidx.core.location.LocationManagerCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelProvider
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.hoho.android.usbserial.driver.UsbSerialPort
import java.io.IOException
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.emitAll
import java.util.UUID
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.secu3.android.R
import org.secu3.android.models.RawPacket
import org.secu3.android.models.packets.input.FirmwareInfoPacket
import org.secu3.android.models.packets.input.SensorsPacket
import org.secu3.android.utils.FileHelper
import org.secu3.android.utils.logger.SecuLogger
import org.secu3.android.utils.logger.SecuLogger.RecordingOrigin
import org.secu3.android.utils.logger.SensorLogEncoder
import org.secu3.android.utils.Task
import org.secu3.android.utils.prefs.UserPrefs
import org.secu3.android.utils.prefs.IsolatedUserPrefs
import org.secu3.android.domain.firmware.FirmwareEditorSession
import org.secu3.android.domain.firmware.FirmwareFileStore
import org.secu3.android.domain.firmware.FirmwareMemory
import org.secu3.android.domain.firmware.FirmwareExportFormat
import org.secu3.android.domain.firmware.FirmwareTransferService
import org.secu3.android.domain.firmware.FirmwareTransferSession
import org.secu3.android.domain.firmware.FirmwareImage
import org.secu3.android.domain.firmware.FirmwareTransferState
import org.secu3.android.ui.FIRMWARE_TOOLS_ROUTE
import org.secu3.android.ui.MainActivity
import org.secu3.android.ui.MainActivityViewModel
import org.secu3.android.ui.START_ROUTE
import org.secu3.android.ui.messages.UiMessageQueue
import org.secu3.android.ui.start.StartScreenViewModel
import org.secu3.android.ui.home.HomeViewModel

/** Exercises the production coordinator with an isolated serial port, never a physical ECU. */
class UsbSessionIntegrationTest {
    @SdkSuppress(minSdkVersion = 35)
    @Test fun firmwareServiceClaimsOneRequestAndHandlesStartFailureBeforeOpeningUsb() {
        val context = RecordingServiceContext(InstrumentationRegistry.getInstrumentation().targetContext)
        val transport = UsbSerialTransport(context.getSystemService(UsbManager::class.java)!!)
        val image = FirmwareImage()
        val session = FirmwareTransferSession(UsbFirmwareConnection(transport), image, FirmwareFileStore(image), transport)
        val direct = FirmwareTransferSession.Request(
            usbDevice("/test/firmware", 0x10c4, 0xea60), BootLoaderStartMode.Manual, FirmwareMemory.Flash, FirmwareExportFormat.Hex,
            file = null, preserveCalibrations = false, uri = Uri.parse("content://test/flash.hex"),
        )
        assertTrue(direct.canTransfer)
        assertFalse(direct.copy(uri = null).canTransfer)
        assertFalse(direct.copy(preserveCalibrations = true).canTransfer)
        val editor = FirmwareEditorSession(image, FirmwareFileStore(image))
        val request = direct.copy(format = null, uri = null, editor = checkNotNull(editor.usbRead(null)))
        val unsupported = direct.copy(memory = FirmwareMemory.Eeprom)
        session.startTransfer(context, unsupported)
        assertEquals(FirmwareTransferState.Idle, session.state.value)
        assertNull(session.takeTransfer(unsupported.token))
        assertTrue(context.startedServices.isEmpty())

        context.failNextStart = true
        session.startTransfer(context, request)
        assertEquals(FirmwareTransferState.ServiceFailed, session.state.value)
        assertNull(session.takeTransfer(request.token))

        val retry = request.copy(token = UUID.randomUUID().toString())
        session.startTransfer(context, retry)
        session.startTransfer(context, request)
        session.leaveTools()
        assertEquals(FirmwareTransferState.Reading(0), session.state.value)
        val intent = context.startedServices.single()
        assertEquals(FirmwareTransferService::class.java.name, intent.component?.className)
        assertNull(intent.data)
        assertNull(session.takeTransfer(request.token))
        assertSame(retry, session.takeTransfer(intent.action))
        assertNull(session.takeTransfer(intent.action))

        session.serviceFailed()
        val eeprom = direct.copy(
            memory = FirmwareMemory.Eeprom, format = FirmwareExportFormat.Bin, token = UUID.randomUUID().toString(),
            uri = Uri.parse("content://test/eeprom.bin"),
        )
        assertFalse(eeprom.copy(uri = null).canTransfer)
        assertFalse(eeprom.copy(format = null).canTransfer)
        session.startTransfer(context, eeprom)
        session.startTransfer(context, request)
        session.leaveTools()
        assertEquals(FirmwareTransferState.ReadingEeprom(), session.state.value)
        val read = context.startedServices[1]
        assertEquals(2, context.startedServices.size)
        assertEquals(eeprom.uri, read.data)
        assertTrue(read.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0)
        assertNull(session.takeTransfer(request.token))
        assertSame(eeprom, session.takeTransfer(read.action))
        assertNull(session.takeTransfer(read.action))
    }

    @SdkSuppress(minSdkVersion = 35)
    @Test fun firmwareAdmitsOnlyMatchingEepromSnapshotWithoutFlashOptions() = runBlocking {
        val context = RecordingServiceContext(InstrumentationRegistry.getInstrumentation().targetContext)
        val transport = UsbSerialTransport(context.getSystemService(UsbManager::class.java)!!)
        val image = FirmwareImage()
        val session = FirmwareTransferSession(UsbFirmwareConnection(transport), image, FirmwareFileStore(image), transport)
        val input = java.io.File.createTempFile("eeprom-", ".bin", context.cacheDir)
        try {
            input.writeBytes(ByteArray(4096))
            session.selectEeprom(context.contentResolver, Uri.fromFile(input))
            val file = requireNotNull(session.selectedFile)
            val eeprom = FirmwareTransferSession.Request(
                usbDevice("/test/firmware", 0x10c4, 0xea60), BootLoaderStartMode.Manual, FirmwareMemory.Eeprom,
                format = null, file = file, preserveCalibrations = false,
            )
            for (request in listOf(eeprom.copy(memory = FirmwareMemory.Flash), eeprom.copy(preserveCalibrations = true),
                eeprom.copy(format = FirmwareExportFormat.Bin), eeprom.copy(uri = Uri.fromFile(input)))) {
                assertFalse(request.canTransfer)
                session.startTransfer(context, request)
                assertNull(session.takeTransfer(request.token))
            }
            input.writeBytes(ByteArray(4096) { -1 })
            session.selectEeprom(context.contentResolver, Uri.fromFile(input))
            session.startTransfer(context, eeprom)
            assertNull(session.takeTransfer(eeprom.token))
            assertEquals(FirmwareTransferState.Idle, session.state.value)
            assertTrue(context.startedServices.isEmpty())
            val current = eeprom.copy(file = requireNotNull(session.selectedFile), token = UUID.randomUUID().toString())
            input.delete()
            session.preserveCalibrations = true
            session.startTransfer(context, current)
            session.startTransfer(context, current)
            session.leaveTools()
            val intent = context.startedServices.single()
            assertNull(intent.data)
            assertNull(intent.extras)
            assertEquals(FirmwareTransferState.Opening, session.state.value)
            assertTrue(session.preserveCalibrations)
            val accepted = requireNotNull(session.takeTransfer(intent.action))
            assertSame(current, accepted)
            assertSame(session.selectedFile, accepted.file)
            assertTrue(requireNotNull(accepted.file).preparedBytes().all { it == (-1).toByte() })
            assertNull(session.takeTransfer(current.token))
            session.transfer(accepted, context.contentResolver)
            assertEquals(FirmwareTransferState.WriteFailed(FirmwareFailure.Open), session.state.value)
        } finally {
            input.delete()
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @SdkSuppress(minSdkVersion = 35)
    @Test fun firmwareNotificationOpensOfflineToolsAndActiveTransferSurvivesTaskRemoval() {
        val context = RecordingServiceContext(InstrumentationRegistry.getInstrumentation().targetContext)
        assumeTrue(context.getSystemService(UsbManager::class.java)!!.deviceList.isEmpty())
        val image = FirmwareImage()
        val editor = FirmwareEditorSession(image, FirmwareFileStore(image))
        val request = FirmwareTransferSession.Request(
            usbDevice("/test/firmware", 0x10c4, 0xea60), BootLoaderStartMode.Manual, FirmwareMemory.Flash, null,
            file = null, preserveCalibrations = false, editor = checkNotNull(editor.usbRead(null)),
        )
        runEmptyComposeUiTest {
            val intent = Intent(context, MainActivity::class.java).setAction(FirmwareTransferService.SHOW_FIRMWARE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                onNodeWithText(context.getString(R.string.firmware_usb_absent)).assertExists()
                onNodeWithText(context.getString(R.string.firmware_boot_info)).assertDoesNotExist()
                scenario.onActivity { activity ->
                    assertEquals(FirmwareTransferState.Idle, activity.firmwareSession.state.value)
                    activity.firmwareSession.startTransfer(context, request)
                }
                scenario.recreate()
                onNodeWithText(context.getString(R.string.firmware_page_progress, 0, 512, 0)).assertExists()
            }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                onNodeWithText(context.getString(R.string.firmware_page_progress, 0, 512, 0)).assertExists()
                scenario.onActivity { activity ->
                    activity.onBackPressedDispatcher.onBackPressed()
                    assertEquals(FIRMWARE_TOOLS_ROUTE, activity.rootNavigationController?.currentDestination?.route)
                    assertSame(request, activity.firmwareSession.takeTransfer(request.token))
                    activity.firmwareSession.serviceFailed()
                }
                onNodeWithText(context.getString(R.string.firmware_service_failed)).assertExists()
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                onNodeWithTag("start-connect-button").assertExists()
                scenario.onActivity { assertEquals(FirmwareTransferState.Idle, it.firmwareSession.state.value) }
            }
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @SdkSuppress(minSdkVersion = 35)
    @Test fun firmwareEditorRestoresReservedTransferWithoutReplayingItOrReplacingTheToolsFile() {
        val context = RecordingServiceContext(InstrumentationRegistry.getInstrumentation().targetContext)
        assumeTrue(context.getSystemService(UsbManager::class.java)!!.deviceList.isEmpty())
        val image = FirmwareImage()
        val editor = FirmwareEditorSession(image, FirmwareFileStore(image))
        val bytes = ByteArray(131072).apply {
            "SECU-3 Firmware, Copyright (C) 2007 A. Shabelnikov, http://secu-3.org".toByteArray().copyInto(this, 20)
            byteArrayOf(0x40, 0x70, 3, 2).copyInto(this, 112509)
            byteArrayOf(0x50, 0x7a, 3).copyInto(this, 112519)
            byteArrayOf(0x76, 0x40, 0x34, 0x12).copyInto(this, 129020)
            "1284".toByteArray().copyInto(this, size - 4)
        }
        val selected = java.io.File.createTempFile("tools-eeprom-", ".bin", context.cacheDir)
        val input = java.io.File.createTempFile("editor-doc-", ".bin", context.cacheDir)
        try {
            selected.writeBytes(ByteArray(4096))
            input.writeBytes(bytes)
            runBlocking {
                editor.openFile(context.contentResolver, Uri.fromFile(input))
                editor.editData(112522, byteArrayOf(57))
            }
            val dirty = checkNotNull(editor.state.value)
            val request = FirmwareTransferSession.Request(
                usbDevice("/test/firmware", 0x10c4, 0xea60), BootLoaderStartMode.Manual, FirmwareMemory.Flash,
                format = null, file = null, preserveCalibrations = true, editor = checkNotNull(editor.usbWrite(dirty)),
            )
            runEmptyComposeUiTest {
                val intent = Intent(context, MainActivity::class.java).setAction(FirmwareTransferService.SHOW_FIRMWARE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                    onNodeWithText(context.getString(R.string.firmware_usb_absent)).assertExists()
                    onNodeWithText(context.getString(R.string.firmware_boot_info)).assertDoesNotExist()
                    scenario.onActivity { activity ->
                        val session = activity.firmwareSession
                        runBlocking { session.selectEeprom(context.contentResolver, Uri.fromFile(selected)) }
                        for (invalid in listOf(
                            request.copy(memory = FirmwareMemory.Eeprom), request.copy(uri = Uri.fromFile(input)),
                            request.copy(file = session.selectedFile), request.copy(format = FirmwareExportFormat.Hex),
                        )) assertFalse(session.startTransfer(context, invalid))
                        context.failNextStart = true
                        assertTrue(session.startTransfer(context, request.copy(token = "failed")))
                        assertEquals(FirmwareTransferState.ServiceFailed, session.state.value)
                        assertSame(editor, session.editor)
                        assertTrue(session.startTransfer(context, request))
                        assertFalse(session.startTransfer(context, request))
                        assertEquals(1, context.startedServices.size)
                        assertNull(context.startedServices.single().data)
                        assertNull(context.startedServices.single().extras)
                        assertSame(request, session.takeTransfer(request.token))
                        assertNull(session.takeTransfer(request.token))
                        session.leaveEditor(editor)
                        assertSame(editor, session.editor)
                    }
                }
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    onNodeWithText(context.getString(R.string.firmware_opening)).assertExists()
                    onNodeWithText(context.getString(R.string.firmware_preserve_mode)).assertExists()
                    onNodeWithText(input.name).assertExists()
                    onNodeWithText(selected.name).assertDoesNotExist()
                    scenario.recreate()
                    onNodeWithText(context.getString(R.string.firmware_opening)).assertExists()
                    scenario.onActivity { activity ->
                        activity.onBackPressedDispatcher.onBackPressed()
                        assertEquals(FIRMWARE_TOOLS_ROUTE, activity.rootNavigationController?.currentDestination?.route)
                        activity.firmwareSession.serviceFailed()
                    }
                    onNodeWithText(context.getString(R.string.firmware_service_failed)).assertExists()
                }
                ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                    onNodeWithText(input.name).assertExists()
                    onNodeWithText(selected.name).assertExists()
                    onNodeWithText(context.getString(R.string.firmware_service_failed)).assertExists()
                    assertSame(dirty, editor.state.value)
                    assertEquals(1, context.startedServices.size)
                    scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                    onNodeWithText(context.getString(R.string.dashboard_editor_discard)).performClick()
                    onNodeWithTag("start-connect-button").assertExists()
                }
            }
        } finally {
            input.delete()
            selected.delete()
        }
    }

    @Test fun startProgressTracksCancellablePreparationAndTerminalManagerEvent() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val addressKey = stringPreferencesKey(context.getString(org.secu3.android.R.string.pref_bluetooth_device_address_key))
        val store = DelayedPreferencesDataStore(mutablePreferencesOf(addressKey to "02:00:00:00:00:01"))
        val fixture = Fixture(delayedStore = store)
        val viewModel = StartScreenViewModel(
            BluetoothDeviceSetup(context, context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager, fixture.prefs),
            fixture.manager,
            context.packageManager,
            context.getSystemService(Context.USB_SERVICE) as UsbManager,
            BluetoothPermissionPolicy(),
            UiMessageQueue(),
        )
        val viewModelStore = ViewModelStore()
        InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModelStore.put("start", viewModel) }
        try {
            store.initialReadStarted.await()
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                viewModel.onStartRouteActive(true)
                viewModel.onStartActivityForegrounded(true)
                viewModel.startBluetoothConnection()
                assertTrue("preference preparation must immediately show Cancel", viewModel.uiState.value.connecting)
            }

            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                viewModel.cancelConnection()
                assertFalse(viewModel.uiState.value.connecting)
                viewModel.startBluetoothConnection()
                assertTrue("replacement preparation must remain visible while the same preference read is gated", viewModel.uiState.value.connecting)
                viewModel.cancelConnection()
                assertFalse(viewModel.uiState.value.connecting)
            }

            store.releaseInitialRead.complete(Unit)
            delay(100)
            assertEquals("NONE", fixture.currentTransport())
            assertFalse(fixture.isBluetoothRunning())
            fixture.selectBluetoothSessionForTest()
            fixture.publishConnectionStateForTest(Connecting)
            fixture.await { viewModel.uiState.value.connecting }

            fixture.publishConnectionStateForTest(ConnectionTimeout)
            fixture.await { !viewModel.uiState.value.connecting }
            assertTrue("terminal status clears progress even before transport running state changes", fixture.manager.isConnectionRunning)
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModelStore.clear() }
            fixture.close()
        }
    }

    @Test fun homeExitKeepsConfirmedUsbSessionLocked() = runBlocking {
        val fixture = Fixture()
        val viewModel = HomeViewModel(fixture.manager)
        val viewModelStore = ViewModelStore()
        InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModelStore.put("home", viewModel) }
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModel.requestExit() }
            fixture.attach(96)
            fixture.confirmFirmware()
            assertTrue(fixture.manager.isUsbReady)

            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                viewModel.confirmExit()
                assertFalse("Home must keep the confirmed USB session locked", viewModel.returnToStart.value)
            }
            assertTrue(fixture.manager.isConnectionRunning)
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModelStore.clear() }
            fixture.close()
        }
    }

    @Test fun startCancelHonorsUsbSessionLockButManagerDisconnectAlwaysStops() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fixture = Fixture()
        val viewModel = StartScreenViewModel(
            BluetoothDeviceSetup(context, context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager, fixture.prefs),
            fixture.manager,
            context.packageManager,
            context.getSystemService(Context.USB_SERVICE) as UsbManager,
            BluetoothPermissionPolicy(),
            UiMessageQueue(),
        )
        val viewModelStore = ViewModelStore()
        InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModelStore.put("start", viewModel) }
        try {
            fixture.attach(97)
            fixture.confirmFirmware()

            InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModel.cancelConnection() }
            assertTrue(fixture.manager.isUsbReady)
            assertTrue(fixture.manager.isConnectionRunning)

            fixture.manager.stopConnection()
            assertFalse(fixture.manager.isUsbReady)
            assertFalse(fixture.manager.isConnectionRunning)
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModelStore.clear() }
            fixture.close()
        }
    }

    @Test fun confirmedUsbReadinessSurvivesPhysicalEndpointClosureUntilStopped() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(98)
            fixture.confirmFirmware()
            assertTrue(fixture.manager.isConnected)
            assertTrue(fixture.manager.isUsbReady)

            fixture.closeUsbEndpoint()

            assertFalse(fixture.manager.isConnected)
            assertTrue("readiness stays latched until attempt invalidation", fixture.manager.isUsbReady)
            fixture.manager.stopConnection()
            assertFalse(fixture.manager.isUsbReady)
        } finally {
            fixture.close()
        }
    }

    @Test fun firmwareStateReplaysCurrentUsbFirmwareAndClearsOnSessionReplacement() = runBlocking {
        val fixture = Fixture()
        try {
            assertNull(fixture.manager.firmwareInfo.value)
            fixture.attach(74)
            fixture.confirmFirmware()
            val firstFirmware = fixture.manager.fwInfo
            assertNotNull(firstFirmware)
            assertSame(firstFirmware, fixture.manager.firmwareInfo.first())

            assertTrue(fixture.manager.onUsbDeviceDetached(74))
            assertNull(fixture.manager.firmwareInfo.value)
            assertNull(fixture.manager.fwInfo)

            fixture.attach(75)
            assertNull(fixture.manager.firmwareInfo.first())
            fixture.confirmFirmware()
            assertNotNull(fixture.manager.firmwareInfo.value)
            assertSame(fixture.manager.fwInfo, fixture.manager.firmwareInfo.value)
            assertTrue(firstFirmware !== fixture.manager.firmwareInfo.value)
        } finally {
            fixture.close()
        }
    }

    @Test fun firmwareStateClearsWhenBluetoothSessionStops() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.selectBluetoothSessionForTest()
            fixture.await { fixture.btDriver.packets.subscriptionCount.value > 0 }
            fixture.emitBluetoothPacket(firmwarePacket())
            fixture.await { fixture.manager.firmwareInfo.value != null }
            assertSame(fixture.manager.fwInfo, fixture.manager.firmwareInfo.first())

            fixture.manager.stopConnection()
            assertNull(fixture.manager.firmwareInfo.value)
            assertNull(fixture.manager.fwInfo)
        } finally {
            fixture.close()
        }
    }

    @Test fun requestSubscribesBeforeSendingAndReceivesImmediateFirmwareReply() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(73)
            val existingSubscribers = fixture.attemptPackets.subscriptionCount.value
            var requestSent = false

            val reply = withTimeout(3_000) {
                fixture.manager.receivedPacketFlow {
                    assertTrue(fixture.attemptPackets.subscriptionCount.value > existingSubscribers)
                    requestSent = true
                    launch(start = CoroutineStart.UNDISPATCHED) {
                        fixture.emitUsbPacket(firmwarePacket())
                    }
                }.first()
            }

            assertTrue(requestSent)
            assertTrue(reply is FirmwareInfoPacket)
            assertTrue(fixture.manager.isConnected)
        } finally {
            fixture.close()
        }
    }

    @Test fun requestWithoutSelectedTransportWaitsWithoutSending() = runBlocking {
        val fixture = Fixture()
        try {
            var requestSent = false
            val reply = withTimeoutOrNull(100) {
                fixture.manager.receivedPacketFlow { requestSent = true }.first()
            }

            assertNull(reply)
            assertFalse(requestSent)
        } finally {
            fixture.close()
        }
    }

    @Test fun mergedPacketFlowReceivesBluetoothAndUsbPacketsAcrossTransportSelection() = runBlocking {
        val fixture = Fixture()
        val packets = Channel<org.secu3.android.models.packets.base.InputPacket>(Channel.UNLIMITED)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            fixture.manager.receivedPacketFlow.collect(packets::send)
        }
        try {
            fixture.selectBluetoothSessionForTest()
            fixture.await { fixture.btDriver.packets.subscriptionCount.value > 0 }
            fixture.emitBluetoothPacket(firmwarePacket())
            assertTrue(withTimeout(3_000) { packets.receive() } is FirmwareInfoPacket)

            fixture.attach(74)
            fixture.await { fixture.usbDriver.packets.subscriptionCount.value > 0 }
            fixture.emitUsbPacket(firmwarePacket())
            assertTrue(withTimeout(3_000) { packets.receive() } is FirmwareInfoPacket)
        } finally {
            collector.cancel()
            fixture.close()
        }
    }

    @Test fun sensorCalibrationWaitsForSettingsWithoutBlockingFirmwareAndUpdatesBothStreams() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val calibrationKey = intPreferencesKey(UserPrefs.FUEL_FLOW_PULSES_PER_LITRE_KEY)
        val store = DelayedPreferencesDataStore(mutablePreferencesOf(calibrationKey to 8_000))
        val fixture = Fixture(delayedStore = store)
        try {
            store.initialReadStarted.await()
            fixture.selectBluetoothSessionForTest()
            val packets = Channel<org.secu3.android.models.packets.base.InputPacket>(Channel.UNLIMITED)
            val collector = launch(start = CoroutineStart.UNDISPATCHED) {
                fixture.manager.receivedPacketFlow.collect(packets::send)
            }
            fixture.await { fixture.btDriver.packets.subscriptionCount.value > 0 }

            // A sensor frame before settings is discarded, while firmware still reaches the
            // consumer and can complete connection setup.
            fixture.emitBluetoothPacket(sensorFlowFrame())
            fixture.emitBluetoothPacket(firmwarePacket())
            assertTrue(withTimeout(3_000) { packets.receive() } is FirmwareInfoPacket)
            assertTrue(packets.tryReceive().isFailure)

            store.releaseInitialRead.complete(Unit)
            fixture.await { fixture.currentFuelFlowCalibration() == 8_000 }
            fixture.emitBluetoothPacket(sensorFlowFrame())
            val firstSensor = withTimeout(3_000) { packets.receive() } as SensorsPacket
            assertEquals(4.5f, firstSensor.inj_ffh, .0001f)
            assertEquals(4.5f, firstSensor.inj_ffd, .0001f)

            fixture.prefs.setFuelFlowPulsesPerLitre(32_000)
            fixture.await { fixture.currentFuelFlowCalibration() == 32_000 }
            val subscribed = CompletableDeferred<Unit>()
            val requestSensor = async(start = CoroutineStart.UNDISPATCHED) {
                fixture.manager.receivedPacketFlow { subscribed.complete(Unit) }
                    .filterIsInstance<SensorsPacket>().first()
            }
            subscribed.await()
            fixture.emitBluetoothPacket(sensorFlowFrame())
            val requestResult = withTimeout(3_000) { requestSensor.await() }
            assertEquals(1.125f, requestResult.inj_ffh, .0001f)
            assertEquals(1.125f, requestResult.inj_ffd, .0001f)
            collector.cancel()
        } finally {
            store.releaseInitialRead.complete(Unit)
            fixture.close()
        }
    }

    @Test fun manualUsbExhaustionBlocksAutomaticRestartButAllowsManualRetry() = runBlocking {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/099/010", 0x1234, 0x5678)
        try {
            fixture.analytics.setUserConsent(true)
            fixture.analytics.start()
            fixture.setAutoConnect(true)
            fixture.setConnectionRetriesPreference(2)
            fixture.startUsbConnection(device)
            fixture.await(6_000) { fixture.states.lastOrNull() == ConnectionTimeout }
            assertEquals(2, fixture.usb.openCount)
            assertEquals(listOf(Disconnected, ConnectionTimeout), fixture.states.takeLast(2))
            assertEquals("NONE", fixture.currentTransport())
            assertFalse(fixture.manager.canAutoConnect)
            assertEquals(1, fixture.analyticsEvents.count { it.second.getString("category") == "retries_exhausted" })
            fixture.manager.startUsbConnection(device, automatic = true)
            assertEquals("NONE", fixture.currentTransport())
            fixture.allowUsbPortOpen()
            fixture.startUsbConnection(device)
            fixture.confirmFirmware()
            assertEquals(3, fixture.usb.openCount)
            fixture.manager.stopConnection()
            fixture.manager.onAppLaunch()
            assertTrue(fixture.manager.canAutoConnect)
        } finally { fixture.close() }
    }

    @Test fun manualUsbHandshakeTimeoutUsesOneAttemptAndReleasesDevice() = runBlocking {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/099/011", 0x1234, 0x5678)
        try {
            fixture.setConnectionRetriesPreference(1)
            fixture.allowUsbPortOpen()
            fixture.startUsbConnection(device)
            fixture.await(9_000) { fixture.states.lastOrNull() == ConnectionTimeout }
            assertEquals(1, fixture.usb.openCount)
            assertFalse(fixture.usb.isConnected)
            assertFalse(fixture.manager.onUsbDeviceDetached(device.deviceId))
            assertTrue(fixture.states.contains(UsbAwaitingEcu))
        } finally { fixture.close() }
    }

    @Test fun manualUsbRecoveryGetsFullLimitAfterSuccessfulRetry() = runBlocking {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/099/012", 0x1234, 0x5678)
        try {
            fixture.setConnectionRetriesPreference(2)
            fixture.usb.nextPort = {
                fixture.allowUsbPortOpen()
                throw IOException("first open failed")
            }
            fixture.startUsbConnection(device)
            fixture.await(5_000) { fixture.usb.isConnected }
            fixture.confirmFirmware()
            assertEquals(2, fixture.usb.openCount)
            fixture.usb.nextPort = { throw IOException("recovery failed") }
            fixture.closeUsbEndpoint()
            fixture.await(8_000) { fixture.states.lastOrNull() == ConnectionTimeout }
            assertEquals(4, fixture.usb.openCount)
            assertFalse(fixture.serviceIsStarted())
        } finally { fixture.close() }
    }

    @Test fun manualUsbRechecksLimitDuringPauseAndClosesAutoLogOnExhaustion() = runBlocking {
        val fixture = Fixture()
        val files = FileHelper(InstrumentationRegistry.getInstrumentation().targetContext, fixture.analytics)
        val before = files.listOfLogs.toSet()
        try {
            fixture.prefs.setAutoLoggingEnabled(true)
            fixture.await { fixture.automaticLoggingPolicy() == true }
            fixture.setConnectionRetriesPreference(5)
            fixture.startUsbConnection(usbDevice("/dev/bus/usb/099/014", 0x1234, 0x5678))
            fixture.await { fixture.usb.openCount == 1 && fixture.logger.isLoggerStarted }
            fixture.setConnectionRetriesPreference(1)
            fixture.await(5_000) { fixture.states.lastOrNull() == ConnectionTimeout }
            fixture.logger.awaitCommandsForTests()
            assertFalse(fixture.logger.isLoggerStarted)
            assertEquals(before, files.listOfLogs.toSet())
            assertEquals(1, fixture.usb.openCount)
        } finally { fixture.close() }
    }

    @Test fun automaticUsbIgnoresManualLimit() = runBlocking {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/099/013", 0x1234, 0x5678)
        try {
            fixture.setConnectionRetriesPreference(1)
            fixture.setAutoConnect(true)
            fixture.usb.testDevice = device
            fixture.manager.startUsbConnection(device, automatic = true)
            fixture.await(5_000) { fixture.usb.openCount >= 2 }
            assertFalse(fixture.states.contains(ConnectionTimeout))
            fixture.manager.cancelConnection()
            assertEquals("NONE", fixture.currentTransport())
        } finally { fixture.close() }
    }

    @Test fun usbOpenFailureRetriesWithoutEndingAttachmentSession() = runBlocking {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/099/001", 0x1234, 0x5678)
        try {
            fixture.startUsbConnection(device)
            fixture.await(6_000) { fixture.usb.openCount >= 2 }
            assertEquals(Connecting, fixture.manager.currentConnectionState)
            assertEquals(0, fixture.disconnectionCount())
        } finally { fixture.close() }
    }

    @Test fun usbStartWithoutGrantDoesNotSelectOrRetryTransport() = runBlocking {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/099/002", 0x1234, 0x5678)
        val fileHelper = FileHelper(InstrumentationRegistry.getInstrumentation().targetContext, fixture.analytics)
        val existingLogs = fileHelper.listOfLogs.toSet()
        try {
            fixture.prefs.setAutoLoggingEnabled(true)
            fixture.await { fixture.automaticLoggingPolicy() == true }
            fixture.usb.testDevice = device
            fixture.usb.permissionGranted = false
            fixture.manager.startUsbConnection(device)
            delay(100)
            fixture.logger.awaitCommandsForTests()

            assertEquals("NONE", fixture.currentTransport())
            assertEquals(Disconnected, fixture.manager.currentConnectionState)
            assertFalse(fixture.manager.isConnectionRunning)
            assertEquals(0, fixture.usb.openCount)
            assertFalse(fixture.logger.isLoggerStarted)
            assertEquals(existingLogs, fileHelper.listOfLogs.toSet())
        } finally {
            fixture.close()
        }
    }

    @Test fun permissionRevokedAtUsbOpenStopsAndDoesNotRetry() = runBlocking {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/099/003", 0x1234, 0x5678)
        try {
            fixture.usb.testDevice = device
            fixture.usb.permissionGranted = true
            fixture.usb.throwSecurityExceptionOnOpen = true
            fixture.manager.startUsbConnection(device)
            fixture.await { fixture.currentTransport() == "NONE" && !fixture.manager.isConnectionRunning }

            assertEquals(1, fixture.usb.openCount)
            delay(2_100)
            assertEquals(1, fixture.usb.openCount)
        } finally {
            fixture.close()
        }
    }

    @Test fun establishedUsbReadFailureUsesReconnectingAfterInitialConnecting() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(116)
            fixture.startUsbReader()
            fixture.await { fixture.usb.isConnected }
            assertEquals(Connecting, fixture.manager.currentConnectionState)

            fixture.queueUsbInput(firmwarePacketWire())
            fixture.await { fixture.manager.isConnected }
            fixture.closeUsbEndpoint()
            fixture.await { fixture.manager.currentConnectionState == UsbReconnecting }
            assertEquals(1, fixture.disconnectionCount())
        } finally { fixture.close() }
    }

    @Test fun analyticsCountsOneAdmittedRequestAndDoesNotCountRecoveryAsAnotherRequestSuccess() = runBlocking {
        val fixture = Fixture()
        var step = "consent"
        try {
            fixture.analytics.setUserConsent(true)
            fixture.analytics.start()
            fixture.allowUsbPortOpen()
            step = "start usb"
            fixture.startUsbReader()
            step = "first firmware"
            fixture.confirmFirmware()
            step = "request result"
            fixture.await { fixture.analyticsEvents.any { it.first == "connection_result" } }
            fixture.elapsedRealtime = 1_250L

            step = "fail first attempt"
            fixture.failUsbAttempt(noResponse = true)
            fixture.elapsedRealtime = 46_250L
            step = "begin retry"
            fixture.beginUsbRetry()
            step = "second firmware"
            fixture.confirmFirmware()
            fixture.elapsedRealtime += 2_750L
            fixture.manager.stopConnection()
            fixture.manager.stopConnection()

            val attempts = fixture.analyticsEvents.filter { it.first == "connection_attempt" }
            val results = fixture.analyticsEvents.filter { it.first == "connection_result" }
            val ended = fixture.analyticsEvents.filter { it.first == "connection_ended" }
            assertEquals(1, attempts.size)
            assertEquals("usb", attempts.single().second.getString("transport"))
            assertEquals(1, results.count { it.second.getString("result") == "success" })
            assertEquals(1, results.count { it.second.getString("category") == "ecu_timeout" })
            assertEquals(1, ended.size)
            assertEquals("usb", ended.single().second.getString("transport"))
            assertEquals(4L, ended.single().second.getLong("duration_seconds"))
        } catch (error: Throwable) {
            throw AssertionError("Analytics connection test failed during $step", error)
        } finally {
            fixture.close()
        }
    }

    @Test fun usbFirmwareHandshakeTimeoutRetriesWithoutEndingAttachmentSession() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(115)
            fixture.startUsbReader()
            val transportJob = fixture.activeUsbRunJob()
            fixture.await(9_000) { fixture.usb.openCount >= 2 }
            assertEquals(UsbAwaitingEcu, fixture.manager.currentConnectionState)
            assertEquals(transportJob, fixture.activeUsbRunJob())
            assertEquals(0, fixture.disconnectionCount())
        } finally { fixture.close() }
    }

    @Test fun openUsbPortWithoutValidEcuPacketsEmitsAnAttemptScopedNoResponse() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(107)
            assertTrue("the simulated USB adapter remains open before ECU silence expires", fixture.usb.isConnected)
            val startedAt = System.nanoTime()
            val noResponse = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeout(8_000) { fixture.attemptFailures.first { it.state == UsbAwaitingEcu } }
            }
            fixture.startUsbReader()

            assertEquals(UsbAwaitingEcu, noResponse.await().state)
            assertTrue("valid-packet silence must wait for its deadline", (System.nanoTime() - startedAt) / 1_000_000 >= 5_000)
            assertFalse("the timed-out serial endpoint is closed for the normal retry path", fixture.usb.isConnected)
        } finally {
            fixture.close()
        }
    }

    @Test fun invalidUsbBytesDoNotExtendEcuLivenessDeadline() = runBlocking {
        val fixture = Fixture()
        val garbage = launch {
            while (true) {
                fixture.queueUsbInput(byteArrayOf(0x01, 0x40, 0x79, 0x0d))
                delay(300)
            }
        }
        try {
            fixture.attach(109)
            val startedAt = System.nanoTime()
            val noResponse = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeout(8_000) { fixture.attemptFailures.first { it.state == UsbAwaitingEcu } }
            }
            fixture.startUsbReader()

            assertEquals(UsbAwaitingEcu, noResponse.await().state)
            assertTrue("malformed bytes must not postpone the liveness deadline", (System.nanoTime() - startedAt) / 1_000_000 < 6_500)
        } finally {
            garbage.cancel()
            fixture.close()
        }
    }

    @Test fun validUsbPacketRestartsEcuLivenessDeadline() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(110)
            val noResponse = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeout(10_000) { fixture.attemptFailures.first { it.state == UsbReconnectingAwaitingEcu } }
            }
            fixture.startUsbReader()
            delay(2_200)
            val validPacketQueuedAt = System.nanoTime()
            fixture.queueUsbInput(firmwarePacketWire())

            assertEquals(UsbReconnectingAwaitingEcu, noResponse.await().state)
            assertTrue(
                "a valid ECU packet starts a fresh full liveness interval when read",
                (System.nanoTime() - validPacketQueuedAt) / 1_000_000 >= 4_500,
            )
        } finally {
            fixture.close()
        }
    }

    @Test fun slowPacketConsumerDoesNotBlockUsbReadsOrSilenceDetection() = runBlocking {
        val fixture = Fixture()
        val firstPacketReceived = CompletableDeferred<Unit>()
        val releaseFirstPacket = CompletableDeferred<Unit>()
        val slowConsumer = launch(start = CoroutineStart.UNDISPATCHED) {
            fixture.usb.receivedPacketFlow.collect {
                if (firstPacketReceived.complete(Unit)) releaseFirstPacket.await()
            }
        }
        try {
            fixture.attach(111)
            val noResponse = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeout(18_000) { fixture.attemptFailures.first { it.state == UsbReconnectingAwaitingEcu } }
            }
            fixture.startUsbReader()
            val wirePacket = firmwarePacketWire()
            fixture.queueUsbInput(wirePacket)
            withTimeout(3_000) { firstPacketReceived.await() }
            repeat(12) {
                fixture.queueUsbInput(wirePacket)
                delay(500)
            }
            fixture.await { fixture.usbChunksRead.get() == 13 }
            assertFalse("valid USB frames must keep the connection alive", noResponse.isCompleted)
            assertEquals(UsbReconnectingAwaitingEcu, noResponse.await().state)
        } finally {
            releaseFirstPacket.complete(Unit)
            slowConsumer.cancel()
            fixture.close()
        }
    }

    @Test fun noResponseForConfirmedUsbClearsFirmwareUntilRecovery() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(108)
            fixture.confirmFirmware()
            val transportJob = fixture.activeUsbRunJob()
            assertTrue(fixture.manager.isUsbReady)
            fixture.failUsbAttempt(noResponse = true)
            assertEquals(UsbReconnectingAwaitingEcu, fixture.manager.currentConnectionState)
            assertNull(fixture.manager.firmwareInfo.value)
            assertFalse(fixture.manager.isUsbReady)
            assertEquals("an established ECU loss publishes Disconnected", 1, fixture.disconnectionCount())
            assertEquals("retry stays within the selected transport run", transportJob, fixture.activeUsbRunJob())
            fixture.beginUsbRetry()
            assertEquals("ignition guidance remains active after the established connection loses ECU replies", UsbReconnectingAwaitingEcu, fixture.manager.currentConnectionState)
            fixture.confirmFirmware()
            assertEquals(Connected, fixture.manager.currentConnectionState)
            assertTrue("a new attempt on the same attachment restores the send gate", fixture.manager.isConnected)
            assertNotNull(fixture.manager.firmwareInfo.value)
            assertEquals("new firmware confirmation supersedes the loss status", Connected, fixture.states.last())

            fixture.failUsbAttempt(noResponse = false)
            assertEquals("ordinary transport failures end the recovered session", 2, fixture.disconnectionCount())
            assertNull(fixture.manager.firmwareInfo.value)
            assertFalse(fixture.manager.isUsbReady)

            fixture.beginUsbRetry()
            fixture.confirmFirmware()
            assertEquals(Connected, fixture.states.last())
            assertTrue(fixture.manager.isConnected)
        } finally {
            fixture.close()
        }
    }

    @Test fun physicalDetachAfterEcuTimeoutPublishesAnotherDisconnected() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(112)
            fixture.confirmFirmware()
            val transportJob = fixture.activeUsbRunJob()

            fixture.failUsbAttempt(noResponse = true)
            assertEquals(1, fixture.disconnectionCount())
            assertEquals(transportJob, fixture.activeUsbRunJob())

            assertTrue(fixture.manager.onUsbDeviceDetached(112))
            assertEquals("cable removal publishes a fresh Disconnected after ECU silence", 2, fixture.disconnectionCount())
            assertNull(fixture.activeUsbRunJob())
        } finally {
            fixture.close()
        }
    }

    @Test fun productionRetryLoopRecoversAcrossSuccessiveLogicalSessions() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(113)
            // Keep the production coordinator running; only physical USB opening is bypassed.
            fixture.startUsbReader()
            fixture.confirmFirmware()

            repeat(2) { index ->
                val openCount = fixture.usb.openCount
                val transportJob = fixture.activeUsbRunJob()
                fixture.failUsbAttempt(noResponse = true)
                assertEquals(index + 1, fixture.disconnectionCount())
                assertEquals(transportJob, fixture.activeUsbRunJob())

                fixture.await(6_000) { fixture.usb.openCount > openCount && fixture.usb.isConnected }
                fixture.confirmFirmware()
                assertEquals(Connected, fixture.states.last())
                assertEquals(Connected, fixture.manager.currentConnectionState)
            }
        } finally {
            fixture.close()
        }
    }

    @Test fun timedOutDeviceOpenCannotInstallAnEndpoint() = runBlocking {
        val fixture = Fixture()
        val resume = CountDownLatch(1)
        try {
            fixture.attach(117)
            fixture.usb.beforeInstall = { check(resume.await(10, TimeUnit.SECONDS)) }
            fixture.startUsbReader()
            fixture.await(6_000) { fixture.manager.currentConnectionState == UsbAwaitingEcu }
            resume.countDown()
            fixture.await { fixture.usb.installAccepted != null }
            assertEquals(false, fixture.usb.installAccepted)
            assertFalse(fixture.usb.isConnected)
        } finally {
            resume.countDown()
            fixture.close()
        }
    }

    @Test fun transportReservesPortUntilInterruptedOpenAndCloseBothFinish() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val transport = UsbSerialTransport(context.getSystemService(Context.USB_SERVICE) as UsbManager)
        val opening = CountDownLatch(1)
        val closing = CountDownLatch(1)
        val finishClose = CountDownLatch(1)
        val closes = AtomicInteger()
        val open = AtomicBoolean(true)
        val port = Proxy.newProxyInstance(UsbSerialPort::class.java.classLoader, arrayOf(UsbSerialPort::class.java)) { _, method, _ ->
            when (method.name) {
                "isOpen" -> open.get()
                "close" -> {
                    closes.incrementAndGet()
                    closing.countDown()
                    check(finishClose.await(5, TimeUnit.SECONDS))
                    open.set(false)
                    null
                }
                else -> null
            }
        } as UsbSerialPort
        val attempt = async(Dispatchers.IO) {
            runCatching {
                transport.openPort(port) {
                    opening.countDown()
                    check(closing.await(5, TimeUnit.SECONDS))
                }
            }
        }
        check(opening.await(5, TimeUnit.SECONDS))
        val close = async(Dispatchers.IO) { transport.close(port) }
        try {
            check(closing.await(5, TimeUnit.SECONDS))
            assertTrue(runCatching { transport.openPort(port) {} }.exceptionOrNull() is IOException)
        } finally {
            finishClose.countDown()
        }
        close.await()
        assertTrue(attempt.await().exceptionOrNull() is IOException)
        assertEquals(1, closes.get())
        val lateOpen = runCatching {
            transport.openPort(port) {
                transport.close(port)
                assertTrue(runCatching { transport.openPort(port) {} }.exceptionOrNull() is IOException)
                open.set(true) // Driver returns successfully after the watchdog already closed it.
            }
        }
        assertTrue(lateOpen.exceptionOrNull() is IOException)
        assertFalse(open.get())
        transport.openPort(port) { open.set(true) }
        transport.close(port)
        assertFalse(open.get())
    }

    @Test fun stoppingBluetoothOnlyStopsPendingAttempts() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.selectBluetoothSessionForTest()
            assertFalse(fixture.manager.stopPendingConnection())
            assertEquals(Connected, fixture.manager.currentConnectionState)
            fixture.btDriver.publish(Connecting)
            assertTrue(fixture.manager.stopPendingConnection())
            assertFalse(fixture.manager.automaticConnectionCancelled)
            fixture.manager.cancelConnection()
            assertTrue(fixture.manager.stopPendingConnection())
            assertTrue(fixture.manager.automaticConnectionCancelled)
        } finally { fixture.close() }
    }

    @Test fun stoppingPendingConnectionPreservesAutomaticPolicyAndProtectsConfirmedUsb() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(118)
            fixture.startUsbReader()
            fixture.await { fixture.usb.isConnected }
            assertTrue(fixture.manager.stopPendingConnection())
            assertFalse(fixture.manager.automaticConnectionCancelled)
            fixture.startUsbReader()
            fixture.confirmFirmware()
            assertFalse(fixture.manager.stopPendingConnection())
            assertTrue(fixture.manager.isConnected)
            fixture.manager.cancelConnection()
            assertTrue(fixture.manager.stopPendingConnection())
            assertTrue(fixture.manager.automaticConnectionCancelled)
        } finally { fixture.close() }
    }

    @Test fun blockedUsbOpeningCannotOutliveTheFirmwareDeadline() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(117)
            fixture.usb.openDelayMillis = 6_500
            fixture.startUsbReader()
            fixture.await(6_000) { fixture.manager.currentConnectionState == UsbAwaitingEcu }
            assertFalse(fixture.manager.isConnected)
            assertFalse(fixture.usb.isConnected)
            assertEquals(0, fixture.disconnectionCount())
        } finally { fixture.close() }
    }

    @Test fun closedUsbEndpointEndsTheConfirmedSessionWithoutReadException() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(116)
            fixture.startUsbReader()
            fixture.await { fixture.usb.isConnected }
            fixture.queueUsbInput(firmwarePacketWire())
            fixture.await { fixture.manager.currentConnectionState == Connected }
            fixture.closeUsbEndpoint()
            fixture.await { fixture.disconnectionCount() == 1 }
            assertEquals(1, fixture.disconnectionCount())
            assertFalse(fixture.manager.isConnected)
        } finally { fixture.close() }
    }

    @Test fun firmwareHandshakeGatesWritesAndOnlyMatchingDetachEndsTheLockedSession() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(71)
            fixture.manager.sendNewTask(Task.Secu3ReadSensors)
            delay(100)
            assertFalse(fixture.manager.isConnected)
            assertTrue(fixture.writes.isEmpty())

            fixture.confirmFirmware()
            assertNotNull(fixture.manager.fwInfo)
            fixture.manager.sendNewTask(Task.Secu3ReadSensors)
            fixture.await { fixture.writes.size == 1 }

            assertFalse(fixture.manager.onUsbDeviceDetached(72))
            assertTrue(fixture.manager.isConnected)
            assertTrue(fixture.manager.isUsbReady)

            assertTrue(fixture.manager.onUsbDeviceDetached(71))
            assertFalse(fixture.manager.isConnected)
            assertFalse(fixture.manager.isUsbReady)
            assertNull(fixture.manager.fwInfo)
            assertEquals(Disconnected, fixture.manager.currentConnectionState)
            fixture.manager.sendNewTask(Task.Secu3ReadSensors)
            delay(100)
            assertEquals(1, fixture.writes.size)
        } finally {
            fixture.close()
        }
    }

    @Test fun delayedBluetoothStatesCannotBreakConfirmedUsb() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(81)
            fixture.confirmFirmware()
            fixture.emitBluetoothEvent(ConnectionEvent(Disconnected))
            fixture.emitBluetoothEvent(ConnectionEvent(ConnectionFailed(IOException("old Bluetooth failure"))))
            delay(100)

            assertEquals(Connected, fixture.manager.currentConnectionState)
            assertTrue(fixture.manager.isUsbReady)
            assertTrue(fixture.manager.isConnected)
        } finally {
            fixture.close()
        }
    }

    @Test fun managerDisconnectStopsConfirmedUsbSession() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(82)
            fixture.confirmFirmware()

            synchronized(fixture.manager) {
                val beforeStop = fixture.serviceContext.commandHistory.size
                fixture.manager.stopConnection()
                assertEquals(listOf(false), fixture.serviceContext.commandHistory.drop(beforeStop))
            }
            assertFalse(fixture.manager.isUsbReady)
            assertFalse(fixture.manager.isConnectionRunning)
            assertEquals(Disconnected, fixture.manager.currentConnectionState)
        } finally {
            fixture.close()
        }
    }

    @Test fun attachmentSynchronizationDetectsMissedDetachBeforeAnotherResume() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(79)
            fixture.confirmFirmware()

            fixture.manager.reconcileUsbAttachments(Result.success(emptyList()))
            assertEquals(1, fixture.disconnectionCount())
            assertEquals(Disconnected, fixture.manager.currentConnectionState)
            assertFalse(fixture.manager.isUsbReady)

            fixture.manager.reconcileUsbAttachments(Result.success(emptyList()))
            assertEquals("repeated synchronization does not repeat the loss", 1, fixture.disconnectionCount())
        } finally {
            fixture.close()
        }
    }

    @Test fun usbDetachStopsServiceImmediatelyAndPublishesDisconnected() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.setBackgroundWorkPreference(true)
            fixture.attach(80)
            fixture.confirmFirmware()
            fixture.foregroundOnStart()
            assertTrue(fixture.serviceIsStarted())

            assertTrue(fixture.manager.onUsbDeviceDetached(80))

            assertEquals(false, fixture.serviceContext.commandHistory.last())
            assertEquals(Disconnected, fixture.states.last())
        } finally {
            fixture.close()
        }
    }

    @Test fun delayedFirstBackgroundPolicyUsesTheRealBackgroundTransition() = runBlocking {
        for (savedEnabled in listOf(true, false)) {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val policyKey = booleanPreferencesKey(context.getString(org.secu3.android.R.string.pref_background_work_key))
            val store = DelayedPreferencesDataStore(mutablePreferencesOf(policyKey to savedEnabled))
            val fixture = Fixture(delayedStore = store)
            try {
                store.initialReadStarted.await()
                fixture.selectBluetoothSessionForTest()
                fixture.manager.onAppBackgrounded()
                assertNull("policy must remain unknown until DataStore's first read", fixture.backgroundPolicy())
                assertEquals(0, fixture.disconnectionCount())

                store.releaseInitialRead.complete(Unit)
                fixture.await { fixture.backgroundPolicy() == savedEnabled }
                if (savedEnabled) {
                    assertTrue("saved background permission keeps an active retry session", fixture.manager.isConnectionRunning)
                    assertEquals(0, fixture.disconnectionCount())
                } else {
                    fixture.await { fixture.manager.currentConnectionState == Disconnected }
                    assertFalse(fixture.manager.isConnectionRunning)
                }
            } finally {
                fixture.close()
            }
        }
    }

    @Test fun automaticBluetoothPreflightKeepsServiceUntilChangedTargetIsRejected() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val key = stringPreferencesKey(context.getString(org.secu3.android.R.string.pref_bluetooth_device_address_key))
        val store = DelayedPreferencesDataStore(mutablePreferencesOf(key to "02:00:00:00:00:02"))
        val fixture = Fixture(btPrefs = UserPrefs(context, store))
        try {
            fixture.setAutoConnect(true)
            fixture.setBackgroundWorkPreference(true)
            fixture.manager.onAppBackgrounded()
            val preflight = launch { fixture.manager.startBtConnection("02:00:00:00:00:01") }
            fixture.await { fixture.serviceIsStarted() }
            assertEquals(Connecting, fixture.manager.currentConnectionState)
            fixture.manager.startBtConnection("02:00:00:00:00:01")
            store.releaseInitialRead.complete(Unit)
            preflight.join()
            fixture.await { fixture.manager.currentConnectionState == Disconnected && !fixture.serviceIsStarted() }
            assertFalse(fixture.isBluetoothRunning())
            assertFalse(fixture.states.any { it is ConnectionAttempt || it is ConnectionFailed })
        } finally {
            store.releaseInitialRead.complete(Unit)
            fixture.close()
        }
    }

    @Test fun stoppedBluetoothPreflightClosesItsAdmittedLoggerSession() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val addressKey = androidx.datastore.preferences.core.stringPreferencesKey(
            context.getString(org.secu3.android.R.string.pref_bluetooth_device_address_key),
        )
        val sensorLogKey = booleanPreferencesKey(context.getString(org.secu3.android.R.string.pref_show_log_controls_key))
        val autoLogKey = booleanPreferencesKey(context.getString(org.secu3.android.R.string.pref_auto_logging_key))
        val store = DelayedPreferencesDataStore(
            mutablePreferencesOf(addressKey to "02:00:00:00:00:01", sensorLogKey to true, autoLogKey to true),
        )
        val fixture = Fixture(delayedStore = store)
        try {
            store.initialReadStarted.await()
            val preflight = launch(start = CoroutineStart.UNDISPATCHED) { fixture.manager.startBtConnection() }
            fixture.manager.stopConnection()
            store.releaseInitialRead.complete(Unit)
            preflight.join()
            assertFalse(fixture.isBluetoothRunning())
            assertEquals(Disconnected, fixture.manager.currentConnectionState)
            assertEquals("NONE", fixture.currentTransport())
            fixture.logger.awaitCommandsForTests()
            assertFalse("STOPPED must disarm automatic logging after cancellation", fixture.logger.isLoggerStarted)
        } finally {
            fixture.close()
        }
    }

    @Test fun managerBackgroundPolicyRecoversWhenSameValueReturnsAfterReadFailure() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val key = booleanPreferencesKey(context.getString(org.secu3.android.R.string.pref_background_work_key))
        val store = DelayedPreferencesDataStore(mutablePreferencesOf(key to true)).apply {
            failOnceAfterInitialEmission = true
        }
        val fixture = Fixture(delayedStore = store)
        try {
            store.initialReadStarted.await()
            store.releaseInitialRead.complete(Unit)
            fixture.await { fixture.backgroundPolicy() == null }
            fixture.await(timeoutMillis = 5_000) { fixture.backgroundPolicy() == true }
        } finally {
            fixture.close()
        }
    }

    @SdkSuppress(minSdkVersion = 35)
    @Test fun automaticBluetoothIgnoresManualLimitUntilCancelledAndYieldsToUsb() = runBlocking {
        val fixture = Fixture()
        val address = "02:00:00:00:00:01"
        try {
            fixture.setConnectionRetriesPreference(1)
            fixture.setBluetoothAddressPreference(address)
            fixture.setAutoConnect(true)
            fixture.manager.startBtConnection(address)
            fixture.await(10_000) { fixture.states.any { it is ConnectionAttempt && it.currentAttempt == 2 } }
            assertFalse(fixture.states.contains(ConnectionTimeout))
            fixture.manager.cancelConnection()
            fixture.manager.startBtConnection(address)
            assertEquals("NONE", fixture.currentTransport())
            fixture.manager.onAppLaunch()
            fixture.manager.startBtConnection(address)
            fixture.await { fixture.manager.currentConnectionState is ConnectionFailed }
            fixture.startUsbConnection(usbDevice("/test/usb/auto", 0x10c4, 0xea60))
            assertEquals("USB", fixture.currentTransport())
            assertFalse(fixture.isBluetoothRunning())
        } finally {
            fixture.close()
        }
    }

    @Test fun disablingAutoConnectEndsPendingRetries() = runBlocking {
        val fixture = Fixture()
        val address = "02:00:00:00:00:01"
        try {
            fixture.setBluetoothAddressPreference(address)
            fixture.setAutoConnect(true)
            fixture.manager.startBtConnection(address)
            fixture.await { fixture.manager.currentConnectionState is ConnectionFailed }
            fixture.prefs.setAutoConnectEnabled(false)
            fixture.await(5_000) {
                fixture.manager.currentConnectionState == Disconnected && fixture.currentTransport() == "NONE"
            }
        } finally {
            fixture.close()
        }
    }

    @Test fun autoConnectOffRejectsAutomaticBluetoothStart() = runBlocking {
        val fixture = Fixture()
        val address = "02:00:00:00:00:01"
        try {
            fixture.setBluetoothAddressPreference(address)
            fixture.setAutoConnect(false)
            fixture.manager.startBtConnection(address)
            assertTrue(fixture.states.isEmpty())
            assertEquals("NONE", fixture.currentTransport())
        } finally {
            fixture.close()
        }
    }

    @Test fun bluetoothChoiceSurvivesResumeAndLateUsbGrantUntilAdapterDetaches() {
        val fixture = Fixture()
        val adapter = usbDevice("/dev/bus/usb/001/080", 0x10c4, 0xea60)
        try {
            fixture.setAutoConnect(true)
            fixture.usb.testDevice = adapter
            val vm = fixture.startViewModel(Result.success(listOf(adapter)))
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                vm.onStartRouteActive(true)
                vm.onStartActivityForegrounded(true)
                val request = requireNotNull(vm.synchronizeUsbAttachments())
                vm.selectUsb(false)
                assertTrue(vm.uiState.value.usbDeviceDetected)
                assertNull(vm.selectedUsbDevice())
                vm.permissionGranted = true
                vm.completeUsbPermissionRequest(adapter, request.token, true)
                vm.onStartActivityForegrounded(false)
                vm.onStartActivityForegrounded(true)
                assertNull(vm.synchronizeUsbAttachments())
                assertNull(vm.selectedUsbDevice())
                assertEquals("NONE", fixture.currentTransport())
                vm.snapshot = Result.success(emptyList())
                vm.synchronizeUsbAttachments()
                assertFalse(vm.uiState.value.usbDeviceDetected)
                vm.snapshot = Result.success(listOf(adapter))
                vm.synchronizeUsbAttachments()
                assertSame(adapter, vm.selectedUsbDevice())
                assertEquals("USB", fixture.currentTransport())
            }
        } finally {
            fixture.close()
        }
    }

    @Test fun autoConnectOffDetectsUsbAndAllowsOnlyManualPermissionAndStart() {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/001/080", 0x10c4, 0xea60)
        try {
            val vm = fixture.startViewModel(Result.success(listOf(device)))
            fixture.usb.testDevice = device
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                vm.onStartRouteActive(true)
                vm.onStartActivityForegrounded(true)
                assertNull(vm.synchronizeUsbAttachments())
                assertSame(device, vm.selectedUsbDevice())
                val request = requireNotNull(vm.requestUsbConnection(device))
                vm.permissionGranted = true
                vm.completeUsbPermissionRequest(device, request.token, true)
                assertEquals("USB", fixture.currentTransport())
                fixture.manager.stopConnection()
                assertNull(vm.synchronizeUsbAttachments())
                assertEquals("NONE", fixture.currentTransport())
            }
        } finally {
            fixture.close()
        }
    }

    @Test fun disablingAutoConnectRejectsLateUsbGrantAndKeepsManualConnectAvailable() {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/001/081", 0x10c4, 0xea60)
        try {
            fixture.setAutoConnect(true)
            val vm = fixture.startViewModel(Result.success(listOf(device)))
            fixture.usb.testDevice = device
            vm.onStartRouteActive(true)
            vm.onStartActivityForegrounded(true)
            val request = requireNotNull(vm.synchronizeUsbAttachments())
            fixture.setAutoConnect(false)
            vm.permissionGranted = true
            vm.completeUsbPermissionRequest(device, request.token, true)
            assertEquals("NONE", fixture.currentTransport())
            vm.requestUsbConnection(device)
            assertEquals("USB", fixture.currentTransport())
        } finally {
            fixture.close()
        }
    }

    @Test fun disablingAutoConnectStopsInitialUsbButPreservesEstablishedRecovery() = runBlocking {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/001/082", 0x10c4, 0xea60)
        try {
            fixture.usb.testDevice = device
            fixture.allowUsbPortOpen()
            fixture.setAutoConnect(true)
            fixture.manager.startUsbConnection(device, automatic = true)
            fixture.await { fixture.usb.isConnected }
            fixture.setAutoConnect(false)
            fixture.await { fixture.currentTransport() == "NONE" }
            fixture.setAutoConnect(true)
            fixture.manager.startUsbConnection(device, automatic = true)
            fixture.confirmFirmware()
            fixture.setAutoConnect(false)
            assertTrue(fixture.manager.isUsbReady)
            fixture.setAutoConnect(true)
            fixture.failUsbAttempt(noResponse = true)
            fixture.setAutoConnect(false)
            assertEquals("USB", fixture.currentTransport())
        } finally {
            fixture.close()
        }
    }

    @SdkSuppress(minSdkVersion = 35)
    @Test fun cancelledAutomaticUsbWaitsForManualConnectOrNextLaunch() {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/001/079", 0x10c4, 0xea60)
        try {
            fixture.setAutoConnect(true)
            val vm = fixture.startViewModel(Result.success(listOf(device)))
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                vm.onStartRouteActive(true)
                vm.onStartActivityForegrounded(true)
                val request = requireNotNull(vm.synchronizeUsbAttachments())
                vm.cancelConnection()
                vm.permissionGranted = true
                fixture.usb.testDevice = device
                vm.completeUsbPermissionRequest(device, request.token, permissionGranted = true)
                vm.snapshot = Result.success(emptyList())
                vm.synchronizeUsbAttachments()
                vm.snapshot = Result.success(listOf(device))
                vm.synchronizeUsbAttachments()
                assertEquals("NONE", fixture.currentTransport())
                vm.requestUsbConnection(device)
                assertEquals("USB", fixture.currentTransport())
                vm.cancelConnection()
                fixture.manager.onAppLaunch()
                vm.synchronizeUsbAttachments()
                assertEquals("USB", fixture.currentTransport())
            }
        } finally {
            fixture.close()
        }
    }

    @Test fun bluetoothRetryExhaustionStopsServiceAndPublishesFinalTimeout() = runBlocking {
        val fixture = Fixture()
        val originalRetries = fixture.connectionRetriesPreference()
        val originalAddress = fixture.bluetoothAddressPreference()
        try {
            fixture.setBackgroundWorkPreference(true)
            fixture.setConnectionRetriesPreference(2)
            fixture.setBluetoothAddressPreference("02:00:00:00:00:01")
            fixture.selectBluetoothSessionForTest()
            val states = CopyOnWriteArrayList<ConnectionState>()
            val collector = launch(
                start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED,
            ) {
                fixture.manager.connectionStateFlow.collect(states::add)
            }
            fixture.startBluetoothTransport()

            fixture.await { fixture.manager.currentConnectionState is ConnectionFailed }
            assertEquals(0, fixture.disconnectionCount())
            assertFalse(fixture.serviceIsStarted())
            assertEquals(false, fixture.serviceContext.commandHistory.last())

            fixture.await(timeoutMillis = 10_000) { fixture.manager.currentConnectionState == ConnectionTimeout }
            assertEquals(1, fixture.disconnectionCount())
            assertTrue(fixture.manager.automaticConnectionCancelled)
            assertEquals(ConnectionTimeout, fixture.manager.currentConnectionState)
            assertFalse(fixture.serviceIsStarted())
            assertEquals(false, fixture.serviceContext.commandHistory.last())

            fixture.await { states.contains(ConnectionTimeout) }
            val disconnectedIndex = states.indexOfLast { it == Disconnected }
            val timeoutIndex = states.indexOfLast { it == ConnectionTimeout }
            assertTrue("terminal stream must retain Disconnected before ConnectionTimeout", disconnectedIndex >= 0 && timeoutIndex > disconnectedIndex)
            collector.cancel()
        } finally {
            fixture.setConnectionRetriesPreference(originalRetries)
            fixture.setBluetoothAddressPreference(originalAddress)
            fixture.close()
        }
    }

    @Test fun bluetoothTransientFailureThenSuccessKeepsServiceWithoutDisconnected() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.setBackgroundWorkPreference(true)
            fixture.selectBluetoothSessionForTest()
            fixture.emitBluetoothEvent(ConnectionEvent(ConnectionFailed(IOException("temporary"))))
            fixture.await { fixture.manager.currentConnectionState is ConnectionFailed }

            assertEquals(0, fixture.disconnectionCount())
            assertFalse(fixture.serviceIsStarted())
            assertEquals(false, fixture.serviceContext.commandHistory.last())

            fixture.emitBluetoothEvent(ConnectionEvent(Connected))
            fixture.await { fixture.manager.currentConnectionState == Connected }

            assertEquals(0, fixture.disconnectionCount())
            assertTrue(fixture.serviceIsStarted())
            assertEquals(listOf(true, false, true), fixture.serviceContext.commandHistory.takeLast(3))
            assertEquals(Connected, fixture.manager.currentConnectionState)
        } finally {
            fixture.close()
        }
    }

    @Test fun establishedBluetoothLossStaysOnReconnectProgressWithoutDisconnecting() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.setBackgroundWorkPreference(true)
            fixture.prefs.setAutoLoggingEnabled(false)
            fixture.await { fixture.automaticLoggingPolicy() == false }
            fixture.selectBluetoothSessionForTest()
            fixture.logger.startLogging(RecordingOrigin.MANUAL)
            fixture.await { fixture.logger.isLoggerStarted }

            fixture.btDriver.fail(Reconnecting, ConnectionEvent.End.RETRYING)
            fixture.await { !fixture.logger.isLoggerStarted }

            assertEquals(Reconnecting, fixture.states.last())
            assertEquals(0, fixture.disconnectionCount())
            assertTrue(fixture.serviceIsStarted())
            assertTrue(fixture.manager.isConnectionRunning)

            fixture.btDriver.publish(Connected)
            assertEquals(Connected, fixture.states.last())
            assertEquals(1, fixture.serviceContext.startedServices.size)
        } finally { fixture.close() }
    }

    @Test fun bluetoothManagerWaitsForInitialAutoPolicyThenKeepsFileAcrossRetry() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val addressKey = stringPreferencesKey(context.getString(org.secu3.android.R.string.pref_bluetooth_device_address_key))
        val transportStore = DelayedPreferencesDataStore(mutablePreferencesOf(addressKey to "02:00:00:00:00:01"))
        val transportPrefs = UserPrefs(context, transportStore)
        val fixture = Fixture(btPrefs = transportPrefs)
        val fileHelper = FileHelper(InstrumentationRegistry.getInstrumentation().targetContext, fixture.analytics)
        val existingLogs = fileHelper.listOfLogs.toSet()
        try {
            fixture.prefs.setShowLogControls(false)
            fixture.prefs.setAutoLoggingEnabled(true)
            fixture.await { fixture.automaticLoggingPolicy() == true }
            val start = launch(start = CoroutineStart.UNDISPATCHED) { fixture.manager.startBtConnection() }
            transportStore.initialReadStarted.await()
            fixture.await { fixture.logger.isLoggerStarted }
            assertEquals("BLUETOOTH", fixture.currentTransport())
            assertEquals(existingLogs, fileHelper.listOfLogs.toSet())
            fixture.manager.startBtConnection() // duplicate command while selected must not start a second log
            fixture.logger.awaitCommandsForTests()
            assertEquals(existingLogs, fileHelper.listOfLogs.toSet())

            fixture.btDriver.publish(Connected)
            fixture.btDriver.fail(Reconnecting, ConnectionEvent.End.RETRYING)
            fixture.logger.awaitCommandsForTests()
            assertTrue(fixture.logger.isLoggerStarted)
            assertEquals(existingLogs, fileHelper.listOfLogs.toSet())
            fixture.btDriver.publish(Connected)
            fixture.logger.logPacket(SensorsPacket())
            val automaticFile = fileHelper.listOfLogs.single { it !in existingLogs }
            fixture.btDriver.fail(Reconnecting, ConnectionEvent.End.RETRYING)
            fixture.await { fixture.manager.currentConnectionState == Reconnecting }
            fixture.logger.awaitCommandsForTests()
            assertTrue(fixture.logger.isLoggerStarted)
            assertEquals(automaticFile, fileHelper.listOfLogs.single { it !in existingLogs })

            fixture.logger.stopLogging()
            fixture.logger.awaitCommandsForTests()
            fixture.btDriver.fail(Reconnecting, ConnectionEvent.End.RETRYING)
            fixture.await { fixture.manager.currentConnectionState == Reconnecting }
            fixture.logger.awaitCommandsForTests()
            assertFalse("manual stop remains stopped across retry while auto policy is enabled", fixture.logger.isLoggerStarted)
            assertEquals(automaticFile, fileHelper.listOfLogs.single { it !in existingLogs })

            fixture.manager.stopConnection()
            fixture.logger.awaitCommandsForTests()
            assertFalse(fixture.logger.isLoggerStarted)
            transportStore.releaseInitialRead.complete(Unit)
            start.cancelAndJoin()
        } finally {
            transportStore.releaseInitialRead.complete(Unit)
            fixture.close()
        }
    }

    @Test fun sectionResetsKeepSessionAndManualFileButStopAutomaticFile() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.foregroundOnStart()
            fixture.manager.onBackgroundWorkPreferenceChanged(true)
            fixture.selectBluetoothSessionForTest()
            fixture.await { fixture.serviceIsStarted() }
            fixture.manager.resetConnectionSettings()
            fixture.await { !fixture.serviceIsStarted() }
            assertTrue(fixture.manager.isConnectionRunning)

            for (manual in listOf(false, true)) {
                if (manual) fixture.logger.startLogging(RecordingOrigin.MANUAL)
                fixture.prefs.setAutoLoggingEnabled(true)
                fixture.await { fixture.automaticLoggingPolicy() == true }
                fixture.logger.awaitCommandsForTests()
                assertTrue(fixture.logger.isLoggerStarted)
                fixture.prefs.resetLogSettings()
                fixture.await { fixture.automaticLoggingPolicy() == false }
                fixture.logger.awaitCommandsForTests()
                assertEquals(manual, fixture.logger.isLoggerStarted)
                assertTrue(fixture.manager.isConnectionRunning)
            }
        } finally {
            fixture.close()
        }
    }

    @Test fun togglingAutomaticLoggingPreservesManualRecordingUntilSessionEnds() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.prefs.setAutoLoggingEnabled(false)
            fixture.await { fixture.automaticLoggingPolicy() == false }
            fixture.selectBluetoothSessionForTest()
            fixture.logger.startLogging(RecordingOrigin.MANUAL)
            fixture.logger.awaitCommandsForTests()
            assertTrue(fixture.logger.isLoggerStarted)

            fixture.prefs.setAutoLoggingEnabled(true)
            fixture.await { fixture.automaticLoggingPolicy() == true }
            fixture.prefs.setAutoLoggingEnabled(false)
            fixture.await { fixture.automaticLoggingPolicy() == false }
            fixture.logger.awaitCommandsForTests()
            assertTrue(fixture.logger.isLoggerStarted)

            fixture.manager.stopConnection()
            fixture.logger.awaitCommandsForTests()
            assertFalse(fixture.logger.isLoggerStarted)
        } finally {
            fixture.close()
        }
    }

    @Test fun automaticLoggingSettingTogglesLiveAndManualStopRemainsStoppedOnRetry() = runBlocking {
        val fixture = Fixture()
        val files = FileHelper(InstrumentationRegistry.getInstrumentation().targetContext, fixture.analytics)
        val existingFiles = files.listOfLogs.toSet()
        try {
            fixture.prefs.setShowLogControls(true)
            fixture.prefs.setAutoLoggingEnabled(false)
            fixture.await { fixture.automaticLoggingPolicy() == false }
            fixture.selectBluetoothSessionForTest()

            fixture.prefs.setAutoLoggingEnabled(true)
            fixture.await { fixture.automaticLoggingPolicy() == true && fixture.logger.isLoggerStarted }
            assertEquals(existingFiles, files.listOfLogs.toSet())
            fixture.await { fixture.currentFuelFlowCalibration() != null }
            fixture.emitBluetoothPacket(sensorFlowFrame())
            fixture.await { files.listOfLogs.any { it !in existingFiles && it.length() > 0 } }
            val firstFile = files.listOfLogs.single { it !in existingFiles }

            fixture.prefs.setAutoLoggingEnabled(false)
            fixture.await { fixture.automaticLoggingPolicy() == false && !fixture.logger.isLoggerStarted }
            fixture.prefs.setAutoLoggingEnabled(true)
            fixture.await { fixture.automaticLoggingPolicy() == true && fixture.logger.isLoggerStarted }
            fixture.emitBluetoothPacket(sensorFlowFrame())
            fixture.await { files.listOfLogs.any { it !in existingFiles && it != firstFile && it.length() > 0 } }
            val secondFile = files.listOfLogs.single { it !in existingFiles && it != firstFile }

            fixture.logger.stopLogging()
            fixture.logger.awaitCommandsForTests()
            fixture.btDriver.fail(Reconnecting, ConnectionEvent.End.RETRYING)
            fixture.await { fixture.manager.currentConnectionState == Reconnecting }
            fixture.logger.awaitCommandsForTests()
            assertFalse("manual stop is not undone by RETRYING or packets", fixture.logger.isLoggerStarted)
            assertTrue(firstFile.exists())
            assertTrue(secondFile.exists())

            fixture.prefs.setCsvDelimiter("|")
            fixture.emitBluetoothPacket(sensorFlowFrame())
            fixture.logger.awaitCommandsForTests()
            assertFalse(fixture.logger.isLoggerStarted)
        } finally {
            fixture.close()
        }
    }

    @Test fun usbManagerAdmissionStartsAutoLogBeforeFirstPacketAndKeepsSameFileAcrossRetry() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val controlsKey = booleanPreferencesKey(context.getString(org.secu3.android.R.string.pref_show_log_controls_key))
        val automaticKey = booleanPreferencesKey(context.getString(org.secu3.android.R.string.pref_auto_logging_key))
        val binaryKey = booleanPreferencesKey(context.getString(org.secu3.android.R.string.pref_write_binary_log_key))
        val store = DelayedPreferencesDataStore(
            mutablePreferencesOf(controlsKey to false, automaticKey to true, binaryKey to true),
        )
        val fixture = Fixture(delayedStore = store)
        val fileHelper = FileHelper(InstrumentationRegistry.getInstrumentation().targetContext, fixture.analytics)
        val existingLogs = fileHelper.listOfLogs.toSet()
        try {
            val device = usbDevice("/test/usb/automatic-log", 0x1234, 0x5678)
            fixture.allowUsbPortOpen()
            fixture.queueUsbInput(sensorFlowWireFrame())
            fixture.startUsbConnection(device)
            assertFalse("automatic logging waits for the initial preference snapshot", fixture.logger.isLoggerStarted)
            store.releaseInitialRead.complete(Unit)
            fixture.await { fixture.logger.isLoggerStarted }
            assertEquals("USB", fixture.currentTransport())
            fixture.await { fileHelper.listOfLogs.any { it !in existingLogs && it.length() == 252L } }
            val automaticFile = fileHelper.listOfLogs.single { it !in existingLogs }
            assertTrue("the first packet is logged after the manager admits the session", automaticFile.exists())

            fixture.confirmFirmware()
            val emptySessionBytes = automaticFile.length()
            fixture.emitUsbPacket(sensorFlowFrame())
            fixture.await { automaticFile.length() > emptySessionBytes }
            fixture.failUsbAttempt(noResponse = true)
            fixture.logger.awaitCommandsForTests()

            assertTrue(fixture.logger.isLoggerStarted)
            assertEquals(UsbReconnectingAwaitingEcu, fixture.manager.currentConnectionState)
            assertTrue(automaticFile.exists())

            fixture.manager.stopConnection()
            fixture.logger.awaitCommandsForTests()
            assertFalse("terminal STOPPED closes automatic logging", fixture.logger.isLoggerStarted)
            assertEquals(automaticFile, fileHelper.listOfLogs.single { it !in existingLogs })
        } finally {
            store.releaseInitialRead.complete(Unit)
            fixture.close()
        }
    }

    @Test fun explicitManagerCommandsDoNotDependOnAppVisibility() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.manager.onAppBackgrounded()
            fixture.manager.startBtConnection()
            assertTrue(fixture.states.contains(Connecting))
        } finally {
            fixture.close()
        }
    }

    @Test fun pendingUsbPermissionIsCancelledWhenBluetoothStarts() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val addressKey = stringPreferencesKey(context.getString(org.secu3.android.R.string.pref_bluetooth_device_address_key))
        val store = DelayedPreferencesDataStore(mutablePreferencesOf(addressKey to "02:00:00:00:00:01"))
        val fixture = Fixture(delayedStore = store)
        val device = usbDevice("/dev/bus/usb/001/068", 0x0403, 0x6001)
        try {
            val vm = fixture.startViewModel(Result.success(listOf(device)))
            vm.onStartRouteActive(true)
            vm.onStartActivityForegrounded(true)
            val request = vm.requestUsbConnection(device)
            assertNotNull(request)
            assertSame(request, fixture.pendingPermission(vm))

            vm.startBluetoothConnection()
            store.initialReadStarted.await()

            assertNull(fixture.pendingPermission(vm))
            vm.completeUsbPermissionRequest(device, request!!.token, permissionGranted = true)
            assertNull(fixture.activeUsbRunJob())

            store.releaseInitialRead.complete(Unit)
        } finally {
            store.releaseInitialRead.complete(Unit)
            fixture.close()
        }
    }

    @Test fun usbAdmissionDoesNotReplaceAnActiveBluetoothConnection() = runBlocking {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/001/069", 0x0403, 0x6001)
        try {
            fixture.selectBluetoothSessionForTest()
            fixture.btDriver.publish(Connected)
            val stateBeforeRequest = fixture.manager.currentConnectionState

            fixture.manager.startUsbConnection(device)

            assertEquals(stateBeforeRequest, fixture.manager.currentConnectionState)
            assertTrue(fixture.manager.isConnectionRunning)
            assertNull(fixture.activeUsbRunJob())
        } finally {
            fixture.close()
        }
    }

    @Test fun bluetoothRetryStateClearsCanonicalFirmwareBeforeNextConnection() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.selectBluetoothSessionForTest()
            fixture.await { fixture.btDriver.packets.subscriptionCount.value > 0 }
            fixture.emitBluetoothPacket(firmwarePacket())
            fixture.await { fixture.manager.firmwareInfo.value != null }

            fixture.emitBluetoothEvent(ConnectionEvent(Reconnecting))
            fixture.await { fixture.manager.firmwareInfo.value == null }
        } finally {
            fixture.close()
        }
    }

    @Test fun bluetoothRetryExhaustionAfterDisconnectPublishesFinalTimeout() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.setBackgroundWorkPreference(true)
            fixture.selectBluetoothSessionForTest()
            fixture.emitBluetoothEvent(ConnectionEvent(Connected))
            fixture.await { fixture.manager.currentConnectionState == Connected }
            fixture.emitBluetoothEvent(ConnectionEvent(Disconnected))
            fixture.emitBluetoothEvent(
                ConnectionEvent(ConnectionTimeout, end = ConnectionEvent.End.STOPPED),
            )
            fixture.await { fixture.manager.currentConnectionState == ConnectionTimeout }

            assertEquals(1, fixture.disconnectionCount())
            assertTrue(fixture.manager.automaticConnectionCancelled)
            assertEquals(ConnectionTimeout, fixture.manager.currentConnectionState)
            assertFalse(fixture.serviceIsStarted())
            assertEquals(false, fixture.serviceContext.commandHistory.last())
        } finally {
            fixture.close()
        }
    }

    @SdkSuppress(minSdkVersion = 35)
    @Test fun attachmentSynchronizationRetainsSessionForSamePhysicalDevice() = runBlocking {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/001/055", 0x1234, 0x5678)
        try {
            fixture.attach(device)
            fixture.confirmFirmware()

            fixture.manager.reconcileUsbAttachments(Result.success(listOf(device)))
            assertEquals(0, fixture.disconnectionCount())
            assertEquals(Connected, fixture.manager.currentConnectionState)
            assertTrue(fixture.manager.isUsbReady)
        } finally {
            fixture.close()
        }
    }

    @SdkSuppress(minSdkVersion = 35)
    @Test fun attachmentSynchronizationDetachesSameIdPhysicalReplacement() = runBlocking {
        val fixture = Fixture()
        val original = usbDevice("/dev/bus/usb/001/056", 0x1234, 0x5678)
        val replacement = usbDevice("/dev/bus/usb/001/056", 0x4321, 0x8765)
        try {
            assertEquals(original.deviceId, replacement.deviceId)
            fixture.attach(original)
            fixture.confirmFirmware()
            val oldRunJob = fixture.activeUsbRunJob()

            fixture.manager.reconcileUsbAttachments(Result.success(listOf(replacement)))
            assertEquals(1, fixture.disconnectionCount())
            assertEquals(Disconnected, fixture.manager.currentConnectionState)
            assertFalse(fixture.manager.isUsbReady)
            assertNull(fixture.activeUsbRunJob())
        } finally {
            fixture.close()
        }
    }

    @SdkSuppress(minSdkVersion = 35)
    @Test fun reconciliationCleansDetachedUsbSessionWithoutStartingReplacement() = runBlocking {
        val fixture = Fixture()
        val original = usbDevice("/dev/bus/usb/001/057", 0x1234, 0x5678)
        val replacement = usbDevice("/dev/bus/usb/001/057", 0x4321, 0x8765)
        try {
            fixture.attach(original)
            fixture.confirmFirmware()
            fixture.manager.reconcileUsbAttachments(Result.success(listOf(replacement)))
            assertEquals(1, fixture.disconnectionCount())
            assertEquals(Disconnected, fixture.manager.currentConnectionState)
            assertFalse(fixture.manager.isConnectionRunning)
            assertFalse(fixture.manager.isUsbReady)
        } finally {
            fixture.close()
        }
    }

    @Test fun bluetoothBackgroundPreferenceControlsServiceWithoutEndingConnection() {
        val fixture = Fixture()
        try {
            fixture.foregroundOnStart()
            fixture.selectBluetoothSessionForTest()
            runBlocking { fixture.manager.onBackgroundWorkPreferenceChanged(false) }
            assertFalse(fixture.serviceIsStarted())
            assertTrue(fixture.manager.isConnectionRunning)

            runBlocking { fixture.manager.onBackgroundWorkPreferenceChanged(true) }
            runBlocking { fixture.await { fixture.serviceIsStarted() } }
            assertTrue(fixture.serviceIsStarted())
            assertTrue(fixture.serviceContext.commandHistory.last())

            runBlocking { fixture.manager.onBackgroundWorkPreferenceChanged(false) }
            runBlocking { fixture.await { !fixture.serviceIsStarted() } }

            assertFalse(fixture.serviceIsStarted())
            assertTrue(fixture.manager.isConnectionRunning)
            assertEquals(false, fixture.serviceContext.commandHistory.last())
        } finally {
            fixture.close()
        }
    }

    @Test fun serviceStartFailureDoesNotEndConnectionAndForegroundReconcilesAgain() {
        val fixture = Fixture()
        try {
            fixture.setBackgroundWorkPreference(true)
            fixture.serviceContext.failNextStart = true
            fixture.selectBluetoothSessionForTest()

            assertEquals(Connected, fixture.manager.currentConnectionState)
            assertTrue(fixture.manager.isConnectionRunning)
            assertFalse(fixture.serviceIsStarted())

            fixture.manager.onAppForegrounded()

            assertTrue(fixture.serviceIsStarted())
            val startsBeforeReconcile = fixture.serviceContext.startedServices.size
            fixture.manager.onAppForegrounded()
            assertEquals(startsBeforeReconcile, fixture.serviceContext.startedServices.size)
            assertTrue(fixture.serviceIsStarted())
            assertEquals(Connected, fixture.manager.currentConnectionState)
        } finally {
            fixture.close()
        }
    }

    @Test fun repeatedFirmwareAndConnectedEventsReuseRunningService() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.setBackgroundWorkPreference(true)
            fixture.selectBluetoothSessionForTest()
            repeat(5) { fixture.emitBluetoothPacket(firmwarePacket()) }
            fixture.btDriver.publish(Connected)
            assertNotNull(fixture.manager.fwInfo)
            assertEquals(1, fixture.serviceContext.startedServices.size)

            fixture.serviceManager.onServiceDestroyed()
            fixture.manager.onAppForegrounded()
            assertEquals(2, fixture.serviceContext.startedServices.size)
        } finally {
            fixture.close()
        }
    }

    @Test fun oldServiceDestructionPreservesPendingUsbRestart() {
        val fixture = Fixture(autoPromoteService = false)
        try {
            fixture.setBackgroundWorkPreference(true)
            fixture.usbDriver.select("USB")
            fixture.usbDriver.publish(Connected)
            fixture.serviceManager.onForegroundStarted()
            fixture.usbDriver.fail(UsbReconnecting, ConnectionEvent.End.RETRYING)
            fixture.serviceManager.onServiceDestroyed()
            fixture.manager.onAppForegrounded()
            fixture.serviceManager.onForegroundStarted()
            fixture.usbDriver.publish(Connected)
            assertEquals(listOf(true, false, true), fixture.serviceContext.commandHistory.takeLast(3))
            assertEquals(2, fixture.serviceContext.startedServices.size)
        } finally {
            fixture.close()
        }
    }

    @Test fun disconnectDefersServiceStopUntilForegroundPromotion() {
        val fixture = Fixture(autoPromoteService = false)
        try {
            fixture.setBackgroundWorkPreference(true)
            fixture.selectBluetoothSessionForTest()
            val commands = fixture.serviceContext.commandHistory
            assertEquals(true, commands.last())
            val startIndex = commands.lastIndex

            fixture.manager.stopConnection()
            assertEquals(Disconnected, fixture.manager.currentConnectionState)
            assertEquals(startIndex, commands.lastIndex)

            fixture.serviceManager.onForegroundStarted()
            assertEquals(listOf(true, false), commands.drop(startIndex))
        } finally {
            fixture.close()
        }
    }

    @Test fun reEnablingBackgroundWorkCancelsStopWhileServiceIsStarting() {
        val fixture = Fixture(autoPromoteService = false)
        try {
            fixture.setBackgroundWorkPreference(true)
            fixture.selectBluetoothSessionForTest()
            val commands = fixture.serviceContext.commandHistory
            assertEquals(true, commands.last())
            val startIndex = commands.lastIndex

            fixture.setBackgroundWorkPreference(false)
            fixture.setBackgroundWorkPreference(true)
            fixture.foregroundOnStart()
            fixture.serviceManager.onForegroundStarted()
            assertEquals(listOf(true), commands.drop(startIndex))
            assertEquals(Connected, fixture.manager.currentConnectionState)

            fixture.setBackgroundWorkPreference(false)
            runBlocking { fixture.await { commands.last() == false } }
            assertEquals(listOf(true, false), commands.drop(startIndex))
            assertEquals(Connected, fixture.manager.currentConnectionState)
        } finally {
            fixture.close()
        }
    }

    @Test fun usbRetryCancelsDeferredStopWhileServiceIsStarting() {
        val fixture = Fixture(autoPromoteService = false)
        try {
            fixture.setBackgroundWorkPreference(true)
            fixture.usbDriver.select("USB")
            fixture.usbDriver.publish(Connected)
            val commands = fixture.serviceContext.commandHistory
            assertEquals(true, commands.last())
            val startIndex = commands.lastIndex

            fixture.usbDriver.fail(UsbReconnecting, ConnectionEvent.End.RETRYING)
            fixture.serviceManager.onForegroundStarted()

            assertEquals(UsbReconnecting, fixture.manager.currentConnectionState)
            assertEquals(1, fixture.disconnectionCount())
            assertEquals(listOf(true), commands.drop(startIndex))
        } finally {
            fixture.close()
        }
    }

    @Test fun realServiceProcessesRapidStopAndRestartAfterForegroundPromotion() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.BLUETOOTH_CONNECT)
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val activityManager = requireNotNull(context.getSystemService(ActivityManager::class.java))
            fun runningService() = activityManager.getRunningServices(Int.MAX_VALUE)
                .firstOrNull { it.service.className == SecuConnectionService::class.java.name }

            lateinit var services: ServiceManager
            scenario.onActivity { activity ->
                val manager = ViewModelProvider(activity)[MainActivityViewModel::class.java].connectionManager
                val field = Secu3ConnectionManager::class.java.getDeclaredField("serviceManager")
                field.isAccessible = true
                services = field.get(manager) as ServiceManager
            }
            try {
                scenario.onActivity {
                    // The main thread cannot dispatch onStartCommand until this block returns.
                    services.startForegroundService()
                    services.stopService()
                    assertNotNull(runningService())
                }
                runBlocking {
                    withTimeout(10_000) { while (runningService() != null) delay(20) }
                }
                scenario.onActivity {
                    services.startForegroundService()
                    services.stopService()
                    services.startForegroundService()
                }
                runBlocking {
                    withTimeout(10_000) { while (runningService()?.foreground != true) delay(20) }
                }
            } finally {
                services.stopService()
            }
        }
    }

    @Test fun backgroundPreferenceEndsBtOnlyWhenTheAppActuallyLeavesForeground() {
        val fixture = Fixture()
        try {
            fixture.selectBluetoothSessionForTest()
            fixture.foregroundOnStart()
            runBlocking { fixture.manager.onBackgroundWorkPreferenceChanged(false) }

            assertTrue(fixture.manager.isConnectionRunning)
            fixture.manager.onAppBackgrounded()

            assertFalse(fixture.manager.isConnectionRunning)
            assertEquals(Disconnected, fixture.states.last())
        } finally {
            fixture.close()
        }
    }

    @Test fun enabledBackgroundPreferencePreservesBtSessionAndServiceOnBackground() {
        val fixture = Fixture()
        try {
            fixture.setBackgroundWorkPreference(true)
            fixture.selectBluetoothSessionForTest()
            fixture.foregroundOnStart()
            assertTrue(fixture.serviceIsStarted())

            fixture.manager.onAppBackgrounded()

            assertTrue(fixture.manager.isConnectionRunning)
            assertTrue(fixture.serviceIsStarted())
            assertEquals(0, fixture.disconnectionCount())
        } finally {
            fixture.close()
        }
    }

    @Test fun unavailableAttachmentSnapshotDoesNotTreatUsbAsDetached() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(78)
            fixture.confirmFirmware()

            fixture.manager.reconcileUsbAttachments(Result.failure(SecurityException("USB list unavailable")))
            assertTrue(fixture.manager.isConnected)
            assertEquals(Connected, fixture.manager.currentConnectionState)
            assertEquals(0, fixture.disconnectionCount())
        } finally {
            fixture.close()
        }
    }

    @Test fun backgroundPolicyStopsConfirmedUsbAndPublishesDisconnected() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(95)
            fixture.confirmFirmware()

            fixture.manager.onAppBackgrounded()

            assertFalse(fixture.manager.isConnectionRunning)
            assertFalse(fixture.manager.isUsbReady)
            assertEquals(Disconnected, fixture.states.last())
        } finally {
            fixture.close()
        }
    }

    @Test fun reattachedDeviceWithTheSameIdNeedsFreshFirmware() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.attach(101)
            fixture.confirmFirmware()
            assertTrue(fixture.manager.onUsbDeviceDetached(101))
            fixture.attach(101)
            assertFalse(fixture.manager.isConnected)
            assertNull(fixture.manager.fwInfo)

            fixture.confirmFirmware()
            assertTrue(fixture.manager.isConnected)
            fixture.manager.stopConnection()
        } finally {
            fixture.close()
        }
    }

    @SdkSuppress(minSdkVersion = 35)
    @Test fun storageOnlyKeepsUsbUnselectedOnStart() {
        val fixture = Fixture()
        val storage = usbDevice("/dev/bus/usb/001/061", 0x46f4, 0x0001, interfaceClass = UsbConstants.USB_CLASS_MASS_STORAGE)
        try {
            val vm = fixture.startViewModel(Result.success(listOf(storage)))
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                vm.onStartRouteActive(true)
                vm.onStartActivityForegrounded(true)

                assertNull(vm.synchronizeUsbAttachments())
                assertNull(vm.selectedUsbDevice())
                assertFalse(vm.uiState.value.usbDeviceDetected)

                vm.newUsbDeviceAttached(storage)
                assertNull(vm.requestUsbConnection(storage))
                assertNull(vm.selectedUsbDevice())
                assertFalse(vm.uiState.value.usbDeviceDetected)
                assertNull(fixture.pendingPermission(vm))
                assertFalse(fixture.manager.isConnectionRunning)
            }
        } finally {
            fixture.close()
        }
    }

    @SdkSuppress(minSdkVersion = 35)
    @Test fun storageAttachmentDoesNotReplaceSupportedSerialAdapterOnStart() {
        val fixture = Fixture()
        val storage = usbDevice("/dev/bus/usb/001/061", 0x46f4, 0x0001, interfaceClass = UsbConstants.USB_CLASS_MASS_STORAGE)
        val adapter = usbDevice("/dev/bus/usb/001/062", 0x10c4, 0xea60, interfaceClass = UsbConstants.USB_CLASS_VENDOR_SPEC)
        try {
            fixture.setAutoConnect(true)
            val vm = fixture.startViewModel(Result.success(listOf(storage, adapter)))
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                vm.onStartRouteActive(true)
                vm.onStartActivityForegrounded(true)

                val request = requireNotNull(vm.synchronizeUsbAttachments())
                assertSame(adapter, request.device)
                assertSame(adapter, vm.selectedUsbDevice())
                assertTrue(vm.uiState.value.usbDeviceDetected)

                vm.newUsbDeviceAttached(storage)
                assertNull(vm.requestUsbConnection(storage))
                assertSame(adapter, vm.selectedUsbDevice())
                assertSame(request, fixture.pendingPermission(vm))

                vm.snapshot = Result.success(listOf(storage))
                assertNull(vm.synchronizeUsbAttachments())
                assertNull(vm.selectedUsbDevice())
                assertFalse(vm.uiState.value.usbDeviceDetected)
                assertNull(fixture.pendingPermission(vm))
            }
        } finally {
            fixture.close()
        }
    }

    @SdkSuppress(minSdkVersion = 35)
    @Test fun connectOpensBluetoothPickerWithUsbStorageAttached() {
        checkBluetoothPickerWithUsb(serialAdapter = false)
    }

    @SdkSuppress(minSdkVersion = 35)
    @Test fun connectOpensBluetoothPickerWithSerialAdapterInBtMode() {
        checkBluetoothPickerWithUsb(serialAdapter = true)
    }

    @OptIn(ExperimentalTestApi::class)
    private fun checkBluetoothPickerWithUsb(serialAdapter: Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val automation = instrumentation.uiAutomation
        for (permission in listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)) {
            if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                automation.grantRuntimePermission(context.packageName, permission)
            }
        }
        val bluetoothManager = context.getSystemService(BluetoothManager::class.java)
        assumeTrue(bluetoothManager?.adapter?.isEnabled == true)
        val locationManager = context.getSystemService(LocationManager::class.java)
        assumeTrue(locationManager != null && LocationManagerCompat.isLocationEnabled(locationManager))

        val fixture = Fixture()
        val device = if (serialAdapter) usbDevice("/dev/bus/usb/001/062", 0x10c4, 0xea60)
        else usbDevice("/dev/bus/usb/001/061", 0x46f4, 0x0001, UsbConstants.USB_CLASS_MASS_STORAGE)
        try {
            val vm = fixture.startViewModel(Result.success(listOf(device)))
            assumeTrue(vm.bluetoothSetup.supportsSystemPicker)

            runEmptyComposeUiTest {
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    onNodeWithTag("start-connect-button").assertExists()
                    scenario.onActivity { activity ->
                        val start = requireNotNull(activity.rootNavigationController).getBackStackEntry(START_ROUTE)
                        val store = start.viewModelStore
                        // Reuse the route's ViewModel slot with the fixture's USB snapshot.
                        val key = store.keys().single { store[it] is StartScreenViewModel }
                        store.put(key, vm)
                    }
                    scenario.recreate()

                    waitUntil(timeoutMillis = 5_000) { vm.isStartRouteActive }
                    if (serialAdapter) {
                        onNodeWithText("BT").performClick()
                        assertNull(vm.selectedUsbDevice())
                    } else {
                        onNodeWithText("USB").assertDoesNotExist()
                    }
                    onNodeWithTag("start-connect-button").performClick()
                    waitUntil(timeoutMillis = 10_000) {
                        automation.rootInActiveWindow?.packageName?.toString() == "com.android.companiondevicemanager"
                    }
                    assertNull(fixture.pendingPermission(vm))
                }
            }
        } finally {
            fixture.close()
        }
    }

    @Test fun lockedDashboardDefersUsbPromptWithoutConsumingTheAttachment() {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/001/061", 0x0403, 0x6001)
        try {
            fixture.setAutoConnect(true)
            val vm = fixture.startViewModel(Result.success(listOf(device)))
            vm.onStartRouteActive(true)
            vm.onStartActivityForegrounded(true)
            assertNull(vm.synchronizeUsbAttachments(allowPrompt = false))
            assertNull(fixture.pendingPermission(vm))
            assertNotNull(vm.synchronizeUsbAttachments())
        } finally {
            fixture.close()
        }
    }

    @Test fun deniedUsbPromptBlocksOnlyAutomaticRetriesUntilDetach() {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/001/061", 0x0403, 0x6001)
        val replacement = usbDevice("/dev/bus/usb/001/061", 0x1a86, 0x7523)
        try {
            fixture.setAutoConnect(true)
            val vm = fixture.startViewModel(snapshot = Result.success(listOf(device)))
            vm.onStartRouteActive(true)
            vm.onStartActivityForegrounded(true)
            val first = vm.requestUsbConnection(device)
            assertNotNull(first)
            assertSame(first, fixture.pendingPermission(vm))
            assertNull(vm.requestUsbConnection(device))
            vm.completeUsbPermissionRequest(device, first!!.token, permissionGranted = false)
            assertNull(fixture.pendingPermission(vm))
            assertNull(vm.synchronizeUsbAttachments())
            val retry = requireNotNull(vm.requestUsbConnection(device))
            assertFalse(retry.automatic)
            assertFalse(first.token == retry.token)
            assertNull(vm.requestUsbConnection(device))
            vm.completeUsbPermissionRequest(device, first.token, permissionGranted = true)
            assertSame(retry, fixture.pendingPermission(vm))
            vm.completeUsbPermissionRequest(device, retry.token, permissionGranted = false)
            vm.onStartActivityForegrounded(false)
            vm.onStartActivityForegrounded(true)
            assertNull(vm.synchronizeUsbAttachments())

            vm.snapshot = Result.success(listOf(replacement))
            val replacementRequest = vm.synchronizeUsbAttachments()
            assertNotNull("physical replacement with reused device ID permits a new prompt", replacementRequest)
        } finally {
            fixture.close()
        }
    }

    @Test fun manualUsbRetryAfterAutomaticDenialWorksWithAutoConnectOff() {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/001/061", 0x0403, 0x6001)
        try {
            fixture.setAutoConnect(true)
            val vm = fixture.startViewModel(Result.success(listOf(device)))
            vm.onStartRouteActive(true)
            vm.onStartActivityForegrounded(true)
            val initial = requireNotNull(vm.synchronizeUsbAttachments())
            assertTrue(initial.automatic)
            vm.completeUsbPermissionRequest(device, initial.token, permissionGranted = false)
            fixture.setAutoConnect(false)
            val retry = requireNotNull(vm.requestUsbConnection(device))
            vm.completeUsbPermissionRequest(device, retry.token, permissionGranted = false)
            val last = requireNotNull(vm.requestUsbConnection(device))
            fixture.usb.testDevice = device
            fixture.allowUsbPortOpen()
            vm.permissionGranted = true
            vm.completeUsbPermissionRequest(device, last.token, permissionGranted = true)
            assertEquals("USB", fixture.currentTransport())
        } finally {
            fixture.close()
        }
    }

    @Test fun newAttachmentReplacesPendingPromptEvenWhenDetachBroadcastWasMissed() {
        val fixture = Fixture()
        val original = usbDevice("/dev/bus/usb/001/073", 0x0403, 0x6001)
        val replacement = usbDevice("/dev/bus/usb/001/073", 0x1a86, 0x7523)
        try {
            val vm = fixture.startViewModel(Result.success(listOf(original)))
            vm.onStartRouteActive(true)
            vm.onStartActivityForegrounded(true)
            val oldRequest = vm.requestUsbConnection(original)!!

            vm.snapshot = Result.success(listOf(replacement))
            val newRequest = vm.requestUsbConnection(replacement)!!
            vm.permissionGranted = true
            vm.completeUsbPermissionRequest(original, oldRequest.token, permissionGranted = true)

            assertSame(newRequest, fixture.pendingPermission(vm))
            assertNull(fixture.activeUsbRunJob())
        } finally {
            fixture.close()
        }
    }

    @Test fun staleUsbPermissionResultFromOldStartEntryCannotConsumeNewRequest() {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/001/071", 0x0403, 0x6001)
        try {
            val snapshot = Result.success(listOf(device))
            val oldVm = fixture.startViewModel(snapshot)
            oldVm.onStartRouteActive(true)
            oldVm.onStartActivityForegrounded(true)
            val oldRequest = oldVm.requestUsbConnection(device)!!
            oldVm.cancelUsbPermissionRequest(oldRequest.token)
            oldVm.onStartRouteActive(false)

            val newVm = fixture.startViewModel(snapshot)
            newVm.onStartRouteActive(true)
            newVm.onStartActivityForegrounded(true)
            val newRequest = newVm.requestUsbConnection(device)!!
            assertTrue(oldRequest.token != newRequest.token)
            newVm.completeUsbPermissionRequest(device, oldRequest.token, permissionGranted = true)
            assertSame(newRequest, fixture.pendingPermission(newVm))
            assertNull(fixture.activeUsbRunJob())
        } finally {
            fixture.close()
        }
    }

    @Test fun usbPermissionSnapshotFailurePreservesPromptWhileEmptySnapshotClearsIt() {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/001/070", 0x0403, 0x6001)
        try {
            val vm = fixture.startViewModel(Result.success(listOf(device)))
            vm.onStartRouteActive(true)
            vm.onStartActivityForegrounded(true)
            val request = vm.requestUsbConnection(device)!!
            vm.snapshot = Result.failure(SecurityException("USB list unavailable"))
            vm.synchronizeUsbAttachments()
            assertSame(request, fixture.pendingPermission(vm))

            vm.snapshot = Result.success(emptyList())
            vm.synchronizeUsbAttachments()
            assertNull(fixture.pendingPermission(vm))
            vm.snapshot = Result.success(listOf(device))
            assertNotNull(vm.requestUsbConnection(device))
        } finally {
            fixture.close()
        }
    }

    @Test fun currentUsbGrantStartsOnlyTheMatchingAttachedDevice() {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/001/072", 0x0403, 0x6001)
        try {
            val vm = fixture.startViewModel(Result.success(listOf(device)))
            vm.onStartRouteActive(true)
            vm.onStartActivityForegrounded(true)
            val request = vm.requestUsbConnection(device)!!

            fixture.usb.testDevice = device
            fixture.usb.permissionGranted = true
            fixture.allowUsbPortOpen()
            vm.permissionGranted = true
            vm.completeUsbPermissionRequest(device, request.token, permissionGranted = true)

            assertEquals("USB", fixture.currentTransport())
            assertTrue(fixture.manager.isConnectionRunning)
            assertNull(fixture.pendingPermission(vm))
        } finally {
            fixture.close()
        }
    }

    @Test fun usbGrantCallbackMustMatchDeviceAndCurrentPlatformGrant() {
        val fixture = Fixture()
        val device = usbDevice("/dev/bus/usb/001/074", 0x0403, 0x6001)
        val wrongDevice = usbDevice("/dev/bus/usb/001/074", 0x1a86, 0x7523)
        try {
            val vm = fixture.startViewModel(Result.success(listOf(device)))
            vm.onStartRouteActive(true)
            vm.onStartActivityForegrounded(true)
            val request = vm.requestUsbConnection(device)!!

            vm.completeUsbPermissionRequest(wrongDevice, request.token, permissionGranted = true)
            assertSame(request, fixture.pendingPermission(vm))

            vm.completeUsbPermissionRequest(device, request.token, permissionGranted = true)
            assertNull(fixture.pendingPermission(vm))
            assertNull(fixture.activeUsbRunJob())

            fixture.usb.testDevice = device
            fixture.allowUsbPortOpen()
            vm.permissionGranted = true
            assertNull(vm.requestUsbConnection(device))
            assertEquals("USB", fixture.currentTransport())
        } finally {
            fixture.close()
        }
    }

    @Test fun lateUsbGrantCannotStartAfterCancellationOrLeavingForegroundStart() {
        val device = usbDevice("/dev/bus/usb/001/069", 0x0403, 0x6001)
        val cancellations = listOf<(StartScreenViewModel) -> Unit>(
            { it.cancelConnection() },
            { it.onStartRouteActive(false) },
            { it.onStartActivityForegrounded(false) },
            { it.startBluetoothConnection() },
        )
        for (cancel in cancellations) {
            val fixture = Fixture()
            try {
                val vm = fixture.startViewModel(Result.success(listOf(device)))
                vm.onStartRouteActive(true)
                vm.onStartActivityForegrounded(true)
                val request = vm.requestUsbConnection(device)!!
                fixture.usb.testDevice = device
                fixture.allowUsbPortOpen()
                vm.permissionGranted = true

                cancel(vm)
                vm.completeUsbPermissionRequest(device, request.token, permissionGranted = true)
                assertNull(fixture.pendingPermission(vm))
                assertNull(fixture.activeUsbRunJob())
                assertEquals(0, fixture.usb.openCount)
            } finally {
                fixture.close()
            }
        }
    }

    private inner class Fixture(
        private val delayedStore: DataStore<Preferences>? = null,
        btPrefs: UserPrefs? = null,
        autoPromoteService: Boolean = true,
    ) {
        private val context = InstrumentationRegistry.getInstrumentation().targetContext
        private val prefsFixture: IsolatedUserPrefs? = if (delayedStore == null) IsolatedUserPrefs(context, "usb-session-${UUID.randomUUID()}") else null
        val prefs = delayedStore?.let { UserPrefs(context, it) } ?: requireNotNull(prefsFixture).prefs
        val usb = FakeUsbConnection(context.getSystemService(Context.USB_SERVICE) as UsbManager, prefs)
        private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        private val bt = BtConnection(btPrefs ?: prefs, bluetoothManager)
        val analyticsEvents = CopyOnWriteArrayList<Pair<String, Bundle>>()
        var elapsedRealtime = 0L
        val analytics = org.secu3.android.utils.analytics.UsageAnalytics(
            context,
            prefs,
            debugBuild = false,
            updateSdkCollection = {},
            sendEvent = { name, params -> analyticsEvents += name to Bundle(params) },
            elapsedRealtime = { elapsedRealtime },
        )
        val logger = SecuLogger(prefs, FileHelper(context, analytics), UiMessageQueue(), SensorLogEncoder(), analytics)
        val serviceContext = RecordingServiceContext(context)
        private val notificationPublisher = ConnectionNotificationPublisher(serviceContext)
        val serviceManager = ServiceManager(serviceContext).also {
            if (autoPromoteService) serviceContext.onStart = it::onForegroundStarted
        }
        val manager = Secu3ConnectionManager(usb, bt, prefs, logger, serviceManager, notificationPublisher, analytics)
        private val viewModels = ViewModelStore()
        private var nextViewModelId = 0
        val states = CopyOnWriteArrayList<ConnectionState>()
        private val stateObserver = CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch(start = CoroutineStart.UNDISPATCHED) {
            manager.connectionStateFlow.drop(1).collect(states::add)
        }
        fun disconnectionCount() = states.count { it == Disconnected }
        init {
            if (delayedStore == null) runBlocking { manager.onBackgroundWorkPreferenceChanged(false) }
            foregroundOnStart()
        }
        fun foregroundOnStart() {
            manager.onAppForegrounded()
        }
        fun setAutoConnect(enabled: Boolean) = runBlocking {
            prefs.setAutoConnectEnabled(enabled)
            await { manager.autoConnectEnabled.value == enabled }
        }
        fun setBackgroundWorkPreference(value: Boolean) = runBlocking { manager.onBackgroundWorkPreferenceChanged(value) }
        fun isBluetoothRunning() = bt.isRunning
        fun connectionRetriesPreference() = runBlocking { prefs.settings.first().connectionRetries }
        fun setConnectionRetriesPreference(value: Int) = runBlocking { prefs.setConnectionRetries(value) }
        fun bluetoothAddressPreference() = runBlocking { prefs.settings.first().bluetoothDeviceAddress }
        fun setBluetoothAddressPreference(value: String?) = runBlocking {
            prefs.setBluetoothDeviceAddress(value)
        }
        fun backgroundPolicy() = (managerField("backgroundWorkEnabled").get(manager) as MutableStateFlow<Boolean?>).value
        fun automaticLoggingPolicy() = managerField("automaticLoggingEnabled").get(manager) as Boolean?
        fun currentFuelFlowCalibration() = connectionField("currentFuelFlowPulsesPerLitre").get(bt) as Int?
        fun currentTransport(): String {
            val current = managerField("currentConnection").get(manager)
            return when {
                current === usb -> "USB"
                current === bt -> "BLUETOOTH"
                else -> "NONE"
            }
        }
        val writes = CopyOnWriteArrayList<ByteArray>()
        private var fakeEndpointOpen: AtomicBoolean? = null
        private var fakePort: UsbSerialPort? = null
        private val fakeInput = LinkedBlockingQueue<ByteArray>()
        val usbChunksRead = AtomicInteger()
        val usbDriver = ConnectionTestDriver(manager, usb)
        val btDriver = ConnectionTestDriver(manager, bt)
        val attemptPackets get() = usbDriver.packets
        val attemptFailures get() = manager.connectionStateFlow.map { ConnectionEvent(it) }
        suspend fun emitUsbPacket(packet: RawPacket) = usbDriver.emit(packet)
        suspend fun emitBluetoothPacket(packet: RawPacket) = btDriver.emit(packet)

        // The endpoint injection matches existing transport integration fixtures. It bypasses only
        // Android's physical USB opening; packet parsing, session identity and send gates are real.
        suspend fun attach(deviceId: Int) = attach(usbDevice(UsbDevice.getDeviceName(deviceId), 0, 0))

        suspend fun attach(device: UsbDevice) {
            usb.nextPort = ::createPort
            usbDriver.select("USB")
            usb.javaClass.superclass.getDeclaredField("activeDevice").apply { isAccessible = true }.set(usb, device)
            usbDriver.installEndpoint(createPort())
        }

        private fun createPort(): UsbSerialPort {
            val open = AtomicBoolean(true)
            fakeEndpointOpen = open
            return (Proxy.newProxyInstance(UsbSerialPort::class.java.classLoader, arrayOf(UsbSerialPort::class.java)) { proxy, method, args ->
                when (method.name) {
                    "isOpen" -> open.get()
                    "close" -> { open.set(false); null }
                    "write" -> { writes += (args!![0] as ByteArray).copyOf(); null }
                    "read" -> {
                        val destination = args!![0] as ByteArray
                        val bytes = fakeInput.poll(1_000, TimeUnit.MILLISECONDS)
                        if (bytes == null) 0 else {
                            bytes.copyInto(destination)
                            usbChunksRead.incrementAndGet()
                            bytes.size
                        }
                    }
                    "toString" -> "isolated-usb-session-test"
                    "hashCode" -> System.identityHashCode(proxy)
                    "equals" -> proxy === args?.get(0)
                    else -> null
                }
            } as UsbSerialPort).also { fakePort = it }
        }

        fun closeUsbEndpoint() {
            fakeEndpointOpen?.set(false)
        }

        fun startUsbConnection(device: UsbDevice) {
            usb.testDevice = device
            usb.permissionGranted = true
            manager.startUsbConnection(device)
        }

        fun allowUsbPortOpen() { usb.nextPort = ::createPort }

        fun startViewModel(snapshot: Result<List<UsbDevice>>) = TestStartScreenViewModel(
            BluetoothDeviceSetup(context, bluetoothManager, prefs),
            manager,
            context.packageManager,
            context.getSystemService(Context.USB_SERVICE) as UsbManager,
            BluetoothPermissionPolicy(),
            UiMessageQueue(),
        ).also { vm ->
            vm.snapshot = snapshot
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                viewModels.put("usb-permission-${nextViewModelId++}", vm)
            }
        }

        fun startUsbReader(): Unit = synchronized(manager) {
            manager.stopConnection()
            val device = usbDevice("/test/usb/reader", 0x1234, 0x5678)
            usb.testDevice = device
            usb.permissionGranted = true
            manager.startUsbConnection(device)
            // Replacing the synthetic test-driver run is fixture setup, not a measured ECU loss.
            states.clear()
        }
        fun queueUsbInput(bytes: ByteArray) { fakeInput.offer(bytes) }

        suspend fun confirmFirmware() {
            await { usb.isConnected }
            usbDriver.emit(firmwarePacket())
            await { manager.isConnected && manager.currentConnectionState == Connected && manager.fwInfo != null }
        }
        fun beginUsbRetry() {
            restoreUsbEndpoint()
            if (usb.currentConnectionState != UsbAwaitingEcu && usb.currentConnectionState != UsbReconnecting &&
                usb.currentConnectionState != UsbReconnectingAwaitingEcu
            ) usbDriver.publish(Connecting)
        }
        fun restoreUsbEndpoint() { usbDriver.installEndpoint(createPort()) }

        suspend fun await(timeoutMillis: Long = 3_000, predicate: () -> Boolean) {
            withTimeout(timeoutMillis) { while (!predicate()) delay(10) }
        }

        suspend fun failUsbAttempt(noResponse: Boolean) {
            val end = if (manager.isUsbReady) ConnectionEvent.End.RETRYING else null
            val state = when {
                noResponse && end == ConnectionEvent.End.RETRYING -> UsbReconnectingAwaitingEcu
                noResponse -> UsbAwaitingEcu
                end == ConnectionEvent.End.RETRYING -> UsbReconnecting
                else -> Connecting
            }
            usbDriver.fail(state, end)
            await { manager.currentConnectionState == state && !manager.isUsbReady }
        }

        fun close() {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModels.clear() }
            manager.stopConnection()
            serviceManager.stopService()
            stateObserver.cancel()
            (managerField("scope").get(manager) as CoroutineScope).cancel()
            usbDriver.shutdown()
            btDriver.shutdown()
            analytics.stopForTests()
            runBlocking {
                logger.stopLogging()
                logger.awaitCommandsForTests()
                logger.shutdownForTests()
                prefsFixture?.close()
            }
        }

        fun pendingPermission(vm: StartScreenViewModel) = StartScreenViewModel::class.java
            .getDeclaredField("pendingUsbPermission").apply { isAccessible = true }.get(vm)

        fun publishConnectionStateForTest(state: ConnectionState) {
            val publish = Secu3ConnectionManager::class.java.getDeclaredMethod("publishConnectionState", ConnectionState::class.java).apply { isAccessible = true }
            publish.invoke(manager, state)
        }

        fun selectBluetoothSessionForTest(): kotlinx.coroutines.Job = btDriver.select("BLUETOOTH")
        suspend fun startBluetoothTransport() {
            connectionField("isRunning").setBoolean(bt, false)
            bt.startConnection()
        }
        suspend fun emitBluetoothEvent(event: ConnectionEvent) = btDriver.emitEvent(event)

        fun activeUsbRunJob(): kotlinx.coroutines.Job? {
            return (managerField("currentConnection").get(manager) as? Connection<*>)
                ?.takeIf { it === usb }?.let { connectionField("connectionJob").get(usb) as? kotlinx.coroutines.Job }
        }
        fun serviceIsStarted() = serviceContext.commandHistory.lastOrNull() == true

        private fun managerField(name: String) = Secu3ConnectionManager::class.java.getDeclaredField(name).apply { isAccessible = true }
        private fun connectionField(name: String) = Connection::class.java.getDeclaredField(name).apply { isAccessible = true }
    }

    private class FakeUsbConnection(manager: UsbManager, prefs: UserPrefs) : UsbConnection(UsbSerialTransport(manager), prefs) {
        var nextPort: (() -> UsbSerialPort)? = null
        var openDelayMillis = 0L
        var beforeInstall: () -> Unit = {}
        @Volatile var installAccepted: Boolean? = null
        var testDevice: UsbDevice? = null
        var permissionGranted = true
        var throwSecurityExceptionOnOpen = false
        @Volatile var openCount = 0
        override fun attachedDevice(device: UsbDevice): UsbDevice? = testDevice?.takeIf {
            it.deviceId == device.deviceId && it.deviceName == device.deviceName &&
                it.vendorId == device.vendorId && it.productId == device.productId
        }
        override fun supportsSerialConnection(device: UsbDevice) = true
        override fun hasUsbPermission(device: UsbDevice) = permissionGranted
        override fun closeEndpoint(endpoint: UsbSerialPort) {
            endpoint.close()
        }
        override fun connectToDevice(device: UsbDevice, install: (UsbSerialPort) -> Boolean): UsbSerialPort {
            openCount++
            if (throwSecurityExceptionOnOpen) {
                permissionGranted = false
                throw SecurityException("permission revoked before USB open")
            }
            val port = nextPort?.invoke() ?: return super.connectToDevice(device, install)
            beforeInstall()
            check(install(port).also { installAccepted = it })
            if (openDelayMillis > 0) Thread.sleep(openDelayMillis)
            return port
        }
    }

    private class TestStartScreenViewModel(
        bluetoothSetup: BluetoothDeviceSetup,
        connectionManager: Secu3ConnectionManager,
        packageManager: android.content.pm.PackageManager,
        usbManager: UsbManager,
        bluetoothPermissionPolicy: BluetoothPermissionPolicy,
        uiMessageQueue: UiMessageQueue,
    ) : StartScreenViewModel(
        bluetoothSetup, connectionManager, packageManager,
        usbManager, bluetoothPermissionPolicy, uiMessageQueue,
    ) {
        var snapshot: Result<List<UsbDevice>> = Result.success(emptyList())
        override fun attachedUsbDevicesSnapshot() = snapshot
        var permissionGranted = false
        override fun hasUsbPermission(device: UsbDevice) = permissionGranted
    }

    private class DelayedPreferencesDataStore(initial: Preferences) : DataStore<Preferences> {
        val initialReadStarted = CompletableDeferred<Unit>()
        val releaseInitialRead = CompletableDeferred<Unit>()
        var failOnceAfterInitialEmission = false
        private val failedReaders = java.util.concurrent.ConcurrentHashMap.newKeySet<kotlinx.coroutines.Job>()
        private val values = MutableStateFlow(initial)
        override val data = flow {
            initialReadStarted.complete(Unit)
            releaseInitialRead.await()
            emit(values.value)
            if (failOnceAfterInitialEmission && failedReaders.add(kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]!!)) {
                throw IOException("temporary preference read failure")
            }
            emitAll(values)
        }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = transform(values.value)
            values.value = updated
            return updated
        }
    }

    private class RecordingServiceContext(base: Context) : ContextWrapper(base) {
        val startedServices = mutableListOf<Intent>()
        val stoppedServices = mutableListOf<Intent>()
        val commandHistory = CopyOnWriteArrayList<Boolean>()
        var failNextStart = false
        var onStart: () -> Unit = {}

        override fun startForegroundService(service: Intent): ComponentName? {
            if (failNextStart) { failNextStart = false; throw IllegalStateException("service start failed") }
            startedServices += Intent(service)
            commandHistory += true
            onStart()
            return service.component
        }

        override fun startService(service: Intent): ComponentName? {
            if (failNextStart) { failNextStart = false; throw IllegalStateException("service start failed") }
            startedServices += Intent(service)
            commandHistory += true
            onStart()
            return service.component
        }

        override fun stopService(name: Intent): Boolean {
            stoppedServices += Intent(name)
            commandHistory += false
            return true
        }
    }

    private fun usbConfiguration(interfaceClass: Int): UsbConfiguration {
        val parcel = Parcel.obtain()
        return try {
            parcel.writeInt(1)
            parcel.writeString(null)
            parcel.writeInt(0)
            parcel.writeInt(0)
            parcel.writeInt(1)
            parcel.writeString(UsbInterface::class.java.name)
            parcel.writeInt(0)
            parcel.writeInt(0)
            parcel.writeString(null)
            parcel.writeInt(interfaceClass)
            parcel.writeInt(0)
            parcel.writeInt(0)
            parcel.writeInt(0)
            parcel.setDataPosition(0)
            UsbConfiguration.CREATOR.createFromParcel(parcel)
        } finally {
            parcel.recycle()
        }
    }

    /** Parcel layout verified against AOSP API 35 and the local API 36 source; callers require API 35+. */
    private fun usbDevice(
        name: String, vendorId: Int, productId: Int, deviceClass: Int = 0, interfaceClass: Int? = null,
    ): UsbDevice {
        val parcel = Parcel.obtain()
        return try {
            parcel.writeString(name)
            parcel.writeInt(vendorId)
            parcel.writeInt(productId)
            parcel.writeInt(deviceClass)
            parcel.writeInt(0)
            parcel.writeInt(0)
            parcel.writeString(null)
            parcel.writeString(null)
            parcel.writeString("1.0")
            parcel.writeStrongBinder(Binder())
            val configurations = interfaceClass?.let { arrayOf(usbConfiguration(it)) } ?: emptyArray()
            parcel.writeParcelableArray(configurations, 0)
            repeat(5) { parcel.writeInt(0) }
            parcel.setDataPosition(0)
            UsbDevice.CREATOR.createFromParcel(parcel)
        } finally {
            parcel.recycle()
        }
    }

    companion object {
        private fun firmwarePacket() = RawPacket(
            intArrayOf('@'.code, 'y'.code) + "SECU-3 test firmware".padEnd(52).map { it.code }.toIntArray() +
                intArrayOf(0, 0, 0, 0, 0x10, 0, 0),
        )

        private fun firmwarePacketWire(): ByteArray {
            val base = intArrayOf('@'.code, 'y'.code) + "SECU-3 test firmware".padEnd(52).map { it.code }.toIntArray() +
                intArrayOf(0, 0, 0, 0, 0x10)
            val checksum = PacketReceiver.calculateChecksum(base.copyOfRange(2, base.size))
            return (base + intArrayOf(checksum[1], checksum[0], 0x0d)).map(Int::toByte).toByteArray()
        }

        private fun sensorFlowFrame() = RawPacket(
            intArrayOf('@'.code, SensorsPacket.DESCRIPTOR.code) + IntArray(116).also {
                it[29] = 0x0C; it[30] = 0x80 // 100 km/h
                it[34] = 0x0A; it[35] = 0x00 // 10 Hz fuel flow
            } + intArrayOf(0, 0),
        )

        private fun sensorFlowWireFrame(): ByteArray {
            val base = intArrayOf('@'.code, SensorsPacket.DESCRIPTOR.code) + IntArray(116)
            val checksum = PacketReceiver.calculateChecksum(base.copyOfRange(2, base.size))
            return (base + intArrayOf(checksum[1], checksum[0], 0x0d)).map(Int::toByte).toByteArray()
        }
    }
}
