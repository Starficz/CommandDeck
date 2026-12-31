package livecheck

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.PlanetAPI
import com.fs.starfarer.api.campaign.econ.MarketAPI
import com.fs.starfarer.api.impl.campaign.ids.Commodities
import com.fs.starfarer.api.impl.campaign.ids.Industries
import com.fs.starfarer.api.impl.campaign.ids.Submarkets
import com.fs.starfarer.api.impl.campaign.population.CoreImmigrationPluginImpl
import com.fs.starfarer.api.ui.ButtonAPI
import com.fs.starfarer.api.ui.LabelAPI
import com.fs.starfarer.api.ui.ScrollPanelAPI
import com.fs.starfarer.api.util.Misc
import org.starficz.commanddeck.actions.ColonyActions
import org.starficz.commanddeck.state.CommandDeckTab
import org.starficz.commanddeck.ui.VanillaTooltips
import org.starficz.starui.FoundComponent
import org.starficz.starui.find
import org.starficz.starui.findAll

/**
 * Group "colonies": Tab 5 (Colonies & Markets) exhaustive live UI tests.
 *
 * Self-contained and order-independent for `--shards 3`. Creates a disposable player colony via
 * [Colony.make] so all destructive mutations (including Destroy Colony) never harm Core World
 * markets, drives every control through real [UiDriver] widgets, and verifies XStream reload
 * persistence for the stability cheat modifier.
 */
object ColoniesTabTests {
    private const val KEY_COL_ID = "col_test_market_id"
    private const val KEY_COL_NAME = "col_test_market_name"
    private const val KEY_PLANET_ID = "col_test_planet_id"
    private const val KEY_STORY_ID = "col_story_market_id"
    private const val KEY_STORY_NAME = "col_story_market_name"
    private const val KEY_STAB_MOD = "col_stab_mod_before_reload"

    private val ORE_CONDITION_IDS = listOf(
        "ore_sparse",
        "ore_moderate",
        "ore_abundant",
        "ore_rich",
        "ore_ultrarich"
    )

    @JvmStatic
    fun steps(): List<Step> {
        val steps = ArrayList<Step>()

        // =====================================================================
        // 1. Setup disposable player colony + open Colonies tab
        // =====================================================================
        steps += Step { c ->
            val planet = Colony.planets(1)[0]
            val market = Colony.make(planet, 4)

            // Normalize ore conditions on the random frontier planet so Add/Conflict checks are deterministic.
            for (oreId in ORE_CONDITION_IDS) {
                if (market.hasCondition(oreId)) {
                    market.removeCondition(oreId)
                }
            }
            market.reapplyConditions()

            val storyMarket = ColonyActions.getAllActiveMarkets()
                .firstOrNull { Misc.isStoryCritical(it) && it.primaryEntity != null && !it.primaryEntity.isDiscoverable }

            c.put(KEY_COL_ID, market.id)
            c.put(KEY_COL_NAME, market.name)
            c.put(KEY_PLANET_ID, planet.id)
            if (storyMarket != null) {
                c.put(KEY_STORY_ID, storyMarket.id)
                c.put(KEY_STORY_NAME, storyMarket.name)
            }

            c.expect(market.isPlayerOwned, "Setup: disposable colony is player-owned")
            c.eq(market.size, 4, "Setup: disposable colony initial size is 4")
            c.expect(!market.isPlanetConditionMarketOnly, "Setup: disposable colony is colonized")
            c.expect(!market.hasCondition("ore_rich") && !market.hasCondition("ore_ultrarich"), "Setup: disposable colony starts without ore_rich/ore_ultrarich")
            c.expect(storyMarket != null, "Setup: found story-critical Core World market for warning check")

            UiDriver.openMenu(c)
        }

        steps += Step { c ->
            UiDriver.selectTab(CommandDeckTab.COLONIES)
            c.frames(4)
        }

        // =====================================================================
        // 2. Market List, SearchBar + Clear X, All 4 Filter Chips, Refresh All
        // =====================================================================
        steps += Step { c ->
            c.expect(UiDriver.hasText("Sector Markets"), "Colonies tab renders Sector Markets heading")
            val colName = colName(c)
            UiDriver.setTextField("Search market", colName)
            c.frames(3)
        }

        steps += Step { c ->
            val colName = colName(c)
            c.eq(UiDriver.getTextFieldValue("Search market"), colName, "Market search TextField holds query")
            c.expect(UiDriver.findRow(colName) != null, "Market search shows disposable player colony")
            clickSearchClearX("Search market")
            c.frames(3)
        }

        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Search market"), "", "Market search clear X empties TextField")
            // Filter chip 1: Player
            UiDriver.clickChip("Player (")
            c.frames(3)
        }

        steps += Step { c ->
            val colName = colName(c)
            c.expect(UiDriver.isChecked("Player (", exact = false), "Player market filter chip is checked")
            c.expect(UiDriver.findRow(colName) != null, "Player filter lists our disposable colony")
            // Verify Core faction market does not appear under Player filter
            val storyName = storyName(c)
            UiDriver.setTextField("Search market", storyName)
            c.frames(3)
        }

        steps += Step { c ->
            val storyName = storyName(c)
            c.expect(UiDriver.findRow(storyName) == null, "Core faction market excluded under Player filter")
            // Filter chip 2: Faction
            UiDriver.clickChip("Faction (")
            c.frames(3)
        }

