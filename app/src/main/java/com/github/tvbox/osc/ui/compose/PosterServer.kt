package com.github.tvbox.osc.ui.compose

import fi.iki.elonen.NanoHTTPD
import java.io.InputStream

internal class PosterServer(private val openPoster: () -> InputStream) : NanoHTTPD("127.0.0.1", 0) {
    override fun serve(session: IHTTPSession): Response {
        if (session.method == Method.GET) {
            when (session.uri) {
                "/poster.png" -> return newChunkedResponse(Response.Status.OK, "image/png", openPoster())
                "/invalid-image" -> return newFixedLengthResponse(Response.Status.OK, "text/plain", "not an image")
            }
        }
        return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not found")
    }
}
