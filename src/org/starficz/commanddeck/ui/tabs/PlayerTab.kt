package org.starficz.commanddeck.ui.tabs

import com.fs.starfarer.api.GameState
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.impl.campaign.ids.Commodities
import com.fs.starfarer.api.impl.campaign.ids.Factions
import com.fs.starfarer.api.ui.CutStyle
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation
import com.fs.starfarer.api.ui.UIPanelAPI
import org.starficz.commanddeck.actions.OfficerActions
import org.starficz.commanddeck.actions.PlayerActions
import org.starficz.commanddeck.state.CommandDeckFeedback
import org.starficz.commanddeck.state.CommandDeckHooks
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.ui.CommandDeckAudio
import org.starficz.commanddeck.ui.DeckSpacing
import org.starficz.commanddeck.ui.NumberField
import org.starficz.commanddeck.ui.formatCredits
import org.starficz.commanddeck.ui.formatInt
import org.starficz.commanddeck.ui.safeSpritePath
import org.starficz.starui.Alignment
import org.starficz.starui.Overflow
import org.starficz.starui.Size
import org.starficz.starui.TextOverflow
import org.starficz.starui.UIState
import org.starficz.starui.components.Box
import org.starficz.starui.components.Button
import org.starficz.starui.components.Column
import org.starficz.starui.components.FlexSpacer
import org.starficz.starui.components.Image
import org.starficz.starui.components.ProgressBar
import org.starficz.starui.components.Row
import org.starficz.starui.components.SectionHeading
import org.starficz.starui.components.SkillIcon
import org.starficz.starui.components.SkillTooltip
import org.starficz.starui.components.Slider
import org.starficz.starui.components.Spacer
import org.starficz.starui.components.Text
import org.starficz.starui.components.key
import org.starficz.starui.modifier.Modifier
import org.starficz.starui.modifier.align
import org.starficz.starui.modifier.border
import org.starficz.starui.modifier.clickable
import org.starficz.starui.modifier.hoverBorder
import org.starficz.starui.modifier.onFirstLayout
import org.starficz.starui.modifier.padding
import org.starficz.starui.modifier.tooltip
import org.starficz.starui.vanilla.Font
import org.starficz.starui.vanilla.VanillaColors
import java.awt.Color
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Transient UI state for PlayerTab (NumberField drafts and live Slider states).
 * Reset automatically on game load via CommandDeckHooks; never written inside builders.
 */
private object PlayerTabState {
    // NumberField drafts
    val creditsDraft: UIState<String> = UIState("")
    val suppliesDraft: UIState<String> = UIState("")
    val fuelDraft: UIState<String> = UIState("")
    val crewDraft: UIState<String> = UIState("")
    val marinesDraft: UIState<String> = UIState("")
    val xpDraft: UIState<String> = UIState("")
    val spDraft: UIState<String> = UIState("")
    val storyDraft: UIState<String> = UIState("")

    enum class ActiveSlider {
        SUPPLIES,
        FUEL,
        CREW,
        MARINES,
        MARINE_XP,
        LEVEL
    }

    // Live Slider values and upper bounds (isolated from revision.value so dragging never self-rebuilds)
    val suppliesSlider: UIState<Float> = UIState(0f)
    val suppliesSliderMax: UIState<Float> = UIState(0f)
    val fuelSlider: UIState<Float> = UIState(0f)
    val fuelSliderMax: UIState<Float> = UIState(0f)
    val crewSlider: UIState<Float> = UIState(0f)
    val crewSliderMax: UIState<Float> = UIState(0f)
    val crewAvailableBerths: UIState<Int> = UIState(0)
    val marinesSlider: UIState<Float> = UIState(0f)
    val marinesSliderMax: UIState<Float> = UIState(0f)
    val marinesAvailableBerths: UIState<Int> = UIState(0)
    val marineXpFraction: UIState<Float> = UIState(0f)
    val hasMarines: UIState<Boolean> = UIState(false)
    val levelSlider: UIState<Float> = UIState(1f)

    private var activeDragSlider: ActiveSlider? = null

    init {
        PlayerActions.onMarineStateChanged = {
            if (activeDragSlider != ActiveSlider.MARINE_XP) {
                syncMarineXpFromGame()
            }
        }

        PlayerActions.onPlayerStateChanged = {
            syncAllSlidersFromGame(updateRanges = true, skipSlider = activeDragSlider)
        }

        // Keep sibling sliders synced immediately (e.g. Crew drag updates available Marine berths live)
        // while never rewriting the actively dragged slider's own range or value mid-drag.
        CommandDeckState.revision.observeForever {
            syncAllSlidersFromGame(updateRanges = true, skipSlider = activeDragSlider)
        }

        CommandDeckHooks.registerResetCallback {
            reset()
        }
    }

    inline fun duringDrag(slider: ActiveSlider, block: () -> Unit) {
        val prev = activeDragSlider
        activeDragSlider = slider
        try {
            block()
        } finally {
            activeDragSlider = prev
        }
    }

    fun syncMarineXpFromGame() {
        val status = PlayerActions.getMarineStatus()
        val nowHasMarines = status.count > 0
        if (hasMarines.peek() != nowHasMarines) {
            hasMarines.value = nowHasMarines
        }
        val target = (status.xpPercent / 100f).coerceIn(0f, 1f)
        if (abs(marineXpFraction.peek() - target) >= 0.005f || !nowHasMarines) {
            marineXpFraction.value = if (nowHasMarines) target else 0f
        }
    }

