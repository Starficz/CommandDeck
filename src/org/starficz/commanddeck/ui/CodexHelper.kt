package org.starficz.commanddeck.ui

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.ShipVariantAPI
import com.fs.starfarer.api.fleet.FleetMemberAPI
import com.fs.starfarer.api.fleet.FleetMemberType
import com.fs.starfarer.api.impl.codex.CodexDataV2
import org.starficz.commanddeck.actions.FleetActions
import org.starficz.commanddeck.util.ReflectionUtils
import org.starficz.commanddeck.util.ReflectionUtils.getFieldsMatching
import org.starficz.commanddeck.util.ReflectionUtils.getMethodsMatching

/**
 * Safe reflection bridge to Starsector's `CodexDialog` (stable human-readable names only,
 * using [ReflectionUtils] with zero `java.lang.reflect.*` imports or obfuscated symbols).
 */
object CodexHelper {
    private val codexDialogClass: Class<*>? by lazy {
        try {
            Class.forName("com.fs.starfarer.codex2.CodexDialog")
        } catch (_: Throwable) {
            null
        }
    }

    private val showEntryMethod: ReflectionUtils.ReflectedMethod? by lazy {
        try {
            codexDialogClass?.getMethodsMatching(
                name = "show",
                numOfParams = 1,
                parameterTypes = arrayOf(String::class.java)
            )?.singleOrNull()
        } catch (_: Throwable) {
            null
        }
    }

    private val showTempMemberMethod: ReflectionUtils.ReflectedMethod? by lazy {
        try {
            codexDialogClass?.getMethodsMatching(
                name = "showTemp",
                numOfParams = 1,
                parameterTypes = arrayOf(FleetMemberAPI::class.java)
            )?.singleOrNull()
        } catch (_: Throwable) {
            null
        }
    }

    private val showingField: ReflectionUtils.ReflectedField? by lazy {
        try {
            codexDialogClass?.getFieldsMatching(name = "showing")?.singleOrNull()
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Returns true if the vanilla Codex dialog is currently open on screen.
     */
    fun isCodexShowing(): Boolean {
        return try {
            (showingField?.get(null) as? Boolean) == true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Opens the vanilla Codex for a ship hull (or a specific fitted [variant]).
     * Uses `CodexDialog.show(entryId)` for unlocked visible hulls when [variant] is null,
     * and falls back to `CodexDialog.showTemp(transientMember)` for fitted variants or
     * hidden/locked/D-hull/unregistered hulls without leaking the transient member to any fleet.
     */
    fun openShipCodex(hullId: String, variant: ShipVariantAPI? = null): Boolean {
        if (isCodexShowing()) return false
        return try {
            val entryId = CodexDataV2.getShipEntryId(hullId)
            val entry = try {
                CodexDataV2.getEntry(entryId)
            } catch (_: Throwable) {
                null
            }
            if (variant == null && entry != null && entry.isVisible && !entry.isLocked) {
                val method = showEntryMethod ?: return false
                method.invoke(null, entryId)
                true
            } else {
                val resolvedVariant = variant ?: FleetActions.resolvePreviewVariant(hullId, null) ?: return false
                val member = Global.getFactory().createFleetMember(FleetMemberType.SHIP, resolvedVariant.clone())
                member.repairTracker?.cr = 1f
                val method = showTempMemberMethod ?: return false
                method.invoke(null, member)
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Opens the vanilla Codex temporary ship view for an existing [FleetMemberAPI],
     * displaying that ship's exact live fitted loadout.
     */
    fun openFleetMemberCodex(member: FleetMemberAPI): Boolean {
        if (isCodexShowing()) return false
        return try {
            val method = showTempMemberMethod ?: return false
            method.invoke(null, member)
            true
        } catch (_: Throwable) {
            false
        }
    }
}
