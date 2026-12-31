package org.starficz.commanddeck.actions

import com.fs.starfarer.api.GameState
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.FactionAPI
import com.fs.starfarer.api.campaign.FleetAssignment
import com.fs.starfarer.api.combat.ShipAPI.HullSize
import com.fs.starfarer.api.combat.ShipHullSpecAPI
import com.fs.starfarer.api.combat.ShipHullSpecAPI.ShipTypeHints
import com.fs.starfarer.api.combat.ShipVariantAPI
import com.fs.starfarer.api.fleet.FleetMemberAPI
import com.fs.starfarer.api.fleet.FleetMemberType
import com.fs.starfarer.api.impl.campaign.DerelictShipEntityPlugin
import com.fs.starfarer.api.impl.campaign.fleets.FleetFactoryV3
import com.fs.starfarer.api.impl.campaign.fleets.FleetParamsV3
import com.fs.starfarer.api.impl.campaign.ids.Entities
import com.fs.starfarer.api.impl.campaign.ids.Factions
import com.fs.starfarer.api.impl.campaign.ids.FleetTypes
import com.fs.starfarer.api.impl.campaign.procgen.themes.BaseThemeGenerator
import com.fs.starfarer.api.impl.campaign.procgen.themes.SalvageSpecialAssigner
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.special.ShipRecoverySpecial
import com.fs.starfarer.api.loading.VariantSource
import com.fs.starfarer.api.util.Misc
import org.starficz.commanddeck.state.CommandDeckFeedback
import org.starficz.starui.vanilla.VanillaColors
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Backend actions for Domain 2 (Fleet & Ships):
 * AddShip, AllHulls, Repair, AddOrdnancePoints, SpawnDerelict, SpawnFleet, Suicide.
 */
object FleetActions {
    const val OP_BONUS_ID = "cmddeck_op_bonus"
    const val KEY_OP_FLAT = "cmddeck_op_flat"
    const val KEY_OP_PERCENT = "cmddeck_op_percent"

    enum class FleetDestination(val id: String, val label: String) {
        PLAYER_FLEET("player", "Player Fleet"),
        STORAGE("storage", "Storage")
    }

    enum class SpawnAiOrder(val id: String, val label: String) {
        ORBIT_HERE("orbit", "Orbit Here"),
        PATROL_SYSTEM("patrol", "Patrol System"),
        PASSIVE("passive", "Passive")
    }

    data class FleetTypeOption(val id: String, val label: String)

    val SPAWN_FLEET_TYPES: List<FleetTypeOption> = listOf(
        FleetTypeOption(FleetTypes.PATROL_SMALL, "Patrol Small"),
        FleetTypeOption(FleetTypes.PATROL_MEDIUM, "Patrol Medium"),
        FleetTypeOption(FleetTypes.PATROL_LARGE, "Patrol Large"),
        FleetTypeOption(FleetTypes.TASK_FORCE, "Task Force"),
        FleetTypeOption(FleetTypes.MERC_ARMADA, "Mercenary"),
        FleetTypeOption(FleetTypes.TRADE, "Trade")
    )

    data class ShipHullRow(
        val hullId: String,
        val name: String,
        val designation: String,
        val hullSize: HullSize,
        val sizeId: String,
        val sizeLabel: String,
        val designId: String,
        val designLabel: String,
        val manufacturer: String,
        val dp: Int,
        val op: Int,
        val minCrew: Int,
        val maxCrew: Int,
        val cargo: Int,
        val fuel: Int,
        val isFighter: Boolean,
        val isStation: Boolean,
        val isHidden: Boolean,
        val isDHull: Boolean,
        val sourceMod: String,
        val mountsSummary: String,
        val spec: ShipHullSpecAPI
    )

