package com.wordcraft.editor.ui

import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.wordcraft.editor.R
import com.wordcraft.editor.databinding.ItemRecentDocBinding
import com.wordcraft.editor.model.RecentDoc

class RecentDocsAdapter(
    private val onClick: (RecentDoc) -> Unit,
    private val onTogglePin: (RecentDoc) -> Unit,
    private val onRemove: (RecentDoc) -> Unit
) : RecyclerView.Adapter<RecentDocsAdapter.DocVH>() {

    private var items: List<RecentDoc> = emptyList()

    fun submitList(list: List<RecentDoc>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DocVH {
        val b = ItemRecentDocBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return DocVH(b)
    }

    override fun onBindViewHolder(holder: DocVH, position: Int) = holder.bind(items[position])
    override fun getItemCount(): Int = items.size

    inner class DocVH(private val binding: ItemRecentDocBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(doc: RecentDoc) {
            binding.tvDocName.text = doc.displayName
            val rel = DateUtils.getRelativeTimeSpanString(
                doc.lastOpenedMillis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
            )
            val prefix = if (doc.isLocalDraft) "Auto-Saved Draft" else "Word Document"
            binding.tvDocMeta.text = "$prefix • $rel"
            binding.btnPinDoc.setImageResource(if (doc.isPinned) R.drawable.ic_star_filled else R.drawable.ic_star_outline)
            binding.btnPinDoc.setColorFilter(
                ContextCompat.getColor(
                    binding.root.context,
                    if (doc.isPinned) R.color.star_gold else R.color.text_secondary
                )
            )
            binding.root.setOnClickListener { onClick(doc) }
            binding.btnPinDoc.setOnClickListener { onTogglePin(doc) }
            binding.btnDocMore.setOnClickListener { anchor ->
                val pop = PopupMenu(anchor.context, anchor)
                pop.menu.add(0, 1, 0, if (doc.isPinned) "Unpin" else "Pin to top")
                pop.menu.add(0, 2, 1, "Remove from list")
                pop.setOnMenuItemClickListener { item ->
                    when (item.itemId) {
                        1 -> onTogglePin(doc)
                        2 -> onRemove(doc)
                    }
                    true
                }
                pop.show()
            }
        }
    }
}
