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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.secu3.android.domain.sensors.SensorChartSession
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.models.sensors.IndicatorType
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

internal enum class LogEvent(val mask: Int) {
    Mark1(1), Mark2(2), Mark3(4), CheckEngine(8);

    companion object {
        const val MARK_MASK = 7
    }
}

internal data class LogTimelineEvent(val elapsedMillis: Long, val kind: LogEvent)

internal class LogSample(
    val recordIndex: Long,
    val elapsedMillis: Long,
    private val record: LocalLogRecord,
) {
    val eventMask: Int get() = record.eventMask

    fun gauge(type: GaugeType, fuelFlowPulsesPerLitre: Int): Float =
        when (type) {
            GaugeType.MAP_TURBO -> record.values[GaugeType.MAP.ordinal]
            GaugeType.AFR_DIFF -> record.values[GaugeType.WBO_AFR.ordinal] - record.values[GaugeType.WBO_AFR_TABL.ordinal]
            GaugeType.AFR_DIFF2 -> record.values[GaugeType.WBO_AFR2.ordinal] - record.values[GaugeType.WBO_AFR_TABL.ordinal]
            GaugeType.FUEL_CONSUMPTION_HOURLY -> 3600f * record.values[GaugeType.FUEL_CONSUMPTION_HZ.ordinal] / fuelFlowPulsesPerLitre
            else -> record.values[type.ordinal]
        }

    fun isActive(type: IndicatorType): Boolean = record.indicators and (1 shl type.ordinal) != 0
}

internal enum class LogReadFailure { Empty, Unsupported, Damaged, Unavailable }

internal class LogReadException(val reason: LogReadFailure) : IOException()

@Singleton
internal class SensorLogReader @Inject constructor(encoder: SensorLogEncoder) {
    private val csvHeader = encoder.csvTitle(";").trimEnd().split(';')
    private val csvHeaderIndices = csvHeader.withIndex().associate { (index, name) -> name to index - 1 }

    suspend fun open(file: File): IndexedSensorLog = withContext(Dispatchers.IO) {
        val length = RandomAccessFile(file, "r").use { it.length() }
        val format = when {
            file.extension.equals("csv", ignoreCase = true) -> csvFormat(file, length)
            file.extension.equals("s3l", ignoreCase = true) -> BinaryLogFormat()
            else -> throw LogReadException(LogReadFailure.Unsupported)
        }
        val index = mutableListOf<LogIndexEntry>()
        val timeline = LogTimeline()
        var count = 0L
        var elapsed = 0L
        var previousTime: Long? = null
        LogCursor(file, length, format.start).use { cursor ->
            while (true) {
                ensureActive()
                val offset = cursor.position
                val record = format.read(cursor) ?: break
                elapsed += previousTime?.let { LocalLogRecord.delta(it, record.timeOfDay) } ?: 0L
                previousTime = record.timeOfDay
                if (count % IndexedSensorLog.PAGE_SIZE == 0L) index += LogIndexEntry(elapsed, offset)
                if (record.eventMask != 0) {
                    index.last().events = index.last().events or record.eventMask
                    timeline.add(elapsed, record.eventMask)
                }
                count++
            }
        }
        if (count == 0L) throw LogReadException(LogReadFailure.Empty)
        IndexedSensorLog(file, length, format, index, timeline.events(), count, elapsed)
    }

    private fun csvFormat(file: File, length: Long): CsvLogFormat = LogCursor(file, length, 0L).use { cursor ->
        val first = cursor.readLine() ?: throw LogReadException(LogReadFailure.Empty)
        val hasHeader = first.startsWith("Time")
        val delimiter = if (hasHeader) {
            first.getOrNull(4)?.takeIf { it in CsvLogFormat.delimiters && first.split(it) == csvHeader }
                ?: throw LogReadException(LogReadFailure.Damaged)
        } else {
            CsvLogFormat.delimiter(first) ?: throw LogReadException(LogReadFailure.Damaged)
        }
        CsvLogFormat(delimiter, csvHeaderIndices, if (hasHeader) cursor.position else 0L)
    }
}

