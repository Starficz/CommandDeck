package org.starficz.commanddeck.ui.tabs

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.FactionAPI
import com.fs.starfarer.api.fleet.FleetMemberAPI
import com.fs.starfarer.api.impl.campaign.DModManager
import com.fs.starfarer.api.impl.campaign.ids.Factions
import com.fs.starfarer.api.impl.campaign.ids.FleetTypes
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.special.ShipRecoverySpecial.ShipCondition
import com.fs.starfarer.api.ui.CutStyle
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation
import com.fs.starfarer.api.ui.UIPanelAPI
import org.starficz.commanddeck.actions.FleetActions
import org.starficz.commanddeck.actions.FleetActions.FleetDestination
import org.starficz.commanddeck.actions.FleetActions.ShipHullRow
import org.starficz.commanddeck.actions.FleetActions.SpawnAiOrder
import org.starficz.commanddeck.actions.StorageActions
import org.starficz.commanddeck.state.CommandDeckFeedback
import org.starficz.commanddeck.state.CommandDeckHooks
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.ui.CodexHelper
import org.starficz.commanddeck.ui.CommandDeckAudio
import org.starficz.commanddeck.ui.DeckSpacing
import org.starficz.commanddeck.ui.EmptyStateLine
import org.starficz.commanddeck.ui.FilterChip
import org.starficz.commanddeck.ui.GuardedButton
import org.starficz.commanddeck.ui.NumberField
import org.starficz.commanddeck.ui.SearchBar
import org.starficz.commanddeck.ui.SingleChipRow
import org.starficz.commanddeck.ui.SubModeStrip
import org.starficz.commanddeck.ui.VanillaTooltips
import org.starficz.commanddeck.ui.deckVanillaTooltip
import org.starficz.commanddeck.ui.formatFactionName
import org.starficz.commanddeck.ui.formatInt
import org.starficz.commanddeck.ui.populateFactionTooltip
import org.starficz.commanddeck.ui.safeSpritePath
import org.starficz.starui.Alignment
import org.starficz.starui.Size
import org.starficz.starui.TextAlign
import org.starficz.starui.TextOverflow
import org.starficz.starui.UIState
import org.starficz.starui.components.AreaCheckbox
import org.starficz.starui.components.Box
import org.starficz.starui.components.Button
import org.starficz.starui.components.Checkbox
import org.starficz.starui.components.Column
import org.starficz.starui.components.FlexSpacer
import org.starficz.starui.components.Image
import org.starficz.starui.components.LazyColumn
import org.starficz.starui.components.ProgressBar
import org.starficz.starui.components.Row
import org.starficz.starui.components.SectionHeading
import org.starficz.starui.components.ShipDisplay
import org.starficz.starui.components.Slider
import org.starficz.starui.components.Spacer
import org.starficz.starui.components.StatGrid
import org.starficz.starui.components.Table
import org.starficz.starui.components.TableSort
import org.starficz.starui.components.Text
import org.starficz.starui.components.TextField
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

private object FleetTabState {
    val subMode = UIState(0) // 0: Spawner & Derelicts, 1: Maintenance & OP, 2: Spawn NPC Fleet

    // Mode 2A: Ship Spawner & Derelicts
    val shipSearch = UIState("")
    val showHiddenHulls = UIState(false)
    val hullSizeFilter = UIState("all")
    val designFilter = UIState("all")
    val shipSort = UIState<TableSort?>(null)
    val selectedHullId = UIState<String?>(null)
    val variantMode = UIState(0) // 0: Empty Hull, 1: Fitted Variant
    val selectedVariantId = UIState<String?>(null)
    val spawnQty = UIState(1)
    val shipQtyDraft = UIState("1")
    val spawnDest = UIState(FleetDestination.PLAYER_FLEET)
    val spawnMothballed = UIState(false)
    val derelictCondition = UIState(ShipCondition.BATTERED)
    val batchHullDest = UIState(FleetDestination.STORAGE)

    // Mode 2B: Maintenance & OP Bonus
    val fleetSort = UIState<TableSort?>(null)
    val flatOpDraft = UIState("+0 OP")
    val pctOpDraft = UIState("+0%")

    // Mode 2C: Spawn NPC Fleet
    val factionSearch = UIState("")
    val showHiddenFactions = UIState(false)
    val selectedSpawnFactionId = UIState<String?>(Factions.PIRATES)
    val spawnFp = UIState(100)
    val spawnFpDraft = UIState("100")
    val spawnFpSlider = UIState(100f)
    val spawnFleetType = UIState(FleetTypes.PATROL_MEDIUM)
    val spawnQualitySlider = UIState(100f)
    val useDoctrineQuality = UIState(true)
    val spawnFleetName = UIState("")
    val spawnAiOrder = UIState(SpawnAiOrder.ORBIT_HERE)

    init {
        CommandDeckHooks.registerResetCallback { reset() }
    }

    fun ensureRegistered() {
        // Trigger object init so reset callback is registered on first open.
    }

    fun reset() {
        subMode.value = 0
        shipSearch.value = ""
        showHiddenHulls.value = false
        hullSizeFilter.value = "all"
        designFilter.value = "all"
        shipSort.value = null
        selectedHullId.value = null
        variantMode.value = 0
        selectedVariantId.value = null
        spawnQty.value = 1
        shipQtyDraft.value = "1"
        spawnDest.value = FleetDestination.PLAYER_FLEET
        spawnMothballed.value = false
        derelictCondition.value = ShipCondition.BATTERED
        batchHullDest.value = FleetDestination.STORAGE
        fleetSort.value = null
        flatOpDraft.value = "+0 OP"
        pctOpDraft.value = "+0%"
        factionSearch.value = ""
        showHiddenFactions.value = false
        selectedSpawnFactionId.value = Factions.PIRATES
        spawnFp.value = 100
        spawnFpDraft.value = "100"
        spawnFpSlider.value = 100f
        spawnFleetType.value = FleetTypes.PATROL_MEDIUM
        spawnQualitySlider.value = 100f
        useDoctrineQuality.value = true
        spawnFleetName.value = ""
        spawnAiOrder.value = SpawnAiOrder.ORBIT_HERE
    }
}

fun UIPanelAPI.FleetTab(tabW: Float, tabH: Float) {
    FleetTabState.ensureRegistered()
    val bodyH = (tabH - 22f - DeckSpacing.ROW_GAP).coerceAtLeast(320f)

    Column(Size.exact(tabW, tabH), spacing = DeckSpacing.ROW_GAP) {
        SubModeStrip(
            modes = listOf("Ship Spawner & Derelicts", "Maintenance & OP Bonus", "Spawn NPC Fleet"),
            selected = FleetTabState.subMode,
            height = 22f
        )

        Box(Size.exact(tabW, bodyH)) {
            when (FleetTabState.subMode.value) {
                0 -> ShipSpawnerMode(tabW, bodyH)
                1 -> MaintenanceMode(tabW, bodyH)
                else -> SpawnNpcFleetMode(tabW, bodyH)
            }
        }
    }
}

