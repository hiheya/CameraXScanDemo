package work.icu007.camerascandemo.data

import com.google.zxing.ResultPoint


/*
 * Author: Charlie Liao
 * Time: 2026/6/24-10:14
 * E-mail: charlie.liao@icu007.work
 */

data class ScanResultData(
    val text: String,
    val format: String,
    val points: Array<ResultPoint>?,
    val decodeTime: Long,
    val imageWidth: Int,
    val imageHeight: Int

)