internal class IndexedSensorLog(
    private val file: File,
    private val length: Long,
    private val format: LogFormat,
    private val index: List<LogIndexEntry>,
    val events: List<LogTimelineEvent>,
    val sampleCount: Long,
    val durationMillis: Long,
) {
    private val pages = object : LinkedHashMap<Int, List<LogSample>>(8, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, List<LogSample>>): Boolean =
            size > SensorChartSession.MAX_SAMPLES / PAGE_SIZE + 2
    }

    suspend fun sample(index: Long): LogSample = withContext(Dispatchers.IO) {
        val recordIndex = index.coerceIn(0, sampleCount - 1)
        page((recordIndex / PAGE_SIZE).toInt())[(recordIndex % PAGE_SIZE).toInt()]
    }

    suspend fun sampleAt(elapsedMillis: Long): LogSample = withContext(Dispatchers.IO) {
        val page = page(lastAtOrBefore(index.size, elapsedMillis) { index[it].elapsedMillis })
        page[lastAtOrBefore(page.size, elapsedMillis) { page[it].elapsedMillis }]
    }

    suspend fun firstEventIn(first: Long, last: Long, mask: Int): LogSample? = withContext(Dispatchers.IO) {
        if (mask == 0 || first > last) return@withContext null
        for (pageNumber in (first / PAGE_SIZE).toInt()..(last / PAGE_SIZE).toInt()) {
            ensureActive()
            if (index[pageNumber].events and mask == 0) continue
            val event = page(pageNumber).firstOrNull {
                it.recordIndex in first..last && it.eventMask and mask != 0
            }
            if (event != null) return@withContext event
        }
        null
    }

    suspend fun chartHistory(recordIndex: Long, positionMillis: Long): List<LogSample> = withContext(Dispatchers.IO) {
        val startTime = positionMillis - SensorChartSession.WINDOW_MILLIS
        val firstIndex = (recordIndex - SensorChartSession.MAX_SAMPLES + 1L).coerceAtLeast(0L)
        val history = ArrayList<LogSample>()
        for (pageNumber in (recordIndex / PAGE_SIZE).toInt() downTo (firstIndex / PAGE_SIZE).toInt()) {
            ensureActive()
            val samples = page(pageNumber)
            for (i in samples.lastIndex downTo 0) {
                val sample = samples[i]
                if (sample.recordIndex > recordIndex) continue
                if (sample.recordIndex < firstIndex || sample.elapsedMillis < startTime) return@withContext history.asReversed()
                history += sample
            }
        }
        history.asReversed()
    }

    private suspend fun page(number: Int): List<LogSample> {
        synchronized(pages) { pages[number] }?.let { return it }
        val start = index[number]
        val loaded = LogCursor(file, length, start.offset).use { cursor ->
            buildList {
                var elapsed = start.elapsedMillis
                var previousTime: Long? = null
                val first = number.toLong() * PAGE_SIZE
                repeat(minOf(PAGE_SIZE.toLong(), sampleCount - first).toInt()) { offset ->
                    coroutineContext.ensureActive()
                    val record = format.read(cursor) ?: throw LogReadException(LogReadFailure.Unavailable)
                    elapsed += previousTime?.let { LocalLogRecord.delta(it, record.timeOfDay) } ?: 0L
                    previousTime = record.timeOfDay
                    add(LogSample(first + offset, elapsed, record))
                }
            }
        }
        synchronized(pages) { pages[number] = loaded }
        return loaded
    }

    private inline fun lastAtOrBefore(size: Int, time: Long, timeAt: (Int) -> Long): Int {
        var lower = 0
        var upper = size
        while (lower + 1 < upper) {
            val middle = lower + (upper - lower) / 2
            if (timeAt(middle) <= time) lower = middle else upper = middle
        }
        return lower
    }

    companion object {
        const val PAGE_SIZE = 64
    }
}

internal class LogIndexEntry(val elapsedMillis: Long, val offset: Long, var events: Int = 0)

