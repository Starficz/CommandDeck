package org.starficz.commanddeck.scripts

import com.fs.starfarer.api.EveryFrameScript
import com.fs.starfarer.api.GameState
import com.fs.starfarer.api.Global
import org.lazywizard.lazylib.MathUtils
import org.lwjgl.input.Keyboard
import org.lwjgl.input.Mouse
import org.lwjgl.util.vector.Vector2f
import org.starficz.commanddeck.CommandDeckController
import org.starficz.commanddeck.state.CommandDeckFeedback
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.ui.CodexHelper
import org.starficz.starui.vanilla.VanillaColors

/**
 * XStream-safe persistent cheat manager and transient runtime scripts.
 *
 * Save-safety invariant:
 * - Only primitive Booleans, Strings, and Floats are written to `Global.getSector().persistentData`.
 * - No `SectorEntityToken`, custom data class, or `EveryFrameScript` is ever stored in save data.
 * - Every script is attached strictly via `addTransientScript` and removed via `removeTransientScriptsOfClass`.
 * - [restoreFromPersistentData] re-attaches active transient scripts and stat bonuses on every game load.
 */
object PersistentCheatScripts {
    const val KEY_INF_FUEL = "cmddeck_inf_fuel"
    const val KEY_INF_SUPPLIES = "cmddeck_inf_supplies"
    const val KEY_HIDE = "cmddeck_hide"
    const val KEY_REVEAL = "cmddeck_reveal"
    const val KEY_HOME_LOC_ID = "cmddeck_home_loc_id"
    const val KEY_HOME_ENTITY_ID = "cmddeck_home_entity_id"
    const val KEY_HOME_X = "cmddeck_home_x"
    const val KEY_HOME_Y = "cmddeck_home_y"
    const val KEY_HOME_LABEL = "cmddeck_home_label"

    private const val STAT_MOD_HIDE = "cmddeck_hide_fleet"
    private const val STAT_MOD_REVEAL = "cmddeck_reveal_sensors"

    private fun readBool(key: String): Boolean {
        val data = Global.getSector()?.persistentData ?: return false
        return (data[key] as? Boolean) == true
    }

    private fun writeBool(key: String, value: Boolean) {
        val data = Global.getSector()?.persistentData ?: return
        if (value) {
            data[key] = java.lang.Boolean.TRUE
        } else {
            data.remove(key)
        }
    }

    fun isInfiniteFuelEnabled(): Boolean = readBool(KEY_INF_FUEL)

    fun setInfiniteFuelEnabled(enabled: Boolean) {
        val sector = Global.getSector() ?: return
        writeBool(KEY_INF_FUEL, enabled)
        sector.removeTransientScriptsOfClass(InfiniteFuelScript::class.java)
        if (enabled) {
            sector.addTransientScript(InfiniteFuelScript())
        }
    }

    fun isInfiniteSuppliesEnabled(): Boolean = readBool(KEY_INF_SUPPLIES)

    fun setInfiniteSuppliesEnabled(enabled: Boolean) {
        val sector = Global.getSector() ?: return
        writeBool(KEY_INF_SUPPLIES, enabled)
        sector.removeTransientScriptsOfClass(InfiniteSuppliesScript::class.java)
        if (enabled) {
            sector.addTransientScript(InfiniteSuppliesScript())
        }
    }

    fun isHideFleetEnabled(): Boolean {
        if (readBool(KEY_HIDE)) return true
        val stats = Global.getSector()?.playerFleet?.stats ?: return false
        return stats.sensorProfileMod.getMultBonus(STAT_MOD_HIDE) != null
    }

    fun setHideFleetEnabled(enabled: Boolean) {
        val fleet = Global.getSector()?.playerFleet ?: return
        writeBool(KEY_HIDE, enabled)
        val stats = fleet.stats
        if (enabled) {
            stats.sensorProfileMod.modifyMult(STAT_MOD_HIDE, 0f, "Command Deck")
            stats.detectedRangeMod.modifyMult(STAT_MOD_HIDE, 0f, "Command Deck")
        } else {
            stats.sensorProfileMod.unmodify(STAT_MOD_HIDE)
            stats.detectedRangeMod.unmodify(STAT_MOD_HIDE)
        }
    }

