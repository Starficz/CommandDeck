package org.starficz.commanddeck.ui

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.impl.campaign.ids.Commodities
import com.fs.starfarer.api.ui.CustomPanelAPI
import com.fs.starfarer.api.ui.CutStyle
import com.fs.starfarer.api.ui.TextFieldAPI
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation
import com.fs.starfarer.api.ui.UIPanelAPI
import org.lwjgl.input.Keyboard
import org.starficz.commanddeck.CommandDeckController
import org.starficz.commanddeck.state.CommandDeckHooks
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.state.CommandDeckTab
import org.starficz.commanddeck.ui.tabs.CargoTab
import org.starficz.commanddeck.ui.tabs.ColoniesTab
import org.starficz.commanddeck.ui.tabs.FactionsTab
import org.starficz.commanddeck.ui.tabs.FleetTab
import org.starficz.commanddeck.ui.tabs.OfficersTab
import org.starficz.commanddeck.ui.tabs.PlayerTab
import org.starficz.commanddeck.ui.tabs.SectorTab
import org.starficz.commanddeck.ui.tabs.WorldTab
import org.starficz.starui.Alignment
import org.starficz.starui.Size
import org.starficz.starui.TextAlign
import org.starficz.starui.TextOverflow
import org.starficz.starui.components.Box
import org.starficz.starui.components.Button
import org.starficz.starui.components.Column
import org.starficz.starui.components.Divider
import org.starficz.starui.components.Holo
import org.starficz.starui.components.Image
import org.starficz.starui.components.Row
import org.starficz.starui.components.SectionHeading
import org.starficz.starui.components.Spacer
import org.starficz.starui.components.Table
import org.starficz.starui.components.Text
import org.starficz.starui.components.Theme
import org.starficz.starui.findAll
import org.starficz.starui.modifier.Modifier
import org.starficz.starui.modifier.align
import org.starficz.starui.modifier.hoverBackground
import org.starficz.starui.modifier.margin
import org.starficz.starui.modifier.onKeyDown
import org.starficz.starui.modifier.padding
import org.starficz.starui.modifier.tooltip
import org.starficz.starui.vanilla.ButtonFont
import org.starficz.starui.vanilla.Font
import org.starficz.starui.vanilla.HoloBackground
import org.starficz.starui.vanilla.VanillaColors
import org.starficz.starui.window.Dialog
import org.starficz.starui.window.StarUILayer
import kotlin.math.roundToInt

/**
 * Root StarUILib modal workstation window for Command Deck.
 * Dynamically sizes to 1220x740 at 1600x900 (1182x702 inner, 561px tab body) and
 * 1180x688 at 1280x768 (1142x650 inner, 509px tab body).
 */
