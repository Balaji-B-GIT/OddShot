package com.oddshot.camera.data

import android.content.Context
import android.content.SharedPreferences
import com.oddshot.camera.model.*
import com.oddshot.camera.util.MediaKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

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
        var next: AppPreferences? = null
        _preferences.update { cur ->
            val u = transform(cur)
            next = u
            u
        }
        next?.let { savePreferences(it) }
    }

    fun nextRollFrameNumber(): Int {
        var assigned = 1
        updatePreferences { p ->
            assigned = p.rollFrameCounter.coerceIn(1, 36)
            val nextNum = if (assigned >= 36) 1 else assigned + 1
            p.copy(rollFrameCounter = nextNum)
        }
        return assigned
    }

    fun resetAllPreferences() {
        val fresh = AppPreferences(onboardingCompleted = true)
        _preferences.value = fresh
        savePreferences(fresh)
    }

    fun setActiveSkin(skin: CameraBodySkin) {
        _activeSkin.value = skin
        prefs.edit().putString(KEY_ACTIVE_SKIN, skin.toJson().toString()).apply()
    }

    fun saveCustomSkin(skin: CameraBodySkin) {
        // Never duplicate built-in studio presets into saved custom skins list
        if (CameraBodySkin.PRESETS.any { it.id == skin.id }) return
        var snapshot: List<CameraBodySkin> = emptyList()
        _savedSkins.update { cur ->
            val list = cur.toMutableList()
            val idx = list.indexOfFirst { it.id == skin.id }
            if (idx >= 0) list[idx] = skin else list.add(0, skin)
            snapshot = list
            list
        }
        persistSavedSkins(snapshot)
    }

    fun deleteCustomSkin(id: String) {
        var snapshot: List<CameraBodySkin> = emptyList()
        _savedSkins.update { cur ->
            val list = cur.filterNot { it.id == id }
            snapshot = list
            list
        }
        persistSavedSkins(snapshot)
    }

    private fun persistSavedSkins(list: List<CameraBodySkin>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY_SAVED_SKINS, arr.toString()).apply()
    }

    fun addLut(meta: LutMetadata) {
        var snapshot: List<LutMetadata> = emptyList()
        _luts.update { cur ->
            val list = cur.toMutableList()
            list.removeAll { it.id == meta.id }
            list.add(0, meta)
            snapshot = list
            list
        }
        persistLuts(snapshot)
    }

    fun removeLut(id: String) {
        val target = _luts.value.firstOrNull { it.id == id }
        target?.let { runCatching { File(it.filePath).delete() } }
        var snapshot: List<LutMetadata> = emptyList()
        _luts.update { cur ->
            val list = cur.filterNot { it.id == id }
            snapshot = list
            list
        }
        persistLuts(snapshot)
        if (_preferences.value.activeLutId == id) {
            updatePreferences { it.copy(activeLutId = null) }
        }
    }

    fun savePreset(name: String, recipe: EditRecipe) {
        val preset = NamedPreset(
            id = "preset_${System.currentTimeMillis()}",
            name = name.trim().ifBlank { "Untitled Preset" },
            recipe = recipe
        )
        var snapshot: List<NamedPreset> = emptyList()
        _presets.update { cur ->
            val list = listOf(preset) + cur
            snapshot = list
            list
        }
        persistPresets(snapshot)
    }

    fun deletePreset(id: String) {
        var snapshot: List<NamedPreset> = emptyList()
        _presets.update { cur ->
            val list = cur.filterNot { it.id == id }
            snapshot = list
            list
        }
        persistPresets(snapshot)
    }

    private fun persistPresets(list: List<NamedPreset>) {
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
        val key = MediaKey.canonical(uriString)
        val legacyKeys = MediaKey.variants(uriString).toSet()
        var snapshot: Set<String> = emptySet()
        _favoriteMediaUris.update { cur ->
            val set = cur.toMutableSet()
            if (legacyKeys.any { it in set }) {
                set.removeAll(legacyKeys)
            } else {
                set.add(key)
            }
            snapshot = set
            set
        }
        prefs.edit().putStringSet(KEY_FAV_MEDIA, snapshot).apply()
    }

    fun saveRecipeForMedia(mediaKey: String, recipe: EditRecipe) =
        putMedia("recipe_", mediaKey, recipe.toJson().toString())

    fun loadRecipeForMedia(mediaKey: String): EditRecipe? = runCatching {
        getMedia("recipe_", mediaKey)?.let { EditRecipe.fromJson(JSONObject(it)) }
    }.getOrNull()

    fun saveMediaCameraTag(mediaKey: String, cameraCode: String) = putMedia("camtag_", mediaKey, cameraCode)

    fun getMediaCameraTag(mediaKey: String): String? = getMedia("camtag_", mediaKey)

    fun saveOriginalPairUri(styledKey: String, originalUri: String) = putMedia("orig_", styledKey, originalUri)

    fun getOriginalPairUri(styledKey: String): String? = getMedia("orig_", styledKey)

    fun isOriginalReferencedElsewhere(origUri: String, excludingStyledKey: String): Boolean {
        val targetVariants = MediaKey.variants(origUri).toSet()
        val excludedKeys = MediaKey.variants(excludingStyledKey).map { "orig_$it" }.toSet()
        return prefs.all.any { (k, v) ->
            k.startsWith("orig_") && k !in excludedKeys && (v as? String) in targetVariants
        }
    }

    private fun putMedia(prefix: String, mediaKey: String, value: String) {
        prefs.edit().putString(prefix + MediaKey.canonical(mediaKey), value).apply()
    }

    private fun getMedia(prefix: String, mediaKey: String): String? =
        MediaKey.variants(mediaKey).firstNotNullOfOrNull { prefs.getString(prefix + it, null) }

    fun cleanupMediaMetadata(mediaKey: String) {
        val keys = MediaKey.variants(mediaKey)
        val editor = prefs.edit()
        keys.forEach { editor.remove("recipe_$it").remove("camtag_$it").remove("orig_$it") }
        editor.apply()
        val keySet = keys.toSet()
        var snapshot: Set<String> = emptySet()
        _favoriteMediaUris.update { cur ->
            val set = cur - keySet
            snapshot = set
            set
        }
        prefs.edit().putStringSet(KEY_FAV_MEDIA, snapshot).apply()
    }

    private fun savePreferences(p: AppPreferences) {
        val orderArr = JSONArray().apply { p.cameraOrder.forEach { put(it) } }
        val json = JSONObject().apply {
            put("onboardingCompleted", p.onboardingCompleted)
            put("saveOriginalPair", p.saveOriginalPair)
            put("processingMode", p.processingMode.name)
            put("hdrLevel", p.hdrLevel.name)
            put("jpegQuality", p.jpegQuality)
            put("soundEnabled", p.soundEnabled)
            put("hapticsEnabled", p.hapticsEnabled)
            put("volumeKeyShutter", p.volumeKeyShutter)
            put("stabilizationEnabled", p.stabilizationEnabled)
            put("gridType", p.gridType.name)
            put("showHorizonLevel", p.showHorizonLevel)
            put("showHistogram", p.showHistogram)
            put("showZebras", p.showZebras)
            put("showFocusPeaking", p.showFocusPeaking)
            put("peakingColor", p.peakingColor.name)
            put("zebraThreshold", p.zebraThreshold.toDouble())
            put("dateStampFormat", p.dateStampFormat.name)
            put("dateStampOverride", p.dateStampOverride)
            put("dateStampSource", p.dateStampSource.name)
            put("borderStyle", p.borderStyle.name)
            put("borderOverride", p.borderOverride)
            put("dustScratchesEnabled", p.dustScratchesEnabled)
            put("randomLightLeak", p.randomLightLeak)
            put("removeGrain", p.removeGrain)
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
            put("rollFrameCounter", p.rollFrameCounter)
            put("cameraOrder", orderArr)
            put("proModeEnabled", p.proModeEnabled)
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
            ?: setOf("super_raw", "cpm35", "fxn_r", "portra_400", "gold_200", "ccd_r", "inst_sq")
        val hidden = prefs.getStringSet(KEY_HIDDEN_CAMS, null) ?: emptySet()
        val orderArr = j.optJSONArray("cameraOrder")
        val orderList = if (orderArr != null) {
            List(orderArr.length()) { orderArr.optString(it) }.filter { it.isNotEmpty() }
        } else emptyList()
        AppPreferences(
            onboardingCompleted = j.optBoolean("onboardingCompleted", false),
            saveOriginalPair = j.optBoolean("saveOriginalPair", false),
            processingMode = enumOr(j.optString("processingMode"), ProcessingMode.SUPER_RAW),
            hdrLevel = enumOr(j.optString("hdrLevel"), HdrLevel.LOW),
            jpegQuality = j.optInt("jpegQuality", 94).coerceIn(75, 100),
            soundEnabled = j.optBoolean("soundEnabled", true),
            hapticsEnabled = j.optBoolean("hapticsEnabled", true),
            volumeKeyShutter = j.optBoolean("volumeKeyShutter", true),
            stabilizationEnabled = j.optBoolean("stabilizationEnabled", true),
            gridType = enumOr(j.optString("gridType"), GridType.THIRDS),
            showHorizonLevel = j.optBoolean("showHorizonLevel", true),
            showHistogram = j.optBoolean("showHistogram", false),
            showZebras = j.optBoolean("showZebras", false),
            showFocusPeaking = j.optBoolean("showFocusPeaking", true),
            peakingColor = enumOr(j.optString("peakingColor"), PeakingColor.AMBER),
            zebraThreshold = j.optDouble("zebraThreshold", 0.92).toFloat(),
            dateStampFormat = enumOr(j.optString("dateStampFormat"), DateStampFormat.OFF),
            dateStampOverride = j.optBoolean("dateStampOverride", false),
            dateStampSource = enumOr(j.optString("dateStampSource"), DateStampSource.CAPTURE_TIME),
            borderStyle = enumOr(j.optString("borderStyle"), BorderStyle.NONE),
            borderOverride = j.optBoolean("borderOverride", false),
            dustScratchesEnabled = j.optBoolean("dustScratchesEnabled", false),
            randomLightLeak = j.optBoolean("randomLightLeak", false),
            removeGrain = j.optBoolean("removeGrain", false),
            mirrorFrontCamera = j.optBoolean("mirrorFrontCamera", true),
            primaryDialAssignment = enumOr(j.optString("primaryDialAssignment"), DialAssignment.STYLE),
            shutterWheelAssignment = enumOr(j.optString("shutterWheelAssignment"), DialAssignment.EV),
            favoriteCameraIds = favs.toSet(),
            hiddenCameraIds = hidden.toSet(),
            cameraOrder = orderList,
            // Camcorders are gone from this photo-only build
            activeCameraId = j.optString("activeCameraId", "cpm35")
                .takeUnless { FilmCameraCatalog.byId(it).isVideoCamera } ?: "cpm35",
            activeProfileId = j.optString("activeProfileId", ""),
            activeLensId = j.optString("activeLensId", "none"),
            activeFlashGel = enumOr(j.optString("activeFlashGel"), FlashGel.NONE),
            activeLutId = j.optString("activeLutId", "").ifEmpty { null },
            lutIntensity = j.optDouble("lutIntensity", 1.0).toFloat(),
            filmIntensity = j.optDouble("filmIntensity", 1.0).toFloat(),
            aspectRatio = enumOr(j.optString("aspectRatio"), AspectRatio.RATIO_4_3),
            flashMode = enumOr(j.optString("flashMode"), FlashMode.OFF),
            selfTimer = enumOr(j.optString("selfTimer"), SelfTimer.OFF),
            rollFrameCounter = j.optInt("rollFrameCounter", 1).coerceIn(1, 36),
            proModeEnabled = j.optBoolean("proModeEnabled", false)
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
            .filter { s -> CameraBodySkin.PRESETS.none { it.id == s.id } }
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
        }.filter { File(it.filePath).exists() }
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