    fun getShipHulls(includeHidden: Boolean): List<ShipHullRow> {
        val settings = Global.getSettings()
        val playerStats = Global.getSector()?.playerStats
        val specs = try {
            settings.allShipHullSpecs ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }

        val rows = ArrayList<ShipHullRow>(specs.size)
        for (spec in specs) {
            val size = spec.hullSize ?: continue
            val isFighter = size == HullSize.FIGHTER || size == HullSize.DEFAULT
            if (isFighter) continue

            val hints = spec.hints
            val isStation = hints.contains(ShipTypeHints.STATION) || hints.contains(ShipTypeHints.MODULE)
            val isDHull = spec.isDHull || spec.isDefaultDHull
            val isHidden = hints.contains(ShipTypeHints.HIDE_IN_CODEX) ||
                hints.contains(ShipTypeHints.UNBOARDABLE) ||
                isStation ||
                isDHull ||
                spec.hullName.isNullOrBlank()

            if (!includeHidden && isHidden) continue

            val manufacturer = spec.manufacturer?.takeIf { it.isNotBlank() } ?: "Unknown"
            val designId = classifyDesignId(manufacturer)
            val designLabel = when (designId) {
                "low" -> "Low Tech"
                "mid" -> "Midline"
                "high" -> "High Tech"
                else -> manufacturer
            }
            val sizeId = when (size) {
                HullSize.FRIGATE -> "frigate"
                HullSize.DESTROYER -> "destroyer"
                HullSize.CRUISER -> "cruiser"
                HullSize.CAPITAL_SHIP -> "capital"
                else -> "other"
            }
            val sizeLabel = when (size) {
                HullSize.FRIGATE -> "Frigate"
                HullSize.DESTROYER -> "Destroyer"
                HullSize.CRUISER -> "Cruiser"
                HullSize.CAPITAL_SHIP -> "Capital"
                else -> size.name
            }

            val dp = spec.suppliesToRecover.roundToInt().coerceAtLeast(spec.fleetPoints)
            val op = try {
                spec.getOrdnancePoints(playerStats)
            } catch (_: Throwable) {
                0
            }

            rows.add(
                ShipHullRow(
                    hullId = spec.hullId,
                    name = spec.hullName?.takeIf { it.isNotBlank() } ?: spec.hullId,
                    designation = spec.designation?.takeIf { it.isNotBlank() } ?: sizeLabel,
                    hullSize = size,
                    sizeId = sizeId,
                    sizeLabel = sizeLabel,
                    designId = designId,
                    designLabel = designLabel,
                    manufacturer = manufacturer,
                    dp = dp,
                    op = op,
                    minCrew = spec.minCrew.roundToInt(),
                    maxCrew = spec.maxCrew.roundToInt(),
                    cargo = spec.cargo.roundToInt(),
                    fuel = spec.fuel.roundToInt(),
                    isFighter = false,
                    isStation = isStation,
                    isHidden = isHidden,
                    isDHull = isDHull,
                    sourceMod = spec.sourceMod?.name ?: "Starsector",
                    mountsSummary = buildMountsSummary(spec),
                    spec = spec
                )
            )
        }
        rows.sortWith(compareBy<ShipHullRow> { it.name.lowercase(Locale.ROOT) }.thenBy { it.hullId })
        return rows
    }

