package livecheck

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.CoreUITabId
import com.fs.starfarer.api.impl.campaign.ids.Commodities
import com.fs.starfarer.api.impl.campaign.ids.Factions
import com.fs.starfarer.api.impl.campaign.ids.Submarkets
import com.fs.starfarer.api.ui.TextFieldAPI
import org.lwjgl.input.Keyboard
import org.starficz.commanddeck.CommandDeckController
import org.starficz.commanddeck.actions.PlayerActions
import org.starficz.commanddeck.actions.SectorActions
import org.starficz.commanddeck.actions.StorageActions
import org.starficz.commanddeck.scripts.PersistentCheatScripts
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.state.CommandDeckTab
import org.starficz.starui.find
import kotlin.math.floor

/**
 * Group "shell": Shell chrome, all 8 top tabs, keyboard shortcuts (1-8, TextField focus guard,
 * Ctrl+Shift+C, ESC, Close), Quick-Action Bank (Resupply & Repair, Storage, Home), footer status
 * & Session Log dialog, Console Commands coexistence, docked market interaction dialog coexistence,
 * and Save/Reload state reset verification.
 */
object ShellAndQuickBarTests {
    private val TAB_MARKERS: Map<CommandDeckTab, String> = mapOf(
        CommandDeckTab.PLAYER to "Credits",
        CommandDeckTab.FLEET to "Ship Spawner & Derelicts",
        CommandDeckTab.CARGO to "Commodities",
        CommandDeckTab.OFFICERS to "Fleet Officers (",
        CommandDeckTab.COLONIES to "Sector Markets",
        CommandDeckTab.SECTOR to "Star Systems",
        CommandDeckTab.FACTIONS to "Towards:",
        CommandDeckTab.WORLD to "Campaign Cheats"
    )

