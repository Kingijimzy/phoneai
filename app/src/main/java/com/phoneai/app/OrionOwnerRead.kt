package com.phoneai.app

/**
 * How the owner's message lands, scored rather than keyword-gated: what kind of message it is, how much tension is in it, and whether he
 * is repeating himself. The score is an input to Orion's state and stance. It never switches a feature on or off.
 */
internal object OrionOwnerRead {
    enum class Kind { QUESTION, TASK, CORRECTION, VENT, CHAT }

    data class Read(val kind: Kind, val tension: Double, val repeated: Boolean) {
        val tense: Boolean get() = tension >= 0.5
    }

    private val angryMarks = listOf("😡", "😠", "🤬", "😤", "🙄", "😩", "😫", "🤦", "💢")
    private val strainWords = Regex("""(?i)\b(stop|again|still|tired|stupid|useless|wast(?:e|ing)|nonsense|annoy\w*|frustrat\w*|fed up|how many times|looping|loop|not what i|never (?:said|asked)|you (?:keep|always|never)|pointless|ridiculous|waste)\b""")
    private val correctionWords = Regex("""(?i)(\bi (?:said|told you|asked|didn'?t say|did not say)\b|\bdidn'?t (?:say|ask)\b|\bnot what i\b|\bthat'?s not\b|\bwhy did(?:n'?t)? you\b|\bwhy (?:are|is) (?:you|it)\b|\byou (?:should have|were supposed)\b|\bwrong\b|\bi never\b)""")
    private val taskVerb = Regex("""(?i)\b(build|create|make|fix|install|write|upgrade|find|check|open|send|rebuild|run|set ?up|download|delete|add|remove|develop|design|deploy|convert|test|launch|start|stop|continue|finish|improve|update|re-?engineer|port|connect|move|copy|clean|search|play|call|schedule)\b""")
    private val questionStart = Regex("""(?i)^\s*(?:just\s+)?(what|why|how|who|when|where|which|is|are|does|do|did|was|were|tell|explain|describe|show me|list)\b""")

    private fun words(s: String): Set<String> = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 }.toSet()

    fun read(message: String, previous: List<String> = emptyList()): Read {
        val m = message.trim()
        val marks = angryMarks.sumOf { mark -> m.split(mark).size - 1 }
        val strain = strainWords.findAll(m).count()
        val bangs = Regex("[!?]{2,}").findAll(m).count()
        val letters = m.filter { it.isLetter() }
        val shouting = letters.length > 12 && letters.count { it.isUpperCase() }.toDouble() / letters.length > 0.5
        val mine = words(m)
        val repeated = mine.size >= 3 && previous.takeLast(5).any { p ->
            val theirs = words(p)
            theirs.isNotEmpty() && mine.intersect(theirs).size.toDouble() / minOf(mine.size, theirs.size) >= 0.6
        }
        var tension = minOf(marks, 2) * 0.35 + minOf(strain, 3) * 0.2 + minOf(bangs, 2) * 0.1 + (if (shouting) 0.2 else 0.0) + (if (repeated) 0.25 else 0.0)
        tension = tension.coerceIn(0.0, 1.0)
        val corrects = correctionWords.containsMatchIn(m)
        val hasTask = taskVerb.containsMatchIn(m)
        val kind = when {
            corrects -> Kind.CORRECTION
            tension >= 0.7 && !hasTask -> Kind.VENT
            questionStart.containsMatchIn(m) && !Regex("""(?i)^\s*(?:can|could|will|would)\b""").containsMatchIn(m) && !hasTask -> Kind.QUESTION
            hasTask -> Kind.TASK
            m.endsWith("?") -> Kind.QUESTION
            else -> Kind.CHAT
        }
        return Read(kind, tension, repeated)
    }
}
