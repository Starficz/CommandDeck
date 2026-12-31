package org.starficz.commanddeck.actions

import com.fs.starfarer.api.GameState
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.CampaignFleetAPI
import com.fs.starfarer.api.campaign.SectorAPI
import com.fs.starfarer.api.fleet.FleetMemberAPI
import com.fs.starfarer.api.impl.PlayerFleetPersonnelTracker
import com.fs.starfarer.api.impl.campaign.ids.Commodities
import org.starficz.commanddeck.state.CommandDeckFeedback
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.ui.formatCredits
import org.starficz.commanddeck.ui.formatInt
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

data class FleetCrewTotals(
    val current: Int,
    val minRequired: Int,
    val maxRequired: Int,
    val maxBerths: Int,
    val freeBerths: Int
)

data class MarineStatusSnapshot(
    val count: Int,
    val xp: Float,
    val xpPercent: Float,
    val rankName: String,
    val isElite: Boolean,
    val effectBonusPercent: Int,
    val casualtyReductionPercent: Int
)

/**
 * Campaign actions for Domain 1 (Player & Resources: 9 commands) plus the combined
 * Resupply & Repair quick action wired into CommandDeckHooks.
 */
object PlayerActions {
    private const val MAX_SAFE_CREDITS = 1_000_000_000_000.0

    /**
     * Optional UI callback invoked outside builders whenever marine count or XP changes,
     * allowing PlayerTab to sync its Slider UIState cleanly without writing state inside builders.
     */
    var onMarineStateChanged: (() -> Unit)? = null

    /**
     * Optional UI callback invoked outside builders whenever player resources or level change
     * programmatically (via buttons, NumberField commits, or Resupply & Repair), allowing
     * PlayerTab to sync its live Sliders cleanly without mutating state inside builders.
     */
    var onPlayerStateChanged: (() -> Unit)? = null

    private fun campaignSectorAndFleet(): Pair<SectorAPI, CampaignFleetAPI>? {
        if (Global.getCurrentState() != GameState.CAMPAIGN) {
            CommandDeckFeedback.reportError("Must be in an active campaign.")
            return null
        }
        val sector = Global.getSector()
        val fleet = sector?.playerFleet
        if (sector == null || fleet == null) {
            CommandDeckFeedback.reportError("Player fleet is not available.")
            return null
        }
        return sector to fleet
    }

    fun getCrewTotals(fleet: CampaignFleetAPI): FleetCrewTotals {
        val cargo = fleet.cargo
        var minCrew = 0
        var maxCrew = 0
        for (member in fleet.fleetData.membersListCopy) {
            if (!member.isMothballed) {
                minCrew += member.minCrew.roundToInt()
                maxCrew += member.maxCrew.roundToInt()
            }
        }
        return FleetCrewTotals(
            current = cargo.crew,
            minRequired = minCrew,
            maxRequired = maxCrew,
            maxBerths = cargo.maxPersonnel.roundToInt(),
            freeBerths = cargo.freeCrewSpace.coerceAtLeast(0)
        )
    }

    fun getMarineStatus(): MarineStatusSnapshot {
        val fleet = if (Global.getCurrentState() == GameState.CAMPAIGN) {
            Global.getSector()?.playerFleet
        } else {
            null
        }
        if (fleet == null) {
            return MarineStatusSnapshot(0, 0f, 0f, "Regular", false, 0, 0)
        }
        val count = fleet.cargo.marines
        val tracker = PlayerFleetPersonnelTracker.getInstance()
        val data = tracker.marineData
        val xpLevel = if (count > 0 && data.num > 0f) {
            (data.xp / data.num).coerceIn(0f, 1f)
        } else {
            0f
        }
        val rank = PlayerFleetPersonnelTracker.PersonnelRank.getRankForXP(xpLevel)
        val effectBonus = (xpLevel * PlayerFleetPersonnelTracker.MAX_EFFECTIVENESS_PERCENT).roundToInt()
        val casualtyReduction = (xpLevel * PlayerFleetPersonnelTracker.MAX_LOSS_REDUCTION_PERCENT).roundToInt()
        return MarineStatusSnapshot(
            count = count,
            xp = data.xp.coerceAtLeast(0f),
            xpPercent = xpLevel * 100f,
            rankName = rank.name,
            isElite = rank == PlayerFleetPersonnelTracker.PersonnelRank.ELITE,
            effectBonusPercent = effectBonus,
            casualtyReductionPercent = casualtyReduction
        )
    }

    // -------------------------------------------------------------------------
    // 1.1 AddCredits
    // -------------------------------------------------------------------------