    fun syncAllSlidersFromGame(updateRanges: Boolean = true, skipSlider: ActiveSlider? = null) {
        if (Global.getCurrentState() != GameState.CAMPAIGN) return
        val sector = Global.getSector() ?: return
        val fleet = sector.playerFleet ?: return
        val cargo = fleet.cargo

        if (skipSlider != ActiveSlider.SUPPLIES) {
            val supCur = cargo.supplies.coerceAtLeast(0f)
            val supCap = cargo.maxCapacity.coerceAtLeast(0f)
            val supMax = maxOf(supCap, supCur)
            if (updateRanges && abs(suppliesSliderMax.peek() - supMax) >= 0.5f) {
                suppliesSliderMax.value = supMax
            }
            if (abs(suppliesSlider.peek() - supCur) >= 0.5f) {
                suppliesSlider.value = supCur
            }
        }

        if (skipSlider != ActiveSlider.FUEL) {
            val fuelCur = cargo.fuel.coerceAtLeast(0f)
            val fuelCap = cargo.maxFuel.coerceAtLeast(0f)
            val fuelMax = maxOf(fuelCap, fuelCur)
            if (updateRanges && abs(fuelSliderMax.peek() - fuelMax) >= 0.5f) {
                fuelSliderMax.value = fuelMax
            }
            if (abs(fuelSlider.peek() - fuelCur) >= 0.5f) {
                fuelSlider.value = fuelCur
            }
        }

        if (skipSlider != ActiveSlider.CREW) {
            val crewTotals = PlayerActions.getCrewTotals(fleet)
            val curMarines = cargo.marines.coerceAtLeast(0)
            val freeForCrew = (crewTotals.maxBerths - curMarines).coerceAtLeast(0)
            val availableCrewBerths = if (crewTotals.maxRequired > 0) {
                minOf(crewTotals.maxRequired, freeForCrew)
            } else {
                freeForCrew
            }
            val crewCur = crewTotals.current.coerceAtLeast(0)
            val crewMax = maxOf(crewCur, availableCrewBerths).toFloat()
            if (crewAvailableBerths.peek() != availableCrewBerths) {
                crewAvailableBerths.value = availableCrewBerths
            }
            if (updateRanges && abs(crewSliderMax.peek() - crewMax) >= 0.5f) {
                crewSliderMax.value = crewMax
            }
            if (abs(crewSlider.peek() - crewCur.toFloat()) >= 0.5f) {
                crewSlider.value = crewCur.toFloat()
            }
        }

        if (skipSlider != ActiveSlider.MARINES) {
            val maxBerths = cargo.maxPersonnel.roundToInt().coerceAtLeast(0)
            val curCrew = cargo.crew.coerceAtLeast(0)
            val marCur = cargo.marines.coerceAtLeast(0)
            val availableMarineBerths = (maxBerths - curCrew).coerceAtLeast(0)
            val marMax = maxOf(marCur, availableMarineBerths).toFloat()
            if (marinesAvailableBerths.peek() != availableMarineBerths) {
                marinesAvailableBerths.value = availableMarineBerths
            }
            if (updateRanges && abs(marinesSliderMax.peek() - marMax) >= 0.5f) {
                marinesSliderMax.value = marMax
            }
            if (abs(marinesSlider.peek() - marCur.toFloat()) >= 0.5f) {
                marinesSlider.value = marCur.toFloat()
            }
        }

        if (skipSlider != ActiveSlider.MARINE_XP) {
            syncMarineXpFromGame()
        }

        if (skipSlider != ActiveSlider.LEVEL) {
            val plugin = Global.getSettings().levelupPlugin
            val maxLvl = plugin.maxLevel.coerceAtLeast(1)
            val curLvl = (sector.playerStats?.level ?: 1).coerceIn(1, maxLvl).toFloat()
            if (abs(levelSlider.peek() - curLvl) >= 0.5f) {
                levelSlider.value = curLvl
            }
        }
    }

    fun reset() {
        creditsDraft.value = ""
        suppliesDraft.value = ""
        fuelDraft.value = ""
        crewDraft.value = ""
        marinesDraft.value = ""
        xpDraft.value = ""
        spDraft.value = ""
        storyDraft.value = ""
        suppliesSlider.value = 0f
        suppliesSliderMax.value = 0f
        fuelSlider.value = 0f
        fuelSliderMax.value = 0f
        crewSlider.value = 0f
        crewSliderMax.value = 0f
        crewAvailableBerths.value = 0
        marinesSlider.value = 0f
        marinesSliderMax.value = 0f
        marinesAvailableBerths.value = 0
        hasMarines.value = false
        marineXpFraction.value = 0f
        levelSlider.value = 1f
        activeDragSlider = null
    }
}

/**
 * Tab 1: Player & Resources (Hybrid live Sliders + editable NumberField controls for
 * Credits, Supplies, Fuel, Crew, Marines, Marine XP, Level/XP, Skill & Story Points,
 * plus Player Respec & live 2-column Commander Skills grid).
 */
fun UIPanelAPI.PlayerTab(tabW: Float, tabH: Float) {
    // Two-column split using shared DeckSpacing.PANE_GUTTER (14f).
    val gutter = DeckSpacing.PANE_GUTTER
    val leftW = ((tabW - gutter) * 0.5f + 22f).roundToInt().toFloat()
    val rightW = (tabW - gutter - leftW).coerceAtLeast(460f)

    Row(
        size = Size.exact(tabW, tabH),
        spacing = gutter,
        modifier = Modifier.onFirstLayout {
            PlayerTabState.syncAllSlidersFromGame(updateRanges = true)
        }
    ) {
        PlayerResourcesColumn(leftW, tabH)
        CommanderProgressionColumn(rightW, tabH)
    }
}

