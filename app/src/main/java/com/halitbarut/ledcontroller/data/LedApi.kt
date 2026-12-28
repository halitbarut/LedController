package com.halitbarut.ledcontroller.data

import android.annotation.SuppressLint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.decodeBase64
import java.io.IOException
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** [code] is either sent by the server or one of the constants below. The UI translates it. */
class ApiException(val code: String, cause: Throwable? = null) : Exception(code, cause) {
    companion object {
        const val UNREACHABLE = "server_unreachable"
        const val WRONG_SERVER = "server_changed"
        const val UNAUTHORIZED = "unauthorized"
        const val INTERNAL = "internal_error"
    }
}

private class WrongCertificate : CertificateException("The certificate does not match the paired server")

/** Accepts exactly one certificate: the one whose fingerprint was in the QR code. */
@SuppressLint("CustomX509TrustManager")
private class PinnedCertificate(fingerprint: String) : X509TrustManager {
    private val expected = fingerprint.decodeBase64()?.toByteArray() ?: ByteArray(0)

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        val actual = MessageDigest.getInstance("SHA-256").digest(chain[0].encoded)
        if (!MessageDigest.isEqual(actual, expected)) throw WrongCertificate()
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String): Unit =
        throw CertificateException()

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

/** Talks to one server. Its addresses are tried together, so home Wi-Fi and an outside address both just work. */
class LedApi(
    private val hosts: List<String>,
    private val port: Int,
    fingerprint: String,
    private val token: String? = null,
    private val language: () -> String = { "en" },
) {
    constructor(server: Server, language: () -> String) :
        this(server.hosts, server.port, server.fingerprint, server.token, language)

    @Volatile
    private var host = hosts.first()

    private val http = run {
        val trust = PinnedCertificate(fingerprint)
        val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
        OkHttpClient.Builder()
            .sslSocketFactory(tls.socketFactory, trust)
            // The exact certificate is already verified; its name cannot match a changing home address.
            .hostnameVerifier { _, _ -> true }
            .followRedirects(false)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(75, TimeUnit.SECONDS) // Searching for the LED and retrying takes a while.
            .pingInterval(15, TimeUnit.SECONDS)
            .build()
    }

    /** Finds an address that answers and uses it from now on. */
    suspend fun locate() = coroutineScope {
        val results = Channel<Result<String>>(Channel.UNLIMITED)
        val attempts = hosts.map { candidate ->
            launch {
                results.send(
                    try {
                        withTimeout(8_000) { call("GET", "health", on = candidate) }
                        Result.success(candidate)
                    } catch (error: TimeoutCancellationException) {
                        Result.failure(ApiException(ApiException.UNREACHABLE, error))
                    } catch (error: ApiException) {
                        Result.failure(error)
                    }
                )
            }
        }
        var failure = ApiException(ApiException.UNREACHABLE)
        var found: String? = null
        for (attempt in hosts) {
            val result = results.receive()
            found = result.getOrNull()
            if (found != null) break
            val error = result.exceptionOrNull() as ApiException
            if (error.code == ApiException.WRONG_SERVER) failure = error
        }
        attempts.forEach { it.cancel() }
        host = found ?: throw failure
    }

    suspend fun pair(code: String, phone: String): String {
        val body = JsonObject(mapOf("code" to JsonPrimitive(code), "name" to JsonPrimitive(phone)))
        return parse<JsonObject>(call("POST", "pair", body.toString())).getValue("token").jsonPrimitive.content
    }

    suspend fun connectLed(): Status = parse(call("POST", "connect", "{}"))
    suspend fun send(command: Command): Status =
        parse(call("POST", "command", json.encodeToString(command)))

    suspend fun effects(): List<Effect> = parse(call("GET", "effects"))
    suspend fun scan(): List<LedDevice> = parse(call("POST", "scan", "{}"))
    suspend fun selectLed(address: String, name: String): Status =
        parse(call("PUT", "led", json.encodeToString(LedDevice(address, name))))

    suspend fun setIdleTimeout(seconds: Int): Status =
        parse(call("PATCH", "settings", """{"idle_timeout":$seconds}"""))

    suspend fun phones(): List<Phone> = parse(call("GET", "phones"))
    suspend fun removePhone(id: String) {
        call("DELETE", "phones/$id")
    }

    /** Status updates. The server keeps the LED connected for as long as this is collected. */
    fun live(): Flow<Status> = callbackFlow {
        val socket = http.newWebSocket(request("GET", "live"), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    trySend(parse<Status>(text))
                } catch (error: ApiException) {
                    close(error)
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                close(ApiException(if (code == 4001) ApiException.UNAUTHORIZED else ApiException.UNREACHABLE))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                close(if (response?.code == 401) ApiException(ApiException.UNAUTHORIZED) else t.toApiException())
            }
        })
        awaitClose { if (!socket.close(1000, null)) socket.cancel() }
    }

    private fun request(method: String, path: String, body: String? = null, on: String = host) = Request.Builder()
        .url("https://${if (':' in on) on else "$on:$port"}/api/v1/$path")
        .method(method, body?.toRequestBody("application/json".toMediaType()))
        .header("Accept-Language", language())
        .apply { if (token != null) header("Authorization", "Bearer $token") }
        .build()

    private suspend fun call(method: String, path: String, body: String? = null, on: String = host): String =
        suspendCancellableCoroutine { continuation ->
            val call = http.newCall(request(method, path, body, on))
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) =
                    continuation.resumeWithException(e.toApiException())

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            val text = it.body!!.string()
                            if (it.isSuccessful) text else throw ApiException(errorCode(text))
                        }
                    }
                    result.fold(continuation::resume) {
                        continuation.resumeWithException(it as? ApiException ?: it.toApiException())
                    }
                }
            })
        }

    companion object {
        @OptIn(ExperimentalSerializationApi::class)
        private val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

        private inline fun <reified T> parse(text: String): T = try {
            json.decodeFromString<T>(text)
        } catch (error: SerializationException) {
            throw ApiException(ApiException.INTERNAL, error)
        }

        private fun errorCode(text: String) = runCatching {
            json.parseToJsonElement(text).jsonObject.getValue("error").jsonObject.getValue("code").jsonPrimitive.content
        }.getOrDefault(ApiException.INTERNAL)

        private fun Throwable.toApiException(): ApiException {
            if (this is CancellationException) throw this
            val wrongServer = generateSequence(this) { it.cause }.any { it is WrongCertificate }
            return ApiException(if (wrongServer) ApiException.WRONG_SERVER else ApiException.UNREACHABLE, this)
        }
    }
}
