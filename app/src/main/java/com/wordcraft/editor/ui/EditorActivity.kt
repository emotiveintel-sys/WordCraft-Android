package com.wordcraft.editor.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.print.PrintAttributes
import android.print.PrintManager
import android.provider.OpenableColumns
import android.speech.tts.TextToSpeech
import android.text.Editable
import android.text.InputType
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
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
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.wordcraft.editor.R
import com.wordcraft.editor.data.AppSettings
import com.wordcraft.editor.data.RecentDocsManager
import com.wordcraft.editor.databinding.ActivityEditorBinding
import com.wordcraft.editor.docx.DocxEngine
import com.wordcraft.editor.editor.DocumentTableView
import com.wordcraft.editor.editor.FloatingObjectView
import com.wordcraft.editor.editor.ImageUtils
import com.wordcraft.editor.editor.InkCanvasView
import com.wordcraft.editor.editor.RichTextHelper
import com.wordcraft.editor.editor.UndoRedoManager
import com.wordcraft.editor.model.DocumentComment
import com.wordcraft.editor.model.DocumentTable
import com.wordcraft.editor.model.EditLogEntry
import com.wordcraft.editor.model.FloatingObjType
import com.wordcraft.editor.model.FloatingObject
import com.wordcraft.editor.model.MarginPreset
import com.wordcraft.editor.model.PageConfig
import com.wordcraft.editor.model.PaperSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.roundToInt

class EditorActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    companion object {
        const val EXTRA_URI = "extra_uri"
        const val EXTRA_DRAFT_PATH = "extra_draft_path"
        const val EXTRA_TEMPLATE = "extra_template"
        const val EXTRA_DOC_NAME = "extra_doc_name"
    }

    private lateinit var binding: ActivityEditorBinding
    private lateinit var recentDocsManager: RecentDocsManager
    private lateinit var appSettings: AppSettings
    private val undoRedoManager = UndoRedoManager()
    private val activeFormat = RichTextHelper.ActiveFormatting()

    private val objectViews = mutableListOf<FloatingObjectView>()
    private val tableViews = mutableListOf<DocumentTableView>()
    private val commentsList = mutableListOf<DocumentComment>()
    private val editLog = mutableListOf<EditLogEntry>()
    private var selectedObjView: FloatingObjectView? = null

    private var pageConfig = PageConfig()
    private var currentUri: Uri? = null
    private var currentDraftFile: File? = null
    private var currentDocName: String = "Document.docx"

    private var isInternalChange = false
    private var hasUnsavedChanges = false
    private var isReadOnlyMode = false
    private var isPrintLayout = true
    private var isDarkCanvas = false
    private var isRibbonExpanded = false
    private var isDrawingMode = false
    private var isCaseSensitiveFind = false
    private var lineSpacingMultiplier = 1.25f
    private var zoomScale = 1.0f
    private var currentPageHeightPx = 0
    private var printWebView: WebView? = null

    private var findMatches: List<Int> = emptyList()
    private var currentMatchIndex = -1

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var ttsSpeed = 1.0f

    private lateinit var scaleDetector: ScaleGestureDetector
    private val autoSaveHandler = Handler(Looper.getMainLooper())
    private val autoSaveRunnable = Runnable { saveLocalDraftSilently() }

    private val fontLabels = listOf("Calibri (Sans)", "Georgia / Times (Serif)", "Consolas (Mono)")
    private val fontFamilies = listOf("sans-serif", "serif", "monospace")

    private val textPalette = listOf(
        null to "#1F2328",
        Color.parseColor("#185ABD") to "#185ABD",
        Color.parseColor("#D93025") to "#D93025",
        Color.parseColor("#E37400") to "#E37400",
        Color.parseColor("#1E8E3E") to "#1E8E3E",
        Color.parseColor("#00796B") to "#00796B",
        Color.parseColor("#7B1FA2") to "#7B1FA2",
        Color.parseColor("#C2185B") to "#C2185B",
        Color.parseColor("#455A64") to "#455A64",
        Color.parseColor("#5F6368") to "#5F6368"
    )

    private val highlightPalette = listOf(
        null to "#FFFFFF",
        Color.parseColor("#FFF59D") to "#FFF59D",
        Color.parseColor("#B9F6CA") to "#B9F6CA",
        Color.parseColor("#84FFFF") to "#84FFFF",
        Color.parseColor("#BBDEFB") to "#BBDEFB",
        Color.parseColor("#F8BBD0") to "#F8BBD0",
        Color.parseColor("#FFE082") to "#FFE082",
        Color.parseColor("#E0E0E0") to "#E0E0E0"
    )

    private val inkPalette = listOf(
        Color.parseColor("#185ABD") to "#185ABD",
        Color.parseColor("#1F2328") to "#1F2328",
        Color.parseColor("#D93025") to "#D93025",
        Color.parseColor("#1E8E3E") to "#1E8E3E",
        Color.parseColor("#E37400") to "#E37400",
        Color.parseColor("#7B1FA2") to "#7B1FA2",
        Color.parseColor("#FFF59D") to "#FFF59D",
        Color.parseColor("#00ACC1") to "#00ACC1"
    )

    private val pageColorPalette = listOf(
        Color.WHITE to "#FFFFFF",
        Color.parseColor("#FDF6E3") to "#FDF6E3",
        Color.parseColor("#E8F0FE") to "#E8F0FE",
        Color.parseColor("#E6F4EA") to "#E6F4EA",
        Color.parseColor("#FCE8E6") to "#FCE8E6",
        Color.parseColor("#20242A") to "#20242A"
    )

    private val pickPhotoLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) insertPhotoFromUri(uri)
    }

    private val captureCameraLauncher = registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) {
            lifecycleScope.launch {
                val decoded = withContext(Dispatchers.IO) { ImageUtils.bitmapToPngBytes(bmp, 960) }
                addPhotoFromBytes(decoded.bytes, decoded.widthPx, decoded.heightPx)
            }
        }
    }

    private val saveAsDocxLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.wordprocessingml.document")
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
        if (uri != null) exportPlainText(uri)
    }

    // =========================================================================
    // LIFECYCLE
    // =========================================================================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)

        recentDocsManager = RecentDocsManager(this)
        appSettings = AppSettings(this)
        tts = TextToSpeech(this, this)

        pageConfig.paperSize = appSettings.defaultPaperSize
        pageConfig.showRuler = appSettings.showRulerDefault
        isDarkCanvas = appSettings.darkCanvasDefault

        setupInsets()
        setupPinchZoomAndCanvas()
        setupTopBar()
        setupFindReplace()
        setupTtsBar()
        setupEditorListener()
        setupObjectActionBar()
        setupDrawActionBar()
        setupQuickRibbon()
        setupWordRibbonTabs()
        setupBackNavigation()

        applySpellCheckSetting(appSettings.spellCheckEnabled)
        applyDarkCanvasVisuals()
        loadInitialDocument()
    }

    override fun onDestroy() {
        autoSaveHandler.removeCallbacks(autoSaveRunnable)
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.getDefault()
            isTtsReady = true
        }
    }

    // =========================================================================
    // INSETS, CANVAS, A4 PAPER & PINCH-TO-ZOOM
    // =========================================================================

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

    private fun setupPinchZoomAndCanvas() {
        scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val factor = detector.scaleFactor
                zoomScale = (zoomScale * factor).coerceIn(0.6f, 2.2f)
                applyLayoutMetrics()
                return true
            }
        })

        binding.docScrollView.setOnTouchListener { _, event ->
            if (event.pointerCount >= 2 && isPrintLayout && !isDrawingMode) {
                scaleDetector.onTouchEvent(event)
            }
            false
        }

        binding.docScrollView.addOnLayoutChangeListener { _, l, _, r, _, ol, _, or, _ ->
            if ((r - l) != (or - ol)) applyLayoutMetrics()
        }
        binding.pageContainer.addOnLayoutChangeListener { _, _, t, _, b, _, ot, _, ob ->
            if ((b - t) != (ob - ot)) updatePageIndicator()
        }
        binding.docScrollView.setOnScrollChangeListener { _, _, _, _, _ -> updatePageIndicator() }
        binding.inkCanvasView.onInkChanged = {
            markUnsaved()
            logEdit("Updated ink drawing")
        }
        binding.docScrollView.post { applyLayoutMetrics() }
    }

    private fun applyLayoutMetrics() {
        val scrollW = binding.docScrollView.width
        if (scrollW <= 0) return

        val lp = binding.pageContainer.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        binding.rulerView.visibility = if (isPrintLayout && pageConfig.showRuler) View.VISIBLE else View.GONE

        if (isPrintLayout) {
            val pad = dpToPx(12)
            binding.zoomWrapper.setPadding(pad, pad, pad, pad)
            val baseW = (scrollW - pad * 2).coerceAtLeast(dpToPx(240)).coerceAtMost(dpToPx(560))
            val scaledW = (baseW * zoomScale).roundToInt().coerceAtLeast(dpToPx(200))
            val wMm = pageConfig.paperSize.widthFor(pageConfig.isLandscape)
            val hMm = pageConfig.paperSize.heightFor(pageConfig.isLandscape)
            val scaledH = (scaledW * hMm / wMm).roundToInt()
            currentPageHeightPx = scaledH

            lp.width = scaledW
            binding.pageContainer.layoutParams = lp
            binding.pageContainer.pageHeightPx = scaledH
            binding.pageContainer.showPageBreakGuides = pageConfig.showPageBreaks
            binding.pageContainer.pageLabelPrefix = pageConfig.paperSize.name
            binding.pageContainer.minimumHeight = scaledH
            binding.etDocument.minHeight = (scaledH * 0.85f).roundToInt()

            val padH = (scaledW * (pageConfig.marginPreset.horizontalMm / wMm)).roundToInt()
            val padV = (scaledW * (pageConfig.marginPreset.verticalMm / wMm)).roundToInt()
            binding.etDocument.setPadding(padH, padV, padH, padV)

            binding.rulerView.paperWidthMm = wMm
            binding.rulerView.marginHorizontalMm = pageConfig.marginPreset.horizontalMm
        } else {
            currentPageHeightPx = 0
            binding.zoomWrapper.setPadding(0, 0, 0, 0)
            lp.width = scrollW
            binding.pageContainer.layoutParams = lp
            binding.pageContainer.showPageBreakGuides = false
            binding.pageContainer.pageHeightPx = 0
            binding.pageContainer.minimumHeight = binding.docScrollView.height.coerceAtLeast(dpToPx(520))
            binding.etDocument.minHeight = dpToPx(480)
            binding.etDocument.setPadding(dpToPx(14), dpToPx(14), dpToPx(14), dpToPx(14))
        }

        // Apply page color & running header/footer
        binding.pageContainer.setBackgroundColor(pageConfig.pageColor)
        if (!isDarkCanvas && pageConfig.pageColor == Color.WHITE) {
            binding.pageContainer.setBackgroundResource(R.drawable.bg_page_sheet)
        }
        val textCol = if (Color.red(pageConfig.pageColor) < 80 && Color.green(pageConfig.pageColor) < 80) {
            Color.parseColor("#F1F3F4")
        } else {
            Color.parseColor("#1F2328")
        }
        binding.etDocument.setTextColor(textCol)
        updateHeaderFooterViews()
        updatePageIndicator()
        binding.tvZoomStatus.text = "${(zoomScale * 100).roundToInt()}%"
    }

    private fun updateHeaderFooterViews() {
        if (pageConfig.headerText.isNotBlank()) {
            binding.tvPageHeader.text = pageConfig.headerText
            binding.tvPageHeader.visibility = View.VISIBLE
        } else {
            binding.tvPageHeader.visibility = View.GONE
        }

        val footerParts = mutableListOf<String>()
        if (pageConfig.footerText.isNotBlank()) footerParts.add(pageConfig.footerText)
        if (pageConfig.showPageNumbers) footerParts.add("Page 1")
        if (footerParts.isNotEmpty()) {
            binding.tvPageFooter.text = footerParts.joinToString("  •  ")
            binding.tvPageFooter.visibility = View.VISIBLE
        } else {
            binding.tvPageFooter.visibility = View.GONE
        }
    }

    private fun updatePageIndicator() {
        if (!isPrintLayout || currentPageHeightPx <= 0) {
            binding.tvLayoutMode.text = "Mobile View"
            return
        }
        val contentH = maxOf(binding.pageContainer.height, currentPageHeightPx)
        val totalPages = maxOf(1, ceil(contentH.toDouble() / currentPageHeightPx.toDouble()).toInt())
        val scrollY = binding.docScrollView.scrollY.coerceAtLeast(0)
        val curPage = ((scrollY + currentPageHeightPx / 3) / currentPageHeightPx + 1).coerceIn(1, totalPages)
        val orient = if (pageConfig.isLandscape) "Land" else "Port"
        binding.tvLayoutMode.text = "${pageConfig.paperSize.name} $orient • Pg $curPage/$totalPages"
    }

    // =========================================================================
    // TOP BAR, FIND/REPLACE & TTS
    // =========================================================================

    private fun setupTopBar() {
        binding.btnBack.setOnClickListener { handleExit() }
        binding.titleContainer.setOnClickListener { showRenameDialog() }
        binding.btnUndo.setOnClickListener { undoRedoManager.undo()?.let { applySnapshot(it) } }
        binding.btnRedo.setOnClickListener { undoRedoManager.redo()?.let { applySnapshot(it) } }
        binding.btnFindToggle.setOnClickListener { toggleFindBar() }
        binding.btnReadMode.setOnClickListener { toggleReadOnlyMode() }
        binding.btnShareTop.setOnClickListener { shareDocumentDocx() }
        binding.btnSave.setOnClickListener { saveDocument() }

        binding.btnMore.setOnClickListener { anchor ->
            val popup = PopupMenu(this, anchor)
            popup.menuInflater.inflate(R.menu.menu_editor, popup.menu)
            popup.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    R.id.action_save -> { saveDocument(); true }
                    R.id.action_save_as -> { saveAsDocxLauncher.launch(ensureDocx(currentDocName)); true }
                    R.id.action_share_docx -> { shareDocumentDocx(); true }
                    R.id.action_export_pdf -> { exportAsPdf(); true }
                    R.id.action_export_txt -> { exportTxtLauncher.launch(currentDocName.removeSuffix(".docx") + ".txt"); true }
                    R.id.action_mobile_view -> { isPrintLayout = !isPrintLayout; applyLayoutMetrics(); true }
                    R.id.action_read_aloud -> { startReadAloud(); true }
                    R.id.action_word_count -> { showWordCountDialog(); true }
                    R.id.action_history_log -> { showEditLogDialog(); true }
                    else -> false
                }
            }
            popup.show()
        }
    }

    private fun toggleFindBar() {
        val show = binding.findReplaceBar.visibility != View.VISIBLE
        binding.findReplaceBar.visibility = if (show) View.VISIBLE else View.GONE
        if (show) binding.etFind.requestFocus()
    }

    private fun setupFindReplace() {
        binding.btnCloseFind.setOnClickListener { binding.findReplaceBar.visibility = View.GONE }
        binding.btnCaseToggle.setOnClickListener {
            isCaseSensitiveFind = !isCaseSensitiveFind
            binding.btnCaseToggle.isSelected = isCaseSensitiveFind
            updateFindMatches(binding.etFind.text?.toString().orEmpty())
        }
        binding.etFind.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {
                updateFindMatches(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        binding.btnFindNext.setOnClickListener {
            val q = binding.etFind.text?.toString().orEmpty()
            if (q.isEmpty() || findMatches.isEmpty()) return@setOnClickListener
            currentMatchIndex = (currentMatchIndex + 1) % findMatches.size
            val pos = findMatches[currentMatchIndex]
            binding.etDocument.requestFocus()
            binding.etDocument.setSelection(pos, (pos + q.length).coerceAtMost(binding.etDocument.length()))
            binding.tvMatchCount.text = "${currentMatchIndex + 1}/${findMatches.size}"
        }
        binding.btnReplaceOne.setOnClickListener {
            val q = binding.etFind.text?.toString().orEmpty()
            val rep = binding.etReplace.text?.toString().orEmpty()
            if (q.isEmpty() || findMatches.isEmpty()) return@setOnClickListener
            if (currentMatchIndex !in findMatches.indices) currentMatchIndex = 0
            val pos = findMatches[currentMatchIndex]
            val ed = binding.etDocument.text ?: return@setOnClickListener
            if (pos + q.length <= ed.length) {
                ed.replace(pos, pos + q.length, rep)
                updateFindMatches(q)
                logEdit("Replaced '$q' with '$rep'")
            }
        }
        binding.btnReplaceAll.setOnClickListener {
            val q = binding.etFind.text?.toString().orEmpty()
            val rep = binding.etReplace.text?.toString().orEmpty()
            if (q.isEmpty() || findMatches.isEmpty()) return@setOnClickListener
            val ed = binding.etDocument.text ?: return@setOnClickListener
            val count = findMatches.size
            isInternalChange = true
            try {
                for (pos in findMatches.reversed()) {
                    if (pos + q.length <= ed.length) ed.replace(pos, pos + q.length, rep)
                }
            } finally { isInternalChange = false }
            markUnsaved(); recordUndoState(); updateFindMatches(q)
            logEdit("Replaced all ($count) occurrences")
            Toast.makeText(this, "Replaced $count match(es)", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateFindMatches(query: String) {
        if (query.isEmpty()) {
            findMatches = emptyList(); currentMatchIndex = -1; binding.tvMatchCount.text = "0/0"; return
        }
        val text = binding.etDocument.text?.toString().orEmpty()
        val list = mutableListOf<Int>()
        var idx = text.indexOf(query, 0, ignoreCase = !isCaseSensitiveFind)
        while (idx >= 0) {
            list.add(idx)
            idx = text.indexOf(query, idx + query.length, ignoreCase = !isCaseSensitiveFind)
        }
        findMatches = list
        currentMatchIndex = if (list.isEmpty()) -1 else 0
        binding.tvMatchCount.text = if (list.isEmpty()) "0/0" else "1/${list.size}"
    }

    private fun setupTtsBar() {
        binding.btnTtsSpeed.setOnClickListener {
            ttsSpeed = when (ttsSpeed) { 1.0f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2.0f; 2.0f -> 0.75f; else -> 1.0f }
            binding.btnTtsSpeed.text = "${ttsSpeed}x"
            tts?.setSpeechRate(ttsSpeed)
        }
        binding.btnTtsStop.setOnClickListener {
            tts?.stop()
            binding.readAloudBar.visibility = View.GONE
        }
    }

    private fun startReadAloud() {
        val txt = binding.etDocument.text?.toString().orEmpty().trim()
        if (txt.isEmpty()) {
            Toast.makeText(this, "Document is empty", Toast.LENGTH_SHORT).show()
            return
        }
        if (!isTtsReady) {
            Toast.makeText(this, "Speech engine initializing… try again in a moment", Toast.LENGTH_SHORT).show()
            return
        }
        tts?.setSpeechRate(ttsSpeed)
        tts?.speak(txt.take(3900), TextToSpeech.QUEUE_FLUSH, null, "wc_read_aloud")
        binding.readAloudBar.visibility = View.VISIBLE
        binding.tvTtsStatus.text = "Reading document aloud…"
    }

    // =========================================================================
    // EDITOR TEXT LISTENER & CLIPBOARD
    // =========================================================================

    private fun setupEditorListener() {
        binding.etDocument.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {
                if (isInternalChange) return
                val ed = binding.etDocument.text ?: return
                if (c > b) {
                    isInternalChange = true
                    try { RichTextHelper.applyTypingStyle(ed, st, st + c, activeFormat) }
                    finally { isInternalChange = false }
                }
            }
            override fun afterTextChanged(s: Editable?) {
                if (isInternalChange) return
                markUnsaved()
                updateWordCount()
                updatePageIndicator()
                recordUndoState()
            }
        })

        binding.etDocument.setOnClickListener { clearObjectSelection(); refreshRibbonState() }
        binding.etDocument.setOnFocusChangeListener { _, hasFocus -> if (hasFocus) clearObjectSelection() }
        binding.etDocument.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun sendAccessibilityEvent(host: View, eventType: Int) {
                super.sendAccessibilityEvent(host, eventType)
                if (eventType == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) refreshRibbonState()
            }
        }
    }

    private fun clipboardAction(mode: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val ed = binding.etDocument.text ?: return
        val (s, e) = RichTextHelper.selectionRange(binding.etDocument)
        when (mode) {
            "cut" -> if (e > s) {
                cm.setPrimaryClip(ClipData.newPlainText("WordCraft", ed.substring(s, e)))
                ed.delete(s, e)
                Toast.makeText(this, "Cut to clipboard", Toast.LENGTH_SHORT).show()
            }
            "copy" -> if (e > s) {
                cm.setPrimaryClip(ClipData.newPlainText("WordCraft", ed.substring(s, e)))
                Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
            }
            "paste" -> {
                val clip = cm.primaryClip?.getItemAt(0)?.text?.toString()
                if (!clip.isNullOrEmpty()) ed.replace(s, e, clip)
            }
            "all" -> {
                binding.etDocument.requestFocus()
                binding.etDocument.selectAll()
            }
        }
    }

    // =========================================================================
    // FLOATING OBJECTS (PHOTOS, SHAPES & TEXT BOXES)
    // =========================================================================

    private fun insertPhotoFromUri(uri: Uri) {
        lifecycleScope.launch {
            val decoded = withContext(Dispatchers.IO) { ImageUtils.decodeAndCompress(contentResolver, uri, 960) }
            if (decoded == null) {
                Toast.makeText(this@EditorActivity, "Could not decode image", Toast.LENGTH_SHORT).show()
                return@launch
            }
            addPhotoFromBytes(decoded.bytes, decoded.widthPx, decoded.heightPx)
        }
    }

    private fun addPhotoFromBytes(bytes: ByteArray, wPx: Int, hPx: Int) {
        val d = resources.displayMetrics.density
        val pageW = (binding.pageContainer.width / d).takeIf { it > 60f } ?: 320f
        val scrollYDp = (binding.docScrollView.scrollY / d).coerceAtLeast(0f)
        val aspect = wPx.toFloat() / hPx.coerceAtLeast(1).toFloat()
        val targetW = 112f.coerceAtMost(pageW * 0.45f)
        val targetH = (targetW / aspect).coerceIn(56f, 220f)
        val offset = (objectViews.size % 4) * 14f

        val obj = FloatingObject(
            id = UUID.randomUUID().toString(),
            type = FloatingObjType.PHOTO,
            imageBytes = bytes,
            xDp = (pageW - targetW - 22f - offset).coerceAtLeast(16f),
            yDp = scrollYDp + 24f + offset,
            widthDp = targetW,
            heightDp = targetH
        )
        val v = addObjectViewToCanvas(obj)
        selectObjectView(v)
        markUnsaved()
        logEdit("Inserted photo")
    }

    private fun insertShapeOrTextBox(type: FloatingObjType) {
        if (isReadOnlyMode) { Toast.makeText(this, "Switch to Edit Mode first", Toast.LENGTH_SHORT).show(); return }
        val d = resources.displayMetrics.density
        val scrollYDp = (binding.docScrollView.scrollY / d).coerceAtLeast(0f)
        val offset = (objectViews.size % 5) * 14f

        val obj = when (type) {
            FloatingObjType.SHAPE_RECT -> FloatingObject(
                UUID.randomUUID().toString(), type, xDp = 40f + offset, yDp = scrollYDp + 60f + offset,
                widthDp = 120f, heightDp = 76f, fillColor = Color.parseColor("#E8F0FE"),
                borderColor = Color.parseColor("#185ABD"), borderWidthDp = 2f
            )
            FloatingObjType.SHAPE_ROUND_RECT -> FloatingObject(
                UUID.randomUUID().toString(), type, xDp = 40f + offset, yDp = scrollYDp + 60f + offset,
                widthDp = 130f, heightDp = 76f, fillColor = Color.parseColor("#E6F4EA"),
                borderColor = Color.parseColor("#1E8E3E"), borderWidthDp = 2f
            )
            FloatingObjType.SHAPE_CIRCLE -> FloatingObject(
                UUID.randomUUID().toString(), type, xDp = 60f + offset, yDp = scrollYDp + 60f + offset,
                widthDp = 96f, heightDp = 96f, fillColor = Color.parseColor("#FFF8E1"),
                borderColor = Color.parseColor("#E37400"), borderWidthDp = 2f
            )
            FloatingObjType.SHAPE_LINE -> FloatingObject(
                UUID.randomUUID().toString(), type, xDp = 30f, yDp = scrollYDp + 100f + offset,
                widthDp = 180f, heightDp = 28f, borderColor = Color.parseColor("#185ABD"), borderWidthDp = 2.5f
            )
            FloatingObjType.SHAPE_ARROW -> FloatingObject(
                UUID.randomUUID().toString(), type, xDp = 40f, yDp = scrollYDp + 100f + offset,
                widthDp = 140f, heightDp = 38f, borderColor = Color.parseColor("#185ABD"), borderWidthDp = 2.5f
            )
            FloatingObjType.SHAPE_BADGE -> FloatingObject(
                UUID.randomUUID().toString(), type, text = "KEY HIGHLIGHT",
                xDp = 40f + offset, yDp = scrollYDp + 70f + offset, widthDp = 130f, heightDp = 42f,
                fillColor = Color.parseColor("#185ABD"), borderColor = Color.parseColor("#103F91"),
                borderWidthDp = 1f, textColor = Color.WHITE
            )
            else -> FloatingObject(
                UUID.randomUUID().toString(), FloatingObjType.TEXT_BOX, text = "Double-tap to edit text",
                xDp = 40f + offset, yDp = scrollYDp + 80f + offset, widthDp = 160f, heightDp = 64f,
                fillColor = Color.WHITE, borderColor = Color.parseColor("#185ABD"), borderWidthDp = 1.5f
            )
        }
        val v = addObjectViewToCanvas(obj)
        selectObjectView(v)
        markUnsaved()
        logEdit("Inserted ${type.name}")
    }

    private fun addObjectViewToCanvas(obj: FloatingObject): FloatingObjectView {
        val fov = FloatingObjectView(
            context = this,
            obj = obj,
            onSelected = { clicked -> selectObjectView(clicked) },
            onTransformChanged = { updated ->
                markUnsaved()
                binding.tvObjInfo.text = "${updated.widthDp.toInt()}×${updated.heightDp.toInt()}"
            },
            onDoubleTapEdit = { target -> showEditObjectTextDialog(target) }
        )
        objectViews.add(fov)
        binding.floatingOverlayContainer.addView(fov, fov.buildLayoutParams())
        return fov
    }

    private fun selectObjectView(target: FloatingObjectView) {
        if (isReadOnlyMode || isDrawingMode) return
        hideKeyboard()
        collapseRibbon()
        selectedObjView = target
        for (v in objectViews) v.isObjSelected = (v === target)
        binding.quickRibbon.visibility = View.GONE
        binding.objectActionBar.visibility = View.VISIBLE

        val isTextual = target.obj.type == FloatingObjType.TEXT_BOX || target.obj.type == FloatingObjType.SHAPE_BADGE
        val isPhoto = target.obj.type == FloatingObjType.PHOTO
        binding.btnObjEditText.visibility = if (isTextual) View.VISIBLE else View.GONE
        binding.btnObjCropShape.visibility = if (isPhoto) View.VISIBLE else View.GONE
        binding.btnObjFill.visibility = if (!isPhoto) View.VISIBLE else View.GONE
        binding.btnObjCropShape.text = if (target.obj.isCircularCrop) "Square" else "Circle"
        binding.btnObjOpacity.text = "${(target.obj.opacity * 100).roundToInt()}%"
        binding.tvObjInfo.text = "${target.obj.widthDp.toInt()}×${target.obj.heightDp.toInt()}"
    }

    private fun clearObjectSelection() {
        if (selectedObjView == null) return
        selectedObjView = null
        for (v in objectViews) v.isObjSelected = false
        binding.objectActionBar.visibility = View.GONE
        if (!isReadOnlyMode && !isDrawingMode) binding.quickRibbon.visibility = View.VISIBLE
    }

    private fun setupObjectActionBar() {
        binding.btnObjEditText.setOnClickListener {
            selectedObjView?.let { showEditObjectTextDialog(it) }
        }
        binding.btnObjCropShape.setOnClickListener {
            val v = selectedObjView ?: return@setOnClickListener
            v.obj.isCircularCrop = !v.obj.isCircularCrop
            if (v.obj.isCircularCrop) {
                val side = minOf(v.obj.widthDp, v.obj.heightDp)
                v.obj.widthDp = side; v.obj.heightDp = side
                v.layoutParams = v.buildLayoutParams()
            }
            v.refreshAppearance()
            binding.btnObjCropShape.text = if (v.obj.isCircularCrop) "Square" else "Circle"
            markUnsaved()
        }
        binding.btnObjBorder.setOnClickListener {
            val v = selectedObjView ?: return@setOnClickListener
            val widths = listOf(0f, 1.5f, 3f, 5f)
            val next = widths[(widths.indexOfFirst { kotlin.math.abs(it - v.obj.borderWidthDp) < 0.5f } + 1) % widths.size]
            v.obj.borderWidthDp = next
            v.refreshAppearance()
            markUnsaved()
            Toast.makeText(this, if (next == 0f) "Border removed" else "Border: ${next}dp", Toast.LENGTH_SHORT).show()
        }
        binding.btnObjFill.setOnClickListener {
            val v = selectedObjView ?: return@setOnClickListener
            val fills = listOf(
                Color.WHITE, Color.parseColor("#E8F0FE"), Color.parseColor("#E6F4EA"),
                Color.parseColor("#FFF8E1"), Color.parseColor("#FCE8E6"), Color.parseColor("#185ABD"), Color.TRANSPARENT
            )
            val cur = fills.indexOf(v.obj.fillColor)
            v.obj.fillColor = fills[(cur + 1) % fills.size]
            v.refreshAppearance()
            markUnsaved()
        }
        binding.btnObjOpacity.setOnClickListener {
            val v = selectedObjView ?: return@setOnClickListener
            val ops = listOf(1.0f, 0.8f, 0.6f, 0.4f)
            val idx = ops.indexOfFirst { kotlin.math.abs(it - v.obj.opacity) < 0.08f }
            v.obj.opacity = ops[(idx + 1) % ops.size]
            v.refreshAppearance()
            binding.btnObjOpacity.text = "${(v.obj.opacity * 100).roundToInt()}%"
            markUnsaved()
        }
        binding.btnObjRotate.setOnClickListener {
            val v = selectedObjView ?: return@setOnClickListener
            v.obj.rotationDeg = (v.obj.rotationDeg + 90f) % 360f
            v.refreshAppearance()
            markUnsaved()
        }
        binding.btnObjFront.setOnClickListener {
            val v = selectedObjView ?: return@setOnClickListener
            v.bringToFront(); objectViews.remove(v); objectViews.add(v); markUnsaved()
        }
        binding.btnObjBack.setOnClickListener {
            val v = selectedObjView ?: return@setOnClickListener
            binding.floatingOverlayContainer.removeView(v)
            binding.floatingOverlayContainer.addView(v, 0)
            objectViews.remove(v); objectViews.add(0, v); markUnsaved()
        }
        binding.btnObjDuplicate.setOnClickListener {
            val v = selectedObjView ?: return@setOnClickListener
            val copy = v.obj.copy(id = UUID.randomUUID().toString(), xDp = v.obj.xDp + 16f, yDp = v.obj.yDp + 16f)
            selectObjectView(addObjectViewToCanvas(copy))
            markUnsaved()
        }
        binding.btnObjDelete.setOnClickListener {
            val v = selectedObjView ?: return@setOnClickListener
            binding.floatingOverlayContainer.removeView(v)
            objectViews.remove(v)
            clearObjectSelection()
            markUnsaved()
        }
        binding.btnObjDone.setOnClickListener { clearObjectSelection() }
    }

    private fun showEditObjectTextDialog(target: FloatingObjectView) {
        val input = EditText(this).apply {
            setText(target.obj.text)
            setPadding(dpToPx(18), dpToPx(14), dpToPx(18), dpToPx(10))
        }
        AlertDialog.Builder(this)
            .setTitle("Edit Box Text")
            .setView(input)
            .setPositiveButton("Update") { _, _ ->
                target.obj.text = input.text.toString()
                target.refreshAppearance()
                markUnsaved()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // =========================================================================
    // INK DRAWING MODE (DRAW TAB)
    // =========================================================================

    private fun setDrawingMode(enabled: Boolean) {
        isDrawingMode = enabled
        binding.inkCanvasView.isDrawingEnabled = enabled
        if (enabled) {
            clearObjectSelection()
            hideKeyboard()
            collapseRibbon()
            binding.quickRibbon.visibility = View.GONE
            binding.drawActionBar.visibility = View.VISIBLE
            updateInkToolButtons()
            Toast.makeText(this, "Draw Mode ON — draw with your finger or stylus", Toast.LENGTH_SHORT).show()
        } else {
            binding.drawActionBar.visibility = View.GONE
            if (!isReadOnlyMode) binding.quickRibbon.visibility = View.VISIBLE
        }
    }

    private fun setupDrawActionBar() {
        binding.btnInkPen.setOnClickListener { binding.inkCanvasView.currentTool = InkCanvasView.Tool.PEN; updateInkToolButtons() }
        binding.btnInkHighlighter.setOnClickListener { binding.inkCanvasView.currentTool = InkCanvasView.Tool.HIGHLIGHTER; updateInkToolButtons() }
        binding.btnInkEraser.setOnClickListener { binding.inkCanvasView.currentTool = InkCanvasView.Tool.ERASER; updateInkToolButtons() }
        binding.btnInkUndo.setOnClickListener { binding.inkCanvasView.undoStroke() }
        binding.btnInkSizeCycle.setOnClickListener {
            val sizes = listOf(0.5f, 1f, 2f, 3.5f, 6f)
            val next = sizes[(sizes.indexOfFirst { kotlin.math.abs(it - binding.inkCanvasView.strokeWidthMm) < 0.2f } + 1) % sizes.size]
            binding.inkCanvasView.strokeWidthMm = next
            binding.btnInkSizeCycle.text = "$next mm"
        }
        binding.btnInkDone.setOnClickListener { setDrawingMode(false) }
    }

    private fun updateInkToolButtons() {
        val tool = binding.inkCanvasView.currentTool
        binding.btnInkPen.isSelected = tool == InkCanvasView.Tool.PEN
        binding.btnInkHighlighter.isSelected = tool == InkCanvasView.Tool.HIGHLIGHTER
        binding.btnInkEraser.isSelected = tool == InkCanvasView.Tool.ERASER
    }

    // =========================================================================
    // INTERACTIVE TABLES
    // =========================================================================

    private fun showInsertTableDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dpToPx(20), dpToPx(14), dpToPx(20), dpToPx(8))
        }
        val etRows = EditText(this).apply {
            hint = "Rows"; setText("3"); inputType = InputType.TYPE_CLASS_NUMBER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val etCols = EditText(this).apply {
            hint = "Cols"; setText("3"); inputType = InputType.TYPE_CLASS_NUMBER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        container.addView(etRows); container.addView(etCols)
        AlertDialog.Builder(this)
            .setTitle("Insert Table")
            .setView(container)
            .setPositiveButton("Insert") { _, _ ->
                val r = etRows.text.toString().toIntOrNull()?.coerceIn(1, 12) ?: 3
                val c = etCols.text.toString().toIntOrNull()?.coerceIn(1, 8) ?: 3
                val rows = MutableList(r) { ri -> MutableList(c) { ci -> if (ri == 0) "Col ${ci + 1}" else "" } }
                addTableToCanvas(DocumentTable(UUID.randomUUID().toString(), rows))
                markUnsaved()
                logEdit("Inserted ${r}×${c} table")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun addTableToCanvas(table: DocumentTable) {
        val tv = DocumentTableView(
            context = this,
            table = table,
            onChanged = { markUnsaved() },
            onDeleteRequested = { viewToRemove ->
                binding.tablesContainer.removeView(viewToRemove)
                tableViews.remove(viewToRemove)
                markUnsaved()
                logEdit("Deleted table")
            }
        )
        tableViews.add(tv)
        binding.tablesContainer.addView(tv)
    }

    // =========================================================================
    // QUICK RIBBON & FULL 6-TAB MS WORD RIBBON
    // =========================================================================

    private fun setupQuickRibbon() {
        binding.btnBold.setOnClickListener { runEdit { RichTextHelper.toggleBold(binding.etDocument, activeFormat) } }
        binding.btnItalic.setOnClickListener { runEdit { RichTextHelper.toggleItalic(binding.etDocument, activeFormat) } }
        binding.btnUnderline.setOnClickListener { runEdit { RichTextHelper.toggleUnderline(binding.etDocument, activeFormat) } }
        binding.btnStrike.setOnClickListener { runEdit { RichTextHelper.toggleStrike(binding.etDocument, activeFormat) } }
        binding.btnHighlightQuick.setOnClickListener {
            val col = if (activeFormat.highlightColor == null) Color.parseColor("#FFF59D") else null
            runEdit { RichTextHelper.applyHighlightColor(binding.etDocument, col, activeFormat) }
        }
        binding.btnColorQuick.setOnClickListener {
            val col = if (activeFormat.textColor == null) Color.parseColor("#185ABD") else null
            runEdit { RichTextHelper.applyTextColor(binding.etDocument, col, activeFormat) }
        }
        binding.btnBulletList.setOnClickListener { runEdit { RichTextHelper.toggleBulletList(binding.etDocument) } }
        binding.btnNumberedList.setOnClickListener { runEdit { RichTextHelper.toggleNumberedList(binding.etDocument) } }
        binding.btnQuickPhoto.setOnClickListener { pickPhotoLauncher.launch("image/*") }
        binding.btnQuickTable.setOnClickListener { showInsertTableDialog() }
        binding.btnQuickComment.setOnClickListener { showAddCommentDialog() }
        binding.btnClearFormatQuick.setOnClickListener { runEdit { RichTextHelper.clearFormatting(binding.etDocument, activeFormat) } }

        binding.btnExpandRibbon.setOnClickListener {
            if (isRibbonExpanded) collapseRibbon() else expandRibbon("HOME")
        }
    }

    private fun expandRibbon(tab: String = "HOME") {
        hideKeyboard()
        isRibbonExpanded = true
        binding.wordRibbon.root.visibility = View.VISIBLE
        binding.btnExpandRibbon.setImageResource(R.drawable.ic_expand_down)
        switchRibbonTab(tab)
    }

    private fun collapseRibbon() {
        isRibbonExpanded = false
        binding.wordRibbon.root.visibility = View.GONE
        binding.btnExpandRibbon.setImageResource(R.drawable.ic_expand_up)
    }

    private fun switchRibbonTab(tab: String) {
        val r = binding.wordRibbon
        r.panelHome.visibility = if (tab == "HOME") View.VISIBLE else View.GONE
        r.panelInsert.visibility = if (tab == "INSERT") View.VISIBLE else View.GONE
        r.panelDraw.visibility = if (tab == "DRAW") View.VISIBLE else View.GONE
        r.panelLayout.visibility = if (tab == "LAYOUT") View.VISIBLE else View.GONE
        r.panelReview.visibility = if (tab == "REVIEW") View.VISIBLE else View.GONE
        r.panelView.visibility = if (tab == "VIEW") View.VISIBLE else View.GONE

        val tabs = listOf(
            "HOME" to r.tabBtnHome, "INSERT" to r.tabBtnInsert, "DRAW" to r.tabBtnDraw,
            "LAYOUT" to r.tabBtnLayout, "REVIEW" to r.tabBtnReview, "VIEW" to r.tabBtnView
        )
        for ((key, tv) in tabs) {
            val active = (key == tab)
            tv.setTextColor(ContextCompat.getColor(this, if (active) R.color.word_blue else R.color.text_secondary))
            tv.setBackgroundResource(if (active) R.drawable.bg_tab_indicator else 0)
        }
    }

    private fun setupWordRibbonTabs() {
        val r = binding.wordRibbon
        r.tabBtnHome.setOnClickListener { switchRibbonTab("HOME") }
        r.tabBtnInsert.setOnClickListener { switchRibbonTab("INSERT") }
        r.tabBtnDraw.setOnClickListener { switchRibbonTab("DRAW") }
        r.tabBtnLayout.setOnClickListener { switchRibbonTab("LAYOUT") }
        r.tabBtnReview.setOnClickListener { switchRibbonTab("REVIEW") }
        r.tabBtnView.setOnClickListener { switchRibbonTab("VIEW") }

        // --- HOME TAB ---
        r.btnHomeCut.setOnClickListener { clipboardAction("cut") }
        r.btnHomeCopy.setOnClickListener { clipboardAction("copy") }
        r.btnHomePaste.setOnClickListener { clipboardAction("paste") }
        r.btnHomeSelectAll.setOnClickListener { clipboardAction("all") }

        r.spinnerFontFamily.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, fontLabels)
        r.spinnerFontFamily.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            var init = false
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (!init) { init = true; return }
                runEdit { RichTextHelper.applyFontFamily(binding.etDocument, fontFamilies[pos], activeFormat) }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        r.btnFontDecrease.setOnClickListener {
            val n = (activeFormat.fontSizeSp - 2).coerceAtLeast(8)
            runEdit { RichTextHelper.applyFontSize(binding.etDocument, n, activeFormat) }
            r.tvFontSize.text = "$n pt"
        }
        r.btnFontIncrease.setOnClickListener {
            val n = (activeFormat.fontSizeSp + 2).coerceAtMost(72)
            runEdit { RichTextHelper.applyFontSize(binding.etDocument, n, activeFormat) }
            r.tvFontSize.text = "$n pt"
        }
        r.btnHomeBold.setOnClickListener { runEdit { RichTextHelper.toggleBold(binding.etDocument, activeFormat) } }
        r.btnHomeItalic.setOnClickListener { runEdit { RichTextHelper.toggleItalic(binding.etDocument, activeFormat) } }
        r.btnHomeUnderline.setOnClickListener { runEdit { RichTextHelper.toggleUnderline(binding.etDocument, activeFormat) } }
        r.btnHomeStrike.setOnClickListener { runEdit { RichTextHelper.toggleStrike(binding.etDocument, activeFormat) } }
        r.btnHomeSubscript.setOnClickListener { runEdit { RichTextHelper.toggleSubscript(binding.etDocument, activeFormat) } }
        r.btnHomeSuperscript.setOnClickListener { runEdit { RichTextHelper.toggleSuperscript(binding.etDocument, activeFormat) } }
        r.btnHomeChangeCase.setOnClickListener { showChangeCaseDialog() }
        r.btnHomeClearFmt.setOnClickListener { runEdit { RichTextHelper.clearFormatting(binding.etDocument, activeFormat) } }

        populateSwatches(r.fontColorPalette, textPalette) { col ->
            runEdit { RichTextHelper.applyTextColor(binding.etDocument, col, activeFormat) }
        }
        populateSwatches(r.highlightColorPalette, highlightPalette) { col ->
            runEdit { RichTextHelper.applyHighlightColor(binding.etDocument, col, activeFormat) }
        }

        r.btnHomeAlignLeft.setOnClickListener { runEdit { RichTextHelper.applyAlignment(binding.etDocument, Layout.Alignment.ALIGN_NORMAL, activeFormat) } }
        r.btnHomeAlignCenter.setOnClickListener { runEdit { RichTextHelper.applyAlignment(binding.etDocument, Layout.Alignment.ALIGN_CENTER, activeFormat) } }
        r.btnHomeAlignRight.setOnClickListener { runEdit { RichTextHelper.applyAlignment(binding.etDocument, Layout.Alignment.ALIGN_OPPOSITE, activeFormat) } }
        r.btnHomeAlignJustify.setOnClickListener { runEdit { RichTextHelper.applyAlignment(binding.etDocument, Layout.Alignment.ALIGN_NORMAL, activeFormat) } }
        r.btnHomeBullet.setOnClickListener { runEdit { RichTextHelper.toggleBulletList(binding.etDocument) } }
        r.btnHomeNumbered.setOnClickListener { runEdit { RichTextHelper.toggleNumberedList(binding.etDocument) } }
        r.btnIndentDec.setOnClickListener { runEdit { RichTextHelper.decreaseIndent(binding.etDocument) } }
        r.btnIndentInc.setOnClickListener { runEdit { RichTextHelper.increaseIndent(binding.etDocument) } }
        r.btnLineSpacing.setOnClickListener {
            val sp = listOf(1.0f, 1.15f, 1.25f, 1.5f, 2.0f, 2.5f)
            val next = sp[(sp.indexOfFirst { kotlin.math.abs(it - lineSpacingMultiplier) < 0.05f } + 1) % sp.size]
            lineSpacingMultiplier = next
            binding.etDocument.setLineSpacing(0f, next)
            r.btnLineSpacing.text = "Line: ${next}x"
        }

        r.btnStyleNormal.setOnClickListener { runEdit { RichTextHelper.applyQuickStyle(binding.etDocument, "Normal", activeFormat) } }
        r.btnStyleNoSpace.setOnClickListener { runEdit { RichTextHelper.applyQuickStyle(binding.etDocument, "No Spacing", activeFormat) } }
        r.btnStyleTitle.setOnClickListener { runEdit { RichTextHelper.applyQuickStyle(binding.etDocument, "Title", activeFormat) } }
        r.btnStyleSubtitle.setOnClickListener { runEdit { RichTextHelper.applyQuickStyle(binding.etDocument, "Subtitle", activeFormat) } }
        r.btnStyleH1.setOnClickListener { runEdit { RichTextHelper.applyQuickStyle(binding.etDocument, "Heading 1", activeFormat) } }
        r.btnStyleH2.setOnClickListener { runEdit { RichTextHelper.applyQuickStyle(binding.etDocument, "Heading 2", activeFormat) } }
        r.btnStyleH3.setOnClickListener { runEdit { RichTextHelper.applyQuickStyle(binding.etDocument, "Heading 3", activeFormat) } }
        r.btnStyleQuote.setOnClickListener { runEdit { RichTextHelper.applyQuickStyle(binding.etDocument, "Quote", activeFormat) } }
        r.btnStyleIntenseQuote.setOnClickListener { runEdit { RichTextHelper.applyQuickStyle(binding.etDocument, "Intense Quote", activeFormat) } }

        // --- INSERT TAB ---
        r.btnInsBlankPage.setOnClickListener { insertAtCursor("\n--- PAGE BREAK ---\n\n") }
        r.btnInsPageBreak.setOnClickListener { insertAtCursor("\n--- PAGE BREAK ---\n") }
        r.btnInsTable.setOnClickListener { showInsertTableDialog() }
        r.btnInsDivider.setOnClickListener { insertAtCursor("\n────────────────────────────\n") }
        r.btnInsPhotoGallery.setOnClickListener { pickPhotoLauncher.launch("image/*") }
        r.btnInsPhotoCamera.setOnClickListener { captureCameraLauncher.launch(null) }
        r.btnInsTextBox.setOnClickListener { insertShapeOrTextBox(FloatingObjType.TEXT_BOX) }
        r.btnShapeRect.setOnClickListener { insertShapeOrTextBox(FloatingObjType.SHAPE_RECT) }
        r.btnShapeRoundRect.setOnClickListener { insertShapeOrTextBox(FloatingObjType.SHAPE_ROUND_RECT) }
        r.btnShapeCircle.setOnClickListener { insertShapeOrTextBox(FloatingObjType.SHAPE_CIRCLE) }
        r.btnShapeArrow.setOnClickListener { insertShapeOrTextBox(FloatingObjType.SHAPE_ARROW) }
        r.btnShapeLine.setOnClickListener { insertShapeOrTextBox(FloatingObjType.SHAPE_LINE) }
        r.btnShapeBadge.setOnClickListener { insertShapeOrTextBox(FloatingObjType.SHAPE_BADGE) }
        r.btnInsHyperlink.setOnClickListener { showInsertLinkDialog() }
        r.btnInsComment.setOnClickListener { showAddCommentDialog() }
        r.btnInsHeader.setOnClickListener { showHeaderFooterDialog(isHeader = true) }
        r.btnInsFooter.setOnClickListener { showHeaderFooterDialog(isHeader = false) }
        r.btnInsPageNumber.setOnClickListener {
            pageConfig.showPageNumbers = !pageConfig.showPageNumbers
            updateHeaderFooterViews()
            markUnsaved()
            Toast.makeText(this, if (pageConfig.showPageNumbers) "Page numbers ON" else "Page numbers OFF", Toast.LENGTH_SHORT).show()
        }
        r.btnInsDate.setOnClickListener {
            insertAtCursor(SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date()))
        }
        r.btnInsCheckbox.setOnClickListener { insertAtCursor("☐ ") }
        r.btnInsSymbol.setOnClickListener { showSymbolPickerDialog() }

        // --- DRAW TAB ---
        r.btnDrawToggleMode.setOnClickListener { setDrawingMode(true) }
        r.btnDrawPen.setOnClickListener { binding.inkCanvasView.currentTool = InkCanvasView.Tool.PEN; setDrawingMode(true) }
        r.btnDrawHighlighter.setOnClickListener { binding.inkCanvasView.currentTool = InkCanvasView.Tool.HIGHLIGHTER; setDrawingMode(true) }
        r.btnDrawEraser.setOnClickListener { binding.inkCanvasView.currentTool = InkCanvasView.Tool.ERASER; setDrawingMode(true) }
        r.btnInkW1.setOnClickListener { binding.inkCanvasView.strokeWidthMm = 0.5f; binding.btnInkSizeCycle.text = "0.5 mm" }
        r.btnInkW2.setOnClickListener { binding.inkCanvasView.strokeWidthMm = 1f; binding.btnInkSizeCycle.text = "1 mm" }
        r.btnInkW3.setOnClickListener { binding.inkCanvasView.strokeWidthMm = 2f; binding.btnInkSizeCycle.text = "2 mm" }
        r.btnInkW4.setOnClickListener { binding.inkCanvasView.strokeWidthMm = 3.5f; binding.btnInkSizeCycle.text = "3.5 mm" }
        r.btnInkW5.setOnClickListener { binding.inkCanvasView.strokeWidthMm = 6f; binding.btnInkSizeCycle.text = "6 mm" }
        populateSwatches(r.inkColorPalette, inkPalette) { col ->
            if (col != null) binding.inkCanvasView.inkColor = col
        }
        r.btnDrawUndo.setOnClickListener { binding.inkCanvasView.undoStroke() }
        r.btnDrawRedo.setOnClickListener { binding.inkCanvasView.redoStroke() }
        r.btnDrawClear.setOnClickListener { binding.inkCanvasView.clearAll() }

        // --- LAYOUT TAB ---
        r.btnMarginNormal.setOnClickListener { pageConfig.marginPreset = MarginPreset.NORMAL; applyLayoutMetrics(); markUnsaved() }
        r.btnMarginNarrow.setOnClickListener { pageConfig.marginPreset = MarginPreset.NARROW; applyLayoutMetrics(); markUnsaved() }
        r.btnMarginModerate.setOnClickListener { pageConfig.marginPreset = MarginPreset.MODERATE; applyLayoutMetrics(); markUnsaved() }
        r.btnMarginWide.setOnClickListener { pageConfig.marginPreset = MarginPreset.WIDE; applyLayoutMetrics(); markUnsaved() }
        r.btnOrientPortrait.setOnClickListener { pageConfig.isLandscape = false; applyLayoutMetrics(); markUnsaved() }
        r.btnOrientLandscape.setOnClickListener { pageConfig.isLandscape = true; applyLayoutMetrics(); markUnsaved() }
        r.btnSizeA4.setOnClickListener { pageConfig.paperSize = PaperSize.A4; applyLayoutMetrics(); markUnsaved() }
        r.btnSizeLetter.setOnClickListener { pageConfig.paperSize = PaperSize.LETTER; applyLayoutMetrics(); markUnsaved() }
        r.btnSizeLegal.setOnClickListener { pageConfig.paperSize = PaperSize.LEGAL; applyLayoutMetrics(); markUnsaved() }
        r.btnSizeA5.setOnClickListener { pageConfig.paperSize = PaperSize.A5; applyLayoutMetrics(); markUnsaved() }
        r.btnSizeA3.setOnClickListener { pageConfig.paperSize = PaperSize.A3; applyLayoutMetrics(); markUnsaved() }
        populateSwatches(r.pageColorPalette, pageColorPalette) { col ->
            if (col != null) { pageConfig.pageColor = col; applyLayoutMetrics(); markUnsaved() }
        }

        // --- REVIEW TAB ---
        r.btnRevSpellCheck.setOnClickListener {
            appSettings.spellCheckEnabled = !appSettings.spellCheckEnabled
            applySpellCheckSetting(appSettings.spellCheckEnabled)
            r.btnRevSpellCheck.text = "Spell Check: ${if (appSettings.spellCheckEnabled) "ON" else "OFF"}"
        }
        r.btnRevReadAloud.setOnClickListener { startReadAloud() }
        r.btnRevWordCount.setOnClickListener { showWordCountDialog() }
        r.btnRevFind.setOnClickListener { collapseRibbon(); toggleFindBar() }
        r.btnRevNewComment.setOnClickListener { showAddCommentDialog() }
        r.btnRevViewComments.setOnClickListener { showCommentsDialog() }
        r.btnRevEditLog.setOnClickListener { showEditLogDialog() }

        // --- VIEW TAB ---
        r.btnViewPrint.setOnClickListener { isPrintLayout = true; applyLayoutMetrics() }
        r.btnViewMobile.setOnClickListener { isPrintLayout = false; applyLayoutMetrics() }
        r.btnViewReadMode.setOnClickListener { collapseRibbon(); toggleReadOnlyMode() }
        r.btnViewRuler.setOnClickListener {
            pageConfig.showRuler = !pageConfig.showRuler
            r.btnViewRuler.text = "Ruler: ${if (pageConfig.showRuler) "ON" else "OFF"}"
            applyLayoutMetrics()
        }
        r.btnViewPageBreaks.setOnClickListener {
            pageConfig.showPageBreaks = !pageConfig.showPageBreaks
            r.btnViewPageBreaks.text = "Page Breaks: ${if (pageConfig.showPageBreaks) "ON" else "OFF"}"
            applyLayoutMetrics()
        }
        r.btnViewDarkCanvas.setOnClickListener { isDarkCanvas = !isDarkCanvas; applyDarkCanvasVisuals() }
        r.btnZoom75.setOnClickListener { zoomScale = 0.75f; applyLayoutMetrics() }
        r.btnZoom100.setOnClickListener { zoomScale = 1.0f; applyLayoutMetrics() }
        r.btnZoom125.setOnClickListener { zoomScale = 1.25f; applyLayoutMetrics() }
        r.btnZoom150.setOnClickListener { zoomScale = 1.5f; applyLayoutMetrics() }
        r.btnZoom200.setOnClickListener { zoomScale = 2.0f; applyLayoutMetrics() }
        r.btnViewPrintPdf.setOnClickListener { exportAsPdf() }
        r.btnViewShareDocx.setOnClickListener { shareDocumentDocx() }
    }

    private fun populateSwatches(container: LinearLayout, palette: List<Pair<Int?, String>>, onPick: (Int?) -> Unit) {
        container.removeAllViews()
        val size = dpToPx(30)
        for ((colorVal, hex) in palette) {
            val tv = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(size, size).apply { marginEnd = dpToPx(8) }
                gravity = Gravity.CENTER
                text = if (colorVal == null) "×" else ""
                setTextColor(Color.parseColor("#5F6368"))
                textSize = 14f
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor(hex))
                    setStroke(dpToPx(1), Color.parseColor("#B0BEC5"))
                }
                setOnClickListener { onPick(colorVal) }
            }
            container.addView(tv)
        }
    }

    // =========================================================================
    // DIALOGS (CHANGE CASE, LINK, HEADER/FOOTER, COMMENTS, SYMBOLS, STATS)
    // =========================================================================

    private fun showChangeCaseDialog() {
        val modes = arrayOf("Sentence case", "lowercase", "UPPERCASE", "Capitalize Each Word", "tOGGLE cASE")
        AlertDialog.Builder(this)
            .setTitle("Change Case")
            .setItems(modes) { _, which ->
                val ok = RichTextHelper.applyChangeCase(binding.etDocument, modes[which])
                if (!ok) Toast.makeText(this, "Select text first to change case", Toast.LENGTH_SHORT).show()
                else { markUnsaved(); recordUndoState() }
            }
            .show()
    }

    private fun showInsertLinkDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(18), dpToPx(12), dpToPx(18), dpToPx(6))
        }
        val etLabel = EditText(this).apply { hint = "Display text (e.g. Portfolio)" }
        val etUrl = EditText(this).apply { hint = "https://example.com" }
        box.addView(etLabel); box.addView(etUrl)
        AlertDialog.Builder(this)
            .setTitle("Insert Hyperlink")
            .setView(box)
            .setPositiveButton("Insert") { _, _ ->
                val url = etUrl.text.toString().trim()
                if (url.isNotEmpty()) {
                    RichTextHelper.applyHyperlink(binding.etDocument, etLabel.text.toString(), url)
                    markUnsaved(); recordUndoState()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showHeaderFooterDialog(isHeader: Boolean) {
        val input = EditText(this).apply {
            setText(if (isHeader) pageConfig.headerText else pageConfig.footerText)
            setPadding(dpToPx(18), dpToPx(14), dpToPx(18), dpToPx(10))
        }
        AlertDialog.Builder(this)
            .setTitle(if (isHeader) "Edit Header" else "Edit Footer")
            .setView(input)
            .setPositiveButton("Apply") { _, _ ->
                if (isHeader) pageConfig.headerText = input.text.toString().trim()
                else pageConfig.footerText = input.text.toString().trim()
                updateHeaderFooterViews()
                markUnsaved()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSymbolPickerDialog() {
        val symbols = arrayOf("©", "®", "™", "₹", "€", "£", "°", "±", "×", "÷", "√", "∞", "≈", "≠", "≤", "≥", "α", "β", "γ", "Δ", "θ", "π", "Ω", "→", "←", "↔", "✓", "☐", "★", "§")
        AlertDialog.Builder(this)
            .setTitle("Insert Symbol")
            .setItems(symbols) { _, idx -> insertAtCursor(symbols[idx]) }
            .show()
    }

    private fun showAddCommentDialog() {
        val (s, e) = RichTextHelper.selectionRange(binding.etDocument)
        val snippet = if (e > s) binding.etDocument.text.substring(s, minOf(e, s + 40)) else ""
        val input = EditText(this).apply {
            hint = "Write a review comment…"
            setPadding(dpToPx(18), dpToPx(14), dpToPx(18), dpToPx(10))
        }
        AlertDialog.Builder(this)
            .setTitle(if (snippet.isNotEmpty()) "Comment on \"$snippet\"" else "Add Comment")
            .setView(input)
            .setPositiveButton("Post") { _, _ ->
                val txt = input.text.toString().trim()
                if (txt.isNotEmpty()) {
                    commentsList.add(DocumentComment(UUID.randomUUID().toString(), "Me", txt, snippet))
                    binding.wordRibbon.btnRevViewComments.text = "Comments (${commentsList.size})"
                    markUnsaved()
                    logEdit("Added comment")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showCommentsDialog() {
        if (commentsList.isEmpty()) {
            Toast.makeText(this, "No comments yet", Toast.LENGTH_SHORT).show()
            return
        }
        val items = commentsList.map { c ->
            "${if (c.resolved) "✓ " else ""}${c.text}${if (c.snippet.isNotBlank()) "  [\"${c.snippet}\"]" else ""}"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Comments (${commentsList.size}) — tap to delete")
            .setItems(items) { _, idx ->
                commentsList.removeAt(idx)
                binding.wordRibbon.btnRevViewComments.text = "Comments (${commentsList.size})"
                markUnsaved()
            }
            .setPositiveButton("Close", null)
            .show()
    }

    private fun showEditLogDialog() {
        val msg = if (editLog.isEmpty()) "No session edits recorded yet."
        else editLog.takeLast(20).reversed().joinToString("\n") { "${it.timeText} — ${it.description}" }
        AlertDialog.Builder(this).setTitle("Session Edit Log").setMessage(msg).setPositiveButton("OK", null).show()
    }

    private fun showWordCountDialog() {
        val txt = binding.etDocument.text?.toString().orEmpty()
        val words = if (txt.isBlank()) 0 else txt.trim().split(Regex("\\s+")).size
        val chars = txt.length
        val charsNoSpace = txt.count { !it.isWhitespace() }
        val paras = if (txt.isEmpty()) 0 else txt.split("\n").count { it.isNotBlank() }
        val readMin = maxOf(1, (words / 200.0).roundToInt())
        AlertDialog.Builder(this)
            .setTitle("Document Statistics")
            .setMessage(
                "Words: $words\nCharacters (with spaces): $chars\nCharacters (no spaces): $charsNoSpace\n" +
                    "Paragraphs: $paras\nTables: ${tableViews.size}\nPhotos/Shapes/Boxes: ${objectViews.size}\n" +
                    "Comments: ${commentsList.size}\nEstimated read time: ~$readMin min"
            )
            .setPositiveButton("OK", null)
            .show()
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
                    currentDocName = ensureDocx(entered)
                    binding.tvDocTitle.text = currentDocName
                    markUnsaved()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // =========================================================================
    // LOAD, SAVE, AUTO-SAVE DRAFT, SHARE & PDF EXPORT
    // =========================================================================

    private fun loadInitialDocument() {
        val incomingUri = intent.data ?: intent.getStringExtra(EXTRA_URI)?.let { Uri.parse(it) }
        val draftPath = intent.getStringExtra(EXTRA_DRAFT_PATH)

        when {
            incomingUri != null -> {
                currentUri = incomingUri
                currentDocName = queryDisplayName(incomingUri) ?: "Document.docx"
                binding.tvDocTitle.text = currentDocName
                binding.tvSaveStatus.text = "Opening…"
                lifecycleScope.launch {
                    val loaded = withContext(Dispatchers.IO) {
                        try { contentResolver.openInputStream(incomingUri)?.use { DocxEngine.readDocx(it) } }
                        catch (_: Exception) { null }
                    }
                    if (loaded != null) {
                        applyLoadedDocument(loaded)
                        recentDocsManager.addOrUpdate(incomingUri.toString(), currentDocName)
                    } else {
                        Toast.makeText(this@EditorActivity, "Could not open file; started blank.", Toast.LENGTH_LONG).show()
                        recordUndoState()
                    }
                }
            }
            draftPath != null -> {
                val f = File(draftPath)
                currentDraftFile = f
                currentDocName = intent.getStringExtra(EXTRA_DOC_NAME) ?: f.name
                binding.tvDocTitle.text = currentDocName
                lifecycleScope.launch {
                    val loaded = withContext(Dispatchers.IO) {
                        try { FileInputStream(f).use { DocxEngine.readDocx(it) } } catch (_: Exception) { null }
                    }
                    if (loaded != null) applyLoadedDocument(loaded) else recordUndoState()
                }
            }
            else -> {
                val tplKey = intent.getStringExtra(EXTRA_TEMPLATE) ?: "blank"
                currentDocName = intent.getStringExtra(EXTRA_DOC_NAME) ?: "Document.docx"
                binding.tvDocTitle.text = currentDocName
                val tplDoc = DocxEngine.createTemplateDocument(tplKey, appSettings.defaultPaperSize)
                applyLoadedDocument(tplDoc)
                hasUnsavedChanges = tplKey != "blank"
                updateSaveIndicator()
            }
        }
    }

    private fun applyLoadedDocument(doc: DocxEngine.DocxDocument) {
        pageConfig = doc.pageConfig
        setEditorContentSilently(doc.text)

        binding.floatingOverlayContainer.removeAllViews()
        objectViews.clear()
        doc.objects.forEach { addObjectViewToCanvas(it) }

        binding.tablesContainer.removeAllViews()
        tableViews.clear()
        doc.tables.forEach { addTableToCanvas(it) }

        commentsList.clear()
        commentsList.addAll(doc.comments)
        binding.wordRibbon.btnRevViewComments.text = "Comments (${commentsList.size})"

        binding.inkCanvasView.setImportedInkBytes(doc.inkOverlayBytes)

        applyLayoutMetrics()
        hasUnsavedChanges = false
        updateSaveIndicator()
        updateWordCount()
        undoRedoManager.clear()
        recordUndoState()
    }

    private fun saveDocument() {
        clearObjectSelection()
        if (currentUri != null) saveToUri(currentUri!!)
        else saveAsDocxLauncher.launch(ensureDocx(currentDocName))
    }

    private fun saveToUri(uri: Uri) {
        val textSnap = SpannableStringBuilder(binding.etDocument.text)
        val objsSnap = objectViews.map { it.obj.copy() }
        val tablesSnap = tableViews.map { t -> t.table.copy(rows = t.table.rows.map { it.toMutableList() }.toMutableList()) }
        val commentsSnap = commentsList.toList()
        val inkSnap = binding.inkCanvasView.exportToPngBytes()
        val cfgSnap = pageConfig.copy()
        binding.tvSaveStatus.text = "Saving…"

        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        DocxEngine.writeDocx(textSnap, objsSnap, tablesSnap, commentsSnap, cfgSnap, inkSnap, out)
                    } ?: return@withContext false
                    true
                } catch (_: Exception) {
                    try {
                        contentResolver.openOutputStream(uri)?.use { out ->
                            DocxEngine.writeDocx(textSnap, objsSnap, tablesSnap, commentsSnap, cfgSnap, inkSnap, out)
                        } ?: return@withContext false
                        true
                    } catch (_: Exception) { false }
                }
            }
            if (ok) {
                hasUnsavedChanges = false
                recentDocsManager.addOrUpdate(uri.toString(), currentDocName)
                updateSaveIndicator()
                logEdit("Saved $currentDocName")
                Toast.makeText(this@EditorActivity, "Saved $currentDocName", Toast.LENGTH_SHORT).show()
            } else {
                saveAsDocxLauncher.launch(ensureDocx(currentDocName))
            }
        }
    }

    private fun saveLocalDraftSilently() {
        if (!appSettings.autoSaveEnabled || !hasUnsavedChanges) return
        val draftsDir = File(filesDir, "drafts").apply { mkdirs() }
        val file = currentDraftFile ?: File(draftsDir, ensureDocx(currentDocName)).also { currentDraftFile = it }
        val textSnap = SpannableStringBuilder(binding.etDocument.text)
        val objsSnap = objectViews.map { it.obj.copy() }
        val tablesSnap = tableViews.map { t -> t.table.copy(rows = t.table.rows.map { it.toMutableList() }.toMutableList()) }
        val commentsSnap = commentsList.toList()
        val inkSnap = binding.inkCanvasView.exportToPngBytes()
        val cfgSnap = pageConfig.copy()
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                FileOutputStream(file).use { out ->
                    DocxEngine.writeDocx(textSnap, objsSnap, tablesSnap, commentsSnap, cfgSnap, inkSnap, out)
                }
                recentDocsManager.addOrUpdate(file.absolutePath, file.name, isLocalDraft = true)
            } catch (_: Exception) {}
        }
    }

    private fun shareDocumentDocx() {
        clearObjectSelection()
        val shareDir = File(cacheDir, "shared").apply { mkdirs() }
        val outFile = File(shareDir, ensureDocx(currentDocName))
        val textSnap = SpannableStringBuilder(binding.etDocument.text)
        val objsSnap = objectViews.map { it.obj.copy() }
        val tablesSnap = tableViews.map { t -> t.table.copy(rows = t.table.rows.map { it.toMutableList() }.toMutableList()) }
        val commentsSnap = commentsList.toList()
        val inkSnap = binding.inkCanvasView.exportToPngBytes()
        val cfgSnap = pageConfig.copy()

        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    FileOutputStream(outFile).use { out ->
                        DocxEngine.writeDocx(textSnap, objsSnap, tablesSnap, commentsSnap, cfgSnap, inkSnap, out)
                    }
                    true
                } catch (_: Exception) { false }
            }
            if (ok) {
                val uri = FileProvider.getUriForFile(this@EditorActivity, "$packageName.fileprovider", outFile)
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(sendIntent, "Share Word Document"))
            } else {
                Toast.makeText(this@EditorActivity, "Share failed", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun exportPlainText(uri: Uri) {
        val plain = binding.etDocument.text?.toString().orEmpty()
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try { contentResolver.openOutputStream(uri)?.use { it.write(plain.toByteArray(Charsets.UTF_8)) }; true }
                catch (_: Exception) { false }
            }
            Toast.makeText(this@EditorActivity, if (ok) "Exported .txt!" else "Export failed", Toast.LENGTH_SHORT).show()
        }
    }

    private fun exportAsPdf() {
        clearObjectSelection()
        val objsSnap = objectViews.map { it.obj.copy() }
        val tablesSnap = tableViews.map { t -> t.table }
        val inkSnap = binding.inkCanvasView.exportToPngBytes()
        val d = resources.displayMetrics.density
        val renderedW = (binding.pageContainer.width / d).takeIf { it > 60f } ?: 360f
        val html = DocxEngine.toPrintableHtml(binding.etDocument.text, objsSnap, tablesSnap, pageConfig, inkSnap, currentDocName, renderedW)
        val wv = WebView(this)
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                val pm = getSystemService(Context.PRINT_SERVICE) as PrintManager
                val job = currentDocName.removeSuffix(".docx")
                val baseMedia = when (pageConfig.paperSize) {
                    PaperSize.A4 -> PrintAttributes.MediaSize.ISO_A4
                    PaperSize.LETTER -> PrintAttributes.MediaSize.NA_LETTER
                    PaperSize.LEGAL -> PrintAttributes.MediaSize.NA_LEGAL
                    PaperSize.A5 -> PrintAttributes.MediaSize.ISO_A5
                    PaperSize.A3 -> PrintAttributes.MediaSize.ISO_A3
                }
                val finalMedia = if (pageConfig.isLandscape) baseMedia.asLandscape() else baseMedia.asPortrait()
                val attrs = PrintAttributes.Builder()
                    .setMediaSize(finalMedia)
                    .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                    .build()
                pm.print(job, view.createPrintDocumentAdapter(job), attrs)
                printWebView = null
            }
        }
        wv.loadDataWithBaseURL(null, html, "text/HTML", "UTF-8", null)
        printWebView = wv
    }

    // =========================================================================
    // HELPERS
    // =========================================================================

    private fun runEdit(action: () -> Unit) {
        if (isReadOnlyMode) { Toast.makeText(this, "Switch to Edit Mode to format", Toast.LENGTH_SHORT).show(); return }
        isInternalChange = true
        try { action() } finally { isInternalChange = false }
        markUnsaved()
        recordUndoState()
        updateRibbonHighlights()
    }

    private fun insertAtCursor(str: String) {
        if (isReadOnlyMode) return
        val ed = binding.etDocument.text ?: return
        val (s, e) = RichTextHelper.selectionRange(binding.etDocument)
        ed.replace(s, e, str)
    }

    private fun refreshRibbonState() {
        val f = RichTextHelper.inspectAtCursor(binding.etDocument)
        activeFormat.isBold = f.isBold; activeFormat.isItalic = f.isItalic
        activeFormat.isUnderline = f.isUnderline; activeFormat.isStrike = f.isStrike
        activeFormat.isSubscript = f.isSubscript; activeFormat.isSuperscript = f.isSuperscript
        activeFormat.fontSizeSp = f.fontSizeSp; activeFormat.textColor = f.textColor
        activeFormat.highlightColor = f.highlightColor; activeFormat.fontFamily = f.fontFamily
        activeFormat.alignment = f.alignment
        updateRibbonHighlights()
    }

    private fun updateRibbonHighlights() {
        binding.btnBold.isSelected = activeFormat.isBold
        binding.btnItalic.isSelected = activeFormat.isItalic
        binding.btnUnderline.isSelected = activeFormat.isUnderline
        binding.btnStrike.isSelected = activeFormat.isStrike
        binding.btnHighlightQuick.isSelected = activeFormat.highlightColor != null
        binding.btnColorQuick.isSelected = activeFormat.textColor != null

        val r = binding.wordRibbon
        r.btnHomeBold.isSelected = activeFormat.isBold
        r.btnHomeItalic.isSelected = activeFormat.isItalic
        r.btnHomeUnderline.isSelected = activeFormat.isUnderline
        r.btnHomeStrike.isSelected = activeFormat.isStrike
        r.btnHomeSubscript.isSelected = activeFormat.isSubscript
        r.btnHomeSuperscript.isSelected = activeFormat.isSuperscript
        r.tvFontSize.text = "${activeFormat.fontSizeSp} pt"
        r.btnHomeAlignLeft.isSelected = activeFormat.alignment == Layout.Alignment.ALIGN_NORMAL
        r.btnHomeAlignCenter.isSelected = activeFormat.alignment == Layout.Alignment.ALIGN_CENTER
        r.btnHomeAlignRight.isSelected = activeFormat.alignment == Layout.Alignment.ALIGN_OPPOSITE

        binding.btnUndo.alpha = if (undoRedoManager.canUndo()) 1.0f else 0.4f
        binding.btnRedo.alpha = if (undoRedoManager.canRedo()) 1.0f else 0.4f
    }

    private fun toggleReadOnlyMode() {
        isReadOnlyMode = !isReadOnlyMode
        clearObjectSelection()
        if (isDrawingMode) setDrawingMode(false)
        binding.etDocument.isFocusable = !isReadOnlyMode
        binding.etDocument.isFocusableInTouchMode = !isReadOnlyMode
        binding.etDocument.isCursorVisible = !isReadOnlyMode
        binding.quickRibbon.visibility = if (isReadOnlyMode) View.GONE else View.VISIBLE
        if (isReadOnlyMode) {
            hideKeyboard(); collapseRibbon()
            binding.btnReadMode.setImageResource(R.drawable.ic_edit)
        } else {
            binding.btnReadMode.setImageResource(R.drawable.ic_visibility)
            binding.etDocument.requestFocus()
        }
    }

    private fun applySpellCheckSetting(enabled: Boolean) {
        val base = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        binding.etDocument.inputType = if (enabled) base or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT else base or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    }

    private fun applyDarkCanvasVisuals() {
        val bgRes = if (isDarkCanvas) R.color.canvas_bg_dark else R.color.canvas_bg
        binding.docScrollView.setBackgroundColor(ContextCompat.getColor(this, bgRes))
        binding.docHorizontalScroll.setBackgroundColor(ContextCompat.getColor(this, bgRes))
        pageConfig.pageColor = if (isDarkCanvas) Color.parseColor("#20242A") else Color.WHITE
        applyLayoutMetrics()
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    isDrawingMode -> setDrawingMode(false)
                    selectedObjView != null -> clearObjectSelection()
                    isRibbonExpanded -> collapseRibbon()
                    else -> handleExit()
                }
            }
        })
    }

    private fun handleExit() {
        if (!hasUnsavedChanges) { finish(); return }
        AlertDialog.Builder(this)
            .setTitle("Unsaved Changes")
            .setMessage("Save changes to $currentDocName before closing?")
            .setPositiveButton("Save") { _, _ -> saveDocument() }
            .setNegativeButton("Discard") { _, _ -> finish() }
            .setNeutralButton("Cancel", null)
            .show()
    }

    private fun applySnapshot(snap: UndoRedoManager.Snapshot) {
        setEditorContentSilently(snap.content)
        val s = snap.selectionStart.coerceIn(0, binding.etDocument.length())
        val e = snap.selectionEnd.coerceIn(s, binding.etDocument.length())
        binding.etDocument.setSelection(s, e)
        markUnsaved(); updateWordCount(); refreshRibbonState()
    }

    private fun setEditorContentSilently(content: CharSequence) {
        isInternalChange = true
        try { binding.etDocument.setText(content) } finally { isInternalChange = false }
    }

    private fun recordUndoState() {
        val (s, e) = RichTextHelper.selectionRange(binding.etDocument)
        undoRedoManager.record(binding.etDocument.text, s, e)
        updateRibbonHighlights()
    }

    private fun markUnsaved() {
        hasUnsavedChanges = true
        updateSaveIndicator()
        autoSaveHandler.removeCallbacks(autoSaveRunnable)
        autoSaveHandler.postDelayed(autoSaveRunnable, 5000L)
    }

    private fun updateSaveIndicator() {
        binding.viewUnsavedDot.visibility = if (hasUnsavedChanges) View.VISIBLE else View.GONE
        binding.tvSaveStatus.text = if (hasUnsavedChanges) getString(R.string.unsaved) else getString(R.string.saved)
    }

    private fun updateWordCount() {
        val txt = binding.etDocument.text?.toString().orEmpty()
        val words = if (txt.isBlank()) 0 else txt.trim().split(Regex("\\s+")).size
        binding.tvWordCount.text = "$words words • ${txt.length} chars"
    }

    private fun logEdit(desc: String) {
        val t = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
        editLog.add(EditLogEntry(t, desc))
    }

    private fun queryDisplayName(uri: Uri): String? = try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (_: Exception) { null }

    private fun ensureDocx(name: String): String = if (name.endsWith(".docx", true)) name else "$name.docx"

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.etDocument.windowToken, 0)
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()
}