private class LogTimeline {
    private var bucketMillis = 1L
    private val times = Array(LogEvent.entries.size) { LongArray(1024) { -1L } }

    fun add(time: Long, mask: Int) {
        val size = times.first().size
        while (time / bucketMillis >= size) {
            for (lane in times) {
                for (index in 0 until size / 2) {
                    val even = lane[index * 2]
                    lane[index] = if (even >= 0) even else lane[index * 2 + 1]
                }
                lane.fill(-1L, size / 2)
            }
            bucketMillis *= 2L
        }
        val index = (time / bucketMillis).toInt()
        for (event in LogEvent.entries) {
            val lane = times[event.ordinal]
            if (mask and event.mask != 0 && lane[index] < 0L) lane[index] = time
        }
    }

    fun events(): List<LogTimelineEvent> = buildList {
        for (event in LogEvent.entries) {
            for (time in times[event.ordinal]) {
                if (time >= 0L) add(LogTimelineEvent(time, event))
            }
        }
    }
}

internal class LocalLogRecord(
    val timeOfDay: Long,
    val values: FloatArray,
    val indicators: Int,
    marks: Int,
) {
    val eventMask = (marks and LogEvent.MARK_MASK) or
        (if (indicators and (1 shl IndicatorType.CHECK_ENGINE.ordinal) != 0) LogEvent.CheckEngine.mask else 0)

    companion object {
        private const val DAY_MILLIS = 86_400_000L

        fun timeOfDay(hours: Int, minutes: Int, seconds: Int, millis: Int): Long {
            if (hours !in 0..23 || minutes !in 0..59 || seconds !in 0..59 || millis !in 0..999) {
                throw LogReadException(LogReadFailure.Damaged)
            }
            return (((hours * 60L + minutes) * 60 + seconds) * 1000) + millis
        }

        fun delta(previous: Long, next: Long): Long {
            val difference = next - previous
            return if (difference < -DAY_MILLIS / 2) difference + DAY_MILLIS else difference.coerceAtLeast(0L)
        }
    }
}

internal sealed class LogFormat(val start: Long) {
    abstract fun read(cursor: LogCursor): LocalLogRecord?
}

private class CsvLogFormat(
    private val delimiter: Char,
    header: Map<String, Int>,
    start: Long,
) : LogFormat(start) {
    private val width = header.size - 1
    private val gauges = LogGaugeField.entries.map { field -> field to header.getValue(field.csvName) }
    private val indicators = LogIndicatorField.entries.map { field -> field to header.getValue(field.csvName) }
    private val marksIndex = header.getValue("LogMarks")
    private val outputIndex = header.getValue("UnivOuts")

    override fun read(cursor: LogCursor): LocalLogRecord? {
        val line = cursor.readLine() ?: return null
        val time = timestamp.find(line) ?: throw LogReadException(LogReadFailure.Damaged)
        val boundary = time.range.last + 1
        if (line.getOrNull(boundary) != delimiter) throw LogReadException(LogReadFailure.Damaged)
        val data = line.substring(boundary + 1)
        val cells = when (delimiter) {
            '+', '-' -> signedFields(data)
            else -> data.split(delimiter)
        }
        if (cells.size != width) throw LogReadException(LogReadFailure.Damaged)
        val (hours, minutes, seconds, fraction) = time.destructured
        val timeOfDay = LocalLogRecord.timeOfDay(
            hours.toInt(), minutes.toInt(), seconds.toInt(), fraction.toInt() * 10,
        )
        val values = FloatArray(GaugeType.entries.size) { Float.NaN }
        for ((field, index) in gauges) {
            val value = cells[index].trim().toFloatOrNull() ?: throw LogReadException(LogReadFailure.Damaged)
            values[field.type.ordinal] = field.reading(value)
        }
        if (!values[GaugeType.RPM.ordinal].isFinite()) throw LogReadException(LogReadFailure.Damaged)
        val outputs = readInt(cells, outputIndex)
        var flags = 0
        for ((field, index) in indicators) {
            val active = if (field.byteOffset == LogIndicatorField.OUTPUT_BYTE) outputs and field.mask != 0
            else readInt(cells, index) != 0
            if (active) flags = flags or field.eventBit
        }
        return LocalLogRecord(timeOfDay, values, flags, readInt(cells, marksIndex))
    }

    private fun readInt(cells: List<String>, index: Int): Int =
        cells[index].trim().toIntOrNull() ?: throw LogReadException(LogReadFailure.Damaged)

    private fun signedFields(data: String): List<String> = buildList {
        val number = signedNumber.matcher(data)
        var position = 0
        while (position < data.length) {
            while (position < data.length && data[position].isWhitespace()) position++
            number.region(position, data.length)
            if (!number.lookingAt()) throw LogReadException(LogReadFailure.Damaged)
            add(number.group())
            position = number.end()
            while (position < data.length && data[position].isWhitespace()) position++
            if (position == data.length) break
            if (data[position] != delimiter) throw LogReadException(LogReadFailure.Damaged)
            position++
            if (position == data.length) throw LogReadException(LogReadFailure.Damaged)
        }
    }

    companion object {
        val delimiters = charArrayOf(',', ';', ':', '+', '-', '*', '|')
        private val timestamp = Regex("""^(\d{2}):(\d{2}):(\d{2})\.(\d{2})""")
        private val signedNumber = Regex("""[+-]?(?:[0-9]+(?:\.[0-9]+)?|NaN|Infinity)""").toPattern()

        fun delimiter(line: String): Char? {
            val time = timestamp.find(line) ?: return null
            return line.getOrNull(time.range.last + 1)?.takeIf { it in delimiters }
        }
    }
}

