// Copyright (c) 2026 jiadou
// SPDX-License-Identifier: MIT

package com.hive.agent.utils

/**
 * Encode tool names into an OpenAI-compatible identifier and decode them back.
 *
 * OpenAI-compatible tool/function names only allow [A-Za-z0-9_-], while the app uses
 * names like `buildin.click` and `custom.123`. We escape every non-allowed character
 * (including `_`) as `_uXXXX_` so the transformation is reversible without side state.
 */
object OpenAiToolNameCodec {
    fun encode(rawName: String): String {
        if (rawName.isEmpty()) return rawName
        val out = StringBuilder(rawName.length)
        rawName.forEach { ch ->
            if (isAllowed(ch)) {
                out.append(ch)
            } else {
                out.append(escape(ch))
            }
        }
        return out.toString()
    }

    fun decode(encodedName: String): String {
        if (encodedName.isEmpty()) return encodedName
        val out = StringBuilder(encodedName.length)
        var index = 0
        while (index < encodedName.length) {
            val escape = readEscape(encodedName, index)
            if (escape != null) {
                out.append(escape)
                index += 7
            } else {
                out.append(encodedName[index])
                index++
            }
        }
        return out.toString()
    }

    private fun isAllowed(ch: Char): Boolean {
        return ch.isLetterOrDigit() || ch == '-'
    }

    private fun escape(ch: Char): String {
        return "_u" + ch.code.toString(16).uppercase().padStart(4, '0') + "_"
    }

    private fun readEscape(text: String, index: Int): Char? {
        if (index + 7 > text.length) return null
        if (text[index] != '_' || text[index + 1] != 'u' || text[index + 6] != '_') return null
        val hex = text.substring(index + 2, index + 6)
        val codePoint = hex.toIntOrNull(16) ?: return null
        return codePoint.toChar()
    }
}