    fun addCredits(delta: Long) {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        if (delta == 0L) {
            CommandDeckFeedback.reportError("Enter a non-zero credit amount.")
            return
        }
        val credits = fleet.cargo.credits
        val current = credits.get().toDouble()
        if (delta > 0L) {
            val target = (current + delta.toDouble()).coerceAtMost(MAX_SAFE_CREDITS)
            val actualAdded = (target - current).coerceAtLeast(0.0)
            if (actualAdded <= 0.0) {
                CommandDeckFeedback.reportError("Credits are already at the safe maximum.")
                return
            }
            credits.set(target.toFloat())
            CommandDeckFeedback.reportSuccess(
                "Added ${formatCredits(actualAdded.toLong())} (balance: ${formatCredits(credits.get().toLong())})."
            )
        } else {
            val toRemove = minOf((-delta).toDouble(), current).coerceAtLeast(0.0)
            if (toRemove <= 0.0) {
                CommandDeckFeedback.reportError("Credits are already 0c.")
                return
            }
            credits.subtract(toRemove.toFloat())
            if (credits.get() < 0f) credits.set(0f)
            CommandDeckFeedback.reportSuccess(
                "Removed ${formatCredits(toRemove.toLong())} (balance: ${formatCredits(credits.get().toLong())})."
            )
        }
    }

    fun setCredits(exact: Long) {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        if (exact < 0L) {
            CommandDeckFeedback.reportError("Credits cannot be negative.")
            return
        }
        val clamped = exact.toDouble().coerceAtMost(MAX_SAFE_CREDITS)
        fleet.cargo.credits.set(clamped.toFloat())
        CommandDeckFeedback.reportSuccess("Set credits to ${formatCredits(fleet.cargo.credits.get().toLong())}.")
    }

    // -------------------------------------------------------------------------
    // 1.2 AddSupplies
    // -------------------------------------------------------------------------

    private fun getSupplyCargoSpace(sector: SectorAPI): Float {
        val spec = sector.economy?.getCommoditySpec(Commodities.SUPPLIES)
            ?: Global.getSettings().getCommoditySpec(Commodities.SUPPLIES)
        val space = spec?.cargoSpace ?: 1f
        return if (space > 0f) space else 1f
    }

    fun addSupplies(delta: Int) {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        if (delta == 0) {
            CommandDeckFeedback.reportError("Enter a non-zero supplies amount.")
            return
        }
        val cargo = fleet.cargo
        if (delta > 0) {
            cargo.addSupplies(delta.toFloat())
            onPlayerStateChanged?.invoke()
            CommandDeckFeedback.reportSuccess(
                "Added ${formatInt(delta)} supplies (total: ${formatInt(cargo.supplies.roundToInt())})."
            )
        } else {
            val toRemove = minOf((-delta).toFloat(), cargo.supplies).coerceAtLeast(0f)
            if (toRemove <= 0f) {
                CommandDeckFeedback.reportError("No supplies in cargo to remove.")
                return
            }
            cargo.removeSupplies(toRemove)
            onPlayerStateChanged?.invoke()
            CommandDeckFeedback.reportSuccess(
                "Removed ${formatInt(toRemove.roundToInt())} supplies (total: ${formatInt(cargo.supplies.roundToInt())})."
            )
        }
    }

    fun setSupplies(amount: Int, emitFeedback: Boolean = true) {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        val target = amount.coerceAtLeast(0)
        val cargo = fleet.cargo
        val current = cargo.supplies
        val delta = target.toFloat() - current
        if (delta > 0.01f) {
            cargo.addSupplies(delta)
        } else if (delta < -0.01f) {
            cargo.removeSupplies(minOf(-delta, current))
        }
        val actual = cargo.supplies.roundToInt()
        val summary = "Set supplies to ${formatInt(actual)}."
        if (emitFeedback) {
            onPlayerStateChanged?.invoke()
            CommandDeckFeedback.reportSuccess(summary)
        } else {
            CommandDeckState.lastStatus.value = summary
            CommandDeckState.lastStatusIsError.value = false
            CommandDeckState.bumpRevision()
        }
    }

    fun fillSuppliesToHalfCargo() {
        val (sector, fleet) = campaignSectorAndFleet() ?: return
        val added = applyFillSuppliesToHalfCargo(sector, fleet)
        if (added <= 0) {
            CommandDeckFeedback.reportError("Supplies already at or above 50% cargo capacity (or cargo is full).")
            return
        }
        onPlayerStateChanged?.invoke()
        CommandDeckFeedback.reportSuccess(
            "Added ${formatInt(added)} supplies to 50% cargo (total: ${formatInt(fleet.cargo.supplies.roundToInt())})."
        )
    }

