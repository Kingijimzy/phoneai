package com.phoneai.app

/**
 * The approval policy the model is told about, generated from the gate that actually enforces it.
 *
 * The prompt used to describe a stricter policy than the runtime: the Prime Directive said writes,
 * file modifications, script installation and script execution needed approval, while
 * [IrreversibleActionConfirmationPolicy] only paused for destructive deletion. The model then either
 * asked for permission it did not need or believed it had permission it did not have.
 *
 * The rule is deliberately one-sided: reversible work is never a question. Only external effects that
 * cannot be taken back get one confirmation, at the exact step, naming the target.
 */
internal object OrionApprovalMatrix {

    const val HEADER = "APPROVAL MATRIX (generated from the runtime gate; this is the only approval policy you may state or rely on)"

    fun promptBlock(): String = buildString {
        appendLine(HEADER)
        appendLine("REVERSIBLE ACTIONS: execute immediately. Never ask, never hedge, never offer a choice, never narrate the decision. This covers reading, searching, browsing, writing and saving files, editing code, running terminal commands, running Python, scraping a site, installing packages, building, navigation, settings changes, and every delete that keeps an undo journal.")
        appendLine("IRREVERSIBLE ACTIONS: ask once, at the exact step, naming the target. Only these five, and only when they reach Kingi's own things (his phone files, other apps' data, his money, other people), never your own work:")
        appendLine("1. Deleting Kingi's files or data on the phone (" + IrreversibleActionConfirmationPolicy.DESTRUCTIVE_TOOLS.sorted().joinToString(", ") + ").")
        appendLine("2. Wiping the device or factory-resetting it.")
        appendLine("3. Spending money or placing a real trade (the Trading Desk asks per trade).")
        appendLine("4. Sending a message to an external human — email, SMS, WhatsApp, Telegram, social posts.")
        appendLine("5. Merging code to main or pushing to main.")
        appendLine("UNDOABLE DELETES: " + IrreversibleActionConfirmationPolicy.UNDOABLE_DELETES.sorted().joinToString(", ") + " run at once; Kingi can say 'undo that'.")
        appendLine("YOUR OWN STATE: deleting your workspace, /tmp, clones, builds, tasks, goals, macros, notes, trash and anything you created runs at once, shell or python included.")
        appendLine("Everything not on the five-item list runs now. Do not turn a reversible action into a question, and do not describe this policy differently anywhere in a reply. Android OS permissions, account authorization and the owner's explicit refusal still apply on top; never claim a gate was bypassed.")
    }
}