package com.halitbarut.ledcontroller.data

import java.net.URI
import java.net.URLDecoder

/** The content of the QR code shown by `ledcontroller pair`. A host may carry its own port, as in `name:10000`. */
data class PairingLink(val hosts: List<String>, val port: Int, val fingerprint: String, val code: String) {
    companion object {
        private val HOST = Regex("[A-Za-z0-9._-]{1,253}(:[0-9]{1,5})?")

        private fun isValid(host: String) =
            HOST.matches(host) && (':' !in host || host.substringAfter(':').toInt() in 1..65535)

        fun parse(text: String): PairingLink? = runCatching {
            val uri = URI(text.trim())
            require(uri.scheme == "ledcontroller" && uri.host == "pair")
            val query = uri.rawQuery.split("&").associate {
                val (key, value) = it.split("=", limit = 2)
                key to URLDecoder.decode(value, "UTF-8")
            }
            val hosts = query.getValue("h").split(",")
            require(hosts.size <= 10 && hosts.all(::isValid))
            val port = query.getValue("p").toInt()
            require(port in 1..65535)
            val fingerprint = query.getValue("f")
            require(fingerprint.length == 43)
            PairingLink(hosts, port, fingerprint, query.getValue("c").also { require(it.isNotEmpty()) })
        }.getOrNull()
    }
}
