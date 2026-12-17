package com.phoneai.app

/**
 * What Orion reaches for when he builds a UI: original starting design systems (tokens, fonts, a signature detail)
 * and a headless-browser check script that proves a page has no overflow, no overlapping boxes and no console errors.
 *   build_kit {action: list | design_system(name) | ui_check_script}
 * Everything here is text he copies to wherever he builds (the VPS through whichever route he uses).
 */
internal object OrionBuildKit {
    data class Preset(val id: String, val surface: String, val mood: String, val fonts: String, val tokens: String, val signature: String)

    val presets: List<Preset> = listOf(
        Preset("ledger", "Monitor / Operate: wallets, trading, finance", "dark, precise, calm confidence",
            "Display: Bricolage Grotesque 700. Text: IBM Plex Sans. Numbers: IBM Plex Mono with tabular-nums.",
            "--bg:#0b0d10;--surface:#12161b;--surface-2:#1a2027;--line:#252d36;--ink:#eef2f6;--muted:#8a96a3;--accent:#c8f169;--up:#4ade80;--down:#fb7185;--radius:14px;--space:8px",
            "A thin accent hairline under the active tab and a live pulse dot beside data that is really live; amounts right-aligned in mono; gains and losses as small coloured pills."),
        Preset("atelier", "Learn / Decide: portfolios, editorial, landing pages", "warm light, confident editorial",
            "Display: Fraunces 600 (large, tight). Text: Newsreader or Source Sans 3. Labels: small caps with letter-spacing.",
            "--bg:#f6f1e8;--surface:#fffaf0;--ink:#1d1a16;--muted:#6f675b;--line:#ddd3c1;--accent:#b4411f;--radius:4px;--space:8px",
            "Huge serif headlines with a single italic word, thin rules between sections, a rust accent used only on links and one stamp-like badge."),
        Preset("signal", "Monitor: ops, dev tools, dashboards", "dense, technical, quiet",
            "Display and text: JetBrains Mono for data, Space Grotesk for headings.",
            "--bg:#0a0c0a;--surface:#101410;--surface-2:#161b16;--line:#222a22;--ink:#dfeadf;--muted:#7d8c7d;--accent:#7dffb2;--warn:#ffcf5a;--bad:#ff6b6b;--radius:6px;--space:6px",
            "A status strip across the top with real counts, sparkline rows, keyboard shortcuts shown as keycaps."),
        Preset("tide", "Configure / Learn: health, habits, calm utilities", "light, airy, rounded, gentle",
            "Display: Outfit 600. Text: Nunito Sans.",
            "--bg:#eef6f6;--surface:#ffffff;--ink:#12303a;--muted:#5d7f88;--line:#d3e5e7;--accent:#0f9ea8;--accent-2:#ffb26b;--radius:22px;--space:8px",
            "One large progress ring as the hero object, soft layered shadows, a warm orange used only for the next action."),
        Preset("arcade", "Explore: games, media, playful apps", "dark, high-energy, bold",
            "Display: Clash Display or Rubik 800. Text: DM Sans. Score numbers: Rubik Mono One.",
            "--bg:#0d0716;--surface:#1a1030;--ink:#fff4fb;--muted:#a78bc6;--line:#33224f;--accent:#ff3d81;--accent-2:#2de2e6;--radius:18px;--space:8px",
            "Chunky pressed-button feedback, staggered entrance of cards, a score that counts up when it changes."),
        Preset("paper", "Configure / Operate: notes, docs, forms, settings", "quiet, neutral, text-first",
            "Display and text: Source Serif 4 for reading, Inter Tight only for small UI labels.",
            "--bg:#fbfaf7;--surface:#ffffff;--ink:#222;--muted:#77736b;--line:#e6e2d8;--accent:#2f5d50;--radius:8px;--space:8px",
            "Generous line length (65ch), a sticky slim toolbar, inline editing with no modal boxes, a green accent used only for saved state.")
    )

    fun list(): String = "Design systems: " + presets.joinToString("; ") { it.id + " (" + it.surface + ")" } +
        ". Pick the one whose surface matches, then adapt it so the product has its own signature."

