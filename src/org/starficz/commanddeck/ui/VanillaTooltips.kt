package org.starficz.commanddeck.ui

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.CargoAPI
import com.fs.starfarer.api.campaign.CargoStackAPI
import com.fs.starfarer.api.campaign.FactionAPI
import com.fs.starfarer.api.campaign.RepLevel
import com.fs.starfarer.api.campaign.SpecialItemData
import com.fs.starfarer.api.campaign.SpecialItemSpecAPI
import com.fs.starfarer.api.campaign.econ.CommoditySpecAPI
import com.fs.starfarer.api.campaign.econ.Industry
import com.fs.starfarer.api.campaign.econ.MarketAPI
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI
import com.fs.starfarer.api.campaign.listeners.CommodityDescriptionProvider
import com.fs.starfarer.api.characters.MarketConditionSpecAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.ShipVariantAPI
import com.fs.starfarer.api.fleet.FleetMemberAPI
import com.fs.starfarer.api.fleet.FleetMemberType
import com.fs.starfarer.api.impl.campaign.econ.impl.BaseIndustry
import com.fs.starfarer.api.impl.campaign.ids.Commodities
import com.fs.starfarer.api.impl.campaign.ids.Factions
import com.fs.starfarer.api.impl.campaign.ids.Items
import com.fs.starfarer.api.impl.codex.CodexDataV2
import com.fs.starfarer.api.loading.Description
import com.fs.starfarer.api.loading.FighterWingSpecAPI
import com.fs.starfarer.api.loading.HullModSpecAPI
import com.fs.starfarer.api.loading.IndustrySpecAPI
import com.fs.starfarer.api.loading.WeaponSpecAPI
import com.fs.starfarer.api.ui.TooltipMakerAPI
import com.fs.starfarer.api.ui.UIComponentAPI
import com.fs.starfarer.api.util.Misc
import org.starficz.commanddeck.actions.FleetActions
import org.starficz.commanddeck.state.CommandDeckHooks
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.util.ReflectionUtils
import org.starficz.commanddeck.util.ReflectionUtils.getMethodsMatching
import org.starficz.starui.modifier.Modifier
import org.starficz.starui.modifier.tooltip
import org.starficz.starui.modifier.vanillaTooltip
import org.starficz.starui.vanilla.VanillaColors
import java.util.Locale
import java.util.WeakHashMap
import kotlin.math.roundToInt

/**
 * Shared caches and lifecycle cleanup for official 0.98.5a-RC10 vanilla-style tooltip builders.
 * All caches are strictly transient and cleared on game load via [CommandDeckHooks].
 */
object VanillaTooltips {
    private val DATA_REQUIRED_SPECIALS = setOf(
        Items.SHIP_BP,
        Items.WEAPON_BP,
        Items.FIGHTER_BP,
        Items.INDUSTRY_BP,
        Items.MODSPEC
    )

    private val commodityStackCache = HashMap<String, CargoStackAPI?>()
    private val weaponStackCache = HashMap<String, CargoStackAPI?>()
    private val wingStackCache = HashMap<String, CargoStackAPI?>()
    private val hullmodStackCache = HashMap<String, CargoStackAPI?>()
    private val specialStackCache = HashMap<Pair<String, String?>, CargoStackAPI?>()
    private val shipMemberPreviewCache = HashMap<Pair<String, String?>, FleetMemberAPI?>()
    private val conditionPreviewCache = HashMap<Triple<String, String, Int>, MarketConditionAPI?>()
    private val industryPreviewCache = HashMap<Triple<String, String, Int>, IndustryPreviewData>()
    internal val deckVanillaKeyCache = WeakHashMap<UIComponentAPI, Pair<Any, Boolean>>()

    private val createTooltipForStackMethod: ReflectionUtils.ReflectedMethod? by lazy {
        try {
            Class.forName("com.fs.starfarer.campaign.ui.trade.CargoDataGridView")
                .getMethodsMatching(name = "createTooltipForStack", numOfParams = 4)
                .singleOrNull()
        } catch (_: Throwable) {
            null
        }
    }

    private val createFleetMemberTooltipPreDeployMethod: ReflectionUtils.ReflectedMethod? by lazy {
        try {
            Class.forName("com.fs.starfarer.ui.impl.StandardTooltipV2")
                .getMethodsMatching(name = "createFleetMemberTooltipPreDeploy", numOfParams = 2)
                .singleOrNull()
        } catch (_: Throwable) {
            null
        }
    }

    val hasCargoStackTooltipFactory: Boolean
        get() = createTooltipForStackMethod != null

    val hasShipTooltipFactory: Boolean
        get() = createFleetMemberTooltipPreDeployMethod != null

    init {
        CommandDeckHooks.registerResetCallback { clearCaches() }
    }

    fun clearCaches() {
        commodityStackCache.clear()
        weaponStackCache.clear()
        wingStackCache.clear()
        hullmodStackCache.clear()
        specialStackCache.clear()
        shipMemberPreviewCache.clear()
        conditionPreviewCache.clear()
        industryPreviewCache.clear()
        deckVanillaKeyCache.clear()
    }

    private fun createTooltipForStack(stack: CargoStackAPI?): UIComponentAPI? {
        if (stack == null) return null
        val method = createTooltipForStackMethod ?: return null
        return try {
            method.invoke(null, stack, null, Global.getSector()?.playerStats, null) as? UIComponentAPI
        } catch (_: Throwable) {
            null
        }
    }

