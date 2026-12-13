#!/usr/bin/env python3
"""Surgical Chat UI patch: applies exact-match replacements to the two large Compose files.

Each anchor must match exactly once. Any miss aborts the whole run with a non-zero exit,
so CI fails loudly instead of silently shipping a half-applied patch. Re-running is a no-op.
"""

import sys
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PKG = os.path.join(ROOT, "app", "src", "main", "java", "com", "phoneai", "app")

# ---------------------------------------------------------------- components

COMPONENTS = [
    # 1. No "Orion / AI assistant" header row above every reply: the transcript speaks for itself.
    ("""            if (!mine && !note) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 7.dp)
                ) {
                    Box(
                        Modifier.size(22.dp).clip(RoundedCornerShape(8.dp))
                            .background(Brush.linearGradient(listOf(OrionUiPalette.borderStrong, OrionUiPalette.panel)))
                            .border(1.dp, OrionUiPalette.borderStrong, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.Waves, null, tint = ChatMint, modifier = Modifier.size(13.dp)) }
                    Text("Orion", color = ChatCopy, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("AI assistant", color = OrionUiPalette.muted, fontSize = 10.sp)
                }
            }
""",
     ""),

    # 2. Softer user bubble: rounder, near-invisible hairline.
    ("""                        if (mine || (note && !bare)) Modifier.clip(RoundedCornerShape(17.dp))
                            .background(if (note) OrionUiPalette.panel else OrionUiPalette.raised)
                            .border(1.dp, if (mine) Color(0x00000000) else Color(0x40545458), RoundedCornerShape(17.dp))""",
     """                        if (mine || (note && !bare)) Modifier.clip(RoundedCornerShape(if (mine) 22.dp else 17.dp))
                            .background(if (note) OrionUiPalette.panel else Color(0xFF1A1A1F))
                            .border(1.dp, if (mine) Color(0x00000000) else Color(0x1FFFFFFF), RoundedCornerShape(17.dp))"""),

    # 3. Roomier bubble padding.
    ("""                        horizontal = if (mine || (note && !bare) || framed) 13.dp else 0.dp,
                        vertical = if (mine || (note && !bare) || framed) 12.dp else 0.dp""",
     """                        horizontal = if (mine || (note && !bare) || framed) 15.dp else 0.dp,
                        vertical = if (mine || (note && !bare) || framed) 13.dp else 0.dp"""),

    # 4. Live metrics: one quiet monospace line, not a row of outlined pills.
    ("""        val chips = OrionLiveMetrics.chips(s, now)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background((if (s.active) ChatMint else ChatMuted).copy(alpha = if (s.active) dot else .6f)))
            Text(if (s.active) "LIVE" else "DONE", color = if (s.active) ChatMint else ChatMuted, fontSize = 9.sp,
                fontWeight = FontWeight.Bold, letterSpacing = .9.sp)
            chips.forEachIndexed { i, chip ->
                val failed = chip.endsWith("failed")
                Text(
                    chip,
                    color = if (failed) Color(0xFFFF7777) else if (i == 0) ChatCopy else ChatMuted,
                    fontSize = 11.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(OrionUiPalette.raised)
                        .border(1.dp, ChatHairline, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }""",
     """        val chips = OrionLiveMetrics.chips(s, now)
        val hasFailure = chips.any { it.endsWith("failed") }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(5.dp).clip(CircleShape)
                .background(if (hasFailure) Color(0xFFFF8A8A) else (if (s.active) ChatMint else ChatMuted).copy(alpha = if (s.active) dot else .5f)))
            Text(
                chips.joinToString("  \\u00b7  "),
                color = if (hasFailure) Color(0xFFFF9A9A) else OrionUiPalette.secondaryText,
                fontSize = 10.sp,
                maxLines = 1,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                letterSpacing = .2.sp
            )
        }"""),

    # 5. Composer action: one soft halo, quiet stop button, no hard outline.
    ("""@Composable
internal fun ComposerButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit, secondary: Boolean) {
    Box(
        Modifier.pressScale().size(48.dp).clip(CircleShape)
            .background(if (secondary) OrionUiPalette.raised else ChatMint)
            .border(1.dp, if (secondary) ChatHairline else OrionUiPalette.accent, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description; role = Role.Button },
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.animation.Crossfade(icon, animationSpec = androidx.compose.animation.core.tween(160), label = "composer-icon") { shown ->
            Icon(shown, contentDescription = description, tint = if (secondary) ChatMint else ChatInk, modifier = Modifier.size(19.dp))
        }
    }
}""",
     """@Composable
internal fun ComposerButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit, secondary: Boolean) {
    // Primary action carries a soft silver halo so the composer has one clear focal point, the way a
    // premium assistant surface does; stop/secondary stays quiet and unfilled.
    Box(Modifier.size(50.dp), contentAlignment = Alignment.Center) {
        if (!secondary) {
            Box(
                Modifier.size(50.dp).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(ChatMint.copy(alpha = 0.26f), Color.Transparent)))
            )
        }
        Box(
            Modifier.pressScale().size(if (secondary) 42.dp else 44.dp).clip(CircleShape)
                .background(if (secondary) Color(0x1FFFFFFF) else ChatMint)
                .border(1.dp, if (secondary) Color(0x22FFFFFF) else ChatMint.copy(alpha = .9f), CircleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = description; role = Role.Button },
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.animation.Crossfade(icon, animationSpec = androidx.compose.animation.core.tween(160), label = "composer-icon") { shown ->
                Icon(shown, contentDescription = description, tint = if (secondary) ChatCopy else ChatInk, modifier = Modifier.size(20.dp))
            }
        }
    }
}"""),
]

