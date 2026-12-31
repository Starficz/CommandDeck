package livecheck

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.impl.PlayerFleetPersonnelTracker
import com.fs.starfarer.api.impl.campaign.ids.Commodities
import com.fs.starfarer.api.impl.campaign.ids.Skills
import com.fs.starfarer.api.ui.SliderAPI
import org.starficz.commanddeck.actions.OfficerActions
import org.starficz.commanddeck.actions.PlayerActions
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.state.CommandDeckTab
import org.starficz.commanddeck.ui.formatCredits
import org.starficz.commanddeck.ui.formatInt
import org.starficz.starui.find
import org.starficz.starui.findAll
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Group "player": Exhaustive live UI tests for Tab 1 (Player & Resources) hybrid Sliders +
 * NumberField controls:
 * Credits (NumberField -/+/wheel/Enter k/m/relative/invalid reset + +100k/+1M),
 * Fleet Resources (Supplies, Fuel, Crew, Marines draggable Sliders + symmetric Crew <-> Marines
 * berth coupling + uncapped Fill Skeleton + overfill range extension + NumberFields + Fill 50%/
 * Fill Free/Fill Tanks/Empty/Fill Skeleton/Fill Max/Fill Berths),
 * Marine XP (read-only ProgressBar at 0 marines, 0..1 Slider + Max Elite when > 0),
 * Experience & Level (draggable Level Slider up/down + Max Level + XP NumberField + +1 Level),
 * Skill & Story Points (NumberFields + Normal/Set 0), Commander Respec + 2-column SkillIcon grid
 * across all aptitudes (Combat, Leadership, Technology, Industry),
 * and Commander Portrait Picker modal (filter chips + live update + c.reload() persistence + restore).
 */
object PlayerTabTests {
    private fun expectedEarnedSkillPointsForLevel(level: Int): Int {
        val plugin = Global.getSettings().levelupPlugin
        var total = 0
        for (lvl in 1..level.coerceAtLeast(1)) {
            total += plugin.getPointsAtLevel(lvl)
        }
        return total
    }

    private fun supplyUnitSpace(): Float {
        val sector = Global.getSector()
        val spec = sector.economy?.getCommoditySpec(Commodities.SUPPLIES)
            ?: Global.getSettings().getCommoditySpec(Commodities.SUPPLIES)
        return spec?.cargoSpace?.takeIf { it > 0f } ?: 1f
    }

    @JvmStatic
    fun steps(): List<Step> {
        val steps = ArrayList<Step>()

        // =====================================================================
        // 1. Open Menu, Select Player Tab & Verify Hybrid Layout Sanity
        // =====================================================================
        steps += Step { c -> UiDriver.openMenu(c) }
        steps += Step { c ->
            UiDriver.selectTab(CommandDeckTab.PLAYER)
            c.frames(4)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasText("Credits"), "Player tab renders Credits section")
            c.expect(UiDriver.hasText("Fleet Resources"), "Player tab renders Fleet Resources section")
            c.expect(UiDriver.hasText("Experience & Level"), "Player tab renders Experience & Level section")
            c.expect(UiDriver.hasText("Skill & Story Points"), "Player tab renders unified Skill & Story Points section")
            c.expect(UiDriver.hasText("Commander Skills"), "Player tab renders Commander Skills section")

            val expectedFields = listOf(
                "Credits",
                "Supplies",
                "Fuel",
                "Crew",
                "Marines",
                "XP",
                "Skill Points",
                "Story Points"
            )
            c.eq(UiDriver.findTextFields(onlyShown = true).size, 8, "setup: 8 NumberField TextFields on Player tab")
            for (hint in expectedFields) {
                c.expect(UiDriver.findTextField(hint) != null, "setup: NumberField '$hint' is mounted and shown")
            }
            c.expect(UiDriver.findButton("Fill Skeleton", exact = true) != null, "setup: Crew 'Fill Skeleton' button present")
            c.expect(UiDriver.findButton("Fill Min", exact = true) == null, "setup: legacy 'Fill Min' button removed")
            c.expect(UiDriver.findButton("Apply", exact = true) == null, "setup: legacy 'Apply' buttons replaced by NumberField")
            c.expect(UiDriver.findButton("Add XP", exact = true) == null, "setup: legacy 'Add XP' button replaced by NumberField")
        }

