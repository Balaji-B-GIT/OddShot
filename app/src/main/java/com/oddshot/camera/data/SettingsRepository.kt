package com.oddshot.camera.data

import android.content.Context
import android.content.SharedPreferences
import com.oddshot.camera.model.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("oddshot_settings", Context.MODE_PRIVATE)

    private val _preferences = MutableStateFlow(loadPreferences())
    val preferences: StateFlow<AppPreferences> = _preferences.asStateFlow()

    private val _activeSkin = MutableStateFlow(loadActiveSkin())
    val activeSkin: StateFlow<CameraBodySkin> = _activeSkin.asStateFlow()

    private val _savedSkins = MutableStateFlow(loadSavedSkins())
    val savedSkins: StateFlow<List<CameraBodySkin>> = _savedSkins.asStateFlow()

    private val _luts = MutableStateFlow(loadLuts())
    val luts: StateFlow<List<LutMetadata>> = _luts.asStateFlow()

    private val _presets = MutableStateFlow(loadPresets())
    val presets: StateFlow<List<NamedPreset>> = _presets.asStateFlow()

    private val _favoriteMediaUris = MutableStateFlow(loadFavoriteMedia())
    val favoriteMediaUris: StateFlow<Set<String>> = _favoriteMediaUris.asStateFlow()

    private val _copiedRecipe = MutableStateFlow<EditRecipe?>(null)
    val copiedRecipe: StateFlow<EditRecipe?> = _copiedRecipe.asStateFlow()

    fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
        val updated = transform(_preferences.value)
        _preferences.value = updated
        savePreferences(updated)
    }

    fun setActiveSkin(skin: CameraBodySkin) {
        _activeSkin.value = skin
        prefs.edit().putString(KEY_ACTIVE_SKIN, skin.toJson().toString()).apply()
    }

    fun saveCustomSkin(skin: CameraBodySkin) {
        val list = _savedSkins.value.toMutableList()
        val idx = list.indexOfFirst { it.id == skin.id }
        if (idx >= 0) list[idx] = skin else list.add(0, skin)
        _savedSkins.value = list
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY_SAVED_SKINS, arr.toString()).apply()
    }

    fun addLut(meta: LutMetadata) {
        val list = _luts.value.toMutableList()
        list.removeAll { it.id == meta.id }
        list.add(0, meta)
        _luts.value = list
        persistLuts(list)
    }

    fun removeLut(id: String) {
        val list = _luts.value.filterNot { it.id == id }
        _luts.value = list
        persistLuts(list)
        if (_preferences.value.activeLutId == id) {
            updatePreferences { it.copy(activeLutId = null) }
        }
    }

    fun savePreset(name: String, recipe: EditRecipe) {
        val preset = NamedPreset(
            id = "preset_${System.currentTimeMillis()}",
            name = name.ifBlank { "Untitled Preset" },
            recipe = recipe
        )
        val list = listOf(preset) + _presets.value
        _presets.value = list
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("recipe", p.recipe.toJson())
            })
        }
        prefs.edit().putString(KEY_PRESETS, arr.toString()).apply()
    }

    fun deletePreset(id: String) {
        val list = _presets.value.filterNot { it.id == id }
        _presets.value = list
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("recipe", p.recipe.toJson())
            })
        }
        prefs.edit().putString(KEY_PRESETS, arr.toString()).apply()
    }

    fun copyRecipe(recipe: EditRecipe) {
        _copiedRecipe.value = recipe
    }

    fun toggleFavoriteMedia(uriString: String) {
        val set = _favoriteMediaUris.value.toMutableSet()
        if (!set.add(uriString)) set.remove(uriString)
        _favoriteMediaUris.value = set
        prefs.edit().putStringSet(KEY_FAV_MEDIA, set).apply()
    }

    fun saveRecipeForMedia(mediaKey: String, recipe: EditRecipe) {
        prefs.edit().putString("recipe_$mediaKey", recipe.toJson().toString()).apply()
    }

    fun loadRecipeForMedia(mediaKey: String): EditRecipe? = runCatching {
        prefs.getString("recipe_$mediaKey", null)?.let { EditRecipe.fromJson(JSONObject(it)) }
    }.getOrNull()

    fun saveMediaCameraTag(mediaKey: String, cameraCode: String) {
        prefs.edit().putString("camtag_$mediaKey", cameraCode).apply()
    }

    fun getMediaCameraTag(mediaKey: String): String? = prefs.getString("camtag_$mediaKey", null)

    fun saveOriginalPairUri(styledKey: String, originalUri: String) {
        prefs.edit().putString("orig_$styledKey", originalUri).apply()
    }

    fun getOriginalPairUri(styledKey: String): String? = prefs.getString("orig_$styledKey", null)

    private fun savePreferences(p: AppPreferences) {
        val json = JSONObject().apply {
            put("onboardingCompleted", p.onboardingCompleted)
            put("saveOriginalPair", p.saveOriginalPair)
            put("processingMode", p.processingMode.name)
            put("hdrLevel", p.hdrLevel.name)
            put("soundEnabled", p.soundEnabled)
            put("hapticsEnabled", p.hapticsEnabled)
            put("volumeKeyShutter", p.volumeKeyShutter)
            put("gridType", p.gridType.name)
            put("showHorizonLevel", p.showHorizonLevel)
            put("showHistogram", p.showHistogram)
            put("showZebras", p.showZebras)
            put("showFocusPeaking", p.showFocusPeaking)
            put("peakingColor", p.peakingColor.name)
            put("zebraThreshold", p.zebraThreshold.toDouble())
            put("dateStampFormat", p.dateStampFormat.name)
            put("borderStyle", p.borderStyle.name)
            put("mirrorFrontCamera", p.mirrorFrontCamera)
            put("primaryDialAssignment", p.primaryDialAssignment.name)
            put("shutterWheelAssignment", p.shutterWheelAssignment.name)
            put("activeCameraId", p.activeCameraId)
            put("activeProfileId", p.activeProfileId)
            put("activeLensId", p.activeLensId)
            put("activeFlashGel", p.activeFlashGel.name)
            put("activeLutId", p.activeLutId ?: "")
            put("lutIntensity", p.lutIntensity.toDouble())
            put("filmIntensity", p.filmIntensity.toDouble())
            put("aspectRatio", p.aspectRatio.name)
            put("flashMode", p.flashMode.name)
            put("selfTimer", p.selfTimer.name)
            put("videoExposureLock", p.videoExposureLock)
        }
        prefs.edit()
            .putString(KEY_PREFS, json.toString())
            .putStringSet(KEY_FAV_CAMS, p.favoriteCameraIds)
            .putStringSet(KEY_HIDDEN_CAMS, p.hiddenCameraIds)
            .apply()
    }

    private fun loadPreferences(): AppPreferences = runCatching {
        val raw = prefs.getString(KEY_PREFS, null) ?: return AppPreferences()
        val j = JSONObject(raw)
        val favs = prefs.getStringSet(KEY_FAV_CAMS, null)
            ?: setOf("super_raw", "cpm35", "fxn_r", "ccd_r", "inst_sq")
        val hidden = prefs.getStringSet(KEY_HIDDEN_CAMS, null) ?: emptySet()
        AppPreferences(
            onboardingCompleted = j.optBoolean("onboardingCompleted", false),
            saveOriginalPair = j.optBoolean("saveOriginalPair", false),
            processingMode = enumOr(j.optString("processingMode"), ProcessingMode.SUPER_RAW),
            hdrLevel = enumOr(j.optString("hdrLevel"), HdrLevel.LOW),
            soundEnabled = j.optBoolean("soundEnabled", true),
            hapticsEnabled = j.optBoolean("hapticsEnabled", true),
            volumeKeyShutter = j.optBoolean("volumeKeyShutter", true),
            gridType = enumOr(j.optString("gridType"), GridType.THIRDS),
            showHorizonLevel = j.optBoolean("showHorizonLevel", true),
            showHistogram = j.optBoolean("showHistogram", false),
            showZebras = j.optBoolean("showZebras", false),
            showFocusPeaking = j.optBoolean("showFocusPeaking", true),
            peakingColor = enumOr(j.optString("peakingColor"), PeakingColor.AMBER),
            zebraThreshold = j.optDouble("zebraThreshold", 0.92).toFloat(),
            dateStampFormat = enumOr(j.optString("dateStampFormat"), DateStampFormat.OFF),
            borderStyle = enumOr(j.optString("borderStyle"), BorderStyle.NONE),
            mirrorFrontCamera = j.optBoolean("mirrorFrontCamera", true),
            primaryDialAssignment = enumOr(j.optString("primaryDialAssignment"), DialAssignment.STYLE),
            shutterWheelAssignment = enumOr(j.optString("shutterWheelAssignment"), DialAssignment.EV),
            favoriteCameraIds = favs.toSet(),
            hiddenCameraIds = hidden.toSet(),
            activeCameraId = j.optString("activeCameraId", "super_raw"),
            activeProfileId = j.optString("activeProfileId", ""),
            activeLensId = j.optString("activeLensId", "none"),
            activeFlashGel = enumOr(j.optString("activeFlashGel"), FlashGel.NONE),
            activeLutId = j.optString("activeLutId", "").ifEmpty { null },
            lutIntensity = j.optDouble("lutIntensity", 1.0).toFloat(),
            filmIntensity = j.optDouble("filmIntensity", 1.0).toFloat(),
            aspectRatio = enumOr(j.optString("aspectRatio"), AspectRatio.RATIO_4_3),
            flashMode = enumOr(j.optString("flashMode"), FlashMode.OFF),
            selfTimer = enumOr(j.optString("selfTimer"), SelfTimer.OFF),
            videoExposureLock = j.optBoolean("videoExposureLock", false)
        )
    }.getOrDefault(AppPreferences())

    private fun loadActiveSkin(): CameraBodySkin = runCatching {
        prefs.getString(KEY_ACTIVE_SKIN, null)?.let { CameraBodySkin.fromJson(JSONObject(it)) }
            ?: CameraBodySkin.PRESETS.first()
    }.getOrDefault(CameraBodySkin.PRESETS.first())

    private fun loadSavedSkins(): List<CameraBodySkin> = runCatching {
        val raw = prefs.getString(KEY_SAVED_SKINS, null) ?: return emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { CameraBodySkin.fromJson(arr.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun loadLuts(): List<LutMetadata> = runCatching {
        val raw = prefs.getString(KEY_LUTS, null) ?: return emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            LutMetadata(
                id = o.getString("id"),
                name = o.getString("name"),
                size = o.getInt("size"),
                filePath = o.getString("filePath")
            )
        }
    }.getOrDefault(emptyList())

    private fun persistLuts(list: List<LutMetadata>) {
        val arr = JSONArray()
        list.forEach { m ->
            arr.put(JSONObject().apply {
                put("id", m.id)
                put("name", m.name)
                put("size", m.size)
                put("filePath", m.filePath)
            })
        }
        prefs.edit().putString(KEY_LUTS, arr.toString()).apply()
    }

    private fun loadPresets(): List<NamedPreset> = runCatching {
        val raw = prefs.getString(KEY_PRESETS, null) ?: return emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            NamedPreset(
                id = o.getString("id"),
                name = o.getString("name"),
                recipe = EditRecipe.fromJson(o.getJSONObject("recipe"))
            )
        }
    }.getOrDefault(emptyList())

    private fun loadFavoriteMedia(): Set<String> =
        prefs.getStringSet(KEY_FAV_MEDIA, emptySet())?.toSet() ?: emptySet()

    private inline fun <reified T : Enum<T>> enumOr(name: String, default: T): T =
        runCatching { enumValueOf<T>(name) }.getOrDefault(default)

    companion object {
        private const val KEY_PREFS = "prefs_json"
        private const val KEY_ACTIVE_SKIN = "active_skin"
        private const val KEY_SAVED_SKINS = "saved_skins"
        private const val KEY_FAV_CAMS = "fav_cams"
        private const val KEY_HIDDEN_CAMS = "hidden_cams"
        private const val KEY_LUTS = "custom_luts"
        private const val KEY_PRESETS = "lab_presets"
        private const val KEY_FAV_MEDIA = "fav_media"
    }
}
