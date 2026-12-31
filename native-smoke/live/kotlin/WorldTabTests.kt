package livecheck

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.CampaignFleetAPI
import com.fs.starfarer.api.campaign.FleetAssignment
import com.fs.starfarer.api.campaign.StarSystemAPI
import com.fs.starfarer.api.campaign.rules.MemKeys
import com.fs.starfarer.api.campaign.rules.MemoryAPI
import com.fs.starfarer.api.impl.campaign.DebugFlags
import com.fs.starfarer.api.impl.campaign.fleets.FleetFactoryV3
import com.fs.starfarer.api.impl.campaign.fleets.FleetParamsV3
import com.fs.starfarer.api.impl.campaign.ids.Factions
import com.fs.starfarer.api.impl.campaign.ids.FleetTypes
import com.fs.starfarer.api.impl.campaign.rulecmd.CommandDeckDebugDialogs
import com.fs.starfarer.api.util.Misc
import org.starficz.commanddeck.actions.WorldActions
import org.starficz.commanddeck.scripts.PersistentCheatScripts
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.state.CommandDeckTab
import java.util.function.BooleanSupplier

/**
 * Group "world": Exhaustive live UI tests for Tab 8 (World, Cheats & Debug).
 *
 * Covers Persistent Campaign Cheats (Infinite Fuel, Infinite Supplies, Stealth/Hide Fleet,
 * Max Sensors/Reveal System) including live refund verification and XStream c.reload() persistence,
 * Developer & Debug Tools (Dev Mode, all 6 DebugFlags + Reset Standard Flags, Debug Rule Dialogs
 * and rules.csv coexistence with lw_console), Emergency Recovery (Force Dismiss Active Dialog),
 * and Fleet Elimination (Click-to-Destroy arm/disarm, station exclusion, Refresh List & Destroy).
 */
object WorldTabTests {
    private const val STAT_MOD_HIDE = "cmddeck_hide_fleet"
    private const val STAT_MOD_REVEAL = "cmddeck_reveal_sensors"

    private const val LABEL_INF_FUEL = "Infinite Fuel"
    private const val LABEL_INF_SUPPLIES = "Infinite Supplies"
    private const val LABEL_HIDE = "Stealth / Hide Fleet (0 Sensor Profile)"
    private const val LABEL_REVEAL = "Max Sensors / Reveal System (+999,999 Sensors)"
    private const val DISPOSABLE_FLEET_NAME = "QA Disposable Target"

    private data class DebugFlagCheck(
        val label: String,
        val getter: () -> Boolean
    )

    private val DEBUG_FLAG_CHECKS = listOf(
        DebugFlagCheck("Colony Debug") { DebugFlags.COLONY_DEBUG },
        DebugFlagCheck("View Unexplored Maps") { DebugFlags.ALLOW_VIEW_UNEXPLORED_SYSTEM_MAP },
        DebugFlagCheck("Free Objectives") { DebugFlags.OBJECTIVES_DEBUG },
        DebugFlagCheck("All Bar Events") { DebugFlags.BAR_DEBUG },
        DebugFlagCheck("Slipstream Debug") { DebugFlags.SLIPSTREAM_DEBUG },
        DebugFlagCheck("Fast Raids") { DebugFlags.FAST_RAIDS }
    )

    private var baselineFuel: Float = 0f
    private var baselineSupplies: Float = 0f
    private var drainExecuted: Boolean = false
    private var fuelRightAfterDrain: Float = 0f
    private var suppliesRightAfterDrain: Float = 0f
    private var disposableFleet: CampaignFleetAPI? = null
    private var disposableFleetId: String = ""