fun CustomPanelAPI.CommandDeckShell(layer: StarUILayer) {
    val settings = Global.getSettings()
    val winW = (settings.screenWidth - 100f).coerceIn(1140f, 1220f).roundToInt().toFloat()
    val winH = (settings.screenHeight - 80f).coerceIn(660f, 740f).roundToInt().toFloat()
    // Holo contentInset (7 * 2 = 14) + outer Column padding (12 * 2 = 24) = 38
    val contentW = winW - 38f
    val contentH = winH - 38f
    val tabW = contentW
    // Exact chrome height: 20 (title) + 8 + 22 (telemetry) + 12 + 20 (tabs) + 1 (divider) + 12 + 12 + 1 (divider) + 8 + 25 (footer) = 141
    val tabH = (contentH - 141f).coerceAtLeast(360f)

    Theme(CommandDeckTheme.value) {
        // Isolated sibling popup scopes placed outside Holo so toggling a Dialog never rebuilds Holo or active tabs.
        Box(Size.fillMaxSize()) {
            val pending = CommandDeckState.pendingConfirm.value
            if (pending != null) {
                Dialog(
                    onDismissRequest = { CommandDeckState.pendingConfirm.value = null },
                    size = Size.exact(540f, 136f),
                    confirmText = pending.confirmLabel,
                    cancelText = "Cancel",
                    onConfirm = {
                        CommandDeckState.pendingConfirm.value = null
                        pending.onConfirm()
                    },
                    onCancel = { CommandDeckState.pendingConfirm.value = null },
                    background = HoloBackground.Dialog
                ) {
                    Column(
                        size = Size.fillMaxSize(),
                        modifier = Modifier.padding(horizontal = 6f, vertical = 4f),
                        spacing = 10f
                    ) {
                        Text(
                            text = pending.message,
                            size = Size.fillMaxWidth(),
                            font = Font.INSIGNIA_21,
                            color = VanillaColors.text,
                            highlightedText = pending.highlightTerms.ifEmpty { null }
                        )
                        if (!pending.consequence.isNullOrBlank()) {
                            Text(
                                text = pending.consequence,
                                size = Size.fillMaxWidth(),
                                font = Font.INSIGNIA_15,
                                color = VanillaColors.negative
                            )
                        }
                    }
                }
            }
        }

        Box(Size.fillMaxSize()) {
            if (CommandDeckState.showLogDialog.value) {
                Dialog(
                    onDismissRequest = { CommandDeckState.showLogDialog.value = false },
                    size = Size.exact(640f, 420f),
                    confirmText = null,
                    cancelText = "Close",
                    onCancel = { CommandDeckState.showLogDialog.value = false },
                    background = HoloBackground.Dialog,
                    footerLeft = {
                        Button(
                            text = "Clear Log",
                            size = Size.exact(150f, 25f),
                            font = ButtonFont.ORBITRON_20,
                            cutStyle = CutStyle.TL_BR,
                            enabled = CommandDeckState.actionLog.value.isNotEmpty()
                        ) {
                            CommandDeckState.actionLog.value = emptyList()
                            CommandDeckState.lastStatus.value = "Session log cleared."
                            CommandDeckState.lastStatusIsError.value = false
                        }
                    }
                ) {
                    SessionLogDialogContent()
                }
            }
        }

        Box(Size.fillMaxSize()) {
            val picker = CommandDeckState.pendingFactionPicker.value
            if (picker != null) {
                Dialog(
                    onDismissRequest = { CommandDeckState.pendingFactionPicker.value = null },
                    size = Size.exact(520f, 460f),
                    confirmText = null,
                    cancelText = "Cancel",
                    onCancel = { CommandDeckState.pendingFactionPicker.value = null },
                    background = HoloBackground.Dialog
                ) {
                    FactionPickerDialogContent(
                        picker = picker,
                        onDismiss = { CommandDeckState.pendingFactionPicker.value = null }
                    )
                }
            }
        }

        Box(Size.fillMaxSize()) {
            val portraitPicker = CommandDeckState.pendingPortraitPicker.value
            if (portraitPicker != null) {
                Dialog(
                    onDismissRequest = { CommandDeckState.pendingPortraitPicker.value = null },
                    size = Size.exact(640f, 500f),
                    confirmText = null,
                    cancelText = "Cancel",
                    onCancel = { CommandDeckState.pendingPortraitPicker.value = null },
                    background = HoloBackground.Dialog
                ) {
                    PortraitPickerDialogContent(
                        picker = portraitPicker,
                        onDismiss = { CommandDeckState.pendingPortraitPicker.value = null }
                    )
                }
            }
        }

        // Full-screen root wrapper holding global keyboard shortcuts and the centred Holo workstation.
        Box(
            size = Size.fillMaxSize(),
            modifier = Modifier.onKeyDown { event ->
                if (event.isConsumed || event.isRepeat) return@onKeyDown
                if (CodexHelper.isCodexShowing()) return@onKeyDown

                val isCtrlF = event.eventValue == Keyboard.KEY_F &&
                    event.isCtrlDown && !event.isShiftDown && !event.isAltDown

                if (CommandDeckState.pendingFactionPicker.peek() != null) {
                    if (isCtrlF) {
                        CommandDeckState.focusFactionPickerSearchField(layer.panel)
                        event.consume()
                    }
                    return@onKeyDown
                }

                if (CommandDeckState.pendingConfirm.peek() != null ||
                    CommandDeckState.showLogDialog.peek() ||
                    CommandDeckState.pendingPortraitPicker.peek() != null
                ) return@onKeyDown

                if (CommandDeckController.isToggleHotkey(event) &&
                    (CommandDeckController.hasActiveModifier() || !hasFocusedTextField(layer))
                ) {
                    event.consume()
                    CommandDeckController.close()
                    return@onKeyDown
                }

                if (isCtrlF) {
                    CommandDeckState.focusActiveSearchField(layer.panel)
                    event.consume()
                    return@onKeyDown
                }

                if (!event.isCtrlDown && !event.isShiftDown && !event.isAltDown) {
                    val targetTab = CommandDeckTab.fromShortcutKey(event.eventValue)
                    if (targetTab != null && !hasFocusedTextField(layer)) {
                        event.consume()
                        CommandDeckState.selectTab(targetTab)
                    }
                }
            }
        ) {
            Holo(
                size = Size.exact(winW, winH),
                modifier = Modifier.align(Alignment.Center),
                background = HoloBackground.Dialog,
                foldDuration = 0.12f,
                contentInset = 7f
            ) {
                Column(
                    size = Size.fillMaxSize(),
                    modifier = Modifier.padding(12f),
                    spacing = 0f
                ) {
                    // 1. Title Line (20px)
                    ShellTitleBar()

                    Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

                    // 2. Live Telemetry + Fitts's-Law Quick Bank (22px)
                    TelemetryAndQuickBar()

                    Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

                    // 3. Top Tab Bar (isolated reactive scope, 20px + 1px flush baseline divider = 21px)
                    Box(Size.fillMaxWidth(height = 20f)) {
                        TopTabBar()
                    }
                    Divider(thickness = 1f, color = VanillaColors.dark)

                    Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

                    // 4. Active Tab Body (561px at 1600x900, 509px at 1280x768)
                    Box(Size.exact(tabW, tabH)) {
                        when (CommandDeckState.activeTab.value) {
                            CommandDeckTab.PLAYER -> PlayerTab(tabW, tabH)
                            CommandDeckTab.FLEET -> FleetTab(tabW, tabH)
                            CommandDeckTab.CARGO -> CargoTab(tabW, tabH)
                            CommandDeckTab.OFFICERS -> OfficersTab(tabW, tabH)
                            CommandDeckTab.COLONIES -> ColoniesTab(tabW, tabH)
                            CommandDeckTab.SECTOR -> SectorTab(tabW, tabH)
                            CommandDeckTab.FACTIONS -> FactionsTab(tabW, tabH)
                            CommandDeckTab.WORLD -> WorldTab(tabW, tabH)
                        }
                    }

                    Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
                    Divider(thickness = 1f, color = VanillaColors.dark)
                    Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

                    // 5. Pinned Footer Bar (25px)
                    FooterBar(layer)
                }
            }
        }
    }
}

