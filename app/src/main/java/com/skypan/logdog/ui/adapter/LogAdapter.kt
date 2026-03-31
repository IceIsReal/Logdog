package com.skypan.logdog.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.skypan.logdog.databinding.ItemLogBinding
import com.skypan.logdog.model.LogEntry

class LogAdapter : ListAdapter<LogEntry, LogAdapter.ViewHolder>(DiffCallback()) {

    class ViewHolder(val binding: ItemLogBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(
        ItemLogBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val log = getItem(position)
        holder.binding.tvTime.text = log.timestamp
        holder.binding.tvTag.text = log.tag
        holder.binding.tvTag.setTextColor(log.color)
        holder.binding.tvMessage.text = log.message
    }

    class DiffCallback : DiffUtil.ItemCallback<LogEntry>() {
        override fun areItemsTheSame(oldItem: LogEntry, newItem: LogEntry) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: LogEntry, newItem: LogEntry) = oldItem == newItem
    }
}