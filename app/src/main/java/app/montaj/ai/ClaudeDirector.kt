package app.montaj.ai

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.errors.RateLimitException
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaBase64ImageSource
import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaImageBlockParam
import com.anthropic.models.beta.messages.BetaMessage
import com.anthropic.models.beta.messages.BetaMessageParam
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.BetaTool
import com.anthropic.models.beta.messages.BetaToolResultBlockParam
import com.anthropic.models.beta.messages.MessageCreateParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One editing action Claude can take. [run] executes it in the app and returns a short result. */
class EditorTool(
    val name: String,
    val description: String,
    /** JSON-schema "properties" of the tool input. Every property is required (strict mode). */
    val properties: Map<String, Any>,
    val run: suspend (Map<String, Any?>) -> String,
)

/** Something to show in the chat panel. */
sealed interface ChatItem {
    data class User(val text: String) : ChatItem
    data class Assistant(val text: String) : ChatItem
    /** A tool call Claude made, shown as a small "action" chip. */
    data class Action(val label: String, val ok: Boolean) : ChatItem
}

/**
 * Runs the Claude assistant: a tool-use loop where Claude reads the editor's
 * state and drives it through [EditorTool]s until the request is done.
 * Uses the user's own API key; nothing is stored on any server by the app.
 */
