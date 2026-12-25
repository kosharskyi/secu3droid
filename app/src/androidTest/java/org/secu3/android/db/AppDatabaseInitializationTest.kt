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
package org.secu3.android.db

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.secu3.android.db.models.GaugeState
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.models.sensors.IndicatorType
import java.util.UUID

class AppDatabaseInitializationTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun firstOpenSeedsDefaultGaugeAndIndicatorOrder() = withDatabase { database ->
        runBlocking {
            val gauges = database.gaugeStateDao().getAllOrderByIdx()
            assertEquals(
                listOf(GaugeType.RPM, GaugeType.MAP, GaugeType.VOLTAGE, GaugeType.TEMPERATURE),
                gauges.map { it.gaugeType },
            )
            assertEquals(listOf(0, 1, 2, 3), gauges.map { it.idx })
            assertEquals(listOf(false, false, false, false), gauges.map { it.isNumericView })
            assertTrue(gauges.none { it.isChart })
            database.gaugeStateDao().insert(GaugeState(gaugeType = GaugeType.RPM, idx = 4, isChart = true))
            assertTrue(database.gaugeStateDao().getChartByGaugeType(GaugeType.RPM)?.isChart == true)

            val indicators = database.indicatorStateDao().getAllOrderByIdx()
            assertEquals(
                listOf(
                    IndicatorType.GAS_VALVE,
                    IndicatorType.THROTTLE,
                    IndicatorType.FI_FUEL,
                    IndicatorType.POWER_VALVE,
                    IndicatorType.STARTER_BLOCKING,
                    IndicatorType.AE,
                    IndicatorType.COOLING_FAN,
                    IndicatorType.CHECK_ENGINE,
                    IndicatorType.REV_LIM_FUEL_CUT,
                    IndicatorType.FLOOD_CLEAR_MODE,
                ),
                indicators.map { it.indicatorType },
            )
            assertEquals((0..9).toList(), indicators.map { it.idx })
        }
    }

    @Test
    fun migrationAndReorderingKeepIndependentCardNames() = withDatabaseFile { name ->
        withOpenedDatabase(openDatabase(name)) { database ->
            runBlocking {
                val repository = SensorConfigurationRepository(database)
                repository.addChart(GaugeType.RPM)
                val cards = database.gaugeStateDao().getAllOrderByIdx()
                val indicators = database.indicatorStateDao().getAllOrderByIdx()
                assertTrue(cards.all { it.customName == null })
                assertTrue(indicators.all { it.customName == null })
                repository.renameGauge(cards.first().id, "  Engine  ")
                repository.renameGauge(cards.last().id, "History")
                repository.renameIndicator(indicators.first().id, "Gas")
                repository.setNumericView(cards.first().id, true)
                repository.reorderGauges(cards.reversed().mapIndexed { idx, card -> card.copy(idx = idx) })
                repository.reorderIndicators(indicators.reversed().mapIndexed { idx, card -> card.copy(idx = idx) })
            }
        }
        withOpenedDatabase(openDatabase(name)) { database ->
            runBlocking {
                val cards = database.gaugeStateDao().getAllOrderByIdx()
                assertEquals("History", cards.first().customName)
                assertTrue(cards.first().isChart)
                assertEquals("Engine", cards.last().customName)
                assertTrue(cards.last().isNumericView)
                val indicator = database.indicatorStateDao().getAllOrderByIdx().last()
                assertEquals("Gas", indicator.customName)
                val repository = SensorConfigurationRepository(database)
                repository.renameGauge(cards.last().id, "  ")
                assertEquals(null, database.gaugeStateDao().getByGaugeType(GaugeType.RPM)?.customName)
                repository.deleteIndicator(indicator.indicatorType)
                repository.addIndicator(indicator.indicatorType)
                assertEquals(null, database.indicatorStateDao().getByIndicatorType(indicator.indicatorType)?.customName)
            }
        }
    }

    @Test
    fun reopeningKeepsConfiguredRowsWithoutReinsertingDefaults() = withDatabaseFile { name ->
        withOpenedDatabase(openDatabase(name)) { database ->
            runBlocking {
                database.gaugeStateDao().deleteGauge(GaugeType.MAP)
                database.gaugeStateDao().insert(GaugeState(
                    gaugeType = GaugeType.OIL_PRESSURE,
                    idx = 3,
                    isNumericView = true,
                ))
                database.gaugeStateDao().insert(GaugeState(
                    gaugeType = GaugeType.RPM,
                    idx = 4,
                    isChart = true,
                ))
                database.indicatorStateDao().deleteIndicator(IndicatorType.THROTTLE)
            }
        }

        withOpenedDatabase(openDatabase(name)) { database ->
            runBlocking {
                val gauges = database.gaugeStateDao().getAllGauges()
                assertEquals(
                    listOf(GaugeType.RPM, GaugeType.VOLTAGE, GaugeType.TEMPERATURE, GaugeType.OIL_PRESSURE),
                    gauges.map { it.gaugeType },
                )
                assertEquals(listOf(0, 1, 2, 3), gauges.map { it.idx })
                assertEquals(listOf(false, false, false, true), gauges.map { it.isNumericView })
                assertTrue(database.gaugeStateDao().getChartByGaugeType(GaugeType.RPM)?.isChart == true)
                assertFalse(database.gaugeStateDao().getByGaugeType(GaugeType.RPM)?.isChart ?: true)
                assertEquals(9, database.indicatorStateDao().getAll().size)
                assertEquals(null, database.indicatorStateDao().getByIndicatorType(IndicatorType.THROTTLE))
            }
        }
    }

    @Test
    fun reopeningAfterAllCardsAreDeletedKeepsTablesEmpty() = withDatabaseFile { name ->
        withOpenedDatabase(openDatabase(name)) { database ->
            runBlocking {
                database.gaugeStateDao().getAll().forEach(database.gaugeStateDao()::delete)
                database.indicatorStateDao().getAll().forEach(database.indicatorStateDao()::delete)
            }
        }

        withOpenedDatabase(openDatabase(name)) { database ->
            runBlocking {
                assertEquals(emptyList<Any>(), database.gaugeStateDao().getAll())
                assertEquals(emptyList<Any>(), database.indicatorStateDao().getAll())
            }
        }
    }

    @Test
    fun openingLegacyDatabaseDoesNotSeedIt() = withDatabaseFile { name ->
        withOpenedDatabase(Room.databaseBuilder(context, AppDatabase::class.java, name).build()) { legacyDatabase ->
            runBlocking {
                assertEquals(emptyList<Any>(), legacyDatabase.gaugeStateDao().getAll())
                assertEquals(emptyList<Any>(), legacyDatabase.indicatorStateDao().getAll())
            }
        }

        withOpenedDatabase(openDatabase(name)) { database ->
            runBlocking {
                assertEquals(emptyList<Any>(), database.gaugeStateDao().getAll())
                assertEquals(emptyList<Any>(), database.indicatorStateDao().getAll())
            }
        }
    }

    private fun openDatabase(name: String): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, name)
            .createFromAsset("database/secu3droid.db")
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3)
            .build()

    private fun withDatabase(block: (AppDatabase) -> Unit) = withDatabaseFile { name ->
        withOpenedDatabase(openDatabase(name), block)
    }

    private fun withOpenedDatabase(database: AppDatabase, block: (AppDatabase) -> Unit) {
        try {
            block(database)
        } finally {
            database.close()
        }
    }

    private fun withDatabaseFile(block: (String) -> Unit) {
        val name = "database-initialization-${UUID.randomUUID()}.db"
        try {
            block(name)
        } finally {
            context.deleteDatabase(name)
        }
    }
}
