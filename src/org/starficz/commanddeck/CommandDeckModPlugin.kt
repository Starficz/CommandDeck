package org.starficz.commanddeck

import com.fs.starfarer.api.BaseModPlugin
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.impl.campaign.rulecmd.CommandDeckDebugDialogs
import org.starficz.commanddeck.actions.ColonyActions
import org.starficz.commanddeck.actions.FleetActions
import org.starficz.commanddeck.actions.OfficerActions
import org.starficz.commanddeck.actions.PlayerActions
import org.starficz.commanddeck.actions.SectorActions
import org.starficz.commanddeck.actions.StorageActions
import org.starficz.commanddeck.scripts.PersistentCheatScripts
import org.starficz.commanddeck.state.CommandDeckHooks
import org.starficz.starui.StarUIManager

/**
 * Entry point for Command Deck.
 *
 * XStream save safety invariant:
 * This mod never attaches non-transient scripts, listeners, CampaignPlugins, UI panels, or StarUI
 * objects to SectorAPI / CampaignEngine / persistentData. Only plain primitive/string values (such
 * as persistent cheat toggles, OP bonus values, or Home bookmarks) and vanilla LocationToken
 * references for the isolated storage vault may be written to persistentData, and any runtime
 * helper scripts are re-attached via addTransientScript in onGameLoad.
 */
class CommandDeckModPlugin : BaseModPlugin() {
    override fun onApplicationLoad() {
        requireMinimumStarUILib()
        CommandDeckDebugDialogs.isEnabled = false
        if (Global.getSettings().modManager.isModEnabled("lunalib")) {
            LunaSettingsBridge.init()
        }
        registerHooks()
        StarUIManager.registerPlugin(CommandDeckUIPlugin)
        Global.getLogger(CommandDeckModPlugin::class.java).info(
            "Command Deck registered StarUI plugin (hotkey: ${CommandDeckController.HOTKEY_LABEL})"
        )
    }

    private fun requireMinimumStarUILib() {
        try {
            // SkillTooltip is a public StarUILib API introduced in 1.0.0-alpha.5.
            Class.forName(
                "org.starficz.starui.components.SkillTooltip",
                false,
                CommandDeckModPlugin::class.java.classLoader
            )
        } catch (_: ClassNotFoundException) {
            val found = Global.getSettings()?.modManager?.getModSpec("staruilib")?.version ?: "unknown"
            throw RuntimeException(
                "Command Deck requires StarUILib 1.0.0-alpha.5 or newer (found $found). Please update StarUILib."
            )
        }
    }

    override fun onGameLoad(newGame: Boolean) {
        if (Global.getSettings().modManager.isModEnabled("lunalib")) {
            LunaSettingsBridge.init()
        }
        CommandDeckController.resetForGameLoad()
        CommandDeckHooks.onGameLoadRestore?.invoke()
    }

    private fun registerHooks() {
        CommandDeckHooks.onResupplyAndRepair = { PlayerActions.resupplyAndRepairFleet() }
        CommandDeckHooks.onOpenStorage = { StorageActions.openRemoteStorage() }
        CommandDeckHooks.onGoHome = { SectorActions.goHome() }
        CommandDeckHooks.canGoHomeReason = { SectorActions.canGoHomeReason() }
        CommandDeckHooks.onOpenMarket = { market -> ColonyActions.openMarketRemote(market) }
        CommandDeckHooks.onRespecPlayer = { OfficerActions.confirmRespecPlayer() }
        CommandDeckHooks.onGameLoadRestore = {
            PersistentCheatScripts.restoreFromPersistentData()
            FleetActions.restoreOrdnancePointBonus()
        }
    }
}
