package org.starficz.commanddeck

import com.fs.starfarer.api.GameState
import com.fs.starfarer.api.Global
import org.starficz.commanddeck.ui.CodexHelper
import org.starficz.commanddeck.ui.SharedUnlockGuard
import org.starficz.starui.Size
import org.starficz.starui.StarUIBuilder
import org.starficz.starui.StarUIPlugin
import org.starficz.starui.components.Box
import org.starficz.starui.modifier.Modifier
import org.starficz.starui.modifier.onAdvance
import org.starficz.starui.modifier.onKeyDown

/**
 * Registers the campaign-level hotkey listener via StarUILib's campaign UI hook.
 * Handles `Ctrl+Shift+C` both on the campaign map / core tabs (via `onKeyDown`) and while a
 * modal interaction dialog covers `CoreUI` (via debounced edge-triggered fallback in `onAdvance`)
 * so players can open the menu to edit docked colonies or invoke ForceDismissDialog.
 */
object CommandDeckUIPlugin : StarUIPlugin {
    private var chordHeldDuringDialog = false

    override val addPanelToCampaignUI: StarUIBuilder = {
        Box(
            size = Size.fillMaxSize(),
            modifier = Modifier
                .onKeyDown { event ->
                    if (Global.getCurrentState() != GameState.CAMPAIGN) return@onKeyDown
                    if (CodexHelper.isCodexShowing()) return@onKeyDown
                    if (!CommandDeckController.isToggleHotkey(event)) return@onKeyDown
                    event.consume()
                    CommandDeckController.toggle()
                }
                .onAdvance {
                    if (!CommandDeckController.isOpen() && SharedUnlockGuard.isSuppressed) {
                        SharedUnlockGuard.restore()
                    }
                    if (Global.getCurrentState() != GameState.CAMPAIGN) {
                        chordHeldDuringDialog = false
                        return@onAdvance
                    }
                    val dialogOpen = Global.getSector()?.campaignUI?.currentInteractionDialog != null
                    if (!dialogOpen || CommandDeckController.isOpen() || CodexHelper.isCodexShowing()) {
                        chordHeldDuringDialog = CommandDeckController.isToggleHotkeyHeldRaw()
                        return@onAdvance
                    }
                    val heldNow = CommandDeckController.isToggleHotkeyHeldRaw()
                    if (heldNow && !chordHeldDuringDialog && CommandDeckController.canTriggerDebouncedToggle()) {
                        CommandDeckController.open()
                    }
                    chordHeldDuringDialog = heldNow
                }
        )
    }
}