# ---------------------------------------------------------------- compose chat

COMPOSE = [
    # 6. Floating glass dock with a generous radius and a hairline that reads as depth, not a border.
    ("""            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(OrionUiPalette.raised)
                    .border(1.dp, OrionUiPalette.border.copy(alpha = 0.7f), RoundedCornerShape(28.dp)).padding(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onPickImage)
                        .semantics { contentDescription = "Attach file or image"; role = Role.Button },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.Add, null, tint = ChatMuted, modifier = Modifier.size(21.dp)) }
                Box(Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 8.dp)) {""",
     """            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                    .background(Color(0xFF17171B))
                    .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(26.dp)).padding(start = 7.dp, end = 7.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(38.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onPickImage)
                        .semantics { contentDescription = "Attach file or image"; role = Role.Button },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.Add, null, tint = ChatMuted, modifier = Modifier.size(22.dp)) }
                Box(Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 9.dp)) {"""),

    # 7. Placeholder tone: softer than the text that replaces it.
    (""", color = ChatMuted, fontSize = 15.sp)""",
     """, color = OrionUiPalette.muted.copy(alpha = .85f), fontSize = 15.sp)"""),

    # 8. Borderless header action. The old label flipped to "Network" with no matching state.
    ("""            Text(if (showTranscript) "Network" else "Activity", color = ChatCopy, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.pressScale(0.94f).clip(RoundedCornerShape(50)).background(OrionUiPalette.raised).border(1.dp, ChatHairline, RoundedCornerShape(50))
                    .clickable(role = Role.Button) { showTranscript = !showTranscript }.padding(horizontal = 13.dp, vertical = 7.dp))""",
     """            Text("Chat", color = ChatCopy, fontSize = 12.5.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.pressScale(0.94f).clip(RoundedCornerShape(50))
                    .clickable(role = Role.Button) { showTranscript = true }.padding(horizontal = 13.dp, vertical = 8.dp))"""),

    # 9. Picture strip: trailing gutter and a hairline, so thumbnails never sit flush on the edge.
    ("""        Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pictures.forEach { a ->
                ImageThumbnail(Uri.fromFile(OrionChatAttachmentStore.file(ctx, a)), Modifier.size(width = 168.dp, height = 168.dp).clip(RoundedCornerShape(14.dp)).clickable { onOpenAttachment(a) })
            }
        }""",
     """        Row(
            Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(start = 2.dp, end = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            pictures.forEach { a ->
                ImageThumbnail(
                    Uri.fromFile(OrionChatAttachmentStore.file(ctx, a)),
                    Modifier.size(width = 172.dp, height = 172.dp).clip(RoundedCornerShape(16.dp))
                        .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(16.dp))
                        .clickable { onOpenAttachment(a) }
                )
            }
        }"""),

    # 10. Chat is the product: open on the transcript. The live stage stays one menu tap away.
    ("""    var showTranscript by remember { mutableStateOf(false) }""",
     """    var showTranscript by rememberSaveable { mutableStateOf(true) }"""),

    # 11. Top bar: chat title, borderless back.
    ("""            Box(
                Modifier.size(40.dp).clip(CircleShape).background(OrionUiPalette.panel).border(1.dp, ChatHairline, CircleShape)
                    .semantics { contentDescription = "Back"; role = Role.Button }.clickable(role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.ArrowBack, null, tint = ChatCopy, modifier = Modifier.size(18.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("NEURAL NETWORK", color = ChatCopy, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, maxLines = 1)
                Text(OrionNodes.headline(linked), color = ChatMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }""",
     """            Box(
                Modifier.size(38.dp).clip(CircleShape)
                    .semantics { contentDescription = "Back"; role = Role.Button }.clickable(role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.ArrowBack, null, tint = ChatCopy, modifier = Modifier.size(19.dp)) }
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                Text(chatTitle.ifBlank { "Orion" }, color = ChatCopy, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(OrionNodes.headline(linked), color = ChatMuted, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }"""),

    # 12. LIVE chip: soft fill instead of an outline.
    ("""                Modifier.clip(RoundedCornerShape(50)).border(1.dp, if (providerReady) ChatHairline else OrionUiPalette.warning, RoundedCornerShape(50))
                    .clickable(role = Role.Button) { showModelSheet = true }""",
     """                Modifier.clip(RoundedCornerShape(50)).background(Color(0x0FFFFFFF))
                    .border(1.dp, if (providerReady) Color.Transparent else OrionUiPalette.warning, RoundedCornerShape(50))
                    .clickable(role = Role.Button) { showModelSheet = true }"""),

    # 13. Keep the live stage reachable once chat is the default surface.
    ("""                    item("Everything", Icons.Rounded.Apps) { showEverything = true }""",
     """                    item("Live stage", Icons.Rounded.Waves) { showTranscript = false }
                    item("Everything", Icons.Rounded.Apps) { showEverything = true }"""),
]


def apply(path, pairs):
    name = os.path.basename(path)
    with open(path, "r", encoding="utf-8") as handle:
        source = handle.read()
    original = source
    for index, (old, new) in enumerate(pairs, start=1):
        count = source.count(old)
        if count != 1:
            print("FAIL %s anchor %d matched %d times (expected exactly 1)" % (name, index, count))
            return False
        source = source.replace(old, new)
    if source == original:
        print("noop %s" % name)
        return True
    with open(path, "w", encoding="utf-8") as handle:
        handle.write(source)
    print("OK   %-26s %d -> %d bytes" % (name, len(original), len(source)))
    return True


def main():
    ok = True
    for filename, pairs in (("OrionChatComponents.kt", COMPONENTS), ("OrionComposeChat.kt", COMPOSE)):
        target = os.path.join(PKG, filename)
        if not os.path.isfile(target):
            print("FAIL missing %s" % target)
            ok = False
            continue
        ok = apply(target, pairs) and ok
    if not ok:
        print("\nPATCH FAILED - no partial commit should be made")
        return 1
    print("\nPATCH COMPLETE")
    return 0


if __name__ == "__main__":
    sys.exit(main())