    fun createCommodityTooltip(spec: CommoditySpecAPI): UIComponentAPI? {
        val stack = if (commodityStackCache.containsKey(spec.id)) {
            commodityStackCache[spec.id]
        } else {
            val created = try {
                Global.getFactory().createCargoStack(CargoAPI.CargoItemType.RESOURCES, spec.id, null)
            } catch (_: Throwable) {
                null
            }
            commodityStackCache[spec.id] = created
            created
        }
        return createTooltipForStack(stack)
    }

    fun createWeaponTooltip(spec: WeaponSpecAPI): UIComponentAPI? {
        val stack = if (weaponStackCache.containsKey(spec.weaponId)) {
            weaponStackCache[spec.weaponId]
        } else {
            val created = try {
                Global.getFactory().createCargoStack(CargoAPI.CargoItemType.WEAPONS, spec.weaponId, null)
            } catch (_: Throwable) {
                null
            }
            weaponStackCache[spec.weaponId] = created
            created
        }
        return createTooltipForStack(stack)
    }

    fun createWingTooltip(spec: FighterWingSpecAPI): UIComponentAPI? {
        val stack = if (wingStackCache.containsKey(spec.id)) {
            wingStackCache[spec.id]
        } else {
            val created = try {
                Global.getFactory().createCargoStack(CargoAPI.CargoItemType.FIGHTER_CHIP, spec.id, null)
            } catch (_: Throwable) {
                null
            }
            wingStackCache[spec.id] = created
            created
        }
        return createTooltipForStack(stack)
    }

    fun createHullmodTooltip(modSpec: HullModSpecAPI): UIComponentAPI? {
        return try {
            val stack = if (hullmodStackCache.containsKey(modSpec.id)) {
                hullmodStackCache[modSpec.id]
            } else {
                val created = try {
                    Global.getFactory().createCargoStack(
                        CargoAPI.CargoItemType.SPECIAL,
                        SpecialItemData(Items.MODSPEC, modSpec.id),
                        null
                    )
                } catch (_: Throwable) {
                    null
                }
                hullmodStackCache[modSpec.id] = created
                created
            }
            createTooltipForStack(stack)
        } catch (_: Throwable) {
            null
        }
    }

    fun createSpecialItemTooltip(spec: SpecialItemSpecAPI, data: String?): UIComponentAPI? {
        if (requiresSpecialData(spec.id) && data.isNullOrBlank()) return null
        val stack = getOrCreateSpecialStack(spec.id, data)
        return createTooltipForStack(stack)
    }

    fun createShipTooltip(hullId: String, variant: ShipVariantAPI? = null): UIComponentAPI? {
        return try {
            val variantId = variant?.hullVariantId?.takeIf { it.isNotBlank() }
            val member = if (variant != null && variantId == null) {
                Global.getFactory().createFleetMember(FleetMemberType.SHIP, variant.clone()).apply {
                    repairTracker?.cr = 1f
                }
            } else {
                val key = hullId to variantId
                if (shipMemberPreviewCache.containsKey(key)) {
                    shipMemberPreviewCache[key]
                } else {
                    val created = try {
                        val resolvedVariant = variant ?: FleetActions.resolvePreviewVariant(hullId, null)
                        if (resolvedVariant != null) {
                            Global.getFactory().createFleetMember(FleetMemberType.SHIP, resolvedVariant.clone()).apply {
                                repairTracker?.cr = 1f
                            }
                        } else {
                            null
                        }
                    } catch (_: Throwable) {
                        null
                    }
                    shipMemberPreviewCache[key] = created
                    created
                }
            } ?: return null
            createFleetMemberTooltip(member)
        } catch (_: Throwable) {
            null
        }
    }

    fun createFleetMemberTooltip(member: FleetMemberAPI): UIComponentAPI? {
        val method = createFleetMemberTooltipPreDeployMethod ?: return null
        return try {
            method.invoke(null, member, Global.getSector()?.playerStats) as? UIComponentAPI
        } catch (_: Throwable) {
            null
        }
    }

    fun conditionTooltipWidth(cond: MarketConditionAPI?): Float =
        cond?.plugin?.tooltipWidth?.takeIf { it > 0f } ?: 500f

    fun industryTooltipWidth(industry: Industry?): Float =
        industry?.tooltipWidth?.takeIf { it > 0f } ?: 400f

    fun hullmodTooltipWidth(modSpec: HullModSpecAPI): Float =
        modSpec.effect?.tooltipWidth?.takeIf { it > 0f } ?: 369f

    internal fun requiresSpecialData(specId: String): Boolean = specId in DATA_REQUIRED_SPECIALS

    internal fun getOrCreateSpecialStack(specId: String, data: String?): CargoStackAPI? {
        val key = specId to data
        if (specialStackCache.containsKey(key)) return specialStackCache[key]
        val stack = try {
            Global.getFactory().createCargoStack(
                CargoAPI.CargoItemType.SPECIAL,
                SpecialItemData(specId, data),
                null
            )
        } catch (_: Throwable) {
            null
        }
        specialStackCache[key] = stack
        return stack
    }

