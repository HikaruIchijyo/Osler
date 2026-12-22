package com.osler.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.osler.app.data.Tone
import com.osler.app.data.of
import com.osler.app.ui.theme.*
import kotlinx.coroutines.delay

class ToastHostState {
    var message by mutableStateOf<String?>(null)
        private set
    private var version by mutableIntStateOf(0)
    fun show(msg: String) {
        version++
        message = msg
    }
    suspend fun autoDismiss(current: String) {
        val v = version
        delay(2600)
        if (version == v && message == current) message = null
    }
    fun dismiss() { message = null }
}
val LocalToast = staticCompositionLocalOf<ToastHostState> { error("ToastHost missing") }

@Composable
fun ToastOverlay(host: ToastHostState, modifier: Modifier = Modifier) {
    val msg = host.message ?: return
    LaunchedEffect(msg) { host.autoDismiss(msg) }
    val cs = MaterialTheme.colorScheme
    Box(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), contentAlignment = Alignment.BottomCenter) {
        Surface(
            onClick = { host.dismiss() },
            shape = RoundedCornerShape(16.dp),
            color = cs.surfaceContainerHigh,
            border = BorderStroke(1.dp, cs.outlineVariant),
            shadowElevation = 6.dp,
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, null, tint = cs.primary, modifier = Modifier.size(18.dp))
                Text(msg, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
            }
        }
    }
}


// ---------- Haptics + tap ----------
enum class Tick { Select, Success, Dock }

@Composable
fun rememberHaptic(): (Tick) -> Unit {
    val h = LocalHapticFeedback.current; val on = LocalHapticsOn.current
    return remember(h, on) { { t -> if (on) h.performHapticFeedback(if (t == Tick.Success) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove) } }
}

/** Every state-changing tap gets a haptic tick and a >=44dp target. */
@Composable
fun Modifier.tap(role: Role = Role.Button, tick: Tick = Tick.Select, onClick: () -> Unit): Modifier {
    val haptic = rememberHaptic()
    return this.clickable(role = role) { haptic(tick); onClick() }
}

/** List entry stagger for the first screenful only. Skipped for Reduce motion and for
 *  deep/off-screen items so fast scrolling never waits for rows to "land" one by one. */
@Composable
fun Modifier.stagger(index: Int): Modifier {
    val reduced = LocalReducedMotion.current
    if (reduced || index > 8) return this
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(index * 30L); shown = true }
    val a by animateFloatAsState(if (shown) 1f else 0f, tween(160), label = "stagger")
    return graphicsLayer {
        alpha = a
        translationY = (1 - a) * 8.dp.toPx()
    }
}

// ---------- Surfaces ----------
/** Card border: a quiet outline, or a top-lit gradient edge in glass mode. */
@Composable
fun cardBorder(): BorderStroke {
    val x = LocalOsler.current
    return if (x.glass) BorderStroke(
        1.dp,
        androidx.compose.ui.graphics.Brush.verticalGradient(
            if (x.isDark) listOf(Color.White.copy(alpha = .30f), Color.White.copy(alpha = .06f))
            else listOf(Color.White.copy(alpha = .95f), Color.White.copy(alpha = .35f)),
        ),
    ) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HairlineCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val m = modifier.fillMaxWidth()
    val border = cardBorder()
    val color = MaterialTheme.colorScheme.surfaceContainerLow
    val shape = if (LocalOsler.current.oslerUi) MaterialTheme.shapes.large else RoundedCornerShape(20.dp)
    if (onClick != null || onLongClick != null) {
        val haptic = rememberHaptic()
        val pressable = m.combinedClickable(
            onClick = { haptic(Tick.Select); onClick?.invoke() },
            onLongClick = onLongClick?.let { action -> { haptic(Tick.Select); action() } },
        )
        Surface(pressable, shape = shape, color = color, border = border) { Column(Modifier.padding(padding), content = content) }
    } else Surface(m, shape = shape, color = color, border = border) { Column(Modifier.padding(padding), content = content) }
}

@Composable
fun IconChip(icon: ImageVector, tone: Tone, modifier: Modifier = Modifier, size: Dp = 40.dp, radius: Dp = 14.dp) {
    val fg = LocalOsler.current.tones.of(tone)
    Box(modifier.size(size).clip(RoundedCornerShape(radius)).background(fg.copy(alpha = .14f)), Alignment.Center) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(24.dp))
    }
}

