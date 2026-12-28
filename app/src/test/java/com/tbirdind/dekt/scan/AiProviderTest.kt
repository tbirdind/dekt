package com.tbirdind.dekt.scan

import com.tbirdind.dekt.core.NameIndex
import com.tbirdind.dekt.core.ScannedCard
import com.tbirdind.dekt.core.Section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AiProviderTest {
    private val index = NameIndex(listOf("Lightning Bolt", "Sol Ring", "Fire // Ice"))

    @Test fun claudeRequest() {
        val body = AiProvider.CLAUDE.request("m", "read", "QUJD")
        val image = body.getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(1)
        assertEquals("QUJD", image.getJSONObject("source").getString("data"))
        assertTrue(body.has("max_tokens"))
        assertEquals("https://api.anthropic.com/v1/messages", AiProvider.CLAUDE.scanUrl)
        assertEquals("k", AiProvider.CLAUDE.headers("k")["x-api-key"])
    }

    @Test fun everyoneElsesRequest() {
        for (p in AiProvider.entries - AiProvider.CLAUDE) {
            val body = p.request("m", "read", "QUJD")
            val image = body.getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(1)
            val url = if (p == AiProvider.MISTRAL) image.getString("image_url") else image.getJSONObject("image_url").getString("url")
            assertEquals("data:image/jpeg;base64,QUJD", url)
            assertFalse(body.has("max_tokens"))
            assertTrue(p.scanUrl.endsWith("/chat/completions"))
            assertEquals("Bearer k", p.headers("k")["Authorization"])
        }
    }

    @Test fun readsReplies() {
        assertEquals("hi", AiProvider.CLAUDE.replyText("""{"content":[{"type":"thinking","thinking":"x"},{"type":"text","text":"hi"}]}"""))
        assertEquals("hi", AiProvider.CHATGPT.replyText("""{"choices":[{"message":{"content":"hi"}}]}"""))
        assertEquals("hi", AiProvider.MISTRAL.replyText("""{"choices":[{"message":{"content":[{"type":"text","text":"hi"}]}}]}"""))
        assertEquals("", AiProvider.GEMINI.replyText("""{"choices":[{"message":{"content":null}}]}"""))
    }

    @Test fun readsCardsEvenWithExtraWords() {
        val text = "Here you go:\n```json\n[{\"name\":\"lightning bolt\",\"quantity\":3},{\"name\":\"Fire\"},{\"name\":\"Zzyzx Qwerty\",\"quantity\":1}]\n```"
        assertEquals(
            listOf(ScannedCard("Lightning Bolt", 3, false), ScannedCard("Fire // Ice", 1, false), ScannedCard("Zzyzx Qwerty", 1, true)),
            AiProvider.cards(text, index)
        )
        assertEquals(
            listOf(ScannedCard("Sol Ring", 2, false, Section.SIDEBOARD)),
            AiProvider.cards("""[{"name":"Sol Ring","quantity":2,"sideboard":true}]""", index)
        )
        assertTrue(AiProvider.cards("[]", index).isEmpty())
        assertThrows(IOException::class.java) { AiProvider.cards("I can't see any cards.", index) }
    }

    @Test fun listsOnlyUsefulModels() = assertEquals(
        listOf("gemini-3.8-flash"),
        AiProvider.GEMINI.modelNames("""{"data":[{"id":"models/gemini-3.8-flash"},{"id":"models/gemini-embedding-2"},{"id":"models/gemini-2.5-flash-image"}]}""")
    )

    @Test fun explainsErrors() {
        assertTrue("API key" in AiProvider.CHATGPT.explain(401, null))
        assertTrue("API key" in AiProvider.GEMINI.explain(400, """[{"error":{"message":"API key not valid."}}]"""))
        assertTrue("out of credit" in AiProvider.CHATGPT.explain(429, """{"error":{"message":"You exceeded your current quota"}}"""))
        assertTrue("Wait a minute" in AiProvider.GROK.explain(429, """{"error":"Too many requests"}"""))
        assertEquals("Mistral said: no images", AiProvider.MISTRAL.explain(422, """{"message":"no images"}"""))
        assertTrue("500" in AiProvider.OPENROUTER.explain(500, "<html>"))
    }
}