    internal fun getOrCreatePreviewCondition(
        spec: MarketConditionSpecAPI,
        market: MarketAPI?
    ): MarketConditionAPI? {
        val marketName = market?.name ?: "the planet"
        val marketSize = (market?.size ?: 3).coerceAtLeast(3)
        val key = Triple(spec.id, marketName, marketSize)
        if (conditionPreviewCache.containsKey(key)) return conditionPreviewCache[key]

        val cond = try {
            val sector = Global.getSector()
            val dummy = Global.getFactory().createMarket("cmddeck_cond_preview", marketName, marketSize)
            if (sector != null) {
                dummy.primaryEntity = sector.hyperspace.createToken(0f, 0f)
            }
            dummy.isPlanetConditionMarketOnly = true
            dummy.factionId = market?.factionId ?: Factions.NEUTRAL
            dummy.surveyLevel = MarketAPI.SurveyLevel.FULL
            val token = dummy.addCondition(spec.id)
            dummy.getSpecificCondition(token)
        } catch (_: Throwable) {
            null
        }
        conditionPreviewCache[key] = cond
        return cond
    }

    internal data class IndustryPreviewData(
        val buildCost: Float,
        val buildTime: Float,
        val upkeep: Float,
        val income: Float,
        val demand: List<Pair<String, Int>>,
        val supply: List<Pair<String, Int>>,
        val unavailableReason: String?
    )

    internal fun getOrComputeIndustryPreview(
        spec: IndustrySpecAPI,
        market: MarketAPI
    ): IndustryPreviewData {
        val key = Triple(market.id, spec.id, CommandDeckState.revision.peek())
        industryPreviewCache[key]?.let { return it }

        var buildCost = spec.cost
        var buildTime = spec.buildTime
        var upkeep = spec.upkeep
        var income = spec.income
        var demandList: List<Pair<String, Int>> = emptyList()
        var supplyList: List<Pair<String, Int>> = emptyList()
        var unavailableReason: String? = null

        try {
            val temp = market.instantiateIndustry(spec.id)
            if (temp != null) {
                buildCost = temp.buildCost
                buildTime = temp.buildTime
                if (!temp.isAvailableToBuild) {
                    unavailableReason = temp.unavailableReason
                }
            }

            // Build a completely isolated dummy MarketAPI (NEVER call market.clone() or addIndustry(),
            // since Market.clone() is a shallow copy that shares live colony lists and listeners).
            val sector = Global.getSector()
            val dummy = Global.getFactory().createMarket("cmddeck_ind_preview", market.name, market.size)
            if (sector != null) {
                dummy.primaryEntity = sector.hyperspace.createToken(0f, 0f)
            }
            dummy.factionId = market.factionId
            dummy.surveyLevel = MarketAPI.SurveyLevel.FULL
            dummy.incomeMult.modifyMult("cmddeck_preview_inc", market.incomeMult.modifiedValue)
            dummy.upkeepMult.modifyMult("cmddeck_preview_upk", market.upkeepMult.modifiedValue)

            for (cond in market.conditions) {
                val isTransient = try {
                    cond.plugin?.isTransient == true
                } catch (_: Throwable) {
                    true
                }
                if (isTransient) continue
                var token: String? = null
                try {
                    token = dummy.addCondition(cond.id)
                } catch (_: Throwable) {
                    if (token != null) {
                        try {
                            dummy.removeSpecificCondition(token)
                        } catch (_: Throwable) {
                            // Ignore cleanup error on dummy preview market.
                        }
                    }
                }
            }
            for (com in dummy.allCommodities) {
                com.availableStat.baseValue = BaseIndustry.HIGH_AVAILABLE_VALUE.toFloat()
            }
            val previewInd = dummy.instantiateIndustry(spec.id)
            if (previewInd != null) {
                try {
                    dummy.industries.add(previewInd)
                    previewInd.apply()
                    for (c in dummy.conditions) {
                        try {
                            c.plugin?.apply(c.idForPluginModifications)
                        } catch (_: Throwable) {
                            // Ignore individual condition apply failures on preview dummy.
                        }
                    }
                    previewInd.updateIncomeAndUpkeep()
                    upkeep = previewInd.upkeep.modifiedValue
                    income = previewInd.income.modifiedValue
                    demandList = previewInd.allDemand
                        .filter { it.quantity.modifiedInt > 0 }
                        .map { it.commodityId to it.quantity.modifiedInt }
                    supplyList = previewInd.allSupply
                        .filter { it.quantity.modifiedInt > 0 }
                        .map { it.commodityId to it.quantity.modifiedInt }
                } finally {
                    try {
                        previewInd.unapply()
                    } catch (_: Throwable) {
                        // Ignore unapply errors on dummy preview market.
                    }
                    try {
                        dummy.industries.remove(previewInd)
                    } catch (_: Throwable) {
                        // Ignore removal errors on dummy preview market.
                    }
                }
            }
        } catch (_: Throwable) {
            // Fall back cleanly to spec defaults on modded industries.
        }

        val data = IndustryPreviewData(
            buildCost = buildCost,
            buildTime = buildTime,
            upkeep = upkeep,
            income = income,
            demand = demandList,
            supply = supplyList,
            unavailableReason = unavailableReason
        )
        industryPreviewCache[key] = data
        return data
    }
}

