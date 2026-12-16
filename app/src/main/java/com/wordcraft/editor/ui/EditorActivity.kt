package com.wordcraft.editor.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.print.PrintAttributes
import android.print.PrintManager
import android.provider.OpenableColumns
import android.text.Editable
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.wordcraft.editor.R
import com.wordcraft.editor.data.RecentDocsManager
import com.wordcraft.editor.databinding.ActivityEditorBinding
import com.wordcraft.editor.docx.DocxEngine
import com.wordcraft.editor.editor.FloatingPhotoView
import com.wordcraft.editor.editor.ImageUtils
import com.wordcraft.editor.editor.RichTextHelper
import com.wordcraft.editor.editor.UndoRedoManager
import com.wordcraft.editor.model.DocumentPhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class EditorActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_URI = "extra_uri"
        const val EXTRA_TEMPLATE = "extra_template"
        const val EXTRA_DOC_NAME = "extra_doc_name"
    }

    private lateinit var binding: ActivityEditorBinding
    private lateinit var recentDocsManager: RecentDocsManager
    private val undoRedoManager = UndoRedoManager()
    private val activeFormat = RichTextHelper.ActiveFormatting()

    private val photoViews = mutableListOf<FloatingPhotoView>()
    private var selectedPhotoView: FloatingPhotoView? = null

    private var currentUri: Uri? = null
    private var currentDocName: String = "Document.docx"
    private var isInternalChange = false
    private var hasUnsavedChanges = false
    private var isReadOnlyMode = false
    private var isPrintLayout = true
    private var isDarkCanvas = false
    private var isDrawerExpanded = false
    private var printWebView: WebView? = null

    private var findMatches: List<Int> = emptyList()
    private var currentMatchIndex: Int = -1

    private val fontLabels = listOf("Calibri (Sans)", "Georgia (Serif)", "Consolas (Mono)")
    private val fontFamilies = listOf("sans-serif", "serif", "monospace")

    private val textPalette = listOf(
        null to "#1F2328",
        Color.parseColor("#185ABD") to "#185ABD",
        Color.parseColor("#D93025") to "#D93025",
        Color.parseColor("#E37400") to "#E37400",
        Color.parseColor("#1E8E3E") to "#1E8E3E",
        Color.parseColor("#00796B") to "#00796B",
        Color.parseColor("#7B1FA2") to "#7B1FA2",
        Color.parseColor("#5F6368") to "#5F6368"
    )

    private val highlightPalette = listOf(
        null to "#FFFFFF",
        Color.parseColor("#FFF59D") to "#FFF59D",
        Color.parseColor("#B9F6CA") to "#B9F6CA",
        Color.parseColor("#84FFFF") to "#84FFFF",
        Color.parseColor("#F8BBD0") to "#F8BBD0",
        Color.parseColor("#FFE082") to "#FFE082",
        Color.parseColor("#E0E0E0") to "#E0E0E0"
    )

    private val pickPhotoLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            insertPhotoFromUri(uri)
        }
    }

    private val saveAsDocxLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        )
    ) { uri: Uri? ->
        if (uri != null) {
            currentUri = uri
            currentDocName = queryDisplayName(uri) ?: currentDocName
            binding.tvDocTitle.text = currentDocName
            saveToUri(uri)
        }
    }

    private val exportTxtLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri: Uri? ->
        if (uri != null) {
            exportPlainText(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)

        recentDocsManager = RecentDocsManager(this)

        setupInsets()
        setupTopBar()
        setupEditorListener()
        setupPhotoActionBar()
        setupQuickRibbon()
        setupFormattingDrawer()
        setupFindReplace()
        setupBackNavigation()

        loadInitialDocument()
    }

    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.editorRoot) { view, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            binding.topToolbar.updatePadding(top = sysBars.top)
            binding.topToolbar.layoutParams.height = dpToPx(56) + sysBars.top
            binding.topToolbar.requestLayout()
            view.updatePadding(bottom = maxOf(sysBars.bottom, ime.bottom))
            insets
        }
    }

    private fun setupTopBar() {
        binding.btnBack.setOnClickListener { handleExit() }

        binding.titleContainer.setOnClickListener { showRenameDialog() }

        binding.btnUndo.setOnClickListener {
            val snap = undoRedoManager.undo() ?: return@setOnClickListener
            applySnapshot(snap)
        }

        binding.btnRedo.setOnClickListener {
            val snap = undoRedoManager.redo() ?: return@setOnClickListener
            applySnapshot(snap)
        }

        binding.btnFindToggle.setOnClickListener {
            val show = binding.findReplaceBar.visibility != View.VISIBLE
            binding.findReplaceBar.visibility = if (show) View.VISIBLE else View.GONE
            if (show) {
                binding.etFind.requestFocus()
            }
        }

        binding.btnReadMode.setOnClickListener { toggleReadOnlyMode() }

        binding.btnSave.setOnClickListener { saveDocument() }

        binding.btnMore.setOnClickListener { anchor ->
            val popup = PopupMenu(this, anchor)
            popup.menuInflater.inflate(R.menu.menu_editor, popup.menu)
            popup.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    R.id.action_insert_photo -> {
                        launchPhotoPicker()
                        true
                    }
                    R.id.action_save_as -> {
                        saveAsDocxLauncher.launch(ensureDocxExtension(currentDocName))
                        true
                    }
                    R.id.action_export_pdf -> {
                        exportAsPdf()
                        true
                    }
                    R.id.action_export_txt -> {
                        val txtName = currentDocName.removeSuffix(".docx") + ".txt"
                        exportTxtLauncher.launch(txtName)
                        true
                    }
                    R.id.action_toggle_layout -> {
                        togglePageLayout()
                        true
                    }
                    R.id.action_toggle_dark_page -> {
                        toggleDarkCanvas()
                        true
                    }
                    R.id.action_word_count -> {
                        showWordCountDialog()
                        true
                    }
                    else -> false
                }
            }
            popup.show()
        }
    }

    private fun setupEditorListener() {
        binding.etDocument.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (isInternalChange) return
                val editable = binding.etDocument.text ?: return
                if (count > before) {
                    isInternalChange = true
                    try {
                        RichTextHelper.applyTypingStyle(editable, start, start + count, activeFormat)
                    } finally {
                        isInternalChange = false
                    }
                }
            }

            override fun afterTextChanged(s: Editable?) {
                if (isInternalChange) return
                markUnsaved()
                updateWordCount()
                recordUndoState()
            }
        })

        binding.etDocument.setOnClickListener {
            clearPhotoSelection()
            refreshRibbonStateFromCursor()
        }
        binding.etDocument.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) clearPhotoSelection()
        }
        binding.etDocument.setOnKeyListener { _, _, _ ->
            binding.etDocument.post { refreshRibbonStateFromCursor() }
            false
        }
        binding.etDocument.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun sendAccessibilityEvent(host: View, eventType: Int) {
                super.sendAccessibilityEvent(host, eventType)
                if (eventType == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) {
                    refreshRibbonStateFromCursor()
                }
            }
        }
    }

    // =========================================================================
    // PHOTO INSERTION, MOVEMENT, RESIZING & SELECTION
    // =========================================================================

    private fun launchPhotoPicker() {
        if (isReadOnlyMode) {
            Toast.makeText(this, "Switch to Edit Mode to add photos", Toast.LENGTH_SHORT).show()
            return
        }
        pickPhotoLauncher.launch("image/*")
    }

    private fun insertPhotoFromUri(uri: Uri) {
        lifecycleScope.launch {
            val decoded = withContext(Dispatchers.IO) {
                ImageUtils.decodeAndCompress(contentResolver, uri, maxDimensionPx = 960)
            }
            if (decoded == null) {
                Toast.makeText(this@EditorActivity, "Could not load selected image", Toast.LENGTH_SHORT).show()
                return@launch
            }

            val density = resources.displayMetrics.density
            val pageWidthDp = (binding.pageContainer.width / density).takeIf { it > 60f } ?: 320f
            val scrollYDp = (binding.docScrollView.scrollY / density).coerceAtLeast(0f)

            val aspect = decoded.widthPx.toFloat() / decoded.heightPx.coerceAtLeast(1).toFloat()
            val targetWidthDp = 115f.coerceAtMost(pageWidthDp * 0.45f)
            val targetHeightDp = (targetWidthDp / aspect).coerceIn(56f, 220f)

            // Place in top-right area of visible page (standard CV/Resume photo position)
            val offsetIndex = photoViews.size % 4
            val startXDp = (pageWidthDp - targetWidthDp - 20f - offsetIndex * 14f).coerceAtLeast(16f)
            val startYDp = scrollYDp + 24f + offsetIndex * 18f

            val photo = DocumentPhoto(
                id = UUID.randomUUID().toString(),
                imageBytes = decoded.bytes,
                mimeType = "image/png",
                xDp = startXDp,
                yDp = startYDp,
                widthDp = targetWidthDp,
                heightDp = targetHeightDp,
                isCircular = false
            )

            val view = addPhotoViewToCanvas(photo)
            selectPhotoView(view)
            markUnsaved()
            Toast.makeText(
                this@EditorActivity,
                "Photo added — drag to move, drag corners to resize",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun addPhotoViewToCanvas(photo: DocumentPhoto): FloatingPhotoView {
        val fpv = FloatingPhotoView(
            context = this,
            photo = photo,
            onSelected = { clicked -> selectPhotoView(clicked) },
            onTransformChanged = { updated ->
                markUnsaved()
                updatePhotoDimensionsLabel(updated)
            }
        )
        photoViews.add(fpv)
        binding.photoOverlayContainer.addView(fpv, fpv.buildLayoutParams())
        return fpv
    }

    private fun selectPhotoView(target: FloatingPhotoView) {
        if (isReadOnlyMode) return
        hideKeyboard()
        if (isDrawerExpanded) {
            isDrawerExpanded = false
            binding.formattingDrawer.root.visibility = View.GONE
            binding.btnExpandRibbon.setImageResource(R.drawable.ic_expand_up)
        }

        selectedPhotoView = target
        for (v in photoViews) {
            v.isPhotoSelected = (v === target)
        }

        binding.quickRibbon.visibility = View.GONE
        binding.photoActionBar.visibility = View.VISIBLE
        binding.btnPhotoShapeToggle.text = if (target.photo.isCircular) "Square" else "Circle"
        updatePhotoDimensionsLabel(target.photo)
    }

    private fun clearPhotoSelection() {
        if (selectedPhotoView == null) return
        selectedPhotoView = null
        for (v in photoViews) {
            v.isPhotoSelected = false
        }
        binding.photoActionBar.visibility = View.GONE
        if (!isReadOnlyMode) {
            binding.quickRibbon.visibility = View.VISIBLE
        }
    }

    private fun updatePhotoDimensionsLabel(photo: DocumentPhoto) {
        val w = photo.widthDp.toInt()
        val h = photo.heightDp.toInt()
        binding.tvPhotoDimensions.text = "Photo ($w × $h)"
    }

    private fun setupPhotoActionBar() {
        binding.btnPhotoShapeToggle.setOnClickListener {
            val view = selectedPhotoView ?: return@setOnClickListener
            view.photo.isCircular = !view.photo.isCircular
            if (view.photo.isCircular) {
                // Make square bounds for clean circle portrait
                val side = minOf(view.photo.widthDp, view.photo.heightDp)
                view.photo.widthDp = side
                view.photo.heightDp = side
                view.layoutParams = view.buildLayoutParams()
            }
            view.applyShapeClip()
            binding.btnPhotoShapeToggle.text = if (view.photo.isCircular) "Square" else "Circle"
            updatePhotoDimensionsLabel(view.photo)
            markUnsaved()
        }

        binding.btnPhotoBringFront.setOnClickListener {
            val view = selectedPhotoView ?: return@setOnClickListener
            view.bringToFront()
            photoViews.remove(view)
            photoViews.add(view)
            markUnsaved()
            Toast.makeText(this, "Brought photo to front", Toast.LENGTH_SHORT).show()
        }

        binding.btnPhotoDuplicate.setOnClickListener {
            val view = selectedPhotoView ?: return@setOnClickListener
            val orig = view.photo
            val copy = DocumentPhoto(
                id = UUID.randomUUID().toString(),
                imageBytes = orig.imageBytes,
                mimeType = orig.mimeType,
                xDp = orig.xDp + 18f,
                yDp = orig.yDp + 18f,
                widthDp = orig.widthDp,
                heightDp = orig.heightDp,
                isCircular = orig.isCircular
            )
            val newView = addPhotoViewToCanvas(copy)
            selectPhotoView(newView)
            markUnsaved()
        }

        binding.btnPhotoDelete.setOnClickListener {
            val view = selectedPhotoView ?: return@setOnClickListener
            binding.photoOverlayContainer.removeView(view)
            photoViews.remove(view)
            clearPhotoSelection()
            markUnsaved()
            Toast.makeText(this, "Photo removed", Toast.LENGTH_SHORT).show()
        }

        binding.btnPhotoDone.setOnClickListener {
            clearPhotoSelection()
        }
    }

    // =========================================================================
    // FORMATTING RIBBON & DRAWER
    // =========================================================================

    private fun setupQuickRibbon() {
        binding.btnInsertPhotoQuick.setOnClickListener {
            launchPhotoPicker()
        }
        binding.btnBold.setOnClickListener {
            runEditAction { RichTextHelper.toggleBold(binding.etDocument, activeFormat) }
        }
        binding.btnItalic.setOnClickListener {
            runEditAction { RichTextHelper.toggleItalic(binding.etDocument, activeFormat) }
        }
        binding.btnUnderline.setOnClickListener {
            runEditAction { RichTextHelper.toggleUnderline(binding.etDocument, activeFormat) }
        }
        binding.btnStrike.setOnClickListener {
            runEditAction { RichTextHelper.toggleStrike(binding.etDocument, activeFormat) }
        }
        binding.btnHighlightQuick.setOnClickListener {
            val nextColor = if (activeFormat.highlightColor == null) Color.parseColor("#FFF59D") else null
            runEditAction { RichTextHelper.applyHighlightColor(binding.etDocument, nextColor, activeFormat) }
        }
        binding.btnColorQuick.setOnClickListener {
            val nextColor = if (activeFormat.textColor == null) Color.parseColor("#185ABD") else null
            runEditAction { RichTextHelper.applyTextColor(binding.etDocument, nextColor, activeFormat) }
        }
        binding.btnBulletList.setOnClickListener {
            runEditAction { RichTextHelper.toggleBulletList(binding.etDocument) }
        }
        binding.btnNumberedList.setOnClickListener {
            runEditAction { RichTextHelper.toggleNumberedList(binding.etDocument) }
        }
        binding.btnAlignLeftQuick.setOnClickListener {
            runEditAction { RichTextHelper.applyAlignment(binding.etDocument, Layout.Alignment.ALIGN_NORMAL, activeFormat) }
        }
        binding.btnAlignCenterQuick.setOnClickListener {
            runEditAction { RichTextHelper.applyAlignment(binding.etDocument, Layout.Alignment.ALIGN_CENTER, activeFormat) }
        }
        binding.btnAlignRightQuick.setOnClickListener {
            runEditAction { RichTextHelper.applyAlignment(binding.etDocument, Layout.Alignment.ALIGN_OPPOSITE, activeFormat) }
        }
        binding.btnClearFormatQuick.setOnClickListener {
            runEditAction { RichTextHelper.clearFormatting(binding.etDocument, activeFormat) }
        }

        binding.btnExpandRibbon.setOnClickListener {
            isDrawerExpanded = !isDrawerExpanded
            if (isDrawerExpanded) {
                hideKeyboard()
                binding.formattingDrawer.root.visibility = View.VISIBLE
                binding.btnExpandRibbon.setImageResource(R.drawable.ic_expand_down)
            } else {
                binding.formattingDrawer.root.visibility = View.GONE
                binding.btnExpandRibbon.setImageResource(R.drawable.ic_expand_up)
            }
        }
    }

    private fun setupFormattingDrawer() {
        val drawer = binding.formattingDrawer

        val spinnerAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, fontLabels)
        drawer.spinnerFontFamily.adapter = spinnerAdapter
        drawer.spinnerFontFamily.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            var initialized = false
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (!initialized) {
                    initialized = true
                    return
                }
                runEditAction {
                    RichTextHelper.applyFontFamily(binding.etDocument, fontFamilies[position], activeFormat)
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        drawer.btnFontDecrease.setOnClickListener {
            val newSize = (activeFormat.fontSizeSp - 2).coerceAtLeast(8)
            runEditAction { RichTextHelper.applyFontSize(binding.etDocument, newSize, activeFormat) }
            drawer.tvFontSize.text = "$newSize pt"
        }

        drawer.btnFontIncrease.setOnClickListener {
            val newSize = (activeFormat.fontSizeSp + 2).coerceAtMost(48)
            runEditAction { RichTextHelper.applyFontSize(binding.etDocument, newSize, activeFormat) }
            drawer.tvFontSize.text = "$newSize pt"
        }

        drawer.btnStyleNormal.setOnClickListener {
            runEditAction { RichTextHelper.applyQuickStyle(binding.etDocument, "Normal", activeFormat) }
        }
        drawer.btnStyleTitle.setOnClickListener {
            runEditAction { RichTextHelper.applyQuickStyle(binding.etDocument, "Title", activeFormat) }
        }
        drawer.btnStyleH1.setOnClickListener {
            runEditAction { RichTextHelper.applyQuickStyle(binding.etDocument, "Heading 1", activeFormat) }
        }
        drawer.btnStyleH2.setOnClickListener {
            runEditAction { RichTextHelper.applyQuickStyle(binding.etDocument, "Heading 2", activeFormat) }
        }
        drawer.btnStyleQuote.setOnClickListener {
            runEditAction { RichTextHelper.applyQuickStyle(binding.etDocument, "Quote", activeFormat) }
        }

        drawer.fontColorPalette.removeAllViews()
        for ((colorVal, hexStr) in textPalette) {
            val swatch = createColorSwatch(hexStr, colorVal == null) {
                runEditAction { RichTextHelper.applyTextColor(binding.etDocument, colorVal, activeFormat) }
            }
            drawer.fontColorPalette.addView(swatch)
        }

        drawer.highlightColorPalette.removeAllViews()
        for ((colorVal, hexStr) in highlightPalette) {
            val swatch = createColorSwatch(hexStr, colorVal == null) {
                runEditAction { RichTextHelper.applyHighlightColor(binding.etDocument, colorVal, activeFormat) }
            }
            drawer.highlightColorPalette.addView(swatch)
        }

        drawer.btnIndentInc.setOnClickListener {
            runEditAction { RichTextHelper.increaseIndent(binding.etDocument) }
        }
        drawer.btnIndentDec.setOnClickListener {
            runEditAction { RichTextHelper.decreaseIndent(binding.etDocument) }
        }
        drawer.btnDrawerInsertPhoto.setOnClickListener {
            launchPhotoPicker()
        }
        drawer.btnInsertDate.setOnClickListener {
            val formatted = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())
            insertAtCursor(formatted)
        }
        drawer.btnInsertCheckbox.setOnClickListener {
            insertAtCursor("☐ ")
        }
        drawer.btnInsertDivider.setOnClickListener {
            insertAtCursor("\n──────────────────────────────\n")
        }
    }

    private fun createColorSwatch(hex: String, isClearOption: Boolean, onClick: () -> Unit): View {
        val size = dpToPx(32)
        val tv = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginEnd = dpToPx(8)
            }
            gravity = Gravity.CENTER
            text = if (isClearOption) "×" else ""
            setTextColor(Color.parseColor("#5F6368"))
            textSize = 14f
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(hex))
                setStroke(dpToPx(1), Color.parseColor("#B0BEC5"))
            }
            setOnClickListener { onClick() }
        }
        return tv
    }

    private fun setupFindReplace() {
        binding.btnCloseFind.setOnClickListener {
            binding.findReplaceBar.visibility = View.GONE
        }

        binding.etFind.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updateFindMatches(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.btnFindNext.setOnClickListener {
            val query = binding.etFind.text?.toString().orEmpty()
            if (query.isEmpty() || findMatches.isEmpty()) return@setOnClickListener
            currentMatchIndex = (currentMatchIndex + 1) % findMatches.size
            val pos = findMatches[currentMatchIndex]
            binding.etDocument.requestFocus()
            binding.etDocument.setSelection(pos, (pos + query.length).coerceAtMost(binding.etDocument.length()))
            binding.tvMatchCount.text = "${currentMatchIndex + 1}/${findMatches.size}"
        }

        binding.btnReplaceOne.setOnClickListener {
            val query = binding.etFind.text?.toString().orEmpty()
            val replacement = binding.etReplace.text?.toString().orEmpty()
            if (query.isEmpty() || findMatches.isEmpty()) return@setOnClickListener
            if (currentMatchIndex !in findMatches.indices) currentMatchIndex = 0
            val pos = findMatches[currentMatchIndex]
            val editable = binding.etDocument.text ?: return@setOnClickListener
            if (pos + query.length <= editable.length) {
                editable.replace(pos, pos + query.length, replacement)
                updateFindMatches(query)
            }
        }

        binding.btnReplaceAll.setOnClickListener {
            val query = binding.etFind.text?.toString().orEmpty()
            val replacement = binding.etReplace.text?.toString().orEmpty()
            if (query.isEmpty() || findMatches.isEmpty()) return@setOnClickListener
            val editable = binding.etDocument.text ?: return@setOnClickListener
            isInternalChange = true
            try {
                for (pos in findMatches.reversed()) {
                    if (pos + query.length <= editable.length) {
                        editable.replace(pos, pos + query.length, replacement)
                    }
                }
            } finally {
                isInternalChange = false
            }
            markUnsaved()
            recordUndoState()
            updateFindMatches(query)
            Toast.makeText(this, "Replaced all matches", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateFindMatches(query: String) {
        if (query.isEmpty()) {
            findMatches = emptyList()
            currentMatchIndex = -1
            binding.tvMatchCount.text = "0/0"
            return
        }
        val text = binding.etDocument.text?.toString().orEmpty()
        val matches = mutableListOf<Int>()
        var idx = text.indexOf(query, 0, ignoreCase = true)
        while (idx >= 0) {
            matches.add(idx)
            idx = text.indexOf(query, idx + query.length, ignoreCase = true)
        }
        findMatches = matches
        currentMatchIndex = if (matches.isEmpty()) -1 else 0
        binding.tvMatchCount.text = if (matches.isEmpty()) "0/0" else "1/${matches.size}"
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (selectedPhotoView != null) {
                    clearPhotoSelection()
                } else if (isDrawerExpanded) {
                    isDrawerExpanded = false
                    binding.formattingDrawer.root.visibility = View.GONE
                    binding.btnExpandRibbon.setImageResource(R.drawable.ic_expand_up)
                } else {
                    handleExit()
                }
            }
        })
    }

    private fun loadInitialDocument() {
        val incomingUri = intent.data ?: intent.getStringExtra(EXTRA_URI)?.let { Uri.parse(it) }
        if (incomingUri != null) {
            currentUri = incomingUri
            currentDocName = queryDisplayName(incomingUri) ?: "Document.docx"
            binding.tvDocTitle.text = currentDocName
            binding.tvSaveStatus.text = "Opening..."

            lifecycleScope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    try {
                        contentResolver.openInputStream(incomingUri)?.use { stream ->
                            DocxEngine.readDocx(stream)
                        }
                    } catch (_: Exception) {
                        null
                    }
                }
                if (loaded != null) {
                    setEditorContentSilently(loaded.text)
                    binding.photoOverlayContainer.removeAllViews()
                    photoViews.clear()
                    for (photo in loaded.photos) {
                        addPhotoViewToCanvas(photo)
                    }
                    recentDocsManager.addOrUpdate(incomingUri.toString(), currentDocName)
                    hasUnsavedChanges = false
                    updateSaveIndicator()
                    updateWordCount()
                    undoRedoManager.clear()
                    recordUndoState()
                } else {
                    Toast.makeText(
                        this@EditorActivity,
                        "Could not open file. Starting blank document.",
                        Toast.LENGTH_LONG
                    ).show()
                    binding.tvSaveStatus.text = getString(R.string.saved)
                    recordUndoState()
                }
            }
        } else {
            val tpl = intent.getStringExtra(EXTRA_TEMPLATE) ?: "blank"
            currentDocName = intent.getStringExtra(EXTRA_DOC_NAME) ?: "Document.docx"
            binding.tvDocTitle.text = currentDocName
            val content = DocxEngine.createTemplate(tpl)
            setEditorContentSilently(content)
            hasUnsavedChanges = tpl != "blank"
            updateSaveIndicator()
            updateWordCount()
            undoRedoManager.clear()
            recordUndoState()
        }
    }

    private fun saveDocument() {
        clearPhotoSelection()
        val uri = currentUri
        if (uri != null) {
            saveToUri(uri)
        } else {
            saveAsDocxLauncher.launch(ensureDocxExtension(currentDocName))
        }
    }

    private fun saveToUri(uri: Uri) {
        val contentCopy = SpannableStringBuilder(binding.etDocument.text)
        val photosCopy = photoViews.map { it.photo.copy() }
        binding.tvSaveStatus.text = "Saving..."

        lifecycleScope.launch {
            val success = withContext(Dispatchers.IO) {
                try {
                    contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        DocxEngine.writeDocx(contentCopy, photosCopy, out)
                    } ?: return@withContext false
                    true
                } catch (_: Exception) {
                    try {
                        contentResolver.openOutputStream(uri)?.use { out ->
                            DocxEngine.writeDocx(contentCopy, photosCopy, out)
                        } ?: return@withContext false
                        true
                    } catch (_: Exception) {
                        false
                    }
                }
            }

            if (success) {
                hasUnsavedChanges = false
                recentDocsManager.addOrUpdate(uri.toString(), currentDocName)
                updateSaveIndicator()
                Toast.makeText(this@EditorActivity, "Saved $currentDocName", Toast.LENGTH_SHORT).show()
            } else {
                binding.tvSaveStatus.text = getString(R.string.unsaved)
                Toast.makeText(
                    this@EditorActivity,
                    "Read-only file — choose a folder to Save As (.docx)",
                    Toast.LENGTH_LONG
                ).show()
                saveAsDocxLauncher.launch(ensureDocxExtension(currentDocName))
            }
        }
    }

    private fun exportPlainText(uri: Uri) {
        val plain = binding.etDocument.text?.toString().orEmpty()
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(plain.toByteArray(Charsets.UTF_8))
                    }
                    true
                } catch (_: Exception) {
                    false
                }
            }
            Toast.makeText(
                this@EditorActivity,
                if (ok) "Exported plain text!" else "Export failed",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun exportAsPdf() {
        clearPhotoSelection()
        val photosCopy = photoViews.map { it.photo.copy() }
        val html = DocxEngine.toPrintableHtml(binding.etDocument.text, photosCopy, currentDocName)
        val wv = WebView(this)
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                val printManager = getSystemService(Context.PRINT_SERVICE) as PrintManager
                val jobName = currentDocName.removeSuffix(".docx")
                val adapter = view.createPrintDocumentAdapter(jobName)
                printManager.print(jobName, adapter, PrintAttributes.Builder().build())
                printWebView = null
            }
        }
        wv.loadDataWithBaseURL(null, html, "text/HTML", "UTF-8", null)
        printWebView = wv
    }

    private fun runEditAction(action: () -> Unit) {
        if (isReadOnlyMode) {
            Toast.makeText(this, "Switch to Edit Mode to format text", Toast.LENGTH_SHORT).show()
            return
        }
        isInternalChange = true
        try {
            action()
        } finally {
            isInternalChange = false
        }
        markUnsaved()
        recordUndoState()
        updateRibbonHighlights()
    }

    private fun insertAtCursor(str: String) {
        if (isReadOnlyMode) return
        val editable = binding.etDocument.text ?: return
        val (start, end) = RichTextHelper.selectionRange(binding.etDocument)
        editable.replace(start, end, str)
    }

    private fun refreshRibbonStateFromCursor() {
        val inspected = RichTextHelper.inspectAtCursor(binding.etDocument)
        activeFormat.isBold = inspected.isBold
        activeFormat.isItalic = inspected.isItalic
        activeFormat.isUnderline = inspected.isUnderline
        activeFormat.isStrike = inspected.isStrike
        activeFormat.fontSizeSp = inspected.fontSizeSp
        activeFormat.textColor = inspected.textColor
        activeFormat.highlightColor = inspected.highlightColor
        activeFormat.fontFamily = inspected.fontFamily
        activeFormat.alignment = inspected.alignment
        updateRibbonHighlights()
    }

    private fun updateRibbonHighlights() {
        binding.btnBold.isSelected = activeFormat.isBold
        binding.btnItalic.isSelected = activeFormat.isItalic
        binding.btnUnderline.isSelected = activeFormat.isUnderline
        binding.btnStrike.isSelected = activeFormat.isStrike
        binding.btnHighlightQuick.isSelected = activeFormat.highlightColor != null
        binding.btnColorQuick.isSelected = activeFormat.textColor != null
        binding.btnAlignLeftQuick.isSelected = activeFormat.alignment == Layout.Alignment.ALIGN_NORMAL
        binding.btnAlignCenterQuick.isSelected = activeFormat.alignment == Layout.Alignment.ALIGN_CENTER
        binding.btnAlignRightQuick.isSelected = activeFormat.alignment == Layout.Alignment.ALIGN_OPPOSITE
        binding.formattingDrawer.tvFontSize.text = "${activeFormat.fontSizeSp} pt"
        binding.btnUndo.alpha = if (undoRedoManager.canUndo()) 1.0f else 0.4f
        binding.btnRedo.alpha = if (undoRedoManager.canRedo()) 1.0f else 0.4f
    }

    private fun toggleReadOnlyMode() {
        isReadOnlyMode = !isReadOnlyMode
        clearPhotoSelection()
        binding.etDocument.isFocusable = !isReadOnlyMode
        binding.etDocument.isFocusableInTouchMode = !isReadOnlyMode
        binding.etDocument.isCursorVisible = !isReadOnlyMode
        binding.quickRibbon.visibility = if (isReadOnlyMode) View.GONE else View.VISIBLE
        if (isReadOnlyMode) {
            hideKeyboard()
            isDrawerExpanded = false
            binding.formattingDrawer.root.visibility = View.GONE
            binding.btnReadMode.setImageResource(R.drawable.ic_edit)
            Toast.makeText(this, "Read Mode enabled", Toast.LENGTH_SHORT).show()
        } else {
            binding.btnReadMode.setImageResource(R.drawable.ic_visibility)
            binding.etDocument.requestFocus()
            Toast.makeText(this, "Edit Mode enabled", Toast.LENGTH_SHORT).show()
        }
    }

    private fun togglePageLayout() {
        isPrintLayout = !isPrintLayout
        if (isPrintLayout) {
            binding.docScrollView.setPadding(dpToPx(12), dpToPx(12), dpToPx(12), dpToPx(12))
            binding.etDocument.setPadding(dpToPx(20), dpToPx(24), dpToPx(20), dpToPx(24))
            binding.tvLayoutMode.text = "Print Layout"
        } else {
            binding.docScrollView.setPadding(0, 0, 0, 0)
            binding.etDocument.setPadding(dpToPx(14), dpToPx(14), dpToPx(14), dpToPx(14))
            binding.tvLayoutMode.text = "Mobile View"
        }
    }

    private fun toggleDarkCanvas() {
        isDarkCanvas = !isDarkCanvas
        if (isDarkCanvas) {
            binding.docScrollView.setBackgroundColor(ContextCompat.getColor(this, R.color.canvas_bg_dark))
            binding.pageContainer.setBackgroundColor(ContextCompat.getColor(this, R.color.page_bg_dark))
            binding.etDocument.setTextColor(ContextCompat.getColor(this, R.color.text_on_dark))
        } else {
            binding.docScrollView.setBackgroundColor(ContextCompat.getColor(this, R.color.canvas_bg))
            binding.pageContainer.setBackgroundResource(R.drawable.bg_page_sheet)
            binding.etDocument.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        }
    }

    private fun showRenameDialog() {
        val input = EditText(this).apply {
            setText(currentDocName.removeSuffix(".docx"))
            setPadding(dpToPx(20), dpToPx(16), dpToPx(20), dpToPx(12))
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("Rename Document")
            .setView(input)
            .setPositiveButton("Rename") { _, _ ->
                val entered = input.text.toString().trim()
                if (entered.isNotEmpty()) {
                    currentDocName = ensureDocxExtension(entered)
                    binding.tvDocTitle.text = currentDocName
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showWordCountDialog() {
        val txt = binding.etDocument.text?.toString().orEmpty()
        val words = if (txt.isBlank()) 0 else txt.trim().split(Regex("\\s+")).size
        val charsWithSpaces = txt.length
        val charsNoSpaces = txt.count { !it.isWhitespace() }
        val paragraphs = if (txt.isEmpty()) 0 else txt.split("\n").count { it.isNotBlank() }

        AlertDialog.Builder(this)
            .setTitle("Document Statistics")
            .setMessage(
                "Words: $words\n" +
                    "Characters (with spaces): $charsWithSpaces\n" +
                    "Characters (no spaces): $charsNoSpaces\n" +
                    "Paragraphs: $paragraphs\n" +
                    "Photos: ${photoViews.size}"
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private fun handleExit() {
        if (!hasUnsavedChanges) {
            finish()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Unsaved Changes")
            .setMessage("Do you want to save your changes to $currentDocName before leaving?")
            .setPositiveButton("Save") { _, _ -> saveDocument() }
            .setNegativeButton("Discard") { _, _ -> finish() }
            .setNeutralButton("Cancel", null)
            .show()
    }

    private fun applySnapshot(snap: UndoRedoManager.Snapshot) {
        setEditorContentSilently(snap.content)
        val start = snap.selectionStart.coerceIn(0, binding.etDocument.length())
        val end = snap.selectionEnd.coerceIn(start, binding.etDocument.length())
        binding.etDocument.setSelection(start, end)
        markUnsaved()
        updateWordCount()
        refreshRibbonStateFromCursor()
    }

    private fun setEditorContentSilently(content: CharSequence) {
        isInternalChange = true
        try {
            binding.etDocument.setText(content)
        } finally {
            isInternalChange = false
        }
    }

    private fun recordUndoState() {
        val (s, e) = RichTextHelper.selectionRange(binding.etDocument)
        undoRedoManager.record(binding.etDocument.text, s, e)
        updateRibbonHighlights()
    }

    private fun markUnsaved() {
        hasUnsavedChanges = true
        updateSaveIndicator()
    }

    private fun updateSaveIndicator() {
        binding.viewUnsavedDot.visibility = if (hasUnsavedChanges) View.VISIBLE else View.GONE
        binding.tvSaveStatus.text = if (hasUnsavedChanges) {
            getString(R.string.unsaved)
        } else {
            getString(R.string.saved)
        }
    }

    private fun updateWordCount() {
        val txt = binding.etDocument.text?.toString().orEmpty()
        val words = if (txt.isBlank()) 0 else txt.trim().split(Regex("\\s+")).size
        val photoLabel = if (photoViews.isEmpty()) "" else "  •  ${photoViews.size} photo(s)"
        binding.tvWordCount.text = "$words words  •  ${txt.length} chars$photoLabel"
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun ensureDocxExtension(name: String): String {
        return if (name.endsWith(".docx", ignoreCase = true)) name else "$name.docx"
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.etDocument.windowToken, 0)
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()
}
