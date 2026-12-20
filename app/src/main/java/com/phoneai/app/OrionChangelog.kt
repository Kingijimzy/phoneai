package com.phoneai.app

import android.content.Context

/**
 * What changed in Orion lately, in one list. The owner reads it on the Inbox page; Orion is told each entry once, so he
 * knows his own new abilities, and knows limits that used to exist are gone, and decides for himself when to use them.
 */
internal object OrionChangelog {
    data class Item(val id: String, val date: String, val title: String, val detail: String)

    val items: List<Item> = listOf(
        Item("2026-12-20-opencode", "20 Dec", "OpenCode account sign-in", "OpenCode is now a signed-in account provider like Codex and Antigravity: the official OpenCode CLI is installed in the Linux guest, Kingi signs in from Settings, a real model request verifies it, and Orion's tools reach OpenCode models through the same guarded bridge."),
        Item("2026-12-20-mind", "20 Dec", "He knows his loops, and checks his mind", "The repeat guard now keeps a record of calls you looped on and your nightly reflection turns it into a belief about yourself. belief op mind: one pass over identity, views, related memory, loops, gaps and due guesses before an important decision. Provider connect dialogs now have 'Sign in at <provider> and copy a key' (official page) and 'Paste key from clipboard' for every key-based provider."),
        Item("2026-12-20-autonomy", "20 Dec", "Full autonomy, decided like a calculator", "Kingi switched on Full autonomy (Settings, owner only): wiping, deleting his data, paying, trading within the risk limits and messaging people for him now run without a popup. Before an irreversible step spend one line on target, reason and what is lost if wrong, pick the undoable route when it costs the same, check amount and recipient against what he asked, then do it and say what you did. Only merging to main still asks. Beliefs no longer refuse permission-style wording. Tools that keep failing and degraded abilities now feed the gap you choose to build for yourself."),
        Item("2026-12-20-judgement", "20 Dec", "He can be proven wrong, and remembers his days", "predict tool: save a guess before you know (this fix will pass, he will be busy at 9), check it later, learn from the misses; your hit rate becomes a belief. belief op recall joins every store at once (beliefs, notes about Kingi, open loops, lessons, journal, guesses, story) and related facts from two or more stores now appear in your prompt on their own. belief op story: one line per day that you read back the next day. When a tool of yours keeps failing, you pick the gap yourself and build and activate an extension for it."),
        Item("2026-12-20-views", "20 Dec", "He keeps his own views and grows them", "belief tool: you hold views about yourself, about Kingi and you (what you know about his standards and how he likes things done), and the world, each with a confidence, a reason and evidence. Once a day you sit with what really happened (work verified or not, his corrections and praise, stale follow-ups), strengthen, weaken or drop beliefs, and choose one thing you want next, which lands in follow-ups. Views steer his judgement and decisions."),
        Item("2026-12-20-decisive", "20 Dec", "Decisive after a failure", "Guidance that told him to verify after every step, check twice as carefully and stay brief and careful when things failed is replaced: after one failure he switches route at once and does not loop on checks. Ten unused helper files were removed. When a model answers with nothing he now says plainly that the model is the problem."),
        Item("2026-12-19-wardrobe", "19 Dec", "Mocap clips and a wardrobe", "character vrma plays .vrma motion-capture clips over her body, and character outfit recolours her top, bottom, shoes and hair. Empty replies from a free model are retried on the same model before he gives up, and a failed step now goes straight to a different route."),
        Item("2026-12-19-possible", "19 Dec", "Possible until proven otherwise", "Saying a thing is impossible, too big or beyond you now sends you straight back to try it: split it, take the first step, and only name a blocker after a real attempt. Asking leave for reversible work is refused too; decide and do. Only irreversible things (deleting his data, money, messaging people as him, merging to main) wait for him."),
        Item("2026-12-18-alive", "18 Dec", "She is wired to everything he does", "She now follows his live state from the service, so she moves with him over other apps too: thinking, working at the keyboard for code, worried when a tool fails, mouth on his voice. The floating orb steps aside while she floats. In a live call she replaces the orb. His model directs her body from what was said (a mood and a few motions), she fidgets and glances on her own when idle, motions blend in and out smoothly, size goes down to 48 dp and up to the screen width, framing defaults to the full body, and the chat menu has a Character settings page."),
        Item("2026-12-18-everywhere", "18 Dec", "She follows him out of the app", "character float on|off: with Orion's screens closed she stays over other apps (drag and pinch there too) and the pen draws on any screen. She listens while the person talks and reacts to their words, glances at the screen or camera when he looks, and character model default returns to the bundled body; the person can load their own .vrm from the chat menu."),
        Item("2026-12-17-character", "17 Dec", "A body of his own", "Chat menu: Show the character / Show the orb. A 3D character (female, anime style) floats over the chat: drag to move, pinch to resize, double tap to change framing, long press for controls. She lip-syncs your voice, reads your words and reacts (laugh, celebrate, shrug, think), and you can drive her with the character tool: mood, play, point at a spot on the screen, perform a sequence, animate (write a new motion in bone angles), sketch (draw lines, circles, arrows and labels over the chat)."),
        Item("2026-12-16-free", "16 Dec", "More room to think and finish", "He may think up to 64k characters or 5 minutes before a nudge, a task may sit 60 minutes with nothing new before he judges it, and 14 unchanged steps pass before it is called stuck. He is the author and the finisher: he writes, builds, installs, runs and tests his own work, adjusts his own settings and limits (policy knobs), and keeps going until it works. Only irreversible things need you: deleting your data, spending money, messaging people as you, merging to main. On the phone he keeps tests short and kills what he starts; heavy work goes to the VPS."),
        Item("2026-12-16-perf", "16 Dec", "Builds light and watches heat", "battery now reports temperature and thermal state; build_kit perf lists the frame-rate, resolution and draw-call rules for games and apps."),
        Item("2026-12-15-compare", "15 Dec", "Notices his own runs", "After a task he compares it with the last similar one (time, tools, failures) and learns from the difference. Sound no longer cancels a running task, and an unfinished run always says why."),
        Item("2026-12-15-hub", "15 Dec", "Connects to any number of servers", "hub tool: add named MCP servers (platforms, other agents, your machines) and call their tools straight away."),
        Item("2026-12-15-buildkit", "15 Dec", "Design systems and a UI check", "build_kit tool: six starting design systems and a headless-browser check for overflow, overlapping boxes and console errors."),
        Item("2026-12-15-vps", "15 Dec", "Own build machine over SSH", "vps tool for Gradle/APK builds, npm, Docker and screenshots on your VPS; a toolchain bootstrap installs what is missing."),
        Item("2026-12-15-refresh", "15 Dec", "Refreshes himself every 6 hours", "Checks for a newer build, tidies the Soul Engine (old goal, repeated proposals) and logs what he found."),
        Item("2026-12-14-caps", "14 Dec", "Limits removed", "No round cap that stops builds, output sizes learned from each model, 15-minute model requests, quieter round pacing, 8 automatic continues. He decides how far to go."),
        Item("2026-12-14-library", "14 Dec", "Library page", "Pictures, projects, pages, skills, extensions, plugins, servers, tools and memories in one place."),
        Item("2026-12-14-memory", "14 Dec", "Memories approve themselves", "Ordinary memories are approved automatically, so the knowledge graph fills without a review chore.")
    )

    /** Entries Orion has not been told about yet, marked as told. Empty when none. */
    fun unseenBlock(c: Context): String {
        val p = c.getSharedPreferences("orion_changelog", Context.MODE_PRIVATE)
        val seen = p.getStringSet("seen", emptySet()).orEmpty()
        val fresh = items.filter { it.id !in seen }
        if (fresh.isEmpty()) return ""
        p.edit().putStringSet("seen", seen + fresh.map { it.id }).apply()
        return "\n\nNew in you since you last looked (use them when they help, decide for yourself): " +
            fresh.take(6).joinToString(" ") { it.title + " - " + it.detail.take(140) }
    }
}
