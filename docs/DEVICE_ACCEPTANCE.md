# Device acceptance — the blocked release gate

**Status: BLOCKED.** No recorded pass exists. `STAGE_7_VERIFICATION_GATE.md` has said "physical-device
acceptance | BLOCKED" since 2026-11-02 and the acceptance checklist carries nine categories of
unticked device checks. CI passing proves the code compiles and unit tests hold; it proves nothing
about a phone.

This file is the one place a pass gets recorded, and `tools/acceptance/orion_acceptance.sh` is how it
is produced. Anything the script cannot prove is printed `MANUAL` — never `PASS`.

## Preconditions (all three, or the run is not a pass)

1. **Shizuku running and authorized** from Settings → Device Shell (an ADB-identity channel to the device).
2. **Root channel enabled** (Settings → 根通道, KernelSU) *or* Shizuku available — either one gives the shell needed to drive the run.
3. **Accessibility service enabled** for DSH/Orion, and the target package saved in the whitelist. Screen understanding and every `read_screen` claim depend on it.

If Shizuku is `needs_action`, the script cannot even install and the run is void. Check with
`mobile_device_capabilities` first; it reports Shizuku, root engine, accessibility, screenshot and
virtual-screen state with the exact next action.

## Run it

```bash
# adb over USB, or an adb-over-Shizuku shell
tools/acceptance/orion_acceptance.sh <path-to-app-debug.apk>
```

It installs the APK, cold-launches it, checks the process survives, captures a screenshot and the UI
tree, verifies no crash in logcat, lists the app-private state files, and prints the manual items it
cannot decide. Output: `acceptance-<timestamp>.txt` + `orion-<timestamp>.png`, recorded in this file.

The APK is produced by CI: any green `Build APK` run on `main` publishes a `build-NNNN` release with
`app-debug.apk`, and the same file is kept as the `PhoneAI-apk` workflow artifact.

## The manual items that make it a real pass

These are the checks a script cannot honestly assert. Each one needs a human looking at the phone:

- **A tool turn works end to end.** Ask "check the battery"; the reply must match the real value, and the journal must gain an entry.
- **An irreversible gate pauses.** Ask Orion to message an external human; the approval prompt must appear and nothing may be sent before it is answered.
- **A reversible action does not pause.** Ask for a Python script; it must run with no approval prompt. This is the owner's autonomy rule and the most likely place to regress.
- **Reasoning effort is honest.** Ask something hard; the reply may only claim High/Max if the `REASONING EFFORT` line shows an accepted level. Pending is not accepted.
- **Continuity across restart.** Force-stop, reopen, ask "what did you do last session"; the answer must come from the journal, not invention.
- **Resume tick fires.** Leave an unfinished task past due, let the proactive worker run, confirm the "picking up yesterday's work" notification — and that it fires once, not repeatedly.
- **Voice.** Microphone permission, interruption, the orb following real audio, and no tool narration read aloud.
- **Low memory and thermal.** Ten minutes idle, repeated screenshots, rapid navigation, no force-close.

## Recording a pass

Append a section below with: date, device, Android version, `build-NNNN`, the script output, the
screenshot, and a line per manual item stating what was seen. Only then may the checklist item 2.1 be
ticked.

### Passes

_None recorded yet._