    fun isRevealSensorsEnabled(): Boolean {
        if (readBool(KEY_REVEAL)) return true
        val stats = Global.getSector()?.playerFleet?.stats ?: return false
        return stats.sensorRangeMod.getFlatBonus(STAT_MOD_REVEAL) != null
    }

    fun setRevealSensorsEnabled(enabled: Boolean) {
        val fleet = Global.getSector()?.playerFleet ?: return
        writeBool(KEY_REVEAL, enabled)
        val stats = fleet.stats
        if (enabled) {
            stats.sensorRangeMod.modifyFlat(STAT_MOD_REVEAL, 999_999f, "Command Deck")
            stats.sensorStrengthMod.modifyFlat(STAT_MOD_REVEAL, 999_999f, "Command Deck")
        } else {
            stats.sensorRangeMod.unmodify(STAT_MOD_REVEAL)
            stats.sensorStrengthMod.unmodify(STAT_MOD_REVEAL)
        }
    }

    fun isKillModeActive(): Boolean {
        val sector = Global.getSector() ?: return false
        return sector.hasTransientScript(KillOnClickScript::class.java)
    }

    fun armKillMode() {
        val sector = Global.getSector() ?: return
        sector.removeTransientScriptsOfClass(KillOnClickScript::class.java)
        sector.addTransientScript(KillOnClickScript())
        sector.campaignUI?.addMessage(
            "Click on non-player fleets to destroy them. Press ESC to cancel.",
            VanillaColors.highlight
        )
    }

    fun disarmKillMode() {
        val sector = Global.getSector() ?: return
        sector.removeTransientScriptsOfClass(KillOnClickScript::class.java)
    }

    /**
     * Hook invoked by `CommandDeckModPlugin.onGameLoad` (via `CommandDeckHooks.onGameLoadRestore`).
     * Re-attaches all active transient cheat scripts and reconciles persistent stat modifiers.
     * Note: `ModPlugin.onGameLoad` runs while `Global.getCurrentState()` is still `GameState.TITLE`,
     * so this method guards strictly on `Global.getSector()` rather than `GameState.CAMPAIGN`.
     */
    fun restoreFromPersistentData() {
        val sector = Global.getSector() ?: return

        sector.removeTransientScriptsOfClass(KillOnClickScript::class.java)
        sector.removeTransientScriptsOfClass(InfiniteFuelScript::class.java)
        sector.removeTransientScriptsOfClass(InfiniteSuppliesScript::class.java)

        if (readBool(KEY_INF_FUEL)) {
            sector.addTransientScript(InfiniteFuelScript())
        }
        if (readBool(KEY_INF_SUPPLIES)) {
            sector.addTransientScript(InfiniteSuppliesScript())
        }

        val fleet = sector.playerFleet ?: return
        if (isHideFleetEnabled()) {
            setHideFleetEnabled(true)
        }
        if (isRevealSensorsEnabled()) {
            setRevealSensorsEnabled(true)
        }
    }

    class InfiniteFuelScript : EveryFrameScript {
        private var lastFuel: Float = -1f

        override fun isDone(): Boolean = false

        override fun runWhilePaused(): Boolean = true

        override fun advance(amount: Float) {
            if (Global.getCurrentState() != GameState.CAMPAIGN) return
            val sector = Global.getSector() ?: return
            val cargo = sector.playerFleet?.cargo ?: return
            val ui = sector.campaignUI

            val current = cargo.fuel
            val skipRefund = lastFuel < 0f ||
                sector.isPaused ||
                ui?.isShowingDialog == true ||
                ui?.isShowingMenu == true ||
                current > lastFuel

            if (skipRefund) {
                lastFuel = current
            } else if (current < lastFuel) {
                cargo.addFuel(lastFuel - current)
            }
        }
    }

    class InfiniteSuppliesScript : EveryFrameScript {
        private var lastSupplies: Float = -1f

