package io.github.ramasanjaya22.axiomtruss.content

import io.github.ramasanjaya22.axiomtruss.BuildConfig
import io.github.ramasanjaya22.axiomtruss.reinforce.Outcome
import io.github.ramasanjaya22.axiomtruss.reinforce.ReinforceRequest
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.serialization.json.Json

/** Blocking call to the user's own proxy. The app holds no API key. */
fun askProxy(state: BridgeState): Outcome {
    var connection: HttpURLConnection? = null
    return try {
        connection = URL("${BuildConfig.PROXY_URL}/reinforce").openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 5_000
        connection.readTimeout = 300_000
        connection.doOutput = true
        connection.setRequestProperty("content-type", "application/json")
        val body = Json.encodeToString(ReinforceRequest.serializer(), ReinforceRequest(state.truss, state.loads))
        connection.outputStream.use { it.write(body.toByteArray()) }
        if (connection.responseCode != 200) {
            Outcome(accepted = false, error = "proxy answered ${connection.responseCode}")
        } else {
            val text = connection.inputStream.use { it.readBytes().decodeToString() }
            Json.decodeFromString(Outcome.serializer(), text)
        }
    } catch (e: IOException) {
        Outcome(accepted = false, error = "no proxy at ${BuildConfig.PROXY_URL} (${e.message})")
    } catch (e: IllegalArgumentException) {
        Outcome(accepted = false, error = "unreadable answer from the proxy")
    } finally {
        connection?.disconnect()
    }
}
