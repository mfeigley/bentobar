package com.meridian11.books.bentobar.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meridian11.books.bentobar.R
import com.meridian11.books.bentobar.items.Env
import com.meridian11.books.bentobar.util.Sym
import com.meridian11.books.bentobar.util.SymIcon
import kotlinx.coroutines.delay

/** The frame every drop-down menu shares: a header with icon and title, then content. */
@Composable
fun MenuCard(
    icon: String,
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    /** A drawable instead of the [icon] symbol (BentoBar's own mark). */
    iconRes: Int? = null,
    /** The subtitle's color, where it says something out of the ordinary (a time being planned). */
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    content: @Composable () -> Unit,
) {
    // Each child is a block that drops into place as the popup opens: the header first, then the content's own children.
    DropColumn(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.popIn(0f, 0.85f).size(32.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                if (iconRes != null) androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(iconRes), null,
                    tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
                else SymIcon(icon, size = 17.sp, filled = true, color = MaterialTheme.colorScheme.onPrimary)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fadeIn(20f))
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fadeIn(36f))
            }
            if (trailing != null) Box(Modifier.fadeIn(48f)) { trailing() }
        }
        content()
    }
}

/**
 * "Label ........ value", with tabular figures where the value has figures. In this font they also
 * widen the spaces, which pulled a value of words alone ("Hot, slowing a little") apart.
 */
@Composable
fun InfoRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).fadeIn(0f))
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = if (value.any(Char::isDigit)) "tnum" else null),
            fontWeight = FontWeight.Medium, color = valueColor, modifier = Modifier.fadeIn(24f))
    }
}

/** A short line of small, quiet text in a menu (an explanation or a status). */
@Composable
fun MenuNote(text: String) = Text(text, style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 2.dp))

/** The line under a search field ("Searching…", "Nothing found"): read out when it changes, without taking the focus. */
@Composable
fun SearchStatus(text: String) = Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) { MenuNote(text) }

@Composable
fun MenuDivider() = HorizontalDivider(
    // Arrives with the block below it.
    Modifier.layoutId(JOINS_BELOW).padding(vertical = 8.dp),
    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isSystemInDarkTheme()) 0.35f else 0.45f),
)

@Composable
fun SectionLabel(text: String) = Text(text.uppercase(), style = MaterialTheme.typography.labelSmall,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))

