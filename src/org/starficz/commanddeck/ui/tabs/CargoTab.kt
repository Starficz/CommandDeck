package org.starficz.commanddeck.ui.tabs

import com.fs.starfarer.api.campaign.SpecialItemSpecAPI
import com.fs.starfarer.api.campaign.econ.CommoditySpecAPI
import com.fs.starfarer.api.campaign.econ.MarketAPI
import com.fs.starfarer.api.combat.WeaponAPI.WeaponSize
import com.fs.starfarer.api.combat.WeaponAPI.WeaponType
import com.fs.starfarer.api.loading.FighterWingSpecAPI
import com.fs.starfarer.api.loading.HullModSpecAPI
import com.fs.starfarer.api.loading.WeaponSpecAPI
import com.fs.starfarer.api.loading.WingRole
import com.fs.starfarer.api.ui.CutStyle
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation
import com.fs.starfarer.api.ui.UIPanelAPI
import org.starficz.commanddeck.actions.CargoActions
import org.starficz.commanddeck.actions.CargoActions.CargoTarget
import org.starficz.commanddeck.actions.StorageActions
import org.starficz.commanddeck.state.CommandDeckFeedback
import org.starficz.commanddeck.state.CommandDeckHooks
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.ui.DeckSpacing
import org.starficz.commanddeck.ui.EmptyStateLine
import org.starficz.commanddeck.ui.FactionSelectorRow
import org.starficz.commanddeck.ui.FilterChip
import org.starficz.commanddeck.ui.GuardedButton
import org.starficz.commanddeck.ui.NumberField
import org.starficz.commanddeck.ui.SearchBar
import org.starficz.commanddeck.ui.SingleChipRow
import org.starficz.commanddeck.ui.SubModeStrip
import org.starficz.commanddeck.ui.VanillaTooltips
import org.starficz.commanddeck.ui.deckVanillaTooltip
import org.starficz.commanddeck.ui.formatCredits
import org.starficz.commanddeck.ui.formatFactionName
import org.starficz.commanddeck.ui.formatInt
import org.starficz.commanddeck.ui.populateCommodityTooltip
import org.starficz.commanddeck.ui.populateHullmodTooltip
import org.starficz.commanddeck.ui.populateSpecialItemTooltip
import org.starficz.commanddeck.ui.populateWeaponTooltip
import org.starficz.commanddeck.ui.populateWingTooltip
import org.starficz.commanddeck.ui.safeSpritePath
import org.starficz.starui.Alignment
import org.starficz.starui.Size
import org.starficz.starui.TextAlign
import org.starficz.starui.TextOverflow
import org.starficz.starui.UIState
import org.starficz.starui.components.AreaCheckbox
import org.starficz.starui.components.Box
import org.starficz.starui.components.Button
import org.starficz.starui.components.Checkbox
import org.starficz.starui.components.Column
import org.starficz.starui.components.FlexSpacer
import org.starficz.starui.components.Image
import org.starficz.starui.components.LazyColumn
import org.starficz.starui.components.Row
import org.starficz.starui.components.SectionHeading
import org.starficz.starui.components.Spacer
import org.starficz.starui.components.StatGrid
import org.starficz.starui.components.Table
import org.starficz.starui.components.TableSort
import org.starficz.starui.components.Text
import org.starficz.starui.components.TextField
import org.starficz.starui.modifier.Modifier
import org.starficz.starui.modifier.PaddingValues
import org.starficz.starui.modifier.align
import org.starficz.starui.modifier.background
import org.starficz.starui.modifier.border
import org.starficz.starui.modifier.clickable
import org.starficz.starui.modifier.hoverBackground
import org.starficz.starui.modifier.hoverBorder
import org.starficz.starui.modifier.padding
import org.starficz.starui.modifier.tooltip
import org.starficz.starui.vanilla.Font
import org.starficz.starui.vanilla.HoloBackground
import org.starficz.starui.vanilla.VanillaColors
import org.starficz.starui.window.Dialog
import java.util.Locale
import kotlin.math.roundToInt

private object CargoTabState {
    val target = UIState(CargoTarget.PLAYER)
    val subMode = UIState(0) // 0: Commodities, 1: Weapons, 2: Wings, 3: Hullmods & BPs, 4: Specials & Storage

    // Mode 3A: Commodities
    val commSearch = UIState("")
    val commCategory = UIState("all")
    val showMetaComm = UIState(false)
    val commSort = UIState<TableSort?>(null)
    val selectedCommId = UIState<String?>(null)
    val commQty = UIState(100)
    val commQtyDraft = UIState("100")
    val batchCommStack = UIState(1_000)

    // Mode 3B: Weapons
    val weapSearch = UIState("")
    val weapMount = UIState("all")
    val weapSize = UIState("all")
    val showHiddenWeap = UIState(false)
    val weapSort = UIState<TableSort?>(null)
    val selectedWeapId = UIState<String?>(null)
    val weapQty = UIState(10)
    val weapQtyDraft = UIState("10")
    val batchWeapStack = UIState(50)

    // Mode 3C: Fighter Wings
    val wingSearch = UIState("")
    val wingRole = UIState("all")
    val showNonStdWings = UIState(false)
    val wingSort = UIState<TableSort?>(null)
    val selectedWingId = UIState<String?>(null)
    val wingQty = UIState(4)
    val wingQtyDraft = UIState("4")
    val batchWingStack = UIState(10)

    // Mode 3D: Hullmods & Blueprints
    val hmSearch = UIState("")
    val hmStatusFilter = UIState("all")
    val showHiddenHm = UIState(false)
    val hmSort = UIState<TableSort?>(null)
    val selectedHmId = UIState<String?>(null)

    val bpShips = UIState(true)
    val bpWings = UIState(true)
    val bpWeapons = UIState(true)
    val bpIndustries = UIState(false)
    val bpLearnableOnly = UIState(true)
    val bpFactionId = UIState<String?>(null)

    // Mode 3E: Specials & Storage
    val specialSearch = UIState("")
    val specialCategory = UIState("all")
    val specialSort = UIState<TableSort?>(null)
    val selectedSpecialId = UIState<String?>(null)
    val specialQty = UIState(1)
    val specialQtyDraft = UIState("1")
    val specialDataSearch = UIState("")
    val selectedSpecialDataId = UIState<String?>(null)
    val specialCustomData = UIState("")

    // Storage Station Picker Dialog
    val showStoragePicker = UIState(false)
    val storagePickerSearch = UIState("")
    val migrateOnChange = UIState(true)

    init {
        CommandDeckHooks.registerResetCallback { reset() }
    }

    fun ensureRegistered() {
        // Trigger object init so reset callback is registered on first open.
    }

    fun reset() {
        target.value = CargoTarget.PLAYER
        subMode.value = 0
        commSearch.value = ""
        commCategory.value = "all"
        showMetaComm.value = false
        commSort.value = null
        selectedCommId.value = null
        commQty.value = 100
        commQtyDraft.value = "100"
        batchCommStack.value = 1_000
        weapSearch.value = ""
        weapMount.value = "all"
        weapSize.value = "all"
        showHiddenWeap.value = false
        weapSort.value = null
        selectedWeapId.value = null
        weapQty.value = 10
        weapQtyDraft.value = "10"
        batchWeapStack.value = 50
        wingSearch.value = ""
        wingRole.value = "all"
        showNonStdWings.value = false
        wingSort.value = null
        selectedWingId.value = null
        wingQty.value = 4
        wingQtyDraft.value = "4"
        batchWingStack.value = 10
        hmSearch.value = ""
        hmStatusFilter.value = "all"
        showHiddenHm.value = false
        hmSort.value = null
        selectedHmId.value = null
        bpShips.value = true
        bpWings.value = true
        bpWeapons.value = true
        bpIndustries.value = false
        bpLearnableOnly.value = true
        bpFactionId.value = null
        specialSearch.value = ""
        specialCategory.value = "all"
        specialSort.value = null
        selectedSpecialId.value = null
        specialQty.value = 1
        specialQtyDraft.value = "1"
        specialDataSearch.value = ""
        selectedSpecialDataId.value = null
        specialCustomData.value = ""
        showStoragePicker.value = false
        storagePickerSearch.value = ""
        migrateOnChange.value = true
    }
}

fun UIPanelAPI.CargoTab(tabW: Float, tabH: Float) {
    CargoTabState.ensureRegistered()
    val bodyH = (tabH - 22f - 22f - DeckSpacing.ROW_GAP * 2f).coerceAtLeast(300f)

    Box(Size.exact(tabW, tabH)) {
        // Main Tab Content
        Column(Size.exact(tabW, tabH), spacing = DeckSpacing.ROW_GAP) {
            // Persistent Top Destination Bar (22px)
            CargoDestinationBar(tabW)

            // Sub-Mode Bar (22px)
            SubModeStrip(
                modes = listOf("Commodities", "Weapons", "Fighter Wings", "Hullmods & Blueprints", "Specials & Storage"),
                selected = CargoTabState.subMode,
                height = 22f
            )

            // Active Sub-Mode Body
            Box(Size.exact(tabW, bodyH)) {
                when (CargoTabState.subMode.value) {
                    0 -> CommoditiesMode(tabW, bodyH)
                    1 -> WeaponsMode(tabW, bodyH)
                    2 -> FighterWingsMode(tabW, bodyH)
                    3 -> HullmodsAndBlueprintsMode(tabW, bodyH)
                    else -> SpecialsAndStorageMode(tabW, bodyH)
                }
            }
        }

        // Isolated sibling overlay scope for the Change Storage Station Dialog
        Box(Size.fillMaxSize()) {
            if (CargoTabState.showStoragePicker.value) {
                Dialog(
                    onDismissRequest = { CargoTabState.showStoragePicker.value = false },
                    size = Size.exact(600f, 460f),
                    background = HoloBackground.Dialog,
                    confirmText = null,
                    cancelText = "Cancel",
                    onCancel = { CargoTabState.showStoragePicker.value = false }
                ) {
                    StorageStationPickerDialogContent(
                        onDismiss = { CargoTabState.showStoragePicker.value = false }
                    )
                }
            }
        }
    }
}

