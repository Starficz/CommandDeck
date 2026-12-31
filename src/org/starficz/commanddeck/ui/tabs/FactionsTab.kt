package org.starficz.commanddeck.ui.tabs

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.FactionAPI
import com.fs.starfarer.api.campaign.RepLevel
import com.fs.starfarer.api.ui.CutStyle
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation
import com.fs.starfarer.api.ui.UIPanelAPI
import com.fs.starfarer.api.util.Misc
import org.starficz.commanddeck.actions.FactionActions
import org.starficz.commanddeck.actions.FactionTechCategory
import org.starficz.commanddeck.actions.FactionTechEntry
import org.starficz.commanddeck.state.CommandDeckFeedback
import org.starficz.commanddeck.state.CommandDeckHooks
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.ui.CommandDeckAudio
import org.starficz.commanddeck.ui.DeckSpacing
import org.starficz.commanddeck.ui.EmptyStateLine
import org.starficz.commanddeck.ui.FactionSelectorRow
import org.starficz.commanddeck.ui.NumberField
import org.starficz.commanddeck.ui.SearchBar
import org.starficz.commanddeck.ui.VanillaTooltips
import org.starficz.commanddeck.ui.deckVanillaTooltip
import org.starficz.commanddeck.ui.formatFactionName
import org.starficz.commanddeck.ui.populateFactionTooltip
import org.starficz.commanddeck.ui.populateHullmodTooltip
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
import org.starficz.starui.components.Divider
import org.starficz.starui.components.Image
import org.starficz.starui.components.LazyColumn
import org.starficz.starui.components.RelationshipBar
import org.starficz.starui.components.Row
import org.starficz.starui.components.SectionHeading
import org.starficz.starui.components.Slider
import org.starficz.starui.components.Spacer
import org.starficz.starui.components.Text
import org.starficz.starui.components.key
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
import org.starficz.starui.vanilla.ButtonFont
import org.starficz.starui.vanilla.Font
import org.starficz.starui.vanilla.VanillaColors
import org.starficz.starui.vanilla.withAlpha
import java.util.Locale
import kotlin.math.roundToInt

private object FactionsTabState {
    val selectedFactionId: UIState<String?> = UIState(null)
    val referenceFactionId: UIState<String?> = UIState(null)
    val factionSearch: UIState<String> = UIState("")
    val showHidden: UIState<Boolean> = UIState(false)
    val relationSlider: UIState<Float> = UIState(0f)
    val relationDraft: UIState<String> = UIState("0")
    val techTabIndex: UIState<Int> = UIState(0)

    init {
        CommandDeckHooks.registerResetCallback { reset() }
    }

    /**
     * Programmatically mirrors game standing into the slider's UIState.
     * Safe with zero suppression flags because Slider.onValueChange fires only on user drag.
     */
    fun syncSlider(faction: FactionAPI?, ref: FactionAPI?) {
        val rep = if (faction != null && ref != null && faction.id != ref.id) {
            faction.getRepInt(ref.id).toFloat()
        } else {
            0f
        }
        if (relationSlider.peek() != rep) {
            relationSlider.value = rep
        }
    }

    fun resolveSelectedFaction(factions: List<FactionAPI>, ref: FactionAPI?): FactionAPI? {
        val currentId = selectedFactionId.peek()
        if (currentId != null) {
            val found = factions.firstOrNull { it.id == currentId }
                ?: Global.getSector()?.getFaction(currentId)
            if (found != null) return found
        }
        return factions.firstOrNull { ref == null || it.id != ref.id } ?: factions.firstOrNull()
    }

    /**
     * Called once on non-reading tab entry so initial slider position matches the selected faction
     * without ever writing `relationSlider` inside a reactive builder that reads it.
     */
    fun ensureInitialized() {
        val ref = FactionActions.resolveReferenceFaction(referenceFactionId.peek())
        val factions = FactionActions.getListedFactions(showHidden.peek(), selectedFactionId.peek())
        val selected = resolveSelectedFaction(factions, ref)
        if (selected != null && selectedFactionId.peek() == null) {
            selectedFactionId.value = selected.id
        }
        syncSlider(selected, ref)
    }

