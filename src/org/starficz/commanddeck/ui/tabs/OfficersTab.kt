package org.starficz.commanddeck.ui.tabs

import com.fs.starfarer.api.GameState
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.characters.FullName
import com.fs.starfarer.api.characters.OfficerDataAPI
import com.fs.starfarer.api.impl.campaign.ids.Factions
import com.fs.starfarer.api.ui.CutStyle
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation
import com.fs.starfarer.api.ui.UIPanelAPI
import com.fs.starfarer.api.util.Misc
import org.starficz.commanddeck.actions.OfficerActions
import org.starficz.commanddeck.state.CommandDeckFeedback
import org.starficz.commanddeck.state.CommandDeckHooks
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.ui.CommandDeckAudio
import org.starficz.commanddeck.ui.DeckSpacing
import org.starficz.commanddeck.ui.EmptyStateLine
import org.starficz.commanddeck.ui.FactionSelectorRow
import org.starficz.commanddeck.ui.FilterChip
import org.starficz.commanddeck.ui.SingleChipRow
import org.starficz.commanddeck.ui.SubModeStrip
import org.starficz.commanddeck.ui.formatInt
import org.starficz.commanddeck.ui.safeSpritePath
import org.starficz.starui.Alignment
import org.starficz.starui.Overflow
import org.starficz.starui.Size
import org.starficz.starui.TextOverflow
import org.starficz.starui.UIState
import org.starficz.starui.components.AreaCheckbox
import org.starficz.starui.components.Box
import org.starficz.starui.components.Button
import org.starficz.starui.components.Checkbox
import org.starficz.starui.components.Column
import org.starficz.starui.components.Image
import org.starficz.starui.components.LazyColumn
import org.starficz.starui.components.Row
import org.starficz.starui.components.SectionHeading
import org.starficz.starui.components.SkillIcon
import org.starficz.starui.components.SkillTooltip
import org.starficz.starui.components.Slider
import org.starficz.starui.components.Spacer
import org.starficz.starui.components.Text
import org.starficz.starui.components.TextField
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
import org.starficz.starui.vanilla.Font
import org.starficz.starui.vanilla.VanillaColors
import kotlin.math.roundToInt

private enum class OfficerRightMode {
    EDITOR,
    RECRUIT
}

/**
 * Transient UI state for OfficersTab. Registered with CommandDeckHooks for clean game-load resets.
 */
private object OfficersTabState {
    val selectedOfficerId: UIState<String?> = UIState(null)
    val rightMode: UIState<OfficerRightMode> = UIState(OfficerRightMode.EDITOR)
    val includeAiNpcSkills: UIState<Boolean> = UIState(false)

    // Recruit Officer form state (isolated from revision.value)
    val recruitPersonalityIndex: UIState<Int> = UIState(2) // Steady
    val recruitLevelSlider: UIState<Float> = UIState(1f)
    val recruitSkillModeIndex: UIState<Int> = UIState(0) // 0 = Grant XP (Manual Picks), 1 = Pre-Roll Skills
    val recruitFactionId: UIState<String> = UIState(Factions.PLAYER)
    val recruitGender: UIState<String> = UIState("ANY")
    val recruitPortrait: UIState<String?> = UIState(null)
    val recruitFirstName: UIState<String> = UIState("")
    val recruitLastName: UIState<String> = UIState("")

    init {
        CommandDeckHooks.registerResetCallback {
            reset()
        }
    }

    fun reset() {
        selectedOfficerId.value = null
        rightMode.value = OfficerRightMode.EDITOR
        includeAiNpcSkills.value = false
        recruitPersonalityIndex.value = 2
        recruitLevelSlider.value = 1f
        recruitSkillModeIndex.value = 0
        recruitFactionId.value = Factions.PLAYER
        recruitGender.value = "ANY"
        recruitPortrait.value = null
        recruitFirstName.value = ""
        recruitLastName.value = ""
    }
}

private val OFFICER_NAME_FIELD_PADDING = PaddingValues.symmetric(horizontal = 6f, vertical = 1f)

