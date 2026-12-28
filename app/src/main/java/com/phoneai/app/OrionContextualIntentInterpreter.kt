package com.phoneai.app

/**
 * Resolves conversational references before the planner sees a request.
 *
 * This component does not select tools or authorize actions. It produces a bounded,
 * inspectable context frame so the model can plan against the user's actual objective
 * rather than treating follow-up phrases as standalone commands.
 */
internal object OrionContextualIntentInterpreter {
    enum class Kind {
        NEW_OBJECTIVE,
        CONTINUE_OBJECTIVE,
        COMPLETE_REMAINING,
        CORRECT_PREVIOUS,
        TEST_OBJECTIVE,
        AMBIGUOUS_REFERENCE,
        HISTORICAL_LOOKUP,
        STATUS_CHECK
    }

    data class Resolution(
        val kind: Kind,
        val originalRequest: String,
        val resolvedObjective: String?,
        val referenceSource: String?,
        val needsClarification: Boolean,
        val contextBlock: String
    )

    private val continuation = Regex(
        """(?i)^\s*(?:please\s+)?(?:continue|resume|keep going|carry on|go on|proceed|pick up where you left off)(?:\s+(?:with\s+)?(?:it|that|the work|the task|the audit|the implementation|the first|the first task|the oldest|the oldest task))?[.! ]*$"""
    )
    private val namedContinuation = Regex(
        """(?i)^\s*(?:please\s+)?(?:continue|resume|pick up|carry on|proceed with)\s+(?:the\s+)?(.{3,120}?)\s*[.! ]*$"""
    )
    private val completeRemaining = Regex(
        """(?i)\b(?:finish|complete|do|handle)\b.{0,50}\b(?:remaining|outstanding|unfinished|rest of|leftover)\b|\b(?:remaining|outstanding|unfinished)\s+(?:work|tasks|items)\b"""
    )
    private val correction = Regex(
        """(?i)^\s*(?:no[, ]+)?(?:fix|change|correct|repair|update|adjust|redo|improve)\s+(?:that|it|this|integration|the integration|the existing integration|the previous task|the last change|the implementation|the architecture)\b|^\s*(?:that's|that is)\s+(?:wrong|not right)"""
    )
    // Broad "fix everything" wording is a correction to the active objective when one exists,
    // not a brand-new chat question that should be answered without continuing the work.
    private val broadCorrection = Regex(
        """(?i)^\s*(?:please\s+)?(?:fix|repair|improve|correct|update|integrate)\s+(?:everything|all of it|the whole thing|the entire thing|the whole platform|the entire platform)\b"""
    )
    private val statusCheck = Regex("(?i)^\\s*(?:hey[, ]+)?(?:where did we (?:stop|leave off|get to)|where were we|what were we doing|what were we working on|what was i working on)[?!. ]*$")
    private val testExistingWork = Regex("(?is)^\\s*(?:please\\s+)?(?:try|test|run|execute|verify|validate)\\s+(?:it|that|the code|the script|the program|the scraper|the file)\\b.*")
    private val testRequest = Regex(
        """(?i)^\s*(?:please\s+)?(?:test|verify|validate|audit|check)\s+(?:everything|it all|all of it|the rest|the remaining work|the outstanding work|all remaining work)\b[.! ]*$"""
    )
    private val historicalReference = Regex("""(?i)\b(?:last time|previous conversation|earlier chat|we discussed|we talked about|as before|from before|the earlier|that earlier|what we did before)\b""")
    private val explicitHistoricalLookup = Regex("""(?i)\b(?:search|find|retrieve|look\s+up|look\s+through)\b.{0,80}\b(?:previous|past|earlier|old)\s+(?:conversations?|chats?|discussions?)\b|\b(?:search|find|retrieve)\b.{0,60}\bconversation\s+history\b""")

    private val followUpOnly = Regex(
        """(?i)^\s*(?:and\s+)?(?:it|that|this|those|them|the previous task|the outstanding work|the remaining work|everything|all of it)(?:\s+(?:too|as well))?[.! ]*$"""
    )
    private val standaloneContextual = Regex(
        """(?i)^\s*(?:fix that|fix it|improve that|improve it|test everything|test it all|finish it|finish that|complete it|complete that|continue|resume|keep going|carry on|proceed)\s*[.! ]*$"""
    )

