// Copyright (c) 2026 jiadou
// SPDX-License-Identifier: MIT

package com.hive.agent.ai.providers

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.hive.plugin.agent.model.AttachmentType
import com.hive.agent.utils.AgentToolMapping
import com.hive.agent.utils.OpenAiToolNameCodec
import com.hive.plugin.agent.model.ChatAttachment
import com.hive.plugin.agent.model.ChatMessage
import com.hive.plugin.agent.model.FunctionCall
import com.hive.plugin.agent.model.FunctionDefinition
import com.hive.plugin.agent.model.MessageRole
import com.hive.plugin.agent.model.ToolCall
import com.hive.plugin.agent.model.ToolDefinition
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAIProviderTest {

    private val provider = TestOpenAIProvider()
    private val toolCall = ToolCall(
        id = "call_1",
        function = FunctionCall("demo_tool", JsonObject())
    )

    @Test
    fun `tool calls are only serialized on assistant messages`() = runBlocking {
        val request = provider.buildRequest(
            model = "custom-model",
            messages = listOf(
                ChatMessage(
                    role = MessageRole.ASSISTANT,
                    content = null,
                    toolCalls = listOf(toolCall)
                ),
                ChatMessage(
                    role = MessageRole.TOOL,
                    content = "tool output",
                    toolCallId = toolCall.id,
                    toolCalls = listOf(toolCall),
                    toolCallResult = "tool output"
                )
            ),
            temperature = 0.7f,
            maxTokens = 100,
            stream = false,
            tools = null
        )

        val messages = JsonParser().parse(request)
            .asJsonObject["messages"]
            .asJsonArray
        val assistant = messages[0].asJsonObject
        val tool = messages[1].asJsonObject

        assertEquals("assistant", assistant["role"].asString)
        assertTrue(assistant.has("tool_calls"))
        assertFalse(assistant.has("tool_call_id"))

        assertEquals("tool", tool["role"].asString)
        assertEquals(toolCall.id, tool["tool_call_id"].asString)
        assertFalse(tool.has("tool_calls"))
        assertFalse(tool.has("tool_result"))
    }

    @Test
    fun `tool image attachments are deferred after all tool responses`() = runBlocking {
        val call1 = ToolCall(id = "call_1", function = FunctionCall("t1", JsonObject()))
        val call2 = ToolCall(id = "call_2", function = FunctionCall("t2", JsonObject()))
        val request = provider.buildRequest(
            model = "custom-model",
            messages = listOf(
                ChatMessage(
                    role = MessageRole.ASSISTANT,
                    content = null,
                    toolCalls = listOf(call1, call2)
                ),
                ChatMessage(
                    role = MessageRole.TOOL,
                    content = "out1",
                    toolCallId = call1.id,
                    toolCallResult = "out1",
                    attachments = mutableListOf(
                        ChatAttachment(
                            type = AttachmentType.IMAGE,
                            url = "data:image/png;base64,abc"
                        )
                    )
                ),
                ChatMessage(
                    role = MessageRole.TOOL,
                    content = "out2",
                    toolCallId = call2.id,
                    toolCallResult = "out2"
                )
            ),
            temperature = 0.7f,
            maxTokens = 100,
            stream = false,
            tools = null
        )

        val messages = JsonParser().parse(request)
            .asJsonObject["messages"]
            .asJsonArray
            .map { it.asJsonObject["role"].asString }

        assertEquals(
            listOf("assistant", "tool", "tool", "user"),
            messages
        )
    }

    @Test
    fun `non assistant messages never serialize tool calls`() = runBlocking {
        val request = provider.buildRequest(
            model = "custom-model",
            messages = listOf(
                ChatMessage(MessageRole.SYSTEM, "system", toolCalls = listOf(toolCall)),
                ChatMessage(MessageRole.USER, "user", toolCalls = listOf(toolCall))
            ),
            temperature = 0.7f,
            maxTokens = 100,
            stream = false,
            tools = null
        )

        val messages = JsonParser().parse(request)
            .asJsonObject["messages"]
            .asJsonArray

        messages.forEach { message ->
            assertFalse(message.asJsonObject.has("tool_calls"))
            assertFalse(message.asJsonObject.has("tool_call_id"))
        }
    }

    @Test
    fun `tool names are encoded for openai compatible requests`() = runBlocking {
        val mappedTools = AgentToolMapping.map(
            listOf(
                ToolDefinition(
                    function = FunctionDefinition(
                        name = "buildin.click",
                        description = "click",
                        parameters = JsonObject()
                    )
                )
            ),
            createDef = { type, func -> provider.createToolDefinitionPublic(type, func) },
            createFunc = { name, desc, params ->
                provider.createFunctionDefinitionPublic(name, desc, params)
            }
        )
        val request = provider.buildRequest(
            model = "custom-model",
            messages = listOf(
                ChatMessage(
                    role = MessageRole.ASSISTANT,
                    content = null,
                    toolCalls = listOf(
                        ToolCall(
                            id = "call_1",
                            function = FunctionCall("buildin.click", JsonObject())
                        )
                    )
                )
            ),
            temperature = 0.7f,
            maxTokens = 100,
            stream = false,
            tools = mappedTools
        )

        val root = JsonParser().parse(request).asJsonObject
        val tools = root["tools"].asJsonArray
        val functionName = tools[0].asJsonObject["function"].asJsonObject["name"].asString
        val historyName = root["messages"].asJsonArray[0].asJsonObject["tool_calls"]
            .asJsonArray[0].asJsonObject["function"].asJsonObject["name"].asString
        val expected = OpenAiToolNameCodec.encode("buildin.click")

        assertEquals(expected, functionName)
        assertEquals(expected, historyName)
        assertFalse(functionName.contains('.'))
        assertEquals("buildin.click", OpenAiToolNameCodec.decode(functionName))
    }

    private class TestOpenAIProvider : OpenAIProvider() {
        override fun getProviderInfo(): com.hive.plugin.agent.ProviderInfo =
            com.hive.plugin.agent.ProviderInfo(
                name = "openai",
                displayName = "OpenAI",
                description = "OpenAI",
                defaultModelId = "gpt-4o-mini",
                defaultMultiModelId = null,
                isEnabled = true,
                tags = emptyList(),
                apiKeyPrefix = "",
                apiKeyValidateMsg = "",
                apiUrl = "https://api.openai.com/v1",
                sortIndex = 1
            )

        fun createToolDefinitionPublic(type: String, func: Any): Any =
            createToolDefinition(type, func)

        fun createFunctionDefinitionPublic(
            name: String,
            desc: String,
            params: JsonObject
        ): Any = createFunctionDefinition(name, desc, params)

        suspend fun buildRequest(
            model: String,
            messages: List<ChatMessage>,
            temperature: Float,
            maxTokens: Int,
            stream: Boolean,
            tools: List<Any>?
        ): String = buildChatRequest(model, messages, temperature, maxTokens, stream, tools, null)
    }
}
