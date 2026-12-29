package io.github.ramasanjaya22.axiomtruss.api

import com.sun.net.httpserver.HttpServer
import io.github.ramasanjaya22.axiomtruss.reinforce.PATCH_SCHEMA
import io.github.ramasanjaya22.axiomtruss.reinforce.Prompt
import io.github.ramasanjaya22.axiomtruss.reinforce.ProviderException
import java.net.InetSocketAddress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private val prompt = Prompt("system text", "user text", PATCH_SCHEMA)

/** A local stand-in for the Messages API. */
class ApiProviderTest {
    private var server: HttpServer? = null
    private var requestBody = ""
    private var credential: String? = null

    private fun provider(status: Int, body: String): ApiProvider {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.createContext("/") { exchange ->
            requestBody = exchange.requestBody.readBytes().decodeToString()
            val headers = exchange.requestHeaders
            credential = headers.getFirst("x-api-key") ?: headers.getFirst("authorization")?.removePrefix("Bearer ")
            val bytes = body.toByteArray()
            exchange.responseHeaders.add("content-type", "application/json")
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        s.start()
        server = s
        return ApiProvider("test-key", "http://127.0.0.1:${s.address.port}", maxRetries = 0)
    }

    @After fun stop() {
        server?.stop(0)
    }

    private fun error(type: String, message: String) =
        """{"type":"error","error":{"type":"$type","message":"$message"}}"""

    @Test
    fun returnsTheJsonAndNamesTheModel() {
        val reply =
            """{"id":"msg_1","type":"message","role":"assistant","model":"claude-sonnet-5-6",
            "content":[{"type":"text","text":"{\"add\":[],\"enlarge\":[]}"}],
            "stop_reason":"end_turn","stop_sequence":null,
            "usage":{"input_tokens":1,"output_tokens":1}}"""
        val answer = provider(200, reply).propose(prompt)
        assertEquals("""{"add":[],"enlarge":[]}""", answer.json)
        assertEquals("Anthropic API (claude-sonnet-5-6)", answer.provider)
        assertEquals("test-key", credential) // only the key we passed in
        assertTrue("claude-sonnet-5-6" in requestBody)
        assertTrue("json_schema" in requestBody)
        assertTrue("system text" in requestBody && "user text" in requestBody)
    }

    @Test
    fun authBillingAndRateLimitAllowTheFallback() {
        val cases =
            listOf(
                401 to error("authentication_error", "bad key"),
                402 to error("billing_error", "pay up"),
                403 to error("permission_error", "no"),
                429 to error("rate_limit_error", "slow down"),
                400 to error("invalid_request_error", "Your credit balance is too low"),
            )
        for ((status, body) in cases) {
            val p = provider(status, body)
            assertThrows("$status", ApiUnavailable::class.java) { p.propose(prompt) }
            stop()
        }
    }

    @Test
    fun otherErrorsDoNotAllowTheFallback() {
        val p = provider(400, error("invalid_request_error", "bad schema"))
        val thrown = assertThrows(ProviderException::class.java) { p.propose(prompt) }
        assertFalse(thrown is ApiUnavailable)
    }
}
