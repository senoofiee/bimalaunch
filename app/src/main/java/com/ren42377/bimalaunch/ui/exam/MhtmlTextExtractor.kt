package com.ren42377.bimalaunch.ui.exam

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Locale
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * Extracts clean, human-readable visible text from MHTML snapshots saved by Android WebView
 * ([android.webkit.WebView.saveWebArchive]) without executing any JavaScript in the page.
 */
object MhtmlTextExtractor {

    private val BOUNDARY_PARAM_REGEX = Regex(
        pattern = "boundary\\s*=\\s*(?:\"([^\"]+)\"|([^;\\s]+))",
        option = RegexOption.IGNORE_CASE
    )
    private val CHARSET_PARAM_REGEX = Regex(
        pattern = "charset\\s*=\\s*(?:\"([^\"]+)\"|([^;\\s]+))",
        option = RegexOption.IGNORE_CASE
    )
    private val HIDDEN_STYLE_REGEX = Regex(
        pattern = "(?:^|;)\\s*(?:display\\s*:\\s*none|visibility\\s*:\\s*hidden)\\b",
        option = RegexOption.IGNORE_CASE
    )
    private val BLOCK_TAGS = setOf(
        "address", "article", "aside", "blockquote", "dd", "details", "dialog", "div", "dl", "dt",
        "fieldset", "figcaption", "figure", "footer", "form", "h1", "h2", "h3", "h4", "h5", "h6",
        "header", "hgroup", "hr", "li", "main", "nav", "ol", "option", "p", "pre", "section",
        "summary", "table", "tbody", "tfoot", "thead", "tr", "ul"
    )

    fun extractTextFromMhtml(rawBytes: ByteArray): String {
        if (rawBytes.isEmpty()) return ""
        val rawText = String(rawBytes, StandardCharsets.ISO_8859_1)
        val htmlDocuments = extractHtmlParts(rawText)
        if (htmlDocuments.isEmpty()) return ""
        return htmlDocuments
            .map(::extractVisibleTextFromHtml)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("\n\n")
            .trim()
    }

    internal fun extractHtmlParts(rawLatin1Text: String): List<String> {
        val normalized = rawLatin1Text.replace("\r\n", "\n").replace("\r", "\n")
        val headerSplit = normalized.indexOf("\n\n")
        if (headerSplit < 0) {
            return if (normalized.contains("<html", ignoreCase = true) ||
                normalized.contains("<body", ignoreCase = true)
            ) {
                listOf(normalized)
            } else {
                emptyList()
            }
        }

        val topHeader = normalized.substring(0, headerSplit)
        val topHeaders = parseMimeHeaders(topHeader)
        val topContentType = topHeaders["content-type"].orEmpty()
        val boundary = BOUNDARY_PARAM_REGEX.find(topContentType)?.let { match ->
            match.groupValues[1].ifBlank { match.groupValues[2] }
        }

        if (boundary.isNullOrBlank()) {
            val isHtml = topContentType.isBlank() ||
                topContentType.lowercase(Locale.US).contains("text/html")
            if (!isHtml) return emptyList()
            val body = normalized.substring(headerSplit + 2)
            return listOf(
                decodePartBody(
                    rawBody = body,
                    transferEncoding = topHeaders["content-transfer-encoding"],
                    charset = resolveCharset(topContentType)
                )
            )
        }

        val delimiter = "--$boundary"
        val segments = normalized.split(delimiter)
        val htmlParts = mutableListOf<String>()
        // Index 0 is the MIME preamble before the first boundary.
        for (index in 1 until segments.size) {
            var part = segments[index]
            if (part.startsWith("--")) break
            if (part.startsWith("\n")) {
                part = part.substring(1)
            }
            val splitIdx = part.indexOf("\n\n")
            if (splitIdx < 0) continue

            val partHeaders = parseMimeHeaders(part.substring(0, splitIdx))
            val contentType = partHeaders["content-type"].orEmpty()
            if (!contentType.lowercase(Locale.US).contains("text/html")) continue

            val location = partHeaders["content-location"].orEmpty().trim()
            if (location.equals("about:blank", ignoreCase = true)) continue

            val body = part.substring(splitIdx + 2).trimEnd('\n')
            val decoded = decodePartBody(
                rawBody = body,
                transferEncoding = partHeaders["content-transfer-encoding"],
                charset = resolveCharset(contentType)
            )
            if (decoded.isNotBlank()) {
                htmlParts += decoded
            }
        }
        return htmlParts
    }

