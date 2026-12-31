package org.starficz.commanddeck.actions

import com.fs.starfarer.api.GameState
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.CampaignUIAPI
import com.fs.starfarer.api.campaign.CargoAPI
import com.fs.starfarer.api.campaign.CoreInteractionListener
import com.fs.starfarer.api.campaign.CoreUITabId
import com.fs.starfarer.api.campaign.FleetDataAPI
import com.fs.starfarer.api.campaign.InteractionDialogAPI
import com.fs.starfarer.api.campaign.InteractionDialogPlugin
import com.fs.starfarer.api.campaign.SectorEntityToken
import com.fs.starfarer.api.campaign.econ.MarketAPI
import com.fs.starfarer.api.campaign.econ.SubmarketAPI
import com.fs.starfarer.api.campaign.rules.MemoryAPI
import com.fs.starfarer.api.combat.EngagementResultAPI
import com.fs.starfarer.api.impl.MusicPlayerPluginImpl
import com.fs.starfarer.api.impl.campaign.ids.Conditions
import com.fs.starfarer.api.impl.campaign.ids.Factions
import com.fs.starfarer.api.impl.campaign.ids.Submarkets
import com.fs.starfarer.api.impl.campaign.submarkets.StoragePlugin
import org.lwjgl.input.Keyboard
import org.starficz.commanddeck.scripts.DeferredDialogScript
import org.starficz.commanddeck.state.CommandDeckFeedback

/**
 * Backend actions for the Storage command and shared remote storage resolution.
 *
 * Defaults to Command Deck's own dedicated, isolated, initially-empty storage vault
 * (pure vanilla Starsector LocationToken + MarketAPI not registered in sector.economy,
 * completely separate from Corvus Abandoned Station and Console Commands, 100% XStream-safe).
 * Players can still optionally switch to any station via Change Station... or Sync with Home.
 */
object StorageActions {
    const val KEY_VAULT_ENTITY = "cmddeck_vault_entity"
    const val KEY_STORAGE_ENTITY_ID = "cmddeck_storage_entity_id"
    const val KEY_STORAGE_MARKET_ID = "cmddeck_storage_market_id"
    const val KEY_STORAGE_SYNC_HOME = "cmddeck_storage_sync_home"
    const val VAULT_MARKET_ID = "cmddeck_storage_market"
    const val VAULT_NAME = "Command Deck Storage"
    const val VAULT_LOCATION_LABEL = "Isolated Vault"
    private const val KEY_HOME_ENTITY_ID = "cmddeck_home_entity_id"

    data class StorageSummary(
        val entity: SectorEntityToken?,
        val market: MarketAPI?,
        val stationName: String,
        val systemName: String,
        val stackCount: Int,
        val shipCount: Int,
        val isFallbackPlayer: Boolean,
        val isDedicatedVault: Boolean = false
    )

    fun isSyncWithHome(): Boolean {
        val sector = Global.getSector() ?: return false
        return sector.persistentData[KEY_STORAGE_SYNC_HOME] as? Boolean ?: false
    }

    fun setSyncWithHome(enabled: Boolean) {
        val sector = Global.getSector()
        if (sector == null) {
            CommandDeckFeedback.reportError("No active campaign sector.")
            return
        }
        sector.persistentData[KEY_STORAGE_SYNC_HOME] = enabled
        val summary = getStorageSummary()
        if (enabled) {
            CommandDeckFeedback.reportSuccess("Sync Storage with Home enabled (active: ${summary.stationName}).")
        } else {
            CommandDeckFeedback.reportSuccess("Sync Storage with Home disabled (active: ${summary.stationName}).")
        }
    }

    fun isUsingDedicatedVault(): Boolean {
        if (Global.getCurrentState() != GameState.CAMPAIGN || Global.getSector() == null) return false
        val entity = resolveStorageEntity(createIfMissing = false)
        return entity == null || entity.market?.id == VAULT_MARKET_ID
    }

