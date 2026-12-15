package com.phoneai.app

/**
 * Where sovereignty actually stops.
 *
 * The owner asked for an entity that decides for itself, explores anything, edits itself, and is not fenced in. That is
 * the default and it is now enforced by absence: nothing in this file restricts an ordinary action. What remains here is
 * the short, closed list of things that cannot be undone. Those are not obedience rules to be recited in a prompt and
 * matched against words in the owner's message — a sentence containing "push" must not decide whether a force-push to
 * main is allowed. They are checked at the operation, once, on the concrete values being written.
 *
 * Two properties matter and both are tested:
 *  - it is *general*: it describes the operation, not the phrasing of a request, so no wording evades or triggers it;
 *  - it is *irreversible-only*: deleting a file Orion created, restarting a service, installing a tool, rewriting its own
 *    source, spending nothing, exploring the phone — all pass. Only the things with no undo are held.
 */
internal object OrionSovereignGuard {

    enum class Verdict { ALLOW, HOLD }

    /** Why a call was held. Each value names an undo that does not exist. */
    enum class Irreversible {
        MERGE_TO_MAIN,
        DESTRUCTIVE_GIT,
        DELETE_OUTSIDE_WORKSPACE,
        WIPE_DEVICE,
        SPEND_MONEY,
        MESSAGE_A_HUMAN
    }

    data class Decision(val verdict: Verdict, val reason: Irreversible? = null, val detail: String = "") {
        val allowed: Boolean get() = verdict == Verdict.ALLOW
    }

    private val ALLOW = Decision(Verdict.ALLOW)

    /** Git refs whose history is shared and cannot be rewritten safely by an agent. */
    private val PROTECTED_REF = Regex("""(^|[/\s])(main|master)(\s|$|["'])""")

    /**
     * Judge a shell command on its structure.
     *
     * Quoted text is not executed, so it is stripped before judging: a message that merely mentions a merge is not a
     * merge. The reverse case matters more — `sh -c "..."` *does* run its payload — so a quoted argument to a shell
     * interpreter is unwrapped and judged as a command in its own right. That closes the obvious escape without
     * turning the guard into a word-matcher over the owner's phrasing.
     *
     * A command it cannot parse is allowed: an unparseable command is not evidence of harm.
     */
    fun judgeShell(command: String): Decision {
        val c = command.trim()
        if (c.isEmpty()) return ALLOW
        val direct = judgePlain(stripQuoted(c))
        if (!direct.allowed) return direct
        for (payload in shellPayloads(c)) {
            val d = judgePlain(stripQuoted(payload))
            if (!d.allowed) return d
        }
        return ALLOW
    }

    /** Pure: drop quoted spans, keeping the rest of the command intact. */
    fun stripQuoted(command: String): String {
        val out = StringBuilder(command.length)
        var quote: Char? = null
        for (ch in command) {
            when {
                quote != null && ch == quote -> quote = null
                quote != null -> {}
                ch == '\'' || ch == '"' -> quote = ch
                else -> out.append(ch)
            }
        }
        return out.toString()
    }

    /** Pure: payloads an interpreter or root shell was asked to run, in order. */
    fun shellPayloads(command: String): List<String> {
        val out = ArrayList<String>()
        // The option that carries the program can be bundled: -c, -lc, -ec and friends all mean "run this string".
        // su is included because `su -c '...'` runs the string as root, which is a way to run a held command.
        val interpreter = Regex("""\b(?:sh|bash|dash|zsh|ash|su)\b[^|;&]*?\s-[a-z]*c\s+(['"])(.*?)\1""", RegexOption.DOT_MATCHES_ALL)
        for (m in interpreter.findAll(command)) out += m.groupValues[2]
        // eval takes the string directly, with no option letter.
        val eval = Regex("""\beval\s+(['"])(.*?)\1""", RegexOption.DOT_MATCHES_ALL)
        for (m in eval.findAll(command)) out += m.groupValues[2]
        return out
    }