fun Modifier.deckVanillaTooltip(
    key: Any?,
    location: TooltipMakerAPI.TooltipLocation = TooltipMakerAPI.TooltipLocation.ABOVE,
    bgAlpha: Float = 1f,
    fallbackWidth: Float = 450f,
    @Suppress("UNUSED_PARAMETER") fallbackTitle: String = "",
    useVanilla: Boolean = true,
    createVanilla: () -> UIComponentAPI?,
    fallback: TooltipMakerAPI.() -> Unit
): Modifier {
    if (!useVanilla) {
        return this.tooltip(width = fallbackWidth, location = location, bgAlpha = bgAlpha, builder = fallback)
    }
    return this.then { component ->
        val cache = VanillaTooltips.deckVanillaKeyCache
        val prev = if (key != null) cache[component] else null
        if (key != null && prev != null && prev.first == key) {
            if (prev.second) {
                Modifier.tooltip(
                    width = fallbackWidth,
                    location = location,
                    bgAlpha = bgAlpha,
                    builder = fallback
                ).operations.forEach { it(component) }
            } else {
                try {
                    Modifier.vanillaTooltip(
                        key = key,
                        location = location,
                        bgAlpha = bgAlpha
                    ) {
                        createVanilla() ?: throw NoSuchElementException("Vanilla tooltip unavailable")
                    }.operations.forEach { it(component) }
                } catch (_: Throwable) {
                    cache[component] = key to true
                    Modifier.tooltip(
                        width = fallbackWidth,
                        location = location,
                        bgAlpha = bgAlpha,
                        builder = fallback
                    ).operations.forEach { it(component) }
                }
            }
        } else {
            val tip = try {
                createVanilla()
            } catch (_: Throwable) {
                null
            }
            if (tip != null) {
                if (key != null) cache[component] = key to false
                Modifier.vanillaTooltip(
                    key = key,
                    location = location,
                    bgAlpha = bgAlpha
                ) { tip }.operations.forEach { it(component) }
            } else {
                if (key != null) cache[component] = key to true
                Modifier.tooltip(
                    width = fallbackWidth,
                    location = location,
                    bgAlpha = bgAlpha,
                    builder = fallback
                ).operations.forEach { it(component) }
            }
        }
    }
}

private fun String?.isValidDescription(): Boolean {
    if (this.isNullOrBlank()) return false
    return !this.trim().equals("No description... yet", ignoreCase = true)
}

/**
 * Populates a vanilla-style commodity tooltip with icon, lore paragraphs, base price,
 * cargo space, tags, and any active [CommodityDescriptionProvider] details (such as Marine ranks).
 */
fun TooltipMakerAPI.populateCommodityTooltip(spec: CommoditySpecAPI, width: Float = 550f) {
    try {
        setCodexEntryId(CodexDataV2.getCommodityEntryId(spec.id))
    } catch (_: Throwable) {
        // Ignore if Codex entry is unavailable.
    }
    val spaceStr = if (spec.cargoSpace == spec.cargoSpace.roundToInt().toFloat()) {
        "${spec.cargoSpace.roundToInt()}"
    } else {
        String.format(Locale.US, "%.1f", spec.cargoSpace)
    }
    val iconPath = safeSpritePath(spec.iconName)
    if (iconPath != null) {
        val header = beginImageWithText(iconPath, 48f)
        header.addTitle(spec.name)
        if (!spec.isMeta && !spec.hasTag("no_sell") && spec.basePrice > 0f) {
            header.addPara("Base value: %s", 4f, VanillaColors.highlight, Misc.getDGSCredits(spec.basePrice))
        }
        header.addPara("Cargo space per unit: %s", 2f, VanillaColors.highlight, spaceStr)
        addImageWithText(0f)
    } else {
        addTitle(spec.name)
        if (!spec.isMeta && !spec.hasTag("no_sell") && spec.basePrice > 0f) {
            addPara("Base value: %s", 4f, VanillaColors.highlight, Misc.getDGSCredits(spec.basePrice))
        }
        addPara("Cargo space per unit: %s", 2f, VanillaColors.highlight, spaceStr)
    }

    // Lore description from descriptions.csv
    val desc = try {
        Global.getSettings().getDescription(spec.id, Description.Type.RESOURCE)
    } catch (_: Throwable) {
        null
    }
    var addedLore = false
    if (desc != null) {
        for (para in desc.text1Paras) {
            if (para.isValidDescription()) {
                addPara(para, VanillaColors.text, if (!addedLore) 10f else 6f)
                addedLore = true
            }
        }
    }

    // Check vanilla CommodityDescriptionProvider listeners (e.g. Marines veterancy details)
    try {
        val listeners = Global.getSector()?.listenerManager
            ?.getListeners(CommodityDescriptionProvider::class.java)
            ?: emptyList()
        if (listeners.isNotEmpty()) {
            val dummyStack = Global.getFactory().createCargoStack(CargoAPI.CargoItemType.RESOURCES, spec.id, null)
            for (provider in listeners) {
                val extra = provider.getTooltipDescription(dummyStack)
                if (!extra.isNullOrBlank()) {
                    addPara(extra, VanillaColors.text, 8f)
                }
            }
        }
    } catch (_: Throwable) {
        // Ignore listener errors.
    }

    val tags = ArrayList<String>()
    if (spec.isPersonnel) tags.add("Personnel")
    if (spec.hasTag(Commodities.TAG_AI_CORE)) tags.add("AI Core")
    if (spec.hasTag(Commodities.TAG_LUXURY)) tags.add("Luxury")
    if (spec.hasTag(Commodities.TAG_EXPENSIVE)) tags.add("High value")
    if (spec.isMeta) tags.add("Internal")
    val playerFaction = Global.getSector()?.playerFaction
    if (playerFaction != null && playerFaction.isIllegal(spec.id)) tags.add("Illegal")
    if (tags.isNotEmpty()) {
        addPara("Traits: ${tags.joinToString(", ")}", VanillaColors.gray, 8f)
    }
    addPara("ID: ${spec.id}", VanillaColors.gray, 4f)
}

