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

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.secu3.android.models.packets.input.SensorsPacket
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.models.sensors.IndicatorType
import org.threeten.bp.LocalTime

class SensorLogReaderTest {
    @get:Rule val folder = TemporaryFolder()

    private val encoder = SensorLogEncoder()
    private val reader = SensorLogReader(encoder)
    private val pulsesPerLitre = 3600
    private val packet = SensorsPacket(
        rpm = 1350,
        map = 54.25f,
        voltage = 13.8f,
        temperature = -10.5f,
        currentAngle = -12.5f,
        knockValue = 1.63f,
        knockRetard = -3.22f,
        airflow = 10,
        sensorsFlags = 0x5812,
        tps = 22.3f,
        addI1 = 2.147f,
        addI2 = 3.471f,
        chokePosition = 11.1f,
        gasDosePosition = 19.2f,
        speed = 43.5f,
        distance = 134.2f,
        fuelFlowFrequency = 31.45f,
        airtempSensor = 18.3f,
        lambdaCorr = -1.3f,
        lambdaCorr2 = 6.8f,
        injPw = 3.65f,
        tpsdot = -31,
        map2 = 105.74f,
        mapd = -9.63f,
        tmp2 = 9.8f,
        afr = 14.65f,
        afr2 = 15.6f,
        afrMap = 14.7f,
        load = 32.44f,
        injTimBegin = 490.5f,
        injTimEnd = 510f,
        grts = 31.6f,
        ftls = 14.7f,
        egts = 950.8f,
        ops = 4.11f,
        sens_injDuty = 23.3f,
        maf = 7.76f,
        ventDuty = 64.8f,
        uniOutput = 0x34,
        mapdot = -53,
        fts = 13.8f,
        cons_fuel = 2.415f,
        additionalFlags = 0x5B,
        gasPressureSensor = 140.23f,
        fuelPressureSensor = 320.74f,
        apps1 = 25.9f,
        ots = 81.7f,
        estTorque = 34.1f,
        reqTorque = 48.4f,
    ).apply {
        isAddI2Enabled = true
        inj_ffd = 5.232f
        inj_ffh = fuelFlowFrequency
    }

    @Test
    fun csvRoundTripsEveryDelimiterWithAndWithoutHeader() = runBlocking {
        listOf(",", ";", ":", "-", "+", "*", "|").forEachIndexed { index, delimiter ->
            listOf(false, true).forEach { includeHeader ->
                val file = folder.newFile("log-$index-$includeHeader.csv").apply {
                    if (includeHeader) writeText(encoder.csvTitle(delimiter))
                    appendText(encoder.encodeCsvRow(packet, 1, delimiter, LocalTime.of(23, 59, 59, 980_000_000)))
                    appendText(encoder.encodeCsvRow(packet, 6, delimiter, LocalTime.of(0, 0, 0, 10_000_000)))
                }
                val log = reader.open(file)
                assertEquals(30L, log.durationMillis)
                assertReadings(log.sampleAt(29L))
                assertEquals(LogEvent.Mark1.mask or LogEvent.CheckEngine.mask, log.sampleAt(29L).eventMask)
                assertEquals(LogEvent.Mark2.mask or LogEvent.Mark3.mask or LogEvent.CheckEngine.mask, log.sampleAt(30L).eventMask)
                assertEquals(4, log.events.map { it.kind }.distinct().size)
            }
        }
    }

    @Test
    fun s3lReadsLittleEndianValuesAndIndexesAccurateSamplesAcrossPages() = runBlocking {
        val file = folder.newFile("log.S3L")
        file.outputStream().buffered().use { output ->
            repeat(3000) { index ->
                val now = LocalTime.of(23, 59, 59).plusNanos(13_000_000L * index)
                val samplePacket = if (index == 0) packet else packet.copy(rpm = 1350 + index)
                output.write(encoder.encodeBinaryRecord(samplePacket, if (index == 65) 4 else 0, now))
            }
            output.write(byteArrayOf(0, 0, 1))
        }
        val log = reader.open(file)
        assertEquals(2999L * 13L, log.durationMillis)
        assertEquals(3000L, log.sampleCount)
        assertTrue(log.events.size <= 1025)
        assertEquals(LogTimelineEvent(65L * 13, LogEvent.Mark3), log.events.single { it.kind == LogEvent.Mark3 })
        assertEquals(1413f, log.sampleAt(64L * 13L - 1L).gauge(GaugeType.RPM, pulsesPerLitre))
        assertEquals(1414f, log.sampleAt(64L * 13L).gauge(GaugeType.RPM, pulsesPerLitre))
        assertEquals(4349f, log.sampleAt(log.durationMillis).gauge(GaugeType.RPM, pulsesPerLitre))
        assertReadings(log.sampleAt(0L))
        val history = log.chartHistory(2999L, log.durationMillis)
        assertTrue(history.first().elapsedMillis >= log.durationMillis - 10_000)
        assertEquals(2999L, history.last().recordIndex)
        assertEquals(64L, log.chartHistory(64L, 64L * 13).last().recordIndex)
    }

