package livecheck

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.LocationAPI
import com.fs.starfarer.api.campaign.PlanetAPI
import com.fs.starfarer.api.campaign.SectorEntityToken
import com.fs.starfarer.api.campaign.StarSystemAPI
import com.fs.starfarer.api.campaign.econ.MarketAPI
import com.fs.starfarer.api.campaign.econ.SubmarketAPI
import com.fs.starfarer.api.impl.campaign.ids.Factions
import com.fs.starfarer.api.impl.campaign.submarkets.BaseSubmarketPlugin
import com.fs.starfarer.api.ui.TextFieldAPI
import com.fs.starfarer.api.util.Misc
import org.lwjgl.util.vector.Vector2f
import org.starficz.commanddeck.actions.SectorActions
import org.starficz.commanddeck.actions.SectorActions.EntityCategory
import org.starficz.commanddeck.actions.SectorActions.FinderKind
import org.starficz.commanddeck.scripts.PersistentCheatScripts
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.state.CommandDeckTab
import kotlin.math.roundToInt

/**
 * Group "sector": Exhaustive live UI tests for Tab 6 (Sector & Navigation).
 *
 * Covers header telemetry, Home bookmark deduplication and persistence across reload,
 * Survey System / inline Survey / Survey Sector, Mode 6A (Star Systems, Current Location,
 * Hyperspace, Waypoint & Raw Coords), Mode 6B (Planet Explorer), Mode 6C (Market Finder),
 * and Mode 6D (Hidden Bases).
 */
object SectorTabTests {
    private const val KEY_HOME_LABEL = "sector_home_label"
    private const val KEY_HOME_ENTITY_ID = "sector_home_entity_id"
    private const val KEY_HOME_LOC_ID = "sector_home_loc_id"

    private data class UnrolledSubmarketSnap(
        val submarket: SubmarketAPI,
        val plugin: BaseSubmarketPlugin,
        val sinceLastCargoUpdate: Float,
        val sinceSWUpdate: Float,
        val stackCount: Int,
        val shipCount: Int
    )

    private val CONDITION_CHIPS = listOf(
        "Habitable",
        "Ruins",
        "Ore",
        "Volatiles",
        "Organics",
        "Farmland"
    )

    private val PREFERRED_JUMP_SYSTEMS = listOf(
        "Askonia",
        "Duzahk",
        "Corvus",
        "Magec",
        "Hybrasil"
    )

    private var startLocId: String = ""
    private var startLocName: String = ""
    private var targetSysId: String = ""
    private var targetSysName: String = ""
    private var inlineSurveySysId: String = ""
    private var targetEntityId: String = ""
    private var targetEntityName: String = ""
    private var probePlanetName: String = ""
    private var starTypeQuery: String = ""
    private var targetPlanetName: String = ""
    private var targetPlanetSysId: String = ""
    private var targetPlanetId: String = ""
    private var emptySpecialName: String = ""
    private var marketJumpMarketName: String = ""
    private var marketJumpSysId: String = ""
    private var marketOpenEntityId: String = ""
    private var hiddenBaseName: String = ""
    private var hiddenBaseSysId: String? = null
    private var hiddenBaseLocId: String? = null
    private var hiddenBaseFound: Boolean = false

