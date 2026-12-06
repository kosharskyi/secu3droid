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
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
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

@Singleton
class DashboardLayoutRepository @Inject constructor(
    @Named(UserPrefs.USER_PREFS_DATASTORE) private val store: DataStore<Preferences>,
    private val prefs: UserPrefs,
    @param:ApplicationContext private val context: Context,
) {
    private val iconStorage = Mutex()
    private val key = stringPreferencesKey("dashboard_layout_v1")
    private val gson: Gson = GsonBuilder()
        .registerTypeAdapter(GaugeType::class.java, EnumNameAdapter(enumValues<GaugeType>()))
        .registerTypeAdapter(IndicatorType::class.java, EnumNameAdapter(enumValues<IndicatorType>()))
        .registerTypeAdapter(DashboardGaugeStyle::class.java, EnumNameAdapter(enumValues<DashboardGaugeStyle>()))
        .create()

    val layouts = store.data.map { preferences ->
        val json = preferences[key]
        if (json == null) {
            val legacy = prefs.readSettings(preferences)
            DashboardLayout.factory(legacy.dashboardLeftGauge, legacy.dashboardRightGauge, legacy.dashboardGaugeStyle)
        } else {
            decode(json)
        }
    }.distinctUntilChanged()

    suspend fun loadForEditing(): DashboardLayout = iconStorage.withLock {
        layouts.first().also { pruneIcons(it) }
    }

    suspend fun save(layout: DashboardLayout) = iconStorage.withLock {
        val json = withContext(Dispatchers.Default) {
            validate(layout)
            gson.toJson(layout)
        }
        store.edit { it[key] = json }
        pruneIcons(layout)
    }

    private fun decode(json: String): DashboardLayout = try {
        gson.fromJson(json, DashboardLayout::class.java).also(::validate)
    } catch (failure: RuntimeException) {
        throw InvalidDashboardLayout(failure)
    }

    private fun validate(layout: DashboardLayout) {
        val elements = layout.elements.associateBy { it.id }
        require(elements.size == layout.elements.size)
        for (element in elements.values) {
            require(element.id.isNotEmpty() && element.bounds.isValid())
            require(listOf(element.fontSize, element.labelFontSize, element.unitFontSize).all { it in 4f..200f })
            require(element.corner in 0f..100f && element.padding in 0f..100f)
            require(element.kind in DashboardKind.entries && element.gaugeStyle in DashboardGaugeStyle.entries)
            require(element.icon in DashboardIcon.entries && element.alignment in DashboardAlignment.entries)
            require(element.text.length <= 300)
            require(element.customIcon == null || iconId.matches(element.customIcon))
            require(element.parentId == null ||
                (element.kind != DashboardKind.Group && elements[element.parentId]?.kind == DashboardKind.Group))
            for (condition in DashboardCondition.entries) requireNotNull(element.appearance(condition))
        }
    }

    private suspend fun pruneIcons(layout: DashboardLayout) = withContext(Dispatchers.IO) {
        val retained = layout.elements.mapNotNull { it.customIcon }.toSet()
        File(context.filesDir, ICON_DIRECTORY).listFiles()?.forEach { file ->
            if (file.extension == "png" && iconId.matches(file.nameWithoutExtension) && file.nameWithoutExtension !in retained) {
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
                if (output.size() + count > 2 * 1024 * 1024) throw IOException("PNG exceeds 2 MiB")
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        } ?: throw IOException("Image unavailable")
        val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, info)
        if (info.outMimeType != "image/png" || info.outWidth !in 1..1024 || info.outHeight !in 1..1024) {
            throw IOException("Expected PNG up to 1024×1024")
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IOException("Invalid PNG")
        decoded.recycle()
        val id = UUID.randomUUID().toString()
        val directory = File(context.filesDir, ICON_DIRECTORY)
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
            throw IOException("Could not create icon directory")
        }
        val size = directory.listFiles()?.sumOf { it.length() } ?: 0L
        if (size + bytes.size > 32L * 1024 * 1024) throw IOException("Dashboard icon storage is full")
        val file = File(directory, "$id.png")
        try {
            file.writeBytes(bytes)
        } catch (failure: IOException) {
            file.delete()
            throw failure
        }
        return id
    }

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
        const val ICON_DIRECTORY = "dashboard-icons"
        private val iconId = Regex("[0-9a-f-]{36}")
    }
}
