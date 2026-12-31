package livecheck

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.RepLevel
import com.fs.starfarer.api.impl.campaign.ids.Factions
import com.fs.starfarer.api.ui.ButtonAPI
import com.fs.starfarer.api.ui.LabelAPI
import com.fs.starfarer.api.util.Misc
import org.starficz.commanddeck.actions.FactionActions
import org.starficz.commanddeck.actions.FactionTechCategory
import org.starficz.commanddeck.state.CommandDeckTab
import org.starficz.starui.FoundComponent
import org.starficz.starui.find
import org.starficz.starui.findAll

/**
 * Group "factions": Tab 7 (Factions & Diplomacy) exhaustive live UI tests.
 *
 * Self-contained and order-independent for `--shards 3`. Drives every real [UiDriver] control on
 * FactionsTab: reference faction picker, search/hidden/batch relation actions, commission strip,
 * standing slider + inline Relation NumberField + 5 RepLevel AreaCheckbox presets, and 5-tab
 * FactionInfo tech inspector, while confirming removed controls (duplicate blueprint unlock,
 * experimental SetFaction) stay absent. Restores original diplomatic standings on teardown so
 * subsequent groups see a clean sector.
 */
object FactionsTabTests {
    private val savedPlayerRels = LinkedHashMap<String, Float>()
    private var savedHegPerseanRel: Float = 0f
    private var savedIndBeforeDelta: Float = 0f
    private var savedPlayerPerseanBeforeRefEdit: Float = 0f

