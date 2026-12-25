package com.oddshot.camera.model

enum class LensType(val modeCode: Int) {
    NONE(0),
    FISHEYE(1),
    STARBURST(2),
    PRISM(3),
    ND_FILTER(4),
    SOFT_FOCUS(5)
}

enum class FlashGel(val label: String, val colorHex: Long) {
    NONE("Clear", 0xFFFFFFFF),
    WARM("Amber", 0xFFFFB347),
    COOL("Ice Blue", 0xFF72C8FF),
    MAGENTA("Rose", 0xFFFF6B9D),
    MINT("Mint", 0xFF6FFFE9),
    CRIMSON("Red", 0xFFFF4D4D)
}

/**
 * Dazz Cam-style clip-on optical accessories.
 */
data class LensAttachment(
    val id: String,
    val code: String,
    val name: String,
    val description: String,
    val type: LensType,
    val accentHex: Long
)

object LensAttachmentCatalog {
    val ALL: List<LensAttachment> = listOf(
        LensAttachment("none", "STD", "Standard", "Clean native optical lens", LensType.NONE, 0xFFB0B0B8),
        LensAttachment("fisheye", "FISH", "Fisheye", "Ultra-curved 180° barrel distortion", LensType.FISHEYE, 0xFFFF9F43),
        LensAttachment("star", "STAR", "Starburst", "Cross-diffraction specular sparkle", LensType.STARBURST, 0xFFFFD166),
        LensAttachment("prism", "PRSM", "Prism", "Tri-split dreamy optical refraction", LensType.PRISM, 0xFFA78BFA),
        LensAttachment("nd", "ND8", "ND Filter", "3-stop light cut & silky contrast", LensType.ND_FILTER, 0xFF57C4E5),
        LensAttachment("soft", "MIST", "Pro-Mist", "Halated soft highlight diffusion", LensType.SOFT_FOCUS, 0xFFFF85AD)
    )

    fun byId(id: String): LensAttachment = ALL.firstOrNull { it.id == id } ?: ALL.first()
}