    fun get(name: String): String {
        val p = presets.firstOrNull { it.id.equals(name.trim(), true) } ?: return "error: unknown design system '$name'. " + list()
        return "Design system ${p.id} - ${p.surface}\nMood: ${p.mood}\nFonts: ${p.fonts}\nTokens (put on :root, add a light or dark counterpart): ${p.tokens}\nSignature: ${p.signature}\n" +
            "Rules: load fonts from Google Fonts with display=swap; use tokens everywhere; layout with grid/flex and gap; tabular-nums for money; check it with ui_check_script."
    }

    /** Default stack per kind of project, so he never has to guess. Verify versions with the registry before pinning. */
    const val STACKS = """STACK PLAYBOOK (defaults; deviate only with a stated reason)
- Interactive web app: React 19 + TypeScript + Vite + Tailwind CSS v4 + shadcn/ui (Radix) + lucide-react + Motion (framer-motion) + TanStack Query + Zustand; forms: react-hook-form + zod; charts: Recharts or uPlot; routing: React Router.
- Content, marketing, docs, portfolio: Astro + Tailwind (+ MDX). Needs server features or auth: Next.js App Router + Tailwind + shadcn/ui + Drizzle ORM + SQLite/Postgres + Auth.js.
- Native Android: Kotlin + Jetpack Compose Material 3, Navigation Compose, Hilt, Room, Coroutines/Flow, Coil, Ktor client, Gradle version catalog and edge-to-edge insets. Build on the VPS (assembleDebug/assembleRelease), never ship a WebView wrapper as the final app.
- Cross-platform mobile: React Native + Expo (Expo Router, NativeWind, Reanimated, Zustand); build with EAS or a prebuild plus Gradle on the VPS.
- Backend API: Python FastAPI + Pydantic + SQLAlchemy/SQLModel + uvicorn, or Node Hono + zod; SQLite for small, Postgres for real; pytest or vitest from the first endpoint.
- Games: Phaser 3 (2D web), Three.js + react-three-fiber (3D web), Godot (native).
- CLI and automation: Python + Typer, or Go for a single static binary.
- Data and analysis: Python with polars or pandas, plotly or matplotlib, notebooks only for exploration.
HOW TO START: scaffold with the official generator (npm create vite@latest, npx create-next-app, npm create astro, npx create-expo-app, gradle init or the Compose template), never hand-write boilerplate. Commit a lockfile. Add lint, typecheck and a smoke test before features. Check every library on its registry page (last release, downloads, open issues) before use.
RESOURCES: icons - lucide or Phosphor; fonts - Google Fonts or Fontsource; photos - Unsplash or Pexels with credit; illustration - generate SVG yourself; real examples - search GitHub for the shadcn/ui examples, Vercel templates and Material 3 samples and read how they structure screens; docs - fetch the official docs page instead of guessing an API. If something is missing, search, fetch, install and carry on; do not stop to ask."""

    /** Performance rules so what he builds does not cook the phone. */
    const val PERF = """PERFORMANCE CHECKLIST (phone first: Snapdragon 870-class, no fans, battery matters)
LOOP: cap the frame rate (30 for menus and slow scenes, 60 max); pause everything on visibilitychange or Activity pause; stop requestAnimationFrame when idle; never poll faster than needed; use events, not timers.
RENDER (web 3D / canvas): renderer.setPixelRatio(Math.min(devicePixelRatio, 1.5)); antialias off (use FXAA or none); one shadow-casting light, shadow map 1024; instancing or merged geometry for repeated meshes (trees, grass, rocks); under about 150 draw calls and 150k visible triangles; LOD and distance culling; textures at most 1024 px, compressed, with mipmaps; skip bloom, SSAO and heavy post-processing on mobile; adaptive resolution that drops the render scale when frame time passes 20 ms.
CODE: no allocations inside the frame loop (reuse vectors, pool objects); fixed physics timestep with sleeping bodies and simple colliders (heightfield for terrain, capsules for characters); load assets lazily and dispose what leaves the scene.
ANDROID NATIVE: Compose with stable keys, remember, derivedStateOf, lazy lists; read fast-changing state in draw or graphicsLayer lambdas; no work on the main thread; Coil for images with size limits; PowerManager.currentThermalStatus drives quality down at MODERATE and stops heavy work at SEVERE.
HEAVY WORK GOES TO THE VPS: builds, bundling, asset baking, tests, headless screenshots, batch image or model work. The phone only runs the final result for a short check.
PHONE TEST DISCIPLINE: call battery first (it reports thermal state); run the check for 30 to 60 seconds; record fps and p95 frame time; then kill the process. Never leave a game, emulator, server or camera loop running after a check. If thermal is MODERATE or worse, stop and cool down before testing again.
BUDGETS TO REPORT: average fps, p95 frame ms, memory, battery drop per 10 minutes. Fix anything under 30 fps or hotter than moderate before calling it done."""

