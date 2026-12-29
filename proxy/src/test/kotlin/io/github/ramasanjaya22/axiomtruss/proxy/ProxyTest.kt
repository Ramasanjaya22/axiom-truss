package io.github.ramasanjaya22.axiomtruss.proxy

import io.github.ramasanjaya22.axiomtruss.core.DEMO_LOAD_NEWTON
import io.github.ramasanjaya22.axiomtruss.core.deckLoads
import io.github.ramasanjaya22.axiomtruss.core.demoBridge
import io.github.ramasanjaya22.axiomtruss.reinforce.Answer
import io.github.ramasanjaya22.axiomtruss.reinforce.Outcome
import io.github.ramasanjaya22.axiomtruss.reinforce.ReinforceRequest
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyTest {
    private var calls = 0
    private val bridge = demoBridge()
    private val request =
        Json.encodeToString(
            ReinforceRequest(bridge.sever(9), deckLoads(bridge, DEMO_LOAD_NEWTON))
        )
    private var server =
        proxyServer(
                provider = {
                    calls++
                    Answer("""{"add":[{"a":0,"b":10,"areaCm2":12}],"enlarge":[]}""", "fake")
                },
                port = 0,
                token = "secret",
            )
            .apply { start() }

    @After fun stop() = server.stop(0)

    private fun send(
        body: String?,
        token: String? = "secret",
        type: String = "application/json",
    ): HttpResponse<String> {
        val builder =
            HttpRequest.newBuilder(URI("http://127.0.0.1:${server.address.port}/reinforce"))
        builder.header("content-type", type)
        if (token != null) builder.header("x-proxy-token", token)
        if (body != null) builder.POST(HttpRequest.BodyPublishers.ofString(body))
        return HttpClient.newHttpClient().send(builder.build(), HttpResponse.BodyHandlers.ofString())
    }

    @Test
    fun answersWithTheOutcome() {
        val response = send(request)
        assertEquals(200, response.statusCode())
        val outcome = Json.decodeFromString<Outcome>(response.body())
        assertTrue(outcome.accepted)
        assertEquals("fake", outcome.attempts.single().provider)
    }

    @Test
    fun listensOnLoopbackOnly() {
        assertTrue(server.address.address.isLoopbackAddress)
    }

    @Test
    fun rejectsBadRequestsWithoutCallingTheModel() {
        assertEquals(405, send(null).statusCode())
        assertEquals(401, send(request, token = null).statusCode())
        assertEquals(401, send(request, token = "wrong").statusCode())
        assertEquals(415, send(request, type = "text/plain").statusCode())
        assertEquals(400, send("{nope").statusCode())
        assertEquals(400, send(request.replace("\"area\":0.0012", "\"area\":-1.0")).statusCode())
        assertEquals(413, send("x".repeat(70_000)).statusCode())
        assertEquals(0, calls)
    }
}