private fun hasFocusedTextField(layer: StarUILayer): Boolean {
    return try {
        layer.panel.findAll { it.component is TextFieldAPI }
            .any { (it.component as? TextFieldAPI)?.hasFocus() == true }
    } catch (_: Throwable) {
        false
    }
}

private fun UIPanelAPI.ShellTitleBar() {
    Box(Size.fillMaxWidth(height = 20f)) {
        SectionHeading("Command Deck", Size.fillMaxSize())
        val helpPath = safeSpritePath(
            try {
                Global.getSettings().getSpriteName("fleetScreen", "icon_more_info")
            } catch (_: Throwable) {
                null
            }
        )
        val helpTooltip = Modifier.tooltip(
            width = 450f,
            location = TooltipLocation.BELOW,
            bgAlpha = 1f
        ) {
            addTitle("Command Deck")
            addPara("Keyboard Shortcuts", VanillaColors.base, 10f)
            addPara(
                "Toggle Menu: %s, Switch Tabs: %s, Focus Search: %s, Close: %s",
                3f,
                VanillaColors.highlight,
                CommandDeckController.HOTKEY_LABEL,
                "1-8",
                "Ctrl+F",
                "ESC"
            )
            addPara("Save Safety", VanillaColors.base, 10f)
            addPara(
                "Safe to add or remove mid-campaign. Active toggles (Infinite Fuel, Infinite Supplies, Hide Fleet, Reveal Sensors), your Fleet-Wide OP Bonus, and your Home bookmark save cleanly with your campaign.",
                VanillaColors.text,
                3f
            )
            addPara("Safety Notes", VanillaColors.base, 10f)
            addPara(
                "Destructive actions always ask to confirm first. Teleporting is locked while docked or in a conversation; if a dialog ever gets stuck, use World -> Force Dismiss Active Dialog.",
                VanillaColors.text,
                3f
            )
        }
        if (helpPath != null) {
            Image(
                spritePath = helpPath,
                size = Size.exact(18f, 18f),
                modifier = Modifier
                    .align(Alignment.CenterRight)
                    .margin(right = 4f)
                    .then(helpTooltip)
            )
        } else {
            Text(
                text = "?",
                size = Size.exact(18f, 18f),
                font = Font.ORBITRON_12,
                color = VanillaColors.bright,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.CenterRight)
                    .margin(right = 4f)
                    .then(helpTooltip)
            )
        }
    }
}