private class BinaryLogFormat : LogFormat(0L) {
    override fun read(cursor: LogCursor): LocalLogRecord? {
        val record = cursor.readBinary(252) ?: return null
        val time = LocalLogRecord.timeOfDay(
            record.get(0).toInt(), record.get(1).toInt(), record.get(2).toInt(), record.getShort(4).toInt(),
        )
        val values = FloatArray(GaugeType.entries.size) { Float.NaN }
        for (field in LogGaugeField.entries) values[field.type.ordinal] = field.readBinary(record)
        var flags = 0
        for (field in LogIndicatorField.entries) {
            if (field.isActive(record)) flags = flags or field.eventBit
        }
        return LocalLogRecord(time, values, flags, record.get(244).toInt())
    }
}

private enum class LogGaugeField(val type: GaugeType, val csvName: String, private val byteOffset: Int) {
    RPM(GaugeType.RPM, "RPM", 6),
    MAP(GaugeType.MAP, "Map", 12),
    VOLTAGE(GaugeType.VOLTAGE, "VBat", 16),
    CURRENT_ANGLE(GaugeType.CURRENT_ANGLE, "IgnTim", 8),
    TEMPERATURE(GaugeType.TEMPERATURE, "CLT", 20),
    ADD1(GaugeType.ADD1, "Add_i1", 44),
    ADD2(GaugeType.ADD2, "Add_i2", 48),
    INJ_PW(GaugeType.INJ_PW, "InjPW", 112),
    IAT(GaugeType.IAT, "IAT", 76),
    EGO_CORR(GaugeType.EGO_CORR, "EGOcorr", 108),
    CHOKE_POSITION(GaugeType.CHOKE_POSITION, "ChokePos", 52),
    AIR_FLOW(GaugeType.AIR_FLOW, "LoadCurve", 32),
    VEHICLE_SPEED(GaugeType.VEHICLE_SPEED, "VehSpeed", 60),
    TPS_DOT(GaugeType.TPS_DOT, "TPSdot", 116),
    MAP2(GaugeType.MAP2, "MAP2", 120),
    DIFF_PRESSURE(GaugeType.DIFF_PRESSURE, "DiffMAP", 128),
    IAT2(GaugeType.IAT2, "Tmp2", 124),
    FUEL_CONSUMPTION(GaugeType.FUEL_CONSUMPTION, "FuelConsum", 68),
    KNOCK_RETARD(GaugeType.KNOCK_RETARD, "KnockCorr", 28),
    KNOCK_SIGNAL(GaugeType.KNOCK_SIGNAL, "Knock", 24),
    WBO_AFR(GaugeType.WBO_AFR, "AFR", 132),
    IAC_VALVE(GaugeType.IAC_VALVE, "TPS", 40),
    GAS_DISPENSER(GaugeType.GAS_DISPENSER, "GDPos", 56),
    SYNTHETIC_LOAD(GaugeType.SYNTHETIC_LOAD, "SynLoad", 136),
    BEGIN_INJ_PHASE(GaugeType.BEGIN_INJ_PHASE, "InjTimBeg", 144),
    END_INJ_PHASE(GaugeType.END_INJ_PHASE, "InjTimEnd", 148),
    FUEL_CONSUMPTION_HZ(GaugeType.FUEL_CONSUMPTION_HZ, "FuelConsumF", 72),
    GRTS(GaugeType.GRTS, "GRTS", 152),
    FUEL_LEVEL(GaugeType.FUEL_LEVEL, "FTLS", 156),
    EXHAUST_GAS_TEMP(GaugeType.EXHAUST_GAS_TEMP, "EGTS", 160),
    OIL_PRESSURE(GaugeType.OIL_PRESSURE, "OPS", 164),
    INJ_DUTY(GaugeType.INJ_DUTY, "InjDuty", 168),
    MAF(GaugeType.MAF, "MAF", 180),
    FAN_DUTY(GaugeType.FAN_DUTY, "VentDuty", 184),
    MAP_DOT(GaugeType.MAP_DOT, "MAPdot", 192),
    FUEL_TEMP(GaugeType.FUEL_TEMP, "FTS", 196),
    EGO_CORR2(GaugeType.EGO_CORR2, "EGOcorr2", 204),
    WBO_AFR2(GaugeType.WBO_AFR2, "AFR2", 208),
    WBO_AFR_TABL(GaugeType.WBO_AFR_TABL, "AFRMap", 212),
    GAS_PRESSURE_SENS(GaugeType.GAS_PRESSURE_SENS, "GPS", 220),
    FUEL_PRESSURE_SENS(GaugeType.FUEL_PRESSURE_SENS, "FPS", 224),
    APPS1(GaugeType.APPS1, "APPS", 228),
    OTS(GaugeType.OTS, "OTS", 232),
    EST_TORQUE(GaugeType.EST_TORQUE, "EstTorque", 236),
    REQ_TORQUE(GaugeType.REQ_TORQUE, "ReqTorque", 240),
    DISTANCE(GaugeType.DISTANCE, "PasDist", 64),
    CONSUMED_FUEL(GaugeType.CONSUMED_FUEL, "FuelConsumed", 200),