    fun fillSuppliesFreeSpace() {
        val (sector, fleet) = campaignSectorAndFleet() ?: return
        val cargo = fleet.cargo
        val unitSpace = getSupplyCargoSpace(sector)
        val canAdd = floor(cargo.spaceLeft.coerceAtLeast(0f) / unitSpace).toInt()
        if (canAdd <= 0) {
            CommandDeckFeedback.reportError("No free cargo space available for supplies.")
            return
        }
        cargo.addSupplies(canAdd.toFloat())
        onPlayerStateChanged?.invoke()
        CommandDeckFeedback.reportSuccess(
            "Filled free cargo with ${formatInt(canAdd)} supplies (total: ${formatInt(cargo.supplies.roundToInt())})."
        )
    }

    private fun applyFillSuppliesToHalfCargo(sector: SectorAPI, fleet: CampaignFleetAPI): Int {
        val cargo = fleet.cargo
        val unitSpace = getSupplyCargoSpace(sector)
        val targetSupplies = floor((cargo.maxCapacity * 0.5f) / unitSpace)
        val maxByFreeSpace = floor(cargo.spaceLeft.coerceAtLeast(0f) / unitSpace)
        val needed = (targetSupplies - cargo.supplies).coerceAtLeast(0f)
        val toAdd = minOf(needed, maxByFreeSpace).toInt()
        if (toAdd > 0) {
            cargo.addSupplies(toAdd.toFloat())
        }
        return toAdd
    }

    // -------------------------------------------------------------------------
    // 1.3 AddFuel
    // -------------------------------------------------------------------------

    fun addFuel(delta: Int) {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        if (delta == 0) {
            CommandDeckFeedback.reportError("Enter a non-zero fuel amount.")
            return
        }
        val cargo = fleet.cargo
        if (delta > 0) {
            cargo.addFuel(delta.toFloat())
            onPlayerStateChanged?.invoke()
            CommandDeckFeedback.reportSuccess(
                "Added ${formatInt(delta)} fuel (total: ${formatInt(cargo.fuel.roundToInt())} / ${formatInt(cargo.maxFuel.roundToInt())})."
            )
        } else {
            val toRemove = minOf((-delta).toFloat(), cargo.fuel).coerceAtLeast(0f)
            if (toRemove <= 0f) {
                CommandDeckFeedback.reportError("No fuel in tanks to remove.")
                return
            }
            cargo.removeFuel(toRemove)
            onPlayerStateChanged?.invoke()
            CommandDeckFeedback.reportSuccess(
                "Removed ${formatInt(toRemove.roundToInt())} fuel (total: ${formatInt(cargo.fuel.roundToInt())})."
            )
        }
    }

    fun setFuel(amount: Int, emitFeedback: Boolean = true) {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        val target = amount.coerceAtLeast(0)
        val cargo = fleet.cargo
        val current = cargo.fuel
        val delta = target.toFloat() - current
        if (delta > 0.01f) {
            cargo.addFuel(delta)
        } else if (delta < -0.01f) {
            cargo.removeFuel(minOf(-delta, current))
        }
        val actual = cargo.fuel.roundToInt()
        val summary = "Set fuel to ${formatInt(actual)} / ${formatInt(cargo.maxFuel.roundToInt())}."
        if (emitFeedback) {
            onPlayerStateChanged?.invoke()
            CommandDeckFeedback.reportSuccess(summary)
        } else {
            CommandDeckState.lastStatus.value = summary
            CommandDeckState.lastStatusIsError.value = false
            CommandDeckState.bumpRevision()
        }
    }

    fun fillFuelTanks() {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        val added = applyFillFuelTanks(fleet)
        if (added <= 0) {
            CommandDeckFeedback.reportError("Fuel tanks are already full.")
            return
        }
        onPlayerStateChanged?.invoke()
        CommandDeckFeedback.reportSuccess(
            "Topped off ${formatInt(added)} fuel (total: ${formatInt(fleet.cargo.fuel.roundToInt())} / ${formatInt(fleet.cargo.maxFuel.roundToInt())})."
        )
    }

    private fun applyFillFuelTanks(fleet: CampaignFleetAPI): Int {
        val cargo = fleet.cargo
        val freeFuel = cargo.freeFuelSpace.coerceAtLeast(0)
        if (freeFuel > 0) {
            cargo.addFuel(freeFuel.toFloat())
        }
        return freeFuel
    }

    // -------------------------------------------------------------------------
    // 1.4 AddCrew
    // -------------------------------------------------------------------------

