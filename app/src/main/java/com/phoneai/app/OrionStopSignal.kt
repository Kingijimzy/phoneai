package com.phoneai.app

/**
 * The owner's Stop, as something a running process can see. Stopping the conversation used to leave the shell or
 * Python process running (CPU, heat, battery). Every foreground process records the epoch it started in and
 * kills itself when the epoch moves.
 */
internal object OrionStopSignal {
    @Volatile private var epoch = 0L
    fun current(): Long = epoch
    fun request() { epoch += 1 }
    fun stoppedSince(startedAt: Long): Boolean = epoch != startedAt
}
