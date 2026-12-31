package org.starficz.commanddeck.ui.tabs

import com.fs.starfarer.api.ui.CutStyle
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation
import com.fs.starfarer.api.ui.UIPanelAPI
import org.starficz.commanddeck.actions.WorldActions
import org.starficz.commanddeck.actions.WorldActions.NearbyFleetRow
import org.starficz.commanddeck.state.CommandDeckHooks
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.ui.DeckSpacing
import org.starficz.commanddeck.ui.EmptyStateLine
import org.starficz.commanddeck.ui.GuardedButton
import org.starficz.commanddeck.ui.formatInt
import org.starficz.starui.Alignment
import org.starficz.starui.Size
import org.starficz.starui.TextAlign
import org.starficz.starui.UIState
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
import org.starficz.starui.modifier.Modifier
import org.starficz.starui.modifier.PaddingValues
import org.starficz.starui.modifier.align
import org.starficz.starui.modifier.hoverBackground
import org.starficz.starui.modifier.tooltip
import org.starficz.starui.vanilla.VanillaColors
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt

private object WorldTabState {
    val nearbyFleetsSort: UIState<TableSort?> = UIState(null)

    init {
        CommandDeckHooks.registerResetCallback {
            nearbyFleetsSort.value = null
        }
    }
}

private val WORLD_COMPACT_BTN_PAD = PaddingValues.symmetric(horizontal = 4f, vertical = 2f)

fun UIPanelAPI.WorldTab(tabW: Float, tabH: Float) {
    val state = WorldTabState
    val rightW = if (tabW >= 1178f) 610f else 590f
    val leftW = tabW - DeckSpacing.PANE_GUTTER - rightW

    Row(Size.exact(tabW, tabH), spacing = DeckSpacing.PANE_GUTTER) {
        WorldLeftColumn(leftW, tabH)
        WorldRightColumn(rightW, tabH, state.nearbyFleetsSort)
    }
}

