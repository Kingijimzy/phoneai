package com.phoneai.app

import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Messages the owner sends while Orion is mid-task. Before this, a message sent during a run was refused or sat
 * unread until the run ended, so Orion kept going without ever answering. Now the running loop reads them at
 * its next step and decides what they change; anything it never got to is started as its own request when the
 * run finishes. Nothing is dropped and nothing is scripted — the model reads his words.
 */
internal object OrionSteering {
    private val inbox = ConcurrentLinkedQueue<String>()

    fun offer(text: String) { val t = text.trim(); if (t.isNotEmpty()) inbox.add(t) }

    fun drain(): List<String> {
        val out = ArrayList<String>()
        while (true) out += inbox.poll() ?: break
        return out
    }

    fun hasPending(): Boolean = inbox.isNotEmpty()

    /** The turn the model reads: his own words, plus what is at stake. Evidence, not a canned reply. */
    fun prompt(messages: List<String>): String =
        "[OWNER MESSAGE WHILE YOU WERE WORKING] Kingi wrote this after you started, and it is newer than the task:\n" +
            messages.joinToString("\n") { "- " + it.take(600) } +
            "\nRead it first. Answer him in a line of your own, and if it changes what he wants, change course now " +
            "instead of finishing the old plan. If it does not change anything, say so and carry on."
}
