package org.starficz.commanddeck.ui

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.FactionAPI
import com.fs.starfarer.api.characters.FullName.Gender
import com.fs.starfarer.api.impl.campaign.ids.Factions
import com.fs.starfarer.api.ui.ButtonAPI
import com.fs.starfarer.api.ui.CustomPanelAPI
import com.fs.starfarer.api.ui.CutStyle
import com.fs.starfarer.api.ui.TextFieldAPI
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation
import com.fs.starfarer.api.ui.UIPanelAPI
import com.fs.starfarer.api.util.Misc
import org.lwjgl.input.Keyboard
import org.starficz.commanddeck.state.CommandDeckFeedback
import org.starficz.commanddeck.state.CommandDeckHooks
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.state.PendingFactionPicker
import org.starficz.commanddeck.state.PendingPortraitPicker
import org.starficz.starui.Alignment
import org.starficz.starui.Axis
import org.starficz.starui.ScrollTheme
import org.starficz.starui.Size
import org.starficz.starui.StarUITheme
import org.starficz.starui.TextAlign
import org.starficz.starui.TextOverflow
import org.starficz.starui.UIState
import org.starficz.starui.components.AreaCheckbox
import org.starficz.starui.components.Box
import org.starficz.starui.components.Button
import org.starficz.starui.components.Checkbox
import org.starficz.starui.components.Column
import org.starficz.starui.components.FlowRow
import org.starficz.starui.components.Image
import org.starficz.starui.components.LazyColumn
import org.starficz.starui.components.Row
import org.starficz.starui.components.SectionHeading
import org.starficz.starui.components.Spacer
import org.starficz.starui.components.Text
import org.starficz.starui.components.TextField
import org.starficz.starui.components.key
import org.starficz.starui.modifier.Modifier
import org.starficz.starui.modifier.PaddingValues
import org.starficz.starui.modifier.align
import org.starficz.starui.modifier.background
import org.starficz.starui.modifier.border
import org.starficz.starui.modifier.clickable
import org.starficz.starui.modifier.hoverBackground
import org.starficz.starui.modifier.hoverBorder
import org.starficz.starui.modifier.onHover
import org.starficz.starui.modifier.padding
import org.starficz.starui.modifier.tooltip
import org.starficz.starui.vanilla.ButtonFont
import org.starficz.starui.vanilla.Font
import org.starficz.starui.vanilla.VanillaColors
import org.starficz.starui.vanilla.withAlpha
import java.awt.Color
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Shared theme reserving vanilla scrollbar space globally so right-aligned numbers and borders
 * never collide with the 10px overlay scrollbar gutter.
 */
object CommandDeckTheme {
    val value: StarUITheme = StarUITheme.Default.copy(
        scroll = ScrollTheme(reserveScrollbarSpace = true)
    )
}

/**
 * Shared spacing and slider clearance tokens for Command Deck.
 * Vanilla Slider v/^ grab triangles protrude ~6px outside the track on top, bottom, and
 * left/right at 0%/100%, so slider rows reserve explicit horizontal inset and vertical air.
 */
object DeckSpacing {
    const val PANE_GUTTER = 14f
    const val SECTION_TOP = 14f
    const val SECTION_BOTTOM = 12f
    const val ROW_GAP = 8f
    const val TIGHT_GAP = 5f
    const val SLIDER_PAD_H = 8f
    const val SLIDER_CLEAR_V = 12f
    const val SLIDER_SECTION_TOP = 14f
    const val SLIDER_SIBLING_GAP = 10f
}

/**
 * Throttled vanilla UI audio helper for sliders, mouse-wheel steppers, and direct numeric input.
 */
object CommandDeckAudio {
    private const val TICK_COOLDOWN_NS = 50_000_000L
    private var lastTickNs: Long = 0L

    fun playTick() {
        val now = System.nanoTime()
        if (now - lastTickNs < TICK_COOLDOWN_NS) return
        lastTickNs = now
        try {
            Global.getSoundPlayer()?.playUISound("ui_number_scrolling", 1f, 1f)
        } catch (_: Throwable) {
        }
    }

    fun playConfirm() {
        try {
            Global.getSoundPlayer()?.playUISound("ui_button_pressed", 1f, 1f)
        } catch (_: Throwable) {
        }
    }

    fun playError() {
        try {
            Global.getSoundPlayer()?.playUISound("ui_button_disabled_pressed", 1f, 1f)
        } catch (_: Throwable) {
        }
    }
}

data class FilterChip(
    val id: String,
    val label: String,
    val count: Int? = null
)

