package com.skypan.logdog.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.google.android.material.tabs.TabLayoutMediator
import com.skypan.logdog.data.BluetoothController
import com.skypan.logdog.data.LogProcessor
import com.skypan.logdog.databinding.ActivityMainBinding
import com.skypan.logdog.ui.adapter.DeviceAdapter
import com.skypan.logdog.ui.fragments.GraphFragment
import com.skypan.logdog.ui.fragments.LogFragment
import com.skypan.logdog.ui.viewmodel.LogViewModel
import com.skypan.logdog.utils.PermissionManager
import kotlinx.coroutines.launch

@SuppressLint("MissingPermission")
class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val viewModel: LogViewModel by viewModels()
    private val deviceAdapter = DeviceAdapter { connect(it) }

    private val tabTitles = mutableListOf("Logs")
    private val fragments = mutableListOf<Fragment>(LogFragment())
    private var tabMediator: TabLayoutMediator? = null

    private val bluetoothAdapter: BluetoothAdapter? by lazy {
        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        manager.adapter
    }

    private val discoveredDevices = mutableSetOf<BluetoothDevice>()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    device?.let {
                        if (discoveredDevices.none { d -> d.address == it.address }) {
                            discoveredDevices.add(it)
                            deviceAdapter.submitList(discoveredDevices.toList())
                        }
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> { }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // 【核心修复】：联合处理状态栏(systemBars)和软键盘(ime)的 Insets
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())

            // 底部 Padding 取导航栏高度和键盘高度的最大值
            // 这样键盘弹起时，底部 padding 就是键盘高度；键盘收起时，恢复为导航栏高度
            val bottomPadding = Math.max(systemBars.bottom, ime.bottom)

            view.setPadding(
                view.paddingLeft,
                systemBars.top,
                view.paddingRight,
                bottomPadding
            )
            // 返回 insets 继续传递给子 View，避免影响其他内部组件
            insets
        }

        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        registerReceiver(receiver, filter)

        setupUI()
        requestPermissions(PermissionManager.REQUIRED_PERMISSIONS, 1001)
    }

    private fun setupUI() {
        binding.rvDevices.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(this)
        binding.rvDevices.adapter = deviceAdapter
        binding.btnRefresh.setOnClickListener { startScan() }

        val pagerAdapter = object : FragmentStateAdapter(this) {
            override fun getItemCount() = fragments.size
            override fun createFragment(position: Int) = fragments[position]
            override fun getItemId(position: Int) = fragments[position].hashCode().toLong()
            override fun containsItem(itemId: Long) = fragments.any { it.hashCode().toLong() == itemId }
        }

        binding.viewPager.adapter = pagerAdapter

        tabMediator = TabLayoutMediator(binding.tabLayout, binding.viewPager) { tab, pos ->
            tab.text = tabTitles[pos]
        }
        tabMediator?.attach()

        binding.btnAddGraph.setOnClickListener {
            val newIndex = fragments.size
            tabTitles.add("Graph $newIndex")
            fragments.add(GraphFragment())
            pagerAdapter.notifyItemInserted(newIndex)

            tabMediator?.detach()
            tabMediator = TabLayoutMediator(binding.tabLayout, binding.viewPager) { tab, pos ->
                tab.text = tabTitles[pos]
            }
            tabMediator?.attach()

            binding.viewPager.currentItem = newIndex
        }

        binding.btnDisconnect.setOnClickListener {
            BluetoothController.disconnect()
        }

        lifecycleScope.launch {
            BluetoothController.connectionState.collect { isConnected ->
                binding.viewFlipper.displayedChild = if (isConnected) 1 else 0

                if (!isConnected) {
                    LogProcessor.clear()
                    viewModel.clearAllData()
                }
            }
        }
    }

    fun removeGraph(fragment: Fragment) {
        val index = fragments.indexOf(fragment)
        if (index > 0) {
            fragments.removeAt(index)
            tabTitles.removeAt(index)
            binding.viewPager.adapter?.notifyItemRemoved(index)

            tabMediator?.detach()
            tabMediator = TabLayoutMediator(binding.tabLayout, binding.viewPager) { tab, pos ->
                tab.text = tabTitles[pos]
            }
            tabMediator?.attach()
        }
    }

    private fun startScan() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED
        ) {
            Toast.makeText(this, "需要蓝牙扫描权限", Toast.LENGTH_SHORT).show()
            requestPermissions(PermissionManager.REQUIRED_PERMISSIONS, 1001)
            return
        }

        if (bluetoothAdapter?.isDiscovering == true) {
            bluetoothAdapter?.cancelDiscovery()
        }

        discoveredDevices.clear()
        bluetoothAdapter?.bondedDevices?.let { paired ->
            discoveredDevices.addAll(paired)
        }
        deviceAdapter.submitList(discoveredDevices.toList())

        val success = bluetoothAdapter?.startDiscovery()
        if (success != true) {
            Toast.makeText(this, "无法启动扫描，请检查定位开关是否打开", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "正在搜索附近设备...", Toast.LENGTH_SHORT).show()
        }
    }

    private fun connect(device: BluetoothDevice) {
        val baudRate = binding.spinnerBaudRate.selectedItem.toString()

        Toast.makeText(this, "正在连接中: ${device.name ?: "未知设备"}...", Toast.LENGTH_SHORT).show()
        binding.tvCurrentDevice.text = "正在连接: ${device.name ?: "Unknown"} ($baudRate)..."

        BluetoothController.connect(this, device, baudRate) { success ->
            runOnUiThread {
                if (success) {
                    binding.tvCurrentDevice.text = "已连接: ${device.name ?: "Device"} ($baudRate)"
                } else {
                    binding.tvCurrentDevice.text = "连接失败"
                    Toast.makeText(this, "连接蓝牙失败，请重试", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(receiver)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED) {
                bluetoothAdapter?.cancelDiscovery()
            }
        } else {
            bluetoothAdapter?.cancelDiscovery()
        }
        BluetoothController.disconnect()
    }
}