    @JvmStatic
    fun steps(): List<Step> {
        val list = ArrayList<Step>()

        // ---------------------------------------------------------------------
        // 0. Order-independent setup & open World tab
        // ---------------------------------------------------------------------
        list += Step { c ->
            c.expect(
                !CommandDeckDebugDialogs.isEnabled,
                "CommandDeckDebugDialogs.isEnabled starts false at world group entry"
            )
            resetWorldTestState()
            val sector = Global.getSector()
            val player = sector.playerFleet

            // Ensure player is in a star system (not hyperspace) for entity dialog & station checks.
            if (player.isInHyperspace || player.containingLocation !is StarSystemAPI) {
                val sys = sector.starSystems.first()
                player.containingLocation?.removeEntity(player)
                sys.addEntity(player)
                sector.currentLocation = sys
                player.setLocation(1200f, 1200f)
            }

            // Ensure sufficient fuel and supplies (> 140 so Runner's < 100 auto-topup never interferes).
            val cargo = player.cargo
            if (cargo.fuel < 100f) cargo.addFuel(100f - cargo.fuel)
            if (cargo.supplies < 150f) cargo.addSupplies(150f - cargo.supplies)

            UiDriver.openMenu(c)
        }

        list += Step { c ->
            UiDriver.selectTab(CommandDeckTab.WORLD)
            c.frames(3)
        }

        // ---------------------------------------------------------------------
        // 1. Persistent Campaign Cheats: Toggle ON -> Live Effect -> c.reload() -> Toggle OFF
        // ---------------------------------------------------------------------
        list += Step { c ->
            val sector = Global.getSector()
            val stats = sector.playerFleet.stats
            c.expect(UiDriver.hasText("Campaign Cheats"), "World tab renders Campaign Cheats section")
            c.expect(UiDriver.hasText("Developer & Debug Tools"), "World tab renders Developer & Debug Tools section")
            c.expect(UiDriver.hasText("Emergency Recovery"), "World tab renders Emergency Recovery section")
            c.expect(UiDriver.hasText("Destroy NPC Fleets"), "World tab renders Destroy NPC Fleets section")

            // Assert clean initial state before toggling ON.
            c.expect(!UiDriver.isChecked(LABEL_INF_FUEL, exact = true), "Infinite Fuel starts unchecked")
            c.expect(!UiDriver.isChecked(LABEL_INF_SUPPLIES, exact = true), "Infinite Supplies starts unchecked")
            c.expect(!UiDriver.isChecked(LABEL_HIDE, exact = true), "Hide Fleet starts unchecked")
            c.expect(!UiDriver.isChecked(LABEL_REVEAL, exact = true), "Reveal System starts unchecked")
            c.expect(
                !sector.hasTransientScript(PersistentCheatScripts.InfiniteFuelScript::class.java),
                "InfiniteFuelScript absent initially"
            )
            c.expect(
                !sector.hasTransientScript(PersistentCheatScripts.InfiniteSuppliesScript::class.java),
                "InfiniteSuppliesScript absent initially"
            )
            c.eq(stats.sensorProfileMod.getMultBonus(STAT_MOD_HIDE), null, "Hide sensorProfileMod absent initially")
            c.eq(stats.sensorRangeMod.getFlatBonus(STAT_MOD_REVEAL), null, "Reveal sensorRangeMod absent initially")

            UiDriver.toggleCheckbox(LABEL_INF_FUEL, exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val sector = Global.getSector()
            c.expect(UiDriver.isChecked(LABEL_INF_FUEL, exact = true), "Infinite Fuel checkbox checks ON")
            c.eq(
                sector.persistentData[PersistentCheatScripts.KEY_INF_FUEL],
                true,
                "Infinite Fuel sets persistentData['cmddeck_inf_fuel'] == true"
            )
            c.expect(
                sector.transientScripts.any { it is PersistentCheatScripts.InfiniteFuelScript },
                "InfiniteFuelScript attached in sector.transientScripts"
            )

            UiDriver.toggleCheckbox(LABEL_INF_SUPPLIES, exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val sector = Global.getSector()
            c.expect(UiDriver.isChecked(LABEL_INF_SUPPLIES, exact = true), "Infinite Supplies checkbox checks ON")
            c.eq(
                sector.persistentData[PersistentCheatScripts.KEY_INF_SUPPLIES],
                true,
                "Infinite Supplies sets persistentData['cmddeck_inf_supplies'] == true"
            )
            c.expect(
                sector.transientScripts.any { it is PersistentCheatScripts.InfiniteSuppliesScript },
                "InfiniteSuppliesScript attached in sector.transientScripts"
            )

            UiDriver.toggleCheckbox(LABEL_HIDE, exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val sector = Global.getSector()
            val stats = sector.playerFleet.stats
            c.expect(UiDriver.isChecked(LABEL_HIDE, exact = true), "Stealth / Hide Fleet checkbox checks ON")
            c.eq(
                sector.persistentData[PersistentCheatScripts.KEY_HIDE],
                true,
                "Hide Fleet sets persistentData['cmddeck_hide'] == true"
            )
            val profileMod = stats.sensorProfileMod.getMultBonus(STAT_MOD_HIDE)
            val detectedMod = stats.detectedRangeMod.getMultBonus(STAT_MOD_HIDE)
            c.expect(profileMod != null, "Hide Fleet attaches sensorProfileMod mult bonus '$STAT_MOD_HIDE'")
            c.near(profileMod?.value ?: -1f, 0f, 0.001f, "Hide Fleet sensorProfileMod mult value == 0")
            c.expect(detectedMod != null, "Hide Fleet attaches detectedRangeMod mult bonus '$STAT_MOD_HIDE'")
            c.near(detectedMod?.value ?: -1f, 0f, 0.001f, "Hide Fleet detectedRangeMod mult value == 0")

            UiDriver.toggleCheckbox(LABEL_REVEAL, exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val sector = Global.getSector()
            val stats = sector.playerFleet.stats
            c.expect(UiDriver.isChecked(LABEL_REVEAL, exact = true), "Max Sensors / Reveal System checkbox checks ON")
            c.eq(
                sector.persistentData[PersistentCheatScripts.KEY_REVEAL],
                true,
                "Reveal System sets persistentData['cmddeck_reveal'] == true"
            )
            val rangeMod = stats.sensorRangeMod.getFlatBonus(STAT_MOD_REVEAL)
            val strengthMod = stats.sensorStrengthMod.getFlatBonus(STAT_MOD_REVEAL)
            c.expect(rangeMod != null, "Reveal System attaches sensorRangeMod flat bonus '$STAT_MOD_REVEAL'")
            c.near(rangeMod?.value ?: -1f, 999_999f, 1f, "Reveal System sensorRangeMod flat value == 999999")
            c.expect(strengthMod != null, "Reveal System attaches sensorStrengthMod flat bonus '$STAT_MOD_REVEAL'")
            c.near(strengthMod?.value ?: -1f, 999_999f, 1f, "Reveal System sensorStrengthMod flat value == 999999")

            // Close menu and wait 5 paused frames so both infinite scripts capture baseline cargo values.
            UiDriver.closeMenu(c, waitFrames = 5)
        }

        // Verify live unpaused refund of drained fuel and supplies by InfiniteFuelScript / InfiniteSuppliesScript.
        list += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            baselineFuel = cargo.fuel
            baselineSupplies = cargo.supplies
            drainExecuted = false
            fuelRightAfterDrain = baselineFuel
            suppliesRightAfterDrain = baselineSupplies

            c.expect(baselineFuel >= 50f, "setup: fleet has >= 50 fuel before live drain (got $baselineFuel)")
            c.expect(baselineSupplies >= 140f, "setup: fleet has >= 140 supplies before live drain (got $baselineSupplies)")

            c.until(
                BooleanSupplier {
                    val cur = Global.getSector().playerFleet.cargo
                    drainExecuted && cur.fuel >= baselineFuel - 1f && cur.supplies >= baselineSupplies - 1f
                },
                1f,
                "InfiniteFuelScript and InfiniteSuppliesScript restore drained fuel and supplies on live unpaused frames",
                Runnable {
                    if (!drainExecuted) {
                        val cur = Global.getSector().playerFleet.cargo
                        cur.removeFuel(20f)
                        cur.removeSupplies(20f)
                        fuelRightAfterDrain = cur.fuel
                        suppliesRightAfterDrain = cur.supplies
                        drainExecuted = true
                    }
                }
            )
        }

        list += Step { c ->
            val cargo = Global.getSector().playerFleet.cargo
            c.expect(drainExecuted, "live drain hook ran during unpaused tick")
            c.expect(
                fuelRightAfterDrain <= baselineFuel - 15f,
                "setup: fuel dropped by 20 before refund (baseline=$baselineFuel, afterDrain=$fuelRightAfterDrain)"
            )
            c.expect(
                suppliesRightAfterDrain <= baselineSupplies - 15f,
                "setup: supplies dropped by 20 before refund (baseline=$baselineSupplies, afterDrain=$suppliesRightAfterDrain)"
            )
            c.expect(
                cargo.fuel >= baselineFuel - 1f,
                "InfiniteFuelScript restored fuel to baseline (got ${cargo.fuel}, baseline=$baselineFuel)"
            )
            c.expect(
                cargo.supplies >= baselineSupplies - 1f,
                "InfiniteSuppliesScript restored supplies to baseline (got ${cargo.supplies}, baseline=$baselineSupplies)"
            )

            // XStream save/reload check while all 4 persistent cheats are active.
            c.reload()
        }

        // Verify persistence immediately after c.reload() (before menu even opens!).
        list += Step { c ->
            val sector = Global.getSector()
            val data = sector.persistentData
            val stats = sector.playerFleet.stats

            c.eq(data[PersistentCheatScripts.KEY_INF_FUEL], true, "cmddeck_inf_fuel survived c.reload()")
            c.eq(data[PersistentCheatScripts.KEY_INF_SUPPLIES], true, "cmddeck_inf_supplies survived c.reload()")
            c.eq(data[PersistentCheatScripts.KEY_HIDE], true, "cmddeck_hide survived c.reload()")
            c.eq(data[PersistentCheatScripts.KEY_REVEAL], true, "cmddeck_reveal survived c.reload()")

            c.expect(
                sector.transientScripts.any { it is PersistentCheatScripts.InfiniteFuelScript },
                "InfiniteFuelScript re-attached in sector.transientScripts after c.reload()"
            )
            c.expect(
                sector.transientScripts.any { it is PersistentCheatScripts.InfiniteSuppliesScript },
                "InfiniteSuppliesScript re-attached in sector.transientScripts after c.reload()"
            )
            c.near(
                stats.sensorProfileMod.getMultBonus(STAT_MOD_HIDE)?.value ?: -1f,
                0f,
                0.001f,
                "Hide Fleet sensorProfileMod survived c.reload()"
            )
            c.near(
                stats.detectedRangeMod.getMultBonus(STAT_MOD_HIDE)?.value ?: -1f,
                0f,
                0.001f,
                "Hide Fleet detectedRangeMod survived c.reload()"
            )
            c.near(
                stats.sensorRangeMod.getFlatBonus(STAT_MOD_REVEAL)?.value ?: -1f,
                999_999f,
                1f,
                "Reveal System sensorRangeMod survived c.reload()"
            )
            c.near(
                stats.sensorStrengthMod.getFlatBonus(STAT_MOD_REVEAL)?.value ?: -1f,
                999_999f,
                1f,
                "Reveal System sensorStrengthMod survived c.reload()"
            )

            UiDriver.openMenu(c)
        }

        list += Step { c ->
            UiDriver.selectTab(CommandDeckTab.WORLD)
            c.frames(3)
        }

        // Verify ALL 4 checkboxes remain checked after c.reload(), then toggle all 4 OFF via UI.
        list += Step { c ->
            c.expect(UiDriver.isChecked(LABEL_INF_FUEL, exact = true), "Infinite Fuel checkbox still checked after c.reload()")
            c.expect(UiDriver.isChecked(LABEL_INF_SUPPLIES, exact = true), "Infinite Supplies checkbox still checked after c.reload()")
            c.expect(UiDriver.isChecked(LABEL_HIDE, exact = true), "Hide Fleet checkbox still checked after c.reload()")
            c.expect(UiDriver.isChecked(LABEL_REVEAL, exact = true), "Reveal System checkbox still checked after c.reload()")

            UiDriver.toggleCheckbox(LABEL_INF_FUEL, exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val sector = Global.getSector()
            c.expect(!UiDriver.isChecked(LABEL_INF_FUEL, exact = true), "Infinite Fuel toggles OFF")
            c.eq(sector.persistentData[PersistentCheatScripts.KEY_INF_FUEL], null, "cmddeck_inf_fuel removed from persistentData")
            c.expect(
                !sector.hasTransientScript(PersistentCheatScripts.InfiniteFuelScript::class.java),
                "InfiniteFuelScript removed from sector.transientScripts"
            )

            UiDriver.toggleCheckbox(LABEL_INF_SUPPLIES, exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val sector = Global.getSector()
            c.expect(!UiDriver.isChecked(LABEL_INF_SUPPLIES, exact = true), "Infinite Supplies toggles OFF")
            c.eq(sector.persistentData[PersistentCheatScripts.KEY_INF_SUPPLIES], null, "cmddeck_inf_supplies removed from persistentData")
            c.expect(
                !sector.hasTransientScript(PersistentCheatScripts.InfiniteSuppliesScript::class.java),
                "InfiniteSuppliesScript removed from sector.transientScripts"
            )

            UiDriver.toggleCheckbox(LABEL_HIDE, exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val sector = Global.getSector()
            val stats = sector.playerFleet.stats
            c.expect(!UiDriver.isChecked(LABEL_HIDE, exact = true), "Hide Fleet toggles OFF")
            c.eq(sector.persistentData[PersistentCheatScripts.KEY_HIDE], null, "cmddeck_hide removed from persistentData")
            c.eq(stats.sensorProfileMod.getMultBonus(STAT_MOD_HIDE), null, "Hide Fleet sensorProfileMod removed")
            c.eq(stats.detectedRangeMod.getMultBonus(STAT_MOD_HIDE), null, "Hide Fleet detectedRangeMod removed")

            UiDriver.toggleCheckbox(LABEL_REVEAL, exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val sector = Global.getSector()
            val stats = sector.playerFleet.stats
            c.expect(!UiDriver.isChecked(LABEL_REVEAL, exact = true), "Reveal System toggles OFF")
            c.eq(sector.persistentData[PersistentCheatScripts.KEY_REVEAL], null, "cmddeck_reveal removed from persistentData")
            c.eq(stats.sensorRangeMod.getFlatBonus(STAT_MOD_REVEAL), null, "Reveal System sensorRangeMod removed")
            c.eq(stats.sensorStrengthMod.getFlatBonus(STAT_MOD_REVEAL), null, "Reveal System sensorStrengthMod removed")

            // -----------------------------------------------------------------
            // 2. Developer & Debug Tools: Dev Mode, 6 DebugFlags + Reset, Debug Rule Dialogs
            // -----------------------------------------------------------------
            c.expect(!Global.getSettings().isDevMode, "Dev Mode starts OFF")
            c.expect(!UiDriver.isChecked("Dev Mode", exact = true), "Dev Mode checkbox starts unchecked")
            UiDriver.toggleCheckbox("Dev Mode", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(Global.getSettings().isDevMode, "Dev Mode checkbox turns Global.getSettings().isDevMode ON")
            c.expect(UiDriver.isChecked("Dev Mode", exact = true), "Dev Mode checkbox reflects ON state")
            UiDriver.toggleCheckbox("Dev Mode", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(!Global.getSettings().isDevMode, "Dev Mode checkbox turns Global.getSettings().isDevMode OFF")
            c.expect(!UiDriver.isChecked("Dev Mode", exact = true), "Dev Mode checkbox reflects OFF state")
            for (flag in DEBUG_FLAG_CHECKS) {
                c.expect(!flag.getter(), "DebugFlag '${flag.label}' starts false with Dev Mode OFF")
            }
        }

        // Toggle ALL 6 readable DebugFlags checkboxes ON and verify each boolean flips true.
        for (flag in DEBUG_FLAG_CHECKS) {
            list += Step { c ->
                UiDriver.toggleCheckbox(flag.label, exact = true)
                c.frames(3)
            }
            list += Step { c ->
                c.expect(flag.getter(), "DebugFlag '${flag.label}' flips to true when checked")
                c.expect(UiDriver.isChecked(flag.label, exact = true), "DebugFlag checkbox '${flag.label}' shows checked")
            }
        }

        list += Step { c ->
            UiDriver.clickButton("Reset Standard Flags", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            for (flag in DEBUG_FLAG_CHECKS) {
                c.expect(!flag.getter(), "Reset Standard Flags resets '${flag.label}' back to false")
                c.expect(
                    !UiDriver.isChecked(flag.label, exact = true),
                    "Reset Standard Flags unchecks '${flag.label}' checkbox"
                )
            }
            c.expect(
                UiDriver.statusText().contains("Reset debug flags to defaults"),
                "Reset Standard Flags reports plain-English status ('${UiDriver.statusText()}')"
            )

            // Debug Rule Dialogs: verify rules.csv coexistence with lw_console and dormant-when-off behavior.
            c.expect(
                Global.getSettings().modManager.isModEnabled("lw_console"),
                "lw_console is loaded alongside CommandDeck for rules.csv coexistence"
            )
            c.expect(!CommandDeckDebugDialogs.isEnabled, "CommandDeckDebugDialogs starts disabled")
            c.expect(!UiDriver.isChecked("Debug Rule Dialogs", exact = true), "Debug Rule Dialogs starts unchecked")

            val memMap = createDummyRuleMemoryMap()
            val cmd = CommandDeckDebugDialogs()
            c.expect(
                !cmd.execute("cmdDeckDebugOpen", null, Misc.tokenize("check"), memMap),
                "CommandDeckDebugDialogs check returns false when disabled"
            )
            val rulesOff = Global.getSector().rules.getAllMatching(null, "OpenInteractionDialog", null, memMap)
            c.expect(
                rulesOff.none { it.id == "cmdDeckDebugOpen" },
                "rules.csv rule cmdDeckDebugOpen is dormant when Debug Rule Dialogs is OFF"
            )

            UiDriver.toggleCheckbox("Debug Rule Dialogs", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(CommandDeckDebugDialogs.isEnabled, "Debug Rule Dialogs checkbox enables CommandDeckDebugDialogs.isEnabled")
            c.expect(UiDriver.isChecked("Debug Rule Dialogs", exact = true), "Debug Rule Dialogs checkbox shows checked")
            c.expect(
                UiDriver.statusText().contains("dialog memory changes will print in conversations"),
                "Debug Rule Dialogs reports plain-English status ('${UiDriver.statusText()}')"
            )

            val memMap = createDummyRuleMemoryMap()
            val cmd = CommandDeckDebugDialogs()
            c.expect(
                cmd.execute("cmdDeckDebugOpen", null, Misc.tokenize("check"), memMap),
                "CommandDeckDebugDialogs check returns true when enabled"
            )
            val rulesOn = Global.getSector().rules.getAllMatching(null, "OpenInteractionDialog", null, memMap)
            c.expect(
                rulesOn.any { it.id == "cmdDeckDebugOpen" },
                "rules.csv rule cmdDeckDebugOpen loads and matches OpenInteractionDialog alongside lw_console"
            )

            UiDriver.toggleCheckbox("Debug Rule Dialogs", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(!CommandDeckDebugDialogs.isEnabled, "Debug Rule Dialogs checkbox disables CommandDeckDebugDialogs.isEnabled")
            c.expect(!UiDriver.isChecked("Debug Rule Dialogs", exact = true), "Debug Rule Dialogs checkbox unchecks")
            val memMap = createDummyRuleMemoryMap()
            val rulesAfter = Global.getSector().rules.getAllMatching(null, "OpenInteractionDialog", null, memMap)
            c.expect(
                rulesAfter.none { it.id == "cmdDeckDebugOpen" },
                "rules.csv rule cmdDeckDebugOpen returns dormant after disabling Debug Rule Dialogs"
            )

            // -----------------------------------------------------------------
            // 3. Emergency Recovery: Force Dismiss Active Dialog
            // -----------------------------------------------------------------
            c.eq(
                Global.getSector().campaignUI.currentInteractionDialog,
                null,
                "no interaction dialog is open initially"
            )
            c.expect(
                !UiDriver.isButtonEnabled("Force Dismiss Active Dialog", exact = true),
                "Force Dismiss Active Dialog is disabled when no interaction dialog is open"
            )
            c.expect(
                UiDriver.hasText("No conversation or dock screen open"),
                "Force Dismiss Active Dialog shows 'No conversation or dock screen open' guard reason"
            )

            UiDriver.closeMenu(c, waitFrames = 5)
        }

        list += Step { c ->
            val sector = Global.getSector()
            val player = sector.playerFleet
            val target = player.containingLocation.allEntities.firstOrNull { it != player } ?: player
            c.keepDialog(true)
            val opened = sector.campaignUI.showInteractionDialog(Ui.Bare(), target)
            c.expect(opened, "Ui.Bare interaction dialog opened cleanly for Force Dismiss test")
            c.frames(30)
        }

        list += Step { c ->
            c.expect(
                Global.getSector().campaignUI.currentInteractionDialog != null,
                "interaction dialog is active before reopening cheat menu"
            )
            UiDriver.openMenu(c)
        }

        list += Step { c ->
            UiDriver.selectTab(CommandDeckTab.WORLD)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(
                Global.getSector().campaignUI.currentInteractionDialog != null,
                "interaction dialog remains active beneath open cheat menu"
            )
            c.expect(
                UiDriver.isButtonEnabled("Force Dismiss Active Dialog", exact = true),
                "Force Dismiss Active Dialog enables while an interaction dialog is open"
            )
            c.expect(
                !UiDriver.hasText("No conversation or dock screen open"),
                "Force Dismiss Active Dialog hides disabled guard text when dialog is active"
            )

            UiDriver.clickButton("Force Dismiss Active Dialog", exact = true)
            c.frames(90)
        }

        list += Step { c ->
            c.eq(
                Global.getSector().campaignUI.currentInteractionDialog,
                null,
                "Force Dismiss Active Dialog dismissed active interaction dialog"
            )
            c.keepDialog(false)

            // -----------------------------------------------------------------
            // 4. Fleet Elimination: Click-to-Destroy arm/disarm, station exclusion, Refresh & Destroy
            // -----------------------------------------------------------------
            c.expect(
                !Global.getSector().hasTransientScript(PersistentCheatScripts.KillOnClickScript::class.java),
                "KillOnClickScript is not armed initially"
            )
            c.expect(
                UiDriver.findButton("Click-to-Destroy Mode", exact = true) != null,
                "Click-to-Destroy Mode button renders when kill mode is disarmed"
            )

            UiDriver.clickButton("Click-to-Destroy Mode", exact = true)
            c.frames(6)
        }

        list += Step { c ->
            val sector = Global.getSector()
            c.expect(!UiDriver.isMenuOpen(), "Click-to-Destroy Mode closes the cheat menu")
            c.expect(
                sector.hasTransientScript(PersistentCheatScripts.KillOnClickScript::class.java),
                "Click-to-Destroy Mode attaches KillOnClickScript in sector.transientScripts"
            )

            UiDriver.openMenu(c)
        }

        list += Step { c ->
            UiDriver.selectTab(CommandDeckTab.WORLD)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(
                UiDriver.findButton("Disarm Kill Mode", exact = true) != null,
                "button switches to Disarm Kill Mode while KillOnClickScript is armed"
            )
            UiDriver.clickButton("Disarm Kill Mode", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val sector = Global.getSector()
            c.expect(
                !sector.hasTransientScript(PersistentCheatScripts.KillOnClickScript::class.java),
                "Disarm Kill Mode removes KillOnClickScript from sector.transientScripts"
            )
            c.expect(
                UiDriver.findButton("Click-to-Destroy Mode", exact = true) != null,
                "button reverts to Click-to-Destroy Mode after disarming"
            )

            // Verify Nearby Non-Player Fleets excludes orbital stations (isStationMode == true) and 0-FP stations.
            val loc = sector.playerFleet.containingLocation
            val nearbyRows = WorldActions.listNearbyNonPlayerFleets()
            c.expect(
                nearbyRows.none { it.fleet.isStationMode },
                "Nearby Non-Player Fleets excludes all isStationMode fleets"
            )
            c.expect(
                nearbyRows.none { it.fleet.isPlayerFleet },
                "Nearby Non-Player Fleets excludes player fleet"
            )
            c.expect(
                nearbyRows.none { it.fp <= 0 && it.name.contains("Station", ignoreCase = true) },
                "Nearby Non-Player Fleets contains zero 0-FP Station entries"
            )
            val stationFleets = loc.fleets.filter { it.isStationMode }
            c.expect(
                stationFleets.all { st -> nearbyRows.none { it.fleet == st } },
                "every station fleet in current location (${stationFleets.size}) is excluded from Nearby Fleets"
            )

            // Spawn a disposable test NPC fleet nearby (pure vanilla FleetFactoryV3 fixture).
            val spawned = spawnDisposableNpcFleet()
            disposableFleet = spawned
            disposableFleetId = spawned?.id ?: ""
            c.expect(
                spawned != null && spawned.isAlive && !spawned.isEmpty,
                "setup: disposable NPC fleet '$DISPOSABLE_FLEET_NAME' spawned near player"
            )

            UiDriver.clickButton("Refresh List", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(
                WorldActions.listNearbyNonPlayerFleets().any { it.fleet.id == disposableFleetId },
                "Refresh List includes spawned disposable NPC fleet in query"
            )
            c.expect(
                UiDriver.findRow(DISPOSABLE_FLEET_NAME) != null,
                "Refresh List displays '$DISPOSABLE_FLEET_NAME' in Nearby Non-Player Fleets table"
            )

            UiDriver.clickButtonInRow(DISPOSABLE_FLEET_NAME, "Destroy", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val target = disposableFleet
            c.expect(
                target != null && target.isEmpty,
                "inline Destroy removes all ships from '$DISPOSABLE_FLEET_NAME'"
            )
            c.expect(
                UiDriver.findRow(DISPOSABLE_FLEET_NAME) == null,
                "destroyed fleet '$DISPOSABLE_FLEET_NAME' disappears from Nearby Non-Player Fleets table"
            )
            c.expect(
                WorldActions.listNearbyNonPlayerFleets().none { it.fleet.id == disposableFleetId },
                "destroyed fleet no longer listed by WorldActions.listNearbyNonPlayerFleets()"
            )

            UiDriver.closeMenu(c, waitFrames = 5)
        }

        list += Step { c ->
            val target = disposableFleet
            if (target != null) {
                c.until(
                    BooleanSupplier {
                        val loc = Global.getSector().playerFleet.containingLocation
                        !target.isAlive || !loc.fleets.contains(target)
                    },
                    2f,
                    "destroyed disposable NPC fleet despawns cleanly from location"
                )
            }
        }

        // Final leak-free cleanup check: DevMode & DebugFlags & DebugDialogs strictly OFF,
        // plus CommandDeckState.resetForGameLoad() regression check for DebugDialogs reset.
        list += Step { c ->
            c.keepDialog(false)
            Global.getSettings().isDevMode = false
            DebugFlags.setStandardConfig()
            PersistentCheatScripts.disarmKillMode()
            disposableFleet = null
            disposableFleetId = ""

            CommandDeckDebugDialogs.isEnabled = true
            c.expect(
                CommandDeckDebugDialogs.isEnabled,
                "setup: CommandDeckDebugDialogs.isEnabled set true before resetForGameLoad() check"
            )
            CommandDeckState.resetForGameLoad()
            c.expect(
                !CommandDeckDebugDialogs.isEnabled,
                "CommandDeckState.resetForGameLoad() resets CommandDeckDebugDialogs.isEnabled to false"
            )

            c.expect(!Global.getSettings().isDevMode, "Dev Mode left OFF at end of world group")
            c.expect(
                DEBUG_FLAG_CHECKS.none { it.getter() },
                "all tested DebugFlags left OFF at end of world group"
            )
            c.expect(!CommandDeckDebugDialogs.isEnabled, "Debug Rule Dialogs left OFF at end of world group")
        }

        return list
    }

    private fun resetWorldTestState() {
        PersistentCheatScripts.setInfiniteFuelEnabled(false)
        PersistentCheatScripts.setInfiniteSuppliesEnabled(false)
        PersistentCheatScripts.setHideFleetEnabled(false)
        PersistentCheatScripts.setRevealSensorsEnabled(false)
        PersistentCheatScripts.disarmKillMode()
        Global.getSettings().isDevMode = false
        DebugFlags.setStandardConfig()
        CommandDeckDebugDialogs.isEnabled = false
    }

    private fun createDummyRuleMemoryMap(): MutableMap<String, MemoryAPI> {
        val map = HashMap<String, MemoryAPI>()
        map[MemKeys.LOCAL] = Global.getFactory().createMemory()
        return map
    }

    private fun spawnDisposableNpcFleet(): CampaignFleetAPI? {
        val sector = Global.getSector()
        val player = sector.playerFleet
        val loc = player.containingLocation ?: return null

        val factionCandidates = listOf(Factions.INDEPENDENT, Factions.PIRATES, Factions.HEGEMONY)
        for (factionId in factionCandidates) {
            val params = FleetParamsV3(
                player.locationInHyperspace,
                factionId,
                null,
                FleetTypes.PATROL_SMALL,
                15f,
                0f,
                0f,
                0f,
                0f,
                0f,
                0f
            )
            val fleet = FleetFactoryV3.createFleet(params)
            if (fleet != null && !fleet.isEmpty) {
                fleet.name = DISPOSABLE_FLEET_NAME
                fleet.isNoFactionInName = true
                fleet.forceSync()
                val offset = player.radius + fleet.radius + 100f
                loc.spawnFleet(player, offset, 0f, fleet)
                fleet.clearAssignments()
                val anchor = loc.createToken(fleet.location.x, fleet.location.y)
                fleet.addAssignment(FleetAssignment.HOLD, anchor, 9999f)
                return fleet
            }
        }
        return null
    }
}