    fun resolveStorageEntity(createIfMissing: Boolean = true): SectorEntityToken? {
        if (Global.getCurrentState() != GameState.CAMPAIGN) return null
        val sector = Global.getSector() ?: return null

        // 1. If synced with Home, prefer the Home entity when it has a storage submarket.
        if (isSyncWithHome()) {
            val homeEntityId = sector.persistentData[KEY_HOME_ENTITY_ID] as? String
            if (!homeEntityId.isNullOrBlank()) {
                val homeEntity = sector.getEntityById(homeEntityId)
                if (isValidStorageEntity(homeEntity)) {
                    return homeEntity
                }
            }
        }

        // 2. Explicitly bound real station from persistentData.
        val savedEntityId = sector.persistentData[KEY_STORAGE_ENTITY_ID] as? String
        if (!savedEntityId.isNullOrBlank()) {
            val entity = sector.getEntityById(savedEntityId)
            if (isValidStorageEntity(entity)) return entity
        }
        val savedMarketId = sector.persistentData[KEY_STORAGE_MARKET_ID] as? String
        if (!savedMarketId.isNullOrBlank()) {
            val entity = sector.economy?.getMarket(savedMarketId)?.primaryEntity
            if (isValidStorageEntity(entity)) return entity
        }

        // 3. Default: Command Deck's dedicated isolated empty vault.
        return if (createIfMissing) {
            getOrCreateDedicatedVault()
        } else {
            val existing = sector.persistentData[KEY_VAULT_ENTITY] as? SectorEntityToken
            if (existing != null && isValidStorageEntity(existing)) existing else null
        }
    }

    fun getOrCreateDedicatedVault(): SectorEntityToken? {
        val sector = Global.getSector() ?: return null
        val existing = sector.persistentData[KEY_VAULT_ENTITY] as? SectorEntityToken
        if (existing != null && isValidStorageEntity(existing)) {
            ensureVaultReady(existing)
            return existing
        }

        val hyperspace = sector.hyperspace ?: return null
        val token = hyperspace.createToken(0f, 0f)
        val market = Global.getFactory().createMarket(VAULT_MARKET_ID, VAULT_NAME, 0)
        market.surveyLevel = MarketAPI.SurveyLevel.FULL
        market.primaryEntity = token
        market.factionId = Factions.NEUTRAL
        market.addCondition(Conditions.ABANDONED_STATION)
        market.addSubmarket(Submarkets.SUBMARKET_STORAGE)
        market.isPlanetConditionMarketOnly = false
        // Deliberately NOT added to sector.economy so it stays invisible to Colonies, Market Finder, and economy ticks.

        val storageSub = market.getSubmarket(Submarkets.SUBMARKET_STORAGE)
        (storageSub?.plugin as? StoragePlugin)?.isPlayerPaidToUnlock = true
        storageSub?.cargo?.initMothballedShips(Factions.PLAYER)

        token.name = VAULT_NAME
        token.setFaction(Factions.NEUTRAL)
        token.market = market
        token.memoryWithoutUpdate.set(
            MusicPlayerPluginImpl.KEEP_PLAYING_LOCATION_MUSIC_DURING_ENCOUNTER_MEM_KEY,
            true
        )

        sector.persistentData[KEY_VAULT_ENTITY] = token
        return token
    }

    fun getStorageSubmarket(createIfMissing: Boolean = true): SubmarketAPI? {
        val entity = resolveStorageEntity(createIfMissing = createIfMissing) ?: return null
        return entity.market?.getSubmarket(Submarkets.SUBMARKET_STORAGE)
    }

    fun getStorageCargo(createIfMissing: Boolean = true): CargoAPI? {
        val submarket = getStorageSubmarket(createIfMissing = createIfMissing) ?: return null
        return if (createIfMissing) submarket.cargo else submarket.cargoNullOk
    }

    fun getOrInitStorageShips(factionId: String = Factions.PLAYER): FleetDataAPI? {
        val cargo = getStorageCargo(createIfMissing = true) ?: return null
        if (cargo.mothballedShips == null) {
            cargo.initMothballedShips(factionId)
        }
        return cargo.mothballedShips
    }

