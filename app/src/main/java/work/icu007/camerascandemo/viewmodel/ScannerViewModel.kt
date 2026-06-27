package work.icu007.camerascandemo.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import work.icu007.camerascandemo.data.DecoderType
import work.icu007.camerascandemo.data.ScanResultData
import work.icu007.camerascandemo.data.SettingsManager


/*
 * Author: Charlie Liao
 * Time: 2026/6/24-10:12
 * E-mail: charlie.liao@icu007.work
 */

class ScannerViewModel(application: Application) : AndroidViewModel(application) {
    private val settingsManager = SettingsManager(application)

    // 从 DataStore 动态转为我们需要的状态，供 UI 订阅
    val currentDecoder: StateFlow<DecoderType> = settingsManager.decoderTypeFlow
        .map { name ->
            runCatching { DecoderType.valueOf(name) }.getOrDefault(DecoderType.ML_KIT)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DecoderType.ML_KIT)

    val scanInterval: StateFlow<Int> = settingsManager.scanIntervalFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 100)

    // 当前选中的解码库类型
    private val _selectedDecoderType = MutableStateFlow(DecoderType.ML_KIT)
    val selectedDecoderType: StateFlow<DecoderType> = _selectedDecoderType.asStateFlow()

    // StateFlow 是 Kotlin 协程提供的一种状态持有者，它是比我们在 Compose 里用的 mutableStateOf
    // 更底层、更强大的存在，完美契合 ViewModel。
    // 内部可修改的状态 (StateFlow)
    private val _scanResult = MutableStateFlow<ScanResultData?>(null)

    // 对外只读的状态，UI 层只能观察，不能直接修改
    val scanResult: StateFlow<ScanResultData?> = _scanResult.asStateFlow()

    // 提供给Analyzer 调用的方法
    fun onScanSuccess(data: ScanResultData?) {
        _scanResult.value = data
    }

    // 保存设置，会自动同步到硬盘 DataStore，并反向更新上方 Flow 状态
    fun setDecoder(type: DecoderType) {
        viewModelScope.launch { settingsManager.setDecoderType(type.name) }
    }

    fun setScanInterval(interval: Int) {
        viewModelScope.launch { settingsManager.setScanInterval(interval) }
    }
}