    @JvmStatic
    fun steps(): List<Step> {
        val steps = ArrayList<Step>()

        // =====================================================================
        // 1. Open Menu, Verify All 8 Top Tabs & Click Each Tab
        // =====================================================================
        steps += Step { c ->
            UiDriver.openMenu(c)
        }
        steps += Step { c ->
            c.expect(UiDriver.isMenuOpen(), "shell menu opens and mounts on screenPanel")
            c.expect(UiDriver.hasText("Command Deck"), "shell title heading is visible")
            for (tab in CommandDeckTab.entries) {
                val label = "${tab.label} [${tab.shortcutDigit}]"
                c.expect(UiDriver.findButton(label, exact = true) != null, "top tab button '$label' exists")
            }
            // Start from Player and capture visual proof of the "Command Deck" title bar on Tab 1.
            c.eq(CommandDeckState.activeTab.peek(), CommandDeckTab.PLAYER, "initial active tab is Player")
            c.shot("command-deck-title")
        }
        steps += Step { c ->
            // Click tabs 2..8 and back to 1 so every click transitions active content.
            UiDriver.selectTab(CommandDeckTab.FLEET)
            c.frames(3)
        }

        val clickOrder = listOf(
            CommandDeckTab.FLEET,
            CommandDeckTab.CARGO,
            CommandDeckTab.OFFICERS,
            CommandDeckTab.COLONIES,
            CommandDeckTab.SECTOR,
            CommandDeckTab.FACTIONS,
            CommandDeckTab.WORLD,
            CommandDeckTab.PLAYER
        )
        for (i in clickOrder.indices) {
            val currentTab = clickOrder[i]
            val nextTab = clickOrder.getOrNull(i + 1)
            steps += Step { c ->
                val marker = TAB_MARKERS.getValue(currentTab)
                c.eq(CommandDeckState.activeTab.peek(), currentTab, "clicking '${currentTab.label} [${currentTab.shortcutDigit}]' selects ${currentTab.label} tab")
                c.expect(UiDriver.hasText(marker), "${currentTab.label} tab renders '$marker'")
                if (nextTab != null) {
                    UiDriver.selectTab(nextTab)
                    c.frames(3)
                }
            }
        }

        // =====================================================================
        // 2. Keyboard Shortcuts: 1-8 Tab Switching & TextField Focus Guard
        // =====================================================================
        val keyOrder = listOf(
            CommandDeckTab.FLEET,
            CommandDeckTab.CARGO,
            CommandDeckTab.OFFICERS,
            CommandDeckTab.COLONIES,
            CommandDeckTab.SECTOR,
            CommandDeckTab.FACTIONS,
            CommandDeckTab.WORLD,
            CommandDeckTab.PLAYER
        )
        steps += Step { c ->
            val anyFocused = UiDriver.findTextFields(onlyShown = true)
                .any { (it.component as TextFieldAPI).hasFocus() }
            c.expect(!anyFocused, "no TextField has focus before digit shortcut test")
            val firstKeyTab = keyOrder.first()
            UiDriver.sendKey(firstKeyTab.shortcutKey, ch = ('0' + firstKeyTab.shortcutDigit))
            c.frames(3)
        }
        for (i in keyOrder.indices) {
            val expectedTab = keyOrder[i]
            val nextKeyTab = keyOrder.getOrNull(i + 1)
            steps += Step { c ->
                val marker = TAB_MARKERS.getValue(expectedTab)
                c.eq(
                    CommandDeckState.activeTab.peek(),
                    expectedTab,
                    "pressing key '${expectedTab.shortcutDigit}' without TextField focus switches to ${expectedTab.label}"
                )
                c.expect(UiDriver.hasText(marker), "key '${expectedTab.shortcutDigit}' displays ${expectedTab.label} content '$marker'")
                if (nextKeyTab != null) {
                    UiDriver.sendKey(nextKeyTab.shortcutKey, ch = ('0' + nextKeyTab.shortcutDigit))
                    c.frames(3)
                }
            }
        }

        // Focus a TextField on Player tab and verify digits 2, 5, 8 do NOT switch tabs.
        // First verify Ctrl+F on Player (which has no SearchBar) does NOT focus the Credits NumberField.
        steps += Step { c ->
            c.eq(CommandDeckState.activeTab.peek(), CommandDeckTab.PLAYER, "on Player tab before Ctrl+F and focus guard checks")
            UiDriver.sendKey(Keyboard.KEY_F, ctrl = true)
            c.frames(2)
        }
        steps += Step { c ->
            val anyFocusedAfterCtrlF = UiDriver.findTextFields(onlyShown = true)
                .any { (it.component as TextFieldAPI).hasFocus() }
            c.expect(!anyFocusedAfterCtrlF, "Ctrl+F on Player tab (no SearchBar) does not focus Credits NumberField")

            val fieldFc = UiDriver.findTextField("Credits")
            c.expect(fieldFc != null, "Credits NumberField TextField is present for focus guard check")
            if (fieldFc != null) {
                val field = fieldFc.component as TextFieldAPI
                UiDriver.dispatchClick(fieldFc)
                if (!field.hasFocus()) {
                    field.grabFocus(true)
                }
                c.frames(2)
            }
        }
        steps += Step { c ->
            val fieldFc = UiDriver.findTextField("Credits")
            val field = fieldFc?.component as? TextFieldAPI
            c.expect(field != null && field.hasFocus(), "setup: Credits TextField holds keyboard focus")
            UiDriver.sendKey(Keyboard.KEY_2, ch = '2')
            UiDriver.sendKey(Keyboard.KEY_5, ch = '5')
            UiDriver.sendKey(Keyboard.KEY_8, ch = '8')
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(
                CommandDeckState.activeTab.peek(),
                CommandDeckTab.PLAYER,
                "pressing digit keys 2, 5, 8 while TextField is focused does NOT switch tabs"
            )
            UiDriver.setTextField("Credits", "")
            // Release focus like a real player by clicking a non-interactive heading outside the TextField.
            val headingFc = UiDriver.activeRoot().find { it.text == "Command Deck" && it.isShown }
            c.expect(headingFc != null, "setup: found non-interactive title heading to click off TextField")
            if (headingFc != null) {
                UiDriver.dispatchClick(headingFc)
            }
            c.frames(2)
        }
        steps += Step { c ->
            val field = UiDriver.findTextField("Credits")?.component as? TextFieldAPI
            c.expect(field != null && !field.hasFocus(), "setup: Credits TextField released focus")
            UiDriver.sendKey(Keyboard.KEY_2, ch = '2')
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(CommandDeckState.activeTab.peek(), CommandDeckTab.FLEET, "pressing key '2' switches to Fleet again after TextField loses focus")
        }

        // =====================================================================
        // 3. Close Menu Cleanly via Ctrl+Shift+C, Escape, and Close Button
        // =====================================================================
        steps += Step { c ->
            UiDriver.sendKey(Keyboard.KEY_C, ctrl = true, shift = true)
            c.frames(5)
        }
        steps += Step { c ->
            c.expect(!CommandDeckController.isOpen() && !UiDriver.isMenuOpen(), "Ctrl+Shift+C closes cheat menu cleanly")
            UiDriver.openMenu(c)
        }
        steps += Step { c ->
            c.expect(UiDriver.isMenuOpen(), "menu reopens cleanly before Escape close check")
            UiDriver.sendKey(Keyboard.KEY_ESCAPE)
            c.frames(5)
        }
        steps += Step { c ->
            c.expect(!CommandDeckController.isOpen() && !UiDriver.isMenuOpen(), "Escape closes cheat menu cleanly")
            UiDriver.openMenu(c)
        }
        steps += Step { c ->
            c.expect(UiDriver.isMenuOpen(), "menu reopens cleanly before Close button check")
            UiDriver.clickButton("Close", exact = true)
            c.frames(5)
        }
        steps += Step { c ->
            c.expect(!CommandDeckController.isOpen() && !UiDriver.isMenuOpen(), "Close button closes cheat menu cleanly")
            UiDriver.openMenu(c)
        }

        // =====================================================================
        // 4. Quick Bar: Resupply & Repair
        // =====================================================================
        steps += Step { c ->
            val sector = Global.getSector()
            val fleet = sector.playerFleet
            val cargo = fleet.cargo
            val member = fleet.fleetData.membersListCopy.first { !it.isMothballed }
            val crewTotals = PlayerActions.getCrewTotals(fleet)
            val supplySpec = sector.economy?.getCommoditySpec(Commodities.SUPPLIES)
                ?: Global.getSettings().getCommoditySpec(Commodities.SUPPLIES)
            val unitSpace = supplySpec?.cargoSpace?.takeIf { it > 0f } ?: 1f

            // Prevent Runner's low-supply auto-top-up while supplies are intentionally drained.
            c.keepDialog(true)

            member.status.hullFraction = 0.5f
            member.repairTracker.setCR(0.2f)
            if (cargo.supplies > 0f) cargo.removeSupplies(cargo.supplies)
            if (cargo.fuel > 0f) cargo.removeFuel(cargo.fuel)
            if (cargo.crew > 0) cargo.removeCrew(cargo.crew)
            fleet.forceSync()

            val expectedHalfSupplies = floor((cargo.maxCapacity * 0.5f) / unitSpace)
            c.expect(member.status.hullFraction < 0.6f, "setup: test ship hull damaged to ~50%")
            c.expect(member.repairTracker.getCR() < member.repairTracker.maxCR - 0.1f, "setup: test ship CR lowered below maxCR")
            c.expect(cargo.supplies < 1f, "setup: supplies drained to 0 before Resupply & Repair")
            c.expect(cargo.spaceLeft >= expectedHalfSupplies * unitSpace - 1f, "setup: cargo has >= 50% free space for supplies")
            c.expect(cargo.fuel < 1f && cargo.maxFuel > 0f, "setup: fuel drained to 0 before Resupply & Repair")
            c.expect(cargo.crew == 0 && crewTotals.maxRequired > 0, "setup: crew drained to 0 before Resupply & Repair")

            c.put("shell_repaired_member_id", member.id)
            c.put("shell_expected_half_supplies", expectedHalfSupplies)
            c.put("shell_expected_max_crew", crewTotals.maxRequired)

            UiDriver.clickButton("Resupply & Repair", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val cargo = fleet.cargo
            val memberId = c.get("shell_repaired_member_id") as String
            val member = fleet.fleetData.membersListCopy.first { it.id == memberId }
            val expectedHalf = (c.get("shell_expected_half_supplies") as Number).toFloat()
            val expectedMaxCrew = (c.get("shell_expected_max_crew") as Number).toInt()

            c.expect(
                cargo.supplies >= expectedHalf - 1f,
                "Resupply & Repair fills supplies >= 50% cargo (got ${cargo.supplies}, want >= $expectedHalf)"
            )
            c.near(cargo.fuel, cargo.maxFuel, 1f, "Resupply & Repair fills fuel to maxFuel")
            c.expect(
                cargo.crew >= expectedMaxCrew,
                "Resupply & Repair fills crew to maxCrew (got ${cargo.crew}, want >= $expectedMaxCrew)"
            )
            c.near(member.status.hullFraction, 1.0f, 0.001f, "Resupply & Repair restores ship hull to 100%")
            c.near(member.repairTracker.getCR(), member.repairTracker.maxCR, 0.005f, "Resupply & Repair restores ship CR to maxCR")
            c.expect(!UiDriver.isStatusError(), "Resupply & Repair reports non-error footer status")
            c.expect(UiDriver.statusText().contains("Resupply & Repair"), "footer status updates with Resupply & Repair summary")

            if (cargo.supplies < 120f) {
                cargo.addSupplies(150f)
            }
            c.keepDialog(false)
        }

        // =====================================================================
        // 5. Quick Bar: Storage (Deferred Dedicated Isolated Vault -> CoreUITabId.CARGO)
        // =====================================================================
        steps += Step { c ->
            // Ensure default dedicated vault resolution for order-independence.
            val data = Global.getSector().persistentData
            data.remove(StorageActions.KEY_STORAGE_ENTITY_ID)
            data.remove(StorageActions.KEY_STORAGE_MARKET_ID)
            data.remove(StorageActions.KEY_STORAGE_SYNC_HOME)

            c.keepDialog(true)
            c.expect(UiDriver.isButtonEnabled("Storage", exact = true), "Quick Bar Storage button is enabled")
            UiDriver.clickButton("Storage", exact = true)
            c.frames(12)
        }
        steps += Step { c ->
            c.expect(!CommandDeckController.isOpen(), "Quick Bar Storage closes Command Deck cleanly")
            val ui = Global.getSector().campaignUI
            val dialog = ui?.currentInteractionDialog
            c.expect(dialog != null, "Quick Bar Storage opens isolated vault wrapper dialog via deferred script")
            val targetMarket = dialog?.interactionTarget?.market
            c.eq(
                targetMarket?.id,
                StorageActions.VAULT_MARKET_ID,
                "Quick Bar Storage targets Command Deck's dedicated isolated vault (cmddeck_storage_market)"
            )
            c.expect(
                targetMarket != null && targetMarket.hasSubmarket(Submarkets.SUBMARKET_STORAGE),
                "dedicated isolated vault market has Storage submarket"
            )
            c.expect(
                Global.getSector().economy?.getMarket(StorageActions.VAULT_MARKET_ID) == null,
                "dedicated isolated vault is NOT registered in sector.economy"
            )
            c.eq(
                ui?.currentCoreTab,
                CoreUITabId.CARGO,
                "Quick Bar Storage opens directly into CoreUITabId.CARGO transfer view"
            )

            // Closing CoreUI triggers VaultStorageDialogPlugin's CoreInteractionListener -> dialog.dismiss().
            dialog?.visualPanel?.closeCoreUI()
            c.keepDialog(false)
            c.frames(10)
        }
        steps += Step { c ->
            val ui = Global.getSector().campaignUI
            c.expect(
                ui?.currentCoreTab == null,
                "dedicated vault CoreUI cargo transfer screen closed cleanly"
            )
            c.expect(
                ui?.currentInteractionDialog == null,
                "dedicated vault wrapper dialog dismissed cleanly on CoreUI close"
            )
            UiDriver.openMenu(c)
        }

        // =====================================================================
        // 6. Quick Bar: Home (Disabled -> Set Home Here -> Jump Away -> Home Back)
        // =====================================================================
        steps += Step { c ->
            val data = Global.getSector().persistentData
            data.remove(PersistentCheatScripts.KEY_HOME_LOC_ID)
            data.remove(PersistentCheatScripts.KEY_HOME_ENTITY_ID)
            data.remove(PersistentCheatScripts.KEY_HOME_X)
            data.remove(PersistentCheatScripts.KEY_HOME_Y)
            data.remove(PersistentCheatScripts.KEY_HOME_LABEL)
            CommandDeckState.bumpRevision()
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.isButtonEnabled("Home", exact = true, index = 0), "Quick Bar Home is disabled before Home is set")
            UiDriver.selectTab(CommandDeckTab.SECTOR)
            c.frames(4)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val origLocId = fleet.containingLocation.id
            c.put("shell_home_loc_id", origLocId)
            UiDriver.clickButton("Set Home Here", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val origLocId = c.get("shell_home_loc_id") as String
            c.eq(
                Global.getSector().persistentData[PersistentCheatScripts.KEY_HOME_LOC_ID],
                origLocId,
                "Set Home Here saves current location id in persistentData"
            )
            c.expect(UiDriver.isButtonEnabled("Home", exact = true, index = 0), "Quick Bar Home enables after Set Home Here")

            val fleet = Global.getSector().playerFleet
            if (!fleet.isInHyperspace) {
                UiDriver.clickButton("Jump to Hyperspace", exact = true)
            } else {
                UiDriver.clickButton("Jump", exact = true, index = 0)
            }
            c.frames(3)
        }
        steps += Step { c ->
            val origLocId = c.get("shell_home_loc_id") as String
            val movedLocId = Global.getSector().playerFleet.containingLocation.id
            c.expect(movedLocId != origLocId, "setup: jumped away from Home location ($origLocId -> $movedLocId)")
            // Switch to Player tab so Quick Bar Home is tested from outside Sector tab too.
            UiDriver.selectTab(CommandDeckTab.PLAYER)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isButtonEnabled("Home", exact = true, index = 0), "Quick Bar Home remains enabled on Player tab")
            UiDriver.clickButton("Home", exact = true, index = 0)
            c.frames(3)
        }
        steps += Step { c ->
            val origLocId = c.get("shell_home_loc_id") as String
            val currentLocId = Global.getSector().playerFleet.containingLocation.id
            c.eq(currentLocId, origLocId, "Quick Bar Home teleports player back to saved Home location")
            c.expect(UiDriver.isMenuOpen(), "Quick Bar Home keeps cheat menu open after teleport")
        }

        // =====================================================================
        // 7. Footer Status & Session Action Log Dialog
        // =====================================================================
        steps += Step { c ->
            val logCount = CommandDeckState.actionLog.peek().size
            c.expect(logCount >= 3, "session action log accumulated actions (count=$logCount)")
            c.expect(
                UiDriver.statusText().contains("Teleported to Home"),
                "footer status line shows latest action ('${UiDriver.statusText()}')"
            )
            c.expect(
                UiDriver.findButton("Log ($logCount)", exact = true) != null,
                "footer Log ($logCount) button shows exact log count"
            )
            UiDriver.clickButton("Log ($logCount)", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "clicking Log (N) opens Session Action Log dialog")
            c.expect(UiDriver.hasText("Session Action Log"), "Session Action Log dialog heading is visible")
            c.expect(UiDriver.hasText("Teleported to Home"), "Session Action Log displays recent Home teleport entry")
            c.expect(UiDriver.hasText("Resupply & Repair"), "Session Action Log displays Resupply & Repair entry")
            UiDriver.cancelDialog("Close")
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "Close button closes Session Action Log dialog cleanly")
            c.expect(UiDriver.isMenuOpen(), "cheat menu remains open after closing Session Action Log dialog")
        }

