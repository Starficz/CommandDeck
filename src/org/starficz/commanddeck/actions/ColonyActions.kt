package org.starficz.commanddeck.actions

import com.fs.starfarer.api.GameState
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.econ.MarketAPI
import com.fs.starfarer.api.campaign.econ.MarketAPI.SurveyLevel
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI
import com.fs.starfarer.api.characters.MarketConditionSpecAPI
import com.fs.starfarer.api.impl.campaign.ids.Industries
import com.fs.starfarer.api.impl.campaign.ids.Submarkets
import com.fs.starfarer.api.impl.campaign.intel.deciv.DecivTracker
import com.fs.starfarer.api.impl.campaign.population.CoreImmigrationPluginImpl
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.MarketCMD
import com.fs.starfarer.api.impl.campaign.submarkets.BaseSubmarketPlugin
import com.fs.starfarer.api.loading.IndustrySpecAPI
import com.fs.starfarer.api.util.Misc
import org.starficz.commanddeck.scripts.DeferredDialogScript
import org.starficz.commanddeck.state.CommandDeckFeedback
import org.starficz.commanddeck.state.CommandDeckState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

enum class ConditionCategory(val id: String, val label: String) {
    ALL("all", "All"),
    RESOURCES("resources", "Resources"),
    CLIMATE("climate", "Climate"),
    RUINS("ruins", "Ruins"),
    OTHER("other", "Other")
}

/**
 * Campaign backend for Domain 5: Colonies & Markets (12 Console Commands equivalents).
 * Covers OpenMarket, SetMarketSize, AdjustMarketStability, FastBuild, AddCondition,
 * RemoveCondition, AddIndustry, RemoveIndustry, AddSubmarket, RemoveSubmarket,
 * DestroyColony, and ForceMarketUpdate.
 */
object ColonyActions {
    const val STABILITY_MOD_ID = "cmddeck_stability"

    private val POPULATION_REGEX = Regex("^population_(\\d+)$")

    private val RESOURCE_GROUPS = setOf("ore", "rare_ore", "volatiles", "organics", "farmland")
    private val CLIMATE_GROUPS = setOf(
        "temperature", "atmosphere", "gravity", "light", "tectonic",
        "weather", "biosphere", "climate", "hydrosphere"
    )
    private val CLIMATE_IDS = setOf(
        "habitable", "hot", "very_hot", "cold", "very_cold",
        "toxic_atmosphere", "dense_atmosphere", "thin_atmosphere", "no_atmosphere",
        "mild_climate", "extreme_weather", "low_gravity", "high_gravity",
        "dark", "poor_light", "tectonic_activity", "extreme_tectonic_activity",
        "meteor_impacts", "inimical_biosphere", "water_surface", "irradiated"
    )

    fun isCampaignActive(): Boolean {
        return Global.getCurrentState() == GameState.CAMPAIGN &&
            Global.getSector()?.playerFleet != null
    }

    fun getDockedMarket(): MarketAPI? {
        if (!isCampaignActive()) return null
        val market = Global.getSector().campaignUI?.currentInteractionDialog?.interactionTarget?.market
        return market?.takeIf { !it.isPlanetConditionMarketOnly }
    }

    fun getAllActiveMarkets(): List<MarketAPI> {
        if (!isCampaignActive()) return emptyList()
        return Global.getSector().economy?.marketsCopy
            ?.filter { !it.isPlanetConditionMarketOnly }
            ?: emptyList()
    }

    /**
     * 4-tier market auto-selection so the Colonies editor pane is never blank:
     * 1. Currently docked market
     * 2. Preserved selection if still alive in sector economy
     * 3. First player-owned colony
     * 4. Nearest inhabited market in the sector
     */
    fun resolveInitialMarket(preferredMarketId: String?): MarketAPI? {
        val markets = getAllActiveMarkets()
        if (markets.isEmpty()) return null

        val docked = getDockedMarket()
        if (docked != null && markets.any { it.id == docked.id }) {
            return docked
        }

        if (preferredMarketId != null) {
            val preserved = markets.firstOrNull { it.id == preferredMarketId }
            if (preserved != null) return preserved
        }

        val playerColony = markets.firstOrNull { it.isPlayerOwned }
        if (playerColony != null) return playerColony

        return markets.minByOrNull { distanceToPlayerLY(it) }
    }

