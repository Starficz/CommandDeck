package org.starficz.commanddeck.actions

import com.fs.starfarer.api.GameState
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.CampaignFleetAPI
import com.fs.starfarer.api.campaign.CargoAPI.CargoItemType
import com.fs.starfarer.api.campaign.CargoStackAPI
import com.fs.starfarer.api.campaign.FleetAssignment
import com.fs.starfarer.api.campaign.JumpPointAPI
import com.fs.starfarer.api.campaign.LocationAPI
import com.fs.starfarer.api.campaign.PlanetAPI
import com.fs.starfarer.api.campaign.SectorEntityToken
import com.fs.starfarer.api.campaign.StarSystemAPI
import com.fs.starfarer.api.campaign.SubmarketPlugin.TransferAction
import com.fs.starfarer.api.campaign.econ.MarketAPI
import com.fs.starfarer.api.campaign.econ.MarketAPI.SurveyLevel
import com.fs.starfarer.api.campaign.econ.SubmarketAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.impl.campaign.ids.Conditions
import com.fs.starfarer.api.impl.campaign.ids.Factions
import com.fs.starfarer.api.impl.campaign.ids.Submarkets
import com.fs.starfarer.api.impl.campaign.ids.Tags
import com.fs.starfarer.api.impl.campaign.intel.bases.LuddicPathBaseIntel
import com.fs.starfarer.api.impl.campaign.intel.bases.PirateBaseIntel
import com.fs.starfarer.api.impl.campaign.submarkets.BaseSubmarketPlugin
import com.fs.starfarer.api.util.Misc
import org.lazywizard.lazylib.MathUtils
import org.lwjgl.util.vector.Vector2f
import org.starficz.commanddeck.scripts.DeferredDialogScript
import org.starficz.commanddeck.scripts.PersistentCheatScripts
import org.starficz.commanddeck.state.CommandDeckFeedback
import org.starficz.commanddeck.state.CommandDeckHooks
import org.starficz.commanddeck.ui.formatFactionName
import org.starficz.starui.vanilla.VanillaColors
import java.awt.Color
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Backend actions and queries for Domain 6: Sector & Navigation
 * (`Jump`, `GoTo`, `SetHome`, `Home`, `ShowLoc`, `Survey`, `PlanetList`, `FindItem`, `FindShip`,
 * and elevated `list bases` Hidden Bases Locator).
 */
object SectorActions {
    private const val HOME_NEARBY_CUTOFF_SQ = 300f * 300f

    private val ENTITY_BLACKLIST = setOf(
        "orbital_junk",
        "magiclib_campaign_trail_custom_entity",
        "nex_mining_gui_dummy",
        "luna_campaign_renderer"
    )

    private val RUINS_CONDITIONS = setOf(
        Conditions.RUINS_SCATTERED,
        Conditions.RUINS_WIDESPREAD,
        Conditions.RUINS_EXTENSIVE,
        Conditions.RUINS_VAST
    )

    private val ORE_CONDITIONS = setOf(
        Conditions.ORE_SPARSE,
        Conditions.ORE_MODERATE,
        Conditions.ORE_ABUNDANT,
        Conditions.ORE_RICH,
        Conditions.ORE_ULTRARICH,
        Conditions.RARE_ORE_SPARSE,
        Conditions.RARE_ORE_MODERATE,
        Conditions.RARE_ORE_ABUNDANT,
        Conditions.RARE_ORE_RICH,
        Conditions.RARE_ORE_ULTRARICH
    )

    private val VOLATILES_CONDITIONS = setOf(
        Conditions.VOLATILES_TRACE,
        Conditions.VOLATILES_DIFFUSE,
        Conditions.VOLATILES_ABUNDANT,
        Conditions.VOLATILES_PLENTIFUL
    )

    private val ORGANICS_CONDITIONS = setOf(
        Conditions.ORGANICS_TRACE,
        Conditions.ORGANICS_COMMON,
        Conditions.ORGANICS_ABUNDANT,
        Conditions.ORGANICS_PLENTIFUL
    )

    private val FARMLAND_CONDITIONS = setOf(
        Conditions.FARMLAND_POOR,
        Conditions.FARMLAND_ADEQUATE,
        Conditions.FARMLAND_RICH,
        Conditions.FARMLAND_BOUNTIFUL
    )

    data class LocationTelemetry(
        val locationName: String,
        val isHyperspace: Boolean,
        val localX: Int,
        val localY: Int,
        val hyperX: Int,
        val hyperY: Int,
        val homeLabel: String?
    )

    data class SystemRow(
        val system: StarSystemAPI,
        val id: String,
        val name: String,
        val isCore: Boolean,
        val distLY: Float,
        val unsurveyedCount: Int,
        val planetCount: Int,
        val marketCount: Int,
        val starType: String
    )

    enum class EntityCategory(val id: String, val label: String) {
        ALL("all", "All"),
        PLANETS("planets", "Planets"),
        STATIONS("stations", "Stations"),
        GATES_JUMPS("gates", "Gates/Jumps"),
        WRECKS("wrecks", "Wrecks"),
        FLEETS("fleets", "Fleets")
    }

    data class LocalEntityRow(
        val entity: SectorEntityToken,
        val id: String,
        val name: String,
        val kindLabel: String,
        val category: EntityCategory,
        val dist: Float,
        val factionName: String?
    )

