package org.starficz.commanddeck.state

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.econ.MarketAPI
import com.fs.starfarer.api.impl.campaign.ids.Factions
import com.fs.starfarer.api.impl.campaign.rulecmd.CommandDeckDebugDialogs
import com.fs.starfarer.api.ui.TextFieldAPI
import com.fs.starfarer.api.ui.UIPanelAPI
import org.lwjgl.input.Keyboard
import org.starficz.starui.UIState
import org.starficz.starui.find
import java.awt.Color
import java.lang.ref.WeakReference

enum class CommandDeckTab(
    val label: String,
    val shortcutKey: Int,
    val shortcutDigit: Int
) {
    PLAYER("Player", Keyboard.KEY_1, 1),
    FLEET("Fleet", Keyboard.KEY_2, 2),
    CARGO("Cargo", Keyboard.KEY_3, 3),
    OFFICERS("Officers", Keyboard.KEY_4, 4),
    COLONIES("Colonies", Keyboard.KEY_5, 5),
    SECTOR("Sector", Keyboard.KEY_6, 6),
    FACTIONS("Factions", Keyboard.KEY_7, 7),
    WORLD("World", Keyboard.KEY_8, 8);

    companion object {
        fun fromShortcutKey(keyCode: Int): CommandDeckTab? = entries.firstOrNull { it.shortcutKey == keyCode }
    }
}

data class ActionLogEntry(
    val timestamp: String,
    val summary: String,
    val isError: Boolean = false
)

data class PendingConfirm(
    val message: String,
    val highlightTerms: List<Pair<String, Color>> = emptyList(),
    val consequence: String? = null,
    val confirmLabel: String = "Confirm",
    val onConfirm: () -> Unit
)

data class PendingFactionPicker(
    val title: String,
    val allowAllOption: Boolean = false,
    val includeHidden: Boolean = false,
    val selectedFactionId: String? = null,
    val onSelect: (String?) -> Unit
)

data class PendingPortraitPicker(
    val title: String,
    val currentSprite: String?,
    val contextFactionId: String? = null,
    val onSelect: (String) -> Unit
)

/**
 * Transient global UI state for the Command Deck.
 * Never store references to this object or any UIState inside SectorAPI / XStream save data.
 */
object CommandDeckState {
    val activeTab: UIState<CommandDeckTab> = UIState(CommandDeckTab.PLAYER)
    val revision: UIState<Int> = UIState(0)
    val lastStatus: UIState<String> = UIState("Ready.")
    val lastStatusIsError: UIState<Boolean> = UIState(false)
    val actionLog: UIState<List<ActionLogEntry>> = UIState(emptyList())
    val showLogDialog: UIState<Boolean> = UIState(false)
    val pendingConfirm: UIState<PendingConfirm?> = UIState(null)
    val pendingFactionPicker: UIState<PendingFactionPicker?> = UIState(null)
    val factionPickerSearch: UIState<String> = UIState("")
    val factionPickerShowHidden: UIState<Boolean> = UIState(false)
    val pendingPortraitPicker: UIState<PendingPortraitPicker?> = UIState(null)
    val portraitPickerPool: UIState<String> = UIState("standard")
    val portraitPickerGender: UIState<String> = UIState("all")

    private var activeSearchFieldRef: WeakReference<TextFieldAPI>? = null
    private var factionPickerSearchFieldRef: WeakReference<TextFieldAPI>? = null

    fun bumpRevision() {
        revision.value = revision.peek() + 1
    }

    fun selectTab(tab: CommandDeckTab) {
        if (activeTab.peek() != tab) {
            activeSearchFieldRef = null
            activeTab.value = tab
        }
    }

    fun registerActiveSearchField(field: TextFieldAPI) {
        activeSearchFieldRef = WeakReference(field)
    }

    fun registerFactionPickerSearchField(field: TextFieldAPI) {
        factionPickerSearchFieldRef = WeakReference(field)
    }

    fun clearActiveSearchField() {
        activeSearchFieldRef = null
        factionPickerSearchFieldRef = null
    }

    fun focusActiveSearchField(root: UIPanelAPI): Boolean {
        val field = activeSearchFieldRef?.get() ?: return false
        val isAttachedAndShown = try {
            root.find { it.component === field && it.isShown } != null
        } catch (_: Throwable) {
            false
        }
        if (!isAttachedAndShown) {
            activeSearchFieldRef = null
            return false
        }
        return try {
            field.grabFocus(true)
            true
        } catch (_: Throwable) {
            activeSearchFieldRef = null
            false
        }
    }

    fun focusFactionPickerSearchField(root: UIPanelAPI): Boolean {
        val field = factionPickerSearchFieldRef?.get() ?: return false
        val isAttachedAndShown = try {
            root.find { it.component === field && it.isShown } != null
        } catch (_: Throwable) {
            false
        }
        if (!isAttachedAndShown) {
            factionPickerSearchFieldRef = null
            return false
        }
        return try {
            field.grabFocus(true)
            true
        } catch (_: Throwable) {
            factionPickerSearchFieldRef = null
            false
        }
    }

