package com.wordcraft.editor.ui

import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.wordcraft.editor.databinding.ItemRecentDocBinding
import com.wordcraft.editor.model.RecentDoc

class RecentDocsAdapter(
    private val onClick: (RecentDoc) -> Unit,
    private val onDelete: (RecentDoc) -> Unit
) : RecyclerView.Adapter<RecentDocsAdapter.DocViewHolder>() {

    private var items: List<RecentDoc> = emptyList()

    fun submitList(newItems: List<RecentDoc>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DocViewHolder {
        val binding = ItemRecentDocBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return DocViewHolder(binding)
    }

    override fun onBindViewHolder(holder: DocViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class DocViewHolder(private val binding: ItemRecentDocBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(doc: RecentDoc) {
            binding.tvDocName.text = doc.displayName
            val relTime = DateUtils.getRelativeTimeSpanString(
                doc.lastOpenedMillis,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS
            )
            binding.tvDocMeta.text = "Word Document  •  Opened $relTime"
            binding.root.setOnClickListener { onClick(doc) }
            binding.btnRemoveRecent.setOnClickListener { onDelete(doc) }
        }
    }
}
