package org.starficz.commanddeck.actions

import com.fs.starfarer.api.GameState
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.CampaignFleetAPI
import com.fs.starfarer.api.campaign.SectorAPI
import com.fs.starfarer.api.characters.FullName
import com.fs.starfarer.api.characters.OfficerDataAPI
import com.fs.starfarer.api.characters.PersonAPI
import com.fs.starfarer.api.characters.SkillSpecAPI
import com.fs.starfarer.api.impl.campaign.events.OfficerManagerEvent
import com.fs.starfarer.api.impl.campaign.events.OfficerManagerEvent.SkillPickPreference
import com.fs.starfarer.api.impl.campaign.ids.Factions
import com.fs.starfarer.api.impl.campaign.ids.Personalities
import com.fs.starfarer.api.impl.campaign.ids.Skills
import com.fs.starfarer.api.plugins.OfficerLevelupPlugin
import com.fs.starfarer.api.util.Misc
import org.starficz.commanddeck.state.CommandDeckFeedback
import org.starficz.commanddeck.ui.formatInt
import org.starficz.starui.vanilla.VanillaColors
import java.util.Random

data class PlayerRespecPreview(
    val skillCount: Int,
    val eliteCount: Int,
    val skillPointsRefund: Int,
    val storyPointsRefund: Int
)

data class OfficerRespecPreview(
    val skillCount: Int,
    val eliteCount: Int,
    val storyPointsRefund: Int,
    val isSpecialOfficer: Boolean,
    val specialTags: List<String>
)

/**
 * Campaign actions for Domain 4 (Officers & Skills: AddOfficer, AllOfficerSkills, Respec)
 * plus live officer personality and individual skill editing.
 */
object OfficerActions {
    val PERSONALITY_IDS: List<String> = listOf(
        Personalities.TIMID,
        Personalities.CAUTIOUS,
        Personalities.STEADY,
        Personalities.AGGRESSIVE,
        Personalities.RECKLESS
    )

    val PERSONALITY_LABELS: List<String> = listOf(
        "Timid",
        "Cautious",
        "Steady",
        "Aggressive",
        "Reckless"
    )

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

    fun getOfficerLevelupPlugin(): OfficerLevelupPlugin? {
        return try {
            Global.getSettings().getPlugin("officerLevelUp") as? OfficerLevelupPlugin
        } catch (_: Throwable) {
            null
        }
    }

    fun getVanillaMaxOfficerLevel(person: PersonAPI? = null): Int {
        return try {
            getOfficerLevelupPlugin()?.getMaxLevel(person)
                ?: Global.getSettings().getFloat("officerMaxLevel").toInt().coerceAtLeast(1)
        } catch (_: Throwable) {
            5
        }
    }

    fun getMaxOfficerCap(): Int {
        if (Global.getCurrentState() != GameState.CAMPAIGN) return 0
        val stats = Global.getSector()?.playerStats ?: return 0
        return stats.officerNumber.modifiedInt.coerceAtLeast(0)
    }

    /**
     * Returns officer-editable skills in Starsector 0.98.5a order.
     * Filters out aptitudes, TAG_DEPRECATED, TAG_PLAYER_ONLY, and (unless [includeAiNpc] is true)
     * TAG_NPC_ONLY and TAG_AI_CORE_ONLY skills.
     */
    fun getEditableOfficerSkills(includeAiNpc: Boolean): List<SkillSpecAPI> {
        val settings = Global.getSettings()
        val result = ArrayList<SkillSpecAPI>()
        for (id in settings.sortedSkillIds) {
            val spec = settings.getSkillSpec(id) ?: continue
            if (spec.isAptitudeEffect) continue
            if (spec.hasTag(Skills.TAG_DEPRECATED)) continue
            if (spec.hasTag(Skills.TAG_PLAYER_ONLY)) continue

            val isNpcOrAi = spec.hasTag(Skills.TAG_NPC_ONLY) || spec.hasTag(Skills.TAG_AI_CORE_ONLY)
            if (includeAiNpc) {
                if (spec.isCombatOfficerSkill || isNpcOrAi) {
                    result.add(spec)
                }
            } else {
                if (spec.isCombatOfficerSkill && !isNpcOrAi) {
                    result.add(spec)
                }
            }
        }
        return result
    }