private fun UIPanelAPI.PlayerResourcesColumn(colW: Float, colH: Float) {
    Column(Size.exact(colW, colH), spacing = 0f) {
        // 1. Credits (single crisp row: live balance + editable NumberField + quick +100k / +1M)
        SectionHeading("Credits")
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        Row(Size.fillMaxWidth(height = 24f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val credits = Global.getSector()?.playerFleet?.cargo?.credits?.get()?.toLong() ?: 0L

            Box(Size.fillMaxWidth(height = 24f, weight = 1f)) {
                Text(
                    text = formatCredits(credits),
                    size = Size.fillMaxWidth(),
                    modifier = Modifier.align(Alignment.CenterLeft),
                    font = Font.INSIGNIA_21,
                    color = VanillaColors.highlight,
                    overflow = TextOverflow.Ellipsis
                )
            }
            NumberField(
                value = credits,
                draft = PlayerTabState.creditsDraft,
                min = 0L,
                max = 999_999_999_999L,
                step = 10_000L,
                bigStep = 100_000L,
                hugeStep = 1_000_000L,
                fieldWidth = 108f,
                placeholder = "Credits",
                onCommit = { PlayerActions.setCredits(it) }
            )
            Button(
                text = "+100k",
                size = Size.exact(64f, 20f),
                cutStyle = CutStyle.BL_TR,
                modifier = Modifier.tooltip(
                    text = "Add 100,000 credits to your fleet.",
                    width = 240f,
                    bgAlpha = 1f
                )
            ) {
                PlayerActions.addCredits(100_000L)
            }
            Button(
                text = "+1M",
                size = Size.exact(58f, 20f),
                cutStyle = CutStyle.BL_TR,
                modifier = Modifier.tooltip(
                    text = "Add 1,000,000 credits to your fleet.",
                    width = 240f,
                    bgAlpha = 1f
                )
            ) {
                PlayerActions.addCredits(1_000_000L)
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))

        // 2. Fleet Resources (live draggable Sliders + semantic fill buttons + exact NumberFields)
        SectionHeading("Fleet Resources")
        Spacer(Size.exact(1f, DeckSpacing.SLIDER_SECTION_TOP))

        SuppliesBlock()
        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))

        FuelBlock()
        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))

        CrewBlock()
        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))

        MarinesBlock()
    }
}

private fun UIPanelAPI.SuppliesBlock() {
    Column(Size.fillMaxWidth(), spacing = 0f) {
        // Row 1: live draggable Supplies Slider (isolated on suppliesSliderMax so dragging never self-rebuilds)
        Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            val barColor = settingsColor("progressBarCargoColor", VanillaColors.base)
            ResourceIcon(Commodities.SUPPLIES)
            Text("Supplies", Size.exact(64f, 18f), font = Font.INSIGNIA_15, color = VanillaColors.text)
            Box(
                size = Size.fillMaxWidth(height = 20f, weight = 1f),
                modifier = Modifier.padding(horizontal = DeckSpacing.SLIDER_PAD_H)
            ) {
                val maxVal = PlayerTabState.suppliesSliderMax.value
                if (maxVal > 0f) {
                    Slider(
                        bind = PlayerTabState.suppliesSlider,
                        size = Size.fillMaxSize(),
                        modifier = Modifier.tooltip(
                            text = "Drag to set supplies (overfilled cargo extends slider range).",
                            width = 350f,
                            bgAlpha = 1f
                        ),
                        valueRange = 0f..maxVal,
                        step = 1f,
                        barColor = barColor,
                        labelFormat = { v ->
                            val cap = Global.getSector()?.playerFleet?.cargo?.maxCapacity?.roundToInt() ?: 0
                            "${formatInt(v.roundToInt())} / ${formatInt(cap)}"
                        },
                        onValueChange = { v ->
                            CommandDeckAudio.playTick()
                            PlayerTabState.duringDrag(PlayerTabState.ActiveSlider.SUPPLIES) {
                                PlayerActions.setSupplies(v.roundToInt(), emitFeedback = false)
                            }
                        }
                    )
                } else {
                    ProgressBar(
                        progress = 0f,
                        size = Size.fillMaxSize(),
                        valueRange = 0f..1f,
                        barColor = barColor,
                        text = "0 / 0",
                        animate = false
                    )
                }
            }
        }

        // Generous clearance below slider handle triangles
        Spacer(Size.exact(1f, DeckSpacing.SLIDER_CLEAR_V))

        // Row 2: semantic fill buttons + exact NumberField
        Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            Button(
                text = "Fill 50%",
                size = Size.exact(74f, 20f),
                cutStyle = CutStyle.BL_TR,
                modifier = Modifier.tooltip(
                    text = "Fill supplies up to 50% of max cargo capacity, capped by free cargo space.",
                    width = 350f,
                    bgAlpha = 1f
                )
            ) {
                PlayerActions.fillSuppliesToHalfCargo()
            }
            Button(
                text = "Fill Free",
                size = Size.exact(74f, 20f),
                cutStyle = CutStyle.BL_TR,
                modifier = Modifier.tooltip(
                    text = "Fill all remaining free cargo space with supplies.",
                    width = 350f,
                    bgAlpha = 1f
                )
            ) {
                PlayerActions.fillSuppliesFreeSpace()
            }
            FlexSpacer()
            Box(Size.wrapContent()) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val supplies = Global.getSector()?.playerFleet?.cargo?.supplies?.roundToInt() ?: 0
                NumberField(
                    value = supplies,
                    draft = PlayerTabState.suppliesDraft,
                    min = 0,
                    max = 999_999,
                    step = 50,
                    bigStep = 500,
                    hugeStep = 5000,
                    fieldWidth = 76f,
                    placeholder = "Supplies",
                    onCommit = { PlayerActions.setSupplies(it) }
                )
            }
        }
    }
}