// =============================================================================
// Mode 2A: Ship Spawner & Derelicts (AddShip, AllHulls, SpawnDerelict)
// =============================================================================

private fun UIPanelAPI.ShipSpawnerMode(tabW: Float, bodyH: Float) {
    val rightW = 480f
    val leftW = tabW - rightW - DeckSpacing.PANE_GUTTER

    Row(Size.exact(tabW, bodyH), spacing = DeckSpacing.PANE_GUTTER) {
        // Left Pane: Search (isolated from revision) + Filters + Virtualized Hull Table
        Column(Size.exact(leftW, bodyH), spacing = DeckSpacing.TIGHT_GAP) {
            SearchBar(
                query = FleetTabState.shipSearch,
                placeholder = "Search hull name, ID, class...",
                trailing = {
                    Checkbox(
                        text = "Show Hidden",
                        bind = FleetTabState.showHiddenHulls,
                        modifier = Modifier.tooltip(
                            text = "Show hidden ships, D-mod hulls, and station modules.",
                            width = 350f,
                            location = TooltipLocation.BELOW,
                            bgAlpha = 1f
                        )
                    )
                }
            )

            // Isolated reactive list + filter chip scope (does not rebuild SearchBar on click)
            Column(Size.fillMaxSize(), spacing = DeckSpacing.TIGHT_GAP) {
                val showHidden = FleetTabState.showHiddenHulls.value
                val query = FleetTabState.shipSearch.value.trim().lowercase(Locale.ROOT)
                val sizeFilter = FleetTabState.hullSizeFilter.value
                val designFilter = FleetTabState.designFilter.value
                val selectedId = FleetTabState.selectedHullId.value

                val allHulls = FleetActions.getShipHulls(includeHidden = showHidden)
                val searchMatched = if (query.isEmpty()) {
                    allHulls
                } else {
                    allHulls.filter { row ->
                        row.name.lowercase(Locale.ROOT).contains(query) ||
                            row.hullId.lowercase(Locale.ROOT).contains(query) ||
                            row.designation.lowercase(Locale.ROOT).contains(query) ||
                            row.manufacturer.lowercase(Locale.ROOT).contains(query)
                    }
                }

                val sizeFiltered = if (sizeFilter == "all") {
                    searchMatched
                } else {
                    searchMatched.filter { it.sizeId == sizeFilter }
                }

                val frigateCount = searchMatched.count { it.sizeId == "frigate" }
                val destroyerCount = searchMatched.count { it.sizeId == "destroyer" }
                val cruiserCount = searchMatched.count { it.sizeId == "cruiser" }
                val capitalCount = searchMatched.count { it.sizeId == "capital" }

                SingleChipRow(
                    chips = listOf(
                        FilterChip("all", "All", searchMatched.size),
                        FilterChip("frigate", "Frigate", frigateCount),
                        FilterChip("destroyer", "Destroyer", destroyerCount),
                        FilterChip("cruiser", "Cruiser", cruiserCount),
                        FilterChip("capital", "Capital", capitalCount)
                    ),
                    selectedId = sizeFilter,
                    onSelect = { FleetTabState.hullSizeFilter.value = it }
                )

                SingleChipRow(
                    chips = listOf(
                        FilterChip("all", "All"),
                        FilterChip("low", "Low Tech"),
                        FilterChip("mid", "Midline"),
                        FilterChip("high", "High Tech"),
                        FilterChip("other", "Other")
                    ),
                    selectedId = designFilter,
                    onSelect = { FleetTabState.designFilter.value = it }
                )

                val filtered = if (designFilter == "all") {
                    sizeFiltered
                } else {
                    sizeFiltered.filter { it.designId == designFilter }
                }

                val effectiveSelectedId = selectedId?.takeIf { id -> allHulls.any { it.hullId == id } }
                    ?: allHulls.firstOrNull()?.hullId

                Box(Size.fillMaxSize()) {
                    if (filtered.isEmpty()) {
                        EmptyStateLine("No matching ship hulls.")
                    } else {
                        Table(
                            items = filtered,
                            size = Size.fillMaxSize(),
                            rowKey = { it.hullId },
                            itemHeight = 30f,
                            fitWholeRows = true,
                            sort = FleetTabState.shipSort,
                            rowModifier = { row ->
                                (if (row.hullId == effectiveSelectedId) Modifier.background(VanillaColors.dark) else Modifier)
                                    .deckVanillaTooltip(
                                        key = "shipRow:${row.hullId}",
                                        location = TooltipLocation.RIGHT,
                                        bgAlpha = 1f,
                                        fallbackWidth = 350f,
                                        fallbackTitle = row.name,
                                        useVanilla = VanillaTooltips.hasShipTooltipFactory,
                                        createVanilla = { VanillaTooltips.createShipTooltip(row.hullId, null) }
                                    ) {
                                        addTitle(row.name)
                                        addPara("Hull ID: ${row.hullId}", VanillaColors.gray, 4f)
                                        addPara("Designation: ${row.designation} (${row.sizeLabel})", VanillaColors.text, 4f)
                                        addPara("Manufacturer: ${row.manufacturer}", VanillaColors.text, 3f)
                                        addPara("Weapon Mounts: ${row.mountsSummary}", VanillaColors.text, 3f)
                                        addPara("Source Mod: ${row.sourceMod}", VanillaColors.gray, 3f)
                                        if (row.isStation || row.isDHull || row.isHidden) {
                                            val tags = buildList {
                                                if (row.isStation) add("Station/Module")
                                                if (row.isDHull) add("D-Hull")
                                                if (row.isHidden) add("Hidden")
                                            }.joinToString(", ")
                                            addPara("Flags: $tags", VanillaColors.negative, 4f)
                                        }
                                    }
                            },
                            onRowClick = { row ->
                                FleetTabState.selectedHullId.value = row.hullId
                                FleetTabState.selectedVariantId.value = null
                            }
                        ) {
                            column("Name", weight = 1f, align = TextAlign.Left) { row ->
                                cell(row.name, color = if (row.isHidden) VanillaColors.gray else VanillaColors.text)
                            }.sortBy { it.name.lowercase(Locale.ROOT) }
                            column("Size", width = 82f, align = TextAlign.Left) { row ->
                                cell(row.sizeLabel, color = VanillaColors.gray)
                            }.sortBy { it.hullSize.ordinal }
                            column("Design", width = 120f, align = TextAlign.Left) { row ->
                                cell(row.designLabel, color = VanillaColors.gray)
                            }.sortBy { it.designLabel.lowercase(Locale.ROOT) }
                            column("DP", width = 72f, align = TextAlign.Right) { row ->
                                cell(row.dp.toString(), color = VanillaColors.highlight)
                            }.sortBy(descendingFirst = true) { it.dp }
                            column("OP", width = 72f, align = TextAlign.Right) { row ->
                                cell(row.op.toString(), color = VanillaColors.highlight)
                            }.sortBy(descendingFirst = true) { it.op }
                        }
                    }
                }
            }
        }

        // Right Pane: Isolated ShipDisplay + Stats + Variant Picker + Spawn + Derelict + Batch Stock
        ShipSpawnerRightPane(rightW, bodyH)
    }
}