        // =====================================================================
        // 8. Console Commands Coexistence & Docked Market Dialog Coexistence
        // =====================================================================
        steps += Step { c ->
            val modManager = Global.getSettings().modManager
            c.expect(modManager.isModEnabled("lw_console"), "Console Commands (lw_console) mod is enabled")
            c.expect(modManager.isModEnabled("command_deck"), "Command Deck mod is enabled alongside lw_console")
            c.expect(
                modManager.enabledModPlugins.any { it.javaClass.name.contains("ConsoleModPlugin") },
                "ConsoleModPlugin is actively loaded alongside CommandDeck"
            )
            c.expect(
                modManager.enabledModPlugins.any { it.javaClass.name.contains("CommandDeckModPlugin") },
                "CommandDeckModPlugin is actively loaded alongside ConsoleModPlugin"
            )
            UiDriver.closeMenu(c)
        }
        steps += Step { c ->
            val markets = Global.getSector().economy.marketsCopy
                .filter {
                    !it.isPlanetConditionMarketOnly &&
                        !it.isHidden &&
                        it.primaryEntity != null &&
                        it.faction != null &&
                        !it.faction.isHostileTo(Factions.PLAYER)
                }
                .sortedBy { it.name.lowercase() }
            c.expect(markets.isNotEmpty(), "setup: sector has at least one non-hostile inhabited market")
            // Prefer a market other than alphabetical first to prove Tab 5 auto-selects the docked market.
            val targetMarket = if (markets.size >= 2) markets[1] else markets[0]
            c.put("shell_docked_market_id", targetMarket.id)
            c.put("shell_docked_market_name", targetMarket.name)

            c.keepDialog(true)
            val opened = Global.getSector().campaignUI.showInteractionDialog(targetMarket.primaryEntity)
            c.expect(opened, "setup: opened market interaction dialog for ${targetMarket.name}")
            c.frames(15)
        }
        steps += Step { c ->
            val expectedMarketId = c.get("shell_docked_market_id") as String
            val dialog = Global.getSector().campaignUI?.currentInteractionDialog
            c.expect(dialog != null, "setup: docked market interaction dialog is active")
            c.eq(
                dialog?.interactionTarget?.market?.id,
                expectedMarketId,
                "setup: active interaction dialog targets expected market"
            )
            UiDriver.openMenu(c)
        }
        steps += Step { c ->
            c.expect(UiDriver.isMenuOpen(), "cheat menu opens cleanly while docked in a market interaction dialog")
            UiDriver.selectTab(CommandDeckTab.COLONIES)
            c.frames(4)
        }
        steps += Step { c ->
            val marketName = c.get("shell_docked_market_name") as String
            c.expect(UiDriver.hasText("[Docked]"), "Tab 5 marks docked market with [Docked] tag in market list")
            c.expect(UiDriver.hasText("[Docked Here]"), "Tab 5 auto-selects docked market and shows [Docked Here]")
            c.expect(UiDriver.hasText(marketName), "Tab 5 header displays docked market name '$marketName'")

            UiDriver.selectTab(CommandDeckTab.SECTOR)
            c.frames(4)
        }
        steps += Step { c ->
            c.expect(
                !UiDriver.isButtonEnabled("Jump to Hyperspace", exact = true),
                "Sector 'Jump to Hyperspace' is disabled while docked in a dialog"
            )
            c.expect(
                !UiDriver.isButtonEnabled("Jump", exact = true, index = 0),
                "Sector system row 'Jump' is disabled while docked in a dialog"
            )
            c.expect(
                !UiDriver.isButtonEnabled("Go", exact = true),
                "Sector coordinates 'Go' is disabled while docked in a dialog"
            )
            c.expect(
                !UiDriver.isButtonEnabled("Home", exact = true, index = 0),
                "Quick Bar 'Home' is disabled while docked in a dialog"
            )
            c.eq(
                SectorActions.teleportBlockReason(),
                "Dismiss dialog before teleporting",
                "Sector teleport block reason reports 'Dismiss dialog before teleporting'"
            )
            c.eq(
                SectorActions.canGoHomeReason(),
                "Dismiss dialog before teleporting",
                "Home teleport block reason reports 'Dismiss dialog before teleporting'"
            )

            UiDriver.selectTab(CommandDeckTab.WORLD)
            c.frames(4)
        }
        steps += Step { c ->
            c.expect(
                UiDriver.isButtonEnabled("Force Dismiss Active Dialog", exact = true),
                "Tab 8 'Force Dismiss Active Dialog' is enabled while docked dialog is open"
            )
            c.expect(
                !UiDriver.hasText("No conversation or dock screen open"),
                "Tab 8 does not show 'No conversation or dock screen open' while docked dialog is active"
            )
            UiDriver.clickButton("Force Dismiss Active Dialog", exact = true)
            c.frames(12)
        }
        steps += Step { c ->
            c.expect(
                Global.getSector().campaignUI?.currentInteractionDialog == null,
                "Tab 8 'Force Dismiss Active Dialog' dismisses active market dialog cleanly"
            )
            c.expect(
                !UiDriver.isButtonEnabled("Force Dismiss Active Dialog", exact = true),
                "Tab 8 'Force Dismiss Active Dialog' disables after dismissing dialog"
            )
            c.expect(
                UiDriver.hasText("No conversation or dock screen open"),
                "Tab 8 shows 'No conversation or dock screen open' after dismissing dialog"
            )
            c.keepDialog(false)
        }

