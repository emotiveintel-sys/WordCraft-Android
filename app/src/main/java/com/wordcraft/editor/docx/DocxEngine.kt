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
import android.util.Base64
import android.util.Xml
import com.wordcraft.editor.model.DocumentPhoto
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Pure Kotlin OOXML (.docx) Reader & Writer with Floating Anchored Picture Support.
 * Zero external heavy dependencies — fast, lightweight, and compatible
 * with Microsoft Word, Google Docs, and WPS Office.
 */
object DocxEngine {

    data class DocxDocument(
        val text: SpannableStringBuilder,
        val photos: List<DocumentPhoto>
    )

    private const val EMU_PER_DP = 12700L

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
     * Reads a .docx InputStream and converts paragraphs, inline formatting,
     * and embedded/anchored photos into an editable DocxDocument.
     */
    fun readDocx(inputStream: InputStream): DocxDocument {
        var documentXmlBytes: ByteArray? = null
        var relsXmlBytes: ByteArray? = null
        val mediaMap = mutableMapOf<String, ByteArray>()
        val allBytes = inputStream.readBytes()

        try {
            ZipInputStream(ByteArrayInputStream(allBytes)).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    val entryName = entry.name
                    when {
                        entryName.equals("word/document.xml", ignoreCase = true) -> {
                            documentXmlBytes = zis.readBytes()
                        }
                        entryName.equals("word/_rels/document.xml.rels", ignoreCase = true) -> {
                            relsXmlBytes = zis.readBytes()
                        }
                        entryName.startsWith("word/media/", ignoreCase = true) && !entry.isDirectory -> {
                            val relTarget = entryName.removePrefix("word/")
                            mediaMap[relTarget] = zis.readBytes()
                        }
                    }
                    entry = zis.nextEntry
                }
            }
        } catch (_: Exception) {
            // Fall back to plain text below if not a ZIP archive
        }

        val xmlBytes = documentXmlBytes
            ?: return DocxDocument(SpannableStringBuilder(String(allBytes, Charsets.UTF_8)), emptyList())

        val relIdToTarget = parseRelationships(relsXmlBytes)
        return parseDocumentXml(xmlBytes, relIdToTarget, mediaMap)
    }

    private fun parseRelationships(relsBytes: ByteArray?): Map<String, String> {
        if (relsBytes == null) return emptyMap()
        val map = mutableMapOf<String, String>()
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(ByteArrayInputStream(relsBytes), "UTF-8")
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && stripPrefix(parser.name) == "Relationship") {
                    val id = getAttr(parser, "Id")
                    val target = getAttr(parser, "Target")
                    if (id != null && target != null) {
                        map[id] = target.removePrefix("/")
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {
        }
        return map
    }

    private fun parseDocumentXml(
        xmlBytes: ByteArray,
        relIdToTarget: Map<String, String>,
        mediaMap: Map<String, ByteArray>
    ): DocxDocument {
        val sb = SpannableStringBuilder()
        val pendingAlignments = mutableListOf<Triple<Int, Int, Layout.Alignment>>()
        val photos = mutableListOf<DocumentPhoto>()

        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inParagraph = false
        var inParagraphProps = false
        var inRun = false
        var inRunProps = false
        var inText = false

        // Drawing / Image state
        var inDrawing = false
        var inPosH = false
        var inPosV = false
        var inPosOffset = false
        var drawingX = 24f
        var drawingY = 24f
        var drawingW = 120f
        var drawingH = 120f
        var drawingCircular = false
        var drawingEmbedId: String? = null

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
                        "drawing" -> if (inRun) {
                            inDrawing = true
                            drawingX = 24f + (photos.size * 20f)
                            drawingY = 24f + (photos.size * 20f)
                            drawingW = 120f
                            drawingH = 120f
                            drawingCircular = false
                            drawingEmbedId = null
                        }
                        "positionH" -> if (inDrawing) inPosH = true
                        "positionV" -> if (inDrawing) inPosV = true
                        "posOffset" -> if (inDrawing && (inPosH || inPosV)) inPosOffset = true
                        "extent" -> if (inDrawing) {
                            val cx = getAttr(parser, "cx")?.toLongOrNull()
                            val cy = getAttr(parser, "cy")?.toLongOrNull()
                            if (cx != null && cx > 0) drawingW = (cx.toFloat() / EMU_PER_DP).coerceIn(44f, 340f)
                            if (cy != null && cy > 0) drawingH = (cy.toFloat() / EMU_PER_DP).coerceIn(44f, 480f)
                        }
                        "docPr" -> if (inDrawing) {
                            val descr = getAttr(parser, "descr")
                            drawingCircular = descr?.contains("circle", ignoreCase = true) == true
                        }
                        "blip" -> if (inDrawing) {
                            drawingEmbedId = getAttr(parser, "embed")
                        }
                        "t" -> if (inRun) inText = true
                        "tab" -> if (inRun) sb.append("    ")
                        "br" -> if (inRun) sb.append("\n")
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inPosOffset && inDrawing) {
                        val emu = parser.text?.trim()?.toLongOrNull()
                        if (emu != null) {
                            val dpVal = (emu.toFloat() / EMU_PER_DP).coerceAtLeast(0f)
                            if (inPosH) drawingX = dpVal
                            if (inPosV) drawingY = dpVal
                        }
                    } else if (inText && inRun) {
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
                        "posOffset" -> inPosOffset = false
                        "positionH" -> inPosH = false
                        "positionV" -> inPosV = false
                        "drawing" -> {
                            val rId = drawingEmbedId
                            val target = if (rId != null) relIdToTarget[rId] else null
                            val bytes = if (target != null) {
                                mediaMap[target] ?: mediaMap[target.removePrefix("word/")]
                            } else {
                                null
                            }
                            if (bytes != null && bytes.isNotEmpty()) {
                                photos.add(
                                    DocumentPhoto(
                                        id = UUID.randomUUID().toString(),
                                        imageBytes = bytes,
                                        mimeType = "image/png",
                                        xDp = drawingX,
                                        yDp = drawingY,
                                        widthDp = drawingW,
                                        heightDp = drawingH,
                                        isCircular = drawingCircular
                                    )
                                )
                            }
                            inDrawing = false
                        }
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

        return DocxDocument(sb, photos)
    }

    /**
     * Writes an Android Spanned document + floating photos out to a standards-compliant .docx file.
     */
    fun writeDocx(spanned: Spanned, photos: List<DocumentPhoto>, outputStream: OutputStream) {
        val docXml = buildDocumentXml(spanned, photos)
        val relsXml = buildDocumentRelsXml(photos.size)
        ZipOutputStream(outputStream).use { zos ->
            putZipEntryText(zos, "[Content_Types].xml", CONTENT_TYPES_XML)
            putZipEntryText(zos, "_rels/.rels", ROOT_RELS_XML)
            putZipEntryText(zos, "word/_rels/document.xml.rels", relsXml)
            putZipEntryText(zos, "word/styles.xml", STYLES_XML)
            putZipEntryText(zos, "word/document.xml", docXml)
            photos.forEachIndexed { index, photo ->
                putZipEntryBytes(zos, "word/media/image${index + 1}.png", photo.imageBytes)
            }
        }
    }

    private fun buildDocumentRelsXml(photoCount: Int): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("\n")
        sb.append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        sb.append("""<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        for (i in 1..photoCount) {
            sb.append("""<Relationship Id="rId${i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/image$i.png"/>""")
        }
        sb.append("</Relationships>")
        return sb.toString()
    }

    private fun buildDocumentXml(spanned: Spanned, photos: List<DocumentPhoto>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("\n")
        sb.append(
            """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" """ +
                """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" """ +
                """xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" """ +
                """xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """ +
                """xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">"""
        )
        sb.append("<w:body>")

        // Emit floating anchored photos at top of body so MS Word & WordCraft anchor them to page coordinates
        if (photos.isNotEmpty()) {
            sb.append("<w:p>")
            photos.forEachIndexed { index, photo ->
                val picIndex = index + 1
                val relId = "rId${picIndex + 1}"
                val xEmu = (photo.xDp * EMU_PER_DP).toLong().coerceAtLeast(0L)
                val yEmu = (photo.yDp * EMU_PER_DP).toLong().coerceAtLeast(0L)
                val wEmu = (photo.widthDp * EMU_PER_DP).toLong().coerceAtLeast(EMU_PER_DP * 24)
                val hEmu = (photo.heightDp * EMU_PER_DP).toLong().coerceAtLeast(EMU_PER_DP * 24)
                val shapeDescr = if (photo.isCircular) "circle" else "rect"

                sb.append("<w:r><w:drawing>")
                sb.append("""<wp:anchor distT="0" distB="0" distL="114300" distR="114300" simplePos="0" relativeHeight="${251658240 + picIndex}" behindDoc="0" locked="0" layoutInCell="1" allowOverlap="1">""")
                sb.append("""<wp:simplePos x="0" y="0"/>""")
                sb.append("""<wp:positionH relativeFrom="margin"><wp:posOffset>$xEmu</wp:posOffset></wp:positionH>""")
                sb.append("""<wp:positionV relativeFrom="margin"><wp:posOffset>$yEmu</wp:posOffset></wp:positionV>""")
                sb.append("""<wp:extent cx="$wEmu" cy="$hEmu"/>""")
                sb.append("""<wp:effectExtent l="0" t="0" r="0" b="0"/>""")
                sb.append("""<wp:wrapNone/>""")
                sb.append("""<wp:docPr id="$picIndex" name="Picture $picIndex" descr="$shapeDescr"/>""")
                sb.append("""<wp:cNvGraphicFramePr><a:graphicFrameLocks noChangeAspect="1"/></wp:cNvGraphicFramePr>""")
                sb.append("""<a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">""")
                sb.append("""<pic:pic>""")
                sb.append("""<pic:nvPicPr><pic:cNvPr id="$picIndex" name="image$picIndex.png"/><pic:cNvPicPr/></pic:nvPicPr>""")
                sb.append("""<pic:blipFill><a:blip r:embed="$relId"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>""")
                sb.append("""<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$wEmu" cy="$hEmu"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr>""")
                sb.append("""</pic:pic>""")
                sb.append("""</a:graphicData></a:graphic>""")
                sb.append("""</wp:anchor>""")
                sb.append("</w:drawing></w:r>")
            }
            sb.append("</w:p>")
        }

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
     * Converts the Spanned document + floating photos into clean HTML for Android's built-in Print / Export to PDF.
     */
    fun toPrintableHtml(spanned: Spanned, photos: List<DocumentPhoto>, title: String): String {
        val sb = StringBuilder()
        sb.append("<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><title>")
        sb.append(escapeXml(title))
        sb.append("</title><style>body{font-family:Calibri,Arial,sans-serif;font-size:14pt;line-height:1.5;color:#1F2328;margin:0;padding:24px;position:relative;}p{margin:0 0 10px 0;white-space:pre-wrap;}</style></head><body>")

        for (photo in photos) {
            val b64 = Base64.encodeToString(photo.imageBytes, Base64.NO_WRAP)
            val radiusCss = if (photo.isCircular) "border-radius:50%;" else ""
            sb.append(
                "<img src=\"data:image/png;base64,$b64\" style=\"position:absolute;left:${photo.xDp}px;top:${photo.yDp}px;width:${photo.widthDp}px;height:${photo.heightDp}px;object-fit:fill;$radiusCss\"/>"
            )
        }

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
                appendStyled(sb, "City, Country  •  email@example.com\n+91 00000 00000\n\n", sizeSp = 12, color = Color.parseColor("#5F6368"))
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

    private fun putZipEntryText(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun putZipEntryBytes(zos: ZipOutputStream, name: String, bytes: ByteArray) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(bytes)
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
  <Default Extension="png" ContentType="image/png"/>
  <Default Extension="jpeg" ContentType="image/jpeg"/>
  <Default Extension="jpg" ContentType="image/jpeg"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>"""

    private const val ROOT_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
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