private fun UIPanelAPI.FuelBlock() {
    Column(Size.fillMaxWidth(), spacing = 0f) {
        // Row 1: live draggable Fuel Slider
        Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            val barColor = settingsColor("progressBarFuelColor", VanillaColors.base)
            ResourceIcon(Commodities.FUEL)
            Text("Fuel", Size.exact(64f, 18f), font = Font.INSIGNIA_15, color = VanillaColors.text)
            Box(
                size = Size.fillMaxWidth(height = 20f, weight = 1f),
                modifier = Modifier.padding(horizontal = DeckSpacing.SLIDER_PAD_H)
            ) {
                val maxVal = PlayerTabState.fuelSliderMax.value
                if (maxVal > 0f) {
                    Slider(
                        bind = PlayerTabState.fuelSlider,
                        size = Size.fillMaxSize(),
                        modifier = Modifier.tooltip(
                            text = "Drag to set fuel level (overfilled tanks extend slider range).",
                            width = 350f,
                            bgAlpha = 1f
                        ),
                        valueRange = 0f..maxVal,
                        step = 1f,
                        barColor = barColor,
                        labelFormat = { v ->
                            val cap = Global.getSector()?.playerFleet?.cargo?.maxFuel?.roundToInt() ?: 0
                            "${formatInt(v.roundToInt())} / ${formatInt(cap)}"
                        },
                        onValueChange = { v ->
                            CommandDeckAudio.playTick()
                            PlayerTabState.duringDrag(PlayerTabState.ActiveSlider.FUEL) {
                                PlayerActions.setFuel(v.roundToInt(), emitFeedback = false)
                            }
                        }
                    )
                } else {
                    ProgressBar(
                        progress = 0f,
                        size = Size.fillMaxSize(),
                        valueRange = 0f..1f,
                        barColor = barColor,
                        text = "0 / 0",
                        animate = false
                    )
                }
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.SLIDER_CLEAR_V))

        // Row 2: Fill Tanks + Empty + exact NumberField
        Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            Button(
                text = "Fill Tanks",
                size = Size.exact(82f, 20f),
                cutStyle = CutStyle.BL_TR,
                modifier = Modifier.tooltip(
                    text = "Top off remaining free fuel tank capacity.",
                    width = 350f,
                    bgAlpha = 1f
                )
            ) {
                PlayerActions.fillFuelTanks()
            }
            Button(
                text = "Empty",
                size = Size.exact(64f, 20f),
                cutStyle = CutStyle.BL_TR,
                modifier = Modifier.tooltip(
                    text = "Drain fuel tanks to 0.",
                    width = 300f,
                    bgAlpha = 1f
                )
            ) {
                PlayerActions.setFuel(0)
            }
            FlexSpacer()
            Box(Size.wrapContent()) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val fuel = Global.getSector()?.playerFleet?.cargo?.fuel?.roundToInt() ?: 0
                NumberField(
                    value = fuel,
                    draft = PlayerTabState.fuelDraft,
                    min = 0,
                    max = 999_999,
                    step = 50,
                    bigStep = 500,
                    hugeStep = 5000,
                    fieldWidth = 76f,
                    placeholder = "Fuel",
                    onCommit = { PlayerActions.setFuel(it) }
                )
            }
        }
    }
}

private fun UIPanelAPI.CrewBlock() {
    Column(Size.fillMaxWidth(), spacing = 0f) {
        // Row 1: live draggable Crew Slider
        Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            val barColor = settingsColor("progressBarCrewColor", VanillaColors.base)
            ResourceIcon(Commodities.CREW)
            Text("Crew", Size.exact(64f, 18f), font = Font.INSIGNIA_15, color = VanillaColors.text)
            Box(
                size = Size.fillMaxWidth(height = 20f, weight = 1f),
                modifier = Modifier.padding(horizontal = DeckSpacing.SLIDER_PAD_H)
            ) {
                val maxVal = PlayerTabState.crewSliderMax.value
                val availableCrewBerths = PlayerTabState.crewAvailableBerths.value
                if (maxVal > 0f) {
                    Slider(
                        bind = PlayerTabState.crewSlider,
                        size = Size.fillMaxSize(),
                        modifier = Modifier.tooltip(
                            text = "Drag to set crew count up to available personnel berths (restores proportional CR when adding crew).",
                            width = 350f,
                            bgAlpha = 1f
                        ),
                        valueRange = 0f..maxVal,
                        step = 1f,
                        barColor = barColor,
                        labelFormat = { v ->
                            val fleet = Global.getSector()?.playerFleet
                            val totals = fleet?.let { PlayerActions.getCrewTotals(it) }
                            val maxReq = totals?.maxRequired ?: 0
                            val minReq = totals?.minRequired ?: 0
                            if (maxReq > 0) {
                                "${formatInt(v.roundToInt())} / ${formatInt(availableCrewBerths)} (Min ${formatInt(minReq)})"
                            } else {
                                "${formatInt(v.roundToInt())} / ${formatInt(availableCrewBerths)}"
                            }
                        },
                        onValueChange = { v ->
                            CommandDeckAudio.playTick()
                            PlayerTabState.duringDrag(PlayerTabState.ActiveSlider.CREW) {
                                PlayerActions.setCrew(v.roundToInt(), emitFeedback = false)
                            }
                        }
                    )
                } else {
                    val fleet = Global.getSector()?.playerFleet
                    val minReq = fleet?.let { PlayerActions.getCrewTotals(it).minRequired } ?: 0
                    val zeroText = if (minReq > 0) "0 / 0 (Min ${formatInt(minReq)})" else "0 / 0"
                    ProgressBar(
                        progress = 0f,
                        size = Size.fillMaxSize(),
                        valueRange = 0f..1f,
                        barColor = barColor,
                        text = zeroText,
                        animate = false
                    )
                }
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.SLIDER_CLEAR_V))

        // Row 2: Fill Skeleton + Fill Max + exact NumberField
        Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            Button(
                text = "Fill Skeleton",
                size = Size.exact(100f, 20f),
                cutStyle = CutStyle.BL_TR,
                modifier = Modifier.tooltip(
                    text = "Fill crew up to fleet skeleton minimum (works even if marines fill all berths).",
                    width = 350f,
                    bgAlpha = 1f
                )
            ) {
                PlayerActions.fillMinCrew()
            }
            Button(
                text = "Fill Max",
                size = Size.exact(72f, 20f),
                cutStyle = CutStyle.BL_TR,
                modifier = Modifier.tooltip(
                    text = "Add crew to fill available personnel berths (never removes excess crew) and restore proportional CR.",
                    width = 350f,
                    bgAlpha = 1f
                )
            ) {
                PlayerActions.fillMaxCrew()
            }
            FlexSpacer()
            Box(Size.wrapContent()) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val crew = Global.getSector()?.playerFleet?.cargo?.crew ?: 0
                NumberField(
                    value = crew,
                    draft = PlayerTabState.crewDraft,
                    min = 0,
                    max = 999_999,
                    step = 10,
                    bigStep = 100,
                    hugeStep = 1000,
                    fieldWidth = 76f,
                    placeholder = "Crew",
                    onCommit = { PlayerActions.setCrew(it) }
                )
            }
        }
    }
}