    data class PlanetRow(
        val planet: PlanetAPI,
        val id: String,
        val name: String,
        val typeName: String,
        val system: StarSystemAPI,
        val systemName: String,
        val isStar: Boolean,
        val hazardPct: Int,
        val isInhabited: Boolean,
        val isSurveyed: Boolean,
        val statusLabel: String,
        val distLY: Float,
        val conditionIds: Set<String>,
        val conditionNames: List<String>
    )

    enum class FinderKind(val id: String, val label: String) {
        COMMODITY("commodity", "Commodity"),
        WEAPON("weapon", "Weapon"),
        WING("wing", "Fighter Wing"),
        SHIP("ship", "Ship Hull"),
        SPECIAL("special", "Special Item")
    }

    data class FinderCatalogEntry(
        val id: String,
        val name: String,
        val subtitle: String
    )

    data class MarketHitRow(
        val id: String,
        val market: MarketAPI,
        val submarket: SubmarketAPI,
        val marketName: String,
        val submarketName: String,
        val factionName: String,
        val factionColor: Color,
        val system: StarSystemAPI?,
        val systemName: String,
        val sameSystem: Boolean,
        val distLY: Float,
        val localDist: Float,
        val qty: Int,
        val price: Int,
        val isFree: Boolean,
        val isIllegal: Boolean
    )

    data class HiddenBaseRow(
        val id: String,
        val typeLabel: String,
        val isPirate: Boolean,
        val typeColor: Color,
        val baseName: String,
        val intelTitle: String,
        val system: StarSystemAPI?,
        val systemName: String,
        val targetName: String?,
        val distLY: Float,
        val entity: SectorEntityToken?
    )

    // -------------------------------------------------------------------------
    // Telemetry & Guards (ShowLoc)
    // -------------------------------------------------------------------------

    fun getLocationTelemetry(): LocationTelemetry {
        val sector = Global.getSector()
        val player = sector?.playerFleet
        val loc = player?.containingLocation
        val local = player?.location ?: Vector2f(0f, 0f)
        val hyper = player?.locationInHyperspace ?: Vector2f(0f, 0f)
        return LocationTelemetry(
            locationName = loc?.name ?: "Unknown",
            isHyperspace = loc?.isHyperspace == true,
            localX = local.x.roundToInt(),
            localY = local.y.roundToInt(),
            hyperX = hyper.x.roundToInt(),
            hyperY = hyper.y.roundToInt(),
            homeLabel = getHomeLabel()
        )
    }

    fun teleportBlockReason(): String? {
        if (Global.getCurrentState() != GameState.CAMPAIGN) return "Campaign not active"
        val sector = Global.getSector() ?: return "Campaign not active"
        if (sector.playerFleet == null) return "Player fleet unavailable"
        if (sector.campaignUI?.currentInteractionDialog != null) {
            return "Dismiss dialog before teleporting"
        }
        return null
    }

    fun getHomeLabel(): String? {
        val data = Global.getSector()?.persistentData ?: return null
        val locId = data[PersistentCheatScripts.KEY_HOME_LOC_ID] as? String
        if (locId.isNullOrBlank()) return null
        val label = data[PersistentCheatScripts.KEY_HOME_LABEL] as? String
        return label?.takeIf { it.isNotBlank() } ?: locId
    }

    fun canGoHomeReason(): String? {
        teleportBlockReason()?.let { return it }
        val data = Global.getSector()?.persistentData ?: return "No Home set"
        val locId = data[PersistentCheatScripts.KEY_HOME_LOC_ID] as? String
        if (locId.isNullOrBlank()) return "No Home set"
        if (resolveLocationById(locId) == null) return "Saved Home location no longer exists"
        return null
    }

    fun canGoToWaypointReason(): String? {
        teleportBlockReason()?.let { return it }
        val player = Global.getSector()?.playerFleet ?: return "Player fleet unavailable"
        if (player.moveDestination == null) return "No move destination"
        return null
    }

    // -------------------------------------------------------------------------
    // SetHome, Home, Jump, GoTo (all keep Cheat Menu OPEN!)
    // -------------------------------------------------------------------------

    fun setHomeHere() {
        val sector = Global.getSector()
        val player = sector?.playerFleet
        val loc = player?.containingLocation
        if (sector == null || player == null || loc == null) {
            CommandDeckFeedback.reportError("No active campaign location.")
            return
        }

        val interacted = sector.campaignUI?.currentInteractionDialog?.interactionTarget
        if (interacted != null && interacted.containingLocation != null && interacted != player) {
            setHomeToEntity(interacted)
            return
        }

        val playerPos = player.location
        val candidates = ArrayList<SectorEntityToken>()
        candidates.addAll(loc.getEntitiesWithTag(Tags.STATION))
        candidates.addAll(loc.getEntitiesWithTag(Tags.COMM_RELAY))
        candidates.addAll(loc.getEntitiesWithTag(Tags.PLANET))

        var nearest: SectorEntityToken? = null
        var bestDistSq = HOME_NEARBY_CUTOFF_SQ
        for (candidate in candidates) {
            if (candidate == player) continue
            val dSq = MathUtils.getDistanceSquared(playerPos, candidate.location)
            if (dSq < bestDistSq) {
                bestDistSq = dSq
                nearest = candidate
            }
        }

        if (nearest != null) {
            setHomeToEntity(nearest)
            return
        }

        val x = playerPos.x
        val y = playerPos.y
        val label = "${loc.name} (${x.roundToInt()}, ${y.roundToInt()})"
        saveHomePrimitives(loc.id, null, x, y, label)
        CommandDeckFeedback.reportSuccess("Home set to $label.")
    }

