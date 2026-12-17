package com.wordcraft.editor.model

import android.graphics.Color

enum class PaperSize(
    val displayName: String,
    val widthMm: Float,
    val heightMm: Float,
    val widthTwips: Int,
    val heightTwips: Int
) {
    A4("A4 (210 × 297 mm)", 210f, 297f, 11906, 16838),
    LETTER("Letter (8.5 × 11 in)", 215.9f, 279.4f, 12240, 15840),
    LEGAL("Legal (8.5 × 14 in)", 215.9f, 355.6f, 12240, 20160),
    A5("A5 (148 × 210 mm)", 148f, 210f, 8391, 11906),
    A3("A3 (297 × 420 mm)", 297f, 420f, 16838, 23811);

    fun widthFor(isLandscape: Boolean): Float = if (isLandscape) heightMm else widthMm
    fun heightFor(isLandscape: Boolean): Float = if (isLandscape) widthMm else heightMm
    fun twipsWFor(isLandscape: Boolean): Int = if (isLandscape) heightTwips else widthTwips
    fun twipsHFor(isLandscape: Boolean): Int = if (isLandscape) widthTwips else heightTwips
}

enum class MarginPreset(
    val displayName: String,
    val horizontalMm: Float,
    val verticalMm: Float,
    val twipsH: Int,
    val twipsV: Int
) {
    NORMAL("Normal (20 mm)", 20f, 22f, 1134, 1247),
    NARROW("Narrow (12.7 mm)", 12.7f, 12.7f, 720, 720),
    MODERATE("Moderate (19 × 25 mm)", 19.1f, 25.4f, 1080, 1440),
    WIDE("Wide (30 mm)", 30f, 25.4f, 1701, 1440)
}

data class PageConfig(
    var paperSize: PaperSize = PaperSize.A4,
    var isLandscape: Boolean = false,
    var marginPreset: MarginPreset = MarginPreset.NORMAL,
    var pageColor: Int = Color.WHITE,
    var headerText: String = "",
    var footerText: String = "",
    var showPageNumbers: Boolean = false,
    var showPageBreaks: Boolean = true,
    var showRuler: Boolean = true
)

data class RecentDoc(
    val uriString: String,
    val displayName: String,
    val lastOpenedMillis: Long,
    val isPinned: Boolean = false,
    val isLocalDraft: Boolean = false
)

enum class FloatingObjType {
    PHOTO,
    SHAPE_RECT,
    SHAPE_ROUND_RECT,
    SHAPE_CIRCLE,
    SHAPE_ARROW,
    SHAPE_LINE,
    SHAPE_BADGE,
    TEXT_BOX
}

data class FloatingObject(
    val id: String,
    val type: FloatingObjType,
    var imageBytes: ByteArray? = null,
    var text: String = "",
    var xDp: Float,
    var yDp: Float,
    var widthDp: Float,
    var heightDp: Float,
    var rotationDeg: Float = 0f,
    var isCircularCrop: Boolean = false,
    var fillColor: Int = Color.TRANSPARENT,
    var borderColor: Int = Color.parseColor("#185ABD"),
    var borderWidthDp: Float = 0f,
    var textColor: Int = Color.parseColor("#1F2328"),
    var opacity: Float = 1.0f
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FloatingObject) return false
        return id == other.id
    }

    override fun hashCode(): Int = id.hashCode()
}

data class DocumentTable(
    val id: String,
    var rows: MutableList<MutableList<String>>,
    var headerShadingHex: String = "185ABD",
    var styleMode: String = "ACCENT" // ACCENT, GRID, MINIMAL
)

data class DocumentComment(
    val id: String,
    val author: String = "Me",
    val text: String,
    val snippet: String = "",
    val timestampMillis: Long = System.currentTimeMillis(),
    var resolved: Boolean = false
)

data class EditLogEntry(
    val timeText: String,
    val description: String
)

data class TemplateItem(
    val key: String,
    val title: String,
    val subtitle: String,
    val defaultFileName: String,
    val accentHex: String,
    val badge: String = "A4",
    val isBlank: Boolean = false
)