/**
 * Populates a vanilla-style weapon tooltip with design type, lore, role, mount/size,
 * damage type, OP cost, range, damage/DPS, flux stats, and base value.
 */
fun TooltipMakerAPI.populateWeaponTooltip(spec: WeaponSpecAPI, width: Float = 400f) {
    try {
        setCodexEntryId(CodexDataV2.getWeaponEntryId(spec.weaponId))
    } catch (_: Throwable) {
        // Ignore if Codex entry is unavailable.
    }
    addTitle(spec.weaponName)
    if (!spec.manufacturer.isNullOrBlank()) {
        Misc.addDesignTypePara(this, spec.manufacturer, 6f)
    }

    val desc = try {
        Global.getSettings().getDescription(spec.weaponId, Description.Type.WEAPON)
    } catch (_: Throwable) {
        null
    }
    val primaryLore = desc?.text1FirstPara
    if (primaryLore.isValidDescription()) {
        addPara(primaryLore!!, VanillaColors.text, 10f)
    }
    val quote = desc?.text2
    if (quote.isValidDescription() && quote!!.trim().startsWith("-")) {
        addPara(quote.trim(), VanillaColors.gray, 4f)
    }

    val mountStr = spec.mountType?.displayName ?: "Unknown"
    val sizeStr = spec.size?.displayName ?: "Unknown"
    val dmgTypeStr = spec.damageType?.displayName ?: "Unknown"
    val opCost = spec.getOrdnancePointCost(null).roundToInt()

    addPara(
        "Mount: %s %s   OP Cost: %s",
        10f,
        VanillaColors.highlight,
        sizeStr,
        mountStr,
        "$opCost"
    )

    if (!spec.primaryRoleStr.isNullOrBlank()) {
        addPara("Primary role: %s", 3f, VanillaColors.highlight, spec.primaryRoleStr)
    }

    val derived = spec.derivedStats
    if (derived != null) {
        if (!spec.isNoDPSInTooltip) {
            val dmgText = if (spec.isBeam) {
                "${formatInt(derived.dps.roundToInt())} / sec ($dmgTypeStr)"
            } else {
                "${formatInt(derived.damagePerShot.roundToInt())} dmg, ${formatInt(derived.dps.roundToInt())} DPS ($dmgTypeStr)"
            }
            addPara("Damage: %s", 3f, VanillaColors.highlight, dmgText)
        } else {
            addPara("Damage type: %s", 3f, VanillaColors.highlight, dmgTypeStr)
        }
        val fluxSec = derived.fluxPerSecond.roundToInt()
        val fluxPerDam = derived.fluxPerDam
        if (fluxSec > 0) {
            val fpdStr = if (fluxPerDam > 0f) String.format(Locale.US, ", %.2f flux/dmg", fluxPerDam) else ""
            addPara("Flux: %s", 3f, VanillaColors.highlight, "${formatInt(fluxSec)} / sec$fpdStr")
        }
    }

    addPara(
        "Range: %s   Base value: %s",
        3f,
        VanillaColors.highlight,
        formatInt(spec.maxRange.roundToInt()),
        Misc.getDGSCredits(spec.baseValue)
    )

    if (!spec.customPrimary.isNullOrBlank()) {
        addPara(spec.customPrimary, VanillaColors.text, 6f)
    }
    if (!spec.customAncillary.isNullOrBlank()) {
        addPara(spec.customAncillary, VanillaColors.gray, 3f)
    }
    addPara("ID: ${spec.weaponId}", VanillaColors.gray, 6f)
}

/**
 * Populates a vanilla-style fighter wing tooltip with manufacturer, ship lore, role,
 * wing size, OP cost, replacement time, engagement range, hull/armor, and armament.
 */
fun TooltipMakerAPI.populateWingTooltip(spec: FighterWingSpecAPI, width: Float = 400f) {
    try {
        setCodexEntryId(CodexDataV2.getFighterEntryId(spec.id))
    } catch (_: Throwable) {
        // Ignore if Codex entry is unavailable.
    }
    val variant = spec.variant
    val hull = variant?.hullSpec
    addTitle(spec.wingName)
    if (!hull?.manufacturer.isNullOrBlank()) {
        Misc.addDesignTypePara(this, hull!!.manufacturer, 6f)
    }

    if (hull != null) {
        val desc = try {
            Global.getSettings().getDescription(hull.descriptionId, Description.Type.SHIP)
        } catch (_: Throwable) {
            null
        }
        val prefix = hull.descriptionPrefix?.takeIf { it.isNotBlank() }
        val firstPara = desc?.text1FirstPara?.takeIf { it.isValidDescription() }
        val combined = listOfNotNull(prefix, firstPara).joinToString(" ")
        if (combined.isNotBlank()) {
            addPara(combined, VanillaColors.text, 10f)
        }
    }

    val opCost = spec.getOpCost(null).roundToInt()
    val roleLabel = spec.roleDesc?.takeIf { it.isNotBlank() } ?: spec.role?.name ?: "Fighter"
    addPara(
        "Role: %s   Fighters: %s   OP Cost: %s",
        10f,
        VanillaColors.highlight,
        roleLabel,
        "${spec.numFighters}",
        "$opCost"
    )
    addPara(
        "Replacement time: %s s   Engagement range: %s",
        3f,
        VanillaColors.highlight,
        "${spec.refitTime.roundToInt()}",
        formatInt(spec.range.roundToInt())
    )
    if (hull != null) {
        addPara(
            "Hull: %s   Armor: %s   Base value: %s",
            3f,
            VanillaColors.highlight,
            formatInt(hull.hitpoints.roundToInt()),
            formatInt(hull.armorRating.roundToInt()),
            Misc.getDGSCredits(spec.baseValue)
        )
    }

    if (variant != null) {
        val counts = LinkedHashMap<String, Int>()
        for (slotId in variant.fittedWeaponSlots) {
            val wSpec = try {
                variant.getWeaponSpec(slotId)
            } catch (_: Throwable) {
                null
            } ?: continue
            counts[wSpec.weaponName] = (counts[wSpec.weaponName] ?: 0) + 1
        }
        if (counts.isNotEmpty()) {
            val arms = counts.entries.joinToString(", ") { (name, count) ->
                if (count > 1) "${count}x $name" else name
            }
            addPara("Armaments: $arms", VanillaColors.text, 6f)
        }
    }
    addPara("ID: ${spec.id}", VanillaColors.gray, 6f)
}

