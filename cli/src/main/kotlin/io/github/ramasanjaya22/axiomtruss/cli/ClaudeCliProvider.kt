package io.github.ramasanjaya22.axiomtruss.cli

import io.github.ramasanjaya22.axiomtruss.api.MODEL
import io.github.ramasanjaya22.axiomtruss.reinforce.Answer
import io.github.ramasanjaya22.axiomtruss.reinforce.PatchProvider
import io.github.ramasanjaya22.axiomtruss.reinforce.Prompt
import io.github.ramasanjaya22.axiomtruss.reinforce.ProviderException
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val TIMEOUT_SECONDS = 300L

/** Variables that would make `claude` bill an API key or talk to another backend. */
private fun isApiSetting(name: String) =
    name.startsWith("ANTHROPIC_") || name.startsWith("CLAUDE_CODE_USE_")

/**
 * Runs the official `claude` binary once, non-interactively and with no tools. The binary handles
 * the signed-in user's login itself; this class never looks at credentials.
 *
 * Only for a local run by that user. Do not use it in a server or ship it in an app.
 */
class ClaudeCliProvider(
    private val command: List<String> = listOf("claude"),
    private val env: Map<String, String> = System.getenv(),
) : PatchProvider {
    override fun propose(prompt: Prompt): Answer {
        // An empty working directory, so no project instructions or settings are picked up.
        val dir = Files.createTempDirectory("axiom-claude").toFile()
        try {
            val stdin = dir.resolve("in").apply { writeText(prompt.user) }
            val stdout = dir.resolve("out")
            val stderr = dir.resolve("err")
            val args =
                listOf(
                    "-p",
                    "--output-format", "json",
                    "--json-schema", prompt.schema,
                    "--tools", "",
                    "--safe-mode",
                    "--setting-sources", "",
                    "--strict-mcp-config",
                    "--no-session-persistence",
                    "--model", MODEL,
                    "--system-prompt", prompt.system,
                )
            val builder =
                ProcessBuilder(command + args)
                    .directory(dir)
                    .redirectInput(stdin)
                    .redirectOutput(stdout)
                    .redirectError(stderr)
            builder.environment().apply {
                clear()
                putAll(env.filterKeys { !isApiSetting(it) })
            }
            val process =
                try {
                    builder.start()
                } catch (e: IOException) {
                    throw ProviderException("could not start the claude CLI: ${e.message}", e)
                }
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                throw ProviderException("claude CLI timed out after $TIMEOUT_SECONDS s")
            }
            return parse(process.exitValue(), stdout.readText(), stderr.readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun parse(exit: Int, stdout: String, stderr: String): Answer {
        val envelope =
            try {
                Json.parseToJsonElement(stdout).jsonObject
            } catch (e: IllegalArgumentException) {
                null
            }
        val result = envelope?.get("result")?.jsonPrimitive?.contentOrNull
        val failed = envelope?.get("is_error")?.jsonPrimitive?.booleanOrNull == true
        if (exit != 0 || envelope == null || failed) {
            val detail = result ?: stderr.ifBlank { stdout }
            throw ProviderException("claude CLI failed (exit $exit): ${detail.take(300)}")
        }
        val json = (envelope["structured_output"] as? JsonObject)?.toString() ?: result.orEmpty()
        return Answer(json, "claude CLI (your own login)")
    }
}
