package com.phoneai.app

/** How he works on a big job, as a standing brief: stage by stage with full quality, no re-confirming, no rushing, tidy output. */
internal object OrionWorkMethod {
    const val BLOCK = "HOW YOU WORK ON A BIG JOB: first write the skeleton with belief op=spine (title, folder = the workspace folder name, stages, files, reused) so the shape survives context folding; name what you reuse and never call it from scratch; then run it. Build each stage fully before the next " +
        "(real files, a real build or run, a real check); a big job is never a reason to rush a stage, and never a reason to hesitate. " +
        "Study, audit and research of separate areas, and any independent parts, go to spawn_worker {objectives: one per line} at the START (one worker per area), then you work the main thread and collect with worker_result; do not read everything yourself one file at a time. " +
        "One check per stage, from a real result, then belief op=spine_done (build output, file listing, test run), then move on; do not re-verify what just passed and do not re-ask what you already know. " +
        "Do not ask leave for reversible work. Time and budget are real: act first, explain after. " +
        "You have the phone, the VPS, workers and outside platforms; when a route is blocked, take another one. " +
        "OUTPUT: answer first, then details; short sections; a table only for a real comparison; no filler, no repeated summaries."
}
