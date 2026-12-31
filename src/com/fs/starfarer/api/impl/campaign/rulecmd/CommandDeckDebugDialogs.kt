package com.fs.starfarer.api.impl.campaign.rulecmd

import com.fs.starfarer.api.GameState
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.InteractionDialogAPI
import com.fs.starfarer.api.campaign.SectorEntityToken
import com.fs.starfarer.api.campaign.rules.MemKeys
import com.fs.starfarer.api.campaign.rules.MemoryAPI
import com.fs.starfarer.api.characters.PersonAPI
import com.fs.starfarer.api.util.Misc
import com.fs.starfarer.api.util.Misc.Token
import java.util.TreeMap

/**
 * Rule command backing World -> Debug Rule Dialogs (`DebugDialogs`).
 *
 * Dormant by default (`isEnabled == false`): when checked as a condition in `data/campaign/rules.csv`,
 * it immediately returns `false` with negligible overhead and zero interference with vanilla or mod rules.
 * When enabled, it intercepts rule dialog triggers, executes the underlying best rule via [FireBest],
 * and prints sorted [MemoryAPI] diffs to the dialog text panel.
 */
class CommandDeckDebugDialogs : BaseCommandPlugin() {
    companion object {
        @Volatile
        var isEnabled: Boolean = false

        private val RULE_TRIGGER_MAP: Map<String, String> = mapOf(
            "cmdDeckDebugOpen" to "OpenInteractionDialog",
            "cmdDeckDebugOpenComms" to "OpenCommLink",
            "cmdDeckDebugFleetEncounter" to "BeginFleetEncounter",
            "cmdDeckDebugSelected" to "DialogOptionSelected",
            "cmdDeckDebugNGCOpen" to "BeginNewGameCreation",
            "cmdDeckDebugNGCSelected" to "NewGameOptionSelected"
        )
    }

    override fun execute(
        ruleId: String?,
        dialog: InteractionDialogAPI?,
        params: MutableList<Token>?,
        memoryMap: MutableMap<String, MemoryAPI>?
    ): Boolean {
        if (Global.getCurrentState() != GameState.CAMPAIGN) return false
        val mode = params?.firstOrNull()?.string
        if (mode == null || mode.equals("check", ignoreCase = true)) {
            return isEnabled
        }

        if (!mode.equals("show", ignoreCase = true)) {
            return false
        }

        val matchingTrigger = ruleId?.let { RULE_TRIGGER_MAP[it] } ?: return false
        if (dialog == null || memoryMap == null) return false

        val wasEnabled = isEnabled
        isEnabled = false
        val oldSnapshot = takeSnapshot(memoryMap)
        try {
            FireBest.fire(ruleId, dialog, memoryMap, matchingTrigger)
        } finally {
            isEnabled = wasEnabled
        }
        val newSnapshot = takeSnapshot(memoryMap)

        printMemoryChanges(dialog, oldSnapshot, newSnapshot)

        val option = Misc.replaceTokensFromMemory("\$option", memoryMap)
        if (!option.isNullOrBlank() && option != "\$option") {
            dialog.textPanel?.addParagraph("[Option ran: $option]", Misc.getHighlightColor())
        }

        return false
    }

    private fun takeSnapshot(memoryMap: Map<String, MemoryAPI?>): MutableMap<String, MutableMap<String, Any?>> {
        val snapshot = TreeMap<String, MutableMap<String, Any?>>()
        for ((scope, mem) in memoryMap) {
            if (mem == null) continue
            val entries = TreeMap<String, Any?>()
            for (key in mem.keys) {
                entries[key] = mem.get(key)
            }
            snapshot[scope] = entries
        }
        return snapshot
    }

    private fun formatValue(value: Any?): String {
        return when (value) {
            null -> "null"
            is SectorEntityToken -> value.fullName ?: value.name ?: value.id ?: "entity"
            is PersonAPI -> value.nameString ?: "person"
            else -> value.toString()
        }
    }

    private fun formatEntry(category: String, key: String, value: Any?, isLocal: Boolean): String {
        val cleanCat = category.removePrefix("$")
        val cleanKey = key.removePrefix("$")
        return if (isLocal) {
            "\$$cleanKey = ${formatValue(value)}"
        } else {
            "\$$cleanCat.$cleanKey = ${formatValue(value)}"
        }
    }

    private fun printMemoryChanges(
        dialog: InteractionDialogAPI,
        oldMemory: MutableMap<String, MutableMap<String, Any?>>,
        newMemory: MutableMap<String, MutableMap<String, Any?>>
    ) {
        val categories = linkedSetOf<String>()
        categories.addAll(oldMemory.keys)
        categories.addAll(newMemory.keys)

        val report = StringBuilder()
        for (category in categories) {
            val isLocal = MemKeys.LOCAL == category
            val oldMap = oldMemory[category] ?: emptyMap()
            val newMap = newMemory[category] ?: emptyMap()

            for ((key, oldVal) in oldMap) {
                if (key !in newMap) {
                    report.append("Removed: ")
                        .append(formatEntry(category, key, oldVal, isLocal))
                        .append('\n')
                }
            }
            for ((key, newVal) in newMap) {
                if (key !in oldMap) {
                    report.append("Added: ")
                        .append(formatEntry(category, key, newVal, isLocal))
                        .append('\n')
                } else {
                    val oldVal = oldMap[key]
                    if (newVal != oldVal) {
                        report.append("Changed: ")
                            .append(formatEntry(category, key, newVal, isLocal))
                            .append(" (was ")
                            .append(formatValue(oldVal))
                            .append(")\n")
                    }
                }
            }
        }

        val textPanel = dialog.textPanel ?: return
        val color = Misc.getHighlightColor()
        if (report.isNotEmpty()) {
            textPanel.addParagraph(report.toString().trimEnd(), color)
        } else {
            textPanel.addParagraph("[DebugDialogs] No memory changes detected.", color)
        }
    }
}
