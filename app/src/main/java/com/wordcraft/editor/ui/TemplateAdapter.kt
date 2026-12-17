package com.wordcraft.editor.ui

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.wordcraft.editor.databinding.ItemTemplateCardBinding
import com.wordcraft.editor.model.TemplateItem

class TemplateAdapter(
    private val items: List<TemplateItem>,
    private val onClick: (TemplateItem) -> Unit
) : RecyclerView.Adapter<TemplateAdapter.TplVH>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TplVH {
        val b = ItemTemplateCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return TplVH(b)
    }

    override fun onBindViewHolder(holder: TplVH, position: Int) = holder.bind(items[position])
    override fun getItemCount(): Int = items.size

    inner class TplVH(private val binding: ItemTemplateCardBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: TemplateItem) {
            binding.tvTplTitle.text = item.title
            binding.tvTplSubtitle.text = item.subtitle
            val accent = Color.parseColor(item.accentHex)
            binding.tplAccentBar.setBackgroundColor(accent)
            binding.tplBadgeTag.text = item.badge
            binding.tplBadgeTag.setTextColor(accent)
            binding.tplCenterIcon.visibility = if (item.isBlank) View.VISIBLE else View.GONE
            binding.root.setOnClickListener { onClick(item) }
        }
    }
}