private fun UIPanelAPI.ShipSpawnerRightPane(rightW: Float, bodyH: Float) {
    Column(Size.exact(rightW, bodyH), spacing = 0f) {
        // Header Row (124px): Isolated 104x104 ShipDisplay + Stats + Open in Codex
        Row(
            size = Size.exact(rightW, 124f),
            verticalAlignment = Alignment.CenterVertically,
            spacing = 10f
        ) {
            // Isolated ShipDisplay Box: reads ONLY selectedHullId, variantMode, and selectedVariantId.
            Box(
                size = Size.exact(104f, 104f),
                modifier = Modifier
                    .background(VanillaColors.panel)
                    .border(VanillaColors.dark, 1f)
            ) {
                val hullId = resolveSelectedHullId()
                val variantMode = FleetTabState.variantMode.value
                val chosenVariantId = if (variantMode == 1 && hullId != null) {
                    val variants = FleetActions.getVariantsForHull(hullId)
                    FleetTabState.selectedVariantId.value?.takeIf { it in variants } ?: variants.firstOrNull()
                } else {
                    null
                }
                val preview = hullId?.let { FleetActions.resolvePreviewVariant(it, chosenVariantId) }
                if (hullId != null && preview != null) {
                    val tooltipVariant = if (variantMode == 1) preview else null
                    Box(
                        size = Size.fillMaxSize(),
                        modifier = Modifier.deckVanillaTooltip(
                            key = "shipPreview:$hullId:${tooltipVariant?.hullVariantId}",
                            location = TooltipLocation.LEFT,
                            bgAlpha = 1f,
                            fallbackWidth = 350f,
                            fallbackTitle = preview.hullSpec?.hullName ?: hullId,
                            useVanilla = VanillaTooltips.hasShipTooltipFactory,
                            createVanilla = { VanillaTooltips.createShipTooltip(hullId, tooltipVariant) }
                        ) {
                            addTitle(preview.hullSpec?.hullName ?: hullId)
                            addPara("Hull ID: $hullId", VanillaColors.gray, 4f)
                        }
                    ) {
                        ShipDisplay(
                            size = Size.fillMaxSize(),
                            variant = preview,
                            hideLabels = true
                        )
                    }
                } else {
                    Text(
                        text = "No Preview",
                        font = Font.INSIGNIA_15,
                        color = VanillaColors.gray,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }

            // Stats Column (366px, wrap height inside 124px row)
            Column(Size.fillMaxWidth(weight = 1f), spacing = 3f) {
                val row = resolveSelectedHullRow()
                if (row == null) {
                    EmptyStateLine("Select a ship hull from the list.")
                } else {
                    Row(
                        size = Size.fillMaxWidth(height = 20f),
                        verticalAlignment = Alignment.CenterVertically,
                        spacing = 6f
                    ) {
                        Text(
                            text = row.name,
                            size = Size.fillMaxWidth(weight = 1f),
                            font = Font.INSIGNIA_15,
                            color = VanillaColors.base,
                            overflow = TextOverflow.Ellipsis
                        )
                        Button(
                            text = "Open in Codex",
                            size = Size.exact(108f, 20f),
                            cutStyle = CutStyle.ALL,
                            modifier = Modifier.tooltip(
                                text = "Open this ship in the in-game Codex.",
                                width = 260f,
                                location = TooltipLocation.LEFT,
                                bgAlpha = 1f
                            )
                        ) {
                            val chosenVariant = if (FleetTabState.variantMode.peek() == 1) {
                                val variants = FleetActions.getVariantsForHull(row.hullId)
                                val varId = FleetTabState.selectedVariantId.peek()?.takeIf { it in variants }
                                    ?: variants.firstOrNull()
                                varId?.let { FleetActions.resolvePreviewVariant(row.hullId, it) }
                            } else {
                                null
                            }
                            CodexHelper.openShipCodex(row.hullId, chosenVariant)
                        }
                    }
                    Text(
                        text = row.hullId,
                        size = Size.fillMaxWidth(),
                        font = Font.INSIGNIA_15,
                        color = VanillaColors.gray,
                        overflow = TextOverflow.Ellipsis
                    )
                    StatGrid(size = Size.fillMaxWidth(), valueWidth = 150f) {
                        entry("Class", "${row.sizeLabel} (${row.designation})", VanillaColors.text)
                        entry("DP / OP", "${row.dp} DP / ${row.op} OP", VanillaColors.highlight)
                        entry("Crew", "${row.minCrew} - ${row.maxCrew}", VanillaColors.highlight)
                        entry("Cargo / Fuel", "${formatInt(row.cargo)} / ${formatInt(row.fuel)}", VanillaColors.highlight)
                    }
                }
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Variant Mode Strip (22px)
        SubModeStrip(
            modes = listOf("Empty Hull", "Fitted Variant"),
            selected = FleetTabState.variantMode,
            height = 22f
        )

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Variant Picker Scope (fixed 78px height across Empty Hull and Fitted Variant so controls below never shift)
        Box(Size.exact(rightW, 78f)) {
            val row = resolveSelectedHullRow()
            val mode = FleetTabState.variantMode.value
            if (row == null) {
                EmptyStateLine("No hull selected.")
            } else if (mode == 0) {
                Text(
                    text = "Empty hull variant: ${FleetActions.resolveEmptyVariantId(row.hullId)}",
                    size = Size.fillMaxWidth(),
                    font = Font.INSIGNIA_15,
                    color = VanillaColors.gray,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.TopLeft)
                )
            } else {
                val variants = FleetActions.getVariantsForHull(row.hullId)
                val selectedVar = FleetTabState.selectedVariantId.value?.takeIf { it in variants }
                    ?: variants.firstOrNull()
                if (variants.isEmpty()) {
                    EmptyStateLine("No fitted variants found; spawns empty hull.")
                } else {
                    LazyColumn(
                        items = variants,
                        size = Size.fillMaxSize(),
                        itemHeight = 25f,
                        spacing = 1f,
                        fitWholeRows = true,
                        key = { it }
                    ) { variantId ->
                        val active = variantId == selectedVar
                        val vName = try {
                            Global.getSettings().getVariant(variantId)?.displayName?.takeIf { it.isNotBlank() }
                        } catch (_: Throwable) {
                            null
                        }
                        val label = if (vName != null) "$vName ($variantId)" else variantId
                        Box(Size.fillMaxWidth(height = 25f)) {
                            Row(
                                size = Size.fillMaxWidth(height = 24f),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .background(if (active) VanillaColors.dark else VanillaColors.panel)
                                    .border(VanillaColors.dark, 1f)
                                    .hoverBackground()
                                    .hoverBorder()
                                    .padding(horizontal = 6f, vertical = 2f)
                                    .clickable { FleetTabState.selectedVariantId.value = variantId }
                            ) {
                                Text(
                                    text = label,
                                    size = Size.fillMaxWidth(),
                                    font = Font.INSIGNIA_15,
                                    color = if (active) VanillaColors.bright else VanillaColors.text,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Spawn Controls (2 compact rows, unified CutStyle.ALL on Qty row)
        Column(Size.fillMaxWidth(), spacing = DeckSpacing.ROW_GAP) {
            val row = resolveSelectedHullRow()
            val qty = FleetTabState.spawnQty.value
            val dest = FleetTabState.spawnDest.value
            val mode = FleetTabState.variantMode.value

            Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = 5f) {
                Text("Qty:", font = Font.INSIGNIA_15, color = VanillaColors.gray)
                NumberField(
                    value = qty,
                    draft = FleetTabState.shipQtyDraft,
                    min = 1,
                    max = 50,
                    step = 1,
                    bigStep = 5,
                    hugeStep = 10,
                    fieldWidth = 52f,
                    placeholder = "Ship Qty",
                    onCommit = { FleetTabState.spawnQty.value = it }
                )
                FlexSpacer()
                Button(
                    text = "Add Ship",
                    size = Size.exact(115f, 20f),
                    cutStyle = CutStyle.ALL,
                    enabled = row != null,
                    modifier = Modifier.tooltip(
                        text = "Adds the selected ship at full hull and maximum combat readiness.",
                        width = 350f,
                        location = TooltipLocation.LEFT,
                        bgAlpha = 1f
                    )
                ) {
                    if (row != null) {
                        val variants = if (mode == 1) FleetActions.getVariantsForHull(row.hullId) else emptyList()
                        val varId = if (mode == 1) {
                            FleetTabState.selectedVariantId.peek()?.takeIf { it in variants } ?: variants.firstOrNull()
                        } else {
                            null
                        }
                        FleetActions.addShip(
                            hullId = row.hullId,
                            variantId = varId,
                            count = FleetTabState.spawnQty.peek(),
                            destination = FleetTabState.spawnDest.peek(),
                            mothballed = FleetTabState.spawnMothballed.peek()
                        )
                    }
                }
            }

            Row(Size.fillMaxWidth(height = 22f), verticalAlignment = Alignment.CenterVertically, spacing = 5f) {
                Box(Size.exact(240f, 22f)) {
                    SingleChipRow(
                        chips = listOf(
                            FilterChip(FleetDestination.PLAYER_FLEET.id, "Player Fleet"),
                            FilterChip(FleetDestination.STORAGE.id, "Storage")
                        ),
                        selectedId = dest.id,
                        onSelect = { id ->
                            FleetTabState.spawnDest.value = if (id == FleetDestination.STORAGE.id) {
                                FleetDestination.STORAGE
                            } else {
                                FleetDestination.PLAYER_FLEET
                            }
                        }
                    )
                }
                FlexSpacer()
                Checkbox(
                    text = "Mothballed",
                    bind = FleetTabState.spawnMothballed,
                    modifier = Modifier.tooltip(
                        text = "Ships sent to Storage are always stored mothballed.",
                        width = 350f,
                        location = TooltipLocation.LEFT,
                        bgAlpha = 1f
                    )
                )
            }
        }

        // Derelict Spawner Block (SpawnDerelict)
        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))
        SectionHeading("Spawn Derelict")
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
        Column(Size.fillMaxWidth(), spacing = DeckSpacing.ROW_GAP) {
            val row = resolveSelectedHullRow()
            val cond = FleetTabState.derelictCondition.value
            val mode = FleetTabState.variantMode.value
            val reason = FleetActions.canSpawnDerelictReason(row)

            SingleChipRow(
                chips = listOf(
                    FilterChip(ShipCondition.PRISTINE.name, "Pristine"),
                    FilterChip(ShipCondition.GOOD.name, "Good"),
                    FilterChip(ShipCondition.AVERAGE.name, "Average"),
                    FilterChip(ShipCondition.BATTERED.name, "Battered"),
                    FilterChip(ShipCondition.WRECKED.name, "Wrecked")
                ),
                selectedId = cond.name,
                onSelect = { name ->
                    FleetTabState.derelictCondition.value = ShipCondition.valueOf(name)
                }
            )

            Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = 10f) {
                GuardedButton(
                    text = "Spawn Derelict",
                    reason = reason,
                    size = Size.exact(150f, 20f),
                    cutStyle = CutStyle.ALL,
                    tooltip = reason ?: "Spawns a recoverable derelict ship 500 units from your fleet.",
                    tooltipLocation = TooltipLocation.LEFT,
                    reserveReasonLine = false
                ) {
                    val variants = if (mode == 1 && row != null) FleetActions.getVariantsForHull(row.hullId) else emptyList()
                    val varId = if (mode == 1) {
                        FleetTabState.selectedVariantId.peek()?.takeIf { it in variants } ?: variants.firstOrNull()
                    } else {
                        null
                    }
                    FleetActions.spawnDerelict(row, varId, FleetTabState.derelictCondition.peek())
                }
                if (reason != null) {
                    Text(
                        text = reason,
                        size = Size.fillMaxWidth(weight = 1f),
                        font = Font.INSIGNIA_15,
                        color = VanillaColors.negative,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Batch Hull Stock Block (AllHulls, defaults to Storage; confirms if targeting Player Fleet)
        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))
        SectionHeading("Batch Hull Stock")
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
        Box(Size.fillMaxWidth()) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val batchDest = FleetTabState.batchHullDest.value
            val missingCount = FleetActions.countEmptyHullsToStock(batchDest)
            val destLabel = if (batchDest == FleetDestination.STORAGE) "Storage" else "Player Fleet"

            Row(Size.fillMaxWidth(height = 22f), verticalAlignment = Alignment.CenterVertically, spacing = 5f) {
                Row(Size.exact(212f, 22f), spacing = 3f) {
                    AreaCheckbox(
                        text = "Player Fleet",
                        checked = batchDest == FleetDestination.PLAYER_FLEET,
                        size = Size.fillMaxSize(weight = 1f),
                        contentPadding = PaddingValues.symmetric(horizontal = 8f, vertical = 2f),
                        font = Font.INSIGNIA_15
                    ) {
                        FleetTabState.batchHullDest.value = FleetDestination.PLAYER_FLEET
                    }
                    AreaCheckbox(
                        text = "Storage",
                        checked = batchDest == FleetDestination.STORAGE,
                        size = Size.fillMaxSize(weight = 1f),
                        contentPadding = PaddingValues.symmetric(horizontal = 8f, vertical = 2f),
                        font = Font.INSIGNIA_15
                    ) {
                        FleetTabState.batchHullDest.value = FleetDestination.STORAGE
                    }
                }
                FlexSpacer()
                val batchTooltip = if (batchDest == FleetDestination.STORAGE) {
                    "Adds $missingCount missing empty mothballed hulls to Storage (${StorageActions.getStorageSummary().stationName})."
                } else {
                    "Adds $missingCount missing empty mothballed hulls to Player Fleet. Asks to confirm first."
                }
                Button(
                    text = "Stock All Hulls -> $destLabel",
                    size = Size.exact(252f, 20f),
                    cutStyle = CutStyle.ALL,
                    modifier = Modifier.tooltip(
                        text = batchTooltip,
                        width = 350f,
                        location = TooltipLocation.LEFT,
                        bgAlpha = 1f
                    )
                ) {
                    FleetActions.requestAddAllHulls(FleetTabState.batchHullDest.peek())
                }
            }
        }
    }
}

private fun resolveSelectedHullId(): String? {
    val showHidden = FleetTabState.showHiddenHulls.value
    val all = FleetActions.getShipHulls(showHidden)
    val selected = FleetTabState.selectedHullId.value
    if (selected != null && all.any { it.hullId == selected }) return selected
    return all.firstOrNull()?.hullId
}

private fun resolveSelectedHullRow(): ShipHullRow? {
    val showHidden = FleetTabState.showHiddenHulls.value
    val all = FleetActions.getShipHulls(showHidden)
    val selected = FleetTabState.selectedHullId.value
    return all.firstOrNull { it.hullId == selected } ?: all.firstOrNull()
}

// =============================================================================
// Mode 2B: Maintenance & OP Bonus (Repair, AddOrdnancePoints, Suicide)
// =============================================================================

private fun UIPanelAPI.MaintenanceMode(tabW: Float, bodyH: Float) {
    val leftW = (tabW * 0.60f).toInt().toFloat()
    val rightW = tabW - leftW - DeckSpacing.PANE_GUTTER

    Column(Size.exact(tabW, bodyH), spacing = 0f) {
        // Top: Current Player Fleet Roster Table (fills remaining height with fitWholeRows = true)
        Box(Size.fillMaxSize()) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val members = Global.getSector()?.playerFleet?.fleetData?.membersListCopy ?: emptyList()

            if (members.isEmpty()) {
                Column(Size.fillMaxSize(), spacing = 10f) {
                    SectionHeading("Player Fleet Roster (0 Ships)")
                    EmptyStateLine("Your fleet has no ships.")
                }
            } else {
                Table(
                    items = members,
                    size = Size.fillMaxSize(),
                    rowKey = { it.id },
                    itemHeight = 30f,
                    fitWholeRows = true,
                    sort = FleetTabState.fleetSort,
                    rowModifier = { m ->
                        Modifier
                            .hoverBackground()
                            .deckVanillaTooltip(
                                key = "fleetMember:${m.id}:$rev",
                                location = TooltipLocation.BELOW,
                                bgAlpha = 1f,
                                fallbackWidth = 350f,
                                fallbackTitle = m.shipName ?: m.hullSpec?.hullName ?: m.hullId,
                                useVanilla = VanillaTooltips.hasShipTooltipFactory,
                                createVanilla = { VanillaTooltips.createFleetMemberTooltip(m) }
                            ) {
                                addTitle(m.shipName ?: m.hullSpec?.hullName ?: m.hullId)
                                addPara("Hull: ${m.hullSpec?.hullNameWithDashClass ?: m.hullId}", VanillaColors.text, 4f)
                                addPara(
                                    "Hull: ${(m.status.hullFraction * 100f).roundToInt()}%, CR: ${(m.repairTracker.cr * 100f).roundToInt()}% / ${(m.repairTracker.maxCR * 100f).roundToInt()}%",
                                    VanillaColors.highlight,
                                    3f
                                )
                                addPara("Deployment Points: ${m.deploymentPointsCost.roundToInt()} DP", VanillaColors.gray, 3f)
                            }
                    }
                ) {
                    column("Ship Name", weight = 1f, align = TextAlign.Left) { m ->
                        cell(m.shipName ?: m.hullSpec?.hullName ?: m.hullId, color = VanillaColors.text)
                    }.sortBy { (it.shipName ?: "").lowercase(Locale.ROOT) }
                    column("Hull Class", width = 190f, align = TextAlign.Left) { m ->
                        cell(m.hullSpec?.hullNameWithDashClass ?: m.hullId, color = VanillaColors.gray)
                    }.sortBy { (it.hullSpec?.hullName ?: "").lowercase(Locale.ROOT) }
                    column("Status", width = 112f, align = TextAlign.Left) { m ->
                        val status = fleetMemberStatusLabel(m)
                        val col = when (status) {
                            "Damaged" -> VanillaColors.negative
                            "Recovering CR" -> VanillaColors.highlight
                            else -> VanillaColors.gray
                        }
                        cell(status, color = col)
                    }.sortBy { fleetMemberStatusLabel(it) }
                    column("Hull", width = 80f, align = TextAlign.Right) { m ->
                        val pct = (m.status.hullFraction * 100f).roundToInt()
                        val col = if (pct < 100) VanillaColors.negative else VanillaColors.positive
                        cell("$pct%", color = col)
                    }.sortBy { it.status.hullFraction }
                    column("CR", width = 80f, align = TextAlign.Right) { m ->
                        val crPct = (m.repairTracker.cr * 100f).roundToInt()
                        val maxPct = (m.repairTracker.maxCR * 100f).roundToInt()
                        val col = when {
                            m.isMothballed -> VanillaColors.gray
                            crPct < maxPct -> VanillaColors.highlight
                            else -> VanillaColors.positive
                        }
                        cell("$crPct%", color = col)
                    }.sortBy { it.repairTracker.cr }
                    column("D-Mods", width = 100f, align = TextAlign.Right) { m ->
                        val dmods = m.variant?.let { DModManager.getNumDMods(it) } ?: 0
                        cell(dmods.toString(), color = if (dmods > 0) VanillaColors.negative else VanillaColors.gray)
                    }.sortBy(descendingFirst = true) { m -> m.variant?.let { DModManager.getNumDMods(it) } ?: 0 }
                    column("Codex", width = 68f, align = TextAlign.Center) { m ->
                        custom {
                            Button(
                                text = "Codex",
                                size = Size.exact(58f, 20f),
                                cutStyle = CutStyle.ALL,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .tooltip(
                                        text = "Open this ship's live loadout in the Codex.",
                                        width = 280f,
                                        location = TooltipLocation.LEFT,
                                        bgAlpha = 1f
                                    )
                            ) {
                                CodexHelper.openFleetMemberCodex(m)
                            }
                        }
                    }
                }
            }
        }

        // Middle: Full-width Fleet-Wide OP Bonus block using compact NumberFields
        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))
        SectionHeading("Fleet-Wide OP Bonus")
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        Column(Size.fillMaxWidth(), spacing = DeckSpacing.ROW_GAP) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val flat = FleetActions.getFlatOpBonus().roundToInt()
            val pct = FleetActions.getPercentOpBonus().roundToInt()
            val flatStr = if (flat >= 0) "+$flat" else "$flat"
            val pctStr = if (pct >= 0) "+$pct%" else "$pct%"

            Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = 10f) {
                Text(
                    text = "Active Bonus: $flatStr OP flat, $pctStr percent",
                    font = Font.INSIGNIA_15,
                    color = VanillaColors.text,
                    highlightedText = listOf(
                        "$flatStr OP" to VanillaColors.highlight,
                        pctStr to VanillaColors.highlight
                    )
                )
                FlexSpacer()
                Button(
                    text = "Clear OP Bonus",
                    size = Size.exact(126f, 20f),
                    cutStyle = CutStyle.ALL,
                    enabled = flat != 0 || pct != 0,
                    modifier = Modifier.tooltip(
                        text = if (flat != 0 || pct != 0) {
                            "Removes both flat and percent Command Deck OP bonuses."
                        } else {
                            "No active Command Deck OP bonus to clear."
                        },
                        width = 320f,
                        location = TooltipLocation.LEFT,
                        bgAlpha = 1f
                    )
                ) {
                    FleetActions.clearOpBonus()
                    FleetTabState.flatOpDraft.value = "+0 OP"
                    FleetTabState.pctOpDraft.value = "+0%"
                }
            }

            Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = 5f) {
                Text("Flat OP:", size = Size.exact(76f, 18f), font = Font.INSIGNIA_15, color = VanillaColors.gray)
                NumberField(
                    value = flat,
                    draft = FleetTabState.flatOpDraft,
                    min = -1000,
                    max = 5000,
                    step = 10,
                    bigStep = 50,
                    hugeStep = 100,
                    fieldWidth = 96f,
                    allowRelativeSign = false,
                    placeholder = "Flat OP",
                    format = { if (it >= 0) "+$it OP" else "$it OP" },
                    onCommit = { FleetActions.setOrdnancePointsFlat(it.toFloat()) }
                )
                Button(
                    text = "Reset Flat",
                    size = Size.exact(84f, 20f),
                    cutStyle = CutStyle.ALL,
                    enabled = flat != 0,
                    modifier = Modifier.tooltip(
                        text = if (flat != 0) "Resets the flat OP bonus to 0." else "Flat OP bonus is already 0.",
                        width = 280f,
                        location = TooltipLocation.ABOVE,
                        bgAlpha = 1f
                    )
                ) {
                    FleetActions.clearFlatOpBonus()
                    FleetTabState.flatOpDraft.value = "+0 OP"
                }
            }

            Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = 5f) {
                Text("Percent OP:", size = Size.exact(76f, 18f), font = Font.INSIGNIA_15, color = VanillaColors.gray)
                NumberField(
                    value = pct,
                    draft = FleetTabState.pctOpDraft,
                    min = -100,
                    max = 1000,
                    step = 10,
                    bigStep = 25,
                    hugeStep = 100,
                    fieldWidth = 96f,
                    allowRelativeSign = false,
                    placeholder = "Percent OP",
                    format = { if (it >= 0) "+$it%" else "$it%" },
                    onCommit = { FleetActions.setOrdnancePointsPercent(it.toFloat()) }
                )
                Button(
                    text = "Reset %",
                    size = Size.exact(84f, 20f),
                    cutStyle = CutStyle.ALL,
                    enabled = pct != 0,
                    modifier = Modifier.tooltip(
                        text = if (pct != 0) "Resets the percent OP bonus to 0%." else "Percent OP bonus is already 0%.",
                        width = 280f,
                        location = TooltipLocation.ABOVE,
                        bgAlpha = 1f
                    )
                ) {
                    FleetActions.clearPercentOpBonus()
                    FleetTabState.pctOpDraft.value = "+0%"
                }
            }
        }

        // Bottom Split: Fleet Repair & Readiness (Left 60%) and Danger Zone (Right 40%)
        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))
        Row(Size.fillMaxWidth(), spacing = DeckSpacing.PANE_GUTTER) {
            Column(Size.exact(leftW, 52f), spacing = DeckSpacing.SECTION_BOTTOM) {
                SectionHeading("Fleet Repair & Readiness")
                Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = 10f) {
                    @Suppress("UNUSED_VARIABLE")
                    val rev = CommandDeckState.revision.value
                    val members = Global.getSector()?.playerFleet?.fleetData?.membersListCopy ?: emptyList()
                    val damaged = members.count { it.status.hullFraction < 0.999f || it.needsRepairs() }
                    val subMaxCr = members.count { !it.isMothballed && it.repairTracker.cr < it.repairTracker.maxCR - 0.001f }

                    Text(
                        text = "Damaged: $damaged, Sub-Max CR: $subMaxCr",
                        font = Font.INSIGNIA_15,
                        color = VanillaColors.text,
                        highlightedText = listOf(
                            damaged.toString() to if (damaged > 0) VanillaColors.negative else VanillaColors.positive,
                            subMaxCr.toString() to if (subMaxCr > 0) VanillaColors.highlight else VanillaColors.positive
                        )
                    )
                    FlexSpacer()
                    Button(
                        text = "Repair All & Max CR",
                        size = Size.exact(180f, 20f),
                        cutStyle = CutStyle.ALL,
                        enabled = members.isNotEmpty(),
                        modifier = Modifier.tooltip(
                            text = "Fully repairs all hull/module damage and restores CR to max on active ships.",
                            width = 350f,
                            location = TooltipLocation.ABOVE,
                            bgAlpha = 1f
                        )
                    ) {
                        FleetActions.repairAllShips(reportFeedback = true)
                    }
                }
            }

            // Right 40%: Danger Zone (Suicide; warning lives in the confirm dialog)
            Column(Size.exact(rightW, 52f), spacing = DeckSpacing.SECTION_BOTTOM) {
                SectionHeading("Danger Zone")
                Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = 8f) {
                    @Suppress("UNUSED_VARIABLE")
                    val rev = CommandDeckState.revision.value
                    val count = Global.getSector()?.playerFleet?.fleetData?.membersListCopy?.size ?: 0
                    val reason = if (count == 0) "Fleet has no ships" else null
                    if (reason != null) {
                        Text(
                            text = reason,
                            size = Size.fillMaxWidth(weight = 1f),
                            font = Font.INSIGNIA_15,
                            color = VanillaColors.negative,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        FlexSpacer()
                    }
                    GuardedButton(
                        text = "Destroy Entire Fleet",
                        reason = reason,
                        size = Size.exact(180f, 20f),
                        cutStyle = CutStyle.ALL,
                        tooltip = reason ?: "Opens a confirmation dialog before destroying every ship in your fleet.",
                        tooltipLocation = TooltipLocation.LEFT,
                        reserveReasonLine = false
                    ) {
                        val currentCount = Global.getSector()?.playerFleet?.fleetData?.membersListCopy?.size ?: 0
                        CommandDeckFeedback.confirm(
                            message = "Destroy all $currentCount ships in your fleet?",
                            highlightTerms = listOf("$currentCount ships" to VanillaColors.highlight),
                            consequence = "Destroys every ship in your fleet immediately and triggers fleet loss.",
                            confirmLabel = "Destroy"
                        ) {
                            FleetActions.destroyPlayerFleet()
                        }
                    }
                }
            }
        }
    }
}