    fun getVariantsForHull(hullId: String): List<String> {
        val settings = Global.getSettings()
        val mapped = try {
            settings.hullIdToVariantListMap?.get(hullId)?.filterNotNull() ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
        val emptyId = "${hullId}_Hull"
        val result = mapped.filter { it != emptyId }.distinct().sorted()
        if (result.isNotEmpty()) return result

        return try {
            settings.allVariantIds
                .asSequence()
                .filter { id ->
                    id != emptyId && try {
                        settings.getVariant(id)?.hullSpec?.hullId == hullId
                    } catch (_: Throwable) {
                        false
                    }
                }
                .sorted()
                .toList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun resolveEmptyVariantId(hullId: String): String {
        val candidate = "${hullId}_Hull"
        val settings = Global.getSettings()
        val hasDirect = try {
            settings.getVariant(candidate) != null
        } catch (_: Throwable) {
            false
        }
        if (hasDirect) return candidate
        val allEmpty = Global.getSector()?.allEmptyVariantIds ?: emptyList()
        return allEmpty.firstOrNull { it.equals(candidate, ignoreCase = true) } ?: candidate
    }

    fun resolvePreviewVariant(hullId: String, variantId: String?): ShipVariantAPI? {
        val settings = Global.getSettings()
        val targetId = variantId?.takeIf { it.isNotBlank() } ?: resolveEmptyVariantId(hullId)
        return try {
            settings.getVariant(targetId)
        } catch (_: Throwable) {
            try {
                settings.getVariant(resolveEmptyVariantId(hullId))
            } catch (_: Throwable) {
                null
            }
        }
    }

    /**
     * AddShip: clones variant with VariantSource.REFIT, repairs fully, and sets max CR.
     * Deliberately avoids FleetEncounterContext.prepareShipForRecovery to preserve S-mods and modules.
     */
    fun addShip(
        hullId: String,
        variantId: String?,
        count: Int,
        destination: FleetDestination,
        mothballed: Boolean
    ) {
        val sector = Global.getSector()
        val playerFleet = sector?.playerFleet
        if (Global.getCurrentState() != GameState.CAMPAIGN || sector == null || playerFleet == null) {
            CommandDeckFeedback.reportError("No active campaign fleet.")
            return
        }
        val clampedCount = count.coerceIn(1, 50)
        val targetVariantId = variantId?.takeIf { it.isNotBlank() } ?: resolveEmptyVariantId(hullId)

        val destFleetData = when (destination) {
            FleetDestination.PLAYER_FLEET -> playerFleet.fleetData
            FleetDestination.STORAGE -> {
                val storageShips = StorageActions.getOrInitStorageShips(Factions.PLAYER)
                if (storageShips == null) {
                    CommandDeckFeedback.reportError("No Storage station available for ship delivery.")
                    return
                }
                storageShips
            }
        }

        val addedMembers = ArrayList<FleetMemberAPI>(clampedCount)
        var lastError: String? = null
        var displayName = hullId
        for (i in 0 until clampedCount) {
            try {
                val member = Global.getFactory().createFleetMember(FleetMemberType.SHIP, targetVariantId)
                val cloned = member.variant.clone()
                cloned.setSource(VariantSource.REFIT)
                member.setVariant(cloned, false, true)
                member.status.repairFully()
                if (mothballed || destination == FleetDestination.STORAGE) {
                    member.repairTracker.isMothballed = true
                }
                destFleetData.addFleetMember(member)
                addedMembers.add(member)
                displayName = member.hullSpec?.hullName ?: hullId
            } catch (t: Throwable) {
                lastError = t.message ?: t.javaClass.simpleName
            }
        }

        val added = addedMembers.size
        if (destination == FleetDestination.PLAYER_FLEET && added > 0) {
            playerFleet.forceSync()
            for (member in addedMembers) {
                member.setStatUpdateNeeded(true)
                member.updateStats()
                member.status.repairFully()
                if (!mothballed) {
                    member.repairTracker.cr = member.repairTracker.maxCR
                }
            }
            playerFleet.forceSync()
        }

        if (added == 0) {
            CommandDeckFeedback.reportError("Failed to spawn $targetVariantId: ${lastError ?: "invalid variant"}.")
            return
        }

        val destLabel = if (destination == FleetDestination.STORAGE) {
            StorageActions.getStorageSummary().stationName
        } else {
            "Player Fleet"
        }
        val capNote = if (destination == FleetDestination.PLAYER_FLEET) {
            val total = playerFleet.fleetData.membersListCopy.size
            val max = Global.getSettings().maxShipsInFleet
            if (total > max) " (fleet at $total / $max max ships)" else ""
        } else {
            ""
        }
        CommandDeckFeedback.reportSuccess("Added ${added}x $displayName to $destLabel$capNote.")
    }

    fun countEmptyHullsToStock(destination: FleetDestination): Int {
        val sector = Global.getSector() ?: return 0
        val settings = Global.getSettings()
        val emptyIds = sector.allEmptyVariantIds ?: return 0
        val existingHullIds = when (destination) {
            FleetDestination.PLAYER_FLEET ->
                sector.playerFleet?.fleetData?.membersListCopy?.map { it.hullId }?.toHashSet() ?: HashSet()
            FleetDestination.STORAGE ->
                StorageActions.getStorageCargo(createIfMissing = false)?.mothballedShips?.membersListCopy
                    ?.map { it.hullId }?.toHashSet() ?: HashSet()
        }
        val countedHulls = HashSet<String>(existingHullIds)
        var count = 0
        for (variantId in emptyIds) {
            val guessHullId = variantId.removeSuffix("_Hull")
            if (guessHullId in countedHulls) continue
            val hullSpec = try {
                settings.getVariant(variantId)?.hullSpec
            } catch (_: Throwable) {
                null
            } ?: continue
            if (hullSpec.hullSize == null || hullSpec.hullSize == HullSize.FIGHTER || hullSpec.hullSize == HullSize.DEFAULT) {
                continue
            }
            if (countedHulls.add(hullSpec.hullId)) {
                count++
            }
        }
        return count
    }

    fun requestAddAllHulls(destination: FleetDestination) {
        val count = countEmptyHullsToStock(destination)
        if (count <= 0) {
            CommandDeckFeedback.reportSuccess("All empty hulls are already present in ${destination.label}.")
            return
        }
        if (destination == FleetDestination.PLAYER_FLEET) {
            CommandDeckFeedback.confirm(
                message = "Add $count empty hulls to your Player Fleet?",
                highlightTerms = listOf("$count empty hulls" to VanillaColors.highlight),
                consequence = "Exceeding the fleet cap by hundreds of ships can slow the Fleet screen. Storage is recommended.",
                confirmLabel = "Add to Fleet"
            ) {
                addAllHulls(FleetDestination.PLAYER_FLEET)
            }
        } else {
            addAllHulls(FleetDestination.STORAGE)
        }
    }

    /**
     * AllHulls: adds one mothballed empty hull of every hull in sector.allEmptyVariantIds not already present.
     */
    fun addAllHulls(destination: FleetDestination) {
        val sector = Global.getSector()
        val playerFleet = sector?.playerFleet
        if (Global.getCurrentState() != GameState.CAMPAIGN || sector == null || playerFleet == null) {
            CommandDeckFeedback.reportError("No active campaign.")
            return
        }

        val destFleetData = when (destination) {
            FleetDestination.PLAYER_FLEET -> playerFleet.fleetData
            FleetDestination.STORAGE -> {
                val storageShips = StorageActions.getOrInitStorageShips(Factions.PLAYER)
                if (storageShips == null) {
                    CommandDeckFeedback.reportError("No Storage station available.")
                    return
                }
                storageShips
            }
        }

        val existingHulls = destFleetData.membersListCopy.mapTo(HashSet()) { it.hullId }
        val emptyIds = sector.allEmptyVariantIds ?: emptyList()

        var added = 0
        var skipped = 0
        for (variantId in emptyIds) {
            val guessHullId = variantId.removeSuffix("_Hull")
            if (guessHullId in existingHulls) continue
            try {
                val member = Global.getFactory().createFleetMember(FleetMemberType.SHIP, variantId)
                if (member.hullSpec == null || member.hullSpec.hullSize == HullSize.FIGHTER) {
                    skipped++
                    continue
                }
                if (!existingHulls.add(member.hullId)) continue
                val cloned = member.variant.clone()
                cloned.setSource(VariantSource.REFIT)
                member.setVariant(cloned, false, true)
                member.status.repairFully()
                member.repairTracker.cr = member.repairTracker.maxCR
                member.repairTracker.isMothballed = true
                destFleetData.addFleetMember(member)
                added++
            } catch (_: Throwable) {
                skipped++
            }
        }

        if (destination == FleetDestination.PLAYER_FLEET) {
            playerFleet.forceSync()
        }

        val destLabel = if (destination == FleetDestination.STORAGE) {
            StorageActions.getStorageSummary().stationName
        } else {
            "Player Fleet"
        }
        val skipNote = if (skipped > 0) " ($skipped invalid skipped)" else ""
        CommandDeckFeedback.reportSuccess("Stocked $added empty hulls into $destLabel$skipNote.")
    }

    /**
     * Repair: repairs hull/modules of all ships in player fleet and sets CR to at least maxCR.
     * Returns (repairedHullCount, restoredCrCount).
     */
    fun repairAllShips(reportFeedback: Boolean = true): Pair<Int, Int> {
        val playerFleet = Global.getSector()?.playerFleet
        if (Global.getCurrentState() != GameState.CAMPAIGN || playerFleet == null) {
            if (reportFeedback) CommandDeckFeedback.reportError("No active player fleet.")
            return 0 to 0
        }
        val members = playerFleet.fleetData.membersListCopy
        var repaired = 0
        var crRestored = 0
        for (member in members) {
            if (member.status.hullFraction < 0.999f || member.needsRepairs()) {
                repaired++
            }
            val rt = member.repairTracker
            if (!member.isMothballed && rt.cr < rt.maxCR - 0.001f) {
                crRestored++
            }
            member.status.repairFully()
            if (!member.isMothballed) {
                rt.cr = maxOf(rt.cr, rt.maxCR)
            }
            member.setStatUpdateNeeded(true)
        }
        playerFleet.forceSync()

        if (reportFeedback) {
            CommandDeckFeedback.reportSuccess(
                "Repaired ${members.size} ships ($repaired hull repairs, $crRestored CR restored to max)."
            )
        }
        return repaired to crRestored
    }

    fun getFlatOpBonus(): Float {
        val op = Global.getSector()?.playerPerson?.stats?.shipOrdnancePointBonus ?: return 0f
        return op.getFlatBonus(OP_BONUS_ID)?.value ?: 0f
    }

    fun getPercentOpBonus(): Float {
        val op = Global.getSector()?.playerPerson?.stats?.shipOrdnancePointBonus ?: return 0f
        return op.getPercentBonus(OP_BONUS_ID)?.value ?: 0f
    }

    fun addFlatOpBonus(delta: Float) {
        val sector = Global.getSector()
        val op = sector?.playerPerson?.stats?.shipOrdnancePointBonus
        if (sector == null || op == null) {
            CommandDeckFeedback.reportError("Player commander stats unavailable.")
            return
        }
        val next = (getFlatOpBonus() + delta).roundToInt().toFloat()
        if (next == 0f) {
            op.unmodifyFlat(OP_BONUS_ID)
            sector.persistentData.remove(KEY_OP_FLAT)
        } else {
            op.modifyFlat(OP_BONUS_ID, next, "Command Deck")
            sector.persistentData[KEY_OP_FLAT] = next
        }
        op.computeEffective(0f)
        refreshPlayerFleetStats()
        val sign = if (next >= 0f) "+" else ""
        CommandDeckFeedback.reportSuccess("Flat Ordnance Point bonus set to $sign${next.roundToInt()} OP.")
    }

    fun addPercentOpBonus(delta: Float) {
        val sector = Global.getSector()
        val op = sector?.playerPerson?.stats?.shipOrdnancePointBonus
        if (sector == null || op == null) {
            CommandDeckFeedback.reportError("Player commander stats unavailable.")
            return
        }
        val next = (getPercentOpBonus() + delta).roundToInt().toFloat()
        if (next == 0f) {
            op.unmodifyPercent(OP_BONUS_ID)
            sector.persistentData.remove(KEY_OP_PERCENT)
        } else {
            op.modifyPercent(OP_BONUS_ID, next, "Command Deck")
            sector.persistentData[KEY_OP_PERCENT] = next
        }
        op.computeEffective(0f)
        refreshPlayerFleetStats()
        val sign = if (next >= 0f) "+" else ""
        CommandDeckFeedback.reportSuccess("Percent Ordnance Point bonus set to $sign${next.roundToInt()}%.")
    }

    fun setOrdnancePointsFlat(amount: Float) {
        val sector = Global.getSector()
        val op = sector?.playerPerson?.stats?.shipOrdnancePointBonus
        if (sector == null || op == null) {
            CommandDeckFeedback.reportError("Player commander stats unavailable.")
            return
        }
        val next = amount.roundToInt().toFloat()
        if (next == 0f) {
            op.unmodifyFlat(OP_BONUS_ID)
            sector.persistentData.remove(KEY_OP_FLAT)
        } else {
            op.modifyFlat(OP_BONUS_ID, next, "Command Deck")
            sector.persistentData[KEY_OP_FLAT] = next
        }
        op.computeEffective(0f)
        refreshPlayerFleetStats()
        val sign = if (next >= 0f) "+" else ""
        CommandDeckFeedback.reportSuccess("Flat Ordnance Point bonus set to $sign${next.roundToInt()} OP.")
    }

    fun setOrdnancePointsPercent(percent: Float) {
        val sector = Global.getSector()
        val op = sector?.playerPerson?.stats?.shipOrdnancePointBonus
        if (sector == null || op == null) {
            CommandDeckFeedback.reportError("Player commander stats unavailable.")
            return
        }
        val next = percent.roundToInt().toFloat()
        if (next == 0f) {
            op.unmodifyPercent(OP_BONUS_ID)
            sector.persistentData.remove(KEY_OP_PERCENT)
        } else {
            op.modifyPercent(OP_BONUS_ID, next, "Command Deck")
            sector.persistentData[KEY_OP_PERCENT] = next
        }
        op.computeEffective(0f)
        refreshPlayerFleetStats()
        val sign = if (next >= 0f) "+" else ""
        CommandDeckFeedback.reportSuccess("Percent Ordnance Point bonus set to $sign${next.roundToInt()}%.")
    }

    fun clearFlatOpBonus() {
        val sector = Global.getSector()
        val op = sector?.playerPerson?.stats?.shipOrdnancePointBonus
        if (sector == null || op == null) {
            CommandDeckFeedback.reportError("Player commander stats unavailable.")
            return
        }
        op.unmodifyFlat(OP_BONUS_ID)
        op.computeEffective(0f)
        sector.persistentData.remove(KEY_OP_FLAT)
        refreshPlayerFleetStats()
        CommandDeckFeedback.reportSuccess("Reset Flat Ordnance Point bonus to 0 OP.")
    }

    fun clearPercentOpBonus() {
        val sector = Global.getSector()
        val op = sector?.playerPerson?.stats?.shipOrdnancePointBonus
        if (sector == null || op == null) {
            CommandDeckFeedback.reportError("Player commander stats unavailable.")
            return
        }
        op.unmodifyPercent(OP_BONUS_ID)
        op.computeEffective(0f)
        sector.persistentData.remove(KEY_OP_PERCENT)
        refreshPlayerFleetStats()
        CommandDeckFeedback.reportSuccess("Reset Percent Ordnance Point bonus to 0%.")
    }

    fun clearOpBonus() {
        val sector = Global.getSector()
        val op = sector?.playerPerson?.stats?.shipOrdnancePointBonus
        if (sector == null || op == null) {
            CommandDeckFeedback.reportError("Player commander stats unavailable.")
            return
        }
        op.unmodify(OP_BONUS_ID)
        op.computeEffective(0f)
        sector.persistentData.remove(KEY_OP_FLAT)
        sector.persistentData.remove(KEY_OP_PERCENT)
        refreshPlayerFleetStats()
        CommandDeckFeedback.reportSuccess("Cleared all Command Deck Ordnance Point bonuses.")
    }

    /**
     * Re-applies persisted flat/percent Ordnance Point bonuses on save load.
     * Deliberately omits GameState.CAMPAIGN check because ModPlugin.onGameLoad runs while GameState.TITLE.
     */
    fun restoreOrdnancePointBonus() {
        val sector = Global.getSector() ?: return
        val op = sector.playerPerson?.stats?.shipOrdnancePointBonus ?: return
        val flat = (sector.persistentData[KEY_OP_FLAT] as? Number)?.toFloat() ?: 0f
        val pct = (sector.persistentData[KEY_OP_PERCENT] as? Number)?.toFloat() ?: 0f

        if (flat != 0f) {
            op.modifyFlat(OP_BONUS_ID, flat, "Command Deck")
        } else {
            op.unmodifyFlat(OP_BONUS_ID)
        }
        if (pct != 0f) {
            op.modifyPercent(OP_BONUS_ID, pct, "Command Deck")
        } else {
            op.unmodifyPercent(OP_BONUS_ID)
        }
        op.computeEffective(0f)
        if (flat != 0f || pct != 0f) {
            refreshPlayerFleetStats()
        }
    }

    fun canSpawnDerelictReason(row: ShipHullRow?): String? {
        if (row == null) return "Select a ship hull first"
        if (row.isFighter || row.isStation || row.hullSize == HullSize.FIGHTER ||
            row.spec.hints.contains(ShipTypeHints.STATION) ||
            row.spec.hints.contains(ShipTypeHints.MODULE)
        ) {
            return "Stations and fighters cannot be derelicts"
        }
        val fleet = Global.getSector()?.playerFleet
        if (fleet == null || fleet.containingLocation == null) {
            return "Player fleet has no active location"
        }
        val preview = resolvePreviewVariant(row.hullId, null)
        if (preview != null && (preview.isFighter || preview.isStation)) {
            return "Stations and fighters cannot be derelicts"
        }
        return null
    }

    /**
     * SpawnDerelict: spawns a recoverable derelict ship 500 units from the player fleet.
     */
    fun spawnDerelict(
        row: ShipHullRow?,
        variantId: String?,
        condition: ShipRecoverySpecial.ShipCondition
    ) {
        val reason = canSpawnDerelictReason(row)
        if (reason != null || row == null) {
            CommandDeckFeedback.reportError(reason ?: "Cannot spawn derelict.")
            return
        }
        val playerFleet = Global.getSector()?.playerFleet ?: return
        val location = playerFleet.containingLocation ?: return

        val targetVariantId = variantId?.takeIf { it.isNotBlank() } ?: resolveEmptyVariantId(row.hullId)
        val variant = resolvePreviewVariant(row.hullId, targetVariantId)
        if (variant != null && (variant.isFighter || variant.isStation)) {
            CommandDeckFeedback.reportError("Stations and fighters cannot be derelicts.")
            return
        }

        try {
            val perShip = ShipRecoverySpecial.PerShipData(targetVariantId, condition)
            val derelictData = DerelictShipEntityPlugin.DerelictShipData(perShip, false)
            val wreck = BaseThemeGenerator.addSalvageEntity(
                location,
                Entities.WRECK,
                Factions.NEUTRAL,
                derelictData
            )
            val creator = SalvageSpecialAssigner.ShipRecoverySpecialCreator(null, 0, 0, false, null, null)
            Misc.setSalvageSpecial(wreck, creator.createSpecial(wreck, null))
            wreck.isDiscoverable = true

            val angle = Random.nextDouble(0.0, Math.PI * 2.0)
            val dist = 500f
            val spawnX = playerFleet.location.x + (cos(angle) * dist).toFloat()
            val spawnY = playerFleet.location.y + (sin(angle) * dist).toFloat()
            wreck.setFixedLocation(spawnX, spawnY)

            val condLabel = condition.name.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase() }
            CommandDeckFeedback.reportSuccess("Spawned $condLabel derelict ${row.name} nearby.")
        } catch (t: Throwable) {
            CommandDeckFeedback.reportError("Failed to spawn derelict: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    fun factionHasShipPicks(faction: FactionAPI?): Boolean {
        if (faction == null) return false
        if (faction.doctrine == null) return false
        if (faction.knownShips.isEmpty()) return false
        return try {
            faction.getApproximateMaxFPPerFleet(FactionAPI.ShipPickMode.PRIORITY_THEN_ALL) > 0f ||
                faction.getApproximateMaxFPPerFleet(FactionAPI.ShipPickMode.ALL) > 0f
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * SpawnFleet: creates and spawns an NPC faction fleet safely offset from the player fleet.
     * Note: FleetFactoryV3.createFleet already attaches commander & officers internally.
     */
    fun spawnNpcFleet(
        factionId: String,
        combatFP: Float,
        fleetType: String,
        qualityOverride: Float?,
        customName: String?,
        aiOrder: SpawnAiOrder
    ) {
        val sector = Global.getSector()
        val playerFleet = sector?.playerFleet
        val location = playerFleet?.containingLocation
        if (Global.getCurrentState() != GameState.CAMPAIGN || sector == null || playerFleet == null || location == null) {
            CommandDeckFeedback.reportError("No active campaign location.")
            return
        }
        val faction = sector.getFaction(factionId)
        if (faction == null) {
            CommandDeckFeedback.reportError("Unknown faction: $factionId")
            return
        }
        if (!factionHasShipPicks(faction)) {
            CommandDeckFeedback.reportError("${faction.displayName} has no valid ship picks.")
            return
        }

        val clampedFp = combatFP.coerceIn(1f, 2000f)
        try {
            val params = FleetParamsV3(
                playerFleet.locationInHyperspace,
                factionId,
                qualityOverride,
                fleetType,
                clampedFp,
                0f,
                0f,
                0f,
                0f,
                0f,
                0f
            )
            val fleet = FleetFactoryV3.createFleet(params)
            if (fleet == null || fleet.isEmpty) {
                CommandDeckFeedback.reportError("${faction.displayName} failed to generate any ships.")
                return
            }

            val trimmedName = customName?.trim()
            if (!trimmedName.isNullOrEmpty()) {
                fleet.name = trimmedName
            }

            fleet.fleetData.sort()
            for (member in fleet.fleetData.membersListCopy) {
                member.repairTracker.cr = member.repairTracker.maxCR
            }
            fleet.forceSync()

            val angle = Random.nextDouble(0.0, Math.PI * 2.0)
            val offsetDist = playerFleet.radius + fleet.radius + 150f
            val ox = (cos(angle) * offsetDist).toFloat()
            val oy = (sin(angle) * offsetDist).toFloat()
            location.spawnFleet(playerFleet, ox, oy, fleet)

            fleet.clearAssignments()
            val anchor = location.createToken(fleet.location.x, fleet.location.y)
            when (aiOrder) {
                SpawnAiOrder.ORBIT_HERE -> fleet.addAssignment(FleetAssignment.ORBIT_PASSIVE, anchor, 9999f)
                SpawnAiOrder.PATROL_SYSTEM -> fleet.addAssignment(FleetAssignment.PATROL_SYSTEM, anchor, 9999f)
                SpawnAiOrder.PASSIVE -> fleet.addAssignment(FleetAssignment.HOLD, anchor, 9999f)
            }

            sector.addPing(fleet, "danger")
            val shipCount = fleet.fleetData.membersListCopy.size
            CommandDeckFeedback.reportSuccess(
                "Spawned ${faction.displayName} fleet '${fleet.name}' ($shipCount ships, ${fleet.fleetPoints} FP)."
            )
        } catch (t: Throwable) {
            CommandDeckFeedback.reportError("Failed to spawn fleet: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    /**
     * Suicide (Campaign): destroys every ship in the player fleet.
     * Caller MUST gate this behind CommandDeckFeedback.confirm(...).
     */
    fun destroyPlayerFleet() {
        val playerFleet = Global.getSector()?.playerFleet
        if (Global.getCurrentState() != GameState.CAMPAIGN || playerFleet == null) {
            CommandDeckFeedback.reportError("No active player fleet.")
            return
        }
        val members = playerFleet.fleetData.membersListCopy
        if (members.isEmpty()) {
            CommandDeckFeedback.reportError("Player fleet is already empty.")
            return
        }
        for (member in members) {
            playerFleet.removeFleetMemberWithDestructionFlash(member)
        }
        playerFleet.forceSync()
        CommandDeckFeedback.reportSuccess("Destroyed all ${members.size} ships in the player fleet.")
    }

    private fun refreshPlayerFleetStats() {
        val playerFleet = Global.getSector()?.playerFleet ?: return
        for (member in playerFleet.fleetData.membersListCopy) {
            member.setStatUpdateNeeded(true)
            member.updateStats()
        }
        playerFleet.forceSync()
    }

    private fun classifyDesignId(manufacturer: String): String {
        val lower = manufacturer.lowercase(Locale.ROOT)
        return when {
            lower.contains("low tech") -> "low"
            lower.contains("midline") -> "mid"
            lower.contains("high tech") -> "high"
            else -> "other"
        }
    }

    private fun buildMountsSummary(spec: ShipHullSpecAPI): String {
        val slots = try {
            spec.allWeaponSlotsCopy ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
        var small = 0
        var medium = 0
        var large = 0
        for (slot in slots) {
            if (slot.isDecorative || slot.isHidden || slot.isSystemSlot || slot.isStationModule) continue
            when (slot.slotSize) {
                com.fs.starfarer.api.combat.WeaponAPI.WeaponSize.SMALL -> small++
                com.fs.starfarer.api.combat.WeaponAPI.WeaponSize.MEDIUM -> medium++
                com.fs.starfarer.api.combat.WeaponAPI.WeaponSize.LARGE -> large++
                else -> {}
            }
        }
        val bays = spec.fighterBays
        val parts = mutableListOf<String>()
        if (large > 0) parts.add("${large}L")
        if (medium > 0) parts.add("${medium}M")
        if (small > 0) parts.add("${small}S")
        if (bays > 0) parts.add("${bays} Bays")
        return if (parts.isEmpty()) "None" else parts.joinToString(" / ")
    }
}