    fun addCrew(delta: Int) {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        if (delta == 0) {
            CommandDeckFeedback.reportError("Enter a non-zero crew amount.")
            return
        }
        val cargo = fleet.cargo
        if (delta > 0) {
            applyAddCrewWithProportionalCR(fleet, delta)
            onPlayerStateChanged?.invoke()
            CommandDeckFeedback.reportSuccess(
                "Added ${formatInt(delta)} crew and synced CR (total: ${formatInt(cargo.crew)})."
            )
        } else {
            val toRemove = minOf(-delta, cargo.crew).coerceAtLeast(0)
            if (toRemove <= 0) {
                CommandDeckFeedback.reportError("No crew in fleet to remove.")
                return
            }
            cargo.removeCrew(toRemove)
            fleet.forceSync()
            onPlayerStateChanged?.invoke()
            CommandDeckFeedback.reportSuccess(
                "Removed ${formatInt(toRemove)} crew (total: ${formatInt(cargo.crew)})."
            )
        }
    }

    fun setCrew(amount: Int, emitFeedback: Boolean = true) {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        val target = amount.coerceAtLeast(0)
        val cargo = fleet.cargo
        val current = cargo.crew
        val delta = target - current
        if (delta > 0) {
            applyAddCrewWithProportionalCR(fleet, delta)
        } else if (delta < 0) {
            cargo.removeCrew(minOf(-delta, current))
            fleet.forceSync()
        }
        val summary = "Set crew to ${formatInt(cargo.crew)}."
        if (emitFeedback) {
            onPlayerStateChanged?.invoke()
            CommandDeckFeedback.reportSuccess(summary)
        } else {
            CommandDeckState.lastStatus.value = summary
            CommandDeckState.lastStatusIsError.value = false
            CommandDeckState.bumpRevision()
        }
    }

    fun fillMinCrew() {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        val totals = getCrewTotals(fleet)
        val needed = (totals.minRequired - totals.current).coerceAtLeast(0)
        if (needed <= 0) {
            CommandDeckFeedback.reportError("Fleet already meets minimum crew (${formatInt(totals.current)} / ${formatInt(totals.minRequired)}).")
            return
        }
        applyAddCrewWithProportionalCR(fleet, needed)
        onPlayerStateChanged?.invoke()
        CommandDeckFeedback.reportSuccess(
            "Added ${formatInt(needed)} crew to meet skeleton minimum (total: ${formatInt(fleet.cargo.crew)})."
        )
    }

    fun fillMaxCrew() {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        val totals = getCrewTotals(fleet)
        val marines = fleet.cargo.marines.coerceAtLeast(0)
        val freeForCrew = (totals.maxBerths - marines).coerceAtLeast(0)
        val cap = if (totals.maxRequired > 0) minOf(totals.maxRequired, freeForCrew) else freeForCrew
        val needed = (cap - totals.current).coerceAtLeast(0)
        if (needed <= 0) {
            val msg = if (marines > 0 && totals.current < totals.maxRequired) {
                "Fleet already fills available crew berths."
            } else {
                "Fleet already has full max crew."
            }
            CommandDeckFeedback.reportError(msg)
            return
        }
        applyAddCrewWithProportionalCR(fleet, needed)
        onPlayerStateChanged?.invoke()
        val scopeLabel = if (cap < totals.maxRequired) "available crew berths" else "full fleet complement"
        CommandDeckFeedback.reportSuccess(
            "Added ${formatInt(needed)} crew to $scopeLabel (total: ${formatInt(fleet.cargo.crew)})."
        )
    }

    private fun applyFillMaxCrew(fleet: CampaignFleetAPI): Int {
        val totals = getCrewTotals(fleet)
        val marines = fleet.cargo.marines.coerceAtLeast(0)
        val freeForCrew = (totals.maxBerths - marines).coerceAtLeast(0)
        val cap = if (totals.maxRequired > 0) minOf(totals.maxRequired, freeForCrew) else freeForCrew
        val target = maxOf(totals.minRequired, cap)
        val needed = (target - totals.current).coerceAtLeast(0)
        if (needed > 0) {
            applyAddCrewWithProportionalCR(fleet, needed)
        }
        return needed
    }