private fun UIPanelAPI.MarinesBlock() {
    Column(Size.fillMaxWidth(), spacing = 0f) {
        // Row 1: live draggable Marines Slider
        Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            val barColor = settingsColor("progressBarStandardColor", VanillaColors.base)
            ResourceIcon(Commodities.MARINES)
            Text("Marines", Size.exact(64f, 18f), font = Font.INSIGNIA_15, color = VanillaColors.text)
            Box(
                size = Size.fillMaxWidth(height = 20f, weight = 1f),
                modifier = Modifier.padding(horizontal = DeckSpacing.SLIDER_PAD_H)
            ) {
                val maxVal = PlayerTabState.marinesSliderMax.value
                val availableMarineBerths = PlayerTabState.marinesAvailableBerths.value
                if (maxVal > 0f) {
                    Slider(
                        bind = PlayerTabState.marinesSlider,
                        size = Size.fillMaxSize(),
                        modifier = Modifier.tooltip(
                            text = "Drag to set marine count up to available personnel berths (overfilled berths extend slider range).",
                            width = 350f,
                            bgAlpha = 1f
                        ),
                        valueRange = 0f..maxVal,
                        step = 1f,
                        barColor = barColor,
                        labelFormat = { v ->
                            "${formatInt(v.roundToInt())} / ${formatInt(availableMarineBerths)}"
                        },
                        onValueChange = { v ->
                            CommandDeckAudio.playTick()
                            PlayerTabState.duringDrag(PlayerTabState.ActiveSlider.MARINES) {
                                PlayerActions.setMarines(v.roundToInt(), emitFeedback = false)
                            }
                        }
                    )
                } else {
                    ProgressBar(
                        progress = 0f,
                        size = Size.fillMaxSize(),
                        valueRange = 0f..1f,
                        barColor = barColor,
                        text = "0 / 0",
                        animate = false
                    )
                }
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.SLIDER_CLEAR_V))

        // Row 2: Fill Berths + live rank readout + exact NumberField
        Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            Button(
                text = "Fill Berths",
                size = Size.exact(86f, 20f),
                cutStyle = CutStyle.BL_TR,
                modifier = Modifier.tooltip(
                    text = "Fill all remaining free personnel berths with marines.",
                    width = 350f,
                    bgAlpha = 1f
                )
            ) {
                PlayerActions.fillFreeBerthsWithMarines()
            }
            Box(Size.fillMaxWidth(height = 20f, weight = 1f)) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val status = PlayerActions.getMarineStatus()
                val freeBerths = Global.getSector()?.playerFleet?.cargo?.freeCrewSpace?.coerceAtLeast(0) ?: 0
                val rankText = if (status.count > 0) {
                    "${status.rankName} (${status.xpPercent.roundToInt()}%), Free berths: ${formatInt(freeBerths)}"
                } else {
                    "Free berths: ${formatInt(freeBerths)}"
                }
                val rankColor = when {
                    status.count <= 0 -> VanillaColors.gray
                    status.isElite -> VanillaColors.positive
                    else -> VanillaColors.highlight
                }
                Text(
                    text = rankText,
                    size = Size.fillMaxWidth(),
                    modifier = Modifier.align(Alignment.CenterLeft),
                    font = Font.INSIGNIA_15,
                    color = rankColor,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(Size.wrapContent()) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val marines = Global.getSector()?.playerFleet?.cargo?.marines ?: 0
                NumberField(
                    value = marines,
                    draft = PlayerTabState.marinesDraft,
                    min = 0,
                    max = 999_999,
                    step = 10,
                    bigStep = 100,
                    hugeStep = 1000,
                    fieldWidth = 76f,
                    placeholder = "Marines",
                    onCommit = { PlayerActions.setMarines(it) }
                )
            }
        }

        // Generous vertical clearance above Marine XP slider handle triangles
        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))

        // Row 3: Marine XP Slider (aligned with resource sliders at 87px left label) + Max Elite
        Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = 0f) {
            val enabled = PlayerTabState.hasMarines.value
            Text("Marine XP", Size.exact(87f, 18f), font = Font.INSIGNIA_15, color = VanillaColors.text)
            Spacer(Size.exact(DeckSpacing.TIGHT_GAP, 1f))
            Box(
                size = Size.fillMaxWidth(height = 20f, weight = 1f),
                modifier = Modifier.padding(horizontal = DeckSpacing.SLIDER_PAD_H)
            ) {
                if (enabled) {
                    Slider(
                        bind = PlayerTabState.marineXpFraction,
                        size = Size.fillMaxSize(),
                        modifier = Modifier.tooltip(
                            text = "Drag to set marine ground-ops veterancy (0% Regular to 100% Elite).",
                            width = 340f,
                            bgAlpha = 1f
                        ),
                        valueRange = 0f..1f,
                        step = 0.01f,
                        labelFormat = { "Marine XP: ${(it * 100f).roundToInt()}%" },
                        onValueChange = { fraction ->
                            CommandDeckAudio.playTick()
                            PlayerTabState.duringDrag(PlayerTabState.ActiveSlider.MARINE_XP) {
                                PlayerActions.setMarineXpPercent(fraction * 100f, emitFeedback = false)
                            }
                        }
                    )
                } else {
                    ProgressBar(
                        progress = 0f,
                        size = Size.fillMaxSize(),
                        modifier = Modifier.tooltip(
                            text = "Add marines above to adjust marine ground-ops veterancy XP.",
                            width = 340f,
                            bgAlpha = 1f
                        ),
                        valueRange = 0f..1f,
                        text = "Marine XP: 0%",
                        animate = false
                    )
                }
            }
            Spacer(Size.exact(DeckSpacing.SLIDER_SIBLING_GAP, 1f))
            Button(
                text = "Max Elite",
                size = Size.exact(88f, 20f),
                cutStyle = CutStyle.ALL,
                enabled = enabled,
                modifier = Modifier.tooltip(
                    text = if (enabled) {
                        "Set marine veterancy to 100% (Elite: +100% effectiveness, -50% casualties)."
                    } else {
                        "No marines in cargo."
                    },
                    width = 350f,
                    bgAlpha = 1f
                )
            ) {
                PlayerActions.maxEliteMarines()
            }
        }

        // Clean visual grouping with Marine XP slider while still clearing lower handle triangles
        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Row 4: Reserved reason / ground ops bonus readout (zero layout shift)
        Box(Size.fillMaxWidth(height = 20f)) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val status = PlayerActions.getMarineStatus()
            if (status.count <= 0) {
                Text(
                    text = "No marines in cargo",
                    size = Size.fillMaxWidth(),
                    font = Font.INSIGNIA_15,
                    color = VanillaColors.negative,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.CenterLeft)
                        .tooltip(
                            text = "Add marines above before adjusting marine veterancy XP.",
                            width = 300f,
                            bgAlpha = 1f
                        )
                )
            } else {
                Text(
                    text = "Ground ops bonus: +${status.effectBonusPercent}% effectiveness, -${status.casualtyReductionPercent}% casualties",
                    size = Size.fillMaxWidth(),
                    font = Font.INSIGNIA_15,
                    color = VanillaColors.gray,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.CenterLeft)
                )
            }
        }
    }
}