    ;

    fun reading(value: Float): Float = if (this == IAT && value == 999.99f) Float.NaN else value

    fun readBinary(record: ByteBuffer): Float = reading(
        when (this) {
            RPM -> (record.getShort(byteOffset).toInt() and 0xFFFF).toFloat()
            AIR_FLOW -> (record.get(byteOffset).toInt() and 0xFF).toFloat()
            TPS_DOT, MAP_DOT -> record.getInt(byteOffset).toFloat()
            else -> record.getFloat(byteOffset)
        },
    )
}

private enum class LogIndicatorField(
    private val type: IndicatorType,
    val csvName: String,
    val byteOffset: Int,
    bit: Int,
) {
    GAS_VALVE(IndicatorType.GAS_VALVE, "Gas_V", 34, 14),
    THROTTLE(IndicatorType.THROTTLE, "CarbSw", 34, 15),
    FI_FUEL(IndicatorType.FI_FUEL, "IdleValve", 34, 13),
    POWER_VALVE(IndicatorType.POWER_VALVE, "PowerValve", 34, 12),
    STARTER_BLOCKING(IndicatorType.STARTER_BLOCKING, "StBlock", 34, 10),
    AE(IndicatorType.AE, "AE", 34, 9),
    COOLING_FAN(IndicatorType.COOLING_FAN, "CoolingFan", 34, 11),
    CHECK_ENGINE(IndicatorType.CHECK_ENGINE, "CE", 34, 5),
    REV_LIM_FUEL_CUT(IndicatorType.REV_LIM_FUEL_CUT, "FCRevLim", 34, 8),
    FLOOD_CLEAR_MODE(IndicatorType.FLOOD_CLEAR_MODE, "FloodClear", 34, 7),
    SYSTEM_LOCKED(IndicatorType.SYSTEM_LOCKED, "SysLocked", 34, 6),
    IGN_I_INPUT(IndicatorType.IGN_I_INPUT, "Ign_i", 34, 4),
    COND_I_INPUT(IndicatorType.COND_I_INPUT, "Cond_i", 34, 3),
    EPAS_I_INPUT(IndicatorType.EPAS_I_INPUT, "Epas_I", 34, 2),
    AFTERSTART_ENR(IndicatorType.AFTERSTART_ENR, "AftStrEnr", 34, 1),
    IAC_CLOSED_LOOP(IndicatorType.IAC_CLOSED_LOOP, "IacClLoop", 34, 0),
    UNIV_OUT1(IndicatorType.UNIV_OUT1, "UnivOuts", 188, 0),
    UNIV_OUT2(IndicatorType.UNIV_OUT2, "UnivOuts", 188, 1),
    UNIV_OUT3(IndicatorType.UNIV_OUT3, "UnivOuts", 188, 2),
    UNIV_OUT4(IndicatorType.UNIV_OUT4, "UnivOuts", 188, 3),
    UNIV_OUT5(IndicatorType.UNIV_OUT5, "UnivOuts", 188, 4),
    UNIV_OUT6(IndicatorType.UNIV_OUT6, "UnivOuts", 188, 5),
    GPA4_I(IndicatorType.GPA4_I, "Gpa4_i", 36, 0),
    INPUT1(IndicatorType.INPUT1, "Input1", 36, 1),
    INPUT2(IndicatorType.INPUT2, "Input2", 36, 2),
    AUTO_I(IndicatorType.AUTO_I, "Auto_i", 36, 3),
    MAPSEL0(IndicatorType.MAPSEL0, "Mapsel0", 36, 4),
    REFPRS_I(IndicatorType.REFPRS_I, "Refprs_i", 36, 5),
    ALTRN_I(IndicatorType.ALTRN_I, "Altrn_i", 36, 6),

    ;

    val mask = 1 shl bit
    val eventBit = 1 shl type.ordinal

    fun isActive(record: ByteBuffer): Boolean {
        val word = if (byteOffset == OUTPUT_BYTE) record.get(byteOffset).toInt()
        else record.getShort(byteOffset).toInt()
        return word and mask != 0
    }

    companion object {
        const val OUTPUT_BYTE = 188
    }
}

internal class LogCursor(file: File, private val limit: Long, offset: Long) : Closeable {
    private val input = BufferedInputStream(file.inputStream().apply { channel.position(offset) })
    private val bytes = ByteArray(4096)
    private val binary = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    var position = offset
        private set

    fun readLine(): String? {
        var size = 0
        while (position < limit) {
            val value = input.read()
            if (value == -1) throw LogReadException(LogReadFailure.Unavailable)
            position++
            if (value == '\n'.code) {
                if (size > 0 && bytes[size - 1] == '\r'.code.toByte()) size--
                return String(bytes, 0, size, Charsets.UTF_8)
            }
            if (size == bytes.size) throw LogReadException(LogReadFailure.Damaged)
            bytes[size++] = value.toByte()
        }
        return null
    }

    fun readBinary(size: Int): ByteBuffer? {
        if (limit - position < size) return null
        var read = 0
        while (read < size) {
            val count = input.read(bytes, read, size - read)
            if (count == -1) throw LogReadException(LogReadFailure.Unavailable)
            read += count
        }
        position += size
        return binary
    }

    override fun close() = input.close()
}
