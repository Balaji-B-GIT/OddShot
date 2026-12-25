package com.oddshot.camera.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oddshot.camera.model.*
import com.oddshot.camera.ui.components.TactilePillButton
import com.oddshot.camera.ui.components.TactileSlider

@Composable
fun SettingsSheet(
    skin: CameraBodySkin,
    prefs: AppPreferences,
    onUpdatePrefs: ((AppPreferences) -> AppPreferences) -> Unit,
    onOpenCustomizer: () -> Unit,
    onClose: () -> Unit,
    onTick: () -> Unit
) {
    val accent = Color(skin.accentColor)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.84f)
            .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
            .background(Color(0xF8121117))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .navigationBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .width(42.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.25f))
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CAMERA SETTINGS",
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                fontWeight = FontWeight.Black,
                color = Color.White,
                letterSpacing = 1.6.sp
            )
            IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Rounded.Close, "Close", tint = Color.White.copy(alpha = 0.78f))
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(2.dp))

            // Processing Pipeline
            SectionLabel("IMAGE PROCESSING")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ProcessingMode.entries.forEach { mode ->
                    TactilePillButton(
                        text = mode.label.uppercase(),
                        active = prefs.processingMode == mode,
                        skin = skin,
                        onClick = { onUpdatePrefs { it.copy(processingMode = mode) }; onTick() },
                        height = 34.dp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Text(
                text = prefs.processingMode.subtitle,
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.55f)
            )

            // HDR Level
            SectionLabel("DYNAMIC RANGE (HDR)")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HdrLevel.entries.forEach { lvl ->
                    TactilePillButton(
                        text = lvl.label.uppercase(),
                        active = prefs.hdrLevel == lvl,
                        skin = skin,
                        onClick = { onUpdatePrefs { it.copy(hdrLevel = lvl) }; onTick() },
                        height = 32.dp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Dazz-style Save Original + Edited Pair
            SettingsToggleRow(
                title = "Save Original + Styled Pair",
                subtitle = "Keep a clean unstyled copy next to every film photo",
                checked = prefs.saveOriginalPair,
                accent = accent,
                onCheckedChange = { v -> onUpdatePrefs { it.copy(saveOriginalPair = v) }; onTick() }
            )

            // Assignable Hardware Controls
            SectionLabel("TOP DIAL ASSIGNMENT")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(DialAssignment.entries) { d ->
                    TactilePillButton(
                        text = d.label.uppercase(),
                        active = prefs.primaryDialAssignment == d,
                        skin = skin,
                        onClick = { onUpdatePrefs { it.copy(primaryDialAssignment = d) }; onTick() },
                        height = 30.dp
                    )
                }
            }

            SectionLabel("SHUTTER WHEEL ASSIGNMENT")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(DialAssignment.entries.filter { it != DialAssignment.STYLE }) { d ->
                    TactilePillButton(
                        text = d.label.uppercase(),
                        active = prefs.shutterWheelAssignment == d,
                        skin = skin,
                        onClick = { onUpdatePrefs { it.copy(shutterWheelAssignment = d) }; onTick() },
                        height = 30.dp
                    )
                }
            }

            // Viewfinder Tools
            SectionLabel("VIEWFINDER & PRO GUIDES")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GridType.entries.forEach { g ->
                    TactilePillButton(
                        text = g.label,
                        active = prefs.gridType == g,
                        skin = skin,
                        onClick = { onUpdatePrefs { it.copy(gridType = g) }; onTick() },
                        height = 30.dp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            SettingsToggleRow(
                title = "Live Histogram",
                subtitle = "RGB + luminance clipping monitor inside viewfinder",
                checked = prefs.showHistogram,
                accent = accent,
                onCheckedChange = { v -> onUpdatePrefs { it.copy(showHistogram = v) }; onTick() }
            )
            SettingsToggleRow(
                title = "Horizon Spirit Level",
                subtitle = "Gyro-driven tilt line snapping green when level",
                checked = prefs.showHorizonLevel,
                accent = accent,
                onCheckedChange = { v -> onUpdatePrefs { it.copy(showHorizonLevel = v) }; onTick() }
            )
            SettingsToggleRow(
                title = "Zebra Exposure Stripes",
                subtitle = "Diagonal warning stripes over clipped highlights",
                checked = prefs.showZebras,
                accent = accent,
                onCheckedChange = { v -> onUpdatePrefs { it.copy(showZebras = v) }; onTick() }
            )
            if (prefs.showZebras) {
                TactileSlider(
                    value = prefs.zebraThreshold,
                    valueRange = 0.75f..0.99f,
                    label = "Zebra Clipping Threshold",
                    valueText = "${(prefs.zebraThreshold * 100).toInt()}%",
                    accentColor = accent,
                    onValueChange = { t -> onUpdatePrefs { it.copy(zebraThreshold = t) } },
                    onTick = onTick
                )
            }
            SettingsToggleRow(
                title = "Focus Peaking (MF)",
                subtitle = "Sobel edge highlights when pulling manual focus",
                checked = prefs.showFocusPeaking,
                accent = accent,
                onCheckedChange = { v -> onUpdatePrefs { it.copy(showFocusPeaking = v) }; onTick() }
            )
            if (prefs.showFocusPeaking) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PeakingColor.entries.forEach { pc ->
                        TactilePillButton(
                            text = pc.label.uppercase(),
                            active = prefs.peakingColor == pc,
                            skin = skin,
                            onClick = { onUpdatePrefs { it.copy(peakingColor = pc) }; onTick() },
                            height = 28.dp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Feel & Audio
            SectionLabel("TACTILE & AUDIO")
            SettingsToggleRow(
                title = "Mechanical Shutter & Dial Sounds",
                subtitle = "Stereo SoundPool clicks, film advance & Polaroid eject",
                checked = prefs.soundEnabled,
                accent = accent,
                onCheckedChange = { v -> onUpdatePrefs { it.copy(soundEnabled = v) }; onTick() }
            )
            SettingsToggleRow(
                title = "Custom Haptic Detents",
                subtitle = "Physical ticks on dials, focus ring, and shutter snap",
                checked = prefs.hapticsEnabled,
                accent = accent,
                onCheckedChange = { v -> onUpdatePrefs { it.copy(hapticsEnabled = v) }; onTick() }
            )
            SettingsToggleRow(
                title = "Volume Key Shutter",
                subtitle = "Use hardware volume buttons to snap photos",
                checked = prefs.volumeKeyShutter,
                accent = accent,
                onCheckedChange = { v -> onUpdatePrefs { it.copy(volumeKeyShutter = v) }; onTick() }
            )
            SettingsToggleRow(
                title = "Mirror Front Camera",
                subtitle = "Save selfies matching the mirrored viewfinder",
                checked = prefs.mirrorFrontCamera,
                accent = accent,
                onCheckedChange = { v -> onUpdatePrefs { it.copy(mirrorFrontCamera = v) }; onTick() }
            )
            SettingsToggleRow(
                title = "Video Exposure Lock",
                subtitle = "Hold exposure constant while recording camcorder clips",
                checked = prefs.videoExposureLock,
                accent = accent,
                onCheckedChange = { v -> onUpdatePrefs { it.copy(videoExposureLock = v) }; onTick() }
            )

            // Shortcut to customizer
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.14f))
                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .clickable { onClose(); onOpenCustomizer() }
                    .padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "CUSTOMIZE 3D CAMERA BODY & COLORWAY",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = accent,
                    letterSpacing = 1.sp
                )
            }

            // Privacy badge
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.Lock, null, tint = Color(0xFF34D399), modifier = Modifier.size(18.dp))
                Column {
                    Text("100% Private & On-Device", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("No ads, no cloud uploads, no analytics. Everything stays on your phone.", fontSize = 10.sp, color = Color.White.copy(alpha = 0.55f))
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontFamily = FontFamily.Monospace,
        fontSize = 9.sp,
        fontWeight = FontWeight.Black,
        color = Color.White.copy(alpha = 0.48f),
        letterSpacing = 1.4.sp
    )
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.045f))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(subtitle, fontSize = 10.sp, color = Color.White.copy(alpha = 0.52f))
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF0A0A0D),
                checkedTrackColor = accent
            )
        )
    }
}
