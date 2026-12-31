package org.starficz.commanddeck.actions

import com.fs.starfarer.api.GameState
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.FactionAPI
import com.fs.starfarer.api.campaign.RepLevel
import com.fs.starfarer.api.combat.ShipAPI.HullSize
import com.fs.starfarer.api.impl.campaign.CoreReputationPlugin.CustomRepImpact
import com.fs.starfarer.api.impl.campaign.CoreReputationPlugin.RepActionEnvelope
import com.fs.starfarer.api.impl.campaign.CoreReputationPlugin.RepActions
import com.fs.starfarer.api.impl.campaign.ids.Factions
import com.fs.starfarer.api.impl.campaign.intel.BaseMissionIntel.MissionState
import com.fs.starfarer.api.impl.campaign.intel.FactionCommissionIntel
import com.fs.starfarer.api.impl.campaign.rulecmd.missions.Commission
import com.fs.starfarer.api.util.Misc
import org.starficz.commanddeck.state.CommandDeckFeedback
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.ui.formatFactionName
import java.util.Locale

enum class FactionTechCategory(val fullLabel: String, val shortLabel: String) {
    SHIPS("Ships", "Ships"),
    WINGS("Fighter Wings", "Wings"),
    WEAPONS("Weapons", "Weaps"),
    HULLMODS("Hullmods", "Mods"),
    INDUSTRIES("Industries", "Ind")
}

data class FactionTechEntry(
    val id: String,
    val name: String,
    val detail: String
)

/**
 * Campaign backend for Domain 7: Factions & Diplomacy (4 Console Commands equivalents).
 * Covers SetRelation, AdjustRelation, SetCommission, and FactionInfo.
 */
object FactionActions {

    fun isCampaignActive(): Boolean {
        return Global.getCurrentState() == GameState.CAMPAIGN &&
            Global.getSector()?.playerFleet != null
    }

    fun getDefaultReferenceFaction(): FactionAPI? {
        if (!isCampaignActive()) return null
        val sector = Global.getSector()
        return sector.playerFleet?.faction ?: sector.playerFaction
    }

    fun resolveReferenceFaction(referenceFactionId: String?): FactionAPI? {
        if (!isCampaignActive()) return null
        val sector = Global.getSector()
        if (!referenceFactionId.isNullOrBlank()) {
            val found = sector.getFaction(referenceFactionId)
            if (found != null) return found
        }
        return getDefaultReferenceFaction()
    }

    fun getListedFactions(includeHidden: Boolean, alwaysIncludeId: String? = null): List<FactionAPI> {
        if (!isCampaignActive()) return emptyList()
        return Global.getSector().allFactions
            .asSequence()
            .filter { includeHidden || it.isShowInIntelTab || it.id == alwaysIncludeId }
            .sortedBy { formatFactionName(it).lowercase(Locale.ROOT) }
            .toList()
    }

    fun setRelation(
        faction: FactionAPI,
        towards: FactionAPI,
        repInt: Int,
        reportFeedback: Boolean = true
    ) {
        if (!isCampaignActive()) {
            if (reportFeedback) CommandDeckFeedback.reportError("Set Relation is only available in campaign.")
            return
        }
        if (faction.id == towards.id) {
            if (reportFeedback) CommandDeckFeedback.reportError("Cannot modify a faction's standing with itself.")
            return
        }

        val clamped = repInt.coerceIn(-100, 100)
        faction.setRelationship(towards.id, clamped / 100f)

        if (reportFeedback) {
            val level = faction.getRelationshipLevel(towards.id).displayName
            val signed = formatSignedRep(clamped)
            CommandDeckFeedback.reportSuccess(
                "Set ${formatFactionName(faction)} standing with ${formatFactionName(towards)} to $signed ($level)."
            )
        } else {
            CommandDeckState.bumpRevision()
        }
    }

    fun setRelationPreset(faction: FactionAPI, towards: FactionAPI, level: RepLevel) {
        val repInt = when (level) {
            RepLevel.VENGEFUL -> -100
            RepLevel.HOSTILE -> -50
            RepLevel.INHOSPITABLE -> -25
            RepLevel.SUSPICIOUS -> -10
            RepLevel.NEUTRAL -> 0
            RepLevel.FAVORABLE -> 15
            RepLevel.WELCOMING -> 30
            RepLevel.FRIENDLY -> 50
            RepLevel.COOPERATIVE -> 100
        }
        setRelation(faction, towards, repInt, reportFeedback = true)
    }

