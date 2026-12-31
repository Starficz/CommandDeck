package livecheck

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.CargoAPI
import com.fs.starfarer.api.campaign.CargoAPI.CargoItemType
import com.fs.starfarer.api.campaign.SectorEntityToken
import com.fs.starfarer.api.campaign.SpecialItemData
import com.fs.starfarer.api.campaign.econ.MarketAPI
import com.fs.starfarer.api.combat.ShipAPI.HullSize
import com.fs.starfarer.api.combat.ShipHullSpecAPI.ShipTypeHints
import com.fs.starfarer.api.combat.WeaponAPI.WeaponType
import com.fs.starfarer.api.impl.campaign.ids.Commodities
import com.fs.starfarer.api.impl.campaign.ids.Factions
import com.fs.starfarer.api.impl.campaign.ids.Items
import com.fs.starfarer.api.impl.campaign.ids.Submarkets
import com.fs.starfarer.api.ui.ButtonAPI
import com.fs.starfarer.api.ui.LabelAPI
import org.starficz.commanddeck.actions.CargoActions
import org.starficz.commanddeck.actions.StorageActions
import org.starficz.commanddeck.state.CommandDeckTab
import org.starficz.starui.FoundComponent
import org.starficz.starui.findAll
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Group "cargo": Tab 3 (Cargo & Blueprints) exhaustive real-UI live tests covering:
 * - Option 1 deduplication (no duplicate Open Storage button in CargoTab) & persistent Target bar.
 * - Mode 3A: Commodities (search, 5 category chips, Show Meta, Commodity Qty NumberField + Add/Remove,
 *   Player vs Storage routing, AllCommodities stack chips + Confirm Cancel + Storage stock).
 * - Mode 3B: Weapons (search, 4 mount chips, 4 size chips, Show Hidden, Weapon Qty NumberField + Add/Remove,
 *   AllWeapons stack chips + Confirm Cancel + Storage stock).
 * - Mode 3C: Fighter Wings (search, 5 role chips, Non-Standard, Wing Qty NumberField + Add/Remove,
 *   AllWings stack chips + Confirm Cancel + Storage stock).
 * - Mode 3D: Hullmods & Blueprints (hullmod search/status chips/Show Hidden, Add Modspec, Learn,
 *   Unlearn, Unlock All; blueprint 4 category checkboxes + Standard Blueprints Only including
 *   Industries-only preview > 0 & unlock; FactionSelectorRow -> FactionPickerDialog -> Hegemony unlock).
 * - Mode 3E: Specials & Storage (6 category chips, Special Qty NumberField, non-data special, all 5
 *   typed-data specials disabled-before-pick & spawn, optional modded custom data; Remote Storage
 *   Dedicated Vault <-> Station migration, Sync Home, Clear Cargo & Clear Ships, c.reload() persistence).
 */
object CargoTabTests {
    private val ALL_CHIP_COUNT_REGEX = Regex("""All \((\d+)\)""")

    private val HIDDEN_WEAPON_TYPES: Set<WeaponType> = setOf(
        WeaponType.DECORATIVE,
        WeaponType.SYSTEM,
        WeaponType.STATION_MODULE,
        WeaponType.LAUNCH_BAY,
        WeaponType.BUILT_IN
    )

    private data class TypedSpecialCase(
        val specialId: String,
        val targetId: String,
        val guardText: String
    )

    private class RunState {
        var nonMetaCommCount: Int = 0
        var metalsBasePlayer: Int = 0
        var metalsBaseStorage: Int = 0
        var playerStacksBeforeBatch: Int = 0

        var nonHiddenWeapCount: Int = 0
        var weaponId: String = "vulcan"
        var weaponName: String = "Vulcan Cannon"
        var weapBasePlayer: Int = 0

        var stdWingCount: Int = 0
        var wingId: String = "talon_wing"
        var wingName: String = "Talon"
        var wingBasePlayer: Int = 0

        var nonHiddenHmCount: Int = 0
        var lockedHmId: String = ""
        var lockedHmName: String = ""
        var modspecBefore: Float = 0f

        var unknownIndustriesBefore: List<String> = emptyList()
        var unknownHegShipsBefore: List<String> = emptyList()
        var unknownHegWeaponsBefore: List<String> = emptyList()
        var unknownHegWingsBefore: List<String> = emptyList()

        var specialQtyBefore: Float = 0f
        var oldStorageMarketId: String = ""
        var newStorageMarket: MarketAPI? = null
        var stacksBeforeMigrate: Int = 0
        var shipsBeforeMigrate: Int = 0
    }

    @JvmStatic
    fun steps(): List<Step> {
        val st = RunState()
        val steps = ArrayList<Step>()

        // =====================================================================
        // Open Menu, Switch to Cargo Tab & Deduplication / Target Bar Checks
        // =====================================================================
        steps += Step { c -> UiDriver.openMenu(c) }
        steps += Step { c ->
            UiDriver.selectTab(CommandDeckTab.CARGO)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Commodities", exact = true), "Cargo tab opens in Commodities mode")
            // Option 1 deduplication: no Open Storage button in CargoTab; only the 1 Quick Bar Storage button exists
            c.expect(
                UiDriver.findButton("Open Storage", exact = false) == null,
                "CargoTab has no duplicate 'Open Storage' button"
            )
            c.eq(
                UiDriver.findButtons("Storage", exact = true).size,
                1,
                "only the single Quick Bar 'Storage' button exists while on CargoTab"
            )
            c.expect(UiDriver.isChecked("Player Cargo", exact = true), "Cargo Target starts on Player Cargo")
            c.expect(!UiDriver.isChecked("Storage", exact = true), "Cargo Target Storage chip starts unchecked")

            // Passive-open regression check: viewing Cargo tab and querying read-only storage helpers
            // must NOT allocate cmddeck_vault_entity in sector.persistentData.
            val persistent = Global.getSector().persistentData
            c.expect(
                persistent[StorageActions.KEY_VAULT_ENTITY] == null,
                "passively viewing Cargo tab does not allocate cmddeck_vault_entity in persistentData"
            )
            val passiveSummary = StorageActions.getStorageSummary()
            val passiveUsingVault = StorageActions.isUsingDedicatedVault()
            val passiveOwnedSupplies = CargoActions.getOwnedCommodityCount(
                Commodities.SUPPLIES,
                CargoActions.CargoTarget.STORAGE
            )
            c.expect(
                persistent[StorageActions.KEY_VAULT_ENTITY] == null,
                "getStorageSummary / isUsingDedicatedVault / getOwnedCommodityCount do not allocate cmddeck_vault_entity"
            )
            c.expect(
                passiveSummary.entity == null,
                "passive storage summary reports entity == null before vault allocation"
            )
            c.expect(
                passiveSummary.isDedicatedVault,
                "passive storage summary reports isDedicatedVault == true"
            )
            c.eq(passiveSummary.stackCount, 0, "passive storage summary reports stackCount == 0")
            c.eq(passiveSummary.shipCount, 0, "passive storage summary reports shipCount == 0")
            c.expect(passiveUsingVault, "isUsingDedicatedVault() returns true before vault allocation")
            c.eq(
                passiveOwnedSupplies,
                0,
                "getOwnedCommodityCount('supplies', STORAGE) returns 0 before vault allocation"
            )

            c.expect(currentStorageCargo() != null, "Remote Storage cargo submarket is available")

            // Verify Dedicated Isolated Vault defaults: Command Deck Storage (empty, isolated from sector.economy & Corvus)
            val initSummary = StorageActions.getStorageSummary()
            c.expect(initSummary.isDedicatedVault, "Default storage starts on Dedicated Isolated Vault")
            c.eq(
                initSummary.market?.id,
                StorageActions.VAULT_MARKET_ID,
                "Default storage market ID is cmddeck_storage_market (not corvus_abandoned_station)"
            )
            c.eq(initSummary.stationName, StorageActions.VAULT_NAME, "Default storage name is 'Command Deck Storage'")
            c.eq(initSummary.systemName, StorageActions.VAULT_LOCATION_LABEL, "Default storage location label is 'Isolated Vault'")
            c.eq(initSummary.stackCount, 0, "Dedicated Vault starts completely empty (0 cargo stacks)")
            c.eq(initSummary.shipCount, 0, "Dedicated Vault starts completely empty (0 mothballed ships)")
            c.expect(
                Global.getSector().economy.marketsCopy.none { it.id == StorageActions.VAULT_MARKET_ID },
                "Dedicated Vault market does NOT appear in sector.economy.marketsCopy"
            )
            c.expect(
                UiDriver.hasText("${StorageActions.VAULT_NAME} - ${StorageActions.VAULT_LOCATION_LABEL}"),
                "Cargo Target bar displays 'Command Deck Storage - Isolated Vault'"
            )
        }

        // =====================================================================
        // Mode 3A: Commodities
        // =====================================================================
        steps += Step { c ->
            st.nonMetaCommCount = readAllChipCount()
            c.expect(st.nonMetaCommCount > 5, "Commodities table populated (${st.nonMetaCommCount} commodities)")
            UiDriver.setTextField("Search commodity name or ID...", "supplies")
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.findRow("Supplies") != null, "commodity search 'supplies' finds Supplies row")
            UiDriver.clickButton("X", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.setTextField("Search commodity name or ID...", "alpha_core")
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.findRow("Alpha Core") != null, "commodity search 'alpha_core' finds Alpha Core row")
            UiDriver.clickButton("X", exact = true)
            c.frames(3)
        }

