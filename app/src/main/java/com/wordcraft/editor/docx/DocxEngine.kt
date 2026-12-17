package com.wordcraft.editor.docx

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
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
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.TypefaceSpan
import android.text.style.URLSpan
import android.text.style.UnderlineSpan
import android.util.Base64
import android.util.Xml
import com.wordcraft.editor.model.DocumentComment
import com.wordcraft.editor.model.DocumentTable
import com.wordcraft.editor.model.FloatingObjType
import com.wordcraft.editor.model.FloatingObject
import com.wordcraft.editor.model.MarginPreset
import com.wordcraft.editor.model.PageConfig
import com.wordcraft.editor.model.PaperSize
import com.wordcraft.editor.model.TemplateItem
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object DocxEngine {

    data class DocxDocument(
        val text: SpannableStringBuilder,
        val objects: List<FloatingObject>,
        val tables: List<DocumentTable>,
        val comments: List<DocumentComment>,
        val pageConfig: PageConfig,
        val inkOverlayBytes: ByteArray?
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
        val r = Color.red(color); val g = Color.green(color); val b = Color.blue(color)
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

    // =========================================================================
    // TEMPLATES GALLERY (MS WORD MOBILE)
    // =========================================================================

    fun getTemplates(): List<TemplateItem> = listOf(
        TemplateItem("blank", "Blank A4 Document", "Clean ISO A4 page", "Document.docx", "#185ABD", "A4", isBlank = true),
        TemplateItem("photo_cv", "Modern Photo CV", "With portrait area", "Curriculum_Vitae.docx", "#103F91", "CV"),
        TemplateItem("ats_resume", "ATS Resume", "Clean recruiter layout", "Resume.docx", "#2B579A", "A4"),
        TemplateItem("letter", "Formal Letter", "Business & application", "Formal_Letter.docx", "#00796B", "A4"),
        TemplateItem("notes", "Study Notes", "Structured lecture sheet", "Study_Notes.docx", "#1E8E3E", "A4"),
        TemplateItem("minutes", "Meeting Minutes", "Agenda & action items", "Meeting_Minutes.docx", "#E37400", "A4"),
        TemplateItem("report", "Project Report", "Executive summary style", "Project_Report.docx", "#7B1FA2", "A4"),
        TemplateItem("invoice", "Simple Invoice", "Itemized billing table", "Invoice.docx", "#C62828", "BILL"),
        TemplateItem("timetable", "Weekly Timetable", "7-day planner grid", "Timetable.docx", "#0277BD", "GRID")
    )

    fun createTemplateDocument(key: String, defaultPaper: PaperSize = PaperSize.A4): DocxDocument {
        val sb = SpannableStringBuilder()
        val tables = mutableListOf<DocumentTable>()
        val objects = mutableListOf<FloatingObject>()
        val config = PageConfig(paperSize = defaultPaper)

        when (key) {
            "photo_cv" -> {
                config.headerText = "Curriculum Vitae"
                config.footerText = "Updated December 2026"
                config.showPageNumbers = true
                appendStyled(sb, "YOUR FULL NAME\n", 22, bold = true, color = Color.parseColor("#103F91"))
                appendStyled(sb, "Software / Professional Title\n", 13, italic = true, color = Color.parseColor("#5F6368"))
                appendStyled(sb, "City, Country  •  +91 00000 00000\nemail@example.com  •  linkedin.com/in/you\n\n", 11, color = Color.parseColor("#5F6368"))
                appendStyled(sb, "PROFILE SUMMARY\n", 14, bold = true, color = Color.parseColor("#185ABD"))
                appendStyled(sb, "Results-driven professional passionate about clean execution, problem-solving, and measurable impact. (Tap Insert → Photo to place your headshot in the top-right box.)\n\n", 12)
                appendStyled(sb, "EXPERIENCE\n", 14, bold = true, color = Color.parseColor("#185ABD"))
                appendStyled(sb, "Role Title — Organization\n", 13, bold = true)
                appendStyled(sb, "2024 – Present\n", 11, italic = true, color = Color.parseColor("#5F6368"))
                appendStyled(sb, "• Delivered key initiatives ahead of schedule.\n• Collaborated effectively with cross-functional teams.\n\n", 12)
                appendStyled(sb, "EDUCATION\n", 14, bold = true, color = Color.parseColor("#185ABD"))
                appendStyled(sb, "Degree / Course — Institution\n", 13, bold = true)
                appendStyled(sb, "• Key honors, scores, or relevant coursework.", 12)
                // Add a movable dashed-style text box placeholder for photo
                objects.add(
                    FloatingObject(
                        id = UUID.randomUUID().toString(),
                        type = FloatingObjType.TEXT_BOX,
                        text = "Drop Photo\nHere",
                        xDp = 240f,
                        yDp = 34f,
                        widthDp = 96f,
                        heightDp = 112f,
                        fillColor = Color.parseColor("#F1F5FB"),
                        borderColor = Color.parseColor("#185ABD"),
                        borderWidthDp = 1.5f,
                        textColor = Color.parseColor("#185ABD")
                    )
                )
            }
            "ats_resume" -> {
                appendStyled(sb, "YOUR NAME\n", 20, bold = true)
                appendStyled(sb, "City, Country | email@example.com | +91 00000 00000\n\n", 11, color = Color.parseColor("#5F6368"))
                appendStyled(sb, "SUMMARY\n", 13, bold = true, color = Color.parseColor("#1F2328"))
                appendStyled(sb, "Concise 2-line summary highlighting your core strengths, domain focus, and key results.\n\n", 12)
                appendStyled(sb, "SKILLS\n", 13, bold = true)
                appendStyled(sb, "• Technical Skills: ...\n• Tools & Platforms: ...\n\n", 12)
                appendStyled(sb, "EXPERIENCE\n", 13, bold = true)
                appendStyled(sb, "Job Title — Company (Month Year – Present)\n", 12, bold = true)
                appendStyled(sb, "• Action verb + task + measurable result.\n\n", 12)
                appendStyled(sb, "EDUCATION\n", 13, bold = true)
                appendStyled(sb, "Degree Name — University (Year)", 12)
            }
            "letter" -> {
                appendStyled(sb, "Your Name\nStreet Address, City, PIN\nDate: December 2026\n\n", 12, color = Color.parseColor("#5F6368"))
                appendStyled(sb, "To,\nThe Recipient / Manager\nOrganization Name\n\n", 12)
                appendStyled(sb, "Subject: Formal Application / Inquiry\n\n", 13, bold = true, color = Color.parseColor("#185ABD"))
                appendStyled(sb, "Respected Sir/Madam,\n\n", 12)
                appendStyled(sb, "I am writing to formally present my request regarding the subject stated above. All supporting details are outlined clearly for your consideration.\n\n", 12)
                appendStyled(sb, "Thank you for your time and attention.\n\nSincerely,\n", 12)
                appendStyled(sb, "Your Signature / Name", 12, bold = true)
            }
            "notes" -> {
                config.headerText = "Study Notes"
                config.showPageNumbers = true
                appendStyled(sb, "Chapter / Topic Title\n", 20, bold = true, color = Color.parseColor("#1E8E3E"))
                appendStyled(sb, "Subject: ___________  |  Date: ___________\n\n", 11, color = Color.parseColor("#5F6368"))
                appendStyled(sb, "1. Core Concepts\n", 15, bold = true, color = Color.parseColor("#103F91"))
                appendStyled(sb, "• Key definition:\n• Mechanism / Principle:\n\n", 12)
                appendStyled(sb, "2. Formulas & Exceptions\n", 15, bold = true, color = Color.parseColor("#103F91"))
                appendStyled(sb, "• Important equation:\n• Watch out for:\n\n", 12)
                appendStyled(sb, "3. Revision Checklist\n", 15, bold = true, color = Color.parseColor("#103F91"))
                appendStyled(sb, "☐ Read textbook summary\n☐ Solved practice questions\n☐ Reviewed mistakes", 12)
            }
            "minutes" -> {
                appendStyled(sb, "MEETING MINUTES\n", 20, bold = true, color = Color.parseColor("#E37400"))
                appendStyled(sb, "Meeting Title: __________________\nDate & Time: ___________________\nAttendees: _____________________\n\n", 12)
                appendStyled(sb, "Agenda & Discussion\n", 14, bold = true, color = Color.parseColor("#1F2328"))
                appendStyled(sb, "• Item 1:\n• Item 2:\n\nAction Items", 12)
                tables.add(
                    DocumentTable(
                        id = UUID.randomUUID().toString(),
                        rows = mutableListOf(
                            mutableListOf("Task", "Owner", "Due Date"),
                            mutableListOf("Follow up on draft", "Name", "Next Fri"),
                            mutableListOf("Review numbers", "Name", "Mon")
                        ),
                        headerShadingHex = "E37400"
                    )
                )
            }
            "report" -> {
                config.headerText = "Project Report"
                config.showPageNumbers = true
                appendStyled(sb, "PROJECT REPORT TITLE\n", 22, bold = true, color = Color.parseColor("#7B1FA2"))
                appendStyled(sb, "Prepared by: Your Name  •  December 2026\n\n", 12, italic = true, color = Color.parseColor("#5F6368"))
                appendStyled(sb, "Executive Summary\n", 15, bold = true, color = Color.parseColor("#185ABD"))
                appendStyled(sb, "Brief overview of project goals, scope, findings, and recommendations.\n\n", 12)
                appendStyled(sb, "Methodology & Key Findings\n", 15, bold = true, color = Color.parseColor("#185ABD"))
                appendStyled(sb, "• Observation 1\n• Observation 2\n\n", 12)
                appendStyled(sb, "Conclusion\n", 15, bold = true, color = Color.parseColor("#185ABD"))
                appendStyled(sb, "Summary of next steps and final recommendation.", 12)
            }
            "invoice" -> {
                appendStyled(sb, "INVOICE\n", 22, bold = true, color = Color.parseColor("#C62828"))
                appendStyled(sb, "Invoice #: INV-001   |   Date: December 2026\nFrom: Your Business Name\nBill To: Client Name & Address\n", 12)
                tables.add(
                    DocumentTable(
                        id = UUID.randomUUID().toString(),
                        rows = mutableListOf(
                            mutableListOf("Item / Service", "Qty", "Rate", "Total"),
                            mutableListOf("Service A", "1", "1000", "1000"),
                            mutableListOf("Service B", "2", "500", "1000"),
                            mutableListOf("Grand Total", "", "", "2000")
                        ),
                        headerShadingHex = "C62828"
                    )
                )
            }
            "timetable" -> {
                appendStyled(sb, "WEEKLY TIMETABLE\n", 18, bold = true, color = Color.parseColor("#0277BD"))
                tables.add(
                    DocumentTable(
                        id = UUID.randomUUID().toString(),
                        rows = mutableListOf(
                            mutableListOf("Time", "Mon", "Tue", "Wed", "Thu", "Fri"),
                            mutableListOf("08:00", "", "", "", "", ""),
                            mutableListOf("10:00", "", "", "", "", ""),
                            mutableListOf("14:00", "", "", "", "", ""),
                            mutableListOf("18:00", "", "", "", "", "")
                        ),
                        headerShadingHex = "0277BD"
                    )
                )
            }
        }
        return DocxDocument(sb, objects, tables, emptyList(), config, null)
    }

    // =========================================================================
    // READ .DOCX (OOXML PARSER)
    // =========================================================================

    fun readDocx(inputStream: InputStream): DocxDocument {
        var docXml: ByteArray? = null
        var relsXml: ByteArray? = null
        var headerXml: ByteArray? = null
        var footerXml: ByteArray? = null
        var commentsXml: ByteArray? = null
        val mediaMap = mutableMapOf<String, ByteArray>()
        val allBytes = inputStream.readBytes()

        try {
            ZipInputStream(ByteArrayInputStream(allBytes)).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    val name = entry.name
                    when {
                        name.equals("word/document.xml", true) -> docXml = zis.readBytes()
                        name.equals("word/_rels/document.xml.rels", true) -> relsXml = zis.readBytes()
                        name.equals("word/header1.xml", true) -> headerXml = zis.readBytes()
                        name.equals("word/footer1.xml", true) -> footerXml = zis.readBytes()
                        name.equals("word/comments.xml", true) -> commentsXml = zis.readBytes()
                        name.startsWith("word/media/", true) && !entry.isDirectory -> {
                            mediaMap[name.removePrefix("word/")] = zis.readBytes()
                        }
                    }
                    entry = zis.nextEntry
                }
            }
        } catch (_: Exception) {
        }

        val xmlBytes = docXml
            ?: return DocxDocument(
                SpannableStringBuilder(String(allBytes, Charsets.UTF_8)),
                emptyList(), emptyList(), emptyList(), PageConfig(), null
            )

        val relMap = parseRelationships(relsXml)
        val headerText = extractPlainTextFromSimpleXml(headerXml)
        val footerText = extractPlainTextFromSimpleXml(footerXml)
        val comments = parseComments(commentsXml)

        val parsed = parseDocumentXml(xmlBytes, relMap, mediaMap)
        parsed.pageConfig.headerText = headerText
        parsed.pageConfig.footerText = footerText
        return parsed.copy(comments = comments)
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
                    if (id != null && target != null) map[id] = target.removePrefix("/")
                }
                event = parser.next()
            }
        } catch (_: Exception) {
        }
        return map
    }

    private fun extractPlainTextFromSimpleXml(xmlBytes: ByteArray?): String {
        if (xmlBytes == null) return ""
        val sb = StringBuilder()
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
            var inT = false
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> if (stripPrefix(parser.name) == "t") inT = true
                    XmlPullParser.TEXT -> if (inT) sb.append(parser.text.orEmpty())
                    XmlPullParser.END_TAG -> if (stripPrefix(parser.name) == "t") inT = false
                }
                event = parser.next()
            }
        } catch (_: Exception) {
        }
        return sb.toString().trim()
    }

    private fun parseComments(bytes: ByteArray?): List<DocumentComment> {
        if (bytes == null) return emptyList()
        val list = mutableListOf<DocumentComment>()
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
            var inComment = false
            var inT = false
            var author = "Me"
            val textBuf = StringBuilder()
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                val tag = stripPrefix(parser.name)
                when (event) {
                    XmlPullParser.START_TAG -> {
                        if (tag == "comment") {
                            inComment = true
                            author = getAttr(parser, "author") ?: "Reviewer"
                            textBuf.setLength(0)
                        } else if (inComment && tag == "t") {
                            inT = true
                        }
                    }
                    XmlPullParser.TEXT -> if (inComment && inT) textBuf.append(parser.text.orEmpty())
                    XmlPullParser.END_TAG -> {
                        if (tag == "t") inT = false
                        else if (tag == "comment" && inComment) {
                            val txt = textBuf.toString().trim()
                            if (txt.isNotEmpty()) {
                                list.add(DocumentComment(UUID.randomUUID().toString(), author, txt))
                            }
                            inComment = false
                        }
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {
        }
        return list
    }

    private fun parseDocumentXml(
        xmlBytes: ByteArray,
        relMap: Map<String, String>,
        mediaMap: Map<String, ByteArray>
    ): DocxDocument {
        val sb = SpannableStringBuilder()
        val pendingAligns = mutableListOf<Triple<Int, Int, Layout.Alignment>>()
        val objects = mutableListOf<FloatingObject>()
        val tables = mutableListOf<DocumentTable>()
        val pageConfig = PageConfig()
        var inkBytes: ByteArray? = null

        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inParagraph = false; var inParaProps = false
        var inRun = false; var inRunProps = false; var inText = false
        var inTable = false; var inRow = false; var inCell = false
        var currentTableRows = mutableListOf<MutableList<String>>()
        var currentRow = mutableListOf<String>()
        val cellBuf = StringBuilder()

        var inDrawing = false; var inPosH = false; var inPosV = false; var inPosOffset = false
        var drX = 24f; var drY = 24f; var drW = 120f; var drH = 120f
        var drDescr = ""; var drEmbedId: String? = null

        var paraStart = 0; var paraAlign: Layout.Alignment? = null
        var paraStyleId: String? = null; var hasNumPr = false; var paraCount = 0

        var rBold = false; var rItalic = false; var rUnder = false; var rStrike = false
        var rSub = false; var rSup = false; var rSize: Int? = null
        var rColor: Int? = null; var rHighlight: Int? = null; var rFont: String? = null

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = stripPrefix(parser.name)
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "tbl" -> { inTable = true; currentTableRows = mutableListOf() }
                        "tr" -> if (inTable) { inRow = true; currentRow = mutableListOf() }
                        "tc" -> if (inRow) { inCell = true; cellBuf.setLength(0) }
                        "p" -> if (!inTable) {
                            if (paraCount > 0) sb.append("\n")
                            inParagraph = true; paraStart = sb.length
                            paraAlign = null; paraStyleId = null; hasNumPr = false
                        }
                        "pPr" -> if (inParagraph) inParaProps = true
                        "pStyle" -> if (inParaProps) paraStyleId = getAttr(parser, "val")
                        "jc" -> if (inParaProps) {
                            paraAlign = when (getAttr(parser, "val")?.lowercase()) {
                                "center" -> Layout.Alignment.ALIGN_CENTER
                                "right", "end" -> Layout.Alignment.ALIGN_OPPOSITE
                                else -> Layout.Alignment.ALIGN_NORMAL
                            }
                        }
                        "numPr" -> if (inParaProps) hasNumPr = true
                        "r" -> if (inParagraph) {
                            inRun = true
                            rBold = false; rItalic = false; rUnder = false; rStrike = false
                            rSub = false; rSup = false; rSize = null; rColor = null; rHighlight = null; rFont = null
                        }
                        "rPr" -> if (inRun) inRunProps = true
                        "b" -> if (inRunProps) { val v = getAttr(parser, "val"); rBold = v == null || (v != "0" && !v.equals("false", true)) }
                        "i" -> if (inRunProps) { val v = getAttr(parser, "val"); rItalic = v == null || (v != "0" && !v.equals("false", true)) }
                        "u" -> if (inRunProps) { val v = getAttr(parser, "val"); rUnder = v == null || !v.equals("none", true) }
                        "strike", "dstrike" -> if (inRunProps) { val v = getAttr(parser, "val"); rStrike = v == null || (v != "0" && !v.equals("false", true)) }
                        "vertAlign" -> if (inRunProps) {
                            val v = getAttr(parser, "val")?.lowercase()
                            rSub = (v == "subscript")
                            rSup = (v == "superscript")
                        }
                        "sz" -> if (inRunProps) {
                            val hp = getAttr(parser, "val")?.toIntOrNull()
                            if (hp != null && hp > 0) rSize = (hp / 2).coerceIn(8, 72)
                        }
                        "color" -> if (inRunProps) {
                            val hex = getAttr(parser, "val")
                            if (hex != null && hex.length == 6 && !hex.equals("auto", true)) {
                                try { rColor = Color.parseColor("#$hex") } catch (_: Exception) {}
                            }
                        }
                        "highlight" -> if (inRunProps) {
                            highlightToHex[getAttr(parser, "val")]?.let { rHighlight = Color.parseColor(it) }
                        }
                        "rFonts" -> if (inRunProps) rFont = mapWordFontToAndroid(getAttr(parser, "ascii") ?: getAttr(parser, "hAnsi"))
                        "pgSz" -> {
                            val w = getAttr(parser, "w")?.toIntOrNull() ?: 11906
                            val h = getAttr(parser, "h")?.toIntOrNull() ?: 16838
                            val orient = getAttr(parser, "orient")
                            pageConfig.isLandscape = orient.equals("landscape", true) || w > h
                            val minDim = minOf(w, h)
                            pageConfig.paperSize = PaperSize.values().minByOrNull { kotlin.math.abs(it.widthTwips - minDim) } ?: PaperSize.A4
                        }
                        "pgMar" -> {
                            val left = getAttr(parser, "left")?.toIntOrNull() ?: 1134
                            pageConfig.marginPreset = MarginPreset.values().minByOrNull { kotlin.math.abs(it.twipsH - left) } ?: MarginPreset.NORMAL
                        }
                        "drawing" -> if (inRun) {
                            inDrawing = true; drX = 24f + objects.size * 14f; drY = 24f + objects.size * 14f
                            drW = 120f; drH = 120f; drDescr = ""; drEmbedId = null
                        }
                        "positionH" -> if (inDrawing) inPosH = true
                        "positionV" -> if (inDrawing) inPosV = true
                        "posOffset" -> if (inDrawing && (inPosH || inPosV)) inPosOffset = true
                        "extent" -> if (inDrawing) {
                            val cx = getAttr(parser, "cx")?.toLongOrNull()
                            val cy = getAttr(parser, "cy")?.toLongOrNull()
                            if (cx != null && cx > 0) drW = (cx.toFloat() / EMU_PER_DP).coerceIn(36f, 400f)
                            if (cy != null && cy > 0) drH = (cy.toFloat() / EMU_PER_DP).coerceIn(36f, 520f)
                        }
                        "docPr" -> if (inDrawing) drDescr = getAttr(parser, "descr").orEmpty()
                        "blip" -> if (inDrawing) drEmbedId = getAttr(parser, "embed")
                        "br" -> {
                            if (inCell) cellBuf.append("\n")
                            else if (inRun) {
                                if (getAttr(parser, "type") == "page") sb.append("\n--- PAGE BREAK ---\n")
                                else sb.append("\n")
                            }
                        }
                        "tab" -> if (inRun) sb.append("    ")
                        "t" -> if (inRun || inCell) inText = true
                    }
                }
                XmlPullParser.TEXT -> {
                    val txt = parser.text.orEmpty()
                    if (inPosOffset && inDrawing) {
                        val emu = txt.trim().toLongOrNull()
                        if (emu != null) {
                            val dpVal = (emu.toFloat() / EMU_PER_DP).coerceAtLeast(0f)
                            if (inPosH) drX = dpVal
                            if (inPosV) drY = dpVal
                        }
                    } else if (inCell && inText) {
                        cellBuf.append(txt)
                    } else if (inText && inRun && txt.isNotEmpty()) {
                        val rs = sb.length
                        sb.append(txt)
                        val re = sb.length

                        var effBold = rBold; var effSize = rSize; var effColor = rColor
                        when (paraStyleId?.lowercase()) {
                            "title" -> { if (effSize == null) effSize = 24; effBold = true; if (effColor == null) effColor = Color.parseColor("#103F91") }
                            "heading1", "heading 1" -> { if (effSize == null) effSize = 20; effBold = true; if (effColor == null) effColor = Color.parseColor("#185ABD") }
                            "heading2", "heading 2" -> { if (effSize == null) effSize = 17; effBold = true; if (effColor == null) effColor = Color.parseColor("#2B579A") }
                            "heading3", "heading 3" -> { if (effSize == null) effSize = 15; effBold = true }
                        }
                        if (effBold && rItalic) sb.setSpan(StyleSpan(Typeface.BOLD_ITALIC), rs, re, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        else if (effBold) sb.setSpan(StyleSpan(Typeface.BOLD), rs, re, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        else if (rItalic) sb.setSpan(StyleSpan(Typeface.ITALIC), rs, re, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        if (rUnder) sb.setSpan(UnderlineSpan(), rs, re, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        if (rStrike) sb.setSpan(StrikethroughSpan(), rs, re, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        if (rSub) sb.setSpan(SubscriptSpan(), rs, re, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        if (rSup) sb.setSpan(SuperscriptSpan(), rs, re, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        if (effSize != null) sb.setSpan(AbsoluteSizeSpan(effSize, true), rs, re, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        if (effColor != null) sb.setSpan(ForegroundColorSpan(effColor), rs, re, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        if (rHighlight != null) sb.setSpan(BackgroundColorSpan(rHighlight), rs, re, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        if (rFont != null) sb.setSpan(TypefaceSpan(rFont), rs, re, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "t" -> inText = false
                        "tc" -> if (inCell) { currentRow.add(cellBuf.toString().trim()); inCell = false }
                        "tr" -> if (inRow) { if (currentRow.isNotEmpty()) currentTableRows.add(currentRow); inRow = false }
                        "tbl" -> if (inTable) {
                            if (currentTableRows.isNotEmpty()) {
                                tables.add(DocumentTable(UUID.randomUUID().toString(), currentTableRows))
                            }
                            inTable = false
                        }
                        "posOffset" -> inPosOffset = false
                        "positionH" -> inPosH = false
                        "positionV" -> inPosV = false
                        "drawing" -> {
                            val rId = drEmbedId
                            val target = if (rId != null) relMap[rId] else null
                            val bytes = if (target != null) mediaMap[target] ?: mediaMap[target.removePrefix("word/")] else null
                            if (drDescr == "ink_overlay") {
                                inkBytes = bytes
                            } else if (drDescr.startsWith("wc:")) {
                                decodeMetadataObject(drDescr.removePrefix("wc:"), bytes, drX, drY, drW, drH)?.let { objects.add(it) }
                            } else if (bytes != null && bytes.isNotEmpty()) {
                                objects.add(
                                    FloatingObject(
                                        id = UUID.randomUUID().toString(),
                                        type = FloatingObjType.PHOTO,
                                        imageBytes = bytes,
                                        xDp = drX, yDp = drY, widthDp = drW, heightDp = drH,
                                        isCircularCrop = drDescr.contains("circle", true)
                                    )
                                )
                            }
                            inDrawing = false
                        }
                        "rPr" -> inRunProps = false
                        "r" -> inRun = false
                        "pPr" -> inParaProps = false
                        "p" -> if (!inTable) {
                            if (hasNumPr && sb.length > paraStart) {
                                val sn = sb.subSequence(paraStart, minOf(sb.length, paraStart + 2)).toString()
                                if (!sn.startsWith("• ")) sb.insert(paraStart, "• ")
                            }
                            val al = paraAlign
                            if (al != null && al != Layout.Alignment.ALIGN_NORMAL && sb.length > paraStart) {
                                pendingAligns.add(Triple(paraStart, sb.length, al))
                            }
                            inParagraph = false
                            paraCount++
                        }
                    }
                }
            }
            event = parser.next()
        }

        for ((ps, pe, al) in pendingAligns) {
            val vs = ps.coerceIn(0, sb.length)
            val ve = if (pe < sb.length && sb[pe] == '\n') pe + 1 else pe.coerceIn(vs, sb.length)
            if (ve > vs) sb.setSpan(AlignmentSpan.Standard(al), vs, ve, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
        }

        return DocxDocument(sb, objects, tables, emptyList(), pageConfig, inkBytes)
    }

    // =========================================================================
    // WRITE .DOCX (WITH TABLES, OBJECTS, INK, HEADERS, FOOTERS, COMMENTS, A4)
    // =========================================================================

    fun writeDocx(
        spanned: Spanned,
        objects: List<FloatingObject>,
        tables: List<DocumentTable>,
        comments: List<DocumentComment>,
        config: PageConfig,
        inkOverlayBytes: ByteArray?,
        outputStream: OutputStream
    ) {
        val mediaItems = mutableListOf<Pair<String, ByteArray>>() // relId -> bytes
        val drawingDescriptors = mutableListOf<Triple<String, FloatingObject, String>>() // relId, obj, descr
        var nextRid = 5

        for (obj in objects) {
            val pngBytes = obj.imageBytes ?: rasterizeVectorObjectToPng(obj)
            val relId = "rId$nextRid"
            nextRid++
            mediaItems.add(relId to pngBytes)
            drawingDescriptors.add(Triple(relId, obj, encodeMetadataObject(obj)))
        }

        var inkRelId: String? = null
        if (inkOverlayBytes != null && inkOverlayBytes.isNotEmpty()) {
            inkRelId = "rId$nextRid"
            nextRid++
            mediaItems.add(inkRelId to inkOverlayBytes)
        }

        val docXml = buildDocumentXml(spanned, drawingDescriptors, tables, config, inkRelId)
        val relsXml = buildDocumentRelsXml(mediaItems.map { it.first }, comments.isNotEmpty())
        val headerXml = buildHeaderFooterXml(config.headerText, isFooter = false)
        val footerText = if (config.showPageNumbers) {
            listOf(config.footerText, "Page 1").filter { it.isNotBlank() }.joinToString("  •  ")
        } else config.footerText
        val footerXml = buildHeaderFooterXml(footerText, isFooter = true)
        val commentsXml = buildCommentsXml(comments)

        ZipOutputStream(outputStream).use { zos ->
            putText(zos, "[Content_Types].xml", buildContentTypesXml(comments.isNotEmpty()))
            putText(zos, "_rels/.rels", ROOT_RELS_XML)
            putText(zos, "word/_rels/document.xml.rels", relsXml)
            putText(zos, "word/styles.xml", STYLES_XML)
            putText(zos, "word/header1.xml", headerXml)
            putText(zos, "word/footer1.xml", footerXml)
            if (comments.isNotEmpty()) putText(zos, "word/comments.xml", commentsXml)
            putText(zos, "word/document.xml", docXml)
            mediaItems.forEachIndexed { idx, (_, bytes) ->
                putBytes(zos, "word/media/image${idx + 1}.png", bytes)
            }
        }
    }

    private fun buildDocumentRelsXml(mediaRelIds: List<String>, hasComments: Boolean): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("\n<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
        sb.append("""<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        sb.append("""<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/header" Target="header1.xml"/>""")
        sb.append("""<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/footer" Target="footer1.xml"/>""")
        if (hasComments) {
            sb.append("""<Relationship Id="rId4" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/comments" Target="comments.xml"/>""")
        }
        mediaRelIds.forEachIndexed { idx, relId ->
            sb.append("""<Relationship Id="$relId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/image${idx + 1}.png"/>""")
        }
        sb.append("</Relationships>")
        return sb.toString()
    }

    private fun buildHeaderFooterXml(text: String, isFooter: Boolean): String {
        val tag = if (isFooter) "w:ftr" else "w:hdr"
        val escaped = escapeXml(text)
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<$tag xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:p><w:r><w:rPr><w:color w:val="607D8B"/><w:sz w:val="18"/></w:rPr><w:t xml:space="preserve">$escaped</w:t></w:r></w:p></$tag>"""
    }

    private fun buildCommentsXml(comments: List<DocumentComment>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<w:comments xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""")
        comments.forEachIndexed { idx, c ->
            sb.append("""<w:comment w:id="$idx" w:author="${escapeXml(c.author)}"><w:p><w:r><w:t xml:space="preserve">${escapeXml(c.text)}</w:t></w:r></w:p></w:comment>""")
        }
        sb.append("</w:comments>")
        return sb.toString()
    }

    private fun buildDocumentXml(
        spanned: Spanned,
        drawings: List<Triple<String, FloatingObject, String>>,
        tables: List<DocumentTable>,
        config: PageConfig,
        inkRelId: String?
    ): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append(
            "\n<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" " +
                "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" " +
                "xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" " +
                "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
                "xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><w:body>"
        )

        // Floating Objects & Ink Layer
        if (drawings.isNotEmpty() || inkRelId != null) {
            sb.append("<w:p>")
            var picId = 1
            for ((relId, obj, descr) in drawings) {
                appendAnchoredDrawing(sb, picId++, relId, obj.xDp, obj.yDp, obj.widthDp, obj.heightDp, descr)
            }
            if (inkRelId != null) {
                appendAnchoredDrawing(sb, picId, inkRelId, 0f, 0f, 360f, 509f, "ink_overlay")
            }
            sb.append("</w:p>")
        }

        // Rich text paragraphs
        val fullText = spanned.toString()
        var lineStart = 0
        val totalLen = fullText.length
        while (true) {
            val nl = fullText.indexOf('\n', lineStart)
            val lineEnd = if (nl == -1) totalLen else nl
            val lineText = fullText.substring(lineStart, lineEnd)

            if (lineText.trim() == "--- PAGE BREAK ---") {
                sb.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
            } else {
                sb.append("<w:p>")
                val aligns = spanned.getSpans(lineStart, maxOf(lineStart, lineEnd), AlignmentSpan::class.java)
                val al = aligns.lastOrNull()?.alignment
                if (al != null && al != Layout.Alignment.ALIGN_NORMAL) {
                    val jc = when (al) {
                        Layout.Alignment.ALIGN_CENTER -> "center"
                        Layout.Alignment.ALIGN_OPPOSITE -> "right"
                        else -> "left"
                    }
                    sb.append("<w:pPr><w:jc w:val=\"$jc\"/></w:pPr>")
                }

                var pos = lineStart
                while (pos < lineEnd) {
                    val next = spanned.nextSpanTransition(pos, lineEnd, CharacterStyle::class.java).coerceAtMost(lineEnd)
                    val seg = fullText.substring(pos, next)
                    if (seg.isNotEmpty()) {
                        val spans = spanned.getSpans(pos, next, CharacterStyle::class.java)
                        var b = false; var it = false; var u = false; var st = false
                        var sub = false; var sup = false
                        var sz: Int? = null; var col: Int? = null; var bg: Int? = null; var fam: String? = null
                        for (sp in spans) {
                            when (sp) {
                                is StyleSpan -> {
                                    if (sp.style == Typeface.BOLD || sp.style == Typeface.BOLD_ITALIC) b = true
                                    if (sp.style == Typeface.ITALIC || sp.style == Typeface.BOLD_ITALIC) it = true
                                }
                                is UnderlineSpan -> u = true
                                is StrikethroughSpan -> st = true
                                is SubscriptSpan -> sub = true
                                is SuperscriptSpan -> sup = true
                                is AbsoluteSizeSpan -> sz = if (sp.dip) sp.size else (sp.size / 2).coerceIn(8, 72)
                                is ForegroundColorSpan -> col = sp.foregroundColor
                                is BackgroundColorSpan -> bg = sp.backgroundColor
                                is TypefaceSpan -> fam = sp.family
                            }
                        }
                        sb.append("<w:r>")
                        if (b || it || u || st || sub || sup || sz != null || col != null || bg != null || fam != null) {
                            sb.append("<w:rPr>")
                            if (fam != null) { val wf = mapAndroidFontToWord(fam); sb.append("<w:rFonts w:ascii=\"$wf\" w:hAnsi=\"$wf\"/>") }
                            if (b) sb.append("<w:b/>")
                            if (it) sb.append("<w:i/>")
                            if (u) sb.append("<w:u w:val=\"single\"/>")
                            if (st) sb.append("<w:strike/>")
                            if (sub) sb.append("<w:vertAlign w:val=\"subscript\"/>")
                            if (sup) sb.append("<w:vertAlign w:val=\"superscript\"/>")
                            if (col != null) sb.append("<w:color w:val=\"${String.format("%06X", 0xFFFFFF and col)}\"/>")
                            if (sz != null) { val hp = (sz * 2).coerceIn(16, 144); sb.append("<w:sz w:val=\"$hp\"/><w:szCs w:val=\"$hp\"/>") }
                            if (bg != null) colorToWordHighlight(bg)?.let { sb.append("<w:highlight w:val=\"$it\"/>") }
                            sb.append("</w:rPr>")
                        }
                        sb.append("<w:t xml:space=\"preserve\">${escapeXml(seg)}</w:t></w:r>")
                    }
                    pos = next
                }
                sb.append("</w:p>")
            }
            if (nl == -1) break
            lineStart = nl + 1
        }

        // Real OOXML Tables
        for (tbl in tables) {
            sb.append("<w:tbl><w:tblPr><w:tblW w:w=\"9000\" w:type=\"dxa\"/>")
            if (tbl.styleMode != "MINIMAL") {
                sb.append("<w:tblBorders><w:top w:val=\"single\" w:sz=\"4\" w:color=\"B0BEC5\"/><w:left w:val=\"single\" w:sz=\"4\" w:color=\"B0BEC5\"/><w:bottom w:val=\"single\" w:sz=\"4\" w:color=\"B0BEC5\"/><w:right w:val=\"single\" w:sz=\"4\" w:color=\"B0BEC5\"/><w:insideH w:val=\"single\" w:sz=\"4\" w:color=\"CFD8DC\"/><w:insideV w:val=\"single\" w:sz=\"4\" w:color=\"CFD8DC\"/></w:tblBorders>")
            }
            sb.append("</w:tblPr>")
            tbl.rows.forEachIndexed { rIdx, row ->
                sb.append("<w:tr>")
                val isHdr = (rIdx == 0 && tbl.styleMode == "ACCENT")
                for (cell in row) {
                    sb.append("<w:tc>")
                    if (isHdr) sb.append("<w:tcPr><w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"${tbl.headerShadingHex}\"/></w:tcPr>")
                    sb.append("<w:p><w:r>")
                    if (isHdr) sb.append("<w:rPr><w:b/><w:color w:val=\"FFFFFF\"/></w:rPr>")
                    sb.append("<w:t xml:space=\"preserve\">${escapeXml(cell)}</w:t></w:r></w:p></w:tc>")
                }
                sb.append("</w:tr>")
            }
            sb.append("</w:tbl>")
        }

        // Section properties (ISO A4 / Letter / Legal / A5 / A3 + Portrait/Landscape + Margins + Header/Footer)
        val twW = config.paperSize.twipsWFor(config.isLandscape)
        val twH = config.paperSize.twipsHFor(config.isLandscape)
        val orientAttr = if (config.isLandscape) " w:orient=\"landscape\"" else ""
        val mh = config.marginPreset.twipsH
        val mv = config.marginPreset.twipsV
        sb.append("<w:sectPr>")
        sb.append("<w:headerReference w:type=\"default\" r:id=\"rId2\"/>")
        sb.append("<w:footerReference w:type=\"default\" r:id=\"rId3\"/>")
        sb.append("<w:pgSz w:w=\"$twW\" w:h=\"$twH\"$orientAttr/>")
        sb.append("<w:pgMar w:top=\"$mv\" w:right=\"$mh\" w:bottom=\"$mv\" w:left=\"$mh\"/>")
        sb.append("</w:sectPr></w:body></w:document>")
        return sb.toString()
    }

    private fun appendAnchoredDrawing(
        sb: StringBuilder, id: Int, relId: String, xDp: Float, yDp: Float, wDp: Float, hDp: Float, descr: String
    ) {
        val xE = (xDp * EMU_PER_DP).toLong().coerceAtLeast(0L)
        val yE = (yDp * EMU_PER_DP).toLong().coerceAtLeast(0L)
        val wE = (wDp * EMU_PER_DP).toLong().coerceAtLeast(EMU_PER_DP * 24)
        val hE = (hDp * EMU_PER_DP).toLong().coerceAtLeast(EMU_PER_DP * 24)
        sb.append("<w:r><w:drawing><wp:anchor distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\" simplePos=\"0\" relativeHeight=\"${251658240 + id}\" behindDoc=\"0\" locked=\"0\" layoutInCell=\"1\" allowOverlap=\"1\">")
        sb.append("<wp:simplePos x=\"0\" y=\"0\"/>")
        sb.append("<wp:positionH relativeFrom=\"margin\"><wp:posOffset>$xE</wp:posOffset></wp:positionH>")
        sb.append("<wp:positionV relativeFrom=\"margin\"><wp:posOffset>$yE</wp:posOffset></wp:positionV>")
        sb.append("<wp:extent cx=\"$wE\" cy=\"$hE\"/>")
        sb.append("<wp:effectExtent l=\"0\" t=\"0\" r=\"0\" b=\"0\"/><wp:wrapNone/>")
        sb.append("<wp:docPr id=\"$id\" name=\"Obj$id\" descr=\"${escapeXml(descr)}\"/><wp:cNvGraphicFramePr><a:graphicFrameLocks noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>")
        sb.append("<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">")
        sb.append("<pic:pic><pic:nvPicPr><pic:cNvPr id=\"$id\" name=\"image$id.png\"/><pic:cNvPicPr/></pic:nvPicPr>")
        sb.append("<pic:blipFill><a:blip r:embed=\"$relId\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>")
        sb.append("<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$wE\" cy=\"$hE\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr>")
        sb.append("</pic:pic></a:graphicData></a:graphic></wp:anchor></w:drawing></w:r>")
    }

    // =========================================================================
    // HTML -> PDF EXPORT (MATCHES EXACT PAPER SIZE, MARGINS, TABLES & INK)
    // =========================================================================

    fun toPrintableHtml(
        spanned: Spanned,
        objects: List<FloatingObject>,
        tables: List<DocumentTable>,
        config: PageConfig,
        inkOverlayBytes: ByteArray?,
        title: String,
        renderedPageWidthDp: Float
    ): String {
        val wMm = config.paperSize.widthFor(config.isLandscape)
        val hMm = config.paperSize.heightFor(config.isLandscape)
        val cssW = wMm * 3.7795f
        val cssH = hMm * 3.7795f
        val scale = if (renderedPageWidthDp > 60f) cssW / renderedPageWidthDp else 1f
        val padH = (config.marginPreset.horizontalMm * 3.7795f).toInt()
        val padV = (config.marginPreset.verticalMm * 3.7795f).toInt()
        val bgHex = String.format("#%06X", 0xFFFFFF and config.pageColor)
        val orientCss = if (config.isLandscape) "landscape" else "portrait"

        val sb = StringBuilder()
        sb.append("<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><title>${escapeXml(title)}</title><style>")
        sb.append("@page{size:${wMm}mm ${hMm}mm;margin:0;}html,body{margin:0;padding:0;background:$bgHex;}")
        sb.append(".sheet{position:relative;width:${cssW.toInt()}px;min-height:${cssH.toInt()}px;box-sizing:border-box;padding:${padV}px ${padH}px;font-family:Calibri,Arial,sans-serif;font-size:11.5pt;line-height:1.45;color:#1F2328;}")
        sb.append("p{margin:0 0 6px 0;white-space:pre-wrap;}")
        sb.append("table{width:100%;border-collapse:collapse;margin:12px 0;}td,th{padding:6px 8px;border:1px solid #B0BEC5;text-align:left;font-size:10.5pt;}")
        sb.append(".pb{page-break-before:always;}")
        sb.append(".hf{font-size:9pt;color:#607D8B;margin-bottom:10px;}")
        sb.append("</style></head><body><div class=\"sheet\" data-orient=\"$orientCss\">")

        if (config.headerText.isNotBlank()) {
            sb.append("<div class=\"hf\" style=\"text-align:right;\">${escapeXml(config.headerText)}</div>")
        }

        for (obj in objects) {
            val bytes = obj.imageBytes ?: rasterizeVectorObjectToPng(obj)
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val rad = if (obj.type == FloatingObjType.PHOTO && obj.isCircularCrop) "border-radius:50%;" else ""
            val lPx = (obj.xDp * scale).toInt(); val tPx = (obj.yDp * scale).toInt()
            val wPx = (obj.widthDp * scale).toInt(); val hPx = (obj.heightDp * scale).toInt()
            sb.append("<img src=\"data:image/png;base64,$b64\" style=\"position:absolute;left:${lPx}px;top:${tPx}px;width:${wPx}px;height:${hPx}px;opacity:${obj.opacity};transform:rotate(${obj.rotationDeg}deg);$rad\"/>")
        }

        if (inkOverlayBytes != null && inkOverlayBytes.isNotEmpty()) {
            val b64 = Base64.encodeToString(inkOverlayBytes, Base64.NO_WRAP)
            sb.append("<img src=\"data:image/png;base64,$b64\" style=\"position:absolute;left:0;top:0;width:100%;height:100%;pointer-events:none;\"/>")
        }

        val fullText = spanned.toString()
        var ls = 0
        while (true) {
            val nl = fullText.indexOf('\n', ls)
            val le = if (nl == -1) fullText.length else nl
            val line = fullText.substring(ls, le)
            if (line.trim() == "--- PAGE BREAK ---") {
                sb.append("<div class=\"pb\"></div>")
            } else {
                val al = spanned.getSpans(ls, maxOf(ls, le), AlignmentSpan::class.java).lastOrNull()?.alignment
                val alCss = when (al) {
                    Layout.Alignment.ALIGN_CENTER -> "center"
                    Layout.Alignment.ALIGN_OPPOSITE -> "right"
                    else -> "left"
                }
                sb.append("<p style=\"text-align:$alCss;\">")
                if (ls == le) sb.append("&nbsp;")
                else {
                    var p = ls
                    while (p < le) {
                        val nx = spanned.nextSpanTransition(p, le, CharacterStyle::class.java).coerceAtMost(le)
                        val seg = escapeXml(fullText.substring(p, nx))
                        val css = StringBuilder()
                        for (sp in spanned.getSpans(p, nx, CharacterStyle::class.java)) {
                            when (sp) {
                                is StyleSpan -> {
                                    if (sp.style == Typeface.BOLD || sp.style == Typeface.BOLD_ITALIC) css.append("font-weight:bold;")
                                    if (sp.style == Typeface.ITALIC || sp.style == Typeface.BOLD_ITALIC) css.append("font-style:italic;")
                                }
                                is UnderlineSpan -> css.append("text-decoration:underline;")
                                is StrikethroughSpan -> css.append("text-decoration:line-through;")
                                is SubscriptSpan -> css.append("vertical-align:sub;font-size:smaller;")
                                is SuperscriptSpan -> css.append("vertical-align:super;font-size:smaller;")
                                is AbsoluteSizeSpan -> css.append("font-size:${sp.size}pt;")
                                is ForegroundColorSpan -> css.append(String.format("color:#%06X;", 0xFFFFFF and sp.foregroundColor))
                                is BackgroundColorSpan -> css.append(String.format("background-color:#%06X;", 0xFFFFFF and sp.backgroundColor))
                                is TypefaceSpan -> css.append("font-family:${if (sp.family == "serif") "Georgia,serif" else if (sp.family == "monospace") "monospace" else "Calibri,Arial,sans-serif"};")
                                is URLSpan -> css.append("color:#185ABD;text-decoration:underline;")
                            }
                        }
                        if (css.isNotEmpty()) sb.append("<span style=\"$css\">$seg</span>") else sb.append(seg)
                        p = nx
                    }
                }
                sb.append("</p>")
            }
            if (nl == -1) break
            ls = nl + 1
        }

        for (tbl in tables) {
            sb.append("<table>")
            tbl.rows.forEachIndexed { rIdx, row ->
                val isHdr = (rIdx == 0 && tbl.styleMode == "ACCENT")
                sb.append("<tr>")
                for (c in row) {
                    val style = if (isHdr) "background:#${tbl.headerShadingHex};color:#FFF;font-weight:bold;" else if (tbl.styleMode == "MINIMAL") "border:none;" else ""
                    sb.append("<td style=\"$style\">${escapeXml(c)}</td>")
                }
                sb.append("</tr>")
            }
            sb.append("</table>")
        }

        if (config.footerText.isNotBlank() || config.showPageNumbers) {
            val ft = listOf(config.footerText, if (config.showPageNumbers) "Page 1" else "").filter { it.isNotBlank() }.joinToString(" • ")
            sb.append("<div class=\"hf\" style=\"text-align:center;margin-top:16px;\">${escapeXml(ft)}</div>")
        }
        sb.append("</div></body></html>")
        return sb.toString()
    }

    // =========================================================================
    // SHAPE & TEXT BOX RASTERIZATION + METADATA ENCODING
    // =========================================================================

    private fun rasterizeVectorObjectToPng(obj: FloatingObject): ByteArray {
        val w = (obj.widthDp * 2f).toInt().coerceIn(48, 800)
        val h = (obj.heightDp * 2f).toInt().coerceIn(48, 800)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = obj.fillColor }
        val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; color = obj.borderColor; strokeWidth = (obj.borderWidthDp * 2f).coerceAtLeast(0f)
        }
        val pad = strokeP.strokeWidth.coerceAtLeast(2f)
        val rf = RectF(pad, pad, w - pad, h - pad)
        when (obj.type) {
            FloatingObjType.SHAPE_RECT, FloatingObjType.TEXT_BOX -> {
                if (Color.alpha(obj.fillColor) > 0) c.drawRect(rf, fillP)
                if (obj.borderWidthDp > 0f) c.drawRect(rf, strokeP)
            }
            FloatingObjType.SHAPE_ROUND_RECT, FloatingObjType.SHAPE_BADGE -> {
                if (Color.alpha(obj.fillColor) > 0) c.drawRoundRect(rf, 24f, 24f, fillP)
                if (obj.borderWidthDp > 0f) c.drawRoundRect(rf, 24f, 24f, strokeP)
            }
            FloatingObjType.SHAPE_CIRCLE -> {
                if (Color.alpha(obj.fillColor) > 0) c.drawOval(rf, fillP)
                if (obj.borderWidthDp > 0f) c.drawOval(rf, strokeP)
            }
            FloatingObjType.SHAPE_LINE -> {
                strokeP.strokeWidth = 5f; c.drawLine(pad, h / 2f, w - pad, h / 2f, strokeP)
            }
            FloatingObjType.SHAPE_ARROW -> {
                strokeP.strokeWidth = 5f
                val head = 24f.coerceAtMost(w * 0.35f)
                c.drawLine(pad, h / 2f, w - head * 0.4f, h / 2f, strokeP)
                val p = Path().apply { moveTo(w - pad, h / 2f); lineTo(w - head, h / 2f - head * 0.6f); lineTo(w - head, h / 2f + head * 0.6f); close() }
                fillP.color = obj.borderColor; c.drawPath(p, fillP)
            }
            else -> Unit
        }
        if ((obj.type == FloatingObjType.TEXT_BOX || obj.type == FloatingObjType.SHAPE_BADGE) && obj.text.isNotBlank()) {
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = obj.textColor; textSize = 24f; textAlign = Paint.Align.CENTER }
            val lines = obj.text.split("\n")
            val startY = h / 2f - (lines.size - 1) * 14f + 8f
            lines.forEachIndexed { idx, ln -> c.drawText(ln, w / 2f, startY + idx * 28f, tp) }
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 92, out)
        return out.toByteArray()
    }

    private fun encodeMetadataObject(obj: FloatingObject): String {
        val tb64 = Base64.encodeToString(obj.text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return "wc:${obj.type.name}|${obj.isCircularCrop}|${obj.rotationDeg}|${obj.fillColor}|${obj.borderColor}|${obj.borderWidthDp}|${obj.textColor}|${obj.opacity}|$tb64"
    }

    private fun decodeMetadataObject(
        raw: String, bytes: ByteArray?, x: Float, y: Float, w: Float, h: Float
    ): FloatingObject? {
        return try {
            val parts = raw.split("|")
            val type = FloatingObjType.valueOf(parts[0])
            val circ = parts[1].toBoolean()
            val rot = parts[2].toFloat()
            val fill = parts[3].toInt()
            val bCol = parts[4].toInt()
            val bw = parts[5].toFloat()
            val tc = parts[6].toInt()
            val op = parts[7].toFloat()
            val txt = if (parts.size > 8) String(Base64.decode(parts[8], Base64.NO_WRAP), Charsets.UTF_8) else ""
            FloatingObject(
                id = UUID.randomUUID().toString(),
                type = type,
                imageBytes = if (type == FloatingObjType.PHOTO) bytes else null,
                text = txt,
                xDp = x, yDp = y, widthDp = w, heightDp = h,
                rotationDeg = rot, isCircularCrop = circ,
                fillColor = fill, borderColor = bCol, borderWidthDp = bw,
                textColor = tc, opacity = op
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun appendStyled(sb: SpannableStringBuilder, text: String, sizeSp: Int? = null, bold: Boolean = false, italic: Boolean = false, color: Int? = null) {
        val s = sb.length; sb.append(text); val e = sb.length
        if (bold && italic) sb.setSpan(StyleSpan(Typeface.BOLD_ITALIC), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        else if (bold) sb.setSpan(StyleSpan(Typeface.BOLD), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        else if (italic) sb.setSpan(StyleSpan(Typeface.ITALIC), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (sizeSp != null) sb.setSpan(AbsoluteSizeSpan(sizeSp, true), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (color != null) sb.setSpan(ForegroundColorSpan(color), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun putText(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name)); zos.write(content.toByteArray(Charsets.UTF_8)); zos.closeEntry()
    }

    private fun putBytes(zos: ZipOutputStream, name: String, bytes: ByteArray) {
        zos.putNextEntry(ZipEntry(name)); zos.write(bytes); zos.closeEntry()
    }

    private fun stripPrefix(name: String?): String = name?.substringAfter(':', name) ?: ""

    private fun getAttr(parser: XmlPullParser, localName: String): String? {
        for (i in 0 until parser.attributeCount) {
            if (stripPrefix(parser.getAttributeName(i)) == localName) return parser.getAttributeValue(i)
        }
        return null
    }

    private fun escapeXml(input: String): String {
        val out = StringBuilder(input.length + 16)
        for (ch in input) {
            when (ch) {
                '&' -> out.append("&amp;"); '<' -> out.append("&lt;"); '>' -> out.append("&gt;")
                '"' -> out.append("&quot;"); '\'' -> out.append("&apos;")
                else -> if (ch.code == 0x9 || ch.code == 0xA || ch.code == 0xD || ch.code >= 0x20) out.append(ch)
            }
        }
        return out.toString()
    }

    private fun mapWordFontToAndroid(f: String?): String? {
        val low = f?.lowercase() ?: return null
        return when {
            low.contains("times") || low.contains("georgia") || low.contains("cambria") || low.contains("serif") -> "serif"
            low.contains("courier") || low.contains("consolas") || low.contains("mono") -> "monospace"
            else -> "sans-serif"
        }
    }

    private fun mapAndroidFontToWord(f: String): String = when (f.lowercase()) {
        "serif" -> "Georgia"; "monospace" -> "Consolas"; else -> "Calibri"
    }

    private fun buildContentTypesXml(hasComments: Boolean): String {
        val commentsOverride = if (hasComments) {
            "  <Override PartName=\"/word/comments.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.comments+xml\"/>\n"
        } else ""
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Default Extension="png" ContentType="image/png"/>
  <Default Extension="jpeg" ContentType="image/jpeg"/>
  <Default Extension="jpg" ContentType="image/jpeg"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
  <Override PartName="/word/header1.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.header+xml"/>
  <Override PartName="/word/footer1.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml"/>
$commentsOverride</Types>"""
    }

    private const val ROOT_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

    private const val STYLES_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri"/><w:sz w:val="24"/><w:szCs w:val="24"/></w:rPr></w:rPrDefault></w:docDefaults>
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/></w:style>
</w:styles>"""
}
