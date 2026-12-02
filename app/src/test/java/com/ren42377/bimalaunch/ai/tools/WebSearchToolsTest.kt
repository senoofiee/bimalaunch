package com.ren42377.bimalaunch.ai.tools

import com.ren42377.bimalaunch.ai.chat.Protocol
import com.ren42377.bimalaunch.ai.chat.parseOrMigrateChatState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSearchToolsTest {
    @Test
    fun migratesLegacyProfilesToTwoProtocolProviders() {
        val legacyJson = """
            {
              "profiles": [
                {"id":"p1","label":"OpenAI","protocol":"OpenAI","baseUrl":"https://api.openai.com/v1","model":"gpt-4o-mini","effort":"high","images":true,"pdf":true,"tools":true},
                {"id":"p2","label":"Claude","protocol":"Anthropic","baseUrl":"https://api.anthropic.com/v1","model":"claude-sonnet-4","images":true,"pdf":false,"tools":false},
                {"id":"p3","label":"Gemini","protocol":"Gemini","baseUrl":"https://generativelanguage.googleapis.com/v1beta","model":"gemini-2.5-flash"}
              ],
              "conversations": [
                {"id":"c1","profile":{"id":"p1","label":"OpenAI","protocol":"OpenAI","baseUrl":"https://api.openai.com/v1","model":"gpt-4o-mini","effort":"high"},"title":"Hai","messages":[]}
              ],
              "selectedId": "c1"
            }
        """.trimIndent()

        val state = parseOrMigrateChatState(legacyJson)
        assertEquals(2, state.providers.size)
        assertEquals(Protocol.OpenAiCompatible, state.providers[0].protocol)
        assertEquals("gpt-4o-mini", state.providers[0].models.single().id)
        assertEquals(listOf("high"), state.providers[0].models.single().efforts)
        assertTrue(state.providers[0].models.single().supportsImages)
        assertTrue(state.providers[0].models.single().supportsTools)

        assertEquals(Protocol.AnthropicCompatible, state.providers[1].protocol)
        assertEquals("c1", state.selectedId)
        assertEquals("p1", state.conversations.single().providerId)
    }

    @Test
    fun parsesTavilyAndBingFeedsAndExtractsReadableHtml() {
        val tavily = parseTavilyResponse(
            """{"results":[{"title":"BimaLaunch News","url":"https://example.com/news","content":"Fast   summary","published_date":"2026-12-01T10:00:00Z"}]}"""
        )
        assertEquals(1, tavily.size)
        assertEquals("BimaLaunch News", tavily.single().title)
        assertEquals("Fast summary", tavily.single().summary)

        val rss = """
            <rss><channel>
              <item>
                <title>Breaking &amp; Fresh</title>
                <link>https://www.bing.com/news/apiclick.aspx?url=https%3A%2F%2Fexample.org%2Fstory</link>
                <description><![CDATA[<b>Hello</b> world]]></description>
                <pubDate>Tue, 01 Dec 2026 09:00:00 GMT</pubDate>
              </item>
            </channel></rss>
        """.trimIndent()
        val bing = parseBingFeed(rss, limit = 5, dateKind = DateKind.PUBLISHED)
        assertEquals(1, bing.size)
        assertEquals("Breaking & Fresh", bing.single().title)
        assertEquals("https://example.org/story", bing.single().link)
        assertEquals("Hello world", bing.single().summary)

        val html = """<html><head><title>Doc</title></head><body><nav>Menu</nav><article><p>Main content.</p><script>bad()</script></article></body></html>"""
        val page = extractReadablePage(html, "https://example.org/doc")
        assertEquals("Doc", page.title)
        assertEquals("Main content.", page.text)
    }

    @Test
    fun blocksPrivateAndLocalHosts() {
        assertTrue(isBlockedHost("localhost"))
        assertTrue(isBlockedHost("127.0.0.1"))
        assertTrue(isBlockedHost("192.168.1.5"))
        assertTrue(isBlockedHost("10.0.0.1"))
        assertFalse(isBlockedHost("example.com"))
    }
}