    private fun applyAddCrewWithProportionalCR(fleet: CampaignFleetAPI, amount: Int) {
        if (amount <= 0) return
        val oldMaxCr = HashMap<FleetMemberAPI, Float>()
        for (member in fleet.fleetData.membersListCopy) {
            if (!member.isMothballed) {
                oldMaxCr[member] = member.repairTracker.maxCR
            }
        }
        fleet.cargo.addCrew(amount)
        fleet.forceSync()
        for ((member, prevMaxCr) in oldMaxCr) {
            val tracker = member.repairTracker
            val newMaxCr = tracker.maxCR
            val crDelta = newMaxCr - prevMaxCr
            if (crDelta > 0f) {
                val curCr = tracker.getCR()
                val restored = (curCr + crDelta).coerceAtMost(newMaxCr)
                tracker.setCR(maxOf(curCr, restored))
            }
        }
        fleet.forceSync()
    }

    // -------------------------------------------------------------------------
    // 1.5 AddMarines
    // -------------------------------------------------------------------------

    fun addMarines(delta: Int) {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        if (delta == 0) {
            CommandDeckFeedback.reportError("Enter a non-zero marine amount.")
            return
        }
        val cargo = fleet.cargo
        if (delta > 0) {
            cargo.addMarines(delta)
            PlayerFleetPersonnelTracker.getInstance().update()
            onMarineStateChanged?.invoke()
            onPlayerStateChanged?.invoke()
            CommandDeckFeedback.reportSuccess(
                "Added ${formatInt(delta)} marines (total: ${formatInt(cargo.marines)})."
            )
        } else {
            val toRemove = minOf(-delta, cargo.marines).coerceAtLeast(0)
            if (toRemove <= 0) {
                CommandDeckFeedback.reportError("No marines in cargo to remove.")
                return
            }
            cargo.removeMarines(toRemove)
            PlayerFleetPersonnelTracker.getInstance().update()
            onMarineStateChanged?.invoke()
            onPlayerStateChanged?.invoke()
            CommandDeckFeedback.reportSuccess(
                "Removed ${formatInt(toRemove)} marines (total: ${formatInt(cargo.marines)})."
            )
        }
    }

    fun setMarines(amount: Int, emitFeedback: Boolean = true) {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        val target = amount.coerceAtLeast(0)
        val cargo = fleet.cargo
        val current = cargo.marines
        val delta = target - current
        if (delta > 0) {
            cargo.addMarines(delta)
        } else if (delta < 0) {
            cargo.removeMarines(minOf(-delta, current))
        }
        PlayerFleetPersonnelTracker.getInstance().update()
        onMarineStateChanged?.invoke()
        val summary = "Set marines to ${formatInt(cargo.marines)}."
        if (emitFeedback) {
            onPlayerStateChanged?.invoke()
            CommandDeckFeedback.reportSuccess(summary)
        } else {
            CommandDeckState.lastStatus.value = summary
            CommandDeckState.lastStatusIsError.value = false
            CommandDeckState.bumpRevision()
        }
    }

    fun fillFreeBerthsWithMarines() {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        val freeBerths = fleet.cargo.freeCrewSpace.coerceAtLeast(0)
        if (freeBerths <= 0) {
            CommandDeckFeedback.reportError("No free personnel berths available for marines.")
            return
        }
        fleet.cargo.addMarines(freeBerths)
        PlayerFleetPersonnelTracker.getInstance().update()
        onMarineStateChanged?.invoke()
        onPlayerStateChanged?.invoke()
        CommandDeckFeedback.reportSuccess(
            "Filled ${formatInt(freeBerths)} free berths with marines (total: ${formatInt(fleet.cargo.marines)})."
        )
    }

    // -------------------------------------------------------------------------
    // 1.6 AddMarineXP
    // -------------------------------------------------------------------------

    fun setMarineXpPercent(percent: Float, emitFeedback: Boolean = true) {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        val tracker = PlayerFleetPersonnelTracker.getInstance()
        tracker.update()
        val data = tracker.marineData
        if (fleet.cargo.marines <= 0 || data.num <= 0f) {
            if (emitFeedback) {
                CommandDeckFeedback.reportError("No marines in cargo.")
            }
            onMarineStateChanged?.invoke()
            return
        }
        val clampedPct = percent.coerceIn(0f, 100f)
        // Set xp directly to avoid vanilla PersonnelData.removeXP parameter-check bug.
        data.xp = (data.num * (clampedPct / 100f)).coerceIn(0f, data.num)
        tracker.update()
        val rank = data.rank
        val summary = "Set marine veterancy to ${clampedPct.roundToInt()}% (${rank.name})."
        if (emitFeedback) {
            onMarineStateChanged?.invoke()
            CommandDeckFeedback.reportSuccess(summary)
        } else {
            CommandDeckState.lastStatus.value = summary
            CommandDeckState.lastStatusIsError.value = false
            CommandDeckState.bumpRevision()
        }
    }