        // =====================================================================
        // 2. Credits: NumberField (-/+/wheel/Enter k, m, relative, invalid reset) + [+100k] [+1M]
        // =====================================================================
        steps += Step { c ->
            val credits = Global.getSector().playerFleet.cargo.credits
            val initial = credits.get().toLong()
            c.expect(initial >= 0L, "initial credits balance is non-negative ($initial)")
            c.expect(UiDriver.hasText(formatCredits(initial)), "initial credits balance renders in UI")

            UiDriver.submitNumberField("Credits", "250k")
            c.frames(3)
        }
        steps += Step { c ->
            val credits = Global.getSector().playerFleet.cargo.credits
            c.eq(credits.get().toLong(), 250_000L, "Credits submitNumberField '250k' sets exact 250,000c")
            UiDriver.submitNumberField("Credits", "+50k")
            c.frames(3)
        }
        steps += Step { c ->
            val credits = Global.getSector().playerFleet.cargo.credits
            c.eq(credits.get().toLong(), 300_000L, "Credits relative submitNumberField '+50k' adds 50,000c")
            UiDriver.submitNumberField("Credits", "1.5m")
            c.frames(3)
        }
        steps += Step { c ->
            val credits = Global.getSector().playerFleet.cargo.credits
            c.eq(credits.get().toLong(), 1_500_000L, "Credits submitNumberField '1.5m' sets exact 1,500,000c")
            UiDriver.stepNumberField("Credits", positive = true)
            c.frames(3)
        }
        steps += Step { c ->
            val credits = Global.getSector().playerFleet.cargo.credits
            c.eq(credits.get().toLong(), 1_510_000L, "Credits NumberField '+' steps by +10,000c")
            UiDriver.stepNumberField("Credits", positive = false)
            c.frames(3)
        }
        steps += Step { c ->
            val credits = Global.getSector().playerFleet.cargo.credits
            c.eq(credits.get().toLong(), 1_500_000L, "Credits NumberField '-' steps by -10,000c")
            UiDriver.scrollNumberField("Credits", notches = 1, shift = true)
            c.frames(3)
        }
        steps += Step { c ->
            val credits = Global.getSector().playerFleet.cargo.credits
            c.eq(credits.get().toLong(), 1_600_000L, "Credits NumberField Shift+wheel up steps by +100,000c")
            UiDriver.scrollNumberField("Credits", notches = -1, ctrl = true)
            c.frames(3)
        }
        steps += Step { c ->
            val credits = Global.getSector().playerFleet.cargo.credits
            c.eq(credits.get().toLong(), 600_000L, "Credits NumberField Ctrl+wheel down steps by -1,000,000c")
            UiDriver.submitNumberField("Credits", "not_a_number")
            c.frames(3)
        }
        steps += Step { c ->
            val credits = Global.getSector().playerFleet.cargo.credits
            c.expect(UiDriver.isStatusError(), "Credits invalid input reports error status")
            c.eq(credits.get().toLong(), 600_000L, "Credits invalid input preserves balance unchanged")
            c.eq(UiDriver.getTextFieldValue("Credits"), "600,000", "Credits invalid input resets field text to formatted balance")

            UiDriver.clickButton("+100k", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val credits = Global.getSector().playerFleet.cargo.credits
            c.eq(credits.get().toLong(), 700_000L, "Credits '+100k' button adds exact 100,000c")
            UiDriver.clickButton("+1M", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val credits = Global.getSector().playerFleet.cargo.credits
            c.eq(credits.get().toLong(), 1_700_000L, "Credits '+1M' button adds exact 1,000,000c")
            UiDriver.submitNumberField("Credits", "-99m")
            c.frames(3)
        }
        steps += Step { c ->
            val credits = Global.getSector().playerFleet.cargo.credits
            c.eq(credits.get().toLong(), 0L, "Credits relative negative '-99m' clamps cleanly at 0")
            c.expect(!UiDriver.isNumberFieldStepEnabled("Credits", positive = false), "Credits '-' button disables at min 0")

            UiDriver.submitNumberField("Credits", "100k")
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(Global.getSector().playerFleet.cargo.credits.get().toLong(), 100_000L, "Credits restored to 100,000c")
        }

        // =====================================================================
        // 3. Supplies: Slider(0) + Fill 50% + Fill Free + NumberField + Overfill
        // =====================================================================
        steps += Step { c ->
            // Guard against Runner auto-refilling supplies below 100 while testing low/zero supplies.
            c.keepDialog(true)
            UiDriver.submitNumberField("Supplies", "0")
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val unitSpace = supplyUnitSpace()
            c.near(cargo.supplies, 0f, 0.01f, "Supplies submitNumberField '0' drains supplies to 0")
            c.expect(!UiDriver.isNumberFieldStepEnabled("Supplies", positive = false), "Supplies '-' button disables at 0")

            val targetHalf = floor((cargo.maxCapacity * 0.5f) / unitSpace)
            val maxByFree = floor(cargo.spaceLeft.coerceAtLeast(0f) / unitSpace)
            val expectedHalf = minOf(targetHalf, maxByFree)
            c.expect(expectedHalf > 0f, "setup: fleet has cargo capacity for Fill 50% ($expectedHalf)")
            c.put("player_expected_half_supplies", expectedHalf)

            UiDriver.clickButton("Fill 50%", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val unitSpace = supplyUnitSpace()
            val expectedHalf = (c.get("player_expected_half_supplies") as Number).toFloat()
            c.near(cargo.supplies, expectedHalf, 1f, "Supplies Fill 50% fills to 50% cargo capacity")

            val canAddFree = floor(cargo.spaceLeft.coerceAtLeast(0f) / unitSpace)
            c.expect(canAddFree > 0f, "setup: free cargo space remains for Fill Free ($canAddFree)")
            c.put("player_expected_full_supplies", cargo.supplies + canAddFree)

            UiDriver.clickButton("Fill Free", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val unitSpace = supplyUnitSpace()
            val expectedFull = (c.get("player_expected_full_supplies") as Number).toFloat()
            c.near(cargo.supplies, expectedFull, 1f, "Supplies Fill Free fills all remaining free cargo space")
            c.expect(cargo.spaceLeft < unitSpace + 0.01f, "Supplies Fill Free leaves less than 1 supply unit free")

            val sliderTarget = maxOf(10f, floor(cargo.maxCapacity * 0.25f))
            c.put("player_supplies_slider_target", sliderTarget)
            UiDriver.setSlider(0, sliderTarget)
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val sliderTarget = (c.get("player_supplies_slider_target") as Number).toFloat()
            val cap = cargo.maxCapacity.roundToInt()
            c.near(cargo.supplies, sliderTarget, 1f, "Supplies Slider(0) drag sets cargo supplies to ${sliderTarget.roundToInt()}")
            c.expect(
                UiDriver.hasText("${formatInt(sliderTarget.roundToInt())} / ${formatInt(cap)}"),
                "Supplies Slider live labelFormat displays '${formatInt(sliderTarget.roundToInt())} / ${formatInt(cap)}'"
            )

            c.put("player_supplies_before_step", cargo.supplies)
            UiDriver.stepNumberField("Supplies", positive = true)
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val beforeStep = (c.get("player_supplies_before_step") as Number).toFloat()
            c.near(cargo.supplies, beforeStep + 50f, 1f, "Supplies NumberField '+' steps by +50")

            UiDriver.stepNumberField("Supplies", positive = false)
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val beforeStep = (c.get("player_supplies_before_step") as Number).toFloat()
            c.near(cargo.supplies, beforeStep, 1f, "Supplies NumberField '-' steps back by -50")

            val overfill = cargo.maxCapacity.roundToInt() + 500
            c.put("player_supplies_overfill", overfill)
            UiDriver.submitNumberField("Supplies", overfill.toString())
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val overfill = (c.get("player_supplies_overfill") as Number).toInt()
            val supSlider = UiDriver.findSlider(0)?.component as? SliderAPI
            c.near(cargo.supplies, overfill.toFloat(), 1f, "Supplies NumberField allows overfill above capacity ($overfill)")
            c.expect(
                supSlider != null && supSlider.rangeMax >= overfill.toFloat() - 0.5f,
                "Supplies overfill extends Slider(0) valueRange to >= $overfill"
            )

            UiDriver.submitNumberField("Supplies", "500")
            c.frames(3)
        }
        steps += Step { c ->
            c.near(Global.getSector().playerFleet.cargo.supplies, 500f, 1f, "Supplies restored to 500 via NumberField")
            c.keepDialog(false)
        }

        // =====================================================================
        // 4. Fuel: Empty + Fill Tanks + Slider(1) + NumberField + Overfill
        // =====================================================================
        steps += Step { c ->
            UiDriver.clickButton("Empty", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            c.near(cargo.fuel, 0f, 0.01f, "Fuel 'Empty' button drains fuel tanks to 0")
            c.expect(!UiDriver.isNumberFieldStepEnabled("Fuel", positive = false), "Fuel '-' button disables at 0")
            c.expect(cargo.maxFuel > 0f, "setup: fleet has positive maxFuel (${cargo.maxFuel})")

            UiDriver.clickButton("Fill Tanks", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            c.near(cargo.fuel, cargo.maxFuel, 1f, "Fuel 'Fill Tanks' tops off fuel to maxFuel")

            val fuelTarget = maxOf(5f, floor(cargo.maxFuel * 0.4f))
            c.put("player_fuel_slider_target", fuelTarget)
            UiDriver.setSlider(1, fuelTarget)
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val fuelTarget = (c.get("player_fuel_slider_target") as Number).toFloat()
            val maxFuelInt = cargo.maxFuel.roundToInt()
            c.near(cargo.fuel, fuelTarget, 1f, "Fuel Slider(1) drag sets fuel to ${fuelTarget.roundToInt()}")
            c.expect(
                UiDriver.hasText("${formatInt(fuelTarget.roundToInt())} / ${formatInt(maxFuelInt)}"),
                "Fuel Slider live labelFormat displays '${formatInt(fuelTarget.roundToInt())} / ${formatInt(maxFuelInt)}'"
            )

            c.put("player_fuel_before_step", cargo.fuel)
            UiDriver.stepNumberField("Fuel", positive = true)
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val beforeStep = (c.get("player_fuel_before_step") as Number).toFloat()
            c.near(cargo.fuel, beforeStep + 50f, 1f, "Fuel NumberField '+' steps by +50")

            UiDriver.stepNumberField("Fuel", positive = false)
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val beforeStep = (c.get("player_fuel_before_step") as Number).toFloat()
            c.near(cargo.fuel, beforeStep, 1f, "Fuel NumberField '-' steps back by -50")

            val overfill = cargo.maxFuel.roundToInt() + 500
            c.put("player_fuel_overfill", overfill)
            UiDriver.submitNumberField("Fuel", overfill.toString())
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val overfill = (c.get("player_fuel_overfill") as Number).toInt()
            val fuelSlider = UiDriver.findSlider(1)?.component as? SliderAPI
            c.near(cargo.fuel, overfill.toFloat(), 1f, "Fuel NumberField allows overfill above tank capacity ($overfill)")
            c.expect(
                fuelSlider != null && fuelSlider.rangeMax >= overfill.toFloat() - 0.5f,
                "Fuel overfill extends Slider(1) valueRange to >= $overfill"
            )

            UiDriver.submitNumberField("Fuel", cargo.maxFuel.roundToInt().toString())
            c.frames(3)
        }

        // =====================================================================
        // 5. Crew: NumberField + Fill Skeleton + Fill Max (Never Deletes Excess) + Slider(2) + Overfill
        // =====================================================================
        steps += Step { c ->
            if (Global.getSector().playerFleet.cargo.marines > 0) {
                UiDriver.submitNumberField("Marines", "0")
                c.frames(3)
            }
        }
        steps += Step { c ->
            UiDriver.submitNumberField("Crew", "0")
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val cargo = fleet.cargo
            val totals = PlayerActions.getCrewTotals(fleet)
            c.eq(cargo.crew, 0, "Crew submitNumberField '0' sets crew to 0")
            c.expect(totals.minRequired > 0 && totals.maxRequired >= totals.minRequired, "setup: fleet has valid min/max crew")

            UiDriver.clickButton("Fill Skeleton", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val totals = PlayerActions.getCrewTotals(fleet)
            c.eq(fleet.cargo.crew, totals.minRequired, "Crew 'Fill Skeleton' fills exactly to skeleton minimum")

            UiDriver.clickButton("Fill Max", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val totals = PlayerActions.getCrewTotals(fleet)
            c.eq(fleet.cargo.crew, totals.maxRequired, "Crew 'Fill Max' fills to full ship complement")

            val crewTarget = if (totals.minRequired < totals.maxRequired) {
                totals.minRequired
            } else {
                maxOf(1, totals.maxRequired / 2)
            }
            c.put("player_crew_slider_target", crewTarget)
            UiDriver.setSlider(2, crewTarget.toFloat())
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val totals = PlayerActions.getCrewTotals(fleet)
            val crewTarget = (c.get("player_crew_slider_target") as Number).toInt()
            c.eq(fleet.cargo.crew, crewTarget, "Crew Slider(2) drag sets crew to $crewTarget")
            c.expect(
                UiDriver.hasText("${formatInt(crewTarget)} / ${formatInt(totals.maxRequired)} (Min ${formatInt(totals.minRequired)})"),
                "Crew Slider live labelFormat displays '$crewTarget / ${totals.maxRequired} (Min ${totals.minRequired})'"
            )

            UiDriver.stepNumberField("Crew", positive = true)
            c.frames(3)
        }
        steps += Step { c ->
            val crewTarget = (c.get("player_crew_slider_target") as Number).toInt()
            c.eq(Global.getSector().playerFleet.cargo.crew, crewTarget + 10, "Crew NumberField '+' steps by +10")

            UiDriver.stepNumberField("Crew", positive = false)
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val totals = PlayerActions.getCrewTotals(fleet)
            val crewTarget = (c.get("player_crew_slider_target") as Number).toInt()
            c.eq(fleet.cargo.crew, crewTarget, "Crew NumberField '-' steps back by -10")

            val excessCrew = totals.maxRequired + 200
            c.put("player_crew_excess", excessCrew)
            UiDriver.submitNumberField("Crew", excessCrew.toString())
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val excessCrew = (c.get("player_crew_excess") as Number).toInt()
            val crewSlider = UiDriver.findSlider(2)?.component as? SliderAPI
            c.eq(fleet.cargo.crew, excessCrew, "Crew NumberField allows overfill above maxRequired ($excessCrew)")
            c.expect(
                crewSlider != null && crewSlider.rangeMax >= excessCrew.toFloat() - 0.5f,
                "Crew overfill extends Slider(2) valueRange to >= $excessCrew"
            )

            UiDriver.clickButton("Fill Max", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val excessCrew = (c.get("player_crew_excess") as Number).toInt()
            c.eq(fleet.cargo.crew, excessCrew, "Crew 'Fill Max' never deletes excess crew when above max")
        }

        // =====================================================================
        // 6. Marines (Dynamic Available Berths Coupling + Slider(3) + Fill Berths + NumberField + Overfill)
        //    & Marine XP (ProgressBar -> Slider + Max Elite)
        // =====================================================================
        steps += Step { c ->
            UiDriver.submitNumberField("Marines", "0")
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val maxPers = cargo.maxPersonnel.roundToInt()
            c.eq(cargo.marines, 0, "setup: marines cleared to 0 via NumberField")
            c.expect(maxPers >= 20, "setup: fleet has >= 20 personnel berths ($maxPers)")
            // Fill Crew to 100% of personnel berths so availableMarineBerths == 0.
            UiDriver.submitNumberField("Crew", maxPers.toString())
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val maxPers = cargo.maxPersonnel.roundToInt()
            c.eq(cargo.crew, maxPers, "setup: Crew set to 100% personnel berths ($maxPers)")
            c.eq(cargo.marines, 0, "setup: Marines at 0 while Crew fills 100% berths")
            c.eq(cargo.freeCrewSpace, 0, "setup: 0 free personnel berths when Crew == maxPersonnel")
            c.eq(
                UiDriver.findSliders().size,
                4,
                "Crew at 100% berths with 0 marines switches Marines to read-only ProgressBar (4 sliders: Supplies, Fuel, Crew, Level)"
            )
            c.expect(
                UiDriver.hasText("0 / 0"),
                "Marines read-only ProgressBar displays '0 / 0' when 0 berths available"
            )
            c.expect(
                UiDriver.isNumberFieldStepEnabled("Marines", positive = true),
                "Marines NumberField '+' remains enabled for overfill when 0 berths available"
            )
            c.expect(!UiDriver.isButtonEnabled("Max Elite", exact = true), "Max Elite button is disabled when marines == 0")
            c.expect(
                UiDriver.findSlider("Marine XP") == null,
                "Marine XP adjustable Slider is absent when marines == 0 (renders read-only ProgressBar)"
            )
            c.expect(UiDriver.hasText("Marine XP: 0%"), "Marine XP read-only ProgressBar displays 'Marine XP: 0%' when marines == 0")
            c.expect(UiDriver.hasText("No marines in cargo"), "red 'No marines in cargo' text shows when marines == 0")

            // Prove Marines NumberField allows overfill even while Crew occupies 100% of berths.
            UiDriver.stepNumberField("Marines", positive = true)
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val marSlider = UiDriver.findSlider(3)?.component as? SliderAPI
            c.eq(cargo.marines, 10, "Marines NumberField '+' overfills to 10 while Crew holds 100% berths")
            c.expect(marSlider != null, "Marines Slider(3) mounts for overfilled marines when 0 berths remain")
            if (marSlider != null) {
                c.near(marSlider.rangeMax, 10f, 0.5f, "Marines overfill slider rangeMax extends to 10")
                c.eq(marSlider.value?.text, "10 / 0", "Marines Slider label renders '10 / 0' with 0 available berths")
            }

            UiDriver.submitNumberField("Marines", "0")
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val maxPers = cargo.maxPersonnel.roundToInt()
            c.eq(cargo.marines, 0, "clearing overfilled marines returns to 0")
            c.eq(UiDriver.findSliders().size, 4, "Marines switches back to read-only ProgressBar at 0 / 0")
            c.expect(UiDriver.hasText("0 / 0"), "Marines ProgressBar returns to '0 / 0'")

            // Reduce Crew via Crew Slider(2) and verify Marines Slider(3) immediately mounts with exact available berths.
            val crewMid = (maxPers * 2) / 3
            c.put("player_dyn_crew_mid", crewMid)
            UiDriver.setSlider(2, crewMid.toFloat())
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val cargo = fleet.cargo
            val totals = PlayerActions.getCrewTotals(fleet)
            val maxPers = cargo.maxPersonnel.roundToInt()
            val crewMid = (c.get("player_dyn_crew_mid") as Number).toInt()
            val avail1 = (maxPers - crewMid).coerceAtLeast(0)
            c.eq(cargo.crew, crewMid, "Crew Slider(2) drag reduces crew to $crewMid")
            c.expect(avail1 > 0, "setup: reducing crew frees $avail1 marine berths")
            c.eq(UiDriver.findSliders().size, 5, "reducing Crew immediately mounts Marines Slider(3) (5 sliders total)")
            val marSlider1 = UiDriver.findSlider(3)?.component as? SliderAPI
            c.expect(marSlider1 != null, "Marines Slider(3) is mounted after reducing Crew")
            if (marSlider1 != null) {
                c.near(
                    marSlider1.rangeMax,
                    avail1.toFloat(),
                    0.5f,
                    "Marines Slider(3) rangeMax immediately matches available berths ($avail1)"
                )
                c.eq(
                    marSlider1.value?.text,
                    "0 / ${formatInt(avail1)}",
                    "Marines Slider(3) label updates live to '0 / ${formatInt(avail1)}'"
                )
            }

            // Reduce Crew further via Slider(2) and verify Marines Slider(3) rangeMax increases immediately.
            val crewLow = minOf(crewMid - 10, maxOf(0, totals.minRequired - 5)).coerceAtLeast(0)
            c.put("player_dyn_crew_low", crewLow)
            c.put("player_dyn_avail1", avail1)
            UiDriver.setSlider(2, crewLow.toFloat())
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val maxPers = cargo.maxPersonnel.roundToInt()
            val crewLow = (c.get("player_dyn_crew_low") as Number).toInt()
            val avail1 = (c.get("player_dyn_avail1") as Number).toInt()
            val avail2 = (maxPers - crewLow).coerceAtLeast(0)
            c.eq(cargo.crew, crewLow, "Crew Slider(2) drag reduces crew further to $crewLow")
            c.expect(avail2 > avail1, "reducing Crew further frees more marine berths ($avail1 -> $avail2)")
            val marSlider2 = UiDriver.findSlider(3)?.component as? SliderAPI
            c.expect(marSlider2 != null, "Marines Slider(3) stays mounted after second Crew reduction")
            if (marSlider2 != null) {
                c.near(
                    marSlider2.rangeMax,
                    avail2.toFloat(),
                    0.5f,
                    "reducing Crew further immediately increases Marines Slider(3) rangeMax ($avail1 -> $avail2)"
                )
                c.eq(
                    marSlider2.value?.text,
                    "0 / ${formatInt(avail2)}",
                    "Marines Slider(3) label updates live to '0 / ${formatInt(avail2)}'"
                )
            }

            // Verify 'Fill Skeleton' immediately updates Marines available berths.
            UiDriver.clickButton("Fill Skeleton", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val cargo = fleet.cargo
            val totals = PlayerActions.getCrewTotals(fleet)
            val maxPers = cargo.maxPersonnel.roundToInt()
            val availSkel = (maxPers - cargo.crew).coerceAtLeast(0)
            c.eq(cargo.crew, totals.minRequired, "Crew 'Fill Skeleton' updates crew to skeleton minimum")
            if (availSkel > 0) {
                val marSliderSkel = UiDriver.findSlider(3)?.component as? SliderAPI
                c.expect(marSliderSkel != null, "Marines Slider(3) mounted after Fill Skeleton ($availSkel berths)")
                if (marSliderSkel != null) {
                    c.near(
                        marSliderSkel.rangeMax,
                        availSkel.toFloat(),
                        0.5f,
                        "Crew 'Fill Skeleton' immediately updates Marines Slider(3) rangeMax to $availSkel"
                    )
                    c.eq(
                        marSliderSkel.value?.text,
                        "0 / ${formatInt(availSkel)}",
                        "Crew 'Fill Skeleton' immediately updates Marines label to '0 / ${formatInt(availSkel)}'"
                    )
                }
            } else {
                c.eq(UiDriver.findSliders().size, 4, "Crew 'Fill Skeleton' with 0 free berths switches Marines to ProgressBar")
                c.expect(UiDriver.hasText("0 / 0"), "Marines ProgressBar shows '0 / 0'")
            }

            // Verify 'Fill Max' immediately updates Marines available berths.
            UiDriver.clickButton("Fill Max", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val cargo = fleet.cargo
            val totals = PlayerActions.getCrewTotals(fleet)
            val maxPers = cargo.maxPersonnel.roundToInt()
            val availMax = (maxPers - cargo.crew).coerceAtLeast(0)
            c.eq(cargo.crew, totals.maxRequired, "Crew 'Fill Max' updates crew to full complement")
            if (availMax > 0) {
                val marSliderMax = UiDriver.findSlider(3)?.component as? SliderAPI
                c.expect(marSliderMax != null, "Marines Slider(3) mounted after Fill Max ($availMax berths)")
                if (marSliderMax != null) {
                    c.near(
                        marSliderMax.rangeMax,
                        availMax.toFloat(),
                        0.5f,
                        "Crew 'Fill Max' immediately updates Marines Slider(3) rangeMax to $availMax"
                    )
                    c.eq(
                        marSliderMax.value?.text,
                        "0 / ${formatInt(availMax)}",
                        "Crew 'Fill Max' immediately updates Marines label to '0 / ${formatInt(availMax)}'"
                    )
                }
            } else {
                c.eq(UiDriver.findSliders().size, 4, "Crew 'Fill Max' filling 100% berths switches Marines to read-only ProgressBar")
                c.expect(UiDriver.hasText("0 / 0"), "Marines read-only ProgressBar displays '0 / 0' after Fill Max fills berths")
            }

            // Leave ample free personnel berths for Marines Fill Berths and Slider(3) checks next.
            val targetLowCrew = maxOf(0, minOf(totals.minRequired, maxPers - 20))
            UiDriver.submitNumberField("Crew", targetLowCrew.toString())
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val availableMarineBerths = (cargo.maxPersonnel.roundToInt() - cargo.crew).coerceAtLeast(0)
            c.eq(cargo.marines, 0, "setup: marines at 0 before Fill Berths")
            c.expect(
                cargo.freeCrewSpace > 0 && availableMarineBerths == cargo.freeCrewSpace,
                "setup: free personnel berths > 0 for Fill Berths ($availableMarineBerths)"
            )
            c.put("player_expected_fill_berths", cargo.freeCrewSpace)
            UiDriver.clickButton("Fill Berths", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val expectedFill = (c.get("player_expected_fill_berths") as Number).toInt()
            c.eq(cargo.marines, expectedFill, "Marines 'Fill Berths' fills all free personnel berths")

            val availableMarineBerths = (cargo.maxPersonnel.roundToInt() - cargo.crew).coerceAtLeast(0)
            val halfAvailable = maxOf(1, availableMarineBerths / 2)
            val marTarget = if (halfAvailable != cargo.marines) halfAvailable else maxOf(1, cargo.marines - 1)
            c.put("player_marines_slider_target", marTarget)
            c.put("player_marines_available_berths", availableMarineBerths)
            UiDriver.setSlider(3, marTarget.toFloat())
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val marTarget = (c.get("player_marines_slider_target") as Number).toInt()
            val availableMarineBerths = (c.get("player_marines_available_berths") as Number).toInt()
            val marSlider = UiDriver.findSlider(3)?.component as? SliderAPI
            c.eq(cargo.marines, marTarget, "Marines Slider(3) drag sets marine count to $marTarget")
            c.expect(
                UiDriver.hasText("${formatInt(marTarget)} / ${formatInt(availableMarineBerths)}"),
                "Marines Slider live labelFormat displays '${formatInt(marTarget)} / ${formatInt(availableMarineBerths)}'"
            )
            if (marSlider != null) {
                c.near(
                    marSlider.rangeMax,
                    availableMarineBerths.toFloat(),
                    0.5f,
                    "Marines Slider(3) rangeMax matches available marine berths ($availableMarineBerths)"
                )
            }

            UiDriver.stepNumberField("Marines", positive = true)
            c.frames(3)
        }
        steps += Step { c ->
            val marTarget = (c.get("player_marines_slider_target") as Number).toInt()
            c.eq(Global.getSector().playerFleet.cargo.marines, marTarget + 10, "Marines NumberField '+' steps by +10")

            UiDriver.stepNumberField("Marines", positive = false)
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val marTarget = (c.get("player_marines_slider_target") as Number).toInt()
            c.eq(cargo.marines, marTarget, "Marines NumberField '-' steps back by -10")

            val overfill = cargo.maxPersonnel.roundToInt() + 100
            c.put("player_marines_overfill", overfill)
            UiDriver.submitNumberField("Marines", overfill.toString())
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val overfill = (c.get("player_marines_overfill") as Number).toInt()
            val marSlider = UiDriver.findSlider(3)?.component as? SliderAPI
            c.eq(cargo.marines, overfill, "Marines NumberField allows overfill above personnel berths ($overfill)")
            c.expect(
                marSlider != null && marSlider.rangeMax >= overfill.toFloat() - 0.5f,
                "Marines overfill extends Slider(3) valueRange to >= $overfill"
            )

            // Verify Marine XP Slider mounted & enabled once marines > 0.
            c.expect(UiDriver.isSliderEnabled("Marine XP"), "Marine XP slider mounts and enables once marines > 0")
            c.expect(UiDriver.isButtonEnabled("Max Elite", exact = true), "Max Elite button enables once marines > 0")
            c.expect(!UiDriver.hasText("No marines in cargo"), "'No marines in cargo' disappears once marines > 0")

            UiDriver.setSlider("Marine XP", 0.5f)
            c.frames(3)
        }
        steps += Step { c ->
            val trackerData = PlayerFleetPersonnelTracker.getInstance().marineData
            val actualPct = if (trackerData.num > 0f) (trackerData.xp / trackerData.num) * 100f else 0f
            c.near(actualPct, 50f, 1.5f, "driving Marine XP Slider to 0.5 updates PlayerFleetPersonnelTracker XP to 50%")
            c.expect(UiDriver.hasText("Marine XP: 50%"), "Marine XP Slider formats label as 'Marine XP: 50%'")

            UiDriver.clickButton("Max Elite", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val status = PlayerActions.getMarineStatus()
            c.expect(status.isElite, "Max Elite sets marine rank to Elite")
            c.near(status.xpPercent, 100f, 0.5f, "Max Elite sets marine XP to 100%")
            c.expect(UiDriver.hasText("Elite (100%)"), "UI renders 'Elite (100%)' after clicking Max Elite")

            UiDriver.submitNumberField("Marines", "0")
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            c.eq(cargo.marines, 0, "Marines submitNumberField '0' clears marines back to 0")
            c.expect(
                UiDriver.findSlider("Marine XP") == null,
                "Marine XP adjustable Slider unmounts back to read-only ProgressBar when marines drop to 0"
            )
            c.expect(UiDriver.hasText("Marine XP: 0%"), "Marine XP read-only ProgressBar displays 'Marine XP: 0%' when marines drop to 0")
            c.expect(!UiDriver.isButtonEnabled("Max Elite", exact = true), "Max Elite disables again when marines drop to 0")
            c.expect(UiDriver.hasText("No marines in cargo"), "'No marines in cargo' reappears when marines drop to 0")

            // =================================================================
            // 6B. Symmetric Marines -> Crew Berth Coupling + Uncapped Fill Skeleton
            // =================================================================
            UiDriver.submitNumberField("Crew", "0")
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val cargo = fleet.cargo
            val totals = PlayerActions.getCrewTotals(fleet)
            c.eq(cargo.crew, 0, "setup 6B: crew cleared to 0")
            c.eq(cargo.marines, 0, "setup 6B: marines at 0")
            val baselineCrewCap = if (totals.maxRequired > 0) {
                minOf(totals.maxRequired, totals.maxBerths)
            } else {
                totals.maxBerths
            }
            c.expect(
                baselineCrewCap >= 10 && totals.maxBerths >= 20,
                "setup 6B: fleet has valid baselineCrewCap ($baselineCrewCap) and maxBerths (${totals.maxBerths})"
            )

            // Drag Marines Slider(3) to occupy partial berths so availableCrewBerths drops below baselineCrewCap.
            val targetFreeForCrew = maxOf(1, baselineCrewCap / 2)
            val partialMarines = (totals.maxBerths - targetFreeForCrew).coerceIn(1, totals.maxBerths - 1)
            c.put("player_6b_baseline_crew_cap", baselineCrewCap)
            c.put("player_6b_partial_marines", partialMarines)
            UiDriver.setSlider(3, partialMarines.toFloat())
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val cargo = fleet.cargo
            val totals = PlayerActions.getCrewTotals(fleet)
            val baselineCrewCap = (c.get("player_6b_baseline_crew_cap") as Number).toInt()
            val partialMarines = (c.get("player_6b_partial_marines") as Number).toInt()
            val freeForCrew = (totals.maxBerths - partialMarines).coerceAtLeast(0)
            val expectedCrewCap = if (totals.maxRequired > 0) minOf(totals.maxRequired, freeForCrew) else freeForCrew

            c.eq(cargo.marines, partialMarines, "Marines Slider(3) drag sets partial marines ($partialMarines)")
            c.expect(
                expectedCrewCap in 1 until baselineCrewCap,
                "setup 6B: partial marines lowered availableCrewBerths ($baselineCrewCap -> $expectedCrewCap)"
            )
            c.put("player_6b_expected_crew_cap", expectedCrewCap)

            val crewSlider = UiDriver.findSlider(2)?.component as? SliderAPI
            c.expect(crewSlider != null, "Crew Slider(2) remains mounted with $expectedCrewCap available crew berths")
            if (crewSlider != null) {
                c.near(
                    crewSlider.rangeMax,
                    expectedCrewCap.toFloat(),
                    0.5f,
                    "dragging Marines Slider(3) immediately lowers Crew Slider(2) rangeMax ($baselineCrewCap -> $expectedCrewCap)"
                )
                c.eq(
                    crewSlider.value?.text,
                    "0 / ${formatInt(expectedCrewCap)} (Min ${formatInt(totals.minRequired)})",
                    "Crew Slider(2) label immediately updates to '0 / ${formatInt(expectedCrewCap)} (Min ${formatInt(totals.minRequired)})'"
                )
            }

            // Fill Max while Marines occupy partial berths must cap at availableCrewBerths (never overfill past Marines).
            UiDriver.clickButton("Fill Max", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val expectedCrewCap = (c.get("player_6b_expected_crew_cap") as Number).toInt()
            c.eq(cargo.crew, expectedCrewCap, "Crew 'Fill Max' respects marines and caps at availableCrewBerths ($expectedCrewCap)")
            c.expect(!UiDriver.isStatusError(), "Crew 'Fill Max' up to availableCrewBerths succeeds cleanly")

            // Overfill Crew above availableCrewBerths, then verify Fill Max never deletes excess crew.
            val excessAboveCap = expectedCrewCap + 50
            c.put("player_6b_excess_crew", excessAboveCap)
            UiDriver.submitNumberField("Crew", excessAboveCap.toString())
            c.frames(3)
        }
        steps += Step { c ->
            val excessAboveCap = (c.get("player_6b_excess_crew") as Number).toInt()
            c.eq(Global.getSector().playerFleet.cargo.crew, excessAboveCap, "setup 6B: Crew overfilled above availableCrewBerths ($excessAboveCap)")
            UiDriver.clickButton("Fill Max", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val excessAboveCap = (c.get("player_6b_excess_crew") as Number).toInt()
            c.eq(
                Global.getSector().playerFleet.cargo.crew,
                excessAboveCap,
                "Crew 'Fill Max' never deletes excess crew when Crew is already above availableCrewBerths"
            )

            // Clear Crew to 0, then fill 100% of personnel berths with Marines.
            UiDriver.submitNumberField("Crew", "0")
            c.frames(3)
        }
        steps += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            val maxPers = cargo.maxPersonnel.roundToInt()
            c.eq(cargo.crew, 0, "setup 6B: Crew cleared to 0 before filling 100% berths with Marines")
            UiDriver.submitNumberField("Marines", maxPers.toString())
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val cargo = fleet.cargo
            val totals = PlayerActions.getCrewTotals(fleet)
            val maxPers = cargo.maxPersonnel.roundToInt()
            c.eq(cargo.crew, 0, "setup 6B: Crew at 0 while Marines fill 100% berths")
            c.eq(cargo.marines, maxPers, "setup 6B: Marines fill 100% personnel berths ($maxPers)")
            c.eq(cargo.freeCrewSpace, 0, "setup 6B: 0 free personnel berths")
            c.eq(
                UiDriver.findSliders().size,
                5,
                "Marines at 100% berths with 0 crew switches Crew to read-only ProgressBar (5 sliders: Supplies, Fuel, Marines, Marine XP, Level)"
            )
            c.expect(
                UiDriver.findSlider("(Min ") == null,
                "Crew adjustable Slider is absent when 0 crew and 0 available crew berths"
            )
            c.expect(
                UiDriver.hasText("0 / 0 (Min ${formatInt(totals.minRequired)})"),
                "Crew read-only ProgressBar displays '0 / 0 (Min ${formatInt(totals.minRequired)})'"
            )
            c.expect(
                UiDriver.isNumberFieldStepEnabled("Crew", positive = true),
                "Crew NumberField '+' remains enabled while Marines fill 100% berths"
            )
            c.expect(
                UiDriver.isButtonEnabled("Fill Skeleton", exact = true),
                "Crew 'Fill Skeleton' remains enabled while Marines fill 100% berths"
            )

            // Click Fill Skeleton while Marines fill 100% berths: must remain uncapped!
            UiDriver.clickButton("Fill Skeleton", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val cargo = fleet.cargo
            val totals = PlayerActions.getCrewTotals(fleet)
            c.eq(
                cargo.crew,
                totals.minRequired,
                "Crew 'Fill Skeleton' remains uncapped and fills to skeleton minimum (${totals.minRequired}) even when Marines fill 100% berths"
            )
            c.expect(!UiDriver.isStatusError(), "uncapped Crew 'Fill Skeleton' succeeds cleanly")
            c.eq(UiDriver.findSliders().size, 6, "uncapped Fill Skeleton remounts Crew Slider(2) cleanly (6 sliders total)")
            val crewSliderSkel = UiDriver.findSlider(2)?.component as? SliderAPI
            c.expect(crewSliderSkel != null, "Crew Slider(2) is mounted after uncapped Fill Skeleton")
            if (crewSliderSkel != null) {
                c.near(
                    crewSliderSkel.rangeMax,
                    totals.minRequired.toFloat(),
                    0.5f,
                    "uncapped Fill Skeleton extends Crew Slider(2) rangeMax to ${totals.minRequired}"
                )
                c.eq(
                    crewSliderSkel.value?.text,
                    "${formatInt(totals.minRequired)} / 0 (Min ${formatInt(totals.minRequired)})",
                    "Crew Slider(2) displays '${formatInt(totals.minRequired)} / 0 (Min ${formatInt(totals.minRequired)})'"
                )
            }

            // Clear Marines back to 0 so Crew cap restores cleanly before Section 7.
            UiDriver.submitNumberField("Marines", "0")
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val totals = PlayerActions.getCrewTotals(fleet)
            c.eq(fleet.cargo.marines, 0, "cleanup 6B: marines cleared back to 0")
            val crewSliderRestored = UiDriver.findSlider(2)?.component as? SliderAPI
            if (crewSliderRestored != null) {
                c.near(
                    crewSliderRestored.rangeMax,
                    totals.maxRequired.toFloat(),
                    0.5f,
                    "clearing marines immediately restores Crew Slider(2) rangeMax to ${totals.maxRequired}"
                )
            }
            UiDriver.clickButton("Fill Max", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val fleet = Global.getSector().playerFleet
            val totals = PlayerActions.getCrewTotals(fleet)
            c.eq(fleet.cargo.crew, totals.maxRequired, "cleanup 6B: Crew 'Fill Max' restores full ship complement (${totals.maxRequired}) with 0 marines")
        }

        // =====================================================================
        // 7. Experience & Level: Draggable Level Slider (Up & Down) + XP NumberField + [+1 Level] + [Max Level]
        // =====================================================================
        steps += Step { c ->
            val stats = Global.getSector().playerStats
            if (stats.level != 1) {
                UiDriver.setSlider("Level", 1f)
                c.frames(3)
            }
        }
        steps += Step { c ->
            val stats = Global.getSector().playerStats
            val maxLevel = Global.getSettings().levelupPlugin.maxLevel
            c.eq(stats.level, 1, "setup: commander starts at Lv. 1 before Level Slider test")
            c.expect(maxLevel >= 5, "setup: maxLevel >= 5 ($maxLevel)")

            // Level UP via draggable Level Slider to Lv. 5
            UiDriver.setSlider("Level", 5f)
            c.frames(3)
        }
        steps += Step { c ->
            val stats = Global.getSector().playerStats
            val plugin = Global.getSettings().levelupPlugin
            val maxLevel = plugin.maxLevel
            c.eq(stats.level, 5, "Level Slider drag up sets commander to Lv. 5")
            c.expect(stats.getXP() >= plugin.getXPForLevel(5), "Level Slider drag up grants Lv. 5 XP")
            c.expect(UiDriver.hasText("Level 5 / $maxLevel"), "Level Slider live label displays 'Level 5 / $maxLevel'")

            // Level DOWN via draggable Level Slider to Lv. 3
            UiDriver.setSlider("Level", 3f)
            c.frames(3)
        }
        steps += Step { c ->
            val stats = Global.getSector().playerStats
            val plugin = Global.getSettings().levelupPlugin
            val maxLevel = plugin.maxLevel
            c.eq(stats.level, 3, "Level Slider drag down sets commander to Lv. 3")
            c.eq(stats.getXP(), plugin.getXPForLevel(3), "Level Slider drag down reconciles XP cleanly to Lv. 3 floor")
            c.expect(UiDriver.hasText("Level 3 / $maxLevel"), "Level Slider live label displays 'Level 3 / $maxLevel'")

            UiDriver.clickButton("+1 Level", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val stats = Global.getSector().playerStats
            val plugin = Global.getSettings().levelupPlugin
            c.eq(stats.level, 4, "+1 Level button advances commander from Lv. 3 to Lv. 4")
            c.expect(stats.getXP() >= plugin.getXPForLevel(4), "+1 Level grants XP for Lv. 4")

            c.put("player_xp_before_step", stats.getXP())
            UiDriver.stepNumberField("XP", positive = true)
            c.frames(3)
        }
        steps += Step { c ->
            val stats = Global.getSector().playerStats
            val beforeStep = (c.get("player_xp_before_step") as Number).toLong()
            c.eq(stats.getXP(), beforeStep + 10_000L, "XP NumberField '+' steps by +10,000 XP")

            UiDriver.stepNumberField("XP", positive = false)
            c.frames(3)
        }
        steps += Step { c ->
            val stats = Global.getSector().playerStats
            val beforeStep = (c.get("player_xp_before_step") as Number).toLong()
            c.eq(stats.getXP(), beforeStep, "XP NumberField '-' steps back by -10,000 XP cleanly")

            UiDriver.submitNumberField("XP", "+25k")
            c.frames(3)
        }
        steps += Step { c ->
            val stats = Global.getSector().playerStats
            val beforeStep = (c.get("player_xp_before_step") as Number).toLong()
            c.eq(stats.getXP(), beforeStep + 25_000L, "XP relative submitNumberField '+25k' adds 25,000 XP")

            UiDriver.submitNumberField("XP", "-15k")
            c.frames(3)
        }
        steps += Step { c ->
            val stats = Global.getSector().playerStats
            val beforeStep = (c.get("player_xp_before_step") as Number).toLong()
            c.eq(stats.getXP(), beforeStep + 10_000L, "XP relative submitNumberField '-15k' subtracts 15,000 XP safely")
            c.expect(!UiDriver.isStatusError(), "XP relative negative submit succeeds without error")

            UiDriver.submitNumberField("XP", "50k")
            c.frames(3)
        }
        steps += Step { c ->
            val stats = Global.getSector().playerStats
            c.eq(stats.getXP(), 50_000L, "XP submitNumberField '50k' sets exact 50,000 XP")
            c.expect(UiDriver.isButtonEnabled("Max Level", exact = true), "setup: Max Level enabled below max level")

            UiDriver.clickButton("Max Level", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val stats = Global.getSector().playerStats
            val maxLevel = Global.getSettings().levelupPlugin.maxLevel
            c.eq(stats.level, maxLevel, "Max Level button reaches LevelupPlugin.maxLevel ($maxLevel)")
            c.expect(!UiDriver.isButtonEnabled("+1 Level", exact = true), "+1 Level disables at max level")
            c.expect(!UiDriver.isButtonEnabled("Max Level", exact = true), "Max Level disables at max level")
            c.expect(UiDriver.hasText("Level $maxLevel / $maxLevel"), "Level Slider reflects max level '$maxLevel / $maxLevel'")
        }

        // =====================================================================
        // 8. Skill & Story Points: NumberFields (-/+/wheel/Enter) + [Normal] + [Set 0]
        // =====================================================================
        steps += Step { c ->
            // Clear any non-permanent player skills so Normal reset with 0 learned skills is deterministic.
            val stats = Global.getSector().playerPerson.stats
            val settings = Global.getSettings()
            for (id in settings.sortedSkillIds) {
                val spec = settings.getSkillSpec(id) ?: continue
                if (!spec.isAptitudeEffect && !spec.isPermanent && stats.getSkillLevel(id) > 0f) {
                    stats.setSkillLevel(id, 0f)
                }
            }
            stats.refreshCharacterStatsEffects(true)
            CommandDeckState.bumpRevision()
            c.frames(3)
        }
        steps += Step { c ->
            val stats = Global.getSector().playerStats
            if (stats.points <= 0) {
                UiDriver.stepNumberField("Skill Points", positive = true)
                c.frames(3)
            }
        }
        steps += Step { c ->
            val stats = Global.getSector().playerStats
            c.expect(stats.points > 0, "setup: commander has > 0 skill points before Set 0")
            UiDriver.clickButton("Set 0", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val stats = Global.getSector().playerStats
            c.eq(stats.points, 0, "Skill Points 'Set 0' clears unspent skill points to 0")
            c.expect(!UiDriver.isNumberFieldStepEnabled("Skill Points", positive = false), "Skill Points '-' disables at 0")

            UiDriver.stepNumberField("Skill Points", positive = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(Global.getSector().playerStats.points, 1, "Skill Points NumberField '+' steps by +1")
            UiDriver.scrollNumberField("Skill Points", notches = 1, shift = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(Global.getSector().playerStats.points, 6, "Skill Points NumberField Shift+wheel up steps by +5")
            UiDriver.stepNumberField("Skill Points", positive = false)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(Global.getSector().playerStats.points, 5, "Skill Points NumberField '-' steps by -1")
            UiDriver.submitNumberField("Skill Points", "+10")
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(Global.getSector().playerStats.points, 15, "Skill Points relative submitNumberField '+10' adds 10")
            UiDriver.submitNumberField("Skill Points", "0")
            c.frames(3)
        }
        steps += Step { c ->
            val stats = Global.getSector().playerStats
            val expectedNormal = expectedEarnedSkillPointsForLevel(stats.level)
            c.eq(stats.points, 0, "Skill Points submitNumberField '0' sets 0")
            c.eq(OfficerActions.getPlayerRespecPreview().skillCount, 0, "setup: 0 learned skills before Normal reset")
            c.expect(expectedNormal > 0, "setup: expected level skill points > 0 ($expectedNormal)")
            c.put("player_expected_normal_sp", expectedNormal)

            UiDriver.clickButton("Normal", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val stats = Global.getSector().playerStats
            val expectedNormal = (c.get("player_expected_normal_sp") as Number).toInt()
            c.eq(stats.points, expectedNormal, "Skill Points 'Normal' resets to full level points ($expectedNormal) with 0 skills")
            c.expect(!UiDriver.isStatusError(), "Skill Points 'Normal' succeeds cleanly")

            UiDriver.clickButton("Set 0", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(Global.getSector().playerStats.points, 0, "Skill Points 'Set 0' resets back to 0")

            // Story Points NumberField
            UiDriver.submitNumberField("Story Points", "10")
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(Global.getSector().playerStats.storyPoints, 10, "Story Points submitNumberField '10' sets exact 10")
            UiDriver.stepNumberField("Story Points", positive = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(Global.getSector().playerStats.storyPoints, 11, "Story Points NumberField '+' steps by +1")
            UiDriver.stepNumberField("Story Points", positive = false)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(Global.getSector().playerStats.storyPoints, 10, "Story Points NumberField '-' steps by -1")
            UiDriver.scrollNumberField("Story Points", notches = 1, shift = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(Global.getSector().playerStats.storyPoints, 15, "Story Points NumberField Shift+wheel up steps by +5")
            UiDriver.scrollNumberField("Story Points", notches = -1, ctrl = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(Global.getSector().playerStats.storyPoints, 5, "Story Points NumberField Ctrl+wheel down steps by -10")
            UiDriver.submitNumberField("Story Points", "0")
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(Global.getSector().playerStats.storyPoints, 0, "Story Points submitNumberField '0' sets 0")
            c.expect(!UiDriver.isNumberFieldStepEnabled("Story Points", positive = false), "Story Points '-' disables at 0")

            UiDriver.submitNumberField("Story Points", "+5")
            c.frames(3)
        }
        steps += Step { c ->
            c.eq(Global.getSector().playerStats.storyPoints, 5, "Story Points relative submitNumberField '+5' sets 5")
        }

        // =====================================================================
        // 9. Commander Skills: Respec Player Skills + Normal (with learned skills) + 2-Column SkillIcon Grid
        // =====================================================================
        steps += Step { c ->
            c.eq(OfficerActions.getPlayerRespecPreview().skillCount, 0, "setup: player has 0 respec-eligible skills")
            c.eq(OfficerActions.getLearnedOfficerSkills(Global.getSector().playerPerson).size, 0, "setup: player has 0 learned non-aptitude skills")
            c.expect(!UiDriver.isButtonEnabled("Respec Player Skills", exact = true), "Respec Player Skills is disabled when 0 skills learned")
            c.expect(UiDriver.hasText("No skills learned"), "'No skills learned' indicator shows when 0 skills learned")
            c.eq(
                UiDriver.activeRoot().findAll { it.kind == "SkillIcon" && it.isShown }.size,
                0,
                "Commander Skills 2-column grid renders 0 SkillIcons when 0 skills learned"
            )

            // Learn 4 valid non-aptitude, non-permanent skills across ALL 4 aptitudes:
            // Combat (elite 2f) + Leadership (1f) + Technology (1f) + Industry (1f) to verify
            // non-combat commander skills render in the 2-column SkillIcon grid alongside combat skills.
            val settings = Global.getSettings()
            val candidateIds = settings.sortedSkillIds.filter { id ->
                val spec = settings.getSkillSpec(id) ?: return@filter false
                !spec.isAptitudeEffect &&
                    !spec.isPermanent &&
                    !spec.hasTag(Skills.TAG_DEPRECATED) &&
                    !spec.hasTag(Skills.TAG_NPC_ONLY) &&
                    !spec.hasTag(Skills.TAG_AI_CORE_ONLY)
            }
            c.expect(candidateIds.size >= 4, "setup: at least 4 respec-eligible player skills exist")

            val combatEliteId = if (Skills.HELMSMANSHIP in candidateIds) {
                Skills.HELMSMANSHIP
            } else {
                candidateIds.first { settings.getSkillSpec(it)?.isCombatOfficerSkill == true }
            }
            val leadershipId = if (Skills.TACTICAL_DRILLS in candidateIds) {
                Skills.TACTICAL_DRILLS
            } else {
                candidateIds.first { it != combatEliteId && settings.getSkillSpec(it)?.isCombatOfficerSkill != true }
            }
            val techId = if (Skills.NAVIGATION in candidateIds && Skills.NAVIGATION != leadershipId) {
                Skills.NAVIGATION
            } else {
                candidateIds.first {
                    it != combatEliteId && it != leadershipId && settings.getSkillSpec(it)?.isCombatOfficerSkill != true
                }
            }
            val industryId = if (Skills.BULK_TRANSPORT in candidateIds && Skills.BULK_TRANSPORT != leadershipId && Skills.BULK_TRANSPORT != techId) {
                Skills.BULK_TRANSPORT
            } else {
                candidateIds.first { it != combatEliteId && it != leadershipId && it != techId }
            }

            c.expect(
                settings.getSkillSpec(leadershipId)?.isCombatOfficerSkill != true,
                "setup: leadership test skill '$leadershipId' is a non-combat commander skill"
            )
            c.expect(
                settings.getSkillSpec(techId)?.isCombatOfficerSkill != true,
                "setup: technology test skill '$techId' is a non-combat commander skill"
            )
            c.expect(
                settings.getSkillSpec(industryId)?.isCombatOfficerSkill != true,
                "setup: industry test skill '$industryId' is a non-combat commander skill"
            )

            c.put("player_respec_combat_elite", combatEliteId)
            c.put("player_respec_leadership", leadershipId)
            c.put("player_respec_tech", techId)
            c.put("player_respec_industry", industryId)

            val stats = Global.getSector().playerPerson.stats
            stats.setSkillLevel(combatEliteId, 2f)
            stats.setSkillLevel(leadershipId, 1f)
            stats.setSkillLevel(techId, 1f)
            stats.setSkillLevel(industryId, 1f)
            stats.refreshCharacterStatsEffects(true)
            CommandDeckState.bumpRevision()
            c.frames(3)
        }
        steps += Step { c ->
            val stats = Global.getSector().playerPerson.stats
            val settings = Global.getSettings()
            val skillIds = listOf(
                c.get("player_respec_combat_elite") as String,
                c.get("player_respec_leadership") as String,
                c.get("player_respec_tech") as String,
                c.get("player_respec_industry") as String
            )

            c.expect(UiDriver.isButtonEnabled("Respec Player Skills", exact = true), "Respec Player Skills enables after learning skills")
            c.expect(!UiDriver.hasText("No skills learned"), "'No skills learned' disappears once skills are learned")
            c.expect(UiDriver.hasText("4 skill(s), 1 elite"), "Commander Skills displays exact preview '4 skill(s), 1 elite'")

            val shownIcons = UiDriver.activeRoot().findAll { it.kind == "SkillIcon" && it.isShown }
            c.eq(
                shownIcons.size,
                4,
                "Commander Skills 2-column grid renders all 4 SkillIcons (Combat + Leadership + Technology + Industry)"
            )
            for (skillId in skillIds) {
                val specName = settings.getSkillSpec(skillId)?.name ?: skillId
                c.expect(
                    shownIcons.any { it.key == skillId },
                    "Commander Skills grid mounts visible SkillIcon keyed '$skillId'"
                )
                c.expect(
                    UiDriver.hasText(specName),
                    "Commander Skills grid displays skill name '$specName'"
                )
            }

            // Verify Skill Points 'Normal' deducts all 4 learned non-permanent skills cleanly.
            val expectedNormalAfterLearn = (expectedEarnedSkillPointsForLevel(stats.level) - 4).coerceAtLeast(0)
            c.eq(stats.points, 0, "setup: unspent skill points at 0 before Normal reset with 4 learned skills")
            c.put("player_expected_normal_after_learn", expectedNormalAfterLearn)
            UiDriver.clickButton("Normal", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val stats = Global.getSector().playerPerson.stats
            val expectedAfterLearn = (c.get("player_expected_normal_after_learn") as Number).toInt()
            c.eq(
                stats.points,
                expectedAfterLearn,
                "Skill Points 'Normal' resets to expectedLevelPoints - 4 learned skills ($expectedAfterLearn)"
            )
            c.expect(!UiDriver.isStatusError(), "Skill Points 'Normal' succeeds after learning 4 skills")

            c.put("player_respec_sp_before", stats.points)
            c.put("player_respec_story_before", stats.storyPoints)

            UiDriver.clickButton("Respec Player Skills", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "clicking Respec Player Skills opens confirmation Dialog")
            c.expect(UiDriver.hasText("4 skill point(s)"), "Respec confirm dialog shows 4 skill point(s) refund")
            c.expect(UiDriver.hasText("1 story point(s)"), "Respec confirm dialog shows 1 story point(s) refund")

            // Test Cancel first: all 4 skills and points must remain untouched.
            UiDriver.cancelDialog("Cancel")
            c.frames(3)
        }
        steps += Step { c ->
            val stats = Global.getSector().playerPerson.stats
            val combatEliteId = c.get("player_respec_combat_elite") as String
            val leadershipId = c.get("player_respec_leadership") as String
            val techId = c.get("player_respec_tech") as String
            val industryId = c.get("player_respec_industry") as String
            val spBefore = (c.get("player_respec_sp_before") as Number).toInt()
            val storyBefore = (c.get("player_respec_story_before") as Number).toInt()

            c.expect(!UiDriver.hasVisibleDialog(), "Cancel closes Respec Player Skills confirm dialog")
            c.near(stats.getSkillLevel(combatEliteId), 2f, 0.01f, "Cancel preserves elite combat skill")
            c.near(stats.getSkillLevel(leadershipId), 1f, 0.01f, "Cancel preserves leadership skill")
            c.near(stats.getSkillLevel(techId), 1f, 0.01f, "Cancel preserves technology skill")
            c.near(stats.getSkillLevel(industryId), 1f, 0.01f, "Cancel preserves industry skill")
            c.eq(stats.points, spBefore, "Cancel does not refund skill points")
            c.eq(stats.storyPoints, storyBefore, "Cancel does not refund story points")

            UiDriver.clickButton("Respec Player Skills", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "re-clicking Respec Player Skills opens confirm dialog")
            UiDriver.confirmDialog("Respec")
            c.frames(3)
        }
        steps += Step { c ->
            val stats = Global.getSector().playerPerson.stats
            val settings = Global.getSettings()
            val combatEliteId = c.get("player_respec_combat_elite") as String
            val leadershipId = c.get("player_respec_leadership") as String
            val techId = c.get("player_respec_tech") as String
            val industryId = c.get("player_respec_industry") as String
            val spBefore = (c.get("player_respec_sp_before") as Number).toInt()
            val storyBefore = (c.get("player_respec_story_before") as Number).toInt()

            c.expect(!UiDriver.hasVisibleDialog(), "Confirm closes Respec Player Skills confirm dialog")
            c.near(stats.getSkillLevel(combatEliteId), 0f, 0.01f, "Confirm Respec clears elite combat skill")
            c.near(stats.getSkillLevel(leadershipId), 0f, 0.01f, "Confirm Respec clears leadership skill")
            c.near(stats.getSkillLevel(techId), 0f, 0.01f, "Confirm Respec clears technology skill")
            c.near(stats.getSkillLevel(industryId), 0f, 0.01f, "Confirm Respec clears industry skill")
            c.eq(stats.points, spBefore + 4, "Confirm Respec refunds exact 4 Skill Points")
            c.eq(stats.storyPoints, storyBefore + 1, "Confirm Respec refunds exact 1 Story Point for elite skill")
            c.expect(!UiDriver.isButtonEnabled("Respec Player Skills", exact = true), "Respec Player Skills disables again after respec")
            c.expect(UiDriver.hasText("No skills learned"), "'No skills learned' reappears after respec")
            c.eq(
                UiDriver.activeRoot().findAll { it.kind == "SkillIcon" && it.isShown }.size,
                0,
                "Commander Skills 2-column grid unmounts all SkillIcons cleanly after respec"
            )
            for (id in listOf(combatEliteId, leadershipId, techId, industryId)) {
                val specName = settings.getSkillSpec(id)?.name ?: id
                c.expect(!UiDriver.hasText(specName), "skill name '$specName' unmounts cleanly after respec")
            }
        }

        // =====================================================================
        // 10. Commander Portrait Picker Modal (Click Portrait -> Filter Chips -> Pick -> c.reload() -> Restore)
        // =====================================================================
        steps += Step { c ->
            val origPortrait = Global.getSector().playerPerson.portraitSprite
            c.expect(!origPortrait.isNullOrBlank(), "setup: commander has an initial portrait sprite")
            c.put("player_orig_portrait", origPortrait)

            val portraitBox = UiDriver.activeRoot().find {
                it.kind == "Box" && it.isShown && it.width in 62f..66f && it.height in 62f..66f
            }
            c.expect(portraitBox != null, "Commander Profile renders clickable 64x64 portrait box")
            UiDriver.dispatchClick(portraitBox!!)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "clicking Commander portrait opens Portrait Picker modal dialog")
            c.expect(
                UiDriver.hasText("Select Commander Portrait"),
                "Portrait Picker modal displays 'Select Commander Portrait' heading"
            )
            c.expect(UiDriver.isChecked("Standard", exact = true), "Commander Portrait Picker defaults to 'Standard' pool")
            c.expect(UiDriver.isChecked("All", exact = true), "Commander Portrait Picker defaults to 'All' genders")
            c.expect(UiDriver.hasText("portraits"), "Portrait Picker displays live portrait count")

            UiDriver.clickChip("Male", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Male", exact = true), "Portrait Picker 'Male' gender chip selects cleanly")
            UiDriver.clickChip("Female", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("Female", exact = true), "Portrait Picker 'Female' gender chip selects cleanly")
            UiDriver.clickChip("All Factions", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            c.expect(UiDriver.isChecked("All Factions", exact = true), "Portrait Picker 'All Factions' pool chip selects cleanly")
            UiDriver.clickChip("All", exact = true)
            c.frames(3)
        }
        steps += Step { c ->
            val origPortrait = c.get("player_orig_portrait") as String
            val dialog = UiDriver.activeDialogLayer()
            c.expect(dialog != null, "Portrait Picker modal remains open after switching filters")
            c.expect(UiDriver.isChecked("All", exact = true), "Portrait Picker 'All' gender chip selects cleanly")

            val tiles = dialog!!.findAll {
                it.kind == "Box" && it.isShown && it.width in 64f..68f && it.height in 64f..68f && it.key is String
            }
            c.expect(tiles.size >= 2, "Portrait Picker displays clickable portrait tiles (got ${tiles.size})")
            val targetTile = tiles.firstOrNull { (it.key as String) != origPortrait }
            c.expect(targetTile != null, "Portrait Picker has a portrait different from commander's current sprite")
            val pickedSprite = targetTile!!.key as String
            c.put("player_picked_portrait", pickedSprite)
            UiDriver.dispatchClick(targetTile, root = dialog)
            c.frames(3)
        }
        steps += Step { c ->
            val sector = Global.getSector()
            val origPortrait = c.get("player_orig_portrait") as String
            val pickedSprite = c.get("player_picked_portrait") as String
            val currentPortrait = sector.playerPerson.portraitSprite
            c.expect(!UiDriver.hasVisibleDialog(), "clicking a portrait tile closes Select Commander Portrait modal")
            c.eq(currentPortrait, pickedSprite, "picking a portrait updates sector.playerPerson.portraitSprite live")
            c.eq(
                sector.characterData.person.portraitSprite,
                pickedSprite,
                "picking a portrait keeps sector.characterData.person.portraitSprite in sync live"
            )
            c.expect(currentPortrait != origPortrait, "commander portrait changed from original sprite")
            c.expect(!UiDriver.isStatusError(), "commander portrait update reports clean non-error status")

            // Close menu before save + c.reload() round-trip so campaign.xml persists cleanly.
            UiDriver.closeMenu(c)
        }
        steps += Step { c ->
            c.expect(!UiDriver.isMenuOpen(), "setup: menu closed before Commander portrait c.reload() check")
            c.reload()
        }
        steps += Step { c ->
            val sector = Global.getSector()
            val origPortrait = c.get("player_orig_portrait") as String
            val pickedSprite = c.get("player_picked_portrait") as String
            c.eq(
                sector.playerPerson.portraitSprite,
                pickedSprite,
                "Commander portrait persists across save + c.reload() (proves characterData.setPortraitName stayed in sync)"
            )
            c.eq(
                sector.characterData.person.portraitSprite,
                pickedSprite,
                "characterData.person.portraitSprite persists across save + c.reload()"
            )
            c.expect(
                sector.playerPerson.portraitSprite != origPortrait,
                "Commander portrait did not revert to original sprite after c.reload()"
            )

            // Re-open menu cleanly after reload, verify portrait box mounts, then restore original portrait.
            UiDriver.openMenu(c)
        }
        steps += Step { c ->
            val origPortrait = c.get("player_orig_portrait") as String
            c.expect(UiDriver.isMenuOpen(), "Command Deck re-opens cleanly after Commander portrait c.reload()")
            val portraitBox = UiDriver.activeRoot().find {
                it.kind == "Box" && it.isShown && it.width in 62f..66f && it.height in 62f..66f
            }
            c.expect(portraitBox != null, "Commander Profile portrait box mounts cleanly after c.reload()")

            // Restore original commander portrait cleanly (syncing both characterData and playerPerson).
            PlayerActions.setPlayerPortrait(origPortrait)
            c.frames(3)
        }
        steps += Step { c ->
            val sector = Global.getSector()
            val origPortrait = c.get("player_orig_portrait") as String
            c.eq(
                sector.playerPerson.portraitSprite,
                origPortrait,
                "cleanup: sector.playerPerson.portraitSprite restored cleanly to original sprite"
            )
            c.eq(
                sector.characterData.person.portraitSprite,
                origPortrait,
                "cleanup: sector.characterData.person.portraitSprite restored cleanly to original sprite"
            )
            c.expect(!UiDriver.isStatusError(), "cleanup: restoring original commander portrait succeeds without error")

            UiDriver.closeMenu(c)
        }

        return steps
    }
}
