package com.skypan.logdog.ui.fragments

import android.graphics.Color
import android.os.Bundle
import android.view.*
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.github.mikephil.charting.data.*
import com.skypan.logdog.databinding.FragmentGraphBinding
import com.skypan.logdog.ui.MainActivity
import com.skypan.logdog.ui.viewmodel.LogViewModel
import kotlinx.coroutines.launch

class GraphFragment : Fragment() {
    private var _binding: FragmentGraphBinding? = null
    private val binding get() = _binding!!
    private val viewModel: LogViewModel by activityViewModels()

    private var selectedTag: String? = null
    private val entries = mutableListOf<Entry>()
    private var startTimestamp = System.currentTimeMillis()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentGraphBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        setupChart()

        binding.btnDeleteGraph.setOnClickListener {
            (activity as? MainActivity)?.removeGraph(this)
        }

        binding.spinnerTags.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, id: Long) {
                val tag = p0?.getItemAtPosition(pos) as? String
                if (tag != null && tag != selectedTag) {
                    loadGraphData(tag)
                }
            }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        lifecycleScope.launch {
            viewModel.graphTags.collect { tags ->
                val currentSelection = binding.spinnerTags.selectedItem as? String
                val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, tags)
                binding.spinnerTags.adapter = adapter

                if (currentSelection != null && tags.contains(currentSelection)) {
                    binding.spinnerTags.setSelection(tags.indexOf(currentSelection))
                    // 如果图表此时为空（比如刚新建），即使Tag没变也要强制加载一次历史数据！
                    if (selectedTag != currentSelection || entries.isEmpty()) loadGraphData(currentSelection)
                } else if (tags.isNotEmpty()) {
                    binding.spinnerTags.setSelection(0)
                    if (selectedTag != tags[0] || entries.isEmpty()) loadGraphData(tags[0])
                }
            }
        }

        // 监听来自全局的清空事件 (由于换成了SharedFlow，现在新建时不会再误接收了)
        lifecycleScope.launch {
            viewModel.clearTrigger.collect {
                entries.clear()
                updateChart()
            }
        }

        lifecycleScope.launch {
            viewModel.latestEntries.collect { entry ->
                if (entry.tag == selectedTag && entry.isGraphData) {
                    if (entries.isEmpty()) {
                        startTimestamp = entry.rawTimestamp
                    }
                    val x = (entry.rawTimestamp - startTimestamp) / 1000f
                    entries.add(Entry(x, entry.graphValue ?: 0f))
                    if (entries.size > 300) entries.removeAt(0)
                    updateChart()
                }
            }
        }
    }

    private fun loadGraphData(tag: String) {
        selectedTag = tag
        entries.clear()
        val history = viewModel.getHistoryGraphData(tag).takeLast(300)

        if (history.isNotEmpty()) {
            startTimestamp = history.first().rawTimestamp
            history.forEach { log ->
                val x = (log.rawTimestamp - startTimestamp) / 1000f
                entries.add(Entry(x, log.graphValue ?: 0f))
            }
        } else {
            startTimestamp = System.currentTimeMillis()
        }
        updateChart()
    }

    private fun setupChart() {
        binding.chart.apply {
            description.isEnabled = false
            xAxis.textColor = Color.LTGRAY
            axisLeft.textColor = Color.LTGRAY
            axisRight.isEnabled = false
            legend.textColor = Color.LTGRAY
            setNoDataText("等待接收图表数据...")
            setNoDataTextColor(Color.GRAY)
        }
    }

    private fun updateChart() {
        if (entries.isEmpty()) {
            binding.chart.clear()
            return
        }

        val dataSet = LineDataSet(ArrayList(entries), selectedTag ?: "Value").apply {
            color = Color.CYAN
            setDrawCircles(false)
            lineWidth = 2f
            setDrawValues(false)
            mode = LineDataSet.Mode.CUBIC_BEZIER
        }
        binding.chart.data = LineData(dataSet)
        binding.chart.invalidate()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}