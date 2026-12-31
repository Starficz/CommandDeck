package org.starficz.commanddeck.actions

import com.fs.starfarer.api.EveryFrameScript
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.CampaignFleetAPI
import com.fs.starfarer.api.impl.campaign.DebugFlags
import com.fs.starfarer.api.impl.campaign.rulecmd.CommandDeckDebugDialogs
import com.fs.starfarer.api.util.Misc
import org.starficz.commanddeck.scripts.DeferredDialogScript
import org.starficz.commanddeck.scripts.PersistentCheatScripts
import org.starficz.commanddeck.state.CommandDeckFeedback
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.ui.formatFactionName
import org.starficz.starui.vanilla.VanillaColors
import java.awt.Color

/**
 * Backend actions and queries for Domain 8: World & Simulation / Cheats
 * (`InfiniteFuel`, `InfiniteSupplies`, `Hide`, `Reveal`, `Kill`, `DevMode`,
 * `ForceDismissDialog`, `DebugDialogs`).
 */
object WorldActions {
    data class DebugFlagSpec(
        val id: String,
        val label: String,
        val constantName: String,
        val description: String,
        val getter: () -> Boolean,
        val setter: (Boolean) -> Unit
    )

    data class NearbyFleetRow(
        val fleet: CampaignFleetAPI,
        val id: String,
        val name: String,
        val factionName: String,
        val factionColor: Color,
        val fp: Int,
        val shipCount: Int,
        val dist: Float
    )

    val debugFlagSpecs: List<DebugFlagSpec> = listOf(
        DebugFlagSpec(
            id = "colony_debug",
            label = "Colony Debug",
            constantName = "DebugFlags.COLONY_DEBUG",
            description = "Makes planet surveys and colony founding free.",
            getter = { DebugFlags.COLONY_DEBUG },
            setter = { DebugFlags.COLONY_DEBUG = it }
        ),
        DebugFlagSpec(
            id = "view_unexplored",
            label = "View Unexplored Maps",
            constantName = "DebugFlags.ALLOW_VIEW_UNEXPLORED_SYSTEM_MAP",
            description = "Click unexplored systems to inspect their maps.",
            getter = { DebugFlags.ALLOW_VIEW_UNEXPLORED_SYSTEM_MAP },
            setter = { DebugFlags.ALLOW_VIEW_UNEXPLORED_SYSTEM_MAP = it }
        ),
        DebugFlagSpec(
            id = "free_objectives",
            label = "Free Objectives",
            constantName = "DebugFlags.OBJECTIVES_DEBUG",
            description = "Build objectives at stable locations for free.",
            getter = { DebugFlags.OBJECTIVES_DEBUG },
            setter = { DebugFlags.OBJECTIVES_DEBUG = it }
        ),
        DebugFlagSpec(
            id = "bar_debug",
            label = "All Bar Events",
            constantName = "DebugFlags.BAR_DEBUG",
            description = "Shows all bar events with no limits or cooldowns.",
            getter = { DebugFlags.BAR_DEBUG },
            setter = { DebugFlags.BAR_DEBUG = it }
        ),
        DebugFlagSpec(
            id = "slipstream_debug",
            label = "Slipstream Debug",
            constantName = "DebugFlags.SLIPSTREAM_DEBUG",
            description = "Shows slipstream debug overlays in hyperspace.",
            getter = { DebugFlags.SLIPSTREAM_DEBUG },
            setter = { DebugFlags.SLIPSTREAM_DEBUG = it }
        ),
        DebugFlagSpec(
            id = "fast_raids",
            label = "Fast Raids",
            constantName = "DebugFlags.FAST_RAIDS",
            description = "Expeditions and raids assemble and travel faster.",
            getter = { DebugFlags.FAST_RAIDS },
            setter = { DebugFlags.FAST_RAIDS = it }
        )
    )

    // -------------------------------------------------------------------------
    // Persistent Campaign Cheats
    // -------------------------------------------------------------------------

    fun isInfiniteFuel(): Boolean = PersistentCheatScripts.isInfiniteFuelEnabled()

    fun setInfiniteFuel(enabled: Boolean) {
        PersistentCheatScripts.setInfiniteFuelEnabled(enabled)
        CommandDeckFeedback.reportSuccess(
            if (enabled) "Infinite Fuel enabled (persists in save)." else "Infinite Fuel disabled."
        )
    }

    fun isInfiniteSupplies(): Boolean = PersistentCheatScripts.isInfiniteSuppliesEnabled()

    fun setInfiniteSupplies(enabled: Boolean) {
        PersistentCheatScripts.setInfiniteSuppliesEnabled(enabled)
        CommandDeckFeedback.reportSuccess(
            if (enabled) "Infinite Supplies enabled (persists in save)." else "Infinite Supplies disabled."
        )
    }

    fun isHideFleet(): Boolean = PersistentCheatScripts.isHideFleetEnabled()

    fun setHideFleet(enabled: Boolean) {
        PersistentCheatScripts.setHideFleetEnabled(enabled)
        CommandDeckFeedback.reportSuccess(
            if (enabled) "Stealth / Hide Fleet enabled (0 sensor profile)." else "Stealth / Hide Fleet disabled."
        )
    }

    fun isRevealSensors(): Boolean = PersistentCheatScripts.isRevealSensorsEnabled()

    fun setRevealSensors(enabled: Boolean) {
        PersistentCheatScripts.setRevealSensorsEnabled(enabled)
        CommandDeckFeedback.reportSuccess(
            if (enabled) "Max Sensors / Reveal System enabled (+999,999 sensors)." else "Max Sensors / Reveal System disabled."
        )
    }

    // -------------------------------------------------------------------------
    // Developer & Recovery Tools
    // -------------------------------------------------------------------------