/** A small line chart of recent values, filled underneath. Two series share one scale. */
@Composable
fun Sparkline(
    values: List<Double>,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    second: List<Double>? = null,
    secondColor: Color = MaterialTheme.colorScheme.tertiary,
    max: Double? = null,
) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    // Its well fades in, then the line draws in from its oldest reading to its newest, its fill clipped to the line's
    // head (§7.2); from its first reading, not the well's edge: a short history would otherwise pop in at the end.
    val part = rememberPart(30f)
    Canvas(modifier.fadeIn(0f).fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp)).background(track).part(part)) {
        val top = max ?: maxOf(values.maxOrNull() ?: 0.0, second?.maxOrNull() ?: 0.0, 1e-9)
        val drawn = if (part == null) 1f else MenuMotion.draw(part.ms())
        if (drawn <= 0f) return@Canvas
        val longest = maxOf(values.size, second?.size ?: 0)
        val first = size.width - size.width / (60 - 1).coerceAtLeast(longest - 1) * (longest - 1).coerceAtLeast(0)
        val head = if (drawn >= 1f) size.width else first + (size.width - first) * drawn
        fun series(vs: List<Double>, c: Color, fill: Boolean) {
            if (vs.size < 2) return
            val stepX = size.width / (60 - 1).coerceAtLeast(vs.size - 1)
            val startX = size.width - stepX * (vs.size - 1)
            val path = Path()
            vs.forEachIndexed { i, v ->
                val x = startX + i * stepX
                val y = size.height - 4f - ((v / top).coerceIn(0.0, 1.0) * (size.height - 10f)).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            if (fill) {
                val area = Path().apply { addPath(path); lineTo(size.width, size.height); lineTo(startX, size.height); close() }
                drawPath(area, Brush.verticalGradient(listOf(c.copy(alpha = 0.35f), c.copy(alpha = 0.02f))))
            }
            drawPath(path, c, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        clipRect(right = head) {
            series(values, color, true)
            if (second != null) series(second, secondColor, false)
        }
        drawLine(color.copy(alpha = 0.15f), Offset(0f, size.height - 1), Offset(size.width, size.height - 1))
    }
}

/**
 * Tracks the mouse pointer position in root coordinates for a popup menu so that scrolling
 * underneath a stationary cursor immediately updates which row is hovered.
 */
class MenuHoverState {
    var pointerInRoot by mutableStateOf<Offset?>(null)
    var layoutTick by mutableIntStateOf(0)
}

val LocalMenuHover = staticCompositionLocalOf<MenuHoverState?> { null }

private class MenuHoverBox {
    var coords by mutableStateOf<LayoutCoordinates?>(null)
    var bounds by mutableStateOf(Rect.Zero)
}

/**
 * Scroll-safe hover state and modifier for an interactive menu row or tile. Inside `MenuSurface`
 * ([LocalMenuHover] provided), hover is determined by testing [MenuHoverState.pointerInRoot]
 * against the element's current clipped root bounds after layout/scroll, so scrolling while
 * hovering never leaves a stale highlight on a row that moved away.
 */
@Composable
fun rememberMenuHover(source: MutableInteractionSource): Pair<Boolean, Modifier> {
    val menuHover = LocalMenuHover.current
    if (menuHover == null) {
        val hovered by source.collectIsHoveredAsState()
        return hovered to Modifier.hoverable(source)
    }
    val box = remember { MenuHoverBox() }
    val modifier = Modifier.onGloballyPositioned {
        box.coords = it
        box.bounds = if (it.isAttached) it.boundsInRoot() else Rect.Zero
    }
    val ptr = menuHover.pointerInRoot
    val tick = menuHover.layoutTick
    val c = box.coords
    val currentBounds = if (tick >= 0 && c != null && c.isAttached) c.boundsInRoot() else box.bounds
    val hovered = ptr != null && !currentBounds.isEmpty && currentBounds.contains(ptr)
    return hovered to modifier
}

/**
 * A full-width row button, like a desktop menu entry. [sub]: a second, quieter line under the label
 * (a place's region); the row is then at least 48 dp high. [image]: a picture, 20 dp, in the
 * symbol's place (an app's icon). [trailing]: one control of its own at the row's end (a × to remove
 * a city, a player's play button), which takes its own clicks.
 */
@Composable
fun MenuEntry(icon: String, label: String, detail: String? = null, enabled: Boolean = true, modifier: Modifier = Modifier,
              sub: String? = null, image: ImageBitmap? = null, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val (hovered, hoverModifier) = rememberMenuHover(source)
    val focused by source.collectIsFocusedAsState()
    Row(
        modifier.fillMaxWidth().heightIn(min = if (sub != null) 48.dp else 40.dp).focusRing(focused, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp))
            .background(if ((hovered || focused) && enabled) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
            .then(hoverModifier)
            // An Enter that is being held when the focus arrives here (a search's results come in and the
            // first takes the focus) is not this entry's: its repeats are swallowed, so its release presses nothing.
            .onPreviewKeyEvent { e -> (e.key == Key.Enter || e.key == Key.NumPadEnter) && e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount > 0 }
            .clickable(enabled = enabled, interactionSource = source, indication = null, onClick = onClick)
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        if (image != null) Image(image, null, Modifier.popIn(0f, 0.8f).size(20.dp))
        else Box(Modifier.popIn(0f, 0.8f)) { SymIcon(icon, size = 18.sp, color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else c) }
        Spacer(Modifier.width(10.dp))
        if (sub == null) Text(label, style = MaterialTheme.typography.bodyMedium, color = c, modifier = Modifier.weight(1f).fadeIn(20f),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        else Column(Modifier.weight(1f).fadeIn(20f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = c, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.fadeIn(36f))
        if (trailing != null) Box(Modifier.fadeIn(36f)) { trailing() }
    }
}

/**
 * A small icon button in a menu: ×, ‹, ›, play. It looks 28 dp, and takes clicks and the keyboard's
 * focus over the 48 dp minimum. Not [enabled], it is dimmed and takes neither.
 */
@Composable
fun SmallIconButton(sym: String, label: String, color: Color = LocalContentColor.current, enabled: Boolean = true, onClick: () -> Unit) {
    Box(Modifier.minimumInteractiveComponentSize().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier),
        contentAlignment = Alignment.Center) {
        Box(Modifier.size(28.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
            SymIcon(sym, size = 18.sp, contentDescription = label, color = if (enabled) color else color.copy(alpha = 0.38f))
        }
    }
}

/**
 * Previous, play or pause, next: the media buttons of the Sound menu and of Now playing. What the
 * player doesn't offer is dimmed, not hidden, so the three keep their places. [arrangement]: Sound
 * leaves them at the start, Now playing centers them.
 */
@Composable
fun MediaButtons(playing: Boolean, canPrevious: Boolean = true, canPlayPause: Boolean = true, canNext: Boolean = true,
                 arrangement: Arrangement.Horizontal = Arrangement.spacedBy(8.dp),
                 /** In a popup, the buttons pop in one after another from this offset in their block (§7.2). */
                 entranceMs: Float = 0f,
                 onPrevious: () -> Unit, onPlayPause: () -> Unit, onNext: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = arrangement) {
        FilledTonalIconButton(onClick = onPrevious, enabled = canPrevious, modifier = Modifier.popIn(entranceMs, 0.8f)) {
            SymIcon(Sym.SKIP_PREVIOUS, size = 22.sp, contentDescription = stringResource(R.string.sound_previous))
        }
        FilledTonalIconButton(onClick = onPlayPause, enabled = canPlayPause, modifier = Modifier.popIn(entranceMs + 10f, 0.8f)) {
            SymIcon(if (playing) Sym.PAUSE else Sym.PLAY_ARROW, size = 22.sp,
                contentDescription = stringResource(if (playing) R.string.common_pause else R.string.sound_play))
        }
        FilledTonalIconButton(onClick = onNext, enabled = canNext, modifier = Modifier.popIn(entranceMs + 20f, 0.8f)) {
            SymIcon(Sym.SKIP_NEXT, size = 22.sp, contentDescription = stringResource(R.string.sound_next))
        }
    }
}

/**
 * A field in a menu to find something with: a city, a place, a flight number. It takes the focus
 * when it appears, so the menu opens ready to type. Two kinds:
 *
 * With [submit] (a button's label: "Search", "Track"): typing only tells [onChange]; Enter and the
 * button call [onEnter], while [canSubmit] holds. Nothing is looked up before that.
 *
 * Without [submit]: results follow the typing (the caller draws them from [onChange]), Enter
 * ([onEnter]) takes the first, and with [onClose] a × at the field's end closes the search.
 *
 * [initial] is the text it starts with, selected with [selectAll] so that typing replaces it.
 * [error]: the text can't be used; the field is marked and the words stand under it. What else stands
 * under the field (a status, the results) is the caller's. [focus]: to bring the focus back to the
 * field from a result.
 */
@Composable
fun SearchField(label: String, placeholder: String = "", initial: String = "", submit: String? = null, selectAll: Boolean = false,
                error: String? = null, canSubmit: Boolean = true, keyboard: KeyboardType = KeyboardType.Text,
                focus: FocusRequester = remember { FocusRequester() }, onClose: (() -> Unit)? = null,
                onChange: (String) -> Unit, onEnter: (String) -> Unit) {
    var field by remember { mutableStateOf(TextFieldValue(initial, if (selectAll) TextRange(0, initial.length) else TextRange(initial.length))) }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun enter() { if (canSubmit) onEnter(field.text) }
    // The field itself has the focus, not the × inside it: Enter on the × is the ×'s.
    var own by remember { mutableStateOf(false) }
    // Room under the field too: a result's focus ring otherwise touches the field's border.
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = field,
                onValueChange = { next -> val changed = next.text != field.text; field = next; if (changed) onChange(next.text) },
                label = { Text(label) },
                placeholder = if (placeholder.isEmpty()) null else { { Text(placeholder) } },
                trailingIcon = if (submit == null && onClose != null) { { SmallIconButton(Sym.CLOSE, stringResource(R.string.common_close_search), onClick = onClose) } } else null,
                singleLine = true,
                isError = error != null,
                keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = if (submit != null) ImeAction.Search else ImeAction.Done),
                keyboardActions = KeyboardActions(onGo = { enter() }, onDone = { enter() }, onSearch = { enter() }),
                modifier = Modifier.weight(1f).focusRequester(focus).onFocusChanged { own = it.isFocused }.onPreviewKeyEvent { e ->
                    // A hardware keyboard's Enter doesn't always arrive as the keyboard's action. Down acts and
                    // up is swallowed, so that action can't act a second time; nor does a key held down, whose
                    // repeats would search again and again and then pick the first result that came.
                    if (own && (e.key == Key.Enter || e.key == Key.NumPadEnter)) {
                        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) enter()
                        true
                    } else false
                },
            )
            if (submit != null) FilledTonalButton(onClick = { enter() }, enabled = canSubmit) { Text(submit, maxLines = 1) }
        }
        if (error != null) Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(start = 4.dp, top = 2.dp))
    }
}

