package io.github.ntvien.liquidglass.component

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import io.github.ntvien.liquidglass.GlassDefaults
import io.github.ntvien.liquidglass.GlassStyle
import io.github.ntvien.liquidglass.LiquidGlassTheme
import io.github.ntvien.liquidglass.LocalGlassBackdrops
import io.github.ntvien.liquidglass.LocalGlassSceneTop
import io.github.ntvien.liquidglass.liquidGlass
import io.github.ntvien.liquidglass.rememberGlassInteraction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/** One entry of [LiquidMenuButton]: a [LiquidMenuItem] or a [LiquidMenuDivider]. */
public sealed interface LiquidMenuEntry

/**
 * A menu action.
 *
 * @property label visible text, also read by accessibility services.
 * @property icon optional 24 dp outline icon, drawn at 20 dp before the label.
 * @property destructive draws the item in the badge color (delete, remove).
 * @property enabled disabled items are dimmed and cannot be chosen.
 * @property onClick called after the menu starts closing.
 */
@Stable
public class LiquidMenuItem(
    public val label: String,
    public val icon: ImageVector? = null,
    public val destructive: Boolean = false,
    public val enabled: Boolean = true,
    public val iconContent: (@Composable (Color) -> Unit)? = null,
    public val onClick: () -> Unit,
) : LiquidMenuEntry

/** A thin line between groups of [LiquidMenuItem]s. */
public object LiquidMenuDivider : LiquidMenuEntry

/**
 * A glass button that opens a liquid-glass menu, iOS 26 style.
 *
 * - The menu grows out of the button like a water droplet: it morphs from the button's frame to the menu's frame on a
 *   bouncy spring, overshoots a little and settles. Items fade in one after another.
 * - Choose by tapping an item, or press the button and drag the finger onto an item and release (a light haptic tick on
 *   every item passed). Dragging inside the open menu works the same way.
 * - Closes by tapping outside, by system Back, or after choosing; it shrinks back into the button.
 * - Opens below the button, or above it when there is no room; aligned to the side of the screen the button is on.
 *
 * Draws inside the nearest [io.github.ntvien.liquidglass.LiquidGlassScene] (above the tab bar) so the menu is real
 * glass. Outside a scene it opens in a popup with the frosted look.
 *
 * ```
 * LiquidMenuButton(
 *     items = listOf(
 *         LiquidMenuItem("Rename", editIcon) { rename() },
 *         LiquidMenuItem("Share", shareIcon) { share() },
 *         LiquidMenuDivider,
 *         LiquidMenuItem("Delete", trashIcon, destructive = true) { delete() },
 *     ),
 *     contentDescription = "More",
 * ) { Image(moreIcon, contentDescription = null) }
 * ```
 *
 * @param items menu entries, top to bottom.
 * @param contentDescription accessibility label of the button (e.g. "More").
 * @param style glass of the button (default [GlassDefaults.control]).
 * @param shape shape of the button (default [GlassDefaults.PillShape]).
 * @param menuWidth width of the open menu.
 * @param textStyle item label style; colors come from [LiquidGlassTheme.colors].
 * @param content the button face, usually a 20–24 dp icon. Give the button a size of at least 44 dp.
 */
