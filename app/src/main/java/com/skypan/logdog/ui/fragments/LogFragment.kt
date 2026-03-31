package com.skypan.logdog.ui.fragments

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.skypan.logdog.data.BluetoothController
import com.skypan.logdog.data.LogProcessor
import com.skypan.logdog.databinding.FragmentLogBinding
import com.skypan.logdog.ui.adapter.LogAdapter
import com.skypan.logdog.ui.adapter.TagAdapter
import com.skypan.logdog.ui.viewmodel.LogViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class LogFragment : Fragment() {
    private var _binding: FragmentLogBinding? = null
    private val binding get() = _binding!!
    private val viewModel: LogViewModel by activityViewModels()

    private val logAdapter = LogAdapter()
    private val tagAdapter = TagAdapter { viewModel.setSelectedTag(it) }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentLogBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.rvLogs.layoutManager = LinearLayoutManager(context).apply {
            stackFromEnd = false
        }
        binding.rvLogs.adapter = logAdapter

        binding.rvTags.layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
        binding.rvTags.adapter = tagAdapter

        binding.btnClear.setOnClickListener {
            LogProcessor.clear()
            viewModel.clearAllData()
        }

        // 发送数据逻辑
        binding.btnSend.setOnClickListener {
            val text = binding.etSendInput.text.toString()
            if (text.isEmpty()) return@setOnClickListener

            val isHex = binding.spinnerSendType.selectedItem.toString() == "HEX"
            val dataToSend: ByteArray = if (isHex) {
                try {
                    val cleanHex = text.replace(" ", "").uppercase()
                    if (cleanHex.length % 2 != 0) {
                        Toast.makeText(context, "HEX 模式下字符数必须为偶数", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    if (!cleanHex.matches(Regex("[0-9A-F]+"))) {
                        Toast.makeText(context, "含有非法的 HEX 字符", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    val bytes = ByteArray(cleanHex.length / 2)
                    for (i in cleanHex.indices step 2) {
                        bytes[i / 2] = ((Character.digit(cleanHex[i], 16) shl 4) + Character.digit(cleanHex[i + 1], 16)).toByte()
                    }
                    bytes
                } catch (e: Exception) {
                    Toast.makeText(context, "HEX 转换失败", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
            } else {
                // 恢复纯净输出：发送什么内容，底层就转换什么内容，不污染数据
                text.toByteArray(Charsets.UTF_8)
            }

            if (BluetoothController.sendData(dataToSend)) {
                binding.etSendInput.text.clear()
            } else {
                Toast.makeText(context, "发送失败，设备未连接或不支持写入", Toast.LENGTH_SHORT).show()
            }
        }

        binding.rvTags.addOnItemTouchListener(object : RecyclerView.OnItemTouchListener {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> rv.parent.requestDisallowInterceptTouchEvent(true)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> rv.parent.requestDisallowInterceptTouchEvent(false)
                }
                return false
            }
            override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {}
            override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {}
        })

        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { viewModel.setSearchQuery(s.toString()) }
            override fun beforeTextChanged(p0: CharSequence?, p1: Int, p2: Int, p3: Int) {}
            override fun onTextChanged(p0: CharSequence?, p1: Int, p2: Int, p3: Int) {}
        })

        binding.etSearch.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                val imm = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.hideSoftInputFromWindow(v.windowToken, 0)
                v.clearFocus()
                true
            } else {
                false
            }
        }

        lifecycleScope.launch {
            viewModel.filteredLogs.collect { logs ->
                logAdapter.submitList(logs) {
                    if (_binding != null && logs.isNotEmpty()) {
                        val layoutManager = binding.rvLogs.layoutManager as LinearLayoutManager
                        val firstVisible = layoutManager.findFirstVisibleItemPosition()
                        if (firstVisible <= 3 || logs.size <= 1) {
                            binding.rvLogs.scrollToPosition(0)
                        }
                    }
                }
            }
        }
        lifecycleScope.launch { viewModel.tags.collect { tagAdapter.submitList(it) } }

        lifecycleScope.launch {
            while (true) {
                LogProcessor.flushBatch()
                delay(100)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}