package com.wordcraft.editor.model

data class RecentDoc(
    val uriString: String,
    val displayName: String,
    val lastOpenedMillis: Long
)
