package com.skypan.logdog.ui.adapter

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.skypan.logdog.databinding.ItemTagBinding

class TagAdapter(private val onTagSelected: (String) -> Unit) :
    ListAdapter<String, TagAdapter.ViewHolder>(DiffCallback()) {

    private var selectedPosition = 0

    class ViewHolder(val binding: ItemTagBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(
        ItemTagBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val tag = getItem(position)
        holder.binding.tvTagName.text = tag

        // 选中样式的视觉反馈
        if (position == selectedPosition) {
            holder.binding.root.setCardBackgroundColor(Color.parseColor("#007AFF")) // 经典 iOS 蓝
            holder.binding.tvTagName.setTextColor(Color.WHITE)
        } else {
            holder.binding.root.setCardBackgroundColor(Color.parseColor("#E5E5EA"))
            holder.binding.tvTagName.setTextColor(Color.parseColor("#3A3A3C"))
        }

        holder.itemView.setOnClickListener {
            val oldPos = selectedPosition
            selectedPosition = holder.adapterPosition
            notifyItemChanged(oldPos)
            notifyItemChanged(selectedPosition)
            onTagSelected(tag)
        }
    }

    class DiffCallback : DiffUtil.ItemCallback<String>() {
        override fun areItemsTheSame(oldItem: String, newItem: String) = oldItem == newItem
        override fun areContentsTheSame(oldItem: String, newItem: String) = oldItem == newItem
    }
}