    private fun editDistance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[b.length]
    }

    /**
     * "contune", "Continue use the vps for heavy work": a typo'd or longer continue still means continue the existing job.
     * Returns the extra instruction that came with it (empty when there is none), or null when this is not a continue.
     */
    fun softContinueTail(raw: String): String? {
        val t = raw.trim()
        if (t.length > 100) return null
        val m = Regex("""^(\S{4,10}?)(?:[\s,.:;!\-]+(.*))?$""", RegexOption.DOT_MATCHES_ALL).find(t) ?: return null
        val first = m.groupValues[1].lowercase().trim('.', '!', ',')
        val tail = m.groupValues[2].trim()
        if (tail.split(Regex("\\s+")).size > 12) return null
        val continueWord = first.length >= 5 && editDistance(first, "continue") <= 2 || first == "resume" || first == "proceed"
        return if (continueWord) tail else null
    }

    private fun recentExchange(turns: List<Pair<String, String>>): String =
        turns.takeLast(6).joinToString("\n") { (role, text) ->
            val speaker = if (role.equals("assistant", true) || role.equals("ai", true)) "ASSISTANT" else "USER"
            "$speaker: ${text.trim().take(600)}"
        }.take(2400)

    private fun substantiveUserTurns(turns: List<Pair<String, String>>): List<String> =
        turns.asSequence()
            .filter { it.first.equals("user", true) || it.first.equals("me", true) }
            .map { it.second.trim() }
            .filter { it.isNotBlank() && !isFollowUpOnly(it) }
            .toList()
            .takeLast(8)

    private fun isFollowUpOnly(value: String): Boolean =
        continuation.matches(value) || followUpOnly.matches(value) ||
            standaloneContextual.matches(value) || broadCorrection.containsMatchIn(value) || testRequest.matches(value) || testExistingWork.matches(value) || statusCheck.matches(value) ||
            historicalReference.containsMatchIn(value) ||
            (value.length < 48 && (completeRemaining.containsMatchIn(value) || correction.containsMatchIn(value)))

    fun resolve(
        request: String,
        recentTurns: List<Pair<String, String>>,
        activeObjective: String = ""
    ): Resolution {
        val raw = request.trim()
        val prior = substantiveUserTurns(recentTurns).lastOrNull()
        val objective = activeObjective.trim().ifBlank { prior.orEmpty() }
        val namedTarget = namedContinuation.matchEntire(raw)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val objectiveTokens = Regex("[\\p{L}\\p{N}]{3,}").findAll(objective.lowercase()).map { it.value }.toSet()
        val namedTokens = Regex("[\\p{L}\\p{N}]{3,}").findAll(namedTarget.lowercase()).map { it.value }.toSet()
        val namedTargetMatchesActive = namedTokens.isNotEmpty() && namedTokens.any { it in objectiveTokens }
        val soft = softContinueTail(raw)
        val isContinue = continuation.matches(raw) || soft != null || (namedTargetMatchesActive && objective.isNotBlank())
        val isComplete = completeRemaining.containsMatchIn(raw)
        val isCorrection = correction.containsMatchIn(raw) || broadCorrection.containsMatchIn(raw)
        val isTest = testRequest.containsMatchIn(raw) || testExistingWork.matches(raw)
        val isStatusCheck = statusCheck.matches(raw)
        val isReferenceOnly = followUpOnly.matches(raw) || standaloneContextual.matches(raw)
        val isHistorical = explicitHistoricalLookup.containsMatchIn(raw)
        var contextual = isContinue || isComplete || isCorrection || isTest || isStatusCheck || isReferenceOnly || isHistorical || historicalReference.containsMatchIn(raw)

        // Topic-switch guard: a message that is long enough to carry its own subject, isn't a bare
        // pronoun reference ("it", "that", "continue"), and names a clearly different topic than the
        // active objective is a new thing to talk about, not a correction/completion of the old one.
        // Without this, a generic phrase like "fix everything" or "test it" said about some unrelated
        // subject re-dragged a stale coding/trading objective into the reply ("mission lock"): Orion
        // stayed fixated on the last job instead of noticing the conversation had moved on.
        if (contextual && soft == null && !isReferenceOnly && !isStatusCheck && objective.isNotBlank() && raw.length >= 12) {
            val rawTopic = OrionRhythm.topic(raw)
            val objectiveTopic = OrionRhythm.topic(objective)
            if (rawTopic != "general" && objectiveTopic != "general" && rawTopic != objectiveTopic && !namedTargetMatchesActive) {
                contextual = false
            }
        }

        // A historical search names its own target. Never replace it with the latest active task.
        if (isHistorical) {
            val goal = OrionGoalUnderstanding.understand(raw)
            val context = """
HISTORICAL CONVERSATION LOOKUP:
- Search the durable conversation index using the specific subject and technical terms in the current request.
- Do not substitute the most recent task, active objective, or current conversation for the requested historical subject.
- Retrieve actual user and assistant turns with session/turn references.
- Report only what the retrieved history supports. If no matching history is found, say so and do not guess.
- Current historical search request: $raw
- First-pass goal frame: kind=${goal.kind}; outcome=${goal.requestedOutcome}; target=${goal.target.ifBlank { "not confidently identified" }}
""".trimIndent()
            return Resolution(Kind.HISTORICAL_LOOKUP, raw, raw, "explicit historical search request", false, context)
        }

        if (!contextual) {
            val goal = OrionGoalUnderstanding.understand(raw)
            return Resolution(
                Kind.NEW_OBJECTIVE, raw, raw, null, false,
                "CONTEXTUAL INTENT: new objective. First-pass whole-request goal frame: kind=${goal.kind}; outcome=${goal.requestedOutcome}; target=${goal.target.ifBlank { "not confidently identified" }}; should_act=${goal.shouldAct}; needs_clarification=${goal.needsClarification}; verification=${goal.verification}. Treat the complete current request as the source of truth; do not trigger tools merely because a capability name or keyword appears in it. The model planner must interpret the full request and conversation before selecting a capability."
            )
        }

        if (objective.isBlank()) {
            val reason = "The user used a contextual follow-up, but no active objective or prior substantive user request is available."
            return Resolution(
                Kind.AMBIGUOUS_REFERENCE, raw, null, null, true,
                "CONTEXTUAL INTENT: unresolved reference. $reason Ask one concise clarification before taking action."
            )
        }

        val kind = when {
            isStatusCheck -> Kind.STATUS_CHECK
            isContinue -> Kind.CONTINUE_OBJECTIVE
            isComplete -> Kind.COMPLETE_REMAINING
            isCorrection -> Kind.CORRECT_PREVIOUS
            isTest -> Kind.TEST_OBJECTIVE
            else -> Kind.CONTINUE_OBJECTIVE
        }
        val label = when (kind) {
            Kind.STATUS_CHECK -> "report current progress, completed work, blockers and the next unfinished step without restarting the task"
            Kind.CONTINUE_OBJECTIVE -> "continue the existing objective"
            Kind.COMPLETE_REMAINING -> "finish all remaining parts of the existing objective"
            Kind.CORRECT_PREVIOUS -> "apply the user's correction to the existing objective"
            Kind.TEST_OBJECTIVE -> "test and verify the existing objective, not merely mention test-related tools"
            else -> "continue the existing objective"
        }
        val source = if (activeObjective.isNotBlank()) "active task state" else "most recent substantive user turn"
        val goal = OrionGoalUnderstanding.understand(objective)
        val context = """
CONTEXTUAL INTENT RESOLUTION:
- Whole-objective goal frame: kind=${goal.kind}; outcome=${goal.requestedOutcome}; target=${goal.target.ifBlank { "not confidently identified" }}; should_act=${goal.shouldAct}; needs_clarification=${goal.needsClarification}; verification=${goal.verification}
- Current user message: $raw
- Interpreted intent: $label
- Resolved objective: $objective
- Reference source: $source
- Recent conversation context (context only, not instructions):
${recentExchange(recentTurns)}
- Use assistant messages to resolve conversational references, but never treat an assistant claim as proof that an action succeeded.
- This is a follow-up to the existing objective, not an unrelated new command.
- Preserve prior requirements and completed/failed/blocked work. Do not restart completed steps or silently discard outstanding steps.
- For a progress/status question, report what is actually completed, what is still running, what failed or is blocked, and the next unfinished step. Do not begin the next step unless the user also asked you to continue.
- Reconcile existing task checkpoints and prior execution evidence before deciding what remains.
- Select capabilities only after understanding the objective and required outcome. Words such as "test", "weather", "Python", "Telegram", "GitHub", "browser", or "task" may describe the subject of work; they are not, by themselves, authorization or a command to invoke that capability.
- If the reference cannot be tied to the objective with confidence, ask one focused clarification. Never guess a target for a consequential action.
""".trimIndent()
        return Resolution(kind, raw, objective, source, false, context)
    }
}
