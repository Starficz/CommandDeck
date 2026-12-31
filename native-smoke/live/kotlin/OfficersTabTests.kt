package livecheck

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.characters.FullName
import com.fs.starfarer.api.impl.campaign.ids.Personalities
import com.fs.starfarer.api.impl.campaign.ids.Skills
import org.starficz.commanddeck.actions.OfficerActions
import org.starficz.commanddeck.state.CommandDeckTab
import org.starficz.starui.find
import org.starficz.starui.findAll

/**
 * Group "officers": Exhaustive live UI tests for Tab 4 (Officers & Skills):
 * Officer Roster & absence of duplicate Commander strip, Recruit Officer form (all 5 personality
 * chips, Level slider, both Grant XP and Pre-Roll Skills modes, FactionPickerDialog via Change...,
 * all 3 Gender chips, Portrait Picker via Pick Portrait... + live preview + Random reset + custom
 * portrait recruitment, custom First/Last name fields), Roster row selection into Officer Editor,
 * Officer Editor clickable portrait modal live update, live editing of all 5 personality chips,
 * All Combat (Normal) and All Combat (Elite) skill sets with zero deprecated/NPC/player-only
 * leakage, Include AI/NPC Skills toggle, individual SkillIcon cycling (2 -> 0 -> 1 -> 2), and
 * Respec Officer confirmation dialog (Cancel + Confirm).
 */
object OfficersTabTests {
    private const val OFFICER_A_FIRST = "Kaelen"
    private const val OFFICER_A_LAST = "Vance"
    private const val OFFICER_A_FULL = "$OFFICER_A_FIRST $OFFICER_A_LAST"

    private const val OFFICER_B_FIRST = "Darius"
    private const val OFFICER_B_LAST = "Cole"
    private const val OFFICER_B_FULL = "$OFFICER_B_FIRST $OFFICER_B_LAST"

    private fun findOfficerByName(fullName: String) =
        Global.getSector().playerFleet.fleetData.officersCopy.firstOrNull { it.person.nameString == fullName }