/**
 * Vanilla `CutStyle.TOP` horizontal tab strip.
 * Selected tab renders in `VanillaColors.bright` on opaque dark; unselected tabs use `VanillaColors.base`
 * on 60% dark (`withAlpha(153)`).
 *
 * The auto-equal-width overloads rely on StarUILib's exact whole-pixel `Axis.FillMax` distribution.
 */
fun UIPanelAPI.CommandDeckTabs(
    labels: List<String>,
    selectedIndex: Int,
    shortcuts: List<Int?> = emptyList(),
    onSelect: (Int) -> Unit
) {
    Row(Size.fillMaxWidth(height = 20f), spacing = 2f) {
        labels.forEachIndexed { index, label ->
            key(label) {
                val active = index == selectedIndex
                Button(
                    text = label,
                    size = Size.fillMaxSize(weight = 1f),
                    font = ButtonFont.ORBITRON_12_CONDENSED,
                    cutStyle = CutStyle.TOP,
                    color = if (active) VanillaColors.bright else VanillaColors.base,
                    backgroundColor = if (active) VanillaColors.dark.withAlpha(255) else VanillaColors.dark.withAlpha(153),
                    shortcut = shortcuts.getOrNull(index)
                ) {
                    onSelect(index)
                }
            }
        }
    }
}

fun UIPanelAPI.CommandDeckTabs(
    labels: List<String>,
    selected: UIState<Int>,
    shortcuts: List<Int?> = emptyList()
) {
    CommandDeckTabs(
        labels = labels,
        selectedIndex = selected.value,
        shortcuts = shortcuts,
        onSelect = { selected.value = it }
    )
}

/**
 * Equal-width mutually exclusive sub-mode bar built from stateless `AreaCheckbox`es.
 */
fun UIPanelAPI.SubModeStrip(
    modes: List<String>,
    selectedIndex: Int,
    height: Float = 22f,
    spacing: Float = 5f,
    onSelect: (Int) -> Unit
) {
    Row(Size.fillMaxWidth(height = height), spacing = spacing) {
        modes.forEachIndexed { index, label ->
            key(label) {
                AreaCheckbox(
                    text = label,
                    checked = index == selectedIndex,
                    size = Size.fillMaxSize(weight = 1f),
                    contentPadding = PaddingValues.symmetric(horizontal = 8f, vertical = 2f),
                    font = Font.ORBITRON_12_CONDENSED
                ) {
                    onSelect(index)
                }
            }
        }
    }
}

fun UIPanelAPI.SubModeStrip(
    modes: List<String>,
    selected: UIState<Int>,
    height: Float = 22f,
    spacing: Float = 5f
) {
    SubModeStrip(
        modes = modes,
        selectedIndex = selected.value,
        height = height,
        spacing = spacing,
        onSelect = { selected.value = it }
    )
}

/**
 * Wrapped multi-select filter chip bank (`FlowRow` of compact `AreaCheckbox`es with optional counts).
 */
fun UIPanelAPI.FilterChipRow(
    chips: List<FilterChip>,
    selectedIds: Set<String>,
    onToggle: (String) -> Unit,
    spacing: Float = 3f,
    crossAxisSpacing: Float = 3f,
    chipHeight: Float = 22f
) {
    FlowRow(
        size = Size.fillMaxWidth(),
        spacing = spacing,
        crossAxisSpacing = crossAxisSpacing
    ) {
        for (chip in chips) {
            key(chip.id) {
                val text = if (chip.count != null) "${chip.label} (${chip.count})" else chip.label
                AreaCheckbox(
                    text = text,
                    checked = chip.id in selectedIds,
                    size = Size.mixed(Axis.WrapContent, Axis.Exact(chipHeight)),
                    contentPadding = PaddingValues.symmetric(horizontal = 8f, vertical = 2f),
                    font = Font.INSIGNIA_15
                ) {
                    onToggle(chip.id)
                }
            }
        }
    }
}

/**
 * Wrapped single-select radio chip bank (`FlowRow` of compact `AreaCheckbox`es).
 */
fun UIPanelAPI.SingleChipRow(
    chips: List<FilterChip>,
    selectedId: String,
    onSelect: (String) -> Unit,
    spacing: Float = 3f,
    crossAxisSpacing: Float = 3f,
    chipHeight: Float = 22f
) {
    FlowRow(
        size = Size.fillMaxWidth(),
        spacing = spacing,
        crossAxisSpacing = crossAxisSpacing
    ) {
        for (chip in chips) {
            key(chip.id) {
                val text = if (chip.count != null) "${chip.label} (${chip.count})" else chip.label
                AreaCheckbox(
                    text = text,
                    checked = chip.id == selectedId,
                    size = Size.mixed(Axis.WrapContent, Axis.Exact(chipHeight)),
                    contentPadding = PaddingValues.symmetric(horizontal = 8f, vertical = 2f),
                    font = Font.INSIGNIA_15
                ) {
                    onSelect(chip.id)
                }
            }
        }
    }
}

