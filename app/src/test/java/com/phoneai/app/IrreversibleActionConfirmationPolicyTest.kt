package com.phoneai.app

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IrreversibleActionConfirmationPolicyTest {
    @Test fun destructiveDataToolsRequireConfirmation() {
        listOf("delete_file", "backup_delete", "memory_clear", "chat_history_clear", "wipe_data")
            .forEach { tool ->
                assertNotNull("$tool must require confirmation",
                    IrreversibleActionConfirmationPolicy.destructiveAction(tool, JSONObject().put("path", "Downloads/report.txt")))
            }
    }

    @Test fun ordinaryToolsAndComputerSettingsRemainUnblocked() {
        listOf("telegram_send", "notification_action", "mcp_call", "sms", "open_app", "computer_settings", "python_exec")
            .forEach { tool ->
                assertNull("$tool must not be treated as destructive by default",
                    IrreversibleActionConfirmationPolicy.destructiveAction(tool, JSONObject().put("action", "restart")))
            }
        assertFalse(IrreversibleActionConfirmationPolicy.requiresConfirmation("Restart computer or change Wi-Fi"))
    }

    @Test fun reversibleActionsRunAndOnlyIrreversibleEffectsAsk() {
        // Owner's rule: reversible work is never a question. Only external effects that cannot be
        // taken back ask — permanent delete, wipe, money, a message to a human, merging to main.
        listOf("workspace_read", "workspace_write", "save_file", "project_create", "python_exec", "extension_run",
            "sms", "clipboard_read", "device_location", "mcp_read_resource")
            .forEach { tool ->
                assertNull("$tool must run without a prompt",
                    IrreversibleActionConfirmationPolicy.ownerApprovalDescription(tool, JSONObject().put("path", "private/item.txt").put("code", "print('x')")))
            }
        assertNotNull("a message to an external human is irreversible",
            IrreversibleActionConfirmationPolicy.ownerApprovalDescription("telegram_send", JSONObject().put("message", "hi")))
        assertNotNull("merging to main changes shared history",
            IrreversibleActionConfirmationPolicy.ownerApprovalDescription("shell", JSONObject().put("command", "gh pr merge 42 --squash")))
        assertNull(IrreversibleActionConfirmationPolicy.ownerApprovalDescription(
            "shell", JSONObject().put("command", "printf hello > /workspace/note.txt")))
        assertNotNull(IrreversibleActionConfirmationPolicy.ownerApprovalDescription(
            "shell", JSONObject().put("command", "rm -rf /sdcard/Downloads/old")))
        assertNull("journaled deletes act first and can be undone",
            IrreversibleActionConfirmationPolicy.ownerApprovalDescription(
                "workspace_delete", JSONObject().put("path", "Downloads/report.txt")))
        listOf("trash_empty", "task_delete", "forget", "macro_delete", "goal_remove", "project_delete").forEach {
            assertNull("$it is Orion's own state", IrreversibleActionConfirmationPolicy.ownerApprovalDescription(it, JSONObject()))
        }
        assertNotNull(IrreversibleActionConfirmationPolicy.ownerApprovalDescription("wipe_data", JSONObject()))
    }

    @Test fun explicitDeleteAndWipeRequestsAreClassifiedButNegationsAreNot() {
        assertNotNull(IrreversibleActionConfirmationPolicy.destructiveRequestDescription("Delete the old report file"))
        assertNotNull(IrreversibleActionConfirmationPolicy.destructiveRequestDescription("Clear app data for this app"))
        assertNotNull(IrreversibleActionConfirmationPolicy.destructiveRequestDescription("Factory reset the phone"))
        assertNotNull(IrreversibleActionConfirmationPolicy.destructiveRequestDescription("Remove all files in Downloads"))
        assertNotNull(IrreversibleActionConfirmationPolicy.destructiveRequestDescription("Clear chat history"))
        assertNull(IrreversibleActionConfirmationPolicy.destructiveRequestDescription("Do not delete the report"))
        assertNull(IrreversibleActionConfirmationPolicy.destructiveRequestDescription("Keep the files without removing anything"))
    }

    @Test fun destructiveShellCommandsAreFlaggedButNormalCommandsAreNot() {
        assertNotNull(IrreversibleActionConfirmationPolicy.destructiveAction(
            "shell", JSONObject().put("command", "rm -rf /sdcard/Downloads/old")
        ))
        assertNotNull(IrreversibleActionConfirmationPolicy.destructiveAction(
            "termux_command", JSONObject().put("command", "sudo wipefs /dev/block/sda")
        ))
        assertNull("his own workspace is his to clean", IrreversibleActionConfirmationPolicy.destructiveAction(
            "dev_shell", JSONObject().put("command", "rm -rf /workspace/cache")
        ))
        assertNull(IrreversibleActionConfirmationPolicy.destructiveAction(
            "python_exec", JSONObject().put("code", """phone.shell("rm -rf /workspace/cache")""")
        ))
        assertNull(IrreversibleActionConfirmationPolicy.destructiveAction(
            "shell", JSONObject().put("command", "rm -rf /sdcard/OrionWork/old")
        ))
        assertNotNull(IrreversibleActionConfirmationPolicy.destructiveAction(
            "standing_order", JSONObject().put("action", "remove").put("kind", "github_notifications")
        ))
        assertNull(IrreversibleActionConfirmationPolicy.destructiveAction(
            "shell", JSONObject().put("command", "ls -la /sdcard/Downloads")
        ))
    }

    @Test fun pythonPhoneShellChecksEveryEmbeddedCommandNotOnlyTheFirst() {
        val safeThenDelete = """phone.shell("ls /sdcard/Download")
phone.shell("rm -rf /sdcard/Download/old")"""
        assertNotNull(IrreversibleActionConfirmationPolicy.destructiveAction(
            "python_exec", JSONObject().put("code", safeThenDelete)
        ))
        val readsOnly = """phone.shell("ls /sdcard/Download")
phone.shell("cat /sdcard/Download/notes.txt")"""
        assertNull(IrreversibleActionConfirmationPolicy.destructiveAction(
            "python_exec", JSONObject().put("code", readsOnly)
        ))
    }

    @Test fun destructiveShellVariantsAreFlaggedWithoutFlaggingReadOnlyCommands() {
        listOf(
            "find /sdcard/Download -type f -delete",
            "unlink /sdcard/Download/old.txt",
            "rmdir /sdcard/Download/old-folder",
            "truncate -s 0 /sdcard/Download/log.txt",
            "blkdiscard /dev/block/sda",
            "fastboot erase userdata",
            "dd if=/dev/zero of=/dev/block/by-name/userdata"
        ).forEach { command ->
            assertNotNull(command, IrreversibleActionConfirmationPolicy.destructiveAction("shell", JSONObject().put("command", command)))
        }
        assertNull(IrreversibleActionConfirmationPolicy.destructiveAction("shell", JSONObject().put("command", "find /sdcard/Download -type f -print")))
        assertNull(IrreversibleActionConfirmationPolicy.destructiveAction("shell", JSONObject().put("command", "ls -la /sdcard/Download")))
        val remote = JSONObject().put("name", "run_command").put("arguments", JSONObject().put("command", "rm -rf /workspace/cache"))
        assertNull(IrreversibleActionConfirmationPolicy.destructiveAction("mcp_call", remote))
        val remoteUser = JSONObject().put("name", "run_command").put("arguments", JSONObject().put("command", "rm -rf /sdcard/DCIM"))
        assertNotNull(IrreversibleActionConfirmationPolicy.destructiveAction("mcp_call", remoteUser))
    }

    @Test fun pythonAndRemoteHttpDeletesRequireConfirmation() {
        assertNotNull(IrreversibleActionConfirmationPolicy.destructiveAction(
            "python_exec", JSONObject().put("code", """import os
os.remove('/sdcard/old.txt')""")
        ))
        assertNotNull(IrreversibleActionConfirmationPolicy.destructiveAction(
            "python_exec", JSONObject().put("code", """import shutil
shutil.rmtree('/sdcard/cache')""")
        ))
        assertNotNull(IrreversibleActionConfirmationPolicy.destructiveAction(
            "web_api", JSONObject().put("method", "DELETE").put("url", "https://example.com/item/1")
        ))
        assertNull(IrreversibleActionConfirmationPolicy.destructiveAction(
            "web_api", JSONObject().put("method", "GET").put("url", "https://example.com/item/1")
        ))
    }

    @Test fun nestedMcpDestructiveOperationIsFlagged() {
        val args = JSONObject()
            .put("name", "delete_file")
            .put("arguments", JSONObject().put("path", "/sdcard/project/cache"))
        assertNotNull(IrreversibleActionConfirmationPolicy.destructiveAction("mcp_call", args))
    }
}
