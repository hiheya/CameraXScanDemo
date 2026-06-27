package work.icu007.camerascandemo.analyzer

import androidx.camera.core.ImageProxy
import work.icu007.camerascandemo.data.ScanResultData


/*
 * Author: Charlie Liao
 * Time: 2026/6/24-10:22
 * E-mail: charlie.liao@icu007.work
 */

interface BarcodeDecoder {
    fun decode(image: ImageProxy): ScanResultData?
}