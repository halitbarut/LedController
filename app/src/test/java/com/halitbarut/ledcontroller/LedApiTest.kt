package com.halitbarut.ledcontroller

import com.halitbarut.ledcontroller.data.ApiException
import com.halitbarut.ledcontroller.data.Command
import com.halitbarut.ledcontroller.data.LedApi
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.ByteString.Companion.toByteString
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import java.security.MessageDigest

class LedApiTest {
    private val server = MockWebServer()
    private val certificate = HeldCertificate.Builder().commonName("LedController").build()
    private val fingerprint = MessageDigest.getInstance("SHA-256").digest(certificate.certificate.encoded)
        .toByteString().base64Url().trimEnd('=')

    @Before
    fun start() {
        val tls = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        server.useHttps(tls.sslSocketFactory(), false)
        server.start()
    }

    @After
    fun stop() = server.shutdown()

    private fun api(fingerprint: String = this.fingerprint, hosts: List<String> = listOf("127.0.0.1")) =
        LedApi(hosts, server.port, fingerprint, "secret")

    @Test
    fun `uses the address that answers`() = runBlocking {
        server.enqueue(MockResponse().setBody("{}"))
        server.enqueue(MockResponse().setBody("[]"))
        val api = api(hosts = listOf("does-not-exist.invalid", "127.0.0.1"))
        api.locate()
        assertEquals(emptyList<Any>(), api.effects())
    }

    @Test
    fun `an address can have its own port`() = runBlocking {
        server.enqueue(MockResponse().setBody("{}"))
        LedApi(listOf("127.0.0.1:${server.port}"), 1, fingerprint).locate()
        assertEquals("/api/v1/health", server.takeRequest().path)
    }

    @Test
    fun `never sends anything to a server with another certificate`() {
        val error = assertThrows(ApiException::class.java) { runBlocking { api("A".repeat(43)).locate() } }
        assertEquals(ApiException.WRONG_SERVER, error.code)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `sends only the changed fields and passes on error codes`() {
        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":{"code":"led_not_found","message":""}}"""))
        val error = assertThrows(ApiException::class.java) { runBlocking { api().send(Command(brightness = 40)) } }
        assertEquals("led_not_found", error.code)
        val request = server.takeRequest()
        assertEquals("""{"brightness":40}""", request.body.readUtf8())
        assertEquals("Bearer secret", request.getHeader("Authorization"))
    }

    @Test
    fun `reports an unreachable server`() {
        server.shutdown()
        val error = assertThrows(ApiException::class.java) { runBlocking { api().locate() } }
        assertEquals(ApiException.UNREACHABLE, error.code)
    }
}