    @JvmStatic
    fun steps(): List<Step> {
        val list = ArrayList<Step>()

        // ---------------------------------------------------------------------
        // 0. Order-independent setup & open Sector tab
        // ---------------------------------------------------------------------
        list += Step { c ->
            clearHomeBookmark()
            val sector = Global.getSector()
            val player = sector.playerFleet

            // Ensure player starts inside a star system that has an unsurveyed or uninhabited planet.
            val locNeedsRelocate = player.isInHyperspace ||
                player.containingLocation !is StarSystemAPI ||
                (SectorActions.countUnsurveyedInLocation(player.containingLocation) == 0 &&
                    (player.containingLocation as StarSystemAPI).planets.none {
                        !it.isStar && it.market != null && it.market.isPlanetConditionMarketOnly
                    })
            if (locNeedsRelocate) {
                val fallbackSys = sector.starSystems.firstOrNull { sys ->
                    sys.planets.any { !it.isStar && it.market != null && it.market.isPlanetConditionMarketOnly }
                } ?: sector.starSystems.first()
                player.containingLocation?.removeEntity(player)
                fallbackSys.addEntity(player)
                sector.currentLocation = fallbackSys
                player.setLocation(1200f, 1200f)
            }

            val startLoc = player.containingLocation
            startLocId = startLoc.id
            startLocName = startLoc.name

            // Guarantee at least 1 unsurveyed planet in current system for Survey System check.
            if (SectorActions.countUnsurveyedInLocation(startLoc) == 0 && startLoc is StarSystemAPI) {
                val candidate = startLoc.planets.firstOrNull {
                    !it.isStar && it.market != null && it.market.isPlanetConditionMarketOnly
                }
                if (candidate != null) {
                    candidate.market.surveyLevel = MarketAPI.SurveyLevel.NONE
                }
            }

            // Guarantee at least 2 other systems have unsurveyed planets (for Mode 6A inline Survey & Survey Sector).
            val otherUnsurveyedSystems = sector.starSystems.count { sys ->
                sys != startLoc && SectorActions.countUnsurveyedInLocation(sys) > 0
            }
            if (otherUnsurveyedSystems < 2) {
                var seeded = otherUnsurveyedSystems
                for (sys in sector.starSystems) {
                    if (sys == startLoc || seeded >= 2) continue
                    val candidate = sys.planets.firstOrNull {
                        !it.isStar && it.market != null && it.market.isPlanetConditionMarketOnly
                    } ?: continue
                    candidate.market.surveyLevel = MarketAPI.SurveyLevel.NONE
                    seeded++
                }
            }

            UiDriver.openMenu(c)
        }

        list += Step { c ->
            UiDriver.selectTab(CommandDeckTab.SECTOR)
            c.frames(3)
        }

        // ---------------------------------------------------------------------
        // 1. Header: Option 1 Home dedup, live Loc:, Set Home Here, Survey System
        // ---------------------------------------------------------------------
        list += Step { c ->
            c.expect(UiDriver.hasText("Star Systems"), "Sector tab renders Star Systems pane")
            c.expect(
                UiDriver.isChecked("Systems & Current Location", exact = true),
                "Sector tab defaults to Mode 6A (Systems & Current Location)"
            )

            // Option 1 dedup check: exactly 1 non-table Home button (Quick Bar), none in Sector header.
            val allHomeBtns = UiDriver.findButtons("Home", exact = true)
            val nonTableHomeBtns = allHomeBtns.filter { !it.path.contains("TableRow") }
            c.eq(
                nonTableHomeBtns.size,
                1,
                "only one non-table Home button exists (Quick Bar owns Home, no duplicate in Sector header)"
            )
            val setHomeBtn = UiDriver.findButton("Set Home Here", exact = true)
            c.expect(setHomeBtn != null, "Sector header renders Set Home Here button")
            if (nonTableHomeBtns.isNotEmpty() && setHomeBtn != null) {
                c.expect(
                    nonTableHomeBtns[0].visibleBottom < setHomeBtn.visibleTop,
                    "sole non-table Home button sits in Quick Bar above Sector header"
                )
            }

            // Live Loc: readout matches current system and coordinates.
            val player = Global.getSector().playerFleet
            val loc = player.containingLocation
            val localX = player.location.x.roundToInt()
            val localY = player.location.y.roundToInt()
            val hyperX = player.locationInHyperspace.x.roundToInt()
            val hyperY = player.locationInHyperspace.y.roundToInt()
            c.expect(
                UiDriver.hasText("Loc: ${loc.name} ($localX, $localY)"),
                "Sector header live Loc readout matches current location and local coords"
            )
            c.expect(
                UiDriver.hasText("Hyper: ($hyperX, $hyperY)"),
                "Sector header live Loc readout matches hyperspace coords"
            )

            // Home is initially unset and Quick Bar Home button is disabled.
            c.expect(UiDriver.hasText("Home: None"), "Sector header shows Home: None before Set Home Here")
            c.eq(SectorActions.getHomeLabel(), null, "Home label is null before Set Home Here")
            c.expect(
                !UiDriver.isButtonEnabled("Home", exact = true, index = 0),
                "Quick Bar Home button is disabled before Home is set"
            )

            UiDriver.clickButton("Set Home Here", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val sector = Global.getSector()
            val startLoc = sector.playerFleet.containingLocation
            val savedLocId = sector.persistentData[PersistentCheatScripts.KEY_HOME_LOC_ID] as? String
            val homeLabel = SectorActions.getHomeLabel()
            c.eq(savedLocId, startLoc.id, "Set Home Here persists current location ID")
            c.expect(
                homeLabel != null && homeLabel.contains(startLoc.name),
                "Set Home Here updates Home label to current system/entity (got '$homeLabel')"
            )
            c.expect(!UiDriver.hasText("Home: None"), "Sector header no longer displays Home: None")
            c.expect(UiDriver.hasText("Home: $homeLabel"), "Sector header displays updated Home label")
            c.expect(
                UiDriver.isButtonEnabled("Home", exact = true, index = 0),
                "Quick Bar Home button enables after Set Home Here"
            )

            // Survey System: assert unsurveyed > 0 before clicking.
            val unsurvBefore = SectorActions.countUnsurveyedInLocation(startLoc)
            c.expect(unsurvBefore > 0, "current system has unsurveyed planets before Survey System (count=$unsurvBefore)")
            c.expect(
                UiDriver.isButtonEnabled("Survey System", exact = true),
                "Survey System button is enabled when current system has unsurveyed planets"
            )

            UiDriver.clickButton("Survey System", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val startLoc = Global.getSector().playerFleet.containingLocation
            val nonFull = startLoc.allEntities.count { entity ->
                !(entity is PlanetAPI && entity.isStar) &&
                    entity.market != null &&
                    entity.market.surveyLevel != MarketAPI.SurveyLevel.FULL
            }
            c.eq(nonFull, 0, "Survey System marks every planet in current system FULL surveyed")
            c.eq(SectorActions.countUnsurveyedInLocation(startLoc), 0, "unsurveyed count in current system is 0")
            c.expect(
                !UiDriver.isButtonEnabled("Survey System", exact = true),
                "Survey System button disables once current system is fully surveyed"
            )

            // -----------------------------------------------------------------
            // 2. Mode 6A: Star Systems search TextField + clear X
            // -----------------------------------------------------------------
            c.expect(
                !UiDriver.isButtonEnabled("X", exact = true),
                "Systems search clear X button is disabled when search query is empty"
            )

            val allSysRows = SectorActions.listStarSystems()
            val targetRow = PREFERRED_JUMP_SYSTEMS.firstNotNullOfOrNull { pref ->
                allSysRows.firstOrNull { it.system.id != startLocId && it.name.equals(pref, ignoreCase = true) }
            } ?: allSysRows.first { it.system.id != startLocId }
            targetSysId = targetRow.system.id
            targetSysName = targetRow.name

            UiDriver.setTextField("Search system name...", targetSysName)
            c.frames(3)
        }

        list += Step { c ->
            c.eq(
                UiDriver.getTextFieldValue("Search system name..."),
                targetSysName,
                "Systems search TextField holds typed query"
            )
            c.expect(
                UiDriver.isButtonEnabled("X", exact = true),
                "Systems search clear X button enables when query is non-empty"
            )
            c.expect(UiDriver.findRow(targetSysName) != null, "Systems table shows searched system '$targetSysName'")

            UiDriver.clickButton("X", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.eq(
                UiDriver.getTextFieldValue("Search system name..."),
                "",
                "Clicking clear X empties Systems search TextField"
            )
            c.expect(
                !UiDriver.isButtonEnabled("X", exact = true),
                "Systems search clear X button disables after clearing"
            )

            // Mode 6A: ALL 4 Systems filter chips (All, Core, Frontier, Unsurveyed).
            c.expect(UiDriver.isChecked("All", exact = true, index = 0), "Systems All chip starts checked")
            UiDriver.clickChip("Core", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Core", exact = true), "Systems Core filter chip activates")
            c.expect(!UiDriver.isChecked("All", exact = true, index = 0), "Systems All chip unchecks under Core")
            UiDriver.clickChip("Frontier", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Frontier", exact = true), "Systems Frontier filter chip activates")
            UiDriver.clickChip("Unsurveyed", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Unsurveyed", exact = true), "Systems Unsurveyed filter chip activates")
            val unsurvRows = SectorActions.listStarSystems().filter { it.unsurveyedCount > 0 }
            val pick = findUniqueVisibleRow(unsurvRows.map { it.name }, unsurvRows)
            c.expect(pick != null, "Unsurveyed filter displays at least one unsurveyed star system row")
            if (pick != null) {
                inlineSurveySysId = pick.system.id
                c.expect(
                    pick.unsurveyedCount > 0,
                    "picked system '${pick.name}' has unsurveyed planets before inline Survey"
                )
                UiDriver.clickButtonInRow(pick.name, "Survey", exact = true)
            }
            c.frames(3)
        }

        list += Step { c ->
            val surveyedSys = Global.getSector().starSystems.firstOrNull { it.id == inlineSurveySysId }
            c.expect(surveyedSys != null, "inline-surveyed star system resolves cleanly")
            if (surveyedSys != null) {
                c.eq(
                    SectorActions.countUnsurveyedInLocation(surveyedSys),
                    0,
                    "inline Survey marks all planets in '${surveyedSys.baseName}' FULL surveyed"
                )
            }

            UiDriver.clickChip("All", exact = true, index = 0)
            c.frames(3)
        }

        // ---------------------------------------------------------------------
        // Header: Survey Sector (...) (run after inline Survey so both survey real planets)
        // ---------------------------------------------------------------------
        list += Step { c ->
            c.expect(UiDriver.isChecked("All", exact = true, index = 0), "Systems All filter chip reactivates")
            val sectorUnsurvBefore = SectorActions.countUnsurveyedInSector()
            c.expect(
                sectorUnsurvBefore > 0,
                "sector still has unsurveyed planets before Survey Sector (count=$sectorUnsurvBefore)"
            )
            c.expect(
                UiDriver.isButtonEnabled("Survey Sector (", exact = false),
                "Survey Sector button is enabled when sector has unsurveyed planets"
            )
            UiDriver.clickButton("Survey Sector (", exact = false)
            c.frames(3)
        }

        list += Step { c ->
            c.eq(
                SectorActions.countUnsurveyedInSector(),
                0,
                "Survey Sector drops sector-wide unsurveyed planet count to 0"
            )
            c.expect(
                UiDriver.findButton("Survey Sector (0)", exact = true) != null,
                "Survey Sector button label updates to Survey Sector (0)"
            )
            c.expect(
                !UiDriver.isButtonEnabled("Survey Sector (0)", exact = true),
                "Survey Sector (0) button disables once sector is fully surveyed"
            )
            c.expect(!UiDriver.isStatusError(), "Survey Sector completes without error status")

            // Mode 6A: Inline Jump to another system.
            UiDriver.setTextField("Search system name...", targetSysName)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.findRow(targetSysName) != null, "target system '$targetSysName' visible for Jump")
            UiDriver.clickButtonInRow(targetSysName, "Jump", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val loc = Global.getSector().playerFleet.containingLocation
            c.eq(loc.id, targetSysId, "inline Jump moved player fleet to '$targetSysName'")
            c.expect(UiDriver.isMenuOpen(), "cheat menu stays open after inline system Jump")
            c.expect(UiDriver.hasText("Loc: ${loc.name}"), "header Loc readout updates to jumped system")

            UiDriver.clickButton("X", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            // Quick Bar Home teleports back to Home while keeping menu open.
            UiDriver.clickButton("Home", exact = true, index = 0)
            c.frames(3)
        }

        list += Step { c ->
            val player = Global.getSector().playerFleet
            c.eq(player.containingLocation.id, startLocId, "Quick Bar Home teleported player back to Home system")
            c.expect(!player.isInHyperspace, "player is in Home star system after Quick Bar Home")
            c.expect(UiDriver.isMenuOpen(), "cheat menu stays open after Quick Bar Home")

            // Mode 6A: Jump to Hyperspace -> Quick Bar Home return.
            UiDriver.clickButton("Jump to Hyperspace", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val player = Global.getSector().playerFleet
            c.expect(player.isInHyperspace, "Jump to Hyperspace moved player fleet into hyperspace")
            c.expect(UiDriver.isMenuOpen(), "cheat menu stays open after Jump to Hyperspace")

            UiDriver.clickButton("Home", exact = true, index = 0)
            c.frames(3)
        }

        // ---------------------------------------------------------------------
        // Mode 6A: Current Location 6 category chips, inline GoTo & inline Home
        // ---------------------------------------------------------------------
        list += Step { c ->
            val player = Global.getSector().playerFleet
            c.expect(!player.isInHyperspace, "Quick Bar Home returned player out of hyperspace")
            c.eq(player.containingLocation.id, startLocId, "Quick Bar Home returned player to Home system")
            c.expect(UiDriver.isChecked("All", exact = true, index = 1), "Current Location All chip starts checked")

            UiDriver.clickChip("Planets", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Planets", exact = true), "Current Location Planets chip activates")
            c.expect(!UiDriver.isChecked("All", exact = true, index = 1), "Current Location All chip unchecks")
            UiDriver.clickChip("Stations", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Stations", exact = true), "Current Location Stations chip activates")
            UiDriver.clickChip("Gates/Jumps", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Gates/Jumps", exact = true), "Current Location Gates/Jumps chip activates")
            UiDriver.clickChip("Wrecks", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Wrecks", exact = true), "Current Location Wrecks chip activates")
            UiDriver.clickChip("Fleets", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Fleets", exact = true), "Current Location Fleets chip activates")
            UiDriver.clickChip("All", exact = true, index = 1)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("All", exact = true, index = 1), "Current Location All chip reactivates")
            UiDriver.clickChip("Planets", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val allPlanetRows = SectorActions.listCurrentLocationEntities()
                .filter { it.category == EntityCategory.PLANETS }
            val nonStarRows = allPlanetRows.filter { !(it.entity is PlanetAPI && (it.entity as PlanetAPI).isStar) }
            val farFirst = nonStarRows.filter { it.dist > 100f } + nonStarRows.filter { it.dist <= 100f }
            val pick = findUniqueVisibleRow(allPlanetRows.map { it.name }, farFirst)
                ?: findUniqueVisibleRow(allPlanetRows.map { it.name }, nonStarRows)

            c.expect(pick != null, "Current Location Planets table shows a selectable non-star planet row")
            if (pick != null) {
                targetEntityId = pick.entity.id
                targetEntityName = pick.name
                UiDriver.clickButtonInRow(targetEntityName, "GoTo", exact = true)
            }
            c.frames(3)
        }

        list += Step { c ->
            val sector = Global.getSector()
            val player = sector.playerFleet
            val entity = resolveEntity(player.containingLocation, targetEntityId)
            c.expect(entity != null, "target planet entity exists in current location")
            if (entity != null) {
                val dist = Misc.getDistance(player.location, entity.location)
                c.expect(
                    dist <= 100f,
                    "inline GoTo moved player close to '$targetEntityName' (dist=${dist.roundToInt()})"
                )
            }
            c.expect(UiDriver.isMenuOpen(), "cheat menu stays open after inline GoTo")

            // Click inline Home on that same entity row (now closest / top row).
            UiDriver.clickButtonInRow(targetEntityName, "Home", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val sector = Global.getSector()
            val player = sector.playerFleet
            val homeLabel = SectorActions.getHomeLabel()
            val homeEntityId = sector.persistentData[PersistentCheatScripts.KEY_HOME_ENTITY_ID] as? String
            val homeLocId = sector.persistentData[PersistentCheatScripts.KEY_HOME_LOC_ID] as? String

            c.eq(homeEntityId, targetEntityId, "inline Home saved entity ID '$targetEntityId' to persistentData")
            c.expect(
                homeLabel != null && homeLabel.contains(targetEntityName),
                "inline Home updated Home label to include '$targetEntityName' (got '$homeLabel')"
            )
            c.expect(UiDriver.hasText("Home: $homeLabel"), "Sector header shows entity Home bookmark")

            // Save expected Home fields in persistentData for verification across c.reload().
            c.put(KEY_HOME_LABEL, homeLabel ?: "")
            c.put(KEY_HOME_ENTITY_ID, homeEntityId ?: "")
            c.put(KEY_HOME_LOC_ID, homeLocId ?: "")

            // Waypoint guard check: note Starsector 0.98.5a CampaignFleet.getMoveDestination() returns
            // current location rather than null when internal moveDestination is unset.
            if (player.moveDestination == null) {
                c.expect(
                    !UiDriver.isButtonEnabled("Go to Waypoint", exact = true),
                    "Go to Waypoint is disabled when playerFleet.moveDestination is null"
                )
            } else {
                c.note("CampaignFleet.getMoveDestination() returns non-null Vector2f in 0.98.5a when unset")
            }

            // Ensure player is far from (1500, -1500) before setting waypoint so movement is verified.
            if (Misc.getDistance(player.location, Vector2f(1500f, -1500f)) < 250f) {
                player.setLocation(0f, 0f)
            }
            player.setMoveDestination(1500f, -1500f)
            CommandDeckState.bumpRevision()
            c.frames(3)
        }

        list += Step { c ->
            c.expect(
                UiDriver.isButtonEnabled("Go to Waypoint", exact = true),
                "Go to Waypoint is enabled after setting move destination"
            )
            UiDriver.clickButton("Go to Waypoint", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val player = Global.getSector().playerFleet
            c.near(player.location.x, 1500f, 5f, "Go to Waypoint moved player X to 1500")
            c.near(player.location.y, -1500f, 5f, "Go to Waypoint moved player Y to -1500")

            // Mode 6A: Raw Coords X / Y TextFields + Go.
            setExactHintTextField("X", "2200")
            setExactHintTextField("Y", "-1800")
            c.frames(3)
        }

        list += Step { c ->
            UiDriver.clickButton("Go", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val player = Global.getSector().playerFleet
            c.near(player.location.x, 2200f, 5f, "Raw coords Go moved player X to 2200")
            c.near(player.location.y, -1800f, 5f, "Raw coords Go moved player Y to -1800")
            c.expect(UiDriver.hasText("(2200, -1800)"), "Sector header Loc readout reflects raw coord jump")

            UiDriver.closeMenu(c)
        }

        // ---------------------------------------------------------------------
        // 3. XStream c.reload() check: Home bookmark survives save/reload cleanly
        // ---------------------------------------------------------------------
        list += Step { c -> c.reload() }

        list += Step { c -> UiDriver.openMenu(c) }

        list += Step { c ->
            UiDriver.selectTab(CommandDeckTab.SECTOR)
            c.frames(3)
        }

        list += Step { c ->
            val expectedLabel = c.get(KEY_HOME_LABEL) as? String ?: ""
            val expectedEntityId = c.get(KEY_HOME_ENTITY_ID) as? String ?: ""
            val expectedLocId = c.get(KEY_HOME_LOC_ID) as? String ?: ""
            val data = Global.getSector().persistentData

            c.eq(SectorActions.getHomeLabel(), expectedLabel, "Home bookmark label survived c.reload()")
            c.eq(
                data[PersistentCheatScripts.KEY_HOME_ENTITY_ID],
                expectedEntityId,
                "Home bookmark entity ID survived c.reload()"
            )
            c.eq(
                data[PersistentCheatScripts.KEY_HOME_LOC_ID],
                expectedLocId,
                "Home bookmark location ID survived c.reload()"
            )
            c.expect(
                UiDriver.hasText("Home: $expectedLabel"),
                "Sector header renders persisted Home bookmark after c.reload()"
            )
            c.expect(
                UiDriver.isButtonEnabled("Home", exact = true, index = 0),
                "Quick Bar Home button remains enabled after c.reload()"
            )

            // -----------------------------------------------------------------
            // 4. Mode 6B: Planet Explorer
            // -----------------------------------------------------------------
            UiDriver.clickSubMode("Planet Explorer", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Planet Explorer", exact = true), "Mode 6B Planet Explorer activates")
            val nonStars = SectorActions.listAllPlanets(includeStars = false)
            c.expect(nonStars.isNotEmpty(), "Planet Explorer lists planets in sector")
            probePlanetName = nonStars.first().name

            UiDriver.setTextField("Search planet", probePlanetName)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(
                UiDriver.findRow(probePlanetName) != null,
                "Planet Explorer search filters to '$probePlanetName'"
            )
            c.expect(UiDriver.isButtonEnabled("X", exact = true), "Planet Explorer clear X enables with search text")
            UiDriver.clickButton("X", exact = true)
            c.frames(3)
        }

        // ALL 3 Status chips: All, Unclaimed, Inhabited.
        list += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Search planet"), "", "Planet Explorer clear X resets search field")
            c.expect(UiDriver.isChecked("All", exact = true), "Planet Explorer Status All chip starts checked")
            UiDriver.clickChip("Unclaimed", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Unclaimed", exact = true), "Planet Explorer Status Unclaimed chip activates")
            UiDriver.clickChip("Inhabited", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Inhabited", exact = true), "Planet Explorer Status Inhabited chip activates")
            UiDriver.clickChip("All", exact = true)
            c.frames(3)
        }

        // ALL 4 Max Hazard chips: Any, <=100%, <=150%, <=200%.
        list += Step { c ->
            c.expect(UiDriver.isChecked("All", exact = true), "Planet Explorer Status All chip reactivates")
            c.expect(UiDriver.isChecked("Any", exact = true), "Planet Explorer Max Hazard Any chip starts checked")
            UiDriver.clickChip("<=100%", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("<=100%", exact = true), "Planet Explorer Max Hazard <=100% chip activates")
            UiDriver.clickChip("<=150%", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("<=150%", exact = true), "Planet Explorer Max Hazard <=150% chip activates")
            UiDriver.clickChip("<=200%", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("<=200%", exact = true), "Planet Explorer Max Hazard <=200% chip activates")
            UiDriver.clickChip("Any", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Any", exact = true), "Planet Explorer Max Hazard Any chip reactivates")
        }

        // ALL 6 Condition chips: Habitable, Ruins, Ore, Volatiles, Organics, Farmland (ON then OFF each).
        for (chip in CONDITION_CHIPS) {
            list += Step { c ->
                c.expect(!UiDriver.isChecked(chip, exact = true), "Planet condition chip '$chip' starts unchecked")
                UiDriver.clickChip(chip, exact = true)
                c.frames(3)
            }
            list += Step { c ->
                c.expect(UiDriver.isChecked(chip, exact = true), "Planet condition chip '$chip' toggles ON")
                UiDriver.clickChip(chip, exact = true)
                c.frames(3)
            }
            list += Step { c ->
                c.expect(!UiDriver.isChecked(chip, exact = true), "Planet condition chip '$chip' toggles OFF")
            }
        }

        // Include Stars checkbox ON/OFF verified against a star type name that matches zero planets.
        list += Step { c ->
            val nonStars = SectorActions.listAllPlanets(includeStars = false)
            val stars = SectorActions.listAllPlanets(includeStars = true).filter { it.isStar }
            val uniqueStar = stars.firstOrNull { star ->
                nonStars.none { p ->
                    p.name.contains(star.typeName, ignoreCase = true) ||
                        p.typeName.contains(star.typeName, ignoreCase = true) ||
                        p.systemName.contains(star.typeName, ignoreCase = true)
                }
            }
            c.expect(uniqueStar != null, "sector contains a star with distinct typeName for Include Stars check")
            starTypeQuery = uniqueStar?.typeName ?: "Star"

            c.expect(!UiDriver.isChecked("Include Stars", exact = true), "Include Stars starts unchecked")
            UiDriver.setTextField("Search planet", starTypeQuery)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(
                UiDriver.findRow(starTypeQuery) == null,
                "star type query '$starTypeQuery' yields no star rows while Include Stars is OFF"
            )
            UiDriver.toggleCheckbox("Include Stars", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Include Stars", exact = true), "Include Stars checkbox toggles ON")
            c.expect(
                UiDriver.findRow(starTypeQuery) != null,
                "star rows appear for '$starTypeQuery' when Include Stars is ON"
            )
            UiDriver.toggleCheckbox("Include Stars", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(!UiDriver.isChecked("Include Stars", exact = true), "Include Stars checkbox toggles OFF")
            c.expect(
                UiDriver.findRow(starTypeQuery) == null,
                "star rows disappear again when Include Stars is toggled OFF"
            )
            UiDriver.clickButton("X", exact = true)
            c.frames(3)
        }

        // Mode 6B: Inline Jump on a matching planet in another star system.
        list += Step { c ->
            val currentLocId = Global.getSector().playerFleet.containingLocation.id
            val nonStars = SectorActions.listAllPlanets(includeStars = false)
            val nameCounts = nonStars.groupingBy { it.name.lowercase() }.eachCount()
            val pick = nonStars.firstOrNull { p ->
                p.system.id != currentLocId && (nameCounts[p.name.lowercase()] ?: 0) == 1
            } ?: nonStars.first { it.system.id != currentLocId }

            targetPlanetName = pick.name
            targetPlanetSysId = pick.system.id
            targetPlanetId = pick.planet.id

            UiDriver.setTextField("Search planet", targetPlanetName)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(
                UiDriver.findRow(targetPlanetName) != null,
                "Planet Explorer displays target planet '$targetPlanetName' for inline Jump"
            )
            UiDriver.clickButtonInRow(targetPlanetName, "Jump", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            val player = Global.getSector().playerFleet
            c.eq(
                player.containingLocation.id,
                targetPlanetSysId,
                "Planet Explorer inline Jump moved player to planet's star system"
            )
            val landedPlanet = resolveEntity(player.containingLocation, targetPlanetId)
            if (landedPlanet != null) {
                val dist = Misc.getDistance(player.location, landedPlanet.location)
                c.expect(
                    dist <= 100f,
                    "Planet Explorer inline Jump placed player at '$targetPlanetName' (dist=${dist.roundToInt()})"
                )
            }
            c.expect(UiDriver.isMenuOpen(), "cheat menu stays open after Planet Explorer Jump")

            UiDriver.clickButton("X", exact = true)
            c.frames(3)
        }

        // ---------------------------------------------------------------------
        // 5. Mode 6C: Market Finder (5 Kind chips, Include Hull Variants, Refresh, Jump, Open)
        // ---------------------------------------------------------------------
        list += Step { c ->
            UiDriver.clickSubMode("Market Finder", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Market Finder", exact = true), "Mode 6C Market Finder activates")
            c.expect(UiDriver.isChecked("Commodity", exact = true), "Market Finder defaults to Commodity kind")

            // Read-only Market Finder regression check (before Refresh All Markets):
            // 1) All null-cargo submarkets (e.g. untouched Storage submarkets) must keep cargoNullOk == null
            //    so search never lazily allocates empty CargoData.
            // 2) All unrolled non-free submarkets (Open/Black/Military with sinceLastCargoUpdate > 0)
            //    must keep their sinceLastCargoUpdate, sinceSWUpdate, stack count, and ship count intact
            //    so search never triggers updateCargoPrePlayerInteraction() or rolls unvisited markets.
            val allSubmarkets = Global.getSector().economy.marketsCopy.flatMap { it.submarketsCopy }
            val nullSubmarketsBefore = allSubmarkets.filter { it.cargoNullOk == null }
            val unrolledNonFreeBefore = allSubmarkets.mapNotNull { sub ->
                val plugin = sub.plugin as? BaseSubmarketPlugin ?: return@mapNotNull null
                if (plugin.isFreeTransfer || plugin.sinceLastCargoUpdate <= 0f) return@mapNotNull null
                val cargo = sub.cargoNullOk
                UnrolledSubmarketSnap(
                    submarket = sub,
                    plugin = plugin,
                    sinceLastCargoUpdate = plugin.sinceLastCargoUpdate,
                    sinceSWUpdate = plugin.sinceSWUpdate,
                    stackCount = cargo?.stacksCopy?.size ?: -1,
                    shipCount = cargo?.mothballedShips?.membersListCopy?.size ?: -1
                )
            }
            val beforeNullCount = nullSubmarketsBefore.size
            val beforeUnrolledCount = unrolledNonFreeBefore.size
            c.expect(
                beforeNullCount > 0,
                "setup: sector has untouched submarkets with cargoNullOk == null before Refresh All Markets (count=$beforeNullCount)"
            )
            c.expect(
                beforeUnrolledCount > 0,
                "setup: sector has unrolled non-free submarkets with sinceLastCargoUpdate > 0 before Refresh All Markets (count=$beforeUnrolledCount)"
            )

            SectorActions.findItemInMarkets(FinderKind.COMMODITY, "supplies", false)

            val afterNullCount = nullSubmarketsBefore.count { it.cargoNullOk == null }
            c.eq(
                afterNullCount,
                beforeNullCount,
                "Market Finder read-only search preserves all $beforeNullCount untouched submarkets with cargoNullOk == null"
            )
            val afterUnrolledIntact = unrolledNonFreeBefore.count { snap ->
                val cargo = snap.submarket.cargoNullOk
                snap.plugin.sinceLastCargoUpdate == snap.sinceLastCargoUpdate &&
                    snap.plugin.sinceSWUpdate == snap.sinceSWUpdate &&
                    (cargo?.stacksCopy?.size ?: -1) == snap.stackCount &&
                    (cargo?.mothballedShips?.membersListCopy?.size ?: -1) == snap.shipCount
            }
            c.eq(
                afterUnrolledIntact,
                beforeUnrolledCount,
                "Market Finder read-only search leaves all $beforeUnrolledCount unrolled non-free submarkets unrolled (no updateCargoPrePlayerInteraction)"
            )

            UiDriver.clickChip("Weapon", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Weapon", exact = true), "Market Finder Weapon kind chip activates")
            c.expect(UiDriver.hasText("Select Weapon"), "Market Finder picker column updates to Select Weapon")
            UiDriver.clickChip("Fighter Wing", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Fighter Wing", exact = true), "Market Finder Fighter Wing kind chip activates")
            c.expect(
                UiDriver.hasText("Select Fighter Wing"),
                "Market Finder picker column updates to Select Fighter Wing"
            )
            UiDriver.clickChip("Ship Hull", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Ship Hull", exact = true), "Market Finder Ship Hull kind chip activates")
            c.expect(UiDriver.hasText("Select Ship Hull"), "Market Finder picker column updates to Select Ship Hull")
            c.expect(
                UiDriver.findCheckbox("Include Hull Variants", exact = true) != null,
                "Include Hull Variants checkbox renders when Ship Hull is selected"
            )
            c.expect(
                !UiDriver.isChecked("Include Hull Variants", exact = true),
                "Include Hull Variants starts unchecked"
            )
            UiDriver.toggleCheckbox("Include Hull Variants", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(
                UiDriver.isChecked("Include Hull Variants", exact = true),
                "Include Hull Variants toggles ON"
            )
            UiDriver.toggleCheckbox("Include Hull Variants", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(
                !UiDriver.isChecked("Include Hull Variants", exact = true),
                "Include Hull Variants toggles OFF"
            )
            UiDriver.clickChip("Special Item", exact = true)
            c.frames(3)
        }

        // Test Refresh All Markets on an empty Special Item result.
        list += Step { c ->
            c.expect(UiDriver.isChecked("Special Item", exact = true), "Market Finder Special Item kind chip activates")
            c.expect(
                UiDriver.findCheckbox("Include Hull Variants", exact = true) == null,
                "Include Hull Variants hides outside Ship Hull kind"
            )
            val specials = SectorActions.listFinderCatalog(FinderKind.SPECIAL)
            val unstockedCandidates = specials.filter { entry ->
                SectorActions.findItemInMarkets(FinderKind.SPECIAL, entry.id, false).isEmpty()
            }
            val unstocked = unstockedCandidates.firstOrNull { entry ->
                specials.count { other ->
                    other.id.contains(entry.id, ignoreCase = true) ||
                        other.name.contains(entry.id, ignoreCase = true)
                } == 1
            } ?: unstockedCandidates.firstOrNull()
            if (unstocked != null) {
                emptySpecialName = unstocked.name
                UiDriver.setTextField("Search item name or ID...", unstocked.id)
            } else {
                emptySpecialName = ""
            }
            c.frames(3)
        }

        list += Step { c ->
            if (emptySpecialName.isNotEmpty() && UiDriver.findRow(emptySpecialName) != null) {
                UiDriver.clickTableRow(emptySpecialName)
            }
            c.frames(3)
        }

        list += Step { c ->
            val refreshButtons = UiDriver.findButtons("Refresh All Markets", exact = true)
            if (emptySpecialName.isNotEmpty()) {
                c.expect(
                    UiDriver.hasText("Not currently stocked in any market or storage."),
                    "unstocked special item '$emptySpecialName' shows empty-result message"
                )
                c.expect(
                    refreshButtons.size >= 2,
                    "empty Market Finder result renders inline Refresh All Markets button (count=${refreshButtons.size})"
                )
            }
            val clickIdx = if (refreshButtons.size >= 2) 1 else 0
            UiDriver.clickButton("Refresh All Markets", exact = true, index = clickIdx)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(
                UiDriver.statusText().contains("Refreshed"),
                "Refresh All Markets reports refreshed submarket count (status='${UiDriver.statusText()}')"
            )
            c.expect(!UiDriver.isStatusError(), "Refresh All Markets completes with zero errors")

            if (UiDriver.isButtonEnabled("X", exact = true)) {
                UiDriver.clickButton("X", exact = true)
            }
            c.frames(3)
        }

        // Commodity -> search "supplies" -> select Supplies -> sorted results -> Jump -> Open.
        list += Step { c ->
            UiDriver.clickChip("Commodity", exact = true)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Commodity", exact = true), "Market Finder Commodity kind chip reactivates")
            UiDriver.setTextField("Search item name or ID...", "supplies")
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.findRow("Supplies") != null, "Market Finder catalog filters to Supplies")
            UiDriver.clickTableRow("Supplies")
            c.frames(3)
        }

        list += Step { c ->
            val hits = SectorActions.findItemInMarkets(FinderKind.COMMODITY, "supplies", false)
            c.expect(hits.isNotEmpty(), "Market Finder locates Supplies in sector markets (hits=${hits.size})")
            c.expect(
                UiDriver.hasText("Results for Supplies (${hits.size} hits)"),
                "Market Finder results header displays Supplies hit count"
            )

            // Verify distance sort order (same-system hits by localDist first, then other systems by distLY).
            var sortedOk = true
            for (i in 0 until hits.size - 1) {
                val a = hits[i]
                val b = hits[i + 1]
                val ok = when {
                    a.sameSystem && !b.sameSystem -> true
                    !a.sameSystem && b.sameSystem -> false
                    a.sameSystem && b.sameSystem -> a.localDist <= b.localDist + 0.05f
                    else -> a.distLY <= b.distLY + 0.05f
                }
                if (!ok) {
                    sortedOk = false
                    break
                }
            }
            c.expect(sortedOk, "Market Finder results are sorted by distance (same system first, then LY)")

            // Pick a visible non-hostile market in a DIFFERENT system for Jump + Open.
            val currentLocId = Global.getSector().playerFleet.containingLocation.id
            val allMarketNames = hits.map { it.marketName }
            val diffNonHostile = hits.filter {
                it.system != null &&
                    it.system.id != currentLocId &&
                    it.market.primaryEntity != null &&
                    !it.market.faction.isHostileTo(Factions.PLAYER)
            }
            val diffAny = hits.filter { it.system != null && it.system.id != currentLocId && it.market.primaryEntity != null }
            val anyValid = hits.filter { it.system != null && it.market.primaryEntity != null }

            val pick = findUniqueVisibleRow(allMarketNames, diffNonHostile)
                ?: findUniqueVisibleRow(allMarketNames, diffAny)
                ?: findUniqueVisibleRow(allMarketNames, anyValid)

            c.expect(pick != null, "Market Finder displays a visible market row with Jump and Open buttons")
            if (pick != null) {
                marketJumpMarketName = pick.marketName
                marketJumpSysId = pick.system!!.id
                marketOpenEntityId = pick.market.primaryEntity.id
                UiDriver.clickButtonInRow(marketJumpMarketName, "Jump", exact = true)
            }
            c.frames(3)
        }

        list += Step { c ->
            c.eq(
                Global.getSector().playerFleet.containingLocation.id,
                marketJumpSysId,
                "Market Finder inline Jump moved player to '$marketJumpMarketName' star system"
            )
            c.expect(UiDriver.isMenuOpen(), "cheat menu stays open after Market Finder inline Jump")

            // Now click inline Open on that same market (now same-system at top of results table).
            c.keepDialog(true)
            UiDriver.clickButtonInRow(marketJumpMarketName, "Open", exact = true)
            c.frames(35)
        }

        list += Step { c ->
            c.expect(!UiDriver.isMenuOpen(), "Market Finder inline Open closed cheat menu before opening dialog")
            val dialog = Global.getSector().campaignUI.currentInteractionDialog
            c.expect(dialog != null, "Market Finder inline Open opened remote market interaction dialog")
            if (dialog != null) {
                c.eq(
                    dialog.interactionTarget?.id,
                    marketOpenEntityId,
                    "opened remote market dialog targets '$marketJumpMarketName'"
                )
                dialog.dismiss()
            }
            c.keepDialog(false)
            c.frames(60)
        }

        list += Step { c ->
            c.eq(
                Global.getSector().campaignUI.currentInteractionDialog,
                null,
                "remote market dialog dismissed cleanly"
            )
            UiDriver.openMenu(c)
        }

        list += Step { c ->
            UiDriver.selectTab(CommandDeckTab.SECTOR)
            c.frames(3)
        }

        // ---------------------------------------------------------------------
        // 6. Mode 6D: Hidden Bases
        // ---------------------------------------------------------------------
        list += Step { c ->
            UiDriver.clickSubMode("Hidden Bases (", exact = false)
            c.frames(3)
        }

        list += Step { c ->
            c.expect(UiDriver.isChecked("Hidden Bases (", exact = false), "Mode 6D Hidden Bases activates")
            c.expect(
                UiDriver.hasText("Active Pirate & Luddic Path Bases ("),
                "Mode 6D renders Active Pirate & Luddic Path Bases heading"
            )
            c.expect(!UiDriver.isStatusError(), "Mode 6D renders cleanly with zero errors")

            val bases = SectorActions.listHiddenBases()
            if (bases.isEmpty()) {
                hiddenBaseFound = false
                c.expect(
                    UiDriver.hasText("No active Pirate or Luddic Path bases detected."),
                    "Mode 6D shows clean empty state when no active hidden bases exist"
                )
            } else {
                val firstBase = bases.first()
                hiddenBaseFound = true
                hiddenBaseName = firstBase.baseName
                hiddenBaseSysId = firstBase.system?.id
                hiddenBaseLocId = firstBase.entity?.containingLocation?.id
                c.expect(
                    UiDriver.findRow(hiddenBaseName) != null,
                    "Mode 6D table displays first active hidden base '$hiddenBaseName'"
                )
                UiDriver.clickButtonInRow(hiddenBaseName, "Jump", exact = true)
            }
            c.frames(3)
        }

        list += Step { c ->
            if (hiddenBaseFound) {
                val currentLocId = Global.getSector().playerFleet.containingLocation.id
                val expectedLocId = hiddenBaseSysId ?: hiddenBaseLocId
                if (expectedLocId != null) {
                    c.eq(
                        currentLocId,
                        expectedLocId,
                        "Mode 6D inline Jump moved player to hidden base '$hiddenBaseName' system"
                    )
                }
                c.expect(UiDriver.isMenuOpen(), "cheat menu stays open after Hidden Bases inline Jump")
            }

            // Return cleanly to saved Home star system before closing menu.
            if (UiDriver.isButtonEnabled("Home", exact = true, index = 0)) {
                UiDriver.clickButton("Home", exact = true, index = 0)
            }
            c.frames(3)
        }

        list += Step { c ->
            UiDriver.closeMenu(c)
        }

        return list
    }

    private fun clearHomeBookmark() {
        val data = Global.getSector().persistentData
        data.remove(PersistentCheatScripts.KEY_HOME_LOC_ID)
        data.remove(PersistentCheatScripts.KEY_HOME_ENTITY_ID)
        data.remove(PersistentCheatScripts.KEY_HOME_X)
        data.remove(PersistentCheatScripts.KEY_HOME_Y)
        data.remove(PersistentCheatScripts.KEY_HOME_LABEL)
    }

    private fun setExactHintTextField(exactHint: String, text: String) {
        val fields = UiDriver.findTextFields(onlyShown = true)
        val idx = fields.indexOfFirst { fc ->
            UiDriver.getTextFieldHint(fc.component as TextFieldAPI) == exactHint
        }
        check(idx >= 0) {
            val hints = fields.map { UiDriver.getTextFieldHint(it.component as TextFieldAPI) }
            "SectorTabTests: TextField with exact hint '$exactHint' not found. Visible hints: $hints"
        }
        UiDriver.setTextField(idx, text)
    }

    private fun resolveEntity(loc: LocationAPI, entityId: String): SectorEntityToken? =
        loc.getEntityById(entityId) ?: Global.getSector().getEntityById(entityId)

    private fun <T> findUniqueVisibleRow(allOrderedNames: List<String>, candidates: List<T>): T? {
        for (item in candidates) {
            val name = when (item) {
                is SectorActions.SystemRow -> item.name
                is SectorActions.LocalEntityRow -> item.name
                is SectorActions.MarketHitRow -> item.marketName
                else -> continue
            }
            if (UiDriver.findRow(name) == null) continue
            val firstIdx = allOrderedNames.indexOfFirst { it.equals(name, ignoreCase = true) }
            if (firstIdx < 0) continue
            val shadowedByEarlier = allOrderedNames.take(firstIdx).any { earlier ->
                earlier.contains(name, ignoreCase = true)
            }
            if (!shadowedByEarlier) return item
        }
        return candidates.firstOrNull { item ->
            val name = when (item) {
                is SectorActions.SystemRow -> item.name
                is SectorActions.LocalEntityRow -> item.name
                is SectorActions.MarketHitRow -> item.marketName
                else -> return@firstOrNull false
            }
            UiDriver.findRow(name) != null
        }
    }
}
