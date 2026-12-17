package com.wordcraft.editor.editor

import android.graphics.Color
import android.graphics.Typeface
import android.text.Editable
import android.text.Layout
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
import android.widget.EditText
import java.util.Locale

object RichTextHelper {

    data class ActiveFormatting(
        var isBold: Boolean = false,
        var isItalic: Boolean = false,
        var isUnderline: Boolean = false,
        var isStrike: Boolean = false,
        var isSubscript: Boolean = false,
        var isSuperscript: Boolean = false,
        var fontSizeSp: Int = 14,
        var textColor: Int? = null,
        var highlightColor: Int? = null,
        var fontFamily: String? = null,
        var alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL
    )

    fun inspectAtCursor(editText: EditText): ActiveFormatting {
        val text = editText.text ?: return ActiveFormatting()
        val (start, end) = selectionRange(editText)
        val fmt = ActiveFormatting()

        val probeStart = if (start == end) (start - 1).coerceAtLeast(0) else start
        val probeEnd = if (start == end) start.coerceAtMost(text.length) else end

        if (probeEnd > probeStart) {
            val spans = text.getSpans(probeStart, probeEnd, CharacterStyle::class.java)
            for (span in spans) {
                val s = text.getSpanStart(span)
                val e = text.getSpanEnd(span)
                if (e <= probeStart || s >= probeEnd) continue
                when (span) {
                    is StyleSpan -> {
                        if (span.style == Typeface.BOLD || span.style == Typeface.BOLD_ITALIC) fmt.isBold = true
                        if (span.style == Typeface.ITALIC || span.style == Typeface.BOLD_ITALIC) fmt.isItalic = true
                    }
                    is UnderlineSpan -> fmt.isUnderline = true
                    is StrikethroughSpan -> fmt.isStrike = true
                    is SubscriptSpan -> fmt.isSubscript = true
                    is SuperscriptSpan -> fmt.isSuperscript = true
                    is AbsoluteSizeSpan -> fmt.fontSizeSp = span.size
                    is ForegroundColorSpan -> fmt.textColor = span.foregroundColor
                    is BackgroundColorSpan -> fmt.highlightColor = span.backgroundColor
                    is TypefaceSpan -> fmt.fontFamily = span.family
                }
            }
        }

        val paraBounds = getParagraphBounds(text, start, end)
        val alignSpans = text.getSpans(paraBounds.first, paraBounds.second, AlignmentSpan::class.java)
        alignSpans.lastOrNull()?.let { fmt.alignment = it.alignment }
        return fmt
    }

