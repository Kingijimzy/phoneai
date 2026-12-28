package com.phoneai.app

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Stage 6 durable proactive recovery / scheduled-work fallback.
 *
 * Primary Soul observation is event-driven from the connected AccessibilityService.
 * This inexact WorkManager job is a recovery and standing-order fallback after ordinary
 * process death or reboot; Android/HyperOS may defer it for battery policy. It never
 * starts the AccessibilityService or bypasses shared action policy.
 */
internal class OrionProactiveWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {
    override fun doWork(): Result {
        OrionInbox.ctx = applicationContext
        if (!OrionMasterControl.isEnabled(applicationContext)) return Result.success()
        val coreEnabled = runCatching { AgentPolicy.backgroundEnabled(applicationContext, "orion_core") }.getOrDefault(false)
        val proactiveEnabled = runCatching { AgentPolicy.backgroundEnabled(applicationContext, "proactive") }.getOrDefault(false)
        if (!OrionProactivePolicy.shouldRun(coreEnabled, proactiveEnabled)) return Result.success()

        // Keep-alive: if the accessibility service everything rides on has stopped, switch it back on.
        runCatching { OrionServiceRevival.ensure(applicationContext) }
        // Reconcile capability and environment changes even when the owner is not chatting.
        // This is observational only; it does not invoke tools or grant permissions.
        runCatching { OrionCapabilityAwareness.scan(applicationContext) }
        // Local health sensing still runs every heartbeat; unsolicited initiatives must pass the Proactive Gate.
        if (!OrionMasterControl.isEnabled(applicationContext)) return Result.success()
        // Senses and world pulse refresh on the heartbeat (each reads only what Kingi granted), then Orion may speak first.
        runCatching { OrionSenses.refresh(applicationContext) }
        runCatching { OrionWorldPulse.refresh(applicationContext) }
        runCatching { OrionSpontaneity.run(applicationContext) }
        runCatching { OrionMemoryAutoReview.sweep(applicationContext) }
        runCatching { OrionDrainLog.record(applicationContext) }
        runCatching { OrionSelfRefresh.run(applicationContext) }
        runCatching {
            OrionOwnLog.attach(applicationContext)
            val loops = OrionOpenLoops.pending(applicationContext).size
            OrionOwnLog.heartbeat(applicationContext, "refreshed senses and world news, kept up memory; $loops open loop${if (loops == 1) "" else "s"} tracked")
        }
        OrionSoulLifecycle.watcherTick(applicationContext)
        if (!OrionMasterControl.isEnabled(applicationContext)) return Result.success()
        val gate = runCatching { OrionProactiveGate.decide(OrionProactiveGate.gather(applicationContext)) }
            .getOrElse { OrionProactiveGate.Decision(false, 0.0, "gate unavailable: ${it.javaClass.simpleName}") }
        AgentPolicy.log(applicationContext, "soul_watch", "proactive_gate", null,
            "open=${gate.open}; score=${"%.2f".format(gate.score)}; reason=${gate.reason}")
        if (!OrionMasterControl.isEnabled(applicationContext)) return Result.success()
        // Hourly memory compaction runs regardless of the proactive gate: it only rewrites Orion's own summary.
        runCatching { OrionMemoryCompactor.maybeRun(applicationContext) }
        runCatching { OrionConsolidation.run(applicationContext) }
        runCatching { OrionMindBackup.backupIfDue(applicationContext) }
        // Quiet hours and a tired owner close the door on unprompted starts, decided here in code.
        val awake = gate.open && mindAllows(applicationContext) && !runCatching { OrionDisposition.of(applicationContext).quiet }.getOrDefault(false)
        val living = if (awake) runCatching { OrionLivingLoop.tick(applicationContext) }.getOrDefault("") else ""
        val inner = if (awake) runCatching { OrionInnerLife.tick(applicationContext) }.getOrDefault("") else ""
        // Without a prompt: finish one loop Orion already owes Kingi, from a day ago or past due.
        // Bounded to one per tick by OrionResumeTick; it records a journal entry and notifies.
        val resumed = if (awake) runCatching { OrionResumeTick.run(applicationContext) }.getOrDefault("") else ""
        // The watcher's own brain: one real worker run on whatever its sweep found (CI failure, faults, due guesses, a periodic look at everything connected).
        val morning = if (awake) runCatching { OrionWatcherBrief.dueBrief(applicationContext) }.getOrNull() else null
        if (!morning.isNullOrBlank()) runCatching { TelegramBridge.notifyProactive(applicationContext, "Orion morning brief", morning) }
        val watcherThought = if (awake && resumed.isBlank()) runCatching { OrionWatcherBrain.think(applicationContext) }.getOrDefault("") else ""

        return runCatching {
            if (!OrionMasterControl.isEnabled(applicationContext)) return@runCatching Result.success()
            val watcher = SoulEngineWatcher.run(applicationContext, allowUnpromptedInitiative = gate.open)
            val initiativeOccurred = !morning.isNullOrBlank() || living.isNotBlank() || inner.isNotBlank() || watcherThought.isNotBlank() || watcher.action == "chronos_review_suggestion"
            if (gate.open && initiativeOccurred) OrionProactiveGate.recordAction(applicationContext)
            if (initiativeOccurred) runCatching { OrionMindState.noteInitiative(applicationContext) }
            Result.success()
        }.getOrElse {
            AgentPolicy.log(
                applicationContext, "proactive_worker", "watcher_tick", null,
                "bounded watcher failed: " + it.javaClass.simpleName
            )
            if (runAttemptCount < OrionProactivePolicy.MAX_RETRIES) Result.retry() else Result.failure()
        }
    }