    fun setHomeToEntity(entity: SectorEntityToken) {
        val loc = entity.containingLocation
        if (loc == null) {
            CommandDeckFeedback.reportError("Entity has no valid location.")
            return
        }
        val entityName = entity.fullName?.takeIf { it.isNotBlank() } ?: entity.name ?: entity.id ?: "Entity"
        val label = "$entityName (${loc.name})"
        saveHomePrimitives(loc.id, entity.id, entity.location.x, entity.location.y, label)
        CommandDeckFeedback.reportSuccess("Home set to $label.")
    }

    private fun saveHomePrimitives(
        locId: String,
        entityId: String?,
        x: Float,
        y: Float,
        label: String
    ) {
        val data = Global.getSector()?.persistentData ?: return
        data[PersistentCheatScripts.KEY_HOME_LOC_ID] = locId
        if (!entityId.isNullOrBlank()) {
            data[PersistentCheatScripts.KEY_HOME_ENTITY_ID] = entityId
        } else {
            data.remove(PersistentCheatScripts.KEY_HOME_ENTITY_ID)
        }
        data[PersistentCheatScripts.KEY_HOME_X] = x
        data[PersistentCheatScripts.KEY_HOME_Y] = y
        data[PersistentCheatScripts.KEY_HOME_LABEL] = label
    }

    fun goHome() {
        canGoHomeReason()?.let {
            CommandDeckFeedback.reportError(it)
            return
        }
        val sector = Global.getSector() ?: return
        val data = sector.persistentData
        val locId = data[PersistentCheatScripts.KEY_HOME_LOC_ID] as? String ?: return
        val entityId = data[PersistentCheatScripts.KEY_HOME_ENTITY_ID] as? String
        val savedX = (data[PersistentCheatScripts.KEY_HOME_X] as? Number)?.toFloat() ?: 0f
        val savedY = (data[PersistentCheatScripts.KEY_HOME_Y] as? Number)?.toFloat() ?: 0f
        val label = getHomeLabel() ?: locId

        val destLoc = resolveLocationById(locId)
        if (destLoc == null) {
            CommandDeckFeedback.reportError("Saved Home location no longer exists.")
            return
        }

        val resolvedEntity = if (!entityId.isNullOrBlank()) {
            destLoc.getEntityById(entityId) ?: sector.getEntityById(entityId)
        } else {
            null
        }

        val targetCoords: Vector2f
        val assignToken: SectorEntityToken
        if (resolvedEntity != null && resolvedEntity.containingLocation == destLoc) {
            if (resolvedEntity is PlanetAPI && resolvedEntity.isStar) {
                targetCoords = safeStarCoronaPoint(resolvedEntity)
                assignToken = destLoc.createToken(targetCoords.x, targetCoords.y)
            } else {
                targetCoords = Vector2f(resolvedEntity.location.x, resolvedEntity.location.y)
                assignToken = resolvedEntity
            }
        } else {
            targetCoords = Vector2f(savedX, savedY)
            assignToken = destLoc.createToken(savedX, savedY)
        }

        transferPlayerFleet(destLoc, targetCoords, assignToken)
        CommandDeckFeedback.reportSuccess("Teleported to Home: $label.")
    }

    fun jumpToSystem(system: StarSystemAPI) {
        teleportBlockReason()?.let {
            CommandDeckFeedback.reportError(it)
            return
        }
        val player = Global.getSector()?.playerFleet ?: return
        if (player.containingLocation == system) {
            CommandDeckFeedback.reportSuccess("Already in ${system.name}.")
            return
        }

        val star = system.star
        val coords = if (star != null) {
            safeStarCoronaPoint(star)
        } else {
            Vector2f(0f, 0f)
        }
        val token = system.createToken(coords.x, coords.y)
        transferPlayerFleet(system, coords, token)
        CommandDeckFeedback.reportSuccess("Jumped to ${system.name}.")
    }

    fun jumpToHyperspace() {
        teleportBlockReason()?.let {
            CommandDeckFeedback.reportError(it)
            return
        }
        val sector = Global.getSector() ?: return
        val player = sector.playerFleet ?: return
        val hyper = sector.hyperspace
        if (hyper == null) {
            CommandDeckFeedback.reportError("Hyperspace location unavailable.")
            return
        }
        if (player.containingLocation?.isHyperspace == true) {
            CommandDeckFeedback.reportSuccess("Already in Hyperspace.")
            return
        }

        val currentSystem = player.containingLocation as? StarSystemAPI
        val anchor = currentSystem?.hyperspaceAnchor
        val destToken = anchor ?: hyper.createToken(
            player.locationInHyperspace.x,
            player.locationInHyperspace.y
        )
        transferPlayerFleet(hyper, destToken.location, destToken)
        CommandDeckFeedback.reportSuccess("Jumped to Hyperspace.")
    }

    fun goToEntity(entity: SectorEntityToken) {
        teleportBlockReason()?.let {
            CommandDeckFeedback.reportError(it)
            return
        }
        val player = Global.getSector()?.playerFleet ?: return
        if (entity == player) {
            CommandDeckFeedback.reportSuccess("Already at player fleet.")
            return
        }
        val destLoc = entity.containingLocation
        if (destLoc == null) {
            CommandDeckFeedback.reportError("Target entity has no valid location.")
            return
        }

        val coords: Vector2f
        val assignTarget: SectorEntityToken
        if (entity is PlanetAPI && entity.isStar) {
            coords = safeStarCoronaPoint(entity)
            assignTarget = destLoc.createToken(coords.x, coords.y)
        } else {
            coords = Vector2f(entity.location.x, entity.location.y)
            assignTarget = entity
        }

        transferPlayerFleet(destLoc, coords, assignTarget)
        val display = entity.fullName?.takeIf { it.isNotBlank() } ?: entity.name ?: entity.id
        CommandDeckFeedback.reportSuccess("Teleported to $display.")
    }

