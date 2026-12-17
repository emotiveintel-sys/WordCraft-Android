package com.wordcraft.editor.editor

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import com.wordcraft.editor.model.DocumentTable

class DocumentTableView(
    context: Context,
    val table: DocumentTable,
    private val onChanged: () -> Unit,
    private val onDeleteRequested: (DocumentTableView) -> Unit
) : LinearLayout(context) {

    private val gridLayout = TableLayout(context)
    private val density = resources.displayMetrics.density

    init {
        orientation = VERTICAL
        val pad = (8 * density).toInt()
        setPadding(0, pad, 0, pad)

        // Compact inline toolbar above each table
        val headerBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (4 * density).toInt())
        }
        headerBar.addView(makeChip("+ Row") {
            val colCount = table.rows.firstOrNull()?.size ?: 2
            table.rows.add(MutableList(colCount) { "" })
            rebuildGrid()
            onChanged()
        })
        headerBar.addView(makeChip("- Row") {
            if (table.rows.size > 1) {
                table.rows.removeAt(table.rows.lastIndex)
                rebuildGrid()
                onChanged()
            }
        })
        headerBar.addView(makeChip("+ Col") {
            for (r in table.rows) r.add("")
            rebuildGrid()
            onChanged()
        })
        headerBar.addView(makeChip("- Col") {
            if ((table.rows.firstOrNull()?.size ?: 0) > 1) {
                for (r in table.rows) r.removeAt(r.lastIndex)
                rebuildGrid()
                onChanged()
            }
        })
        headerBar.addView(makeChip("Style") {
            table.styleMode = when (table.styleMode) {
                "ACCENT" -> "GRID"
                "GRID" -> "MINIMAL"
                else -> "ACCENT"
            }
            rebuildGrid()
            onChanged()
        })
        headerBar.addView(makeChip("Delete", "#D93025") {
            onDeleteRequested(this)
        })

        addView(headerBar)

        gridLayout.isStretchAllColumns = true
        gridLayout.isShrinkAllColumns = true
        addView(gridLayout, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        rebuildGrid()
    }

    private fun makeChip(label: String, textHex: String = "#185ABD", onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            textSize = 10f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor(textHex))
            setPadding((7 * density).toInt(), (3 * density).toInt(), (7 * density).toInt(), (3 * density).toInt())
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginEnd = (5 * density).toInt()
            }
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F5F7FA"))
                setStroke((1 * density).toInt(), Color.parseColor("#D8DCE3"))
                cornerRadius = 5f * density
            }
            setOnClickListener { onClick() }
        }
    }

    fun rebuildGrid() {
        gridLayout.removeAllViews()
        val cellPadH = (6 * density).toInt()
        val cellPadV = (5 * density).toInt()

        for (rIdx in table.rows.indices) {
            val row = table.rows[rIdx]
            val tr = TableRow(context)
            val isHeader = (rIdx == 0 && table.styleMode == "ACCENT")

            for (cIdx in row.indices) {
                val cell = EditText(context).apply {
                    setText(row[cIdx])
                    textSize = 12f
                    setTextColor(if (isHeader) Color.WHITE else Color.parseColor("#1F2328"))
                    if (isHeader) setTypeface(typeface, Typeface.BOLD)
                    setPadding(cellPadH, cellPadV, cellPadH, cellPadV)
                    minHeight = (30 * density).toInt()
                    layoutParams = TableRow.LayoutParams(0, TableRow.LayoutParams.MATCH_PARENT, 1f)
                    background = GradientDrawable().apply {
                        val bgColor = when {
                            isHeader -> Color.parseColor("#${table.headerShadingHex}")
                            rIdx % 2 == 0 && table.styleMode == "ACCENT" -> Color.parseColor("#F1F5FB")
                            else -> Color.WHITE
                        }
                        setColor(bgColor)
                        val strokeW = if (table.styleMode == "MINIMAL") 0 else (1 * density).toInt()
                        setStroke(strokeW, Color.parseColor("#B0BEC5"))
                    }
                    addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                        override fun afterTextChanged(s: Editable?) {
                            if (rIdx < table.rows.size && cIdx < table.rows[rIdx].size) {
                                table.rows[rIdx][cIdx] = s?.toString().orEmpty()
                                onChanged()
                            }
                        }
                    })
                }
                tr.addView(cell)
            }
            gridLayout.addView(tr)
        }
    }
}