@Composable
fun ProgressHairline(progress: Float, modifier: Modifier = Modifier, height: Dp = 4.dp, color: Color = MaterialTheme.colorScheme.primary, track: Color = MaterialTheme.colorScheme.outlineVariant) {
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(track)) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(color))
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    val cs = MaterialTheme.colorScheme
    if (LocalOsler.current.oslerUi) {
        Row(modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
            if (action != null) Text(action, Modifier.heightIn(min = 32.dp).tap(onClick = onAction).wrapContentHeight(), style = MaterialTheme.typography.labelLarge, color = cs.primary)
        }
        return
    }
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.fade(0.7f)),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            if (action != null) Text(action, Modifier.heightIn(min = 32.dp).tap(onClick = onAction).wrapContentHeight(), style = MaterialTheme.typography.labelLarge, color = cs.primary)
        }
    }
}

@Composable
fun TypeChip(text: String) = Surface(shape = MaterialTheme.shapes.extraSmall, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), color = Color.Transparent) {
    Text(text, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ---------- Buttons ----------
@Composable
fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, filled: Boolean = true, tonal: Boolean = false, height: Dp = 52.dp, enabled: Boolean = true) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when { tonal -> cs.primaryContainer to cs.onPrimaryContainer; filled -> cs.primary to cs.onPrimary; else -> Color.Transparent to cs.onSurface }
    val haptic = rememberHaptic()
    Surface(
        onClick = { if (enabled) { haptic(Tick.Select); onClick() } },
        modifier = modifier.height(height),
        enabled = enabled,
        shape = btnShape(16.dp),
        color = if (enabled) bg else bg.copy(alpha = 0.5f),
        contentColor = if (enabled) fg else fg.copy(alpha = 0.7f),
        border = if (filled || tonal) null else BorderStroke(1.dp, cs.outlineVariant)
    ) {
        Box(Modifier.padding(horizontal = 24.dp), Alignment.Center) { Text(text, style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
fun RoundIconButton(
    icon: ImageVector,
    desc: String,
    onClick: () -> Unit,
    outlined: Boolean = true,
    tint: androidx.compose.ui.graphics.Color? = null,
) {
    val cs = MaterialTheme.colorScheme
    val iconTint = tint ?: if (outlined) cs.primary else cs.onSurface
    if (LocalOsler.current.oslerUi) {
        Surface(onClick, Modifier.size(44.dp), shape = CircleShape, color = if (outlined) cs.surfaceContainerHighest else Color.Transparent) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { Icon(icon, desc, tint = tint ?: cs.onSurface) }
        }
    } else Surface(onClick, Modifier.size(44.dp), shape = CircleShape, color = if (outlined) cs.surfaceContainerLow else Color.Transparent,
        border = if (outlined) BorderStroke(1.dp, cs.outlineVariant) else null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { Icon(icon, desc, tint = iconTint) }
    }
}

/** Bottom action bar for secondary screens: secondary + primary trailing, or one full-width primary. */
@Composable
fun ActionDock(primary: String, onPrimary: () -> Unit, secondary: String? = null, onSecondary: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (secondary != null) PillButton(secondary, onSecondary, filled = false)
            PillButton(primary, onPrimary, Modifier.weight(1f))
        }
    }
}

// ---------- Quiz components ----------
@Composable
fun StemSlab(text: String, modifier: Modifier = Modifier) = Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
    Text(text, Modifier.padding(20.dp), style = stemStyle())
}

enum class RailState { Default, Selected, Correct, Wrong }

@Composable
fun AnswerRail(letter: String, text: String, state: RailState, enabled: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme; val t = LocalOsler.current.tones
    val (bg, border, fg) = when (state) {
        RailState.Default -> Triple(cs.surfaceContainerLow, cs.outlineVariant, cs.onSurface)
        RailState.Selected -> Triple(cs.primaryContainer, cs.primary, cs.onPrimaryContainer)
        RailState.Correct -> Triple(t.green.copy(.12f), t.green, cs.onSurface)
        RailState.Wrong -> Triple(t.rose.copy(.12f), t.rose, cs.onSurface)
    }
    val letterFg = when (state) {
        RailState.Default -> cs.onSurfaceVariant
        RailState.Selected -> cs.onPrimaryContainer
        RailState.Correct -> t.green
        RailState.Wrong -> t.rose
    }
    val haptic = rememberHaptic()
    Surface({ haptic(Tick.Select); onClick() }, Modifier.fillMaxWidth().heightIn(min = 60.dp), enabled = enabled, shape = RoundedCornerShape(18.dp),
        color = bg, contentColor = fg, border = BorderStroke(1.dp, border)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(
                Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(letterFg.copy(alpha = .12f)),
                Alignment.Center,
            ) { Text(letter, style = MaterialTheme.typography.labelLarge, color = letterFg) }
            Text(text, Modifier.weight(1f).padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge)
            if (state == RailState.Correct) Icon(Icons.Rounded.Check, "Correct", tint = t.green)
            if (state == RailState.Wrong) Icon(Icons.Rounded.Close, "Incorrect", tint = t.rose)
        }
    }
}