    fun goToWaypoint() {
        canGoToWaypointReason()?.let {
            CommandDeckFeedback.reportError(it)
            return
        }
        val player = Global.getSector()?.playerFleet ?: return
        val dest = player.moveDestination ?: return
        player.setLocation(dest.x, dest.y)
        player.setNoEngaging(2.0f)
        player.clearAssignments()
        CommandDeckFeedback.reportSuccess(
            "Teleported to waypoint (${dest.x.roundToInt()}, ${dest.y.roundToInt()})."
        )
    }

    fun goToCoordinates(x: Float, y: Float) {
        teleportBlockReason()?.let {
            CommandDeckFeedback.reportError(it)
            return
        }
        val player = Global.getSector()?.playerFleet ?: return
        val loc = player.containingLocation ?: return
        val token = loc.createToken(x, y)
        player.setLocation(x, y)
        player.setNoEngaging(2.0f)
        player.clearAssignments()
        player.addAssignment(FleetAssignment.GO_TO_LOCATION, token, 1f)
        CommandDeckFeedback.reportSuccess("Teleported to (${x.roundToInt()}, ${y.roundToInt()}).")
    }

    private fun safeStarCoronaPoint(star: PlanetAPI): Vector2f {
        val corona = star.spec?.coronaSize ?: 0f
        val safeDist = 2f * (star.radius + corona) + 200f
        val center = star.location ?: Vector2f(0f, 0f)
        return MathUtils.getRandomPointOnCircumference(center, safeDist)
    }

    private fun transferPlayerFleet(
        destLoc: LocationAPI,
        coords: Vector2f,
        assignToken: SectorEntityToken
    ) {
        val sector = Global.getSector() ?: return
        val player = sector.playerFleet ?: return
        val prevLoc = player.containingLocation
        if (prevLoc != destLoc) {
            prevLoc?.removeEntity(player)
            destLoc.addEntity(player)
            sector.currentLocation = destLoc
        }
        player.setLocation(coords.x, coords.y)
        player.setNoEngaging(2.0f)
        player.clearAssignments()
        player.addAssignment(FleetAssignment.GO_TO_LOCATION, assignToken, 1f)
    }

    private fun resolveLocationById(locId: String): LocationAPI? {
        val sector = Global.getSector() ?: return null
        val hyper = sector.hyperspace
        if (hyper != null && hyper.id == locId) return hyper
        return sector.starSystems.firstOrNull { it.id == locId }
    }

    // -------------------------------------------------------------------------
    // Survey
    // -------------------------------------------------------------------------

    fun countUnsurveyedInLocation(loc: LocationAPI?): Int {
        if (loc == null) return 0
        var count = 0
        for (entity in loc.allEntities) {
            if (entity is PlanetAPI && entity.isStar) continue
            val market = entity.market ?: continue
            if (market.surveyLevel != SurveyLevel.FULL) {
                count++
            }
        }
        return count
    }

    fun countUnsurveyedInSector(): Int {
        val sector = Global.getSector() ?: return 0
        var total = 0
        for (system in sector.starSystems) {
            total += countUnsurveyedInLocation(system)
        }
        return total
    }

    fun surveyCurrentSystem() {
        val loc = Global.getSector()?.currentLocation
        if (loc == null) {
            CommandDeckFeedback.reportError("No active location.")
            return
        }
        surveyLocation(loc, withNotification = false)
    }

    fun surveyLocation(loc: LocationAPI, withNotification: Boolean = false) {
        var count = 0
        for (entity in loc.allEntities) {
            if (entity is PlanetAPI && entity.isStar) continue
            val market = entity.market ?: continue
            if (market.surveyLevel != SurveyLevel.FULL) {
                Misc.setFullySurveyed(market, null, withNotification)
                count++
            }
        }
        if (count == 0) {
            CommandDeckFeedback.reportSuccess("All surveyable bodies in ${loc.name} are already surveyed.")
        } else {
            CommandDeckFeedback.reportSuccess("Surveyed $count planets in ${loc.name}.")
        }
    }

    fun surveySector() {
        val sector = Global.getSector()
        if (sector == null) {
            CommandDeckFeedback.reportError("No active sector.")
            return
        }
        var totalPlanets = 0
        var touchedSystems = 0
        for (system in sector.starSystems) {
            var sysCount = 0
            for (entity in system.allEntities) {
                if (entity is PlanetAPI && entity.isStar) continue
                val market = entity.market ?: continue
                if (market.surveyLevel != SurveyLevel.FULL) {
                    // Always false for sector-wide survey to avoid flooding 200+ intel messages.
                    Misc.setFullySurveyed(market, null, false)
                    sysCount++
                }
            }
            if (sysCount > 0) {
                totalPlanets += sysCount
                touchedSystems++
            }
        }
        if (totalPlanets == 0) {
            CommandDeckFeedback.reportSuccess("Every surveyable planet in the sector is already surveyed.")
        } else {
            CommandDeckFeedback.reportSuccess("Surveyed $totalPlanets planets across $touchedSystems systems.")
        }
    }

