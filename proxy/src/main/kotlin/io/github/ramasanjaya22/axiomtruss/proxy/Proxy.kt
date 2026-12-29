package io.github.ramasanjaya22.axiomtruss.proxy

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.github.ramasanjaya22.axiomtruss.api.ApiProvider
import io.github.ramasanjaya22.axiomtruss.core.analyze
import io.github.ramasanjaya22.axiomtruss.reinforce.PatchProvider
import io.github.ramasanjaya22.axiomtruss.reinforce.ReinforceRequest
import io.github.ramasanjaya22.axiomtruss.reinforce.reinforce
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlin.system.exitProcess
import kotlinx.serialization.json.Json

private const val MAX_BODY_BYTES = 64 * 1024
private const val MAX_NODES = 100
private const val MAX_MEMBERS = 400

private fun HttpExchange.reply(status: Int, body: String) {
    val bytes = body.toByteArray()
    responseHeaders.add("content-type", "application/json")
    sendResponseHeaders(status, bytes.size.toLong())
    responseBody.use { it.write(bytes) }
}

private fun HttpExchange.handle(provider: PatchProvider) {
    if (requestMethod != "POST") return reply(405, "{}")
    // Requiring JSON keeps web pages from posting here with a simple cross-origin request.
    if (requestHeaders.getFirst("content-type")?.startsWith("application/json") != true) {
        return reply(415, "{}")
    }
    val body = requestBody.readNBytes(MAX_BODY_BYTES + 1)
    if (body.size > MAX_BODY_BYTES) return reply(413, "{}")
    val request =
        try {
            Json.decodeFromString<ReinforceRequest>(body.decodeToString()).also {
                require(it.truss.nodes.size <= MAX_NODES && it.truss.members.size <= MAX_MEMBERS)
                analyze(it.truss, it.loads) // rejects malformed structures before any paid call
            }
        } catch (e: IllegalArgumentException) {
            return reply(400, """{"error":"invalid structure or load"}""")
        }
    reply(200, Json.encodeToString(reinforce(request.truss, request.loads, provider)))
}

/** `POST /reinforce` on the loopback interface. The API key stays in this process. */
fun proxyServer(provider: PatchProvider, port: Int): HttpServer =
    HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 0).apply {
        createContext("/reinforce") { exchange ->
            exchange.use {
                try {
                    it.handle(provider)
                } catch (e: Exception) {
                    System.err.println("reinforce failed: $e")
                    // The answer may already be on its way, or the caller gone.
                    runCatching { it.reply(500, """{"error":"internal error"}""") }
                }
            }
        }
    }

fun main() {
    val key = System.getenv("ANTHROPIC_API_KEY")?.takeIf { it.isNotBlank() }
    if (key == null) {
        System.err.println("Set ANTHROPIC_API_KEY. The proxy only uses the API, never a subscription.")
        exitProcess(2)
    }
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8787
    proxyServer(ApiProvider(key), port).start()
    println("Listening on http://127.0.0.1:$port/reinforce")
}