    /**
     * Returns learned non-aptitude skills for an officer in vanilla display order.
     */
    fun getLearnedOfficerSkills(person: PersonAPI): List<Pair<SkillSpecAPI, Float>> {
        val stats = person.stats
        val settings = Global.getSettings()
        val learned = ArrayList<Pair<SkillSpecAPI, Float>>()
        for (id in settings.sortedSkillIds) {
            val spec = settings.getSkillSpec(id) ?: continue
            if (spec.isAptitudeEffect) continue
            val level = stats.getSkillLevel(id)
            if (level > 0f) {
                learned.add(spec to level)
            }
        }
        return learned
    }

    fun getPlayerRespecPreview(): PlayerRespecPreview {
        if (Global.getCurrentState() != GameState.CAMPAIGN) {
            return PlayerRespecPreview(0, 0, 0, 0)
        }
        val stats = Global.getSector()?.playerPerson?.stats ?: return PlayerRespecPreview(0, 0, 0, 0)
        val settings = Global.getSettings()
        var skillCount = 0
        var eliteCount = 0
        for (id in settings.sortedSkillIds) {
            val spec = settings.getSkillSpec(id) ?: continue
            if (spec.isAptitudeEffect || spec.isPermanent) continue
            val level = stats.getSkillLevel(id).toInt()
            if (level > 0) {
                skillCount++
                if (level >= 2) {
                    eliteCount++
                }
            }
        }
        return PlayerRespecPreview(
            skillCount = skillCount,
            eliteCount = eliteCount,
            skillPointsRefund = skillCount,
            storyPointsRefund = eliteCount
        )
    }

    fun getOfficerRespecPreview(officer: OfficerDataAPI): OfficerRespecPreview {
        val person = officer.person
        val stats = person.stats
        val settings = Global.getSettings()
        var skillCount = 0
        var eliteCount = 0
        for (id in settings.sortedSkillIds) {
            val spec = settings.getSkillSpec(id) ?: continue
            if (spec.isAptitudeEffect || spec.isPermanent) continue
            val level = stats.getSkillLevel(id).toInt()
            if (level > 0) {
                skillCount++
                if (level >= 2) {
                    eliteCount++
                }
            }
        }
        val specialTags = mutableListOf<String>()
        if (person.isAICore) specialTags += "AI Core"
        if (Misc.isMercenary(person)) specialTags += "Mercenary"
        if (Misc.isUnremovable(person)) specialTags += "Unremovable"
        val storyRefund = if (person.isAICore) 0 else eliteCount
        return OfficerRespecPreview(
            skillCount = skillCount,
            eliteCount = eliteCount,
            storyPointsRefund = storyRefund,
            isSpecialOfficer = specialTags.isNotEmpty(),
            specialTags = specialTags
        )
    }

    // -------------------------------------------------------------------------
    // 4.1 AddOfficer
    // -------------------------------------------------------------------------

