package com.osler.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.*

private val ThemeModeOptions = listOf(ThemeMode.Light, ThemeMode.Dark, ThemeMode.System, ThemeMode.Black)
private val ThemeModeLabels = listOf("Light", "Dark", "System", "AMOLED")

@Composable
fun SettingsScreen(s: AppSettings, onChange: (AppSettings) -> Unit, onImport: () -> Unit) {
    TopLevelScreen("Settings") {
        item { SectionLabel("Appearance", Modifier.padding(top = 12.dp)) }
        item {
            HairlineCard {
                Segmented(ThemeModeLabels, ThemeModeOptions.indexOf(s.mode)) { onChange(s.copy(mode = ThemeModeOptions[it])) }
                Text("Accent", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.labelLarge)
                Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(7.dp)) {
                    Accents.forEachIndexed { i, a ->
                        val on = i == s.accent; val c = if (LocalOsler.current.isDark) a.darkPrimary else a.lightPrimary
                        Box(Modifier.size(44.dp).tap(Role.RadioButton) { onChange(s.copy(accent = i)) }, Alignment.Center) {
                            Box(Modifier.size(32.dp).clip(CircleShape).background(c).then(if (on) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier), Alignment.Center) {
                                if (on) Icon(Icons.Rounded.Check, a.name, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.background)
                            }
                        }
                    }
                }
            }
        }
        item { SectionLabel("Behaviour", Modifier.padding(top = 12.dp)) }
        item {
            HairlineCard(padding = 16.dp) {
                SwitchRow("Dynamic color", s.dynamicColor) { onChange(s.copy(dynamicColor = it)) }
                SwitchRow("Haptic feedback", s.haptics) { onChange(s.copy(haptics = it)) }
                SwitchRow("Reduce motion", s.reduceMotion) { onChange(s.copy(reduceMotion = it)) }
            }
        }
        item { NavRow(Icons.Rounded.FileDownload, Tone.Teal, "Import resource", "Add a .osler pack", onImport, Modifier.padding(top = 12.dp)) }
        item { Text("Osler · version ${com.osler.app.BuildConfig.VERSION_NAME}", Modifier.fillMaxWidth().padding(top = 12.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
    }
}
