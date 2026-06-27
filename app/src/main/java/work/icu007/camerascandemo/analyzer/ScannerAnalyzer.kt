package work.icu007.camerascandemo.analyzer

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.lifecycle.viewmodel.compose.viewModel
import work.icu007.camerascandemo.data.ScanResultData
import work.icu007.camerascandemo.viewmodel.ScannerViewModel


/*
 * Author: Charlie Liao
 * Time: 2026/6/24-10:30
 * E-mail: charlie.liao@icu007.work
 */

class ScannerAnalyzer(
    private val decoder: BarcodeDecoder,
    private val scanInterval: Long,
    val onResult: (ScanResultData?) -> Unit
) : ImageAnalysis.Analyzer {
    private var lastAnalyzedTimeStamp = 0L

    override fun analyze(image: ImageProxy) {
        image.use { imageProxy ->
            val currentTimestamp = System.currentTimeMillis()
            if (currentTimestamp - lastAnalyzedTimeStamp >= scanInterval) {
                lastAnalyzedTimeStamp = currentTimestamp
                onResult(decoder.decode(imageProxy))
            }
        }
    }
}