package io.github.ramasanjaya22.axiomtruss.api

import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.BadRequestException
import com.anthropic.errors.PaymentRequiredException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.beta.messages.BetaJsonOutputFormat
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.MessageCreateParams
import io.github.ramasanjaya22.axiomtruss.reinforce.Answer
import io.github.ramasanjaya22.axiomtruss.reinforce.PatchProvider
import io.github.ramasanjaya22.axiomtruss.reinforce.Prompt
import io.github.ramasanjaya22.axiomtruss.reinforce.ProviderException
import kotlin.jvm.optionals.getOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject

const val MODEL = "claude-sonnet-5-6"

/** The API refused the key, the account or the request rate: another provider may take over. */
class ApiUnavailable(message: String, cause: Throwable) : ProviderException(message, cause)

/** Plain Kotlin values of a schema, which is what the SDK's [JsonValue] accepts. */
private fun JsonElement.plain(): Any? =
    when (this) {
        is JsonObject -> mapValues { it.value.plain() }
        is JsonArray -> map { it.plain() }
        is JsonPrimitive -> if (isString) content else booleanOrNull ?: content.toDouble()
    }

/**
 * Calls the Messages API with an API key and nothing else: the client is deliberately not built from
 * the environment, so no OAuth token or login profile can reach the API.
 */
class ApiProvider(apiKey: String, baseUrl: String? = null, maxRetries: Int = 2) : PatchProvider {
    private val client =
        AnthropicOkHttpClient.builder()
            .apiKey(apiKey)
            .maxRetries(maxRetries)
            .apply { if (baseUrl != null) baseUrl(baseUrl) }
            .build()

    override fun propose(prompt: Prompt): Answer {
        val schema = BetaJsonOutputFormat.Schema.builder()
        Json.parseToJsonElement(prompt.schema).jsonObject.forEach { (key, value) ->
            schema.putAdditionalProperty(key, JsonValue.from(value.plain()))
        }
        val params =
            MessageCreateParams.builder()
                .model(MODEL)
                .maxTokens(16000L)
                .system(prompt.system)
                .addUserMessage(prompt.user)
                .outputConfig(
                    BetaOutputConfig.builder()
                        .format(BetaJsonOutputFormat.builder().schema(schema.build()).build())
                        .build()
                )
                // A declined request is retried server side on the model Anthropic recommends.
                .addBeta("server-side-fallback-2026-07-01")
                .fallbacksDefault()
                .build()
        val message =
            try {
                client.beta().messages().create(params)
            } catch (e: AnthropicException) {
                throw classify(e)
            }
        val stop = message.stopReason().getOrNull()
        val text = message.content().mapNotNull { it.text().getOrNull()?.text() }.lastOrNull()
        // Anything but a normal finish is handed on as text the patch parser will reject.
        val json = if (stop == BetaStopReason.END_TURN && text != null) text else "stopped: $stop"
        return Answer(json, "Anthropic API (${message.model().asString()})")
    }

    private fun classify(e: AnthropicException): ProviderException {
        val unavailable =
            e is UnauthorizedException ||
                e is PaymentRequiredException ||
                e is PermissionDeniedException ||
                e is RateLimitException ||
                (e is BadRequestException && "credit balance" in e.message.orEmpty())
        val status = (e as? AnthropicServiceException)?.statusCode()
        val message = "Anthropic API error${status?.let { " $it" } ?: ""}: ${e.message}"
        return if (unavailable) ApiUnavailable(message, e) else ProviderException(message, e)
    }
}
