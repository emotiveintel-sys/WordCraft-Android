package com.wordcraft.editor.model

data class DocumentPhoto(
    val id: String,
    val imageBytes: ByteArray,
    val mimeType: String = "image/png",
    var xDp: Float,
    var yDp: Float,
    var widthDp: Float,
    var heightDp: Float,
    var isCircular: Boolean = false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DocumentPhoto) return false
        return id == other.id
    }

    override fun hashCode(): Int = id.hashCode()
}
