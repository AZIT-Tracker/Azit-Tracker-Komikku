package eu.kanade.domain.track.service

import eu.kanade.tachiyomi.network.HttpException
import java.io.InterruptedIOException
import java.net.SocketException
import java.net.UnknownHostException

// KMK -->
/**
 * The tracker could not be reached (no network, server off or behind a gateway that says so). Not an answer refusing
 * the request: chapters read meanwhile wait in [TrackingQueue], so there is nothing to tell the reader yet.
 */
fun Throwable.isConnectionError(): Boolean = generateSequence(this) { it.cause }.take(8).any {
    it is UnknownHostException ||
        it is SocketException ||
        it is InterruptedIOException ||
        (it is HttpException && it.code in 502..504)
}
// KMK <--
