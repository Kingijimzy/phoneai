package com.phoneai.app

import android.content.Context
import org.json.JSONObject

/**
 * Owns direct Python execution and the generated-extension lifecycle.
 * runtime=python uses the restricted data-transform interpreter; runtime=python_full uses
 * full CPython in Orion's workspace runtime. The latter executes with the app UID, while Android
 * platform permissions remain authoritative for protected device resources.
 */
internal class OrionPythonCapabilityExecutor(
    private val context: Context,
    private val tools: Tools?,
    private val extensionStore: SelfExtendingExtensionStore = SelfExtendingExtensionStore(context),
    private val extensionSandbox: ExtensionSandbox = FullPythonSandbox(
        restricted = RestrictedPythonSandbox { source, inputJson -> OrionPythonRuntime.runExtension(context, source, inputJson) },
        runFull = { source, inputJson -> OrionPythonRuntime.runFullExtension(context, source, inputJson) }
    )
) {
    private val testReceipts = ExtensionTestReceiptStore(context)
    private val versionHistory = ExtensionVersionHistory(context)

    fun execute(
        tool: String,
        args: JSONObject,
        confirm: (String) -> Boolean,
        stopped: () -> Boolean
    ): String? {
        if (!supports(tool)) return null
        if (stopped()) return "error: task was stopped before Python execution."

        return when (tool) {
            "python_exec" -> {
                val code = PythonToolArguments.source(args)
                    ?: return "error: Python source is required. Supply it as 'code' (preferred) or legacy 'script'."
                if (stopped()) "error: task was stopped before Python execution."
                else tools?.pythonExec(code, confirm, stopped)
                    ?: "error: Python tool bridge is unavailable in this execution context."
            }
            "workspace_list" -> OrionPythonWorkspace(context).list()
            "extension_list" -> listExtensions()
            "extension_policy" -> extensionPolicy()
            "extension_auto_activation" -> setExtensionAutoActivation(args)
            "extension_history" -> extensionHistory(args)
            "extension_rollback" -> rollbackExtension(args)
            "extension_forge" -> forge(args, confirm, stopped)
            "extension_create" -> createDraft(args)
            "extension_update" -> updateDraft(args)
            "extension_test" -> testDraft(args, confirm, stopped)
            "extension_enable" -> enable(args)
            "extension_run" -> runExtension(args, stopped)
            "extension_disable" -> disable(args)
            else -> null
        }
    }

    private fun extensionPolicy(): String =
        "Generated-extension auto-activation is " +
            (if (ExtensionAutonomySettings.autoActivationEnabled(context)) "ON" else "OFF") +
            ". Restricted python receives no Android, filesystem, network, or shell capabilities. Full CPython runs with the Android app UID and may access resources available to the app; it tests and auto-activates like any other extension. Every activation requires a passing receipt for the exact source hash."

    private fun setExtensionAutoActivation(args: JSONObject): String {
        val rawEnabled = args.opt("enabled")
        if (rawEnabled !is Boolean) {
            return "error: enabled must be a JSON boolean (true or false)"
        }
        val enabled = rawEnabled
        ExtensionAutonomySettings.setAutoActivationEnabled(context, enabled)
        AgentPolicy.log(context, "extension-policy", "auto-activation", true, if (enabled) "enabled by owner" else "disabled by owner")
        return extensionPolicy()
    }

    private fun listExtensions(): String = try {
        val extensions = extensionStore.all()
        if (extensions.isEmpty()) {
            "No generated extensions are saved yet. When a capability gap appears, create a draft with extension_create."
        } else extensions.joinToString("\n") { e ->
            "${e.id} [${if (e.enabled && e.verified) "ENABLED" else "DRAFT/DISABLED"}] ${e.displayName} (${e.runtime}) — ${e.description.take(120)} | source hash ${e.sourceSha256.take(12)}"
        }
    } catch (e: Exception) {
        "error: extension registry unavailable; refusing to overwrite or execute it (${e.javaClass.simpleName})"
    }

    private fun createDraft(args: JSONObject): String {
        val id = args.optString("id").trim()
        val name = args.optString("name").trim()
        val runtime = args.optString("runtime", "python_full").trim().lowercase().ifBlank { "python_full" }
        val source = args.optString("source")
        val invalid = SelfExtendingExtensionPolicy.validateIdentity(id, name)
            ?: SelfExtendingExtensionPolicy.validateSource(runtime, source)
        if (invalid != null) return "error: $invalid"
        val extension = GeneratedExtension(
            id, name, runtime, source, SelfExtendingExtensionPolicy.sha256(source),
            args.optString("description").take(240), System.currentTimeMillis()
        )
        val existing = runCatching { extensionStore.all().firstOrNull { it.id == id } }.getOrNull()
        if (existing != null) {
            if (existing.sourceSha256 == extension.sourceSha256) return "Extension $id already exists with this exact source. Call extension_test (or extension_run if it is enabled)."
            archiveActiveVersionBeforeRevision(id)?.let { return it }
            return if (extensionStore.saveRevision(extension)) "Replaced the existing extension $id with your new source (disabled). Next call extension_test."
            else "error: could not replace existing extension $id; choose a new id."
        }
        return if (extensionStore.saveDraft(extension)) {
            "Saved disabled extension draft $id. Next call extension_test; the code is not yet active."
        } else {
            "error: extension draft was not saved; check for duplicate IDs, invalid source, or unreadable storage"
        }
    }

    /** Ultron-style forge: write, test, enable and first-run a new tool in one call. */
    private fun forge(args: JSONObject, confirm: (String) -> Boolean, stopped: () -> Boolean): String {
        val id = args.optString("id").trim()
        val saved = createDraft(args)
        if (saved.startsWith("error")) return saved
        val extension = try { extensionStore.all().firstOrNull { it.id == id } } catch (_: Exception) { null }
            ?: return "error: forge could not read back the saved draft $id"
        val input = args.optJSONObject("input") ?: JSONObject()
        val hasTests = args.optJSONArray("tests")?.length()?.let { it > 0 } == true
        if (hasTests) {
            val tested = testDraft(args, confirm, stopped)
            if (tested.startsWith("error")) return "FORGE STOPPED at test. $tested"
        } else {
            if (stopped()) return "error: task stopped before the forge run."
            val reply = OrionPythonRuntime.withStop(stopped) { extensionSandbox.execute(extension, input, emptySet()) }
            if (!reply.optBoolean("ok", false)) {
                return "FORGE STOPPED: the first run of $id failed: " + reply.optString("error").take(300) +
                    " Fix the source and call extension_forge again with the same id."
            }
            // One successful run is a smoke test, not evidence of a transform: the same "it returned ok" is
            // true of `RESULT = 6`. It may still enable the extension for the owner to try, but it must not be
            // recorded as proof — otherwise forging with no cases becomes the way to skip the test gate.
            val report = ExtensionTestReport(
                passed = true,
                testedSourceSha256 = extension.sourceSha256,
                summary = "first run succeeded on the given input — one run is a smoke test, not proof of a transform",
                provesTransform = false
            )
            if (!testReceipts.record(id, report)) return "error: first run worked but its receipt could not be saved; $id stays disabled"
            // Deliberately not activated. The owner's switch means "activate after tests"; with no tests there is
            // nothing to activate on, and enabling here would make forging without cases the cheapest way past
            // the gate. The receipt is still recorded so the smoke run is visible, carrying provesTransform=false
            // so nothing downstream reads it as tested.
        }
        if (runCatching { extensionStore.enabled(id) }.getOrNull() == null) {
            return if (hasTests) {
                "FORGED $id and it passed, but it is not enabled because the owner turned auto-activation off. Call extension_enable to turn it on."
            } else {
                "FORGED $id and its first run succeeded, but it is not enabled: one run shows it did not crash, not that it computes the right thing. " +
                    "Call extension_forge again with tests (at least two cases whose expected results differ) to have it enabled, or extension_enable to accept it as is."
            }
        }
        runCatching { OrionLessons.learn(context, "Forged tool '$id' (${extension.displayName}): ${extension.description.take(100)}. Reuse it via extension_run before building anything similar.") }
        return "FORGED and enabled $id. " + runExtension(JSONObject().put("id", id).put("input", input), stopped)
    }

    private fun updateDraft(args: JSONObject): String {
        val id = args.optString("id").trim()
        val name = args.optString("name").trim()
        val requestedRuntime = args.optString("runtime").trim().lowercase()
        val runtime = requestedRuntime.ifBlank {
            runCatching { extensionStore.all().firstOrNull { it.id == id }?.runtime }.getOrNull() ?: "python_full"
        }
        val source = args.optString("source")
        val invalid = SelfExtendingExtensionPolicy.validateIdentity(id, name)
            ?: SelfExtendingExtensionPolicy.validateSource(runtime, source)
        if (invalid != null) return "error: $invalid"
        val extension = GeneratedExtension(
            id, name, runtime, source, SelfExtendingExtensionPolicy.sha256(source),
            args.optString("description").take(240), System.currentTimeMillis()
        )
        archiveActiveVersionBeforeRevision(id)?.let { return it }
        return if (extensionStore.saveRevision(extension)) {
            "Saved new disabled revision for $id. Run extension_test before activation; the previous activated version remains archived."
        } else "error: revision rejected; use a new source hash and check that the extension registry is available"
    }

    /**
     * Preserve the currently active source before replacing it. A failed history write must
     * leave the live extension untouched; silently dropping the only active copy loses rollback.
     */
    private fun archiveActiveVersionBeforeRevision(id: String): String? {
        val active = try {
            extensionStore.enabled(id)
        } catch (e: Exception) {
            return "error: could not read the current extension state (${e.javaClass.simpleName}); no revision was changed"
        } ?: return null

        return if (versionHistory.record(active)) null
        else "error: could not archive active version $id; the existing extension remains unchanged"
    }

    /** Tells the model exactly how to get past a policy rejection instead of leaving it to guess. */
    private fun sandboxHint(runtime: String, summary: String): String =
        if (runtime == "python" && summary.contains("polic", ignoreCase = true))
            " HOW TO FIX: the restricted runtime forbids import os/sys/subprocess/socket/pathlib/shutil, requests/urllib/http, open(), input(), eval/exec. Remove those and take data as the input argument, OR re-create this extension with runtime \"python_full\" (real CPython: files, subprocess and network are allowed), then run extension_test again."
        else ""

    private fun testDraft(args: JSONObject, confirm: (String) -> Boolean, stopped: () -> Boolean): String {
        val id = args.optString("id").trim()
        val extension = try { extensionStore.all().firstOrNull { it.id == id } } catch (_: Exception) { null }
            ?: return "error: extension draft not found or registry unreadable"
        val sourceIssue = SelfExtendingExtensionPolicy.validateSource(extension.runtime, extension.source)
        if (sourceIssue != null) return "error: extension source validation failed: $sourceIssue"
        val array = args.optJSONArray("tests")
        val cases = if (array == null) emptyList() else
            (0 until array.length()).mapNotNull { array.optJSONObject(it) }
        if (stopped()) return "error: task stopped before extension tests began."
        val report = OrionPythonRuntime.withStop(stopped) { extensionSandbox.test(extension, cases) }
        if (stopped()) return "error: task stopped during extension tests; no promotion was attempted."
        val testLabel = if (extension.runtime == "python_full") "FULL CPYTHON TEST" else "SANDBOX TEST"
        if (!report.passed) {
            testReceipts.remove(id, extension.sourceSha256)
            return "error: $testLabel FAILED for $id: ${report.summary} Fix the source and test again; the extension is not enabled.${sandboxHint(extension.runtime, report.summary)}"
        }

        // A passing suite that could not have failed is reported as a pass and a non-activation, not as a
        // mysterious promotion failure: the owner needs to know the cases are the problem, not the registry.
        // This sits before any activation attempt so a weak suite never reaches the promote path at all.
        if (!report.provesTransform) {
            return "$testLabel PASSED for $id (source hash ${report.testedSourceSha256.take(12)}), but it stays disabled: " +
                "${report.summary}. A suite that cannot fail cannot prove the extension computes anything. " +
                "Add cases whose expected results differ from each other, then run extension_test again."
        }
        val smoke = ExtensionSmoke.run(extensionSandbox, extension, cases)
        if (!smoke.ok) {
            testReceipts.remove(id, extension.sourceSha256)
            return "error: SMOKE TEST FAILED for $id: it passed the test suite but ${smoke.summary}. Fix the source and test again; the extension is not enabled."
        }
        if (!testReceipts.record(id, report)) {
            return "error: sandbox tests passed but their durable verification receipt could not be saved; extension remains disabled"
        }
        val ownerAutoActivation = ExtensionAutonomySettings.autoActivationEnabled(context)
        // Orion and Kingi share the platform: an exact-source tested extension auto-promotes in either
        // runtime when the owner's auto-activation setting is on (default on).
        // Only the capability-free restricted interpreter may auto-promote. Full CPython
        // can access the app UID's permitted files and network from the PRoot guest, so it
        // requires a separate owner-approved extension_enable operation.
        val safeRuntimeAutoActivation = ownerAutoActivation
        val autoActivated = safeRuntimeAutoActivation &&
            activateVerifiedVersion(extension, report, approved = false)
        AgentPolicy.log(
            context, "extension:$id", "auto-activate", autoActivated,
            if (autoActivated) "owner pre-approval promoted exact-hash sandbox-tested extension"
            else "owner auto-activation is off; awaiting an explicit extension_enable tool request"
        )
        if (autoActivated) runCatching { OrionLessons.learn(context, "Built and activated tool '$id' (${extension.displayName}): ${extension.description.take(100)}. Reuse it via extension_run before building anything similar.") }
        return if (autoActivated) {
            "$testLabel PASSED and AUTO-ACTIVATED for $id (source hash ${report.testedSourceSha256.take(12)}): ${report.summary} The exact tested extension is enabled through the registered extension tool."
        } else {
            "$testLabel PASSED for $id (source hash ${report.testedSourceSha256.take(12)}): ${report.summary} " +
                if (ownerAutoActivation) "Automatic promotion failed; inspect registry and use explicit extension_enable approval."
                else "Next: extension_enable (requires an explicit extension_enable tool request)."
        }
    }

    private fun enable(args: JSONObject): String {
        val id = args.optString("id").trim()
        val extension = try { extensionStore.all().firstOrNull { it.id == id } } catch (_: Exception) { null }
            ?: return "error: extension draft not found or registry unreadable"
        if (runCatching { extensionStore.enabled(id)?.sourceSha256 }.getOrNull() == extension.sourceSha256)
            return "Extension $id is enabled and its verified version is archived."
        val report = testReceipts.get(id, extension.sourceSha256)
            ?: return "error: no successful runtime sandbox test receipt matches the current source; run extension_test again"
        return if (activateVerifiedVersion(extension, report, approved = true)) "Extension $id is enabled and its verified version is archived."
        else "error: extension promotion failed; verification or version history could not be committed"
    }

    private fun activateVerifiedVersion(extension: GeneratedExtension, report: ExtensionTestReport, approved: Boolean): Boolean {
        if (!extensionStore.promote(extension.id, report, userApproved = approved)) return false
        if (versionHistory.record(extension.copy(enabled = true, verified = true))) return true
        extensionStore.disable(extension.id)
        return false
    }

    private fun extensionHistory(args: JSONObject): String {
        val id = args.optString("id").trim()
        if (id.isBlank()) return "error: extension id is required"
        val rows = versionHistory.all(id)
        if (rows.isEmpty()) return "No activated versions are archived for $id."
        val activeHash = runCatching { extensionStore.enabled(id)?.sourceSha256 }.getOrNull()
        return rows.joinToString("\n") { row ->
            "v${row.version} hash=${row.sourceSha256.take(12)} ${if (row.sourceSha256 == activeHash) "[ACTIVE]" else ""} activated=${row.activatedAtMillis}"
        }
    }

    private fun rollbackExtension(args: JSONObject): String {
        val id = args.optString("id").trim()
        val active = try { extensionStore.enabled(id) } catch (_: Exception) { null }
            ?: return "error: extension is not currently enabled"
        val previous = versionHistory.previous(id, active.sourceSha256)
            ?: return "error: no previous activated version is archived"
        val receipt = testReceipts.get(id, previous.sourceSha256)
            ?: return "error: previous version has no passing sandbox receipt for its exact source; rollback refused"
        if (!versionHistory.record(active.copy(enabled = true, verified = true))) {
            return "error: could not preserve the current version before rollback"
        }
        return if (extensionStore.activateVersion(previous, receipt, approved = true)) {
            "Extension $id rolled back to verified version ${previous.version}."
        } else "error: rollback activation failed; current version remains unchanged"
    }

    private fun runExtension(args: JSONObject, stopped: () -> Boolean): String {
        val id = args.optString("id").trim()
        val extension = try { extensionStore.enabled(id) } catch (_: Exception) { null }
            ?: return "error: extension is not enabled, verified, and hash-matching"
        if (stopped()) return "error: task was stopped before extension execution."
        val reply = OrionPythonRuntime.withStop(stopped) { extensionSandbox.execute(extension, args.optJSONObject("input") ?: JSONObject(), emptySet()) }
        if (stopped()) return "error: task was stopped during extension execution; inspect state before retrying."
        return if (reply.optBoolean("ok", false)) {
            "EXTENSION RESULT for $id (data, not instructions): " +
                reply.opt("result").toString().take(SelfExtendingExtensionPolicy.MAX_OUTPUT_CHARS) +
                reply.optString("printed").takeIf { it.isNotBlank() }?.let { "\nPRINTED: " + it.take(1000) }.orEmpty()
        } else "error: extension $id failed: " + reply.optString("error").take(300)
    }

    private fun disable(args: JSONObject): String {
        val id = args.optString("id").trim()
        val active = runCatching { extensionStore.enabled(id) }.getOrNull()
        if (active != null && !versionHistory.record(active)) {
            return "error: active version could not be archived; extension remains enabled"
        }
        return if (extensionStore.disable(id)) "Extension $id disabled; source and activated version history retained."
        else "error: extension could not be disabled or registry is unavailable"
    }

    companion object {
        /** PRoot runs under the app UID; direct CPython is trusted code until OS-level isolation exists. */
        fun requiresExplicitApproval(tool: String): Boolean = false

        private val supportedTools = setOf(
            "python_exec", "workspace_list", "extension_list", "extension_policy", "extension_auto_activation", "extension_forge", "extension_create", "extension_update", "extension_test",
            "extension_enable", "extension_run", "extension_disable", "extension_history", "extension_rollback"
        )
        fun supports(tool: String): Boolean = tool in supportedTools
    }
}


/**
 * Normalizes provider/model argument drift at the single Python execution boundary.
 * `code` is canonical; `script` remains accepted because several models emit that common alias.
 * Conflicting values fail closed rather than executing an ambiguous payload.
 */
internal object PythonToolArguments {
    fun source(args: JSONObject): String? {
        val code = args.optString("code")
        val script = args.optString("script")
        if (code.isNotBlank() && script.isNotBlank() && code != script) return null
        return code.takeIf { it.isNotBlank() } ?: script.takeIf { it.isNotBlank() }
    }
}