    fun getStorageSummary(): StorageSummary {
        val entity = resolveStorageEntity(createIfMissing = false)
        if (entity != null) {
            val market = entity.market
            val isVault = market?.id == VAULT_MARKET_ID
            val submarket = market?.getSubmarket(Submarkets.SUBMARKET_STORAGE)
            val cargo = submarket?.cargoNullOk
            val stacks = cargo?.stacksCopy?.size ?: 0
            val ships = cargo?.mothballedShips?.membersListCopy?.size ?: 0
            val stationName = if (isVault) VAULT_NAME else (market?.name ?: entity.name ?: "Storage")
            val systemName = if (isVault) VAULT_LOCATION_LABEL else (entity.containingLocation?.name ?: "Unknown")
            return StorageSummary(
                entity = entity,
                market = market,
                stationName = stationName,
                systemName = systemName,
                stackCount = stacks,
                shipCount = ships,
                isFallbackPlayer = false,
                isDedicatedVault = isVault
            )
        }
        val sector = Global.getSector()
        if (Global.getCurrentState() == GameState.CAMPAIGN && sector != null) {
            return StorageSummary(
                entity = null,
                market = null,
                stationName = VAULT_NAME,
                systemName = VAULT_LOCATION_LABEL,
                stackCount = 0,
                shipCount = 0,
                isFallbackPlayer = false,
                isDedicatedVault = true
            )
        }
        val fleet = sector?.playerFleet
        return StorageSummary(
            entity = fleet,
            market = null,
            stationName = "Player Fleet (Fallback)",
            systemName = fleet?.containingLocation?.name ?: "Unknown",
            stackCount = fleet?.cargo?.stacksCopy?.size ?: 0,
            shipCount = fleet?.fleetData?.membersListCopy?.size ?: 0,
            isFallbackPlayer = true,
            isDedicatedVault = false
        )
    }

    fun getDockedStorageMarket(): MarketAPI? {
        val market = Global.getSector()?.campaignUI?.currentInteractionDialog?.interactionTarget?.market ?: return null
        return if (market.hasSubmarket(Submarkets.SUBMARKET_STORAGE) && isValidStorageEntity(market.primaryEntity)) {
            market
        } else {
            null
        }
    }

    fun getAvailableStorageMarkets(): List<MarketAPI> {
        val sector = Global.getSector() ?: return emptyList()
        val dockedId = getDockedStorageMarket()?.id
        val currentId = resolveStorageEntity(createIfMissing = false)?.market?.id
        return (sector.economy?.marketsCopy ?: emptyList())
            .asSequence()
            .filter { it.hasSubmarket(Submarkets.SUBMARKET_STORAGE) && isValidStorageEntity(it.primaryEntity) }
            .sortedWith(
                compareBy<MarketAPI>(
                    { if (it.id == dockedId) 0 else 1 },
                    { if (it.id == currentId) 0 else 1 },
                    { if (it.hasCondition(Conditions.ABANDONED_STATION)) 0 else 1 },
                    { it.name?.lowercase() ?: "" }
                )
            )
            .toList()
    }

    /**
     * Public hook function wired to CommandDeckHooks.onOpenStorage.
     * Closes Command Deck and opens either the isolated vault's direct CoreUI Storage transfer screen
     * (Survival-Mode safe, 0 tariff, Cargo + Mothballed Ships) or the bound station interaction dialog.
     */
    fun openRemoteStorage() {
        val sector = Global.getSector()
        if (Global.getCurrentState() != GameState.CAMPAIGN || sector == null || sector.playerFleet == null) {
            CommandDeckFeedback.reportError("No active campaign.")
            return
        }
        val ui = sector.campaignUI
        if (ui == null) {
            CommandDeckFeedback.reportError("Campaign UI is unavailable.")
            return
        }
        if (ui.currentInteractionDialog != null) {
            CommandDeckFeedback.reportError("Dismiss the active dialog before opening remote storage.")
            return
        }
        val entity = resolveStorageEntity()
        if (entity == null) {
            CommandDeckFeedback.reportError("No Storage target available.")
            return
        }

        val isVault = entity.market?.id == VAULT_MARKET_ID
        val submarket = entity.market?.getSubmarket(Submarkets.SUBMARKET_STORAGE)
        val plugin = submarket?.plugin
        if (plugin is StoragePlugin && !plugin.isPlayerPaidToUnlock) {
            plugin.isPlayerPaidToUnlock = true
        }
        if (isVault) {
            ensureVaultReady(entity)
        }

        val stationName = if (isVault) VAULT_NAME else (entity.market?.name ?: entity.name ?: "Storage")
        CommandDeckFeedback.reportSuccess("Opening remote storage at $stationName.")
        DeferredDialogScript.scheduleAfterClose(delayFrames = 1) {
            val activeUi = Global.getSector()?.campaignUI ?: return@scheduleAfterClose
            val openAction: (CampaignUIAPI) -> Unit = { targetUi ->
                if (isVault) {
                    targetUi.showInteractionDialog(VaultStorageDialogPlugin(), entity)
                } else {
                    targetUi.showInteractionDialog(entity)
                }
            }
            if (activeUi.isShowingDialog || activeUi.isShowingMenu) {
                DeferredDialogScript.schedule(delayFrames = 2) {
                    val retryUi = Global.getSector()?.campaignUI ?: return@schedule
                    if (!retryUi.isShowingDialog) {
                        openAction(retryUi)
                    }
                }
            } else {
                openAction(activeUi)
            }
        }
    }

