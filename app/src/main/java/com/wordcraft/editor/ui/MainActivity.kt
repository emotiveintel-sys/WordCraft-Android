package com.wordcraft.editor.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.wordcraft.editor.R
import com.wordcraft.editor.data.AppSettings
import com.wordcraft.editor.data.RecentDocsManager
import com.wordcraft.editor.databinding.ActivityMainBinding
import com.wordcraft.editor.docx.DocxEngine
import com.wordcraft.editor.model.PaperSize
import com.wordcraft.editor.model.RecentDoc
import com.wordcraft.editor.model.TemplateItem
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var recentDocsManager: RecentDocsManager
    private lateinit var appSettings: AppSettings
    private lateinit var pinnedAdapter: RecentDocsAdapter
    private lateinit var recentAdapter: RecentDocsAdapter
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
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: Exception) {
                }
            }
            openEditorUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        recentDocsManager = RecentDocsManager(this)
        appSettings = AppSettings(this)

        setupInsets()
        setupLists()
        setupBottomNav()
        setupActions()
        setupSettings()
    }

    override fun onResume() {
        super.onResume()
        refreshHomeDocs()
        refreshDraftsList()
    }

    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.mainRoot) { _, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.headerContainer.updatePadding(top = sysBars.top + dpToPx(12))
            binding.bottomNav.updatePadding(bottom = sysBars.bottom)
            insets
        }
    }

    private fun setupLists() {
        val onDocClick: (RecentDoc) -> Unit = { doc ->
            if (doc.isLocalDraft) {
                openDraftPath(doc.uriString, doc.displayName)
            } else {
                openEditorUri(Uri.parse(doc.uriString))
            }
        }
        val onPin: (RecentDoc) -> Unit = { doc ->
            recentDocsManager.togglePin(doc.uriString)
            refreshHomeDocs()
        }
        val onRemove: (RecentDoc) -> Unit = { doc ->
            recentDocsManager.remove(doc.uriString)
            refreshHomeDocs()
        }

        pinnedAdapter = RecentDocsAdapter(onDocClick, onPin, onRemove)
        recentAdapter = RecentDocsAdapter(onDocClick, onPin, onRemove)

        binding.rvPinnedDocs.layoutManager = LinearLayoutManager(this)
        binding.rvPinnedDocs.adapter = pinnedAdapter
        binding.rvRecentDocs.layoutManager = LinearLayoutManager(this)
        binding.rvRecentDocs.adapter = recentAdapter

        val templates = DocxEngine.getTemplates()
        binding.rvTemplates.layoutManager = GridLayoutManager(this, 2)
        binding.rvTemplates.adapter = TemplateAdapter(templates) { tpl: TemplateItem ->
            openNewDocument(tpl.key, tpl.defaultFileName)
        }
    }

    private fun setupBottomNav() {
        binding.bottomNav.setOnItemSelectedListener { item ->
            binding.tabHome.visibility = View.GONE
            binding.tabNew.visibility = View.GONE
            binding.tabOpen.visibility = View.GONE
            binding.tabSettings.visibility = View.GONE

            when (item.itemId) {
                R.id.nav_home -> {
                    binding.tabHome.visibility = View.VISIBLE
                    binding.tvHeaderTitle.text = getString(R.string.app_name)
                    binding.searchBarContainer.visibility = View.VISIBLE
                    binding.fabNewDoc.show()
                }
                R.id.nav_new -> {
                    binding.tabNew.visibility = View.VISIBLE
                    binding.tvHeaderTitle.text = "New Document"
                    binding.searchBarContainer.visibility = View.GONE
                    binding.fabNewDoc.hide()
                }
                R.id.nav_open -> {
                    binding.tabOpen.visibility = View.VISIBLE
                    binding.tvHeaderTitle.text = "Open & Drafts"
                    binding.searchBarContainer.visibility = View.GONE
                    binding.fabNewDoc.hide()
                    refreshDraftsList()
                }
                R.id.nav_settings -> {
                    binding.tabSettings.visibility = View.VISIBLE
                    binding.tvHeaderTitle.text = "Settings"
                    binding.searchBarContainer.visibility = View.GONE
                    binding.fabNewDoc.hide()
                }
            }
            true
        }
    }

    private fun setupActions() {
        val launchOpen = {
            openDocLauncher.launch(
                arrayOf(
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    "text/plain",
                    "*/*"
                )
            )
        }
        binding.btnQuickBlank.setOnClickListener { openNewDocument("blank", "Document.docx") }
        binding.btnHeaderNew.setOnClickListener { openNewDocument("blank", "Document.docx") }
        binding.fabNewDoc.setOnClickListener { openNewDocument("blank", "Document.docx") }
        binding.btnQuickOpen.setOnClickListener { launchOpen() }
        binding.cardBrowseDevice.setOnClickListener { launchOpen() }

        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterHomeDocs(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun setupSettings() {
        val paperValues = PaperSize.values()
        binding.spinnerDefaultPaper.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item, paperValues.map { it.displayName }
        )
        binding.spinnerDefaultPaper.setSelection(paperValues.indexOf(appSettings.defaultPaperSize).coerceAtLeast(0))
        binding.spinnerDefaultPaper.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            var ready = false
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (!ready) { ready = true; return }
                appSettings.defaultPaperSize = paperValues[pos]
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        val fontLabels = listOf("Calibri (Sans)", "Georgia / Times (Serif)", "Consolas (Mono)")
        val fontKeys = listOf("sans-serif", "serif", "monospace")
        binding.spinnerDefaultFont.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, fontLabels)
        binding.spinnerDefaultFont.setSelection(fontKeys.indexOf(appSettings.defaultFontFamily).coerceAtLeast(0))
        binding.spinnerDefaultFont.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            var ready = false
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (!ready) { ready = true; return }
                appSettings.defaultFontFamily = fontKeys[pos]
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        binding.switchAutoSave.isChecked = appSettings.autoSaveEnabled
        binding.switchAutoSave.setOnCheckedChangeListener { _, checked -> appSettings.autoSaveEnabled = checked }

        binding.switchDarkCanvas.isChecked = appSettings.darkCanvasDefault
        binding.switchDarkCanvas.setOnCheckedChangeListener { _, checked -> appSettings.darkCanvasDefault = checked }

        binding.switchShowRuler.isChecked = appSettings.showRulerDefault
        binding.switchShowRuler.setOnCheckedChangeListener { _, checked -> appSettings.showRulerDefault = checked }

        binding.switchSpellCheck.isChecked = appSettings.spellCheckEnabled
        binding.switchSpellCheck.setOnCheckedChangeListener { _, checked -> appSettings.spellCheckEnabled = checked }

        binding.btnClearRecent.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Clear Recent History")
                .setMessage("Remove all recent and pinned shortcuts from WordCraft? Files on your phone will NOT be deleted.")
                .setPositiveButton("Clear") { _, _ ->
                    recentDocsManager.clearAll()
                    refreshHomeDocs()
                    Toast.makeText(this, "Recent list cleared", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun refreshHomeDocs() {
        allDocs = recentDocsManager.getAllDocs()
        filterHomeDocs(binding.etSearch.text?.toString().orEmpty())
    }

    private fun filterHomeDocs(query: String) {
        val matching = if (query.isBlank()) allDocs else allDocs.filter { it.displayName.contains(query, true) }
        val pinned = matching.filter { it.isPinned }
        val recent = matching.filterNot { it.isPinned }

        pinnedAdapter.submitList(pinned)
        binding.tvPinnedHeader.visibility = if (pinned.isEmpty()) View.GONE else View.VISIBLE
        binding.rvPinnedDocs.visibility = if (pinned.isEmpty()) View.GONE else View.VISIBLE

        recentAdapter.submitList(recent)
        binding.rvRecentDocs.visibility = if (recent.isEmpty()) View.GONE else View.VISIBLE
        binding.emptyHomeState.visibility = if (matching.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun refreshDraftsList() {
        binding.draftsContainer.removeAllViews()
        val draftsDir = File(filesDir, "drafts")
        val files = draftsDir.listFiles { f -> f.extension.equals("docx", true) }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

        binding.tvNoDrafts.visibility = if (files.isEmpty()) View.VISIBLE else View.GONE
        val sdf = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
        for (file in files) {
            val row = TextView(this).apply {
                text = "📄 ${file.name}   •   ${sdf.format(Date(file.lastModified()))}"
                textSize = 13f
                setPadding(dpToPx(14), dpToPx(12), dpToPx(14), dpToPx(12))
                setBackgroundResource(R.drawable.bg_chip_outline)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dpToPx(6) }
                setOnClickListener { openDraftPath(file.absolutePath, file.name) }
            }
            binding.draftsContainer.addView(row)
        }
    }

    private fun openEditorUri(uri: Uri) {
        startActivity(Intent(this, EditorActivity::class.java).apply {
            putExtra(EditorActivity.EXTRA_URI, uri.toString())
        })
    }

    private fun openDraftPath(path: String, displayName: String) {
        startActivity(Intent(this, EditorActivity::class.java).apply {
            putExtra(EditorActivity.EXTRA_DRAFT_PATH, path)
            putExtra(EditorActivity.EXTRA_DOC_NAME, displayName)
        })
    }

    private fun openNewDocument(templateKey: String, fileName: String) {
        startActivity(Intent(this, EditorActivity::class.java).apply {
            putExtra(EditorActivity.EXTRA_TEMPLATE, templateKey)
            putExtra(EditorActivity.EXTRA_DOC_NAME, fileName)
        })
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()
}
