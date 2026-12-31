package org.starficz.commanddeck.ui.tabs

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.ui.CutStyle
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation
import com.fs.starfarer.api.ui.UIPanelAPI
import org.starficz.commanddeck.actions.SectorActions
import org.starficz.commanddeck.actions.SectorActions.EntityCategory
import org.starficz.commanddeck.actions.SectorActions.FinderCatalogEntry
import org.starficz.commanddeck.actions.SectorActions.FinderKind
import org.starficz.commanddeck.actions.SectorActions.HiddenBaseRow
import org.starficz.commanddeck.actions.SectorActions.LocalEntityRow
import org.starficz.commanddeck.actions.SectorActions.MarketHitRow
import org.starficz.commanddeck.actions.SectorActions.PlanetRow
import org.starficz.commanddeck.actions.SectorActions.SystemRow
import org.starficz.commanddeck.state.CommandDeckFeedback
import org.starficz.commanddeck.state.CommandDeckHooks
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.ui.DeckSpacing
import org.starficz.commanddeck.ui.EmptyStateLine
import org.starficz.commanddeck.ui.FilterChip
import org.starficz.commanddeck.ui.FilterChipRow
import org.starficz.commanddeck.ui.SearchBar
import org.starficz.commanddeck.ui.SingleChipRow
import org.starficz.commanddeck.ui.SubModeStrip
import org.starficz.commanddeck.ui.VanillaTooltips
import org.starficz.commanddeck.ui.deckVanillaTooltip
import org.starficz.commanddeck.ui.formatCredits
import org.starficz.commanddeck.ui.formatInt
import org.starficz.commanddeck.ui.populateCommodityTooltip
import org.starficz.commanddeck.ui.populateSpecialItemTooltip
import org.starficz.commanddeck.ui.populateWeaponTooltip
import org.starficz.commanddeck.ui.populateWingTooltip
import org.starficz.starui.Alignment
import org.starficz.starui.Axis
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
import org.starficz.starui.components.Row
import org.starficz.starui.components.SectionHeading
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
import org.starficz.starui.modifier.hoverBackground
import org.starficz.starui.modifier.tooltip
import org.starficz.starui.vanilla.Font
import org.starficz.starui.vanilla.VanillaColors
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt

private object SectorTabState {
    val subMode: UIState<Int> = UIState(0)

    // Mode 6A: Systems & Current Location
    val systemQuery: UIState<String> = UIState("")
    val systemFilter: UIState<String> = UIState("all")
    val systemSort: UIState<TableSort?> = UIState(null)

    val entityCategory: UIState<String> = UIState(EntityCategory.ALL.id)
    val entitySort: UIState<TableSort?> = UIState(null)
    val coordXInput: UIState<String> = UIState("0")
    val coordYInput: UIState<String> = UIState("0")

    // Mode 6B: Planet Explorer
    val planetQuery: UIState<String> = UIState("")
    val planetStatusFilter: UIState<String> = UIState("all")
    val planetMaxHazard: UIState<String> = UIState("any")
    val planetIncludeStars: UIState<Boolean> = UIState(false)
    val planetConditionFilters: UIState<Set<String>> = UIState(emptySet())
    val planetSort: UIState<TableSort?> = UIState(null)

    // Mode 6C: Market Finder
    val finderKind: UIState<FinderKind> = UIState(FinderKind.COMMODITY)
    val finderQuery: UIState<String> = UIState("")
    val finderSelectedId: UIState<String?> = UIState(null)
    val finderSelectedName: UIState<String?> = UIState(null)
    val finderIncludeVariants: UIState<Boolean> = UIState(false)
    val finderResultSort: UIState<TableSort?> = UIState(null)

    // Mode 6D: Hidden Bases
    val basesSort: UIState<TableSort?> = UIState(null)

    init {
        CommandDeckHooks.registerResetCallback {
            subMode.value = 0
            systemQuery.value = ""
            systemFilter.value = "all"
            systemSort.value = null
            entityCategory.value = EntityCategory.ALL.id
            entitySort.value = null
            coordXInput.value = "0"
            coordYInput.value = "0"
            planetQuery.value = ""
            planetStatusFilter.value = "all"
            planetMaxHazard.value = "any"
            planetIncludeStars.value = false
            planetConditionFilters.value = emptySet()
            planetSort.value = null
            finderKind.value = FinderKind.COMMODITY
            finderQuery.value = ""
            finderSelectedId.value = null
            finderSelectedName.value = null
            finderIncludeVariants.value = false
            finderResultSort.value = null
            basesSort.value = null
        }
    }
}

private val COMPACT_BTN_PAD = PaddingValues.symmetric(horizontal = 4f, vertical = 2f)

private val PLANET_CONDITION_CHIPS = listOf(
    FilterChip("habitable", "Habitable"),
    FilterChip("ruins", "Ruins"),
    FilterChip("ore", "Ore"),
    FilterChip("volatiles", "Volatiles"),
    FilterChip("organics", "Organics"),
    FilterChip("farmland", "Farmland")
)

private fun formatLy(distLY: Float): String {
    if (distLY == Float.MAX_VALUE) return "-"
    if (distLY <= 0.05f) return "0.0"
    return String.format(Locale.US, "%.1f", distLY)
}

fun UIPanelAPI.SectorTab(tabW: Float, tabH: Float) {
    // Ensure reset callback registration runs before first render.
    val state = SectorTabState
    val topChromeH = 43f + DeckSpacing.ROW_GAP + 22f + DeckSpacing.SECTION_BOTTOM
    val bodyH = (tabH - topChromeH).coerceAtLeast(300f)

    Column(Size.exact(tabW, tabH), spacing = 0f) {
        // Persistent 2-row Telemetry & Home Block (43px total)
        SectorHeaderBlock(tabW)

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Sub-Mode Strip (22px, isolated scope so hidden-base count updates without rebuilding search boxes)
        Box(Size.exact(tabW, 22f)) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val baseCount = SectorActions.listHiddenBases().size
            SubModeStrip(
                modes = listOf(
                    "Systems & Current Location",
                    "Planet Explorer",
                    "Market Finder",
                    "Hidden Bases ($baseCount)"
                ),
                selected = state.subMode,
                height = 22f,
                spacing = DeckSpacing.TIGHT_GAP
            )
        }

        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        // Active Sub-Mode Body
        Box(Size.exact(tabW, bodyH)) {
            when (state.subMode.value) {
                0 -> ModeSystemsAndLocation(tabW, bodyH)
                1 -> ModePlanetExplorer(tabW, bodyH)
                2 -> ModeMarketFinder(tabW, bodyH)
                3 -> ModeHiddenBases(tabW, bodyH)
            }
        }
    }
}