    internal fun extractVisibleTextFromHtml(html: String): String {
        if (html.isBlank()) return ""
        val doc: Document = Jsoup.parse(html)
        doc.select("script, style, noscript, template, svg, canvas, [hidden], [aria-hidden=true]")
            .remove()

        val root = doc.body() ?: doc
        val out = StringBuilder()
        appendNodeText(root, out)

        return out.toString()
            .lineSequence()
            .map { line -> line.replace(Regex("[ \\t\\u00A0]+"), " ").trim() }
            .joinToString("\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    private fun appendNodeText(node: Node, out: StringBuilder) {
        when (node) {
            is TextNode -> {
                val collapsed = node.wholeText.replace(Regex("[\\r\\n\\t]+"), " ")
                if (collapsed.isNotBlank()) {
                    out.append(collapsed)
                } else if (collapsed.isNotEmpty() && out.isNotEmpty() && !out.last().isWhitespace()) {
                    out.append(' ')
                }
            }
            is Element -> {
                if (HIDDEN_STYLE_REGEX.containsMatchIn(node.attr("style"))) return
                val tag = node.tagName().lowercase(Locale.US)
                if (tag == "br") {
                    appendNewlineIfNeeded(out)
                    return
                }
                val isBlock = tag in BLOCK_TAGS
                if (isBlock) {
                    appendNewlineIfNeeded(out)
                }
                for (child in node.childNodes()) {
                    appendNodeText(child, out)
                }
                if (isBlock) {
                    appendNewlineIfNeeded(out)
                } else if (tag == "td" || tag == "th") {
                    if (out.isNotEmpty() && !out.last().isWhitespace()) {
                        out.append(' ')
                    }
                }
            }
        }
    }

    private fun appendNewlineIfNeeded(out: StringBuilder) {
        if (out.isNotEmpty() && out.last() != '\n') {
            out.append('\n')
        }
    }

    private fun parseMimeHeaders(headerBlock: String): Map<String, String> {
        val headers = linkedMapOf<String, String>()
        val unfolded = headerBlock.replace(Regex("\n[ \\t]+"), " ")
        for (line in unfolded.lineSequence()) {
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val key = line.substring(0, colon).trim().lowercase(Locale.US)
            val value = line.substring(colon + 1).trim()
            headers[key] = value
        }
        return headers
    }

    private fun resolveCharset(contentType: String): Charset {
        val name = CHARSET_PARAM_REGEX.find(contentType)?.let { match ->
            match.groupValues[1].ifBlank { match.groupValues[2] }
        }?.trim()
        if (name.isNullOrBlank()) return StandardCharsets.UTF_8
        return runCatching { Charset.forName(name) }.getOrDefault(StandardCharsets.UTF_8)
    }

    internal fun decodePartBody(
        rawBody: String,
        transferEncoding: String?,
        charset: Charset
    ): String {
        val mode = transferEncoding?.trim()?.lowercase(Locale.US).orEmpty()
        return when (mode) {
            "quoted-printable" -> decodeQuotedPrintable(rawBody, charset)
            "base64" -> {
                val cleaned = rawBody.replace(Regex("\\s+"), "")
                val bytes = runCatching { Base64.getMimeDecoder().decode(cleaned) }
                    .getOrElse { rawBody.toByteArray(StandardCharsets.ISO_8859_1) }
                String(bytes, charset)
            }
            else -> String(rawBody.toByteArray(StandardCharsets.ISO_8859_1), charset)
        }
    }

    internal fun decodeQuotedPrintable(input: String, charset: Charset): String {
        val out = ByteArrayOutputStream(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '=') {
                if (i + 1 < input.length && input[i + 1] == '\n') {
                    i += 2
                    continue
                }
                if (i + 2 < input.length) {
                    val hi = hexDigit(input[i + 1])
                    val lo = hexDigit(input[i + 2])
                    if (hi >= 0 && lo >= 0) {
                        out.write((hi shl 4) or lo)
                        i += 3
                        continue
                    }
                }
            }
            out.write(ch.code and 0xFF)
            i += 1
        }
        return String(out.toByteArray(), charset)
    }

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }
}