    /** Code-level initiative gate: not while he is typing or on a call, not on cooldown, and the strongest drive decides. */
    private fun mindAllows(c: android.content.Context): Boolean = runCatching {
        val now = System.currentTimeMillis()
        val snap = OrionMindState.current(c, now = now)
        val st = OrionEntityEngine.stanceOf(OrionEntityEngine.percept(c, now), snap)
        val typing = runCatching { OrionConversationRepository.get(c).ownerMessagesSince(now - 25_000L, 1).isNotEmpty() }.getOrDefault(false)
        // The stance says whether he reaches out at all; the mind state keeps drives, cooldown and body in order.
        st.initiative != "none" && OrionMindState.mayInitiate(typing, st.situation == OrionEntityEngine.Situation.OCCUPIED, false, now - OrionMindState.lastInitiativeAt(c), snap.drive, snap.energy)
    }.getOrDefault(true)
}

internal object OrionProactivePolicy {
    const val INTERVAL_MINUTES = 15L
    const val FLEX_MINUTES = 5L
    const val MAX_RETRIES = 3

    /** Both the central brain and the separately opt-in proactive pack must be enabled. */
    fun shouldRun(coreEnabled: Boolean, proactiveEnabled: Boolean): Boolean =
        coreEnabled && proactiveEnabled

    /** WorkManager's periodic minimum is 15 minutes; the owner dial controls only this fallback cadence. */
    fun intervalMinutes(requestedMinutes: Int): Long =
        requestedMinutes.coerceIn(INTERVAL_MINUTES.toInt(), 120).toLong()
}

internal object OrionProactiveWork {
    private const val UNIQUE_NAME = "orion_stage6_proactive_heartbeat"

    /** Keep scheduling synchronized with the owner-controlled Core + Proactive switches. */
    fun ensureScheduled(context: Context) = refresh(context)

    fun refresh(context: Context) {
        runCatching {
            val app = context.applicationContext
            if (!OrionMasterControl.isEnabled(app)) {
                WorkManager.getInstance(app).cancelUniqueWork(UNIQUE_NAME)
                return@runCatching
            }
            // Pack switches never cancel the heartbeat; doWork() itself honours them, so turning a pack
            // back on resumes immediately instead of waiting for a re-schedule.
            val interval = OrionProactivePolicy.intervalMinutes(Prefs.watchMinutes(app))
            val flex = minOf(OrionProactivePolicy.FLEX_MINUTES, interval - 1L)
            val request = PeriodicWorkRequestBuilder<OrionProactiveWorker>(
                interval, TimeUnit.MINUTES,
                flex, TimeUnit.MINUTES
            ).addTag(UNIQUE_NAME).build()
            WorkManager.getInstance(app).enqueueUniquePeriodicWork(
                UNIQUE_NAME, ExistingPeriodicWorkPolicy.UPDATE, request
            )
        }.onFailure {
            AgentPolicy.log(
                context.applicationContext, "proactive_worker", "schedule", null,
                "periodic registration unavailable: " + it.javaClass.simpleName
            )
        }
    }
}
