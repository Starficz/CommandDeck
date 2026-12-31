package livecheck

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.FactionAPI
import com.fs.starfarer.api.combat.ShipAPI.HullSize
import com.fs.starfarer.api.combat.ShipHullSpecAPI
import com.fs.starfarer.api.combat.ShipHullSpecAPI.ShipTypeHints
import com.fs.starfarer.api.fleet.FleetMemberAPI
import com.fs.starfarer.api.impl.SharedUnlockData
import com.fs.starfarer.api.impl.campaign.DerelictShipEntityPlugin
import com.fs.starfarer.api.impl.campaign.ids.Entities
import com.fs.starfarer.api.impl.campaign.ids.Factions
import com.fs.starfarer.api.impl.campaign.ids.Submarkets
import com.fs.starfarer.api.ui.LabelAPI
import org.starficz.commanddeck.CommandDeckController
import org.starficz.commanddeck.actions.FleetActions
import org.starficz.commanddeck.actions.StorageActions
import org.starficz.commanddeck.state.CommandDeckTab
import org.starficz.commanddeck.ui.CodexHelper
import org.starficz.commanddeck.ui.SharedUnlockGuard
import org.starficz.commanddeck.ui.VanillaTooltips
import org.starficz.starui.findAll
import java.util.Locale

/**
 * Group "fleet": Tab 2 (Fleet) exhaustive real-UI live tests covering:
 * - Mode 2A: Ship Spawner & Derelicts (search, clear X, Show Hidden, hull size & design chips,
 *   Open in Codex + clean Escape dismissal without closing Command Deck, VanillaTooltips factory
 *   resolution, Empty Hull vs Fitted Variant, Ship Qty NumberField, Player Fleet vs Storage
 *   destination, Mothballed, Spawn Derelict conditions & station guard, Batch Hull Stock
 *   confirm/cancel & storage).
 * - Mode 2B: Maintenance & OP Bonus (damaged/sub-max CR detection & Repair All, Fleet Roster
 *   trailing Codex button + clean Escape dismissal without closing Command Deck, Flat OP & Percent OP
 *   NumberFields with step/scroll/negative-exact submit, Reset Flat / Reset % / Clear OP Bonus,
 *   c.reload() XStream persistence, Destroy Entire Fleet Cancel + final Confirm).
 * - Mode 2C: Spawn NPC Fleet (faction search & Hidden factions, hybrid Combat FP Slider <-> Fleet FP
 *   NumberField bidirectional sync, >500 FP advisory, all 6 fleet types, doctrine quality override
 *   slider, custom fleet name, all 3 AI orders, spawn).
 */
object FleetTabTests {
    private val ALL_CHIP_COUNT_REGEX = Regex("""All \((\d+)\)""")

    private class RunState {
        var nonHiddenHullCount: Int = 0
        var stationSpec: ShipHullSpecAPI? = null
        var afflictorVariantId: String? = null
        var beforeFleetMemberIds: Set<String> = emptySet()
        var beforeStorageShipIds: Set<String> = emptySet()
        var beforeWreckIds: Set<String> = emptySet()
        var beforeFleetCount: Int = 0
        var damagedMemberId: String? = null
        var baseFlatOp: Float = 0f
        var basePercentOp: Float = 0f
        var hiddenFaction: FactionAPI? = null
        var beforeNpcFleetIds: Set<String> = emptySet()
    }

    @JvmStatic
    fun steps(): List<Step> {
        val st = RunState()
        val steps = ArrayList<Step>()

        // =====================================================================
        // Open Menu & Switch to Fleet Tab (Mode 2A: Ship Spawner & Derelicts)
        // =====================================================================
        steps += Step { c -> UiDriver.openMenu(c) }
        steps += Step { c ->
            UiDriver.selectTab(CommandDeckTab.FLEET)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Ship Spawner & Derelicts", exact = true), "Fleet opens in Ship Spawner & Derelicts mode")
            c.expect(UiDriver.findCheckboxes("Player Fleet", exact = true).size == 2, "Mode 2A shows both Spawn and Batch Player Fleet chips")
            c.expect(UiDriver.findCheckboxes("Storage", exact = true).size == 2, "Mode 2A shows both Spawn and Batch Storage chips")
            c.expect(!UiDriver.isButtonEnabled("X", exact = true), "hull search clear X is disabled when query is empty")
            st.nonHiddenHullCount = readAllChipCount()
            c.expect(st.nonHiddenHullCount > 20, "hull table starts populated (${st.nonHiddenHullCount} non-hidden hulls)")

            // Search "paragon" in hull search TextField
            UiDriver.setTextField("Search hull name, ID, class...", "paragon")
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.findRow("Paragon") != null, "searching 'paragon' displays Paragon hull row")
            c.expect(UiDriver.isButtonEnabled("X", exact = true), "hull search clear X enables when text is entered")
            UiDriver.clickButton("X", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Search hull name, ID, class..."), "", "clear X empties hull search TextField")
            c.expect(!UiDriver.isButtonEnabled("X", exact = true), "clear X disables after clearing hull search")
            c.eq(readAllChipCount(), st.nonHiddenHullCount, "clearing search restores full non-hidden hull count")

            // Prepare station hull lookup for Show Hidden + Spawn Derelict station guard checks
            st.stationSpec = findUnambiguousStationSpec()
            val station = st.stationSpec
            c.expect(station != null, "vanilla/modset has a station hull spec for hidden & derelict guard test")
            if (station != null) {
                UiDriver.setTextField("Search hull name, ID, class...", station.hullId)
            }
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasText("No matching ship hulls."), "station hull is hidden while Show Hidden is OFF")
            UiDriver.toggleCheckbox("Show Hidden", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val station = requireNotNull(st.stationSpec)
            c.expect(UiDriver.isChecked("Show Hidden", exact = true), "Show Hidden checkbox toggles ON")
            c.expect(UiDriver.findRow(station.hullName) != null, "station hull '${station.hullName}' appears when Show Hidden is ON")
            // Select station hull row and verify Spawn Derelict is disabled with red guard text
            UiDriver.clickTableRow(station.hullName, index = 0)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.isButtonEnabled("Spawn Derelict", exact = true), "Spawn Derelict button is disabled for station hull")
            c.expect(
                UiDriver.hasText("Stations and fighters cannot be derelicts"),
                "Spawn Derelict shows red guard text for station hull"
            )
            // Clear search while Show Hidden is ON to verify total hull count increased
            UiDriver.clickButton("X", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val hiddenCount = readAllChipCount()
            c.expect(
                hiddenCount > st.nonHiddenHullCount,
                "Show Hidden ON increases total hull count ($hiddenCount > ${st.nonHiddenHullCount})"
            )
            UiDriver.toggleCheckbox("Show Hidden", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.isChecked("Show Hidden", exact = true), "Show Hidden checkbox toggles back OFF")
            c.eq(readAllChipCount(), st.nonHiddenHullCount, "Show Hidden OFF restores original hull count")
        }

        // Click ALL 5 hull size filter chips
        for (sizeChip in listOf("Frigate", "Destroyer", "Cruiser", "Capital")) {
            steps += Step { c ->
                UiDriver.clickChip("$sizeChip (", exact = false)
                c.frames(3)
            }
            steps += Step { c ->
                c.expect(UiDriver.isChecked("$sizeChip (", exact = false), "hull size chip '$sizeChip' activates")
                c.expect(!UiDriver.hasText("No matching ship hulls."), "hull size chip '$sizeChip' shows matching ships")
            }
        }
        steps += Step { c ->
            UiDriver.clickChip("All (", exact = false)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("All (", exact = false), "hull size chip 'All' reactivates cleanly")
        }