private fun UIPanelAPI.CargoDestinationBar(tabW: Float) {
    Row(
        size = Size.exact(tabW, 22f),
        verticalAlignment = Alignment.CenterVertically,
        spacing = 5f
    ) {
        @Suppress("UNUSED_VARIABLE")
        val rev = CommandDeckState.revision.value
        val currentTarget = CargoTabState.target.value
        val summary = StorageActions.getStorageSummary()

        Text("Target:", font = Font.INSIGNIA_15, color = VanillaColors.gray)
        Row(Size.exact(220f, 22f), spacing = 3f) {
            AreaCheckbox(
                text = "Player Cargo",
                checked = currentTarget == CargoTarget.PLAYER,
                size = Size.fillMaxSize(weight = 1f),
                contentPadding = PaddingValues.symmetric(horizontal = 8f, vertical = 2f),
                font = Font.INSIGNIA_15
            ) {
                CargoTabState.target.value = CargoTarget.PLAYER
            }
            AreaCheckbox(
                text = "Storage",
                checked = currentTarget == CargoTarget.STORAGE,
                size = Size.fillMaxSize(weight = 1f),
                contentPadding = PaddingValues.symmetric(horizontal = 8f, vertical = 2f),
                font = Font.INSIGNIA_15
            ) {
                CargoTabState.target.value = CargoTarget.STORAGE
            }
        }
        Text(
            text = "(${summary.stationName} - ${summary.systemName})",
            size = Size.fillMaxWidth(weight = 1f),
            font = Font.INSIGNIA_15,
            color = VanillaColors.gray,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// =============================================================================
// Mode 3A: Commodities (AddItem, AllCommodities)
// =============================================================================

private fun UIPanelAPI.CommoditiesMode(tabW: Float, bodyH: Float) {
    val rightW = 480f
    val leftW = tabW - rightW - DeckSpacing.PANE_GUTTER

    Row(Size.exact(tabW, bodyH), spacing = DeckSpacing.PANE_GUTTER) {
        // Left Pane
        Column(Size.exact(leftW, bodyH), spacing = DeckSpacing.TIGHT_GAP) {
            SearchBar(
                query = CargoTabState.commSearch,
                placeholder = "Search commodity name or ID...",
                trailing = {
                    Checkbox(
                        text = "Show Meta",
                        bind = CargoTabState.showMetaComm,
                        modifier = Modifier.tooltip(
                            text = "Show hidden economy items not normally carried in cargo.",
                            width = 300f,
                            location = TooltipLocation.BELOW,
                            bgAlpha = 1f
                        )
                    )
                }
            )

            Column(Size.fillMaxSize(), spacing = 5f) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val query = CargoTabState.commSearch.value.trim().lowercase(Locale.ROOT)
                val category = CargoTabState.commCategory.value
                val showMeta = CargoTabState.showMetaComm.value
                val target = CargoTabState.target.value
                val selectedId = CargoTabState.selectedCommId.value

                val all = CargoActions.getCommodities(includeMeta = showMeta)
                val searchMatched = if (query.isEmpty()) {
                    all
                } else {
                    all.filter { c ->
                        (c.name?.lowercase(Locale.ROOT)?.contains(query) == true) ||
                            c.id.lowercase(Locale.ROOT).contains(query)
                    }
                }

                SingleChipRow(
                    chips = listOf(
                        FilterChip("all", "All", searchMatched.size),
                        FilterChip("resources", "Resources", searchMatched.count { CargoActions.commodityCategory(it) == "resources" }),
                        FilterChip("personnel", "Personnel", searchMatched.count { CargoActions.commodityCategory(it) == "personnel" }),
                        FilterChip("ai", "AI Cores", searchMatched.count { CargoActions.commodityCategory(it) == "ai" }),
                        FilterChip("illegal", "Illegal/Other", searchMatched.count { CargoActions.commodityCategory(it) == "illegal" })
                    ),
                    selectedId = category,
                    onSelect = { CargoTabState.commCategory.value = it }
                )

                val filtered = if (category == "all") {
                    searchMatched
                } else {
                    searchMatched.filter { CargoActions.commodityCategory(it) == category }
                }
                val activeId = selectedId?.takeIf { id -> all.any { it.id == id } } ?: all.firstOrNull()?.id

                Box(Size.fillMaxSize()) {
                    if (filtered.isEmpty()) {
                        EmptyStateLine("No matching commodities.")
                    } else {
                        Table(
                            items = filtered,
                            size = Size.fillMaxSize(),
                            rowKey = { it.id },
                            itemHeight = 30f,
                            fitWholeRows = true,
                            sort = CargoTabState.commSort,
                            rowModifier = { spec ->
                                (if (spec.id == activeId) Modifier.background(VanillaColors.dark) else Modifier)
                                    .deckVanillaTooltip(
                                        key = "cargoRow:com:${spec.id}",
                                        location = TooltipLocation.RIGHT,
                                        bgAlpha = 1f,
                                        fallbackWidth = 550f,
                                        fallbackTitle = spec.name ?: spec.id,
                                        useVanilla = VanillaTooltips.hasCargoStackTooltipFactory,
                                        createVanilla = { VanillaTooltips.createCommodityTooltip(spec) }
                                    ) {
                                        populateCommodityTooltip(spec, 550f)
                                    }
                            },
                            onRowClick = { spec -> CargoTabState.selectedCommId.value = spec.id }
                        ) {
                            column("Name", weight = 1f, align = TextAlign.Left) { spec ->
                                cell(spec.name ?: spec.id, color = VanillaColors.text)
                            }.sortBy { (it.name ?: it.id).lowercase(Locale.ROOT) }
                            column("Price", width = 96f, align = TextAlign.Right) { spec ->
                                cell(formatCredits(spec.basePrice.toLong()), color = VanillaColors.highlight)
                            }.sortBy(descendingFirst = true) { it.basePrice }
                            column("Owned", width = 84f, align = TextAlign.Right) { spec ->
                                val owned = CargoActions.getOwnedCommodityCount(spec.id, target)
                                cell(formatInt(owned), color = if (owned > 0) VanillaColors.highlight else VanillaColors.gray)
                            }.sortBy(descendingFirst = true) { CargoActions.getOwnedCommodityCount(it.id, target) }
                        }
                    }
                }
            }
        }

        // Right Pane: Selected Commodity + Qty NumberField + Batch AllCommodities
        Column(Size.exact(rightW, bodyH), spacing = 0f) {
            SectionHeading("Selected Commodity")
            Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
            Column(Size.fillMaxWidth(), spacing = DeckSpacing.ROW_GAP) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val spec = resolveSelectedCommodity()
                val target = CargoTabState.target.value
                if (spec == null) {
                    EmptyStateLine("Select a commodity from the list.")
                } else {
                    val iconPath = safeSpritePath(spec.iconName)
                    val owned = CargoActions.getOwnedCommodityCount(spec.id, target)
                    Row(
                        size = Size.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        spacing = 10f,
                        modifier = Modifier.deckVanillaTooltip(
                            key = "cargoHdr:com:${spec.id}",
                            location = TooltipLocation.LEFT,
                            bgAlpha = 1f,
                            fallbackWidth = 550f,
                            fallbackTitle = spec.name ?: spec.id,
                            useVanilla = VanillaTooltips.hasCargoStackTooltipFactory,
                            createVanilla = { VanillaTooltips.createCommodityTooltip(spec) }
                        ) {
                            populateCommodityTooltip(spec, 550f)
                        }
                    ) {
                        if (iconPath != null) {
                            Image(iconPath, Size.exact(48f, 48f))
                        }
                        Column(Size.fillMaxWidth(weight = 1f), spacing = 3f) {
                            Text(
                                text = spec.name ?: spec.id,
                                size = Size.fillMaxWidth(),
                                font = Font.INSIGNIA_21,
                                color = VanillaColors.base,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "ID: ${spec.id}",
                                size = Size.fillMaxWidth(),
                                font = Font.INSIGNIA_15,
                                color = VanillaColors.gray,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    StatGrid(Size.fillMaxWidth(), valueWidth = 150f) {
                        entry("Cargo Space", String.format(Locale.US, "%.1f", spec.cargoSpace), VanillaColors.highlight)
                        entry("Base Value", formatCredits(spec.basePrice.toLong()), VanillaColors.highlight)
                        entry("Owned (${target.label})", formatInt(owned), VanillaColors.highlight)
                    }

                    val qty = CargoTabState.commQty.value
                    Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = 5f) {
                        Text("Qty:", font = Font.INSIGNIA_15, color = VanillaColors.gray)
                        NumberField(
                            value = qty,
                            draft = CargoTabState.commQtyDraft,
                            min = 1,
                            max = 999_999,
                            step = 10,
                            bigStep = 100,
                            hugeStep = 1000,
                            fieldWidth = 76f,
                            placeholder = "Commodity Qty",
                            onCommit = { CargoTabState.commQty.value = it }
                        )
                        FlexSpacer()
                        Button(
                            text = "Add",
                            size = Size.exact(64f, 20f),
                            cutStyle = CutStyle.BL_TR,
                            modifier = Modifier.tooltip(
                                text = "Add ${formatInt(qty)} ${spec.name ?: spec.id} to ${target.label}.",
                                width = 320f,
                                location = TooltipLocation.LEFT,
                                bgAlpha = 1f
                            )
                        ) {
                            CargoActions.addCommodity(spec.id, CargoTabState.commQty.peek(), CargoTabState.target.peek())
                        }
                        Button(
                            text = "Remove",
                            size = Size.exact(76f, 20f),
                            cutStyle = CutStyle.BL_TR,
                            enabled = owned > 0,
                            modifier = Modifier.tooltip(
                                text = if (owned > 0) {
                                    "Remove up to ${formatInt(qty)} ${spec.name ?: spec.id} from ${target.label}."
                                } else {
                                    "None owned in ${target.label}."
                                },
                                width = 320f,
                                location = TooltipLocation.LEFT,
                                bgAlpha = 1f
                            )
                        ) {
                            CargoActions.addCommodity(spec.id, -CargoTabState.commQty.peek(), CargoTabState.target.peek())
                        }
                    }
                }
            }

            Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))
            SectionHeading("Batch Stock: All Commodities")
            Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
            Column(Size.fillMaxWidth(), spacing = DeckSpacing.ROW_GAP) {
                val stack = CargoTabState.batchCommStack.value
                val target = CargoTabState.target.value
                Row(Size.fillMaxWidth(height = 22f), verticalAlignment = Alignment.CenterVertically, spacing = 5f) {
                    Text("Stack Size:", font = Font.INSIGNIA_15, color = VanillaColors.gray)
                    Box(Size.exact(240f, 22f)) {
                        SingleChipRow(
                            chips = listOf(
                                FilterChip("100", "100"),
                                FilterChip("1000", "1,000"),
                                FilterChip("10000", "10,000")
                            ),
                            selectedId = stack.toString(),
                            onSelect = { CargoTabState.batchCommStack.value = it.toInt() }
                        )
                    }
                }
                Button(
                    text = "Stock All Commodities -> ${target.label}",
                    size = Size.fillMaxWidth(height = 20f),
                    cutStyle = CutStyle.ALL,
                    modifier = Modifier.tooltip(
                        text = "Fills every commodity up to ${formatInt(stack)} in ${target.label}. Asks to confirm if adding to Player Cargo.",
                        width = 350f,
                        location = TooltipLocation.LEFT,
                        bgAlpha = 1f
                    )
                ) {
                    CargoActions.requestStockAllCommodities(
                        targetStack = CargoTabState.batchCommStack.peek(),
                        target = CargoTabState.target.peek(),
                        includeMeta = CargoTabState.showMetaComm.peek()
                    )
                }
            }
        }
    }
}

private fun resolveSelectedCommodity(): CommoditySpecAPI? {
    val all = CargoActions.getCommodities(CargoTabState.showMetaComm.value)
    val id = CargoTabState.selectedCommId.value
    return all.firstOrNull { it.id == id } ?: all.firstOrNull()
}

// =============================================================================
// Mode 3B: Weapons (AddWeapon, AllWeapons)
// =============================================================================

private fun UIPanelAPI.WeaponsMode(tabW: Float, bodyH: Float) {
    val rightW = 480f
    val leftW = tabW - rightW - DeckSpacing.PANE_GUTTER

    Row(Size.exact(tabW, bodyH), spacing = DeckSpacing.PANE_GUTTER) {
        // Left Pane
        Column(Size.exact(leftW, bodyH), spacing = DeckSpacing.TIGHT_GAP) {
            SearchBar(
                query = CargoTabState.weapSearch,
                placeholder = "Search weapon name, ID, role...",
                trailing = {
                    Checkbox(
                        text = "Show Hidden",
                        bind = CargoTabState.showHiddenWeap,
                        modifier = Modifier.tooltip(
                            text = "Show built-in, ship-system, and decorative weapons normally hidden from cargo.",
                            width = 320f,
                            location = TooltipLocation.BELOW,
                            bgAlpha = 1f
                        )
                    )
                }
            )

            Column(Size.fillMaxSize(), spacing = 5f) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val query = CargoTabState.weapSearch.value.trim().lowercase(Locale.ROOT)
                val mount = CargoTabState.weapMount.value
                val sizeF = CargoTabState.weapSize.value
                val showHidden = CargoTabState.showHiddenWeap.value
                val target = CargoTabState.target.value
                val selectedId = CargoTabState.selectedWeapId.value

                val all = CargoActions.getWeapons(includeHidden = showHidden)
                val searchMatched = if (query.isEmpty()) {
                    all
                } else {
                    all.filter { w ->
                        (w.weaponName?.lowercase(Locale.ROOT)?.contains(query) == true) ||
                            w.weaponId.lowercase(Locale.ROOT).contains(query) ||
                            (w.primaryRoleStr?.lowercase(Locale.ROOT)?.contains(query) == true)
                    }
                }

                SingleChipRow(
                    chips = listOf(
                        FilterChip("all", "All", searchMatched.size),
                        FilterChip("ballistic", "Ballistic", searchMatched.count { it.type == WeaponType.BALLISTIC }),
                        FilterChip("energy", "Energy", searchMatched.count { it.type == WeaponType.ENERGY }),
                        FilterChip("missile", "Missile", searchMatched.count { it.type == WeaponType.MISSILE })
                    ),
                    selectedId = mount,
                    onSelect = { CargoTabState.weapMount.value = it }
                )

                val mountMatched = when (mount) {
                    "ballistic" -> searchMatched.filter { it.type == WeaponType.BALLISTIC }
                    "energy" -> searchMatched.filter { it.type == WeaponType.ENERGY }
                    "missile" -> searchMatched.filter { it.type == WeaponType.MISSILE }
                    else -> searchMatched
                }

                SingleChipRow(
                    chips = listOf(
                        FilterChip("all", "All Sizes"),
                        FilterChip("small", "Small", mountMatched.count { it.size == WeaponSize.SMALL }),
                        FilterChip("medium", "Medium", mountMatched.count { it.size == WeaponSize.MEDIUM }),
                        FilterChip("large", "Large", mountMatched.count { it.size == WeaponSize.LARGE })
                    ),
                    selectedId = sizeF,
                    onSelect = { CargoTabState.weapSize.value = it }
                )

                val filtered = when (sizeF) {
                    "small" -> mountMatched.filter { it.size == WeaponSize.SMALL }
                    "medium" -> mountMatched.filter { it.size == WeaponSize.MEDIUM }
                    "large" -> mountMatched.filter { it.size == WeaponSize.LARGE }
                    else -> mountMatched
                }
                val activeId = selectedId?.takeIf { id -> all.any { it.weaponId == id } } ?: all.firstOrNull()?.weaponId

                Box(Size.fillMaxSize()) {
                    if (filtered.isEmpty()) {
                        EmptyStateLine("No matching weapons.")
                    } else {
                        Table(
                            items = filtered,
                            size = Size.fillMaxSize(),
                            rowKey = { it.weaponId },
                            itemHeight = 30f,
                            fitWholeRows = true,
                            sort = CargoTabState.weapSort,
                            rowModifier = { w ->
                                (if (w.weaponId == activeId) Modifier.background(VanillaColors.dark) else Modifier)
                                    .deckVanillaTooltip(
                                        key = "cargoRow:wpn:${w.weaponId}",
                                        location = TooltipLocation.RIGHT,
                                        bgAlpha = 1f,
                                        fallbackWidth = 400f,
                                        fallbackTitle = w.weaponName ?: w.weaponId,
                                        useVanilla = VanillaTooltips.hasCargoStackTooltipFactory,
                                        createVanilla = { VanillaTooltips.createWeaponTooltip(w) }
                                    ) {
                                        populateWeaponTooltip(w, 400f)
                                    }
                            },
                            onRowClick = { w -> CargoTabState.selectedWeapId.value = w.weaponId }
                        ) {
                            column("Name", weight = 1f, align = TextAlign.Left) { w ->
                                cell(w.weaponName ?: w.weaponId, color = VanillaColors.text)
                            }.sortBy { (it.weaponName ?: it.weaponId).lowercase(Locale.ROOT) }
                            column("Type", width = 82f, align = TextAlign.Left) { w ->
                                cell(w.type.displayName, color = VanillaColors.gray)
                            }.sortBy { it.type.ordinal }
                            column("Size", width = 72f, align = TextAlign.Left) { w ->
                                cell(w.size.displayName, color = VanillaColors.gray)
                            }.sortBy { it.size.ordinal }
                            column("OP", width = 72f, align = TextAlign.Right) { w ->
                                val op = w.getOrdnancePointCost(null).roundToInt()
                                cell(op.toString(), color = VanillaColors.highlight)
                            }.sortBy(descendingFirst = true) { it.getOrdnancePointCost(null) }
                            column("Owned", width = 84f, align = TextAlign.Right) { w ->
                                val owned = CargoActions.getOwnedWeaponCount(w.weaponId, target)
                                cell(formatInt(owned), color = if (owned > 0) VanillaColors.highlight else VanillaColors.gray)
                            }.sortBy(descendingFirst = true) { CargoActions.getOwnedWeaponCount(it.weaponId, target) }
                        }
                    }
                }
            }
        }

        // Right Pane: Weapon Detail + Qty NumberField + Batch AllWeapons
        Column(Size.exact(rightW, bodyH), spacing = 0f) {
            SectionHeading("Selected Weapon")
            Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
            Column(Size.fillMaxWidth(), spacing = DeckSpacing.ROW_GAP) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val w = resolveSelectedWeapon()
                val target = CargoTabState.target.value
                if (w == null) {
                    EmptyStateLine("Select a weapon from the list.")
                } else {
                    val derived = w.derivedStats
                    val op = w.getOrdnancePointCost(null).roundToInt()
                    val dps = derived?.dps?.roundToInt() ?: 0
                    val dmg = derived?.damagePerShot?.roundToInt() ?: 0
                    val flux = derived?.fluxPerSecond?.roundToInt() ?: 0
                    val owned = CargoActions.getOwnedWeaponCount(w.weaponId, target)

                    Column(
                        size = Size.fillMaxWidth(),
                        spacing = 3f,
                        modifier = Modifier.deckVanillaTooltip(
                            key = "cargoHdr:wpn:${w.weaponId}",
                            location = TooltipLocation.LEFT,
                            bgAlpha = 1f,
                            fallbackWidth = 400f,
                            fallbackTitle = w.weaponName ?: w.weaponId,
                            useVanilla = VanillaTooltips.hasCargoStackTooltipFactory,
                            createVanilla = { VanillaTooltips.createWeaponTooltip(w) }
                        ) {
                            populateWeaponTooltip(w, 400f)
                        }
                    ) {
                        Text(
                            text = w.weaponName ?: w.weaponId,
                            size = Size.fillMaxWidth(),
                            font = Font.INSIGNIA_21,
                            color = VanillaColors.base,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "ID: ${w.weaponId}, ${w.primaryRoleStr ?: "Standard"}",
                            size = Size.fillMaxWidth(),
                            font = Font.INSIGNIA_15,
                            color = VanillaColors.gray,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    StatGrid(Size.fillMaxWidth(), valueWidth = 150f) {
                        entry("Mount / Size", "${w.type.displayName} / ${w.size.displayName}", VanillaColors.text)
                        entry("OP Cost", "$op OP", VanillaColors.highlight)
                        entry("Damage / DPS", "$dmg / $dps", VanillaColors.highlight)
                        entry("Range", "${w.maxRange.roundToInt()}", VanillaColors.highlight)
                        entry("Flux / sec", "$flux", VanillaColors.highlight)
                        entry("Owned (${target.label})", formatInt(owned), VanillaColors.highlight)
                    }

                    val qty = CargoTabState.weapQty.value
                    Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = 5f) {
                        Text("Qty:", font = Font.INSIGNIA_15, color = VanillaColors.gray)
                        NumberField(
                            value = qty,
                            draft = CargoTabState.weapQtyDraft,
                            min = 1,
                            max = 999_999,
                            step = 1,
                            bigStep = 10,
                            hugeStep = 100,
                            fieldWidth = 76f,
                            placeholder = "Weapon Qty",
                            onCommit = { CargoTabState.weapQty.value = it }
                        )
                        FlexSpacer()
                        Button(
                            text = "Add",
                            size = Size.exact(64f, 20f),
                            cutStyle = CutStyle.BL_TR,
                            modifier = Modifier.tooltip(
                                text = "Add ${formatInt(qty)} ${w.weaponName ?: w.weaponId} to ${target.label}.",
                                width = 320f,
                                location = TooltipLocation.LEFT,
                                bgAlpha = 1f
                            )
                        ) {
                            CargoActions.addWeapon(w.weaponId, CargoTabState.weapQty.peek(), CargoTabState.target.peek())
                        }
                        Button(
                            text = "Remove",
                            size = Size.exact(76f, 20f),
                            cutStyle = CutStyle.BL_TR,
                            enabled = owned > 0,
                            modifier = Modifier.tooltip(
                                text = if (owned > 0) {
                                    "Remove up to ${formatInt(qty)} ${w.weaponName ?: w.weaponId} from ${target.label}."
                                } else {
                                    "None owned in ${target.label}."
                                },
                                width = 320f,
                                location = TooltipLocation.LEFT,
                                bgAlpha = 1f
                            )
                        ) {
                            CargoActions.addWeapon(w.weaponId, -CargoTabState.weapQty.peek(), CargoTabState.target.peek())
                        }
                    }
                }
            }

            Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))
            SectionHeading("Batch Stock: All Weapons")
            Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
            Column(Size.fillMaxWidth(), spacing = DeckSpacing.ROW_GAP) {
                val stack = CargoTabState.batchWeapStack.value
                val target = CargoTabState.target.value
                Row(Size.fillMaxWidth(height = 22f), verticalAlignment = Alignment.CenterVertically, spacing = 5f) {
                    Text("Stack Size:", font = Font.INSIGNIA_15, color = VanillaColors.gray)
                    Box(Size.exact(240f, 22f)) {
                        SingleChipRow(
                            chips = listOf(
                                FilterChip("10", "10"),
                                FilterChip("50", "50"),
                                FilterChip("1000", "1,000")
                            ),
                            selectedId = stack.toString(),
                            onSelect = { CargoTabState.batchWeapStack.value = it.toInt() }
                        )
                    }
                }
                Button(
                    text = "Stock All Weapons -> ${target.label}",
                    size = Size.fillMaxWidth(height = 20f),
                    cutStyle = CutStyle.ALL,
                    modifier = Modifier.tooltip(
                        text = "Fills every weapon up to ${formatInt(stack)} in ${target.label} without removing larger stacks. Asks to confirm if adding to Player Cargo.",
                        width = 350f,
                        location = TooltipLocation.LEFT,
                        bgAlpha = 1f
                    )
                ) {
                    CargoActions.requestStockAllWeapons(
                        targetStack = CargoTabState.batchWeapStack.peek(),
                        target = CargoTabState.target.peek(),
                        includeHidden = CargoTabState.showHiddenWeap.peek()
                    )
                }
            }
        }
    }
}

