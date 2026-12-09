package com.github.tvbox.osc.ui.compose

import com.github.tvbox.osc.R
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.URL
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PosterSampleTest {
    @Test fun samplesUseTheActiveLoopbackPortAndAPackagedLocalImage() {
        assertEquals("http://127.0.0.1:9981/poster.png", PosterSample.Network.model(9981))
        assertEquals(R.drawable.app_bg, PosterSample.Local.model(9981))
        assertEquals("http://127.0.0.1:9981/invalid-image", PosterSample.Failure.model(9981))
    }

    @Test fun serverServesOnlyItsSamplesAndReleasesItsLoopbackPort() {
        val png = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGMQ7NgNAAICAVV2vWmZAAAAAElFTkSuQmCC"
        )
        val server = PosterServer { png.inputStream() }
        server.start()
        val port = server.listeningPort
        try {
            assertEquals("127.0.0.1", server.hostname)
            assertTrue(port > 0)
            val image = URL(PosterSample.Network.model(port) as String).openConnection()
            assertEquals("image/png", image.contentType)
            assertArrayEquals(png, image.getInputStream().use { it.readBytes() })
            val invalid = URL(PosterSample.Failure.model(port) as String).openConnection()
            assertEquals("not an image", invalid.getInputStream().bufferedReader().use { it.readText() })
            val unknown = URL("http://127.0.0.1:$port/action").openConnection() as HttpURLConnection
            try {
                assertEquals(404, unknown.responseCode)
            } finally {
                unknown.disconnect()
            }
        } finally {
            server.stop()
        }
        ServerSocket().use { socket ->
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port))
        }
    }
}