    @Test
    fun steppingAndAutopauseFindExactMarkedRecordsWithDuplicateTimes() = runBlocking {
        val file = folder.newFile("same-time.s3l")
        val inactive = SensorsPacket()
        val active = SensorsPacket(sensorsFlags = 1 shl 4)
        file.outputStream().use { output ->
            repeat(64) { output.write(encoder.encodeBinaryRecord(inactive, 0, LocalTime.MIDNIGHT)) }
            output.write(encoder.encodeBinaryRecord(inactive, 1, LocalTime.MIDNIGHT))
            output.write(encoder.encodeBinaryRecord(inactive, 0, LocalTime.MIDNIGHT))
            output.write(encoder.encodeBinaryRecord(active, 2, LocalTime.MIDNIGHT))
            output.write(encoder.encodeBinaryRecord(inactive, 0, LocalTime.MIDNIGHT.plusSeconds(1)))
        }
        val log = reader.open(file)
        assertEquals(66L, log.sampleAt(0L).recordIndex)
        assertEquals(64L, log.sample(64L).recordIndex)
        assertEquals(LogEvent.Mark1.mask, log.sample(64L).eventMask)
        assertFalse(log.sample(65L).isActive(IndicatorType.CHECK_ENGINE))
        assertEquals(64L, log.firstEventIn(1, 67, LogEvent.MARK_MASK)?.recordIndex)
        assertEquals(66L, log.firstEventIn(65, 67, LogEvent.CheckEngine.mask)?.recordIndex)
        assertNull(log.firstEventIn(67, 67, LogEvent.MARK_MASK))
        assertTrue(log.chartHistory(64L, 0L).all { it.recordIndex <= 64L })
    }

    @Test
    fun csvExcludesIncompleteAndLaterAppendedRowsFromAnOpenSnapshot() = runBlocking {
        val nextRow = encoder.encodeCsvRow(packet.copy(rpm = 1970), 0, ";", LocalTime.of(0, 0, 1))
        val file = folder.newFile("active.csv").apply {
            writeText(encoder.encodeCsvRow(SensorsPacket(rpm = 1350), 0, ";", LocalTime.MIDNIGHT))
            appendText(nextRow.dropLast(8))
        }
        val snapshot = reader.open(file)
        file.appendText(nextRow.takeLast(8))
        assertEquals(0L, snapshot.durationMillis)
        assertEquals(1350f, snapshot.sampleAt(0L).gauge(GaugeType.RPM, pulsesPerLitre))
        assertTrue(snapshot.sample(0L).gauge(GaugeType.IAT, pulsesPerLitre).isNaN())

        val reopened = reader.open(file)
        assertEquals(1000L, reopened.durationMillis)
        assertEquals(1970f, reopened.sampleAt(1000L).gauge(GaugeType.RPM, pulsesPerLitre))
    }

    @Test
    fun emptyUnsupportedAndMalformedLogsReturnTypedErrors() = runBlocking {
        val headerOnly = folder.newFile("empty.csv").apply { writeText(encoder.csvTitle(";")) }
        val malformed = folder.newFile("corrupt.csv").apply { writeText("12:01:02.00;12;bad\r\n") }
        val wrongType = folder.newFile("unknown.log")
        listOf(
            headerOnly to LogReadFailure.Empty,
            malformed to LogReadFailure.Damaged,
            wrongType to LogReadFailure.Unsupported,
        ).forEach { (file, error) ->
            try {
                reader.open(file)
                fail("Expected $error for ${file.name}")
            } catch (failure: LogReadException) {
                assertEquals(error, failure.reason)
            }
        }
    }

    private fun assertReadings(sample: LogSample) {
        GaugeType.entries.forEach { type ->
            assertEquals(type.name, type.getGaugeItem(packet), sample.gauge(type, pulsesPerLitre), .001f)
        }
        IndicatorType.entries.forEach { type ->
            assertEquals(type.name, type.isActive(packet), sample.isActive(type))
        }
    }
}