class ClaudeDirector(
    private val apiKey: String,
    private val model: String,
    private val tools: List<EditorTool>,
    /** The user's standing instructions from Settings, added to every request. */
    private val customInstructions: String = "",
) {
    private val history = mutableListOf<BetaMessageParam>()
    private val client: AnthropicClient by lazy { AnthropicOkHttpClient.builder().apiKey(apiKey).build() }

    private val toolDefs: List<BetaTool> = tools.map { t ->
        BetaTool.builder()
            .name(t.name)
            .description(t.description)
            .strict(true)
            .inputSchema(
                BetaTool.InputSchema.builder()
                    .properties(
                        BetaTool.InputSchema.Properties.builder().apply {
                            t.properties.forEach { (k, v) -> putAdditionalProperty(k, JsonValue.from(v)) }
                        }.build()
                    )
                    .required(t.properties.keys.toList())
                    .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                    .build()
            )
            .build()
    }

    fun reset() = history.clear()

    /**
     * Sends one user request and keeps going until Claude is done.
     * @param thumbnails small JPEG previews (already base64) of the clips, sent with the first message only.
     * @param onItem called on the caller's dispatcher for every chat item as it happens.
     */
    suspend fun send(
        userText: String,
        thumbnails: List<Pair<String, String>>,
        onItem: (ChatItem) -> Unit,
    ) {
        onItem(ChatItem.User(userText))
        val blocks = mutableListOf<BetaContentBlockParam>()
        if (history.isEmpty()) {
            thumbnails.forEach { (label, b64) ->
                blocks += BetaContentBlockParam.ofText(label)
                blocks += BetaContentBlockParam.ofImage(
                    BetaImageBlockParam.builder()
                        .source(BetaBase64ImageSource.builder().data(b64).mediaType(BetaBase64ImageSource.MediaType.IMAGE_JPEG).build())
                        .build()
                )
            }
        }
        blocks += BetaContentBlockParam.ofText(userText)
        history += BetaMessageParam.ofUserOfContentBlockParams(blocks)

        repeat(MAX_STEPS) {
            val response = try {
                withContext(Dispatchers.IO) { client.beta().messages().create(params()) }
            } catch (e: UnauthorizedException) {
                history.removeAt(history.lastIndex)
                onItem(ChatItem.Assistant("Your API key was rejected. Please check it in Settings."))
                return
            } catch (e: RateLimitException) {
                history.removeAt(history.lastIndex)
                onItem(ChatItem.Assistant("Claude is busy right now (rate limit). Please try again in a minute."))
                return
            } catch (e: AnthropicServiceException) {
                history.removeAt(history.lastIndex)
                onItem(ChatItem.Assistant("Claude couldn't respond (HTTP ${e.statusCode()}). ${e.message ?: ""}".trim()))
                return
            } catch (e: Exception) {
                history.removeAt(history.lastIndex)
                onItem(ChatItem.Assistant("Couldn't reach Claude: ${e.message ?: "network error"}"))
                return
            }

            // Keep Claude's full reply (including thinking blocks) unchanged in the history.
            history += response.toParam()
            response.content().forEach { b -> b.text().ifPresent { if (it.text().isNotBlank()) onItem(ChatItem.Assistant(it.text())) } }

            val stop = response.stopReason().orElse(null)
            when (stop) {
                BetaStopReason.REFUSAL -> {
                    onItem(ChatItem.Assistant("Claude declined this request. Try wording it differently."))
                    return
                }
                BetaStopReason.TOOL_USE -> history += runTools(response, onItem)
                BetaStopReason.PAUSE_TURN -> Unit // continue the loop
                else -> return
            }
        }
        onItem(ChatItem.Assistant("I stopped after $MAX_STEPS steps. Say \"continue\" if you want me to keep going."))
    }

    private suspend fun runTools(response: BetaMessage, onItem: (ChatItem) -> Unit): BetaMessageParam {
        val results = mutableListOf<BetaContentBlockParam>()
        for (block in response.content()) {
            val use = block.toolUse().orElse(null) ?: continue
            val tool = tools.firstOrNull { it.name == use.name() }
            val (text, ok) = if (tool == null) {
                "Unknown tool ${use.name()}" to false
            } else {
                try {
                    @Suppress("UNCHECKED_CAST")
                    val input = use.input(Map::class.java) as Map<String, Any?>
                    tool.run(input) to true
                } catch (e: Exception) {
                    "Error: ${e.message}" to false
                }
            }
            onItem(ChatItem.Action(prettyName(use.name()), ok))
            results += BetaContentBlockParam.ofToolResult(
                BetaToolResultBlockParam.builder().toolUseId(use.id()).content(text).isError(!ok).build()
            )
        }
        // All results for one turn go back together in a single user message.
        return BetaMessageParam.ofUserOfContentBlockParams(results)
    }

    private fun params(): MessageCreateParams = MessageCreateParams.builder()
        .model(model)
        .maxTokens(16000L)
        .system(
            if (customInstructions.isBlank()) SYSTEM_PROMPT
            else SYSTEM_PROMPT + "\n\nThe user's standing instructions for every edit (follow them unless their message says otherwise):\n" + customInstructions.trim()
        )
        .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.MEDIUM).build())
        // If a request is declined by one model, let the API retry it on a suitable fallback model.
        .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
        .fallbacksDefault()
        .apply { toolDefs.forEach { addTool(it) } }
        .messages(history.toList())
        .build()

    private fun prettyName(tool: String) = tool.replace('_', ' ').replaceFirstChar { it.uppercase() }

    companion object {
        private const val MAX_STEPS = 30

        private val SYSTEM_PROMPT = """
            You are the editing assistant inside Montaj, an Android app that turns the user's photos and videos into a 16:9 landscape montage video with music, transitions and captions.
            You have full control of the editor through tools. Always call get_state first in a conversation, and again whenever you are unsure what the editor looks like now. All times are in milliseconds on the finished video's timeline unless a tool says otherwise.
            Edit like a skilled video editor: a strong opening shot, varied pacing that suits the music, transitions that fit the mood (do not use flashy transitions on every cut), readable captions that do not cover faces when avoidable, and music at a volume that lets speech through when original audio is kept.
            If clip previews are attached, use them to judge which shots are strongest and what the montage is about.
            Do exactly what the user asks. When the request is open-ended ("make it good"), make a complete edit yourself. Only export when the user asks for it or clearly wants the finished video.
            The user can undo all your changes with one tap, so act rather than asking for confirmation, unless the request is genuinely ambiguous.
            When you finish, reply in two or three short, friendly sentences saying what you changed. Do not use markdown headings.
        """.trimIndent()
    }
}