    fun useDedicatedVault(migrateContents: Boolean = true) {
        val sector = Global.getSector()
        if (sector == null) {
            CommandDeckFeedback.reportError("No active campaign sector.")
            return
        }
        val oldEntity = resolveStorageEntity(createIfMissing = false)
        val oldCargo = oldEntity?.market?.getSubmarket(Submarkets.SUBMARKET_STORAGE)?.cargoNullOk
        val hasItemsToMigrate = migrateContents && oldCargo != null &&
            (oldCargo.stacksCopy.isNotEmpty() || (oldCargo.mothballedShips?.membersListCopy?.isNotEmpty() == true))
        val (movedStacks, movedShips) = if (hasItemsToMigrate) {
            val vaultEntity = getOrCreateDedicatedVault()
            if (vaultEntity == null) {
                CommandDeckFeedback.reportError("Could not initialize dedicated storage vault.")
                return
            }
            val newCargo = vaultEntity.market?.getSubmarket(Submarkets.SUBMARKET_STORAGE)?.cargo
            if (newCargo != null && oldCargo !== newCargo) {
                migrateStorageContents(oldCargo, newCargo, Factions.PLAYER)
            } else {
                0 to 0
            }
        } else {
            0 to 0
        }

        sector.persistentData.remove(KEY_STORAGE_ENTITY_ID)
        sector.persistentData.remove(KEY_STORAGE_MARKET_ID)
        if (isSyncWithHome()) {
            sector.persistentData[KEY_STORAGE_SYNC_HOME] = false
        }

        val migratedNote = if (movedStacks > 0 || movedShips > 0) {
            " (migrated $movedStacks cargo stacks, $movedShips ships)"
        } else {
            ""
        }
        CommandDeckFeedback.reportSuccess("Storage set to $VAULT_NAME$migratedNote.")
    }

    fun setStorageStation(targetMarket: MarketAPI, migrateContents: Boolean = true) {
        val sector = Global.getSector()
        if (sector == null) {
            CommandDeckFeedback.reportError("No active campaign sector.")
            return
        }
        if (!targetMarket.hasSubmarket(Submarkets.SUBMARKET_STORAGE)) {
            CommandDeckFeedback.reportError("${targetMarket.name} has no Storage submarket.")
            return
        }
        val targetEntity = targetMarket.primaryEntity
        if (targetEntity == null || !isValidStorageEntity(targetEntity)) {
            CommandDeckFeedback.reportError("${targetMarket.name} has no valid primary station entity.")
            return
        }

        val oldEntity = resolveStorageEntity(createIfMissing = false)
        val oldCargo = oldEntity?.market?.getSubmarket(Submarkets.SUBMARKET_STORAGE)?.cargoNullOk

        val newSubmarket = targetMarket.getSubmarket(Submarkets.SUBMARKET_STORAGE)
        val newCargo = newSubmarket?.cargo
        if (newCargo == null) {
            CommandDeckFeedback.reportError("Could not access Storage cargo at ${targetMarket.name}.")
            return
        }

        val newPlugin = newSubmarket.plugin
        if (newPlugin is StoragePlugin && !newPlugin.isPlayerPaidToUnlock) {
            newPlugin.isPlayerPaidToUnlock = true
        }

        val (movedStacks, movedShips) = if (migrateContents && oldCargo != null && oldCargo !== newCargo) {
            migrateStorageContents(oldCargo, newCargo, targetMarket.factionId ?: Factions.PLAYER)
        } else {
            0 to 0
        }

        // Persist only plain Strings and disable Home sync if the user chose a specific station.
        sector.persistentData[KEY_STORAGE_ENTITY_ID] = targetEntity.id
        sector.persistentData[KEY_STORAGE_MARKET_ID] = targetMarket.id
        if (isSyncWithHome()) {
            sector.persistentData[KEY_STORAGE_SYNC_HOME] = false
        }

        val migratedNote = if (movedStacks > 0 || movedShips > 0) {
            " (migrated $movedStacks cargo stacks, $movedShips ships)"
        } else {
            ""
        }
        CommandDeckFeedback.reportSuccess("Storage station set to ${targetMarket.name}$migratedNote.")
    }