private fun UIPanelAPI.TelemetryAndQuickBar() {
    Row(
        size = Size.fillMaxWidth(height = 22f),
        verticalAlignment = Alignment.CenterVertically,
        spacing = 5f
    ) {
        // Left: Live Telemetry Strip (isolated reactive scope reading revision)
        Row(
            size = Size.fillMaxWidth(weight = 1f),
            verticalAlignment = Alignment.CenterVertically,
            spacing = 10f
        ) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value

            val sector = Global.getSector()
            val fleet = sector?.playerFleet
            val cargo = fleet?.cargo
            val credits = cargo?.credits?.get()?.toLong() ?: 0L
            val supplies = cargo?.supplies?.roundToInt() ?: 0
            val maxCargo = cargo?.maxCapacity?.roundToInt() ?: 0
            val fuel = cargo?.fuel?.roundToInt() ?: 0
            val maxFuel = cargo?.maxFuel?.toInt() ?: 0
            val crew = cargo?.crew ?: 0
            val maxCrew = cargo?.maxPersonnel?.toInt() ?: 0
            val storyPoints = sector?.playerStats?.storyPoints ?: 0
            val locationName = fleet?.containingLocation?.name ?: "Unknown"

            TelemetryItem(
                commodityId = Commodities.CREDITS,
                label = formatCompactCredits(credits),
                valueColor = VanillaColors.highlight,
                tooltipText = "Credits: ${formatCredits(credits)}"
            )
            TelemetryItem(
                commodityId = Commodities.SUPPLIES,
                label = "${formatInt(supplies)}/${formatInt(maxCargo)}",
                valueColor = VanillaColors.highlight,
                tooltipText = "Supplies: ${formatInt(supplies)} (Cargo capacity: ${formatInt(maxCargo)})"
            )
            TelemetryItem(
                commodityId = Commodities.FUEL,
                label = "${formatInt(fuel)}/${formatInt(maxFuel)}",
                valueColor = VanillaColors.highlight,
                tooltipText = "Fuel: ${formatInt(fuel)} / ${formatInt(maxFuel)}"
            )
            TelemetryItem(
                commodityId = Commodities.CREW,
                label = "${formatInt(crew)}/${formatInt(maxCrew)}",
                valueColor = VanillaColors.highlight,
                tooltipText = "Crew: ${formatInt(crew)} / ${formatInt(maxCrew)} max berths"
            )
            Text(
                text = "SP: ${formatInt(storyPoints)}",
                font = Font.INSIGNIA_15,
                color = VanillaColors.story,
                modifier = Modifier.tooltip(
                    text = "Story Points: ${formatInt(storyPoints)}",
                    width = 240f,
                    location = TooltipLocation.BELOW,
                    bgAlpha = 1f
                )
            )
            Text(
                text = locationName,
                size = Size.fillMaxWidth(weight = 1f),
                font = Font.INSIGNIA_15,
                color = VanillaColors.text,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.tooltip(
                    text = "Location: $locationName",
                    width = 320f,
                    location = TooltipLocation.BELOW,
                    bgAlpha = 1f
                )
            )
        }

        // Right: Fitts's-Law Quick-Action Bank (350px fixed, CutStyle.BL_TR, 20px)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            spacing = 5f
        ) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value

            val resupplyHook = CommandDeckHooks.onResupplyAndRepair
            Button(
                text = "Resupply & Repair",
                size = Size.exact(165f, 20f),
                cutStyle = CutStyle.BL_TR,
                enabled = resupplyHook != null,
                modifier = Modifier.tooltip(
                    text = if (resupplyHook != null) {
                        "Refills fuel tanks, supplies (to half cargo space), and crew, and repairs every ship to full hull and combat readiness."
                    } else {
                        "Resupply & Repair is currently unavailable."
                    },
                    width = 350f,
                    location = TooltipLocation.BELOW,
                    bgAlpha = 1f
                )
            ) {
                resupplyHook?.invoke()
            }

            val storageHook = CommandDeckHooks.onOpenStorage
            Button(
                text = "Storage",
                size = Size.exact(95f, 20f),
                cutStyle = CutStyle.BL_TR,
                enabled = storageHook != null,
                modifier = Modifier.tooltip(
                    text = if (storageHook != null) {
                        "Closes Command Deck and opens your remote Storage cargo and ships."
                    } else {
                        "Storage is currently unavailable."
                    },
                    width = 350f,
                    location = TooltipLocation.BELOW,
                    bgAlpha = 1f
                )
            ) {
                storageHook?.invoke()
            }

            val homeHook = CommandDeckHooks.onGoHome
            val homeBlockReason = when {
                homeHook == null -> "Home teleport is currently unavailable."
                Global.getSector()?.campaignUI?.currentInteractionDialog != null -> "Close your current dock or conversation screen before teleporting."
                else -> CommandDeckHooks.canGoHomeReason?.invoke()
            }
            Button(
                text = "Home",
                size = Size.exact(80f, 20f),
                cutStyle = CutStyle.BL_TR,
                enabled = homeBlockReason == null,
                modifier = Modifier.tooltip(
                    text = homeBlockReason ?: "Teleport your fleet to your saved Home bookmark.",
                    width = 350f,
                    location = TooltipLocation.BELOW,
                    bgAlpha = 1f
                )
            ) {
                homeHook?.invoke()
            }
        }
    }
}

