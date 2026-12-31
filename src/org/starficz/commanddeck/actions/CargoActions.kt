package org.starficz.commanddeck.actions

import com.fs.starfarer.api.GameState
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.CargoAPI
import com.fs.starfarer.api.campaign.CargoAPI.CargoItemType
import com.fs.starfarer.api.campaign.SpecialItemData
import com.fs.starfarer.api.campaign.SpecialItemSpecAPI
import com.fs.starfarer.api.campaign.econ.CommoditySpecAPI
import com.fs.starfarer.api.combat.ShipAPI.HullSize
import com.fs.starfarer.api.combat.ShipHullSpecAPI.ShipTypeHints
import com.fs.starfarer.api.combat.WeaponAPI.WeaponType
import com.fs.starfarer.api.impl.PlayerFleetPersonnelTracker
import com.fs.starfarer.api.impl.campaign.ids.Commodities
import com.fs.starfarer.api.impl.campaign.ids.Items
import com.fs.starfarer.api.impl.campaign.ids.Tags
import com.fs.starfarer.api.loading.FighterWingSpecAPI
import com.fs.starfarer.api.loading.HullModSpecAPI
import com.fs.starfarer.api.loading.WeaponSpecAPI
import org.starficz.commanddeck.state.CommandDeckFeedback
import org.starficz.commanddeck.ui.formatInt
import org.starficz.starui.vanilla.VanillaColors
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Backend actions for Domain 3 (Cargo, Equipment & Blueprints):
 * AddItem, AllCommodities, AddWeapon, AllWeapons, AddWing, AllWings,
 * AddHullmod, AllHullmods, AddSpecial, AllBlueprints.
 */
object CargoActions {
    enum class CargoTarget(val id: String, val label: String) {
        PLAYER("player", "Player Cargo"),
        STORAGE("storage", "Storage")
    }

    val TYPED_DATA_SPECIAL_IDS: Set<String> = setOf(
        Items.SHIP_BP,
        Items.WEAPON_BP,
        Items.FIGHTER_BP,
        Items.INDUSTRY_BP,
        Items.MODSPEC
    )

    private val VANILLA_COLONY_ITEM_IDS: Set<String> = setOf(
        Items.CORRUPTED_NANOFORGE,
        Items.PRISTINE_NANOFORGE,
        Items.SYNCHROTRON,
        Items.ORBITAL_FUSION_LAMP,
        Items.MANTLE_BORE,
        Items.CATALYTIC_CORE,
        Items.SOIL_NANITES,
        Items.BIOFACTORY_EMBRYO,
        Items.FULLERENE_SPOOL,
        Items.PLASMA_DYNAMO,
        Items.CRYOARITHMETIC_ENGINE,
        Items.DRONE_REPLICATOR,
        Items.DEALMAKER_HOLOSUITE,
        Items.CORONAL_PORTAL
    )

    private val HIDDEN_WEAPON_TYPES: Set<WeaponType> = setOf(
        WeaponType.DECORATIVE,
        WeaponType.SYSTEM,
        WeaponType.STATION_MODULE,
        WeaponType.LAUNCH_BAY,
        WeaponType.BUILT_IN
    )

    data class SpecialDataOption(
        val id: String,
        val name: String,
        val subtitle: String
    )

    data class BlueprintPreview(
        val ships: Int,
        val wings: Int,
        val weapons: Int,
        val industries: Int
    ) {
        val total: Int get() = ships + wings + weapons + industries
    }

    fun resolveCargo(target: CargoTarget, createIfMissing: Boolean = true): Pair<CargoAPI, String>? {
        val sector = Global.getSector()
        if (Global.getCurrentState() != GameState.CAMPAIGN || sector == null) return null
        return when (target) {
            CargoTarget.PLAYER -> {
                val cargo = sector.playerFleet?.cargo ?: return null
                cargo to "Player Cargo"
            }
            CargoTarget.STORAGE -> {
                val cargo = StorageActions.getStorageCargo(createIfMissing = createIfMissing) ?: return null
                val name = StorageActions.getStorageSummary().stationName
                cargo to name
            }
        }
    }

