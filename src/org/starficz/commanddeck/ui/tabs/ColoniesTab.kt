package org.starficz.commanddeck.ui.tabs

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.econ.Industry
import com.fs.starfarer.api.campaign.econ.MarketAPI
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI
import com.fs.starfarer.api.characters.MarketConditionSpecAPI
import com.fs.starfarer.api.impl.campaign.ids.Industries
import com.fs.starfarer.api.impl.campaign.ids.Submarkets
import com.fs.starfarer.api.loading.IndustrySpecAPI
import com.fs.starfarer.api.ui.CutStyle
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation
import com.fs.starfarer.api.ui.UIPanelAPI
import com.fs.starfarer.api.util.Misc
import org.starficz.commanddeck.actions.ColonyActions
import org.starficz.commanddeck.actions.ConditionCategory
import org.starficz.commanddeck.state.CommandDeckFeedback
import org.starficz.commanddeck.state.CommandDeckHooks
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.ui.CommandDeckAudio
import org.starficz.commanddeck.ui.CommandDeckTabs
import org.starficz.commanddeck.ui.DeckSpacing
import org.starficz.commanddeck.ui.EmptyStateLine
import org.starficz.commanddeck.ui.FilterChip
import org.starficz.commanddeck.ui.GuardedButton
import org.starficz.commanddeck.ui.NumberField
import org.starficz.commanddeck.ui.SearchBar
import org.starficz.commanddeck.ui.SingleChipRow
import org.starficz.commanddeck.ui.VanillaTooltips
import org.starficz.commanddeck.ui.formatCompactCredits
import org.starficz.commanddeck.ui.formatFactionName
import org.starficz.commanddeck.ui.formatInt
import org.starficz.commanddeck.ui.populateActiveConditionTooltip
import org.starficz.commanddeck.ui.populateActiveIndustryTooltip
import org.starficz.commanddeck.ui.populatePreviewConditionTooltip
import org.starficz.commanddeck.ui.populatePreviewIndustryTooltip
import org.starficz.commanddeck.ui.safeSpritePath
import org.starficz.starui.Alignment
import org.starficz.starui.Axis
import org.starficz.starui.Overflow
import org.starficz.starui.Size
import org.starficz.starui.TextAlign
import org.starficz.starui.TextOverflow
import org.starficz.starui.UIState
import org.starficz.starui.components.AreaCheckbox
import org.starficz.starui.components.Box
import org.starficz.starui.components.Button
import org.starficz.starui.components.Checkbox
import org.starficz.starui.components.Column
import org.starficz.starui.components.Divider
import org.starficz.starui.components.FlexSpacer
import org.starficz.starui.components.FlowRow
import org.starficz.starui.components.Image
import org.starficz.starui.components.LazyColumn
import org.starficz.starui.components.Row
import org.starficz.starui.components.SectionHeading
import org.starficz.starui.components.Slider
import org.starficz.starui.components.Spacer
import org.starficz.starui.components.Table
import org.starficz.starui.components.TableSort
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
import org.starficz.starui.modifier.padding
import org.starficz.starui.modifier.tooltip
import org.starficz.starui.vanilla.Font
import org.starficz.starui.vanilla.VanillaColors
import java.util.Locale
import kotlin.math.roundToInt

private object ColoniesTabState {
    val selectedMarketId: UIState<String?> = UIState(null)
    val marketSearch: UIState<String> = UIState("")
    val marketFilter: UIState<String> = UIState("all")
    val innerSubTab: UIState<Int> = UIState(0)

    val stabilitySlider: UIState<Float> = UIState(5f)
    val stabilityDraft: UIState<String> = UIState("5")

    val condSearch: UIState<String> = UIState("")
    val condCategory: UIState<String> = UIState(ConditionCategory.ALL.id)
    val condTableSort: UIState<TableSort?> = UIState(null)

    val industryAddMode: UIState<Boolean> = UIState(false)
    val industrySearch: UIState<String> = UIState("")
    val industryParams: UIState<String> = UIState("")
    val industryInstant: UIState<Boolean> = UIState(true)
    val industryTableSort: UIState<TableSort?> = UIState(null)

    init {
        CommandDeckHooks.registerResetCallback { reset() }
    }

    /**
     * Programmatically mirrors market stability into the slider's UIState.
     * Safe with zero suppression flags because Slider.onValueChange fires only on user drag.
     */
    fun syncStabilitySlider(market: MarketAPI?) {
        val stab = market?.stabilityValue?.coerceIn(0f, 10f) ?: 5f
        if (stabilitySlider.peek() != stab) {
            stabilitySlider.value = stab
        }
    }

    /**
     * Called once on non-reading tab entry so initial slider position matches the resolved market
     * without ever writing `stabilitySlider` inside a reactive builder that reads it.
     */
    fun ensureInitialized() {
        val market = ColonyActions.resolveInitialMarket(selectedMarketId.peek())
        syncStabilitySlider(market)
    }

    fun reset() {
        selectedMarketId.value = null
        marketSearch.value = ""
        marketFilter.value = "all"
        innerSubTab.value = 0
        stabilitySlider.value = 5f
        stabilityDraft.value = "5"
        condSearch.value = ""
        condCategory.value = ConditionCategory.ALL.id
        condTableSort.value = null
        industryAddMode.value = false
        industrySearch.value = ""
        industryParams.value = ""
        industryInstant.value = true
        industryTableSort.value = null
    }
}

private data class ConditionPickerRow(
    val spec: MarketConditionSpecAPI,
    val name: String,
    val iconPath: String?,
    val alreadyHas: Boolean,
    val replacesText: String,
    val category: ConditionCategory
)

private data class IndustryPickerRow(
    val spec: IndustrySpecAPI,
    val name: String,
    val imagePath: String?,
    val kindLabel: String,
    val alreadyHas: Boolean,
    val replacesText: String
)

fun UIPanelAPI.ColoniesTab(tabW: Float, tabH: Float) {
    ColoniesTabState.ensureInitialized()

    val rightW = 760f
    val leftW = tabW - rightW - DeckSpacing.PANE_GUTTER

    Row(Size.exact(tabW, tabH), spacing = DeckSpacing.PANE_GUTTER) {
        ColoniesLeftPane(leftW, tabH)
        ColoniesRightPane(rightW, tabH)
    }
}