/**
 * Tab 4: Officers & Skills (3 commands: AddOfficer, AllOfficerSkills, Respec, plus
 * live personality and individual 40x40 SkillIcon grid editor).
 */
fun UIPanelAPI.OfficersTab(tabW: Float, tabH: Float) {
    // Master-detail split using shared DeckSpacing.PANE_GUTTER (14f).
    val gutter = DeckSpacing.PANE_GUTTER
    val rightW = 600f
    val leftW = (tabW - rightW - gutter).coerceAtLeast(460f)

    Row(Size.exact(tabW, tabH), spacing = gutter) {
        OfficerRosterPane(leftW, tabH)
        OfficerRightPane(rightW, tabH)
    }
}

private fun UIPanelAPI.OfficerRosterPane(paneW: Float, paneH: Float) {
    Column(Size.exact(paneW, paneH), spacing = 0f) {
        // 1. Live heading (reads revision only)
        Box(Size.fillMaxWidth()) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val inCampaign = Global.getCurrentState() == GameState.CAMPAIGN
            val fleet = if (inCampaign) Global.getSector()?.playerFleet else null
            val count = fleet?.fleetData?.officersCopy?.size ?: 0
            val maxOfficers = OfficerActions.getMaxOfficerCap()
            SectionHeading("Fleet Officers ($count / $maxOfficers)")
        }

        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        // 2. Framed Officer Roster Viewport (whole-row snapped via StarUILib fitWholeRows = true)
        Box(
            size = Size.fillMaxSize(weight = 1f),
            modifier = Modifier
                .border(VanillaColors.dark, 1f)
                .padding(5f)
        ) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val selectedId = OfficersTabState.selectedOfficerId.value
            val rightMode = OfficersTabState.rightMode.value
            val inCampaign = Global.getCurrentState() == GameState.CAMPAIGN
            val fleet = if (inCampaign) Global.getSector()?.playerFleet else null
            val officers = fleet?.fleetData?.officersCopy ?: emptyList()

            // Derive effective selection without writing UIState inside builder.
            val effectiveSelectedId = if (officers.any { it.person.id == selectedId }) {
                selectedId
            } else {
                officers.firstOrNull()?.person?.id
            }

            if (officers.isEmpty()) {
                EmptyStateLine("No officers in fleet.")
            } else {
                LazyColumn(
                    items = officers,
                    size = Size.fillMaxSize(),
                    itemHeight = 70f,
                    key = { it.person.id },
                    spacing = 3f,
                    fitWholeRows = true
                ) { officer ->
                    val isSelected = officer.person.id == effectiveSelectedId &&
                        rightMode == OfficerRightMode.EDITOR
                    OfficerRosterCard(
                        officer = officer,
                        selected = isSelected,
                        onSelect = {
                            OfficersTabState.selectedOfficerId.value = officer.person.id
                            OfficersTabState.rightMode.value = OfficerRightMode.EDITOR
                        }
                    )
                }
            }
        }

        // 3. Flush CutStyle.BOTTOM Action hanging directly off the framed roster block (20px)
        Button(
            text = "+ Recruit New Officer",
            size = Size.fillMaxWidth(height = 20f),
            cutStyle = CutStyle.BOTTOM
        ) {
            OfficersTabState.rightMode.value = OfficerRightMode.RECRUIT
        }
    }
}