/**
 * Vanilla guarded button: stays in place greyed out when [reason] is non-null, with a reserved
 * 20px negative-colour reason line below so surrounding layout never shifts.
 */
fun UIPanelAPI.GuardedButton(
    text: String,
    reason: String?,
    size: Size = Size.exact(140f, 20f),
    cutStyle: CutStyle = CutStyle.ALL,
    color: Color = VanillaColors.base,
    backgroundColor: Color = VanillaColors.dark,
    tooltip: String? = null,
    tooltipLocation: TooltipLocation = TooltipLocation.ABOVE,
    reserveReasonLine: Boolean = true,
    onClick: () -> Unit
): ButtonAPI {
    lateinit var button: ButtonAPI
    val effectiveTooltip = tooltip ?: reason
    val btnModifier = if (effectiveTooltip != null) {
        Modifier.tooltip(
            text = effectiveTooltip,
            width = 350f,
            location = tooltipLocation,
            bgAlpha = 1f
        )
    } else {
        Modifier
    }

    if (!reserveReasonLine) {
        return Button(
            text = text,
            size = size,
            modifier = btnModifier,
            color = color,
            backgroundColor = backgroundColor,
            font = ButtonFont.ORBITRON_12_CONDENSED,
            cutStyle = cutStyle,
            enabled = reason == null,
            onClick = onClick
        )
    }

    Column(spacing = 5f) {
        button = Button(
            text = text,
            size = size,
            modifier = btnModifier,
            color = color,
            backgroundColor = backgroundColor,
            font = ButtonFont.ORBITRON_12_CONDENSED,
            cutStyle = cutStyle,
            enabled = reason == null,
            onClick = onClick
        )
        Box(Size.mixed(Axis.WrapContent, Axis.Exact(20f))) {
            if (reason != null) {
                Text(
                    text = reason,
                    font = Font.INSIGNIA_15,
                    color = VanillaColors.negative,
                    modifier = Modifier.align(Alignment.CenterLeft)
                )
            }
        }
    }
    return button
}

private fun stepClamped(value: Long, dir: Long, delta: Long, min: Long, max: Long): Long {
    val absDelta = if (delta == Long.MIN_VALUE) Long.MAX_VALUE else abs(delta)
    if (absDelta == 0L || dir == 0L) return value.coerceIn(min, max)
    return if (dir > 0L) {
        if (value >= max) max
        else if (max - value <= absDelta) max
        else (value + absDelta).coerceIn(min, max)
    } else {
        if (value <= min) min
        else if (value - min <= absDelta) min
        else (value - absDelta).coerceIn(min, max)
    }
}

/**
 * Parses a player-entered numeric string supporting grouping commas, trailing `c`, `%`, or `op`
 * suffixes, and shorthand multipliers `k`/`m`/`b` (including decimals like `1.5m` or `250k`).
 *
 * When [allowRelativeSign] is true and trimmed input begins with explicit `+` or `-`, the parsed
 * value is applied as a relative delta against [current]; otherwise it sets an exact target value.
 * Result is clamped to [min]..[max], or returns `null` if unparseable, empty, or non-finite.
 */
fun parseNumberInput(
    raw: String,
    current: Long,
    min: Long,
    max: Long,
    allowRelativeSign: Boolean = min >= 0L
): Long? {
    var s = raw.trim()
    if (s.isEmpty()) return null

    val isRelative = allowRelativeSign && (s.startsWith("+") || s.startsWith("-"))
    s = s.replace(",", "").trim()

    s = when {
        s.length >= 2 && s.endsWith("op", ignoreCase = true) -> s.dropLast(2).trim()
        s.endsWith("%") -> s.dropLast(1).trim()
        s.endsWith("c", ignoreCase = true) -> s.dropLast(1).trim()
        else -> s
    }
    if (s.isEmpty()) return null

    var multiplier = 1.0
    var hasMultiplier = false
    when (s.last().lowercaseChar()) {
        'k' -> {
            multiplier = 1_000.0
            hasMultiplier = true
            s = s.dropLast(1).trim()
        }
        'm' -> {
            multiplier = 1_000_000.0
            hasMultiplier = true
            s = s.dropLast(1).trim()
        }
        'b' -> {
            multiplier = 1_000_000_000.0
            hasMultiplier = true
            s = s.dropLast(1).trim()
        }
    }
    if (s.isEmpty()) return null

    if (!hasMultiplier && !s.contains('.') && !s.contains('e', ignoreCase = true)) {
        val parsed = s.toLongOrNull() ?: return null
        return if (isRelative) {
            val dir = if (parsed >= 0L) 1L else -1L
            val mag = if (parsed == Long.MIN_VALUE) Long.MAX_VALUE else abs(parsed)
            stepClamped(current, dir, mag, min, max)
        } else {
            parsed.coerceIn(min, max)
        }
    }

    val parsedDouble = s.toDoubleOrNull() ?: return null
    if (!parsedDouble.isFinite()) return null
    val scaled = parsedDouble * multiplier
    if (!scaled.isFinite()) return null
    val resultDouble = if (isRelative) current.toDouble() + scaled else scaled
    if (!resultDouble.isFinite()) return null
    return resultDouble.coerceIn(min.toDouble(), max.toDouble()).roundToLong().coerceIn(min, max)
}