    fun maxEliteMarines() {
        setMarineXpPercent(100f, emitFeedback = true)
    }

    // -------------------------------------------------------------------------
    // 1.7 AddXP
    // -------------------------------------------------------------------------

    fun addXP(delta: Long) {
        val (sector, _) = campaignSectorAndFleet() ?: return
        if (delta == 0L) {
            CommandDeckFeedback.reportError("Enter a non-zero XP amount.")
            return
        }
        val stats = sector.playerStats
        if (delta > 0L) {
            val prevLevel = stats.level
            stats.addXP(delta, null, false, false, true)
            onPlayerStateChanged?.invoke()
            val levelNote = if (stats.level > prevLevel) " (now Lv. ${stats.level})" else ""
            CommandDeckFeedback.reportSuccess("Added ${formatInt(delta)} XP$levelNote.")
        } else {
            val toRemove = minOf(-delta, stats.getXP()).coerceAtLeast(0L)
            if (toRemove <= 0L) {
                CommandDeckFeedback.reportError("Commander XP is already 0.")
                return
            }
            // Use setXP to avoid vanilla's negative "Gained -X experience" message bug.
            stats.setXP((stats.getXP() - toRemove).coerceAtLeast(0L))
            onPlayerStateChanged?.invoke()
            CommandDeckFeedback.reportSuccess("Removed ${formatInt(toRemove)} XP (current: ${formatInt(stats.getXP())}).")
        }
    }

    fun setLevel(level: Int, emitFeedback: Boolean = true) {
        val (sector, _) = campaignSectorAndFleet() ?: return
        val stats = sector.playerStats
        val plugin = Global.getSettings().levelupPlugin
        val maxLevel = plugin.maxLevel.coerceAtLeast(1)
        val targetLevel = level.coerceIn(1, maxLevel)
        val currentLevel = stats.level

        if (targetLevel > currentLevel) {
            val targetXp = plugin.getXPForLevel(targetLevel)
            val needed = (targetXp - stats.getXP()).coerceAtLeast(0L)
            if (needed > 0L) {
                stats.addXP(needed, null, false, false, true)
            }
            if (stats.level < targetLevel) {
                stats.setLevel(targetLevel)
            }
        } else if (targetLevel < currentLevel) {
            var lostPoints = 0
            for (lvl in (targetLevel + 1)..currentLevel) {
                lostPoints += plugin.getPointsAtLevel(lvl)
            }
            stats.setLevel(targetLevel)
            stats.setXP(plugin.getXPForLevel(targetLevel))
            if (lostPoints > 0) {
                stats.setPoints((stats.points - lostPoints).coerceAtLeast(0))
            }
        }

        val summary = "Set commander level to Lv. ${stats.level} / $maxLevel (${formatInt(stats.getXP())} XP)."
        if (emitFeedback) {
            onPlayerStateChanged?.invoke()
            CommandDeckFeedback.reportSuccess(summary)
        } else {
            CommandDeckState.lastStatus.value = summary
            CommandDeckState.lastStatusIsError.value = false
            CommandDeckState.bumpRevision()
        }
    }

    fun setExperience(xp: Long, emitFeedback: Boolean = true) {
        val (sector, _) = campaignSectorAndFleet() ?: return
        val stats = sector.playerStats
        val plugin = Global.getSettings().levelupPlugin
        val maxLevel = plugin.maxLevel.coerceAtLeast(1)
        val targetXp = xp.coerceAtLeast(0L)
        val currentXp = stats.getXP()

        if (targetXp > currentXp) {
            stats.addXP(targetXp - currentXp, null, false, false, true)
        } else if (targetXp < currentXp) {
            // Use setXP to avoid vanilla's negative XP popup, then reconcile level cleanly downward.
            stats.setXP(targetXp)
            var reconciledLevel = 1
            for (lvl in 2..maxLevel) {
                if (plugin.getXPForLevel(lvl) <= targetXp) {
                    reconciledLevel = lvl
                } else {
                    break
                }
            }
            if (reconciledLevel < stats.level) {
                var lostPoints = 0
                for (lvl in (reconciledLevel + 1)..stats.level) {
                    lostPoints += plugin.getPointsAtLevel(lvl)
                }
                stats.setLevel(reconciledLevel)
                if (lostPoints > 0) {
                    stats.setPoints((stats.points - lostPoints).coerceAtLeast(0))
                }
            }
        }

        val summary = "Set commander XP to ${formatInt(stats.getXP())} (Lv. ${stats.level})."
        if (emitFeedback) {
            onPlayerStateChanged?.invoke()
            CommandDeckFeedback.reportSuccess(summary)
        } else {
            CommandDeckState.lastStatus.value = summary
            CommandDeckState.lastStatusIsError.value = false
            CommandDeckState.bumpRevision()
        }
    }