    fun isDevMode(): Boolean = Global.getSettings().isDevMode

    fun setDevMode(enabled: Boolean) {
        Global.getSettings().isDevMode = enabled
        DebugFlags.setStandardConfig()
        CommandDeckFeedback.reportSuccess(
            if (enabled) "Dev Mode enabled (default debug flags applied)." else "Dev Mode disabled (default debug flags reset)."
        )
    }

    fun setDebugFlag(spec: DebugFlagSpec, enabled: Boolean) {
        spec.setter(enabled)
        CommandDeckFeedback.reportSuccess("${spec.label} ${if (enabled) "enabled" else "disabled"}.")
    }

    fun resetStandardDebugFlags() {
        DebugFlags.setStandardConfig()
        CommandDeckFeedback.reportSuccess("Reset debug flags to defaults for current Dev Mode.")
    }

    fun isDebugDialogsEnabled(): Boolean = CommandDeckDebugDialogs.isEnabled

    fun setDebugDialogsEnabled(enabled: Boolean) {
        CommandDeckDebugDialogs.isEnabled = enabled
        CommandDeckFeedback.reportSuccess(
            if (enabled) "Debug Rule Dialogs enabled (dialog memory changes will print in conversations)."
            else "Debug Rule Dialogs disabled."
        )
    }

    fun getActiveDialogPluginName(): String? {
        val dialog = Global.getSector()?.campaignUI?.currentInteractionDialog ?: return null
        val plugin = dialog.plugin
        return plugin?.javaClass?.simpleName?.takeIf { it.isNotBlank() } ?: "InteractionDialog"
    }

    fun forceDismissActiveDialog() {
        val sector = Global.getSector()
        val dialog = sector?.campaignUI?.currentInteractionDialog
        if (dialog == null) {
            CommandDeckFeedback.reportError("No conversation or dock screen is currently open.")
            return
        }
        val name = getActiveDialogPluginName() ?: "InteractionDialog"
        dialog.dismiss()
        sector.removeTransientScriptsOfClass(DialogDismissWatcherScript::class.java)
        sector.addTransientScript(DialogDismissWatcherScript())
        CommandDeckFeedback.reportSuccess("Force-dismissed active dialog ($name).")
    }

    private class DialogDismissWatcherScript(
        private var remainingFrames: Int = 180
    ) : EveryFrameScript {
        private var done: Boolean = false

        override fun isDone(): Boolean = done

        override fun runWhilePaused(): Boolean = true

        override fun advance(amount: Float) {
            if (done) return
            val sector = Global.getSector()
            if (sector == null) {
                done = true
                return
            }
            if (sector.isFastForwardIteration) return

            remainingFrames--
            if (sector.campaignUI?.currentInteractionDialog == null || remainingFrames <= 0) {
                done = true
                CommandDeckState.bumpRevision()
            }
        }
    }

    // -------------------------------------------------------------------------
    // Fleet Elimination (Kill)
    // -------------------------------------------------------------------------

    fun isKillModeArmed(): Boolean = PersistentCheatScripts.isKillModeActive()

    fun toggleKillMode() {
        if (isKillModeArmed()) {
            PersistentCheatScripts.disarmKillMode()
            CommandDeckFeedback.reportSuccess("Click-to-Destroy mode disarmed.")
        } else {
            DeferredDialogScript.scheduleAfterClose(delayFrames = 1) {
                PersistentCheatScripts.armKillMode()
                CommandDeckFeedback.reportSuccess(
                    "Click-to-Destroy armed. Click any NPC fleet to destroy it, or press ESC to cancel."
                )
            }
        }
    }

    fun listNearbyNonPlayerFleets(): List<NearbyFleetRow> {
        val sector = Global.getSector() ?: return emptyList()
        val player = sector.playerFleet ?: return emptyList()
        val loc = player.containingLocation ?: return emptyList()
        val playerPos = player.location

        val rows = ArrayList<NearbyFleetRow>()
        for (fleet in loc.fleets) {
            if (fleet.isPlayerFleet || fleet.isStationMode || !fleet.isAlive || fleet.isDespawning) continue
            val members = fleet.fleetData?.membersListCopy ?: continue
            if (members.isEmpty()) continue

            val faction = fleet.faction
            val dist = Misc.getDistance(playerPos, fleet.location)
            rows.add(
                NearbyFleetRow(
                    fleet = fleet,
                    id = fleet.id ?: "${fleet.name}_${fleet.hashCode()}",
                    name = fleet.fullName?.takeIf { it.isNotBlank() } ?: fleet.name ?: "NPC Fleet",
                    factionName = if (faction != null) formatFactionName(faction) else "Neutral",
                    factionColor = faction?.baseUIColor ?: VanillaColors.text,
                    fp = fleet.fleetPoints,
                    shipCount = members.size,
                    dist = dist
                )
            )
        }
        rows.sortBy { it.dist }
        return rows
    }

    fun destroyFleet(fleet: CampaignFleetAPI) {
        if (fleet.isPlayerFleet) {
            CommandDeckFeedback.reportError("Use Fleet -> Maintenance to destroy the player fleet.")
            return
        }
        if (!fleet.isAlive) {
            CommandDeckFeedback.reportError("Fleet is already destroyed.")
            return
        }
        val name = fleet.fullName?.takeIf { it.isNotBlank() } ?: fleet.name ?: "NPC Fleet"
        val fp = fleet.fleetPoints
        val members = fleet.fleetData?.membersListCopy ?: emptyList()
        for (member in members) {
            fleet.removeFleetMemberWithDestructionFlash(member)
        }
        CommandDeckFeedback.reportSuccess("Destroyed $name ($fp FP, ${members.size} ships).")
    }
}
