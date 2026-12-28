package com.phoneai.app

/** Plain-language reading of a raw log or terminal line, shown under it in the Workstage. Pure, so it is testable. */
internal object OrionLogExplain {
    private val RULES: List<Pair<Regex, String>> = listOf(
        Regex("(?i)address already in use|errno 98") to "Another process already holds that port. Find the holder and stop it, or pick a free port.",
        Regex("(?i)connection refused|errno 111") to "Nothing is listening there. The server is not running (a start banner does not prove it is).",
        Regex("(?i)permission denied|errno 13|eacces") to "Android or the sandbox refused access to that path. Use the workspace folder instead.",
        Regex("(?i)no such file or directory|errno 2|enoent") to "That path does not exist from where the command ran. Check the working folder and the /workspace mapping.",
        Regex("(?i)command not found|not recognized") to "That program is not installed in this sandbox. Install it first (apt-get or pip) as a background job.",
        Regex("(?i)modulenotfounderror|no module named") to "A Python package is missing. Install it with pip3 in the sandbox.",
        Regex("(?i)killed|signal 9|signal 15|terminated with") to "The process was ended from outside: low memory, Android, or the sandbox closing after its shell exited.",
        Regex("(?i)timed out|timeout|etimedout") to "It took longer than its time limit, or the network did not answer.",
        Regex("(?i)could not resolve|name or service not known|errno -3|enotfound") to "DNS failed: no internet, or the host is not on the sandbox's allowed list.",
        Regex("(?i)no space left|enospc") to "The phone's storage is full. Clear space before retrying.",
        Regex("(?i)out of memory|cannot allocate|memoryerror") to "Not enough RAM for this job. Make it smaller or run it on another machine.",
        Regex("(?i)syntaxerror|unexpected token|parse error") to "The code itself has a syntax error. Open the file at that line.",
        Regex("(?i)traceback \\(most recent call last\\)") to "A Python error. The last line of the traceback says what actually failed."
    )

    /** The plain explanation for one line, or null when nothing recognisable is in it. */
    fun explain(line: String): String? = RULES.firstOrNull { it.first.containsMatchIn(line) }?.second
}
