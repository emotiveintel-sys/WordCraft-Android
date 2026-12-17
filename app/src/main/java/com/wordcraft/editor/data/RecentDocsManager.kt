package com.wordcraft.editor.data

import android.content.Context
import com.wordcraft.editor.model.RecentDoc
import org.json.JSONArray
import org.json.JSONObject

class RecentDocsManager(context: Context) {

    private val prefs = context.getSharedPreferences("wordcraft_recent_v2", Context.MODE_PRIVATE)
    private val keyDocs = "docs_json_v2"

    fun getAllDocs(): List<RecentDoc> {
        val raw = prefs.getString(keyDocs, null) ?: return emptyList()
        val list = mutableListOf<RecentDoc>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    RecentDoc(
                        uriString = obj.getString("uri"),
                        displayName = obj.getString("name"),
                        lastOpenedMillis = obj.getLong("time"),
                        isPinned = obj.optBoolean("pinned", false),
                        isLocalDraft = obj.optBoolean("draft", false)
                    )
                )
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return list.sortedWith(
            compareByDescending<RecentDoc> { it.isPinned }
                .thenByDescending { it.lastOpenedMillis }
        )
    }

    fun addOrUpdate(uriString: String, displayName: String, isLocalDraft: Boolean = false) {
        val existing = getAllDocs().toMutableList()
        val prev = existing.find { it.uriString == uriString }
        existing.removeAll { it.uriString == uriString }
        existing.add(
            0,
            RecentDoc(
                uriString = uriString,
                displayName = displayName,
                lastOpenedMillis = System.currentTimeMillis(),
                isPinned = prev?.isPinned ?: false,
                isLocalDraft = isLocalDraft
            )
        )
        saveList(existing.take(40))
    }

    fun togglePin(uriString: String) {
        val updated = getAllDocs().map { doc ->
            if (doc.uriString == uriString) doc.copy(isPinned = !doc.isPinned) else doc
        }
        saveList(updated)
    }

    fun remove(uriString: String) {
        saveList(getAllDocs().filterNot { it.uriString == uriString })
    }

    fun clearAll() {
        prefs.edit().remove(keyDocs).apply()
    }

    private fun saveList(list: List<RecentDoc>) {
        val arr = JSONArray()
        for (doc in list) {
            val obj = JSONObject()
            obj.put("uri", doc.uriString)
            obj.put("name", doc.displayName)
            obj.put("time", doc.lastOpenedMillis)
            obj.put("pinned", doc.isPinned)
            obj.put("draft", doc.isLocalDraft)
            arr.put(obj)
        }
        prefs.edit().putString(keyDocs, arr.toString()).apply()
    }
}