    fun reset() {
        selectedFactionId.value = null
        referenceFactionId.value = null
        factionSearch.value = ""
        showHidden.value = false
        relationSlider.value = 0f
        relationDraft.value = "0"
        techTabIndex.value = 0
    }
}

fun UIPanelAPI.FactionsTab(tabW: Float, tabH: Float) {
    FactionsTabState.ensureInitialized()

    val rightW = 590f
    val leftW = tabW - rightW - DeckSpacing.PANE_GUTTER

    Row(Size.exact(tabW, tabH), spacing = DeckSpacing.PANE_GUTTER) {
        FactionsLeftPane(leftW, tabH)
        FactionsRightPane(rightW, tabH)
    }
}

private fun UIPanelAPI.FactionsLeftPane(leftW: Float, tabH: Float) {
    Column(Size.exact(leftW, tabH), spacing = 0f) {
        // 1. Reference Faction Bar (supports arbitrary faction-to-faction editing)
        Box(Size.fillMaxWidth(height = 22f)) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val defaultRef = FactionActions.getDefaultReferenceFaction()
            val ref = FactionActions.resolveReferenceFaction(FactionsTabState.referenceFactionId.value)
            val isDefault = ref == null || defaultRef == null || ref.id == defaultRef.id

            Row(
                size = Size.fillMaxWidth(height = 22f),
                verticalAlignment = Alignment.CenterVertically,
                spacing = 5f
            ) {
                Box(Size.fillMaxWidth(weight = 1f)) {
                    FactionSelectorRow(
                        label = "Towards",
                        selectedFactionId = ref?.id,
                        allowAllOption = false,
                        includeHidden = FactionsTabState.showHidden.value,
                        dialogTitle = "Select Reference Faction",
                        buttonText = "Change...",
                        buttonWidth = 86f
                    ) { pickedId ->
                        FactionsTabState.referenceFactionId.value = pickedId
                        val newRef = FactionActions.resolveReferenceFaction(pickedId)
                        val selected = FactionsTabState.selectedFactionId.peek()
                            ?.let { Global.getSector()?.getFaction(it) }
                        FactionsTabState.syncSlider(selected, newRef)
                    }
                }
                Button(
                    text = "Player",
                    size = Size.exact(68f, 20f),
                    cutStyle = CutStyle.ALL,
                    enabled = !isDefault,
                    modifier = Modifier.tooltip(
                        text = "Show faction relations towards your own fleet again.",
                        width = 300f,
                        location = TooltipLocation.BELOW,
                        bgAlpha = 1f
                    )
                ) {
                    FactionsTabState.referenceFactionId.value = null
                    val newRef = FactionActions.getDefaultReferenceFaction()
                    val selected = FactionsTabState.selectedFactionId.peek()
                        ?.let { Global.getSector()?.getFaction(it) }
                    FactionsTabState.syncSlider(selected, newRef)
                }
            }
        }
        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // 2. Search + Show Hidden (isolated from revision so SearchBar never loses focus)
        SearchBar(
            query = FactionsTabState.factionSearch,
            placeholder = "Search faction name or ID...",
            trailing = {
                Checkbox(
                    text = "Hidden",
                    bind = FactionsTabState.showHidden
                )
            }
        )
        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // 3. Batch Bar (SetRelation all, AdjustRelation all) - whole-pixel equal FillMax across leftW
        Box(Size.fillMaxWidth(height = 20f)) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val ref = FactionActions.resolveReferenceFaction(FactionsTabState.referenceFactionId.value)
            val includeHidden = FactionsTabState.showHidden.value
            val refLabel = formatFactionName(ref)
            val scopeNote = if (includeHidden) {
                "Includes hidden factions."
            } else {
                "Visible factions only (check Hidden to include hidden factions)."
            }

            Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = 3f) {
                BatchOverwriteButton("All -100", -100, "Vengeful", ref, includeHidden)
                Button(
                    text = "All -10",
                    size = Size.fillMaxSize(weight = 1f),
                    cutStyle = CutStyle.BL_TR,
                    enabled = ref != null,
                    modifier = Modifier.tooltip(
                        text = if (ref != null) {
                            "Lower standing of all factions by 10 towards $refLabel. $scopeNote"
                        } else {
                            "Select a reference faction first."
                        },
                        width = 350f,
                        location = TooltipLocation.BELOW,
                        bgAlpha = 1f
                    )
                ) {
                    if (ref != null) {
                        FactionActions.adjustAllRelations(ref, -10, includeHidden)
                        syncSelectedSliderAfterMutation(ref)
                    }
                }
                BatchOverwriteButton("All Neutral", 0, "Neutral", ref, includeHidden)
                Button(
                    text = "All +10",
                    size = Size.fillMaxSize(weight = 1f),
                    cutStyle = CutStyle.BL_TR,
                    enabled = ref != null,
                    modifier = Modifier.tooltip(
                        text = if (ref != null) {
                            "Raise standing of all factions by 10 towards $refLabel. $scopeNote"
                        } else {
                            "Select a reference faction first."
                        },
                        width = 350f,
                        location = TooltipLocation.BELOW,
                        bgAlpha = 1f
                    )
                ) {
                    if (ref != null) {
                        FactionActions.adjustAllRelations(ref, 10, includeHidden)
                        syncSelectedSliderAfterMutation(ref)
                    }
                }
                BatchOverwriteButton("All +100", 100, "Cooperative", ref, includeHidden)
            }
        }
        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // 4. Virtualized Faction Cards (62f matching border-box height + fitWholeRows = true)
        Box(Size.fillMaxSize(weight = 1f)) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val query = FactionsTabState.factionSearch.value.trim().lowercase(Locale.ROOT)
            val showHidden = FactionsTabState.showHidden.value
            val ref = FactionActions.resolveReferenceFaction(FactionsTabState.referenceFactionId.value)
            val selectedId = FactionsTabState.selectedFactionId.value

            val allListed = FactionActions.getListedFactions(showHidden, selectedId)
            val resolvedSelected = FactionsTabState.resolveSelectedFaction(allListed, ref)
            val filtered = allListed.filter { f ->
                query.isEmpty() ||
                    formatFactionName(f).lowercase(Locale.ROOT).contains(query) ||
                    f.displayName.lowercase(Locale.ROOT).contains(query) ||
                    f.id.lowercase(Locale.ROOT).contains(query)
            }

            if (filtered.isEmpty()) {
                EmptyStateLine("No matching factions.")
            } else {
                LazyColumn(
                    items = filtered,
                    size = Size.fillMaxSize(),
                    itemHeight = 63f,
                    key = { it.id },
                    spacing = 3f,
                    fitWholeRows = true
                ) { faction ->
                    val isSelected = resolvedSelected != null && faction.id == resolvedSelected.id
                    val isSameAsRef = ref != null && faction.id == ref.id
                    val relFloat = if (ref != null && !isSameAsRef) faction.getRelationship(ref.id) else 0f
                    val crestPath = safeSpritePath(faction.crest)

                    Row(
                        size = Size.fillMaxWidth(height = 62f),
                        verticalAlignment = Alignment.CenterVertically,
                        spacing = 8f,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .background(if (isSelected) faction.darkUIColor else VanillaColors.panel)
                            .border(if (isSelected) faction.baseUIColor else VanillaColors.dark, 1f)
                            .hoverBackground()
                            .hoverBorder()
                            .padding(horizontal = 10f, vertical = 5f)
                            .tooltip(width = 450f, location = TooltipLocation.RIGHT, bgAlpha = 1f) {
                                populateFactionTooltip(faction, ref, 450f)
                            }
                            .clickable {
                                FactionsTabState.selectedFactionId.value = faction.id
                                FactionsTabState.syncSlider(faction, ref)
                            }
                    ) {
                        if (crestPath != null) {
                            Image(crestPath, Size.exact(32f, 32f))
                        }
                        Column(Size.fillMaxWidth(weight = 1f), spacing = 3f) {
                            Row(
                                size = Size.fillMaxWidth(height = 18f),
                                verticalAlignment = Alignment.CenterVertically,
                                spacing = 5f
                            ) {
                                Text(
                                    text = formatFactionName(faction),
                                    size = Size.fillMaxWidth(weight = 1f),
                                    font = Font.INSIGNIA_15,
                                    color = faction.baseUIColor,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isSameAsRef) {
                                    Text(
                                        text = "Reference",
                                        font = Font.INSIGNIA_15,
                                        color = VanillaColors.gray,
                                        textAlign = TextAlign.Right
                                    )
                                }
                            }
                            RelationshipBar(
                                value = relFloat,
                                size = Size.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun UIPanelAPI.BatchOverwriteButton(
    label: String,
    targetRep: Int,
    levelName: String,
    ref: FactionAPI?,
    includeHidden: Boolean
) {
    val scopeNote = if (includeHidden) {
        "Includes hidden factions."
    } else {
        "Visible factions only (check Hidden to include hidden factions)."
    }
    val signedTip = FactionActions.formatSignedRep(targetRep)
    Button(
        text = label,
        size = Size.fillMaxSize(weight = 1f),
        cutStyle = CutStyle.BL_TR,
        enabled = ref != null,
        modifier = Modifier.tooltip(
            text = if (ref != null) {
                "Set all factions to $levelName ($signedTip) towards ${formatFactionName(ref)} (asks to confirm). $scopeNote"
            } else {
                "Select a reference faction first."
            },
            width = 350f,
            location = TooltipLocation.BELOW,
            bgAlpha = 1f
        )
    ) {
        if (ref == null) return@Button
        val count = FactionActions.getBatchTargetFactions(ref, includeHidden).size
        val signed = FactionActions.formatSignedRep(targetRep)
        val refName = formatFactionName(ref)
        CommandDeckFeedback.confirm(
            message = "Set all $count factions to $levelName ($signed) towards $refName?",
            highlightTerms = listOf(
                "$levelName ($signed)" to VanillaColors.highlight,
                refName to ref.baseUIColor
            ),
            consequence = "This overwrites current diplomatic standings for $count factions.",
            confirmLabel = "Apply"
        ) {
            FactionActions.setAllRelations(ref, targetRep, includeHidden)
            syncSelectedSliderAfterMutation(ref)
        }
    }
}

private fun syncSelectedSliderAfterMutation(ref: FactionAPI) {
    val selected = FactionsTabState.selectedFactionId.peek()
        ?.let { Global.getSector()?.getFaction(it) }
    FactionsTabState.syncSlider(selected, ref)
}

private fun UIPanelAPI.FactionsRightPane(rightW: Float, tabH: Float) {
    // Top block exact math: 22 (Comm) + 14 + 20 (Heading) + 14 + 20 (Slider + NumberField) + 14 + 22 (Presets) = 126f
    val topFixedH = 126f

    Column(Size.exact(rightW, tabH), spacing = 0f) {
        // Top block: Commission + Relation Header + Slider (14px top/bottom handle clearance) + Presets
        Box(Size.exact(rightW, topFixedH)) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val ref = FactionActions.resolveReferenceFaction(FactionsTabState.referenceFactionId.value)
            val allListed = FactionActions.getListedFactions(
                FactionsTabState.showHidden.value,
                FactionsTabState.selectedFactionId.value
            )
            val selected = FactionsTabState.resolveSelectedFaction(allListed, ref)

            if (selected == null) {
                Column(Size.fillMaxSize(), spacing = 0f) {
                    SectionHeading("Faction Details", Size.fillMaxWidth())
                    Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))
                    EmptyStateLine("No faction selected.")
                }
            } else {
                val commFaction = FactionActions.getCurrentCommissionFaction()
                val takeReason = FactionActions.canTakeCommissionReason(selected)
                val sameAsRef = ref == null || selected.id == ref.id
                val currentLevel = if (!sameAsRef) selected.getRelationshipLevel(ref!!.id) else null

                Column(Size.fillMaxSize(), spacing = 0f) {
                    // 1. Commission Strip (22px)
                    Row(
                        size = Size.fillMaxWidth(height = 22f),
                        verticalAlignment = Alignment.CenterVertically,
                        spacing = 5f
                    ) {
                        Text("Commission:", font = Font.INSIGNIA_15, color = VanillaColors.gray)
                        Text(
                            text = if (commFaction != null) formatFactionName(commFaction) else "None",
                            size = Size.fillMaxWidth(weight = 1f),
                            font = Font.INSIGNIA_15,
                            color = commFaction?.baseUIColor ?: VanillaColors.gray,
                            overflow = TextOverflow.Ellipsis
                        )
                        Button(
                            text = "End",
                            size = Size.exact(64f, 20f),
                            cutStyle = CutStyle.BL_TR,
                            enabled = commFaction != null,
                            modifier = Modifier.tooltip(
                                text = if (commFaction != null) {
                                    "End your current commission with ${formatFactionName(commFaction)}."
                                } else {
                                    "No active faction commission to end."
                                },
                                width = 320f,
                                location = TooltipLocation.LEFT,
                                bgAlpha = 1f
                            )
                        ) {
                            FactionActions.endCommission()
                            if (ref != null) syncSelectedSliderAfterMutation(ref)
                        }
                        Button(
                            text = "Take Commission",
                            size = Size.exact(136f, 20f),
                            cutStyle = CutStyle.BL_TR,
                            enabled = takeReason == null,
                            modifier = Modifier.tooltip(
                                text = takeReason
                                    ?: "Take a commission with ${formatFactionName(selected)}. Automatically boosts standing to Favorable if needed.",
                                width = 350f,
                                location = TooltipLocation.LEFT,
                                bgAlpha = 1f
                            )
                        ) {
                            FactionActions.takeCommission(selected)
                            if (ref != null) syncSelectedSliderAfterMutation(ref)
                        }
                    }
                    Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))

                    // 2. Selected Faction Heading (20px)
                    SectionHeading(
                        text = formatFactionName(selected),
                        size = Size.fillMaxWidth(),
                        color = selected.baseUIColor,
                        backgroundColor = selected.darkUIColor,
                        modifier = Modifier.tooltip(width = 450f, location = TooltipLocation.BELOW, bgAlpha = 1f) {
                            populateFactionTooltip(selected, ref, 450f)
                        }
                    )
                    Spacer(Size.exact(1f, DeckSpacing.SLIDER_SECTION_TOP))

                    // 3. Standing Slider + Inline NumberField (20px, 14px vertical handle clearance above & below)
                    val refLabel = formatFactionName(ref)
                    val relInt = if (!sameAsRef) selected.getRepInt(ref.id) else 0
                    Row(
                        size = Size.fillMaxWidth(height = 20f),
                        verticalAlignment = Alignment.CenterVertically,
                        spacing = DeckSpacing.SLIDER_SIBLING_GAP
                    ) {
                        Box(
                            size = Size.fillMaxSize(weight = 1f),
                            modifier = Modifier.padding(horizontal = DeckSpacing.SLIDER_PAD_H)
                        ) {
                            Slider(
                                bind = FactionsTabState.relationSlider,
                                size = Size.fillMaxSize(),
                                valueRange = -100f..100f,
                                step = 1f,
                                enabled = !sameAsRef,
                                labelFormat = { v ->
                                    if (sameAsRef) {
                                        "Same as reference faction"
                                    } else {
                                        val i = v.roundToInt().coerceIn(-100, 100)
                                        val lvl = RepLevel.getLevelFor(i / 100f).displayName
                                        "${FactionActions.formatSignedRep(i)} ($lvl) towards $refLabel"
                                    }
                                },
                                onValueChange = { v ->
                                    if (!sameAsRef) {
                                        val targetInt = v.roundToInt().coerceIn(-100, 100)
                                        if (selected.getRepInt(ref.id) != targetInt) {
                                            CommandDeckAudio.playTick()
                                            FactionActions.setRelation(selected, ref, targetInt, reportFeedback = false)
                                        }
                                    }
                                }
                            )
                        }
                        NumberField(
                            value = relInt,
                            draft = FactionsTabState.relationDraft,
                            min = -100,
                            max = 100,
                            step = 5,
                            bigStep = 10,
                            hugeStep = 25,
                            fieldWidth = 68f,
                            allowRelativeSign = false,
                            enabled = !sameAsRef,
                            placeholder = "Relation",
                            format = { if (it > 0) "+$it" else "$it" },
                            onCommit = { target ->
                                if (!sameAsRef) {
                                    FactionActions.setRelation(selected, ref, target, reportFeedback = true)
                                    FactionsTabState.syncSlider(selected, ref)
                                }
                            }
                        )
                    }
                    Spacer(Size.exact(1f, DeckSpacing.SLIDER_SECTION_TOP))

                    // 4. RepLevel Presets Row (22px stateless AreaCheckboxes with whole-pixel FillMax)
                    Row(
                        size = Size.fillMaxWidth(height = 22f),
                        verticalAlignment = Alignment.CenterVertically,
                        spacing = 3f
                    ) {
                        val presets = listOf(
                            Triple("Vengeful", RepLevel.VENGEFUL, -100),
                            Triple("Hostile", RepLevel.HOSTILE, -50),
                            Triple("Neutral", RepLevel.NEUTRAL, 0),
                            Triple("Friendly", RepLevel.FRIENDLY, 50),
                            Triple("Cooperative", RepLevel.COOPERATIVE, 100)
                        )
                        for ((label, level, repValue) in presets) {
                            key(label) {
                                AreaCheckbox(
                                    text = label,
                                    checked = !sameAsRef && currentLevel == level,
                                    size = Size.fillMaxSize(weight = 1f),
                                    contentPadding = PaddingValues.symmetric(horizontal = 6f, vertical = 2f),
                                    font = Font.ORBITRON_12_CONDENSED,
                                    enabled = !sameAsRef,
                                    modifier = Modifier.tooltip(
                                        text = if (sameAsRef) {
                                            "Cannot change a faction's standing with itself."
                                        } else {
                                            "Set ${formatFactionName(selected)} standing with ${formatFactionName(ref)} to $label (${FactionActions.formatSignedRep(repValue)})."
                                        },
                                        width = 340f,
                                        location = TooltipLocation.ABOVE,
                                        bgAlpha = 1f
                                    )
                                ) {
                                    if (ref != null) {
                                        FactionActions.setRelationPreset(selected, ref, level)
                                        FactionsTabState.syncSlider(selected, ref)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))

        // Bottom block: Faction Tech Inspector (FactionInfo)
        Box(Size.fillMaxSize(weight = 1f)) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val ref = FactionActions.resolveReferenceFaction(FactionsTabState.referenceFactionId.value)
            val allListed = FactionActions.getListedFactions(
                FactionsTabState.showHidden.value,
                FactionsTabState.selectedFactionId.value
            )
            val selected = FactionsTabState.resolveSelectedFaction(allListed, ref)
            if (selected == null) {
                EmptyStateLine("Select a faction to inspect known ships, weapons, and blueprints.")
                return@Box
            }

            val categories = FactionTechCategory.entries
            val activeCatIdx = FactionsTabState.techTabIndex.value.coerceIn(0, categories.lastIndex)
            val activeCat = categories[activeCatIdx]

            val counts = listOf(
                selected.knownShips.size,
                selected.knownFighters.size,
                selected.knownWeapons.size,
                selected.knownHullMods.size,
                selected.knownIndustries.size
            )
            val tabLabels = categories.mapIndexed { idx, cat -> "${cat.shortLabel} (${counts[idx]})" }

            Column(Size.fillMaxSize(), spacing = 0f) {
                // 5 auto-equal-width TOP tabs spanning full 590px with full-name tooltips on abbreviated tabs
                Row(Size.fillMaxWidth(height = 20f), spacing = 2f) {
                    categories.forEachIndexed { idx, cat ->
                        val label = tabLabels[idx]
                        key(cat.name) {
                            val active = idx == activeCatIdx
                            Button(
                                text = label,
                                size = Size.fillMaxSize(weight = 1f),
                                font = ButtonFont.ORBITRON_12_CONDENSED,
                                cutStyle = CutStyle.TOP,
                                color = if (active) VanillaColors.bright else VanillaColors.base,
                                backgroundColor = if (active) {
                                    VanillaColors.dark.withAlpha(255)
                                } else {
                                    VanillaColors.dark.withAlpha(153)
                                },
                                modifier = Modifier.tooltip(
                                    text = "Known ${cat.fullLabel} (${counts[idx]})",
                                    width = 240f,
                                    location = TooltipLocation.ABOVE,
                                    bgAlpha = 1f
                                )
                            ) {
                                FactionsTabState.techTabIndex.value = idx
                            }
                        }
                    }
                }
                Divider(thickness = 1f, color = VanillaColors.dark)
                Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

                val entries = FactionActions.getFactionTech(selected, activeCat)
                val selectedName = formatFactionName(selected)
                Box(Size.fillMaxSize(weight = 1f)) {
                    if (entries.isEmpty()) {
                        EmptyStateLine("No known ${activeCat.fullLabel.lowercase(Locale.ROOT)} for $selectedName.")
                    } else {
                        LazyColumn(
                            items = entries,
                            size = Size.fillMaxSize(),
                            itemHeight = 27f,
                            key = { "${activeCat.name}:${it.id}" },
                            spacing = 2f,
                            fitWholeRows = true
                        ) { entry ->
                            Row(
                                size = Size.fillMaxWidth(height = 26f),
                                verticalAlignment = Alignment.CenterVertically,
                                spacing = 6f,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .background(VanillaColors.panel)
                                    .border(VanillaColors.dark, 1f)
                                    .hoverBackground()
                                    .padding(horizontal = 10f, vertical = 3f)
                                    .factionTechRowTooltip(activeCat, entry)
                            ) {
                                Text(
                                    text = entry.name,
                                    size = Size.fillMaxWidth(weight = 1f),
                                    font = Font.INSIGNIA_15,
                                    color = VanillaColors.text,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = entry.detail,
                                    size = Size.exact(140f, 18f),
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
        }
    }
}

private fun Modifier.factionTechRowTooltip(category: FactionTechCategory, entry: FactionTechEntry): Modifier {
    val settings = Global.getSettings()
    return when (category) {
        FactionTechCategory.SHIPS -> {
            val hullSpec = try {
                settings.getHullSpec(entry.id)
            } catch (_: Throwable) {
                null
            }
            this.deckVanillaTooltip(
                key = "facTech:ship:${entry.id}",
                location = TooltipLocation.LEFT,
                bgAlpha = 1f,
                fallbackWidth = 400f,
                fallbackTitle = entry.name,
                useVanilla = hullSpec != null && VanillaTooltips.hasShipTooltipFactory,
                createVanilla = { VanillaTooltips.createShipTooltip(entry.id, null) }
            ) {
                addTitle(entry.name)
                addPara("${entry.detail} (${entry.id})", VanillaColors.gray, 6f)
            }
        }
        FactionTechCategory.WINGS -> {
            val wingSpec = try {
                settings.getFighterWingSpec(entry.id)
            } catch (_: Throwable) {
                null
            }
            this.deckVanillaTooltip(
                key = "facTech:wing:${entry.id}",
                location = TooltipLocation.LEFT,
                bgAlpha = 1f,
                fallbackWidth = 400f,
                fallbackTitle = entry.name,
                useVanilla = wingSpec != null && VanillaTooltips.hasCargoStackTooltipFactory,
                createVanilla = { wingSpec?.let { VanillaTooltips.createWingTooltip(it) } }
            ) {
                if (wingSpec != null) {
                    populateWingTooltip(wingSpec, 400f)
                } else {
                    addTitle(entry.name)
                    addPara(entry.id, VanillaColors.gray, 6f)
                }
            }
        }
        FactionTechCategory.WEAPONS -> {
            val weaponSpec = try {
                settings.getWeaponSpec(entry.id)
            } catch (_: Throwable) {
                null
            }
            this.deckVanillaTooltip(
                key = "facTech:wpn:${entry.id}",
                location = TooltipLocation.LEFT,
                bgAlpha = 1f,
                fallbackWidth = 400f,
                fallbackTitle = entry.name,
                useVanilla = weaponSpec != null && VanillaTooltips.hasCargoStackTooltipFactory,
                createVanilla = { weaponSpec?.let { VanillaTooltips.createWeaponTooltip(it) } }
            ) {
                if (weaponSpec != null) {
                    populateWeaponTooltip(weaponSpec, 400f)
                } else {
                    addTitle(entry.name)
                    addPara(entry.id, VanillaColors.gray, 6f)
                }
            }
        }
        FactionTechCategory.HULLMODS -> {
            val modSpec = try {
                settings.getHullModSpec(entry.id)
            } catch (_: Throwable) {
                null
            }
            val w = modSpec?.let { VanillaTooltips.hullmodTooltipWidth(it) } ?: 369f
            this.deckVanillaTooltip(
                key = "facTech:mod:${entry.id}",
                location = TooltipLocation.LEFT,
                bgAlpha = 1f,
                fallbackWidth = w,
                fallbackTitle = entry.name,
                useVanilla = modSpec != null && VanillaTooltips.hasCargoStackTooltipFactory,
                createVanilla = { modSpec?.let { VanillaTooltips.createHullmodTooltip(it) } }
            ) {
                if (modSpec != null) {
                    populateHullmodTooltip(modSpec, w)
                } else {
                    addTitle(entry.name)
                    addPara(entry.id, VanillaColors.gray, 6f)
                }
            }
        }
        FactionTechCategory.INDUSTRIES -> {
            val indSpec = try {
                settings.getIndustrySpec(entry.id)
            } catch (_: Throwable) {
                null
            }
            this.tooltip(width = 400f, location = TooltipLocation.LEFT, bgAlpha = 1f) {
                addTitle(indSpec?.name?.takeIf { it.isNotBlank() } ?: entry.name)
                val bannerPath = safeSpritePath(indSpec?.imageName)
                if (bannerPath != null) {
                    addImage(bannerPath, 190f, 95f, 8f)
                }
                val desc = indSpec?.desc
                if (!desc.isNullOrBlank()) {
                    addPara(desc, VanillaColors.text, 8f)
                }
                if (indSpec != null) {
                    if (indSpec.cost > 0f || indSpec.buildTime > 0f) {
                        addPara(
                            "Build cost: %s   Build time: %s days",
                            8f,
                            VanillaColors.highlight,
                            Misc.getDGSCredits(indSpec.cost),
                            "${indSpec.buildTime.roundToInt()}"
                        )
                    }
                    if (indSpec.income > 0f || indSpec.upkeep > 0f) {
                        addPara(
                            "Base monthly income: %s   Base upkeep: %s",
                            3f,
                            VanillaColors.highlight,
                            Misc.getDGSCredits(indSpec.income),
                            Misc.getDGSCredits(indSpec.upkeep)
                        )
                    }
                    val downgradeName = indSpec.downgrade?.let { settings.getIndustrySpec(it)?.name ?: it }
                    val upgradeName = indSpec.upgrade?.let { settings.getIndustrySpec(it)?.name ?: it }
                    if (downgradeName != null) {
                        addPara("Upgrades from: %s", 6f, VanillaColors.highlight, downgradeName)
                    }
                    if (upgradeName != null) {
                        addPara("Upgrades to: %s", 3f, VanillaColors.highlight, upgradeName)
                    }
                }
            }
        }
    }
}
