package work.icu007.camerascandemo.ui.scanner

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import work.icu007.camerascandemo.R
import work.icu007.camerascandemo.analyzer.ScannerAnalyzer
import work.icu007.camerascandemo.viewmodel.ScannerViewModel
import java.util.concurrent.Executors


/*
 * Author: Charlie Liao
 * Time: 2026/6/27-14:10
 * E-mail: charlie.liao@icu007.work
 */
private const val TAG = "SimpleCameraPreview"

@Composable
fun SimpleCameraPreview(
    onNavigateToSettings: () -> Unit,
    viewModel: ScannerViewModel = viewModel()
) {


    // 获取当前 context
    val context = LocalContext.current

    val scanResult by viewModel.scanResult.collectAsState()
    val currentDecoder by viewModel.currentDecoder.collectAsState()
    val decoderInterval by viewModel.scanInterval.collectAsState()

    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose { cameraExecutor.shutdown() }
    }

    val analyzer = remember(currentDecoder, decoderInterval) {
        ScannerAnalyzer(
            decoder = currentDecoder.createDecoder(),
            scanInterval = decoderInterval.toLong(),
            onResult = { result ->
                viewModel.onScanSuccess(result)

                if (result != null) {
                    val vibrator =
                        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        vibrator.vibrate(
                            VibrationEffect.createOneShot(
                                100,
                                VibrationEffect.DEFAULT_AMPLITUDE
                            )
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(100)
                    }
                }

            }
        )
    }

    //
    val lifecycleOwner = LocalLifecycleOwner.current
    Box(modifier = Modifier.fillMaxSize()) {
        
        val imageAnalysis = remember {
            ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setResolutionStrategy(
                            ResolutionStrategy(
                                android.util.Size(1280, 720),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                            )
                        )
                        .build()
                )
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
        }
        
        AndroidView(
            // factory = { ctx -> ... }  可以理解为一个工厂方法。只有在画面第一次被创建时，系统才会执行  factory
            // 里的代码去  new  一个传统的  PreviewView  对象，并返回它（代码最后那一行的  previewView  就是返回值）。
            factory = { ctx ->
                val previewView = PreviewView(ctx)

                // 获取相机的控制权（异步操作）
                // 相机的底层硬件启动是一个耗时操作，如果放在主线程直接获取会卡死 UI。所以这里返回的是一个  Future
                // （类似于 C++11 的  std::future  或 Java 的  CompletableFuture ）。
                // 我们通过  cameraProviderFuture.addListener({ ... }, ContextCompat.getMainExecutor(ctx))
                // 注册了一个回调：当相机大管家（Provider）准备好之后，再在主线程执行大括号里的逻辑。
                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)

                cameraProviderFuture.addListener({
                    val cameraProvider = cameraProviderFuture.get()

                    // 设置 Preview 用例
                    val preview = Preview.Builder().build().also {
                        // 设置预览的 SurfaceProvider
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }

                    // 选择后置摄像头
                    val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

                    try {
                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,             // 生命周期的宿主
                            cameraSelector,             // 选哪个镜头（后置）
                            preview,                    // preview 来预览画面
                            imageAnalysis               // imageAnalysis 来分析画面
                        )
                    } catch (exc: Exception) {
                        Log.e(TAG, "SimpleCameraPreview: Use case binding failed", exc)
                    }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            },
            update = { view ->
                // 在 Compose 重组时（例如 analyzer 发生变化），更新分析器
                imageAnalysis.setAnalyzer(cameraExecutor, analyzer)
            }, modifier = Modifier.fillMaxSize()
        )

        IconButton(
            onClick = onNavigateToSettings,
            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)
        ) {
            Icon(
                Icons.Default.Settings,
                contentDescription = stringResource(R.string.settings_title)
            )
        }

        scanResult.let { data ->
            Canvas(modifier = Modifier.fillMaxSize()) {
                val points = data?.points
                if (data != null && !points.isNullOrEmpty() && data.imageWidth > 0 && data.imageHeight > 0) {
                    // 模拟 PreviewView 的 FILL_CENTER：取较大的那个缩放比例，保证铺满视图，
                    // 超出部分会被裁掉，所以要居中偏移
                    val scale = maxOf(
                        size.width / data.imageWidth.toFloat(),
                        size.height / data.imageHeight.toFloat()
                    )
                    val offsetX = (size.width - data.imageWidth * scale) / 2f
                    val offsetY = (size.height - data.imageHeight * scale) / 2f

                    fun mapX(x: Float) = x * scale + offsetX
                    fun mapY(y: Float) = y * scale + offsetY

                    var minX = Float.POSITIVE_INFINITY
                    var minY = Float.POSITIVE_INFINITY
                    var maxX = Float.NEGATIVE_INFINITY
                    var maxY = Float.NEGATIVE_INFINITY

                    for (point in points) {
                        val x = mapX(point.x)
                        val y = mapY(point.y)
                        if (x < minX) minX = x
                        if (y < minY) minY = y
                        if (x > maxX) maxX = x
                        if (y > maxY) maxY = y
                    }

                    drawRect(
                        color = Color.Green,
                        topLeft = Offset(minX, minY),
                        size = Size(maxX - minX, maxY - minY),
                        style = Stroke(width = 8f)
                    )

                    for (point in points) {
                        drawCircle(
                            color = Color.Red,
                            radius = 12f,
                            center = Offset(mapX(point.x), mapY(point.y))
                        )
                    }
                }
            }
        }
        /*scanResult.value.let { data ->
            Canvas(modifier = Modifier.fillMaxSize()) {
                val points = data?.points
                if (!points.isNullOrEmpty()) {
                    // 计算缩放比例
                    val scaleX = size.width / data.imageWidth.toFloat()
                    val scaleY = size.height / data.imageHeight.toFloat()

                    // 找出一个包围着所有点的外接矩形
                    var minX = Float.MAX_VALUE
                    var minY = Float.MAX_VALUE
                    var maxX = Float.MIN_VALUE
                    var maxY = Float.MIN_VALUE

                    for (point in points) {
                        val x = point.x * scaleX
                        val y = point.y * scaleY

                        if (x < minX) minX = x
                        if (y < minY) minY = y
                        if (x > maxX) maxX = x
                        if (y > maxY) maxY = y
                    }

                    val padding = 20f

                    // 开始绘画
                    drawRect(
                        color = Color.Green,
                        topLeft = Offset(minX, minY),
                        size = Size(maxX - minX, maxY - minY),
                        style = Stroke(width = 8f)
                    )
                    // 画四个红点
                    for (point in points) {
                        val x = point.x * scaleX
                        val y = point.y * scaleY
                        drawCircle(
                            color = Color.Red,
                            radius = 12f,
                            center = Offset(x, y)
                        )
                    }
                }
            }
        }*/


        val textStr = scanResult?.let {
            stringResource(id = R.string.scan_result, it.text, it.decodeTime, it.format)
        } ?: stringResource(id = R.string.scanning)

        Text(
            text = textStr,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
                .background(Color(0x88000000), RoundedCornerShape(8.dp))
                .padding(16.dp)
        )
    }
}