    fun distanceToPlayerLY(market: MarketAPI): Float {
        val fleet = Global.getSector()?.playerFleet ?: return Float.MAX_VALUE
        val playerLoc = fleet.containingLocation
        val marketLoc = market.containingLocation
        if (playerLoc != null && marketLoc != null && playerLoc == marketLoc) {
            return 0f
        }
        val from = fleet.locationInHyperspace ?: return Float.MAX_VALUE
        val to = market.locationInHyperspace ?: return Float.MAX_VALUE
        return Misc.getDistanceLY(from, to)
    }

    /**
     * Public entry point for OpenMarket (also wired into CommandDeckHooks.onOpenMarket by Wave 3).
     * Closes the cheat menu first and opens the interaction dialog on the next campaign frame.
     */
    fun openMarketRemote(market: MarketAPI) {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Open Market is only available in campaign.")
            return
        }
        if (market.isPlanetConditionMarketOnly) {
            CommandDeckFeedback.reportError("${market.name} is not a colonized market.")
            return
        }
        val entity = market.primaryEntity
        if (entity == null) {
            CommandDeckFeedback.reportError("${market.name} has no station or planet to dock with.")
            return
        }

        val marketName = market.name
        DeferredDialogScript.scheduleAfterClose {
            val ui = Global.getSector()?.campaignUI
            if (ui == null) {
                CommandDeckFeedback.reportError("Campaign UI unavailable.")
                return@scheduleAfterClose
            }
            val currentDialog = ui.currentInteractionDialog
            if (currentDialog != null) {
                if (currentDialog.interactionTarget == entity) {
                    CommandDeckFeedback.reportSuccess("Already docked at $marketName.")
                    return@scheduleAfterClose
                }
                currentDialog.dismiss()
                DeferredDialogScript.schedule(delayFrames = 2) {
                    val refreshedUi = Global.getSector()?.campaignUI
                    if (refreshedUi != null && refreshedUi.showInteractionDialog(entity)) {
                        CommandDeckFeedback.reportSuccess("Opened market $marketName.")
                    } else {
                        CommandDeckFeedback.reportError("Could not open $marketName while another UI is active.")
                    }
                }
                return@scheduleAfterClose
            }
            if (ui.isShowingMenu) {
                CommandDeckFeedback.reportError("Close the current campaign menu before opening $marketName.")
                return@scheduleAfterClose
            }
            if (ui.showInteractionDialog(entity)) {
                CommandDeckFeedback.reportSuccess("Opened market $marketName.")
            } else {
                CommandDeckFeedback.reportError("Failed to open interaction dialog for $marketName.")
            }
        }
    }

    fun setMarketSize(market: MarketAPI, newSize: Int) {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Set Market Size is only available in campaign.")
            return
        }
        if (market.isPlanetConditionMarketOnly) {
            CommandDeckFeedback.reportError("${market.name} is uncolonized.")
            return
        }

        val clamped = newSize.coerceIn(1, 10)
        try {
            for (i in 0..10) {
                market.removeCondition("population_$i")
            }
            for (cond in market.conditions.toList()) {
                if (POPULATION_REGEX.matches(cond.id)) {
                    market.removeSpecificCondition(cond.idForPluginModifications)
                }
            }

            market.addCondition("population_$clamped")
            market.size = clamped

            val plugin = Misc.getImmigrationPlugin(market)
            val weight = plugin?.getWeightForMarketSize(clamped.toFloat())
                ?: CoreImmigrationPluginImpl.getWeightForMarketSizeStatic(clamped.toFloat())
            market.population.setWeight(weight)
            market.population.normalize()

            if (clamped >= Misc.getMaxMarketSize(market)) {
                market.setImmigrationIncentivesOn(false)
            }

            market.reapplyConditions()
            market.reapplyIndustries()

            val maxSize = Misc.getMaxMarketSize(market)
            val note = if (clamped > maxSize) " (above standard max $maxSize)" else ""
            CommandDeckFeedback.reportSuccess("Set ${market.name} size to $clamped$note.")
        } catch (t: Throwable) {
            Global.getLogger(ColonyActions::class.java).error("Failed to set market size", t)
            CommandDeckFeedback.reportError("Failed to set size on ${market.name}: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    fun getStabilityCheatMod(market: MarketAPI): Float {
        return market.stability.getFlatStatMod(STABILITY_MOD_ID)?.value ?: 0f
    }

    fun setMarketStability(market: MarketAPI, targetStability: Int, reportFeedback: Boolean = true) {
        if (!isCampaignActive()) {
            if (reportFeedback) {
                CommandDeckFeedback.reportError("Adjust Market Stability is only available in campaign.")
            }
            return
        }
        if (market.isPlanetConditionMarketOnly) {
            if (reportFeedback) {
                CommandDeckFeedback.reportError("${market.name} is uncolonized.")
            }
            return
        }

        val clamped = targetStability.coerceIn(0, 10)
        val currentMod = getStabilityCheatMod(market)
        val baseWithoutMod = market.stability.modifiedValue - currentMod
        val needed = when {
            clamped == 10 && baseWithoutMod >= 10f -> 0f
            clamped == 0 && baseWithoutMod <= 0f -> 0f
            else -> clamped.toFloat() - baseWithoutMod
        }
        if (abs(needed) < 0.001f) {
            market.stability.unmodify(STABILITY_MOD_ID)
        } else {
            market.stability.modifyFlat(STABILITY_MOD_ID, needed, "Command Deck")
        }

        val effective = market.stabilityValue.roundToInt().coerceIn(0, 10)
        val modStr = formatSignedInt(getStabilityCheatMod(market).roundToInt())
        if (reportFeedback) {
            CommandDeckFeedback.reportSuccess("${market.name} stability set to $effective/10 (bonus: $modStr).")
        } else {
            CommandDeckState.bumpRevision()
        }
    }

    fun adjustMarketStability(market: MarketAPI, delta: Int) {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Adjust Market Stability is only available in campaign.")
            return
        }
        if (market.isPlanetConditionMarketOnly) {
            CommandDeckFeedback.reportError("${market.name} is uncolonized.")
            return
        }

        val currentMod = getStabilityCheatMod(market)
        val newMod = currentMod + delta.toFloat()
        if (newMod == 0f) {
            market.stability.unmodify(STABILITY_MOD_ID)
        } else {
            market.stability.modifyFlat(STABILITY_MOD_ID, newMod, "Command Deck")
        }

        val effective = market.stabilityValue.roundToInt().coerceIn(0, 10)
        val sign = if (delta > 0) "+$delta" else "$delta"
        val modStr = formatSignedInt(newMod.roundToInt())
        CommandDeckFeedback.reportSuccess("${market.name} stability $sign -> $effective/10 (bonus: $modStr).")
    }

    fun setMarketStabilityMax(market: MarketAPI) {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Adjust Market Stability is only available in campaign.")
            return
        }
        if (market.isPlanetConditionMarketOnly) {
            CommandDeckFeedback.reportError("${market.name} is uncolonized.")
            return
        }

        val currentMod = getStabilityCheatMod(market)
        val baseWithoutMod = market.stability.modifiedValue - currentMod
        val needed = ceil((10f - baseWithoutMod).coerceAtLeast(0f))
        if (needed <= 0f) {
            market.stability.unmodify(STABILITY_MOD_ID)
        } else {
            market.stability.modifyFlat(STABILITY_MOD_ID, needed, "Command Deck")
        }

        val effective = market.stabilityValue.roundToInt().coerceIn(0, 10)
        val modStr = formatSignedInt(needed.roundToInt())
        CommandDeckFeedback.reportSuccess("${market.name} stability set to $effective/10 (bonus: $modStr).")
    }

    fun resetMarketStabilityMod(market: MarketAPI) {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Reset Stability Bonus is only available in campaign.")
            return
        }
        market.stability.unmodify(STABILITY_MOD_ID)
        val effective = market.stabilityValue.roundToInt().coerceIn(0, 10)
        CommandDeckFeedback.reportSuccess("Reset ${market.name} stability bonus (now $effective/10).")
    }

    fun countActiveBuilds(market: MarketAPI): Int {
        return market.industries.count { it.id != Industries.POPULATION && (it.isBuilding || it.isUpgrading) }
    }

    fun countAllPlayerColonyActiveBuilds(): Int {
        if (!isCampaignActive()) return 0
        return getAllActiveMarkets()
            .filter { it.isPlayerOwned }
            .sumOf { countActiveBuilds(it) }
    }

    fun fastBuildMarket(market: MarketAPI) {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Fast Build is only available in campaign.")
            return
        }
        if (market.isPlanetConditionMarketOnly) {
            CommandDeckFeedback.reportError("${market.name} is uncolonized.")
            return
        }

        var completed = 0
        for (industry in market.industries.toList()) {
            if (industry.id == Industries.POPULATION) continue
            if (industry.isBuilding || industry.isUpgrading) {
                industry.finishBuildingOrUpgrading()
                completed++
            }
        }
        if (completed == 0) {
            CommandDeckFeedback.reportError("No industries building or upgrading on ${market.name}.")
            return
        }
        market.reapplyIndustries()
        val noun = if (completed == 1) "industry" else "industries"
        CommandDeckFeedback.reportSuccess("Completed $completed $noun on ${market.name}.")
    }

    fun fastBuildAllPlayerColonies() {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Fast Build is only available in campaign.")
            return
        }

        val playerColonies = getAllActiveMarkets().filter { it.isPlayerOwned }
        if (playerColonies.isEmpty()) {
            CommandDeckFeedback.reportError("You do not own any colonies.")
            return
        }

        var totalCompleted = 0
        var coloniesAffected = 0
        for (market in playerColonies) {
            var localCount = 0
            for (industry in market.industries.toList()) {
                if (industry.id == Industries.POPULATION) continue
                if (industry.isBuilding || industry.isUpgrading) {
                    industry.finishBuildingOrUpgrading()
                    localCount++
                }
            }
            if (localCount > 0) {
                market.reapplyIndustries()
                totalCompleted += localCount
                coloniesAffected++
            }
        }

        if (totalCompleted == 0) {
            CommandDeckFeedback.reportError("No industries building or upgrading across player colonies.")
            return
        }
        val indNoun = if (totalCompleted == 1) "industry" else "industries"
        val colNoun = if (coloniesAffected == 1) "colony" else "colonies"
        CommandDeckFeedback.reportSuccess("Completed $totalCompleted $indNoun across $coloniesAffected player $colNoun.")
    }

    fun isPopulationCondition(conditionId: String): Boolean = POPULATION_REGEX.matches(conditionId)

    fun classifyCondition(spec: MarketConditionSpecAPI): ConditionCategory {
        val id = spec.id.lowercase(Locale.ROOT)
        val group = spec.genSpec?.group?.lowercase(Locale.ROOT).orEmpty()
        return when {
            id.contains("ruins") || group == "ruins" -> ConditionCategory.RUINS
            group in RESOURCE_GROUPS ||
                id.startsWith("ore_") ||
                id.startsWith("rare_ore_") ||
                id.startsWith("volatiles_") ||
                id.startsWith("organics_") ||
                id.startsWith("farmland_") -> ConditionCategory.RESOURCES
            group in CLIMATE_GROUPS || id in CLIMATE_IDS -> ConditionCategory.CLIMATE
            else -> ConditionCategory.OTHER
        }
    }

    fun findConflictingConditions(market: MarketAPI, spec: MarketConditionSpecAPI): List<MarketConditionAPI> {
        val gen = spec.genSpec
        val exclusive = gen?.requiresNotAny ?: emptySet()
        val group = gen?.group?.takeIf { it.isNotBlank() }

        return market.conditions.filter { other ->
            if (other.id == spec.id) return@filter false
            val otherGen = other.genSpec
            val mutuallyExclusive = other.id in exclusive ||
                (otherGen?.requiresNotAny?.contains(spec.id) == true)
            val sameGroup = group != null &&
                otherGen != null &&
                !otherGen.group.isNullOrBlank() &&
                otherGen.group == group
            mutuallyExclusive || sameGroup
        }
    }

    fun addCondition(market: MarketAPI, conditionId: String) {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Add Condition is only available in campaign.")
            return
        }

        val popMatch = POPULATION_REGEX.matchEntire(conditionId)
        if (popMatch != null) {
            val targetSize = popMatch.groupValues[1].toIntOrNull()
            if (targetSize != null) {
                setMarketSize(market, targetSize)
                return
            }
        }

        val spec = Global.getSettings().getMarketConditionSpec(conditionId)
        if (spec == null) {
            CommandDeckFeedback.reportError("Unknown market condition '$conditionId'.")
            return
        }
        if (market.hasCondition(conditionId)) {
            CommandDeckFeedback.reportError("${market.name} already has condition '${spec.name}'.")
            return
        }

        val conflicts = findConflictingConditions(market, spec).toMutableList()
        var addedToken: String? = null
        try {
            addedToken = market.addCondition(conditionId)
            val addedCond = market.getSpecificCondition(addedToken)

            // Also inspect the instantiated condition's genSpec in case it adds extra exclusions.
            val addedGen = addedCond?.genSpec
            if (addedGen != null) {
                val addedGroup = addedGen.group?.takeIf { it.isNotBlank() }
                val addedExclusive = addedGen.requiresNotAny ?: emptySet()
                for (other in market.conditions) {
                    if (other == addedCond || other.id == conditionId) continue
                    val otherGen = other.genSpec
                    val conflict = other.id in addedExclusive ||
                        (addedGroup != null && otherGen != null && !otherGen.group.isNullOrBlank() && otherGen.group == addedGroup)
                    if (conflict && conflicts.none { it.idForPluginModifications == other.idForPluginModifications }) {
                        conflicts.add(other)
                    }
                }
            }

            val removedNames = mutableListOf<String>()
            for (conflict in conflicts) {
                if (isPopulationCondition(conflict.id)) continue
                removedNames.add(conflict.name ?: conflict.id)
                market.removeSpecificCondition(conflict.idForPluginModifications)
            }

            if (addedCond != null && addedCond.requiresSurveying()) {
                if (market.surveyLevel == SurveyLevel.FULL || !market.isPlanetConditionMarketOnly) {
                    addedCond.isSurveyed = true
                }
            }

            market.reapplyConditions()

            val replacedNote = if (removedNames.isNotEmpty()) {
                " (replaced ${removedNames.joinToString(", ")})"
            } else {
                ""
            }
            CommandDeckFeedback.reportSuccess("Added '${spec.name}' to ${market.name}$replacedNote.")
        } catch (t: Throwable) {
            if (addedToken != null) {
                try {
                    market.removeSpecificCondition(addedToken)
                    market.reapplyConditions()
                } catch (_: Throwable) {
                    // Best-effort rollback if the condition plugin threw on apply.
                }
            }
            Global.getLogger(ColonyActions::class.java).error("Failed to add condition $conditionId", t)
            CommandDeckFeedback.reportError("Failed to add '${spec.name}': ${t.message ?: t.javaClass.simpleName}")
        }
    }

    fun removeCondition(market: MarketAPI, condition: MarketConditionAPI) {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Remove Condition is only available in campaign.")
            return
        }
        if (isPopulationCondition(condition.id)) {
            CommandDeckFeedback.reportError("Change population condition via Colony Size.")
            return
        }

        val name = condition.name ?: condition.id
        try {
            val token = condition.idForPluginModifications
            if (token != null && market.hasSpecificCondition(token)) {
                market.removeSpecificCondition(token)
            } else {
                market.removeCondition(condition.id)
            }
            market.reapplyConditions()
            CommandDeckFeedback.reportSuccess("Removed condition '$name' from ${market.name}.")
        } catch (t: Throwable) {
            Global.getLogger(ColonyActions::class.java).error("Failed to remove condition ${condition.id}", t)
            CommandDeckFeedback.reportError("Failed to remove '$name': ${t.message ?: t.javaClass.simpleName}")
        }
    }

    fun getUpgradeChain(spec: IndustrySpecAPI): List<IndustrySpecAPI> {
        val result = mutableListOf<IndustrySpecAPI>()
        val visited = mutableSetOf(spec.id)
        var nextId = spec.upgrade
        while (!nextId.isNullOrBlank() && visited.add(nextId)) {
            val nextSpec = Global.getSettings().getIndustrySpec(nextId) ?: break
            result.add(nextSpec)
            nextId = nextSpec.upgrade
        }
        return result
    }

    fun getDowngradeChain(spec: IndustrySpecAPI): List<IndustrySpecAPI> {
        val result = mutableListOf<IndustrySpecAPI>()
        val visited = mutableSetOf(spec.id)
        var nextId = spec.downgrade
        while (!nextId.isNullOrBlank() && visited.add(nextId)) {
            val nextSpec = Global.getSettings().getIndustrySpec(nextId) ?: break
            result.add(nextSpec)
            nextId = nextSpec.downgrade
        }
        return result
    }

    /**
     * Walks BOTH upgrade and downgrade chains cleanly (fixing Console Commands' inverted null check bug).
     */
    fun findConflictingIndustries(market: MarketAPI, spec: IndustrySpecAPI): List<IndustrySpecAPI> {
        val related = getUpgradeChain(spec) + getDowngradeChain(spec)
        return related.filter { it.id != spec.id && market.hasIndustry(it.id) }
    }

    fun addIndustry(
        market: MarketAPI,
        industryId: String,
        rawParams: String = "",
        instantComplete: Boolean = true
    ) {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Add Industry is only available in campaign.")
            return
        }
        if (market.isPlanetConditionMarketOnly) {
            CommandDeckFeedback.reportError("${market.name} is uncolonized.")
            return
        }

        val spec = Global.getSettings().getIndustrySpec(industryId)
        if (spec == null) {
            CommandDeckFeedback.reportError("Unknown industry '$industryId'.")
            return
        }
        if (market.hasIndustry(industryId)) {
            CommandDeckFeedback.reportError("${market.name} already has '${spec.name}'.")
            return
        }

        try {
            val conflicts = findConflictingIndustries(market, spec)
            val replacedNames = mutableListOf<String>()
            for (conflict in conflicts) {
                if (conflict.id == Industries.POPULATION) continue
                replacedNames.add(conflict.name)
                market.removeIndustry(conflict.id, null, true)
            }

            val params = rawParams.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (params.isNotEmpty()) {
                market.addIndustry(industryId, params)
            } else {
                market.addIndustry(industryId)
            }

            val added = market.getIndustry(industryId)
            if (added != null) {
                if (instantComplete) {
                    added.finishBuildingOrUpgrading()
                } else {
                    added.startBuilding()
                }
            }
            market.reapplyIndustries()

            val parts = mutableListOf<String>()
            if (replacedNames.isNotEmpty()) {
                parts.add("replaced ${replacedNames.joinToString(", ")}")
            }
            if (!instantComplete) {
                parts.add("building")
            }
            if (market.industries.size > 12) {
                parts.add("warning: ${market.industries.size}/12 slots")
            }
            val suffix = if (parts.isNotEmpty()) " (${parts.joinToString("; ")})" else ""
            CommandDeckFeedback.reportSuccess("Added '${spec.name}' to ${market.name}$suffix.")
        } catch (t: Throwable) {
            Global.getLogger(ColonyActions::class.java).error("Failed to add industry $industryId", t)
            CommandDeckFeedback.reportError("Failed to add '${spec.name}': ${t.message ?: t.javaClass.simpleName}")
        }
    }

    fun removeIndustry(market: MarketAPI, industryId: String) {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Remove Industry is only available in campaign.")
            return
        }
        if (industryId == Industries.POPULATION) {
            CommandDeckFeedback.reportError("Population & Infrastructure cannot be removed.")
            return
        }
        val existing = market.getIndustry(industryId)
        if (existing == null) {
            CommandDeckFeedback.reportError("${market.name} does not have industry '$industryId'.")
            return
        }

        val name = existing.currentName ?: existing.spec?.name ?: industryId
        try {
            market.removeIndustry(industryId, null, false)
            market.reapplyIndustries()
            CommandDeckFeedback.reportSuccess("Removed '$name' from ${market.name}.")
        } catch (t: Throwable) {
            Global.getLogger(ColonyActions::class.java).error("Failed to remove industry $industryId", t)
            CommandDeckFeedback.reportError("Failed to remove '$name': ${t.message ?: t.javaClass.simpleName}")
        }
    }

    fun addSubmarket(market: MarketAPI, submarketId: String) {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Add Submarket is only available in campaign.")
            return
        }
        if (market.isPlanetConditionMarketOnly) {
            CommandDeckFeedback.reportError("${market.name} is uncolonized.")
            return
        }
        if (market.hasSubmarket(submarketId)) {
            CommandDeckFeedback.reportError("${market.name} already has submarket '$submarketId'.")
            return
        }

        try {
            market.addSubmarket(submarketId)
            val label = formatSubmarketName(market.getSubmarket(submarketId)?.nameOneLine, submarketId)
            CommandDeckFeedback.reportSuccess("Added submarket '$label' to ${market.name}.")
        } catch (t: Throwable) {
            Global.getLogger(ColonyActions::class.java).error("Failed to add submarket $submarketId", t)
            CommandDeckFeedback.reportError("Failed to add submarket '$submarketId': ${t.message ?: t.javaClass.simpleName}")
        }
    }

    /**
     * Returns (cargoStackCount, mothballedShipCount) inside this market's storage submarket,
     * with full null guards on `cargoNullOk` and `mothballedShips`.
     */
    fun getStorageContentsCount(market: MarketAPI): Pair<Int, Int> {
        val storage = market.getSubmarket(Submarkets.SUBMARKET_STORAGE) ?: return 0 to 0
        val cargo = storage.cargoNullOk ?: return 0 to 0
        val stacks = cargo.stacksCopy?.count { !it.isNull && it.size > 0f } ?: 0
        val ships = cargo.mothballedShips?.membersListCopy?.size ?: 0
        return stacks to ships
    }

    fun removeSubmarket(market: MarketAPI, submarketId: String) {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Remove Submarket is only available in campaign.")
            return
        }
        if (!market.hasSubmarket(submarketId)) {
            CommandDeckFeedback.reportError("${market.name} does not have submarket '$submarketId'.")
            return
        }

        val label = formatSubmarketName(market.getSubmarket(submarketId)?.nameOneLine, submarketId)
        try {
            market.removeSubmarket(submarketId)
            CommandDeckFeedback.reportSuccess("Removed submarket '$label' from ${market.name}.")
        } catch (t: Throwable) {
            Global.getLogger(ColonyActions::class.java).error("Failed to remove submarket $submarketId", t)
            CommandDeckFeedback.reportError("Failed to remove submarket '$label': ${t.message ?: t.javaClass.simpleName}")
        }
    }

    fun destroyColony(market: MarketAPI) {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Destroy Colony is only available in campaign.")
            return
        }
        if (market.isPlanetConditionMarketOnly) {
            CommandDeckFeedback.reportError("${market.name} is already uncolonized.")
            return
        }
        val primaryEntity = market.primaryEntity
        if (primaryEntity == null) {
            CommandDeckFeedback.reportError("${market.name} has no station or planet to destroy.")
            return
        }
        if (primaryEntity.isDiscoverable) {
            CommandDeckFeedback.reportError("Cannot destroy unexplored entity '${market.name}'.")
            return
        }

        val marketName = market.name
        val wasDockedHere = Global.getSector()?.campaignUI?.currentInteractionDialog?.interactionTarget?.market == market
        try {
            DecivTracker.decivilize(market, true)
            MarketCMD.addBombardVisual(primaryEntity)
            if (wasDockedHere) {
                Global.getSector()?.campaignUI?.currentInteractionDialog?.dismiss()
            }
            CommandDeckFeedback.reportSuccess("Destroyed colony $marketName.")
        } catch (t: Throwable) {
            Global.getLogger(ColonyActions::class.java).error("Failed to destroy colony $marketName", t)
            CommandDeckFeedback.reportError("Failed to destroy $marketName: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    fun forceUpdateMarket(market: MarketAPI) {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Refresh Market is only available in campaign.")
            return
        }
        val (updated, errors) = refreshMarketSubmarkets(market)
        val errNote = if (errors > 0) " ($errors skipped on error)" else ""
        CommandDeckFeedback.reportSuccess("Refreshed $updated submarkets on ${market.name}$errNote.")
    }

    fun forceUpdateAllMarkets() {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Refresh Markets is only available in campaign.")
            return
        }

        val markets = Global.getSector().economy?.marketsCopy ?: emptyList()
        var totalSubmarkets = 0
        var totalMarkets = 0
        var totalErrors = 0

        for (market in markets) {
            val (updated, errors) = refreshMarketSubmarkets(market)
            if (updated > 0) {
                totalMarkets++
                totalSubmarkets += updated
            }
            totalErrors += errors
        }

        val errNote = if (totalErrors > 0) " ($totalErrors errors skipped)" else ""
        CommandDeckFeedback.reportSuccess("Refreshed $totalSubmarkets submarkets across $totalMarkets markets$errNote.")
    }

    private fun refreshMarketSubmarkets(market: MarketAPI): Pair<Int, Int> {
        var updated = 0
        var errors = 0
        for (submarket in market.submarketsCopy) {
            if (submarket.specId == Submarkets.SUBMARKET_STORAGE) continue
            val plugin = submarket.plugin
            if (plugin?.isFreeTransfer == true) continue
            if (plugin is BaseSubmarketPlugin) {
                try {
                    val interval = plugin.getMinSWUpdateInterval() + 1f
                    plugin.setSinceSWUpdate(interval)
                    plugin.setSinceLastCargoUpdate(interval)
                    plugin.updateCargoPrePlayerInteraction()
                    plugin.setSinceSWUpdate(0f)
                    plugin.setSinceLastCargoUpdate(0f)
                    updated++
                } catch (t: Throwable) {
                    errors++
                    Global.getLogger(ColonyActions::class.java)
                        .warn("Skipped submarket refresh ${market.id}/${submarket.specId}: ${t.message}")
                }
            }
        }
        return updated to errors
    }

    fun formatSubmarketName(rawName: String?, specId: String): String {
        val cleaned = rawName
            ?.replace("\n", " ")
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
        return when {
            specId == Submarkets.GENERIC_MILITARY && (cleaned.isNullOrBlank() || cleaned.equals(specId, ignoreCase = true)) -> "Military"
            !cleaned.isNullOrBlank() && !cleaned.equals(specId, ignoreCase = true) -> cleaned
            else -> specId.split('_')
                .filter { it.isNotEmpty() }
                .joinToString(" ") { part -> part.replaceFirstChar { it.uppercaseChar() } }
        }
    }

    fun formatSignedInt(value: Int): String = if (value > 0) "+$value" else "$value"
}