private fun UIPanelAPI.WorldLeftColumn(colW: Float, colH: Float) {
    val halfColW = floor((colW - 10f) / 2f)

    Column(Size.exact(colW, colH), spacing = 0f) {
        @Suppress("UNUSED_VARIABLE")
        val rev = CommandDeckState.revision.value

        // 1. Persistent Campaign Cheats (InfiniteFuel, InfiniteSupplies, Hide, Reveal)
        SectionHeading("Campaign Cheats")
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        Column(Size.fillMaxWidth(), spacing = DeckSpacing.ROW_GAP) {
            Checkbox(
                text = "Infinite Fuel",
                checked = WorldActions.isInfiniteFuel(),
                size = Size.fillMaxWidth(height = 20f),
                modifier = Modifier.tooltip(
                    text = "Automatically refills fuel as your fleet travels, while still letting you buy and sell fuel normally at markets. Stays active across saves.",
                    width = 350f,
                    location = TooltipLocation.ABOVE,
                    bgAlpha = 1f
                )
            ) { enabled ->
                WorldActions.setInfiniteFuel(enabled)
            }

            Checkbox(
                text = "Infinite Supplies",
                checked = WorldActions.isInfiniteSupplies(),
                size = Size.fillMaxWidth(height = 20f),
                modifier = Modifier.tooltip(
                    text = "Refills supplies used for maintenance and repairs, while still letting you trade supplies normally at markets. Stays active across saves.",
                    width = 350f,
                    location = TooltipLocation.ABOVE,
                    bgAlpha = 1f
                )
            ) { enabled ->
                WorldActions.setInfiniteSupplies(enabled)
            }

            Checkbox(
                text = "Stealth / Hide Fleet (0 Sensor Profile)",
                checked = WorldActions.isHideFleet(),
                size = Size.fillMaxWidth(height = 20f),
                modifier = Modifier.tooltip(
                    text = "Drops your fleet's sensor profile and detection range to zero so other fleets cannot spot you. Stays active across saves.",
                    width = 350f,
                    location = TooltipLocation.ABOVE,
                    bgAlpha = 1f
                )
            ) { enabled ->
                WorldActions.setHideFleet(enabled)
            }

            Checkbox(
                text = "Max Sensors / Reveal System (+999,999 Sensors)",
                checked = WorldActions.isRevealSensors(),
                size = Size.fillMaxWidth(height = 20f),
                modifier = Modifier.tooltip(
                    text = "Maximizes your fleet's sensor range and strength to reveal everything in the system. Stays active across saves.",
                    width = 350f,
                    location = TooltipLocation.ABOVE,
                    bgAlpha = 1f
                )
            ) { enabled ->
                WorldActions.setRevealSensors(enabled)
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))

        // 2. Developer & Debug Tools (DevMode, DebugFlags, DebugDialogs)
        SectionHeading("Developer & Debug Tools")
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        Column(Size.fillMaxWidth(), spacing = DeckSpacing.ROW_GAP) {
            Row(
                size = Size.fillMaxWidth(height = 20f),
                verticalAlignment = Alignment.CenterVertically,
                spacing = DeckSpacing.TIGHT_GAP
            ) {
                Checkbox(
                    text = "Dev Mode",
                    checked = WorldActions.isDevMode(),
                    modifier = Modifier.tooltip(
                        text = "Enables Starsector's built-in Developer Mode (debug hotkeys and default debug flags). Applies until you restart the game.",
                        width = 350f,
                        location = TooltipLocation.ABOVE,
                        bgAlpha = 1f
                    )
                ) { enabled ->
                    WorldActions.setDevMode(enabled)
                }

                FlexSpacer()

                Button(
                    text = "Reset Standard Flags",
                    size = Size.exact(170f, 20f),
                    cutStyle = CutStyle.ALL,
                    modifier = Modifier.tooltip(
                        text = "Resets all debug checkboxes below to Starsector's defaults for the current Dev Mode.",
                        width = 350f,
                        location = TooltipLocation.ABOVE,
                        bgAlpha = 1f
                    )
                ) {
                    WorldActions.resetStandardDebugFlags()
                }
            }

            // Compact 2-column grid of readable vanilla DebugFlags (3 rows x 2 cols)
            val flags = WorldActions.debugFlagSpecs
            for (rowIdx in 0 until flags.size step 2) {
                Row(
                    size = Size.fillMaxWidth(height = 20f),
                    verticalAlignment = Alignment.CenterVertically,
                    spacing = 10f
                ) {
                    val leftFlag = flags[rowIdx]
                    Checkbox(
                        text = leftFlag.label,
                        checked = leftFlag.getter(),
                        size = Size.exact(halfColW, 20f),
                        modifier = Modifier.tooltip(
                            text = leftFlag.description,
                            width = 370f,
                            location = TooltipLocation.ABOVE,
                            bgAlpha = 1f
                        )
                    ) { enabled ->
                        WorldActions.setDebugFlag(leftFlag, enabled)
                    }

                    if (rowIdx + 1 < flags.size) {
                        val rightFlag = flags[rowIdx + 1]
                        Checkbox(
                            text = rightFlag.label,
                            checked = rightFlag.getter(),
                            size = Size.exact(halfColW, 20f),
                            modifier = Modifier.tooltip(
                                text = rightFlag.description,
                                width = 370f,
                                location = TooltipLocation.ABOVE,
                                bgAlpha = 1f
                            )
                        ) { enabled ->
                            WorldActions.setDebugFlag(rightFlag, enabled)
                        }
                    }
                }
            }

            Checkbox(
                text = "Debug Rule Dialogs",
                checked = WorldActions.isDebugDialogsEnabled(),
                size = Size.fillMaxWidth(height = 20f),
                modifier = Modifier.tooltip(
                    text = "For modders: prints live dialog memory changes into the text panel whenever you pick a conversation option. Has zero effect while off.",
                    width = 350f,
                    location = TooltipLocation.ABOVE,
                    bgAlpha = 1f
                )
            ) { enabled ->
                WorldActions.setDebugDialogsEnabled(enabled)
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))

        // 3. Emergency Recovery (ForceDismissDialog)
        SectionHeading("Emergency Recovery")
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        val activeDialogName = WorldActions.getActiveDialogPluginName()
        GuardedButton(
            text = "Force Dismiss Active Dialog",
            reason = if (activeDialogName == null) "No conversation or dock screen open" else null,
            size = Size.exact(220f, 20f),
            cutStyle = CutStyle.ALL,
            tooltip = if (activeDialogName != null) {
                "Emergency escape hatch: forcefully closes the current dialog screen ($activeDialogName) if it gets stuck."
            } else {
                "No conversation or dock screen is currently open."
            },
            tooltipLocation = TooltipLocation.ABOVE
        ) {
            WorldActions.forceDismissActiveDialog()
        }
    }
}

