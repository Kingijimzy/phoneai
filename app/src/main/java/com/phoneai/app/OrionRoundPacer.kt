package com.phoneai.app

/**
 * Efficiency awareness for one command. Identical-call guards already stop exact repeats; what they miss is
 * "going around": many different calls that never converge. This only reports the facts (rounds used, how
 * many failed, whether something deliverable already exists) once the run is long enough to matter, and
 * leaves the decision to Orion — evidence, not a script. It stays silent for the first 30 rounds and for any run that is
 * mostly succeeding, because hurrying a project that is going well is what produced half-built work.
 */
internal object OrionRoundPacer {
    const val QUIET_ROUNDS = 30

    fun note(round: Int, failedRounds: Int, deliverableBuilt: Boolean): String {
        if (round < QUIET_ROUNDS) return ""
        // A big build is many rounds that work. Only a run that mostly fails is going around; a healthy one is never hurried.
        if (failedRounds * 10 < round * 4) return ""
        val facts = "round $round on this one request, $failedRounds of them failed" +
            if (deliverableBuilt) ", and something Kingi can look at already exists" else ", and nothing deliverable exists yet"
        val ask = if (deliverableBuilt)
            "Present what exists now; then say the one thing still wrong and whether it is worth the detour."
        else
            "Decide now: the single move most likely to finish it, or tell Kingi the one blocker and what you need."
        return "\nPACE (evidence, your call): $facts. $ask Do not start a new side problem."
    }
}
