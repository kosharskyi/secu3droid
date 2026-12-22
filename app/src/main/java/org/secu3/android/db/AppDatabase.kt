/*
 *    SecuDroid  - An open source, free manager for SECU-3 engine control unit
 *    Copyright (C) 2024 Vitalii O. Kosharskyi. Ukraine, Kyiv
 *
 *    SECU-3  - An open source, free engine control unit
 *    Copyright (C) 2007-2024 Alexey A. Shabelnikov. Ukraine, Kyiv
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

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import org.secu3.android.db.dao.GaugeStateDao
import org.secu3.android.db.dao.IndicatorStateDao
import org.secu3.android.db.models.GaugeState
import org.secu3.android.db.models.IndicatorState

@Database(entities = [GaugeState::class, IndicatorState::class], version = 3)
abstract class AppDatabase : RoomDatabase() {

    abstract fun gaugeStateDao(): GaugeStateDao

    abstract fun indicatorStateDao(): IndicatorStateDao

    companion object {
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE gauge_state ADD COLUMN custom_name TEXT")
                db.execSQL("ALTER TABLE indicator_state ADD COLUMN custom_name TEXT")
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("DROP INDEX IF EXISTS index_gauge_state_gauge_type")
                database.execSQL("ALTER TABLE gauge_state ADD COLUMN is_chart INTEGER NOT NULL DEFAULT 0")
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_gauge_state_gauge_type_is_chart " +
                        "ON gauge_state (gauge_type, is_chart)",
                )
            }
        }
    }

}
