package org.starficz.commanddeck

import com.fs.starfarer.api.GameState
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.input.InputEventAPI
import org.lwjgl.input.Keyboard
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.ui.CommandDeckShell
import org.starficz.commanddeck.ui.SharedUnlockGuard
import org.starficz.starui.window.StarUILayer
import org.starficz.starui.window.showLayer

/**
 * Transient runtime controller for the Command Deck modal overlay.
 * Never store references to this object or any StarUILayer inside SectorAPI / save data.
 */
object CommandDeckController {
    private const val HOTKEY_DEBOUNCE_NS: Long = 220_000_000L

    @Volatile
    private var hotkeyCode: Int = Keyboard.KEY_C

    @Volatile
    private var hotkeyRequireCtrl: Boolean = true

    @Volatile
    private var hotkeyRequireShift: Boolean = true

    @Volatile
    private var hotkeyRequireAlt: Boolean = false

    @Volatile
    var HOTKEY_LABEL: String = formatHotkeyLabel(Keyboard.KEY_C, true, true, false)
        private set

    private var activeLayer: StarUILayer? = null
    private var lastToggleNanos: Long = 0L

    fun configureHotkey(
        keyCode: Int,
        requireCtrl: Boolean,
        requireShift: Boolean,
        requireAlt: Boolean
    ) {
        hotkeyCode = keyCode
        hotkeyRequireCtrl = requireCtrl
        hotkeyRequireShift = requireShift
        hotkeyRequireAlt = requireAlt
        HOTKEY_LABEL = formatHotkeyLabel(keyCode, requireCtrl, requireShift, requireAlt)
    }

    fun hasActiveModifier(): Boolean = hotkeyRequireCtrl || hotkeyRequireShift || hotkeyRequireAlt

    private fun formatHotkeyLabel(
        keyCode: Int,
        requireCtrl: Boolean,
        requireShift: Boolean,
        requireAlt: Boolean
    ): String {
        if (keyCode == Keyboard.KEY_NONE) return "Unbound"
        val keyName = Keyboard.getKeyName(keyCode)?.takeIf { it.isNotBlank() } ?: "Key$keyCode"
        val parts = ArrayList<String>(4)
        if (requireCtrl) parts.add("Ctrl")
        if (requireShift) parts.add("Shift")
        if (requireAlt) parts.add("Alt")
        parts.add(keyName)
        return parts.joinToString("+")
    }

    fun isOpen(): Boolean = activeLayer?.isOpen == true

    fun isToggleHotkey(event: InputEventAPI): Boolean {
        if (event.isConsumed || event.isRepeat) return false
        val code = hotkeyCode
        if (code == Keyboard.KEY_NONE) return false
        return event.eventValue == code &&
            event.isCtrlDown == hotkeyRequireCtrl &&
            event.isShiftDown == hotkeyRequireShift &&
            event.isAltDown == hotkeyRequireAlt
    }

    fun isToggleHotkeyHeldRaw(): Boolean {
        val code = hotkeyCode
        if (code == Keyboard.KEY_NONE) return false
        val ctrl = Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL)
        val shift = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT)
        val alt = Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU)
        return ctrl == hotkeyRequireCtrl &&
            shift == hotkeyRequireShift &&
            alt == hotkeyRequireAlt &&
            Keyboard.isKeyDown(code)
    }

    fun canTriggerDebouncedToggle(): Boolean {
        val now = System.nanoTime()
        return (now - lastToggleNanos) >= HOTKEY_DEBOUNCE_NS
    }

    fun markHotkeyTriggered() {
        lastToggleNanos = System.nanoTime()
    }

    fun toggle() {
        markHotkeyTriggered()
        if (isOpen()) {
            close()
        } else {
            open()
        }
    }

    fun open() {
        if (Global.getCurrentState() != GameState.CAMPAIGN || Global.getSector() == null) return
        if (isOpen()) return
        markHotkeyTriggered()

        SharedUnlockGuard.suppress()
        var openedLayer: StarUILayer? = null
        try {
            openedLayer = showLayer(
                modal = true,
                dim = 0.6f,
                pause = true,
                closeOnEscape = true,
                onClose = {
                    markHotkeyTriggered()
                    if (activeLayer === openedLayer) {
                        activeLayer = null
                    }
                    CommandDeckState.pendingConfirm.value = null
                    CommandDeckState.showLogDialog.value = false
                    CommandDeckState.pendingFactionPicker.value = null
                    CommandDeckState.pendingPortraitPicker.value = null
                    CommandDeckState.clearActiveSearchField()
                    SharedUnlockGuard.restore()
                }
            ) { layer ->
                CommandDeckShell(layer)
            }
        } catch (t: Throwable) {
            SharedUnlockGuard.restore()
            throw t
        }
        activeLayer = openedLayer
    }

    fun close() {
        markHotkeyTriggered()
        val layer = activeLayer
        activeLayer = null
        CommandDeckState.pendingConfirm.value = null
        CommandDeckState.showLogDialog.value = false
        CommandDeckState.pendingFactionPicker.value = null
        CommandDeckState.pendingPortraitPicker.value = null
        CommandDeckState.clearActiveSearchField()
        try {
            if (layer != null && layer.isOpen) {
                layer.close()
            }
        } finally {
            SharedUnlockGuard.restore()
        }
    }

    fun resetForGameLoad() {
        close()
        SharedUnlockGuard.restore()
        CommandDeckState.resetForGameLoad()
    }
}