        // =====================================================================
        // 9. c.reload() Check: CommandDeckState Clean Reset & Menu Re-Open
        // =====================================================================
        steps += Step { c ->
            // Close menu before save/reload; CommandDeckState still retains WORLD tab, status, and log entries.
            UiDriver.closeMenu(c)
        }
        steps += Step { c ->
            c.eq(CommandDeckState.activeTab.peek(), CommandDeckTab.WORLD, "setup: activeTab is World before reload")
            c.expect(CommandDeckState.actionLog.peek().isNotEmpty(), "setup: actionLog is non-empty before reload")
            c.expect(CommandDeckState.lastStatus.peek() != "Ready.", "setup: lastStatus is non-default before reload")
            c.reload()
        }
        steps += Step { c ->
            c.expect(!CommandDeckController.isOpen(), "cheat menu is closed cleanly after c.reload()")
            c.eq(CommandDeckState.activeTab.peek(), CommandDeckTab.PLAYER, "CommandDeckState.activeTab resets to PLAYER on reload")
            c.eq(CommandDeckState.actionLog.peek().size, 0, "CommandDeckState.actionLog resets empty on reload")
            c.eq(CommandDeckState.lastStatus.peek(), "Ready.", "CommandDeckState.lastStatus resets to 'Ready.' on reload")
            c.expect(!CommandDeckState.lastStatusIsError.peek(), "CommandDeckState.lastStatusIsError resets to false on reload")
            UiDriver.openMenu(c)
        }
        steps += Step { c ->
            c.expect(UiDriver.isMenuOpen(), "cheat menu re-opens cleanly after c.reload()")
            c.expect(UiDriver.hasText("Command Deck"), "shell heading renders cleanly after c.reload()")
            c.expect(UiDriver.hasText("Credits"), "Player tab renders cleanly after c.reload()")
            c.expect(UiDriver.findButton("Log (0)", exact = true) != null, "footer shows Log (0) after reload reset")

            // Clean up test Home bookmark so sequential runs start with clean persistentData.
            val data = Global.getSector().persistentData
            data.remove(PersistentCheatScripts.KEY_HOME_LOC_ID)
            data.remove(PersistentCheatScripts.KEY_HOME_ENTITY_ID)
            data.remove(PersistentCheatScripts.KEY_HOME_X)
            data.remove(PersistentCheatScripts.KEY_HOME_Y)
            data.remove(PersistentCheatScripts.KEY_HOME_LABEL)
            UiDriver.closeMenu(c)
        }

        return steps
    }
}