    fun adjustRelation(faction: FactionAPI, towards: FactionAPI, deltaInt: Int) {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Adjust Relation is only available in campaign.")
            return
        }
        if (faction.id == towards.id) {
            CommandDeckFeedback.reportError("Cannot adjust a faction's standing with itself.")
            return
        }

        faction.adjustRelationship(towards.id, deltaInt / 100f)
        val now = faction.getRepInt(towards.id)
        val level = faction.getRelationshipLevel(towards.id).displayName
        CommandDeckFeedback.reportSuccess(
            "Adjusted ${formatFactionName(faction)} standing with ${formatFactionName(towards)} by ${formatSignedRep(deltaInt)} -> ${formatSignedRep(now)} ($level)."
        )
    }

    fun getBatchTargetFactions(towards: FactionAPI, includeHidden: Boolean): List<FactionAPI> {
        if (!isCampaignActive()) return emptyList()
        return Global.getSector().allFactions.filter { f ->
            f.id != towards.id &&
                !f.isNeutralFaction &&
                (includeHidden || f.isShowInIntelTab)
        }
    }

    fun setAllRelations(towards: FactionAPI, repInt: Int, includeHidden: Boolean) {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Set All Relations is only available in campaign.")
            return
        }
        val clamped = repInt.coerceIn(-100, 100)
        val targets = getBatchTargetFactions(towards, includeHidden)
        for (faction in targets) {
            faction.setRelationship(towards.id, clamped / 100f)
        }
        val level = RepLevel.getLevelFor(clamped / 100f).displayName
        CommandDeckFeedback.reportSuccess(
            "Set ${targets.size} factions' standing with ${formatFactionName(towards)} to ${formatSignedRep(clamped)} ($level)."
        )
    }

    fun adjustAllRelations(towards: FactionAPI, deltaInt: Int, includeHidden: Boolean) {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Adjust All Relations is only available in campaign.")
            return
        }
        val targets = getBatchTargetFactions(towards, includeHidden)
        for (faction in targets) {
            faction.adjustRelationship(towards.id, deltaInt / 100f)
        }
        CommandDeckFeedback.reportSuccess(
            "Adjusted ${targets.size} factions' standing with ${formatFactionName(towards)} by ${formatSignedRep(deltaInt)}."
        )
    }

    fun getCurrentCommissionFaction(): FactionAPI? {
        if (!isCampaignActive()) return null
        return Misc.getCommissionFaction()
    }

    fun canTakeCommissionReason(faction: FactionAPI): String? {
        if (faction.isPlayerFaction) {
            return "Cannot take a commission with your own faction."
        }
        if (!faction.getCustomBoolean(Factions.CUSTOM_OFFERS_COMMISSIONS)) {
            return "${formatFactionName(faction)} does not offer commissions."
        }
        if (Misc.getCommissionFaction()?.id == faction.id) {
            return "Already commissioned with ${formatFactionName(faction)}."
        }
        return null
    }

    fun endCommission(silent: Boolean = false): FactionAPI? {
        if (!isCampaignActive()) {
            if (!silent) CommandDeckFeedback.reportError("Set Commission is only available in campaign.")
            return null
        }
        val current = Misc.getCommissionFaction()
        if (current == null) {
            if (!silent) CommandDeckFeedback.reportError("You do not currently hold a faction commission.")
            return null
        }

        val intel = Misc.getCommissionIntel()
        if (intel != null) {
            val result = intel.createResignedCommissionResult(false, true, null)
            intel.setMissionResult(result)
            intel.setMissionState(MissionState.ABANDONED)
            intel.endMission()
        }
        if (!silent) {
            CommandDeckFeedback.reportSuccess("Ended commission with ${formatFactionName(current)}.")
        }
        return current
    }

    fun takeCommission(faction: FactionAPI) {
        if (!isCampaignActive()) {
            CommandDeckFeedback.reportError("Set Commission is only available in campaign.")
            return
        }
        val reason = canTakeCommissionReason(faction)
        if (reason != null) {
            CommandDeckFeedback.reportError(reason)
            return
        }

        try {
            val previous = endCommission(silent = true)

            var boosted = false
            if (!faction.relToPlayer.isAtWorst(Commission.COMMISSION_REQ)) {
                val impact = CustomRepImpact()
                impact.ensureAtWorst = Commission.COMMISSION_REQ
                Global.getSector().adjustPlayerReputation(
                    RepActionEnvelope(RepActions.CUSTOM, impact, null, false, false),
                    faction.id
                )
                boosted = true
            }

            val intel = FactionCommissionIntel(faction)
            intel.missionAccepted()
            intel.makeRepChanges(null)

            val notes = mutableListOf<String>()
            if (previous != null) notes.add("ended ${formatFactionName(previous)}")
            if (boosted) notes.add("rep boosted to ${Commission.COMMISSION_REQ.displayName}")
            val suffix = if (notes.isNotEmpty()) " (${notes.joinToString(", ")})" else ""
            CommandDeckFeedback.reportSuccess("Began commission with ${formatFactionName(faction)}$suffix.")
        } catch (t: Throwable) {
            Global.getLogger(FactionActions::class.java).error("Failed to start commission with ${faction.id}", t)
            CommandDeckFeedback.reportError("Failed to start commission: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    fun getFactionTech(faction: FactionAPI, category: FactionTechCategory): List<FactionTechEntry> {
        val settings = Global.getSettings()
        return when (category) {
            FactionTechCategory.SHIPS -> faction.knownShips.map { id ->
                val spec = try {
                    settings.getHullSpec(id)
                } catch (_: Throwable) {
                    null
                }
                val name = spec?.hullName?.takeIf { it.isNotBlank() } ?: id
                val detail = formatHullSize(spec?.hullSize)
                FactionTechEntry(id = id, name = name, detail = detail)
            }
            FactionTechCategory.WINGS -> faction.knownFighters.map { id ->
                val spec = try {
                    settings.getFighterWingSpec(id)
                } catch (_: Throwable) {
                    null
                }
                val name = spec?.wingName?.takeIf { it.isNotBlank() } ?: id
                val detail = spec?.roleDesc?.takeIf { it.isNotBlank() } ?: id
                FactionTechEntry(id = id, name = name, detail = detail)
            }
            FactionTechCategory.WEAPONS -> faction.knownWeapons.map { id ->
                val spec = try {
                    settings.getWeaponSpec(id)
                } catch (_: Throwable) {
                    null
                }
                val name = spec?.weaponName?.takeIf { it.isNotBlank() } ?: id
                val detail = if (spec != null) {
                    val sz = spec.size?.name?.lowercase(Locale.ROOT)?.replaceFirstChar { it.uppercaseChar() } ?: ""
                    val tp = spec.type?.displayName ?: ""
                    "$sz $tp".trim()
                } else {
                    id
                }
                FactionTechEntry(id = id, name = name, detail = detail)
            }
            FactionTechCategory.HULLMODS -> faction.knownHullMods.map { id ->
                val spec = try {
                    settings.getHullModSpec(id)
                } catch (_: Throwable) {
                    null
                }
                val name = spec?.displayName?.takeIf { it.isNotBlank() } ?: id
                FactionTechEntry(id = id, name = name, detail = id)
            }
            FactionTechCategory.INDUSTRIES -> faction.knownIndustries.map { id ->
                val spec = try {
                    settings.getIndustrySpec(id)
                } catch (_: Throwable) {
                    null
                }
                val name = spec?.name?.takeIf { it.isNotBlank() } ?: id
                FactionTechEntry(id = id, name = name, detail = id)
            }
        }.sortedBy { it.name.lowercase(Locale.ROOT) }
    }

    fun formatHullSize(size: HullSize?): String = when (size) {
        HullSize.FIGHTER -> "Fighter"
        HullSize.FRIGATE -> "Frigate"
        HullSize.DESTROYER -> "Destroyer"
        HullSize.CRUISER -> "Cruiser"
        HullSize.CAPITAL_SHIP -> "Capital"
        else -> "Unknown"
    }

    fun formatSignedRep(repInt: Int): String = if (repInt > 0) "+$repInt" else "$repInt"
}
