package com.ren42377.bimalaunch.ai.auto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoParserTest {
    @Test
    fun parseAutoVisionPreviewHandlesClearAndUnclearNotes() {
        val raw = """
            ```json
            {
              "questionNumber": "12",
              "question": "Hasil dari 12 x 8 adalah ...",
              "options": {"a": "86", "b": "92", "c": "96", "d": "98", "e": "104"},
              "visualDescription": "None",
              "clear": true,
              "notes": "Complete"
            }
            ```
        """.trimIndent()
        val parsed = AutoParsers.parseAutoVisionPreview(raw, visibleTargets = listOf("question_area", "c"))
        assertNotNull(parsed)
        assertEquals("12", parsed?.questionNumber)
        assertEquals("96", parsed?.options?.get("c"))
        assertEquals(AutoParsers.AUTO_PREVIEW_CLEAR_MARKER, parsed?.notes?.lineSequence()?.firstOrNull())

        val unclearRaw = """{"questionNumber":"3","question":"...","options":{},"clear":false,"notes":"cut off"}"""
        val unclear = AutoParsers.parseAutoVisionPreview(unclearRaw)
        assertNotNull(unclear)
        assertTrue(unclear?.notes?.startsWith("unclear") == true)
    }

    @Test
    fun parseAutoAnswerDecisionSupportsExplicitAndImplicitActions() {
        val explicit = AutoParsers.parseAutoAnswerDecision(
            """{"action":"answer","option":"C","confidence":0.94,"reason":"12x8=96"}"""
        )
        assertNotNull(explicit)
        assertEquals("answer", explicit?.action)
        assertEquals("c", explicit?.option)
        assertEquals(0.94f, explicit?.confidence ?: 0f, 0.001f)

        val retry = AutoParsers.parseAutoAnswerDecision(
            """{"action":"retry_vision","confidence":0.4,"reason":"option e missing"}"""
        )
        assertEquals("retry_vision", retry?.action)
        assertNull(retry?.option)
    }

    @Test
    fun fastAutoScrapeParsersBatchAndValidateAnswersCorrectly() {
        val scraped = """
            [
              {
                "number": 1,
                "question": "Ibu kota negara Indonesia [image: q1.question.img1 url=https://cbt.example/q1.png]",
                "choices": {"A": "Bandung", "B": "Jakarta"},
                "images": [{"imageKey":"q1.question.img1","url":"https://cbt.example/q1.png","questionNumber":1,"area":"question","choice":null,"index":1}]
              },
              {
                "number": 2,
                "question": "2 + 2?",
                "choices": {"A": "3", "B": "4"},
                "images": []
              }
            ]
        """.trimIndent()
        val refs = AutoParsers.fastAutoImageRefsFromScrape(scraped)
        assertEquals(1, refs.size)
        assertEquals("q1.question.img1", refs.single().imageKey)

        val batches = AutoParsers.fastAutoBatchesFromScrape(scraped, batchSize = 1)
        assertEquals(2, batches.size)
        assertEquals(listOf(1), batches[0].questionNumbers)
        assertEquals(setOf("q1.question.img1"), batches[0].imageKeys)

        val parsedAnswers = AutoParsers.parseFastAutoAnswers("""[{"number":1,"answer":"B"},{"number":2,"answer":"b"}]""")
        assertEquals(2, parsedAnswers.size)
        val validBatch0 = AutoParsers.validateFastAutoBatchAnswers(batches[0], parsedAnswers)
        assertNotNull(validBatch0)
        assertEquals("b", validBatch0?.single()?.option)

        val incomplete = AutoParsers.validateFastAutoBatchAnswers(batches[1], listOf(FastAutoAnswer(1, "b")))
        assertNull(incomplete)
    }

    @Test
    fun decodeEvaluatedTextUnescapesJsonEncodedJavascriptResult() {
        assertEquals("", AutoParsers.decodeEvaluatedText("null"))
        assertEquals("NOT_TEST_PAGE", AutoParsers.decodeEvaluatedText("\"NOT_TEST_PAGE\""))
        assertEquals("""[{"number":1}]""", AutoParsers.decodeEvaluatedText("\"[{\\\"number\\\":1}]\""))
    }
}