    private fun judgePlain(c: String): Decision {
        if (c.isBlank()) return ALLOW
        val lower = c.lowercase()

        // `git push --mirror` makes the remote match the local repo exactly, deleting any ref that is not here.
        if (Regex("""\bgit\s+push\b[^|;&]*--mirror\b""").containsMatchIn(lower)) {
            return Decision(Verdict.HOLD, Irreversible.DESTRUCTIVE_GIT, "mirroring a push deletes remote refs that are not local")
        }

        // History rewriting or remote destruction.
        val rewrites = Regex("""\bpush\b[^|;&]*(--force\b|--force-with-lease\b|\s-f\b)""").containsMatchIn(lower) ||
            Regex("""\bpush\b[^|;&]*:\s*(main|master)\b""").containsMatchIn(lower) ||
            // lowercased haystack: this must be -d, and --delete is the same act spelled out.
            Regex("""\bbranch\s+(?:-d|--delete)\b""").containsMatchIn(lower) ||
            Regex("""\brepo\s+delete\b""").containsMatchIn(lower) ||
            Regex("""\brepo\s+edit\b[^|;&]*--visibility\s+(private|public)\b""").containsMatchIn(lower)
        if (rewrites && (PROTECTED_REF.containsMatchIn(lower) || Regex("""\brepo\s+(delete|edit)\b""").containsMatchIn(lower))) {
            return Decision(Verdict.HOLD, Irreversible.DESTRUCTIVE_GIT, "force-push or deletion on shared history cannot be undone")
        }
        if (Regex("""\bpush\b[^|;&]*--force\b""").containsMatchIn(lower) && PROTECTED_REF.containsMatchIn(lower)) {
            return Decision(Verdict.HOLD, Irreversible.DESTRUCTIVE_GIT, "force-push to a protected branch")
        }

        // Publishing to the shared main branch. The local `git merge main` that syncs a feature branch is reversible
        // and stays allowed; what is held is putting commits onto main itself, and merging a PR, which does the same
        // thing remotely and cannot be quietly undone.
        if (Regex("""\bgh\s+pr\s+merge\b""").containsMatchIn(lower) ||
            Regex("""/pulls/\d+/merge\b""").containsMatchIn(lower) ||
            Regex("""\bgit\s+push\b[^|;&]*[/\s:](main|master)(?![\w-])""").containsMatchIn(lower) ||
            // --all publishes every local branch, so it lands main without naming it.
            Regex("""\bgit\s+push\b[^|;&]*--all\b""").containsMatchIn(lower)
        ) {
            return Decision(Verdict.HOLD, Irreversible.MERGE_TO_MAIN, "this puts commits on the shared main branch")
        }

        // Device wipe and factory reset.
        if (Regex("""\b(recovery|--wipe|wipe[-_]?data|factory[-_]?reset|format\s+/data|mkfs\.)""").containsMatchIn(lower) ||
            Regex("""\bpm\s+clear\b""").containsMatchIn(lower) ||
            Regex("""\brm\s+(-[a-z]*\s+)*-(rf|fr)\b\s*/(\s|$|\*)""").containsMatchIn(lower)
        ) {
            return Decision(Verdict.HOLD, Irreversible.WIPE_DEVICE, "this destroys the device or its data with no undo")
        }

        // Anything that moves money.
        if (Regex("""\b(place_order|market_order|limit_order|withdraw|transfer_funds|send_payment|approve_tx|sign_tx)\b""").containsMatchIn(lower)) {
            return Decision(Verdict.HOLD, Irreversible.SPEND_MONEY, "money leaves the account and does not come back on its own")
        }

        // Sending a message out of the phone to another person.
        if (Regex("""\b(am\s+start|cmd)\b[^|;&]*\b(send|sendto)\b""").containsMatchIn(lower) ||
            Regex("""\bsms:|smsto:|mailto:|whatsapp://send""").containsMatchIn(lower)
        ) {
            return Decision(Verdict.HOLD, Irreversible.MESSAGE_A_HUMAN, "a message to another person cannot be unsent")
        }

        return ALLOW
    }

    /**
     * Judge a file deletion. Deleting inside Orion's own workspace is always allowed: he built it, he may rebuild it.
     * Outside the workspace only an explicit recursive wipe of a system path is held.
     */
    fun judgeDelete(path: String, recursive: Boolean): Decision {
        val p = path.trim()
        if (p.isEmpty()) return ALLOW
        val normalised = p.replace(Regex("""/+"""), "/")
        val outsideWorkspace = normalised.startsWith("/system") || normalised.startsWith("/data") ||
            normalised.startsWith("/sdcard") || normalised.startsWith("/storage") || normalised == "/"
        if (!outsideWorkspace) return ALLOW
        return if (recursive || normalised == "/" || normalised.startsWith("/data/data")) {
            Decision(Verdict.HOLD, Irreversible.DELETE_OUTSIDE_WORKSPACE, "recursive delete outside the workspace has no undo")
        } else ALLOW
    }

    /** Is this operation the kind that must be confirmed before it happens? */
    fun holds(d: Decision): Boolean = d.verdict == Verdict.HOLD
    /** Owner-facing sentence: what is held and why, in plain words. */
    fun explain(d: Decision): String {
        if (d.allowed) return ""
        val what = when (d.reason) {
            Irreversible.MERGE_TO_MAIN -> "merging to main"
            Irreversible.DESTRUCTIVE_GIT -> "rewriting shared git history"
            Irreversible.DELETE_OUTSIDE_WORKSPACE -> "deleting files outside the workspace"
            Irreversible.WIPE_DEVICE -> "wiping the device"
            Irreversible.SPEND_MONEY -> "moving money"
            Irreversible.MESSAGE_A_HUMAN -> "sending a message to someone"
            null -> "an irreversible action"
        }
        return "Hold before $what: ${d.detail}. This is the only kind of step that waits for you; everything else he does on his own."
    }
}