/**
 * Editable numeric stepper (`[-]` `[ value ]` `[+]`) with Shift (`bigStep`) and Ctrl (`hugeStep`)
 * multipliers on click or mouse wheel, plus direct shorthand typing (`k`/`m`/`b` and optional
 * `+/-` relative delta) committed on Enter.
 */
fun UIPanelAPI.NumberField(
    value: Long,
    draft: UIState<String>,
    min: Long = 0L,
    max: Long = Long.MAX_VALUE / 2,
    step: Long = 1L,
    bigStep: Long = step * 10L,
    hugeStep: Long = step * 100L,
    fieldWidth: Float = 76f,
    placeholder: String? = null,
    allowRelativeSign: Boolean = min >= 0L,
    enabled: Boolean = true,
    buttonColor: Color = VanillaColors.base,
    buttonBgColor: Color = VanillaColors.dark,
    format: (Long) -> String = { formatInt(it) },
    tooltipExtra: String? = null,
    onCommit: (Long) -> Unit
) {
    val tipMod = Modifier.tooltip(
        width = 340f,
        location = TooltipLocation.ABOVE,
        bgAlpha = 1f
    ) {
        addPara("Quick Adjust (Click -/+ or Scroll)", VanillaColors.base, 0f)
        addPara("  Normal: %s", 4f, VanillaColors.highlight, "+/-${formatInt(step)}")
        addPara("  Shift: %s", 2f, VanillaColors.highlight, "+/-${formatInt(bigStep)}")
        addPara("  Ctrl: %s", 2f, VanillaColors.highlight, "+/-${formatInt(hugeStep)}")
        addPara("Direct Input", VanillaColors.base, 8f)
        addPara("  Type a value and press %s to apply.", 4f, VanillaColors.highlight, "Enter")
        val showShorthand = max >= 1000L || min == Long.MIN_VALUE || abs(min) >= 1000L
        if (showShorthand && allowRelativeSign) {
            addPara("  Supports %s (e.g. %s) or %s to adjust.", 2f, VanillaColors.highlight, "k/m/b", "1.5m", "+/-")
        } else if (showShorthand) {
            addPara("  Supports %s shorthand (e.g. %s).", 2f, VanillaColors.highlight, "k/m/b", "250k")
        } else if (allowRelativeSign) {
            addPara("  Supports %s to adjust relative to current value.", 2f, VanillaColors.highlight, "+/-")
        }
        if (!tooltipExtra.isNullOrBlank()) {
            addPara(tooltipExtra, VanillaColors.gray, 6f)
        }
    }

    fun commitStep(dir: Long, ctrl: Boolean, shift: Boolean, playWheelTick: Boolean = false) {
        val delta = when {
            ctrl -> hugeStep
            shift -> bigStep
            else -> step
        }
        val next = stepClamped(value, dir, delta, min, max)
        draft.value = format(next)
        if (next != value) {
            if (playWheelTick) CommandDeckAudio.playTick()
            onCommit(next)
        }
    }

    val wheelMod = Modifier.onHover { event ->
        if (!enabled || event.isConsumed || !event.isMouseScrollEvent || event.eventValue == 0) return@onHover
        val dir = if (event.eventValue > 0) 1L else -1L
        commitStep(dir, event.isCtrlDown, event.isShiftDown, playWheelTick = true)
        event.consume()
    }

    Row(verticalAlignment = Alignment.CenterVertically, spacing = 3f, modifier = wheelMod) {
        Button(
            text = "-",
            size = Size.exact(20f, 20f),
            contentPadding = PaddingValues.Zero,
            color = buttonColor,
            backgroundColor = buttonBgColor,
            cutStyle = CutStyle.ALL,
            enabled = enabled && value > min,
            modifier = tipMod
        ) {
            val ctrl = Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL)
            val shift = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT)
            commitStep(-1L, ctrl, shift)
        }

        val field = TextField(
            bind = draft,
            size = Size.exact(fieldWidth, 20f),
            contentPadding = PaddingValues.symmetric(horizontal = 4f, vertical = 0f),
            font = Font.INSIGNIA_15,
            placeholder = placeholder,
            enabled = enabled,
            modifier = tipMod,
            onSubmit = { raw ->
                val parsed = parseNumberInput(raw, value, min, max, allowRelativeSign)
                if (parsed != null) {
                    CommandDeckAudio.playConfirm()
                    draft.value = format(parsed)
                    onCommit(parsed)
                } else {
                    CommandDeckAudio.playError()
                    CommandDeckFeedback.reportError("Invalid number: \"$raw\"")
                    draft.value = format(value)
                }
            }
        )

        val formatted = format(value)
        if (!field.hasFocus() && draft.peek() != formatted) {
            draft.value = formatted
        }

        Button(
            text = "+",
            size = Size.exact(20f, 20f),
            contentPadding = PaddingValues.Zero,
            color = buttonColor,
            backgroundColor = buttonBgColor,
            cutStyle = CutStyle.ALL,
            enabled = enabled && value < max,
            modifier = tipMod
        ) {
            val ctrl = Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL)
            val shift = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT)
            commitStep(1L, ctrl, shift)
        }
    }
}