    fun recruitOfficer(
        personalityId: String,
        level: Int,
        factionId: String,
        gender: FullName.Gender,
        preRollSkills: Boolean,
        firstName: String,
        lastName: String,
        portraitSprite: String? = null
    ): PersonAPI? {
        val (sector, fleet) = campaignSectorAndFleet() ?: return null
        val clampedLevel = level.coerceIn(1, 20)
        val faction = sector.getFaction(factionId) ?: sector.playerFaction
        val random = Random()

        val initialLevel = if (preRollSkills) clampedLevel else 1
        val person = OfficerManagerEvent.createOfficer(
            faction,
            initialLevel,
            SkillPickPreference.ANY,
            false,
            fleet,
            preRollSkills,
            false,
            0,
            random
        )

        // Apply requested gender and non-duplicate faction portrait.
        if (gender != FullName.Gender.ANY && person.gender != gender) {
            val template = faction.createRandomPerson(gender, random)
            person.name = template.name
            val portrait = OfficerManagerEvent.pickPortraitPreferNonDuplicate(faction, gender, random)
                ?: template.portraitSprite
            if (!portrait.isNullOrBlank()) {
                person.portraitSprite = portrait
            }
        } else {
            val portrait = OfficerManagerEvent.pickPortraitPreferNonDuplicate(faction, person.gender, random)
            if (!portrait.isNullOrBlank()) {
                person.portraitSprite = portrait
            }
        }

        // Apply optional custom portrait override if selected.
        val customPortrait = portraitSprite?.trim()
        if (!customPortrait.isNullOrEmpty()) {
            person.portraitSprite = customPortrait
        }

        // Apply optional custom first/last name while preserving gender.
        val trimmedFirst = firstName.trim()
        val trimmedLast = lastName.trim()
        if (trimmedFirst.isNotEmpty() || trimmedLast.isNotEmpty()) {
            val finalFirst = trimmedFirst.ifEmpty { person.name.first }
            val finalLast = trimmedLast.ifEmpty { person.name.last }
            person.name = FullName(finalFirst, finalLast, person.gender)
        }

        val resolvedPersonality = if (personalityId in PERSONALITY_IDS) personalityId else Personalities.STEADY
        person.setPersonality(resolvedPersonality)

        val fleetData = fleet.fleetData
        fleetData.addOfficer(person)

        if (!preRollSkills && clampedLevel > 1) {
            val plugin = getOfficerLevelupPlugin()
            val targetXp = plugin?.getXPForLevel(clampedLevel) ?: 0L
            if (targetXp > 0L) {
                fleetData.getOfficerData(person)?.addXP(targetXp, null, false)
            }
        }

        person.stats.refreshCharacterStatsEffects()
        fleet.forceSync()

        val modeDesc = if (preRollSkills) "Lv. ${person.stats.level} (pre-rolled)" else "Lv. 1 + XP for Lv. $clampedLevel"
        CommandDeckFeedback.reportSuccess(
            "Recruited ${person.nameString} (${person.personalityAPI.displayName}, $modeDesc)."
        )
        return person
    }

    // -------------------------------------------------------------------------
    // 4.2 AllOfficerSkills + Individual Skill & Personality Editing
    // -------------------------------------------------------------------------

    fun setOfficerPersonality(person: PersonAPI, personalityId: String) {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        if (personalityId !in PERSONALITY_IDS) return
        if (person.personalityAPI?.id == personalityId) return
        person.setPersonality(personalityId)
        fleet.forceSync()
        CommandDeckFeedback.reportSuccess(
            "Set ${person.nameString}'s personality to ${person.personalityAPI.displayName}."
        )
    }

    fun setOfficerPortrait(officer: OfficerDataAPI, spritePath: String) {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        val trimmed = spritePath.trim()
        if (trimmed.isEmpty()) {
            CommandDeckFeedback.reportError("Portrait sprite path cannot be empty.")
            return
        }
        officer.person.portraitSprite = trimmed
        fleet.forceSync()
        CommandDeckFeedback.reportSuccess("Updated portrait for ${officer.person.nameString}.")
    }

    fun applyAllOfficerSkills(person: PersonAPI, targetLevel: Float, includeAiNpc: Boolean) {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        // Starsector 0.98.5a caps combat skills at 2f (Elite), never 3f.
        val clampedLevel = targetLevel.coerceIn(1f, 2f)
        val skills = getEditableOfficerSkills(includeAiNpc)
        val stats = person.stats
        var changed = 0
        for (spec in skills) {
            if (stats.getSkillLevel(spec.id) != clampedLevel) {
                stats.setSkillLevel(spec.id, clampedLevel)
                changed++
            }
        }
        stats.refreshCharacterStatsEffects()
        fleet.fleetData.getMemberWithCaptain(person)?.setStatUpdateNeeded(true)
        fleet.forceSync()

        val tierLabel = if (clampedLevel >= 2f) "Elite (2)" else "Normal (1)"
        CommandDeckFeedback.reportSuccess(
            "Set ${skills.size} officer skills to $tierLabel for ${person.nameString} ($changed updated)."
        )
    }

