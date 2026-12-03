package com.phoneai.app

import java.io.IOException
import java.net.NoRouteToHostException
import java.net.UnknownHostException

/**
 * What an I/O failure from a provider means. A busy or slow server drops connections, resets streams and stalls
 * handshakes, so "SocketException" says almost nothing about the owner's network. The phone's own verdict
 * (validated connectivity) separates "no internet" from "this provider is struggling".
 */
internal object OrionProviderFailure {
    enum class Kind { OFFLINE, UNREACHABLE, BUSY }

    fun classify(error: Throwable, online: Boolean): Kind = when {
        !online -> Kind.OFFLINE
        error is UnknownHostException || error is NoRouteToHostException -> Kind.UNREACHABLE
        else -> Kind.BUSY // reset, broken pipe, EOF, TLS cut, refused while the phone is online: the server is overloaded or restarting
    }

    /** Status code the fallback policy understands: a busy provider is 503, so the next provider is tried. */
    fun status(kind: Kind): Int? = when (kind) {
        Kind.BUSY -> 503
        Kind.UNREACHABLE -> 502
        Kind.OFFLINE -> null
    }

    fun message(provider: String, error: IOException, kind: Kind): String = when (kind) {
        Kind.OFFLINE -> "$provider: cannot connect (${error.javaClass.simpleName}). The phone has no working internet right now."
        Kind.UNREACHABLE -> "$provider: its address could not be resolved from this network (${error.javaClass.simpleName})."
        Kind.BUSY -> "$provider: the provider is busy or overloaded and dropped the connection (${error.javaClass.simpleName}). Your internet is fine."
    }
}