private fun resolveSelectedWeapon(): WeaponSpecAPI? {
    val all = CargoActions.getWeapons(CargoTabState.showHiddenWeap.value)
    val id = CargoTabState.selectedWeapId.value
    return all.firstOrNull { it.weaponId == id } ?: all.firstOrNull()
}

// =============================================================================
// Mode 3C: Fighter Wings (AddWing, AllWings)
// =============================================================================

private fun UIPanelAPI.FighterWingsMode(tabW: Float, bodyH: Float) {
    val rightW = 480f
    val leftW = tabW - rightW - DeckSpacing.PANE_GUTTER

    Row(Size.exact(tabW, bodyH), spacing = DeckSpacing.PANE_GUTTER) {
        // Left Pane
        Column(Size.exact(leftW, bodyH), spacing = DeckSpacing.TIGHT_GAP) {
            SearchBar(
                query = CargoTabState.wingSearch,
                placeholder = "Search wing name, ID, role...",
                trailing = {
                    Checkbox(
                        text = "Non-Standard",
                        bind = CargoTabState.showNonStdWings,
                        modifier = Modifier.tooltip(
                            text = "Show built-in, drone, and special fighter wings not normally found as loot.",
                            width = 320f,
                            location = TooltipLocation.BELOW,
                            bgAlpha = 1f
                        )
                    )
                }
            )

            Column(Size.fillMaxSize(), spacing = 5f) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val query = CargoTabState.wingSearch.value.trim().lowercase(Locale.ROOT)
                val roleF = CargoTabState.wingRole.value
                val showNonStd = CargoTabState.showNonStdWings.value
                val target = CargoTabState.target.value
                val selectedId = CargoTabState.selectedWingId.value

                val all = CargoActions.getWings(includeNonStandard = showNonStd)
                val searchMatched = if (query.isEmpty()) {
                    all
                } else {
                    all.filter { w ->
                        (w.wingName?.lowercase(Locale.ROOT)?.contains(query) == true) ||
                            w.id.lowercase(Locale.ROOT).contains(query) ||
                            (w.roleDesc?.lowercase(Locale.ROOT)?.contains(query) == true)
                    }
                }

                SingleChipRow(
                    chips = listOf(
                        FilterChip("all", "All", searchMatched.size),
                        FilterChip("interceptor", "Interceptor", searchMatched.count { it.role == WingRole.INTERCEPTOR }),
                        FilterChip("fighter", "Fighter", searchMatched.count { it.role == WingRole.FIGHTER || it.role == WingRole.ASSAULT }),
                        FilterChip("bomber", "Bomber", searchMatched.count { it.role == WingRole.BOMBER }),
                        FilterChip("support", "Support", searchMatched.count { it.role == WingRole.SUPPORT })
                    ),
                    selectedId = roleF,
                    onSelect = { CargoTabState.wingRole.value = it }
                )

                val filtered = when (roleF) {
                    "interceptor" -> searchMatched.filter { it.role == WingRole.INTERCEPTOR }
                    "fighter" -> searchMatched.filter { it.role == WingRole.FIGHTER || it.role == WingRole.ASSAULT }
                    "bomber" -> searchMatched.filter { it.role == WingRole.BOMBER }
                    "support" -> searchMatched.filter { it.role == WingRole.SUPPORT }
                    else -> searchMatched
                }
                val activeId = selectedId?.takeIf { id -> all.any { it.id == id } } ?: all.firstOrNull()?.id

                Box(Size.fillMaxSize()) {
                    if (filtered.isEmpty()) {
                        EmptyStateLine("No matching fighter wings.")
                    } else {
                        Table(
                            items = filtered,
                            size = Size.fillMaxSize(),
                            rowKey = { it.id },
                            itemHeight = 30f,
                            fitWholeRows = true,
                            sort = CargoTabState.wingSort,
                            rowModifier = { w ->
                                (if (w.id == activeId) Modifier.background(VanillaColors.dark) else Modifier)
                                    .deckVanillaTooltip(
                                        key = "cargoRow:wing:${w.id}",
                                        location = TooltipLocation.RIGHT,
                                        bgAlpha = 1f,
                                        fallbackWidth = 400f,
                                        fallbackTitle = w.wingName ?: w.id,
                                        useVanilla = VanillaTooltips.hasCargoStackTooltipFactory,
                                        createVanilla = { VanillaTooltips.createWingTooltip(w) }
                                    ) {
                                        populateWingTooltip(w, 400f)
                                    }
                            },
                            onRowClick = { w -> CargoTabState.selectedWingId.value = w.id }
                        ) {
                            column("Name", weight = 1f, align = TextAlign.Left) { w ->
                                cell(w.wingName ?: w.id, color = VanillaColors.text)
                            }.sortBy { (it.wingName ?: it.id).lowercase(Locale.ROOT) }
                            column("Role", width = 92f, align = TextAlign.Left) { w ->
                                cell(wingRoleLabel(w.role), color = VanillaColors.gray)
                            }.sortBy { wingRoleLabel(it.role) }
                            column("Fighters", width = 90f, align = TextAlign.Right) { w ->
                                cell(w.numFighters.toString(), color = VanillaColors.text)
                            }.sortBy(descendingFirst = true) { it.numFighters }
                            column("OP", width = 72f, align = TextAlign.Right) { w ->
                                val op = w.getOpCost(null).roundToInt()
                                cell(op.toString(), color = VanillaColors.highlight)
                            }.sortBy(descendingFirst = true) { it.getOpCost(null) }
                            column("Owned", width = 84f, align = TextAlign.Right) { w ->
                                val owned = CargoActions.getOwnedWingCount(w.id, target)
                                cell(formatInt(owned), color = if (owned > 0) VanillaColors.highlight else VanillaColors.gray)
                            }.sortBy(descendingFirst = true) { CargoActions.getOwnedWingCount(it.id, target) }
                        }
                    }
                }
            }
        }

        // Right Pane: Wing Detail + Qty NumberField + Batch AllWings
        Column(Size.exact(rightW, bodyH), spacing = 0f) {
            SectionHeading("Selected Fighter Wing")
            Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
            Column(Size.fillMaxWidth(), spacing = DeckSpacing.ROW_GAP) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val w = resolveSelectedWing()
                val target = CargoTabState.target.value
                if (w == null) {
                    EmptyStateLine("Select a fighter wing from the list.")
                } else {
                    val op = w.getOpCost(null).roundToInt()
                    val owned = CargoActions.getOwnedWingCount(w.id, target)

                    Column(
                        size = Size.fillMaxWidth(),
                        spacing = 3f,
                        modifier = Modifier.deckVanillaTooltip(
                            key = "cargoHdr:wing:${w.id}",
                            location = TooltipLocation.LEFT,
                            bgAlpha = 1f,
                            fallbackWidth = 400f,
                            fallbackTitle = w.wingName ?: w.id,
                            useVanilla = VanillaTooltips.hasCargoStackTooltipFactory,
                            createVanilla = { VanillaTooltips.createWingTooltip(w) }
                        ) {
                            populateWingTooltip(w, 400f)
                        }
                    ) {
                        Text(
                            text = w.wingName ?: w.id,
                            size = Size.fillMaxWidth(),
                            font = Font.INSIGNIA_21,
                            color = VanillaColors.base,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "ID: ${w.id}",
                            size = Size.fillMaxWidth(),
                            font = Font.INSIGNIA_15,
                            color = VanillaColors.gray,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    StatGrid(Size.fillMaxWidth(), valueWidth = 150f) {
                        entry("Role", w.roleDesc ?: wingRoleLabel(w.role), VanillaColors.text)
                        entry("Fighters", w.numFighters.toString(), VanillaColors.highlight)
                        entry("OP Cost", "$op OP", VanillaColors.highlight)
                        entry("Replace Time", "${w.refitTime.roundToInt()} sec", VanillaColors.highlight)
                        entry("Owned (${target.label})", formatInt(owned), VanillaColors.highlight)
                    }

                    val qty = CargoTabState.wingQty.value
                    Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = 5f) {
                        Text("Qty:", font = Font.INSIGNIA_15, color = VanillaColors.gray)
                        NumberField(
                            value = qty,
                            draft = CargoTabState.wingQtyDraft,
                            min = 1,
                            max = 999_999,
                            step = 1,
                            bigStep = 5,
                            hugeStep = 20,
                            fieldWidth = 76f,
                            placeholder = "Wing Qty",
                            onCommit = { CargoTabState.wingQty.value = it }
                        )
                        FlexSpacer()
                        Button(
                            text = "Add",
                            size = Size.exact(64f, 20f),
                            cutStyle = CutStyle.BL_TR,
                            modifier = Modifier.tooltip(
                                text = "Add ${formatInt(qty)} ${w.wingName ?: w.id} wing(s) to ${target.label}.",
                                width = 320f,
                                location = TooltipLocation.LEFT,
                                bgAlpha = 1f
                            )
                        ) {
                            CargoActions.addWing(w.id, CargoTabState.wingQty.peek(), CargoTabState.target.peek())
                        }
                        Button(
                            text = "Remove",
                            size = Size.exact(76f, 20f),
                            cutStyle = CutStyle.BL_TR,
                            enabled = owned > 0,
                            modifier = Modifier.tooltip(
                                text = if (owned > 0) {
                                    "Remove up to ${formatInt(qty)} ${w.wingName ?: w.id} LPCs from ${target.label}."
                                } else {
                                    "None owned in ${target.label}."
                                },
                                width = 320f,
                                location = TooltipLocation.LEFT,
                                bgAlpha = 1f
                            )
                        ) {
                            CargoActions.addWing(w.id, -CargoTabState.wingQty.peek(), CargoTabState.target.peek())
                        }
                    }
                }
            }

            Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))
            SectionHeading("Batch Stock: All Fighter Wings")
            Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
            Column(Size.fillMaxWidth(), spacing = DeckSpacing.ROW_GAP) {
                val stack = CargoTabState.batchWingStack.value
                val target = CargoTabState.target.value
                Row(Size.fillMaxWidth(height = 22f), verticalAlignment = Alignment.CenterVertically, spacing = 5f) {
                    Text("Stack Size:", font = Font.INSIGNIA_15, color = VanillaColors.gray)
                    Box(Size.exact(240f, 22f)) {
                        SingleChipRow(
                            chips = listOf(
                                FilterChip("1", "1"),
                                FilterChip("10", "10"),
                                FilterChip("100", "100")
                            ),
                            selectedId = stack.toString(),
                            onSelect = { CargoTabState.batchWingStack.value = it.toInt() }
                        )
                    }
                }
                Button(
                    text = "Stock All Wings -> ${target.label}",
                    size = Size.fillMaxWidth(height = 20f),
                    cutStyle = CutStyle.ALL,
                    modifier = Modifier.tooltip(
                        text = "Fills every fighter wing up to ${formatInt(stack)} in ${target.label}. Asks to confirm if adding to Player Cargo.",
                        width = 350f,
                        location = TooltipLocation.LEFT,
                        bgAlpha = 1f
                    )
                ) {
                    CargoActions.requestStockAllWings(
                        targetStack = CargoTabState.batchWingStack.peek(),
                        target = CargoTabState.target.peek(),
                        includeNonStandard = CargoTabState.showNonStdWings.peek()
                    )
                }
            }
        }
    }
}