private fun UIPanelAPI.CommanderProgressionColumn(colW: Float, colH: Float) {
    Column(Size.exact(colW, colH), spacing = 0f) {
        // 1. Commander Profile Header
        CommanderProfileHeader()

        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))

        // 2. Experience & Level (draggable Level Slider + Max Level, exact XP NumberField + +1 Level)
        SectionHeading("Experience & Level")
        Spacer(Size.exact(1f, DeckSpacing.SLIDER_SECTION_TOP))

        val maxLevel = Global.getSettings().levelupPlugin.maxLevel.coerceAtLeast(1)

        // Row 1: draggable Level Slider (SLIDER_PAD_H inset, SLIDER_SIBLING_GAP before Max Level)
        Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.SLIDER_SIBLING_GAP) {
            Box(
                size = Size.fillMaxWidth(height = 20f, weight = 1f),
                modifier = Modifier.padding(horizontal = DeckSpacing.SLIDER_PAD_H)
            ) {
                if (maxLevel > 1) {
                    Slider(
                        bind = PlayerTabState.levelSlider,
                        size = Size.fillMaxSize(),
                        modifier = Modifier.tooltip(
                            text = "Drag to set commander level directly (1 to $maxLevel).",
                            width = 350f,
                            location = TooltipLocation.LEFT,
                            bgAlpha = 1f
                        ),
                        valueRange = 1f..maxLevel.toFloat(),
                        step = 1f,
                        labelFormat = { "Level ${it.roundToInt()} / $maxLevel" },
                        onValueChange = { v ->
                            CommandDeckAudio.playTick()
                            PlayerTabState.duringDrag(PlayerTabState.ActiveSlider.LEVEL) {
                                PlayerActions.setLevel(v.roundToInt(), emitFeedback = false)
                            }
                        }
                    )
                } else {
                    ProgressBar(
                        progress = 1f,
                        size = Size.fillMaxSize(),
                        valueRange = 0f..1f,
                        text = "Level 1 / 1",
                        animate = false
                    )
                }
            }
            Box(Size.exact(88f, 20f)) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val stats = Global.getSector()?.playerStats
                val atMax = stats != null && stats.level >= maxLevel
                Button(
                    text = "Max Level",
                    size = Size.exact(88f, 20f),
                    cutStyle = CutStyle.ALL,
                    enabled = !atMax,
                    modifier = Modifier.tooltip(
                        text = if (atMax) {
                            "Already at max level (Lv. $maxLevel)."
                        } else {
                            "Advance commander directly to Lv. $maxLevel."
                        },
                        width = 350f,
                        location = TooltipLocation.LEFT,
                        bgAlpha = 1f
                    )
                ) {
                    PlayerActions.setMaxLevel()
                }
            }
        }

        // Generous vertical clearance below Level Slider handles
        Spacer(Size.exact(1f, DeckSpacing.SLIDER_CLEAR_V))

        // Row 2: exact XP NumberField + +1 Level
        Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val stats = Global.getSector()?.playerStats
            val xp = stats?.getXP() ?: 0L
            val atMax = stats != null && stats.level >= maxLevel

            Text("XP", Size.exact(32f, 18f), font = Font.INSIGNIA_15, color = VanillaColors.text)
            NumberField(
                value = xp,
                draft = PlayerTabState.xpDraft,
                min = 0L,
                max = 999_999_999L,
                step = 10_000L,
                bigStep = 100_000L,
                hugeStep = 1_000_000L,
                fieldWidth = 116f,
                placeholder = "XP",
                onCommit = { PlayerActions.setExperience(it) }
            )
            FlexSpacer()
            Button(
                text = "+1 Level",
                size = Size.exact(88f, 20f),
                cutStyle = CutStyle.ALL,
                enabled = !atMax,
                modifier = Modifier.tooltip(
                    text = if (atMax) {
                        "Already at max level (Lv. $maxLevel). Increase XP to earn max-level story points."
                    } else {
                        "Grant exact XP required for the next commander level."
                    },
                    width = 350f,
                    location = TooltipLocation.LEFT,
                    bgAlpha = 1f
                )
            ) {
                PlayerActions.addOneLevel()
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))

        // 3. Skill & Story Points (unified section with aligned NumberFields)
        SectionHeading("Skill & Story Points")
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        // Row 1: Skill Points NumberField + Normal + Set 0
        Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val sp = Global.getSector()?.playerStats?.points ?: 0

            Text("Skill Points", Size.exact(96f, 18f), font = Font.INSIGNIA_15, color = VanillaColors.text)
            NumberField(
                value = sp,
                draft = PlayerTabState.spDraft,
                min = 0,
                max = 999,
                step = 1,
                bigStep = 5,
                hugeStep = 10,
                fieldWidth = 72f,
                placeholder = "Skill Points",
                onCommit = { PlayerActions.setSkillPoints(it) }
            )
            FlexSpacer()
            Button(
                text = "Normal",
                size = Size.exact(76f, 20f),
                cutStyle = CutStyle.BL_TR,
                modifier = Modifier.tooltip(
                    text = "Reset Skill Points to the normal unspent amount for your current level minus learned skills.",
                    width = 350f,
                    location = TooltipLocation.LEFT,
                    bgAlpha = 1f
                )
            ) {
                PlayerActions.resetSkillPointsToNormal()
            }
            Button(
                text = "Set 0",
                size = Size.exact(68f, 20f),
                cutStyle = CutStyle.BL_TR,
                modifier = Modifier.tooltip(
                    text = "Set unspent Skill Points to 0.",
                    width = 220f,
                    location = TooltipLocation.LEFT,
                    bgAlpha = 1f
                )
            ) {
                PlayerActions.setSkillPointsZero()
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Row 2: Story Points NumberField (story-colored step buttons, aligned with Skill Points above)
        Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val storyPts = Global.getSector()?.playerStats?.storyPoints ?: 0

            Text("Story Points", Size.exact(96f, 18f), font = Font.INSIGNIA_15, color = VanillaColors.story)
            NumberField(
                value = storyPts,
                draft = PlayerTabState.storyDraft,
                min = 0,
                max = 9999,
                step = 1,
                bigStep = 5,
                hugeStep = 10,
                fieldWidth = 72f,
                placeholder = "Story Points",
                buttonColor = VanillaColors.story,
                buttonBgColor = VanillaColors.storyDark,
                onCommit = { PlayerActions.setStoryPoints(it) }
            )
        }

        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))

        // 4. Commander Skills (Respec + live 2-column SkillIcon grid across all aptitudes)
        SectionHeading(
            text = "Commander Skills",
            modifier = Modifier.tooltip(
                text = "Shows all learned commander skills. Manage picks in the Character screen or use Respec Player Skills.",
                width = 350f,
                location = TooltipLocation.LEFT,
                bgAlpha = 1f
            )
        )
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
        Row(Size.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, spacing = 10f) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val preview = OfficerActions.getPlayerRespecPreview()
            val canRespec = preview.skillCount > 0
            val tipText = if (canRespec) {
                "Resets your commander skills and refunds ${preview.skillPointsRefund} skill point(s) and ${preview.storyPointsRefund} story point(s). Asks to confirm first."
            } else {
                "No learned commander skills to reset."
            }
            Button(
                text = "Respec Player Skills",
                size = Size.exact(180f, 20f),
                cutStyle = CutStyle.ALL,
                enabled = canRespec,
                modifier = Modifier.tooltip(
                    text = tipText,
                    width = 350f,
                    location = TooltipLocation.LEFT,
                    bgAlpha = 1f
                )
            ) {
                val hook = CommandDeckHooks.onRespecPlayer
                if (hook != null) {
                    hook.invoke()
                } else {
                    OfficerActions.confirmRespecPlayer()
                }
            }
            Text(
                text = if (canRespec) {
                    "${preview.skillCount} skill(s), ${preview.eliteCount} elite"
                } else {
                    "No skills learned"
                },
                font = Font.INSIGNIA_15,
                color = if (canRespec) VanillaColors.gray else VanillaColors.negative
            )
        }

        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        // Live 2-column Commander Skills grid showing ALL learned skills (Combat, Leadership, Tech, Industry, Admin)
        Box(
            size = Size.fillMaxSize(weight = 1f),
            overflow = Overflow.ScrollVertical
        ) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val person = if (Global.getCurrentState() == GameState.CAMPAIGN) {
                Global.getSector()?.playerPerson
            } else {
                null
            }
            val learnedSkills = if (person != null) {
                OfficerActions.getLearnedOfficerSkills(person)
            } else {
                emptyList()
            }
            if (person != null && learnedSkills.isNotEmpty()) {
                val rows = learnedSkills.chunked(2)
                Column(Size.fillMaxWidth(), spacing = 6f) {
                    for (pair in rows) {
                        Row(
                            size = Size.fillMaxWidth(height = 38f),
                            verticalAlignment = Alignment.CenterVertically,
                            spacing = 8f
                        ) {
                            for (i in 0..1) {
                                Box(Size.fillMaxWidth(height = 38f, weight = 1f)) {
                                    val entry = pair.getOrNull(i)
                                    if (entry != null) {
                                        val (spec, level) = entry
                                        Row(
                                            size = Size.fillMaxSize(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            spacing = 8f
                                        ) {
                                            key(spec.id) {
                                                SkillIcon(
                                                    skillId = spec.id,
                                                    person = person,
                                                    size = Size.exact(36f, 36f),
                                                    tooltip = SkillTooltip.Full,
                                                    tooltipLocation = TooltipLocation.LEFT
                                                )
                                            }
                                            Text(
                                                text = spec.name,
                                                size = Size.fillMaxWidth(weight = 1f),
                                                font = Font.INSIGNIA_15,
                                                color = if (level >= 2f) VanillaColors.highlight else VanillaColors.text,
                                                overflow = TextOverflow.Ellipsis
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
}

private fun UIPanelAPI.CommanderProfileHeader() {
    Row(
        size = Size.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        spacing = 10f
    ) {
        @Suppress("UNUSED_VARIABLE")
        val rev = CommandDeckState.revision.value
        val inCampaign = Global.getCurrentState() == GameState.CAMPAIGN
        val sector = if (inCampaign) Global.getSector() else null
        val person = sector?.playerPerson
        val stats = sector?.playerStats
        val plugin = Global.getSettings().levelupPlugin

        val portraitPath = safeSpritePath(person?.portraitSprite)
        Box(
            size = Size.exact(64f, 64f),
            modifier = Modifier
                .border(VanillaColors.dark, 1f)
                .hoverBorder(VanillaColors.bright, 1f)
                .clickable {
                    CommandDeckFeedback.pickPortrait(
                        title = "Select Commander Portrait",
                        currentSprite = person?.portraitSprite,
                        contextFactionId = Factions.PLAYER
                    ) { sprite ->
                        PlayerActions.setPlayerPortrait(sprite)
                    }
                }
                .tooltip(
                    text = "Click to change your commander portrait.",
                    width = 260f,
                    location = TooltipLocation.BELOW,
                    bgAlpha = 1f
                )
        ) {
            if (portraitPath != null) {
                Image(
                    spritePath = portraitPath,
                    size = Size.exact(62f, 62f),
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }

        Column(Size.fillMaxWidth(weight = 1f), spacing = 3f) {
            val name = person?.nameString ?: "Commander"
            val level = stats?.level ?: 1
            val maxLevel = plugin.maxLevel
            val xp = stats?.getXP() ?: 0L
            val curFloor = plugin.getXPForLevel(level)
            val nextTarget = plugin.getXPForLevel(level + 1)
            val span = (nextTarget - curFloor).coerceAtLeast(1L)
            val progress = ((xp - curFloor).toFloat() / span.toFloat()).coerceIn(0f, 1f)
            val xpBarText = if (level >= maxLevel) {
                "Lv. $level (Max), ${formatInt(xp)} / ${formatInt(nextTarget)} XP"
            } else {
                "${formatInt(xp)} / ${formatInt(nextTarget)} XP"
            }

            Row(Size.fillMaxWidth(), verticalAlignment = Alignment.Bottom, spacing = 10f) {
                Text(
                    text = name,
                    size = Size.fillMaxWidth(weight = 1f),
                    font = Font.INSIGNIA_21,
                    color = VanillaColors.base,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Level $level / $maxLevel",
                    font = Font.INSIGNIA_15,
                    color = VanillaColors.highlight,
                    modifier = Modifier.padding(bottom = 1f)
                )
            }

            ProgressBar(
                progress = progress,
                size = Size.fillMaxWidth(height = 20f),
                valueRange = 0f..1f,
                text = xpBarText,
                animate = false
            )

            val sp = stats?.points ?: 0
            val storyPts = stats?.storyPoints ?: 0
            val bonusXp = stats?.getBonusXp() ?: 0L
            Row(Size.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, spacing = 10f) {
                Text(
                    text = "Skill Points: ${formatInt(sp)}",
                    font = Font.INSIGNIA_15,
                    color = VanillaColors.text,
                    highlightedText = listOf(formatInt(sp) to VanillaColors.highlight)
                )
                Text(
                    text = "Story Points: ${formatInt(storyPts)}",
                    font = Font.INSIGNIA_15,
                    color = VanillaColors.text,
                    highlightedText = listOf(formatInt(storyPts) to VanillaColors.story)
                )
                if (bonusXp > 0L) {
                    Text(
                        text = "Bonus XP: ${formatInt(bonusXp)}",
                        font = Font.INSIGNIA_15,
                        color = VanillaColors.gray
                    )
                }
            }
        }
    }
}

private fun UIPanelAPI.ResourceIcon(commodityId: String) {
    val iconPath = safeSpritePath(
        try {
            Global.getSettings().getCommoditySpec(commodityId)?.iconName
        } catch (_: Throwable) {
            null
        }
    )
    if (iconPath != null) {
        Image(iconPath, Size.exact(18f, 18f))
    } else {
        Spacer(Size.exact(18f, 18f))
    }
}

private fun settingsColor(key: String, fallback: Color): Color {
    return try {
        Global.getSettings().getColor(key) ?: fallback
    } catch (_: Throwable) {
        fallback
    }
}
