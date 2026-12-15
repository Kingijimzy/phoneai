package com.phoneai.app

/**
 * The half of the route ledger that was missing.
 *
 * OrionRouteLedger could already say "click_text has worked once in forty-three tries on this device",
 * but the only thing that read it ran *after* a call had already failed. So the number arrived as a
 * post-mortem and never influenced the choice. That is the mechanical reason Orion "knows a lot and
 * does little": the evidence was there and the decision was made without it.
 *
 * This sits in front of dispatch instead. It does not keyword-match and it does not blacklist: a route
 * graded unreliable gets one attempt per command, because a fresh attempt is real new evidence, and a
 * second attempt on a route this device has already measured as a bad bet is refused outright with the
 * reason and the better options, so the model has to change approach rather than retry.
 *
 * Pure and cheap: no storage, no model call.
 */
internal object OrionRouteGuard {

    /** A stated reason to refuse, or null to let the call through. */
    data class Verdict(val blocked: Boolean, val message: String) {
        val allowed: Boolean get() = !blocked
    }

    private val PASS = Verdict(false, "")

    /** Blind repeats before a measured-bad route is refused, and only when a better route exists. */
    const val REFUSE_AFTER = 3

    /**
     * @param grade      this device's measured grade for the route
     * @param attempts   how many times the route was already called in this command
     * @param substitutes reliable routes to reach for instead, best first
     */
    fun judge(grade: OrionRouteLedger.Grade, attempts: Int, substitutes: List<String>): Verdict {
        // Only measured-bad routes are guarded. UNPROVEN is not evidence against a route, and a
        // MIXED route is still worth trying; blocking either would be superstition, not arithmetic.
        if (grade != OrionRouteLedger.Grade.UNRELIABLE) return PASS
        // One attempt per command is allowed on purpose: the ledger is a record of the past, and a
        // changed device, a granted permission or a better argument set can make a dead route live.
        if (attempts < REFUSE_AFTER) return PASS
        // With nothing better to offer, refusing is pure obstruction: let him keep working the route he has.
        if (substitutes.isEmpty()) return PASS
        val instead = "Use one of these instead: ${substitutes.joinToString(", ")}."
        return Verdict(
            true,
            "ROUTE GUARD: refusing this call. The route ledger for this device has this route as a " +
                "measured bad bet, and it has already been tried in this command. Repeating it will " +
                "produce the same failure. $instead"
        )
    }

    /**
     * Lifetime totals describe the past; the newest outcome describes now. A route whose latest call succeeded (or
     * whose credential was replaced after its last failure) is live again, however many old failures it carries.
     */
    fun currentGrade(grade: OrionRouteLedger.Grade, stat: OrionToolHealth.Stat?): OrionRouteLedger.Grade =
        if (grade == OrionRouteLedger.Grade.UNRELIABLE && stat != null && stat.streak == 0 && stat.lastOkAt >= stat.lastFailAt && stat.lastOkAt > 0)
            OrionRouteLedger.Grade.MIXED else grade

    /** The substitutes offered to the model, best-first, excluding the route being guarded. */
    fun substitutes(all: Map<String, OrionToolHealth.Stat>, tool: String): List<String> =
        OrionRouteLedger.reliable(all).map { it.tool }.filter { it != tool }.take(3)
}
