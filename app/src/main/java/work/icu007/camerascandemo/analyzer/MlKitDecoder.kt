package work.icu007.camerascandemo.analyzer

import android.annotation.SuppressLint
import androidx.camera.core.ImageProxy
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.zxing.ResultPoint
import work.icu007.camerascandemo.data.ScanResultData


/*
 * Author: Charlie Liao
 * Time: 2026/6/24-17:16
 * E-mail: charlie.liao@icu007.work
 */

class MlKitDecoder : BarcodeDecoder {
    private val scanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder()
            // 所有码制
            .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
            .build()
    )

    private fun getFormatName(format: Int): String {
        return when (format) {
            Barcode.FORMAT_QR_CODE -> "QR_CODE"
            Barcode.FORMAT_DATA_MATRIX -> "DATA_MATRIX"
            Barcode.FORMAT_EAN_13 -> "EAN_13"
            Barcode.FORMAT_EAN_8 -> "EAN_8"
            Barcode.FORMAT_ITF -> "ITF"
            Barcode.FORMAT_CODE_128 -> "CODE_128"
            Barcode.FORMAT_CODE_39 -> "CODE_39"
            Barcode.FORMAT_CODE_93 -> "CODE_93"
            Barcode.FORMAT_CODABAR -> "CODABAR"
            Barcode.FORMAT_UPC_A -> "UPC_A"
            Barcode.FORMAT_UPC_E -> "UPC_E"
            Barcode.FORMAT_PDF417 -> "PDF417"
            Barcode.FORMAT_AZTEC -> "AZTEC"
            else -> "UNKNOWN ($format)"
        }
    }

    @SuppressLint("UnsafeOptInUsageError")
    override fun decode(image: ImageProxy): ScanResultData? {

        return try {
            val yPlane = image.planes[0]
            val yBuffer = yPlane.buffer
            val yRowStride = yPlane.rowStride
            val width = image.width
            val height = image.height
            val rotationDegrees = image.imageInfo.rotationDegrees

            // 提取 Y 通道，不做旋转
            val yData = ByteArray(width * height)
            if (yRowStride == width) {
                yBuffer.get(yData)
            } else {
                var pos = 0
                for (row in 0 until height) {
                    yBuffer.position(row * yRowStride)
                    yBuffer.get(yData, pos, width)
                    pos += width
                }
            }

            val nv21Data = ByteArray(width * height * 3 / 2)
            System.arraycopy(yData, 0, nv21Data, 0, yData.size)
            java.util.Arrays.fill(nv21Data, yData.size, nv21Data.size, 128.toByte())

            // 交给 ML Kit 处理旋转，原始尺寸 + 角度直接传入
            val inputImage = InputImage.fromByteArray(
                nv21Data, width, height, rotationDegrees, InputImage.IMAGE_FORMAT_NV21
            )

            // 解码
            val startTime = System.currentTimeMillis()
            val barcodes = Tasks.await(scanner.process(inputImage))
            val decodeTime = System.currentTimeMillis() - startTime

            if (barcodes.isEmpty()) return null

            val barcode = barcodes[0]
            val rawValue = barcode.displayValue ?: barcode.rawValue ?: ""

            // 旋转后的逻辑尺寸（即 overlay 应该使用的尺寸）
            val isPortrait = rotationDegrees == 90 || rotationDegrees == 270
            val outWidth = if (isPortrait) height else width
            val outHeight = if (isPortrait) width else height

            // 把 cornerPoints 从 ML Kit 返回的坐标系，映射到 outWidth x outHeight 坐标系
            val points = barcode.cornerPoints?.map { pt ->
                ResultPoint(pt.x.toFloat(), pt.y.toFloat())
            }?.toTypedArray()

            val format = getFormatName(barcode.format)

            ScanResultData(rawValue, format, points, decodeTime, outWidth, outHeight)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        } finally {
            image.close()
        }

        /*val mediaImage = image.image ?: return null

        val inputImage = InputImage.fromMediaImage(mediaImage, image.imageInfo.rotationDegrees)

        return try {
            val startDecode = System.currentTimeMillis()
            val barcodes = Tasks.await(scanner.process(inputImage))
            val stopDecode = System.currentTimeMillis()
            val decodeTime = stopDecode - startDecode
            // 获取条码结果
            if (barcodes.isNotEmpty()) {
                // 获取条码结果
                val barcode = barcodes.first()
                val rawValue = barcode.rawValue ?: return null
                // 将 cornerPoints 转换为 ResultPoint
                val resultPoints = barcode.cornerPoints?.map {
                    ResultPoint(it.x.toFloat(), it.y.toFloat())
                }?.toTypedArray()

                // 获取图像宽高
                val isPortrait =
                    image.imageInfo.rotationDegrees == 90 || image.imageInfo.rotationDegrees == 270
                val imageWidth = if (isPortrait) image.height else image.width
                val imageHeight = if (isPortrait) image.width else image.height
                ScanResultData(rawValue, resultPoints, decodeTime, imageWidth, imageHeight)
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }*/
    }
}