/**
 * Populates a true vanilla hullmod tooltip using `HullModSpecAPI` + `HullModEffect`
 * (`getDescription`, `addPostDescriptionSection`, `addSModSection`, `addRequiredItemSection`, OP costs).
 */
fun TooltipMakerAPI.populateHullmodTooltip(modSpec: HullModSpecAPI, width: Float = 369f) {
    try {
        setCodexEntryId(CodexDataV2.getHullmodEntryId(modSpec.id))
    } catch (_: Throwable) {
        // Ignore if Codex entry is unavailable.
    }
    addTitle(modSpec.displayName)
    if (!modSpec.manufacturer.isNullOrBlank()) {
        Misc.addDesignTypePara(this, modSpec.manufacturer, 6f)
    }

    val size = ShipAPI.HullSize.CAPITAL_SHIP
    try {
        val effect = modSpec.effect
        if (effect != null) {
            if (effect.shouldAddDescriptionToTooltip(size, null, true)) {
                val params = Array(10) { i -> effect.getDescriptionParam(i, size, null) }
                val rawDesc = modSpec.getDescription(size) ?: ""
                if (rawDesc.isNotBlank()) {
                    addPara(rawDesc.replace("%", "%%"), 10f, VanillaColors.highlight, *params)
                }
            }
            effect.addPostDescriptionSection(this, size, null, width, true)
            if (effect.hasSModEffectSection(size, null, false)) {
                effect.addSModSection(this, size, null, width, true, false)
            }
            effect.addRequiredItemSection(this, null, null, null, width, true)
        } else {
            val rawDesc = modSpec.getDescription(size)
            if (!rawDesc.isNullOrBlank()) {
                addPara(rawDesc, VanillaColors.text, 10f)
            }
        }
    } catch (_: Throwable) {
        val rawDesc = modSpec.getDescription(size)
        if (!rawDesc.isNullOrBlank()) {
            addPara(rawDesc, VanillaColors.text, 10f)
        }
    }

    val costs = listOf(
        "Frigate" to modSpec.frigateCost,
        "Destroyer" to modSpec.destroyerCost,
        "Cruiser" to modSpec.cruiserCost,
        "Capital" to modSpec.capitalCost
    )
    if (costs.any { it.second > 0 }) {
        val costLine = costs.joinToString(", ") { (label, cost) ->
            "$label: ${if (cost > 0) "$cost" else "---"}"
        }
        addPara("OP Cost: $costLine", VanillaColors.gray, 8f)
    }
    addPara("ID: ${modSpec.id}", VanillaColors.gray, 4f)
}

/**
 * Populates a true vanilla Special Item tooltip via cached `CargoStackAPI.plugin.createTooltip(...)`
 * when valid data is available (or not required), falling back cleanly for template rows without data.
 */
fun TooltipMakerAPI.populateSpecialItemTooltip(
    spec: SpecialItemSpecAPI,
    data: String?,
    width: Float = 450f
) {
    val missingRequiredData = VanillaTooltips.requiresSpecialData(spec.id) && data.isNullOrBlank()
    if (!missingRequiredData) {
        val stack = VanillaTooltips.getOrCreateSpecialStack(spec.id, data)
        val plugin = stack?.plugin
        if (plugin != null) {
            try {
                plugin.createTooltip(this, true, null, null)
                return
            } catch (_: Throwable) {
                // Fall back to spec description if modded plugin throws.
            }
        }
    }

    try {
        setCodexEntryId(CodexDataV2.getItemEntryId(spec.id))
    } catch (_: Throwable) {
        // Ignore if Codex entry is unavailable.
    }
    val iconPath = safeSpritePath(spec.iconName)
    if (iconPath != null) {
        val header = beginImageWithText(iconPath, 48f)
        header.addTitle(spec.name)
        if (spec.basePrice > 0f) {
            header.addPara("Base value: %s", 4f, VanillaColors.highlight, Misc.getDGSCredits(spec.basePrice))
        }
        addImageWithText(0f)
    } else {
        addTitle(spec.name)
        if (spec.basePrice > 0f) {
            addPara("Base value: %s", 4f, VanillaColors.highlight, Misc.getDGSCredits(spec.basePrice))
        }
    }
    if (!spec.desc.isNullOrBlank()) {
        addPara(spec.desc, VanillaColors.text, 10f)
    }
    if (missingRequiredData) {
        addPara("Select a target item in the picker to preview full details.", VanillaColors.gray, 6f)
    }
    addPara("ID: ${spec.id}", VanillaColors.gray, 4f)
}