    fun surveyPlanet(planet: PlanetAPI) {
        val market = planet.market
        if (planet.isStar || market == null) {
            CommandDeckFeedback.reportError("${planet.name} cannot be surveyed.")
            return
        }
        if (market.surveyLevel == SurveyLevel.FULL) {
            CommandDeckFeedback.reportSuccess("${planet.name} is already fully surveyed.")
            return
        }
        Misc.setFullySurveyed(market, null, false)
        CommandDeckFeedback.reportSuccess("Surveyed ${planet.name}.")
    }

    // -------------------------------------------------------------------------
    // Mode 6A Queries: Star Systems & Current Location Entities
    // -------------------------------------------------------------------------

    fun listStarSystems(): List<SystemRow> {
        val sector = Global.getSector() ?: return emptyList()
        val player = sector.playerFleet ?: return emptyList()
        val playerHyper = player.locationInHyperspace

        val marketsBySystem = HashMap<StarSystemAPI, Int>()
        for (market in sector.economy.marketsCopy) {
            val sys = market.starSystem ?: continue
            if (!market.isPlanetConditionMarketOnly) {
                marketsBySystem[sys] = (marketsBySystem[sys] ?: 0) + 1
            }
        }

        val rows = ArrayList<SystemRow>(sector.starSystems.size)
        for (system in sector.starSystems) {
            val isCore = system.hasTag(Tags.THEME_CORE) ||
                system.hasTag(Tags.THEME_CORE_POPULATED) ||
                system.hasTag(Tags.THEME_CORE_UNPOPULATED)
            val dist = if (player.containingLocation == system) {
                0f
            } else {
                Misc.getDistanceLY(playerHyper, system.location)
            }
            var unsurveyed = 0
            var planets = 0
            for (p in system.planets) {
                if (p.isStar) continue
                planets++
                val m = p.market
                if (m != null && m.surveyLevel != SurveyLevel.FULL) {
                    unsurveyed++
                }
            }
            val starType = system.star?.typeNameWithWorld ?: if (system.isNebula) "Nebula" else "No Primary Star"
            rows.add(
                SystemRow(
                    system = system,
                    id = system.id,
                    name = system.baseName ?: system.name ?: system.id,
                    isCore = isCore,
                    distLY = dist,
                    unsurveyedCount = unsurveyed,
                    planetCount = planets,
                    marketCount = marketsBySystem[system] ?: 0,
                    starType = starType
                )
            )
        }
        rows.sortBy { it.distLY }
        return rows
    }

    fun listCurrentLocationEntities(): List<LocalEntityRow> {
        val sector = Global.getSector() ?: return emptyList()
        val player = sector.playerFleet ?: return emptyList()
        val loc = player.containingLocation ?: return emptyList()
        val playerPos = player.location

        val rows = ArrayList<LocalEntityRow>()
        for (entity in loc.allEntities) {
            if (entity == player) continue
            if (entity.hasTag(Tags.ORBITAL_JUNK) ||
                entity.hasTag(Tags.TERRAIN) ||
                entity.hasTag(Tags.NON_CLICKABLE) ||
                entity.hasTag(Tags.AMBIENT_LS) ||
                entity.hasTag(Tags.ACCRETION_DISK)
            ) {
                continue
            }
            val customSpecId = entity.customEntitySpec?.id
            if (customSpecId != null && customSpecId in ENTITY_BLACKLIST) continue
            if (entity.id in ENTITY_BLACKLIST) continue

            val rawName = entity.fullName?.takeIf { it.isNotBlank() }
                ?: entity.name?.takeIf { it.isNotBlank() }
                ?: continue

            val (category, kindLabel) = classifyEntity(entity)
            val dist = Misc.getDistance(playerPos, entity.location)
            val factionName = formatFactionDisplay(entity.faction)

            rows.add(
                LocalEntityRow(
                    entity = entity,
                    id = entity.id ?: "${rawName}_${entity.hashCode()}",
                    name = rawName,
                    kindLabel = kindLabel,
                    category = category,
                    dist = dist,
                    factionName = factionName
                )
            )
        }
        rows.sortBy { it.dist }
        return rows
    }

    private fun classifyEntity(entity: SectorEntityToken): Pair<EntityCategory, String> {
        if (entity is CampaignFleetAPI) return EntityCategory.FLEETS to "Fleet"
        if (entity is PlanetAPI) {
            return if (entity.isStar) EntityCategory.PLANETS to "Star" else EntityCategory.PLANETS to "Planet"
        }
        if (entity.hasTag(Tags.GATE)) return EntityCategory.GATES_JUMPS to "Gate"
        if (entity is JumpPointAPI || entity.hasTag(Tags.JUMP_POINT)) {
            return EntityCategory.GATES_JUMPS to "Jump Point"
        }
        if (entity.hasTag(Tags.STATION)) return EntityCategory.STATIONS to "Station"
        if (entity.hasTag(Tags.WRECK) || entity.hasTag(Tags.SALVAGEABLE) || entity.hasTag(Tags.DEBRIS_FIELD)) {
            return EntityCategory.WRECKS to "Salvage"
        }
        if (entity.hasTag(Tags.COMM_RELAY) || entity.hasTag(Tags.NAV_BUOY) ||
            entity.hasTag(Tags.SENSOR_ARRAY) || entity.hasTag(Tags.OBJECTIVE)
        ) {
            return EntityCategory.STATIONS to "Objective"
        }
        return EntityCategory.ALL to "Entity"
    }