private fun UIPanelAPI.SectorHeaderBlock(tabW: Float) {
    Column(Size.exact(tabW, 43f), spacing = 3f) {
        @Suppress("UNUSED_VARIABLE")
        val rev = CommandDeckState.revision.value

        val telemetry = SectorActions.getLocationTelemetry()
        val currentLoc = Global.getSector()?.currentLocation
        val locUnsurveyed = SectorActions.countUnsurveyedInLocation(currentLoc)
        val sectorUnsurveyed = SectorActions.countUnsurveyedInSector()

        // Row 1 (20px): ShowLoc live coordinates + Home bookmark label
        Row(
            size = Size.fillMaxWidth(height = 20f),
            verticalAlignment = Alignment.CenterVertically,
            spacing = 10f
        ) {
            val locText = "Loc: ${telemetry.locationName} (${telemetry.localX}, ${telemetry.localY}), Hyper: (${telemetry.hyperX}, ${telemetry.hyperY})"
            Text(
                text = locText,
                size = Size.fillMaxWidth(weight = 1f),
                font = Font.INSIGNIA_15,
                color = VanillaColors.text,
                overflow = TextOverflow.Ellipsis
            )
            val homeText = "Home: ${telemetry.homeLabel ?: "None"}"
            Text(
                text = homeText,
                size = Size.exact(340f, 18f),
                font = Font.INSIGNIA_15,
                color = if (telemetry.homeLabel != null) VanillaColors.highlight else VanillaColors.gray,
                textAlign = TextAlign.Right,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Row 2 (20px): Set Home Here, Survey System, Survey Sector (N)
        Row(
            size = Size.fillMaxWidth(height = 20f),
            verticalAlignment = Alignment.CenterVertically,
            spacing = 5f
        ) {
            Button(
                text = "Set Home Here",
                size = Size.exact(125f, 20f),
                cutStyle = CutStyle.BL_TR,
                modifier = Modifier.tooltip(
                    text = "Saves your docked station, nearest planet, or current coordinates as your Home.",
                    width = 350f,
                    location = TooltipLocation.BELOW,
                    bgAlpha = 1f
                )
            ) {
                SectorActions.setHomeHere()
            }

            FlexSpacer()

            val isHyperspace = currentLoc?.isHyperspace == true
            Button(
                text = "Survey System",
                size = Size.exact(125f, 20f),
                cutStyle = CutStyle.BL_TR,
                enabled = locUnsurveyed > 0,
                modifier = Modifier.tooltip(
                    text = when {
                        locUnsurveyed > 0 -> "Survey $locUnsurveyed unsurveyed planet(s) in ${telemetry.locationName}."
                        isHyperspace -> "No star system to survey while in Hyperspace."
                        else -> "No unsurveyed planets remain in this system."
                    },
                    width = 350f,
                    location = TooltipLocation.BELOW,
                    bgAlpha = 1f
                )
            ) {
                SectorActions.surveyCurrentSystem()
            }

            Button(
                text = "Survey Sector ($sectorUnsurveyed)",
                size = Size.exact(155f, 20f),
                cutStyle = CutStyle.BL_TR,
                enabled = sectorUnsurveyed > 0,
                modifier = Modifier.tooltip(
                    text = if (sectorUnsurveyed > 0) {
                        "Survey all $sectorUnsurveyed unsurveyed planets across the sector without intel spam."
                    } else {
                        "All planets in the sector are already surveyed."
                    },
                    width = 350f,
                    location = TooltipLocation.LEFT,
                    bgAlpha = 1f
                )
            ) {
                SectorActions.surveySector()
            }
        }
    }
}

// =============================================================================
// Mode 6A: Systems & Current Location (Jump, GoTo, SetHome)
// =============================================================================

private fun UIPanelAPI.ModeSystemsAndLocation(tabW: Float, bodyH: Float) {
    val leftW = floor((tabW - DeckSpacing.PANE_GUTTER) / 2f)
    val rightW = tabW - DeckSpacing.PANE_GUTTER - leftW

    Row(Size.exact(tabW, bodyH), spacing = DeckSpacing.PANE_GUTTER) {
        SystemsPane(leftW, bodyH)
        CurrentLocationPane(rightW, bodyH)
    }
}

private fun UIPanelAPI.SystemsPane(paneW: Float, paneH: Float) {
    Column(Size.exact(paneW, paneH), spacing = 0f) {
        SectionHeading("Star Systems")
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        // Row 1 (22px): SearchBar + Jump to Hyperspace (aligned with Current Location controls row)
        Row(Size.fillMaxWidth(height = 22f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            SearchBar(
                query = SectorTabState.systemQuery,
                placeholder = "Search system name...",
                size = Size.fillMaxWidth(weight = 1f)
            )
            Box(Size.exact(150f, 22f)) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val block = SectorActions.teleportBlockReason()
                Button(
                    text = "Jump to Hyperspace",
                    size = Size.exact(150f, 22f),
                    cutStyle = CutStyle.ALL,
                    enabled = block == null,
                    modifier = Modifier.tooltip(
                        text = block ?: "Teleports your fleet out to Hyperspace (keeps Command Deck open).",
                        width = 350f,
                        location = TooltipLocation.ABOVE,
                        bgAlpha = 1f
                    )
                ) {
                    SectorActions.jumpToHyperspace()
                }
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Row 2 (22px): Filter chips (aligned horizontally with Current Location filter chips)
        Box(Size.fillMaxWidth(height = 22f)) {
            val selected = SectorTabState.systemFilter.value
            SingleChipRow(
                chips = listOf(
                    FilterChip("all", "All"),
                    FilterChip("core", "Core"),
                    FilterChip("frontier", "Frontier"),
                    FilterChip("unsurveyed", "Unsurveyed")
                ),
                selectedId = selected,
                onSelect = { SectorTabState.systemFilter.value = it }
            )
        }

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Virtualized Star Systems Table (whole-row snap via StarUILib fitWholeRows)
        Box(Size.fillMaxSize()) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val query = SectorTabState.systemQuery.value.trim().lowercase(Locale.ROOT)
            val filter = SectorTabState.systemFilter.value
            val teleportBlock = SectorActions.teleportBlockReason()

            val rows = SectorActions.listStarSystems().filter { row ->
                val matchesFilter = when (filter) {
                    "core" -> row.isCore
                    "frontier" -> !row.isCore
                    "unsurveyed" -> row.unsurveyedCount > 0
                    else -> true
                }
                matchesFilter && (query.isEmpty() ||
                    row.name.lowercase(Locale.ROOT).contains(query) ||
                    row.id.lowercase(Locale.ROOT).contains(query))
            }

            Table(
                items = rows,
                size = Size.fillMaxSize(),
                rowKey = { it.id },
                itemHeight = 30f,
                fitWholeRows = true,
                emptyText = "No matching star systems.",
                sort = SectorTabState.systemSort,
                rowModifier = { row ->
                    Modifier
                        .hoverBackground()
                        .tooltip(width = 350f, location = TooltipLocation.ABOVE, bgAlpha = 1f) {
                            addTitle(row.name)
                            addPara("Star Type: %s", 5f, VanillaColors.highlight, row.starType)
                            addPara(
                                "Planets: %s, Unsurveyed: %s, Markets: %s",
                                3f,
                                VanillaColors.highlight,
                                row.planetCount.toString(),
                                row.unsurveyedCount.toString(),
                                row.marketCount.toString()
                            )
                            addPara(
                                "Region: ${if (row.isCore) "Core Worlds" else "Frontier"} (${formatLy(row.distLY)} LY)",
                                VanillaColors.gray,
                                3f
                            )
                        }
                }
            ) {
                column("System", align = TextAlign.Left) { row: SystemRow ->
                    cell(row.name, color = VanillaColors.text, align = TextAlign.Left)
                }.sortBy { it.name.lowercase(Locale.ROOT) }

                column("Dist LY", width = 88f, align = TextAlign.Right) { row: SystemRow ->
                    cell(formatLy(row.distLY), color = VanillaColors.highlight, align = TextAlign.Right)
                }.sortBy { it.distLY }

                column("Unsurv.", width = 88f, align = TextAlign.Right, tooltip = "Unsurveyed planets") { row: SystemRow ->
                    cell(
                        row.unsurveyedCount.toString(),
                        color = if (row.unsurveyedCount > 0) VanillaColors.highlight else VanillaColors.gray,
                        align = TextAlign.Right
                    )
                }.sortBy(descendingFirst = true) { it.unsurveyedCount }

                column("Jump", width = 62f, align = TextAlign.Center) { row: SystemRow ->
                    custom {
                        Button(
                            text = "Jump",
                            size = Size.exact(56f, 20f),
                            contentPadding = COMPACT_BTN_PAD,
                            cutStyle = CutStyle.ALL,
                            enabled = teleportBlock == null,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .tooltip(
                                    text = teleportBlock ?: "Jump to ${row.name} outside the star's corona (keeps Command Deck open).",
                                    width = 350f,
                                    location = TooltipLocation.ABOVE,
                                    bgAlpha = 1f
                                )
                        ) {
                            SectorActions.jumpToSystem(row.system)
                        }
                    }
                }

                column("Survey", width = 72f, align = TextAlign.Center) { row: SystemRow ->
                    custom {
                        if (row.unsurveyedCount > 0) {
                            Button(
                                text = "Survey",
                                size = Size.exact(64f, 20f),
                                contentPadding = COMPACT_BTN_PAD,
                                cutStyle = CutStyle.ALL,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .tooltip(
                                        text = "Survey all ${row.unsurveyedCount} unsurveyed planet(s) in ${row.name}.",
                                        width = 350f,
                                        location = TooltipLocation.ABOVE,
                                        bgAlpha = 1f
                                    )
                            ) {
                                SectorActions.surveyLocation(row.system, withNotification = false)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun UIPanelAPI.CurrentLocationPane(paneW: Float, paneH: Float) {
    val submitCoords: (String) -> Unit = {
        val block = SectorActions.teleportBlockReason()
        if (block != null) {
            CommandDeckFeedback.reportError(block)
        } else {
            val x = SectorTabState.coordXInput.peek().trim().toFloatOrNull()
            val y = SectorTabState.coordYInput.peek().trim().toFloatOrNull()
            if (x == null || y == null) {
                CommandDeckFeedback.reportError("Enter valid numeric X and Y coordinates.")
            } else {
                SectorActions.goToCoordinates(x, y)
            }
        }
    }

    Column(Size.exact(paneW, paneH), spacing = 0f) {
        SectionHeading("Current Location")
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        // Row 1 (22px): Waypoint & Raw Coords (aligned horizontally with Star Systems search row)
        Row(Size.fillMaxWidth(height = 22f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            Box(Size.exact(126f, 22f)) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val wpReason = SectorActions.canGoToWaypointReason()
                Button(
                    text = "Go to Waypoint",
                    size = Size.exact(126f, 22f),
                    contentPadding = COMPACT_BTN_PAD,
                    cutStyle = CutStyle.ALL,
                    enabled = wpReason == null,
                    modifier = Modifier.tooltip(
                        text = wpReason ?: "Teleport to your fleet's current waypoint.",
                        width = 350f,
                        location = TooltipLocation.LEFT,
                        bgAlpha = 1f
                    )
                ) {
                    SectorActions.goToWaypoint()
                }
            }

            FlexSpacer()

            // Gestalt grouping: 3px inside each label-field pair, 6px between X and Y pairs, 10px before Go
            Row(verticalAlignment = Alignment.CenterVertically, spacing = 10f) {
                Row(verticalAlignment = Alignment.CenterVertically, spacing = 6f) {
                    Row(verticalAlignment = Alignment.CenterVertically, spacing = 3f) {
                        Text("X", font = Font.INSIGNIA_15, color = VanillaColors.gray)
                        TextField(
                            bind = SectorTabState.coordXInput,
                            size = Size.exact(68f, 22f),
                            contentPadding = PaddingValues.symmetric(horizontal = 4f, vertical = 1f),
                            font = Font.INSIGNIA_15,
                            placeholder = "X",
                            onSubmit = submitCoords
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, spacing = 3f) {
                        Text("Y", font = Font.INSIGNIA_15, color = VanillaColors.gray)
                        TextField(
                            bind = SectorTabState.coordYInput,
                            size = Size.exact(68f, 22f),
                            contentPadding = PaddingValues.symmetric(horizontal = 4f, vertical = 1f),
                            font = Font.INSIGNIA_15,
                            placeholder = "Y",
                            onSubmit = submitCoords
                        )
                    }
                }

                Box(Size.exact(44f, 22f)) {
                    @Suppress("UNUSED_VARIABLE")
                    val rev = CommandDeckState.revision.value
                    val block = SectorActions.teleportBlockReason()
                    Button(
                        text = "Go",
                        size = Size.exact(44f, 22f),
                        contentPadding = COMPACT_BTN_PAD,
                        cutStyle = CutStyle.ALL,
                        enabled = block == null,
                        modifier = Modifier.tooltip(
                            text = block ?: "Teleport to (X, Y) in the current location.",
                            width = 350f,
                            location = TooltipLocation.LEFT,
                            bgAlpha = 1f
                        )
                    ) {
                        submitCoords("")
                    }
                }
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Row 2 (22px): Entity Category Filter Chips (aligned horizontally with Star Systems filter chips)
        Box(Size.fillMaxWidth(height = 22f)) {
            val selected = SectorTabState.entityCategory.value
            SingleChipRow(
                chips = EntityCategory.entries.map { FilterChip(it.id, it.label) },
                selectedId = selected,
                onSelect = { SectorTabState.entityCategory.value = it }
            )
        }

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Current Location Entities Table (whole-row snap via StarUILib fitWholeRows)
        Box(Size.fillMaxSize()) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val catId = SectorTabState.entityCategory.value
            val teleportBlock = SectorActions.teleportBlockReason()

            val rows = SectorActions.listCurrentLocationEntities().filter { row ->
                catId == EntityCategory.ALL.id || row.category.id == catId
            }

            Table(
                items = rows,
                size = Size.fillMaxSize(),
                rowKey = { it.id },
                itemHeight = 30f,
                fitWholeRows = true,
                emptyText = "No matching entities in current location.",
                sort = SectorTabState.entitySort,
                rowModifier = { row ->
                    Modifier
                        .hoverBackground()
                        .tooltip(width = 350f, location = TooltipLocation.LEFT, bgAlpha = 1f) {
                            addTitle(row.name)
                            addPara("Kind: %s, Distance: %s", 5f, VanillaColors.highlight, row.kindLabel, formatInt(row.dist.roundToInt()))
                            if (row.factionName != null) {
                                addPara("Faction: ${row.factionName}", VanillaColors.gray, 3f)
                            }
                            addPara(
                                "Coords: (${row.entity.location.x.roundToInt()}, ${row.entity.location.y.roundToInt()})",
                                VanillaColors.gray,
                                3f
                            )
                        }
                }
            ) {
                column("Entity", align = TextAlign.Left) { row: LocalEntityRow ->
                    cell(row.name, color = VanillaColors.text, align = TextAlign.Left)
                }.sortBy { it.name.lowercase(Locale.ROOT) }

                column("Kind", width = 82f, align = TextAlign.Left) { row: LocalEntityRow ->
                    cell(row.kindLabel, color = VanillaColors.gray, align = TextAlign.Left)
                }.sortBy { it.kindLabel }

                column("Dist", width = 76f, align = TextAlign.Right) { row: LocalEntityRow ->
                    cell(formatInt(row.dist.roundToInt()), color = VanillaColors.highlight, align = TextAlign.Right)
                }.sortBy { it.dist }

                column("GoTo", width = 62f, align = TextAlign.Center) { row: LocalEntityRow ->
                    custom {
                        Button(
                            text = "GoTo",
                            size = Size.exact(56f, 20f),
                            contentPadding = COMPACT_BTN_PAD,
                            cutStyle = CutStyle.ALL,
                            enabled = teleportBlock == null,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .tooltip(
                                    text = teleportBlock ?: "Teleport directly to ${row.name}.",
                                    width = 350f,
                                    location = TooltipLocation.LEFT,
                                    bgAlpha = 1f
                                )
                        ) {
                            SectorActions.goToEntity(row.entity)
                        }
                    }
                }

                column("Home", width = 66f, align = TextAlign.Center) { row: LocalEntityRow ->
                    custom {
                        Button(
                            text = "Home",
                            size = Size.exact(58f, 20f),
                            contentPadding = COMPACT_BTN_PAD,
                            cutStyle = CutStyle.ALL,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .tooltip(
                                    text = "Bookmark ${row.name} as Home.",
                                    width = 350f,
                                    location = TooltipLocation.LEFT,
                                    bgAlpha = 1f
                                )
                        ) {
                            SectorActions.setHomeToEntity(row.entity)
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
// Mode 6B: Planet Explorer (PlanetList, Survey, Jump)
// =============================================================================

private fun UIPanelAPI.ModePlanetExplorer(tabW: Float, bodyH: Float) {
    Column(Size.exact(tabW, bodyH), spacing = DeckSpacing.ROW_GAP) {
        // Row 1 (22px unified height, fits 1142px cleanly): SearchBar + Status + Max Hazard + Include Stars
        Row(Size.fillMaxWidth(height = 22f), verticalAlignment = Alignment.CenterVertically, spacing = 10f) {
            SearchBar(
                query = SectorTabState.planetQuery,
                placeholder = "Search planet, type, system...",
                size = Size.exact(240f, 22f)
            )

            // Status single-select chips (22px)
            Row(verticalAlignment = Alignment.CenterVertically, spacing = 3f) {
                val status = SectorTabState.planetStatusFilter.value
                CompactInlineChip("All", status == "all") { SectorTabState.planetStatusFilter.value = "all" }
                CompactInlineChip("Unclaimed", status == "unclaimed") { SectorTabState.planetStatusFilter.value = "unclaimed" }
                CompactInlineChip("Inhabited", status == "inhabited") { SectorTabState.planetStatusFilter.value = "inhabited" }
            }

            // Max Hazard single-select chips (22px)
            Row(verticalAlignment = Alignment.CenterVertically, spacing = 3f) {
                val maxHaz = SectorTabState.planetMaxHazard.value
                CompactInlineChip("Any", maxHaz == "any") { SectorTabState.planetMaxHazard.value = "any" }
                CompactInlineChip("<=100%", maxHaz == "100") { SectorTabState.planetMaxHazard.value = "100" }
                CompactInlineChip("<=150%", maxHaz == "150") { SectorTabState.planetMaxHazard.value = "150" }
                CompactInlineChip("<=200%", maxHaz == "200") { SectorTabState.planetMaxHazard.value = "200" }
            }

            Checkbox(
                text = "Include Stars",
                bind = SectorTabState.planetIncludeStars
            )
        }

        // Row 2 (22px): Condition multi-select FilterChipRow
        Box(Size.fillMaxWidth(height = 22f)) {
            val selectedConds = SectorTabState.planetConditionFilters.value
            FilterChipRow(
                chips = PLANET_CONDITION_CHIPS,
                selectedIds = selectedConds,
                onToggle = { id ->
                    val next = selectedConds.toMutableSet()
                    if (!next.add(id)) next.remove(id)
                    SectorTabState.planetConditionFilters.value = next
                }
            )
        }

        // Full-width virtualized Planet Table (whole-row snap via StarUILib fitWholeRows)
        Box(Size.fillMaxSize()) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val query = SectorTabState.planetQuery.value.trim().lowercase(Locale.ROOT)
            val statusFilter = SectorTabState.planetStatusFilter.value
            val maxHazard = SectorTabState.planetMaxHazard.value
            val includeStars = SectorTabState.planetIncludeStars.value
            val condFilters = SectorTabState.planetConditionFilters.value
            val teleportBlock = SectorActions.teleportBlockReason()

            val hazardCap = when (maxHazard) {
                "100" -> 100
                "150" -> 150
                "200" -> 200
                else -> Int.MAX_VALUE
            }

            val rows = SectorActions.listAllPlanets(includeStars).filter { row ->
                val matchesStatus = when (statusFilter) {
                    "unclaimed" -> !row.isStar && !row.isInhabited
                    "inhabited" -> row.isInhabited
                    else -> true
                }
                val matchesHazard = row.isStar || row.hazardPct <= hazardCap
                val matchesConds = condFilters.isEmpty() ||
                    condFilters.all { chipId -> SectorActions.matchesPlanetConditionFilter(row, chipId) }
                val matchesQuery = query.isEmpty() ||
                    row.name.lowercase(Locale.ROOT).contains(query) ||
                    row.typeName.lowercase(Locale.ROOT).contains(query) ||
                    row.systemName.lowercase(Locale.ROOT).contains(query)
                matchesStatus && matchesHazard && matchesConds && matchesQuery
            }

            Table(
                items = rows,
                size = Size.fillMaxSize(),
                rowKey = { it.id },
                itemHeight = 30f,
                fitWholeRows = true,
                emptyText = "No planets match the active filters.",
                sort = SectorTabState.planetSort,
                rowModifier = { row ->
                    Modifier
                        .hoverBackground()
                        .tooltip(width = 350f, location = TooltipLocation.ABOVE, bgAlpha = 1f) {
                            addTitle(row.name)
                            addPara("Type: %s, System: %s", 5f, VanillaColors.highlight, row.typeName, row.systemName)
                            if (!row.isStar) {
                                addPara(
                                    "Hazard: %s, Surveyed: %s",
                                    3f,
                                    VanillaColors.highlight,
                                    "${row.hazardPct}%",
                                    if (row.isSurveyed) "Yes" else "No"
                                )
                            }
                            if (row.conditionNames.isNotEmpty()) {
                                addPara("Conditions: ${row.conditionNames.joinToString(", ")}", VanillaColors.text, 5f)
                            } else {
                                addPara("No planetary market conditions.", VanillaColors.gray, 5f)
                            }
                        }
                }
            ) {
                column("Planet", align = TextAlign.Left) { row: PlanetRow ->
                    cell(row.name, color = VanillaColors.text, align = TextAlign.Left)
                }.sortBy { it.name.lowercase(Locale.ROOT) }

                column("Type", width = 156f, align = TextAlign.Left) { row: PlanetRow ->
                    cell(row.typeName, color = VanillaColors.gray, align = TextAlign.Left)
                }.sortBy { it.typeName.lowercase(Locale.ROOT) }

                column("System", width = 140f, align = TextAlign.Left) { row: PlanetRow ->
                    cell(row.systemName, color = VanillaColors.text, align = TextAlign.Left)
                }.sortBy { it.systemName.lowercase(Locale.ROOT) }

                column("Hazard", width = 84f, align = TextAlign.Right) { row: PlanetRow ->
                    val hazText = if (row.isStar) "-" else "${row.hazardPct}%"
                    val hazColor = if (row.isStar) VanillaColors.gray else VanillaColors.highlight
                    cell(hazText, color = hazColor, align = TextAlign.Right)
                }.sortBy { if (it.isStar) 9999 else it.hazardPct }

                column("Status", width = 120f, align = TextAlign.Left) { row: PlanetRow ->
                    val stColor = when {
                        row.isInhabited -> VanillaColors.base
                        row.isSurveyed -> VanillaColors.gray
                        else -> VanillaColors.highlight
                    }
                    cell(row.statusLabel, color = stColor, align = TextAlign.Left)
                }.sortBy { it.statusLabel }

                column("Dist LY", width = 88f, align = TextAlign.Right) { row: PlanetRow ->
                    cell(formatLy(row.distLY), color = VanillaColors.highlight, align = TextAlign.Right)
                }.sortBy { it.distLY }

                column("Jump", width = 62f, align = TextAlign.Center) { row: PlanetRow ->
                    custom {
                        Button(
                            text = "Jump",
                            size = Size.exact(56f, 20f),
                            contentPadding = COMPACT_BTN_PAD,
                            cutStyle = CutStyle.ALL,
                            enabled = teleportBlock == null,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .tooltip(
                                    text = teleportBlock ?: "Teleport to ${row.name} in ${row.systemName}.",
                                    width = 350f,
                                    location = TooltipLocation.LEFT,
                                    bgAlpha = 1f
                                )
                        ) {
                            SectorActions.goToEntity(row.planet)
                        }
                    }
                }

                column("Survey", width = 72f, align = TextAlign.Center) { row: PlanetRow ->
                    custom {
                        val canSurvey = !row.isStar && row.planet.market != null && !row.isSurveyed
                        if (canSurvey) {
                            Button(
                                text = "Survey",
                                size = Size.exact(64f, 20f),
                                contentPadding = COMPACT_BTN_PAD,
                                cutStyle = CutStyle.ALL,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .tooltip(
                                        text = "Fully survey ${row.name} in ${row.systemName}.",
                                        width = 350f,
                                        location = TooltipLocation.LEFT,
                                        bgAlpha = 1f
                                    )
                            ) {
                                SectorActions.surveyPlanet(row.planet)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun UIPanelAPI.CompactInlineChip(
    label: String,
    checked: Boolean,
    onClick: () -> Unit
) {
    AreaCheckbox(
        text = label,
        checked = checked,
        size = Size.mixed(Axis.WrapContent, Axis.Exact(22f)),
        contentPadding = PaddingValues.symmetric(horizontal = 8f, vertical = 2f),
        font = Font.INSIGNIA_15,
        onClick = onClick
    )
}

// =============================================================================
// Mode 6C: Market Finder (FindItem & FindShip)
// =============================================================================

private fun UIPanelAPI.ModeMarketFinder(tabW: Float, bodyH: Float) {
    val pickerW = 300f
    val resultsW = tabW - pickerW - DeckSpacing.PANE_GUTTER
    val splitH = (bodyH - 22f - DeckSpacing.ROW_GAP).coerceAtLeast(240f)

    Column(Size.exact(tabW, bodyH), spacing = DeckSpacing.ROW_GAP) {
        // Top Kind Row (22px unified height)
        Row(Size.fillMaxWidth(height = 22f), verticalAlignment = Alignment.CenterVertically, spacing = 10f) {
            val activeKind = SectorTabState.finderKind.value
            Row(verticalAlignment = Alignment.CenterVertically, spacing = 3f) {
                for (kind in FinderKind.entries) {
                    key(kind.id) {
                        CompactInlineChip(kind.label, kind == activeKind) {
                            if (SectorTabState.finderKind.peek() != kind) {
                                SectorTabState.finderKind.value = kind
                                SectorTabState.finderSelectedId.value = null
                                SectorTabState.finderSelectedName.value = null
                            }
                        }
                    }
                }
            }

            if (activeKind == FinderKind.SHIP) {
                Checkbox(
                    text = "Include Hull Variants",
                    bind = SectorTabState.finderIncludeVariants
                )
            }

            FlexSpacer()

            Button(
                text = "Refresh All Markets",
                size = Size.exact(150f, 22f),
                cutStyle = CutStyle.ALL,
                modifier = Modifier.tooltip(
                    text = "Market Finder searches stocked inventories without rolling unvisited markets. Click Refresh All Markets to populate unvisited markets.",
                    width = 350f,
                    location = TooltipLocation.LEFT,
                    bgAlpha = 1f
                )
            ) {
                SectorActions.refreshAllMarketsForFinder()
            }
        }

        // Split Body: Left Picker (300px) + Right Results
        Row(Size.exact(tabW, splitH), spacing = DeckSpacing.PANE_GUTTER) {
            // Left Picker (300px)
            Column(Size.exact(pickerW, splitH), spacing = DeckSpacing.ROW_GAP) {
                SearchBar(
                    query = SectorTabState.finderQuery,
                    placeholder = "Search item name or ID...",
                    size = Size.fillMaxWidth()
                )

                Box(Size.fillMaxSize()) {
                    val kind = SectorTabState.finderKind.value
                    val query = SectorTabState.finderQuery.value.trim().lowercase(Locale.ROOT)
                    val selectedId = SectorTabState.finderSelectedId.value

                    val items = SectorActions.listFinderCatalog(kind).filter { entry ->
                        query.isEmpty() ||
                            entry.name.lowercase(Locale.ROOT).contains(query) ||
                            entry.id.lowercase(Locale.ROOT).contains(query)
                    }

                    Table(
                        items = items,
                        size = Size.fillMaxSize(),
                        rowKey = { it.id },
                        itemHeight = 30f,
                        fitWholeRows = true,
                        emptyText = "No matching entries.",
                        onRowClick = { entry ->
                            SectorTabState.finderSelectedId.value = entry.id
                            SectorTabState.finderSelectedName.value = entry.name
                        },
                        rowModifier = { entry ->
                            (if (entry.id == selectedId) Modifier.background(VanillaColors.dark) else Modifier)
                                .finderCatalogRowTooltip(kind, entry)
                        }
                    ) {
                        column("Select ${kind.label}", align = TextAlign.Left) { entry: FinderCatalogEntry ->
                            val color = if (entry.id == selectedId) VanillaColors.bright else VanillaColors.text
                            cell(entry.name, color = color, align = TextAlign.Left)
                        }
                    }
                }
            }

            // Right Results Pane
            Column(Size.exact(resultsW, splitH), spacing = 0f) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val kind = SectorTabState.finderKind.value
                val selectedId = SectorTabState.finderSelectedId.value
                val selectedName = SectorTabState.finderSelectedName.value
                val includeVariants = SectorTabState.finderIncludeVariants.value
                val teleportBlock = SectorActions.teleportBlockReason()

                if (selectedId == null) {
                    SectionHeading("Market Search Results")
                    Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
                    EmptyStateLine("Select an item on the left to search all markets and storage tabs.")
                } else {
                    val hits = SectorActions.findItemInMarkets(kind, selectedId, includeVariants)

                    Row(
                        size = Size.fillMaxWidth(height = 22f),
                        verticalAlignment = Alignment.CenterVertically,
                        spacing = 10f
                    ) {
                        val headerTitle = "Results for ${selectedName ?: selectedId} (${hits.size} hits)"
                        Text(
                            text = headerTitle,
                            size = Size.fillMaxWidth(weight = 1f),
                            font = Font.INSIGNIA_15,
                            color = VanillaColors.base,
                            highlightedText = listOf("${hits.size} hits" to VanillaColors.highlight),
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Same system first, then LY",
                            font = Font.INSIGNIA_15,
                            color = VanillaColors.gray
                        )
                    }

                    Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

                    if (hits.isEmpty()) {
                        EmptyStateLine("Not currently stocked in any market or storage.")
                        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))
                        Button(
                            text = "Refresh All Markets",
                            size = Size.exact(150f, 22f),
                            cutStyle = CutStyle.ALL,
                            modifier = Modifier.tooltip(
                                text = "Market Finder searches stocked inventories without rolling unvisited markets. Click Refresh All Markets to populate unvisited markets.",
                                width = 350f,
                                location = TooltipLocation.ABOVE,
                                bgAlpha = 1f
                            )
                        ) {
                            SectorActions.refreshAllMarketsForFinder()
                        }
                    } else {
                        Box(Size.fillMaxSize()) {
                            Table(
                                items = hits,
                                size = Size.fillMaxSize(),
                                rowKey = { it.id },
                                itemHeight = 30f,
                                fitWholeRows = true,
                                sort = SectorTabState.finderResultSort,
                                rowModifier = { row ->
                                    Modifier
                                        .hoverBackground()
                                        .tooltip(width = 350f, location = TooltipLocation.LEFT, bgAlpha = 1f) {
                                            addTitle("${row.marketName} - ${row.submarketName}")
                                            addPara("Faction: %s, System: %s", 5f, VanillaColors.highlight, row.factionName, row.systemName)
                                            val priceStr = if (row.isFree) "Free (Storage)" else formatCredits(row.price.toLong())
                                            addPara("Stock: %s, Price: %s", 3f, VanillaColors.highlight, formatInt(row.qty), priceStr)
                                            if (row.isIllegal) {
                                                addPara("[!] Restricted or illegal to purchase on this submarket.", VanillaColors.negative, 5f)
                                            }
                                        }
                                }
                            ) {
                                column("Market", align = TextAlign.Left) { row: MarketHitRow ->
                                    cell(row.marketName, color = row.factionColor, align = TextAlign.Left)
                                }.sortBy { it.marketName.lowercase(Locale.ROOT) }

                                column("Submarket", width = 120f, align = TextAlign.Left) { row: MarketHitRow ->
                                    if (row.isIllegal) {
                                        cell(
                                            text = "${row.submarketName} [!]",
                                            color = VanillaColors.text,
                                            align = TextAlign.Left,
                                            highlightedText = listOf("[!]" to VanillaColors.negative)
                                        )
                                    } else {
                                        cell(row.submarketName, color = VanillaColors.text, align = TextAlign.Left)
                                    }
                                }.sortBy { it.submarketName.lowercase(Locale.ROOT) }

                                column("System", width = 115f, align = TextAlign.Left) { row: MarketHitRow ->
                                    cell(row.systemName, color = VanillaColors.gray, align = TextAlign.Left)
                                }.sortBy { it.systemName.lowercase(Locale.ROOT) }

                                column("Dist", width = 74f, align = TextAlign.Right) { row: MarketHitRow ->
                                    val distText = if (row.sameSystem) "Here" else formatLy(row.distLY)
                                    val distColor = if (row.sameSystem) VanillaColors.positive else VanillaColors.highlight
                                    cell(distText, color = distColor, align = TextAlign.Right)
                                }.sortBy { if (it.sameSystem) -1f else it.distLY }

                                column("Qty", width = 74f, align = TextAlign.Right) { row: MarketHitRow ->
                                    cell(formatInt(row.qty), color = VanillaColors.highlight, align = TextAlign.Right)
                                }.sortBy(descendingFirst = true) { it.qty }

                                column("Price", width = 92f, align = TextAlign.Right) { row: MarketHitRow ->
                                    if (row.isFree) {
                                        cell("Free", color = VanillaColors.positive, align = TextAlign.Right)
                                    } else {
                                        cell(formatCredits(row.price.toLong()), color = VanillaColors.highlight, align = TextAlign.Right)
                                    }
                                }.sortBy { it.price }

                                column("Open", width = 60f, align = TextAlign.Center) { row: MarketHitRow ->
                                    custom {
                                        val hasEntity = row.market.primaryEntity != null
                                        Button(
                                            text = "Open",
                                            size = Size.exact(54f, 20f),
                                            contentPadding = COMPACT_BTN_PAD,
                                            cutStyle = CutStyle.ALL,
                                            enabled = hasEntity,
                                            modifier = Modifier
                                                .align(Alignment.Center)
                                                .tooltip(
                                                    text = if (hasEntity) {
                                                        "Closes Command Deck and opens ${row.marketName} from anywhere."
                                                    } else {
                                                        "No station or planet available to dock with."
                                                    },
                                                    width = 350f,
                                                    location = TooltipLocation.LEFT,
                                                    bgAlpha = 1f
                                                )
                                        ) {
                                            SectorActions.openMarketFromFinder(row.market)
                                        }
                                    }
                                }

                                column("Jump", width = 60f, align = TextAlign.Center) { row: MarketHitRow ->
                                    custom {
                                        val canJump = teleportBlock == null && row.system != null
                                        Button(
                                            text = "Jump",
                                            size = Size.exact(54f, 20f),
                                            contentPadding = COMPACT_BTN_PAD,
                                            cutStyle = CutStyle.ALL,
                                            enabled = canJump,
                                            modifier = Modifier
                                                .align(Alignment.Center)
                                                .tooltip(
                                                    text = teleportBlock ?: if (row.system != null) {
                                                        "Jump to ${row.systemName} (keeps menu open)."
                                                    } else {
                                                        "Market is not located in a star system."
                                                    },
                                                    width = 350f,
                                                    location = TooltipLocation.LEFT,
                                                    bgAlpha = 1f
                                                )
                                        ) {
                                            row.system?.let { SectorActions.jumpToSystem(it) }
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

// =============================================================================
// Mode 6D: Hidden Bases Locator (elevated `list bases`)
// =============================================================================

private fun UIPanelAPI.ModeHiddenBases(tabW: Float, bodyH: Float) {
    Column(Size.exact(tabW, bodyH), spacing = 0f) {
        @Suppress("UNUSED_VARIABLE")
        val rev = CommandDeckState.revision.value
        val bases = SectorActions.listHiddenBases()
        val teleportBlock = SectorActions.teleportBlockReason()

        SectionHeading("Active Pirate & Luddic Path Bases (${bases.size})")
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        if (bases.isEmpty()) {
            EmptyStateLine("No active Pirate or Luddic Path bases detected.")
        } else {
            Box(Size.fillMaxSize()) {
                Table(
                    items = bases,
                    size = Size.fillMaxSize(),
                    rowKey = { it.id },
                    itemHeight = 30f,
                    fitWholeRows = true,
                    sort = SectorTabState.basesSort,
                    rowModifier = { row ->
                        Modifier
                            .hoverBackground()
                            .tooltip(width = 350f, location = TooltipLocation.ABOVE, bgAlpha = 1f) {
                                addTitle(row.intelTitle)
                                addPara("Base: %s, System: %s", 5f, VanillaColors.highlight, row.baseName, row.systemName)
                                addPara(
                                    "Target: ${row.targetName ?: "None"}, Distance: ${formatLy(row.distLY)} LY",
                                    VanillaColors.gray,
                                    3f
                                )
                            }
                    }
                ) {
                    column("Type", width = 84f, align = TextAlign.Left) { row: HiddenBaseRow ->
                        cell(row.typeLabel, color = row.typeColor, align = TextAlign.Left)
                    }.sortBy { it.typeLabel }

                    column("Base Name", align = TextAlign.Left) { row: HiddenBaseRow ->
                        cell(row.baseName, color = VanillaColors.text, align = TextAlign.Left)
                    }.sortBy { it.baseName.lowercase(Locale.ROOT) }

                    column("System", width = 150f, align = TextAlign.Left) { row: HiddenBaseRow ->
                        cell(row.systemName, color = VanillaColors.text, align = TextAlign.Left)
                    }.sortBy { it.systemName.lowercase(Locale.ROOT) }

                    column("Target Colony", width = 160f, align = TextAlign.Left) { row: HiddenBaseRow ->
                        val label = row.targetName ?: "None"
                        val color = if (row.targetName != null) VanillaColors.text else VanillaColors.gray
                        cell(label, color = color, align = TextAlign.Left)
                    }.sortBy { it.targetName?.lowercase(Locale.ROOT) ?: "zzz" }

                    column("Dist LY", width = 88f, align = TextAlign.Right) { row: HiddenBaseRow ->
                        cell(formatLy(row.distLY), color = VanillaColors.highlight, align = TextAlign.Right)
                    }.sortBy { it.distLY }

                    column("Jump", width = 68f, align = TextAlign.Center) { row: HiddenBaseRow ->
                        custom {
                            val canJump = teleportBlock == null && (row.entity != null || row.system != null)
                            Button(
                                text = "Jump",
                                size = Size.exact(60f, 20f),
                                contentPadding = COMPACT_BTN_PAD,
                                cutStyle = CutStyle.ALL,
                                enabled = canJump,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .tooltip(
                                        text = teleportBlock ?: when {
                                            row.system != null -> "Jump to ${row.systemName} (keeps Command Deck open)."
                                            row.entity != null -> "Teleport directly to ${row.baseName} (keeps Command Deck open)."
                                            else -> "Base location unavailable."
                                        },
                                        width = 350f,
                                        location = TooltipLocation.LEFT,
                                        bgAlpha = 1f
                                    )
                            ) {
                                val targetSystem = row.system
                                if (targetSystem != null) {
                                    SectorActions.jumpToSystem(targetSystem)
                                } else {
                                    row.entity?.let { SectorActions.goToEntity(it) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.finderCatalogRowTooltip(
    kind: FinderKind,
    entry: FinderCatalogEntry
): Modifier {
    val settings = Global.getSettings()
    return when (kind) {
        FinderKind.COMMODITY -> {
            val spec = try { settings.getCommoditySpec(entry.id) } catch (_: Throwable) { null }
            if (spec != null) {
                this.deckVanillaTooltip(
                    key = "finderRow:com:${spec.id}",
                    location = TooltipLocation.RIGHT,
                    bgAlpha = 1f,
                    fallbackWidth = 550f,
                    fallbackTitle = spec.name ?: spec.id,
                    useVanilla = VanillaTooltips.hasCargoStackTooltipFactory,
                    createVanilla = { VanillaTooltips.createCommodityTooltip(spec) }
                ) {
                    populateCommodityTooltip(spec, 550f)
                }
            } else {
                this.fallbackFinderEntryTooltip(entry)
            }
        }

        FinderKind.WEAPON -> {
            val spec = try { settings.getWeaponSpec(entry.id) } catch (_: Throwable) { null }
            if (spec != null) {
                this.deckVanillaTooltip(
                    key = "finderRow:wpn:${spec.weaponId}",
                    location = TooltipLocation.RIGHT,
                    bgAlpha = 1f,
                    fallbackWidth = 450f,
                    fallbackTitle = spec.weaponName ?: spec.weaponId,
                    useVanilla = VanillaTooltips.hasCargoStackTooltipFactory,
                    createVanilla = { VanillaTooltips.createWeaponTooltip(spec) }
                ) {
                    populateWeaponTooltip(spec, 450f)
                }
            } else {
                this.fallbackFinderEntryTooltip(entry)
            }
        }

        FinderKind.WING -> {
            val spec = try { settings.getFighterWingSpec(entry.id) } catch (_: Throwable) { null }
            if (spec != null) {
                this.deckVanillaTooltip(
                    key = "finderRow:wing:${spec.id}",
                    location = TooltipLocation.RIGHT,
                    bgAlpha = 1f,
                    fallbackWidth = 450f,
                    fallbackTitle = spec.wingName ?: spec.id,
                    useVanilla = VanillaTooltips.hasCargoStackTooltipFactory,
                    createVanilla = { VanillaTooltips.createWingTooltip(spec) }
                ) {
                    populateWingTooltip(spec, 450f)
                }
            } else {
                this.fallbackFinderEntryTooltip(entry)
            }
        }

        FinderKind.SHIP -> {
            this.deckVanillaTooltip(
                key = "finderRow:ship:${entry.id}",
                location = TooltipLocation.RIGHT,
                bgAlpha = 1f,
                fallbackWidth = 350f,
                fallbackTitle = entry.name,
                useVanilla = VanillaTooltips.hasShipTooltipFactory,
                createVanilla = { VanillaTooltips.createShipTooltip(entry.id, null) }
            ) {
                addTitle(entry.name)
                addPara("Hull ID: ${entry.subtitle}", VanillaColors.gray, 5f)
            }
        }

        FinderKind.SPECIAL -> {
            val spec = try { settings.getSpecialItemSpec(entry.id) } catch (_: Throwable) { null }
            if (spec != null) {
                this.deckVanillaTooltip(
                    key = "finderRow:sp:${spec.id}",
                    location = TooltipLocation.RIGHT,
                    bgAlpha = 1f,
                    fallbackWidth = 450f,
                    fallbackTitle = spec.name ?: spec.id,
                    useVanilla = VanillaTooltips.hasCargoStackTooltipFactory && !VanillaTooltips.requiresSpecialData(spec.id),
                    createVanilla = { VanillaTooltips.createSpecialItemTooltip(spec, null) }
                ) {
                    populateSpecialItemTooltip(spec, null, 450f)
                }
            } else {
                this.fallbackFinderEntryTooltip(entry)
            }
        }
    }
}

private fun Modifier.fallbackFinderEntryTooltip(entry: FinderCatalogEntry): Modifier =
    this.tooltip(width = 350f, location = TooltipLocation.RIGHT, bgAlpha = 1f) {
        addTitle(entry.name)
        addPara("ID: ${entry.subtitle}", VanillaColors.gray, 5f)
    }