    const val REFERENCE_CHECK = """import sys, json, re, colorsys
from PIL import Image
import numpy as np

def load(p, size=(160, 280)):
    return Image.open(p).convert("RGB").resize(size)

def palette(img, k=6):
    q = np.asarray(img.quantize(colors=k, method=Image.Quantize.MEDIANCUT).convert("RGB")).reshape(-1, 3)
    vals, counts = np.unique(q, axis=0, return_counts=True)
    order = counts.argsort()[::-1]
    return [(tuple(int(x) for x in vals[i]), counts[i] / counts.sum()) for i in order]

def hue_dist(a, b):
    ha = colorsys.rgb_to_hsv(*[x / 255 for x in a])[0]
    hb = colorsys.rgb_to_hsv(*[x / 255 for x in b])[0]
    d = abs(ha - hb)
    return min(d, 1 - d)

def layout_similarity(a, b):
    ga = np.asarray(a.convert("L"), dtype=float)
    gb = np.asarray(b.convert("L"), dtype=float)
    ga = (ga - ga.mean()) / (ga.std() + 1e-6)
    gb = (gb - gb.mean()) / (gb.std() + 1e-6)
    return float((ga * gb).mean())

def slop_flags(img):
    flags = []
    pal = palette(img, 8)
    hues = [colorsys.rgb_to_hsv(*[x / 255 for x in c])[0] for c, share in pal if share > 0.04]
    sats = [colorsys.rgb_to_hsv(*[x / 255 for x in c])[1] for c, share in pal if share > 0.04]
    if any(0.68 < h < 0.80 and s > 0.35 for h, s in zip(hues, sats)):
        flags.append("purple/indigo accent as a main colour (the default AI-UI look)")
    if len([1 for c, s in pal if s > 0.05]) <= 2:
        flags.append("almost no colour variety: one flat background and one fill")
    arr = np.asarray(img.convert("L"), dtype=float)
    if arr.std() < 25:
        flags.append("very low contrast overall: everything is the same tone")
    return flags

ref, mine = load(sys.argv[1]), load(sys.argv[2])
sim = layout_similarity(ref, mine)
rp, mp = palette(ref), palette(mine)
hd = float(np.mean([min(hue_dist(c, d) for d, _ in mp) for c, share in rp[:3]]))
problems = []
if sim < 0.35:
    problems.append(f"layout differs from the reference (similarity {sim:.2f}, aim for 0.35 or more)")
if hd > 0.08:
    problems.append(f"palette drifts from the reference (hue gap {hd:.2f}, aim below 0.08)")
problems += slop_flags(mine)
print(json.dumps({"layout_similarity": round(sim, 3), "palette_hue_gap": round(hd, 3), "problems": problems}, indent=1))
print("OK" if not problems else "FIX THESE, rebuild, screenshot again, rerun")
"""