/**
 * [Int] convenience overload delegating to the [Long] [NumberField].
 */
fun UIPanelAPI.NumberField(
    value: Int,
    draft: UIState<String>,
    min: Int = 0,
    max: Int = Int.MAX_VALUE / 2,
    step: Int = 1,
    bigStep: Int = step * 10,
    hugeStep: Int = step * 100,
    fieldWidth: Float = 76f,
    placeholder: String? = null,
    allowRelativeSign: Boolean = min >= 0,
    enabled: Boolean = true,
    buttonColor: Color = VanillaColors.base,
    buttonBgColor: Color = VanillaColors.dark,
    format: (Int) -> String = { formatInt(it) },
    tooltipExtra: String? = null,
    onCommit: (Int) -> Unit
) {
    NumberField(
        value = value.toLong(),
        draft = draft,
        min = min.toLong(),
        max = max.toLong(),
        step = step.toLong(),
        bigStep = bigStep.toLong(),
        hugeStep = hugeStep.toLong(),
        fieldWidth = fieldWidth,
        placeholder = placeholder,
        allowRelativeSign = allowRelativeSign,
        enabled = enabled,
        buttonColor = buttonColor,
        buttonBgColor = buttonBgColor,
        format = { format(it.toInt()) },
        tooltipExtra = tooltipExtra,
        onCommit = { onCommit(it.toInt()) }
    )
}

/**
 * Live search bar with inline clear `X` button and optional trailing controls.
 * Registers itself as the active tab's `Ctrl+F` target when [registerForCtrlF] is true.
 */
fun UIPanelAPI.SearchBar(
    query: UIState<String>,
    placeholder: String = "Search...",
    size: Size = Size.fillMaxWidth(),
    registerForCtrlF: Boolean = true,
    onSubmit: ((String) -> Unit)? = null,
    trailing: (CustomPanelAPI.() -> Unit)? = null
): TextFieldAPI {
    lateinit var field: TextFieldAPI
    Row(size = size, verticalAlignment = Alignment.CenterVertically, spacing = 5f) {
        field = TextField(
            bind = query,
            size = Size.fillMaxWidth(height = 22f, weight = 1f),
            contentPadding = PaddingValues.symmetric(horizontal = 6f, vertical = 1f),
            font = Font.INSIGNIA_15,
            placeholder = placeholder,
            onSubmit = onSubmit
        )
        if (registerForCtrlF) {
            CommandDeckState.registerActiveSearchField(field)
        }
        Box(Size.exact(22f, 22f)) {
            val hasText = query.value.isNotEmpty()
            Button(
                text = "X",
                size = Size.exact(22f, 22f),
                contentPadding = PaddingValues.Zero,
                cutStyle = CutStyle.ALL,
                enabled = hasText
            ) {
                query.value = ""
            }
        }
        if (trailing != null) {
            trailing()
        }
    }
    return field
}

/**
 * Standard vanilla empty-state line placed beneath a kept `SectionHeading`.
 */
fun UIPanelAPI.EmptyStateLine(
    message: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = message,
        size = Size.fillMaxWidth(),
        modifier = modifier.padding(vertical = 6f),
        font = Font.INSIGNIA_15,
        color = VanillaColors.gray
    )
}

/**
 * Verifies a sprite is loaded with positive dimensions before passing it to `Image`, avoiding
 * Starsector's 0x0 empty hole or missing-texture crash on unloaded mod sprites.
 */