    @JvmStatic
    fun steps(): List<Step> {
        val steps = ArrayList<Step>()

        // =====================================================================
        // 1. Snapshot diplomatic baseline + open Factions tab
        // =====================================================================
        steps += Step { c ->
            val sector = Global.getSector()
            savedPlayerRels.clear()
            for (f in sector.allFactions) {
                if (f.id != Factions.PLAYER) {
                    savedPlayerRels[f.id] = f.getRelationship(Factions.PLAYER)
                }
            }
            savedHegPerseanRel = sector.getFaction(Factions.HEGEMONY).getRelationship(Factions.PERSEAN)
            UiDriver.openMenu(c)
        }

        steps += Step { c ->
            UiDriver.selectTab(CommandDeckTab.FACTIONS)
            c.frames(4)
        }

        // =====================================================================
        // 2. Deduplication Check (Option 1) + Reference Faction Picker
        // =====================================================================
        steps += Step { c ->
            c.expect(UiDriver.hasText("Commission:"), "Factions tab renders Commission bar")
            c.expect(UiDriver.hasText("Towards:"), "Factions tab renders Towards reference bar")

            // Option 1 deduplication check: no duplicate Unlock All Blueprints button in FactionsTab
            c.expect(
                UiDriver.findButton("Unlock All Blueprints from This Faction", exact = false) == null &&
                    UiDriver.findButton("Unlock All Blueprints", exact = false) == null &&
                    !UiDriver.hasText("Unlock All Blueprints"),
                "FactionsTab contains no duplicate 'Unlock All Blueprints from This Faction' button"
            )

            // Reference faction defaults to Player and Player reset button is disabled
            c.eq(referenceFactionDisplayText(), "Player", "Reference faction initially displays 'Player'")
            c.expect(!UiDriver.isButtonEnabled("Player", exact = true), "Reference 'Player' reset button disabled when already Player")

            // Open FactionPickerDialog via Change...
            UiDriver.clickButton("Change...", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "Clicking 'Change...' opens FactionPickerDialog")
            c.expect(UiDriver.hasText("Select Reference Faction"), "FactionPickerDialog shows title 'Select Reference Faction'")
            UiDriver.setTextField("Search faction", "Hegemony")
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.findRow("Hegemony") != null, "FactionPickerDialog search finds Hegemony")
            UiDriver.clickTableRow("Hegemony")
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(!UiDriver.hasVisibleDialog(), "Selecting Hegemony dismissed FactionPickerDialog")
            c.eq(referenceFactionDisplayText(), "Hegemony", "Reference bar updated to 'Towards: Hegemony'")
            c.expect(UiDriver.isButtonEnabled("Player", exact = true), "Reference 'Player' reset button enabled after selecting Hegemony")

            // Select Persean League to verify real faction-to-faction editing (Hegemony <-> Persean League)
            UiDriver.setTextField("Search faction", "Persean")
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.findRow("Persean League") != null, "Faction list search shows Persean League")
            UiDriver.clickTableRow("Persean League")
            c.frames(3)
        }

        steps += Step { c ->
            clickSearchClearX("Search faction")
            c.frames(3)
        }

        steps += Step { c ->
            val sector = Global.getSector()
            savedPlayerPerseanBeforeRefEdit = sector.getFaction(Factions.PLAYER).getRelationship(Factions.PERSEAN)
            c.expect(UiDriver.hasText("towards Hegemony"), "Relation slider reflects reference faction 'towards Hegemony'")
            // Apply Hostile preset (-50) to Hegemony <-> Persean League (stateless AreaCheckbox)
            UiDriver.clickChip("Hostile", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val heg = Global.getSector().getFaction(Factions.HEGEMONY)
            c.eq(heg.getRelationshipLevel(Factions.PERSEAN), RepLevel.HOSTILE, "Reference edit Hostile sets Hegemony<->Persean to HOSTILE")
            c.near(heg.getRelationship(Factions.PERSEAN), -0.50f, 0.01f, "Reference edit Hostile sets Hegemony<->Persean rel to -0.50")
            c.expect(UiDriver.isChecked("Hostile", exact = true), "Hostile AreaCheckbox preset is checked after selecting Hostile")
            // Set exact -25 via inline Relation NumberField (-50 -> -25) on Hegemony <-> Persean League
            UiDriver.submitNumberField("Relation", "-25")
            c.frames(3)
        }

        steps += Step { c ->
            val sector = Global.getSector()
            val heg = sector.getFaction(Factions.HEGEMONY)
            val playerRelNow = sector.getFaction(Factions.PLAYER).getRelationship(Factions.PERSEAN)
            c.near(heg.getRelationship(Factions.PERSEAN), -0.25f, 0.01f, "Reference edit NumberField '-25' sets Hegemony<->Persean rel to -0.25")
            c.expect(!UiDriver.isChecked("Hostile", exact = true), "Hostile AreaCheckbox preset unchecks once standing leaves HOSTILE")
            c.near(playerRelNow, savedPlayerPerseanBeforeRefEdit, 0.001f, "Faction-to-faction edit did not alter Player<->Persean relation")

            // Click 'Player' reset button to restore Towards: Player
            UiDriver.clickButton("Player", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.eq(referenceFactionDisplayText(), "Player", "Clicking 'Player' restored 'Towards: Player'")
            c.expect(!UiDriver.isButtonEnabled("Player", exact = true), "Reference 'Player' button disabled again after reset")
            c.expect(UiDriver.hasText("towards Player"), "Relation slider restored to 'towards Player'")

            // =================================================================
            // 3. Faction Search + Clear X + Hidden Toggle
            // =================================================================
            UiDriver.setTextField("Search faction", "Sindrian")
            c.frames(3)
        }

        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Search faction"), "Sindrian", "Faction search holds 'Sindrian'")
            c.expect(UiDriver.findRow("Sindrian Diktat") != null, "Faction search shows Sindrian Diktat")
            c.expect(UiDriver.findRow("Hegemony") == null, "Faction search hides non-matching Hegemony")
            clickSearchClearX("Search faction")
            c.frames(3)
        }

        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Search faction"), "", "Faction search clear X empties field")
            c.expect(!UiDriver.isChecked("Hidden", exact = true), "Hidden checkbox starts unchecked")

            // Search for hidden faction Remnants while Hidden is OFF
            UiDriver.setTextField("Search faction", "remnant")
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.findRow("Remnants") == null, "Hidden faction Remnants excluded when Hidden is OFF")
            c.expect(UiDriver.hasText("No matching factions."), "Empty state shown when searching hidden faction with Hidden OFF")
            // Toggle Hidden ON
            UiDriver.toggleCheckbox("Hidden", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.isChecked("Hidden", exact = true), "Hidden checkbox toggled ON")
            c.expect(UiDriver.findRow("Remnants") != null, "Remnants appears when Hidden is ON")
            // Also verify Derelict appears while Hidden is ON
            UiDriver.setTextField("Search faction", "derelict")
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.findRow("Derelict") != null, "Derelict appears when Hidden is ON")
            // Toggle Hidden OFF -> Derelict disappears
            UiDriver.toggleCheckbox("Hidden", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(!UiDriver.isChecked("Hidden", exact = true), "Hidden checkbox toggled OFF")
            c.expect(UiDriver.findRow("Derelict") == null, "Derelict disappears when Hidden is OFF")
            clickSearchClearX("Search faction")
            c.frames(3)
        }

        // =====================================================================
        // 4. Batch Controls: All -10, All +10, All -100 (Cancel), All +100 (Confirm), All Neutral (Confirm)
        // =====================================================================
        steps += Step { c ->
            val ind = Global.getSector().getFaction(Factions.INDEPENDENT)
            savedIndBeforeDelta = ind.getRelationship(Factions.PLAYER)
            UiDriver.clickButton("All -10", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val ind = Global.getSector().getFaction(Factions.INDEPENDENT)
            val expected = (savedIndBeforeDelta - 0.10f).coerceIn(-1f, 1f)
            c.expect(!UiDriver.hasVisibleDialog(), "All -10 applies immediately without Confirm Dialog")
            c.expect(!UiDriver.isStatusError(), "All -10 succeeded without error")
            c.near(ind.getRelationship(Factions.PLAYER), expected, 0.01f, "All -10 lowered Independent standing by 0.10")

            savedIndBeforeDelta = ind.getRelationship(Factions.PLAYER)
            UiDriver.clickButton("All +10", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val ind = Global.getSector().getFaction(Factions.INDEPENDENT)
            val expected = (savedIndBeforeDelta + 0.10f).coerceIn(-1f, 1f)
            c.expect(!UiDriver.hasVisibleDialog(), "All +10 applies immediately without Confirm Dialog")
            c.expect(!UiDriver.isStatusError(), "All +10 succeeded without error")
            c.near(ind.getRelationship(Factions.PLAYER), expected, 0.01f, "All +10 raised Independent standing by 0.10")

            // All -100 opens Confirm Dialog -> Cancel leaves relations untouched
            savedIndBeforeDelta = ind.getRelationship(Factions.PLAYER)
            UiDriver.clickButton("All -100", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "All -100 opens Confirm Dialog")
            c.expect(UiDriver.hasText("Vengeful (-100)"), "All -100 Confirm Dialog displays 'Vengeful (-100)'")
            UiDriver.cancelDialog()
            c.frames(3)
        }

        steps += Step { c ->
            val ind = Global.getSector().getFaction(Factions.INDEPENDENT)
            c.expect(!UiDriver.hasVisibleDialog(), "Cancel closed All -100 Confirm Dialog")
            c.near(ind.getRelationship(Factions.PLAYER), savedIndBeforeDelta, 0.001f, "All -100 Cancel kept relations unchanged")

            // All +100 opens Confirm Dialog -> Confirm sets non-hidden factions to +1.0f (proves All Neutral changes non-zero values)
            UiDriver.clickButton("All +100", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "All +100 opens Confirm Dialog")
            c.expect(UiDriver.hasText("Cooperative (+100)"), "All +100 Confirm Dialog displays 'Cooperative (+100)'")
            UiDriver.confirmDialog("Apply")
            c.frames(3)
        }

        steps += Step { c ->
            val sector = Global.getSector()
            val playerFaction = sector.getFaction(Factions.PLAYER)
            val targets = FactionActions.getBatchTargetFactions(playerFaction, includeHidden = false)
            c.expect(!UiDriver.hasVisibleDialog(), "Confirm closed All +100 Dialog")
            c.expect(!UiDriver.isStatusError(), "All +100 succeeded without error")
            c.expect(targets.isNotEmpty(), "Batch target list for non-hidden factions is non-empty")
            c.expect(
                targets.all { it.getRepInt(Factions.PLAYER) == 100 },
                "All +100 set all ${targets.size} non-hidden factions to +100"
            )
            val remnant = sector.getFaction(Factions.REMNANTS)
            c.expect(
                remnant.getRepInt(Factions.PLAYER) != 100,
                "All +100 with Hidden OFF did not modify hidden faction Remnants"
            )

            // All Neutral opens Confirm Dialog -> Confirm resets all non-hidden factions from +100 to 0f
            UiDriver.clickButton("All Neutral", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "All Neutral opens Confirm Dialog")
            c.expect(UiDriver.hasText("Neutral (0)"), "All Neutral Confirm Dialog displays 'Neutral (0)'")
            UiDriver.confirmDialog("Apply")
            c.frames(3)
        }

        steps += Step { c ->
            val sector = Global.getSector()
            val playerFaction = sector.getFaction(Factions.PLAYER)
            val targets = FactionActions.getBatchTargetFactions(playerFaction, includeHidden = false)
            c.expect(!UiDriver.hasVisibleDialog(), "Confirm closed All Neutral Dialog")
            c.expect(!UiDriver.isStatusError(), "All Neutral succeeded without error")
            c.expect(
                targets.all { kotlin.math.abs(it.getRelationship(Factions.PLAYER)) <= 0.001f },
                "All Neutral reset all ${targets.size} non-hidden factions from +100 to 0f"
            )

            // =================================================================
            // 5. Commission Strip (Hegemony Take + End, Pirates disabled)
            // =================================================================
            c.eq(Misc.getCommissionFactionId(), null, "Player starts Commission test with no active commission")
            c.expect(!UiDriver.isButtonEnabled("End", exact = true), "Commission 'End' button disabled when uncommissioned")

            UiDriver.setTextField("Search faction", "Hegemony")
            c.frames(3)
        }

        steps += Step { c ->
            UiDriver.clickTableRow("Hegemony")
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.isButtonEnabled("Take Commission", exact = true), "Take Commission enabled for Hegemony")
            UiDriver.clickButton("Take Commission", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.eq(Misc.getCommissionFactionId(), Factions.HEGEMONY, "Take Commission grants Hegemony commission")
            c.expect(UiDriver.isButtonEnabled("End", exact = true), "Commission 'End' button enabled while commissioned")
            c.expect(!UiDriver.isButtonEnabled("Take Commission", exact = true), "Take Commission disabled when already commissioned with Hegemony")

            UiDriver.clickButton("End", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.eq(Misc.getCommissionFactionId(), null, "Clicking 'End' terminates active commission cleanly")
            c.expect(!UiDriver.isButtonEnabled("End", exact = true), "Commission 'End' disabled after ending commission")
            c.expect(UiDriver.isButtonEnabled("Take Commission", exact = true), "Take Commission re-enabled for Hegemony")

            // Select Pirates (does not offer commissions)
            UiDriver.setTextField("Search faction", "Pirates")
            c.frames(3)
        }

        steps += Step { c ->
            UiDriver.clickTableRow("Pirates")
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(!UiDriver.isButtonEnabled("Take Commission", exact = true), "Take Commission disabled for Pirates (does not offer commissions)")

            // =================================================================
            // 6. Selected Faction Relation Editor (Slider, Inline NumberField, 5 RepLevel Presets)
            // =================================================================
            UiDriver.setTextField("Search faction", "Hegemony")
            c.frames(3)
        }

        steps += Step { c ->
            UiDriver.clickTableRow("Hegemony")
            c.frames(3)
        }

        steps += Step { c ->
            clickSearchClearX("Search faction")
            c.frames(3)
        }

        steps += Step { c ->
            val heg = Global.getSector().getFaction(Factions.HEGEMONY)
            c.expect(
                UiDriver.findButton("-25", exact = true) == null &&
                    UiDriver.findButton("-10", exact = true) == null &&
                    UiDriver.findButton("+10", exact = true) == null &&
                    UiDriver.findButton("+25", exact = true) == null,
                "Relation Editor omits removed '-25'/'-10'/'+10'/'+25' delta buttons"
            )
            c.expect(heg.relToPlayer.repInt != 40, "Setup: Hegemony repInt is not already 40 before Slider test (got ${heg.relToPlayer.repInt})")
            // Drive Relation Slider to 40f -> rel == 0.4f
            UiDriver.setSlider(0, 40f)
            c.frames(3)
        }

        steps += Step { c ->
            val heg = Global.getSector().getFaction(Factions.HEGEMONY)
            c.near(heg.relToPlayer.rel, 0.4f, 0.005f, "Relation Slider at 40f sets hegemony.relToPlayer.rel to 0.4f")
            c.eq(heg.relToPlayer.repInt, 40, "Relation Slider at 40f sets hegemony.relToPlayer.repInt to 40")
            c.expect(UiDriver.hasText("+40 (Welcoming) towards Player"), "Relation Slider live label reflects '+40 (Welcoming) towards Player'")
            c.eq(UiDriver.getTextFieldValue("Relation"), "+40", "Inline Relation NumberField syncs to '+40' after Slider drag")

            // Inline NumberField("Relation"): step + (40 -> 45, step = 5)
            UiDriver.stepNumberField("Relation", positive = true)
            c.frames(3)
        }

        steps += Step { c ->
            val heg = Global.getSector().getFaction(Factions.HEGEMONY)
            c.eq(heg.relToPlayer.repInt, 45, "Relation NumberField step '+' raises standing by 5 (40 -> 45)")
            c.near(UiDriver.getSliderValue(0), 45f, 0.5f, "Relation Slider syncs to 45f after NumberField step '+'")
            c.eq(UiDriver.getTextFieldValue("Relation"), "+45", "Inline Relation NumberField displays '+45'")

            // Inline NumberField("Relation"): step - (45 -> 40, step = 5)
            UiDriver.stepNumberField("Relation", positive = false)
            c.frames(3)
        }

        steps += Step { c ->
            val heg = Global.getSector().getFaction(Factions.HEGEMONY)
            c.eq(heg.relToPlayer.repInt, 40, "Relation NumberField step '-' lowers standing by 5 (45 -> 40)")
            c.near(UiDriver.getSliderValue(0), 40f, 0.5f, "Relation Slider syncs to 40f after NumberField step '-'")
            c.eq(UiDriver.getTextFieldValue("Relation"), "+40", "Inline Relation NumberField displays '+40'")

            // Inline NumberField("Relation"): Shift + scroll up (bigStep = 10: 40 -> 50 -> Friendly tier)
            UiDriver.scrollNumberField("Relation", notches = 1, shift = true)
            c.frames(3)
        }

        steps += Step { c ->
            val heg = Global.getSector().getFaction(Factions.HEGEMONY)
            c.eq(heg.relToPlayer.repInt, 50, "Relation NumberField Shift+scroll raises standing by 10 (40 -> 50)")
            c.eq(heg.relToPlayer.level, RepLevel.FRIENDLY, "Standing 50 reaches RepLevel.FRIENDLY")
            c.near(UiDriver.getSliderValue(0), 50f, 0.5f, "Relation Slider syncs to 50f after Shift+scroll")
            c.expect(UiDriver.isChecked("Friendly", exact = true), "Friendly AreaCheckbox tier syncs ON at standing 50")

            // Inline NumberField("Relation"): submit '-60' (exact negative set, allowRelativeSign = false -> Hostile tier)
            UiDriver.submitNumberField("Relation", "-60")
            c.frames(3)
        }

        steps += Step { c ->
            val heg = Global.getSector().getFaction(Factions.HEGEMONY)
            c.eq(heg.relToPlayer.repInt, -60, "Relation NumberField submit '-60' sets exact -60 (allowRelativeSign = false)")
            c.eq(heg.relToPlayer.level, RepLevel.HOSTILE, "Relation NumberField submit '-60' reaches RepLevel.HOSTILE")
            c.near(UiDriver.getSliderValue(0), -60f, 0.5f, "Relation Slider syncs to -60f after submit '-60'")
            c.eq(UiDriver.getTextFieldValue("Relation"), "-60", "Inline Relation NumberField displays '-60'")
            c.expect(UiDriver.isChecked("Hostile", exact = true), "Hostile AreaCheckbox tier syncs ON at standing -60")
            c.expect(!UiDriver.isChecked("Friendly", exact = true), "Friendly AreaCheckbox tier syncs OFF at standing -60")

            // Inline NumberField("Relation"): submit '40' (exact positive set -> Welcoming tier)
            UiDriver.submitNumberField("Relation", "40")
            c.frames(3)
        }

        steps += Step { c ->
            val heg = Global.getSector().getFaction(Factions.HEGEMONY)
            c.eq(heg.relToPlayer.repInt, 40, "Relation NumberField submit '40' sets exact +40")
            c.near(heg.relToPlayer.rel, 0.40f, 0.005f, "Relation NumberField submit '40' sets rel to 0.40f")
            c.near(UiDriver.getSliderValue(0), 40f, 0.5f, "Relation Slider syncs to 40f after submit '40'")
            c.eq(UiDriver.getTextFieldValue("Relation"), "+40", "Inline Relation NumberField displays '+40'")
            c.expect(!UiDriver.isChecked("Hostile", exact = true), "Hostile AreaCheckbox tier syncs OFF at standing +40")

            // Preset 1: Vengeful (stateless AreaCheckbox)
            UiDriver.clickChip("Vengeful", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val heg = Global.getSector().getFaction(Factions.HEGEMONY)
            c.eq(heg.relToPlayer.level, RepLevel.VENGEFUL, "Preset 'Vengeful' sets RepLevel.VENGEFUL")
            c.eq(heg.relToPlayer.repInt, -100, "Preset 'Vengeful' sets repInt to -100")
            c.expect(UiDriver.isChecked("Vengeful", exact = true), "Preset AreaCheckbox 'Vengeful' is checked")
            c.eq(UiDriver.getTextFieldValue("Relation"), "-100", "Relation NumberField syncs to '-100' on Vengeful")
            c.expect(!UiDriver.isNumberFieldStepEnabled("Relation", positive = false), "Relation NumberField '-' button disabled at min -100")

            // Preset 2: Hostile (stateless AreaCheckbox)
            UiDriver.clickChip("Hostile", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val heg = Global.getSector().getFaction(Factions.HEGEMONY)
            c.eq(heg.relToPlayer.level, RepLevel.HOSTILE, "Preset 'Hostile' sets RepLevel.HOSTILE")
            c.eq(heg.relToPlayer.repInt, -50, "Preset 'Hostile' sets repInt to -50")
            c.expect(UiDriver.isChecked("Hostile", exact = true), "Preset AreaCheckbox 'Hostile' is checked")
            c.expect(!UiDriver.isChecked("Vengeful", exact = true), "Preset AreaCheckbox 'Vengeful' unchecked after switching to Hostile")

            // Preset 3: Neutral (stateless AreaCheckbox)
            UiDriver.clickChip("Neutral", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val heg = Global.getSector().getFaction(Factions.HEGEMONY)
            c.eq(heg.relToPlayer.level, RepLevel.NEUTRAL, "Preset 'Neutral' sets RepLevel.NEUTRAL")
            c.eq(heg.relToPlayer.repInt, 0, "Preset 'Neutral' sets repInt to 0")
            c.expect(UiDriver.isChecked("Neutral", exact = true), "Preset AreaCheckbox 'Neutral' is checked")
            c.expect(!UiDriver.isChecked("Hostile", exact = true), "Preset AreaCheckbox 'Hostile' unchecked after switching to Neutral")

            // Preset 4: Friendly (stateless AreaCheckbox)
            UiDriver.clickChip("Friendly", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val heg = Global.getSector().getFaction(Factions.HEGEMONY)
            c.eq(heg.relToPlayer.level, RepLevel.FRIENDLY, "Preset 'Friendly' sets RepLevel.FRIENDLY")
            c.eq(heg.relToPlayer.repInt, 50, "Preset 'Friendly' sets repInt to 50")
            c.expect(UiDriver.isChecked("Friendly", exact = true), "Preset AreaCheckbox 'Friendly' is checked")
            c.expect(!UiDriver.isChecked("Neutral", exact = true), "Preset AreaCheckbox 'Neutral' unchecked after switching to Friendly")

            // Preset 5: Cooperative (stateless AreaCheckbox)
            UiDriver.clickChip("Cooperative", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val heg = Global.getSector().getFaction(Factions.HEGEMONY)
            c.eq(heg.relToPlayer.level, RepLevel.COOPERATIVE, "Preset 'Cooperative' sets RepLevel.COOPERATIVE")
            c.eq(heg.relToPlayer.repInt, 100, "Preset 'Cooperative' sets repInt to 100")
            c.expect(UiDriver.isChecked("Cooperative", exact = true), "Preset AreaCheckbox 'Cooperative' is checked")
            c.expect(!UiDriver.isChecked("Friendly", exact = true), "Preset AreaCheckbox 'Friendly' unchecked after switching to Cooperative")
            c.eq(UiDriver.getTextFieldValue("Relation"), "+100", "Relation NumberField syncs to '+100' on Cooperative")
            c.expect(!UiDriver.isNumberFieldStepEnabled("Relation", positive = true), "Relation NumberField '+' button disabled at max +100")
            c.expect(UiDriver.hasText("+100 (Cooperative) towards Player"), "Relation Slider live label reflects '+100 (Cooperative) towards Player'")

            // =================================================================
            // 7. 5-Tab FactionInfo Tech Inspector (Ships, Wings, Weaps, Mods, Ind)
            // =================================================================
            UiDriver.clickButton("Ships (", exact = false)
            c.frames(3)
        }

        steps += Step { c ->
            val heg = Global.getSector().getFaction(Factions.HEGEMONY)
            val ships = FactionActions.getFactionTech(heg, FactionTechCategory.SHIPS)
            val allTexts = UiDriver.dumpAllTexts()
            c.expect(ships.isNotEmpty(), "Hegemony has known ships in Tech Inspector")
            c.expect(UiDriver.hasText(ships.first().name), "Ships tech tab displays first Hegemony ship '${ships.first().name}'")
            c.expect(UiDriver.hasText("Capital"), "Ships tech tab displays formatted 'Capital' hull size")
            c.expect(
                allTexts.none { it.contains("Capital_ship", ignoreCase = true) } &&
                    ships.none { it.detail.contains("Capital_ship", ignoreCase = true) },
                "Ships tech tab never displays raw 'Capital_ship'"
            )

            // Sub-tab 2: Wings
            UiDriver.clickButton("Wings (", exact = false)
            c.frames(3)
        }

        steps += Step { c ->
            val heg = Global.getSector().getFaction(Factions.HEGEMONY)
            val wings = FactionActions.getFactionTech(heg, FactionTechCategory.WINGS)
            c.expect(wings.isNotEmpty(), "Hegemony has known fighter wings in Tech Inspector")
            c.expect(UiDriver.hasText(wings.first().name), "Wings tech tab updates to show '${wings.first().name}'")

            // Sub-tab 3: Weapons (shortLabel = "Weaps")
            UiDriver.clickButton("Weaps (", exact = false)
            c.frames(3)
        }

        steps += Step { c ->
            val heg = Global.getSector().getFaction(Factions.HEGEMONY)
            val weapons = FactionActions.getFactionTech(heg, FactionTechCategory.WEAPONS)
            c.expect(weapons.isNotEmpty(), "Hegemony has known weapons in Tech Inspector")
            c.expect(UiDriver.hasText(weapons.first().name), "Weapons tech tab updates to show '${weapons.first().name}'")

            // Sub-tab 4: Hullmods (shortLabel = "Mods")
            UiDriver.clickButton("Mods (", exact = false)
            c.frames(3)
        }

        steps += Step { c ->
            val heg = Global.getSector().getFaction(Factions.HEGEMONY)
            val mods = FactionActions.getFactionTech(heg, FactionTechCategory.HULLMODS)
            c.expect(mods.isNotEmpty(), "Hegemony has known hullmods in Tech Inspector")
            c.expect(UiDriver.hasText(mods.first().name), "Hullmods tech tab updates to show '${mods.first().name}'")

            // Sub-tab 5: Industries (shortLabel = "Ind")
            UiDriver.clickButton("Ind (", exact = false)
            c.frames(3)
        }

        steps += Step { c ->
            val heg = Global.getSector().getFaction(Factions.HEGEMONY)
            val industries = FactionActions.getFactionTech(heg, FactionTechCategory.INDUSTRIES)
            if (industries.isEmpty()) {
                c.expect(
                    UiDriver.hasText("No known industries for Hegemony."),
                    "Industries tech tab renders clean empty state for Hegemony"
                )
            } else {
                c.expect(
                    UiDriver.hasText(industries.first().name),
                    "Industries tech tab updates to show '${industries.first().name}'"
                )
            }

            // =================================================================
            // 8. Verify Experimental SetFaction section has been removed
            // =================================================================
            c.expect(
                !UiDriver.hasText("Experimental: Player Fleet Faction"),
                "FactionsTab omits removed 'Experimental: Player Fleet Faction' section"
            )
            c.expect(
                UiDriver.findButton("Switch Fleet Faction", exact = false) == null &&
                    !UiDriver.hasText("Switch Fleet Faction"),
                "FactionsTab omits removed 'Switch Fleet Faction' button"
            )
            c.expect(
                UiDriver.findButton("Reset to Player", exact = false) == null &&
                    !UiDriver.hasText("Reset to Player"),
                "FactionsTab omits removed 'Reset to Player' button"
            )

            UiDriver.closeMenu(c)
        }

        // =====================================================================
        // 9. Restore baseline diplomatic relations for shard order-independence
        // =====================================================================
        steps += Step { _ ->
            val sector = Global.getSector()
            for ((factionId, rel) in savedPlayerRels) {
                sector.getFaction(factionId)?.setRelationship(Factions.PLAYER, rel)
            }
            sector.getFaction(Factions.HEGEMONY)?.setRelationship(Factions.PERSEAN, savedHegPerseanRel)
        }

        return steps
    }

    private fun referenceFactionDisplayText(): String {
        val changeBtn = UiDriver.findButton("Change...", exact = true)
            ?: error("FactionsTabTests: 'Change...' button not found")
        var cur: FoundComponent? = changeBtn.parent
        while (cur != null && cur.kind != "Row") {
            cur = cur.parent
        }
        val row = cur ?: error("FactionsTabTests: parent Row not found for 'Change...' button")
        val labels = row.findAll { it.component is LabelAPI && it.isShown && !it.text.isNullOrBlank() }
            .mapNotNull { it.text }
        return labels.firstOrNull { it != "Towards:" && it != "Change..." } ?: ""
    }

    private fun clickSearchClearX(placeholderContains: String) {
        val fieldFc = UiDriver.findTextField(placeholderContains)
            ?: error("FactionsTabTests: search TextField '$placeholderContains' not found")
        var cur: FoundComponent? = fieldFc.parent
        while (cur != null && cur.kind != "Row") {
            cur = cur.parent
        }
        val row = cur ?: error("FactionsTabTests: parent Row not found for TextField '$placeholderContains'")
        val clearBtn = row.find { it.kind == "Button" && it.component is ButtonAPI && it.text == "X" && it.isShown }
            ?: error("FactionsTabTests: clear 'X' button not found next to TextField '$placeholderContains'")
        check((clearBtn.component as ButtonAPI).isEnabled) {
            "FactionsTabTests: clear 'X' button for '$placeholderContains' is disabled"
        }
        UiDriver.dispatchClick(clearBtn)
    }
}