    fun addOneLevel() {
        val (sector, _) = campaignSectorAndFleet() ?: return
        val stats = sector.playerStats
        val plugin = Global.getSettings().levelupPlugin
        val maxLevel = plugin.maxLevel
        if (stats.level >= maxLevel) {
            CommandDeckFeedback.reportError("Commander is already at max level (Lv. $maxLevel).")
            return
        }
        val nextXp = plugin.getXPForLevel(stats.level + 1)
        val needed = (nextXp - stats.getXP()).coerceAtLeast(1L)
        stats.addXP(needed, null, false, false, true)
        onPlayerStateChanged?.invoke()
        CommandDeckFeedback.reportSuccess("Leveled commander to Lv. ${stats.level} (+${formatInt(needed)} XP).")
    }

    fun setMaxLevel() {
        val (sector, _) = campaignSectorAndFleet() ?: return
        val stats = sector.playerStats
        val plugin = Global.getSettings().levelupPlugin
        val maxLevel = plugin.maxLevel
        if (stats.level >= maxLevel) {
            CommandDeckFeedback.reportError("Commander is already at max level (Lv. $maxLevel).")
            return
        }
        val targetXp = plugin.getXPForLevel(maxLevel)
        val needed = (targetXp - stats.getXP()).coerceAtLeast(1L)
        stats.addXP(needed, null, false, false, true)
        onPlayerStateChanged?.invoke()
        CommandDeckFeedback.reportSuccess("Advanced commander to max level Lv. ${stats.level} (+${formatInt(needed)} XP).")
    }

    // -------------------------------------------------------------------------
    // 1.8 AddSkillPoints
    // -------------------------------------------------------------------------

    fun addSkillPoints(delta: Int) {
        val (sector, _) = campaignSectorAndFleet() ?: return
        if (delta == 0) {
            CommandDeckFeedback.reportError("Enter a non-zero skill point change.")
            return
        }
        val stats = sector.playerStats
        if (delta > 0) {
            stats.addPoints(delta)
            CommandDeckFeedback.reportSuccess("Added ${formatInt(delta)} skill point(s) (unspent: ${formatInt(stats.points)}).")
        } else {
            val toRemove = minOf(-delta, stats.points).coerceAtLeast(0)
            if (toRemove <= 0) {
                CommandDeckFeedback.reportError("Skill points are already 0.")
                return
            }
            stats.setPoints((stats.points - toRemove).coerceAtLeast(0))
            CommandDeckFeedback.reportSuccess("Removed ${formatInt(toRemove)} skill point(s) (unspent: ${formatInt(stats.points)}).")
        }
    }

    fun setSkillPoints(points: Int) {
        val (sector, _) = campaignSectorAndFleet() ?: return
        val target = points.coerceAtLeast(0)
        sector.playerStats.setPoints(target)
        CommandDeckFeedback.reportSuccess("Set skill points to ${formatInt(target)}.")
    }

    fun setSkillPointsZero() {
        val (sector, _) = campaignSectorAndFleet() ?: return
        val stats = sector.playerStats
        if (stats.points == 0) {
            CommandDeckFeedback.reportError("Skill points are already 0.")
            return
        }
        stats.setPoints(0)
        CommandDeckFeedback.reportSuccess("Set unspent skill points to 0.")
    }

    /**
     * Computes the normal unspent skill points for the player's current level:
     * sum(1..level) { levelupPlugin.getPointsAtLevel(lvl) } minus learned non-permanent,
     * non-aptitude skills (clamped >= 0).
     */
    fun getNormalUnspentSkillPoints(): Int {
        if (Global.getCurrentState() != GameState.CAMPAIGN) return 0
        val sector = Global.getSector() ?: return 0
        val stats = sector.playerStats ?: return 0
        val plugin = Global.getSettings().levelupPlugin
        val level = stats.level.coerceAtLeast(1)
        var totalEarned = 0
        for (lvl in 1..level) {
            totalEarned += plugin.getPointsAtLevel(lvl)
        }
        var spent = 0
        val settings = Global.getSettings()
        for (id in settings.sortedSkillIds) {
            val spec = settings.getSkillSpec(id) ?: continue
            if (spec.isAptitudeEffect || spec.isPermanent) continue
            if (stats.getSkillLevel(id) >= 1f) {
                spent++
            }
        }
        return (totalEarned - spent).coerceAtLeast(0)
    }

