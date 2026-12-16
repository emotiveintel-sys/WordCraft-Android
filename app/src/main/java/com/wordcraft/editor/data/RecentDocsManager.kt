package com.wordcraft.editor.data

import android.content.Context
import com.wordcraft.editor.model.RecentDoc
import org.json.JSONArray
import org.json.JSONObject

class RecentDocsManager(context: Context) {

    private val prefs = context.getSharedPreferences("wordcraft_recent_docs", Context.MODE_PRIVATE)
    private val keyDocs = "recent_docs_json"

    fun getRecentDocs(): List<RecentDoc> {
        val raw = prefs.getString(keyDocs, null) ?: return emptyList()
        val result = mutableListOf<RecentDoc>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                result.add(
                    RecentDoc(
                        uriString = obj.getString("uri"),
                        displayName = obj.getString("name"),
                        lastOpenedMillis = obj.getLong("time")
                    )
                )
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return result.sortedByDescending { it.lastOpenedMillis }
    }

    fun addOrUpdate(uriString: String, displayName: String) {
        val current = getRecentDocs().toMutableList()
        current.removeAll { it.uriString == uriString }
        current.add(0, RecentDoc(uriString, displayName, System.currentTimeMillis()))
        val trimmed = current.take(25)
        saveList(trimmed)
    }

    fun remove(uriString: String) {
        val current = getRecentDocs().filterNot { it.uriString == uriString }
        saveList(current)
    }

    private fun saveList(list: List<RecentDoc>) {
        val arr = JSONArray()
        for (doc in list) {
            val obj = JSONObject()
            obj.put("uri", doc.uriString)
            obj.put("name", doc.displayName)
            obj.put("time", doc.lastOpenedMillis)
            arr.put(obj)
        }
        prefs.edit().putString(keyDocs, arr.toString()).apply()
    }
}