        // Click ALL 5 commodity category chips
        for (cat in listOf("Resources", "Personnel", "AI Cores", "Illegal/Other")) {
            steps += Step { c ->
                UiDriver.clickChip("$cat (", exact = false)
                c.frames(3)
            }
            steps += Step { c ->
                c.expect(UiDriver.isChecked("$cat (", exact = false), "commodity category chip '$cat' activates")
            }
        }
        steps += Step { c ->
            UiDriver.clickChip("All (", exact = false)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("All (", exact = false), "commodity category chip 'All' reactivates")
            // Toggle Show Meta ON/OFF
            UiDriver.toggleCheckbox("Show Meta", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val metaCount = readAllChipCount()
            c.expect(UiDriver.isChecked("Show Meta", exact = true), "Show Meta toggles ON")
            c.expect(metaCount > st.nonMetaCommCount, "Show Meta ON includes meta commodities ($metaCount > ${st.nonMetaCommCount})")
            UiDriver.toggleCheckbox("Show Meta", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.isChecked("Show Meta", exact = true), "Show Meta toggles back OFF")
            c.eq(readAllChipCount(), st.nonMetaCommCount, "Show Meta OFF restores commodity count")

            // Select "metals" and test Commodity Qty NumberField + Add / Remove workflow
            UiDriver.setTextField("Search commodity name or ID...", "metals")
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickTableRow("Metals", index = 0)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasText("ID: metals"), "selecting Metals displays ID: metals")
            st.metalsBasePlayer = Global.getSector().playerFleet.cargo.getCommodityQuantity(Commodities.METALS).roundToInt()
            st.metalsBaseStorage = currentStorageCargo()?.getCommodityQuantity(Commodities.METALS)?.roundToInt() ?: 0
            c.eq(UiDriver.getTextFieldValue("Commodity Qty"), "100", "Commodity Qty NumberField defaults to '100'")
            if (st.metalsBasePlayer == 0) {
                c.expect(!UiDriver.isButtonEnabled("Remove", exact = true), "Commodity Remove is disabled when owned == 0")
            }
            UiDriver.stepNumberField("Commodity Qty", positive = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Commodity Qty"), "110", "Commodity Qty '+' steps by 10 to '110'")
            UiDriver.stepNumberField("Commodity Qty", positive = false)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Commodity Qty"), "100", "Commodity Qty '-' steps back by 10 to '100'")
            UiDriver.scrollNumberField("Commodity Qty", notches = 1, shift = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Commodity Qty"), "200", "Commodity Qty Shift+scroll adds bigStep 100 to '200'")
            UiDriver.submitNumberField("Commodity Qty", "250")
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Commodity Qty"), "250", "Commodity Qty submit '250' sets field to '250'")
            UiDriver.clickButton("Add", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(playerCommodity(Commodities.METALS), st.metalsBasePlayer + 250, "Commodity Add adds 250 Metals to Player Cargo")
            c.expect(UiDriver.isButtonEnabled("Remove", exact = true), "Commodity Remove enables when owned > 0")
            UiDriver.clickButton("Remove", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(playerCommodity(Commodities.METALS), st.metalsBasePlayer, "Commodity Remove removes 250 Metals cleanly")
            if (st.metalsBasePlayer == 0) {
                c.expect(!UiDriver.isButtonEnabled("Remove", exact = true), "Commodity Remove disables again when owned drops to 0")
            }
            c.eq(
                currentStorageCargo()?.getCommodityQuantity(Commodities.METALS)?.roundToInt() ?: 0,
                st.metalsBaseStorage,
                "Player Cargo commodity edits did not modify Remote Storage"
            )

            // Verify Target switch to Storage routes items into Remote Storage instead of Player Cargo
            UiDriver.toggleCheckbox("Storage", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Storage", exact = true), "Cargo Target switches to Storage")
            UiDriver.submitNumberField("Commodity Qty", "10")
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickButton("Add", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(
                currentStorageCargo()?.getCommodityQuantity(Commodities.METALS)?.roundToInt() ?: 0,
                st.metalsBaseStorage + 10,
                "Commodity Add (10) with Storage target adds 10 Metals to Remote Storage"
            )
            c.eq(playerCommodity(Commodities.METALS), st.metalsBasePlayer, "Storage target does not alter Player Cargo")
            UiDriver.clickButton("X", exact = true)
            c.frames(3)
        }

        // AllCommodities stack chips (100, 1,000, 10,000) + Confirm Cancel on Player + Stock to Storage
        for (stackChip in listOf("100", "10,000", "1,000", "100")) {
            steps += Step { c ->
                UiDriver.toggleCheckbox(stackChip, exact = true)
                c.frames(3)
            }
            steps += Step { c ->
                c.expect(UiDriver.isChecked(stackChip, exact = true), "AllCommodities stack chip '$stackChip' activates")
            }
        }
        steps += Step { c ->
            UiDriver.toggleCheckbox("Player Cargo", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            st.playerStacksBeforeBatch = Global.getSector().playerFleet.cargo.stacksCopy.size
            UiDriver.clickButton("Stock All Commodities -> Player Cargo", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "Stock All Commodities -> Player Cargo opens confirm Dialog")
            UiDriver.cancelDialog()
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "Cancel closes AllCommodities confirm Dialog")
            c.eq(
                Global.getSector().playerFleet.cargo.stacksCopy.size,
                st.playerStacksBeforeBatch,
                "Canceling AllCommodities does not stock Player Cargo"
            )
            // Switch to Storage and stock all commodities to 100
            UiDriver.toggleCheckbox("Storage", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickButton("Stock All Commodities -> Storage", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "Stock All Commodities -> Storage executes without confirm Dialog")
            val sc = requireNotNull(currentStorageCargo())
            c.expect(sc.getCommodityQuantity(Commodities.SUPPLIES) >= 100f, "AllCommodities stocked Supplies >= 100 in Storage")
            c.expect(sc.getCommodityQuantity(Commodities.METALS) >= 100f, "AllCommodities stocked Metals >= 100 in Storage")
            c.expect(sc.getCommodityQuantity(Commodities.FUEL) >= 100f, "AllCommodities stocked Fuel >= 100 in Storage")
        }

        // =====================================================================
        // Mode 3B: Weapons
        // =====================================================================
        steps += Step { c ->
            UiDriver.clickSubMode("Weapons", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Weapons", exact = true, index = 0), "switches to Weapons mode")
            c.expect(UiDriver.isChecked("Storage", exact = true), "Cargo Target persists across sub-mode switch to Weapons")
            st.nonHiddenWeapCount = readAllChipCount()
            c.expect(st.nonHiddenWeapCount > 10, "Weapons table populated (${st.nonHiddenWeapCount} weapons)")

            // Resolve known non-hidden weapon spec
            val spec = Global.getSettings().getWeaponSpec("vulcan")
                ?: CargoActions.getWeapons(includeHidden = false).first()
            st.weaponId = spec.weaponId
            st.weaponName = spec.weaponName ?: spec.weaponId
        }

        // Click ALL 4 mount chips (Ballistic, Energy, Missile, All)
        for (mount in listOf("Ballistic", "Energy", "Missile")) {
            steps += Step { c ->
                UiDriver.clickChip("$mount (", exact = false)
                c.frames(3)
            }
            steps += Step { c ->
                c.expect(UiDriver.isChecked("$mount (", exact = false), "weapon mount chip '$mount' activates")
            }
        }
        steps += Step { c ->
            UiDriver.clickChip("All (", exact = false)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("All (", exact = false), "weapon mount chip 'All' reactivates")
        }

        // Click ALL 4 size chips (Small, Medium, Large, All Sizes)
        for (sz in listOf("Small", "Medium", "Large")) {
            steps += Step { c ->
                UiDriver.clickChip("$sz (", exact = false)
                c.frames(3)
            }
            steps += Step { c ->
                c.expect(UiDriver.isChecked("$sz (", exact = false), "weapon size chip '$sz' activates")
            }
        }
        steps += Step { c ->
            UiDriver.toggleCheckbox("All Sizes", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("All Sizes", exact = true), "weapon size chip 'All Sizes' reactivates")
            // Toggle Show Hidden ON/OFF
            UiDriver.toggleCheckbox("Show Hidden", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val hiddenCount = readAllChipCount()
            c.expect(UiDriver.isChecked("Show Hidden", exact = true), "Weapons Show Hidden toggles ON")
            c.expect(hiddenCount > st.nonHiddenWeapCount, "Weapons Show Hidden increases count ($hiddenCount > ${st.nonHiddenWeapCount})")
            UiDriver.toggleCheckbox("Show Hidden", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.isChecked("Show Hidden", exact = true), "Weapons Show Hidden toggles OFF")
            c.eq(readAllChipCount(), st.nonHiddenWeapCount, "Weapons Show Hidden OFF restores count")

            // Search weapon, select row, switch target to Player Cargo, test all 5 presets + custom Add/Remove
            UiDriver.toggleCheckbox("Player Cargo", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.setTextField("Search weapon name, ID, role...", st.weaponId)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickTableRow(st.weaponName, index = 0)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasText("ID: ${st.weaponId}"), "selecting weapon displays ID: ${st.weaponId}")
            st.weapBasePlayer = Global.getSector().playerFleet.cargo.getNumWeapons(st.weaponId)
            c.eq(UiDriver.getTextFieldValue("Weapon Qty"), "10", "Weapon Qty NumberField defaults to '10'")
            if (st.weapBasePlayer == 0) {
                c.expect(!UiDriver.isButtonEnabled("Remove", exact = true), "Weapon Remove is disabled when owned == 0")
            }
            UiDriver.stepNumberField("Weapon Qty", positive = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Weapon Qty"), "11", "Weapon Qty '+' steps by 1 to '11'")
            UiDriver.stepNumberField("Weapon Qty", positive = false)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Weapon Qty"), "10", "Weapon Qty '-' steps back by 1 to '10'")
            UiDriver.scrollNumberField("Weapon Qty", notches = 1, shift = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Weapon Qty"), "20", "Weapon Qty Shift+scroll adds bigStep 10 to '20'")
            UiDriver.submitNumberField("Weapon Qty", "25")
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Weapon Qty"), "25", "Weapon Qty submit '25' sets field to '25'")
            UiDriver.clickButton("Add", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(playerWeapon(st.weaponId), st.weapBasePlayer + 25, "Weapon Add adds 25 weapons to Player Cargo")
            c.expect(UiDriver.isButtonEnabled("Remove", exact = true), "Weapon Remove enables when owned > 0")
            UiDriver.clickButton("Remove", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(playerWeapon(st.weaponId), st.weapBasePlayer, "Weapon Remove removes 25 weapons cleanly")
            if (st.weapBasePlayer == 0) {
                c.expect(!UiDriver.isButtonEnabled("Remove", exact = true), "Weapon Remove disables again when owned drops to 0")
            }
            UiDriver.clickButton("X", exact = true)
            c.frames(3)
        }

        // AllWeapons stack chips (10, 50, 1,000) + Confirm Cancel on Player + Stock to Storage
        for (stackChip in listOf("10", "1,000", "50", "10")) {
            steps += Step { c ->
                UiDriver.toggleCheckbox(stackChip, exact = true)
                c.frames(3)
            }
            steps += Step { c ->
                c.expect(UiDriver.isChecked(stackChip, exact = true), "AllWeapons stack chip '$stackChip' activates")
            }
        }
        steps += Step { c ->
            UiDriver.clickButton("Stock All Weapons -> Player Cargo", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "Stock All Weapons -> Player Cargo opens confirm Dialog")
            UiDriver.cancelDialog()
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "Cancel closes AllWeapons confirm Dialog")
            c.eq(playerWeapon(st.weaponId), st.weapBasePlayer, "Canceling AllWeapons leaves Player Cargo weapons unchanged")
            UiDriver.toggleCheckbox("Storage", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickButton("Stock All Weapons -> Storage", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "Stock All Weapons -> Storage executes without confirm Dialog")
            val sc = requireNotNull(currentStorageCargo())
            c.expect(sc.getNumWeapons(st.weaponId) >= 10, "AllWeapons stocked '${st.weaponId}' >= 10 in Storage")
        }

        // =====================================================================
        // Mode 3C: Fighter Wings
        // =====================================================================
        steps += Step { c ->
            UiDriver.clickSubMode("Fighter Wings", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Fighter Wings", exact = true, index = 0), "switches to Fighter Wings mode")
            st.stdWingCount = readAllChipCount()
            c.expect(st.stdWingCount > 5, "Fighter Wings table populated (${st.stdWingCount} standard wings)")
            val spec = Global.getSettings().getFighterWingSpec("talon_wing")
                ?: CargoActions.getWings(includeNonStandard = false).first()
            st.wingId = spec.id
            st.wingName = spec.wingName ?: spec.id
        }

        // Click ALL 5 role chips (using " (" suffix so "Fighter (" never collides with SubModeStrip "Fighter Wings")
        for (role in listOf("Interceptor", "Fighter", "Bomber", "Support")) {
            steps += Step { c ->
                UiDriver.clickChip("$role (", exact = false)
                c.frames(3)
            }
            steps += Step { c ->
                c.expect(UiDriver.isChecked("$role (", exact = false), "wing role chip '$role' activates")
            }
        }
        steps += Step { c ->
            UiDriver.clickChip("All (", exact = false)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("All (", exact = false), "wing role chip 'All' reactivates")
            // Toggle Non-Standard ON/OFF
            UiDriver.toggleCheckbox("Non-Standard", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val nonStdCount = readAllChipCount()
            c.expect(UiDriver.isChecked("Non-Standard", exact = true), "Non-Standard wings checkbox toggles ON")
            c.expect(nonStdCount > st.stdWingCount, "Non-Standard ON increases wing count ($nonStdCount > ${st.stdWingCount})")
            UiDriver.toggleCheckbox("Non-Standard", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.isChecked("Non-Standard", exact = true), "Non-Standard wings checkbox toggles OFF")
            c.eq(readAllChipCount(), st.stdWingCount, "Non-Standard OFF restores standard wing count")

            // Search wing, select row, switch to Player Cargo, test ALL 4 presets (+1, +5, +10, -1) + custom Add/Remove
            UiDriver.toggleCheckbox("Player Cargo", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.setTextField("Search wing name, ID, role...", st.wingId)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickTableRow(st.wingName, index = 0)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasText("ID: ${st.wingId}"), "selecting wing displays ID: ${st.wingId}")
            st.wingBasePlayer = Global.getSector().playerFleet.cargo.getNumFighters(st.wingId)
            c.eq(UiDriver.getTextFieldValue("Wing Qty"), "4", "Wing Qty NumberField defaults to '4'")
            if (st.wingBasePlayer == 0) {
                c.expect(!UiDriver.isButtonEnabled("Remove", exact = true), "Wing Remove is disabled when owned == 0")
            }
            UiDriver.stepNumberField("Wing Qty", positive = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Wing Qty"), "5", "Wing Qty '+' steps by 1 to '5'")
            UiDriver.stepNumberField("Wing Qty", positive = false)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Wing Qty"), "4", "Wing Qty '-' steps back by 1 to '4'")
            UiDriver.scrollNumberField("Wing Qty", notches = 1, shift = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Wing Qty"), "9", "Wing Qty Shift+scroll adds bigStep 5 to '9'")
            UiDriver.submitNumberField("Wing Qty", "12")
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Wing Qty"), "12", "Wing Qty submit '12' sets field to '12'")
            UiDriver.clickButton("Add", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(playerWing(st.wingId), st.wingBasePlayer + 12, "Wing Add adds 12 wing LPCs to Player Cargo")
            c.expect(UiDriver.isButtonEnabled("Remove", exact = true), "Wing Remove enables when owned > 0")
            UiDriver.clickButton("Remove", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(playerWing(st.wingId), st.wingBasePlayer, "Wing Remove removes 12 wing LPCs cleanly")
            if (st.wingBasePlayer == 0) {
                c.expect(!UiDriver.isButtonEnabled("Remove", exact = true), "Wing Remove disables again when owned drops to 0")
            }
            UiDriver.clickButton("X", exact = true)
            c.frames(3)
        }

        // AllWings stack chips (1, 10, 100) + Confirm Cancel on Player + Stock to Storage
        for (stackChip in listOf("1", "100", "10", "1")) {
            steps += Step { c ->
                UiDriver.toggleCheckbox(stackChip, exact = true)
                c.frames(3)
            }
            steps += Step { c ->
                c.expect(UiDriver.isChecked(stackChip, exact = true), "AllWings stack chip '$stackChip' activates")
            }
        }
        steps += Step { c ->
            UiDriver.clickButton("Stock All Wings -> Player Cargo", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "Stock All Wings -> Player Cargo opens confirm Dialog")
            UiDriver.cancelDialog()
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "Cancel closes AllWings confirm Dialog")
            c.eq(playerWing(st.wingId), st.wingBasePlayer, "Canceling AllWings leaves Player Cargo wings unchanged")
            UiDriver.toggleCheckbox("Storage", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickButton("Stock All Wings -> Storage", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "Stock All Wings -> Storage executes without confirm Dialog")
            val sc = requireNotNull(currentStorageCargo())
            c.expect(sc.getNumFighters(st.wingId) >= 1, "AllWings stocked '${st.wingId}' >= 1 in Storage")
        }

        // =====================================================================
        // Mode 3D: Hullmods & Blueprints
        // =====================================================================
        steps += Step { c ->
            UiDriver.clickSubMode("Hullmods & Blueprints", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Hullmods & Blueprints", exact = true), "switches to Hullmods & Blueprints mode")
            st.nonHiddenHmCount = readAllChipCount()
            c.expect(st.nonHiddenHmCount > 10, "Hullmods table populated (${st.nonHiddenHmCount} hullmods)")
        }

        // Hullmods status chips (All, Known, Locked)
        for (statusChip in listOf("Known", "Locked", "All")) {
            steps += Step { c ->
                UiDriver.clickChip("$statusChip (", exact = false)
                c.frames(3)
            }
            steps += Step { c ->
                c.expect(UiDriver.isChecked("$statusChip (", exact = false), "hullmod status chip '$statusChip' activates")
            }
        }

        // Hullmods Show Hidden toggle ON/OFF
        steps += Step { c ->
            UiDriver.toggleCheckbox("Show Hidden", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val hiddenCount = readAllChipCount()
            c.expect(UiDriver.isChecked("Show Hidden", exact = true), "Hullmods Show Hidden toggles ON")
            c.expect(hiddenCount > st.nonHiddenHmCount, "Hullmods Show Hidden increases count ($hiddenCount > ${st.nonHiddenHmCount})")
            UiDriver.toggleCheckbox("Show Hidden", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.isChecked("Show Hidden", exact = true), "Hullmods Show Hidden toggles OFF")
            c.eq(readAllChipCount(), st.nonHiddenHmCount, "Hullmods Show Hidden OFF restores count")

            // Pick a locked non-hidden, non-always-unlocked hullmod (preferring unique search ID)
            val charData = Global.getSector().characterData
            val allVisibleHm = Global.getSettings().allHullModSpecs
                .filter { !it.isHidden && !it.isHiddenEverywhere }
            val lockedCandidates = allVisibleHm
                .filter { !it.isAlwaysUnlocked && !charData.knowsHullMod(it.id) }
                .sortedBy { (it.displayName ?: it.id).lowercase(Locale.ROOT) }
            val lockedSpec = lockedCandidates.firstOrNull { cand ->
                val q = cand.id.lowercase(Locale.ROOT)
                allVisibleHm.count { other ->
                    other.id.lowercase(Locale.ROOT).contains(q) ||
                        (other.displayName?.lowercase(Locale.ROOT)?.contains(q) == true)
                } == 1
            } ?: lockedCandidates.firstOrNull()
            c.expect(lockedSpec != null, "found a locked non-hidden hullmod to test learn/unlearn/modspec")
            if (lockedSpec != null) {
                st.lockedHmId = lockedSpec.id
                st.lockedHmName = lockedSpec.displayName ?: lockedSpec.id
            }

            // Target Player Cargo so Add Modspec lands in player cargo
            UiDriver.toggleCheckbox("Player Cargo", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.setTextField("Search hullmod name or ID...", st.lockedHmId)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickTableRow(st.lockedHmName, index = 0)
            c.frames(3)
        }
        steps += Step { c ->
            val special = SpecialItemData(Items.MODSPEC, st.lockedHmId)
            st.modspecBefore = Global.getSector().playerFleet.cargo.getQuantity(CargoItemType.SPECIAL, special)
            c.expect(
                !Global.getSector().characterData.knowsHullMod(st.lockedHmId),
                "selected hullmod '${st.lockedHmId}' starts locked"
            )
            // Add Modspec to Cargo
            UiDriver.clickButton("Add Modspec", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val special = SpecialItemData(Items.MODSPEC, st.lockedHmId)
            val after = Global.getSector().playerFleet.cargo.getQuantity(CargoItemType.SPECIAL, special)
            c.near(after, st.modspecBefore + 1f, 0.01f, "Add Modspec adds SpecialItemData(MODSPEC, '${st.lockedHmId}') to cargo")

            // Learn Directly
            UiDriver.clickButton("Learn Directly", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(
                Global.getSector().characterData.knowsHullMod(st.lockedHmId),
                "Learn Directly makes characterData.knowsHullMod('${st.lockedHmId}') == true"
            )
            c.expect(UiDriver.isButtonEnabled("Unlearn", exact = true), "Unlearn button appears and is enabled for learned hullmod")
            // Unlearn
            UiDriver.clickButton("Unlearn", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(
                !Global.getSector().characterData.knowsHullMod(st.lockedHmId),
                "Unlearn makes characterData.knowsHullMod('${st.lockedHmId}') == false"
            )
            // Clear search and click Unlock All ... Locked Hullmods
            UiDriver.clickButton("X", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickButton("Locked Hullmods", exact = false)
            c.frames(3)
        }
        steps += Step { c ->
            val charData = Global.getSector().characterData
            val remainingLocked = Global.getSettings().allHullModSpecs.count {
                !it.isHidden && !it.isHiddenEverywhere && !it.isAlwaysUnlocked && !charData.knowsHullMod(it.id)
            }
            c.expect(charData.knowsHullMod(st.lockedHmId), "Unlock All Hullmods learns previously locked hullmod")
            c.eq(remainingLocked, 0, "Unlock All Hullmods reduces locked non-hidden hullmod count to 0")
            c.expect(UiDriver.hasText("Unlock All 0 Locked Hullmods"), "button text updates to 'Unlock All 0 Locked Hullmods'")
            c.expect(!UiDriver.isButtonEnabled("Unlock All 0 Locked Hullmods", exact = true), "Unlock All Hullmods disables at 0 locked")
        }

        // Blueprints (AllBlueprints): toggle all 4 category checkboxes + Standard Blueprints Only
        steps += Step { c ->
            c.expect(isRealCheckboxChecked("Ships"), "Blueprints 'Ships' starts checked")
            c.expect(isRealCheckboxChecked("Fighter Wings"), "Blueprints 'Fighter Wings' starts checked")
            c.expect(isRealCheckboxChecked("Weapons"), "Blueprints 'Weapons' starts checked")
            c.expect(!isRealCheckboxChecked("Industries"), "Blueprints 'Industries' starts unchecked")
            c.expect(isRealCheckboxChecked("Standard Blueprints Only"), "Blueprints 'Standard Blueprints Only' starts checked")

            // Toggle Standard Blueprints Only OFF -> ON
            toggleRealCheckbox("Standard Blueprints Only")
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!isRealCheckboxChecked("Standard Blueprints Only"), "Standard Blueprints Only toggles OFF")
            toggleRealCheckbox("Standard Blueprints Only")
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(isRealCheckboxChecked("Standard Blueprints Only"), "Standard Blueprints Only toggles back ON")

            // Uncheck Ships, Fighter Wings, Weapons; check ONLY Industries (with Standard Blueprints Only ON!)
            toggleRealCheckbox("Ships")
            c.frames(3)
        }
        steps += Step { c ->
            toggleRealCheckbox("Fighter Wings")
            c.frames(3)
        }
        steps += Step { c ->
            toggleRealCheckbox("Weapons")
            c.frames(3)
        }
        steps += Step { c ->
            toggleRealCheckbox("Industries")
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!isRealCheckboxChecked("Ships"), "Blueprints 'Ships' toggles OFF")
            c.expect(!isRealCheckboxChecked("Fighter Wings"), "Blueprints 'Fighter Wings' toggles OFF")
            c.expect(!isRealCheckboxChecked("Weapons"), "Blueprints 'Weapons' toggles OFF")
            c.expect(isRealCheckboxChecked("Industries"), "Blueprints 'Industries' toggles ON")
            c.expect(isRealCheckboxChecked("Standard Blueprints Only"), "Standard Blueprints Only remains ON")

            val player = Global.getSector().playerFaction
            st.unknownIndustriesBefore = Global.getSettings().allIndustrySpecs
                .filter { !player.knowsIndustry(it.id) }
                .map { it.id }
            c.expect(
                st.unknownIndustriesBefore.isNotEmpty(),
                "player has unknown industries to unlock (${st.unknownIndustriesBefore.size} unknown)"
            )
            c.expect(
                UiDriver.hasText("Will unlock ${st.unknownIndustriesBefore.size} new blueprints"),
                "Industries-only with Standard Blueprints Only ON shows preview > 0 (${st.unknownIndustriesBefore.size})"
            )
            c.expect(
                UiDriver.isButtonEnabled("Unlock Selected Blueprints", exact = true),
                "Unlock Selected Blueprints is enabled for Industries-only preview"
            )
            UiDriver.clickButton("Unlock Selected Blueprints", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val player = Global.getSector().playerFaction
            c.expect(
                st.unknownIndustriesBefore.all { player.knowsIndustry(it) },
                "Unlock Selected Blueprints unlocks all industry blueprints"
            )
            c.expect(
                !UiDriver.isButtonEnabled("Unlock Selected Blueprints", exact = true),
                "Unlock Selected Blueprints disables after all industries are unlocked"
            )

            // Re-enable Ships, Fighter Wings, Weapons and disable Industries; pick Hegemony in FactionPickerDialog
            toggleRealCheckbox("Ships")
            c.frames(3)
        }
        steps += Step { c ->
            toggleRealCheckbox("Fighter Wings")
            c.frames(3)
        }
        steps += Step { c ->
            toggleRealCheckbox("Weapons")
            c.frames(3)
        }
        steps += Step { c ->
            toggleRealCheckbox("Industries")
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(isRealCheckboxChecked("Ships"), "Blueprints 'Ships' toggles back ON")
            c.expect(isRealCheckboxChecked("Fighter Wings"), "Blueprints 'Fighter Wings' toggles back ON")
            c.expect(isRealCheckboxChecked("Weapons"), "Blueprints 'Weapons' toggles back ON")
            c.expect(!isRealCheckboxChecked("Industries"), "Blueprints 'Industries' toggles back OFF")

            UiDriver.clickButton("Change...", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "FactionSelectorRow 'Change...' opens FactionPickerDialog")
            UiDriver.setTextField("Search faction name or ID...", "hegemony")
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.findRow("Hegemony") != null, "FactionPickerDialog search finds Hegemony")
            UiDriver.clickTableRow("Hegemony", index = 0)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "picking Hegemony closes FactionPickerDialog")
            c.expect(UiDriver.hasText("Hegemony"), "FactionSelectorRow displays selected faction 'Hegemony'")

            // Snapshot Hegemony learnable blueprints not yet known by player
            val sector = Global.getSector()
            val player = sector.playerFaction
            val heg = sector.getFaction(Factions.HEGEMONY)
            val settings = Global.getSettings()
            st.unknownHegShipsBefore = settings.allShipHullSpecs
                .filter {
                    it.hullSize != HullSize.FIGHTER && it.hullSize != HullSize.DEFAULT &&
                        !it.isDHull && !it.isDefaultDHull &&
                        !it.hints.contains(ShipTypeHints.STATION) && !it.hints.contains(ShipTypeHints.MODULE) &&
                        hasBpTag(it.tags) && heg.knowsShip(it.hullId) && !player.knowsShip(it.hullId)
                }
                .map { it.hullId }
            st.unknownHegWeaponsBefore = settings.allWeaponSpecs
                .filter {
                    it.type !in HIDDEN_WEAPON_TYPES &&
                        hasBpTag(it.tags) && heg.knowsWeapon(it.weaponId) && !player.knowsWeapon(it.weaponId)
                }
                .map { it.weaponId }
            st.unknownHegWingsBefore = settings.allFighterWingSpecs
                .filter { hasBpTag(it.tags) && heg.knowsFighter(it.id) && !player.knowsFighter(it.id) }
                .map { it.id }

            val totalUnknown = st.unknownHegShipsBefore.size + st.unknownHegWeaponsBefore.size + st.unknownHegWingsBefore.size
            c.expect(totalUnknown > 0, "Hegemony has locked learnable blueprints to unlock ($totalUnknown)")
            c.expect(UiDriver.isButtonEnabled("Unlock Selected Blueprints", exact = true), "Unlock Selected Blueprints enabled for Hegemony")
            UiDriver.clickButton("Unlock Selected Blueprints", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val player = Global.getSector().playerFaction
            c.expect(st.unknownHegShipsBefore.all { player.knowsShip(it) }, "all Hegemony learnable ship blueprints unlocked")
            c.expect(st.unknownHegWeaponsBefore.all { player.knowsWeapon(it) }, "all Hegemony learnable weapon blueprints unlocked")
            c.expect(st.unknownHegWingsBefore.all { player.knowsFighter(it) }, "all Hegemony learnable wing blueprints unlocked")
            c.expect(!UiDriver.isButtonEnabled("Unlock Selected Blueprints", exact = true), "Unlock button disables after Hegemony blueprints unlock")
        }

        // =====================================================================
        // Ensure Remote Storage has >= 1 ship via real Fleet tab UI (for shard isolation!)
        // =====================================================================
        steps += Step { c ->
            if (currentStorageShipCount() == 0) {
                UiDriver.selectTab(CommandDeckTab.FLEET)
                c.frames(3)
            }
        }
        steps += Step { c ->
            if (currentStorageShipCount() == 0) {
                UiDriver.clickSubMode("Ship Spawner & Derelicts", exact = true)
                c.frames(3)
            }
        }
        steps += Step { c ->
            if (currentStorageShipCount() == 0) {
                UiDriver.toggleCheckbox("Storage", exact = true, index = 0)
                c.frames(3)
            }
        }
        steps += Step { c ->
            if (currentStorageShipCount() == 0) {
                UiDriver.clickButton("Add Ship", exact = true)
                c.frames(3)
            }
        }
        steps += Step { c ->
            if (UiDriver.findCheckbox("Specials & Storage", exact = true) == null) {
                UiDriver.selectTab(CommandDeckTab.CARGO)
                c.frames(3)
            }
        }

        // =====================================================================
        // Mode 3E: Specials & Storage
        // =====================================================================
        steps += Step { c ->
            UiDriver.clickSubMode("Specials & Storage", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Specials & Storage", exact = true), "switches to Specials & Storage mode")
        }

        // Click ALL 6 special item category chips (use " (" suffix so "Blueprints (" never hits SubModeStrip)
        for (cat in listOf("Colony", "Packages", "Blueprints", "Mission", "Modded", "All")) {
            steps += Step { c ->
                UiDriver.clickChip("$cat (", exact = false)
                c.frames(3)
            }
            steps += Step { c ->
                c.expect(UiDriver.isChecked("$cat (", exact = false), "special category chip '$cat' activates")
            }
        }

        // Test Special Qty NumberField (- / + / Shift+scroll / submit) and non-data special (Corrupted Nanoforge)
        steps += Step { c ->
            UiDriver.toggleCheckbox("Player Cargo", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Special Qty"), "1", "Special Qty NumberField defaults to '1'")
            c.expect(!UiDriver.isNumberFieldStepEnabled("Special Qty", positive = false), "Special Qty '-' disabled at 1")
            c.expect(UiDriver.isNumberFieldStepEnabled("Special Qty", positive = true), "Special Qty '+' enabled at 1")
            UiDriver.stepNumberField("Special Qty", positive = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Special Qty"), "2", "Special Qty '+' increments to '2'")
            c.expect(UiDriver.isNumberFieldStepEnabled("Special Qty", positive = false), "Special Qty '-' enables at 2")
            UiDriver.scrollNumberField("Special Qty", notches = 1, shift = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Special Qty"), "7", "Special Qty Shift+scroll adds bigStep 5 to '7'")
            UiDriver.submitNumberField("Special Qty", "2")
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Special Qty"), "2", "Special Qty submit '2' sets field to '2'")
            UiDriver.setTextField("Search special item name or ID...", Items.CORRUPTED_NANOFORGE)
            c.frames(3)
        }
        steps += Step { c ->
            val nanoName = Global.getSettings().getSpecialItemSpec(Items.CORRUPTED_NANOFORGE)?.name ?: "Corrupted Nanoforge"
            UiDriver.clickTableRow(nanoName, index = 0)
            c.frames(3)
        }
        steps += Step { c ->
            val special = SpecialItemData(Items.CORRUPTED_NANOFORGE, null)
            st.specialQtyBefore = Global.getSector().playerFleet.cargo.getQuantity(CargoItemType.SPECIAL, special)
            c.expect(UiDriver.isButtonEnabled("Add Special Item", exact = true), "Add Special Item enabled for non-data Corrupted Nanoforge")
            UiDriver.clickButton("Add Special Item", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val special = SpecialItemData(Items.CORRUPTED_NANOFORGE, null)
            val after = Global.getSector().playerFleet.cargo.getQuantity(CargoItemType.SPECIAL, special)
            c.near(after, st.specialQtyBefore + 2f, 0.01f, "Add Special Item (Qty 2) spawns 2x Corrupted Nanoforge")
            // Decrement Qty back to 1
            UiDriver.stepNumberField("Special Qty", positive = false)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Special Qty"), "1", "Special Qty '-' decrements back to '1'")
            c.expect(!UiDriver.isNumberFieldStepEnabled("Special Qty", positive = false), "Special Qty '-' disables again at 1")
        }

        // Test ALL 5 data-requiring specials: ship_bp, weapon_bp, fighter_bp, industry_bp, modspec
        val typedCases = listOf(
            TypedSpecialCase(Items.SHIP_BP, "afflictor", "Select a target ship hull above first"),
            TypedSpecialCase(Items.WEAPON_BP, "vulcan", "Select a target weapon above first"),
            TypedSpecialCase(Items.FIGHTER_BP, "talon_wing", "Select a target fighter wing above first"),
            TypedSpecialCase(Items.INDUSTRY_BP, "fuelprod", "Select a target industry above first"),
            TypedSpecialCase(Items.MODSPEC, "heavyarmor", "Select a target hullmod above first")
        )
        for (tc in typedCases) {
            steps += Step { c ->
                UiDriver.setTextField("Search special item name or ID...", tc.specialId)
                c.frames(3)
            }
            steps += Step { c ->
                val specName = Global.getSettings().getSpecialItemSpec(tc.specialId)?.name ?: tc.specialId
                UiDriver.clickTableRow(specName, index = 0)
                c.frames(3)
            }
            steps += Step { c ->
                c.expect(
                    !UiDriver.isButtonEnabled("Add Special Item", exact = true),
                    "Add Special Item is DISABLED for '${tc.specialId}' until target data is picked"
                )
                c.expect(
                    UiDriver.hasText(tc.guardText),
                    "guard text '${tc.guardText}' shown for '${tc.specialId}'"
                )
                UiDriver.setTextField("Search target ", tc.targetId)
                c.frames(3)
            }
            steps += Step { c ->
                UiDriver.clickTableRow(tc.targetId, index = 0)
                c.frames(3)
            }
            steps += Step { c ->
                val special = SpecialItemData(tc.specialId, tc.targetId)
                st.specialQtyBefore = Global.getSector().playerFleet.cargo.getQuantity(CargoItemType.SPECIAL, special)
                c.expect(
                    UiDriver.isButtonEnabled("Add Special Item", exact = true),
                    "Add Special Item ENABLES for '${tc.specialId}' after picking '${tc.targetId}'"
                )
                UiDriver.clickButton("Add Special Item", exact = true)
                c.frames(3)
            }
            steps += Step { c ->
                val special = SpecialItemData(tc.specialId, tc.targetId)
                val after = Global.getSector().playerFleet.cargo.getQuantity(CargoItemType.SPECIAL, special)
                c.near(
                    after,
                    st.specialQtyBefore + 1f,
                    0.01f,
                    "Add Special Item spawns exact SpecialItemData('${tc.specialId}', '${tc.targetId}')"
                )
            }
        }

        // Check Custom Data TextField if any modded non-typed special item exists in active modset
        steps += Step { c ->
            UiDriver.setTextField("Search special item name or ID...", "")
            c.frames(3)
        }
        steps += Step { c ->
            val moddedSpec = CargoActions.getSpecialItems().firstOrNull {
                CargoActions.specialCategoryId(it) == "modded" && !CargoActions.requiresTypedData(it.id)
            }
            if (moddedSpec != null) {
                UiDriver.setTextField("Search special item name or ID...", moddedSpec.id)
                c.frames(3)
            } else {
                c.note("No modded non-typed special items loaded in test modset; optional custom data field skipped")
            }
        }
        steps += Step { c ->
            val moddedSpec = CargoActions.getSpecialItems().firstOrNull {
                CargoActions.specialCategoryId(it) == "modded" && !CargoActions.requiresTypedData(it.id)
            }
            if (moddedSpec != null) {
                UiDriver.clickTableRow(moddedSpec.name ?: moddedSpec.id, index = 0)
                c.frames(3)
            }
        }
        steps += Step { c ->
            val moddedSpec = CargoActions.getSpecialItems().firstOrNull {
                CargoActions.specialCategoryId(it) == "modded" && !CargoActions.requiresTypedData(it.id)
            }
            if (moddedSpec != null) {
                c.expect(
                    UiDriver.findTextField("Optional custom data") != null,
                    "modded special item displays optional custom data TextField"
                )
                UiDriver.setTextField("Optional custom data", "qa_custom_tag")
                c.frames(2)
            }
        }
        steps += Step { c ->
            val moddedSpec = CargoActions.getSpecialItems().firstOrNull {
                CargoActions.specialCategoryId(it) == "modded" && !CargoActions.requiresTypedData(it.id)
            }
            if (moddedSpec != null) {
                UiDriver.clickButton("Add Special Item", exact = true)
                c.frames(3)
            }
        }
        steps += Step { c ->
            if (UiDriver.isButtonEnabled("X", exact = true, index = 0)) {
                UiDriver.clickButton("X", exact = true, index = 0)
                c.frames(3)
            }
        }

        // =====================================================================
        // Remote Storage Manager: Dedicated Vault <-> Real Station Migration, Sync Home, Clear, & c.reload()
        // =====================================================================
        steps += Step { c ->
            val summary = StorageActions.getStorageSummary()
            c.expect(!summary.isFallbackPlayer && summary.market != null, "Remote Storage is backed by a valid storage market")
            c.expect(summary.isDedicatedVault, "Remote Storage is currently on Dedicated Isolated Vault before migration")
            c.expect(
                UiDriver.hasText("Station: ${StorageActions.VAULT_NAME} (${StorageActions.VAULT_LOCATION_LABEL})"),
                "Remote Storage readout displays Command Deck Storage (Isolated Vault)"
            )
            c.expect(summary.stackCount > 0, "Dedicated Vault has cargo stacks before migration (${summary.stackCount})")
            c.expect(summary.shipCount > 0, "Dedicated Vault has stored ships before migration (${summary.shipCount})")

            st.oldStorageMarketId = summary.market!!.id
            st.stacksBeforeMigrate = summary.stackCount
            st.shipsBeforeMigrate = summary.shipCount
            st.newStorageMarket = findAlternateStorageMarket(st.oldStorageMarketId)
            c.expect(st.newStorageMarket != null, "sector has an alternate Storage station market (${st.newStorageMarket?.name})")

            UiDriver.clickButton("Change Station...", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "Change Station... opens Storage Station Picker Dialog")
            c.expect(
                UiDriver.isChecked("Migrate cargo & ships", exact = true),
                "Migrate cargo & ships starts checked"
            )
            c.expect(
                !UiDriver.isButtonEnabled("Use Dedicated Vault", exact = true),
                "Use Dedicated Vault is disabled while already on Dedicated Vault"
            )
            val target = requireNotNull(st.newStorageMarket)
            UiDriver.setTextField("Search station, system, or faction...", target.name)
            c.frames(3)
        }
        steps += Step { c ->
            val target = requireNotNull(st.newStorageMarket)
            c.expect(UiDriver.findRow(target.name) != null, "Storage Picker search finds '${target.name}'")
            UiDriver.clickTableRow(target.name, index = 0)
            c.frames(3)
        }
        steps += Step { c ->
            val target = requireNotNull(st.newStorageMarket)
            val sector = Global.getSector()
            c.expect(!UiDriver.hasVisibleDialog(), "selecting real storage station closes picker Dialog")
            c.expect(!StorageActions.isUsingDedicatedVault(), "Storage switched off Dedicated Vault to real station")
            c.eq(
                sector.persistentData[StorageActions.KEY_STORAGE_MARKET_ID],
                target.id,
                "persistentData records new storage market ID '${target.id}'"
            )
            c.expect(UiDriver.hasText(target.name), "Remote Storage readout updates to '${target.name}'")

            val newCargo = target.getSubmarket(Submarkets.SUBMARKET_STORAGE)?.cargoNullOk
            val newStacks = newCargo?.stacksCopy?.size ?: 0
            val newShips = newCargo?.mothballedShips?.membersListCopy?.size ?: 0
            c.expect(
                newStacks >= st.stacksBeforeMigrate && newStacks > 0,
                "stored cargo stacks migrated cleanly from Dedicated Vault to real station ($newStacks >= ${st.stacksBeforeMigrate})"
            )
            c.expect(
                newShips >= st.shipsBeforeMigrate && newShips > 0,
                "stored ships migrated cleanly from Dedicated Vault to real station ($newShips >= ${st.shipsBeforeMigrate})"
            )

            val vaultCargo = dedicatedVaultCargo()
            c.eq(vaultCargo?.stacksCopy?.size ?: 0, 0, "Dedicated Vault cargo is empty after migration to real station")
            c.eq(vaultCargo?.mothballedShips?.membersListCopy?.size ?: 0, 0, "Dedicated Vault ships are empty after migration to real station")

            // Open Change Station... again and click 'Use Dedicated Vault' to migrate cleanly back
            UiDriver.clickButton("Change Station...", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "Change Station... reopens picker Dialog from real station")
            c.expect(
                UiDriver.isChecked("Migrate cargo & ships", exact = true),
                "Migrate cargo & ships remains checked for return migration"
            )
            c.expect(
                UiDriver.isButtonEnabled("Use Dedicated Vault", exact = true),
                "Use Dedicated Vault enables while bound to a real station"
            )
            UiDriver.clickButton("Use Dedicated Vault", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val target = requireNotNull(st.newStorageMarket)
            val sector = Global.getSector()
            c.expect(!UiDriver.hasVisibleDialog(), "clicking Use Dedicated Vault closes picker Dialog")
            c.expect(StorageActions.isUsingDedicatedVault(), "Use Dedicated Vault restores Dedicated Vault as active storage")
            c.expect(
                sector.persistentData[StorageActions.KEY_STORAGE_MARKET_ID] == null,
                "Use Dedicated Vault clears persistentData['cmddeck_storage_market_id']"
            )
            c.expect(
                UiDriver.hasText("${StorageActions.VAULT_NAME} (${StorageActions.VAULT_LOCATION_LABEL})"),
                "Remote Storage readout returns to Command Deck Storage (Isolated Vault)"
            )

            val vaultCargo = dedicatedVaultCargo()
            val vaultStacks = vaultCargo?.stacksCopy?.size ?: 0
            val vaultShips = vaultCargo?.mothballedShips?.membersListCopy?.size ?: 0
            c.expect(
                vaultStacks >= st.stacksBeforeMigrate && vaultStacks > 0,
                "stored cargo stacks migrated cleanly back to Dedicated Vault ($vaultStacks >= ${st.stacksBeforeMigrate})"
            )
            c.expect(
                vaultShips >= st.shipsBeforeMigrate && vaultShips > 0,
                "stored ships migrated cleanly back to Dedicated Vault ($vaultShips >= ${st.shipsBeforeMigrate})"
            )

            val stationCargo = target.getSubmarket(Submarkets.SUBMARKET_STORAGE)?.cargoNullOk
            c.eq(stationCargo?.stacksCopy?.size ?: 0, 0, "real station cargo is empty after migrating back to Dedicated Vault")
            c.eq(stationCargo?.mothballedShips?.membersListCopy?.size ?: 0, 0, "real station ships are empty after migrating back to Dedicated Vault")

            // Toggle Sync Storage with Home ON -> OFF
            c.expect(!UiDriver.isChecked("Sync Storage with Home", exact = true), "Sync Storage with Home starts unchecked")
            UiDriver.toggleCheckbox("Sync Storage with Home", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Sync Storage with Home", exact = true), "Sync Storage with Home toggles ON")
            c.eq(
                Global.getSector().persistentData[StorageActions.KEY_STORAGE_SYNC_HOME],
                true,
                "persistentData['cmddeck_storage_sync_home'] == true when Sync checked"
            )
            UiDriver.toggleCheckbox("Sync Storage with Home", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.isChecked("Sync Storage with Home", exact = true), "Sync Storage with Home toggles OFF")
            c.eq(
                Global.getSector().persistentData[StorageActions.KEY_STORAGE_SYNC_HOME],
                false,
                "persistentData['cmddeck_storage_sync_home'] == false when Sync unchecked"
            )

            // Clear Cargo: Cancel then Confirm -> 0 stacks
            c.expect(UiDriver.isButtonEnabled("Clear Cargo", exact = true), "Clear Cargo is enabled when storage has stacks")
            UiDriver.clickButton("Clear Cargo", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "Clear Cargo opens confirm Dialog")
            UiDriver.cancelDialog()
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "Cancel closes Clear Cargo Dialog")
            c.expect((currentStorageCargo()?.stacksCopy?.size ?: 0) > 0, "Canceling Clear Cargo preserves stored stacks")
            UiDriver.clickButton("Clear Cargo", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "Clear Cargo reopens confirm Dialog for Confirm")
            UiDriver.confirmDialog("Clear")
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "Confirm closes Clear Cargo Dialog")
            c.eq(currentStorageCargo()?.stacksCopy?.size ?: -1, 0, "Confirming Clear Cargo empties storage to 0 stacks")
            c.expect(UiDriver.hasText("Stored Cargo: 0 stacks"), "UI readout updates to 'Stored Cargo: 0 stacks'")
            c.expect(!UiDriver.isButtonEnabled("Clear Cargo", exact = true), "Clear Cargo disables when storage has 0 stacks")

            // Clear Ships: Cancel then Confirm -> 0 ships
            c.expect(UiDriver.isButtonEnabled("Clear Ships", exact = true), "Clear Ships is enabled when storage has ships")
            UiDriver.clickButton("Clear Ships", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "Clear Ships opens confirm Dialog")
            UiDriver.cancelDialog()
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "Cancel closes Clear Ships Dialog")
            c.expect(currentStorageShipCount() > 0, "Canceling Clear Ships preserves stored ships")
            UiDriver.clickButton("Clear Ships", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "Clear Ships reopens confirm Dialog for Confirm")
            UiDriver.confirmDialog("Clear")
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "Confirm closes Clear Ships Dialog")
            c.eq(currentStorageShipCount(), 0, "Confirming Clear Ships empties storage to 0 ships")
            c.expect(UiDriver.hasText("Stored Ships: 0"), "UI readout updates to 'Stored Ships: 0'")
            c.expect(!UiDriver.isButtonEnabled("Clear Ships", exact = true), "Clear Ships disables when storage has 0 ships")

            // Deposit 100 Metals + 1 Ship into Dedicated Vault via real UI and verify XStream c.reload() survival
            UiDriver.clickSubMode("Commodities", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.toggleCheckbox("Storage", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.setTextField("Search commodity name or ID...", "metals")
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickTableRow("Metals", index = 0)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.submitNumberField("Commodity Qty", "100")
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickButton("Add", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(
                currentStorageCargo()?.getCommodityQuantity(Commodities.METALS)?.roundToInt() ?: 0,
                100,
                "deposited 100 Metals into Dedicated Vault before c.reload()"
            )
            UiDriver.selectTab(CommandDeckTab.FLEET)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickSubMode("Ship Spawner & Derelicts", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.toggleCheckbox("Storage", exact = true, index = 0)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickButton("Add Ship", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val vaultShips = currentStorageCargo()?.mothballedShips?.membersListCopy ?: emptyList()
            c.eq(vaultShips.size, 1, "deposited 1 ship into Dedicated Vault before c.reload()")
            val storedShip = vaultShips.firstOrNull()
            if (storedShip != null) {
                c.put("cargo_vault_reload_ship_id", storedShip.id)
                c.put("cargo_vault_reload_ship_hull", storedShip.hullId)
            }
            UiDriver.closeMenu(c)
        }
        // Save & reload in-process to verify XStream serialization of vanilla LocationToken vault + contents
        steps += Step { c -> c.reload() }
        steps += Step { c -> UiDriver.openMenu(c) }
        steps += Step { c ->
            UiDriver.selectTab(CommandDeckTab.CARGO)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.clickSubMode("Specials & Storage", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val summary = StorageActions.getStorageSummary()
            c.expect(summary.isDedicatedVault, "Dedicated Vault stays active after c.reload()")
            c.eq(summary.market?.id, StorageActions.VAULT_MARKET_ID, "Dedicated Vault market ID survives c.reload()")
            c.expect(
                Global.getSector().economy.marketsCopy.none { it.id == StorageActions.VAULT_MARKET_ID },
                "Dedicated Vault remains absent from sector.economy after c.reload()"
            )
            c.eq(
                currentStorageCargo()?.getCommodityQuantity(Commodities.METALS)?.roundToInt() ?: 0,
                100,
                "100 Metals in Dedicated Vault survived XStream c.reload()"
            )
            val reloadedShips = currentStorageCargo()?.mothballedShips?.membersListCopy ?: emptyList()
            val expectedShipId = c.get("cargo_vault_reload_ship_id") as? String
            val expectedHullId = c.get("cargo_vault_reload_ship_hull") as? String
            c.eq(reloadedShips.size, 1, "1 mothballed ship in Dedicated Vault survived XStream c.reload()")
            c.expect(
                expectedShipId != null && reloadedShips.any { it.id == expectedShipId && it.hullId == expectedHullId },
                "exact stored ship ($expectedHullId) in Dedicated Vault survived XStream c.reload()"
            )
            c.expect(
                UiDriver.hasText("${StorageActions.VAULT_NAME} (${StorageActions.VAULT_LOCATION_LABEL})"),
                "Remote Storage UI displays Command Deck Storage (Isolated Vault) after c.reload()"
            )
            c.expect(UiDriver.hasText("Stored Cargo: 1 stacks"), "UI shows 'Stored Cargo: 1 stacks' after c.reload()")
            c.expect(UiDriver.hasText("Stored Ships: 1"), "UI shows 'Stored Ships: 1' after c.reload()")

            // Clean up reload test payload via real UI so Dedicated Vault ends empty for order-independence
            UiDriver.clickButton("Clear Cargo", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.confirmDialog("Clear")
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(currentStorageCargo()?.stacksCopy?.size ?: -1, 0, "post-reload Clear Cargo empties Dedicated Vault")
            UiDriver.clickButton("Clear Ships", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            UiDriver.confirmDialog("Clear")
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(currentStorageShipCount(), 0, "post-reload Clear Ships empties Dedicated Vault")
            UiDriver.closeMenu(c)
        }

        return steps
    }

    private fun readAllChipCount(): Int {
        val fc = UiDriver.findCheckbox("All (", exact = false)
            ?: error("CargoTabTests: could not find 'All (N)' chip")
        val text = fc.text ?: fc.findAll { it.component is LabelAPI }.mapNotNull { it.text }.joinToString(" ")
        val match = ALL_CHIP_COUNT_REGEX.find(text)
            ?: error("CargoTabTests: could not parse count from '$text'")
        return match.groupValues[1].toInt()
    }

    /**
     * Locates an actual StarUI `Checkbox` (excluding `AreaCheckbox` sub-mode tabs such as
     * `"Fighter Wings"` and `"Weapons"` that share labels with Mode 3D blueprint checkboxes).
     */
    private fun findRealCheckbox(label: String): FoundComponent {
        val matches = UiDriver.findCheckboxes(label, exact = true).filter { it.kind == "Checkbox" }
        return matches.firstOrNull()
            ?: error(
                "CargoTabTests: real Checkbox '$label' not found " +
                    "(matches=${UiDriver.findCheckboxes(label, exact = true).map { it.kind }})"
            )
    }

    private fun toggleRealCheckbox(label: String) {
        UiDriver.dispatchClick(findRealCheckbox(label))
    }

    private fun isRealCheckboxChecked(label: String): Boolean =
        (findRealCheckbox(label).component as ButtonAPI).isChecked

    private fun playerCommodity(commodityId: String): Int =
        Global.getSector().playerFleet.cargo.getCommodityQuantity(commodityId).roundToInt()

    private fun playerWeapon(weaponId: String): Int =
        Global.getSector().playerFleet.cargo.getNumWeapons(weaponId)

    private fun playerWing(wingId: String): Int =
        Global.getSector().playerFleet.cargo.getNumFighters(wingId)

    private fun currentStorageCargo(): CargoAPI? =
        StorageActions.resolveStorageEntity()?.market?.getSubmarket(Submarkets.SUBMARKET_STORAGE)?.cargo

    private fun dedicatedVaultCargo(): CargoAPI? =
        (Global.getSector().persistentData[StorageActions.KEY_VAULT_ENTITY] as? SectorEntityToken)
            ?.market?.getSubmarket(Submarkets.SUBMARKET_STORAGE)?.cargoNullOk

    private fun currentStorageShipCount(): Int =
        StorageActions.resolveStorageEntity()?.market?.getSubmarket(Submarkets.SUBMARKET_STORAGE)
            ?.cargoNullOk?.mothballedShips?.membersListCopy?.size ?: 0

    private fun hasBpTag(tags: Set<String>?): Boolean =
        !tags.isNullOrEmpty() && tags.any { it.endsWith("_bp") }

    private fun findAlternateStorageMarket(currentMarketId: String): MarketAPI? {
        val markets = StorageActions.getAvailableStorageMarkets()
        val candidates = markets.filter { it.id != currentMarketId && !it.name.isNullOrBlank() }
        // Prefer a market with a unique name so searching by name matches one unambiguous row
        return candidates.firstOrNull { candidate ->
            markets.count { it.name.equals(candidate.name, ignoreCase = true) } == 1
        } ?: candidates.firstOrNull()
    }
}