private fun UIPanelAPI.ColoniesLeftPane(leftW: Float, tabH: Float) {
    Column(Size.exact(leftW, tabH), spacing = 0f) {
        SectionHeading("Sector Markets", Size.fillMaxWidth())
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        // Isolated from revision so clicking actions never drops SearchBar focus.
        SearchBar(
            query = ColoniesTabState.marketSearch,
            placeholder = "Search market, system, faction..."
        )
        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Filter chip strip (isolated scope reading revision & marketFilter)
        Box(Size.fillMaxWidth(height = 22f)) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val markets = ColonyActions.getAllActiveMarkets()
            val docked = ColonyActions.getDockedMarket()
            val playerCount = markets.count { it.isPlayerOwned }
            val factionCount = markets.size - playerCount
            val chips = listOf(
                FilterChip("all", "All", markets.size),
                FilterChip("player", "Player", playerCount),
                FilterChip("faction", "Faction", factionCount),
                FilterChip("docked", "Docked", if (docked != null) 1 else 0)
            )
            SingleChipRow(
                chips = chips,
                selectedId = ColoniesTabState.marketFilter.value,
                onSelect = { ColoniesTabState.marketFilter.value = it }
            )
        }
        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Virtualized market list with whole-row snapping (54px rows matching CSS border-box)
        Box(Size.fillMaxSize(weight = 1f)) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val query = ColoniesTabState.marketSearch.value.trim().lowercase(Locale.ROOT)
            val filter = ColoniesTabState.marketFilter.value
            val docked = ColonyActions.getDockedMarket()
            val activeMarket = ColonyActions.resolveInitialMarket(ColoniesTabState.selectedMarketId.value)

            val filtered = ColonyActions.getAllActiveMarkets()
                .asSequence()
                .filter { m ->
                    when (filter) {
                        "player" -> m.isPlayerOwned
                        "faction" -> !m.isPlayerOwned
                        "docked" -> docked != null && m.id == docked.id
                        else -> true
                    }
                }
                .filter { m ->
                    if (query.isEmpty()) return@filter true
                    val sysName = m.starSystem?.name ?: m.containingLocation?.name ?: ""
                    val facName = formatFactionName(m.faction)
                    m.name.lowercase(Locale.ROOT).contains(query) ||
                        m.id.lowercase(Locale.ROOT).contains(query) ||
                        sysName.lowercase(Locale.ROOT).contains(query) ||
                        facName.lowercase(Locale.ROOT).contains(query) ||
                        (m.factionId ?: "").lowercase(Locale.ROOT).contains(query)
                }
                .sortedWith(
                    compareByDescending<MarketAPI> { docked != null && it.id == docked.id }
                        .thenByDescending { it.isPlayerOwned }
                        .thenBy { it.name.lowercase(Locale.ROOT) }
                )
                .toList()

            if (filtered.isEmpty()) {
                EmptyStateLine("No matching markets.")
            } else {
                LazyColumn(
                    items = filtered,
                    size = Size.fillMaxSize(),
                    itemHeight = 51f,
                    key = { it.id },
                    spacing = 3f,
                    fitWholeRows = true
                ) { market ->
                    val isSelected = activeMarket != null && market.id == activeMarket.id
                    val isDocked = docked != null && market.id == docked.id
                    val faction = market.faction
                    val crestPath = safeSpritePath(faction?.crest)
                    val systemName = market.starSystem?.baseName
                        ?: market.containingLocation?.name
                        ?: "Unknown"
                    val stab = market.stabilityValue.roundToInt().coerceIn(0, 10)

                    Row(
                        size = Size.fillMaxWidth(height = 50f),
                        verticalAlignment = Alignment.CenterVertically,
                        spacing = 8f,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .background(if (isSelected) (faction?.darkUIColor ?: VanillaColors.dark) else VanillaColors.panel)
                            .border(if (isSelected) (faction?.baseUIColor ?: VanillaColors.base) else VanillaColors.dark, 1f)
                            .hoverBackground()
                            .hoverBorder()
                            .padding(horizontal = 10f, vertical = 4f)
                            .clickable {
                                ColoniesTabState.selectedMarketId.value = market.id
                                ColoniesTabState.syncStabilitySlider(market)
                            }
                    ) {
                        if (crestPath != null) {
                            Image(crestPath, Size.exact(24f, 24f))
                        }
                        Column(Size.fillMaxWidth(weight = 1f), spacing = 2f) {
                            Row(
                                size = Size.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                spacing = 5f
                            ) {
                                Text(
                                    text = market.name,
                                    size = Size.fillMaxWidth(weight = 1f),
                                    font = Font.INSIGNIA_15,
                                    color = faction?.baseUIColor ?: VanillaColors.base,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isDocked) {
                                    Text(
                                        text = "[Docked]",
                                        font = Font.INSIGNIA_15,
                                        color = VanillaColors.highlight
                                    )
                                }
                            }
                            Text(
                                text = "$systemName, Size ${market.size}, Stability $stab",
                                size = Size.fillMaxWidth(),
                                font = Font.INSIGNIA_15,
                                color = if (isSelected) VanillaColors.text else VanillaColors.gray,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        Button(
            text = "Refresh All Sector Markets",
            size = Size.fillMaxWidth(height = 20f),
            cutStyle = CutStyle.BOTTOM,
            modifier = Modifier.tooltip(
                text = "Immediately restocks goods, weapons, and ships across every market in the sector (leaves Storage untouched).",
                width = 350f,
                location = TooltipLocation.ABOVE,
                bgAlpha = 1f
            )
        ) {
            ColonyActions.forceUpdateAllMarkets()
        }
    }
}

private fun UIPanelAPI.ColoniesRightPane(rightW: Float, tabH: Float) {
    Column(Size.exact(rightW, tabH), spacing = 0f) {
        // Header + Sub-Tab Strip exact math: 20 + 8 + 20 + 8 + 20 + 8 + 21 = 105f
        val headerAndTabsH = 105f
        Box(Size.exact(rightW, headerAndTabsH)) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val market = ColonyActions.resolveInitialMarket(ColoniesTabState.selectedMarketId.value)
            if (market == null) {
                Column(Size.fillMaxSize(), spacing = 0f) {
                    SectionHeading("Selected Market", Size.fillMaxWidth())
                    Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
                    EmptyStateLine("No inhabited markets exist in the sector.")
                }
            } else {
                val docked = ColonyActions.getDockedMarket()
                val isDocked = docked != null && docked.id == market.id
                val faction = market.faction
                val systemName = market.starSystem?.name ?: market.containingLocation?.name ?: "Unknown"
                val stab = market.stabilityValue.roundToInt().coerceIn(0, 10)
                val hazardPct = (market.hazardValue * 100f).roundToInt()
                val netIncome = market.netIncome.roundToInt().toLong()
                val activeBuilds = ColonyActions.countActiveBuilds(market)
                val hasPrimary = market.primaryEntity != null

                Column(Size.fillMaxSize(), spacing = 0f) {
                    // Row 1: Faction-coloured heading (20px)
                    SectionHeading(
                        text = "${market.name} (${formatFactionName(faction)})",
                        size = Size.fillMaxWidth(),
                        color = faction?.baseUIColor ?: VanillaColors.base,
                        backgroundColor = faction?.darkUIColor ?: VanillaColors.dark
                    )
                    Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

                    // Row 2: Telemetry stat strip with Gestalt pair grouping (3px inner, 10px outer)
                    Row(
                        size = Size.fillMaxWidth(height = 20f),
                        verticalAlignment = Alignment.CenterVertically,
                        spacing = 10f
                    ) {
                        Text(
                            text = systemName,
                            size = Size.fillMaxWidth(weight = 1f),
                            font = Font.INSIGNIA_15,
                            color = VanillaColors.text,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, spacing = 3f) {
                            Text("Size:", font = Font.INSIGNIA_15, color = VanillaColors.gray)
                            Text("${market.size}", font = Font.INSIGNIA_15, color = VanillaColors.highlight)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, spacing = 3f) {
                            Text("Stability:", font = Font.INSIGNIA_15, color = VanillaColors.gray)
                            Text("$stab/10", font = Font.INSIGNIA_15, color = VanillaColors.highlight)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, spacing = 3f) {
                            Text("Hazard:", font = Font.INSIGNIA_15, color = VanillaColors.gray)
                            Text("$hazardPct%", font = Font.INSIGNIA_15, color = VanillaColors.highlight)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, spacing = 3f) {
                            Text("Net:", font = Font.INSIGNIA_15, color = VanillaColors.gray)
                            Text(
                                text = formatCompactCredits(netIncome),
                                font = Font.INSIGNIA_15,
                                color = if (netIncome >= 0L) VanillaColors.positive else VanillaColors.negative
                            )
                        }
                    }
                    Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

                    // Row 3: Market quick actions (20px, CutStyle.BL_TR)
                    Row(
                        size = Size.fillMaxWidth(height = 20f),
                        verticalAlignment = Alignment.CenterVertically,
                        spacing = 6f
                    ) {
                        Button(
                            text = "Open Market",
                            size = Size.exact(120f, 20f),
                            cutStyle = CutStyle.BL_TR,
                            enabled = hasPrimary,
                            modifier = Modifier.tooltip(
                                text = if (hasPrimary) {
                                    "Closes Command Deck and opens ${market.name}'s trade and docking screen from anywhere."
                                } else {
                                    "This market has no physical station or planet to dock with."
                                },
                                width = 350f,
                                location = TooltipLocation.BELOW,
                                bgAlpha = 1f
                            )
                        ) {
                            ColonyActions.openMarketRemote(market)
                        }
                        Button(
                            text = "Refresh Market",
                            size = Size.exact(130f, 20f),
                            cutStyle = CutStyle.BL_TR,
                            modifier = Modifier.tooltip(
                                text = "Immediately restocks all trade markets on ${market.name} (leaves Storage untouched).",
                                width = 350f,
                                location = TooltipLocation.BELOW,
                                bgAlpha = 1f
                            )
                        ) {
                            ColonyActions.forceUpdateMarket(market)
                        }
                        Button(
                            text = "Fast Build ($activeBuilds)",
                            size = Size.exact(130f, 20f),
                            cutStyle = CutStyle.BL_TR,
                            enabled = activeBuilds > 0,
                            modifier = Modifier.tooltip(
                                text = if (activeBuilds > 0) {
                                    "Instantly finish $activeBuilds building or upgrading ${if (activeBuilds == 1) "industry" else "industries"} on ${market.name}."
                                } else {
                                    "No industries are currently building or upgrading on ${market.name}."
                                },
                                width = 350f,
                                location = TooltipLocation.BELOW,
                                bgAlpha = 1f
                            )
                        ) {
                            ColonyActions.fastBuildMarket(market)
                        }
                        FlexSpacer()
                        if (isDocked) {
                            Text("[Docked Here]", font = Font.INSIGNIA_15, color = VanillaColors.positive)
                        }
                    }

                    Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

                    // 3 Inner Sub-Tabs using whole-pixel FillMax + flush Divider (21px)
                    CommandDeckTabs(
                        labels = listOf(
                            "Overview",
                            "Conditions (${market.conditions.size})",
                            "Industries & Submarkets"
                        ),
                        selected = ColoniesTabState.innerSubTab
                    )
                    Divider(thickness = 1f, color = VanillaColors.dark)
                }
            }
        }
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        // Inner Sub-Tab Body (isolated from header so SearchBars inside sub-tabs keep focus)
        Box(Size.fillMaxSize(weight = 1f)) {
            when (ColoniesTabState.innerSubTab.value) {
                0 -> ColonyOverviewSubTab()
                1 -> ColonyConditionsSubTab()
                else -> ColonyIndustriesSubmarketsSubTab()
            }
        }
    }
}

private fun UIPanelAPI.ColonyOverviewSubTab() {
    Column(Size.fillMaxSize(), spacing = 0f) {
        @Suppress("UNUSED_VARIABLE")
        val rev = CommandDeckState.revision.value
        val market = ColonyActions.resolveInitialMarket(ColoniesTabState.selectedMarketId.value)
        if (market == null) {
            EmptyStateLine("Select a market to edit its overview settings.")
            return@Column
        }

        // 1. Colony Size (SetMarketSize) - clean 1..10 whole-pixel FillMax pip bank
        val maxStd = Misc.getMaxMarketSize(market)
        SectionHeading("Colony Size", Size.fillMaxWidth())
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
        Row(
            size = Size.fillMaxWidth(height = 20f),
            verticalAlignment = Alignment.CenterVertically,
            spacing = 10f
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, spacing = 3f) {
                Text("Current Size:", font = Font.INSIGNIA_15, color = VanillaColors.gray)
                Text("${market.size}", font = Font.INSIGNIA_15, color = VanillaColors.highlight)
            }
            Text(
                text = "(Standard max: $maxStd)",
                font = Font.INSIGNIA_15,
                color = VanillaColors.gray,
                modifier = Modifier.tooltip(
                    text = "Updates colony size, population, and growth immediately. Sizes above $maxStd exceed the standard player colony cap.",
                    width = 350f,
                    location = TooltipLocation.ABOVE,
                    bgAlpha = 1f
                )
            )
        }
        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))
        Row(size = Size.fillMaxWidth(height = 22f), spacing = 3f) {
            for (sz in 1..10) {
                key(sz) {
                    AreaCheckbox(
                        text = "$sz",
                        checked = market.size == sz,
                        size = Size.fillMaxSize(weight = 1f),
                        contentPadding = PaddingValues.Zero,
                        font = Font.INSIGNIA_15
                    ) {
                        ColonyActions.setMarketSize(market, sz)
                        ColoniesTabState.syncStabilitySlider(market)
                    }
                }
            }
        }
        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))

        // 2. Market Stability (SetMarketStability / AdjustMarketStability hybrid Slider + NumberField)
        val stabVal = market.stabilityValue.coerceIn(0f, 10f)
        val stabInt = stabVal.roundToInt()
        val cheatMod = ColonyActions.getStabilityCheatMod(market).roundToInt()
        SectionHeading("Market Stability", Size.fillMaxWidth())
        Spacer(Size.exact(1f, DeckSpacing.SLIDER_SECTION_TOP))
        Box(
            size = Size.fillMaxWidth(height = 20f),
            modifier = Modifier.padding(horizontal = DeckSpacing.SLIDER_PAD_H)
        ) {
            Slider(
                bind = ColoniesTabState.stabilitySlider,
                size = Size.fillMaxSize(),
                valueRange = 0f..10f,
                step = 1f,
                labelFormat = { v ->
                    val i = v.roundToInt().coerceIn(0, 10)
                    val mod = ColonyActions.getStabilityCheatMod(market).roundToInt()
                    "$i / 10 (Bonus: ${ColonyActions.formatSignedInt(mod)})"
                },
                onValueChange = { v ->
                    val target = v.roundToInt().coerceIn(0, 10)
                    if (market.stabilityValue.roundToInt().coerceIn(0, 10) != target) {
                        CommandDeckAudio.playTick()
                        ColonyActions.setMarketStability(market, target, reportFeedback = false)
                    }
                }
            )
        }
        Spacer(Size.exact(1f, DeckSpacing.SLIDER_SECTION_TOP))
        Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = 6f) {
            Text(
                text = "Stability:",
                font = Font.INSIGNIA_15,
                color = VanillaColors.gray
            )
            NumberField(
                value = stabInt,
                draft = ColoniesTabState.stabilityDraft,
                min = 0,
                max = 10,
                step = 1,
                bigStep = 2,
                hugeStep = 5,
                fieldWidth = 58f,
                placeholder = "Stability",
                onCommit = { target ->
                    ColonyActions.setMarketStability(market, target)
                    ColoniesTabState.syncStabilitySlider(market)
                }
            )
            FlexSpacer()
            Button("Max (10)", Size.exact(86f, 20f), cutStyle = CutStyle.BL_TR) {
                ColonyActions.setMarketStabilityMax(market)
                ColoniesTabState.syncStabilitySlider(market)
            }
            Button(
                text = "Reset Bonus",
                size = Size.exact(100f, 20f),
                cutStyle = CutStyle.BL_TR,
                enabled = cheatMod != 0,
                modifier = Modifier.tooltip(
                    text = "Removes Command Deck's stability bonus and restores ${market.name}'s natural stability.",
                    width = 340f,
                    location = TooltipLocation.ABOVE,
                    bgAlpha = 1f
                )
            ) {
                ColonyActions.resetMarketStabilityMod(market)
                ColoniesTabState.syncStabilitySlider(market)
            }
        }
        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))

        // 3. Batch Construction (FastBuild)
        val activeBuilds = ColonyActions.countActiveBuilds(market)
        val totalPlayerBuilds = ColonyActions.countAllPlayerColonyActiveBuilds()
        SectionHeading("Construction Acceleration", Size.fillMaxWidth())
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
        Row(verticalAlignment = Alignment.CenterVertically, spacing = 6f) {
            Button(
                text = "Finish This Market ($activeBuilds)",
                size = Size.exact(185f, 20f),
                cutStyle = CutStyle.BL_TR,
                enabled = activeBuilds > 0,
                modifier = Modifier.tooltip(
                    text = if (activeBuilds > 0) {
                        "Instantly finish $activeBuilds building or upgrading ${if (activeBuilds == 1) "industry" else "industries"} on ${market.name}."
                    } else {
                        "No industries are currently building or upgrading on ${market.name}."
                    },
                    width = 340f,
                    location = TooltipLocation.ABOVE,
                    bgAlpha = 1f
                )
            ) {
                ColonyActions.fastBuildMarket(market)
            }
            Button(
                text = "Finish All Player Colonies",
                size = Size.exact(205f, 20f),
                cutStyle = CutStyle.BL_TR,
                enabled = totalPlayerBuilds > 0,
                modifier = Modifier.tooltip(
                    text = if (totalPlayerBuilds > 0) {
                        "Instantly finish $totalPlayerBuilds building or upgrading ${if (totalPlayerBuilds == 1) "industry" else "industries"} across all player colonies."
                    } else {
                        "No industries are currently building or upgrading across your colonies."
                    },
                    width = 340f,
                    location = TooltipLocation.ABOVE,
                    bgAlpha = 1f
                )
            ) {
                ColonyActions.fastBuildAllPlayerColonies()
            }
        }
        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))

        // 4. Danger Zone (DestroyColony)
        val storyCritical = Misc.isStoryCritical(market)
        val destroyReason = when {
            market.primaryEntity == null -> "This market has no station or planet to destroy."
            market.primaryEntity.isDiscoverable -> "Unexplored entities cannot be decivilized."
            else -> null
        }
        SectionHeading("Danger Zone", Size.fillMaxWidth())
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
        if (storyCritical) {
            Text(
                text = "Story-critical market: destroying ${market.name} may break story quests.",
                size = Size.fillMaxWidth(),
                font = Font.INSIGNIA_15,
                color = VanillaColors.negative
            )
            Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))
        }
        GuardedButton(
            text = "Destroy Colony",
            reason = destroyReason,
            size = Size.exact(145f, 20f),
            cutStyle = CutStyle.ALL,
            tooltip = "Permanently decivilize ${market.name} and remove it from the sector economy (requires confirmation).",
            tooltipLocation = TooltipLocation.LEFT,
            reserveReasonLine = destroyReason != null
        ) {
            val factionName = formatFactionName(market.faction)
            val consequence = if (storyCritical) {
                "Story-critical market: destroying this colony can permanently break vanilla or mod quests. All industries, submarkets, and population will be destroyed."
            } else {
                "Size ${market.size} $factionName colony will be permanently decivilized and removed from the sector economy."
            }
            CommandDeckFeedback.confirm(
                message = "Destroy colony ${market.name}?",
                highlightTerms = listOf(market.name to VanillaColors.highlight),
                consequence = consequence,
                confirmLabel = "Destroy"
            ) {
                ColonyActions.destroyColony(market)
                ColoniesTabState.selectedMarketId.value = null
                ColoniesTabState.syncStabilitySlider(ColonyActions.resolveInitialMarket(null))
            }
        }
    }
}

