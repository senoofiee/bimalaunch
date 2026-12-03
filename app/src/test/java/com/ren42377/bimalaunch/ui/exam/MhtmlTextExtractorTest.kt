package com.ren42377.bimalaunch.ui.exam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MhtmlTextExtractorTest {

    @Test
    fun extractsUtf8QuotedPrintableHtmlAndDropsHiddenElements() {
        val mhtml = listOf(
            "From: <Saved by Blink>",
            "Subject: Exam",
            "MIME-Version: 1.0",
            "Content-Type: multipart/related;",
            "  type=\"text/html\";",
            "  boundary=\"----MultipartBoundary--test123\"",
            "",
            "------MultipartBoundary--test123",
            "Content-Type: text/html; charset=utf-8",
            "Content-Transfer-Encoding: quoted-printable",
            "Content-Location: https://exam.example/q1",
            "",
            "<html><head><style>.x{display:none}</style><script>var secret='ignore';</script></head>",
            "<body>",
            "  <div style=\"display: none\">Hidden prompt</div>",
            "  <p>Soal 1: Berapakah hasil 2 =C3=97 3?</p>",
            "  <p aria-hidden=\"true\">Decorative text</p>",
            "  <ul><li>A. 5</li><li>B. 6</li></ul>",
            "</body></html>",
            "------MultipartBoundary--test123",
            "Content-Type: text/css",
            "",
            "body { color: black; }",
            "------MultipartBoundary--test123--"
        ).joinToString("\r\n")

        val extracted = MhtmlTextExtractor.extractTextFromMhtml(mhtml.toByteArray(Charsets.ISO_8859_1))

        assertTrue(extracted.contains("Soal 1: Berapakah hasil 2 \u00d7 3?"))
        assertTrue(extracted.contains("A. 5"))
        assertTrue(extracted.contains("B. 6"))
        assertFalse(extracted.contains("secret"))
        assertFalse(extracted.contains("Hidden prompt"))
        assertFalse(extracted.contains("Decorative text"))
        assertFalse(extracted.contains("color: black"))
    }

    @Test
    fun extractsBase64HtmlAndHandlesSoftLineBreaks() {
        val html = "<html><body><h1>Judul</h1><p>Baris pertama.</p><p>Baris kedua.</p></body></html>"
        val encoded = java.util.Base64.getEncoder().encodeToString(html.toByteArray(Charsets.UTF_8))
        val mhtml = """
            Content-Type: multipart/related; boundary="B1"

            --B1
            Content-Type: text/html; charset="UTF-8"
            Content-Transfer-Encoding: base64

            $encoded
            --B1--
        """.trimIndent()

        val extracted = MhtmlTextExtractor.extractTextFromMhtml(mhtml.toByteArray(Charsets.ISO_8859_1))
        assertEquals("Judul\nBaris pertama.\nBaris kedua.", extracted)
    }
}