fun safeSpritePath(path: String?): String? {
    if (path.isNullOrBlank()) return null
    return try {
        val sprite = Global.getSettings().getSprite(path)
        if (sprite != null && sprite.width > 0f && sprite.height > 0f) path else null
    } catch (_: Throwable) {
        null
    }
}

fun formatInt(value: Long): String = String.format(Locale.US, "%,d", value)

fun formatInt(value: Int): String = formatInt(value.toLong())

fun formatCredits(value: Long): String = "${formatInt(value)}c"

fun formatCompactCredits(value: Long): String {
    val absVal = kotlin.math.abs(value)
    return when {
        absVal >= 1_000_000_000L -> String.format(Locale.US, "%.2fBc", value / 1_000_000_000.0)
        absVal >= 10_000_000L -> String.format(Locale.US, "%.1fMc", value / 1_000_000.0)
        else -> formatCredits(value)
    }
}

/**
 * Formats a Starsector faction name cleanly for UI headings, lists, and selectors:
 * returns "Player" for the player faction (instead of vanilla's possessive "Your"),
 * "None" for null, and capitalized displayName (or id) via `Misc.ucFirst` otherwise.
 */
fun formatFactionName(faction: FactionAPI?): String {
    if (faction == null) return "None"
    if (faction.isPlayerFaction) return "Player"
    val raw = faction.displayName?.takeIf { it.isNotBlank() } ?: faction.id
    return Misc.ucFirst(raw)
}

/**
 * Compact vanilla faction selector row (`Label: <Faction Name>` + `Change...` button) opening the
 * shared [PendingFactionPicker] dialog. Avoids non-vanilla dropdowns across Tab 3D, Tab 4, and Tab 7.
 */
fun UIPanelAPI.FactionSelectorRow(
    label: String,
    selectedFactionId: String?,
    allowAllOption: Boolean = false,
    includeHidden: Boolean = false,
    dialogTitle: String = "Select Faction",
    buttonText: String = "Change...",
    buttonWidth: Float = 86f,
    onSelect: (String?) -> Unit
) {
    val faction = selectedFactionId?.let { Global.getSector()?.getFaction(it) }
    val displayText = when {
        faction != null -> formatFactionName(faction)
        allowAllOption -> "All Factions"
        else -> selectedFactionId ?: "None"
    }
    val displayColor = faction?.baseUIColor ?: VanillaColors.highlight

    Row(Size.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, spacing = 5f) {
        Text("$label:", font = Font.INSIGNIA_15, color = VanillaColors.gray)
        Text(
            text = displayText,
            size = Size.fillMaxWidth(weight = 1f),
            font = Font.INSIGNIA_15,
            color = displayColor,
            overflow = TextOverflow.Ellipsis
        )
        Button(
            text = buttonText,
            size = Size.exact(buttonWidth, 20f),
            cutStyle = CutStyle.ALL
        ) {
            CommandDeckFeedback.pickFaction(
                title = dialogTitle,
                allowAllOption = allowAllOption,
                includeHidden = includeHidden,
                selectedFactionId = selectedFactionId,
                onSelect = onSelect
            )
        }
    }
}

/**
 * Content rendered inside the stacked `Dialog` when [CommandDeckState.pendingFactionPicker] is active.
 */