    fun run(args: org.json.JSONObject): String = when (args.optString("action", "list").lowercase()) {
        "list" -> list()
        "perf" -> PERF
        "stacks" -> STACKS
        "reference_check" -> "REFERENCE LOOP: 1) get a reference screenshot (the user's, or a real app or site in this style opened in headless Chromium on the VPS). 2) build. 3) screenshot your result at the same size. 4) on the VPS: pip install pillow numpy, save as refcheck.py, run python3 refcheck.py reference.png mine.png. 5) fix every problem it prints, rebuild, rerun until it prints OK, then also look at both images yourself with look and name two differences you fixed.\n" + REFERENCE_CHECK
        "design_system" -> get(args.optString("name"))
        "ui_check_script" -> "Save as ui_check.py, then: pip install playwright && python3 -m playwright install chromium (once), then python3 ui_check.py <url or file.html>. " +
            "Fix every item it lists and rerun until it prints OK for all three widths.\n" + UI_CHECK
        else -> "error: action must be list, design_system, ui_check_script, stacks, perf or reference_check"
    }

    const val UI_CHECK = """import json, sys, pathlib
from playwright.sync_api import sync_playwright

JS = '''() => {
  const out = {overflow: document.documentElement.scrollWidth > window.innerWidth + 1, overlaps: [], clipped: []};
  const vis = [];
  for (const el of document.querySelectorAll('body *')) {
    const cs = getComputedStyle(el);
    if (cs.display === 'none' || cs.visibility === 'hidden' || parseFloat(cs.opacity) === 0) continue;
    const r = el.getBoundingClientRect();
    if (r.width < 2 || r.height < 2) continue;
    const leaf = ['IMG','BUTTON','INPUT','SVG','CANVAS','VIDEO','SELECT','TEXTAREA'].includes(el.tagName.toUpperCase()) ||
      Array.from(el.childNodes).some(n => n.nodeType === 3 && n.textContent.trim().length > 0);
    if (!leaf) continue;
    vis.push({el, r});
    if (r.right > window.innerWidth + 1 || r.left < -1) out.clipped.push(el.tagName.toLowerCase() + ' "' + (el.textContent || '').trim().slice(0, 30) + '"');
  }
  const items = vis.slice(0, 350);
  const name = (e) => e.tagName.toLowerCase() + (e.className && typeof e.className === 'string' ? '.' + e.className.split(' ')[0] : '') + ' "' + (e.textContent || '').trim().slice(0, 24) + '"';
  for (let i = 0; i < items.length; i++) for (let j = i + 1; j < items.length; j++) {
    const a = items[i], b = items[j];
    if (a.el.contains(b.el) || b.el.contains(a.el)) continue;
    const w = Math.min(a.r.right, b.r.right) - Math.max(a.r.left, b.r.left);
    const h = Math.min(a.r.bottom, b.r.bottom) - Math.max(a.r.top, b.r.top);
    if (w > 3 && h > 3 && (w * h) > 0.1 * Math.min(a.r.width * a.r.height, b.r.width * b.r.height)) {
      out.overlaps.push(name(a.el) + '  <->  ' + name(b.el));
      if (out.overlaps.length >= 15) return out;
    }
  }
  return out;
}'''

target = sys.argv[1] if len(sys.argv) > 1 else ''
if not target:
    print('usage: python3 ui_check.py <url or file.html>'); sys.exit(2)
if not target.startswith('http'):
    target = pathlib.Path(target).resolve().as_uri()
bad = False
with sync_playwright() as p:
    browser = p.chromium.launch()
    for width, height in [(360, 740), (390, 844), (1280, 800)]:
        page = browser.new_page(viewport={'width': width, 'height': height})
        errors = []
        page.on('console', lambda m: errors.append(m.text) if m.type == 'error' else None)
        page.on('pageerror', lambda e: errors.append(str(e)))
        page.goto(target, wait_until='networkidle')
        page.wait_for_timeout(600)
        res = page.evaluate(JS)
        shot = 'ui_check_' + str(width) + '.png'
        page.screenshot(path=shot, full_page=True)
        problems = []
        if res['overflow']: problems.append('page scrolls sideways')
        problems += ['clipped: ' + c for c in res['clipped'][:8]]
        problems += ['overlap: ' + o for o in res['overlaps']]
        problems += ['console: ' + e[:120] for e in errors[:5]]
        print(str(width) + 'px', 'OK' if not problems else 'PROBLEMS', '(screenshot ' + shot + ')')
        for pr in problems: print('  -', pr)
        bad = bad or bool(problems)
        page.close()
    browser.close()
sys.exit(1 if bad else 0)
"""
}