    fun cycleOfficerSkill(person: PersonAPI, skillId: String) {
        val (_, fleet) = campaignSectorAndFleet() ?: return
        val spec = Global.getSettings().getSkillSpec(skillId) ?: return
        val stats = person.stats
        val current = stats.getSkillLevel(skillId).toInt()
        val next = when {
            current <= 0 -> 1f
            current == 1 -> 2f
            else -> 0f
        }
        stats.setSkillLevel(skillId, next)
        stats.refreshCharacterStatsEffects()
        fleet.fleetData.getMemberWithCaptain(person)?.setStatUpdateNeeded(true)
        fleet.forceSync()

        val stateText = when (next.toInt()) {
            2 -> "Elite"
            1 -> "Normal"
            else -> "Unlearned"
        }
        CommandDeckFeedback.reportSuccess("${person.nameString}: ${spec.name} -> $stateText.")
    }

    // -------------------------------------------------------------------------
    // 4.3 Respec (Player & Officer)
    // -------------------------------------------------------------------------

    /**
     * Public hook function wired into CommandDeckHooks.onRespecPlayer by Wave 3.
     * Opens a vanilla confirmation Dialog showing exact Skill Points and Story Points to refund.
     */
    fun confirmRespecPlayer() {
        val (sector, _) = campaignSectorAndFleet() ?: return
        val playerPerson = sector.playerPerson
        val preview = getPlayerRespecPreview()
        if (preview.skillCount <= 0) {
            CommandDeckFeedback.reportError("Commander has no respec-eligible skills learned.")
            return
        }

        val name = playerPerson.nameString
        val spTerm = "${preview.skillPointsRefund} skill point(s)"
        val storyTerm = "${preview.storyPointsRefund} story point(s)"
        CommandDeckFeedback.confirm(
            message = "Respec $name and refund $spTerm and $storyTerm?",
            highlightTerms = listOf(
                name to VanillaColors.highlight,
                spTerm to VanillaColors.highlight,
                storyTerm to VanillaColors.story
            ),
            consequence = "Resets ${preview.skillCount} learned skill(s) (${preview.eliteCount} elite). Permanent skills are preserved.",
            confirmLabel = "Respec",
            onConfirm = { executeRespecPlayer() }
        )
    }

    private fun executeRespecPlayer() {
        val (sector, fleet) = campaignSectorAndFleet() ?: return
        val playerPerson = sector.playerPerson
        val stats = playerPerson.stats
        val settings = Global.getSettings()

        var refundedSkillPoints = 0
        var refundedStoryPoints = 0

        for (id in settings.sortedSkillIds) {
            val spec = settings.getSkillSpec(id) ?: continue
            if (spec.isAptitudeEffect || spec.isPermanent) continue
            val level = stats.getSkillLevel(id).toInt()
            if (level > 0) {
                stats.setSkillLevel(id, 0f)
                // 0.98.5a fix: 1 skill point per skill + 1 story point if elite (level >= 2).
                refundedSkillPoints += 1
                if (level >= 2) {
                    refundedStoryPoints += 1
                }
            }
        }

        // Safely zero any legacy aptitude levels without double-refunding skill points.
        for (aptId in settings.aptitudeIds) {
            if (stats.getAptitudeLevel(aptId) > 0f) {
                stats.setAptitudeLevel(aptId, 0f)
            }
        }

        if (refundedSkillPoints > 0) {
            stats.addPoints(refundedSkillPoints)
        }
        if (refundedStoryPoints > 0) {
            stats.addStoryPoints(refundedStoryPoints)
        }

        stats.refreshCharacterStatsEffects(true)
        fleet.forceSync()

        CommandDeckFeedback.reportSuccess(
            "Respecced ${playerPerson.nameString}: refunded $refundedSkillPoints skill pt(s) and $refundedStoryPoints story pt(s)."
        )
    }