/**
 * Populates a true vanilla active planetary/market condition tooltip via `cond.plugin.createTooltip(...)`.
 */
fun TooltipMakerAPI.populateActiveConditionTooltip(
    cond: MarketConditionAPI,
    width: Float = 500f,
    footerHint: String? = null
) {
    val condSpec = cond.spec
    if (condSpec != null) {
        try {
            setCodexEntryId(CodexDataV2.getConditionEntryId(condSpec.id))
        } catch (_: Throwable) {
            // Ignore if Codex entry is unavailable.
        }
    }
    var populated = false
    try {
        val plugin = cond.plugin
        if (plugin != null && plugin.hasCustomTooltip()) {
            plugin.createTooltip(this, false)
            populated = true
        }
    } catch (_: Throwable) {
        populated = false
    }
    if (!populated) {
        val iconPath = safeSpritePath(cond.spec?.icon)
        if (iconPath != null) {
            val header = beginImageWithText(iconPath, 32f)
            header.addTitle(cond.name ?: cond.id)
            addImageWithText(0f)
        } else {
            addTitle(cond.name ?: cond.id)
        }
        val desc = cond.spec?.desc
        if (!desc.isNullOrBlank()) {
            addPara(desc, VanillaColors.text, 8f)
        }
    }
    if (!footerHint.isNullOrBlank()) {
        addPara(footerHint, VanillaColors.gray, 8f)
    }
}

/**
 * Populates a true vanilla preview tooltip for an uninstalled [MarketConditionSpecAPI] using a
 * cached lightweight dummy `MarketAPI` with zero per-frame allocations and `try/catch` safety.
 */
fun TooltipMakerAPI.populatePreviewConditionTooltip(
    spec: MarketConditionSpecAPI,
    market: MarketAPI?,
    width: Float = 500f
) {
    try {
        setCodexEntryId(CodexDataV2.getConditionEntryId(spec.id))
    } catch (_: Throwable) {
        // Ignore if Codex entry is unavailable.
    }
    var populated = false
    try {
        val previewCond = VanillaTooltips.getOrCreatePreviewCondition(spec, market)
        val plugin = previewCond?.plugin
        if (plugin != null && plugin.hasCustomTooltip()) {
            plugin.createTooltip(this, false)
            populated = true
        }
    } catch (_: Throwable) {
        populated = false
    }
    if (!populated) {
        val iconPath = safeSpritePath(spec.icon)
        if (iconPath != null) {
            val header = beginImageWithText(iconPath, 32f)
            header.addTitle(spec.name)
            addImageWithText(0f)
        } else {
            addTitle(spec.name)
        }
        if (!spec.desc.isNullOrBlank()) {
            addPara(spec.desc, VanillaColors.text, 8f)
        }
    }
}

/**
 * Populates a true vanilla active colony industry tooltip via `industry.createTooltip(NORMAL, ...)`.
 */
fun TooltipMakerAPI.populateActiveIndustryTooltip(industry: Industry, width: Float = 400f) {
    try {
        industry.createTooltip(Industry.IndustryTooltipMode.NORMAL, this, false)
    } catch (_: Throwable) {
        val spec = industry.spec
        addTitle(industry.currentName ?: spec?.name ?: industry.id)
        if (!spec?.desc.isNullOrBlank()) {
            addPara(spec!!.desc, VanillaColors.text, 8f)
        }
    }
}

/**
 * Populates a lightweight, vanilla-styled preview tooltip for an uninstalled [IndustrySpecAPI].
 * Never calls `ADD_INDUSTRY` per frame; uses one-shot cached demand/supply/cost preview data.
 */
fun TooltipMakerAPI.populatePreviewIndustryTooltip(
    spec: IndustrySpecAPI,
    market: MarketAPI,
    width: Float = 400f
) {
    try {
        setCodexEntryId(CodexDataV2.getIndustryEntryId(spec.id))
    } catch (_: Throwable) {
        // Ignore if Codex entry is unavailable.
    }
    addTitle(spec.name)
    val bannerPath = safeSpritePath(spec.imageName)
    if (bannerPath != null) {
        addImage(bannerPath, 190f, 95f, 8f)
    }
    if (!spec.desc.isNullOrBlank()) {
        addPara(spec.desc, VanillaColors.text, 8f)
    }

    val preview = VanillaTooltips.getOrComputeIndustryPreview(spec, market)
    addPara(
        "Build cost: %s   Build time: %s days",
        8f,
        VanillaColors.highlight,
        Misc.getDGSCredits(preview.buildCost),
        "${preview.buildTime.roundToInt()}"
    )
    val incomeText = Misc.getDGSCredits(preview.income)
    val upkeepText = Misc.getDGSCredits(preview.upkeep)
    addPara(
        "Estimated monthly income: %s   Upkeep: %s",
        3f,
        VanillaColors.highlight,
        incomeText,
        upkeepText
    )

    if (preview.supply.isNotEmpty()) {
        val supplyStr = preview.supply.joinToString(", ") { (cid, qty) ->
            val cname = Global.getSettings().getCommoditySpec(cid)?.name ?: cid
            "$cname ($qty)"
        }
        addPara("Production: $supplyStr", VanillaColors.positive, 6f)
    }
    if (preview.demand.isNotEmpty()) {
        val demandStr = preview.demand.joinToString(", ") { (cid, qty) ->
            val cname = Global.getSettings().getCommoditySpec(cid)?.name ?: cid
            "$cname ($qty)"
        }
        addPara("Demand: $demandStr", VanillaColors.text, 3f)
    }

    val downgradeName = spec.downgrade?.let { Global.getSettings().getIndustrySpec(it)?.name ?: it }
    val upgradeName = spec.upgrade?.let { Global.getSettings().getIndustrySpec(it)?.name ?: it }
    if (downgradeName != null) {
        addPara("Upgrades from: %s", 6f, VanillaColors.highlight, downgradeName)
    }
    if (upgradeName != null) {
        addPara("Upgrades to: %s", 3f, VanillaColors.highlight, upgradeName)
    }
    if (!preview.unavailableReason.isNullOrBlank()) {
        addPara("Note: ${preview.unavailableReason}", VanillaColors.gray, 6f)
    }
}