private fun UIPanelAPI.OfficerRosterCard(
    officer: OfficerDataAPI,
    selected: Boolean,
    onSelect: () -> Unit
) {
    val person = officer.person
    val fleet = Global.getSector()?.playerFleet
    val ship = fleet?.fleetData?.getMemberWithCaptain(person)
    val shipText = ship?.shipName ?: "Unassigned"
    val personalityName = person.personalityAPI?.displayName ?: "Steady"
    val level = person.stats.level
    val levelTag = if (officer.canLevelUp()) "Lv. $level+" else "Lv. $level"
    val portraitPath = safeSpritePath(person.portraitSprite)
    val learnedSkills = OfficerActions.getLearnedOfficerSkills(person)
    val maxInlineIcons = 9

    // 70f height - 2px border = 68px interior -> 56x56 portrait gets exact symmetric 6px left/top/bottom padding,
    // while right column fits 17 + 1 + 17 + 2 + 28 = 65px cleanly with zero clipping or overflow.
    Row(
        size = Size.fillMaxWidth(height = 70f),
        verticalAlignment = Alignment.CenterVertically,
        spacing = 10f,
        modifier = Modifier
            .background(if (selected) VanillaColors.dark else VanillaColors.panel)
            .border(VanillaColors.dark, 1f)
            .hoverBackground()
            .hoverBorder()
            .padding(horizontal = 6f, vertical = 1f)
            .clickable(onClick = onSelect)
    ) {
        Box(
            size = Size.exact(56f, 56f),
            modifier = Modifier.border(VanillaColors.dark, 1f)
        ) {
            if (portraitPath != null) {
                Image(
                    spritePath = portraitPath,
                    size = Size.exact(54f, 54f),
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }

        Column(Size.fillMaxWidth(weight = 1f), spacing = 1f) {
            Text(
                text = person.nameString,
                size = Size.fillMaxWidth(),
                font = Font.INSIGNIA_15,
                color = if (selected) VanillaColors.bright else VanillaColors.base,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$personalityName, $levelTag, $shipText",
                size = Size.fillMaxWidth(),
                font = Font.INSIGNIA_15,
                color = if (selected) VanillaColors.text else VanillaColors.gray,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                size = Size.fillMaxWidth(height = 28f),
                verticalAlignment = Alignment.CenterVertically,
                spacing = 3f
            ) {
                if (learnedSkills.isEmpty()) {
                    Text(
                        text = "No skills learned",
                        font = Font.INSIGNIA_15,
                        color = if (selected) VanillaColors.text else VanillaColors.gray
                    )
                } else {
                    val shown = learnedSkills.take(maxInlineIcons)
                    val overflow = learnedSkills.drop(maxInlineIcons)
                    for ((spec, _) in shown) {
                        key(spec.id) {
                            SkillIcon(
                                skillId = spec.id,
                                person = person,
                                size = Size.exact(28f, 28f),
                                thinBorder = true,
                                tooltip = SkillTooltip.Officer,
                                tooltipLocation = TooltipLocation.RIGHT
                            )
                        }
                    }
                    if (overflow.isNotEmpty()) {
                        Text(
                            text = "+${overflow.size}",
                            font = Font.INSIGNIA_15,
                            color = VanillaColors.highlight,
                            modifier = Modifier
                                .padding(left = 3f)
                                .tooltip(width = 350f, location = TooltipLocation.RIGHT, bgAlpha = 1f) {
                                    addTitle("Additional Skills (${overflow.size})")
                                    for ((spec, lvl) in overflow) {
                                        val suffix = if (lvl >= 2f) " (Elite)" else ""
                                        addPara(
                                            "${spec.name}$suffix",
                                            if (lvl >= 2f) VanillaColors.highlight else VanillaColors.text,
                                            3f
                                        )
                                    }
                                }
                        )
                    }
                }
            }
        }
    }
}

private fun UIPanelAPI.OfficerRightPane(paneW: Float, paneH: Float) {
    Box(Size.exact(paneW, paneH)) {
        when (OfficersTabState.rightMode.value) {
            OfficerRightMode.EDITOR -> OfficerEditorPane(paneW, paneH)
            OfficerRightMode.RECRUIT -> RecruitOfficerPane(paneW, paneH)
        }
    }
}

private fun UIPanelAPI.OfficerEditorPane(paneW: Float, paneH: Float) {
    Column(Size.exact(paneW, paneH), spacing = 0f) {
        @Suppress("UNUSED_VARIABLE")
        val rev = CommandDeckState.revision.value
        val selectedId = OfficersTabState.selectedOfficerId.value
        val includeAiNpc = OfficersTabState.includeAiNpcSkills.value

        val inCampaign = Global.getCurrentState() == GameState.CAMPAIGN
        val fleet = if (inCampaign) Global.getSector()?.playerFleet else null
        val officers = fleet?.fleetData?.officersCopy ?: emptyList()
        val officer = officers.firstOrNull { it.person.id == selectedId } ?: officers.firstOrNull()

        SectionHeading(
            text = "Officer Editor",
            modifier = Modifier.tooltip(
                text = "Edit officer personality, apply all valid combat skills, respec, or click any skill icon below to cycle Off -> Normal -> Elite.",
                width = 350f,
                location = TooltipLocation.LEFT,
                bgAlpha = 1f
            )
        )
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        if (officer == null) {
            EmptyStateLine("No officer selected. Recruit an officer to customize personality and skills.")
            Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))
            Button(
                text = "Recruit New Officer",
                size = Size.exact(170f, 20f),
                cutStyle = CutStyle.ALL
            ) {
                OfficersTabState.rightMode.value = OfficerRightMode.RECRUIT
            }
            return@Column
        }

        val person = officer.person
        val stats = person.stats
        val ship = fleet?.fleetData?.getMemberWithCaptain(person)
        val shipName = ship?.shipName ?: "Unassigned"
        val maxLevel = OfficerActions.getVanillaMaxOfficerLevel(person)
        val learnedSkills = OfficerActions.getLearnedOfficerSkills(person)
        val eliteCount = learnedSkills.count { it.second >= 2f }

        // 1. Selected Officer Header (centered clickable 62x62 portrait inside 64x64 border)
        Row(
            size = Size.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            spacing = 10f
        ) {
            val portraitPath = safeSpritePath(person.portraitSprite)
            Box(
                size = Size.exact(64f, 64f),
                modifier = Modifier
                    .border(VanillaColors.dark, 1f)
                    .hoverBorder(VanillaColors.bright, 1f)
                    .clickable {
                        CommandDeckFeedback.pickPortrait(
                            title = "Select Officer Portrait",
                            currentSprite = person.portraitSprite,
                            contextFactionId = person.faction?.id
                        ) { sprite ->
                            OfficerActions.setOfficerPortrait(officer, sprite)
                        }
                    }
                    .tooltip(
                        text = "Click to change this officer's portrait.",
                        width = 260f,
                        location = TooltipLocation.BELOW,
                        bgAlpha = 1f
                    )
            ) {
                if (portraitPath != null) {
                    Image(
                        spritePath = portraitPath,
                        size = Size.exact(62f, 62f),
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }

            Column(Size.fillMaxWidth(weight = 1f), spacing = 3f) {
                Text(
                    text = person.nameString,
                    size = Size.fillMaxWidth(),
                    font = Font.INSIGNIA_21,
                    color = VanillaColors.base,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Level ${stats.level} / $maxLevel, XP: ${formatInt(stats.getXP())}, Ship: $shipName",
                    size = Size.fillMaxWidth(),
                    font = Font.INSIGNIA_15,
                    color = VanillaColors.text,
                    overflow = TextOverflow.Ellipsis
                )
                val tags = mutableListOf<String>()
                if (person.isAICore) tags += "AI Core"
                if (Misc.isMercenary(person)) tags += "Mercenary"
                if (Misc.isUnremovable(person)) tags += "Unremovable"
                if (officer.canLevelUp()) tags += "Ready to Level Up"
                val tagSuffix = if (tags.isNotEmpty()) ", ${tags.joinToString(", ")}" else ""
                Text(
                    text = "Skills: ${learnedSkills.size} ($eliteCount elite)$tagSuffix",
                    size = Size.fillMaxWidth(),
                    font = Font.INSIGNIA_15,
                    color = if (tags.isNotEmpty()) VanillaColors.highlight else VanillaColors.gray,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // 2. Personality Editor (SubModeStrip, 22px)
        val currentPersonalityIdx = OfficerActions.PERSONALITY_IDS.indexOf(person.personalityAPI?.id)
            .let { if (it >= 0) it else 2 }
        SubModeStrip(
            modes = OfficerActions.PERSONALITY_LABELS,
            selectedIndex = currentPersonalityIdx,
            height = 22f,
            spacing = DeckSpacing.TIGHT_GAP
        ) { idx ->
            OfficerActions.setOfficerPersonality(person, OfficerActions.PERSONALITY_IDS[idx])
        }

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // 3. Quick Skill Bank (evenly distributed across full width via FillMax)
        val respecPreview = OfficerActions.getOfficerRespecPreview(officer)
        val canRespecOfficer = respecPreview.skillCount > 0 ||
            (!person.isAICore && !Misc.isMercenary(person) && stats.level > 1)
        Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            Button(
                text = "All Combat (Elite)",
                size = Size.fillMaxSize(weight = 1f),
                cutStyle = CutStyle.BL_TR,
                modifier = Modifier.tooltip(
                    text = if (includeAiNpc) {
                        "Grants every combat officer, AI Core, and boss skill at Elite rank."
                    } else {
                        "Grants every standard combat officer skill at Elite rank."
                    },
                    width = 350f,
                    location = TooltipLocation.LEFT,
                    bgAlpha = 1f
                )
            ) {
                OfficerActions.applyAllOfficerSkills(person, 2f, includeAiNpc)
            }
            Button(
                text = "All Combat (Normal)",
                size = Size.fillMaxSize(weight = 1f),
                cutStyle = CutStyle.BL_TR,
                modifier = Modifier.tooltip(
                    text = if (includeAiNpc) {
                        "Grants every combat officer, AI Core, and boss skill at Normal rank."
                    } else {
                        "Grants every standard combat officer skill at Normal rank."
                    },
                    width = 350f,
                    location = TooltipLocation.LEFT,
                    bgAlpha = 1f
                )
            ) {
                OfficerActions.applyAllOfficerSkills(person, 1f, includeAiNpc)
            }
            Button(
                text = "Respec Officer",
                size = Size.fillMaxSize(weight = 1f),
                cutStyle = CutStyle.BL_TR,
                enabled = canRespecOfficer,
                modifier = Modifier.tooltip(
                    text = if (canRespecOfficer) {
                        val spNote = if (respecPreview.storyPointsRefund > 0) {
                            " Refunds ${respecPreview.storyPointsRefund} story point(s)."
                        } else {
                            ""
                        }
                        "Resets ${respecPreview.skillCount} skill(s) so you can re-pick them while keeping the officer's XP and level.$spNote Asks to confirm first."
                    } else {
                        "Officer has no skills to respec."
                    },
                    width = 350f,
                    location = TooltipLocation.LEFT,
                    bgAlpha = 1f
                )
            ) {
                OfficerActions.confirmRespecOfficer(officer)
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.SECTION_TOP))

        // 4. Skills Section + Include AI/NPC Skills toggle
        SectionHeading(
            text = "Officer Skills",
            modifier = Modifier.tooltip(
                text = "Click any skill icon below to cycle Off -> Normal -> Elite.",
                width = 350f,
                location = TooltipLocation.LEFT,
                bgAlpha = 1f
            )
        )
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        Row(Size.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            Checkbox(
                text = "Include AI/NPC Skills",
                bind = OfficersTabState.includeAiNpcSkills,
                modifier = Modifier.tooltip(
                    text = "Show special AI Core and boss skills (such as Hypercognition and Omega EW). Click any skill icon below to cycle Off -> Normal -> Elite.",
                    width = 350f,
                    location = TooltipLocation.LEFT,
                    bgAlpha = 1f
                )
            )
        }

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // 5. Balanced Centered 40x40 SkillIcon Rows (7x2 for 14 vanilla combat skills, 8x2 for 16 with AI/NPC,
        //    flush full-width bordered frame without unused scrollbar gutter when <= 4 rows, scrolling safely if > 4)
        val editableSkills = OfficerActions.getEditableOfficerSkills(includeAiNpc)
        val perRow = when {
            editableSkills.size <= 16 -> ((editableSkills.size + 1) / 2).coerceAtLeast(1)
            else -> 10
        }
        val rows = editableSkills.chunked(perRow)

        if (editableSkills.isEmpty()) {
            EmptyStateLine("No editable officer skills found.")
        } else if (rows.size <= 4) {
            Box(
                size = Size.fillMaxWidth(),
                modifier = Modifier
                    .border(VanillaColors.dark, 1f)
                    .background(VanillaColors.panel)
                    .padding(12f)
            ) {
                OfficerSkillIconGrid(rows, person)
            }
        } else {
            Box(
                size = Size.fillMaxSize(weight = 1f),
                modifier = Modifier
                    .border(VanillaColors.dark, 1f)
                    .background(VanillaColors.panel)
                    .padding(12f)
            ) {
                Box(
                    size = Size.fillMaxSize(),
                    overflow = Overflow.ScrollVertical
                ) {
                    OfficerSkillIconGrid(rows, person)
                }
            }
        }
    }
}

private fun UIPanelAPI.OfficerSkillIconGrid(
    rows: List<List<com.fs.starfarer.api.characters.SkillSpecAPI>>,
    person: com.fs.starfarer.api.characters.PersonAPI
) {
    Column(
        size = Size.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        spacing = DeckSpacing.ROW_GAP
    ) {
        for (rowSpecs in rows) {
            Row(spacing = DeckSpacing.ROW_GAP, verticalAlignment = Alignment.CenterVertically) {
                for (spec in rowSpecs) {
                    key(spec.id) {
                        SkillIcon(
                            skillId = spec.id,
                            person = person,
                            size = Size.exact(40f, 40f),
                            modifier = Modifier.clickable {
                                CommandDeckAudio.playConfirm()
                                OfficerActions.cycleOfficerSkill(person, spec.id)
                            },
                            tooltip = SkillTooltip.Officer,
                            tooltipLocation = TooltipLocation.LEFT
                        )
                    }
                }
            }
        }
    }
}

private fun submitRecruitOfficer() {
    val personalityIdx = OfficersTabState.recruitPersonalityIndex.peek()
        .coerceIn(0, OfficerActions.PERSONALITY_IDS.lastIndex)
    val personalityId = OfficerActions.PERSONALITY_IDS[personalityIdx]
    val level = OfficersTabState.recruitLevelSlider.peek().roundToInt().coerceIn(1, 20)
    val preRoll = OfficersTabState.recruitSkillModeIndex.peek() == 1
    val factionId = OfficersTabState.recruitFactionId.peek()
    val gender = when (OfficersTabState.recruitGender.peek()) {
        "MALE" -> FullName.Gender.MALE
        "FEMALE" -> FullName.Gender.FEMALE
        else -> FullName.Gender.ANY
    }
    val created = OfficerActions.recruitOfficer(
        personalityId = personalityId,
        level = level,
        factionId = factionId,
        gender = gender,
        preRollSkills = preRoll,
        firstName = OfficersTabState.recruitFirstName.peek(),
        lastName = OfficersTabState.recruitLastName.peek(),
        portraitSprite = OfficersTabState.recruitPortrait.peek()
    )
    if (created != null) {
        OfficersTabState.recruitFirstName.value = ""
        OfficersTabState.recruitLastName.value = ""
        OfficersTabState.recruitPortrait.value = null
        OfficersTabState.selectedOfficerId.value = created.id
        OfficersTabState.rightMode.value = OfficerRightMode.EDITOR
    }
}

private fun UIPanelAPI.RecruitOfficerPane(paneW: Float, paneH: Float) {
    Column(Size.exact(paneW, paneH), spacing = 0f) {
        SectionHeading("Recruit Custom Officer")
        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        // Reserved advisory line (reads revision; non-blocking)
        Box(Size.fillMaxWidth(height = 20f)) {
            @Suppress("UNUSED_VARIABLE")
            val rev = CommandDeckState.revision.value
            val count = Global.getSector()?.playerFleet?.fleetData?.officersCopy?.size ?: 0
            val cap = OfficerActions.getMaxOfficerCap()
            if (cap > 0 && count >= cap) {
                Text(
                    text = "Fleet is at or above officer limit ($count / $cap)",
                    font = Font.INSIGNIA_15,
                    color = VanillaColors.negative,
                    modifier = Modifier.align(Alignment.CenterLeft)
                )
            } else {
                Text(
                    text = "Fleet officers: $count / $cap",
                    font = Font.INSIGNIA_15,
                    color = VanillaColors.gray,
                    modifier = Modifier.align(Alignment.CenterLeft)
                )
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Personality SubModeStrip
        Text("Personality", font = Font.INSIGNIA_15, color = VanillaColors.gray)
        Spacer(Size.exact(1f, 3f))
        SubModeStrip(
            modes = OfficerActions.PERSONALITY_LABELS,
            selected = OfficersTabState.recruitPersonalityIndex,
            height = 22f,
            spacing = DeckSpacing.TIGHT_GAP
        )

        Spacer(Size.exact(1f, DeckSpacing.SLIDER_SECTION_TOP))

        // Level Slider (1..20, isolated from revision, SLIDER_PAD_H inset, 14px vertical clearance above and below)
        val vanillaMax = OfficerActions.getVanillaMaxOfficerLevel()
        Box(
            size = Size.fillMaxWidth(height = 20f),
            modifier = Modifier.padding(horizontal = DeckSpacing.SLIDER_PAD_H)
        ) {
            Slider(
                bind = OfficersTabState.recruitLevelSlider,
                size = Size.fillMaxSize(),
                modifier = Modifier.tooltip(
                    text = "Starting officer level (1 to 20; vanilla max is $vanillaMax).",
                    width = 350f,
                    location = TooltipLocation.LEFT,
                    bgAlpha = 1f
                ),
                valueRange = 1f..20f,
                step = 1f,
                labelFormat = { "Level ${it.roundToInt()}" },
                onValueChange = { CommandDeckAudio.playTick() }
            )
        }

        Spacer(Size.exact(1f, DeckSpacing.SLIDER_SECTION_TOP))

        // Skill Allocation Mode (matching SubModeStrip styling with per-chip opaque tooltips)
        Row(Size.fillMaxWidth(height = 22f), spacing = DeckSpacing.TIGHT_GAP) {
            val skillModeIdx = OfficersTabState.recruitSkillModeIndex.value
            val skillModes = listOf(
                "Grant XP (Manual Picks)" to "Recruits at Level 1 with enough XP to level up manually in the Fleet screen (limited by vanilla's max officer level cap, Lv. $vanillaMax).",
                "Pre-Roll Skills" to "Immediately assigns random combat skills across all chosen levels (works past the vanilla Lv. $vanillaMax cap)."
            )
            skillModes.forEachIndexed { idx, (label, tip) ->
                key(label) {
                    AreaCheckbox(
                        text = label,
                        checked = idx == skillModeIdx,
                        size = Size.fillMaxSize(weight = 1f),
                        modifier = Modifier.tooltip(
                            text = tip,
                            width = 350f,
                            location = TooltipLocation.LEFT,
                            bgAlpha = 1f
                        ),
                        contentPadding = PaddingValues.symmetric(horizontal = 8f, vertical = 2f),
                        font = Font.ORBITRON_12_CONDENSED
                    ) {
                        OfficersTabState.recruitSkillModeIndex.value = idx
                    }
                }
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Portrait & Name Faction (shared FactionSelectorRow)
        Box(Size.fillMaxWidth(height = 20f)) {
            FactionSelectorRow(
                label = "Faction",
                selectedFactionId = OfficersTabState.recruitFactionId.value,
                allowAllOption = false,
                includeHidden = false,
                dialogTitle = "Select Officer Faction"
            ) { factionId ->
                if (factionId != null) {
                    OfficersTabState.recruitFactionId.value = factionId
                }
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Gender SingleChipRow (22px chips)
        Row(Size.fillMaxWidth(height = 22f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            Text("Gender:", font = Font.INSIGNIA_15, color = VanillaColors.gray)
            Box(Size.fillMaxWidth(height = 22f, weight = 1f)) {
                SingleChipRow(
                    chips = listOf(
                        FilterChip("ANY", "Any"),
                        FilterChip("MALE", "Male"),
                        FilterChip("FEMALE", "Female")
                    ),
                    selectedId = OfficersTabState.recruitGender.value,
                    onSelect = { OfficersTabState.recruitGender.value = it }
                )
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Optional Portrait Picker (28px row with live preview when custom portrait is chosen)
        Row(Size.fillMaxWidth(height = 28f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            val selectedPortrait = OfficersTabState.recruitPortrait.value
            val previewPath = safeSpritePath(selectedPortrait)
            Text("Portrait:", font = Font.INSIGNIA_15, color = VanillaColors.gray)
            if (previewPath != null) {
                Box(
                    size = Size.exact(28f, 28f),
                    modifier = Modifier
                        .border(VanillaColors.dark, 1f)
                        .hoverBorder(VanillaColors.bright, 1f)
                        .clickable {
                            CommandDeckFeedback.pickPortrait(
                                title = "Select Officer Portrait",
                                currentSprite = selectedPortrait,
                                contextFactionId = OfficersTabState.recruitFactionId.peek()
                            ) { sprite ->
                                OfficersTabState.recruitPortrait.value = sprite
                            }
                        }
                        .tooltip(
                            text = "Click to change the selected recruit portrait.",
                            width = 260f,
                            location = TooltipLocation.LEFT,
                            bgAlpha = 1f
                        )
                ) {
                    Image(
                        spritePath = previewPath,
                        size = Size.exact(26f, 26f),
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            } else {
                Text("Random", font = Font.INSIGNIA_15, color = VanillaColors.text)
            }
            Button(
                text = "Pick Portrait...",
                size = Size.exact(136f, 20f),
                cutStyle = CutStyle.ALL,
                modifier = Modifier.tooltip(
                    text = "Choose a specific portrait for the new officer, or leave as Random.",
                    width = 300f,
                    location = TooltipLocation.LEFT,
                    bgAlpha = 1f
                )
            ) {
                CommandDeckFeedback.pickPortrait(
                    title = "Select Officer Portrait",
                    currentSprite = OfficersTabState.recruitPortrait.peek(),
                    contextFactionId = OfficersTabState.recruitFactionId.peek()
                ) { sprite ->
                    OfficersTabState.recruitPortrait.value = sprite
                }
            }
            if (selectedPortrait != null) {
                Button(
                    text = "Random",
                    size = Size.exact(74f, 20f),
                    cutStyle = CutStyle.ALL,
                    modifier = Modifier.tooltip(
                        text = "Clear custom portrait and pick a random faction portrait.",
                        width = 280f,
                        location = TooltipLocation.LEFT,
                        bgAlpha = 1f
                    )
                ) {
                    OfficersTabState.recruitPortrait.value = null
                }
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.ROW_GAP))

        // Optional Name Fields (22px height matching SearchBar, onSubmit recruits cleanly, isolated from revision)
        Row(Size.fillMaxWidth(), spacing = 10f) {
            Column(Size.fillMaxWidth(weight = 1f), spacing = 3f) {
                Text("First Name", font = Font.INSIGNIA_15, color = VanillaColors.gray)
                TextField(
                    bind = OfficersTabState.recruitFirstName,
                    size = Size.fillMaxWidth(height = 22f),
                    contentPadding = OFFICER_NAME_FIELD_PADDING,
                    placeholder = "Random if empty",
                    onSubmit = { submitRecruitOfficer() }
                )
            }
            Column(Size.fillMaxWidth(weight = 1f), spacing = 3f) {
                Text("Last Name", font = Font.INSIGNIA_15, color = VanillaColors.gray)
                TextField(
                    bind = OfficersTabState.recruitLastName,
                    size = Size.fillMaxWidth(height = 22f),
                    contentPadding = OFFICER_NAME_FIELD_PADDING,
                    placeholder = "Random if empty",
                    onSubmit = { submitRecruitOfficer() }
                )
            }
        }

        Spacer(Size.exact(1f, DeckSpacing.SECTION_BOTTOM))

        // Action Buttons
        Row(Size.fillMaxWidth(height = 20f), verticalAlignment = Alignment.CenterVertically, spacing = DeckSpacing.TIGHT_GAP) {
            Button(
                text = "Recruit Officer",
                size = Size.exact(150f, 20f),
                cutStyle = CutStyle.ALL
            ) {
                submitRecruitOfficer()
            }
            Button(
                text = "Back to Editor",
                size = Size.exact(130f, 20f),
                cutStyle = CutStyle.ALL
            ) {
                OfficersTabState.rightMode.value = OfficerRightMode.EDITOR
            }
        }
    }
}