private fun UIPanelAPI.TelemetryItem(
    commodityId: String,
    label: String,
    valueColor: java.awt.Color,
    tooltipText: String
) {
    val iconPath = safeSpritePath(
        try {
            Global.getSettings().getCommoditySpec(commodityId)?.iconName
        } catch (_: Throwable) {
            null
        }
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        spacing = 3f,
        modifier = Modifier.tooltip(
            text = tooltipText,
            width = 300f,
            location = TooltipLocation.BELOW,
            bgAlpha = 1f
        )
    ) {
        if (iconPath != null) {
            Image(iconPath, Size.exact(16f, 16f))
        }
        Text(label, font = Font.INSIGNIA_15, color = valueColor)
    }
}

private fun UIPanelAPI.TopTabBar() {
    val current = CommandDeckState.activeTab.value
    val labels = CommandDeckTab.entries.map { "${it.label} [${it.shortcutDigit}]" }
    CommandDeckTabs(
        labels = labels,
        selectedIndex = current.ordinal,
        onSelect = { index ->
            CommandDeckState.selectTab(CommandDeckTab.entries[index])
        }
    )
}

private fun UIPanelAPI.FooterBar(layer: StarUILayer) {
    Row(
        size = Size.fillMaxWidth(height = 25f),
        verticalAlignment = Alignment.CenterVertically,
        spacing = 10f
    ) {
        // Left: Last action status feedback (isolated scope)
        Row(
            size = Size.fillMaxWidth(weight = 1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val status = CommandDeckState.lastStatus.value
            val isError = CommandDeckState.lastStatusIsError.value
            val statusColor = when {
                isError -> VanillaColors.negative
                status == "Ready." -> VanillaColors.gray
                else -> VanillaColors.positive
            }
            Text(
                text = status,
                size = Size.fillMaxWidth(),
                font = Font.INSIGNIA_15,
                color = statusColor,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.tooltip(
                    text = status,
                    width = 420f,
                    location = TooltipLocation.ABOVE,
                    bgAlpha = 1f
                )
            )
        }

        // Middle-right: Session Log button (isolated scope, matches Close height 25px)
        Box(Size.exact(92f, 25f)) {
            val count = CommandDeckState.actionLog.value.size
            Button(
                text = "Log ($count)",
                size = Size.exact(92f, 25f),
                font = ButtonFont.ORBITRON_12_CONDENSED,
                cutStyle = CutStyle.TL_BR,
                modifier = Modifier.tooltip(
                    text = "View the last 50 actions executed this session.",
                    width = 300f,
                    location = TooltipLocation.ABOVE,
                    bgAlpha = 1f
                )
            ) {
                CommandDeckState.showLogDialog.value = true
            }
        }

        // Far-right: Close [ESC]
        Button(
            text = "Close",
            size = Size.exact(140f, 25f),
            font = ButtonFont.ORBITRON_12_CONDENSED,
            cutStyle = CutStyle.TL_BR,
            shortcut = Keyboard.KEY_ESCAPE
        ) {
            layer.close()
        }
    }
}

private fun UIPanelAPI.SessionLogDialogContent() {
    val entries = CommandDeckState.actionLog.value.asReversed()
    Column(Size.fillMaxSize(), spacing = DeckSpacing.SECTION_BOTTOM) {
        SectionHeading("Session Action Log (${entries.size} / 50)")
        Table(
            items = entries,
            size = Size.fillMaxSize(),
            itemHeight = 24f,
            fitWholeRows = true,
            emptyText = "No actions executed in this session yet.",
            rowModifier = { entry ->
                Modifier.hoverBackground().tooltip(
                    width = 450f,
                    location = TooltipLocation.BELOW,
                    bgAlpha = 1f
                ) {
                    addPara(entry.timestamp, VanillaColors.gray, 0f)
                    addPara(
                        entry.summary,
                        if (entry.isError) VanillaColors.negative else VanillaColors.text,
                        4f
                    )
                }
            }
        ) {
            column("Date", width = 96f, align = TextAlign.Left) { entry ->
                cell(entry.timestamp, color = VanillaColors.gray, align = TextAlign.Left)
            }
            column("Action", weight = 1f, align = TextAlign.Left) { entry ->
                cell(
                    text = entry.summary,
                    color = if (entry.isError) VanillaColors.negative else VanillaColors.text,
                    align = TextAlign.Left
                )
            }
        }
    }
}
