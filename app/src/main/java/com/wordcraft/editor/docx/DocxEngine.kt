package com.wordcraft.editor.docx

import android.graphics.Color
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.AlignmentSpan
import android.text.style.BackgroundColorSpan
import android.text.style.CharacterStyle
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Pure Kotlin OOXML (.docx) Reader & Writer.
 * Zero external heavy dependencies — fast, lightweight, and fully compatible
 * with Microsoft Word, Google Docs, and WPS Office.
 */
object DocxEngine {

    private val highlightToHex = mapOf(
        "yellow" to "#FFF59D",
        "green" to "#B9F6CA",
        "cyan" to "#84FFFF",
        "magenta" to "#F8BBD0",
        "blue" to "#BBDEFB",
        "red" to "#FFCDD2",
        "darkYellow" to "#FFE082",
        "lightGray" to "#E0E0E0",
        "darkGray" to "#BDBDBD"
    )

    private fun colorToWordHighlight(color: Int): String? {
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        if (Color.alpha(color) < 30) return null
        return when {
            r > 230 && g > 220 && b < 200 -> "yellow"
            g > 215 && r < 210 && b < 220 -> "green"
            b > 220 && g > 220 && r < 200 -> "cyan"
            r > 220 && b > 190 && g < 210 -> "magenta"
            r > 230 && g in 170..225 && b < 170 -> "darkYellow"
            r > 210 && g < 210 && b < 210 -> "red"
            else -> "lightGray"
        }
    }

