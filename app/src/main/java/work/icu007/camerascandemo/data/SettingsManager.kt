package work.icu007.camerascandemo.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/*
 * Author: Charlie Liao
 * Time: 2026/6/27-11:54
 * E-mail: charlie.liao@icu007.work
 */

// 创建一个全局单例的 DataStore
val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsManager(private val context: Context) {
    companion object {
        val DECODER_TYPE = stringPreferencesKey("decoder_type")
        val SCAN_INTERVAL = intPreferencesKey("scan_interval")
    }

    // 获取当前保存的引擎，默认 ML_KIT
    val decoderTypeFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[DECODER_TYPE] ?: "ML_KIT"
    }

    // 获取扫描间隔，默认 100ms
    val scanIntervalFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[SCAN_INTERVAL] ?: 100
    }

    // 写入引擎
    suspend fun setDecoderType(type: String) {
        context.dataStore.edit { preferences ->
            preferences[DECODER_TYPE] = type
        }
    }

    // 写入扫描间隔
    suspend fun setScanInterval(interval: Int) {
        context.dataStore.edit { preferences ->
            preferences[SCAN_INTERVAL] = interval
        }
    }

}