    fun resetForGameLoad() {
        activeTab.value = CommandDeckTab.PLAYER
        revision.value = 0
        lastStatus.value = "Ready."
        lastStatusIsError.value = false
        actionLog.value = emptyList()
        showLogDialog.value = false
        pendingConfirm.value = null
        pendingFactionPicker.value = null
        factionPickerSearch.value = ""
        factionPickerShowHidden.value = false
        pendingPortraitPicker.value = null
        portraitPickerPool.value = "standard"
        portraitPickerGender.value = "all"
        activeSearchFieldRef = null
        factionPickerSearchFieldRef = null
        CommandDeckDebugDialogs.isEnabled = false
        CommandDeckHooks.runResetCallbacks()
    }
}

/**
 * Unified feedback channel for all command actions: updates the in-panel footer status line,
 * appends to the 50-entry session log, and bumps [CommandDeckState.revision].
 */
object CommandDeckFeedback {
    private const val MAX_LOG_ENTRIES = 50

    fun reportSuccess(msg: String) {
        record(msg, isError = false)
    }

    fun reportError(msg: String) {
        record(msg, isError = true)
    }

    fun confirm(
        message: String,
        highlightTerms: List<Pair<String, Color>> = emptyList(),
        consequence: String? = null,
        confirmLabel: String = "Confirm",
        onConfirm: () -> Unit
    ) {
        CommandDeckState.pendingConfirm.value = PendingConfirm(
            message = message,
            highlightTerms = highlightTerms,
            consequence = consequence,
            confirmLabel = confirmLabel,
            onConfirm = onConfirm
        )
    }

    fun pickFaction(
        title: String = "Select Faction",
        allowAllOption: Boolean = false,
        includeHidden: Boolean = false,
        selectedFactionId: String? = null,
        onSelect: (String?) -> Unit
    ) {
        CommandDeckState.factionPickerSearch.value = ""
        CommandDeckState.factionPickerShowHidden.value = includeHidden
        CommandDeckState.pendingFactionPicker.value = PendingFactionPicker(
            title = title,
            allowAllOption = allowAllOption,
            includeHidden = includeHidden,
            selectedFactionId = selectedFactionId,
            onSelect = onSelect
        )
    }

    fun pickPortrait(
        title: String = "Select Portrait",
        currentSprite: String? = null,
        contextFactionId: String? = null,
        onSelect: (String) -> Unit
    ) {
        val defaultPool = if (!contextFactionId.isNullOrBlank() && contextFactionId != Factions.PLAYER) {
            "faction"
        } else {
            "standard"
        }
        CommandDeckState.portraitPickerPool.value = defaultPool
        CommandDeckState.portraitPickerGender.value = "all"
        CommandDeckState.pendingPortraitPicker.value = PendingPortraitPicker(
            title = title,
            currentSprite = currentSprite,
            contextFactionId = contextFactionId,
            onSelect = onSelect
        )
    }

    private fun record(msg: String, isError: Boolean) {
        CommandDeckState.lastStatus.value = msg
        CommandDeckState.lastStatusIsError.value = isError

        val ts = currentTimestamp()
        val existing = CommandDeckState.actionLog.peek()
        val updated = (existing + ActionLogEntry(timestamp = ts, summary = msg, isError = isError))
            .takeLast(MAX_LOG_ENTRIES)
        CommandDeckState.actionLog.value = updated
        CommandDeckState.bumpRevision()
    }

    private fun currentTimestamp(): String {
        val clock = Global.getSector()?.clock
        return clock?.shortDate ?: "Campaign"
    }
}

/**
 * Decoupled cross-tab callback registry wiring shell quick-actions, cross-tab navigation,
 * and persistent cheat restoration.
 */
object CommandDeckHooks {
    var onResupplyAndRepair: (() -> Unit)? = null
    var onOpenStorage: (() -> Unit)? = null
    var onGoHome: (() -> Unit)? = null
    var canGoHomeReason: (() -> String?)? = null
    var onOpenMarket: ((MarketAPI) -> Unit)? = null
    var onRespecPlayer: (() -> Unit)? = null
    var onGameLoadRestore: (() -> Unit)? = null

    private val resetCallbacks = mutableListOf<() -> Unit>()

    fun registerResetCallback(callback: () -> Unit) {
        if (callback !in resetCallbacks) {
            resetCallbacks.add(callback)
        }
    }

    internal fun runResetCallbacks() {
        for (callback in resetCallbacks.toList()) {
            try {
                callback()
            } catch (t: Throwable) {
                Global.getLogger(CommandDeckHooks::class.java).error("Reset callback failed", t)
            }
        }
    }
}