private fun UIPanelAPI.ColonyConditionsSubTab() {
    Column(Size.fillMaxSize(), spacing = 0f) {
        // 1. Active Conditions (20 + 12 + 100 = 132f exact cap so 10+ conditions never squeeze Add Condition)
        Box(Size.fillMaxWidth(height = 132f)) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val market = ColonyActions.resolveInitialMarket(ColoniesTabState.selectedMarketId.value)
            Column(Size.fillMaxSize(), spacing = 0f) {
                val conditions = market?.conditions?.toList() ?: emptyList()
                SectionHeading("Active Conditions (${conditions.size})", Size.fillMaxWidth())
                Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
                Column(
                    size = Size.fillMaxWidth(height = 100f),
                    overflow = Overflow.ScrollVertical,
                    modifier = Modifier
                        .background(VanillaColors.panel)
                        .border(VanillaColors.dark, 1f)
                        .padding(horizontal = 8f, vertical = 6f)
                ) {
                    if (market == null || conditions.isEmpty()) {
                        EmptyStateLine("No active conditions.")
                    } else {
                        FlowRow(
                            size = Size.fillMaxWidth(),
                            spacing = 4f,
                            crossAxisSpacing = 4f
                        ) {
                            for (cond in conditions) {
                                key(cond.idForPluginModifications ?: cond.id) {
                                    ActiveConditionChip(market, cond)
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))

        // 2. Add Condition Header + Isolated SearchBar
        SectionHeading("Add Condition", Size.fillMaxWidth())
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        SearchBar(
            query = ColoniesTabState.condSearch,
            placeholder = "Search condition name or ID..."
        )
        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Category Filter Chips (22px height)
        Box(Size.fillMaxWidth(height = 22f)) {
            val chips = ConditionCategory.entries.map { FilterChip(it.id, it.label) }
            SingleChipRow(
                chips = chips,
                selectedId = ColoniesTabState.condCategory.value,
                onSelect = { ColoniesTabState.condCategory.value = it }
            )
        }
        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // 3. Condition Picker Table (whole-row snapping via fitWholeRows = true)
        Box(Size.fillMaxSize(weight = 1f)) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val market = ColonyActions.resolveInitialMarket(ColoniesTabState.selectedMarketId.value)
            if (market == null) {
                EmptyStateLine("Select a market first.")
                return@Box
            }

            val query = ColoniesTabState.condSearch.value.trim().lowercase(Locale.ROOT)
            val catId = ColoniesTabState.condCategory.value

            val rows = Global.getSettings().allMarketConditionSpecs
                .asSequence()
                .filter { !ColonyActions.isPopulationCondition(it.id) }
                .map { spec ->
                    val name = spec.name?.takeIf { it.isNotBlank() } ?: spec.id
                    val cat = ColonyActions.classifyCondition(spec)
                    val conflicts = ColonyActions.findConflictingConditions(market, spec)
                    val replaces = if (conflicts.isEmpty()) {
                        "-"
                    } else {
                        conflicts.joinToString(", ") { it.name ?: it.id }
                    }
                    ConditionPickerRow(
                        spec = spec,
                        name = name,
                        iconPath = safeSpritePath(spec.icon),
                        alreadyHas = market.hasCondition(spec.id),
                        replacesText = replaces,
                        category = cat
                    )
                }
                .filter { row ->
                    (catId == ConditionCategory.ALL.id || row.category.id == catId) &&
                        (query.isEmpty() ||
                            row.name.lowercase(Locale.ROOT).contains(query) ||
                            row.spec.id.lowercase(Locale.ROOT).contains(query))
                }
                .sortedBy { it.name.lowercase(Locale.ROOT) }
                .toList()

            Table(
                items = rows,
                size = Size.fillMaxSize(),
                rowKey = { it.spec.id },
                itemHeight = 36f,
                emptyText = "No matching market conditions.",
                rowModifier = { row ->
                    Modifier
                        .hoverBackground()
                        .tooltip(width = 400f, location = TooltipLocation.LEFT, bgAlpha = 1f) {
                            populatePreviewConditionTooltip(row.spec, market, 400f)
                            if (row.replacesText != "-") {
                                addPara("Will auto-replace: ${row.replacesText}", VanillaColors.highlight, 8f)
                            }
                        }
                },
                sort = ColoniesTabState.condTableSort,
                fitWholeRows = true
            ) {
                column("Condition", weight = 1f, align = TextAlign.Left) { row ->
                    custom {
                        Row(
                            size = Size.fillMaxWidth(height = 32f),
                            verticalAlignment = Alignment.CenterVertically,
                            spacing = 5f,
                            modifier = Modifier
                                .align(Alignment.CenterLeft)
                                .padding(horizontal = 5f)
                        ) {
                            if (row.iconPath != null) {
                                Image(row.iconPath, Size.exact(26f, 26f))
                            }
                            Text(
                                text = row.name,
                                size = Size.fillMaxWidth(weight = 1f),
                                font = Font.INSIGNIA_15,
                                color = if (row.alreadyHas) VanillaColors.gray else VanillaColors.text,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }.sortBy { it.name.lowercase(Locale.ROOT) }

                column("Replaces", width = 165f, align = TextAlign.Left) { row ->
                    cell(
                        text = row.replacesText,
                        color = if (row.replacesText == "-") VanillaColors.gray else VanillaColors.highlight
                    )
                }.sortBy { it.replacesText }

                column("Add", width = 68f, align = TextAlign.Center) { row ->
                    custom {
                        Button(
                            text = if (row.alreadyHas) "Active" else "Add",
                            size = Size.exact(56f, 20f),
                            contentPadding = PaddingValues.Zero,
                            cutStyle = CutStyle.ALL,
                            enabled = !row.alreadyHas,
                            modifier = Modifier.align(Alignment.Center)
                        ) {
                            ColonyActions.addCondition(market, row.spec.id)
                        }
                    }
                }
            }
        }
    }
}

private fun UIPanelAPI.ActiveConditionChip(market: MarketAPI, cond: MarketConditionAPI) {
    val isPop = ColonyActions.isPopulationCondition(cond.id)
    val name = cond.name?.takeIf { it.isNotBlank() } ?: cond.id
    val iconPath = safeSpritePath(cond.spec?.icon)
    val footerHint = if (isPop) {
        "Set automatically by colony size. Change it under Overview -> Colony Size."
    } else {
        "Click X to remove $name from ${market.name}."
    }

    val tipWidth = VanillaTooltips.conditionTooltipWidth(cond)

    Row(
        size = Size.mixed(Axis.WrapContent, Axis.Exact(24f)),
        verticalAlignment = Alignment.CenterVertically,
        spacing = 3f,
        modifier = Modifier
            .background(VanillaColors.panel)
            .border(VanillaColors.dark, 1f)
            .padding(horizontal = 5f, vertical = 2f)
            .tooltip(width = tipWidth, location = TooltipLocation.BELOW, bgAlpha = 1f) {
                populateActiveConditionTooltip(cond, tipWidth, footerHint = footerHint)
            }
    ) {
        if (iconPath != null) {
            Image(iconPath, Size.exact(18f, 18f))
        }
        Text(
            text = name,
            font = Font.INSIGNIA_15,
            color = if (isPop) VanillaColors.gray else VanillaColors.text
        )
        if (!isPop) {
            Button(
                text = "X",
                size = Size.exact(18f, 18f),
                contentPadding = PaddingValues.Zero,
                cutStyle = CutStyle.ALL
            ) {
                ColonyActions.removeCondition(market, cond)
            }
        }
    }
}

private fun UIPanelAPI.ColonyIndustriesSubmarketsSubTab() {
    Row(Size.fillMaxSize(), spacing = DeckSpacing.PANE_GUTTER) {
        // Left: 470f fixed, toggles cleanly between Active Industries and + Add Industry
        Box(Size.fillMaxHeight(width = 470f)) {
            if (ColoniesTabState.industryAddMode.value) {
                AddIndustryPickerPane()
            } else {
                ActiveIndustriesPane()
            }
        }

        // Right: Submarkets Checklist (AddSubmarket / RemoveSubmarket), flush with left column bottom
        Box(Size.fillMaxSize(weight = 1f)) {
            SubmarketsChecklistPane()
        }
    }
}

private fun UIPanelAPI.ActiveIndustriesPane() {
    Column(Size.fillMaxSize(), spacing = 0f) {
        @Suppress("UNUSED_VARIABLE")
        val rev = CommandDeckState.revision.value
        val market = ColonyActions.resolveInitialMarket(ColoniesTabState.selectedMarketId.value)
        if (market == null) {
            SectionHeading("Industries", Size.fillMaxWidth())
            Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
            EmptyStateLine("Select a market first.")
            return@Column
        }

        val industries = market.industries.toList()
        val atLimit = industries.size >= 12
        SectionHeading(
            text = "Industries (${industries.size} / 12)",
            size = Size.fillMaxWidth(),
            modifier = if (atLimit) {
                Modifier.tooltip(
                    text = "Market has ${industries.size} industries. Vanilla colony UI displays at most 12 slots.",
                    width = 350f,
                    location = TooltipLocation.ABOVE,
                    bgAlpha = 1f
                )
            } else {
                Modifier
            }
        )
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        Box(Size.fillMaxSize(weight = 1f)) {
            if (industries.isEmpty()) {
                EmptyStateLine("No industries installed.")
            } else {
                LazyColumn(
                    items = industries,
                    size = Size.fillMaxSize(),
                    itemHeight = 49f,
                    key = { it.id },
                    spacing = 3f,
                    fitWholeRows = true
                ) { ind ->
                    ActiveIndustryRow(market, ind)
                }
            }
        }
        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        Button(
            text = "+ Add Industry",
            size = Size.fillMaxWidth(height = 20f),
            cutStyle = CutStyle.BOTTOM
        ) {
            ColoniesTabState.industryAddMode.value = true
        }
    }
}

private fun UIPanelAPI.ActiveIndustryRow(market: MarketAPI, ind: Industry) {
    val isPop = ind.id == Industries.POPULATION
    val isWorking = !isPop && (ind.isBuilding || ind.isUpgrading)
    val name = ind.currentName?.takeIf { it.isNotBlank() } ?: ind.spec?.name ?: ind.id
    val imgPath = safeSpritePath(ind.currentImage ?: ind.spec?.imageName)
    val statusText = when {
        isPop -> "Operational (Size ${market.size})"
        ind.isUpgrading -> "Upgrading (${ind.buildOrUpgradeDaysText ?: "in progress"})"
        ind.isBuilding -> "Building (${ind.buildOrUpgradeDaysText ?: "in progress"})"
        ind.isDisrupted -> "Disrupted (${ind.disruptedDays.roundToInt()}d)"
        else -> "Operational"
    }
    val statusColor = when {
        isWorking -> VanillaColors.highlight
        !isPop && ind.isDisrupted -> VanillaColors.negative
        else -> VanillaColors.gray
    }

    val tipWidth = VanillaTooltips.industryTooltipWidth(ind)

    Row(
        size = Size.fillMaxWidth(height = 48f),
        verticalAlignment = Alignment.CenterVertically,
        spacing = 8f,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .background(VanillaColors.panel)
            .border(VanillaColors.dark, 1f)
            .hoverBackground()
            .padding(horizontal = 10f, vertical = 5f)
            .tooltip(width = tipWidth, location = TooltipLocation.LEFT, bgAlpha = 1f) {
                populateActiveIndustryTooltip(ind, tipWidth)
            }
    ) {
        if (imgPath != null) {
            Image(imgPath, Size.exact(52f, 28f))
        }
        Column(Size.fillMaxWidth(weight = 1f), spacing = 2f) {
            Text(
                text = name,
                size = Size.fillMaxWidth(),
                font = Font.INSIGNIA_15,
                color = VanillaColors.base,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = statusText,
                size = Size.fillMaxWidth(),
                font = Font.INSIGNIA_15,
                color = statusColor,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isWorking && !isPop) {
            Button(
                text = "Finish",
                size = Size.exact(56f, 20f),
                contentPadding = PaddingValues.Zero,
                cutStyle = CutStyle.ALL
            ) {
                ind.finishBuildingOrUpgrading()
                market.reapplyIndustries()
                CommandDeckFeedback.reportSuccess("Finished building '$name' on ${market.name}.")
            }
        }
        Button(
            text = "Remove",
            size = Size.exact(64f, 20f),
            contentPadding = PaddingValues.Zero,
            cutStyle = CutStyle.ALL,
            enabled = !isPop,
            modifier = if (isPop) {
                Modifier.tooltip(
                    text = "Population & Infrastructure cannot be removed.",
                    width = 300f,
                    location = TooltipLocation.LEFT,
                    bgAlpha = 1f
                )
            } else {
                Modifier
            }
        ) {
            ColonyActions.removeIndustry(market, ind.id)
        }
    }
}

private fun UIPanelAPI.AddIndustryPickerPane() {
    Column(Size.fillMaxSize(), spacing = 0f) {
        // Top toolbar (isolated from SearchBar)
        Row(
            size = Size.fillMaxWidth(height = 22f),
            verticalAlignment = Alignment.CenterVertically,
            spacing = 5f
        ) {
            Button(
                text = "Back to Active",
                size = Size.exact(118f, 20f),
                cutStyle = CutStyle.BL_TR
            ) {
                ColoniesTabState.industryAddMode.value = false
            }
            Checkbox(
                text = "Instant Complete",
                bind = ColoniesTabState.industryInstant
            )
            FlexSpacer()
            Box(Size.wrapContent()) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val market = ColonyActions.resolveInitialMarket(ColoniesTabState.selectedMarketId.value)
                if (market != null && market.industries.size >= 12) {
                    Text(
                        text = "${market.industries.size}/12 slots",
                        font = Font.INSIGNIA_15,
                        color = VanillaColors.negative
                    )
                }
            }
        }
        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Isolated SearchBar + Params TextField (22px unified height)
        SearchBar(
            query = ColoniesTabState.industrySearch,
            placeholder = "Search industry name or ID..."
        )
        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        val paramsTip = Modifier.tooltip(
            text = "Optional extra parameters used by some modded industries (leave blank for standard industries).",
            width = 350f,
            location = TooltipLocation.ABOVE,
            bgAlpha = 1f
        )
        Row(
            size = Size.fillMaxWidth(height = 22f),
            verticalAlignment = Alignment.CenterVertically,
            spacing = 6f
        ) {
            Text("Params:", font = Font.INSIGNIA_15, color = VanillaColors.gray, modifier = paramsTip)
            TextField(
                bind = ColoniesTabState.industryParams,
                size = Size.fillMaxWidth(height = 22f, weight = 1f),
                contentPadding = PaddingValues.symmetric(horizontal = 6f, vertical = 1f),
                font = Font.INSIGNIA_15,
                placeholder = "Optional space-separated industry parameters",
                modifier = paramsTip,
                onSubmit = { paramsText ->
                    val market = ColonyActions.resolveInitialMarket(ColoniesTabState.selectedMarketId.peek())
                        ?: return@TextField
                    val query = ColoniesTabState.industrySearch.peek().trim().lowercase(Locale.ROOT)
                    if (query.isEmpty()) return@TextField
                    val matches = Global.getSettings().allIndustrySpecs
                        .filter { spec ->
                            spec.id != Industries.POPULATION &&
                                !market.hasIndustry(spec.id) &&
                                ((spec.name ?: spec.id).lowercase(Locale.ROOT).contains(query) ||
                                    spec.id.lowercase(Locale.ROOT).contains(query))
                        }
                    if (matches.size == 1) {
                        ColonyActions.addIndustry(
                            market = market,
                            industryId = matches[0].id,
                            rawParams = paramsText,
                            instantComplete = ColoniesTabState.industryInstant.peek()
                        )
                    }
                }
            )
        }
        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Whole-row snapping Industry Picker Table (44px rows)
        Box(Size.fillMaxSize(weight = 1f)) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val market = ColonyActions.resolveInitialMarket(ColoniesTabState.selectedMarketId.value)
            if (market == null) {
                EmptyStateLine("Select a market first.")
                return@Box
            }

            val query = ColoniesTabState.industrySearch.value.trim().lowercase(Locale.ROOT)
            val rows = Global.getSettings().allIndustrySpecs
                .asSequence()
                .filter { it.id != Industries.POPULATION }
                .map { spec ->
                    val name = spec.name?.takeIf { it.isNotBlank() } ?: spec.id
                    val kind = when {
                        spec.hasTag(Industries.TAG_INDUSTRY) -> "Industry"
                        spec.hasTag(Industries.TAG_STRUCTURE) -> "Structure"
                        else -> "Other"
                    }
                    val conflicts = ColonyActions.findConflictingIndustries(market, spec)
                    val replaces = if (conflicts.isEmpty()) {
                        "-"
                    } else {
                        conflicts.joinToString(", ") { it.name ?: it.id }
                    }
                    IndustryPickerRow(
                        spec = spec,
                        name = name,
                        imagePath = safeSpritePath(spec.imageName),
                        kindLabel = kind,
                        alreadyHas = market.hasIndustry(spec.id),
                        replacesText = replaces
                    )
                }
                .filter { row ->
                    query.isEmpty() ||
                        row.name.lowercase(Locale.ROOT).contains(query) ||
                        row.spec.id.lowercase(Locale.ROOT).contains(query)
                }
                .sortedBy { it.name.lowercase(Locale.ROOT) }
                .toList()

            Table(
                items = rows,
                size = Size.fillMaxSize(),
                rowKey = { it.spec.id },
                itemHeight = 44f,
                emptyText = "No matching industries.",
                rowModifier = { row ->
                    Modifier
                        .hoverBackground()
                        .tooltip(width = 400f, location = TooltipLocation.LEFT, bgAlpha = 1f) {
                            populatePreviewIndustryTooltip(row.spec, market, 400f)
                            if (row.replacesText != "-") {
                                addPara("Upgrade chain replaces: ${row.replacesText}", VanillaColors.highlight, 8f)
                            }
                            if (market.industries.size >= 12) {
                                addPara(
                                    "Market already has ${market.industries.size} industries (vanilla UI shows 12).",
                                    VanillaColors.negative,
                                    6f
                                )
                            }
                        }
                },
                sort = ColoniesTabState.industryTableSort,
                fitWholeRows = true
            ) {
                column("Industry", weight = 1f, align = TextAlign.Left) { row ->
                    custom {
                        Row(
                            size = Size.fillMaxWidth(height = 38f),
                            verticalAlignment = Alignment.CenterVertically,
                            spacing = 5f,
                            modifier = Modifier
                                .align(Alignment.CenterLeft)
                                .padding(horizontal = 5f)
                        ) {
                            if (row.imagePath != null) {
                                Image(row.imagePath, Size.exact(46f, 24f))
                            }
                            Column(Size.fillMaxWidth(weight = 1f), spacing = 2f) {
                                Text(
                                    text = row.name,
                                    size = Size.fillMaxWidth(),
                                    font = Font.INSIGNIA_15,
                                    color = if (row.alreadyHas) VanillaColors.gray else VanillaColors.text,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = row.kindLabel,
                                    size = Size.fillMaxWidth(),
                                    font = Font.INSIGNIA_15,
                                    color = VanillaColors.gray,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }.sortBy { it.name.lowercase(Locale.ROOT) }

                column("Replaces", width = 125f, align = TextAlign.Left) { row ->
                    cell(
                        text = row.replacesText,
                        color = if (row.replacesText == "-") VanillaColors.gray else VanillaColors.highlight
                    )
                }.sortBy { it.replacesText }

                column("Add", width = 66f, align = TextAlign.Center) { row ->
                    custom {
                        Button(
                            text = if (row.alreadyHas) "Active" else "Add",
                            size = Size.exact(54f, 20f),
                            contentPadding = PaddingValues.Zero,
                            cutStyle = CutStyle.ALL,
                            enabled = !row.alreadyHas,
                            modifier = Modifier.align(Alignment.Center)
                        ) {
                            ColonyActions.addIndustry(
                                market = market,
                                industryId = row.spec.id,
                                rawParams = ColoniesTabState.industryParams.peek(),
                                instantComplete = ColoniesTabState.industryInstant.peek()
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun UIPanelAPI.SubmarketsChecklistPane() {
    Column(Size.fillMaxSize(), spacing = 0f) {
        SectionHeading("Submarkets", Size.fillMaxWidth())
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        Column(
            size = Size.fillMaxSize(weight = 1f),
            overflow = Overflow.ScrollVertical,
            spacing = DeckSpacing.TIGHT_GAP,
            modifier = Modifier
                .background(VanillaColors.panel)
                .border(VanillaColors.dark, 1f)
                .padding(horizontal = 10f, vertical = 8f)
        ) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val market = ColonyActions.resolveInitialMarket(ColoniesTabState.selectedMarketId.value)
            if (market == null) {
                EmptyStateLine("Select a market first.")
                return@Column
            }

            val specs = Global.getSettings().allSubmarketSpecs
                .map { it to ColonyActions.formatSubmarketName(it.name, it.id) }
                .sortedBy { it.second.lowercase(Locale.ROOT) }

            if (specs.isEmpty()) {
                EmptyStateLine("No submarkets available.")
            } else {
                for ((spec, label) in specs) {
                    key(spec.id) {
                        val hasSub = market.hasSubmarket(spec.id)
                        Checkbox(
                            text = label,
                            checked = hasSub,
                            size = Size.fillMaxWidth(),
                            modifier = Modifier.tooltip(
                                width = 350f,
                                location = TooltipLocation.LEFT,
                                bgAlpha = 1f
                            ) {
                                addTitle(label)
                                if (!spec.desc.isNullOrBlank()) {
                                    addPara(spec.desc, VanillaColors.text, 6f)
                                }
                                addPara("ID: ${spec.id}", VanillaColors.gray, 6f)
                            }
                        ) { checked ->
                            if (checked) {
                                ColonyActions.addSubmarket(market, spec.id)
                            } else if (spec.id == Submarkets.SUBMARKET_STORAGE) {
                                val (stacks, ships) = ColonyActions.getStorageContentsCount(market)
                                if (stacks > 0 || ships > 0) {
                                    CommandDeckFeedback.confirm(
                                        message = "Remove Storage submarket from ${market.name}?",
                                        highlightTerms = listOf(
                                            "Storage" to VanillaColors.highlight,
                                            market.name to VanillaColors.highlight
                                        ),
                                        consequence = "Storage currently holds ${formatInt(stacks)} cargo stacks and ${formatInt(ships)} mothballed ships. Removing it will delete these stored items.",
                                        confirmLabel = "Remove"
                                    ) {
                                        ColonyActions.removeSubmarket(market, spec.id)
                                    }
                                } else {
                                    ColonyActions.removeSubmarket(market, spec.id)
                                }
                            } else {
                                ColonyActions.removeSubmarket(market, spec.id)
                            }
                        }
                    }
                }
            }
        }
    }
}
