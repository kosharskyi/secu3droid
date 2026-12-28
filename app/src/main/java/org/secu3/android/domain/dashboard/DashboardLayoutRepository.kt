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
package org.secu3.android.domain.dashboard

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.TypeAdapter
import com.google.gson.annotations.SerializedName
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.secu3.android.models.DashboardGaugeStyle
import org.secu3.android.models.sensors.GaugeType
import org.secu3.android.models.sensors.IndicatorType
import org.secu3.android.utils.prefs.UserPrefs
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

data class DashboardDesign(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String? = null,
)

@androidx.annotation.Keep
data class DashboardPages(
    val enabled: Boolean = false,
    val designIds: List<String> = emptyList(),
    val twoFingers: Boolean = true,
    val thresholdPercent: Int = 30,
    val hapticFeedback: Boolean = true,
    val showIndicator: Boolean = true,
    val cyclic: Boolean = false,
) {
    val available get() = enabled && designIds.size >= 2

    fun neighbor(current: String, next: Boolean): String? {
        if (!available) return null
        val index = designIds.indexOf(current)
        if (index < 0) return if (next) designIds.first() else designIds.last()
        val target = index + if (next) 1 else -1
        return designIds.getOrNull(target) ?: if (!cyclic) null else if (next) designIds.first() else designIds.last()
    }
}

data class DashboardDeck(
    val activeId: String,
    val pages: DashboardPages,
    val layouts: Map<String, DashboardLayout>,
    val names: Map<String, String?>,
) {
    val layout get() = layouts.getValue(activeId)
}

data class DashboardDesignCatalog(
    @SerializedName("designs") val designs: List<DashboardDesign>,
    @SerializedName("activeDesignId") val activeDesignId: String,
    @SerializedName("pages") private val pageSettings: DashboardPages? = null,
) {
    val pages get() = pageSettings ?: DashboardPages()

    fun withPages(value: DashboardPages) = copy(pageSettings = value.takeUnless { it == DashboardPages() })

    val activeDesign: DashboardDesign get() = designs.first { it.id == activeDesignId }
}

data class DashboardDesignPreview(
    val design: DashboardDesign,
    val layout: DashboardLayout?,
    val active: Boolean,
)

sealed interface DashboardDesignSource {
    data class Copy(val id: String) : DashboardDesignSource
}

