package org.starficz.commanddeck.scripts

import com.fs.starfarer.api.EveryFrameScript
import com.fs.starfarer.api.Global
import org.starficz.commanddeck.CommandDeckController
import org.starficz.commanddeck.state.CommandDeckFeedback

/**
 * XStream-safe transient 1-frame [EveryFrameScript] helper for actions that must run on the
 * campaign thread after the modal cheat menu layer has closed (for example OpenMarket, remote
 * Storage, or arming Kill click-to-destroy mode).
 *
 * Always attached with `SectorAPI.addTransientScript` so it is never serialized into save files.
 */
object DeferredDialogScript {
    fun scheduleAfterClose(delayFrames: Int = 1, action: () -> Unit) {
        CommandDeckController.close()
        schedule(delayFrames = delayFrames, action = action)
    }

    fun schedule(delayFrames: Int = 1, action: () -> Unit) {
        val sector = Global.getSector()
        if (sector == null) {
            CommandDeckFeedback.reportError("No active campaign sector.")
            return
        }
        sector.addTransientScript(RunnerScript(delayFrames.coerceAtLeast(1), action))
    }

    private class RunnerScript(
        private var remainingFrames: Int,
        private val action: () -> Unit
    ) : EveryFrameScript {
        private var done = false

        override fun isDone(): Boolean = done

        override fun runWhilePaused(): Boolean = true

        override fun advance(amount: Float) {
            if (done) return
            val sector = Global.getSector()
            if (sector != null && sector.isFastForwardIteration) return
            if (remainingFrames > 0) {
                remainingFrames--
                return
            }
            done = true
            try {
                action()
            } catch (t: Throwable) {
                Global.getLogger(DeferredDialogScript::class.java).error("Deferred campaign action failed", t)
                CommandDeckFeedback.reportError("Action failed: ${t.message ?: t.javaClass.simpleName}")
            }
        }
    }
}
