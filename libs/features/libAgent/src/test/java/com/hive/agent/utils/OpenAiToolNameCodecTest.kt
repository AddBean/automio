// Copyright (c) 2026 jiadou
// SPDX-License-Identifier: MIT

package com.hive.agent.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class OpenAiToolNameCodecTest {
    @Test
    fun `encode and decode round trip`() {
        val raw = "custom.tool_name-v2"
        val encoded = OpenAiToolNameCodec.encode(raw)

        assertFalse(encoded.contains('.'))
        assertEquals(raw, OpenAiToolNameCodec.decode(encoded))
    }

    @Test
    fun `encode escapes underscore too`() {
        val raw = "buildin._hidden"
        val encoded = OpenAiToolNameCodec.encode(raw)

        assertEquals("buildin_u002E__u005F_hidden", encoded)
        assertEquals(raw, OpenAiToolNameCodec.decode(encoded))
    }
}