/**
 * Populates a vanilla Intel-style faction tooltip with crest, full name, relationship bar,
 * optional standing vs a non-player [refFaction], faction lore, allies/enemies, tariff,
 * illegal goods, and commission status.
 */
fun TooltipMakerAPI.populateFactionTooltip(
    faction: FactionAPI,
    refFaction: FactionAPI? = null,
    width: Float = 450f
) {
    val longName = try {
        val raw = faction.displayNameLongWithArticle?.takeIf { it.isNotBlank() }
            ?: faction.displayNameLong?.takeIf { it.isNotBlank() }
            ?: formatFactionName(faction)
        if (faction.isPlayerFaction) "Player Faction" else Misc.ucFirst(raw)
    } catch (_: Throwable) {
        formatFactionName(faction)
    }

    val crestPath = safeSpritePath(faction.crest)
    val playerStandingLine = if (!faction.isPlayerFaction) {
        val relPlayer = faction.getRelationship(Factions.PLAYER)
        val levelName = RepLevel.getLevelFor(relPlayer).displayName
        val repInt = RepLevel.getRepInt(relPlayer)
        val sign = if (repInt > 0) "+" else ""
        "Standing with Player: $levelName ($sign$repInt / 100)" to faction.getRelColor(Factions.PLAYER)
    } else {
        null
    }
    if (crestPath != null) {
        val header = beginImageWithText(crestPath, 48f)
        header.addTitle(longName, faction.baseUIColor)
        if (playerStandingLine != null) {
            header.addPara(playerStandingLine.first, playerStandingLine.second, 4f)
        }
        addImageWithText(0f)
    } else {
        addTitle(longName, faction.baseUIColor)
        if (playerStandingLine != null) {
            addPara(playerStandingLine.first, playerStandingLine.second, 4f)
        }
    }

    if (!faction.isPlayerFaction) {
        try {
            addRelationshipBar(faction, width - 20f, 8f)
        } catch (_: Throwable) {
            // Safe guard outside active campaign.
        }
    }

    if (refFaction != null && !refFaction.isPlayerFaction && refFaction.id != faction.id) {
        val relRef = faction.getRelationship(refFaction.id)
        val levelName = RepLevel.getLevelFor(relRef).displayName
        val repInt = RepLevel.getRepInt(relRef)
        val sign = if (repInt > 0) "+" else ""
        addPara(
            "Standing with ${formatFactionName(refFaction)}: $levelName ($sign$repInt / 100)",
            faction.getRelColor(refFaction.id),
            6f
        )
    }

    val descId = faction.descIdOverride?.takeIf { it.isNotBlank() } ?: faction.id
    val desc = try {
        Global.getSettings().getDescription(descId, Description.Type.FACTION)
    } catch (_: Throwable) {
        null
    }
    var addedLore = false
    if (desc != null) {
        for (para in desc.text1Paras) {
            if (para.isValidDescription()) {
                addPara(para, VanillaColors.text, if (!addedLore) 8f else 5f)
                addedLore = true
            }
        }
    }

    val sector = Global.getSector()
    if (sector != null) {
        val allVisible = sector.allFactions.filter { it.isShowInIntelTab && it.id != faction.id }
        val allies = allVisible
            .filter { faction.isAtWorst(it, RepLevel.FAVORABLE) }
            .map { formatFactionName(it) }
            .sorted()
        val enemies = allVisible
            .filter { faction.isAtBest(it, RepLevel.HOSTILE) }
            .map { formatFactionName(it) }
            .sorted()

        if (allies.isNotEmpty()) {
            addPara("Favorable: ${allies.joinToString(", ")}", VanillaColors.positive, 8f)
        }
        if (enemies.isNotEmpty()) {
            addPara("Hostile: ${enemies.joinToString(", ")}", VanillaColors.negative, if (allies.isEmpty()) 8f else 3f)
        }
    }

    if (!faction.isPlayerFaction) {
        val tariffPct = (faction.tariffFraction * 100f).roundToInt()
        val hasCommission = try {
            Misc.getCommissionFactionId() == faction.id
        } catch (_: Throwable) {
            false
        }
        val commissionText = if (hasCommission) "Active commission" else "No active commission"
        addPara("Tariff: %s   Commission: %s", 8f, VanillaColors.highlight, "$tariffPct%", commissionText)

        val illegals = faction.illegalCommodities
            .mapNotNull { Global.getSettings().getCommoditySpec(it)?.name }
            .sorted()
        if (illegals.isNotEmpty()) {
            addPara("Illegal goods: ${illegals.joinToString(", ")}", VanillaColors.gray, 3f)
        }
    }
}