    /**
     * Reads a .docx InputStream and converts paragraphs + inline formatting
     * into an editable Android SpannableStringBuilder.
     */
    fun readDocx(inputStream: InputStream): SpannableStringBuilder {
        var documentXmlBytes: ByteArray? = null
        val allBytes = inputStream.readBytes()

        try {
            ZipInputStream(ByteArrayInputStream(allBytes)).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    if (entry.name.equals("word/document.xml", ignoreCase = true)) {
                        documentXmlBytes = zis.readBytes()
                        break
                    }
                    entry = zis.nextEntry
                }
            }
        } catch (_: Exception) {
            // Fall back to plain text below if not a ZIP archive
        }

        val xmlBytes = documentXmlBytes
            ?: return SpannableStringBuilder(String(allBytes, Charsets.UTF_8))

        return parseDocumentXml(xmlBytes)
    }

    private fun parseDocumentXml(xmlBytes: ByteArray): SpannableStringBuilder {
        val sb = SpannableStringBuilder()
        val pendingAlignments = mutableListOf<Triple<Int, Int, Layout.Alignment>>()

        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inParagraph = false
        var inParagraphProps = false
        var inRun = false
        var inRunProps = false
        var inText = false

        var paraStart = 0
        var paraAlign: Layout.Alignment? = null
        var paraStyleId: String? = null
        var hasNumPr = false
        var paragraphCount = 0

        var runBold = false
        var runItalic = false
        var runUnderline = false
        var runStrike = false
        var runSizeSp: Int? = null
        var runColor: Int? = null
        var runHighlight: Int? = null
        var runFont: String? = null

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            val tag = stripPrefix(parser.name)
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "p" -> {
                            if (paragraphCount > 0) {
                                sb.append("\n")
                            }
                            inParagraph = true
                            paraStart = sb.length
                            paraAlign = null
                            paraStyleId = null
                            hasNumPr = false
                        }
                        "pPr" -> if (inParagraph) inParagraphProps = true
                        "pStyle" -> if (inParagraphProps) {
                            paraStyleId = getAttr(parser, "val")
                        }
                        "jc" -> if (inParagraphProps) {
                            paraAlign = when (getAttr(parser, "val")?.lowercase()) {
                                "center" -> Layout.Alignment.ALIGN_CENTER
                                "right", "end" -> Layout.Alignment.ALIGN_OPPOSITE
                                else -> Layout.Alignment.ALIGN_NORMAL
                            }
                        }
                        "numPr" -> if (inParagraphProps) {
                            hasNumPr = true
                        }
                        "r" -> if (inParagraph) {
                            inRun = true
                            runBold = false
                            runItalic = false
                            runUnderline = false
                            runStrike = false
                            runSizeSp = null
                            runColor = null
                            runHighlight = null
                            runFont = null
                        }
                        "rPr" -> if (inRun) inRunProps = true
                        "b" -> if (inRunProps) {
                            val v = getAttr(parser, "val")
                            runBold = v == null || (v != "0" && !v.equals("false", true))
                        }
                        "i" -> if (inRunProps) {
                            val v = getAttr(parser, "val")
                            runItalic = v == null || (v != "0" && !v.equals("false", true))
                        }
                        "u" -> if (inRunProps) {
                            val v = getAttr(parser, "val")
                            runUnderline = v == null || !v.equals("none", true)
                        }
                        "strike", "dstrike" -> if (inRunProps) {
                            val v = getAttr(parser, "val")
                            runStrike = v == null || (v != "0" && !v.equals("false", true))
                        }
                        "sz" -> if (inRunProps) {
                            val halfPts = getAttr(parser, "val")?.toIntOrNull()
                            if (halfPts != null && halfPts > 0) {
                                runSizeSp = (halfPts / 2).coerceIn(8, 48)
                            }
                        }
                        "color" -> if (inRunProps) {
                            val hex = getAttr(parser, "val")
                            if (hex != null && hex.length == 6 && !hex.equals("auto", true)) {
                                try {
                                    runColor = Color.parseColor("#$hex")
                                } catch (_: Exception) {
                                }
                            }
                        }
                        "highlight" -> if (inRunProps) {
                            val name = getAttr(parser, "val")
                            val mapped = highlightToHex[name]
                            if (mapped != null) {
                                runHighlight = Color.parseColor(mapped)
                            }
                        }
                        "shd" -> if (inRunProps && runHighlight == null) {
                            val fill = getAttr(parser, "fill")
                            if (fill != null && fill.length == 6 &&
                                !fill.equals("auto", true) && !fill.equals("FFFFFF", true)
                            ) {
                                try {
                                    runHighlight = Color.parseColor("#$fill")
                                } catch (_: Exception) {
                                }
                            }
                        }
                        "rFonts" -> if (inRunProps) {
                            val ascii = getAttr(parser, "ascii") ?: getAttr(parser, "hAnsi")
                            runFont = mapWordFontToAndroid(ascii)
                        }
                        "t" -> if (inRun) inText = true
                        "tab" -> if (inRun) sb.append("    ")
                        "br" -> if (inRun) sb.append("\n")
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText && inRun) {
                        val txt = parser.text ?: ""
                        if (txt.isNotEmpty()) {
                            val runStart = sb.length
                            sb.append(txt)
                            val runEnd = sb.length

                            var effectiveBold = runBold
                            var effectiveSize = runSizeSp
                            var effectiveColor = runColor
                            when (paraStyleId?.lowercase()) {
                                "title" -> {
                                    if (effectiveSize == null) effectiveSize = 24
                                    effectiveBold = true
                                    if (effectiveColor == null) effectiveColor = Color.parseColor("#103F91")
                                }
                                "heading1", "heading 1" -> {
                                    if (effectiveSize == null) effectiveSize = 20
                                    effectiveBold = true
                                    if (effectiveColor == null) effectiveColor = Color.parseColor("#185ABD")
                                }
                                "heading2", "heading 2" -> {
                                    if (effectiveSize == null) effectiveSize = 17
                                    effectiveBold = true
                                    if (effectiveColor == null) effectiveColor = Color.parseColor("#2B579A")
                                }
                                "heading3", "heading 3" -> {
                                    if (effectiveSize == null) effectiveSize = 15
                                    effectiveBold = true
                                }
                            }

                            if (effectiveBold && runItalic) {
                                sb.setSpan(StyleSpan(Typeface.BOLD_ITALIC), runStart, runEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            } else if (effectiveBold) {
                                sb.setSpan(StyleSpan(Typeface.BOLD), runStart, runEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            } else if (runItalic) {
                                sb.setSpan(StyleSpan(Typeface.ITALIC), runStart, runEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            }
                            if (runUnderline) {
                                sb.setSpan(UnderlineSpan(), runStart, runEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            }
                            if (runStrike) {
                                sb.setSpan(StrikethroughSpan(), runStart, runEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            }
                            if (effectiveSize != null) {
                                sb.setSpan(AbsoluteSizeSpan(effectiveSize, true), runStart, runEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            }
                            if (effectiveColor != null) {
                                sb.setSpan(ForegroundColorSpan(effectiveColor), runStart, runEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            }
                            if (runHighlight != null) {
                                sb.setSpan(BackgroundColorSpan(runHighlight), runStart, runEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            }
                            if (runFont != null) {
                                sb.setSpan(TypefaceSpan(runFont), runStart, runEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "t" -> inText = false
                        "rPr" -> inRunProps = false
                        "r" -> inRun = false
                        "pPr" -> inParagraphProps = false
                        "p" -> {
                            if (hasNumPr && sb.length > paraStart) {
                                val snippet = sb.subSequence(paraStart, minOf(sb.length, paraStart + 2)).toString()
                                if (!snippet.startsWith("• ")) {
                                    sb.insert(paraStart, "• ")
                                }
                            }
                            val align = paraAlign
                            if (align != null && align != Layout.Alignment.ALIGN_NORMAL && sb.length > paraStart) {
                                pendingAlignments.add(Triple(paraStart, sb.length, align))
                            }
                            inParagraph = false
                            paragraphCount++
                        }
                    }
                }
            }
            eventType = parser.next()
        }

        // Apply paragraph alignment spans strictly on valid Android paragraph boundaries
        for ((pStart, pEnd, align) in pendingAlignments) {
            val validStart = pStart.coerceIn(0, sb.length)
            val validEnd = if (pEnd < sb.length && sb[pEnd] == '\n') {
                pEnd + 1
            } else {
                pEnd.coerceIn(validStart, sb.length)
            }
            if (validEnd > validStart) {
                sb.setSpan(
                    AlignmentSpan.Standard(align),
                    validStart,
                    validEnd,
                    Spanned.SPAN_INCLUSIVE_EXCLUSIVE
                )
            }
        }

        return sb
    }

    /**
     * Writes an Android Spanned document out to a standards-compliant .docx file.
     */
    fun writeDocx(spanned: Spanned, outputStream: OutputStream) {
        val docXml = buildDocumentXml(spanned)
        ZipOutputStream(outputStream).use { zos ->
            putZipEntry(zos, "[Content_Types].xml", CONTENT_TYPES_XML)
            putZipEntry(zos, "_rels/.rels", ROOT_RELS_XML)
            putZipEntry(zos, "word/_rels/document.xml.rels", DOC_RELS_XML)
            putZipEntry(zos, "word/styles.xml", STYLES_XML)
            putZipEntry(zos, "word/document.xml", docXml)
        }
    }

    private fun buildDocumentXml(spanned: Spanned): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("\n")
        sb.append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        sb.append("<w:body>")

        val fullText = spanned.toString()
        var lineStart = 0
        val totalLen = fullText.length

        while (true) {
            val nlIndex = fullText.indexOf('\n', lineStart)
            val lineEnd = if (nlIndex == -1) totalLen else nlIndex

            sb.append("<w:p>")

            val alignSpans = spanned.getSpans(lineStart, maxOf(lineStart, lineEnd), AlignmentSpan::class.java)
            val alignment = alignSpans.lastOrNull()?.alignment
            if (alignment != null && alignment != Layout.Alignment.ALIGN_NORMAL) {
                val jcVal = when (alignment) {
                    Layout.Alignment.ALIGN_CENTER -> "center"
                    Layout.Alignment.ALIGN_OPPOSITE -> "right"
                    else -> "left"
                }
                sb.append("<w:pPr><w:jc w:val=\"$jcVal\"/></w:pPr>")
            }

            var pos = lineStart
            while (pos < lineEnd) {
                val next = spanned.nextSpanTransition(pos, lineEnd, CharacterStyle::class.java)
                    .coerceAtMost(lineEnd)
                val segment = fullText.substring(pos, next)
                if (segment.isNotEmpty()) {
                    val styles = spanned.getSpans(pos, next, CharacterStyle::class.java)
                    var isBold = false
                    var isItalic = false
                    var isUnderline = false
                    var isStrike = false
                    var sizeSp: Int? = null
                    var textColor: Int? = null
                    var bgColor: Int? = null
                    var fontFamily: String? = null

                    for (span in styles) {
                        when (span) {
                            is StyleSpan -> {
                                if (span.style == Typeface.BOLD || span.style == Typeface.BOLD_ITALIC) isBold = true
                                if (span.style == Typeface.ITALIC || span.style == Typeface.BOLD_ITALIC) isItalic = true
                            }
                            is UnderlineSpan -> isUnderline = true
                            is StrikethroughSpan -> isStrike = true
                            is AbsoluteSizeSpan -> {
                                sizeSp = if (span.dip) span.size else (span.size / 2).coerceIn(8, 48)
                            }
                            is ForegroundColorSpan -> textColor = span.foregroundColor
                            is BackgroundColorSpan -> bgColor = span.backgroundColor
                            is TypefaceSpan -> fontFamily = span.family
                        }
                    }

                    sb.append("<w:r>")
                    val hasProps = isBold || isItalic || isUnderline || isStrike ||
                        sizeSp != null || textColor != null || bgColor != null || fontFamily != null
                    if (hasProps) {
                        sb.append("<w:rPr>")
                        if (fontFamily != null) {
                            val wordFont = mapAndroidFontToWord(fontFamily)
                            sb.append("<w:rFonts w:ascii=\"$wordFont\" w:hAnsi=\"$wordFont\"/>")
                        }
                        if (isBold) sb.append("<w:b/>")
                        if (isItalic) sb.append("<w:i/>")
                        if (isUnderline) sb.append("<w:u w:val=\"single\"/>")
                        if (isStrike) sb.append("<w:strike/>")
                        if (textColor != null) {
                            val hex = String.format("%06X", 0xFFFFFF and textColor)
                            sb.append("<w:color w:val=\"$hex\"/>")
                        }
                        if (sizeSp != null) {
                            val halfPts = (sizeSp * 2).coerceIn(16, 96)
                            sb.append("<w:sz w:val=\"$halfPts\"/><w:szCs w:val=\"$halfPts\"/>")
                        }
                        if (bgColor != null) {
                            val hl = colorToWordHighlight(bgColor)
                            if (hl != null) {
                                sb.append("<w:highlight w:val=\"$hl\"/>")
                            }
                        }
                        sb.append("</w:rPr>")
                    }
                    sb.append("<w:t xml:space=\"preserve\">")
                    sb.append(escapeXml(segment))
                    sb.append("</w:t>")
                    sb.append("</w:r>")
                }
                pos = next
            }

            sb.append("</w:p>")

            if (nlIndex == -1) break
            lineStart = nlIndex + 1
        }

        sb.append("<w:sectPr><w:pgSz w:w=\"12240\" w:h=\"15840\"/><w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\"/></w:sectPr>")
        sb.append("</w:body></w:document>")
        return sb.toString()
    }

    /**
     * Converts the Spanned document into clean HTML for Android's built-in Print / Export to PDF.
     */
    fun toPrintableHtml(spanned: Spanned, title: String): String {
        val sb = StringBuilder()
        sb.append("<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><title>")
        sb.append(escapeXml(title))
        sb.append("</title><style>body{font-family:Calibri,Arial,sans-serif;font-size:14pt;line-height:1.5;color:#1F2328;margin:32px;}p{margin:0 0 10px 0;white-space:pre-wrap;}</style></head><body>")

        val fullText = spanned.toString()
        var lineStart = 0
        val totalLen = fullText.length

        while (true) {
            val nlIndex = fullText.indexOf('\n', lineStart)
            val lineEnd = if (nlIndex == -1) totalLen else nlIndex

            val alignSpans = spanned.getSpans(lineStart, maxOf(lineStart, lineEnd), AlignmentSpan::class.java)
            val alignCss = when (alignSpans.lastOrNull()?.alignment) {
                Layout.Alignment.ALIGN_CENTER -> "center"
                Layout.Alignment.ALIGN_OPPOSITE -> "right"
                else -> "left"
            }

            sb.append("<p style=\"text-align:$alignCss;\">")
            if (lineStart == lineEnd) {
                sb.append("&nbsp;")
            } else {
                var pos = lineStart
                while (pos < lineEnd) {
                    val next = spanned.nextSpanTransition(pos, lineEnd, CharacterStyle::class.java).coerceAtMost(lineEnd)
                    val seg = escapeXml(fullText.substring(pos, next))
                    val styles = spanned.getSpans(pos, next, CharacterStyle::class.java)
                    val css = StringBuilder()
                    for (span in styles) {
                        when (span) {
                            is StyleSpan -> {
                                if (span.style == Typeface.BOLD || span.style == Typeface.BOLD_ITALIC) css.append("font-weight:bold;")
                                if (span.style == Typeface.ITALIC || span.style == Typeface.BOLD_ITALIC) css.append("font-style:italic;")
                            }
                            is UnderlineSpan -> css.append("text-decoration:underline;")
                            is StrikethroughSpan -> css.append("text-decoration:line-through;")
                            is AbsoluteSizeSpan -> css.append("font-size:${span.size}pt;")
                            is ForegroundColorSpan -> css.append(String.format("color:#%06X;", 0xFFFFFF and span.foregroundColor))
                            is BackgroundColorSpan -> css.append(String.format("background-color:#%06X;", 0xFFFFFF and span.backgroundColor))
                            is TypefaceSpan -> {
                                val f = when (span.family) {
                                    "serif" -> "Georgia,serif"
                                    "monospace" -> "monospace"
                                    else -> "Calibri,Arial,sans-serif"
                                }
                                css.append("font-family:$f;")
                            }
                        }
                    }
                    if (css.isNotEmpty()) {
                        sb.append("<span style=\"$css\">$seg</span>")
                    } else {
                        sb.append(seg)
                    }
                    pos = next
                }
            }
            sb.append("</p>")
            if (nlIndex == -1) break
            lineStart = nlIndex + 1
        }
        sb.append("</body></html>")
        return sb.toString()
    }

    /**
     * Built-in starter templates for MS Word Home screen.
     */
    fun createTemplate(templateKey: String): SpannableStringBuilder {
        val sb = SpannableStringBuilder()
        when (templateKey) {
            "resume" -> {
                appendStyled(sb, "YOUR FULL NAME\n", sizeSp = 22, bold = true, color = Color.parseColor("#103F91"))
                appendStyled(sb, "City, Country  •  email@example.com  •  +91 00000 00000\n\n", sizeSp = 12, color = Color.parseColor("#5F6368"))
                appendStyled(sb, "PROFESSIONAL SUMMARY\n", sizeSp = 15, bold = true, color = Color.parseColor("#185ABD"))
                appendStyled(sb, "Motivated and detail-oriented professional with strong analytical, technical, and communication skills.\n\n", sizeSp = 14)
                appendStyled(sb, "EXPERIENCE\n", sizeSp = 15, bold = true, color = Color.parseColor("#185ABD"))
                appendStyled(sb, "Role Title — Organization Name\n", sizeSp = 14, bold = true)
                appendStyled(sb, "2024 – Present\n", sizeSp = 12, italic = true, color = Color.parseColor("#5F6368"))
                appendStyled(sb, "• Delivered key projects on schedule with measurable quality improvements.\n• Collaborated across teams to streamline workflows.\n\n", sizeSp = 14)
                appendStyled(sb, "EDUCATION\n", sizeSp = 15, bold = true, color = Color.parseColor("#185ABD"))
                appendStyled(sb, "Degree / Course — Institution Name\n", sizeSp = 14, bold = true)
                appendStyled(sb, "• Relevant coursework, honors, and achievements.", sizeSp = 14)
            }
            "letter" -> {
                appendStyled(sb, "Sender Name\nStreet Address, City\nDate: December 2026\n\n", sizeSp = 13, color = Color.parseColor("#5F6368"))
                appendStyled(sb, "Subject: Formal Application / Inquiry\n\n", sizeSp = 15, bold = true, color = Color.parseColor("#185ABD"))
                appendStyled(sb, "Dear Recipient,\n\n", sizeSp = 14)
                appendStyled(sb, "I am writing to formally present my request regarding the subject mentioned above. Please find all relevant details outlined clearly in this document.\n\n", sizeSp = 14)
                appendStyled(sb, "Thank you for your time and consideration. I look forward to your favorable response.\n\n", sizeSp = 14)
                appendStyled(sb, "Sincerely,\n", sizeSp = 14)
                appendStyled(sb, "Your Name", sizeSp = 14, bold = true)
            }
            "notes" -> {
                appendStyled(sb, "Chapter Study Notes\n", sizeSp = 22, bold = true, color = Color.parseColor("#185ABD"))
                appendStyled(sb, "Subject: ________________   |   Date: ________________\n\n", sizeSp = 12, color = Color.parseColor("#5F6368"))
                appendStyled(sb, "1. Key Concepts\n", sizeSp = 16, bold = true, color = Color.parseColor("#103F91"))
                appendStyled(sb, "• Core definition and principle\n• Important mechanism or exception\n\n", sizeSp = 14)
                appendStyled(sb, "2. Formulas & Quick Facts\n", sizeSp = 16, bold = true, color = Color.parseColor("#103F91"))
                appendStyled(sb, "• Formula 1: \n• Formula 2: \n\n", sizeSp = 14)
                appendStyled(sb, "3. Revision Checklist\n", sizeSp = 16, bold = true, color = Color.parseColor("#103F91"))
                appendStyled(sb, "☐ Reviewed textbook examples\n☐ Practiced previous questions", sizeSp = 14)
            }
            else -> {
                // Blank document
            }
        }
        return sb
    }

    private fun appendStyled(
        sb: SpannableStringBuilder,
        text: String,
        sizeSp: Int? = null,
        bold: Boolean = false,
        italic: Boolean = false,
        color: Int? = null
    ) {
        val start = sb.length
        sb.append(text)
        val end = sb.length
        if (bold && italic) sb.setSpan(StyleSpan(Typeface.BOLD_ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        else if (bold) sb.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        else if (italic) sb.setSpan(StyleSpan(Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (sizeSp != null) sb.setSpan(AbsoluteSizeSpan(sizeSp, true), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (color != null) sb.setSpan(ForegroundColorSpan(color), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun putZipEntry(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun stripPrefix(name: String?): String {
        if (name == null) return ""
        val idx = name.indexOf(':')
        return if (idx >= 0) name.substring(idx + 1) else name
    }

    private fun getAttr(parser: XmlPullParser, localName: String): String? {
        for (i in 0 until parser.attributeCount) {
            if (stripPrefix(parser.getAttributeName(i)) == localName) {
                return parser.getAttributeValue(i)
            }
        }
        return null
    }

    private fun escapeXml(input: String): String {
        val out = StringBuilder(input.length + 16)
        for (ch in input) {
            when (ch) {
                '&' -> out.append("&amp;")
                '<' -> out.append("&lt;")
                '>' -> out.append("&gt;")
                '"' -> out.append("&quot;")
                '\'' -> out.append("&apos;")
                else -> {
                    val code = ch.code
                    if (code == 0x9 || code == 0xA || code == 0xD || code >= 0x20) {
                        out.append(ch)
                    }
                }
            }
        }
        return out.toString()
    }

    private fun mapWordFontToAndroid(wordFont: String?): String? {
        val f = wordFont?.lowercase() ?: return null
        return when {
            f.contains("times") || f.contains("georgia") || f.contains("cambria") || f.contains("serif") -> "serif"
            f.contains("courier") || f.contains("consolas") || f.contains("mono") -> "monospace"
            else -> "sans-serif"
        }
    }

    private fun mapAndroidFontToWord(androidFont: String): String {
        return when (androidFont.lowercase()) {
            "serif" -> "Georgia"
            "monospace" -> "Consolas"
            else -> "Calibri"
        }
    }

    private const val CONTENT_TYPES_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>"""

    private const val ROOT_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

    private const val DOC_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

    private const val STYLES_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:docDefaults>
    <w:rPrDefault>
      <w:rPr>
        <w:rFonts w:ascii="Calibri" w:hAnsi="Calibri"/>
        <w:sz w:val="24"/>
        <w:szCs w:val="24"/>
      </w:rPr>
    </w:rPrDefault>
  </w:docDefaults>
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
    <w:name w:val="Normal"/>
  </w:style>
</w:styles>"""
}