    // -------------------------------------------------------------------------
    // Mode 6B Queries: Planet Explorer (PlanetList)
    // -------------------------------------------------------------------------

    fun listAllPlanets(includeStars: Boolean): List<PlanetRow> {
        val sector = Global.getSector() ?: return emptyList()
        val player = sector.playerFleet ?: return emptyList()
        val playerHyper = player.locationInHyperspace

        val rows = ArrayList<PlanetRow>(512)
        for (system in sector.starSystems) {
            val sysName = system.baseName ?: system.name ?: system.id
            val distLY = if (player.containingLocation == system) {
                0f
            } else {
                Misc.getDistanceLY(playerHyper, system.location)
            }
            for (planet in system.planets) {
                if (planet.isStar && !includeStars) continue
                val market = planet.market
                val inhabited = market != null && !market.isPlanetConditionMarketOnly
                val surveyed = market == null || market.surveyLevel == SurveyLevel.FULL
                val hazardPct = if (market != null && !planet.isStar) {
                    (market.hazardValue * 100f).roundToInt()
                } else {
                    0
                }
                val statusLabel = when {
                    planet.isStar -> "Star"
                    inhabited -> formatFactionDisplay(market?.faction) ?: "Inhabited"
                    market != null -> if (surveyed) "Unclaimed" else "Unsurveyed"
                    else -> "Non-Market"
                }
                val condIds = LinkedHashSet<String>()
                val condNames = ArrayList<String>()
                if (market != null) {
                    for (cond in market.conditions) {
                        val cid = cond.id ?: continue
                        condIds.add(cid)
                        val cname = cond.name?.takeIf { it.isNotBlank() } ?: cid
                        condNames.add(cname)
                    }
                }
                rows.add(
                    PlanetRow(
                        planet = planet,
                        id = planet.id ?: "${system.id}_${planet.name}",
                        name = planet.name ?: planet.fullName ?: planet.id,
                        typeName = planet.typeNameWithWorld ?: planet.typeId ?: "Unknown",
                        system = system,
                        systemName = sysName,
                        isStar = planet.isStar,
                        hazardPct = hazardPct,
                        isInhabited = inhabited,
                        isSurveyed = surveyed,
                        statusLabel = statusLabel,
                        distLY = distLY,
                        conditionIds = condIds,
                        conditionNames = condNames
                    )
                )
            }
        }
        rows.sortBy { it.distLY }
        return rows
    }

    fun matchesPlanetConditionFilter(row: PlanetRow, chipId: String): Boolean {
        val ids = row.conditionIds
        return when (chipId) {
            "habitable" -> Conditions.HABITABLE in ids
            "ruins" -> ids.any { it in RUINS_CONDITIONS }
            "ore" -> ids.any { it in ORE_CONDITIONS }
            "volatiles" -> ids.any { it in VOLATILES_CONDITIONS }
            "organics" -> ids.any { it in ORGANICS_CONDITIONS }
            "farmland" -> ids.any { it in FARMLAND_CONDITIONS }
            else -> true
        }
    }

    // -------------------------------------------------------------------------
    // Mode 6C Queries: Market Finder (FindItem & FindShip)
    // -------------------------------------------------------------------------

    fun listFinderCatalog(kind: FinderKind): List<FinderCatalogEntry> {
        val settings = Global.getSettings()
        return when (kind) {
            FinderKind.COMMODITY -> settings.allCommoditySpecs
                .filter { !it.isMeta }
                .map { FinderCatalogEntry(it.id, it.name ?: it.id, it.id) }
                .sortedBy { it.name.lowercase(Locale.ROOT) }

            FinderKind.WEAPON -> settings.allWeaponSpecs
                .map { FinderCatalogEntry(it.weaponId, it.weaponName ?: it.weaponId, it.weaponId) }
                .sortedBy { it.name.lowercase(Locale.ROOT) }

            FinderKind.WING -> settings.allFighterWingSpecs
                .map { FinderCatalogEntry(it.id, it.wingName ?: it.id, it.id) }
                .sortedBy { it.name.lowercase(Locale.ROOT) }

            FinderKind.SHIP -> settings.allShipHullSpecs
                .asSequence()
                .filter { it.hullSize != ShipAPI.HullSize.FIGHTER && !it.isDHull }
                .distinctBy { it.hullId }
                .map {
                    FinderCatalogEntry(
                        id = it.hullId,
                        name = it.hullNameWithDashClass ?: it.hullName ?: it.hullId,
                        subtitle = it.hullId
                    )
                }
                .sortedBy { it.name.lowercase(Locale.ROOT) }
                .toList()

            FinderKind.SPECIAL -> settings.allSpecialItemSpecs
                .map { FinderCatalogEntry(it.id, it.name ?: it.id, it.id) }
                .sortedBy { it.name.lowercase(Locale.ROOT) }
        }
    }

