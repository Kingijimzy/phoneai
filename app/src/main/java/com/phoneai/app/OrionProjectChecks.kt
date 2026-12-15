package com.phoneai.app

import android.content.Context

/**
 * What Orion learns about a project before changing it, and how it tells its own breakage from what was already
 * broken: read the project's own rules, run its tests before and after, and count only the failures it introduced.
 */
internal object OrionProjectChecks {
    private val guideFiles = listOf("AGENTS.md", "CLAUDE.md", "CONTRIBUTING.md", ".github/CONTRIBUTING.md", ".cursorrules", ".github/copilot-instructions.md")

    /** Prints each rules file the project has (first part of each), so Orion works by the project's conventions. */
    fun rulesScript(project: String): String? {
        if (!OrionDevspace.validName(project)) return null
        val body = guideFiles.joinToString("; ") { f -> "[ -f '$f' ] && { echo '== $f =='; head -c 3500 '$f'; echo; found=1; }" }
        return "cd /workspace/$project 2>/dev/null || { echo 'no such project: $project'; exit 1; }; found=0; $body; [ \$found = 0 ] && echo 'no project rules file (AGENTS.md, CLAUDE.md, CONTRIBUTING.md): follow the conventions of the existing code'; true"
    }

    /** Runs the project's own test suite with whichever runner it uses; always ends with a marker line. */
    fun testScript(project: String): String? {
        if (!OrionDevspace.validName(project)) return null
        return "cd /workspace/$project 2>/dev/null || { echo 'no such project: $project'; exit 1; }; [ -d .venv ] && . .venv/bin/activate 2>/dev/null; " +
            "if [ -f pytest.ini ] || [ -f pyproject.toml ] || [ -d tests ] || ls test_*.py >/dev/null 2>&1; then timeout 170 python3 -m pytest -q -rf 2>&1 | tail -n 150; " +
            "elif [ -f package.json ]; then timeout 170 npm test --silent 2>&1 | tail -n 150; " +
            "elif [ -f go.mod ]; then timeout 170 go test ./... 2>&1 | tail -n 150; " +
            "elif [ -f Cargo.toml ]; then timeout 170 cargo test 2>&1 | tail -n 150; " +
            "else echo NO_TESTS_FOUND; fi; echo TESTS_DONE"
    }

    /** Names of the failing tests in the common runners' output (pytest, go, cargo, jest). */
    fun failures(output: String): Set<String> {
        val out = sortedSetOf<String>()
        for (raw in output.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("FAILED ") -> out.add(line.removePrefix("FAILED ").substringBefore(" - ").trim())
                line.startsWith("--- FAIL:") -> out.add(line.removePrefix("--- FAIL:").trim().substringBefore(" ("))
                line.startsWith("test ") && line.endsWith("... FAILED") -> out.add(line.removePrefix("test ").removeSuffix("... FAILED").trim())
                line.startsWith("● ") && !line.contains("Console") -> out.add(line.removePrefix("● ").trim())
            }
        }
        return out
    }

    fun ranTests(output: String): Boolean = !output.contains("NO_TESTS_FOUND") && output.contains("TESTS_DONE")

    /** Only what changed between the runs counts against the change. */
    fun delta(before: Set<String>, after: Set<String>, ranAfter: Boolean = true): String {
        if (!ranAfter) return "Tests did not run, so nothing is verified."
        val introduced = after - before
        val fixed = before - after
        val still = before.intersect(after)
        return buildString {
            append(if (introduced.isEmpty()) "No new test failures from this change." else "NEW FAILURES you introduced (${introduced.size}): " + introduced.take(12).joinToString("; ") + ". Fix them now.")
            if (fixed.isNotEmpty()) append(" Fixed: ").append(fixed.size).append('.')
            if (still.isNotEmpty()) append(" Already failing before you started (not yours): ").append(still.size).append('.')
        }
    }

    private fun prefs(c: Context) = c.getSharedPreferences("orion_devspace", Context.MODE_PRIVATE)

    fun saveBaseline(c: Context, project: String, output: String): String {
        if (!ranTests(output)) return "No tests found in $project; baseline not saved. Check the change another way (diagnostics, running it)."
        val f = failures(output)
        prefs(c).edit().putStringSet("baseline_$project", f).apply()
        return "Baseline saved for $project: ${f.size} test(s) failing before you change anything."
    }

    fun compare(c: Context, project: String, output: String): String {
        val before = prefs(c).getStringSet("baseline_$project", null)
            ?: return "No baseline for $project; run devspace test_baseline before changing code. Failing now: " + failures(output).size
        return delta(before, failures(output), ranTests(output))
    }
}
