package work.icu007.camerascandemo.analyzer

import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Log
import androidx.camera.core.ImageProxy
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import work.icu007.camerascandemo.data.ScanResultData


private const val TAG = "ZxingDecoder"
/*
 * Author: Charlie Liao
 * Time: 2026/6/24-10:24
 * E-mail: charlie.liao@icu007.work
 */

class ZxingDecoder : BarcodeDecoder {

    override fun decode(image: ImageProxy): ScanResultData? {
        val reader = MultiFormatReader()
        /*val bitmap = image.toBitmap()

        // 旋转
        val rotationDegrees = image.imageInfo.rotationDegrees.toFloat()
        val matrix = Matrix().apply { postRotate(rotationDegrees) }
        val rotatedBitmap = Bitmap.createBitmap(
            bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true
        )

        val intArray = IntArray(rotatedBitmap.width * rotatedBitmap.height)

        rotatedBitmap.getPixels(
            intArray,
            0,
            rotatedBitmap.width,
            0,
            0,
            rotatedBitmap.width,
            rotatedBitmap.height
        )

        val source = RGBLuminanceSource(rotatedBitmap.width, rotatedBitmap.height, intArray)

        val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
        // 4. 开始解码
        return try {
            val startDecode = System.currentTimeMillis()
            val result = reader.decode(binaryBitmap)
            val stopDecode = System.currentTimeMillis()
            val decodeTime = stopDecode - startDecode
            ScanResultData(
                text = result.text,
                points = result.resultPoints,
                decodeTime = decodeTime,
                imageWidth = rotatedBitmap.width,
                imageHeight = rotatedBitmap.height
            )
        } catch (e: NotFoundException) {
            null
        }*/

        val yPlane = image.planes[0]
        val yBuffer = yPlane.buffer
        val yRowStride = yPlane.rowStride
        val width = image.width
        val height = image.height
        val rotationDegrees = image.imageInfo.rotationDegrees

        // 正确提取 Y 通道（必须处理 rowStride 带来的 padding，否则画面会错位导致无法解码）
        val yData = ByteArray(width * height)
        var pos = 0
        for (row in 0 until height) {
            yBuffer.position(row * yRowStride)
            yBuffer.get(yData, pos, width)
            pos += width
        }

        // 针对相机旋转处理灰度图（使用缓存友好的遍历方式，大幅提升竖屏旋转速度）
        var rotatedData = yData
        var rotatedWidth = width
        var rotatedHeight = height

        when (rotationDegrees) {
            90 -> {
                rotatedData = ByteArray(width * height)
                var srcIndex = 0
                for (y in 0 until height) {
                    var dstIndex = height - 1 - y
                    for (x in 0 until width) {
                        rotatedData[dstIndex] = yData[srcIndex++]
                        dstIndex += height
                    }
                }
                rotatedWidth = height
                rotatedHeight = width
            }
            270 -> {
                rotatedData = ByteArray(width * height)
                var srcIndex = 0
                for (y in 0 until height) {
                    var dstIndex = (width - 1) * height + y
                    for (x in 0 until width) {
                        rotatedData[dstIndex] = yData[srcIndex++]
                        dstIndex -= height
                    }
                }
                rotatedWidth = height
                rotatedHeight = width
            }
            180 -> {
                rotatedData = ByteArray(width * height)
                val total = width * height
                for (i in 0 until total) {
                    rotatedData[i] = yData[total - 1 - i]
                }
            }
        }

        val source = PlanarYUVLuminanceSource(
            rotatedData, rotatedWidth, rotatedHeight,
            0, 0, rotatedWidth, rotatedHeight, false
        )
        val binaryBitmap = BinaryBitmap(HybridBinarizer(source))

        return try {
            val startDecode = System.currentTimeMillis()
            val result = reader.decode(binaryBitmap)
            val stopDecode = System.currentTimeMillis()
            val decodeTime = stopDecode - startDecode
            ScanResultData(
                text = result.text,
                format = result.barcodeFormat.name,
                points = result.resultPoints,
                decodeTime = decodeTime,
                imageWidth = rotatedWidth,
                imageHeight = rotatedHeight
            )
        } catch (e: NotFoundException) {
            null
        }

    }
}