private fun fleetMemberStatusLabel(m: FleetMemberAPI): String = when {
    m.isMothballed -> "Mothballed"
    m.status.hullFraction < 0.999f || m.needsRepairs() -> "Damaged"
    m.repairTracker.cr < m.repairTracker.maxCR - 0.001f -> "Recovering CR"
    else -> "Operational"
}

// =============================================================================
// Mode 2C: Spawn NPC Fleet (SpawnFleet)
// =============================================================================

private fun UIPanelAPI.SpawnNpcFleetMode(tabW: Float, bodyH: Float) {
    val leftW = 440f
    val rightW = tabW - leftW - DeckSpacing.PANE_GUTTER

    val doSpawnFleet: () -> Unit = {
        val f = resolveSelectedSpawnFactionPeek()
        if (f != null && FleetActions.factionHasShipPicks(f)) {
            val fp = FleetTabState.spawnFp.peek().toFloat().coerceIn(1f, 2000f)
            val qualityOverride = if (FleetTabState.useDoctrineQuality.peek()) {
                null
            } else {
                FleetTabState.spawnQualitySlider.peek() / 100f
            }
            FleetActions.spawnNpcFleet(
                factionId = f.id,
                combatFP = fp,
                fleetType = FleetTabState.spawnFleetType.peek(),
                qualityOverride = qualityOverride,
                customName = FleetTabState.spawnFleetName.peek(),
                aiOrder = FleetTabState.spawnAiOrder.peek()
            )
        }
    }

    Row(Size.exact(tabW, bodyH), spacing = DeckSpacing.PANE_GUTTER) {
        // Left Pane: Search + Hidden Checkbox + Faction LazyColumn (48f bordered cards, fitWholeRows = true)
        Column(Size.exact(leftW, bodyH), spacing = DeckSpacing.TIGHT_GAP) {
            SearchBar(
                query = FleetTabState.factionSearch,
                placeholder = "Search faction name or ID...",
                trailing = {
                    Checkbox(
                        text = "Hidden",
                        bind = FleetTabState.showHiddenFactions,
                        modifier = Modifier.tooltip(
                            text = "Show hidden and minor factions.",
                            width = 300f,
                            location = TooltipLocation.BELOW,
                            bgAlpha = 1f
                        )
                    )
                }
            )

            Box(Size.fillMaxSize()) {
                val query = FleetTabState.factionSearch.value.trim().lowercase(Locale.ROOT)
                val showHidden = FleetTabState.showHiddenFactions.value
                val selectedId = FleetTabState.selectedSpawnFactionId.value

                val factions = (Global.getSector()?.allFactions ?: emptyList())
                    .asSequence()
                    .filter { showHidden || it.isShowInIntelTab || it.id == selectedId }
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
                        itemHeight = 49f,
                        spacing = 3f,
                        fitWholeRows = true,
                        key = { it.id }
                    ) { faction ->
                        val active = faction.id == selectedId
                        val hasPicks = FleetActions.factionHasShipPicks(faction)
                        val crest = safeSpritePath(faction.crest)
                        Box(Size.fillMaxWidth(height = 49f)) {
                            Row(
                                size = Size.fillMaxWidth(height = 48f),
                                verticalAlignment = Alignment.CenterVertically,
                                spacing = 8f,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .background(if (active) faction.darkUIColor else VanillaColors.panel)
                                    .border(if (active) faction.baseUIColor else VanillaColors.dark, 1f)
                                    .hoverBackground()
                                    .hoverBorder()
                                    .padding(horizontal = 10f, vertical = 5f)
                                    .tooltip(
                                        width = 450f,
                                        location = TooltipLocation.RIGHT,
                                        bgAlpha = 1f
                                    ) {
                                        populateFactionTooltip(faction, Global.getSector()?.playerFaction, 450f)
                                    }
                                    .clickable { FleetTabState.selectedSpawnFactionId.value = faction.id }
                            ) {
                                if (crest != null) {
                                    Image(crest, Size.exact(24f, 24f))
                                }
                                Column(Size.fillMaxWidth(weight = 1f), spacing = 2f) {
                                    Text(
                                        text = formatFactionName(faction),
                                        size = Size.fillMaxWidth(),
                                        font = Font.INSIGNIA_15,
                                        color = faction.baseUIColor,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (hasPicks) "${faction.id}, Ready" else "${faction.id}, No ship picks",
                                        size = Size.fillMaxWidth(),
                                        font = Font.INSIGNIA_15,
                                        color = if (hasPicks) VanillaColors.gray else VanillaColors.negative,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Right Pane: Fleet Configuration + Spawn Button (exact 3/5/10 spacing, inset sliders)
        Column(Size.exact(rightW, bodyH), spacing = 0f) {
            // Faction Heading (isolated)
            Box(Size.fillMaxWidth(height = 20f)) {
                val faction = resolveSelectedSpawnFaction()
                if (faction != null) {
                    SectionHeading(
                        text = formatFactionName(faction),
                        color = faction.baseUIColor,
                        backgroundColor = faction.darkUIColor
                    )
                } else {
                    SectionHeading("Select a Faction")
                }
            }

            Spacer(Size.exact(1f, DeckSpacing.SLIDER_SECTION_TOP))

            // Combat FP Hybrid Row: draggable Slider (10..1000) + synced NumberField (1..2000)
            Row(
                Size.fillMaxWidth(height = 20f),
                verticalAlignment = Alignment.CenterVertically,
                spacing = DeckSpacing.SLIDER_SIBLING_GAP
            ) {
                Box(
                    size = Size.fillMaxWidth(height = 20f, weight = 1f),
                    modifier = Modifier.padding(horizontal = DeckSpacing.SLIDER_PAD_H)
                ) {
                    @Suppress("UNUSED_VARIABLE")
                    val outOfRangeFp = FleetTabState.spawnFp.value.let { if (it < 10 || it > 1000) it else 0 }
                    Slider(
                        bind = FleetTabState.spawnFpSlider,
                        size = Size.fillMaxWidth(height = 20f),
                        valueRange = 10f..1000f,
                        step = 10f,
                        modifier = Modifier.tooltip(
                            text = "Drag to set combat fleet points (10 to 1,000 FP), or enter up to 2,000 FP in the field to the right.",
                            width = 350f,
                            location = TooltipLocation.ABOVE,
                            bgAlpha = 1f
                        ),
                        labelFormat = { v ->
                            val shownFp = FleetTabState.spawnFp.peek().let { stored ->
                                if (stored < 10 || stored > 1000) stored else v.roundToInt()
                            }
                            "Combat Fleet Points: ${formatInt(shownFp)} FP"
                        },
                        onValueChange = { v ->
                            CommandDeckAudio.playTick()
                            val iv = v.roundToInt()
                            FleetTabState.spawnFp.value = iv
                            FleetTabState.spawnFpDraft.value = formatInt(iv)
                        }
                    )
                }
                Box(Size.wrapContent()) {
                    val fp = FleetTabState.spawnFp.value
                    NumberField(
                        value = fp,
                        draft = FleetTabState.spawnFpDraft,
                        min = 1,
                        max = 2000,
                        step = 25,
                        bigStep = 100,
                        hugeStep = 250,
                        fieldWidth = 72f,
                        placeholder = "Fleet FP",
                        onCommit = { next ->
                            FleetTabState.spawnFp.value = next
                            FleetTabState.spawnFpSlider.value = next.toFloat().coerceIn(10f, 1000f)
                        }
                    )
                }
            }

            Spacer(Size.exact(1f, DeckSpacing.SLIDER_CLEAR_V))

            // Reserved 18px advisory line for high FP (> 500)
            Box(Size.fillMaxWidth(height = 18f)) {
                val fp = FleetTabState.spawnFp.value
                if (fp > 500) {
                    Text(
                        text = "High FP fleets may reduce frame rate",
                        font = Font.INSIGNIA_15,
                        color = VanillaColors.negative,
                        modifier = Modifier.align(Alignment.CenterLeft)
                    )
                }
            }

            Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))
            SectionHeading("Fleet Type & Quality")
            Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

            Box(Size.fillMaxWidth()) {
                val currentType = FleetTabState.spawnFleetType.value
                SingleChipRow(
                    chips = FleetActions.SPAWN_FLEET_TYPES.map { FilterChip(it.id, it.label) },
                    selectedId = currentType,
                    onSelect = { FleetTabState.spawnFleetType.value = it }
                )
            }

            Spacer(Size.exact(1f, DeckSpacing.SLIDER_SECTION_TOP))

            Row(
                Size.fillMaxWidth(height = 24f),
                verticalAlignment = Alignment.CenterVertically,
                spacing = DeckSpacing.SLIDER_SIBLING_GAP
            ) {
                Box(
                    size = Size.fillMaxWidth(height = 20f, weight = 1f),
                    modifier = Modifier.padding(horizontal = DeckSpacing.SLIDER_PAD_H)
                ) {
                    val useDefault = FleetTabState.useDoctrineQuality.value
                    if (useDefault) {
                        ProgressBar(
                            progress = 0f,
                            size = Size.fillMaxWidth(height = 20f),
                            valueRange = 0f..150f,
                            text = "Quality: Doctrine Default",
                            barColor = VanillaColors.dark,
                            animate = false,
                            modifier = Modifier.tooltip(
                                text = "Using the selected faction's doctrine ship quality. Uncheck Use Doctrine Default to set a manual override.",
                                width = 350f,
                                location = TooltipLocation.ABOVE,
                                bgAlpha = 1f
                            )
                        )
                    } else {
                        Slider(
                            bind = FleetTabState.spawnQualitySlider,
                            size = Size.fillMaxWidth(height = 20f),
                            valueRange = 0f..150f,
                            step = 1f,
                            modifier = Modifier.tooltip(
                                text = "Override spawned fleet ship quality (0% to 150%; higher values reduce D-mods and improve ship quality).",
                                width = 350f,
                                location = TooltipLocation.ABOVE,
                                bgAlpha = 1f
                            ),
                            labelFormat = { "Quality Override: ${it.roundToInt()}%" },
                            onValueChange = { CommandDeckAudio.playTick() }
                        )
                    }
                }
                Checkbox(
                    text = "Use Doctrine Default",
                    bind = FleetTabState.useDoctrineQuality,
                    modifier = Modifier.tooltip(
                        text = "When checked, uses the faction's normal doctrine ship quality instead of a manual override.",
                        width = 350f,
                        location = TooltipLocation.LEFT,
                        bgAlpha = 1f
                    )
                )
            }

            Spacer(Size.exact(1f, DeckSpacing.SLIDER_SECTION_TOP))
            SectionHeading("Fleet Name & Behavior")
            Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

            TextField(
                bind = FleetTabState.spawnFleetName,
                size = Size.fillMaxWidth(height = 20f),
                contentPadding = PaddingValues.symmetric(horizontal = 4f, vertical = 0f),
                placeholder = "Optional custom fleet name",
                onSubmit = { doSpawnFleet() }
            )

            Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

            Box(Size.fillMaxWidth()) {
                val aiOrder = FleetTabState.spawnAiOrder.value
                SingleChipRow(
                    chips = SpawnAiOrder.entries.map { FilterChip(it.id, it.label) },
                    selectedId = aiOrder.id,
                    onSelect = { id ->
                        FleetTabState.spawnAiOrder.value = SpawnAiOrder.entries.first { it.id == id }
                    }
                )
            }

            Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))

            // Guarded Spawn Button
            Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = 8f) {
                val faction = resolveSelectedSpawnFaction()
                val hasPicks = FleetActions.factionHasShipPicks(faction)
                val reason = when {
                    faction == null -> "Select a faction first"
                    !hasPicks -> "Faction has no ship picks"
                    Global.getSector()?.playerFleet?.containingLocation == null -> "No active campaign location"
                    else -> null
                }
                GuardedButton(
                    text = "Spawn Fleet Near Player",
                    reason = reason,
                    size = Size.exact(210f, 20f),
                    cutStyle = CutStyle.ALL,
                    tooltip = reason ?: "Spawns a fleet of the selected faction nearby on the campaign map.",
                    tooltipLocation = TooltipLocation.LEFT,
                    reserveReasonLine = false
                ) {
                    doSpawnFleet()
                }
                if (reason != null) {
                    Text(
                        text = reason,
                        size = Size.fillMaxWidth(weight = 1f),
                        font = Font.INSIGNIA_15,
                        color = VanillaColors.negative,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private fun resolveSelectedSpawnFaction(): FactionAPI? {
    val sector = Global.getSector() ?: return null
    val id = FleetTabState.selectedSpawnFactionId.value
    return (id?.let { sector.getFaction(it) }) ?: sector.allFactions.firstOrNull { it.isShowInIntelTab }
}

private fun resolveSelectedSpawnFactionPeek(): FactionAPI? {
    val sector = Global.getSector() ?: return null
    val id = FleetTabState.selectedSpawnFactionId.peek()
    return (id?.let { sector.getFaction(it) }) ?: sector.allFactions.firstOrNull { it.isShowInIntelTab }
}