        override fun isDone(): Boolean = false

        override fun runWhilePaused(): Boolean = true

        override fun advance(amount: Float) {
            if (Global.getCurrentState() != GameState.CAMPAIGN) return
            val sector = Global.getSector() ?: return
            val cargo = sector.playerFleet?.cargo ?: return
            val ui = sector.campaignUI

            val current = cargo.supplies
            val skipRefund = lastSupplies < 0f ||
                sector.isPaused ||
                ui?.isShowingDialog == true ||
                ui?.isShowingMenu == true ||
                current > lastSupplies

            if (skipRefund) {
                lastSupplies = current
            } else if (current < lastSupplies) {
                cargo.addSupplies(lastSupplies - current)
            }
        }
    }

    /**
     * Transient click-to-destroy fleet script with a 0.35s wall-clock activation grace period so
     * clicking the menu button that arms Kill Mode never destroys a fleet underneath the button.
     */
    class KillOnClickScript : EveryFrameScript {
        private val createdNanos: Long = System.nanoTime()
        private var lastNotifyNanos: Long = System.nanoTime()
        private var wasMouseDown: Boolean = true
        private var done: Boolean = false

        override fun isDone(): Boolean = done

        override fun runWhilePaused(): Boolean = true

        override fun advance(amount: Float) {
            if (done || Global.getCurrentState() != GameState.CAMPAIGN) return
            val sector = Global.getSector() ?: return
            val ui = sector.campaignUI ?: return
            if (ui.isShowingDialog || ui.isShowingMenu || CommandDeckController.isOpen() || CodexHelper.isCodexShowing()) {
                wasMouseDown = Mouse.isButtonDown(0)
                return
            }

            val now = System.nanoTime()
            val elapsedSec = (now - createdNanos) / 1_000_000_000.0

            if (elapsedSec >= 0.45 && Keyboard.isKeyDown(Keyboard.KEY_ESCAPE)) {
                done = true
                ui.addMessage("Click-to-Destroy mode cancelled.", VanillaColors.base)
                CommandDeckState.bumpRevision()
                return
            }

            val mouseDown = Mouse.isButtonDown(0)
            if (elapsedSec < 0.35) {
                wasMouseDown = mouseDown
                return
            }

            if (mouseDown) {
                if (!wasMouseDown) {
                    wasMouseDown = true
                    lastNotifyNanos = now
                    val loc = sector.currentLocation ?: return
                    val view = sector.viewport ?: return
                    val clickWorld = Vector2f(
                        view.convertScreenXToWorldX(Global.getSettings().mouseX.toFloat()),
                        view.convertScreenYToWorldY(Global.getSettings().mouseY.toFloat())
                    )
                    for (fleet in loc.fleets.toList()) {
                        if (fleet.isPlayerFleet || fleet.isStationMode || !fleet.isAlive || fleet.isDespawning) continue
                        val hitRadius = maxOf(fleet.radius, 40f * view.viewMult.coerceIn(1f, 3f))
                        if (MathUtils.isWithinRange(clickWorld, fleet.location, hitRadius)) {
                            val members = fleet.fleetData?.membersListCopy ?: emptyList()
                            if (members.isEmpty()) {
                                fleet.despawn()
                                continue
                            }
                            val name = fleet.fullName ?: fleet.name ?: "Fleet"
                            val fp = fleet.fleetPoints
                            for (member in members) {
                                fleet.removeFleetMemberWithDestructionFlash(member)
                            }
                            ui.addMessage("Destroyed $name ($fp FP).", VanillaColors.highlight)
                            CommandDeckFeedback.reportSuccess("Destroyed $name ($fp FP).")
                        }
                    }
                }
            } else {
                wasMouseDown = false
                if ((now - lastNotifyNanos) >= 15_000_000_000L) {
                    lastNotifyNanos = now
                    ui.addMessage(
                        "Click-to-Destroy active: click a fleet to destroy it, or press ESC to cancel.",
                        VanillaColors.base
                    )
                }
            }
        }
    }
}