@Singleton
class DashboardLayoutRepository @Inject constructor(
    @Named(UserPrefs.USER_PREFS_DATASTORE) private val store: DataStore<Preferences>,
    @param:ApplicationContext private val context: Context,
) {
    private val iconStorage = Mutex()
    private val defaultDesign = DashboardDesign(DEFAULT_DESIGN_ID)
    private val defaultCatalog = DashboardDesignCatalog(listOf(defaultDesign), DEFAULT_DESIGN_ID)
    private val defaultLayoutKey = stringPreferencesKey("dashboard_layout_v1")
    private val catalogKey = stringPreferencesKey("dashboard_designs_v1")
    private val gson: Gson = GsonBuilder()
        .registerTypeAdapter(GaugeType::class.java, EnumNameAdapter(enumValues<GaugeType>()))
        .registerTypeAdapter(IndicatorType::class.java, EnumNameAdapter(enumValues<IndicatorType>()))
        .registerTypeAdapter(DashboardGaugeStyle::class.java, EnumNameAdapter(enumValues<DashboardGaugeStyle>()))
        .create()

    val designCatalog = store.data.map(::readCatalog).distinctUntilChanged()

    val gallerySettings = store.data.map { preferences ->
        val catalog = readCatalog(preferences)
        catalog.pages to catalog.designs.map { design ->
            DashboardDesignPreview(design, readPreview(preferences, design.id), design.id == catalog.activeDesignId)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    val designGallery = gallerySettings.map { it.second }.distinctUntilChanged()

    val activeLayout = store.data.map { preferences ->
        val catalog = readCatalog(preferences)
        val active = catalog.activeDesignId
        val layouts = mutableMapOf(active to readLayout(preferences, active))
        val pages = catalog.pages
        if (pages.available) {
            for (id in pages.designIds) {
                if (id != active) readPreview(preferences, id)?.let { layouts[id] = it }
            }
        }
        val readable = pages.copy(designIds = pages.designIds.filter { it in layouts })
        if (!readable.available) layouts.keys.retainAll(setOf(active))
        DashboardDeck(active, readable, layouts, catalog.designs.associate { it.id to it.name })
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    suspend fun savePages(pages: DashboardPages) {
        store.edit { preferences ->
            val catalog = readCatalog(preferences)
            val ids = pages.designIds
            if (ids.distinct() != ids || pages.thresholdPercent !in listOf(20, 30, 40)) {
                throw IOException("Invalid dashboard pages")
            }
            for (id in ids) {
                requireDesign(catalog, id)
                readLayout(preferences, id)
            }
            preferences[catalogKey] = gson.toJson(catalog.withPages(pages))
        }
    }

    fun isValidDesignName(name: String) = name.isNotBlank()

    suspend fun createDesign(name: String, source: DashboardDesignSource = DashboardTemplate.Classic) {
        require(isValidDesignName(name))
        addDesign(name) { preferences, catalog ->
            when (source) {
                is DashboardTemplate -> source.layout()
                is DashboardDesignSource.Copy -> {
                    requireDesign(catalog, source.id)
                    readLayout(preferences, source.id)
                }
            }
        }
    }

    private suspend fun addDesign(name: String, resolve: (Preferences, DashboardDesignCatalog) -> DashboardLayout) {
        val design = DashboardDesign(UUID.randomUUID().toString(), name.trim())
        store.edit { preferences ->
            val catalog = readCatalog(preferences)
            preferences[layoutKey(design.id)] = gson.toJson(resolve(preferences, catalog))
            preferences[catalogKey] = gson.toJson(catalog.copy(designs = catalog.designs + design))
        }
    }

    suspend fun renameDesign(id: String, name: String) {
        require(isValidDesignName(name))
        store.edit { preferences ->
            val catalog = readCatalog(preferences)
            requireDesign(catalog, id)
            val designs = catalog.designs.map { if (it.id == id) it.copy(name = name.trim()) else it }
            preferences[catalogKey] = gson.toJson(catalog.copy(designs = designs))
        }
    }

    suspend fun selectDesign(id: String, fromPage: String? = null) {
        store.edit { preferences ->
            val catalog = readCatalog(preferences)
            requireDesign(catalog, id)
            if (fromPage != null && (catalog.activeDesignId != fromPage || !catalog.pages.available ||
                    id !in catalog.pages.designIds)) throw IOException("Dashboard pages changed")
            if (catalog.activeDesignId != id) {
                readLayout(preferences, id)
                preferences[catalogKey] = gson.toJson(catalog.copy(activeDesignId = id))
            }
        }
    }

    suspend fun deleteDesign(id: String) = iconStorage.withLock {
        val snapshot = store.edit { preferences ->
            val catalog = readCatalog(preferences)
            requireDesign(catalog, id)
            if (catalog.designs.size == 1) throw IOException("Cannot delete the last dashboard design")
            val remaining = catalog.designs.filterNot { it.id == id }
            val pages = catalog.pages
            val index = pages.designIds.indexOf(id)
            val activeId = if (catalog.activeDesignId == id) {
                val preferred = if (pages.enabled) {
                    pages.designIds.drop(index + 1) + pages.designIds.take(index.coerceAtLeast(0)).asReversed()
                } else emptyList()
                (preferred + remaining.map { it.id }).distinct().firstOrNull { readPreview(preferences, it) != null }
                    ?: throw IOException("No readable replacement dashboard design")
            } else catalog.activeDesignId
            val updated = catalog.copy(designs = remaining, activeDesignId = activeId)
            preferences[catalogKey] = gson.toJson(updated.withPages(pages.copy(designIds = pages.designIds - id)))
            preferences.remove(layoutKey(id))
        }
        pruneIcons(snapshot, readCatalog(snapshot))
    }

    suspend fun loadForEditing(id: String): DashboardLayout = iconStorage.withLock {
        val snapshot = store.data.first()
        val catalog = readCatalog(snapshot)
        requireDesign(catalog, id)
        readLayout(snapshot, id).also { pruneIcons(snapshot, catalog) }
    }

    suspend fun save(id: String, layout: DashboardLayout) = iconStorage.withLock {
        val json = withContext(Dispatchers.Default) {
            validate(layout)
            gson.toJson(layout)
        }
        val snapshot = store.edit { preferences ->
            requireDesign(readCatalog(preferences), id)
            preferences[layoutKey(id)] = json
        }
        pruneIcons(snapshot, readCatalog(snapshot))
    }

    private fun requireDesign(catalog: DashboardDesignCatalog, id: String) {
        if (catalog.designs.none { it.id == id }) throw IOException("Unknown dashboard design")
    }

    private fun layoutKey(id: String) =
        if (id == DEFAULT_DESIGN_ID) defaultLayoutKey else stringPreferencesKey("dashboard_layout_$id")

    private fun readCatalog(preferences: Preferences): DashboardDesignCatalog {
        val json = preferences[catalogKey] ?: return defaultCatalog
        return try {
            gson.fromJson(json, DashboardDesignCatalog::class.java).also { catalog ->
                val designs = catalog.designs
                require(designs.all {
                    it == defaultDesign || ((it.id == DEFAULT_DESIGN_ID || uuid.matches(it.id)) &&
                        isValidDesignName(requireNotNull(it.name)))
                })
                val ids = designs.map { it.id }.toSet()
                require(ids.size == designs.size && catalog.activeDesignId in ids)
                val pages = catalog.pages
                require(pages.thresholdPercent in listOf(20, 30, 40))
                require(pages.designIds.distinct() == pages.designIds && ids.containsAll(pages.designIds))
            }
        } catch (failure: RuntimeException) {
            throw IOException("Invalid dashboard design catalog", failure)
        }
    }

    private fun readPreview(preferences: Preferences, id: String): DashboardLayout? = try {
        readLayout(preferences, id)
    } catch (_: InvalidDashboardLayout) {
        null
    }

    private fun readLayout(preferences: Preferences, id: String): DashboardLayout {
        preferences[layoutKey(id)]?.let { return decode(it) }
        if (id != DEFAULT_DESIGN_ID) {
            throw InvalidDashboardLayout(IllegalArgumentException("Missing dashboard layout"))
        }
        return DashboardLayout.factory()
    }

    internal fun decode(json: String): DashboardLayout = try {
        val layout = gson.fromJson(json, DashboardLayout::class.java)
        // Gson skips DashboardElement's constructor for older documents. Explicit zero must survive reload.
        layout.copy(elements = layout.elements.map { element ->
            if (element.averageMillis != null) element else element.copy(
                averageMillis = if (element.numeric && element.gauge == GaugeType.FUEL_LEVEL)
                    layout.fuelAverageSeconds * 1000 else 0,
            )
        }).also(::validate)
    } catch (failure: RuntimeException) {
        throw InvalidDashboardLayout(failure)
    }

    private fun validate(layout: DashboardLayout) {
        require(layout.fuelAverageSeconds in DashboardLayout.FUEL_AVERAGE_SECONDS)
        val elements = layout.elements.associateBy { it.id }
        require(elements.size == layout.elements.size)
        for (element in elements.values) {
            require(element.id.isNotEmpty() && element.bounds.isValid())
            require(listOf(element.fontSize, element.labelFontSize, element.unitFontSize).all { it in 4f..200f })
            require(element.corner in 0f..100f && element.padding in 0f..100f)
            require(element.kind in DashboardKind.entries && element.gaugeStyle in DashboardGaugeStyle.entries)
            require(!element.trip || element.gauge == GaugeType.DISTANCE ||
                element.gauge == GaugeType.CONSUMED_FUEL || element.gauge == GaugeType.FUEL_CONSUMPTION)
            require(element.icon in DashboardIcon.entries && element.alignment in DashboardAlignment.entries)
            if (element.kind == DashboardKind.Bar) {
                element.barSegments?.let { require(it in 3..100) }
                element.barThickness?.let { require(it in 10..100) }
            } else {
                require(element.barVertical == null && element.barReversed == null && element.barStyle == null &&
                    element.barSegments == null && element.barThickness == null && element.barShowTicks == null &&
                    element.barShowMarker == null && element.barShowValue == null && element.barFromZero == null &&
                    element.barColorZones == null)
            }
            element.numberStyle?.let { style ->
                require(element.numeric)
                style.minimumDigits?.let { require(it in 1..8) }
                style.letterSpacing?.let { require(it in -10..30) }
                style.ghostOpacity?.let { require(it in 0..40) }
            }
            element.sparkline?.let { spark ->
                require(element.kind == DashboardKind.Value && element.gauge != null)
                require(spark.style in SparklineStyle.entries && spark.placement in SparklinePlacement.entries)
                require(spark.scale in SparklineScale.entries && spark.historySeconds in DashboardSparkline.PERIODS)
                require(if (spark.scale == SparklineScale.Custom) spark.range?.isValid() == true else spark.range == null)
                require(spark.heightPercent in 15..60 && spark.opacity in 5..100 && spark.lineWidth in .5f..4f)
                spark.color?.let { require(it in 0..0xffffffffL) }
            }
            element.peakHold?.let { peak ->
                require(element.kind == DashboardKind.Bar || element.kind == DashboardKind.Dial)
                require(element.gauge != null && peak.mode in DashboardPeakMode.entries)
                require(peak.holdSeconds in DashboardPeakHold.DURATIONS)
                peak.maximumColor?.let { require(it in 0..0xffffffffL) }
                peak.minimumColor?.let { require(it in 0..0xffffffffL) }
            }
            element.iconRotation?.let { require(element.kind == DashboardKind.Icon && it in DashboardElement.ICON_ROTATIONS) }
            require(element.text.length <= 300)
            require(element.averageMillis == 0 || (element.numeric && element.source != null &&
                element.averageMillis in DashboardElement.AVERAGE_MILLIS))
            element.roundingStep?.let { require(element.numeric && element.source != null && it in DashboardElement.ROUNDING_STEPS) }
            element.decimalPlaces?.let { require(element.numeric && it in DashboardElement.DECIMAL_PLACES) }
            element.speedThresholdKmh?.let { require(it in DashboardElement.SPEED_THRESHOLD_RANGE) }
            element.fuelReserveLitres?.let { require(it in DashboardElement.FUEL_RESERVE_RANGE) }
            element.scaleRange?.let { require(element.hasScale && element.gauge != null && it.isValid()) }
            element.limits?.let { require(element.numeric && element.gauge != null && it.isValid()) }
            require(element.customIcon == null || uuid.matches(element.customIcon))
            require(element.parentId == null ||
                (element.kind != DashboardKind.Group && elements[element.parentId]?.kind == DashboardKind.Group))
            for (condition in DashboardCondition.entries) requireNotNull(element.appearance(condition))
        }
    }

    private suspend fun pruneIcons(snapshot: Preferences, catalog: DashboardDesignCatalog) = withContext(Dispatchers.IO) {
        val retained = mutableSetOf<String>()
        for (design in catalog.designs) {
            val layout = try {
                readLayout(snapshot, design.id)
            } catch (_: InvalidDashboardLayout) {
                return@withContext
            }
            layout.elements.mapNotNullTo(retained) { it.customIcon }
        }
        File(context.filesDir, ICON_DIRECTORY).listFiles()?.forEach { file ->
            if (file.extension == "png" && uuid.matches(file.nameWithoutExtension) && file.nameWithoutExtension !in retained) {
                file.delete()
            }
        }
    }

    suspend fun importIcon(uri: Uri): String = iconStorage.withLock {
        withContext(Dispatchers.IO) { copyIcon(uri) }
    }

    private fun copyIcon(uri: Uri): String {
        val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = stream.read(buffer)
                if (count == -1) break
                if (output.size() + count > MAX_PNG) throw IOException("PNG exceeds 2 MiB")
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        } ?: throw IOException("Image unavailable")
        validateIcon(bytes)
        checkCapacity(bytes.size)
        return storeIcon(bytes)
    }

    internal fun validateIcon(bytes: ByteArray) {
        require(bytes.size <= MAX_PNG)
        val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, info)
        if (info.outMimeType != "image/png" || info.outWidth !in 1..1024 || info.outHeight !in 1..1024) {
            throw IOException("Expected PNG up to 1024×1024")
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IOException("Invalid PNG")
        decoded.recycle()
    }

    private fun checkCapacity(required: Int) {
        val directory = File(context.filesDir, ICON_DIRECTORY)
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
            throw IOException("Could not create icon directory")
        }
        val size = directory.listFiles()?.sumOf { it.length() } ?: 0L
        if (size + required > MAX_ICONS) throw IOException("Dashboard icon storage is full")
    }

    private fun storeIcon(bytes: ByteArray): String {
        val directory = File(context.filesDir, ICON_DIRECTORY)
        val id = UUID.randomUUID().toString()
        val file = File(directory, "$id.png")
        try {
            file.writeBytes(bytes)
        } catch (failure: IOException) {
            file.delete()
            throw failure
        }
        return id
    }

    internal suspend fun exportSnapshot(id: String, defaultName: String): DashboardDesignArchive.Design =
        iconStorage.withLock {
            val snapshot = store.data.first()
            val design = readCatalog(snapshot).designs.firstOrNull { it.id == id } ?: throw IOException("Missing design")
            val layout = readLayout(snapshot, id)
            val icons = layout.elements.mapNotNull { it.customIcon }.distinct().associateWith { key ->
                val file = File(context.filesDir, "$ICON_DIRECTORY/$key.png")
                if (file.length() > MAX_PNG) throw IOException("Oversized icon")
                file.readBytes().also(::validateIcon)
            }
            DashboardDesignArchive.Design(design.name ?: defaultName, layout, icons)
        }

    internal suspend fun importDesign(name: String, design: DashboardDesignArchive.Design) {
        require(isValidDesignName(name))
        iconStorage.withLock {
            // Cancellation between the DataStore commit and cleanup must never delete committed icons.
            withContext(Dispatchers.IO + NonCancellable) {
                if (design.icons.isNotEmpty()) checkCapacity(design.icons.values.sumOf { it.size })
                val ids = mutableMapOf<String, String>()
                try {
                    design.icons.forEach { (key, bytes) -> ids[key] = storeIcon(bytes) }
                    val layout = design.layout.copy(elements = design.layout.elements.map {
                        it.copy(customIcon = it.customIcon?.let(ids::getValue))
                    })
                    addDesign(name) { _, _ -> layout }
                } catch (failure: Exception) {
                    ids.values.forEach { File(context.filesDir, "$ICON_DIRECTORY/$it.png").delete() }
                    throw failure
                }
            }
        }
    }

    internal fun encodeLayout(layout: DashboardLayout) = gson.toJsonTree(layout)

    class InvalidDashboardLayout(cause: RuntimeException) : IOException("Invalid dashboard layout", cause)

    private class EnumNameAdapter<T : Enum<T>>(entries: Array<T>) : TypeAdapter<T?>() {
        private val values = entries.associateBy { it.name }
        override fun write(out: JsonWriter, value: T?) {
            out.value(value?.name)
        }

        override fun read(input: JsonReader): T? = if (input.peek() == JsonToken.NULL) {
            input.nextNull()
            null
        } else {
            val name = input.nextString()
            values[name] ?: throw IllegalArgumentException("Unknown dashboard value: $name")
        }
    }

    companion object {
        internal const val MAX_PNG = 2 * 1024 * 1024
        internal const val MAX_ICONS = 32 * 1024 * 1024
        const val ICON_DIRECTORY = "dashboard-icons"
        const val DEFAULT_DESIGN_ID = "default"
        private val uuid = Regex("[0-9a-f-]{36}")
    }
}