    fun findItemInMarkets(
        kind: FinderKind,
        itemId: String,
        includeHullVariants: Boolean = false
    ): List<MarketHitRow> {
        val sector = Global.getSector() ?: return emptyList()
        val player = sector.playerFleet ?: return emptyList()
        val playerLoc = player.containingLocation
        val playerHyper = player.locationInHyperspace
        val playerPos = player.location

        val nonEconMult = Global.getSettings().getFloat("nonEconItemBuyPriceMult")
        val shipBuyMult = Global.getSettings().getFloat("shipBuyPriceMult")

        val probeStack: CargoStackAPI? = when (kind) {
            FinderKind.WEAPON -> createProbeStack(CargoItemType.WEAPONS, itemId)
            FinderKind.WING -> createProbeStack(CargoItemType.FIGHTER_CHIP, itemId)
            else -> null
        }

        val hits = ArrayList<MarketHitRow>()
        for (market in sector.economy.marketsCopy) {
            val primary = market.primaryEntity
            val marketLoc = primary?.containingLocation ?: market.containingLocation
            val system = market.starSystem ?: (marketLoc as? StarSystemAPI)
            val sameSystem = primary != null && marketLoc != null && marketLoc == playerLoc
            val distLY = when {
                sameSystem -> 0f
                primary != null -> Misc.getDistanceLY(playerHyper, primary.locationInHyperspace)
                market.locationInHyperspace != null -> Misc.getDistanceLY(playerHyper, market.locationInHyperspace)
                else -> Float.MAX_VALUE
            }
            val localDist = if (sameSystem) {
                primary?.let { Misc.getDistance(playerPos, it.location) } ?: Float.MAX_VALUE
            } else {
                Float.MAX_VALUE
            }

            for (submarket in market.submarketsCopy) {
                val plugin = submarket.plugin ?: continue
                val isFree = plugin.isFreeTransfer
                // Read-only scan: never roll unvisited submarkets or lazily allocate empty CargoData.
                val cargo = submarket.cargoNullOk ?: continue
                val tariff = submarket.tariff

                var qty = 0
                var unitPrice = 0f
                var isIllegal = false

                when (kind) {
                    FinderKind.COMMODITY -> {
                        qty = cargo.getQuantity(CargoItemType.RESOURCES, itemId).toInt()
                        if (qty > 0 && !isFree) {
                            val base = market.getSupplyPrice(itemId, 1.0, true)
                            unitPrice = base * (1f + tariff)
                            isIllegal = plugin.isIllegalOnSubmarket(itemId, TransferAction.PLAYER_BUY)
                        }
                    }

                    FinderKind.WEAPON, FinderKind.WING -> {
                        val cType = if (kind == FinderKind.WEAPON) CargoItemType.WEAPONS else CargoItemType.FIGHTER_CHIP
                        qty = cargo.getQuantity(cType, itemId).toInt()
                        if (qty > 0 && !isFree && probeStack != null) {
                            val mult = if (kind == FinderKind.WEAPON) nonEconMult else shipBuyMult
                            unitPrice = probeStack.baseValuePerUnit * mult * (1f + tariff)
                            isIllegal = plugin.isIllegalOnSubmarket(probeStack, TransferAction.PLAYER_BUY)
                        }
                    }

                    FinderKind.SPECIAL -> {
                        var firstStack: CargoStackAPI? = null
                        for (stack in cargo.stacksCopy) {
                            if (stack.isSpecialStack && stack.specialDataIfSpecial?.id == itemId) {
                                qty += stack.size.roundToInt().coerceAtLeast(1)
                                if (firstStack == null) firstStack = stack
                            }
                        }
                        if (qty > 0 && !isFree && firstStack != null) {
                            unitPrice = firstStack.baseValuePerUnit * nonEconMult * (1f + tariff)
                            isIllegal = plugin.isIllegalOnSubmarket(firstStack, TransferAction.PLAYER_BUY)
                        }
                    }

                    FinderKind.SHIP -> {
                        val mothballed = cargo.mothballedShips
                        if (mothballed != null) {
                            var minBuy = Float.MAX_VALUE
                            for (member in mothballed.membersListCopy) {
                                val exactMatch = member.hullId.equals(itemId, ignoreCase = true)
                                val baseMatch = includeHullVariants &&
                                    member.hullSpec?.baseHullId.equals(itemId, ignoreCase = true)
                                if (exactMatch || baseMatch) {
                                    qty++
                                    if (!isFree) {
                                        val buy = member.baseBuyValue * (1f + tariff)
                                        if (buy < minBuy) minBuy = buy
                                        if (plugin.isIllegalOnSubmarket(member, TransferAction.PLAYER_BUY)) {
                                            isIllegal = true
                                        }
                                    }
                                }
                            }
                            if (qty > 0 && !isFree && minBuy < Float.MAX_VALUE) {
                                unitPrice = minBuy
                            }
                        }
                    }
                }

                if (qty <= 0) continue

                val faction = submarket.faction ?: market.faction
                val sysLabel = system?.baseName ?: marketLoc?.name ?: "Unknown"
                hits.add(
                    MarketHitRow(
                        id = "${market.id}_${submarket.specId}",
                        market = market,
                        submarket = submarket,
                        marketName = market.name ?: market.id,
                        submarketName = submarket.nameOneLine ?: submarket.name ?: submarket.specId,
                        factionName = formatFactionDisplay(faction) ?: "Neutral",
                        factionColor = faction?.baseUIColor ?: VanillaColors.text,
                        system = system,
                        systemName = sysLabel,
                        sameSystem = sameSystem,
                        distLY = distLY,
                        localDist = localDist,
                        qty = qty,
                        price = if (isFree) 0 else unitPrice.roundToInt(),
                        isFree = isFree,
                        isIllegal = isIllegal
                    )
                )
            }
        }

        hits.sortWith(
            compareBy<MarketHitRow>(
                { !it.sameSystem },
                { if (it.sameSystem) it.localDist else it.distLY },
                { it.price }
            )
        )
        return hits
    }