    fun resetSkillPointsToNormal() {
        val (sector, _) = campaignSectorAndFleet() ?: return
        val stats = sector.playerStats
        val normalPoints = getNormalUnspentSkillPoints()
        if (stats.points == normalPoints) {
            CommandDeckFeedback.reportError("Skill points are already at the normal amount ($normalPoints).")
            return
        }
        stats.setPoints(normalPoints)
        CommandDeckFeedback.reportSuccess(
            "Reset skill points to normal ($normalPoints unspent for Lv. ${stats.level})."
        )
    }

    // -------------------------------------------------------------------------
    // 1.9 AddStoryPoints
    // -------------------------------------------------------------------------

    fun addStoryPoints(delta: Int) {
        val (sector, _) = campaignSectorAndFleet() ?: return
        if (delta == 0) {
            CommandDeckFeedback.reportError("Enter a non-zero story point change.")
            return
        }
        val stats = sector.playerStats
        if (delta > 0) {
            stats.addStoryPoints(delta)
            CommandDeckFeedback.reportSuccess("Added ${formatInt(delta)} story point(s) (total: ${formatInt(stats.storyPoints)}).")
        } else {
            val toRemove = minOf(-delta, stats.storyPoints).coerceAtLeast(0)
            if (toRemove <= 0) {
                CommandDeckFeedback.reportError("Story points are already 0.")
                return
            }
            stats.setStoryPoints((stats.storyPoints - toRemove).coerceAtLeast(0))
            CommandDeckFeedback.reportSuccess("Removed ${formatInt(toRemove)} story point(s) (total: ${formatInt(stats.storyPoints)}).")
        }
    }

    fun setStoryPoints(points: Int) {
        val (sector, _) = campaignSectorAndFleet() ?: return
        val target = points.coerceAtLeast(0)
        sector.playerStats.setStoryPoints(target)
        CommandDeckFeedback.reportSuccess("Set story points to ${formatInt(target)}.")
    }

    fun setPlayerPortrait(spritePath: String) {
        val (sector, _) = campaignSectorAndFleet() ?: return
        val trimmed = spritePath.trim()
        if (trimmed.isEmpty()) {
            CommandDeckFeedback.reportError("Portrait sprite path cannot be empty.")
            return
        }
        sector.characterData?.setPortraitName(trimmed)
        sector.playerPerson.portraitSprite = trimmed
        CommandDeckFeedback.reportSuccess("Updated commander portrait.")
    }

    // -------------------------------------------------------------------------
    // Combined Quick Action Hook (Wave 3 -> CommandDeckHooks.onResupplyAndRepair)
    // -------------------------------------------------------------------------

    fun resupplyAndRepairFleet() {
        val (sector, fleet) = campaignSectorAndFleet() ?: return

        val suppliesAdded = applyFillSuppliesToHalfCargo(sector, fleet)
        val fuelAdded = applyFillFuelTanks(fleet)
        val crewAdded = applyFillMaxCrew(fleet)

        var repairedCount = 0
        for (member in fleet.fleetData.membersListCopy) {
            val status = member.status
            val tracker = member.repairTracker
            val neededRepair = status.needsRepairs() || status.hullFraction < 0.999f || tracker.getCR() < tracker.maxCR - 0.001f
            status.repairFully()
            tracker.setCR(maxOf(tracker.getCR(), tracker.maxCR))
            member.setStatUpdateNeeded(true)
            if (neededRepair) {
                repairedCount++
            }
        }
        fleet.forceSync()
        onPlayerStateChanged?.invoke()

        val parts = mutableListOf<String>()
        if (suppliesAdded > 0) parts += "+${formatInt(suppliesAdded)} supplies"
        if (fuelAdded > 0) parts += "+${formatInt(fuelAdded)} fuel"
        if (crewAdded > 0) parts += "+${formatInt(crewAdded)} crew"
        if (repairedCount > 0) parts += "repaired $repairedCount ship(s) & max CR"

        val summary = if (parts.isEmpty()) {
            "Fleet is already resupplied and at full hull and max CR."
        } else {
            "Resupply & Repair: ${parts.joinToString(", ")}."
        }
        CommandDeckFeedback.reportSuccess(summary)
    }

    fun parseSignedLong(raw: String): Long? {
        val cleaned = raw.trim().replace(",", "").replace("_", "")
        if (cleaned.isEmpty()) return null
        return cleaned.toLongOrNull()
    }

    fun parseSignedInt(raw: String): Int? {
        val parsed = parseSignedLong(raw) ?: return null
        if (abs(parsed) > Int.MAX_VALUE.toLong()) return null
        return parsed.toInt()
    }
}