    fun applyTypingStyle(editable: Editable, start: Int, end: Int, fmt: ActiveFormatting) {
        if (end <= start) return
        if (fmt.isBold) editable.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (fmt.isItalic) editable.setSpan(StyleSpan(Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (fmt.isUnderline) editable.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (fmt.isStrike) editable.setSpan(StrikethroughSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (fmt.isSubscript) editable.setSpan(SubscriptSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (fmt.isSuperscript) editable.setSpan(SuperscriptSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (fmt.fontSizeSp != 14) {
            editable.setSpan(AbsoluteSizeSpan(fmt.fontSizeSp, true), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        fmt.textColor?.let {
            editable.setSpan(ForegroundColorSpan(it), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        fmt.highlightColor?.let {
            editable.setSpan(BackgroundColorSpan(it), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        fmt.fontFamily?.let {
            editable.setSpan(TypefaceSpan(it), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    fun toggleBold(editText: EditText, fmt: ActiveFormatting) {
        val (start, end) = selectionRange(editText)
        val enable = !fmt.isBold
        fmt.isBold = enable
        if (end > start) {
            val ed = editText.text
            removeStyleBit(ed, start, end, Typeface.BOLD)
            if (enable) ed.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    fun toggleItalic(editText: EditText, fmt: ActiveFormatting) {
        val (start, end) = selectionRange(editText)
        val enable = !fmt.isItalic
        fmt.isItalic = enable
        if (end > start) {
            val ed = editText.text
            removeStyleBit(ed, start, end, Typeface.ITALIC)
            if (enable) ed.setSpan(StyleSpan(Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    fun toggleUnderline(editText: EditText, fmt: ActiveFormatting) {
        val (start, end) = selectionRange(editText)
        val enable = !fmt.isUnderline
        fmt.isUnderline = enable
        if (end > start) {
            val ed = editText.text
            splitAndRemove(ed, start, end, UnderlineSpan::class.java) { UnderlineSpan() }
            if (enable) ed.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    fun toggleStrike(editText: EditText, fmt: ActiveFormatting) {
        val (start, end) = selectionRange(editText)
        val enable = !fmt.isStrike
        fmt.isStrike = enable
        if (end > start) {
            val ed = editText.text
            splitAndRemove(ed, start, end, StrikethroughSpan::class.java) { StrikethroughSpan() }
            if (enable) ed.setSpan(StrikethroughSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    fun toggleSubscript(editText: EditText, fmt: ActiveFormatting) {
        val (start, end) = selectionRange(editText)
        val enable = !fmt.isSubscript
        fmt.isSubscript = enable
        if (enable) fmt.isSuperscript = false
        if (end > start) {
            val ed = editText.text
            splitAndRemove(ed, start, end, SubscriptSpan::class.java) { SubscriptSpan() }
            splitAndRemove(ed, start, end, SuperscriptSpan::class.java) { SuperscriptSpan() }
            if (enable) ed.setSpan(SubscriptSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    fun toggleSuperscript(editText: EditText, fmt: ActiveFormatting) {
        val (start, end) = selectionRange(editText)
        val enable = !fmt.isSuperscript
        fmt.isSuperscript = enable
        if (enable) fmt.isSubscript = false
        if (end > start) {
            val ed = editText.text
            splitAndRemove(ed, start, end, SubscriptSpan::class.java) { SubscriptSpan() }
            splitAndRemove(ed, start, end, SuperscriptSpan::class.java) { SuperscriptSpan() }
            if (enable) ed.setSpan(SuperscriptSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    fun applyFontSize(editText: EditText, sizeSp: Int, fmt: ActiveFormatting) {
        val clamped = sizeSp.coerceIn(8, 72)
        fmt.fontSizeSp = clamped
        val (start, end) = selectionRange(editText)
        if (end > start) {
            val ed = editText.text
            splitAndRemove(ed, start, end, AbsoluteSizeSpan::class.java) { AbsoluteSizeSpan(it.size, it.dip) }
            ed.setSpan(AbsoluteSizeSpan(clamped, true), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    fun applyFontFamily(editText: EditText, family: String, fmt: ActiveFormatting) {
        fmt.fontFamily = family
        val (start, end) = selectionRange(editText)
        if (end > start) {
            val ed = editText.text
            splitAndRemove(ed, start, end, TypefaceSpan::class.java) { TypefaceSpan(it.family ?: "sans-serif") }
            ed.setSpan(TypefaceSpan(family), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    fun applyTextColor(editText: EditText, color: Int?, fmt: ActiveFormatting) {
        fmt.textColor = color
        val (start, end) = selectionRange(editText)
        if (end > start) {
            val ed = editText.text
            splitAndRemove(ed, start, end, ForegroundColorSpan::class.java) { ForegroundColorSpan(it.foregroundColor) }
            if (color != null) ed.setSpan(ForegroundColorSpan(color), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    fun applyHighlightColor(editText: EditText, color: Int?, fmt: ActiveFormatting) {
        fmt.highlightColor = color
        val (start, end) = selectionRange(editText)
        if (end > start) {
            val ed = editText.text
            splitAndRemove(ed, start, end, BackgroundColorSpan::class.java) { BackgroundColorSpan(it.backgroundColor) }
            if (color != null) ed.setSpan(BackgroundColorSpan(color), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    fun applyAlignment(editText: EditText, alignment: Layout.Alignment, fmt: ActiveFormatting) {
        fmt.alignment = alignment
        val ed = editText.text ?: return
        if (ed.isEmpty()) return
        val (selStart, selEnd) = selectionRange(editText)
        val (paraStart, paraEnd) = getParagraphBounds(ed, selStart, selEnd)

        val existing = ed.getSpans(paraStart, paraEnd, AlignmentSpan::class.java)
        for (span in existing) {
            val s = ed.getSpanStart(span)
            val e = ed.getSpanEnd(span)
            val oldAlign = span.alignment
            ed.removeSpan(span)
            if (s < paraStart) ed.setSpan(AlignmentSpan.Standard(oldAlign), s, paraStart, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
            if (e > paraEnd) ed.setSpan(AlignmentSpan.Standard(oldAlign), paraEnd, e, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
        }
        if (paraEnd > paraStart) {
            ed.setSpan(AlignmentSpan.Standard(alignment), paraStart, paraEnd, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
        }
    }

    fun applyHyperlink(editText: EditText, displayText: String, url: String) {
        val ed = editText.text ?: return
        val (start, end) = selectionRange(editText)
        val safeUrl = if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("mailto:")) url else "https://$url"
        val label = if (displayText.isBlank()) safeUrl else displayText
        ed.replace(start, end, label)
        val spanEnd = (start + label.length).coerceAtMost(ed.length)
        ed.setSpan(URLSpan(safeUrl), start, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        ed.setSpan(ForegroundColorSpan(Color.parseColor("#185ABD")), start, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        ed.setSpan(UnderlineSpan(), start, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    fun applyChangeCase(editText: EditText, mode: String): Boolean {
        val ed = editText.text ?: return false
        val (start, end) = selectionRange(editText)
        if (end <= start) return false
        val orig = ed.substring(start, end)
        val converted = when (mode) {
            "UPPERCASE" -> orig.uppercase(Locale.getDefault())
            "lowercase" -> orig.lowercase(Locale.getDefault())
            "Capitalize Each Word" -> orig.split(" ").joinToString(" ") { w ->
                if (w.isEmpty()) w else w.replaceFirstChar { it.titlecase(Locale.getDefault()) }
            }
            "Sentence case" -> {
                val lower = orig.lowercase(Locale.getDefault())
                val chars = lower.toCharArray()
                var capNext = true
                for (i in chars.indices) {
                    if (capNext && chars[i].isLetter()) {
                        chars[i] = chars[i].uppercaseChar()
                        capNext = false
                    } else if (chars[i] == '.' || chars[i] == '!' || chars[i] == '?' || chars[i] == '\n') {
                        capNext = true
                    }
                }
                String(chars)
            }
            "tOGGLE cASE" -> orig.map { ch ->
                when {
                    ch.isUpperCase() -> ch.lowercaseChar()
                    ch.isLowerCase() -> ch.uppercaseChar()
                    else -> ch
                }
            }.joinToString("")
            else -> orig
        }
        ed.replace(start, end, converted)
        editText.setSelection(start, (start + converted.length).coerceAtMost(ed.length))
        return true
    }

    fun applyQuickStyle(editText: EditText, styleName: String, fmt: ActiveFormatting) {
        val ed = editText.text ?: return
        var (start, end) = selectionRange(editText)
        if (start == end && ed.isNotEmpty()) {
            val bounds = getParagraphBounds(ed, start, end)
            start = bounds.first
            end = if (bounds.second > bounds.first && ed[bounds.second - 1] == '\n') bounds.second - 1 else bounds.second
        }

        val sizeSp: Int
        val bold: Boolean
        val italic: Boolean
        val color: Int?
        when (styleName) {
            "Title" -> { sizeSp = 24; bold = true; italic = false; color = Color.parseColor("#103F91") }
            "Subtitle" -> { sizeSp = 15; bold = false; italic = true; color = Color.parseColor("#5F6368") }
            "Heading 1" -> { sizeSp = 20; bold = true; italic = false; color = Color.parseColor("#185ABD") }
            "Heading 2" -> { sizeSp = 17; bold = true; italic = false; color = Color.parseColor("#2B579A") }
            "Heading 3" -> { sizeSp = 15; bold = true; italic = false; color = Color.parseColor("#1F2328") }
            "Quote" -> { sizeSp = 14; bold = false; italic = true; color = Color.parseColor("#5F6368") }
            "Intense Quote" -> { sizeSp = 14; bold = false; italic = true; color = Color.parseColor("#185ABD") }
            "No Spacing" -> { sizeSp = 13; bold = false; italic = false; color = null }
            else -> { sizeSp = 14; bold = false; italic = false; color = null }
        }

        fmt.fontSizeSp = sizeSp
        fmt.isBold = bold
        fmt.isItalic = italic
        fmt.textColor = color

        if (end > start) {
            removeStyleBit(ed, start, end, Typeface.BOLD)
            removeStyleBit(ed, start, end, Typeface.ITALIC)
            splitAndRemove(ed, start, end, AbsoluteSizeSpan::class.java) { AbsoluteSizeSpan(it.size, it.dip) }
            splitAndRemove(ed, start, end, ForegroundColorSpan::class.java) { ForegroundColorSpan(it.foregroundColor) }

            if (bold) ed.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (italic) ed.setSpan(StyleSpan(Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            ed.setSpan(AbsoluteSizeSpan(sizeSp, true), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (color != null) ed.setSpan(ForegroundColorSpan(color), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    fun toggleBulletList(editText: EditText) {
        transformSelectedLines(editText) { _, line ->
            val trimmed = line.trimStart()
            when {
                trimmed.startsWith("• ") -> line.replaceFirst("• ", "")
                trimmed.matches(Regex("^\\d+\\.\\s.*")) -> line.replaceFirst(Regex("\\d+\\.\\s"), "• ")
                else -> "• $line"
            }
        }
    }

    fun toggleNumberedList(editText: EditText) {
        transformSelectedLines(editText) { idx, line ->
            val trimmed = line.trimStart()
            when {
                trimmed.matches(Regex("^\\d+\\.\\s.*")) -> line.replaceFirst(Regex("\\d+\\.\\s"), "")
                trimmed.startsWith("• ") -> line.replaceFirst("• ", "${idx + 1}. ")
                else -> "${idx + 1}. $line"
            }
        }
    }

    fun increaseIndent(editText: EditText) {
        transformSelectedLines(editText) { _, line -> "    $line" }
    }

    fun decreaseIndent(editText: EditText) {
        transformSelectedLines(editText) { _, line ->
            when {
                line.startsWith("    ") -> line.substring(4)
                line.startsWith("\t") -> line.substring(1)
                else -> line.trimStart()
            }
        }
    }

    fun clearFormatting(editText: EditText, fmt: ActiveFormatting) {
        val (start, end) = selectionRange(editText)
        fmt.isBold = false; fmt.isItalic = false; fmt.isUnderline = false; fmt.isStrike = false
        fmt.isSubscript = false; fmt.isSuperscript = false
        fmt.fontSizeSp = 14; fmt.textColor = null; fmt.highlightColor = null; fmt.fontFamily = null

        if (end > start) {
            val ed = editText.text
            removeStyleBit(ed, start, end, Typeface.BOLD)
            removeStyleBit(ed, start, end, Typeface.ITALIC)
            splitAndRemove(ed, start, end, UnderlineSpan::class.java) { UnderlineSpan() }
            splitAndRemove(ed, start, end, StrikethroughSpan::class.java) { StrikethroughSpan() }
            splitAndRemove(ed, start, end, SubscriptSpan::class.java) { SubscriptSpan() }
            splitAndRemove(ed, start, end, SuperscriptSpan::class.java) { SuperscriptSpan() }
            splitAndRemove(ed, start, end, AbsoluteSizeSpan::class.java) { AbsoluteSizeSpan(it.size, it.dip) }
            splitAndRemove(ed, start, end, ForegroundColorSpan::class.java) { ForegroundColorSpan(it.foregroundColor) }
            splitAndRemove(ed, start, end, BackgroundColorSpan::class.java) { BackgroundColorSpan(it.backgroundColor) }
            splitAndRemove(ed, start, end, TypefaceSpan::class.java) { TypefaceSpan(it.family ?: "sans-serif") }
            splitAndRemove(ed, start, end, URLSpan::class.java) { URLSpan(it.url) }
        }
    }

    private fun transformSelectedLines(editText: EditText, transform: (Int, String) -> String) {
        val ed = editText.text ?: return
        val (selStart, selEnd) = selectionRange(editText)
        val (paraStart, rawParaEnd) = getParagraphBounds(ed, selStart, selEnd)
        val hasTrailingNewline = rawParaEnd > paraStart && ed[rawParaEnd - 1] == '\n'
        val contentEnd = if (hasTrailingNewline) rawParaEnd - 1 else rawParaEnd

        val block = ed.substring(paraStart, contentEnd)
        val updated = block.split("\n").mapIndexed { i, line -> transform(i, line) }.joinToString("\n")
        ed.replace(paraStart, contentEnd, updated)
        editText.setSelection((paraStart + updated.length).coerceAtMost(ed.length))
    }

    private fun removeStyleBit(editable: Editable, start: Int, end: Int, styleBit: Int) {
        val spans = editable.getSpans(start, end, StyleSpan::class.java)
        for (span in spans) {
            val s = editable.getSpanStart(span)
            val e = editable.getSpanEnd(span)
            val st = span.style
            if (st != styleBit && st != Typeface.BOLD_ITALIC) continue
            editable.removeSpan(span)
            if (s < start) editable.setSpan(StyleSpan(st), s, start, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (e > end) editable.setSpan(StyleSpan(st), end, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (st == Typeface.BOLD_ITALIC) {
                val other = if (styleBit == Typeface.BOLD) Typeface.ITALIC else Typeface.BOLD
                val midS = maxOf(s, start)
                val midE = minOf(e, end)
                if (midE > midS) editable.setSpan(StyleSpan(other), midS, midE, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }

    private fun <T : Any> splitAndRemove(
        editable: Editable,
        start: Int,
        end: Int,
        clazz: Class<T>,
        clone: (T) -> T
    ) {
        val spans = editable.getSpans(start, end, clazz)
        for (span in spans) {
            val s = editable.getSpanStart(span)
            val e = editable.getSpanEnd(span)
            editable.removeSpan(span)
            if (s < start) editable.setSpan(clone(span), s, start, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (e > end) editable.setSpan(clone(span), end, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    fun selectionRange(editText: EditText): Pair<Int, Int> {
        val a = editText.selectionStart.coerceAtLeast(0)
        val b = editText.selectionEnd.coerceAtLeast(0)
        return minOf(a, b) to maxOf(a, b)
    }

    fun getParagraphBounds(text: CharSequence, start: Int, end: Int): Pair<Int, Int> {
        if (text.isEmpty()) return 0 to 0
        val safeStart = start.coerceIn(0, text.length)
        val safeEnd = end.coerceIn(safeStart, text.length)
        val paraStart = if (safeStart == 0) 0 else {
            val prevNl = text.lastIndexOf('\n', safeStart - 1)
            if (prevNl == -1) 0 else prevNl + 1
        }
        val nextNl = text.indexOf('\n', safeEnd)
        val paraEnd = if (nextNl == -1) text.length else nextNl + 1
        return paraStart to paraEnd
    }
}