@Composable
fun StatTile(value: String, label: String, modifier: Modifier = Modifier) = HairlineCard(modifier, padding = 12.dp) {
    Text(value, style = MaterialTheme.typography.titleLarge)
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

enum class Band { Normal, Warn, Critical }

@Composable
fun ResultSlab(label: String, value: String, unit: String? = null, interpretation: String, band: Band, tiles: @Composable RowScope.() -> Unit = {}) {
    val t = LocalOsler.current.tones
    val bandColor = when (band) { Band.Normal -> t.green; Band.Warn -> t.amber; Band.Critical -> t.rose }
    HairlineCard(padding = 20.dp) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = MaterialTheme.typography.headlineMedium)
            if (unit != null) Text(" $unit", Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(interpretation, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelLarge, color = bandColor)
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), content = tiles)
    }
}

// ---------- Segmented + chips + toggle ----------
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val oslerUi = LocalOsler.current.oslerUi
    val outer: Shape = if (oslerUi) CircleShape else MaterialTheme.shapes.medium
    val inner: Shape = if (oslerUi) CircleShape else MaterialTheme.shapes.small
    Row(Modifier.fillMaxWidth().clip(outer).background(cs.surfaceContainerHighest).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { i, o ->
            val on = i == selected
            val bg = if (!on) Color.Transparent else if (oslerUi) cs.primary else cs.primaryContainer
            val fg = if (!on) cs.onSurfaceVariant else if (oslerUi) cs.onPrimary else cs.onPrimaryContainer
            Box(Modifier.weight(1f).height(44.dp).clip(inner).background(bg).tap(Role.RadioButton) { onSelect(i) }, Alignment.Center) {
                Text(o, style = MaterialTheme.typography.labelLarge, color = fg)
            }
        }
    }
}

@Composable
fun FilterPill(text: String, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    if (LocalOsler.current.oslerUi) {
        Box(Modifier.height(44.dp).clip(CircleShape).background(if (selected) cs.primary else cs.surfaceContainerHighest)
            .tap(Role.Checkbox, onClick = onClick).padding(horizontal = 18.dp), Alignment.Center) {
            Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) cs.onPrimary else cs.onSurface)
        }
    } else Box(Modifier.height(44.dp).clip(MaterialTheme.shapes.medium).background(if (selected) cs.primaryContainer else cs.surfaceContainerLow)
        .border(1.dp, if (selected) cs.primary else cs.outlineVariant, MaterialTheme.shapes.medium).tap(Role.Checkbox, onClick = onClick).padding(horizontal = 16.dp), Alignment.Center) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) cs.onPrimaryContainer else cs.onSurface)
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val haptic = rememberHaptic()
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Switch) { haptic(Tick.Select); onChange(!checked) }, Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
        Switch(
            checked = checked,
            onCheckedChange = { haptic(Tick.Select); onChange(it) },
            colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary, checkedThumbColor = MaterialTheme.colorScheme.onPrimary),
        )
    }
}

@Composable
fun NavRow(icon: ImageVector, tone: Tone, title: String, meta: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(modifier, onClick) {
        Row(Modifier, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            IconChip(icon, tone, size = 44.dp, radius = 15.dp)
            Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(meta, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant) }
            Box(Modifier.size(32.dp).clip(CircleShape).background(cs.surfaceContainerHighest), Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun NavRow(initial: String, tone: Tone, title: String, meta: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(modifier, onClick) {
        Row(Modifier, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            InitialsChip(initial, tone, modifier = Modifier.size(44.dp))
            Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(meta, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant) }
            Box(Modifier.size(32.dp).clip(CircleShape).background(cs.surfaceContainerHighest), Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
            }
        }
    }
}

/** Section header: label, hairline rule, optional action. */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    val cs = MaterialTheme.colorScheme
    if (LocalOsler.current.oslerUi) {
        Row(modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
            if (action != null) Text(action, Modifier.heightIn(min = 32.dp).tap(onClick = onAction).wrapContentHeight(), style = MaterialTheme.typography.labelLarge, color = cs.primary)
        }
        return
    }
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = cs.surfaceContainerLow, border = BorderStroke(1.dp, cs.outlineVariant.fade(0.7f))) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            HorizontalDivider(Modifier.weight(1f), color = cs.outlineVariant)
            if (action != null) Text(action, Modifier.heightIn(min = 32.dp).tap(onClick = onAction).wrapContentHeight(), style = MaterialTheme.typography.labelLarge, color = cs.primary)
        }
    }
}