private fun UIPanelAPI.WorldRightColumn(
    colW: Float,
    colH: Float,
    sortState: UIState<TableSort?>
) {
    Column(Size.exact(colW, colH), spacing = 0f) {
        SectionHeading("Destroy NPC Fleets")
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        // Action Bar (20px)
        Row(
            size = Size.fillMaxWidth(height = 20f),
            verticalAlignment = Alignment.CenterVertically,
            spacing = DeckSpacing.TIGHT_GAP
        ) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val killArmed = WorldActions.isKillModeArmed()

            Button(
                text = if (killArmed) "Disarm Kill Mode" else "Click-to-Destroy Mode",
                size = Size.exact(190f, 20f),
                cutStyle = CutStyle.ALL,
                modifier = Modifier.tooltip(
                    text = if (killArmed) {
                        "Cancel active Click-to-Destroy cursor mode."
                    } else {
                        "Closes Command Deck to click any map fleet and destroy it. Press ESC to cancel."
                    },
                    width = 350f,
                    location = TooltipLocation.LEFT,
                    bgAlpha = 1f
                )
            ) {
                WorldActions.toggleKillMode()
            }

            FlexSpacer()

            Button(
                text = "Refresh List",
                size = Size.exact(100f, 20f),
                cutStyle = CutStyle.ALL,
                modifier = Modifier.tooltip(
                    text = "Refresh non-player fleets in this location.",
                    width = 350f,
                    location = TooltipLocation.LEFT,
                    bgAlpha = 1f
                )
            ) {
                CommandDeckState.bumpRevision()
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Nearby Non-Player Fleets Table (28px rows, whole-row snap via StarUILib fitWholeRows)
        Box(Size.fillMaxSize()) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val fleets = WorldActions.listNearbyNonPlayerFleets()

            if (fleets.isEmpty()) {
                EmptyStateLine("No non-player fleets in current location.")
            } else {
                Table(
                    items = fleets,
                    size = Size.fillMaxSize(),
                    rowKey = { it.id },
                    itemHeight = 28f,
                    fitWholeRows = true,
                    sort = sortState,
                    rowModifier = { row ->
                        Modifier
                            .hoverBackground()
                            .tooltip(width = 350f, location = TooltipLocation.LEFT, bgAlpha = 1f) {
                                addTitle(row.name)
                                addPara("Faction: %s", 5f, row.factionColor, row.factionName)
                                addPara(
                                    "Fleet Points: %s, Ships: %s, Distance: %s",
                                    3f,
                                    VanillaColors.highlight,
                                    row.fp.toString(),
                                    row.shipCount.toString(),
                                    formatInt(row.dist.roundToInt())
                                )
                            }
                    }
                ) {
                    column("Fleet Name", align = TextAlign.Left) { row: NearbyFleetRow ->
                        cell(row.name, color = VanillaColors.text, align = TextAlign.Left)
                    }.sortBy { it.name.lowercase(Locale.ROOT) }

                    column("Faction", width = 125f, align = TextAlign.Left) { row: NearbyFleetRow ->
                        cell(row.factionName, color = row.factionColor, align = TextAlign.Left)
                    }.sortBy { it.factionName.lowercase(Locale.ROOT) }

                    column("FP", width = 72f, align = TextAlign.Right) { row: NearbyFleetRow ->
                        cell(formatInt(row.fp), color = VanillaColors.highlight, align = TextAlign.Right)
                    }.sortBy(descendingFirst = true) { it.fp }

                    column("Dist", width = 76f, align = TextAlign.Right) { row: NearbyFleetRow ->
                        cell(formatInt(row.dist.roundToInt()), color = VanillaColors.gray, align = TextAlign.Right)
                    }.sortBy { it.dist }

                    column("Destroy", width = 76f, align = TextAlign.Center) { row: NearbyFleetRow ->
                        custom {
                            Button(
                                text = "Destroy",
                                size = Size.exact(68f, 20f),
                                contentPadding = WORLD_COMPACT_BTN_PAD,
                                cutStyle = CutStyle.ALL,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .tooltip(
                                        text = "Immediately destroy all ${row.shipCount} ships in ${row.name}.",
                                        width = 350f,
                                        location = TooltipLocation.LEFT,
                                        bgAlpha = 1f
                                    )
                            ) {
                                WorldActions.destroyFleet(row.fleet)
                            }
                        }
                    }
                }
            }
        }
    }
}
