package work.icu007.camerascandemo.analyzer

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.ImageProxy
import com.google.zxing.ResultPoint
import com.king.wechat.qrcode.WeChatQRCodeDetector
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import work.icu007.camerascandemo.data.ScanResultData


/*
 * Author: Charlie Liao
 * Time: 2026/6/25-9:19
 * E-mail: charlie.liao@icu007.work
 */

class WeChatDecoder : BarcodeDecoder {
    private val FORMAT = "QR_CODE"
    override fun decode(image: ImageProxy): ScanResultData? {
        /*val bitmap = image.toBitmap()
        val rotationDegrees = image.imageInfo.rotationDegrees.toFloat()

        val matrix = Matrix().apply { postRotate(rotationDegrees) }

        val rotatedBitmap = Bitmap.createBitmap(
            bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true
        )*/

        val yPlane = image.planes[0]
        val yBuffer = yPlane.buffer
        val yRowStride = yPlane.rowStride
        val width = image.width
        val height = image.height
        val rotationDegrees = image.imageInfo.rotationDegrees

        // 提取 Y 通道（处理 rowStride 带来的 padding）
        val yData = ByteArray(width * height)
        var pos = 0
        for (row in 0 until height) {
            yBuffer.position(row * yRowStride)
            yBuffer.get(yData, pos, width)
            pos += width
        }

        // 构造 OpenCV Mat (灰度图)
        val mat = Mat(height, width, CvType.CV_8UC1)
        mat.put(0, 0, yData)

        // 旋转 Mat
        val rotatedMat = Mat()
        if (rotationDegrees == 90) {
            Core.rotate(mat, rotatedMat, Core.ROTATE_90_CLOCKWISE)
        } else if (rotationDegrees == 270) {
            Core.rotate(mat, rotatedMat, Core.ROTATE_90_COUNTERCLOCKWISE)
        } else if (rotationDegrees == 180) {
            Core.rotate(mat, rotatedMat, Core.ROTATE_180)
        } else {
            mat.copyTo(rotatedMat)
        }


        try {
            val pointMats = ArrayList<Mat>()
            val startDecode = System.currentTimeMillis()
//            val resultList = WeChatQRCodeDetector.detectAndDecode(rotatedBitmap, pointMats)
            val resultList = WeChatQRCodeDetector.detectAndDecode(rotatedMat, pointMats)
            mat.release()
            val endDecode = System.currentTimeMillis()

            val decodeTime = endDecode - startDecode

            if (!resultList.isNullOrEmpty()) {
                val text = resultList.first()

                val resultPoint = ArrayList<ResultPoint>()
                if (pointMats.isNotEmpty()) {
                    val pMat = pointMats[0] // 获取第一个结果的点
                    if (pMat.rows() == 4 && pMat.cols() == 2) {
                        for (i in 0 until 4) {
                            val x = pMat.get(i, 0)[0].toFloat()
                            val y = pMat.get(i, 1)[0].toFloat()
                            resultPoint.add(ResultPoint(x, y))
                        }
                    } else if (pMat.rows() == 2 && pMat.cols() == 4) {
                        for (i in 0 until 4) {
                            val x = pMat.get(0, i)[0].toFloat()
                            val y = pMat.get(1, i)[0].toFloat()
                            resultPoint.add(ResultPoint(x, y))
                        }
                    }
                }

                val pointArray = resultPoint.toTypedArray()

                // 返回扫码结果
                return ScanResultData(text, FORMAT, pointArray, decodeTime, rotatedMat.cols(), rotatedMat.rows())
//                return ScanResultData(text, pointArray, decodeTime, rotatedBitmap.width, rotatedBitmap.height)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }
}