    // -------------------------------------------------------------------------
    // Commodities (AddItem / AllCommodities)
    // -------------------------------------------------------------------------

    fun getCommodities(includeMeta: Boolean): List<CommoditySpecAPI> {
        val specs = try {
            Global.getSettings().allCommoditySpecs ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
        return specs
            .asSequence()
            .filter { includeMeta || !it.isMeta }
            .sortedBy { it.name?.lowercase(Locale.ROOT) ?: it.id }
            .toList()
    }

    fun commodityCategory(spec: CommoditySpecAPI): String {
        if (spec.hasTag(Commodities.TAG_AI_CORE) ||
            spec.id == Commodities.ALPHA_CORE ||
            spec.id == Commodities.BETA_CORE ||
            spec.id == Commodities.GAMMA_CORE
        ) {
            return "ai"
        }
        if (spec.isPersonnel || spec.hasTag(Commodities.TAG_PERSONNEL)) {
            return "personnel"
        }
        if (spec.isExotic ||
            spec.isNonEcon ||
            spec.hasTag(Commodities.TAG_LUXURY) ||
            spec.id == Commodities.DRUGS ||
            spec.id == Commodities.ORGANS ||
            spec.id == Commodities.HAND_WEAPONS
        ) {
            return "illegal"
        }
        return "resources"
    }

    fun getOwnedCommodityCount(commodityId: String, target: CargoTarget): Int {
        val cargo = resolveCargo(target, createIfMissing = false)?.first ?: return 0
        return cargo.getCommodityQuantity(commodityId).roundToInt()
    }

    fun addCommodity(commodityId: String, delta: Int, target: CargoTarget) {
        if (delta == 0) return
        val resolved = resolveCargo(target)
        if (resolved == null) {
            CommandDeckFeedback.reportError("Target cargo is unavailable.")
            return
        }
        val (cargo, destLabel) = resolved
        val spec = try {
            Global.getSettings().getCommoditySpec(commodityId)
        } catch (_: Throwable) {
            null
        }
        val name = spec?.name ?: commodityId
        if (delta > 0) {
            cargo.addCommodity(commodityId, delta.toFloat())
            syncPlayerCommodityState(target, commodityId)
            CommandDeckFeedback.reportSuccess("Added ${formatInt(delta)} $name to $destLabel.")
        } else {
            val owned = cargo.getCommodityQuantity(commodityId)
            val toRemove = min((-delta).toFloat(), owned)
            if (toRemove <= 0f) {
                CommandDeckFeedback.reportError("No $name in $destLabel to remove.")
                return
            }
            cargo.removeCommodity(commodityId, toRemove)
            syncPlayerCommodityState(target, commodityId)
            CommandDeckFeedback.reportSuccess("Removed ${formatInt(toRemove.roundToInt())} $name from $destLabel.")
        }
    }

    private fun syncPlayerCommodityState(target: CargoTarget, commodityId: String?) {
        if (target != CargoTarget.PLAYER) return
        if (commodityId == null || commodityId == Commodities.MARINES) {
            try {
                PlayerFleetPersonnelTracker.getInstance().update()
            } catch (_: Throwable) {
                // Ignore if tracker unavailable outside campaign.
            }
            PlayerActions.onMarineStateChanged?.invoke()
        }
        if (commodityId == null || commodityId == Commodities.CREW) {
            Global.getSector()?.playerFleet?.forceSync()
        }
        if (commodityId == null ||
            commodityId == Commodities.MARINES ||
            commodityId == Commodities.CREW ||
            commodityId == Commodities.SUPPLIES ||
            commodityId == Commodities.FUEL
        ) {
            PlayerActions.onPlayerStateChanged?.invoke()
        }
    }

    fun requestStockAllCommodities(targetStack: Int, target: CargoTarget, includeMeta: Boolean) {
        if (target == CargoTarget.PLAYER) {
            CommandDeckFeedback.confirm(
                message = "Stock ${formatInt(targetStack)} of every commodity in Player Cargo?",
                highlightTerms = listOf(formatInt(targetStack) to VanillaColors.highlight),
                consequence = "Overloads fleet cargo and lowers burn speed. Storage is recommended.",
                confirmLabel = "Stock All"
            ) {
                stockAllCommodities(targetStack, CargoTarget.PLAYER, includeMeta)
            }
        } else {
            stockAllCommodities(targetStack, CargoTarget.STORAGE, includeMeta)
        }
    }

    fun stockAllCommodities(targetStack: Int, target: CargoTarget, includeMeta: Boolean) {
        val resolved = resolveCargo(target)
        if (resolved == null) {
            CommandDeckFeedback.reportError("Target cargo is unavailable.")
            return
        }
        val (cargo, destLabel) = resolved
        val clamped = targetStack.coerceIn(1, 100_000)
        val commodities = getCommodities(includeMeta)
        var toppedUp = 0
        for (spec in commodities) {
            val current = cargo.getQuantity(CargoItemType.RESOURCES, spec.id).roundToInt()
            val delta = clamped - current
            if (delta > 0) {
                cargo.addItems(CargoItemType.RESOURCES, spec.id, delta.toFloat())
                toppedUp++
            }
        }
        if (toppedUp > 0) {
            syncPlayerCommodityState(target, null)
        }
        CommandDeckFeedback.reportSuccess(
            "Stocked $toppedUp commodities to ${formatInt(clamped)} each in $destLabel."
        )
    }

    // -------------------------------------------------------------------------
    // Weapons (AddWeapon / AllWeapons)
    // -------------------------------------------------------------------------

    fun getWeapons(includeHidden: Boolean): List<WeaponSpecAPI> {
        val specs = try {
            Global.getSettings().allWeaponSpecs ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
        return specs
            .asSequence()
            .filter { spec ->
                if (includeHidden) {
                    true
                } else {
                    spec.type !in HIDDEN_WEAPON_TYPES &&
                        !(spec.hasTag(Tags.NO_DROP) && spec.hasTag(Tags.WEAPON_NO_SELL))
                }
            }
            .sortedBy { it.weaponName?.lowercase(Locale.ROOT) ?: it.weaponId }
            .toList()
    }

    fun getOwnedWeaponCount(weaponId: String, target: CargoTarget): Int {
        val cargo = resolveCargo(target, createIfMissing = false)?.first ?: return 0
        return cargo.getNumWeapons(weaponId)
    }

    fun addWeapon(weaponId: String, delta: Int, target: CargoTarget) {
        if (delta == 0) return
        val resolved = resolveCargo(target)
        if (resolved == null) {
            CommandDeckFeedback.reportError("Target cargo is unavailable.")
            return
        }
        val (cargo, destLabel) = resolved
        val name = try {
            Global.getSettings().getWeaponSpec(weaponId)?.weaponName ?: weaponId
        } catch (_: Throwable) {
            weaponId
        }
        if (delta > 0) {
            cargo.addWeapons(weaponId, delta)
            CommandDeckFeedback.reportSuccess("Added ${formatInt(delta)}x $name to $destLabel.")
        } else {
            val owned = cargo.getNumWeapons(weaponId)
            val toRemove = min(-delta, owned)
            if (toRemove <= 0) {
                CommandDeckFeedback.reportError("No $name in $destLabel to remove.")
                return
            }
            cargo.removeWeapons(weaponId, toRemove)
            CommandDeckFeedback.reportSuccess("Removed ${formatInt(toRemove)}x $name from $destLabel.")
        }
    }

    fun requestStockAllWeapons(targetStack: Int, target: CargoTarget, includeHidden: Boolean) {
        if (target == CargoTarget.PLAYER) {
            CommandDeckFeedback.confirm(
                message = "Stock ${formatInt(targetStack)} of every weapon in Player Cargo?",
                highlightTerms = listOf(formatInt(targetStack) to VanillaColors.highlight),
                consequence = "Adds hundreds of weapon stacks to fleet cargo. Storage is recommended.",
                confirmLabel = "Stock All"
            ) {
                stockAllWeapons(targetStack, CargoTarget.PLAYER, includeHidden)
            }
        } else {
            stockAllWeapons(targetStack, CargoTarget.STORAGE, includeHidden)
        }
    }

    /**
     * AllWeapons: tops up every weapon to targetStack with strict delta > 0 guard.
     */
    fun stockAllWeapons(targetStack: Int, target: CargoTarget, includeHidden: Boolean) {
        val resolved = resolveCargo(target)
        if (resolved == null) {
            CommandDeckFeedback.reportError("Target cargo is unavailable.")
            return
        }
        val (cargo, destLabel) = resolved
        val clamped = targetStack.coerceIn(1, 10_000)
        val ids = if (includeHidden) {
            Global.getSector()?.allWeaponIds ?: getWeapons(true).map { it.weaponId }
        } else {
            getWeapons(false).map { it.weaponId }
        }
        var toppedUp = 0
        for (id in ids) {
            val delta = clamped - cargo.getNumWeapons(id)
            if (delta > 0) {
                try {
                    cargo.addWeapons(id, delta)
                    toppedUp++
                } catch (_: Throwable) {
                    // Skip broken mod weapon specs cleanly.
                }
            }
        }
        CommandDeckFeedback.reportSuccess(
            "Stocked $toppedUp weapon types to ${formatInt(clamped)} each in $destLabel."
        )
    }

    // -------------------------------------------------------------------------
    // Fighter Wings (AddWing / AllWings)
    // -------------------------------------------------------------------------

    fun getWings(includeNonStandard: Boolean): List<FighterWingSpecAPI> {
        val specs = try {
            Global.getSettings().allFighterWingSpecs ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
        return specs
            .asSequence()
            .filter { spec ->
                if (includeNonStandard) {
                    true
                } else {
                    val opCost = try {
                        spec.getOpCost(null)
                    } catch (_: Throwable) {
                        0f
                    }
                    spec.role != null &&
                        opCost > 0f &&
                        !(spec.hasTag(Tags.WING_NO_DROP) && spec.hasTag(Tags.WING_NO_SELL))
                }
            }
            .sortedBy { it.wingName?.lowercase(Locale.ROOT) ?: it.id }
            .toList()
    }

    fun getOwnedWingCount(wingId: String, target: CargoTarget): Int {
        val cargo = resolveCargo(target, createIfMissing = false)?.first ?: return 0
        return cargo.getNumFighters(wingId)
    }

    fun addWing(wingId: String, delta: Int, target: CargoTarget) {
        if (delta == 0) return
        val resolved = resolveCargo(target)
        if (resolved == null) {
            CommandDeckFeedback.reportError("Target cargo is unavailable.")
            return
        }
        val (cargo, destLabel) = resolved
        val name = try {
            Global.getSettings().getFighterWingSpec(wingId)?.wingName ?: wingId
        } catch (_: Throwable) {
            wingId
        }
        if (delta > 0) {
            cargo.addFighters(wingId, delta)
            CommandDeckFeedback.reportSuccess("Added ${formatInt(delta)}x $name LPC to $destLabel.")
        } else {
            val owned = cargo.getNumFighters(wingId)
            val toRemove = min(-delta, owned)
            if (toRemove <= 0) {
                CommandDeckFeedback.reportError("No $name LPCs in $destLabel to remove.")
                return
            }
            cargo.removeFighters(wingId, toRemove)
            CommandDeckFeedback.reportSuccess("Removed ${formatInt(toRemove)}x $name LPC from $destLabel.")
        }
    }

    fun requestStockAllWings(targetStack: Int, target: CargoTarget, includeNonStandard: Boolean) {
        if (target == CargoTarget.PLAYER) {
            CommandDeckFeedback.confirm(
                message = "Stock ${formatInt(targetStack)} of every fighter wing in Player Cargo?",
                highlightTerms = listOf(formatInt(targetStack) to VanillaColors.highlight),
                consequence = "Adds all fighter wing stacks to fleet cargo. Storage is recommended.",
                confirmLabel = "Stock All"
            ) {
                stockAllWings(targetStack, CargoTarget.PLAYER, includeNonStandard)
            }
        } else {
            stockAllWings(targetStack, CargoTarget.STORAGE, includeNonStandard)
        }
    }

    fun stockAllWings(targetStack: Int, target: CargoTarget, includeNonStandard: Boolean) {
        val resolved = resolveCargo(target)
        if (resolved == null) {
            CommandDeckFeedback.reportError("Target cargo is unavailable.")
            return
        }
        val (cargo, destLabel) = resolved
        val clamped = targetStack.coerceIn(1, 1_000)
        val ids = if (includeNonStandard) {
            Global.getSector()?.allFighterWingIds ?: getWings(true).map { it.id }
        } else {
            getWings(false).map { it.id }
        }
        var toppedUp = 0
        for (id in ids) {
            val delta = clamped - cargo.getNumFighters(id)
            if (delta > 0) {
                try {
                    cargo.addFighters(id, delta)
                    toppedUp++
                } catch (_: Throwable) {
                    // Skip broken mod wing specs cleanly.
                }
            }
        }
        CommandDeckFeedback.reportSuccess(
            "Stocked $toppedUp fighter wing types to ${formatInt(clamped)} each in $destLabel."
        )
    }

    // -------------------------------------------------------------------------
    // Hullmods (AddHullmod / AllHullmods)
    // -------------------------------------------------------------------------

    fun getHullmods(includeHidden: Boolean): List<HullModSpecAPI> {
        val specs = try {
            Global.getSettings().allHullModSpecs ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
        return specs
            .asSequence()
            .filter { includeHidden || (!it.isHidden && !it.isHiddenEverywhere) }
            .sortedBy { it.displayName?.lowercase(Locale.ROOT) ?: it.id }
            .toList()
    }

    fun isHullmodKnown(spec: HullModSpecAPI): Boolean {
        if (spec.isAlwaysUnlocked) return true
        return Global.getSector()?.characterData?.knowsHullMod(spec.id) == true
    }

    fun addHullmodModspec(hullmodId: String, target: CargoTarget) {
        val resolved = resolveCargo(target)
        if (resolved == null) {
            CommandDeckFeedback.reportError("Target cargo is unavailable.")
            return
        }
        val (cargo, destLabel) = resolved
        val name = try {
            Global.getSettings().getHullModSpec(hullmodId)?.displayName ?: hullmodId
        } catch (_: Throwable) {
            hullmodId
        }
        cargo.addHullmods(hullmodId, 1)
        CommandDeckFeedback.reportSuccess("Added $name modspec to $destLabel.")
    }

    fun learnHullmod(hullmodId: String) {
        val data = Global.getSector()?.characterData
        if (data == null) {
            CommandDeckFeedback.reportError("Player character data unavailable.")
            return
        }
        val name = try {
            Global.getSettings().getHullModSpec(hullmodId)?.displayName ?: hullmodId
        } catch (_: Throwable) {
            hullmodId
        }
        data.addHullMod(hullmodId)
        CommandDeckFeedback.reportSuccess("Learned hullmod: $name.")
    }

    fun unlearnHullmod(hullmodId: String) {
        val data = Global.getSector()?.characterData
        if (data == null) {
            CommandDeckFeedback.reportError("Player character data unavailable.")
            return
        }
        val spec = try {
            Global.getSettings().getHullModSpec(hullmodId)
        } catch (_: Throwable) {
            null
        }
        if (spec?.isAlwaysUnlocked == true) {
            CommandDeckFeedback.reportError("${spec.displayName} is always unlocked and cannot be unlearned.")
            return
        }
        val name = spec?.displayName ?: hullmodId
        data.removeHullMod(hullmodId)
        CommandDeckFeedback.reportSuccess("Unlearned hullmod: $name.")
    }

    fun countLockedHullmods(): Int {
        val data = Global.getSector()?.characterData ?: return 0
        return getHullmods(includeHidden = false).count { spec ->
            !spec.isAlwaysUnlocked && !data.knowsHullMod(spec.id)
        }
    }

    fun unlockAllHullmods() {
        val data = Global.getSector()?.characterData
        if (data == null) {
            CommandDeckFeedback.reportError("Player character data unavailable.")
            return
        }
        var unlocked = 0
        for (spec in getHullmods(includeHidden = false)) {
            if (!spec.isAlwaysUnlocked && !data.knowsHullMod(spec.id)) {
                data.addHullMod(spec.id)
                unlocked++
            }
        }
        CommandDeckFeedback.reportSuccess("Unlocked $unlocked hullmods for this campaign.")
    }

    // -------------------------------------------------------------------------
    // Blueprints (AllBlueprints)
    // -------------------------------------------------------------------------

    fun previewBlueprints(
        includeShips: Boolean,
        includeWings: Boolean,
        includeWeapons: Boolean,
        includeIndustries: Boolean,
        learnableOnly: Boolean,
        factionId: String?
    ): BlueprintPreview {
        val sector = Global.getSector() ?: return BlueprintPreview(0, 0, 0, 0)
        val player = sector.playerFaction ?: return BlueprintPreview(0, 0, 0, 0)
        val filterFaction = factionId?.let { sector.getFaction(it) }
        val settings = Global.getSettings()

        var ships = 0
        if (includeShips) {
            for (spec in settings.allShipHullSpecs ?: emptyList()) {
                if (spec.hullSize == HullSize.FIGHTER || spec.hullSize == HullSize.DEFAULT) continue
                if (spec.isDHull || spec.isDefaultDHull) continue
                if (spec.hints.contains(ShipTypeHints.STATION) || spec.hints.contains(ShipTypeHints.MODULE)) continue
                if (learnableOnly && !hasBpTag(spec.tags)) continue
                if (filterFaction != null && !filterFaction.knowsShip(spec.hullId)) continue
                if (!player.knowsShip(spec.hullId)) ships++
            }
        }

        var wings = 0
        if (includeWings) {
            for (spec in settings.allFighterWingSpecs ?: emptyList()) {
                if (learnableOnly && !hasBpTag(spec.tags)) continue
                if (filterFaction != null && !filterFaction.knowsFighter(spec.id)) continue
                if (!player.knowsFighter(spec.id)) wings++
            }
        }

        var weapons = 0
        if (includeWeapons) {
            for (spec in settings.allWeaponSpecs ?: emptyList()) {
                if (spec.type in HIDDEN_WEAPON_TYPES) continue
                if (learnableOnly && !hasBpTag(spec.tags)) continue
                if (filterFaction != null && !filterFaction.knowsWeapon(spec.weaponId)) continue
                if (!player.knowsWeapon(spec.weaponId)) weapons++
            }
        }

        var industries = 0
        if (includeIndustries) {
            for (spec in settings.allIndustrySpecs ?: emptyList()) {
                if (filterFaction != null && !filterFaction.knowsIndustry(spec.id)) continue
                if (!player.knowsIndustry(spec.id)) industries++
            }
        }

        return BlueprintPreview(ships = ships, wings = wings, weapons = weapons, industries = industries)
    }

    fun unlockBlueprints(
        includeShips: Boolean,
        includeWings: Boolean,
        includeWeapons: Boolean,
        includeIndustries: Boolean,
        learnableOnly: Boolean,
        factionId: String?
    ) {
        val sector = Global.getSector()
        val player = sector?.playerFaction
        if (Global.getCurrentState() != GameState.CAMPAIGN || sector == null || player == null) {
            CommandDeckFeedback.reportError("No active campaign.")
            return
        }
        val filterFaction = factionId?.let { sector.getFaction(it) }
        val settings = Global.getSettings()

        var ships = 0
        if (includeShips) {
            for (spec in settings.allShipHullSpecs ?: emptyList()) {
                if (spec.hullSize == HullSize.FIGHTER || spec.hullSize == HullSize.DEFAULT) continue
                if (spec.isDHull || spec.isDefaultDHull) continue
                if (spec.hints.contains(ShipTypeHints.STATION) || spec.hints.contains(ShipTypeHints.MODULE)) continue
                if (learnableOnly && !hasBpTag(spec.tags)) continue
                if (filterFaction != null && !filterFaction.knowsShip(spec.hullId)) continue
                if (!player.knowsShip(spec.hullId)) {
                    player.addKnownShip(spec.hullId, true)
                    ships++
                }
            }
        }

        var wings = 0
        if (includeWings) {
            for (spec in settings.allFighterWingSpecs ?: emptyList()) {
                if (learnableOnly && !hasBpTag(spec.tags)) continue
                if (filterFaction != null && !filterFaction.knowsFighter(spec.id)) continue
                if (!player.knowsFighter(spec.id)) {
                    player.addKnownFighter(spec.id, true)
                    wings++
                }
            }
        }

        var weapons = 0
        if (includeWeapons) {
            for (spec in settings.allWeaponSpecs ?: emptyList()) {
                if (spec.type in HIDDEN_WEAPON_TYPES) continue
                if (learnableOnly && !hasBpTag(spec.tags)) continue
                if (filterFaction != null && !filterFaction.knowsWeapon(spec.weaponId)) continue
                if (!player.knowsWeapon(spec.weaponId)) {
                    player.addKnownWeapon(spec.weaponId, true)
                    weapons++
                }
            }
        }

        var industries = 0
        if (includeIndustries) {
            for (spec in settings.allIndustrySpecs ?: emptyList()) {
                if (filterFaction != null && !filterFaction.knowsIndustry(spec.id)) continue
                if (!player.knowsIndustry(spec.id)) {
                    player.addKnownIndustry(spec.id)
                    industries++
                }
            }
        }

        val total = ships + wings + weapons + industries
        val scopeLabel = filterFaction?.displayName ?: "all factions"
        if (total == 0) {
            CommandDeckFeedback.reportSuccess("No new blueprints to unlock for $scopeLabel.")
        } else {
            CommandDeckFeedback.reportSuccess(
                "Unlocked $total blueprints ($ships ships, $wings wings, $weapons weapons, $industries industries) from $scopeLabel."
            )
        }
    }

    /**
     * Public hook function wired to CommandDeckHooks.onUnlockFactionBlueprints in Wave 3.
     */
    fun unlockFactionBlueprints(factionId: String) {
        unlockBlueprints(
            includeShips = true,
            includeWings = true,
            includeWeapons = true,
            includeIndustries = true,
            learnableOnly = false,
            factionId = factionId
        )
    }

    // -------------------------------------------------------------------------
    // Special Items (AddSpecial)
    // -------------------------------------------------------------------------

    fun getSpecialItems(): List<SpecialItemSpecAPI> {
        val specs = try {
            Global.getSettings().allSpecialItemSpecs ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
        return specs.sortedBy { it.name?.lowercase(Locale.ROOT) ?: it.id }
    }

    fun requiresTypedData(specialId: String): Boolean = specialId in TYPED_DATA_SPECIAL_IDS

    fun specialCategoryId(spec: SpecialItemSpecAPI): String {
        val id = spec.id
        return when {
            id in TYPED_DATA_SPECIAL_IDS || spec.hasTag(Items.TAG_SINGLE_BP) || spec.hasTag(Items.TAG_MODSPEC) ->
                "blueprints"
            spec.hasTag(Items.TAG_BLUEPRINT_PACKAGE) || id.endsWith("_package") ->
                "packages"
            spec.hasTag(Items.TAG_COLONY_ITEM) || id in VANILLA_COLONY_ITEM_IDS ->
                "colony"
            spec.sourceMod == null ->
                "mission"
            else ->
                "modded"
        }
    }

    fun specialCategoryLabel(catId: String): String = when (catId) {
        "colony" -> "Colony"
        "packages" -> "Packages"
        "blueprints" -> "Blueprints"
        "mission" -> "Mission"
        "modded" -> "Modded"
        else -> "Other"
    }

    fun typedDataKindLabel(specialId: String): String = when (specialId) {
        Items.SHIP_BP -> "Ship Hull"
        Items.WEAPON_BP -> "Weapon"
        Items.FIGHTER_BP -> "Fighter Wing"
        Items.INDUSTRY_BP -> "Industry"
        Items.MODSPEC -> "Hullmod"
        else -> "Target Data"
    }

    fun getTypedDataOptions(specialId: String): List<SpecialDataOption> {
        val settings = Global.getSettings()
        return when (specialId) {
            Items.SHIP_BP -> (settings.allShipHullSpecs ?: emptyList())
                .asSequence()
                .filter {
                    it.hullSize != HullSize.FIGHTER &&
                        it.hullSize != HullSize.DEFAULT &&
                        !it.isDHull &&
                        !it.isDefaultDHull &&
                        !it.hints.contains(ShipTypeHints.STATION) &&
                        !it.hints.contains(ShipTypeHints.MODULE) &&
                        !it.hullName.isNullOrBlank()
                }
                .map { SpecialDataOption(it.hullId, it.hullName, it.hullId) }
                .sortedBy { it.name.lowercase(Locale.ROOT) }
                .toList()

            Items.WEAPON_BP -> getWeapons(includeHidden = false)
                .map { SpecialDataOption(it.weaponId, it.weaponName ?: it.weaponId, it.weaponId) }

            Items.FIGHTER_BP -> getWings(includeNonStandard = true)
                .map { SpecialDataOption(it.id, it.wingName ?: it.id, it.id) }

            Items.INDUSTRY_BP -> (settings.allIndustrySpecs ?: emptyList())
                .map { SpecialDataOption(it.id, it.name ?: it.id, it.id) }
                .sortedBy { it.name.lowercase(Locale.ROOT) }

            Items.MODSPEC -> getHullmods(includeHidden = false)
                .map { SpecialDataOption(it.id, it.displayName ?: it.id, it.id) }

            else -> emptyList()
        }
    }

    fun isValidTypedData(specialId: String, dataId: String?): Boolean {
        if (dataId.isNullOrBlank()) return false
        return getTypedDataOptions(specialId).any { it.id == dataId }
    }

    fun addSpecialItem(specialId: String, data: String?, quantity: Int, target: CargoTarget) {
        val resolved = resolveCargo(target)
        if (resolved == null) {
            CommandDeckFeedback.reportError("Target cargo is unavailable.")
            return
        }
        val (cargo, destLabel) = resolved
        val clampedQty = quantity.coerceIn(1, 50)
        val cleanData = data?.trim()?.takeIf { it.isNotEmpty() }

        if (requiresTypedData(specialId)) {
            if (!isValidTypedData(specialId, cleanData)) {
                CommandDeckFeedback.reportError("Select valid ${typedDataKindLabel(specialId)} data before adding $specialId.")
                return
            }
        }

        val spec = try {
            Global.getSettings().getSpecialItemSpec(specialId)
        } catch (_: Throwable) {
            null
        }
        val itemName = spec?.name ?: specialId
        try {
            cargo.addSpecial(SpecialItemData(specialId, cleanData), clampedQty.toFloat())
            val dataSuffix = if (cleanData != null) " ($cleanData)" else ""
            CommandDeckFeedback.reportSuccess("Added ${clampedQty}x $itemName$dataSuffix to $destLabel.")
        } catch (t: Throwable) {
            CommandDeckFeedback.reportError("Failed to add special item $specialId: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    private fun hasBpTag(tags: Set<String>?): Boolean {
        if (tags.isNullOrEmpty()) return false
        return tags.any { it.endsWith("_bp") }
    }
}