@Composable
fun InitialsChip(
    text: String,
    tone: Tone,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    radius: Dp = 15.dp,
) {
    val fg = LocalOsler.current.tones.of(tone)
    Box(
        modifier.size(size).clip(RoundedCornerShape(radius))
            .background(Brush.linearGradient(listOf(fg.copy(alpha = .22f), fg.copy(alpha = .10f)))),
        Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = fg)
    }
}

/** Thin progress ring with the child (usually a percentage) in the middle. */
@Composable
fun ProgressRing(
    progress: Float, modifier: Modifier = Modifier, size: Dp = 84.dp, stroke: Dp = 7.dp,
    color: Color = MaterialTheme.colorScheme.primary, track: Color = MaterialTheme.colorScheme.outlineVariant,
    content: @Composable () -> Unit = {},
) {
    val p = progress.coerceIn(0f, 1f)
    Box(modifier.size(size), Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val w = stroke.toPx()
            val inset = w / 2f
            val rect = androidx.compose.ui.geometry.Size(this.size.width - w, this.size.height - w)
            val tl = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(track, 0f, 360f, false, tl, rect, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
            drawArc(color, -90f, 360f * p, false, tl, rect,
                style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
        content()
    }
}

@Composable
fun OslerCheck(state: androidx.compose.ui.state.ToggleableState) {
    val cs = MaterialTheme.colorScheme; val on = state != androidx.compose.ui.state.ToggleableState.Off
    Box(Modifier.size(24.dp).clip(MaterialTheme.shapes.extraSmall).background(if (on) cs.primary else Color.Transparent)
        .border(2.dp, if (on) cs.primary else cs.onSurfaceVariant, MaterialTheme.shapes.extraSmall), Alignment.Center) {
        if (on) Icon(if (state == androidx.compose.ui.state.ToggleableState.On) Icons.Rounded.Check else Icons.Rounded.Remove, null, Modifier.size(16.dp), tint = cs.onPrimary)
    }
}

/** Osler mark: instrument dial (tick ring, progress arc, center point) on the accent. */
@Composable
fun BrandMark(modifier: Modifier = Modifier, size: Dp = 32.dp) {
    val cs = MaterialTheme.colorScheme
    androidx.compose.foundation.Canvas(modifier.size(size)) {
        val u = this.size.minDimension / 96f
        drawRoundRect(cs.primary, cornerRadius = androidx.compose.ui.geometry.CornerRadius(22f * u))
        val ctr = androidx.compose.ui.geometry.Offset(this.size.width / 2, this.size.height / 2)
        drawCircle(cs.onPrimary.copy(.55f), 34f * u, ctr, style = androidx.compose.ui.graphics.drawscope.Stroke(3f * u, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(2f * u, 4.6f * u))))
        drawArc(cs.onPrimary, -90f, 270f, false, androidx.compose.ui.geometry.Offset(24f * u, 24f * u), androidx.compose.ui.geometry.Size(48f * u, 48f * u),
            style = androidx.compose.ui.graphics.drawscope.Stroke(7f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        drawCircle(cs.onPrimary, 5f * u, ctr)
    }
}

/** Buttons are full pills in the Osler UI style and keep their own corner radius in Classic. */
@Composable
fun btnShape(classic: Dp = 16.dp): Shape = if (LocalOsler.current.oslerUi) CircleShape else RoundedCornerShape(classic)

// ---------- Hub grid ----------
/** One tile in a hub grid. [key] is the caller's own identifier for the destination. */
data class HubEntry(
    val key: String,
    val title: String,
    val meta: String,
    val icon: ImageVector,
    val tone: Tone,
)

/**
 * Two-column grid of hub tiles, following the MedOS More sheet recipe: two per row, an empty
 * spacer keeps the last odd tile half-width instead of stretching it.
 */
@Composable
fun HubGrid(entries: List<HubEntry>, modifier: Modifier = Modifier, onOpen: (HubEntry) -> Unit) {
    // Chunk once per list, not per composition: a scroll must not re-lay out every row.
    val rows = remember(entries) { entries.chunked(2) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { pair ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { e -> HubTile(e, Modifier.weight(1f).fillMaxHeight(), onOpen) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun HubTile(entry: HubEntry, modifier: Modifier = Modifier, onOpen: (HubEntry) -> Unit) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(modifier, onClick = { onOpen(entry) }, padding = 14.dp) {
        IconChip(entry.icon, entry.tone, size = 38.dp)
        Text(
            entry.title,
            Modifier.padding(top = 10.dp),
            style = MaterialTheme.typography.titleMedium,
            color = cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            entry.meta,
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Compact list row used by Study/Clinical hubs (no grid). */
@Composable
fun CompactNavRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tone: Tone,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(Modifier.fillMaxWidth(), onClick = onClick, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconChip(icon, tone, size = 40.dp, radius = 14.dp)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurfaceVariant)
        }
    }
}