        steps += Step { c ->
            val storyName = storyName(c)
            c.expect(UiDriver.isChecked("Faction (", exact = false), "Faction market filter chip is checked")
            c.expect(UiDriver.findRow(storyName) != null, "Faction filter shows Core market '$storyName'")
            // Verify player colony excluded under Faction filter
            UiDriver.setTextField("Search market", colName(c))
            c.frames(3)
        }

        steps += Step { c ->
            val colName = colName(c)
            c.expect(UiDriver.findRow(colName) == null, "Player colony excluded under Faction filter")
            clickSearchClearX("Search market")
            c.frames(3)
        }

        steps += Step { c ->
            // Filter chip 3: Docked
            UiDriver.clickChip("Docked (")
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.isChecked("Docked (", exact = false), "Docked market filter chip is checked")
            c.expect(UiDriver.hasText("No matching markets."), "Docked filter shows empty state when undocked")
            // Filter chip 4: All
            UiDriver.clickChip("All (")
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.isChecked("All (", exact = false), "All market filter chip is checked")
            // Refresh All Sector Markets (ForceMarketUpdate)
            UiDriver.clickButton("Refresh All Sector Markets", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val status = UiDriver.statusText()
            c.expect(!UiDriver.isStatusError(), "Refresh All Sector Markets succeeds without error")
            c.expect(
                status.contains("Refreshed", ignoreCase = true) && status.contains("markets", ignoreCase = true),
                "Refresh All Sector Markets reports sector refresh summary (got '$status')"
            )
            // Explicitly search and select our disposable colony for Header + Sub-Tab tests
            UiDriver.setTextField("Search market", colName(c))
            c.frames(3)
        }

        steps += Step { c ->
            UiDriver.clickTableRow(colName(c))
            c.frames(3)
        }

        steps += Step { c ->
            clickSearchClearX("Search market")
            c.frames(3)
        }

        // =====================================================================
        // 3. Market Header Actions: Refresh Market + Open Market
        // =====================================================================
        steps += Step { c ->
            val colName = colName(c)
            c.expect(UiDriver.hasText("$colName (Player)"), "Right pane heading shows selected player colony")
            c.expect(UiDriver.hasText("Stability:"), "Market header telemetry strip renders 'Stability:' label")
            UiDriver.clickButton("Refresh Market", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val colName = colName(c)
            val status = UiDriver.statusText()
            c.expect(!UiDriver.isStatusError(), "Refresh Market succeeds without error")
            c.expect(
                status.contains("Refreshed", ignoreCase = true) && status.contains(colName),
                "Refresh Market status mentions colony name (got '$status')"
            )
            // Open Market: keepDialog(true) so Runner does not auto-dismiss before next step verifies it
            c.keepDialog(true)
            UiDriver.clickButton("Open Market", exact = true)
            c.frames(10)
        }

        steps += Step { c ->
            val market = colMarket(c)
            val dialog = Global.getSector().campaignUI.currentInteractionDialog
            c.expect(!UiDriver.isMenuOpen(), "Open Market closed the cheat menu before opening dialog")
            c.expect(dialog != null, "Open Market opened remote market interaction dialog")
            c.eq(dialog?.interactionTarget, market.primaryEntity, "Open Market dialog targets our test colony")
            dialog?.dismiss()
            c.keepDialog(false)
            c.frames(6)
        }

        steps += Step { c ->
            c.expect(Global.getSector().campaignUI.currentInteractionDialog == null, "Remote market dialog dismissed cleanly")
            UiDriver.openMenu(c)
        }

        steps += Step { c ->
            UiDriver.selectTab(CommandDeckTab.COLONIES)
            c.frames(4)
        }

        steps += Step { c ->
            // Ensure our disposable colony is selected on Overview sub-tab
            UiDriver.setTextField("Search market", colName(c))
            c.frames(3)
        }

        steps += Step { c ->
            UiDriver.clickTableRow(colName(c))
            c.frames(3)
        }

        steps += Step { c ->
            clickSearchClearX("Search market")
            UiDriver.clickButton("Overview", exact = true)
            c.frames(3)
        }

        // =====================================================================
        // 4. Inner Sub-Tab 1 (Overview): SetMarketSize (1..10 AreaCheckbox pip bank)
        // =====================================================================
        steps += Step { c ->
            c.expect(
                UiDriver.findButtons("-", exact = true).size == 1 && UiDriver.findButtons("+", exact = true).size == 1,
                "Overview has only the Stability NumberField '-'/ '+' buttons (no removed Colony Size stepper)"
            )
            c.expect(UiDriver.hasText("Current Size:"), "Colony Size displays 'Current Size:' label")
            c.expect(UiDriver.isChecked("4", exact = true), "Size pip '4' starts checked for size-4 colony")
            // Size pip '3'
            UiDriver.clickChip("3", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            assertSizeSynced(c, colMarket(c), 3, "SetMarketSize pip '3'")
            c.expect(UiDriver.isChecked("3", exact = true), "Size pip '3' is highlighted/checked")
            c.expect(!UiDriver.isChecked("4", exact = true), "Size pip '4' is unchecked after switching to 3")
            // Size pip '6'
            UiDriver.clickChip("6", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            assertSizeSynced(c, colMarket(c), 6, "SetMarketSize pip '6'")
            c.expect(UiDriver.isChecked("6", exact = true), "Size pip '6' is highlighted/checked")
            // Size pip '8'
            UiDriver.clickChip("8", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            assertSizeSynced(c, colMarket(c), 8, "SetMarketSize pip '8'")
            c.expect(UiDriver.isChecked("8", exact = true), "Size pip '8' is highlighted/checked")
            // Restore baseline size 4 via pip '4'
            UiDriver.clickChip("4", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            assertSizeSynced(c, colMarket(c), 4, "SetMarketSize pip '4' baseline restore")
            c.expect(UiDriver.isChecked("4", exact = true), "Size pip '4' is checked after restore")

            // =================================================================
            // 5. Overview: Hybrid Market Stability (Slider + NumberField + Max/Reset + c.reload())
            // =================================================================
            val m = colMarket(c)
            c.expect(
                UiDriver.findButton("-5", exact = true) == null &&
                    UiDriver.findButton("-1", exact = true) == null &&
                    UiDriver.findButton("+1", exact = true) == null &&
                    UiDriver.findButton("+5", exact = true) == null,
                "Stability omits removed '-5'/'-1'/'+1'/'+5' delta buttons"
            )
            c.expect(m.stability.getFlatStatMod(ColonyActions.STABILITY_MOD_ID) == null, "Stability starts with no cmddeck_stability flat mod")
            c.expect(!UiDriver.isButtonEnabled("Reset Bonus", exact = true), "Reset Bonus disabled when stability bonus is 0")

            // Drive draggable Market Stability Slider to 9f first (guaranteed > natural base on frontier colony)
            UiDriver.setSlider(0, 9f)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            val mod = m.stability.getFlatStatMod(ColonyActions.STABILITY_MOD_ID)
            c.near(m.stabilityValue, 9f, 0.01f, "Stability Slider at 9f sets market.stabilityValue to 9.0")
            c.expect(mod != null && mod.value > 0f, "Stability Slider at 9f applies positive cmddeck_stability flat mod (got ${mod?.value})")
            c.expect(UiDriver.hasText("(Bonus:"), "Stability Slider label displays plain-English '(Bonus:' readout")
            c.expect(UiDriver.isButtonEnabled("Reset Bonus", exact = true), "Reset Bonus enabled after Slider change to 9f")
            c.eq(UiDriver.getTextFieldValue("Stability"), "9", "Stability NumberField syncs to '9' after Slider drag")

            // Drive draggable Market Stability Slider down to 2f
            UiDriver.setSlider(0, 2f)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.near(m.stabilityValue, 2f, 0.01f, "Stability Slider at 2f lowers market.stabilityValue to 2.0")
            c.eq(UiDriver.getTextFieldValue("Stability"), "2", "Stability NumberField syncs to '2' after Slider drag")

            // NumberField("Stability"): submit exact '4'
            UiDriver.submitNumberField("Stability", "4")
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.near(m.stabilityValue, 4f, 0.01f, "Stability NumberField submit '4' sets market.stabilityValue to 4.0")
            c.near(UiDriver.getSliderValue(0), 4f, 0.1f, "Stability Slider syncs to 4f after NumberField submit")
            c.eq(UiDriver.getTextFieldValue("Stability"), "4", "Stability NumberField displays '4'")

            // NumberField("Stability"): step + (4 -> 5, step = 1)
            UiDriver.stepNumberField("Stability", positive = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.near(m.stabilityValue, 5f, 0.01f, "Stability NumberField step '+' raises stability from 4 to 5")
            c.near(UiDriver.getSliderValue(0), 5f, 0.1f, "Stability Slider syncs to 5f after step '+'")
            c.eq(UiDriver.getTextFieldValue("Stability"), "5", "Stability NumberField displays '5'")

            // NumberField("Stability"): step - (5 -> 4, step = 1)
            UiDriver.stepNumberField("Stability", positive = false)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.near(m.stabilityValue, 4f, 0.01f, "Stability NumberField step '-' lowers stability from 5 to 4")
            c.near(UiDriver.getSliderValue(0), 4f, 0.1f, "Stability Slider syncs to 4f after step '-'")
            c.eq(UiDriver.getTextFieldValue("Stability"), "4", "Stability NumberField displays '4'")

            // NumberField("Stability"): Shift + scroll up (bigStep = 2: 4 -> 6)
            UiDriver.scrollNumberField("Stability", notches = 1, shift = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.near(m.stabilityValue, 6f, 0.01f, "Stability NumberField Shift+scroll raises stability by bigStep 2 (4 -> 6)")
            c.near(UiDriver.getSliderValue(0), 6f, 0.1f, "Stability Slider syncs to 6f after Shift+scroll")
            c.eq(UiDriver.getTextFieldValue("Stability"), "6", "Stability NumberField displays '6'")

            // NumberField("Stability"): relative submit '+2' (allowRelativeSign = true: 6 -> 8)
            UiDriver.submitNumberField("Stability", "+2")
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.near(m.stabilityValue, 8f, 0.01f, "Stability NumberField relative submit '+2' raises stability from 6 to 8")
            c.near(UiDriver.getSliderValue(0), 8f, 0.1f, "Stability Slider syncs to 8f after relative submit")

            // Max (10)
            UiDriver.clickButton("Max (10)", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            val modVal = m.stability.getFlatStatMod(ColonyActions.STABILITY_MOD_ID)?.value ?: 0f
            c.near(m.stabilityValue, 10f, 0.01f, "Stability 'Max (10)' reaches 10.0 stabilityValue")
            c.expect(modVal > 0f, "Stability 'Max (10)' applied positive cmddeck_stability flat mod (got $modVal)")
            c.near(UiDriver.getSliderValue(0), 10f, 0.1f, "Stability Slider syncs to 10f after Max (10)")
            c.eq(UiDriver.getTextFieldValue("Stability"), "10", "Stability NumberField displays '10' after Max (10)")
            c.expect(!UiDriver.isNumberFieldStepEnabled("Stability", positive = true), "Stability NumberField '+' button disabled at max 10")
            c.put(KEY_STAB_MOD, modVal)
            // Close menu cleanly before XStream save + quickLoad
            UiDriver.closeMenu(c, waitFrames = 5)
        }

        steps += Step { c ->
            c.reload()
        }

        steps += Step { c ->
            val m = c.market(KEY_COL_ID)
            c.expect(m != null, "Post-reload: disposable test colony survived XStream reload")
            UiDriver.openMenu(c)
        }

        steps += Step { c ->
            UiDriver.selectTab(CommandDeckTab.COLONIES)
            c.frames(4)
        }

        steps += Step { c ->
            UiDriver.setTextField("Search market", colName(c))
            c.frames(3)
        }

        steps += Step { c ->
            UiDriver.clickTableRow(colName(c))
            c.frames(3)
        }

        steps += Step { c ->
            clickSearchClearX("Search market")
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            val expectedMod = (c.get(KEY_STAB_MOD) as? Number)?.toFloat() ?: 0f
            val survivedMod = m.stability.getFlatStatMod(ColonyActions.STABILITY_MOD_ID)
            c.expect(survivedMod != null, "Post-reload: cmddeck_stability flat mod survived XStream reload")
            c.near(survivedMod?.value ?: 0f, expectedMod, 0.01f, "Post-reload: cmddeck_stability value preserved")
            c.near(m.stabilityValue, 10f, 0.01f, "Post-reload: effective market stability remains 10")
            c.expect(UiDriver.isButtonEnabled("Reset Bonus", exact = true), "Post-reload: Reset Bonus button is enabled")
            UiDriver.clickButton("Reset Bonus", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(m.stability.getFlatStatMod(ColonyActions.STABILITY_MOD_ID) == null, "Reset Bonus removed cmddeck_stability flat mod")
            c.expect(!UiDriver.isButtonEnabled("Reset Bonus", exact = true), "Reset Bonus disabled after clearing flat mod")

            // =================================================================
            // 6. Inner Sub-Tab 2 (Conditions)
            // =================================================================
            UiDriver.clickButton("Conditions (", exact = false)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.hasText("Active Conditions ("), "Conditions sub-tab renders Active Conditions section")

            // Verify population_* active condition chip is locked (has no remove X button)
            val popChip = findConditionChip("Population")
            c.expect(popChip != null, "Active Conditions lists Population chip")
            val popChipButtons = popChip?.findAll { it.kind == "Button" } ?: emptyList()
            c.eq(popChipButtons.size, 0, "Population condition chip has no remove button")

            // Verify population_* conditions cannot be added via picker
            UiDriver.setTextField("Search condition", "population_")
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.hasText("No matching market conditions."), "Condition picker excludes population_* conditions")
            clickSearchClearX("Search condition")
            c.frames(3)
        }

        steps += Step { c ->
            c.eq(UiDriver.getTextFieldValue("Search condition"), "", "Condition search clear X empties field")
            // Test all 5 category chips: Resources, Climate, Ruins, Other, All
            UiDriver.clickChip("Resources", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.isChecked("Resources", exact = true), "Condition category chip 'Resources' checked")
            c.expect(
                UiDriver.hasText("Ore") || UiDriver.hasText("Farmland") || UiDriver.hasText("Volatiles") || UiDriver.hasText("Organics"),
                "Resources category displays resource conditions"
            )
            UiDriver.clickChip("Climate", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.isChecked("Climate", exact = true), "Condition category chip 'Climate' checked")
            UiDriver.clickChip("Ruins", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.isChecked("Ruins", exact = true), "Condition category chip 'Ruins' checked")
            c.expect(UiDriver.hasText("Ruins"), "Ruins category displays ruins conditions")
            UiDriver.clickChip("Other", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.isChecked("Other", exact = true), "Condition category chip 'Other' checked")
            UiDriver.clickChip("All", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.isChecked("All", exact = true), "Condition category chip 'All' checked")
            // Add ore_rich via picker search
            UiDriver.setTextField("Search condition", "ore_rich")
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.findRow("Rich Ore Deposits") != null, "Condition search 'ore_rich' shows Rich Ore Deposits")
            UiDriver.clickButtonInRow("Rich Ore Deposits", "Add", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(m.hasCondition("ore_rich"), "Adding ore_rich adds condition to market")
            c.expect(!m.isPlanetConditionMarketOnly, "Market remains colonized after adding ore_rich")
            c.eq(m.surveyLevel, MarketAPI.SurveyLevel.FULL, "Market remains FULL surveyed after adding ore_rich")
            c.expect(m.getCondition("ore_rich")?.isSurveyed == true, "Added ore_rich condition is marked surveyed")
            c.expect(!UiDriver.isButtonInRowEnabled("Rich Ore Deposits", "Active", exact = true), "Rich Ore Deposits row shows disabled Active button")

            // Add conflicting condition ore_ultrarich
            UiDriver.setTextField("Search condition", "ore_ultrarich")
            c.frames(3)
        }

        steps += Step { c ->
            val ultraRow = UiDriver.findRow("Ultrarich Ore Deposits")
            c.expect(ultraRow != null, "Condition search 'ore_ultrarich' shows Ultrarich Ore Deposits")
            c.expect(
                rowHasLabel(ultraRow, "Rich Ore Deposits"),
                "Ultrarich Ore Deposits row displays conflicting Rich Ore Deposits in Replaces column"
            )
            UiDriver.clickButtonInRow("Ultrarich Ore Deposits", "Add", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(m.hasCondition("ore_ultrarich"), "Conflict resolution added ore_ultrarich")
            c.expect(!m.hasCondition("ore_rich"), "Conflict resolution auto-replaced ore_rich with ore_ultrarich")

            // Ensure Active Conditions scroll box shows the newly appended Ultrarich Ore Deposits chip
            scrollActiveConditionsToBottom()
            c.frames(2)
        }

        steps += Step { c ->
            UiDriver.clickButtonInRow("Ultrarich Ore Deposits", "X", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(!m.hasCondition("ore_ultrarich"), "Clicking X on Active Condition chip removed ore_ultrarich")
            clickSearchClearX("Search condition")
            c.frames(3)
        }

        // =====================================================================
        // 7. Inner Sub-Tab 3 (Industries & Submarkets) + Fast Build paths
        // =====================================================================
        steps += Step { c ->
            UiDriver.clickButton("Industries & Submarkets", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(UiDriver.hasText("Operational (Size 4)"), "Population & Infrastructure displays 'Operational (Size 4)'")
            c.expect(
                !UiDriver.isButtonInRowEnabled("Population & Infrastructure", "Remove", exact = true),
                "Population & Infrastructure Remove button is disabled"
            )

            // Regression check: previewing uninstalled industries must never mutate live colony state
            val previewSpec = listOf(Industries.HEAVYINDUSTRY, Industries.LIGHTINDUSTRY, Industries.COMMERCE)
                .mapNotNull { Global.getSettings().getIndustrySpec(it) }
                .firstOrNull { !m.hasIndustry(it.id) }
            c.expect(previewSpec != null, "Industry preview regression: found uninstalled production industry spec")
            if (previewSpec != null) {
                val beforeIndustryIds = m.industries.map { it.id }
                val beforeSubmarkets = m.submarketsCopy.size
                val beforeCommEntries = m.commDirectory?.entriesCopy?.size ?: 0

                VanillaTooltips.clearCaches()
                val preview = VanillaTooltips.getOrComputeIndustryPreview(previewSpec, m)

                c.expect(!m.hasIndustry(previewSpec.id), "Industry preview did not install '${previewSpec.id}' on live colony")
                c.eq(m.industries.map { it.id }, beforeIndustryIds, "Industry preview preserved live colony industry list")
                c.eq(m.submarketsCopy.size, beforeSubmarkets, "Industry preview preserved live colony submarket count")
                c.eq(m.commDirectory?.entriesCopy?.size ?: 0, beforeCommEntries, "Industry preview preserved live colony comm directory entries")
                c.expect(preview.buildCost >= 0f, "Industry preview reported non-negative buildCost (got ${preview.buildCost})")
                if (previewSpec.id == Industries.HEAVYINDUSTRY || previewSpec.id == Industries.LIGHTINDUSTRY) {
                    c.expect(
                        preview.supply.isNotEmpty(),
                        "Industry preview for '${previewSpec.id}' reported non-empty production supply"
                    )
                }
            }

            // Core World regression check: previewing Heavy Industry on Jangala (with transient conditions)
            // must preserve Jangala's live state and compute real size/hazard-scaled supply, demand, and upkeep
            val heavySpec = Global.getSettings().getIndustrySpec(Industries.HEAVYINDUSTRY)
            val jangala = Global.getSector().economy.getMarket("jangala")
            if (heavySpec != null && jangala != null && !jangala.hasIndustry(Industries.HEAVYINDUSTRY)) {
                val jangalaBeforeIds = jangala.industries.map { it.id }
                val jangalaBeforeSubmarkets = jangala.submarketsCopy.size
                val jangalaBeforeComm = jangala.commDirectory?.entriesCopy?.size ?: 0

                VanillaTooltips.clearCaches()
                val jangalaPreview = VanillaTooltips.getOrComputeIndustryPreview(heavySpec, jangala)

                c.expect(!jangala.hasIndustry(Industries.HEAVYINDUSTRY), "Jangala industry preview did not install heavyindustry")
                c.eq(jangala.industries.map { it.id }, jangalaBeforeIds, "Jangala industry preview preserved live industries")
                c.eq(jangala.submarketsCopy.size, jangalaBeforeSubmarkets, "Jangala industry preview preserved live submarket count")
                c.eq(jangala.commDirectory?.entriesCopy?.size ?: 0, jangalaBeforeComm, "Jangala industry preview preserved live comm directory entries")
                c.expect(jangalaPreview.supply.isNotEmpty(), "Jangala Heavy Industry preview reports non-empty supply")
                c.expect(jangalaPreview.demand.isNotEmpty(), "Jangala Heavy Industry preview reports non-empty demand")
                c.expect(
                    jangalaPreview.upkeep > heavySpec.upkeep,
                    "Jangala Heavy Industry preview upkeep (${jangalaPreview.upkeep}) exceeds raw spec default (${heavySpec.upkeep})"
                )
            }

            // Open + Add Industry picker
            UiDriver.clickButton("+ Add Industry", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.isChecked("Instant Complete", exact = true), "Instant Complete starts checked")
            // Verify optional Params TextField accepts and clears input
            UiDriver.setTextField("Optional space-separated industry parameters", "alpha_core")
            c.frames(2)
        }

        steps += Step { c ->
            c.eq(
                UiDriver.getTextFieldValue("Optional space-separated industry parameters"),
                "alpha_core",
                "Industry Params TextField accepts text"
            )
            UiDriver.setTextField("Optional space-separated industry parameters", "")
            // Toggle Instant Complete OFF so Mining queues as building
            UiDriver.toggleCheckbox("Instant Complete", exact = true)
            c.frames(2)
        }

        steps += Step { c ->
            c.expect(!UiDriver.isChecked("Instant Complete", exact = true), "Instant Complete toggled OFF")
            UiDriver.setTextField("Search industry", "mining")
            c.frames(3)
        }

        steps += Step { c ->
            UiDriver.clickButtonInRow("Mining", "Add", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            val mining = m.getIndustry(Industries.MINING)
            c.expect(mining != null, "Mining industry added to colony")
            c.expect(mining?.isBuilding == true, "Mining is building when Instant Complete is OFF")
            c.expect(UiDriver.isButtonEnabled("Fast Build (1)", exact = true), "Header 'Fast Build (1)' enabled while 1 industry builds")

            // Return to Active Industries and verify inline Finish button
            UiDriver.clickButton("Back to Active", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val miningRow = UiDriver.findRow("Mining")
            c.expect(rowHasLabel(miningRow, "Building ("), "Active Industries row shows Building status for Mining")
            UiDriver.clickButtonInRow("Mining", "Finish", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(m.getIndustry(Industries.MINING)?.isBuilding == false, "Inline Finish completed Mining construction")
            c.expect(!UiDriver.isButtonEnabled("Fast Build (0)", exact = true), "Header 'Fast Build (0)' disabled once construction finishes")

            // Queue Commerce (Instant Complete still OFF) to test Overview 'Finish This Market'
            UiDriver.clickButton("+ Add Industry", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(!UiDriver.isChecked("Instant Complete", exact = true), "Instant Complete remains OFF for Commerce build")
            UiDriver.setTextField("Search industry", "commerce")
            c.frames(3)
        }

        steps += Step { c ->
            UiDriver.clickButtonInRow("Commerce", "Add", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(m.getIndustry(Industries.COMMERCE)?.isBuilding == true, "Commerce queued as building")
            UiDriver.clickButton("Overview", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.isButtonEnabled("Finish This Market (1)", exact = true), "Overview 'Finish This Market (1)' enabled")
            UiDriver.clickButton("Finish This Market (1)", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(m.getIndustry(Industries.COMMERCE)?.isBuilding == false, "Overview 'Finish This Market' completed Commerce")
            c.expect(!UiDriver.isButtonEnabled("Finish This Market (0)", exact = true), "Overview 'Finish This Market (0)' disabled afterwards")
            c.expect(!UiDriver.isButtonEnabled("Finish All Player Colonies", exact = true), "Overview 'Finish All Player Colonies' disabled when 0 player builds are active")

            // Queue Light Industry (Instant Complete still OFF) to test Overview 'Finish All Player Colonies'
            UiDriver.clickButton("Industries & Submarkets", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            // Add Industry picker stays open in industryAddMode
            UiDriver.setTextField("Search industry", "lightindustry")
            c.frames(3)
        }

        steps += Step { c ->
            UiDriver.clickButtonInRow("Light Industry", "Add", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(m.getIndustry(Industries.LIGHTINDUSTRY)?.isBuilding == true, "Light Industry queued as building")
            UiDriver.clickButton("Overview", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.isButtonEnabled("Finish All Player Colonies", exact = true), "Overview 'Finish All Player Colonies' enabled while Light Industry is building")
            UiDriver.clickButton("Finish All Player Colonies", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(m.getIndustry(Industries.LIGHTINDUSTRY)?.isBuilding == false, "Overview 'Finish All Player Colonies' completed Light Industry")
            c.expect(!UiDriver.isButtonEnabled("Finish All Player Colonies", exact = true), "Overview 'Finish All Player Colonies' disabled again once all player builds complete")
            c.expect(!UiDriver.isStatusError(), "Finish All Player Colonies reported success")

            // Switch back to Industries & Submarkets for upgrade chain + Remove + Submarkets
            UiDriver.clickButton("Industries & Submarkets", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            // Turn Instant Complete back ON and test upgrade chain: Patrol HQ -> Military Base
            UiDriver.toggleCheckbox("Instant Complete", exact = true)
            c.frames(2)
        }

        steps += Step { c ->
            c.expect(UiDriver.isChecked("Instant Complete", exact = true), "Instant Complete toggled back ON")
            UiDriver.setTextField("Search industry", "patrolhq")
            c.frames(3)
        }

        steps += Step { c ->
            UiDriver.clickButtonInRow("Patrol HQ", "Add", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(m.hasIndustry(Industries.PATROLHQ), "Patrol HQ added with Instant Complete ON")
            c.expect(m.getIndustry(Industries.PATROLHQ)?.isBuilding == false, "Patrol HQ finished immediately with Instant Complete ON")
            UiDriver.setTextField("Search industry", "militarybase")
            c.frames(3)
        }

        steps += Step { c ->
            val mbRow = UiDriver.findRow("Military Base")
            c.expect(rowHasLabel(mbRow, "Patrol HQ"), "Military Base picker row lists Patrol HQ in Replaces column")
            UiDriver.clickButtonInRow("Military Base", "Add", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(m.hasIndustry(Industries.MILITARYBASE), "Upgrade chain installed Military Base")
            c.expect(!m.hasIndustry(Industries.PATROLHQ), "Upgrade chain cleanly replaced Patrol HQ without duplicates")
            c.expect(m.getIndustry(Industries.MILITARYBASE)?.isBuilding == false, "Military Base finished immediately")
            UiDriver.clickButton("Back to Active", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            UiDriver.clickButtonInRow("Military Base", "Remove", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(!m.hasIndustry(Industries.MILITARYBASE), "Remove button cleanly removed Military Base")

            // =================================================================
            // 8. Submarkets Checklist + Storage Non-Empty Confirmation Guard
            // =================================================================
            val expectedSubmarkets = listOf(
                "Black Market",
                "Military",
                "Open Market",
                "Resource Stockpiles",
                "Storage"
            )
            for (label in expectedSubmarkets) {
                c.expect(
                    UiDriver.findCheckbox(label, exact = true) != null,
                    "Submarkets checklist displays clean single-line label '$label'"
                )
            }

            // Toggle Military ON
            c.expect(!m.hasSubmarket(Submarkets.GENERIC_MILITARY), "Colony starts without Military submarket")
            UiDriver.toggleCheckbox("Military", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(m.hasSubmarket(Submarkets.GENERIC_MILITARY), "Toggling Military ON adds generic_military submarket")
            c.expect(UiDriver.isChecked("Military", exact = true), "Military checkbox is checked")
            // Toggle Military OFF
            UiDriver.toggleCheckbox("Military", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(!m.hasSubmarket(Submarkets.GENERIC_MILITARY), "Toggling Military OFF removes generic_military submarket")
            c.expect(!UiDriver.isChecked("Military", exact = true), "Military checkbox is unchecked")
            // Toggle Black Market ON
            UiDriver.toggleCheckbox("Black Market", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(m.hasSubmarket(Submarkets.SUBMARKET_BLACK), "Toggling Black Market ON adds black_market submarket")
            c.expect(UiDriver.isChecked("Black Market", exact = true), "Black Market checkbox is checked")
            // Toggle Black Market OFF
            UiDriver.toggleCheckbox("Black Market", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(!m.hasSubmarket(Submarkets.SUBMARKET_BLACK), "Toggling Black Market OFF removes black_market submarket")
            c.expect(!UiDriver.isChecked("Black Market", exact = true), "Black Market checkbox is unchecked")

            // Put 10 metals into Storage submarket so unchecking Storage triggers confirmation Dialog
            c.expect(m.hasSubmarket(Submarkets.SUBMARKET_STORAGE), "Colony has Storage submarket before guard test")
            m.getSubmarket(Submarkets.SUBMARKET_STORAGE).cargo.addCommodity(Commodities.METALS, 10f)
            c.expect(ColonyActions.getStorageContentsCount(m).first >= 1, "Storage submarket holds at least 1 cargo stack")

            UiDriver.toggleCheckbox("Storage", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "Unchecking non-empty Storage opens Confirm Dialog")
            c.expect(UiDriver.hasText("Remove Storage submarket"), "Storage Confirm Dialog warns about removing Storage")
            UiDriver.cancelDialog()
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(!UiDriver.hasVisibleDialog(), "Cancel closed Storage Confirm Dialog")
            c.expect(m.hasSubmarket(Submarkets.SUBMARKET_STORAGE), "Cancel kept Storage submarket intact")
            val metals = m.getSubmarket(Submarkets.SUBMARKET_STORAGE)?.cargo?.getCommodityQuantity(Commodities.METALS) ?: 0f
            c.expect(metals >= 10f, "Cancel preserved stored metals in Storage (got $metals)")
            c.expect(UiDriver.isChecked("Storage", exact = true), "Storage checkbox stayed checked after Cancel")

            // Uncheck Storage again and Confirm removal
            UiDriver.toggleCheckbox("Storage", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "Second uncheck of non-empty Storage opens Confirm Dialog")
            UiDriver.confirmDialog("Remove")
            c.frames(3)
        }

        steps += Step { c ->
            val m = colMarket(c)
            c.expect(!UiDriver.hasVisibleDialog(), "Confirm closed Storage Confirm Dialog")
            c.expect(!m.hasSubmarket(Submarkets.SUBMARKET_STORAGE), "Confirm removed Storage submarket cleanly")
            c.expect(!UiDriver.isChecked("Storage", exact = true), "Storage checkbox unchecked after removal")

            // =================================================================
            // 9. Destroy Colony: Story-Critical Warning + Cancel, then Destroy Disposable
            // =================================================================
            UiDriver.clickButton("Overview", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            UiDriver.setTextField("Search market", storyName(c))
            c.frames(3)
        }

        steps += Step { c ->
            UiDriver.clickTableRow(storyName(c))
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(
                UiDriver.hasText("Story-critical market:"),
                "Overview renders story-critical warning text for Core market '${storyName(c)}'"
            )
            UiDriver.clickButton("Destroy Colony", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            c.expect(UiDriver.hasVisibleDialog(), "Destroy Colony opens Confirm Dialog for story-critical market")
            c.expect(
                UiDriver.hasText("Story-critical market:"),
                "Confirm Dialog displays story-critical consequence warning"
            )
            UiDriver.cancelDialog()
            c.frames(3)
        }

        steps += Step { c ->
            val storyId = c.get(KEY_STORY_ID) as String
            val storyMarket = Global.getSector().economy.getMarket(storyId)
            c.expect(!UiDriver.hasVisibleDialog(), "Cancel closed Destroy Colony Dialog")
            c.expect(
                storyMarket != null && !storyMarket.isPlanetConditionMarketOnly,
                "Story-critical market '${storyName(c)}' remained untouched after Cancel"
            )

            // Select our disposable test colony and destroy it cleanly
            UiDriver.setTextField("Search market", colName(c))
            c.frames(3)
        }

        steps += Step { c ->
            UiDriver.clickTableRow(colName(c))
            c.frames(3)
        }

        steps += Step { c ->
            val colName = colName(c)
            c.expect(UiDriver.hasText("$colName (Player)"), "Disposable test colony selected before Destroy Colony")
            c.expect(
                !UiDriver.hasText("Story-critical market:"),
                "Non-story-critical disposable colony omits story-critical Danger Zone warning text"
            )
            UiDriver.clickButton("Destroy Colony", exact = true)
            c.frames(3)
        }

        steps += Step { c ->
            val colName = colName(c)
            c.expect(UiDriver.hasVisibleDialog(), "Destroy Colony opens Confirm Dialog for disposable colony")
            c.expect(UiDriver.hasText("Destroy colony $colName?"), "Confirm Dialog names disposable colony '$colName'")
            UiDriver.confirmDialog("Destroy")
            c.frames(5)
        }

        steps += Step { c ->
            val colId = c.get(KEY_COL_ID) as String
            val planetId = c.get(KEY_PLANET_ID) as String
            val remainingMarket = Global.getSector().economy.getMarket(colId)
            val planet = Global.getSector().getEntityById(planetId) as? PlanetAPI
            c.expect(!UiDriver.hasVisibleDialog(), "Destroy Confirm Dialog closed")
            c.expect(remainingMarket == null, "Disposable test colony removed from sector economy")
            c.expect(
                planet?.market?.isPlanetConditionMarketOnly == true,
                "Disposable test planet cleanly decivilized to planet-condition-only market"
            )
            c.expect(!UiDriver.isStatusError(), "Destroy Colony completed without error")

            // Clean up search bar and close menu
            UiDriver.setTextField("Search market", "")
            UiDriver.closeMenu(c)
        }

        return steps
    }

    private fun colMarket(c: Ctx): MarketAPI =
        c.market(KEY_COL_ID) ?: error("ColoniesTabTests: disposable colony not found in economy")

    private fun colName(c: Ctx): String =
        c.get(KEY_COL_NAME) as? String ?: error("ColoniesTabTests: disposable colony name missing")

    private fun storyName(c: Ctx): String =
        c.get(KEY_STORY_NAME) as? String ?: error("ColoniesTabTests: story-critical market name missing")

    private fun assertSizeSynced(c: Ctx, market: MarketAPI, expectedSize: Int, label: String) {
        c.eq(market.size, expectedSize, "$label: market.size is $expectedSize")
        c.expect(market.hasCondition("population_$expectedSize"), "$label: has population_$expectedSize condition")
        val popCount = market.conditions.count { ColonyActions.isPopulationCondition(it.id) }
        c.eq(popCount, 1, "$label: exactly 1 population_N condition present")
        val plugin = Misc.getImmigrationPlugin(market)
        val expectedWeight = plugin?.getWeightForMarketSize(expectedSize.toFloat())
            ?: CoreImmigrationPluginImpl.getWeightForMarketSizeStatic(expectedSize.toFloat())
        c.near(market.population.weightValue, expectedWeight, 0.05f, "$label: immigration weight synced")
    }

    private fun clickSearchClearX(placeholderContains: String) {
        val fieldFc = UiDriver.findTextField(placeholderContains)
            ?: error("ColoniesTabTests: search TextField '$placeholderContains' not found")
        var cur: FoundComponent? = fieldFc.parent
        while (cur != null && cur.kind != "Row") {
            cur = cur.parent
        }
        val row = cur ?: error("ColoniesTabTests: parent Row not found for TextField '$placeholderContains'")
        val clearBtn = row.find { it.kind == "Button" && it.component is ButtonAPI && it.text == "X" && it.isShown }
            ?: error("ColoniesTabTests: clear 'X' button not found next to TextField '$placeholderContains'")
        check((clearBtn.component as ButtonAPI).isEnabled) {
            "ColoniesTabTests: clear 'X' button for '$placeholderContains' is disabled"
        }
        UiDriver.dispatchClick(clearBtn)
    }

    private fun findConditionChip(textContains: String): FoundComponent? {
        return UiDriver.activeRoot()
            .findAll { it.kind == "Row" && it.parent?.kind == "FlowRow" }
            .firstOrNull { chip ->
                chip.findAll { it.component is LabelAPI && !it.text.isNullOrBlank() }
                    .any { it.text?.contains(textContains, ignoreCase = true) == true }
            }
    }

    private fun rowHasLabel(row: FoundComponent?, textContains: String): Boolean {
        if (row == null) return false
        return row.findAll { it.component is LabelAPI && it.isShown && !it.text.isNullOrBlank() }
            .any { it.text?.contains(textContains, ignoreCase = true) == true }
    }

    private fun scrollActiveConditionsToBottom() {
        val anyChip = UiDriver.activeRoot()
            .find { it.kind == "Row" && it.parent?.kind == "FlowRow" }
            ?: return
        var cur: FoundComponent? = anyChip.parent
        while (cur != null) {
            val sp = cur.component as? ScrollPanelAPI
            if (sp != null) {
                sp.yOffset = 9999f
                sp.clampOffset()
                return
            }
            cur = cur.parent
        }
    }
}
