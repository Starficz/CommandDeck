package org.starficz.commanddeck.ui

import com.fs.starfarer.api.impl.SharedUnlockData
import org.starficz.commanddeck.util.ReflectionUtils
import org.starficz.commanddeck.util.ReflectionUtils.getFieldsMatching

/**
 * Temporarily swaps [SharedUnlockData]'s static `instance` with a read-through, write-suppressing
 * wrapper while Command Deck is open so hovering vanilla tooltips (ships, commodities, weapons,
 * fighter wings, special items, active colony industries) or opening the Codex from Command Deck
 * never mutates `saves/common/core_shared_unlocks.json` or spawns `CodexUpdateIntel`.
 *
 * Uses [ReflectionUtils] on the public API class [SharedUnlockData] (`instance` field) with zero
 * obfuscated names and zero `java.lang.reflect.*` imports.
 */
object SharedUnlockGuard {
    private val instanceField: ReflectionUtils.ReflectedField? by lazy {
        try {
            SharedUnlockData::class.java
                .getFieldsMatching(name = "instance", searchSuperclass = false)
                .singleOrNull()
        } catch (_: Throwable) {
            null
        }
    }

    private var savedReal: SharedUnlockData? = null

    val isSuppressed: Boolean
        get() = savedReal != null

    /**
     * Idempotently installs the read-through suppression wrapper.
     */
    fun suppress() {
        if (savedReal != null) return
        val field = instanceField ?: return
        try {
            val real = SharedUnlockData.get()
            if (real is SuppressedSharedUnlockData) return
            savedReal = real
            field.set(null, SuppressedSharedUnlockData(real))
        } catch (_: Throwable) {
            savedReal = null
        }
    }

    /**
     * Idempotently restores the original [SharedUnlockData] singleton.
     */
    fun restore() {
        val real = savedReal ?: return
        savedReal = null
        val field = instanceField ?: return
        try {
            field.set(null, real)
        } catch (_: Throwable) {
            // Ignore restore errors during shutdown or unexpected state transitions.
        }
    }

    private class SuppressedSharedUnlockData(
        private val delegate: SharedUnlockData
    ) : SharedUnlockData() {
        override fun getSet(key: String?): MutableSet<String> {
            val source = delegate.getSet(key)
            return if (source != null) LinkedHashSet(source) else LinkedHashSet()
        }

        override fun doesSetContain(key: String?, value: String?): Boolean =
            delegate.doesSetContain(key, value)

        override fun addToSet(key: String?, value: String?): Boolean = false

        override fun reportPlayerAwareOfThing(
            thingId: String?,
            setId: String?,
            codexEntryId: String?,
            withSave: Boolean
        ): Boolean = false

        override fun checkIfImageIsIllustrationAndMakeAware(spriteName: String?) {
            // No-op while Command Deck is open.
        }

        override fun saveIfNeeded() {
            // No-op while Command Deck is open.
        }

        override fun loadIfNeeded() {
            // No-op while Command Deck is open.
        }

        override fun optBoolean(key: String?, defaultValue: Boolean): Boolean =
            delegate.optBoolean(key, defaultValue)

        override fun setBoolean(key: String?, value: Boolean) {
            // No-op while Command Deck is open.
        }

        override fun optFloat(key: String?, defaultValue: Float): Float =
            delegate.optFloat(key, defaultValue)

        override fun setFloat(key: String?, value: Float) {
            // No-op while Command Deck is open.
        }

        override fun optInt(key: String?, defaultValue: Int): Int =
            delegate.optInt(key, defaultValue)

        override fun setInt(key: String?, value: Int) {
            // No-op while Command Deck is open.
        }

        override fun optString(key: String?, defaultValue: String?): String? =
            delegate.optString(key, defaultValue)

        override fun setString(key: String?, value: String?) {
            // No-op while Command Deck is open.
        }

        override fun unset(key: String?) {
            // No-op while Command Deck is open.
        }
    }
}
