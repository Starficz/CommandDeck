package org.starficz.commanddeck

import com.fs.starfarer.api.Global
import lunalib.lunaSettings.LunaSettings
import lunalib.lunaSettings.LunaSettingsListener
import org.apache.log4j.Logger
import org.lwjgl.input.Keyboard

/**
 * Isolated optional integration with LunaLib settings.
 * Only loaded when Global.getSettings().modManager.isModEnabled("lunalib") is true so Command Deck
 * has zero runtime dependency on LunaLib.
 */
object LunaSettingsBridge : LunaSettingsListener {
    private val LOG: Logger = Logger.getLogger(LunaSettingsBridge::class.java)
    private const val MOD_ID = "command_deck"

    fun init() {
        runCatching {
            applySettings()
            if (!LunaSettings.hasSettingsListenerOfClass(LunaSettingsBridge::class.java)) {
                LunaSettings.addSettingsListener(this)
            }
        }.onFailure {
            LOG.warn("Command Deck: could not initialize optional LunaLib settings: ${it.message}")
        }
    }

    override fun settingsChanged(modID: String) {
        if (modID == MOD_ID) applySettings()
    }

    fun applySettings() {
        val keyCode = LunaSettings.getInt(MOD_ID, "command_deck_openKeybind") ?: Keyboard.KEY_C
        val requireCtrl = LunaSettings.getBoolean(MOD_ID, "command_deck_holdCtrl") ?: true
        val requireShift = LunaSettings.getBoolean(MOD_ID, "command_deck_holdShift") ?: true
        val requireAlt = LunaSettings.getBoolean(MOD_ID, "command_deck_holdAlt") ?: false

        CommandDeckController.configureHotkey(
            keyCode = keyCode,
            requireCtrl = requireCtrl,
            requireShift = requireShift,
            requireAlt = requireAlt
        )
        Global.getLogger(LunaSettingsBridge::class.java).info(
            "Command Deck: applied LunaLib hotkey (${CommandDeckController.HOTKEY_LABEL})"
        )
    }
}