private fun wingRoleLabel(role: WingRole?): String = when (role) {
    WingRole.INTERCEPTOR -> "Interceptor"
    WingRole.FIGHTER -> "Fighter"
    WingRole.ASSAULT -> "Assault"
    WingRole.BOMBER -> "Bomber"
    WingRole.SUPPORT -> "Support"
    null -> "Special"
}

private fun resolveSelectedWing(): FighterWingSpecAPI? {
    val all = CargoActions.getWings(CargoTabState.showNonStdWings.value)
    val id = CargoTabState.selectedWingId.value
    return all.firstOrNull { it.id == id } ?: all.firstOrNull()
}

// =============================================================================
// Mode 3D: Hullmods & Blueprints (AddHullmod, AllHullmods, AllBlueprints)
// =============================================================================

private fun UIPanelAPI.HullmodsAndBlueprintsMode(tabW: Float, bodyH: Float) {
    val rightW = 536f
    val leftW = tabW - rightW - DeckSpacing.PANE_GUTTER

    Row(Size.exact(tabW, bodyH), spacing = DeckSpacing.PANE_GUTTER) {
        // Left Pane: Hullmod Table (36px rows, fitWholeRows = true)
        Column(Size.exact(leftW, bodyH), spacing = DeckSpacing.TIGHT_GAP) {
            SearchBar(
                query = CargoTabState.hmSearch,
                placeholder = "Search hullmod name or ID...",
                trailing = {
                    Checkbox(
                        text = "Show Hidden",
                        bind = CargoTabState.showHiddenHm,
                        modifier = Modifier.tooltip(
                            text = "Show hidden and built-in hullmods normally unavailable in the refit screen.",
                            width = 300f,
                            location = TooltipLocation.BELOW,
                            bgAlpha = 1f
                        )
                    )
                }
            )

            Column(Size.fillMaxSize(), spacing = 5f) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val query = CargoTabState.hmSearch.value.trim().lowercase(Locale.ROOT)
                val statusFilter = CargoTabState.hmStatusFilter.value
                val showHidden = CargoTabState.showHiddenHm.value
                val selectedId = CargoTabState.selectedHmId.value

                val all = CargoActions.getHullmods(includeHidden = showHidden)
                val searchMatched = if (query.isEmpty()) {
                    all
                } else {
                    all.filter { h ->
                        (h.displayName?.lowercase(Locale.ROOT)?.contains(query) == true) ||
                            h.id.lowercase(Locale.ROOT).contains(query)
                    }
                }

                SingleChipRow(
                    chips = listOf(
                        FilterChip("all", "All", searchMatched.size),
                        FilterChip("known", "Known", searchMatched.count { CargoActions.isHullmodKnown(it) }),
                        FilterChip("locked", "Locked", searchMatched.count { !CargoActions.isHullmodKnown(it) })
                    ),
                    selectedId = statusFilter,
                    onSelect = { CargoTabState.hmStatusFilter.value = it }
                )

                val filtered = when (statusFilter) {
                    "known" -> searchMatched.filter { CargoActions.isHullmodKnown(it) }
                    "locked" -> searchMatched.filter { !CargoActions.isHullmodKnown(it) }
                    else -> searchMatched
                }
                val activeId = selectedId?.takeIf { id -> all.any { it.id == id } } ?: all.firstOrNull()?.id

                Box(Size.fillMaxSize()) {
                    if (filtered.isEmpty()) {
                        EmptyStateLine("No matching hullmods.")
                    } else {
                        Table(
                            items = filtered,
                            size = Size.fillMaxSize(),
                            rowKey = { it.id },
                            itemHeight = 36f,
                            fitWholeRows = true,
                            sort = CargoTabState.hmSort,
                            rowModifier = { h ->
                                val hmWidth = VanillaTooltips.hullmodTooltipWidth(h)
                                (if (h.id == activeId) Modifier.background(VanillaColors.dark) else Modifier)
                                    .deckVanillaTooltip(
                                        key = "cargoRow:hm:${h.id}",
                                        location = TooltipLocation.RIGHT,
                                        bgAlpha = 1f,
                                        fallbackWidth = hmWidth,
                                        fallbackTitle = h.displayName ?: h.id,
                                        useVanilla = VanillaTooltips.hasCargoStackTooltipFactory,
                                        createVanilla = { VanillaTooltips.createHullmodTooltip(h) }
                                    ) {
                                        populateHullmodTooltip(h, hmWidth)
                                    }
                            },
                            onRowClick = { h -> CargoTabState.selectedHmId.value = h.id }
                        ) {
                            column("Hullmod", weight = 1f, align = TextAlign.Left) { h ->
                                custom {
                                    val icon = safeSpritePath(h.spriteName)
                                    Row(
                                        size = Size.fillMaxWidth(height = 28f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        spacing = 6f,
                                        modifier = Modifier.align(Alignment.CenterLeft).padding(horizontal = 4f)
                                    ) {
                                        if (icon != null) {
                                            Image(icon, Size.exact(28f, 28f))
                                        }
                                        Text(
                                            text = h.displayName ?: h.id,
                                            size = Size.fillMaxWidth(weight = 1f),
                                            font = Font.INSIGNIA_15,
                                            color = VanillaColors.text,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }.sortBy { (it.displayName ?: it.id).lowercase(Locale.ROOT) }
                            column("Status", width = 82f, align = TextAlign.Center) { h ->
                                val known = CargoActions.isHullmodKnown(h)
                                cell(
                                    text = if (known) "Known" else "Locked",
                                    color = if (known) VanillaColors.positive else VanillaColors.gray
                                )
                            }.sortBy { if (CargoActions.isHullmodKnown(it)) 0 else 1 }
                            column("Cost", width = 74f, align = TextAlign.Right) { h ->
                                cell("${h.frigateCost}-${h.capitalCost}", color = VanillaColors.highlight)
                            }.sortBy(descendingFirst = true) { it.capitalCost }
                        }
                    }
                }
            }
        }

        // Right Pane: Selected Hullmod + Unlock All Hullmods + AllBlueprints
        Column(Size.exact(rightW, bodyH), spacing = 0f) {
            SectionHeading("Selected Hullmod")
            Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
            Column(Size.fillMaxWidth(), spacing = DeckSpacing.ROW_GAP) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val spec = resolveSelectedHullmod()
                val target = CargoTabState.target.value
                val lockedCount = CargoActions.countLockedHullmods()

                if (spec == null) {
                    EmptyStateLine("Select a hullmod from the list.")
                } else {
                    val icon = safeSpritePath(spec.spriteName)
                    val known = CargoActions.isHullmodKnown(spec)
                    val hmWidth = VanillaTooltips.hullmodTooltipWidth(spec)
                    Row(
                        size = Size.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        spacing = 8f,
                        modifier = Modifier.deckVanillaTooltip(
                            key = "cargoHdr:hm:${spec.id}",
                            location = TooltipLocation.LEFT,
                            bgAlpha = 1f,
                            fallbackWidth = hmWidth,
                            fallbackTitle = spec.displayName ?: spec.id,
                            useVanilla = VanillaTooltips.hasCargoStackTooltipFactory,
                            createVanilla = { VanillaTooltips.createHullmodTooltip(spec) }
                        ) {
                            populateHullmodTooltip(spec, hmWidth)
                        }
                    ) {
                        if (icon != null) {
                            Image(icon, Size.exact(32f, 32f))
                        }
                        Column(Size.fillMaxWidth(weight = 1f), spacing = 3f) {
                            Text(
                                text = spec.displayName ?: spec.id,
                                size = Size.fillMaxWidth(),
                                font = Font.INSIGNIA_15,
                                color = VanillaColors.base,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${spec.id}, ${if (known) "Known" else "Locked"}",
                                size = Size.fillMaxWidth(),
                                font = Font.INSIGNIA_15,
                                color = if (known) VanillaColors.positive else VanillaColors.gray,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(Size.fillMaxWidth(height = 20f), spacing = 5f) {
                        if (!known) {
                            Button(
                                text = "Learn Directly",
                                size = Size.exact(145f, 20f),
                                cutStyle = CutStyle.BL_TR,
                                modifier = Modifier.tooltip(
                                    text = "Learn ${spec.displayName ?: spec.id} immediately for the refit screen.",
                                    width = 320f,
                                    location = TooltipLocation.LEFT,
                                    bgAlpha = 1f
                                )
                            ) {
                                CargoActions.learnHullmod(spec.id)
                            }
                        } else {
                            Button(
                                text = "Unlearn",
                                size = Size.exact(145f, 20f),
                                cutStyle = CutStyle.BL_TR,
                                enabled = !spec.isAlwaysUnlocked,
                                modifier = Modifier.tooltip(
                                    text = if (spec.isAlwaysUnlocked) {
                                        "Built-in starting hullmods cannot be unlearned."
                                    } else {
                                        "Forget this hullmod so it no longer appears in the refit screen."
                                    },
                                    width = 320f,
                                    location = TooltipLocation.LEFT,
                                    bgAlpha = 1f
                                )
                            ) {
                                CargoActions.unlearnHullmod(spec.id)
                            }
                        }
                        Button(
                            text = "Add Modspec",
                            size = Size.exact(145f, 20f),
                            cutStyle = CutStyle.BL_TR,
                            modifier = Modifier.tooltip(
                                text = "Adds 1 hullmod item to ${target.label} (learnable from cargo).",
                                width = 320f,
                                location = TooltipLocation.LEFT,
                                bgAlpha = 1f
                            )
                        ) {
                            CargoActions.addHullmodModspec(spec.id, CargoTabState.target.peek())
                        }
                    }
                }

                Button(
                    text = "Unlock All $lockedCount Locked Hullmods",
                    size = Size.fillMaxWidth(height = 20f),
                    cutStyle = CutStyle.ALL,
                    enabled = lockedCount > 0,
                    modifier = Modifier.tooltip(
                        text = if (lockedCount > 0) {
                            "Learns every standard hullmod immediately for the refit screen. Permanently saved with your campaign."
                        } else {
                            "All standard hullmods are already known."
                        },
                        width = 350f,
                        location = TooltipLocation.LEFT,
                        bgAlpha = 1f
                    )
                ) {
                    CargoActions.unlockAllHullmods()
                }
            }

            Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))
            SectionHeading("Unlock Blueprints")
            Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
            Column(Size.fillMaxWidth(), spacing = DeckSpacing.ROW_GAP) {
                Row(Size.fillMaxWidth(height = 20f), spacing = 10f) {
                    Box(Size.exact(220f, 20f)) {
                        Checkbox(text = "Ships", bind = CargoTabState.bpShips)
                    }
                    Box(Size.exact(220f, 20f)) {
                        Checkbox(text = "Fighter Wings", bind = CargoTabState.bpWings)
                    }
                }
                Row(Size.fillMaxWidth(height = 20f), spacing = 10f) {
                    Box(Size.exact(220f, 20f)) {
                        Checkbox(text = "Weapons", bind = CargoTabState.bpWeapons)
                    }
                    Box(Size.exact(220f, 20f)) {
                        Checkbox(text = "Industries", bind = CargoTabState.bpIndustries)
                    }
                }
                Checkbox(
                    text = "Standard Blueprints Only",
                    bind = CargoTabState.bpLearnableOnly,
                    modifier = Modifier.tooltip(
                        text = "Unlocks only blueprints normally obtainable in a campaign. Uncheck to include hidden, boss, and special designs.",
                        width = 350f,
                        location = TooltipLocation.LEFT,
                        bgAlpha = 1f
                    )
                )

                // Shared FactionSelectorRow (uses PendingFactionPicker Dialog)
                Box(Size.fillMaxWidth()) {
                    val selectedFactionId = CargoTabState.bpFactionId.value
                    FactionSelectorRow(
                        label = "Faction",
                        selectedFactionId = selectedFactionId,
                        allowAllOption = true,
                        includeHidden = true,
                        dialogTitle = "Filter Blueprints by Faction",
                        onSelect = { CargoTabState.bpFactionId.value = it }
                    )
                }

                // Live Preview & Unlock Button
                Column(Size.fillMaxWidth(), spacing = DeckSpacing.ROW_GAP) {
                    @Suppress("UNUSED_VARIABLE")
                    val rev = CommandDeckState.revision.value
                    val preview = CargoActions.previewBlueprints(
                        includeShips = CargoTabState.bpShips.value,
                        includeWings = CargoTabState.bpWings.value,
                        includeWeapons = CargoTabState.bpWeapons.value,
                        includeIndustries = CargoTabState.bpIndustries.value,
                        learnableOnly = CargoTabState.bpLearnableOnly.value,
                        factionId = CargoTabState.bpFactionId.value
                    )
                    if (preview.total == 0) {
                        Text(
                            text = "No new blueprints match the current filter.",
                            size = Size.fillMaxWidth(),
                            font = Font.INSIGNIA_15,
                            color = VanillaColors.gray
                        )
                    } else {
                        Column(Size.fillMaxWidth(), spacing = 2f) {
                            Text(
                                text = "Will unlock ${preview.total} new blueprints",
                                size = Size.fillMaxWidth(),
                                font = Font.INSIGNIA_15,
                                color = VanillaColors.text,
                                highlightedText = listOf("${preview.total} new blueprints" to VanillaColors.highlight)
                            )
                            Text(
                                text = "${preview.ships} ships, ${preview.wings} wings, ${preview.weapons} weapons, ${preview.industries} industries",
                                size = Size.fillMaxWidth(),
                                font = Font.INSIGNIA_15,
                                color = VanillaColors.gray,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Button(
                        text = "Unlock Selected Blueprints",
                        size = Size.fillMaxWidth(height = 20f),
                        cutStyle = CutStyle.ALL,
                        enabled = preview.total > 0,
                        modifier = Modifier.tooltip(
                            text = if (preview.total > 0) {
                                "Permanently unlocks all matching blueprints for custom production in this campaign."
                            } else {
                                "No matching locked blueprints."
                            },
                            width = 350f,
                            location = TooltipLocation.LEFT,
                            bgAlpha = 1f
                        )
                    ) {
                        CargoActions.unlockBlueprints(
                            includeShips = CargoTabState.bpShips.peek(),
                            includeWings = CargoTabState.bpWings.peek(),
                            includeWeapons = CargoTabState.bpWeapons.peek(),
                            includeIndustries = CargoTabState.bpIndustries.peek(),
                            learnableOnly = CargoTabState.bpLearnableOnly.peek(),
                            factionId = CargoTabState.bpFactionId.peek()
                        )
                    }
                }
            }
        }
    }
}

private fun resolveSelectedHullmod(): HullModSpecAPI? {
    val all = CargoActions.getHullmods(CargoTabState.showHiddenHm.value)
    val id = CargoTabState.selectedHmId.value
    return all.firstOrNull { it.id == id } ?: all.firstOrNull()
}

// =============================================================================
// Mode 3E: Specials & Storage (AddSpecial, Storage)
// =============================================================================

private fun UIPanelAPI.SpecialsAndStorageMode(tabW: Float, bodyH: Float) {
    val rightW = 536f
    val leftW = tabW - rightW - DeckSpacing.PANE_GUTTER

    Row(Size.exact(tabW, bodyH), spacing = DeckSpacing.PANE_GUTTER) {
        // Left Pane: Special Items Table (36px rows, fitWholeRows = true)
        Column(Size.exact(leftW, bodyH), spacing = DeckSpacing.TIGHT_GAP) {
            SearchBar(
                query = CargoTabState.specialSearch,
                placeholder = "Search special item name or ID..."
            )

            Column(Size.fillMaxSize(), spacing = 5f) {
                val query = CargoTabState.specialSearch.value.trim().lowercase(Locale.ROOT)
                val catF = CargoTabState.specialCategory.value
                val selectedId = CargoTabState.selectedSpecialId.value

                val all = CargoActions.getSpecialItems()
                val searchMatched = if (query.isEmpty()) {
                    all
                } else {
                    all.filter { s ->
                        (s.name?.lowercase(Locale.ROOT)?.contains(query) == true) ||
                            s.id.lowercase(Locale.ROOT).contains(query)
                    }
                }

                SingleChipRow(
                    chips = listOf(
                        FilterChip("all", "All", searchMatched.size),
                        FilterChip("colony", "Colony", searchMatched.count { CargoActions.specialCategoryId(it) == "colony" }),
                        FilterChip("packages", "Packages", searchMatched.count { CargoActions.specialCategoryId(it) == "packages" }),
                        FilterChip("blueprints", "Blueprints", searchMatched.count { CargoActions.specialCategoryId(it) == "blueprints" }),
                        FilterChip("mission", "Mission", searchMatched.count { CargoActions.specialCategoryId(it) == "mission" }),
                        FilterChip("modded", "Modded", searchMatched.count { CargoActions.specialCategoryId(it) == "modded" })
                    ),
                    selectedId = catF,
                    onSelect = { CargoTabState.specialCategory.value = it }
                )

                val filtered = if (catF == "all") {
                    searchMatched
                } else {
                    searchMatched.filter { CargoActions.specialCategoryId(it) == catF }
                }
                val activeId = selectedId?.takeIf { id -> all.any { it.id == id } } ?: all.firstOrNull()?.id

                Box(Size.fillMaxSize()) {
                    if (filtered.isEmpty()) {
                        EmptyStateLine("No matching special items.")
                    } else {
                        Table(
                            items = filtered,
                            size = Size.fillMaxSize(),
                            rowKey = { it.id },
                            itemHeight = 36f,
                            fitWholeRows = true,
                            sort = CargoTabState.specialSort,
                            rowModifier = { s ->
                                (if (s.id == activeId) Modifier.background(VanillaColors.dark) else Modifier)
                                    .deckVanillaTooltip(
                                        key = "cargoRow:sp:${s.id}",
                                        location = TooltipLocation.RIGHT,
                                        bgAlpha = 1f,
                                        fallbackWidth = 450f,
                                        fallbackTitle = s.name ?: s.id,
                                        useVanilla = VanillaTooltips.hasCargoStackTooltipFactory && !VanillaTooltips.requiresSpecialData(s.id),
                                        createVanilla = { VanillaTooltips.createSpecialItemTooltip(s, null) }
                                    ) {
                                        populateSpecialItemTooltip(s, null, 450f)
                                    }
                            },
                            onRowClick = { s ->
                                if (CargoTabState.selectedSpecialId.peek() != s.id) {
                                    CargoTabState.selectedSpecialId.value = s.id
                                    CargoTabState.selectedSpecialDataId.value = null
                                    CargoTabState.specialDataSearch.value = ""
                                    CargoTabState.specialCustomData.value = ""
                                }
                            }
                        ) {
                            column("Special Item", weight = 1f, align = TextAlign.Left) { s ->
                                custom {
                                    val icon = safeSpritePath(s.iconName)
                                    Row(
                                        size = Size.fillMaxWidth(height = 28f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        spacing = 6f,
                                        modifier = Modifier.align(Alignment.CenterLeft).padding(horizontal = 4f)
                                    ) {
                                        if (icon != null) {
                                            Image(icon, Size.exact(28f, 28f))
                                        }
                                        Text(
                                            text = s.name ?: s.id,
                                            size = Size.fillMaxWidth(weight = 1f),
                                            font = Font.INSIGNIA_15,
                                            color = VanillaColors.text,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }.sortBy { (it.name ?: it.id).lowercase(Locale.ROOT) }
                            column("Category", width = 106f, align = TextAlign.Left) { s ->
                                cell(CargoActions.specialCategoryLabel(CargoActions.specialCategoryId(s)), color = VanillaColors.gray)
                            }.sortBy { CargoActions.specialCategoryId(it) }
                            column("Data?", width = 74f, align = TextAlign.Center) { s ->
                                val req = CargoActions.requiresTypedData(s.id)
                                cell(if (req) "Req" else "No", color = if (req) VanillaColors.highlight else VanillaColors.gray)
                            }.sortBy { if (CargoActions.requiresTypedData(it.id)) 0 else 1 }
                        }
                    }
                }
            }
        }

        // Right Pane: Special Item Spawn Card (Top) + Remote Storage Manager (Bottom)
        Column(Size.exact(rightW, bodyH), spacing = 0f) {
            SectionHeading("Spawn Special Item")
            Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

            // Special Item Selection & Conditional Data Controls
            Column(Size.fillMaxWidth(), spacing = DeckSpacing.ROW_GAP) {
                val spec = resolveSelectedSpecial()
                if (spec == null) {
                    EmptyStateLine("Select a special item from the list.")
                } else {
                    val icon = safeSpritePath(spec.iconName)
                    val requiresData = CargoActions.requiresTypedData(spec.id)
                    val category = CargoActions.specialCategoryId(spec)

                    val submitSpecial: () -> Unit = {
                        val dataArg = when {
                            requiresData -> CargoTabState.selectedSpecialDataId.peek()
                            category == "modded" -> CargoTabState.specialCustomData.peek().trim().ifEmpty { null }
                            else -> null
                        }
                        CargoActions.addSpecialItem(
                            specialId = spec.id,
                            data = dataArg,
                            quantity = CargoTabState.specialQty.peek(),
                            target = CargoTabState.target.peek()
                        )
                    }

                    Row(Size.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, spacing = 8f) {
                        Box(Size.fillMaxWidth(weight = 1f)) {
                            val activeData = when {
                                requiresData -> CargoTabState.selectedSpecialDataId.value
                                    ?.takeIf { CargoActions.isValidTypedData(spec.id, it) }
                                category == "modded" -> CargoTabState.specialCustomData.value.trim().ifEmpty { null }
                                else -> null
                            }
                            val canVanilla = VanillaTooltips.hasCargoStackTooltipFactory &&
                                (!VanillaTooltips.requiresSpecialData(spec.id) || !activeData.isNullOrBlank())
                            Row(
                                size = Size.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                spacing = 8f,
                                modifier = Modifier.deckVanillaTooltip(
                                    key = "cargoHdr:sp:${spec.id}:$activeData",
                                    location = TooltipLocation.LEFT,
                                    bgAlpha = 1f,
                                    fallbackWidth = 450f,
                                    fallbackTitle = spec.name ?: spec.id,
                                    useVanilla = canVanilla,
                                    createVanilla = { VanillaTooltips.createSpecialItemTooltip(spec, activeData) }
                                ) {
                                    populateSpecialItemTooltip(spec, activeData, 450f)
                                }
                            ) {
                                if (icon != null) {
                                    Image(icon, Size.exact(32f, 32f))
                                }
                                Column(Size.fillMaxWidth(weight = 1f), spacing = 3f) {
                                    Text(
                                        text = spec.name ?: spec.id,
                                        size = Size.fillMaxWidth(),
                                        font = Font.INSIGNIA_15,
                                        color = VanillaColors.base,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "ID: ${spec.id}",
                                        size = Size.fillMaxWidth(),
                                        font = Font.INSIGNIA_15,
                                        color = VanillaColors.gray,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Text("Qty:", font = Font.INSIGNIA_15, color = VanillaColors.gray)
                        Box(Size.wrapContent()) {
                            NumberField(
                                value = CargoTabState.specialQty.value,
                                draft = CargoTabState.specialQtyDraft,
                                min = 1,
                                max = 50,
                                step = 1,
                                bigStep = 5,
                                hugeStep = 10,
                                fieldWidth = 52f,
                                placeholder = "Special Qty",
                                onCommit = { CargoTabState.specialQty.value = it }
                            )
                        }
                    }

                    if (requiresData) {
                        val kindLabel = CargoActions.typedDataKindLabel(spec.id)
                        SearchBar(
                            query = CargoTabState.specialDataSearch,
                            placeholder = "Search target $kindLabel...",
                            registerForCtrlF = false
                        )

                        // Isolated data list scope (4 whole 24px rows with fitWholeRows = true)
                        Box(Size.exact(rightW, 104f)) {
                            val dQuery = CargoTabState.specialDataSearch.value.trim().lowercase(Locale.ROOT)
                            val selectedData = CargoTabState.selectedSpecialDataId.value
                            val options = CargoActions.getTypedDataOptions(spec.id)
                            val matched = if (dQuery.isEmpty()) {
                                options
                            } else {
                                options.filter { opt ->
                                    opt.name.lowercase(Locale.ROOT).contains(dQuery) ||
                                        opt.id.lowercase(Locale.ROOT).contains(dQuery)
                                }
                            }
                            if (matched.isEmpty()) {
                                EmptyStateLine("No matching $kindLabel targets.")
                            } else {
                                LazyColumn(
                                    items = matched,
                                    size = Size.fillMaxSize(),
                                    itemHeight = 25f,
                                    spacing = 1f,
                                    fitWholeRows = true,
                                    key = { it.id }
                                ) { opt ->
                                    val active = opt.id == selectedData
                                    Box(Size.fillMaxWidth(height = 25f)) {
                                        Row(
                                            size = Size.fillMaxWidth(height = 24f),
                                            verticalAlignment = Alignment.CenterVertically,
                                            spacing = 6f,
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .background(if (active) VanillaColors.dark else VanillaColors.panel)
                                                .border(VanillaColors.dark, 1f)
                                                .hoverBackground()
                                                .hoverBorder()
                                                .padding(horizontal = 6f, vertical = 2f)
                                                .clickable { CargoTabState.selectedSpecialDataId.value = opt.id }
                                        ) {
                                            Text(
                                                text = opt.name,
                                                size = Size.fillMaxWidth(weight = 1f),
                                                font = Font.INSIGNIA_15,
                                                color = if (active) VanillaColors.bright else VanillaColors.text,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = opt.id,
                                                size = Size.exact(160f, 18f),
                                                font = Font.INSIGNIA_15,
                                                color = VanillaColors.gray,
                                                textAlign = TextAlign.Right,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else if (category == "modded") {
                        TextField(
                            bind = CargoTabState.specialCustomData,
                            size = Size.fillMaxWidth(height = 20f),
                            contentPadding = PaddingValues.symmetric(horizontal = 4f, vertical = 0f),
                            placeholder = "Optional custom data (blank = null)",
                            onSubmit = { submitSpecial() }
                        )
                    }

                    // Guarded Add Special Item Row (no 20px chasm above Remote Storage)
                    Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = 10f) {
                        val selectedData = CargoTabState.selectedSpecialDataId.value
                        val dataValid = !requiresData || CargoActions.isValidTypedData(spec.id, selectedData)
                        val reason = if (!dataValid) {
                            "Select a target ${CargoActions.typedDataKindLabel(spec.id).lowercase(Locale.ROOT)} above first"
                        } else {
                            null
                        }
                        GuardedButton(
                            text = "Add Special Item",
                            reason = reason,
                            size = Size.exact(160f, 20f),
                            cutStyle = CutStyle.ALL,
                            tooltip = reason ?: "Adds selected special item into ${CargoTabState.target.value.label}.",
                            tooltipLocation = TooltipLocation.LEFT,
                            reserveReasonLine = false
                        ) {
                            submitSpecial()
                        }
                        if (reason != null) {
                            Text(
                                text = reason,
                                size = Size.fillMaxWidth(weight = 1f),
                                font = Font.INSIGNIA_15,
                                color = VanillaColors.negative,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))
            SectionHeading("Remote Storage")
            Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

            // Remote Storage Manager (isolated revision scope)
            Column(Size.fillMaxWidth(), spacing = DeckSpacing.ROW_GAP) {
                @Suppress("UNUSED_VARIABLE")
                val rev = CommandDeckState.revision.value
                val summary = StorageActions.getStorageSummary()
                val syncHome = StorageActions.isSyncWithHome()

                Text(
                    text = "Station: ${summary.stationName} (${summary.systemName})",
                    size = Size.fillMaxWidth(),
                    font = Font.INSIGNIA_15,
                    color = VanillaColors.base,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Stored Cargo: ${summary.stackCount} stacks, Stored Ships: ${summary.shipCount}",
                    size = Size.fillMaxWidth(),
                    font = Font.INSIGNIA_15,
                    color = VanillaColors.text,
                    highlightedText = listOf(
                        "${summary.stackCount} stacks" to VanillaColors.highlight,
                        "${summary.shipCount}" to VanillaColors.highlight
                    )
                )

                Button(
                    text = "Change Station...",
                    size = Size.exact(150f, 20f),
                    cutStyle = CutStyle.ALL,
                    modifier = Modifier.tooltip(
                        text = "Switch storage to any station with storage access or back to the built-in vault, with optional cargo and ship transfer.",
                        width = 350f,
                        location = TooltipLocation.LEFT,
                        bgAlpha = 1f
                    )
                ) {
                    CargoTabState.storagePickerSearch.value = ""
                    CargoTabState.showStoragePicker.value = true
                }

                Checkbox(
                    text = "Sync Storage with Home",
                    checked = syncHome,
                    modifier = Modifier.tooltip(
                        text = "Uses your Home station's storage automatically whenever Home has storage access. Saved with your campaign.",
                        width = 350f,
                        location = TooltipLocation.LEFT,
                        bgAlpha = 1f
                    )
                ) { next ->
                    StorageActions.setSyncWithHome(next)
                }

                Row(Size.fillMaxWidth(height = 20f), spacing = 5f) {
                    val canClearCargo = !summary.isFallbackPlayer && summary.stackCount > 0
                    Button(
                        text = "Clear Cargo",
                        size = Size.exact(120f, 20f),
                        cutStyle = CutStyle.BL_TR,
                        enabled = canClearCargo,
                        modifier = Modifier.tooltip(
                            text = if (canClearCargo) {
                                "Permanently deletes all ${summary.stackCount} cargo stacks stored at ${summary.stationName} after confirmation."
                            } else {
                                "No stored cargo to clear."
                            },
                            width = 350f,
                            location = TooltipLocation.LEFT,
                            bgAlpha = 1f
                        )
                    ) {
                        CommandDeckFeedback.confirm(
                            message = "Clear ${summary.stackCount} cargo stacks in ${summary.stationName}?",
                            highlightTerms = listOf(
                                "${summary.stackCount} cargo stacks" to VanillaColors.highlight,
                                summary.stationName to VanillaColors.highlight
                            ),
                            consequence = "Permanently deletes all commodities, weapons, wings, and special items in Storage.",
                            confirmLabel = "Clear"
                        ) {
                            StorageActions.clearStoredCargo()
                        }
                    }

                    val canClearShips = !summary.isFallbackPlayer && summary.shipCount > 0
                    Button(
                        text = "Clear Ships",
                        size = Size.exact(120f, 20f),
                        cutStyle = CutStyle.BL_TR,
                        enabled = canClearShips,
                        modifier = Modifier.tooltip(
                            text = if (canClearShips) {
                                "Permanently deletes all ${summary.shipCount} stored ships at ${summary.stationName} after confirmation."
                            } else {
                                "No stored ships to clear."
                            },
                            width = 350f,
                            location = TooltipLocation.LEFT,
                            bgAlpha = 1f
                        )
                    ) {
                        CommandDeckFeedback.confirm(
                            message = "Clear ${summary.shipCount} stored ships in ${summary.stationName}?",
                            highlightTerms = listOf(
                                "${summary.shipCount} stored ships" to VanillaColors.highlight,
                                summary.stationName to VanillaColors.highlight
                            ),
                            consequence = "Permanently removes every mothballed ship in Storage.",
                            confirmLabel = "Clear"
                        ) {
                            StorageActions.clearStoredShips()
                        }
                    }
                }
            }
        }
    }
}

private fun resolveSelectedSpecial(): SpecialItemSpecAPI? {
    val all = CargoActions.getSpecialItems()
    val id = CargoTabState.selectedSpecialId.value
    return all.firstOrNull { it.id == id } ?: all.firstOrNull()
}

private fun UIPanelAPI.StorageStationPickerDialogContent(onDismiss: () -> Unit) {
    Column(Size.fillMaxSize(), spacing = 0f) {
        SectionHeading("Select Remote Storage Station")
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        Row(Size.fillMaxWidth(height = 22f), verticalAlignment = Alignment.CenterVertically, spacing = 5f) {
            Checkbox(
                text = "Migrate cargo & ships",
                bind = CargoTabState.migrateOnChange,
                modifier = Modifier.tooltip(
                    text = "Transfer all stored cargo and mothballed ships to the newly selected storage location.",
                    width = 320f,
                    location = TooltipLocation.BELOW,
                    bgAlpha = 1f
                )
            )
            FlexSpacer()
            val usingVault = StorageActions.isUsingDedicatedVault()
            Button(
                text = "Use Dedicated Vault",
                size = Size.exact(154f, 20f),
                cutStyle = CutStyle.BL_TR,
                enabled = !usingVault,
                modifier = Modifier.tooltip(
                    text = if (usingVault) {
                        "Already using Command Deck's isolated empty storage vault."
                    } else {
                        "Switch back to Command Deck's isolated storage vault (separate from sector stations)."
                    },
                    width = 340f,
                    location = TooltipLocation.BELOW,
                    bgAlpha = 1f
                )
            ) {
                StorageActions.useDedicatedVault(migrateContents = CargoTabState.migrateOnChange.peek())
                onDismiss()
            }
            val docked = StorageActions.getDockedStorageMarket()
            Button(
                text = "Use Docked Market",
                size = Size.exact(154f, 20f),
                cutStyle = CutStyle.BL_TR,
                enabled = docked != null,
                modifier = Modifier.tooltip(
                    text = if (docked != null) {
                        "Use your currently docked station (${docked.name}) as your remote storage."
                    } else {
                        "Not currently docked at a market with Storage."
                    },
                    width = 320f,
                    location = TooltipLocation.BELOW,
                    bgAlpha = 1f
                )
            ) {
                if (docked != null) {
                    StorageActions.setStorageStation(docked, migrateContents = CargoTabState.migrateOnChange.peek())
                    onDismiss()
                }
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        SearchBar(
            query = CargoTabState.storagePickerSearch,
            placeholder = "Search station, system, or faction...",
            registerForCtrlF = false
        )

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        Box(Size.fillMaxSize()) {
            val query = CargoTabState.storagePickerSearch.value.trim().lowercase(Locale.ROOT)
            val currentMarketId = StorageActions.getStorageSummary().market?.id
            val dockedMarketId = StorageActions.getDockedStorageMarket()?.id
            val markets = StorageActions.getAvailableStorageMarkets().filter { m ->
                query.isEmpty() ||
                    (m.name?.lowercase(Locale.ROOT)?.contains(query) == true) ||
                    (m.containingLocation?.name?.lowercase(Locale.ROOT)?.contains(query) == true) ||
                    (m.faction?.displayName?.lowercase(Locale.ROOT)?.contains(query) == true) ||
                    formatFactionName(m.faction).lowercase(Locale.ROOT).contains(query)
            }

            if (markets.isEmpty()) {
                EmptyStateLine("No stations with a Storage submarket found.")
            } else {
                LazyColumn(
                    items = markets,
                    size = Size.fillMaxSize(),
                    itemHeight = 49f,
                    spacing = 3f,
                    fitWholeRows = true,
                    key = { it.id }
                ) { market ->
                    StorageStationRow(
                        market = market,
                        isCurrent = market.id == currentMarketId,
                        isDocked = market.id == dockedMarketId,
                        onSelect = {
                            StorageActions.setStorageStation(market, migrateContents = CargoTabState.migrateOnChange.peek())
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}

private fun UIPanelAPI.StorageStationRow(
    market: MarketAPI,
    isCurrent: Boolean,
    isDocked: Boolean,
    onSelect: () -> Unit
) {
    val faction = market.faction
    val crest = safeSpritePath(faction?.crest)
    val systemName = market.containingLocation?.name ?: "Unknown"
    val suffix = buildList {
        if (isCurrent) add("[Active]")
        if (isDocked) add("[Docked]")
    }.joinToString(" ")

    Box(Size.fillMaxWidth(height = 49f)) {
        Row(
            size = Size.fillMaxWidth(height = 48f),
            verticalAlignment = Alignment.CenterVertically,
            spacing = 8f,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .background(if (isCurrent) VanillaColors.dark else VanillaColors.panel)
                .border(VanillaColors.dark, 1f)
                .hoverBackground()
                .hoverBorder()
                .padding(horizontal = 10f, vertical = 5f)
                .clickable { onSelect() }
        ) {
            if (crest != null) {
                Image(crest, Size.exact(24f, 24f))
            }
            Column(Size.fillMaxWidth(weight = 1f), spacing = 2f) {
                Row(Size.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, spacing = 6f) {
                    Text(
                        text = market.name ?: market.id,
                        size = Size.fillMaxWidth(weight = 1f),
                        font = Font.INSIGNIA_15,
                        color = faction?.baseUIColor ?: VanillaColors.base,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (suffix.isNotEmpty()) {
                        Text(
                            text = suffix,
                            font = Font.INSIGNIA_15,
                            color = VanillaColors.highlight
                        )
                    }
                }
                val factionLabel = if (faction == null) "Neutral" else formatFactionName(faction)
                Text(
                    text = "$systemName, $factionLabel",
                    size = Size.fillMaxWidth(),
                    font = Font.INSIGNIA_15,
                    color = VanillaColors.gray,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
