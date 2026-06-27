package work.icu007.camerascandemo.data

import android.content.Context
import work.icu007.camerascandemo.analyzer.BarcodeDecoder
import work.icu007.camerascandemo.analyzer.MlKitDecoder
import work.icu007.camerascandemo.analyzer.WeChatDecoder
import work.icu007.camerascandemo.analyzer.ZxingDecoder


/*
 * Author: Charlie Liao
 * Time: 2026/6/27-13:50
 * E-mail: charlie.liao@icu007.work
 */

enum class DecoderType(val displayName: String) {
    ZXING("ZXing"),
    ML_KIT("ML Kit"),
    WECHAT("WeChatQR(Open CV)");

    fun createDecoder(): BarcodeDecoder = when (this) {
        DecoderType.ZXING -> ZxingDecoder()
        DecoderType.ML_KIT -> MlKitDecoder()
        DecoderType.WECHAT -> WeChatDecoder() // 假设微信引擎需要 context 初始化
    }
}