    fun confirmRespecOfficer(officer: OfficerDataAPI) {
        val (_, _) = campaignSectorAndFleet() ?: return
        val person = officer.person
        val preview = getOfficerRespecPreview(officer)
        val canRespec = preview.skillCount > 0 ||
            (!person.isAICore && !Misc.isMercenary(person) && person.stats.level > 1)
        if (!canRespec) {
            CommandDeckFeedback.reportError("${person.nameString} has no skills to respec.")
            return
        }

        val name = person.nameString
        val specialPrefix = if (preview.isSpecialOfficer) {
            "Warning (${preview.specialTags.joinToString(", ")}): "
        } else {
            ""
        }
        val xpText = formatInt(person.stats.getXP())
        val reassignNote = if (person.isAICore || Misc.isMercenary(person)) {
            " Re-assign skills directly in the Officer Editor skill grid."
        } else {
            ""
        }
        val refundPart = if (preview.storyPointsRefund > 0) {
            "Refunds ${preview.storyPointsRefund} story point(s) and preserves $xpText XP.$reassignNote"
        } else {
            "Preserves $xpText XP and officer identity.$reassignNote"
        }

        CommandDeckFeedback.confirm(
            message = "Respec officer $name (${preview.skillCount} skills)?",
            highlightTerms = listOf(
                name to VanillaColors.highlight,
                "${preview.skillCount} skills" to VanillaColors.highlight
            ),
            consequence = "${specialPrefix}Clears all non-permanent skills. $refundPart",
            confirmLabel = "Respec",
            onConfirm = { executeRespecOfficer(officer) }
        )
    }

    private fun executeRespecOfficer(officer: OfficerDataAPI) {
        val (sector, fleet) = campaignSectorAndFleet() ?: return
        val person = officer.person
        val stats = person.stats
        val settings = Global.getSettings()
        val isAi = person.isAICore
        val isMerc = Misc.isMercenary(person)

        val oldLevel = stats.level
        val plugin = getOfficerLevelupPlugin()
        val preservedXp = maxOf(stats.getXP(), plugin?.getXPForLevel(oldLevel) ?: stats.getXP())

        var clearedSkills = 0
        var refundedStoryPoints = 0
        for (id in settings.sortedSkillIds) {
            val spec = settings.getSkillSpec(id) ?: continue
            if (spec.isAptitudeEffect || spec.isPermanent) continue
            val level = stats.getSkillLevel(id).toInt()
            if (level > 0) {
                stats.setSkillLevel(id, 0f)
                clearedSkills++
                if (level >= 2 && !isAi) {
                    refundedStoryPoints++
                }
            }
        }

        if (refundedStoryPoints > 0) {
            sector.playerStats.addStoryPoints(refundedStoryPoints)
        }

        // Preserve the exact PersonAPI object identity so story/mission references stay valid.
        if (!isAi && !isMerc) {
            stats.setLevel(0)
            stats.setXP(0L)
            officer.addXP(preservedXp, null, false)
            if (officer.canLevelUp(true)) {
                officer.makeSkillPicks()
            }
        } else {
            stats.setXP(preservedXp)
        }

        stats.refreshCharacterStatsEffects()
        fleet.commanderStats?.refreshCharacterStatsEffects()
        fleet.fleetData.getMemberWithCaptain(person)?.setStatUpdateNeeded(true)
        fleet.forceSync()

        val spNote = if (refundedStoryPoints > 0) ", refunded $refundedStoryPoints story pt(s)" else ""
        CommandDeckFeedback.reportSuccess(
            "Respecced ${person.nameString}: cleared $clearedSkills skill(s)$spNote."
        )
    }
}