        // Click ALL 5 design filter chips
        for (designChip in listOf("Low Tech", "Midline", "High Tech", "Other")) {
            steps += Step { c ->
                UiDriver.toggleCheckbox(designChip, exact = true)
                c.frames(3)
            }
            steps += Step { c ->
                c.expect(UiDriver.isChecked(designChip, exact = true), "design chip '$designChip' activates")
                c.expect(!UiDriver.hasText("No matching ship hulls."), "design chip '$designChip' filters table cleanly")
            }
        }
        steps += Step { c ->
            UiDriver.toggleCheckbox("All", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("All", exact = true), "design chip 'All' reactivates cleanly")
        }

        // Search "afflictor", select row, test Empty Hull & Fitted Variant modes
        steps += Step { c ->
            UiDriver.setTextField("Search hull name, ID, class...", "afflictor")
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.findRow("Afflictor") != null, "searching 'afflictor' shows Afflictor row")
            UiDriver.clickTableRow("Afflictor", index = 0)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasText("afflictor"), "selecting Afflictor updates right detail header")
            c.expect(UiDriver.isChecked("Empty Hull", exact = true), "Empty Hull mode starts selected")
            c.expect(UiDriver.hasText("Empty hull variant:"), "Empty Hull mode displays empty variant line")

            // Vanilla tooltip factories (ship + cargo stack) and Mode 2A "Open in Codex" button
            c.expect(
                VanillaTooltips.hasShipTooltipFactory,
                "VanillaTooltips resolves vanilla StandardTooltipV2 ship tooltip factory"
            )
            c.expect(
                VanillaTooltips.hasCargoStackTooltipFactory,
                "VanillaTooltips resolves vanilla CargoDataGridView cargo stack tooltip factory"
            )
            c.expect(
                UiDriver.findButton("Open in Codex", exact = true) != null,
                "Mode 2A displays 'Open in Codex' button in selected ship header"
            )
            c.expect(
                UiDriver.isButtonEnabled("Open in Codex", exact = true),
                "Mode 2A 'Open in Codex' button is enabled"
            )
            c.expect(!CodexHelper.isCodexShowing(), "Codex is not showing before Mode 2A 'Open in Codex' click")
            UiDriver.clickButton("Open in Codex", exact = true)
            c.frames(10)
        }
        steps += Step { c ->
            c.expect(CodexHelper.isCodexShowing(), "clicking Mode 2A 'Open in Codex' opens vanilla Codex")
            dismissOpenCodex(c)
        }
        steps += Step { c ->
            c.expect(!CodexHelper.isCodexShowing(), "dismissing Mode 2A Codex clears CodexHelper.isCodexShowing()")
            c.expect(CommandDeckController.isOpen(), "dismissing Mode 2A Codex keeps CommandDeckController open")
            c.expect(UiDriver.isMenuOpen(), "dismissing Mode 2A Codex keeps Command Deck mounted on screenPanel")
            c.expect(
                UiDriver.isChecked("Ship Spawner & Derelicts", exact = true),
                "dismissing Mode 2A Codex preserves Ship Spawner & Derelicts sub-mode"
            )
            UiDriver.clickSubMode("Fitted Variant", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Fitted Variant", exact = true), "Fitted Variant mode activates")
            c.expect(!UiDriver.isChecked("Empty Hull", exact = true), "Empty Hull mode deactivates when Fitted Variant is active")

            val fittedVariant = findVisibleFittedVariant("afflictor")
            st.afflictorVariantId = fittedVariant
            c.expect(fittedVariant != null, "Afflictor has a visible fitted variant with weapons ($fittedVariant)")
            if (fittedVariant != null) {
                UiDriver.clickTableRow(fittedVariant, index = 0)
            }
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            st.beforeFleetMemberIds = fleet.fleetData.membersListCopy.map { it.id }.toSet()
            c.expect(UiDriver.isChecked("Player Fleet", exact = true, index = 0), "Spawn destination starts on Player Fleet")
            c.expect(!UiDriver.isChecked("Mothballed", exact = true), "Mothballed starts unchecked")
            UiDriver.clickButton("Add Ship", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val added = fleet.fleetData.membersListCopy.filter { it.id !in st.beforeFleetMemberIds }
            c.eq(added.size, 1, "Add Ship (Fitted Variant) spawns 1 ship into Player Fleet")
            val ship = added.firstOrNull()
            c.expect(ship != null && ship.hullId == "afflictor", "spawned fitted ship has hullId 'afflictor'")
            if (ship != null) {
                c.expect(
                    ship.variant.fittedWeaponSlots.isNotEmpty(),
                    "fitted variant Afflictor spawns with fitted weapons (${ship.variant.fittedWeaponSlots.size} slots)"
                )
                c.near(ship.status.hullFraction, 1.0f, 0.001f, "unmothballed Add Ship spawns at 100% hull")
                c.expect(
                    ship.repairTracker.maxCR >= 0.7f,
                    "unmothballed Add Ship has maxCR >= 0.7 (got ${ship.repairTracker.maxCR})"
                )
                c.near(ship.repairTracker.cr, ship.repairTracker.maxCR, 0.001f, "unmothballed Add Ship spawns at max CR")
                c.expect(!ship.isMothballed, "unmothballed Add Ship is not mothballed")
            }

            // Switch back to Empty Hull mode
            UiDriver.clickSubMode("Empty Hull", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Empty Hull", exact = true), "Empty Hull mode re-selects cleanly")
            c.expect(UiDriver.hasText("Empty hull variant:"), "Empty Hull info returns after switching back")

            // Test Ship Qty NumberField: starts at 1 (- disabled, + enabled), step, Shift+scroll (+5), submit "3"
            c.eq(UiDriver.getTextFieldValue("Ship Qty"), "1", "Ship Qty NumberField starts at '1'")
            c.expect(!UiDriver.isNumberFieldStepEnabled("Ship Qty", positive = false), "Ship Qty '-' is disabled at min=1")
            c.expect(UiDriver.isNumberFieldStepEnabled("Ship Qty", positive = true), "Ship Qty '+' is enabled at 1")
            UiDriver.stepNumberField("Ship Qty", positive = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Ship Qty"), "2", "Ship Qty '+' increments to '2'")
            c.expect(UiDriver.isNumberFieldStepEnabled("Ship Qty", positive = false), "Ship Qty '-' enables at 2")
            UiDriver.scrollNumberField("Ship Qty", notches = 1, shift = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Ship Qty"), "7", "Ship Qty Shift+scroll increments by bigStep 5 to '7'")
            UiDriver.stepNumberField("Ship Qty", positive = false)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Ship Qty"), "6", "Ship Qty '-' decrements to '6'")
            UiDriver.submitNumberField("Ship Qty", "1")
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Ship Qty"), "1", "Ship Qty Enter submit '1' sets value to '1'")
            c.expect(!UiDriver.isNumberFieldStepEnabled("Ship Qty", positive = false), "Ship Qty '-' disables again at min=1")

            // Test Add Ship to Player Fleet with Mothballed checked
            UiDriver.toggleCheckbox("Mothballed", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Mothballed", exact = true), "Mothballed checkbox toggles ON")
            st.beforeFleetMemberIds = Global.getSector().playerFleet.fleetData.membersListCopy.map { it.id }.toSet()
            UiDriver.clickButton("Add Ship", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val added = Global.getSector().playerFleet.fleetData.membersListCopy.filter { it.id !in st.beforeFleetMemberIds }
            c.eq(added.size, 1, "Add Ship (Mothballed) spawns 1 ship into Player Fleet")
            val ship = added.firstOrNull()
            c.expect(ship != null && ship.isMothballed, "ship spawned with Mothballed checked has isMothballed == true")
            c.expect(ship != null && ship.variant.fittedWeaponSlots.isEmpty(), "Empty Hull mode spawns hull with no fitted weapons")

            // Uncheck Mothballed, switch Spawn Destination (index 0) to Storage, submit Qty 3, and Add Ship
            UiDriver.toggleCheckbox("Mothballed", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.toggleCheckbox("Storage", exact = true, index = 0)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.submitNumberField("Ship Qty", "3")
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Ship Qty"), "3", "Ship Qty Enter submit '3' sets value to '3'")
            c.expect(!UiDriver.isChecked("Mothballed", exact = true), "Mothballed checkbox toggles OFF")
            c.expect(UiDriver.isChecked("Storage", exact = true, index = 0), "Spawn destination switches to Storage")
            st.beforeStorageShipIds = currentStorageShipIds()
            st.beforeFleetCount = Global.getSector().playerFleet.fleetData.membersListCopy.size
            UiDriver.clickButton("Add Ship", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val newStorageShips = currentStorageShips().filter { it.id !in st.beforeStorageShipIds }
            c.eq(newStorageShips.size, 3, "Add Ship (Qty 3 -> Storage) delivers 3 ships into remote storage mothballedShips")
            c.expect(newStorageShips.all { it.hullId == "afflictor" && it.isMothballed }, "storage-delivered ships are mothballed Afflictors")
            c.eq(
                Global.getSector().playerFleet.fleetData.membersListCopy.size,
                st.beforeFleetCount,
                "Add Ship targeting Storage does not add ships to Player Fleet"
            )
            // Remove the 3 test Afflictors from Storage so the dedicated vault stays clean across groups
            val storageShipsData = currentStorageMarket()?.getSubmarket(Submarkets.SUBMARKET_STORAGE)?.cargoNullOk?.mothballedShips
            if (storageShipsData != null) {
                for (m in newStorageShips) {
                    storageShipsData.removeFleetMember(m)
                }
            }

            // Reset Qty to 1 and Spawn Destination back to Player Fleet
            UiDriver.submitNumberField("Ship Qty", "1")
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.toggleCheckbox("Player Fleet", exact = true, index = 0)
            c.frames(3)
        }

        // Test Spawn Derelict: click ALL 5 ShipCondition chips and spawn a derelict
        for (cond in listOf("Pristine", "Good", "Average", "Battered", "Wrecked")) {
            steps += Step { c ->
                UiDriver.toggleCheckbox(cond, exact = true)
                c.frames(3)
            }
            steps += Step { c ->
                c.expect(UiDriver.isChecked(cond, exact = true), "derelict condition chip '$cond' activates")
            }
        }
        steps += Step { c ->
            UiDriver.toggleCheckbox("Good", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isButtonEnabled("Spawn Derelict", exact = true), "Spawn Derelict is enabled for normal ship hull")
            val loc = Global.getSector().playerFleet.containingLocation
            st.beforeWreckIds = loc.customEntities.map { it.id }.toSet()
            UiDriver.clickButton("Spawn Derelict", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val loc = Global.getSector().playerFleet.containingLocation
            val spawnedWrecks = loc.customEntities.filter { it.id !in st.beforeWreckIds }
            c.eq(spawnedWrecks.size, 1, "Spawn Derelict spawns 1 new custom entity in player location")
            val wreck = spawnedWrecks.firstOrNull()
            c.expect(wreck != null && wreck.customEntityType == Entities.WRECK, "spawned derelict has entity type WRECK")
            c.expect(
                wreck != null && wreck.customPlugin is DerelictShipEntityPlugin,
                "spawned derelict uses DerelictShipEntityPlugin"
            )
            c.expect(wreck != null && wreck.isDiscoverable, "spawned derelict is discoverable/salvageable")
            // Clean up test wreck entity
            if (wreck != null) {
                loc.removeEntity(wreck)
            }
        }

        // Test Batch Hull Stock (AllHulls): Player Fleet -> Confirm Dialog -> Cancel, then Storage -> Stock
        steps += Step { c ->
            UiDriver.toggleCheckbox("Player Fleet", exact = true, index = 1)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Player Fleet", exact = true, index = 1), "Batch destination switches to Player Fleet")
            c.expect(
                UiDriver.findButton("Stock All Hulls -> Player Fleet", exact = true) != null,
                "Batch stock button updates label for Player Fleet"
            )
            st.beforeFleetCount = Global.getSector().playerFleet.fleetData.membersListCopy.size
            UiDriver.clickButton("Stock All Hulls -> Player Fleet", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "Stock All Hulls -> Player Fleet opens confirmation Dialog")
            UiDriver.cancelDialog()
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "Cancel closes Batch Hull Stock confirmation Dialog")
            c.eq(
                Global.getSector().playerFleet.fleetData.membersListCopy.size,
                st.beforeFleetCount,
                "Canceling Batch Hull Stock adds zero hulls to Player Fleet"
            )

            // Switch batch destination back to Storage and run Stock All Hulls -> Storage
            UiDriver.toggleCheckbox("Storage", exact = true, index = 1)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Storage", exact = true, index = 1), "Batch destination switches to Storage")
            st.beforeStorageShipIds = currentStorageShipIds()
            UiDriver.clickButton("Stock All Hulls -> Storage", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "Stock All Hulls -> Storage executes without confirmation dialog")
            val addedStorageShips = currentStorageShips().filter { it.id !in st.beforeStorageShipIds }
            c.expect(
                addedStorageShips.size > 30,
                "Stock All Hulls -> Storage dramatically increases storage mothballedShips (+${addedStorageShips.size})"
            )
            // Clean up all ships we added to remote storage during Mode 2A so c.reload() stays fast and isolated
            val storageShipsData = currentStorageMarket()?.getSubmarket(Submarkets.SUBMARKET_STORAGE)?.cargoNullOk?.mothballedShips
            if (storageShipsData != null) {
                for (m in addedStorageShips) {
                    storageShipsData.removeFleetMember(m)
                }
            }
            // Clear Afflictor search filter cleanly
            if (UiDriver.isButtonEnabled("X", exact = true)) {
                UiDriver.clickButton("X", exact = true)
            }
            c.frames(3)
        }

        // =====================================================================
        // Mode 2B: Maintenance & OP Bonus
        // =====================================================================
        steps += Step { c ->
            // Ensure exactly 1 operational ship is damaged (50% hull, 20% CR) before opening Mode 2B
            val members = Global.getSector().playerFleet.fleetData.membersListCopy
            for (m in members) {
                m.status.repairFully()
                if (!m.isMothballed) {
                    m.repairTracker.cr = m.repairTracker.maxCR
                }
            }
            val operational = members.filter { !it.isMothballed }
            val victim = operational.firstOrNull { it.repairTracker.maxCR >= 0.5f } ?: operational.first()
            victim.status.hullFraction = 0.5f
            victim.repairTracker.cr = 0.2f
            victim.setStatUpdateNeeded(true)
            victim.updateStats()
            st.damagedMemberId = victim.id

            UiDriver.clickSubMode("Maintenance & OP Bonus", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Maintenance & OP Bonus", exact = true), "switches to Maintenance & OP Bonus mode")
            c.expect(UiDriver.hasText("Damaged: 1"), "Maintenance mode displays 'Damaged: 1'")
            c.expect(UiDriver.hasText("Sub-Max CR: 1"), "Maintenance mode displays 'Sub-Max CR: 1'")
            UiDriver.clickButton("Repair All & Max CR", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val victim = Global.getSector().playerFleet.fleetData.membersListCopy.firstOrNull { it.id == st.damagedMemberId }
            c.expect(victim != null, "damaged ship still exists in player fleet after repair")
            if (victim != null) {
                c.near(victim.status.hullFraction, 1.0f, 0.001f, "Repair All restores ship hullFraction to 1.0")
                c.near(victim.repairTracker.cr, victim.repairTracker.maxCR, 0.001f, "Repair All restores ship CR to maxCR")
            }
            c.expect(UiDriver.hasText("Damaged: 0"), "Repair All updates readout to 'Damaged: 0'")
            c.expect(UiDriver.hasText("Sub-Max CR: 0"), "Repair All updates readout to 'Sub-Max CR: 0'")

            // Mode 2B Fleet Roster trailing "Codex" button opens Codex for the live fleet member
            c.expect(
                UiDriver.findButton("Codex", exact = true) != null,
                "Mode 2B Fleet Roster displays trailing 'Codex' button"
            )
            c.expect(
                UiDriver.isButtonEnabled("Codex", exact = true, index = 0),
                "Mode 2B Fleet Roster 'Codex' button is enabled"
            )
            c.expect(!CodexHelper.isCodexShowing(), "Codex is not showing before Mode 2B 'Codex' click")
            UiDriver.clickButton("Codex", exact = true, index = 0)
            c.frames(10)
        }
        steps += Step { c ->
            c.expect(CodexHelper.isCodexShowing(), "clicking Mode 2B 'Codex' opens vanilla Codex")
            dismissOpenCodex(c)
        }
        steps += Step { c ->
            c.expect(!CodexHelper.isCodexShowing(), "dismissing Mode 2B Codex clears CodexHelper.isCodexShowing()")
            c.expect(CommandDeckController.isOpen(), "dismissing Mode 2B Codex keeps CommandDeckController open")
            c.expect(UiDriver.isMenuOpen(), "dismissing Mode 2B Codex keeps Command Deck mounted on screenPanel")
            c.expect(
                UiDriver.isChecked("Maintenance & OP Bonus", exact = true),
                "dismissing Mode 2B Codex preserves Maintenance & OP Bonus sub-mode"
            )

            // Clear any pre-existing OP bonus if present, then capture baseline
            if (UiDriver.isButtonEnabled("Clear OP Bonus", exact = true)) {
                UiDriver.clickButton("Clear OP Bonus", exact = true)
                c.frames(3)
            }
        }
        steps += Step { c ->
            val op = Global.getSector().playerPerson.stats.shipOrdnancePointBonus
            st.baseFlatOp = op.getFlatBonus()
            st.basePercentOp = op.getPercentMod()
            c.expect(UiDriver.hasText("Fleet-Wide OP Bonus"), "Mode 2B displays 'Fleet-Wide OP Bonus' section heading")
            c.expect(!UiDriver.isButtonEnabled("Clear OP Bonus", exact = true), "Clear OP Bonus is disabled at 0 flat and 0% percent")
            c.expect(!UiDriver.isButtonEnabled("Reset Flat", exact = true), "Reset Flat is disabled at 0 flat OP")
            c.expect(!UiDriver.isButtonEnabled("Reset %", exact = true), "Reset % is disabled at 0% percent OP")
            c.eq(UiDriver.getTextFieldValue("Flat OP"), "+0 OP", "Flat OP NumberField starts formatted as '+0 OP'")
            c.eq(UiDriver.getTextFieldValue("Percent OP"), "+0%", "Percent OP NumberField starts formatted as '+0%'")

            // Flat OP NumberField: step +10, Shift+scroll +50, step -10, negative exact set -50, exact set 125
            UiDriver.stepNumberField("Flat OP", positive = true)
            c.frames(3)
        }
        steps += Step { c ->
            val sector = Global.getSector()
            val op = sector.playerPerson.stats.shipOrdnancePointBonus
            c.near(op.getFlatBonus(FleetActions.OP_BONUS_ID)?.value ?: 0f, 10f, 0.01f, "Flat OP '+' steps flatBonus to +10")
            c.near(op.getFlatBonus(), st.baseFlatOp + 10f, 0.01f, "shipOrdnancePointBonus.getFlatBonus() reflects +10")
            c.near((sector.persistentData[FleetActions.KEY_OP_FLAT] as? Number)?.toFloat() ?: 0f, 10f, 0.01f, "persistentData['cmddeck_op_flat'] == 10f")
            c.eq(UiDriver.getTextFieldValue("Flat OP"), "+10 OP", "Flat OP field displays '+10 OP'")
            c.expect(UiDriver.isButtonEnabled("Reset Flat", exact = true), "Reset Flat enables when flat OP != 0")
            c.expect(!UiDriver.isButtonEnabled("Reset %", exact = true), "Reset % stays disabled while percent OP == 0")

            UiDriver.scrollNumberField("Flat OP", notches = 1, shift = true)
            c.frames(3)
        }
        steps += Step { c ->
            val op = Global.getSector().playerPerson.stats.shipOrdnancePointBonus
            c.near(op.getFlatBonus(FleetActions.OP_BONUS_ID)?.value ?: 0f, 60f, 0.01f, "Flat OP Shift+scroll adds bigStep 50 to +60")
            c.eq(UiDriver.getTextFieldValue("Flat OP"), "+60 OP", "Flat OP field displays '+60 OP'")
            UiDriver.stepNumberField("Flat OP", positive = false)
            c.frames(3)
        }
        steps += Step { c ->
            val op = Global.getSector().playerPerson.stats.shipOrdnancePointBonus
            c.near(op.getFlatBonus(FleetActions.OP_BONUS_ID)?.value ?: 0f, 50f, 0.01f, "Flat OP '-' steps down by 10 to +50")
            // Submit "-50": allowRelativeSign = false must set exact -50 (NOT 50 - 50 = 0)
            UiDriver.submitNumberField("Flat OP", "-50")
            c.frames(3)
        }
        steps += Step { c ->
            val sector = Global.getSector()
            val op = sector.playerPerson.stats.shipOrdnancePointBonus
            c.near(op.getFlatBonus(FleetActions.OP_BONUS_ID)?.value ?: 0f, -50f, 0.01f, "Flat OP submit '-50' sets exact -50 (allowRelativeSign=false)")
            c.near(op.getFlatBonus(), st.baseFlatOp - 50f, 0.01f, "shipOrdnancePointBonus.getFlatBonus() equals baseline - 50")
            c.near((sector.persistentData[FleetActions.KEY_OP_FLAT] as? Number)?.toFloat() ?: 0f, -50f, 0.01f, "persistentData['cmddeck_op_flat'] == -50f")
            c.eq(UiDriver.getTextFieldValue("Flat OP"), "-50 OP", "Flat OP field displays '-50 OP'")

            UiDriver.submitNumberField("Flat OP", "125")
            c.frames(3)
        }
        steps += Step { c ->
            val sector = Global.getSector()
            val op = sector.playerPerson.stats.shipOrdnancePointBonus
            c.near(op.getFlatBonus(FleetActions.OP_BONUS_ID)?.value ?: 0f, 125f, 0.01f, "Flat OP submit '125' sets exact +125")
            c.near(op.getFlatBonus(), st.baseFlatOp + 125f, 0.01f, "shipOrdnancePointBonus.getFlatBonus() equals baseline + 125")
            c.near((sector.persistentData[FleetActions.KEY_OP_FLAT] as? Number)?.toFloat() ?: 0f, 125f, 0.01f, "persistentData['cmddeck_op_flat'] == 125f")
            c.eq(UiDriver.getTextFieldValue("Flat OP"), "+125 OP", "Flat OP field displays '+125 OP'")

            // Percent OP NumberField: step +10%, Shift+scroll +25%, step -10%, negative exact set -20%, exact set 25%
            UiDriver.stepNumberField("Percent OP", positive = true)
            c.frames(3)
        }
        steps += Step { c ->
            val sector = Global.getSector()
            val op = sector.playerPerson.stats.shipOrdnancePointBonus
            c.near(op.getPercentBonus(FleetActions.OP_BONUS_ID)?.value ?: 0f, 10f, 0.01f, "Percent OP '+' steps percentBonus to +10%")
            c.near(op.getPercentMod(), st.basePercentOp + 10f, 0.01f, "shipOrdnancePointBonus.getPercentMod() reflects +10%")
            c.near((sector.persistentData[FleetActions.KEY_OP_PERCENT] as? Number)?.toFloat() ?: 0f, 10f, 0.01f, "persistentData['cmddeck_op_percent'] == 10f")
            c.eq(UiDriver.getTextFieldValue("Percent OP"), "+10%", "Percent OP field displays '+10%'")
            c.expect(UiDriver.isButtonEnabled("Reset %", exact = true), "Reset % enables when percent OP != 0")

            UiDriver.scrollNumberField("Percent OP", notches = 1, shift = true)
            c.frames(3)
        }
        steps += Step { c ->
            val op = Global.getSector().playerPerson.stats.shipOrdnancePointBonus
            c.near(op.getPercentBonus(FleetActions.OP_BONUS_ID)?.value ?: 0f, 35f, 0.01f, "Percent OP Shift+scroll adds bigStep 25 to +35%")
            c.eq(UiDriver.getTextFieldValue("Percent OP"), "+35%", "Percent OP field displays '+35%'")
            UiDriver.stepNumberField("Percent OP", positive = false)
            c.frames(3)
        }
        steps += Step { c ->
            val op = Global.getSector().playerPerson.stats.shipOrdnancePointBonus
            c.near(op.getPercentBonus(FleetActions.OP_BONUS_ID)?.value ?: 0f, 25f, 0.01f, "Percent OP '-' steps down by 10 to +25%")
            // Submit "-20": allowRelativeSign = false must set exact -20% (NOT 25 - 20 = 5%)
            UiDriver.submitNumberField("Percent OP", "-20")
            c.frames(3)
        }
        steps += Step { c ->
            val sector = Global.getSector()
            val op = sector.playerPerson.stats.shipOrdnancePointBonus
            c.near(op.getPercentBonus(FleetActions.OP_BONUS_ID)?.value ?: 0f, -20f, 0.01f, "Percent OP submit '-20' sets exact -20% (allowRelativeSign=false)")
            c.near(op.getPercentMod(), st.basePercentOp - 20f, 0.01f, "shipOrdnancePointBonus.getPercentMod() equals baseline - 20%")
            c.near((sector.persistentData[FleetActions.KEY_OP_PERCENT] as? Number)?.toFloat() ?: 0f, -20f, 0.01f, "persistentData['cmddeck_op_percent'] == -20f")
            c.eq(UiDriver.getTextFieldValue("Percent OP"), "-20%", "Percent OP field displays '-20%'")

            UiDriver.submitNumberField("Percent OP", "25")
            c.frames(3)
        }
        steps += Step { c ->
            val sector = Global.getSector()
            val op = sector.playerPerson.stats.shipOrdnancePointBonus
            c.near(op.getPercentBonus(FleetActions.OP_BONUS_ID)?.value ?: 0f, 25f, 0.01f, "Percent OP submit '25' sets exact +25%")
            c.near(op.getPercentMod(), st.basePercentOp + 25f, 0.01f, "shipOrdnancePointBonus.getPercentMod() equals baseline + 25%")
            c.near((sector.persistentData[FleetActions.KEY_OP_PERCENT] as? Number)?.toFloat() ?: 0f, 25f, 0.01f, "persistentData['cmddeck_op_percent'] == 25f")
            c.eq(UiDriver.getTextFieldValue("Percent OP"), "+25%", "Percent OP field displays '+25%'")

            // Test individual Reset Flat while BOTH Flat (+125) and Percent (+25%) are non-zero
            c.expect(UiDriver.isButtonEnabled("Reset Flat", exact = true), "Reset Flat enabled while both bonuses active")
            c.expect(UiDriver.isButtonEnabled("Reset %", exact = true), "Reset % enabled while both bonuses active")
            UiDriver.clickButton("Reset Flat", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val sector = Global.getSector()
            val op = sector.playerPerson.stats.shipOrdnancePointBonus
            c.expect(op.getFlatBonus(FleetActions.OP_BONUS_ID) == null, "Reset Flat clears only flat OP bonus")
            c.near(op.getFlatBonus(), st.baseFlatOp, 0.01f, "Reset Flat returns getFlatBonus() to baseline")
            c.expect(sector.persistentData[FleetActions.KEY_OP_FLAT] == null, "Reset Flat removes persistentData['cmddeck_op_flat']")
            c.eq(UiDriver.getTextFieldValue("Flat OP"), "+0 OP", "Reset Flat updates Flat OP field to '+0 OP'")
            c.expect(!UiDriver.isButtonEnabled("Reset Flat", exact = true), "Reset Flat disables after resetting flat OP")
            c.near(op.getPercentBonus(FleetActions.OP_BONUS_ID)?.value ?: 0f, 25f, 0.01f, "Reset Flat leaves +25% percent OP untouched")
            c.near((sector.persistentData[FleetActions.KEY_OP_PERCENT] as? Number)?.toFloat() ?: 0f, 25f, 0.01f, "Reset Flat preserves persistentData['cmddeck_op_percent']")
            c.expect(UiDriver.isButtonEnabled("Reset %", exact = true), "Reset % stays enabled after Reset Flat")
            c.expect(UiDriver.isButtonEnabled("Clear OP Bonus", exact = true), "Clear OP Bonus stays enabled while percent OP != 0")

            // Restore +125 Flat, then test individual Reset % while BOTH are non-zero
            UiDriver.submitNumberField("Flat OP", "125")
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickButton("Reset %", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val sector = Global.getSector()
            val op = sector.playerPerson.stats.shipOrdnancePointBonus
            c.expect(op.getPercentBonus(FleetActions.OP_BONUS_ID) == null, "Reset % clears only percent OP bonus")
            c.near(op.getPercentMod(), st.basePercentOp, 0.01f, "Reset % returns getPercentMod() to baseline")
            c.expect(sector.persistentData[FleetActions.KEY_OP_PERCENT] == null, "Reset % removes persistentData['cmddeck_op_percent']")
            c.eq(UiDriver.getTextFieldValue("Percent OP"), "+0%", "Reset % updates Percent OP field to '+0%'")
            c.expect(!UiDriver.isButtonEnabled("Reset %", exact = true), "Reset % disables after resetting percent OP")
            c.near(op.getFlatBonus(FleetActions.OP_BONUS_ID)?.value ?: 0f, 125f, 0.01f, "Reset % leaves +125 flat OP untouched")
            c.near((sector.persistentData[FleetActions.KEY_OP_FLAT] as? Number)?.toFloat() ?: 0f, 125f, 0.01f, "Reset % preserves persistentData['cmddeck_op_flat']")
            c.expect(UiDriver.isButtonEnabled("Reset Flat", exact = true), "Reset Flat stays enabled after Reset %")
            c.expect(UiDriver.isButtonEnabled("Clear OP Bonus", exact = true), "Clear OP Bonus stays enabled while flat OP != 0")

            // Restore +25% Percent so both +125 Flat and +25% Percent are tested across c.reload()
            UiDriver.submitNumberField("Percent OP", "25")
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasText("+125 OP flat"), "UI readout shows '+125 OP flat' before reload")
            c.expect(UiDriver.hasText("+25% percent"), "UI readout shows '+25% percent' before reload")
            c.expect(UiDriver.isButtonEnabled("Clear OP Bonus", exact = true), "Clear OP Bonus is enabled before reload")
            c.expect(UiDriver.isButtonEnabled("Reset Flat", exact = true), "Reset Flat is enabled before reload")
            c.expect(UiDriver.isButtonEnabled("Reset %", exact = true), "Reset % is enabled before reload")

            // Persist baseline stats across c.reload() and close menu cleanly before saving
            c.put("fleet_base_flat_op", st.baseFlatOp)
            c.put("fleet_base_pct_op", st.basePercentOp)
            UiDriver.closeMenu(c)
        }
        // Save & reload in-process to verify XStream persistence of OP bonus
        steps += Step { c -> c.reload() }
        steps += Step { c -> UiDriver.openMenu(c) }
        steps += Step { c ->
            UiDriver.selectTab(CommandDeckTab.FLEET)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickSubMode("Maintenance & OP Bonus", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val baseFlat = (c.get("fleet_base_flat_op") as? Number)?.toFloat() ?: 0f
            val basePct = (c.get("fleet_base_pct_op") as? Number)?.toFloat() ?: 0f
            val sector = Global.getSector()
            val op = sector.playerPerson.stats.shipOrdnancePointBonus
            c.near(op.getFlatBonus(FleetActions.OP_BONUS_ID)?.value ?: 0f, 125f, 0.01f, "Flat OP +125 survives c.reload()")
            c.near(op.getPercentBonus(FleetActions.OP_BONUS_ID)?.value ?: 0f, 25f, 0.01f, "Percent OP +25% survives c.reload()")
            c.near(op.getFlatBonus(), baseFlat + 125f, 0.01f, "shipOrdnancePointBonus.getFlatBonus() survives c.reload()")
            c.near(op.getPercentMod(), basePct + 25f, 0.01f, "shipOrdnancePointBonus.getPercentMod() survives c.reload()")
            c.near((sector.persistentData[FleetActions.KEY_OP_FLAT] as? Number)?.toFloat() ?: 0f, 125f, 0.01f, "persistentData['cmddeck_op_flat'] survives c.reload()")
            c.near((sector.persistentData[FleetActions.KEY_OP_PERCENT] as? Number)?.toFloat() ?: 0f, 25f, 0.01f, "persistentData['cmddeck_op_percent'] survives c.reload()")
            c.expect(UiDriver.hasText("+125 OP flat"), "UI displays '+125 OP flat' after c.reload()")
            c.expect(UiDriver.hasText("+25% percent"), "UI displays '+25% percent' after c.reload()")
            c.eq(UiDriver.getTextFieldValue("Flat OP"), "+125 OP", "Flat OP field displays '+125 OP' after c.reload()")
            c.eq(UiDriver.getTextFieldValue("Percent OP"), "+25%", "Percent OP field displays '+25%' after c.reload()")
            c.expect(UiDriver.isButtonEnabled("Clear OP Bonus", exact = true), "Clear OP Bonus stays enabled after c.reload()")
            c.expect(UiDriver.isButtonEnabled("Reset Flat", exact = true), "Reset Flat stays enabled after c.reload()")
            c.expect(UiDriver.isButtonEnabled("Reset %", exact = true), "Reset % stays enabled after c.reload()")

            // Click Clear OP Bonus and verify reset + disabled state
            UiDriver.clickButton("Clear OP Bonus", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val baseFlat = (c.get("fleet_base_flat_op") as? Number)?.toFloat() ?: 0f
            val basePct = (c.get("fleet_base_pct_op") as? Number)?.toFloat() ?: 0f
            val sector = Global.getSector()
            val op = sector.playerPerson.stats.shipOrdnancePointBonus
            c.expect(op.getFlatBonus(FleetActions.OP_BONUS_ID) == null, "Clear OP Bonus removes cmddeck_op_bonus flat mod")
            c.expect(op.getPercentBonus(FleetActions.OP_BONUS_ID) == null, "Clear OP Bonus removes cmddeck_op_bonus percent mod")
            c.expect(sector.persistentData[FleetActions.KEY_OP_FLAT] == null, "Clear OP Bonus clears persistentData['cmddeck_op_flat']")
            c.expect(sector.persistentData[FleetActions.KEY_OP_PERCENT] == null, "Clear OP Bonus clears persistentData['cmddeck_op_percent']")
            c.near(op.getFlatBonus(), baseFlat, 0.01f, "getFlatBonus() returns to baseline after Clear OP Bonus")
            c.near(op.getPercentMod(), basePct, 0.01f, "getPercentMod() returns to baseline after Clear OP Bonus")
            c.expect(UiDriver.hasText("+0 OP flat"), "UI displays '+0 OP flat' after Clear")
            c.expect(UiDriver.hasText("+0% percent"), "UI displays '+0% percent' after Clear")
            c.expect(!UiDriver.isButtonEnabled("Clear OP Bonus", exact = true), "Clear OP Bonus disables after clearing")
            c.expect(!UiDriver.isButtonEnabled("Reset Flat", exact = true), "Reset Flat disables after Clear OP Bonus")
            c.expect(!UiDriver.isButtonEnabled("Reset %", exact = true), "Reset % disables after Clear OP Bonus")

            // Test Destroy Entire Fleet confirmation Dialog -> Cancel (fleet intact!)
            st.beforeFleetCount = Global.getSector().playerFleet.fleetData.membersListCopy.size
            c.expect(st.beforeFleetCount > 0, "Player fleet is non-empty before Destroy Entire Fleet Cancel test")
            UiDriver.clickButton("Destroy Entire Fleet", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "Destroy Entire Fleet opens confirmation Dialog")
            UiDriver.cancelDialog()
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "Cancel closes Destroy Entire Fleet Dialog")
            c.eq(
                Global.getSector().playerFleet.fleetData.membersListCopy.size,
                st.beforeFleetCount,
                "Canceling Destroy Entire Fleet leaves fleet completely intact"
            )
        }

        // =====================================================================
        // Mode 2C: Spawn NPC Fleet
        // =====================================================================
        steps += Step { c ->
            UiDriver.clickSubMode("Spawn NPC Fleet", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Spawn NPC Fleet", exact = true), "switches to Spawn NPC Fleet mode")

            // Test Hidden factions checkbox + faction search TextField
            st.hiddenFaction = findUnambiguousHiddenFaction()
            val hidden = st.hiddenFaction
            c.expect(hidden != null, "sector has a hidden faction for Spawn NPC Fleet filter test")
            if (hidden != null) {
                UiDriver.setTextField("Search faction name or ID...", hidden.id)
            }
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasText("No matching factions."), "hidden faction is excluded while Hidden checkbox is OFF")
            UiDriver.toggleCheckbox("Hidden", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val hidden = requireNotNull(st.hiddenFaction)
            c.expect(UiDriver.isChecked("Hidden", exact = true), "Hidden factions checkbox toggles ON")
            c.expect(UiDriver.findRow(hidden.id) != null, "hidden faction '${hidden.id}' appears when Hidden is ON")
            UiDriver.clickButton("X", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.toggleCheckbox("Hidden", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.isChecked("Hidden", exact = true), "Hidden factions checkbox toggles OFF")
            // Search and select Hegemony, then search and select Pirates
            UiDriver.setTextField("Search faction name or ID...", "hegemony")
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.findRow("Hegemony") != null, "faction search 'hegemony' finds Hegemony row")
            UiDriver.clickTableRow("Hegemony", index = 0)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickButton("X", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.setTextField("Search faction name or ID...", "pirates")
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasText("Hegemony"), "right faction heading retains selected 'Hegemony' while searching 'pirates'")
            c.expect(UiDriver.findRow("Pirates") != null, "faction search 'pirates' finds Pirates row")
            UiDriver.clickTableRow("Pirates", index = 0)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickButton("X", exact = true)
            c.frames(3)
        }

        // Hybrid Combat FP Slider <-> Fleet FP NumberField bidirectional sync + >500 FP advisory
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Fleet FP"), "100", "Fleet FP NumberField starts synced at '100'")
            UiDriver.setSlider("Combat Fleet Points", 320f)
            c.frames(3)
        }
        steps += Step { c ->
            c.near(UiDriver.getSliderValue("Combat Fleet Points"), 320f, 2f, "Combat FP slider drives to 320 FP")
            c.expect(UiDriver.hasText("Combat Fleet Points: 320 FP"), "Combat FP slider label displays 320 FP")
            c.eq(UiDriver.getTextFieldValue("Fleet FP"), "320", "dragging Combat FP slider syncs Fleet FP NumberField to '320'")
            c.expect(!UiDriver.hasText("High FP fleets may reduce frame rate"), "320 FP does not show >500 FP advisory")

            // Step Fleet FP NumberField by +25 -> 345
            UiDriver.stepNumberField("Fleet FP", positive = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Fleet FP"), "345", "Fleet FP '+' steps by 25 to '345'")
            c.near(UiDriver.getSliderValue("Combat Fleet Points"), 345f, 10f, "Fleet FP step syncs Combat FP slider")
            UiDriver.stepNumberField("Fleet FP", positive = false)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Fleet FP"), "320", "Fleet FP '-' steps back by 25 to '320'")
            // Shift+scroll (+100 bigStep) twice: 320 -> 420 -> 520 (crossing >500 FP advisory boundary)
            UiDriver.scrollNumberField("Fleet FP", notches = 1, shift = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Fleet FP"), "420", "Fleet FP Shift+scroll adds bigStep 100 to '420'")
            c.near(UiDriver.getSliderValue("Combat Fleet Points"), 420f, 2f, "Fleet FP Shift+scroll syncs Combat FP slider to 420")
            c.expect(!UiDriver.hasText("High FP fleets may reduce frame rate"), "420 FP does not show >500 FP advisory")
            UiDriver.scrollNumberField("Fleet FP", notches = 1, shift = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Fleet FP"), "520", "second Shift+scroll brings Fleet FP to '520'")
            c.near(UiDriver.getSliderValue("Combat Fleet Points"), 520f, 2f, "Combat FP slider syncs to 520")
            c.expect(UiDriver.hasText("High FP fleets may reduce frame rate"), "520 FP shows >500 FP high FP advisory")

            // Submit > 1000 FP via NumberField ("1500") -> field shows "1,500", slider clamps to 1000, advisory stays visible
            UiDriver.submitNumberField("Fleet FP", "1500")
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Fleet FP"), "1,500", "Fleet FP submit '1500' allows > 1000 FP formatted as '1,500'")
            c.near(UiDriver.getSliderValue("Combat Fleet Points"), 1000f, 1f, "Combat FP slider clamps to 1000 when Fleet FP is 1,500")
            c.expect(UiDriver.hasText("Combat Fleet Points: 1,500 FP"), "Combat FP slider label displays actual '1,500 FP' when > 1000")
            c.expect(UiDriver.hasText("High FP fleets may reduce frame rate"), "1,500 FP shows >500 FP high FP advisory")

            // Submit 80 FP for clean light spawn test
            UiDriver.submitNumberField("Fleet FP", "80")
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Fleet FP"), "80", "Fleet FP submit '80' updates field to '80'")
            c.near(UiDriver.getSliderValue("Combat Fleet Points"), 80f, 1f, "Fleet FP submit '80' syncs slider to 80 FP")
            c.expect(!UiDriver.hasText("High FP fleets may reduce frame rate"), "80 FP hides high FP advisory")
        }

        // Click ALL 6 Fleet Type chips
        for (fleetTypeLabel in listOf("Patrol Small", "Patrol Medium", "Patrol Large", "Task Force", "Mercenary", "Trade")) {
            steps += Step { c ->
                UiDriver.toggleCheckbox(fleetTypeLabel, exact = true)
                c.frames(3)
            }
            steps += Step { c ->
                c.expect(UiDriver.isChecked(fleetTypeLabel, exact = true), "Fleet Type chip '$fleetTypeLabel' activates")
            }
        }
        steps += Step { c ->
            UiDriver.toggleCheckbox("Patrol Medium", exact = true)
            c.frames(3)
        }

        // Toggle Use Doctrine Default OFF -> drive Quality Slider -> toggle ON
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Use Doctrine Default", exact = true), "Use Doctrine Default starts checked")
            c.expect(
                UiDriver.findSlider("Quality Override") == null && UiDriver.hasText("Quality: Doctrine Default"),
                "Quality renders read-only Doctrine Default bar while Doctrine Default is ON"
            )
            UiDriver.toggleCheckbox("Use Doctrine Default", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.isChecked("Use Doctrine Default", exact = true), "Use Doctrine Default toggles OFF")
            c.expect(UiDriver.isSliderEnabled("Quality Override"), "Quality Override slider enables when Doctrine Default is OFF")
            UiDriver.setSlider("Quality Override", 125f)
            c.frames(3)
        }
        steps += Step { c ->
            c.near(UiDriver.getSliderValue("Quality Override"), 125f, 2f, "Quality Override slider drives to 125%")
            c.expect(UiDriver.hasText("Quality Override: 125%"), "Quality Override label displays 125%")
            UiDriver.toggleCheckbox("Use Doctrine Default", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Use Doctrine Default", exact = true), "Use Doctrine Default toggles back ON")
            c.expect(
                UiDriver.findSlider("Quality Override") == null &&
                    UiDriver.hasText("Quality: Doctrine Default") &&
                    !UiDriver.hasText("Quality: Doctrine Default ("),
                "Quality switches back to read-only Doctrine Default bar without stale manual percentage"
            )

            // Enter custom fleet name "QA Test Armada"
            UiDriver.setTextField("Optional custom fleet name", "QA Test Armada")
            c.frames(3)
        }

        // Click ALL 3 AI Assignment chips
        for (aiLabel in listOf("Orbit Here", "Patrol System", "Passive")) {
            steps += Step { c ->
                UiDriver.toggleCheckbox(aiLabel, exact = true)
                c.frames(3)
            }
            steps += Step { c ->
                c.expect(UiDriver.isChecked(aiLabel, exact = true), "AI Assignment chip '$aiLabel' activates")
            }
        }
        steps += Step { c ->
            UiDriver.toggleCheckbox("Orbit Here", exact = true)
            c.frames(3)
        }

        // Click Spawn Fleet Near Player and verify spawned fleet
        steps += Step { c ->
            c.expect(UiDriver.isButtonEnabled("Spawn Fleet Near Player", exact = true), "Spawn Fleet Near Player is enabled")
            val loc = Global.getSector().playerFleet.containingLocation
            st.beforeNpcFleetIds = loc.fleets.map { it.id }.toSet()
            UiDriver.clickButton("Spawn Fleet Near Player", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val loc = Global.getSector().playerFleet.containingLocation
            val spawned = loc.fleets.firstOrNull { it.id !in st.beforeNpcFleetIds }
            c.expect(spawned != null, "Spawn Fleet Near Player spawns a new fleet in current location")
            if (spawned != null) {
                c.eq(spawned.name, "QA Test Armada", "spawned NPC fleet carries custom name 'QA Test Armada'")
                c.eq(spawned.faction.id, Factions.PIRATES, "spawned NPC fleet belongs to selected faction (pirates)")
                val members = spawned.fleetData.membersListCopy
                c.expect(members.isNotEmpty(), "spawned NPC fleet contains ships (${members.size} ships)")
                c.expect(
                    members.all { it.repairTracker.cr >= it.repairTracker.maxCR - 0.01f },
                    "spawned NPC fleet ships all start at full CR"
                )
                // Clean up test pirate fleet so it cannot interfere with later groups
                spawned.despawn()
            }
        }

        // =====================================================================
        // FINAL CHECK: Destroy Entire Fleet (Confirm -> 0 ships -> Restore flagship)
        // =====================================================================
        steps += Step { c ->
            UiDriver.clickSubMode("Maintenance & OP Bonus", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(
                Global.getSector().playerFleet.fleetData.membersListCopy.isNotEmpty(),
                "Player fleet has ships before Destroy Entire Fleet Confirm"
            )
            c.expect(UiDriver.isButtonEnabled("Destroy Entire Fleet", exact = true), "Destroy Entire Fleet is enabled before Confirm")
            UiDriver.clickButton("Destroy Entire Fleet", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            st.beforeFleetMemberIds = Global.getSector().playerFleet.fleetData.membersListCopy.map { it.id }.toSet()
            c.expect(UiDriver.hasVisibleDialog(), "Destroy Entire Fleet Confirm step opens Dialog")
            UiDriver.confirmDialog("Destroy")
            c.eq(
                Global.getSector().playerFleet.fleetData.membersListCopy.size,
                0,
                "Confirming Destroy Entire Fleet drops player fleet count to 0 immediately"
            )
            c.frames(5)
        }
        steps += Step { c ->
            val afterMembers = Global.getSector().playerFleet.fleetData.membersListCopy
            c.expect(
                afterMembers.none { it.id in st.beforeFleetMemberIds },
                "all pre-destruction fleet ships remain destroyed after 5 frames"
            )
            c.expect(UiDriver.hasText("Your fleet has no ships."), "Fleet roster shows empty state after fleet destruction")
            c.expect(!UiDriver.isButtonEnabled("Destroy Entire Fleet", exact = true), "Destroy Entire Fleet disables when fleet has 0 ships")
            c.expect(UiDriver.hasText("Fleet has no ships"), "Destroy Entire Fleet shows guard reason at 0 ships")

            // Restore 1 clean operational ship via Mode 2A UI so any subsequent group in the same shard has a live fleet
            UiDriver.clickSubMode("Ship Spawner & Derelicts", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.setTextField("Search hull name, ID, class...", "wolf")
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickTableRow("Wolf", index = 0)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickSubMode("Fitted Variant", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.toggleCheckbox("Player Fleet", exact = true, index = 0)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickButton("Add Ship", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(
                Global.getSector().playerFleet.fleetData.membersListCopy.isNotEmpty(),
                "restored operational ship after fleet destruction check for shard isolation"
            )

            // SharedUnlockGuard regression check: passive viewing while Command Deck is open must
            // suppress SharedUnlockData writes and restore the real singleton cleanly on close.
            val probeHullId = "cmddeck_fake_probe_hull_xyz"
            c.expect(SharedUnlockGuard.isSuppressed, "SharedUnlockGuard.isSuppressed is true while Command Deck is open")
            c.expect(
                !SharedUnlockData.get().reportPlayerAwareOfShip(probeHullId, true),
                "SharedUnlockData.reportPlayerAwareOfShip returns false while Command Deck is open"
            )
            c.expect(
                !SharedUnlockData.get().isPlayerAwareOfShip(probeHullId),
                "SharedUnlockData does not record fake probe hull while Command Deck is open"
            )

            UiDriver.closeMenu(c)
        }
        steps += Step { c ->
            val probeHullId = "cmddeck_fake_probe_hull_xyz"
            c.expect(!CommandDeckController.isOpen(), "Command Deck closed cleanly before SharedUnlockGuard restore check")
            c.expect(!SharedUnlockGuard.isSuppressed, "SharedUnlockGuard.isSuppressed is false after closing Command Deck")
            c.expect(
                !SharedUnlockData.get().isPlayerAwareOfShip(probeHullId),
                "real SharedUnlockData still does not contain fake probe hull after closing Command Deck"
            )
        }

        return steps
    }

    private fun dismissOpenCodex(c: Ctx) {
        if (CodexHelper.isCodexShowing()) {
            c.key("ESC")
        }
        c.frames(15)
    }

    private fun readAllChipCount(): Int {
        val fc = UiDriver.findCheckbox("All (", exact = false)
            ?: error("FleetTabTests: could not find 'All (N)' chip")
        val text = fc.text ?: fc.findAll { it.component is LabelAPI }.mapNotNull { it.text }.joinToString(" ")
        val match = ALL_CHIP_COUNT_REGEX.find(text)
            ?: error("FleetTabTests: could not parse count from '$text'")
        return match.groupValues[1].toInt()
    }

    private fun findUnambiguousStationSpec(): ShipHullSpecAPI? {
        val all = Global.getSettings().allShipHullSpecs
            .filter { it.hullSize != null && it.hullSize != HullSize.FIGHTER && it.hullSize != HullSize.DEFAULT }
        val stations = all.filter { spec ->
            (spec.hints.contains(ShipTypeHints.STATION) || spec.hints.contains(ShipTypeHints.MODULE)) &&
                !spec.hullName.isNullOrBlank()
        }.sortedBy { it.hullName.lowercase(Locale.ROOT) }
        // Prefer a station whose hullId substring only matches station/module hulls
        return stations.firstOrNull { candidate ->
            val q = candidate.hullId.lowercase(Locale.ROOT)
            all.filter { other ->
                other.hullId.lowercase(Locale.ROOT).contains(q) ||
                    (other.hullName?.lowercase(Locale.ROOT)?.contains(q) == true)
            }.all { it.hints.contains(ShipTypeHints.STATION) || it.hints.contains(ShipTypeHints.MODULE) }
        } ?: stations.firstOrNull()
    }

    private fun findVisibleFittedVariant(hullId: String): String? {
        val settings = Global.getSettings()
        val emptyId = "${hullId}_Hull"
        val mapped = settings.hullIdToVariantListMap?.get(hullId)?.filterNotNull() ?: emptyList()
        val sorted = mapped.filter { it != emptyId }.distinct().sorted()
        val topVisible = sorted.take(3)
        return topVisible.firstOrNull { id ->
            try {
                settings.getVariant(id)?.fittedWeaponSlots?.isNotEmpty() == true
            } catch (_: Throwable) {
                false
            }
        } ?: topVisible.firstOrNull()
    }

    private fun findUnambiguousHiddenFaction(): FactionAPI? {
        val all = Global.getSector().allFactions
        val visible = all.filter { it.isShowInIntelTab || it.id == Factions.PIRATES }
        val hidden = all.filter { !it.isShowInIntelTab && it.id != Factions.PIRATES && !it.displayName.isNullOrBlank() }
        return hidden.firstOrNull { h ->
            val q = h.id.lowercase(Locale.ROOT)
            visible.none { v ->
                v.id.lowercase(Locale.ROOT).contains(q) || v.displayName.lowercase(Locale.ROOT).contains(q)
            }
        } ?: hidden.firstOrNull()
    }

    private fun currentStorageMarket() = StorageActions.resolveStorageEntity()?.market

    private fun currentStorageShips(): List<FleetMemberAPI> =
        currentStorageMarket()?.getSubmarket(Submarkets.SUBMARKET_STORAGE)?.cargoNullOk?.mothballedShips?.membersListCopy
            ?: emptyList()

    private fun currentStorageShipIds(): Set<String> = currentStorageShips().map { it.id }.toSet()
}