fun UIPanelAPI.FactionPickerDialogContent(
    picker: PendingFactionPicker,
    onDismiss: () -> Unit
) {
    Column(Size.fillMaxSize(), spacing = 0f) {
        SectionHeading(picker.title)
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
        val pickerSearch = SearchBar(
            query = CommandDeckState.factionPickerSearch,
            placeholder = "Search faction name or ID...",
            registerForCtrlF = false,
            trailing = {
                Checkbox(
                    text = "Hidden",
                    bind = CommandDeckState.factionPickerShowHidden
                )
            }
        )
        CommandDeckState.registerFactionPickerSearchField(pickerSearch)
        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        if (picker.allowAllOption) {
            val allSelected = picker.selectedFactionId == null
            Row(
                size = Size.fillMaxWidth(height = 36f),
                verticalAlignment = Alignment.CenterVertically,
                spacing = DeckSpacing.TIGHT_GAP,
                modifier = Modifier
                    .background(if (allSelected) VanillaColors.dark else VanillaColors.panel)
                    .border(VanillaColors.dark, 1f)
                    .hoverBackground()
                    .hoverBorder()
                    .padding(horizontal = 10f, vertical = 5f)
                    .tooltip(
                        text = "Include entries from all factions.",
                        width = 260f,
                        location = TooltipLocation.LEFT,
                        bgAlpha = 1f
                    )
                    .clickable {
                        CommandDeckAudio.playConfirm()
                        onDismiss()
                        picker.onSelect(null)
                    }
            ) {
                Text(
                    text = "All Factions",
                    size = Size.fillMaxWidth(weight = 1f),
                    font = Font.INSIGNIA_15,
                    color = if (allSelected) VanillaColors.bright else VanillaColors.base,
                    overflow = TextOverflow.Ellipsis
                )
                Text("Any", font = Font.INSIGNIA_15, color = VanillaColors.gray)
            }
            Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))
        }

        // Isolated list scope reading search + showHidden without rebuilding SearchBar.
        Box(Size.fillMaxSize()) {
            val query = CommandDeckState.factionPickerSearch.value.trim().lowercase(Locale.ROOT)
            val showHidden = CommandDeckState.factionPickerShowHidden.value
            val factions = (Global.getSector()?.allFactions ?: emptyList())
                .asSequence()
                .filter { showHidden || it.isShowInIntelTab || it.isPlayerFaction || it.id == picker.selectedFactionId }
                .filter { f ->
                    query.isEmpty() ||
                        formatFactionName(f).lowercase(Locale.ROOT).contains(query) ||
                        f.displayName.lowercase(Locale.ROOT).contains(query) ||
                        f.id.lowercase(Locale.ROOT).contains(query)
                }
                .sortedBy { formatFactionName(it).lowercase(Locale.ROOT) }
                .toList()

            if (factions.isEmpty()) {
                EmptyStateLine("No matching factions.")
            } else {
                LazyColumn(
                    items = factions,
                    size = Size.fillMaxSize(),
                    itemHeight = 37f,
                    key = { it.id },
                    spacing = 3f,
                    fitWholeRows = true
                ) { faction ->
                    val selected = faction.id == picker.selectedFactionId
                    val crestPath = safeSpritePath(faction.crest)
                    Box(Size.fillMaxSize()) {
                        Row(
                            size = Size.fillMaxWidth(height = 36f),
                            verticalAlignment = Alignment.CenterVertically,
                            spacing = 5f,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .background(if (selected) VanillaColors.dark else VanillaColors.panel)
                                .border(VanillaColors.dark, 1f)
                                .hoverBackground()
                                .hoverBorder()
                                .padding(horizontal = 10f, vertical = 5f)
                                .tooltip(width = 360f, location = TooltipLocation.LEFT, bgAlpha = 1f) {
                                    populateFactionTooltip(faction, width = 360f)
                                }
                                .clickable {
                                    CommandDeckAudio.playConfirm()
                                    onDismiss()
                                    picker.onSelect(faction.id)
                                }
                        ) {
                            if (crestPath != null) {
                                Image(crestPath, Size.exact(24f, 24f))
                            }
                            Text(
                                text = formatFactionName(faction),
                                size = Size.fillMaxWidth(weight = 1f),
                                font = Font.INSIGNIA_15,
                                color = faction.baseUIColor,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = faction.id,
                                size = Size.exact(140f, 18f),
                                font = Font.INSIGNIA_15,
                                color = VanillaColors.gray,
                                textAlign = TextAlign.Right,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

private object PortraitPoolCache {
    private val cache = HashMap<Triple<String, String, String?>, List<String>>()

    init {
        CommandDeckHooks.registerResetCallback { cache.clear() }
    }

    fun getPortraits(pool: String, gender: String, contextFactionId: String?): List<String> {
        val key = Triple(pool, gender, if (pool == "faction") contextFactionId else null)
        cache[key]?.let { return it }

        val sector = Global.getSector() ?: return emptyList()
        val includeMale = gender == "all" || gender == "male"
        val includeFemale = gender == "all" || gender == "female"
        val paths = LinkedHashSet<String>()

        fun addFactionPortraits(faction: FactionAPI) {
            if (includeMale) {
                faction.getPortraits(Gender.MALE)?.items?.let { paths.addAll(it) }
                faction.factionSpec?.getAllPortraits(Gender.MALE)?.let { paths.addAll(it) }
            }
            if (includeFemale) {
                faction.getPortraits(Gender.FEMALE)?.items?.let { paths.addAll(it) }
                faction.factionSpec?.getAllPortraits(Gender.FEMALE)?.let { paths.addAll(it) }
            }
        }

        fun addStandardNewGamePortraits() {
            val playerSpec = sector.playerFaction?.factionSpec ?: return
            if (includeMale) {
                playerSpec.malePortraitForNewGame?.let { paths.addAll(it) }
            }
            if (includeFemale) {
                playerSpec.femalePortraitForNewGame?.let { paths.addAll(it) }
            }
        }

        when (pool) {
            "faction" -> {
                val faction = contextFactionId?.let { sector.getFaction(it) }
                if (faction != null) {
                    addFactionPortraits(faction)
                }
                if (paths.isEmpty()) {
                    addStandardNewGamePortraits()
                }
            }
            "all" -> {
                addStandardNewGamePortraits()
                for (faction in sector.allFactions) {
                    addFactionPortraits(faction)
                }
            }
            else -> {
                addStandardNewGamePortraits()
                if (paths.isEmpty()) {
                    sector.playerFaction?.let { addFactionPortraits(it) }
                }
            }
        }

        val validated = paths.mapNotNull { safeSpritePath(it) }
        cache[key] = validated
        return validated
    }
}

/**
 * Content rendered inside the stacked opaque `Dialog(640x500)` when [CommandDeckState.pendingPortraitPicker]
 * is active. Supports Standard, All Factions, and optional context-faction portrait pools filtered by gender.
 */
fun UIPanelAPI.PortraitPickerDialogContent(
    picker: PendingPortraitPicker,
    onDismiss: () -> Unit
) {
    val contextFaction = picker.contextFactionId
        ?.takeIf { it.isNotBlank() && it != Factions.PLAYER }
        ?.let { Global.getSector()?.getFaction(it) }

    Column(Size.fillMaxSize(), spacing = 0f) {
        SectionHeading(picker.title)
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        // Pool selector row
        Box(Size.fillMaxWidth(height = 22f)) {
            val activePool = CommandDeckState.portraitPickerPool.value
            val poolChips = buildList {
                if (contextFaction != null) {
                    add(FilterChip("faction", formatFactionName(contextFaction)))
                }
                add(FilterChip("standard", "Standard"))
                add(FilterChip("all", "All Factions"))
            }
            val effectivePool = if (activePool == "faction" && contextFaction == null) "standard" else activePool
            SingleChipRow(
                chips = poolChips,
                selectedId = effectivePool,
                onSelect = { CommandDeckState.portraitPickerPool.value = it }
            )
        }

        Spacer(Size.exact(1f, DeckSpacing.TIGHT_GAP))

        // Gender selector + portrait count row
        Box(Size.fillMaxWidth(height = 22f)) {
            val activePool = CommandDeckState.portraitPickerPool.value
            val effectivePool = if (activePool == "faction" && contextFaction == null) "standard" else activePool
            val activeGender = CommandDeckState.portraitPickerGender.value
            val count = PortraitPoolCache.getPortraits(effectivePool, activeGender, picker.contextFactionId).size

            Row(Size.fillMaxWidth(height = 22f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.ROW_GAP) {
                Box(Size.fillMaxWidth(height = 22f, weight = 1f)) {
                    SingleChipRow(
                        chips = listOf(
                            FilterChip("all", "All"),
                            FilterChip("male", "Male"),
                            FilterChip("female", "Female")
                        ),
                        selectedId = activeGender,
                        onSelect = { CommandDeckState.portraitPickerGender.value = it }
                    )
                }
                Text(
                    text = "$count portraits",
                    font = Font.INSIGNIA_15,
                    color = VanillaColors.gray
                )
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Scrollable 8-column portrait grid (whole-row snapped, 1px bottom border safe)
        Box(Size.fillMaxSize()) {
            val activePool = CommandDeckState.portraitPickerPool.value
            val effectivePool = if (activePool == "faction" && contextFaction == null) "standard" else activePool
            val activeGender = CommandDeckState.portraitPickerGender.value
            val portraits = PortraitPoolCache.getPortraits(effectivePool, activeGender, picker.contextFactionId)

            if (portraits.isEmpty()) {
                EmptyStateLine("No portraits available for this filter.")
            } else {
                val rows = portraits.chunked(8)
                LazyColumn(
                    items = rows,
                    size = Size.fillMaxSize(),
                    itemHeight = 73f,
                    key = { it.first() },
                    spacing = 5f,
                    fitWholeRows = true
                ) { rowPaths ->
                    Box(Size.fillMaxSize()) {
                        Row(
                            size = Size.exact(612f, 66f),
                            verticalAlignment = Alignment.Top,
                            spacing = 12f,
                            modifier = Modifier.align(Alignment.TopCenter)
                        ) {
                            for (path in rowPaths) {
                                key(path) {
                                    val selected = path == picker.currentSprite
                                    Box(
                                        size = Size.exact(66f, 66f),
                                        modifier = Modifier
                                            .background(if (selected) VanillaColors.dark else VanillaColors.panel)
                                            .border(if (selected) VanillaColors.bright else VanillaColors.dark, 1f)
                                            .hoverBorder(VanillaColors.bright, 1f)
                                            .clickable {
                                                CommandDeckAudio.playConfirm()
                                                onDismiss()
                                                picker.onSelect(path)
                                            }
                                    ) {
                                        Image(
                                            spritePath = path,
                                            size = Size.exact(64f, 64f),
                                            modifier = Modifier.align(Alignment.Center)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
