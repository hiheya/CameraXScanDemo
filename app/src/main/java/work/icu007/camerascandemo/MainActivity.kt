package work.icu007.camerascandemo

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.king.wechat.qrcode.WeChatQRCodeDetector
import org.opencv.android.OpenCVLoader
import work.icu007.camerascandemo.data.ScanResultData
import work.icu007.camerascandemo.ui.scanner.SettingScreen
import work.icu007.camerascandemo.ui.scanner.SimpleCameraPreview
import work.icu007.camerascandemo.ui.theme.CameraScanDemoTheme

// 定义TAG
private const val TAG = "MainActivity"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        OpenCVLoader.initLocal()
        WeChatQRCodeDetector.init(this)
        setContent {
            CameraScanDemoTheme {
                CameraPreviewScreen()
            }
        }
    }
}

@Composable
fun CameraPreviewScreen() {
    val context = LocalContext.current
    val activity = context as? Activity

    // 权限状态用一个枚举来表达，比布尔值更清晰
    var permissionState by remember { mutableStateOf(PermissionState.UNKNOWN) }

    val permissionLauncher: ActivityResultLauncher<String> = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            permissionState = when {
                granted -> PermissionState.GRANTED
                activity != null && activity.shouldShowRequestPermissionRationale(
                    android.Manifest.permission.CAMERA
                ) -> PermissionState.DENIED_CAN_RETRY
                else -> PermissionState.DENIED_PERMANENTLY
            }
        }
    )

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (granted) {
            permissionState = PermissionState.GRANTED
        } else {
            permissionLauncher.launch(android.Manifest.permission.CAMERA)
        }
    }

    val navController = rememberNavController()

    when (permissionState) {
        PermissionState.GRANTED -> {
            NavHost(navController = navController, startDestination = "scanner") {
                composable("scanner") {
                    SimpleCameraPreview(onNavigateToSettings = { navController.navigate("settings") })
                }
                composable("settings") {
                    SettingScreen(onBack = { navController.popBackStack() })
                }
            }
        }

        PermissionState.DENIED_CAN_RETRY -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.permission_note),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 32.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(onClick = {
                        permissionLauncher.launch(android.Manifest.permission.CAMERA)
                    }) {
                        Text(stringResource(R.string.retry_request_permission))
                    }
                }
            }
        }

        PermissionState.DENIED_PERMANENTLY -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.permission_denied_permanently_note),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 32.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(onClick = {
                        // 跳转到应用详情设置页，让用户手动开权限
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)
                        )
                        context.startActivity(intent)
                    }) {
                        Text(stringResource(R.string.go_to_settings))
                    }
                }
            }
        }

        PermissionState.UNKNOWN -> {
            // 初始状态，等 LaunchedEffect 跑完，这里基本是一闪而过，可以放个空白或 Loading
        }
    }
}

private enum class PermissionState {
    UNKNOWN, GRANTED, DENIED_CAN_RETRY, DENIED_PERMANENTLY
}

/*@Composable
fun SimpleCameraPreview() {

    // 获取当前 context
    val context = LocalContext.current

    val viewModel: ScannerViewModel = viewModel()

    val scanResult by viewModel.scanResult.collectAsState()


    //
    val lifecycleOwner = LocalLifecycleOwner.current
    Box(modifier = Modifier.fillMaxSize()) {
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

                    val imageAnalysis = ImageAnalysis.Builder()
                        .setResolutionSelector(
                            ResolutionSelector.Builder()
                                //.setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                                .setResolutionStrategy(
                                    ResolutionStrategy(
                                        android.util.Size(1280, 720),
                                        // 指定的边界尺寸不可用时，CameraX 会回退选择最接近的更高分辨率尺寸。
                                        // 如果 CameraX 仍然找不到任何可用的分辨率，它将回退到选择其他较低的分辨率。
                                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                                    )
                                )
                                .build()
                        )
                        // 采用非阻塞模式，如果分析器处理太慢，系统会丢弃最新的帧而不是阻塞队列
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()

                    imageAnalysis.setAnalyzer(
                        Executors.newSingleThreadExecutor(),
                        ScannerAnalyzer(decoder = MlKitDecoder()) { result ->
                            viewModel.onScanSuccess(result)

                            if (result != null) {
                                val vibrator = ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                    vibrator.vibrate(
                                        VibrationEffect.createOneShot(100, VibrationEffect.DEFAULT_AMPLITUDE)
                                    )
                                } else {
                                    @Suppress("DEPRECATION")
                                    vibrator.vibrate(100)
                                }
                            }

                        })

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
            }, modifier = Modifier.fillMaxSize()
        )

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
        *//*scanResult.value.let { data ->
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
        }*//*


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
}*/

@Composable
fun Greeting(name: String, modifier: Modifier = Modifier) {
    Text(
        text = "Hello $name!",
        modifier = modifier
    )
}

// Kotlin 的扩展函数，给 ByteBuffer 增加了一个直接转 ByteArray 的方法
fun java.nio.ByteBuffer.toByteArray(): ByteArray {
    rewind()    // 把指针拨回 0
    val data = ByteArray(remaining())
    get(data)   // 复制数据到数组
    return data
}

class QRCodeAnalyzer(private val onSuccess: (ScanResultData) -> Unit) : ImageAnalysis.Analyzer {

    private var lastAnalyzedTimeStamp = 0L
    private val reader = MultiFormatReader()
    override fun analyze(image: ImageProxy) {
        /*val currentTimestamp = System.currentTimeMillis()
        if (currentTimestamp - lastAnalyzedTimeStamp >= 500) {
            val width = image.width
            val height = image.height
            // y 通道的 数据缓存
            val buffer = image.planes[0].buffer

            // remaining() 作用是: 返回此缓冲区当前可读元素的数量。
            val bytes = ByteArray(buffer.remaining())
//            buffer.get(bytes)

            Log.d(TAG, "analyze: 拿到一帧图像: $width x $height, Y通道大小: ${bytes.size} bytes")
            lastAnalyzedTimeStamp = currentTimestamp
        }*/

        val currentTimestamp = System.currentTimeMillis()

        if (currentTimestamp - lastAnalyzedTimeStamp >= 500) {

            // 直接转换为 位图
            val bitmap = image.toBitmap()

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


            /*// 1. 提取y通道
            val buffer = image.planes[0].buffer
            val data = buffer.toByteArray()
            val width = image.width
            val height = image.height

            // 2. 构建ZXing的 明亮度源
            val source = PlanarYUVLuminanceSource(
                data,
                width,
                height,
                0, 0, width, height,  // 扫描区域 全图
                false
            )

            // 3. 构建二值化位图
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))*/

            // 4. 开始解码
            try {
                val result = reader.decode(binaryBitmap)
                onSuccess(
                    ScanResultData(
                        result.text,
                        result.barcodeFormat.name,
                        result.resultPoints,
                        System.currentTimeMillis() - currentTimestamp,
                        rotatedBitmap.width,
                        rotatedBitmap.height
                    )
                )
                Log.d(TAG, "analyze: 解码成功: ${result.text}")

            } catch (e: NotFoundException) {
                // 没有找到二维码，属于正常情况，忽略异常
                Log.d(TAG, "analyze: not found barcode")
            } finally {
                lastAnalyzedTimeStamp = currentTimestamp
            }
        }

        image.close()
    }

}

@androidx.compose.ui.tooling.preview.Preview(showBackground = true)
@Composable
fun GreetingPreview() {
    CameraScanDemoTheme {
        Greeting("Android")
    }
}
