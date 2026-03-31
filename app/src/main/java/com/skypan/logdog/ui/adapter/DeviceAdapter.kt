package com.skypan.logdog.ui.adapter

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.skypan.logdog.databinding.ItemDeviceBinding

class DeviceAdapter(private val onClick: (BluetoothDevice) -> Unit) :
    ListAdapter<BluetoothDevice, DeviceAdapter.ViewHolder>(DiffCallback()) {

    class ViewHolder(val binding: ItemDeviceBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(
        ItemDeviceBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    @SuppressLint("MissingPermission")
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val device = getItem(position)
        val isBonded = if (device.bondState == BluetoothDevice.BOND_BONDED) "[已配对]" else "[新设备]"
        val type = when(device.type) {
            BluetoothDevice.DEVICE_TYPE_LE -> "BLE"
            BluetoothDevice.DEVICE_TYPE_CLASSIC -> "Classic"
            else -> "Dual"
        }

        holder.binding.tvDeviceName.text = "${device.name ?: "Unknown"} $isBonded"
        holder.binding.tvDeviceAddress.text = "${device.address} ($type)"
        holder.itemView.setOnClickListener { onClick(device) }
    }

    class DiffCallback : DiffUtil.ItemCallback<BluetoothDevice>() {
        override fun areItemsTheSame(oldItem: BluetoothDevice, newItem: BluetoothDevice) = oldItem.address == newItem.address
        override fun areContentsTheSame(oldItem: BluetoothDevice, newItem: BluetoothDevice) = oldItem.address == newItem.address
    }
}