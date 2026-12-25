package com.oddshot.camera.model

import android.util.Base64
import org.json.JSONObject

enum class SurfaceFinish(val label: String) {
    MATTE("Matte"),
    LEATHER("Leather"),
    ANODIZED("Anodized"),
    GLOSS("Gloss")
}

enum class CustomizablePart(val label: String) {
    BODY("Body"),
    TOP_PLATE("Top Plate"),
    DIALS("Dials"),
    SHUTTER("Shutter"),
    LENS_RING("Lens Ring"),
    GRIP("Grip"),
    ACCENT("Accent"),
    FINISH("Finish")
}

/**
 * Full (Not Boring) Camera-inspired colorway skin.
 * Colors are stored as ARGB Longs (e.g., 0xFF1A1A1E) for clean Compose + JSON serialization.
 */
data class CameraBodySkin(
    val id: String,
    val name: String,
    val subtitle: String,
    val bodyColor: Long,
    val topPlateColor: Long,
    val dialColor: Long,
    val shutterColor: Long,
    val lensRingColor: Long,
    val gripColor: Long,
    val accentColor: Long,
    val textColor: Long,
    val lcdBgColor: Long,
    val lcdTextColor: Long,
    val finish: SurfaceFinish = SurfaceFinish.MATTE
) {
    fun colorFor(part: CustomizablePart): Long = when (part) {
        CustomizablePart.BODY -> bodyColor
        CustomizablePart.TOP_PLATE -> topPlateColor
        CustomizablePart.DIALS -> dialColor
        CustomizablePart.SHUTTER -> shutterColor
        CustomizablePart.LENS_RING -> lensRingColor
        CustomizablePart.GRIP -> gripColor
        CustomizablePart.ACCENT -> accentColor
        CustomizablePart.FINISH -> bodyColor
    }

    fun withColor(part: CustomizablePart, color: Long): CameraBodySkin = when (part) {
        CustomizablePart.BODY -> copy(bodyColor = color)
        CustomizablePart.TOP_PLATE -> copy(topPlateColor = color)
        CustomizablePart.DIALS -> copy(dialColor = color)
        CustomizablePart.SHUTTER -> copy(shutterColor = color)
        CustomizablePart.LENS_RING -> copy(lensRingColor = color)
        CustomizablePart.GRIP -> copy(gripColor = color)
        CustomizablePart.ACCENT -> copy(accentColor = color)
        CustomizablePart.FINISH -> this
    }

    fun toShareCode(): String {
        val json = JSONObject().apply {
            put("v", 1)
            put("n", name)
            put("b", bodyColor)
            put("tp", topPlateColor)
            put("d", dialColor)
            put("s", shutterColor)
            put("lr", lensRingColor)
            put("g", gripColor)
            put("a", accentColor)
            put("t", textColor)
            put("lb", lcdBgColor)
            put("lt", lcdTextColor)
            put("f", finish.name)
        }
        val encoded = Base64.encodeToString(
            json.toString().toByteArray(Charsets.UTF_8),
            Base64.NO_WRAP or Base64.URL_SAFE
        )
        return "ODDSHOT:$encoded"
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("subtitle", subtitle)
        put("bodyColor", bodyColor)
        put("topPlateColor", topPlateColor)
        put("dialColor", dialColor)
        put("shutterColor", shutterColor)
        put("lensRingColor", lensRingColor)
        put("gripColor", gripColor)
        put("accentColor", accentColor)
        put("textColor", textColor)
        put("lcdBgColor", lcdBgColor)
        put("lcdTextColor", lcdTextColor)
        put("finish", finish.name)
    }

    companion object {
        fun fromJson(json: JSONObject): CameraBodySkin = CameraBodySkin(
            id = json.optString("id", "custom_${System.currentTimeMillis()}"),
            name = json.optString("name", "Custom"),
            subtitle = json.optString("subtitle", "Custom Colorway"),
            bodyColor = json.optLong("bodyColor", 0xFF17161B),
            topPlateColor = json.optLong("topPlateColor", 0xFF24222A),
            dialColor = json.optLong("dialColor", 0xFF8C62F5),
            shutterColor = json.optLong("shutterColor", 0xFFFF5A36),
            lensRingColor = json.optLong("lensRingColor", 0xFF3E3D47),
            gripColor = json.optLong("gripColor", 0xFF100F13),
            accentColor = json.optLong("accentColor", 0xFFFF9A3D),
            textColor = json.optLong("textColor", 0xFFF4F3EF),
            lcdBgColor = json.optLong("lcdBgColor", 0xFF0A0C0E),
            lcdTextColor = json.optLong("lcdTextColor", 0xFFFFC857),
            finish = runCatching {
                SurfaceFinish.valueOf(json.optString("finish", SurfaceFinish.MATTE.name))
            }.getOrDefault(SurfaceFinish.MATTE)
        )

        fun fromShareCode(code: String): CameraBodySkin? = runCatching {
            val trimmed = code.trim()
            val payload = if (trimmed.startsWith("ODDSHOT:")) trimmed.removePrefix("ODDSHOT:") else trimmed
            val decoded = String(
                Base64.decode(payload, Base64.NO_WRAP or Base64.URL_SAFE),
                Charsets.UTF_8
            )
            val json = JSONObject(decoded)
            fun opaque(v: Long): Long = (v and 0x00FFFFFFL) or 0xFF000000L
            CameraBodySkin(
                id = "shared_${System.currentTimeMillis()}",
                name = json.optString("n", "Shared Skin").take(24).ifBlank { "Shared Skin" },
                subtitle = "Imported Code",
                bodyColor = opaque(json.getLong("b")),
                topPlateColor = opaque(json.getLong("tp")),
                dialColor = opaque(json.getLong("d")),
                shutterColor = opaque(json.getLong("s")),
                lensRingColor = opaque(json.getLong("lr")),
                gripColor = opaque(json.getLong("g")),
                accentColor = opaque(json.getLong("a")),
                textColor = opaque(json.optLong("t", 0xFFF4F3EF)),
                lcdBgColor = opaque(json.optLong("lb", 0xFF0A0C0E)),
                lcdTextColor = opaque(json.optLong("lt", 0xFFFFC857)),
                finish = runCatching {
                    SurfaceFinish.valueOf(json.optString("f", SurfaceFinish.MATTE.name))
                }.getOrDefault(SurfaceFinish.MATTE)
            )
        }.getOrNull()

        val PRESETS: List<CameraBodySkin> = listOf(
            CameraBodySkin(
                id = "obsidian",
                name = "Obsidian",
                subtitle = "Classic Rangefinder",
                bodyColor = 0xFF151418,
                topPlateColor = 0xFF232229,
                dialColor = 0xFF7B5BF2,
                shutterColor = 0xFFFF5A36,
                lensRingColor = 0xFF45444E,
                gripColor = 0xFF0E0D11,
                accentColor = 0xFFFF9F43,
                textColor = 0xFFF4F3EE,
                lcdBgColor = 0xFF090B0C,
                lcdTextColor = 0xFFFFCA5A,
                finish = SurfaceFinish.MATTE
            ),
            CameraBodySkin(
                id = "retro_cream",
                name = "Retro Cream",
                subtitle = "Silver & Tan Edition",
                bodyColor = 0xFFECE6D8,
                topPlateColor = 0xFFD2CEC3,
                dialColor = 0xFFE3A232,
                shutterColor = 0xFFE04832,
                lensRingColor = 0xFFB8B3A7,
                gripColor = 0xFFC59B6D,
                accentColor = 0xFFE3A232,
                textColor = 0xFF1F1D19,
                lcdBgColor = 0xFF191A16,
                lcdTextColor = 0xFFF4C562,
                finish = SurfaceFinish.LEATHER
            ),
            CameraBodySkin(
                id = "saddle",
                name = "Saddle",
                subtitle = "Cognac Leatherette",
                bodyColor = 0xFF5A3724,
                topPlateColor = 0xFF2A2623,
                dialColor = 0xFFD39C54,
                shutterColor = 0xFFFF6B35,
                lensRingColor = 0xFF3E3B37,
                gripColor = 0xFF3F2518,
                accentColor = 0xFFE3B16B,
                textColor = 0xFFF7EFE6,
                lcdBgColor = 0xFF120E0B,
                lcdTextColor = 0xFFFFC56D,
                finish = SurfaceFinish.LEATHER
            ),
            CameraBodySkin(
                id = "persimmon",
                name = "Persimmon",
                subtitle = "Soft & Sweet Pop",
                bodyColor = 0xFFD95E3B,
                topPlateColor = 0xFF261E1D,
                dialColor = 0xFFF4B350,
                shutterColor = 0xFFF5F1E6,
                lensRingColor = 0xFF3F3331,
                gripColor = 0xFFB34729,
                accentColor = 0xFFFFD166,
                textColor = 0xFFFFF8F0,
                lcdBgColor = 0xFF150E0D,
                lcdTextColor = 0xFFFFCC66,
                finish = SurfaceFinish.MATTE
            ),
            CameraBodySkin(
                id = "cobalt",
                name = "Cobalt",
                subtitle = "Studio Electric Blue",
                bodyColor = 0xFF1F3B73,
                topPlateColor = 0xFF15264A,
                dialColor = 0xFF57C4E5,
                shutterColor = 0xFFFF4D6D,
                lensRingColor = 0xFF395999,
                gripColor = 0xFF122347,
                accentColor = 0xFF6AE3FF,
                textColor = 0xFFF2F6FF,
                lcdBgColor = 0xFF0A1120,
                lcdTextColor = 0xFF7BE8FF,
                finish = SurfaceFinish.ANODIZED
            ),
            CameraBodySkin(
                id = "mint_studio",
                name = "Mint Studio",
                subtitle = "Sage & Brass",
                bodyColor = 0xFF476A5C,
                topPlateColor = 0xFF24352F,
                dialColor = 0xFFD8B56C,
                shutterColor = 0xFFF26430,
                lensRingColor = 0xFF395249,
                gripColor = 0xFF2E473D,
                accentColor = 0xFF9EE4B8,
                textColor = 0xFFF2F7F4,
                lcdBgColor = 0xFF0B1410,
                lcdTextColor = 0xFFA2F2C0,
                finish = SurfaceFinish.ANODIZED
            ),
            CameraBodySkin(
                id = "titanium",
                name = "Titanium",
                subtitle = "Brushed Raw Alloy",
                bodyColor = 0xFFAFAFB7,
                topPlateColor = 0xFFCBCBD2,
                dialColor = 0xFF2A2A30,
                shutterColor = 0xFFE63946,
                lensRingColor = 0xFF707078,
                gripColor = 0xFF2C2C32,
                accentColor = 0xFFFF7043,
                textColor = 0xFF17171B,
                lcdBgColor = 0xFF111216,
                lcdTextColor = 0xFF8BE9FD,
                finish = SurfaceFinish.ANODIZED
            ),
            CameraBodySkin(
                id = "coral_pop",
                name = "Guava",
                subtitle = "Tropical & Tangy",
                bodyColor = 0xFF241A24,
                topPlateColor = 0xFF392338,
                dialColor = 0xFFFF6B9D,
                shutterColor = 0xFF00D9A3,
                lensRingColor = 0xFF563254,
                gripColor = 0xFF181118,
                accentColor = 0xFFFF85AD,
                textColor = 0xFFFFF5FA,
                lcdBgColor = 0xFF100B11,
                lcdTextColor = 0xFFFF9EC0,
                finish = SurfaceFinish.GLOSS
            ),
            CameraBodySkin(
                id = "opal",
                name = "Opal",
                subtitle = "Material of Inspiration",
                bodyColor = 0xFF2C2640,
                topPlateColor = 0xFF433863,
                dialColor = 0xFFA78BFA,
                shutterColor = 0xFFF472B6,
                lensRingColor = 0xFF5E5285,
                gripColor = 0xFF1E192E,
                accentColor = 0xFFC4B5FD,
                textColor = 0xFFF5F3FF,
                lcdBgColor = 0xFF0F0B1A,
                lcdTextColor = 0xFFD8B4FE,
                finish = SurfaceFinish.GLOSS
            ),
            CameraBodySkin(
                id = "karat",
                name = "Karat",
                subtitle = "Champagne & Noir",
                bodyColor = 0xFF141311,
                topPlateColor = 0xFF2B2418,
                dialColor = 0xFFD4AF37,
                shutterColor = 0xFFE5C158,
                lensRingColor = 0xFF8C7327,
                gripColor = 0xFF0C0B09,
                accentColor = 0xFFF3D472,
                textColor = 0xFFFFF8E7,
                lcdBgColor = 0xFF0D0B07,
                lcdTextColor = 0xFFF5D76E,
                finish = SurfaceFinish.ANODIZED
            )
        )

        val SWATCH_PALETTE: List<Long> = listOf(
            0xFF151418, 0xFF2A2930, 0xFF4A4852, 0xFF8B8B92, 0xFFD2CEC3, 0xFFECE6D8, 0xFFF5F1E6,
            0xFF5A3724, 0xFF8B5A2B, 0xFFC59B6D, 0xFFD95E3B, 0xFFFF5A36, 0xFFE04832, 0xFFE63946,
            0xFFFF9F43, 0xFFE3A232, 0xFFD4AF37, 0xFFF4D35E, 0xFF9EE4B8, 0xFF476A5C, 0xFF00D9A3,
            0xFF57C4E5, 0xFF1F3B73, 0xFF2563EB, 0xFF7B5BF2, 0xFFA78BFA, 0xFFFF6B9D, 0xFFF472B6
        )
    }
}
