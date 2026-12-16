package com.wordcraft.editor.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import com.wordcraft.editor.data.RecentDocsManager
import com.wordcraft.editor.databinding.ActivityMainBinding
import com.wordcraft.editor.model.RecentDoc

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var recentDocsManager: RecentDocsManager
    private lateinit var adapter: RecentDocsAdapter
    private var allDocs: List<RecentDoc> = emptyList()

    private val openDocLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                }
            }
            openEditorWithUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.mainRoot) { _, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.headerContainer.updatePadding(top = sysBars.top + dpToPx(12))
            insets
        }

        recentDocsManager = RecentDocsManager(this)
        adapter = RecentDocsAdapter(
            onClick = { doc -> openEditorWithUri(Uri.parse(doc.uriString)) },
            onDelete = { doc ->
                recentDocsManager.remove(doc.uriString)
                refreshRecentDocs()
            }
        )

        binding.rvRecentDocs.layoutManager = LinearLayoutManager(this)
        binding.rvRecentDocs.adapter = adapter

        binding.btnOpenFile.setOnClickListener {
            openDocLauncher.launch(
                arrayOf(
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    "text/plain",
                    "*/*"
                )
            )
        }

        binding.fabNewDoc.setOnClickListener { openNewDocument("blank", "Document.docx") }
        binding.cardTplBlank.setOnClickListener { openNewDocument("blank", "Document.docx") }
        binding.cardTplResume.setOnClickListener { openNewDocument("resume", "Resume.docx") }
        binding.cardTplLetter.setOnClickListener { openNewDocument("letter", "Formal_Letter.docx") }
        binding.cardTplNotes.setOnClickListener { openNewDocument("notes", "Study_Notes.docx") }

        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterDocs(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    override fun onResume() {
        super.onResume()
        refreshRecentDocs()
    }

    private fun refreshRecentDocs() {
        allDocs = recentDocsManager.getRecentDocs()
        filterDocs(binding.etSearch.text?.toString().orEmpty())
    }

    private fun filterDocs(query: String) {
        val filtered = if (query.isBlank()) {
            allDocs
        } else {
            allDocs.filter { it.displayName.contains(query, ignoreCase = true) }
        }
        adapter.submitList(filtered)
        binding.emptyState.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        binding.rvRecentDocs.visibility = if (filtered.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun openEditorWithUri(uri: Uri) {
        val intent = Intent(this, EditorActivity::class.java).apply {
            putExtra(EditorActivity.EXTRA_URI, uri.toString())
        }
        startActivity(intent)
    }

    private fun openNewDocument(templateKey: String, defaultName: String) {
        val intent = Intent(this, EditorActivity::class.java).apply {
            putExtra(EditorActivity.EXTRA_TEMPLATE, templateKey)
            putExtra(EditorActivity.EXTRA_DOC_NAME, defaultName)
        }
        startActivity(intent)
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()
}