    fun clearStoredCargo() {
        val summary = getStorageSummary()
        if (summary.isFallbackPlayer) {
            CommandDeckFeedback.reportError("No station storage configured.")
            return
        }
        val cargo = getStorageCargo(createIfMissing = false)
        if (cargo == null) {
            CommandDeckFeedback.reportSuccess("No stored cargo at ${summary.stationName}.")
            return
        }
        val stackCount = cargo.stacksCopy.size
        cargo.clear()
        CommandDeckFeedback.reportSuccess("Cleared $stackCount cargo stacks from ${summary.stationName} storage.")
    }

    fun clearStoredShips() {
        val summary = getStorageSummary()
        if (summary.isFallbackPlayer) {
            CommandDeckFeedback.reportError("No station storage configured.")
            return
        }
        val cargo = getStorageCargo(createIfMissing = false)
        val ships = cargo?.mothballedShips
        if (ships == null) {
            CommandDeckFeedback.reportSuccess("No stored ships at ${summary.stationName}.")
            return
        }
        val count = ships.membersListCopy.size
        ships.clear()
        CommandDeckFeedback.reportSuccess("Cleared $count stored ships from ${summary.stationName} storage.")
    }

    private fun migrateStorageContents(
        oldCargo: CargoAPI,
        newCargo: CargoAPI,
        destFactionId: String
    ): Pair<Int, Int> {
        var movedStacks = 0
        var movedShips = 0
        val oldStacks = oldCargo.stacksCopy
        if (oldStacks.isNotEmpty()) {
            movedStacks = oldStacks.size
            newCargo.addAll(oldCargo, false)
            oldCargo.clear()
        }
        val oldShips = oldCargo.mothballedShips
        if (oldShips != null) {
            val members = oldShips.membersListCopy
            if (members.isNotEmpty()) {
                if (newCargo.mothballedShips == null) {
                    newCargo.initMothballedShips(destFactionId)
                }
                val destShips = newCargo.mothballedShips
                if (destShips != null) {
                    for (member in members) {
                        oldShips.removeFleetMember(member)
                        destShips.addFleetMember(member)
                        movedShips++
                    }
                }
            }
        }
        return movedStacks to movedShips
    }

    private fun ensureVaultReady(entity: SectorEntityToken) {
        val sub = entity.market?.getSubmarket(Submarkets.SUBMARKET_STORAGE) ?: return
        (sub.plugin as? StoragePlugin)?.isPlayerPaidToUnlock = true
        val cargo = sub.cargo
        if (cargo != null && cargo.mothballedShips == null) {
            cargo.initMothballedShips(Factions.PLAYER)
        }
    }

    private fun isValidStorageEntity(entity: SectorEntityToken?): Boolean {
        if (entity == null || !entity.isAlive) return false
        val market = entity.market ?: return false
        return market.hasSubmarket(Submarkets.SUBMARKET_STORAGE)
    }

    /**
     * Ephemeral (never serialized) dialog wrapper that immediately opens vanilla's CoreUI
     * Cargo/Storage transfer view for Command Deck's isolated vault and dismisses when closed.
     */
    private class VaultStorageDialogPlugin : InteractionDialogPlugin {
        private var dialog: InteractionDialogAPI? = null

        override fun init(dialog: InteractionDialogAPI) {
            this.dialog = dialog
            dialog.optionPanel.clearOptions()
            dialog.optionPanel.addOption("Leave", OPTION_LEAVE)
            dialog.optionPanel.setShortcut(OPTION_LEAVE, Keyboard.KEY_ESCAPE, false, false, false, true)
            dialog.visualPanel.showCore(
                CoreUITabId.CARGO,
                dialog.interactionTarget,
                CampaignUIAPI.CoreUITradeMode.OPEN,
                CoreInteractionListener { dialog.dismiss() }
            )
        }

        override fun optionSelected(optionText: String?, optionData: Any?) {
            if (optionData == OPTION_LEAVE) {
                dialog?.dismiss()
            }
        }

        override fun optionMousedOver(optionText: String?, optionData: Any?) {}

        override fun advance(amount: Float) {}

        override fun backFromEngagement(battleResult: EngagementResultAPI?) {}

        override fun getContext(): Any? = null

        override fun getMemoryMap(): MutableMap<String, MemoryAPI>? = null

        companion object {
            private const val OPTION_LEAVE = "cmddeck_vault_leave"
        }
    }
}
