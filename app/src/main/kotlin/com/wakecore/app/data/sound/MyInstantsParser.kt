package com.wakecore.app.data.sound

import java.util.UUID

data class OnlineMemeSound(val id: String, val title: String, val mp3Url: String, val category: String = "MyInstants")

object MyInstantsParser {
    private val events = Regex("""<div\b[^>]*>|<button\b[^>]*>|<a\b([^>]*)>(.*?)</a\s*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val classes = Regex("""\sclass\s*=\s*(["'])(.*?)\1""", RegexOption.IGNORE_CASE)
    private val play = Regex("""\bplay\s*\(\s*(['"])(/media/sounds/[^'"<>?#]+?\.mp3)\1""", RegexOption.IGNORE_CASE)
    private val entity = Regex("""&(amp|quot|apos|lt|gt|nbsp|#\d+|#[xX][\da-fA-F]+);""")
    private val tags = Regex("<[^>]+>")
    private val whitespace = Regex("\\s+")

    fun parseHtml(html: String, category: String = "MyInstants"): List<OnlineMemeSound> {
        val result = linkedMapOf<String, OnlineMemeSound>()
        var pending: String? = null
        for (match in events.findAll(html)) {
            val tag = match.value
            val attributes = if (tag.startsWith("<a", true)) match.groupValues[1] else tag
            val names = classes.find(attributes)?.groupValues?.get(2)?.split(whitespace).orEmpty()
            val audio = play.find(attributes)
            when {
                audio != null -> pending = "https://www.myinstants.com" + decode(audio.groupValues[2])
                tag.startsWith("<div", true) && "instant" in names -> pending = null
                tag.startsWith("<a", true) && "instant-link" in names -> {
                    val url = pending ?: continue
                    pending = null
                    val title = decode(tags.replace(match.groupValues[2], "")).replace(whitespace, " ").trim()
                    if (title.isNotEmpty()) result.putIfAbsent(url, OnlineMemeSound(
                        "mi_" + UUID.nameUUIDFromBytes(url.toByteArray(Charsets.UTF_8)), title, url, category))
                }
            }
        }
        return result.values.toList()
    }

    private fun decode(value: String): String = entity.replace(value) {
        when (val name = it.groupValues[1]) {
            "amp" -> "&"
            "quot" -> "\""
            "apos" -> "'"
            "lt" -> "<"
            "gt" -> ">"
            "nbsp" -> " "
            else -> {
                val hex = name.startsWith("#x", true)
                val code = name.drop(if (hex) 2 else 1).toIntOrNull(if (hex) 16 else 10)
                if (code != null && Character.isValidCodePoint(code) && code !in 0xD800..0xDFFF)
                    String(Character.toChars(code)) else it.value
            }
        }
    }
}