    @JvmStatic
    fun steps(): List<Step> {
        val steps = ArrayList<Step>()

        // =====================================================================
        // 1. Open Menu, Select Officers Tab, Verify Roster & No Duplicate Commander Strip
        // =====================================================================
        steps += Step { c -> UiDriver.openMenu(c) }
        steps += Step { c ->
            UiDriver.selectTab(CommandDeckTab.OFFICERS)
            c.frames(4)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val startingOfficers = fleet.fleetData.officersCopy
            val maxCap = OfficerActions.getMaxOfficerCap()

            c.expect(
                UiDriver.hasText("Fleet Officers (${startingOfficers.size} / $maxCap)"),
                "Officer Roster heading displays exact starting officer count (${startingOfficers.size} / $maxCap)"
            )
            if (startingOfficers.isNotEmpty()) {
                val firstName = startingOfficers.first().person.nameString
                c.expect(UiDriver.hasText(firstName), "Officer Roster displays starting officer '$firstName'")
            } else {
                c.expect(UiDriver.hasText("No officers in fleet."), "Officer Roster renders clean empty state when 0 starting officers")
            }

            // Option 1 deduplication check: NO duplicate Commander / Respec Player strip on OfficersTab.
            c.expect(!UiDriver.hasText("Respec Player"), "OfficersTab has NO duplicate Respec Player strip")
            c.expect(UiDriver.findButton("Respec Player", exact = false) == null, "OfficersTab has NO Respec Player button")
            c.expect(!UiDriver.hasText("Commander Skills"), "OfficersTab has NO duplicate Commander Skills heading")

            c.put("officers_initial_count", startingOfficers.size)
            UiDriver.clickButton("+ Recruit New Officer", exact = true)
            c.frames(3)
        }

        // =====================================================================
        // 2. Recruit Custom Officer #1 (Grant XP Mode, All 5 Personalities, Slider, Faction Picker, All 3 Genders, Custom Name)
        // =====================================================================
        val recruitPersonalities = listOf("Timid", "Cautious", "Steady", "Aggressive", "Reckless")
        steps += Step { c ->
            c.expect(UiDriver.hasText("Recruit Custom Officer"), "Recruit Custom Officer pane opens")
            UiDriver.clickSubMode(recruitPersonalities[0], exact = true)
            c.frames(3)
        }
        for (i in recruitPersonalities.indices) {
            val label = recruitPersonalities[i]
            val nextLabel = recruitPersonalities.getOrNull(i + 1)
            steps += Step { c ->
                c.expect(UiDriver.isChecked(label, exact = true), "Recruit personality chip '$label' selects cleanly")
                for (other in recruitPersonalities) {
                    if (other != label) {
                        c.expect(!UiDriver.isChecked(other, exact = true), "Recruit personality chip '$other' is unchecked when '$label' is active")
                    }
                }
                if (nextLabel != null) {
                    UiDriver.clickSubMode(nextLabel, exact = true)
                    c.frames(3)
                }
            }
        }

        // Select 'Aggressive' for Officer #1, drive Level Slider to 5, test both XP and Pre-Roll chips.
        steps += Step { c ->
            UiDriver.clickSubMode("Aggressive", exact = true)
            UiDriver.setSlider("Level", 5f)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Aggressive", exact = true), "Recruit personality set to Aggressive for Officer #1")
            c.near(UiDriver.getSliderValue("Level"), 5f, 0.01f, "Recruit Level Slider updates to 5")
            c.expect(UiDriver.hasText("Level 5"), "Recruit Level Slider label renders 'Level 5'")

            // Toggle to Pre-Roll Skills first, then back to Grant XP (Manual Picks).
            UiDriver.clickSubMode("Pre-Roll Skills", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Pre-Roll Skills", exact = true), "Pre-Roll Skills chip selects cleanly")
            c.expect(!UiDriver.isChecked("Grant XP (Manual Picks)", exact = true), "Grant XP chip unchecks when Pre-Roll Skills is active")
            UiDriver.clickSubMode("Grant XP (Manual Picks)", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Grant XP (Manual Picks)", exact = true), "Grant XP (Manual Picks) chip selects cleanly")
            c.expect(!UiDriver.isChecked("Pre-Roll Skills", exact = true), "Pre-Roll Skills unchecks when Grant XP is active")

            // Open FactionPickerDialog via Change...
            UiDriver.clickButton("Change...", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "clicking Change... opens FactionPickerDialog")
            c.expect(UiDriver.hasText("Select Officer Faction"), "FactionPickerDialog shows 'Select Officer Faction' heading")
            UiDriver.setTextField("Search faction", "Hegemony")
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasText("Hegemony"), "FactionPickerDialog search filters to Hegemony")
            UiDriver.clickTableRow("Hegemony")
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "selecting faction closes FactionPickerDialog cleanly")
            c.expect(UiDriver.hasText("Hegemony"), "FactionSelectorRow updates selection to Hegemony")

            // Test ALL 3 Gender chips: Male -> Any -> Female.
            UiDriver.clickChip("Male", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Male", exact = true), "Gender chip 'Male' selects cleanly")
            UiDriver.clickChip("Any", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Any", exact = true), "Gender chip 'Any' selects cleanly")
            UiDriver.clickChip("Female", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Female", exact = true), "Gender chip 'Female' selects cleanly")

            // Test Recruit Officer Portrait Picker: default 'Random' -> Pick Portrait... -> preview + 'Random' reset.
            c.expect(UiDriver.hasText("Portrait:"), "Recruit Officer form renders 'Portrait:' selector row")
            c.expect(UiDriver.hasText("Random"), "Recruit Officer portrait defaults to 'Random'")
            c.expect(
                UiDriver.findButton("Random", exact = true) == null,
                "Recruit Officer 'Random' reset button is hidden while portrait is Random"
            )
            UiDriver.clickButton("Pick Portrait...", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "clicking 'Pick Portrait...' opens Portrait Picker modal dialog")
            c.expect(
                UiDriver.hasText("Select Officer Portrait"),
                "Recruit Portrait Picker displays 'Select Officer Portrait' heading"
            )
            c.expect(
                UiDriver.isChecked("Hegemony", exact = true),
                "Recruit Portrait Picker defaults to selected faction pool 'Hegemony'"
            )
            val dialog = UiDriver.activeDialogLayer()!!
            val tiles = dialog.findAll {
                it.kind == "Box" && it.isShown && it.width in 64f..68f && it.height in 64f..68f && it.key is String
            }
            c.expect(tiles.isNotEmpty(), "Recruit Portrait Picker renders clickable portrait tiles (got ${tiles.size})")
            UiDriver.dispatchClick(tiles.first(), root = dialog)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "clicking a portrait closes Recruit Portrait Picker modal")
            c.expect(
                UiDriver.findButton("Random", exact = true) != null,
                "choosing a custom recruit portrait reveals the 'Random' reset button"
            )
            val previewBox = UiDriver.activeRoot().find {
                it.kind == "Box" && it.isShown && it.width in 27f..29f && it.height in 27f..29f &&
                    it.find { child -> child.kind == "Image" && child.width in 25f..27f } != null
            }
            c.expect(previewBox != null, "choosing a custom recruit portrait renders the 28x28 portrait preview")

            // Click 'Random' reset button to verify it clears custom portrait back to Random.
            UiDriver.clickButton("Random", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(
                UiDriver.findButton("Random", exact = true) == null,
                "clicking 'Random' hides the 'Random' reset button"
            )
            c.expect(UiDriver.hasText("Random"), "clicking 'Random' restores 'Random' portrait indicator")
            val previewBox = UiDriver.activeRoot().find {
                it.kind == "Box" && it.isShown && it.width in 27f..29f && it.height in 27f..29f &&
                    it.find { child -> child.kind == "Image" && child.width in 25f..27f } != null
            }
            c.expect(previewBox == null, "clicking 'Random' unmounts the custom portrait preview")

            // Type custom First Name (index 0) and Last Name (index 1).
            UiDriver.setTextField("Random if empty", OFFICER_A_FIRST, index = 0)
            UiDriver.setTextField("Random if empty", OFFICER_A_LAST, index = 1)
            UiDriver.clickButton("Recruit Officer", exact = true)
            c.frames(4)
        }
        steps += Step { c ->
            val initialCount = (c.get("officers_initial_count") as Number).toInt()
            val officers = Global.getSector().playerFleet.fleetData.officersCopy
            c.eq(officers.size, initialCount + 1, "Recruit Officer #1 adds officer to player fleet")

            val officerA = findOfficerByName(OFFICER_A_FULL)
            c.expect(officerA != null, "Officer #1 '$OFFICER_A_FULL' exists in fleet with exact custom name")
            if (officerA != null) {
                val person = officerA.person
                val expectedXp = OfficerActions.getOfficerLevelupPlugin()?.getXPForLevel(5) ?: 0L
                c.eq(person.personalityAPI?.id, Personalities.AGGRESSIVE, "Officer #1 has exact personality Aggressive")
                c.eq(person.gender, FullName.Gender.FEMALE, "Officer #1 has exact gender Female")
                c.eq(person.stats.level, 1, "Officer #1 in Grant XP mode starts at Lv. 1 for manual picks")
                c.expect(
                    person.stats.getXP() >= expectedXp && expectedXp > 0L,
                    "Officer #1 in Grant XP mode received Lv. 5 XP (got ${person.stats.getXP()}, want >= $expectedXp)"
                )
                c.expect(officerA.canLevelUp(), "Officer #1 in Grant XP mode is ready to level up")
                c.expect(!person.portraitSprite.isNullOrBlank(), "Officer #1 received a valid faction portrait")
            }

            // =================================================================
            // 3. Recruit Custom Officer #2 (Pre-Roll Skills Mode, Lv. 4, Cautious, Male)
            // =================================================================
            UiDriver.clickButton("+ Recruit New Officer", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasText("Recruit Custom Officer"), "Recruit form reopens for Officer #2")
            UiDriver.clickSubMode("Cautious", exact = true)
            UiDriver.setSlider("Level", 4f)
            UiDriver.clickSubMode("Pre-Roll Skills", exact = true)
            UiDriver.clickChip("Male", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Cautious", exact = true), "setup: Cautious personality active for Officer #2")
            c.near(UiDriver.getSliderValue("Level"), 4f, 0.01f, "setup: Level slider at 4 for Officer #2")
            c.expect(UiDriver.isChecked("Pre-Roll Skills", exact = true), "setup: Pre-Roll Skills active for Officer #2")
            c.expect(UiDriver.isChecked("Male", exact = true), "setup: Male gender active for Officer #2")

            // Pick a specific custom portrait for Officer #2 to verify recruitment applies the chosen sprite.
            UiDriver.clickButton("Pick Portrait...", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "Recruit Portrait Picker opens for Officer #2")
            val dialog = UiDriver.activeDialogLayer()!!
            val tiles = dialog.findAll {
                it.kind == "Box" && it.isShown && it.width in 64f..68f && it.height in 64f..68f && it.key is String
            }
            c.expect(tiles.isNotEmpty(), "Recruit Portrait Picker has selectable tiles for Officer #2")
            val pickedSprite = tiles.first().key as String
            c.put("officers_b_picked_portrait", pickedSprite)
            UiDriver.dispatchClick(tiles.first(), root = dialog)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "selecting portrait closes Recruit Portrait Picker for Officer #2")
            c.expect(UiDriver.findButton("Random", exact = true) != null, "custom portrait active for Officer #2")
            UiDriver.setTextField("Random if empty", OFFICER_B_FIRST, index = 0)
            UiDriver.setTextField("Random if empty", OFFICER_B_LAST, index = 1)
            UiDriver.clickButton("Recruit Officer", exact = true)
            c.frames(4)
        }
        steps += Step { c ->
            val initialCount = (c.get("officers_initial_count") as Number).toInt()
            val officers = Global.getSector().playerFleet.fleetData.officersCopy
            c.eq(officers.size, initialCount + 2, "Recruit Officer #2 adds second officer to player fleet")

            val officerB = findOfficerByName(OFFICER_B_FULL)
            c.expect(officerB != null, "Officer #2 '$OFFICER_B_FULL' exists in fleet with exact custom name")
            if (officerB != null) {
                val person = officerB.person
                val learnedCount = OfficerActions.getLearnedOfficerSkills(person).size
                val pickedSprite = c.get("officers_b_picked_portrait") as String
                c.eq(person.personalityAPI?.id, Personalities.CAUTIOUS, "Officer #2 has exact personality Cautious")
                c.eq(person.gender, FullName.Gender.MALE, "Officer #2 has exact gender Male")
                c.eq(person.stats.level, 4, "Officer #2 in Pre-Roll Skills mode spawns at exact Lv. 4")
                c.expect(learnedCount >= 4, "Officer #2 in Pre-Roll Skills mode has pre-rolled skills (count=$learnedCount)")
                c.eq(person.portraitSprite, pickedSprite, "Officer #2 spawns with the exact portrait selected via Pick Portrait...")
            }

            // =================================================================
            // 4. Click Officer Row in Roster -> Verify Officer Editor Opens with Details
            // =================================================================
            // Switch right pane to Recruit first, then click Officer A's row in Roster to prove row click opens Editor.
            UiDriver.clickButton("+ Recruit New Officer", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasText("Recruit Custom Officer"), "setup: right pane switched to Recruit before Roster click")
            if (UiDriver.findRow(OFFICER_A_FULL) == null) {
                UiDriver.scrollPanel(0, 9999f)
                c.frames(2)
            }
        }
        steps += Step { c ->
            UiDriver.clickTableRow(OFFICER_A_FULL)
            c.frames(4)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasText("Officer Editor"), "clicking officer row in Roster opens Officer Editor")
            c.expect(UiDriver.hasText(OFFICER_A_FULL), "Officer Editor displays clicked officer '$OFFICER_A_FULL'")
            c.expect(UiDriver.hasText("Ready to Level Up"), "Officer Editor shows Grant XP officer status 'Ready to Level Up'")

            // =================================================================
            // 4B. Officer Editor: Clickable 64x64 Portrait -> Portrait Picker Modal Live Update
            // =================================================================
            val officerA = findOfficerByName(OFFICER_A_FULL)!!
            val origPortrait = officerA.person.portraitSprite
            c.expect(!origPortrait.isNullOrBlank(), "setup: Officer A has an initial portrait sprite")
            c.put("officers_a_orig_portrait", origPortrait)

            val editorPortraitBox = UiDriver.activeRoot().find {
                it.kind == "Box" && it.isShown && it.width in 62f..66f && it.height in 62f..66f
            }
            c.expect(editorPortraitBox != null, "Officer Editor renders clickable 64x64 portrait box")
            UiDriver.dispatchClick(editorPortraitBox!!)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "clicking Officer Editor portrait opens Portrait Picker modal dialog")
            c.expect(
                UiDriver.hasText("Select Officer Portrait"),
                "Officer Editor Portrait Picker displays 'Select Officer Portrait' heading"
            )
            UiDriver.clickChip("All Factions", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val origPortrait = c.get("officers_a_orig_portrait") as String
            val dialog = UiDriver.activeDialogLayer()
            c.expect(dialog != null, "Officer Editor Portrait Picker stays open after switching pool")
            c.expect(UiDriver.isChecked("All Factions", exact = true), "Officer Editor Portrait Picker 'All Factions' chip selects cleanly")

            val tiles = dialog!!.findAll {
                it.kind == "Box" && it.isShown && it.width in 64f..68f && it.height in 64f..68f && it.key is String
            }
            c.expect(tiles.size >= 2, "Officer Editor Portrait Picker displays clickable portrait tiles (got ${tiles.size})")
            val targetTile = tiles.firstOrNull { (it.key as String) != origPortrait }
            c.expect(targetTile != null, "Officer Editor Portrait Picker offers a portrait different from Officer A's current sprite")
            val pickedSprite = targetTile!!.key as String
            c.put("officers_a_picked_portrait", pickedSprite)
            UiDriver.dispatchClick(targetTile, root = dialog)
            c.frames(3)
        }
        steps += Step { c ->
            val officerA = findOfficerByName(OFFICER_A_FULL)!!
            val origPortrait = c.get("officers_a_orig_portrait") as String
            val pickedSprite = c.get("officers_a_picked_portrait") as String
            c.expect(!UiDriver.hasVisibleDialog(), "clicking a portrait tile closes Select Officer Portrait modal")
            c.eq(officerA.person.portraitSprite, pickedSprite, "picking a portrait updates officer.person.portraitSprite live")
            c.expect(officerA.person.portraitSprite != origPortrait, "Officer A portrait changed from original sprite")
            c.expect(!UiDriver.isStatusError(), "Officer A portrait update reports clean non-error status")

            // =================================================================
            // 5. Officer Editor: Click All 5 Personality Chips & Verify Live Updates
            // =================================================================
            // Officer A starts Aggressive, so Timid -> Cautious -> Steady -> Aggressive -> Reckless transitions on every click.
            c.eq(officerA.person.personalityAPI?.id, Personalities.AGGRESSIVE, "setup: Officer A starts Aggressive before personality sweep")
            UiDriver.clickSubMode("Timid", exact = true)
            c.frames(3)
        }

        val editorPersonalities = listOf(
            "Timid" to Personalities.TIMID,
            "Cautious" to Personalities.CAUTIOUS,
            "Steady" to Personalities.STEADY,
            "Aggressive" to Personalities.AGGRESSIVE,
            "Reckless" to Personalities.RECKLESS
        )
        for (i in editorPersonalities.indices) {
            val (label, id) = editorPersonalities[i]
            val next = editorPersonalities.getOrNull(i + 1)
            steps += Step { c ->
                val officerA = findOfficerByName(OFFICER_A_FULL)
                c.eq(officerA?.person?.personalityAPI?.id, id, "Officer Editor personality chip '$label' updates person.personality to $id")
                c.expect(UiDriver.isChecked(label, exact = true), "Officer Editor personality chip '$label' renders checked")
                if (next != null) {
                    UiDriver.clickSubMode(next.first, exact = true)
                    c.frames(3)
                }
            }
        }

        // =====================================================================
        // 6. Officer Editor: All Combat (Normal) & All Combat (Elite)
        // =====================================================================
        steps += Step { c ->
            val officerA = findOfficerByName(OFFICER_A_FULL)!!
            val validCombat = OfficerActions.getEditableOfficerSkills(includeAiNpc = false)
            c.expect(!UiDriver.isChecked("Include AI/NPC Skills", exact = true), "setup: Include AI/NPC Skills starts unchecked")
            c.expect(validCombat.size >= 5, "setup: valid combat officer skill list is populated (${validCombat.size})")
            c.expect(
                OfficerActions.getLearnedOfficerSkills(officerA.person).size < validCombat.size,
                "setup: Officer A does not yet have all combat skills"
            )

            UiDriver.clickButton("All Combat (Normal)", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val officerA = findOfficerByName(OFFICER_A_FULL)!!
            val stats = officerA.person.stats
            val validCombat = OfficerActions.getEditableOfficerSkills(includeAiNpc = false)
            val allNormal = validCombat.all { stats.getSkillLevel(it.id) == 1f }
            c.expect(allNormal, "All Combat (Normal) sets every valid combat officer skill to exact 1f")

            val settings = Global.getSettings()
            val forbiddenLearned = settings.sortedSkillIds.filter { id ->
                val spec = settings.getSkillSpec(id) ?: return@filter false
                val forbidden = spec.hasTag(Skills.TAG_DEPRECATED) ||
                    spec.hasTag(Skills.TAG_PLAYER_ONLY) ||
                    spec.hasTag(Skills.TAG_NPC_ONLY) ||
                    spec.hasTag(Skills.TAG_AI_CORE_ONLY)
                forbidden && stats.getSkillLevel(id) > 0f
            }
            c.eq(
                forbiddenLearned.size,
                0,
                "All Combat (Normal) grants ZERO deprecated/player-only/NPC-only/AI-core skills (leaked=$forbiddenLearned)"
            )

            UiDriver.clickButton("All Combat (Elite)", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val officerA = findOfficerByName(OFFICER_A_FULL)!!
            val stats = officerA.person.stats
            val validCombat = OfficerActions.getEditableOfficerSkills(includeAiNpc = false)
            val allElite = validCombat.all { stats.getSkillLevel(it.id) == 2f }
            val anyOverTwo = validCombat.any { stats.getSkillLevel(it.id) > 2f }
            c.expect(allElite, "All Combat (Elite) sets every valid combat officer skill to exact 2f")
            c.expect(!anyOverTwo, "All Combat (Elite) never sets any skill above 2f (not 3f)")

            val settings = Global.getSettings()
            val forbiddenLearned = settings.sortedSkillIds.filter { id ->
                val spec = settings.getSkillSpec(id) ?: return@filter false
                val forbidden = spec.hasTag(Skills.TAG_DEPRECATED) ||
                    spec.hasTag(Skills.TAG_PLAYER_ONLY) ||
                    spec.hasTag(Skills.TAG_NPC_ONLY) ||
                    spec.hasTag(Skills.TAG_AI_CORE_ONLY)
                forbidden && stats.getSkillLevel(id) > 0f
            }
            c.eq(
                forbiddenLearned.size,
                0,
                "All Combat (Elite) grants ZERO deprecated/player-only/NPC-only/AI-core skills (leaked=$forbiddenLearned)"
            )
        }

        // =====================================================================
        // 7. Officer Editor: Include AI/NPC Skills Checkbox Toggle
        // =====================================================================
        steps += Step { c ->
            val baseCount = UiDriver.countSkillIcons(onlyShown = false)
            val expectedBase = OfficerActions.getEditableOfficerSkills(includeAiNpc = false).size
            c.eq(baseCount, expectedBase, "base SkillIcon count matches editable combat skills ($expectedBase)")
            c.put("officers_base_skill_icon_count", baseCount)

            UiDriver.toggleCheckbox("Include AI/NPC Skills", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val baseCount = (c.get("officers_base_skill_icon_count") as Number).toInt()
            val expandedCount = UiDriver.countSkillIcons(onlyShown = false)
            val expectedExpanded = OfficerActions.getEditableOfficerSkills(includeAiNpc = true).size
            c.expect(UiDriver.isChecked("Include AI/NPC Skills", exact = true), "Include AI/NPC Skills checkbox toggles ON")
            c.expect(
                expandedCount > baseCount,
                "toggling Include AI/NPC Skills ON increases SkillIcon count ($baseCount -> $expandedCount)"
            )
            c.eq(expandedCount, expectedExpanded, "expanded SkillIcon count matches combat + AI/NPC skills ($expectedExpanded)")

            UiDriver.toggleCheckbox("Include AI/NPC Skills", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val baseCount = (c.get("officers_base_skill_icon_count") as Number).toInt()
            val restoredCount = UiDriver.countSkillIcons(onlyShown = false)
            c.expect(!UiDriver.isChecked("Include AI/NPC Skills", exact = true), "Include AI/NPC Skills checkbox toggles OFF")
            c.eq(restoredCount, baseCount, "toggling Include AI/NPC Skills OFF restores SkillIcon count back to $baseCount")
        }

        // =====================================================================
        // 8. Officer Editor: Individual SkillIcon Click Cycling (2f -> 0f -> 1f -> 2f)
        // =====================================================================
        steps += Step { c ->
            val officerA = findOfficerByName(OFFICER_A_FULL)!!
            val shownIcons = UiDriver.findSkillIcons(onlyShown = true)
            c.expect(shownIcons.isNotEmpty(), "setup: editable SkillIcons are visible in grid")
            val skillId = shownIcons.first().key as String
            c.put("officers_cycled_skill_id", skillId)
            c.near(officerA.person.stats.getSkillLevel(skillId), 2f, 0.01f, "setup: target SkillIcon '$skillId' starts at Elite (2f)")

            UiDriver.clickSkillIcon(skillId)
            c.frames(3)
        }
        steps += Step { c ->
            val officerA = findOfficerByName(OFFICER_A_FULL)!!
            val skillId = c.get("officers_cycled_skill_id") as String
            c.near(officerA.person.stats.getSkillLevel(skillId), 0f, 0.01f, "SkillIcon click 1 cycles '$skillId' from 2f -> 0f")

            UiDriver.clickSkillIcon(skillId)
            c.frames(3)
        }
        steps += Step { c ->
            val officerA = findOfficerByName(OFFICER_A_FULL)!!
            val skillId = c.get("officers_cycled_skill_id") as String
            c.near(officerA.person.stats.getSkillLevel(skillId), 1f, 0.01f, "SkillIcon click 2 cycles '$skillId' from 0f -> 1f")

            UiDriver.clickSkillIcon(skillId)
            c.frames(3)
        }
        steps += Step { c ->
            val officerA = findOfficerByName(OFFICER_A_FULL)!!
            val skillId = c.get("officers_cycled_skill_id") as String
            c.near(officerA.person.stats.getSkillLevel(skillId), 2f, 0.01f, "SkillIcon click 3 cycles '$skillId' from 1f -> 2f")
        }

        // =====================================================================
        // 9. Officer Editor: Respec Officer (Confirm Dialog -> Cancel -> Confirm)
        // =====================================================================
        steps += Step { c ->
            val sector = Global.getSector()
            val officerA = findOfficerByName(OFFICER_A_FULL)!!
            val preview = OfficerActions.getOfficerRespecPreview(officerA)
            val skillsBefore = OfficerActions.getLearnedOfficerSkills(officerA.person).size
            val spBefore = sector.playerStats.storyPoints

            c.expect(skillsBefore > 0, "setup: Officer A has learned skills before Respec ($skillsBefore)")
            c.expect(preview.storyPointsRefund > 0, "setup: Officer A has elite skills to refund story points (${preview.storyPointsRefund})")
            c.expect(UiDriver.isButtonEnabled("Respec Officer", exact = true), "Respec Officer button is enabled")

            c.put("officers_respec_skills_before", skillsBefore)
            c.put("officers_respec_sp_before", spBefore)
            c.put("officers_respec_sp_refund", preview.storyPointsRefund)
            c.put("officers_respec_xp_before", officerA.person.stats.getXP())
            c.put("officers_respec_person_id", officerA.person.id)

            UiDriver.clickButton("Respec Officer", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "clicking Respec Officer opens confirmation Dialog")
            c.expect(UiDriver.hasText("Respec officer"), "Respec Officer dialog displays confirmation message")
            c.expect(UiDriver.hasText(OFFICER_A_FULL), "Respec Officer dialog names target officer")

            UiDriver.cancelDialog("Cancel")
            c.frames(3)
        }
        steps += Step { c ->
            val sector = Global.getSector()
            val officerA = findOfficerByName(OFFICER_A_FULL)!!
            val skillsBefore = (c.get("officers_respec_skills_before") as Number).toInt()
            val spBefore = (c.get("officers_respec_sp_before") as Number).toInt()

            c.expect(!UiDriver.hasVisibleDialog(), "Cancel closes Respec Officer confirmation dialog")
            c.eq(OfficerActions.getLearnedOfficerSkills(officerA.person).size, skillsBefore, "Cancel preserves all officer skills")
            c.eq(sector.playerStats.storyPoints, spBefore, "Cancel does not refund story points")

            UiDriver.clickButton("Respec Officer", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "re-clicking Respec Officer opens confirmation dialog")
            UiDriver.confirmDialog("Respec")
            c.frames(3)
        }
        steps += Step { c ->
            val sector = Global.getSector()
            val personId = c.get("officers_respec_person_id") as String
            val officerA = sector.playerFleet.fleetData.officersCopy.firstOrNull { it.person.id == personId }
            val spBefore = (c.get("officers_respec_sp_before") as Number).toInt()
            val expectedRefund = (c.get("officers_respec_sp_refund") as Number).toInt()
            val xpBefore = (c.get("officers_respec_xp_before") as Number).toLong()

            c.expect(!UiDriver.hasVisibleDialog(), "Confirm closes Respec Officer dialog")
            c.expect(officerA != null, "Respec Officer preserves exact officer identity (id=$personId)")
            if (officerA != null) {
                c.eq(
                    OfficerActions.getLearnedOfficerSkills(officerA.person).size,
                    0,
                    "Respec Officer clears all non-permanent officer skills"
                )
                c.expect(
                    officerA.person.stats.getXP() >= xpBefore,
                    "Respec Officer preserves officer XP (got ${officerA.person.stats.getXP()}, want >= $xpBefore)"
                )
            }
            c.eq(
                sector.playerStats.storyPoints,
                spBefore + expectedRefund,
                "Respec Officer refunds exact $expectedRefund Story Point(s)"
            )

            UiDriver.closeMenu(c)
        }

        return steps
    }
}