/** An entry that puts [text] on the clipboard and reads "Copied", with a check, for two seconds; no toast. */
@Composable
fun CopyEntry(label: String, icon: String = Sym.CONTENT_COPY, text: () -> String) {
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(2_000); copied = false } }
    MenuEntry(if (copied) Sym.CHECK else icon, if (copied) stringResource(R.string.common_copied) else label) {
        Env.copy(text())
        copied = true
    }
}

/** A square-ish tile with an icon over a label, for grids of actions. */
@Composable
fun ActionTile(icon: String, label: String, selected: Boolean = false, onClick: () -> Unit) {
    // Tiles pop in in a diagonal from the top left, 15 ms a step (four to a row in a menu's width).
    val order = LocalTileOrder.current
    val i = remember(order) { order?.next() ?: 0 }
    val source = remember { MutableInteractionSource() }
    val (hovered, hoverModifier) = rememberMenuHover(source)
    val focused by source.collectIsFocusedAsState()
    val bg = when {
        selected -> MaterialTheme.colorScheme.primary
        hovered || focused -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    Column(
        Modifier.popIn(15f * (i / 4 + i % 4), 0.9f).width(84.dp).focusRing(focused, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(bg)
            .then(hoverModifier)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(vertical = 9.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SymIcon(icon, size = 20.sp, filled = selected,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TileGrid(content: @Composable () -> Unit) {
    val order = remember { TileOrder() }
    androidx.compose.runtime.CompositionLocalProvider(LocalTileOrder provides order) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

/** The order tiles come in a grid, as they are first composed (so as they are laid out). */
class TileOrder { private var n = 0; fun next() = n++ }
val LocalTileOrder = androidx.compose.runtime.staticCompositionLocalOf<TileOrder?> { null }

/**
 * Pill buttons in a row (presets such as 5, 10, 25 min). With [selected] they are a choice: that one
 * has a check before its label and is said to be selected (how an item is shown, the day a flight is
 * looked up for).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipRow(labels: List<String>, selected: Int? = null, onClick: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i, l ->
            val popIn = Modifier.popIn(10f * minOf(i, 6), 0.92f)
            val source = remember { MutableInteractionSource() }
            val (hovered, hoverModifier) = rememberMenuHover(source)
            val focused by source.collectIsFocusedAsState()
            val chosen = selected == i
            val chipBg = when {
                chosen -> MaterialTheme.colorScheme.primary
                hovered -> MaterialTheme.colorScheme.surfaceContainerHighest
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            }
            Text(if (chosen) "✓ $l" else l, style = MaterialTheme.typography.labelLarge,
                color = if (chosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = popIn.heightIn(min = 32.dp).focusRing(focused, RoundedCornerShape(50)).clip(RoundedCornerShape(50))
                    .background(chipBg)
                    .then(hoverModifier)
                    .then(if (selected == null) Modifier.clickable(interactionSource = source, indication = null) { onClick(i) }
                        else Modifier.selectable(selected = chosen, interactionSource = source, indication = null, role = Role.RadioButton) { onClick(i) })
                    .pointerHoverIcon(PointerIcon.Hand)
                    .padding(horizontal = 12.dp, vertical = 6.dp))
        }
    }
}

/** A thin progress track. */
@Composable
fun Meter(fraction: Float, color: Color = MaterialTheme.colorScheme.primary) {
    Box(Modifier.fadeIn(0f).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        // The fill grows from its start and stops on its value (§7.2).
        Box(Modifier.drawIn(30f).fillMaxWidth(fraction.coerceIn(0f, 1f)).height(6.dp).clip(RoundedCornerShape(50)).background(color))
    }
}

/** Recomposes the caller once a second while the ticker runs. */
@Composable
fun rememberTick(): Long {
    val t by com.meridian11.books.bentobar.items.Ticker.tick.collectAsState()
    return t
}

/** One small bar per CPU core (0..1 each). */
@Composable
fun CoreBars(values: DoubleArray, color: Color = MaterialTheme.colorScheme.primary) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    // Each bar fills from the bottom, 8 ms after the one before it (§7.2: no wave in a block longer than 60 ms).
    val part = rememberPart(30f)
    Canvas(Modifier.part(part).fillMaxWidth().height(36.dp)) {
        if (values.isEmpty()) return@Canvas
        val gap = 3.dp.toPx()
        val w = (size.width - gap * (values.size - 1)) / values.size
        values.forEachIndexed { i, v ->
            val x = i * (w + gap)
            drawRoundRect(track, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Size(w, size.height),
                androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
            val h = (v.coerceIn(0.0, 1.0) * size.height).toFloat() * (if (part == null) 1f else MenuMotion.draw(part.ms(plus = 8f * i)))
            if (h > 0.5f) drawRoundRect(color, androidx.compose.ui.geometry.Offset(x, size.height - h), androidx.compose.ui.geometry.Size(w, h),
                androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
        }
    }
}

/** Menus draw their own hover; this adds a ring when the keyboard focuses an entry (Tab, arrows). */
@Composable
private fun Modifier.focusRing(focused: Boolean, shape: androidx.compose.ui.graphics.Shape): Modifier =
    if (focused) this.border(2.dp, MaterialTheme.colorScheme.primary, shape) else this