    private fun createProbeStack(type: CargoItemType, itemId: String): CargoStackAPI? {
        return try {
            val tmp = Global.getFactory().createCargo(false)
            tmp.addItems(type, itemId, 1f)
            tmp.stacksCopy.firstOrNull()
        } catch (_: Throwable) {
            null
        }
    }

    fun openMarketFromFinder(market: MarketAPI) {
        val hook = CommandDeckHooks.onOpenMarket
        if (hook != null) {
            hook.invoke(market)
            return
        }
        val entity = market.primaryEntity
        if (entity == null) {
            CommandDeckFeedback.reportError("${market.name} has no primary entity to open.")
            return
        }
        DeferredDialogScript.scheduleAfterClose(delayFrames = 1) {
            val ui = Global.getSector()?.campaignUI
            if (ui != null && !ui.isShowingDialog && !ui.isShowingMenu) {
                ui.showInteractionDialog(entity)
            }
        }
    }

    fun refreshAllMarketsForFinder() {
        val sector = Global.getSector() ?: return
        var refreshed = 0
        for (market in sector.economy.marketsCopy) {
            for (submarket in market.submarketsCopy) {
                if (submarket.specId == Submarkets.SUBMARKET_STORAGE) continue
                val plugin = submarket.plugin as? BaseSubmarketPlugin ?: continue
                if (plugin.isFreeTransfer) continue
                try {
                    val interval = plugin.getMinSWUpdateInterval() + 1f
                    plugin.setSinceSWUpdate(interval)
                    plugin.setSinceLastCargoUpdate(interval)
                    plugin.updateCargoPrePlayerInteraction()
                    plugin.setSinceSWUpdate(0f)
                    plugin.setSinceLastCargoUpdate(0f)
                    refreshed++
                } catch (_: Throwable) {
                    // Ignore broken modded submarket refresh.
                }
            }
        }
        CommandDeckFeedback.reportSuccess("Refreshed $refreshed submarkets across the sector.")
    }

    // -------------------------------------------------------------------------
    // Mode 6D Queries: Hidden Bases Locator (elevated `list bases`)
    // -------------------------------------------------------------------------

    fun listHiddenBases(): List<HiddenBaseRow> {
        val sector = Global.getSector() ?: return emptyList()
        val player = sector.playerFleet ?: return emptyList()
        val playerHyper = player.locationInHyperspace
        val intelMgr = sector.intelManager ?: return emptyList()

        val pirateColor = sector.getFaction(Factions.PIRATES)?.baseUIColor ?: VanillaColors.negative
        val patherColor = sector.getFaction(Factions.LUDDIC_PATH)?.baseUIColor ?: VanillaColors.highlight

        val rows = ArrayList<HiddenBaseRow>()

        for (raw in intelMgr.getIntel(PirateBaseIntel::class.java)) {
            val intel = raw as? PirateBaseIntel ?: continue
            if (intel.isEnded || intel.isEnding) continue
            val system = intel.getSystem()
            val market = intel.getMarket()
            val target = intel.getTarget()
            val entity = intel.getEntity()
            val distLY = when {
                system == null -> Float.MAX_VALUE
                player.containingLocation == system -> 0f
                else -> Misc.getDistanceLY(playerHyper, system.location)
            }
            val baseName = market?.name?.takeIf { it.isNotBlank() }
                ?: entity?.name?.takeIf { it.isNotBlank() }
                ?: intel.smallDescriptionTitle
                ?: "Pirate Base"

            rows.add(
                HiddenBaseRow(
                    id = "pirate_${market?.id ?: entity?.id ?: intel.hashCode()}",
                    typeLabel = "Pirate",
                    isPirate = true,
                    typeColor = pirateColor,
                    baseName = baseName,
                    intelTitle = intel.smallDescriptionTitle ?: baseName,
                    system = system,
                    systemName = system?.baseName ?: system?.name ?: "Unknown",
                    targetName = target?.baseName ?: target?.name,
                    distLY = distLY,
                    entity = entity
                )
            )
        }

        for (raw in intelMgr.getIntel(LuddicPathBaseIntel::class.java)) {
            val intel = raw as? LuddicPathBaseIntel ?: continue
            if (intel.isEnded || intel.isEnding) continue
            val system = intel.getSystem()
            val market = intel.getMarket()
            val entity = intel.getEntity()
            val distLY = when {
                system == null -> Float.MAX_VALUE
                player.containingLocation == system -> 0f
                else -> Misc.getDistanceLY(playerHyper, system.location)
            }
            val baseName = market?.name?.takeIf { it.isNotBlank() }
                ?: entity?.name?.takeIf { it.isNotBlank() }
                ?: intel.smallDescriptionTitle
                ?: "Luddic Path Base"

            rows.add(
                HiddenBaseRow(
                    id = "pather_${market?.id ?: entity?.id ?: intel.hashCode()}",
                    typeLabel = "Pather",
                    isPirate = false,
                    typeColor = patherColor,
                    baseName = baseName,
                    intelTitle = intel.smallDescriptionTitle ?: baseName,
                    system = system,
                    systemName = system?.baseName ?: system?.name ?: "Unknown",
                    targetName = null,
                    distLY = distLY,
                    entity = entity
                )
            )
        }

        rows.sortBy { it.distLY }
        return rows
    }

    private fun formatFactionDisplay(faction: com.fs.starfarer.api.campaign.FactionAPI?): String? {
        if (faction == null) return null
        return formatFactionName(faction)
    }
}
