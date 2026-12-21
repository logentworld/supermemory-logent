package com.sleepysoong.logent.supermemory

import com.sleepysoong.logent.plugin.PluginContext
import com.sleepysoong.logent.plugin.PluginHost
import com.sleepysoong.logent.plugin.PluginTool
import com.sleepysoong.logent.plugin.ToolAccess
import com.sleepysoong.logent.plugin.ToolResult
import com.sleepysoong.logent.plugin.array
import com.sleepysoong.logent.plugin.integer
import com.sleepysoong.logent.plugin.text
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * `supermemory` 도구예요.
 *
 * 호스트가 [PluginHost.ensureReady][com.sleepysoong.logent.plugin.LogentPlugin.ensureReady]로
 * 넘겨 준 호스트를 붙잡아 두고, 실행할 때마다 설정에서 키·네임스페이스를 다시 읽어요.
 * 그래서 설정을 바꾸면 다음 호출부터 바로 반영돼요.
 */
internal class SupermemoryTool {
    @Volatile
    internal var host: PluginHost? = null

    private val client: SupermemoryClient by lazy(LazyThreadSafetyMode.PUBLICATION) {
        SupermemoryClient(
            apiKey = { host?.setting(SupermemoryPlugin.KEY_API_KEY).orEmpty() },
            namespace = { host?.setting(SupermemoryPlugin.KEY_NAMESPACE).orEmpty() },
            transport = { request ->
                host?.http(request)
                    ?: Result.failure(IllegalStateException("플러그인 준비가 끝나지 않았어요."))
            },
        )
    }

    fun definition(): PluginTool = PluginTool(
        spec = SupermemorySpec.supermemory,
        access = WRITE_ACCESS,
        childVisible = false,
    ) { arguments, context -> execute(arguments, context) }

    @Suppress("UNUSED_PARAMETER")
    internal suspend fun execute(arguments: JsonObject, context: PluginContext): ToolResult {
        if (host == null) return NOT_READY_RESULT
        return when (val action = arguments.text("action")?.trim()?.lowercase(Locale.ROOT)) {
            "save" -> client.save(content = arguments.text("content").orEmpty())
            "recall" -> client.recall(
                query = arguments.text("query").orEmpty(),
                limit = arguments.integer("limit") ?: SupermemorySpec.DEFAULT_RECALL_LIMIT,
            )
            "context" -> client.context()
            "forget" -> client.forget(ids = extractIds(arguments.array("ids")))
            null, "" -> MISSING_ACTION_REPLY
            else -> SupermemoryReply(
                "지원하지 않는 action '$action'이에요. save·recall·context·forget 중 하나를 써 주세요.",
                isError = true,
            )
        }.toToolResult()
    }

    private fun extractIds(array: JsonArray?): List<String> {
        if (array == null || array.isEmpty()) return emptyList()
        return buildList(array.size) {
            for (element in array) {
                idOf(element)?.let(::add)
            }
        }
    }

    private fun idOf(element: JsonElement): String? =
        (element as? JsonPrimitive)
            ?.takeIf { it.isString }
            ?.content
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    private fun SupermemoryReply.toToolResult(): ToolResult = ToolResult(text = text, isError = isError)

    private companion object {
        val WRITE_ACCESS = setOf(ToolAccess.WRITE)
        val NOT_READY_RESULT = ToolResult(
            "Supermemory 플러그인이 아직 준비되지 않았어요. 잠시 후 다시 시도해 주세요.",
            isError = true,
        )
        val MISSING_ACTION_REPLY = SupermemoryReply(
            "action이 필요해요. save·recall·context·forget 중 하나를 정해 주세요.",
            isError = true,
        )
    }
}