@Composable
public fun LiquidMenuButton(
    items: List<LiquidMenuEntry>,
    contentDescription: String,
    modifier: Modifier = Modifier,
    style: GlassStyle = GlassDefaults.control(),
    shape: Shape = GlassDefaults.PillShape,
    menuWidth: Dp = 250.dp,
    textStyle: TextStyle = TextStyle(fontSize = 16.sp, lineHeight = 21.sp),
    drawTriggerGlass: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val state = remember(scope) { LiquidMenuState(scope) }
    SideEffect {
        state.items = items
        state.haptic = { haptic.performHapticFeedback(it) }
    }
    val interaction = rememberGlassInteraction()

    Box(
        modifier
            .onGloballyPositioned { state.anchorInWindow = it.boundsInWindow() }
            .then(if (drawTriggerGlass) Modifier.liquidGlass(style, shape, interaction) else Modifier)
            .combinedClickable(
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onLongClick = {}, // A hold is consumed without opening the menu on release.
                onClick = { if (!state.isOpen || state.closing) state.open() },
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
        content = content,
    )

    if (state.isOpen) {
        val top = LocalGlassSceneTop.current
        val currentWidth by rememberUpdatedState(menuWidth)
        val currentTextStyle by rememberUpdatedState(textStyle)
        val currentTitle by rememberUpdatedState(contentDescription)
        val currentPower by rememberUpdatedState(com.lormusic.app.ui.components.LocalLiquidGlassTransparency.current)
        if (top != null) {
            val key = remember { Any() }
            DisposableEffect(top, key) {
                top.show(key) {
                    CompositionLocalProvider(com.lormusic.app.ui.components.LocalLiquidGlassTransparency provides currentPower) {
                        MenuOverlay(state, currentWidth, currentTextStyle, currentTitle)
                    }
                }
                onDispose { top.remove(key) }
            }
        } else {
            Popup(
                popupPositionProvider = WindowOrigin,
                onDismissRequest = { state.close() },
                properties = PopupProperties(focusable = true),
            ) {
                // A popup is a separate window: it cannot sample the scene, so draw the frosted look.
                CompositionLocalProvider(LocalGlassBackdrops provides null) {
                    MenuOverlay(state, menuWidth, textStyle, contentDescription)
                }
            }
        }
    }
}

/** Full-screen layer that catches touches, places the menu and runs the morph. Coordinates are window pixels. */
@Composable
private fun MenuOverlay(state: LiquidMenuState, menuWidth: Dp, textStyle: TextStyle, title: String) {
    val density = LocalDensity.current
    val insets = WindowInsets.safeDrawing
    val insetTop = insets.getTop(density).toFloat()
    val insetBottom = insets.getBottom(density).toFloat()
    val themeSurface = androidx.compose.material3.MaterialTheme.colorScheme.surface
    val neutral = themeSurface.red * .2126f + themeSurface.green * .7152f + themeSurface.blue * .0722f
    val surface = androidx.compose.ui.graphics.Color(neutral, neutral, neutral)
    val menuStyle = GlassDefaults.chrome().copy(
        chromaticAberration = false,
        blur = 28.dp,
        surface = surface.copy(alpha = MENU_TINT),
        fallbackSurface = surface,
        shadowRadius = 24.dp,
    )
    BackHandler(enabled = !state.closing) { state.close() }

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { state.overlayOrigin = it.positionInWindow() }
            .pointerInput(state) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val start = state.overlayOrigin + down.position
                    if (!state.menuContains(start)) {
                        state.close()
                        return@awaitEachGesture
                    }
                    state.hover(start)
                    var last = start
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        last = state.overlayOrigin + change.position
                        if (!change.pressed) break
                        state.hover(last)
                    }
                    state.release(last)
                }
            }
            .semantics { paneTitle = title },
    ) {
        Layout(
            content = {
                Box(
                    Modifier
                        .liquidGlass(menuStyle, MENU_SHAPE)
                        .clip(MENU_SHAPE),
                ) {
                    // Items are laid out at the final menu size and pinned to the corner nearest the button, so the
                    // growing glass reveals them from there.
                    Layout(content = { MenuItems(state, textStyle) }) { measurables, constraints ->
                        val g = state.geometry
                        val fw = g?.menu?.width?.roundToInt()?.coerceAtLeast(1) ?: constraints.maxWidth
                        val fh = g?.menu?.height?.roundToInt()?.coerceAtLeast(1) ?: constraints.maxHeight
                        val placeable = measurables[0].measure(Constraints.fixed(fw, fh))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            val x = if (g?.alignRight == true) constraints.maxWidth - fw else 0
                            val y = if (g?.below == false) constraints.maxHeight - fh else 0
                            placeable.place(x, y)
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val container = IntSize(constraints.maxWidth, constraints.maxHeight)
            val anchor = state.anchorInWindow.translate(-state.overlayOrigin)
            val g = menuGeometry(
                anchor = anchor,
                container = container,
                menuWidth = menuWidth.toPx(),
                menuHeight = menuHeight(state.items).toPx(),
                gap = MENU_GAP.toPx(),
                margin = MENU_MARGIN.toPx(),
                insetTop = insetTop,
                insetBottom = insetBottom,
                itemsTop = MENU_PADDING.toPx(),
                itemHeight = ITEM_HEIGHT.toPx(),
                dividerHeight = DIVIDER_HEIGHT.toPx(),
                entries = state.items,
            )
            state.geometry = g
            // The morph: from the button's frame (p = 0) to the menu's frame (p = 1); the spring overshoots past 1.
            val r = lerpRect(g.anchor, g.menu, state.progress.value)
            val placeable = measurables[0].measure(
                Constraints.fixed(max(1, r.width.roundToInt()), max(1, r.height.roundToInt())),
            )
            layout(container.width, container.height) { placeable.place(r.left.roundToInt(), r.top.roundToInt()) }
        }
    }
}

@Composable
private fun MenuItems(state: LiquidMenuState, textStyle: TextStyle) {
    val colors = LiquidGlassTheme.colors
    val highlightColor = colors.content.copy(alpha = HIGHLIGHT_ALPHA)
    Column(Modifier.fillMaxSize().padding(vertical = MENU_PADDING)) {
        state.items.forEachIndexed { index, entry ->
            // Items appear one after another while the menu opens (and leave in reverse while it closes).
            val stagger = Modifier.graphicsLayer {
                val t = ((state.progress.value - STAGGER_START - index * STAGGER_STEP) / STAGGER_LENGTH).coerceIn(0f, 1f)
                alpha = t
                translationY = (1f - t) * -ITEM_SLIDE.toPx()
            }
            when (entry) {
                is LiquidMenuItem -> {
                    val color = when {
                        !entry.enabled -> colors.contentMuted.copy(alpha = DISABLED_ALPHA)
                        entry.destructive -> colors.badge
                        else -> colors.content
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(ITEM_HEIGHT)
                            .then(stagger)
                            .drawBehind { if (state.highlighted == index) drawRect(highlightColor) }
                            .semantics(mergeDescendants = true) {
                                role = Role.Button
                                if (entry.enabled) {
                                    onClick(label = entry.label) {
                                        state.select(index)
                                        true
                                    }
                                } else {
                                    disabled()
                                }
                            }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (entry.iconContent != null) {
                            entry.iconContent.invoke(color)
                        } else if (entry.icon != null) {
                            GlassIcon(entry.icon, color, size = 20.dp)
                        }
                        BasicText(
                            entry.label,
                            style = textStyle.copy(color = color),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                LiquidMenuDivider -> Box(
                    Modifier
                        .fillMaxWidth()
                        .height(DIVIDER_HEIGHT)
                        .then(stagger)
                        .padding(vertical = (DIVIDER_HEIGHT - 0.5.dp) / 2)
                        .background(colors.content.copy(alpha = DIVIDER_ALPHA)),
                )
            }
        }
    }
}

/** Open/close progress, positions and the finger-tracking logic shared by the button and the overlay. */
@Stable
internal class LiquidMenuState(private val scope: CoroutineScope) {
    var isOpen by mutableStateOf(false)
        private set
    var closing by mutableStateOf(false)
        private set
    val progress = Animatable(0f)
    var anchorInWindow by mutableStateOf(Rect.Zero)
    var overlayOrigin by mutableStateOf(Offset.Zero)
    var highlighted by mutableIntStateOf(-1)
        private set
    var items: List<LiquidMenuEntry> = emptyList()
    var haptic: (HapticFeedbackType) -> Unit = {}

    /** Written during layout of the overlay; read by touch handling. */
    var geometry: MenuGeometry? = null

    fun open() {
        if (isOpen && !closing) return
        isOpen = true
        closing = false
        highlighted = -1
        haptic(HapticFeedbackType.TextHandleMove)
        scope.launch { progress.animateTo(1f, spring(dampingRatio = OPEN_DAMPING, stiffness = OPEN_STIFFNESS)) }
    }

    fun close() {
        if (!isOpen || closing) return
        closing = true
        highlighted = -1
        scope.launch {
            progress.animateTo(0f, spring(dampingRatio = 1f, stiffness = CLOSE_STIFFNESS))
            if (closing) {
                isOpen = false
                closing = false
            }
        }
    }

    fun menuContains(window: Offset): Boolean = geometry?.menu?.contains(window - overlayOrigin) == true

    fun hover(window: Offset) {
        if (closing) return
        val index = indexAt(window)
        if (index != highlighted) {
            highlighted = index
            if (index >= 0) haptic(HapticFeedbackType.TextHandleMove)
        }
    }

    fun release(window: Offset) {
        if (closing) return
        val index = indexAt(window)
        when {
            index >= 0 -> select(index)
            anchorInWindow.contains(window) || menuContains(window) -> highlighted = -1
            else -> close()
        }
    }

    fun select(index: Int) {
        val item = items.getOrNull(index) as? LiquidMenuItem ?: return
        if (!item.enabled || closing) return
        haptic(HapticFeedbackType.TextHandleMove)
        close()
        item.onClick()
    }

    private fun indexAt(window: Offset): Int {
        val g = geometry ?: return -1
        val index = g.indexAt(window - overlayOrigin)
        return if ((items.getOrNull(index) as? LiquidMenuItem)?.enabled == true) index else -1
    }
}

/** Where the menu goes, in overlay pixels, plus the item rows for hit testing. */
internal class MenuGeometry(
    val anchor: Rect,
    val menu: Rect,
    val alignRight: Boolean,
    val below: Boolean,
    private val rowTops: FloatArray,
    private val rowBottoms: FloatArray,
) {
    fun indexAt(p: Offset): Int {
        if (!menu.contains(p)) return -1
        val y = p.y - menu.top
        for (i in rowTops.indices) if (y >= rowTops[i] && y < rowBottoms[i]) return i
        return -1
    }
}

private fun menuGeometry(
    anchor: Rect,
    container: IntSize,
    menuWidth: Float,
    menuHeight: Float,
    gap: Float,
    margin: Float,
    insetTop: Float,
    insetBottom: Float,
    itemsTop: Float,
    itemHeight: Float,
    dividerHeight: Float,
    entries: List<LiquidMenuEntry>,
): MenuGeometry {
    val width = menuWidth.coerceAtMost(container.width - 2 * margin).coerceAtLeast(1f)
    val alignRight = anchor.center.x > container.width / 2f
    val left = (if (alignRight) anchor.right - width else anchor.left)
        .coerceAtMost(container.width - margin - width)
        .coerceAtLeast(margin)
    val minTop = insetTop + margin
    val maxBottom = container.height - insetBottom - margin
    val spaceBelow = maxBottom - (anchor.bottom + gap)
    val spaceAbove = (anchor.top - gap) - minTop
    val below = spaceBelow >= menuHeight || spaceBelow >= spaceAbove
    val top = (if (below) anchor.bottom + gap else anchor.top - gap - menuHeight)
        .coerceAtMost(maxBottom - menuHeight)
        .coerceAtLeast(minTop)
    val rowTops = FloatArray(entries.size)
    val rowBottoms = FloatArray(entries.size)
    var y = itemsTop
    entries.forEachIndexed { i, entry ->
        val h = if (entry is LiquidMenuItem) itemHeight else dividerHeight
        rowTops[i] = if (entry is LiquidMenuItem) y else -1f
        rowBottoms[i] = if (entry is LiquidMenuItem) y + h else -1f
        y += h
    }
    return MenuGeometry(anchor, Rect(left, top, left + width, top + menuHeight), alignRight, below, rowTops, rowBottoms)
}

private fun menuHeight(entries: List<LiquidMenuEntry>): Dp =
    MENU_PADDING * 2 + entries.fold(0.dp) { acc, e -> acc + if (e is LiquidMenuItem) ITEM_HEIGHT else DIVIDER_HEIGHT }

private fun lerpRect(a: Rect, b: Rect, t: Float): Rect =
    Rect(lerp(a.left, b.left, t), lerp(a.top, b.top, t), lerp(a.right, b.right, t), lerp(a.bottom, b.bottom, t))

/** Places a popup at the window origin so the overlay and window coordinates match. */
private object WindowOrigin : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset.Zero
}

private val MENU_SHAPE = RoundedCornerShape(22.dp)
private val MENU_GAP = 8.dp
private val MENU_MARGIN = 12.dp
private val MENU_PADDING = 6.dp
private val ITEM_HEIGHT = 44.dp
private val DIVIDER_HEIGHT = 9.dp
private val ITEM_SLIDE = 6.dp

/** Tint of the menu glass: readable over busy content, still glass. */
private const val MENU_TINT = 0.82f
private const val HIGHLIGHT_ALPHA = 0.08f
private const val DIVIDER_ALPHA = 0.12f
private const val DISABLED_ALPHA = 0.5f

/** Bouncy open (≈ 8 % overshoot), calm close. */
private const val OPEN_DAMPING = 0.62f
private const val OPEN_STIFFNESS = 360f
private const val CLOSE_STIFFNESS = 520f

/** The glass fades in over the first quarter of the morph. */
private const val STAGGER_START = 0.2f
private const val STAGGER_STEP = 0.06f
private const val STAGGER_LENGTH = 0.45f
