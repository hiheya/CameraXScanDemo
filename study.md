## CameraXScan

### 认识CameraX

Android的相机API经历过 Camera1 和 Camera2 两个阶段，都很难用 尤其是处理各种机型兼容时，于是Google推出了现代相机库 **CameraX** 。它的核心概念是 Use Case（用例）。你不需要关心硬件细节，只需要告诉 CameraX 你要什么：

- Preview: "我要把画面显示在屏幕上"
- ImageCapture: "我要拍照并保存高清图片"
- ImageAnalysis: "我要每一帧的像素数据来做扫码分析"（这是此项目最核心的用例）

添加依赖：

```kotlin
val camerax_version = "1.3.0"
implementation("androidx.camera:camera-core:${camerax_version}")
implementation("androidx.camera:camera-camera2:${camerax_version}")
implementation("androidx.camera:camera-lifecycle:${camerax_version}")
implementation("androidx.camera:camera-view:${camerax_version}")
```

权限声明：
```xml
<uses-feature android:name="android.hardware.camera" android:required="true" />
<uses-permission android:name="android.permission.CAMERA" />
```

页面启动时动态申请权限：

```kotlin
var hasCameraPermission by remember { mutableStateOf(false) }

    // 会返回一个 ActivityResultLauncher，用于实际启动 Activity（可以调用它的 launch()方法）。
    val permissionLauncher: ActivityResultLauncher<String> = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {
            hasCameraPermission = it
        }
    )

    // LaunchedEffect是一个 Composable 函数，用于在组合（composition）的生命周期内启动一个协程。
    // 它会在进入组合时自动执行传入的 block（挂起函数块），并在离开组合或 key发生变化时自动取消该协程。
    LaunchedEffect(Unit) {
        permissionLauncher.launch(android.Manifest.permission.CAMERA)
    }

    if (hasCameraPermission) {
        // TODO
    } else {
        Text("需要相机权限才能扫码", modifier = Modifier.fillMaxSize())
    }
```

创建 CameraPreview Composable

```kotlin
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
                            lifecycleOwner,             // 生命周期的宿主（也就是我们当前的 Activity 页面）
                            cameraSelector,             // 选哪个镜头（后置）
                            preview,                    // 使用实例 preview 来预览画面
                        )
                    } catch (exc: Exception) {
                        Log.e(TAG, "SimpleCameraPreview: Use case binding failed", exc)
                    }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            }, modifier = Modifier.fillMaxSize()
        )
```

### 解码实现
能把画面显示出来只是第一步。要进行扫码，我们需要的是每一帧的像素数据。在 CameraX 中，这就轮到第二个核心 Use Case 出场了：ImageAnalysis（图像分析）。

#### 什么是 YUV_420_888？为什么不是 RGB？
假设相机的分辨率是 1920x1080，帧率是 30fps。如果每一帧都以标准的 RGB（每个像素 3 字节）格式输出：

- 1 帧 = 1920 * 1080 * 3 字节 ≈ 6 MB
- 1 秒 = 6 MB * 30 ≈ 180 MB/s 的内存带宽！

这对于移动设备来说是毁灭性的。为了优化，相机的底层硬件默认输出的格式往往是 YUV。

YUV 将图像分为：

- Y (Luma)：明亮度（其实就是黑白画面，包含了绝大部分轮廓信息）。
- U 和 V (Chroma)：色彩浓度。

人眼对亮度敏感，对色彩不敏感。所以在 YUV_420 格式中，每 4 个 Y 像素才共享 1 个 U 和 1 个 V 像素。这使得数据量直接减少了 50%。而且对于扫码来说，我们往往 **只需要 Y 通道（黑白画面）** 就可以进行解码了，这极大地提升了处理速度！

#### 创建 Analyzer

我们需要写一个类，实现 `CameraX` 提供的 `ImageAnalysis.Analyzer` 接口。相机会源源不断地把最新的 `ImageProxy`（装载着像素数据的对象）喂给这个类的 `analyze` 方法。

```kotlin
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
```

#### 在 Preview 旁边绑定 ImageAnalyzer 

```kotlin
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
                            scanResult.value = result

                            if (result.text.isNotEmpty()) {
                                val vibrator =
                                    ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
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

                        })
```

#### 绑定到生命周期

修改cameraProvider的 bindToLifecycle 调用，把 imageAnalysis 也传进去：

```kotlin
cameraProvider.bindToLifecycle(
    lifecycleOwner,
    cameraSelector,
    preview,
    imageAnalysis // <-- 把分析用例也加进来
)
```

### 接入 ZXing 解码库

1. ZXing的解码流水线：

   - LuminanceSource (明亮度源)：这就是我们上一课讲的 Y 通道。ZXing 只需要黑白画面！
   - Binarizer (二值化器)：把一张灰度图（每个像素 0-255）变成一张 **绝对的黑白图** （只有 0 和 1），通常用 HybridBinarizer 算法来抵抗光照不均。
   - BinaryBitmap：封装好的黑白位图，也是解码器的最终输入。
   - Reader：解码器（如 MultiFormatReader），负责在这个黑白迷宫里找出二维码。

2. 添加依赖：

    ```kotlin
    implementation("com.google.zxing:core:3.5.3")
    ```

3. 新建 BarcodeDecoder

    ```kotlin
    package work.icu007.camerascandemo.analyzer

    import androidx.camera.core.ImageProxy
    import work.icu007.camerascandemo.viewmodel.ScanResultData
    
    
    /*
    * Author: Charlie Liao
    * Time: 2026/6/24-10:22
    * E-mail: charlie.liao@icu007.work
    */
    
    interface BarcodeDecoder {
        fun decode(image: ImageProxy): ScanResultData?
    }
    ```

4. 新建 ZXingDecoder

    ```kotlin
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
    
            // 针对相机旋转处理灰度图
            var rotatedData = yData
            var rotatedWidth = width
            var rotatedHeight = height
    
            if (rotationDegrees == 90) {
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
            } else if (rotationDegrees == 270) {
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
            } else if (rotationDegrees == 180) {
                rotatedData = ByteArray(width * height)
                val total = width * height
                for (i in 0 until total) {
                    rotatedData[i] = yData[total - 1 - i]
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
    ```
   
5. 内存对齐与Row Stride

   在底层硬件中，为了提高内存读取速度，图像的每一行可能并不是紧密排列的。比如图像宽度是 1080，但硬件为了凑齐特定字节的整数倍（如 64 字节对齐），会在每一行末尾塞入无用的“填充字节（Padding）”。

   此时，宽度 (Width) = 1080，但 行跨度 (Row Stride) = 1088。如果我们像上一课那样直接 toByteArray()，画面就全乱套（倾斜撕裂）了，根本不可能解出来。

6.  现代 CameraX 的救星：toBitmap()
    过去，开发者必须手写大量的 C++ 代码（或者繁琐的 Kotlin 循环）来剔除 Padding 并旋转 YUV 数组（非常痛苦）。好消息是，CameraX 现在的版本内置了 image.toBitmap() 方法，它会在底层自动帮我们处理好复杂的 YUV 到 RGB 转换和 Row Stride 问题！

### 将结果显示到屏幕上

在传统的 Java/C++ GUI 开发中，如果想更新文字，通常是拿到控件的指针（如 textView.setText(...)）。

但在 Jetpack Compose 中，UI 是**数据驱动**的。不能直接修改控件，您只能修改**状态 (State)**。当状态改变时，Compose 引擎会自动刷新与该状态绑定的部分 UI。这叫“重组（Recomposition）”。

打通 Analyzer 与 UI 界面的桥梁：高阶函数 (Callback)
在 C++ 中，可能会传递一个函数指针。在 Kotlin 中，我们将使用**高阶函数（Higher-Order Function）**。

新建一个 ScannerAnalyzer 

```kotlin
class ScannerAnalyzer(
    private val decoder: BarcodeDecoder,
    val onResult: (ScanResultData?) -> Unit
) : ImageAnalysis.Analyzer {
    private var lastAnalyzedTimeStamp = 0L

    override fun analyze(image: ImageProxy) {
        image.use { imageProxy ->
            val currentTimestamp = System.currentTimeMillis()
            if (currentTimestamp - lastAnalyzedTimeStamp >= 100) {
                lastAnalyzedTimeStamp = currentTimestamp
                onResult(decoder.decode(imageProxy))
            }
        }
    }
}
```
ScannerAnalyzer接收两个参数 BarcodeDecoder和 (ScanResultData?) -> Unit 函数

最后只需要在扫码成功的地方，把结果传给这个回调。如此处的：onResult(decoder.decode(imageProxy))

接下来就是在 Compose 中声明状态，并使用 Box 叠加 UI

代码实现：

```kotlin
@Composable
fun SimpleCameraPreview() {

    // 获取当前 context
    val context = LocalContext.current

    val scanResult = remember { mutableStateOf<ScanResultData?>(null) }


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
                            scanResult.value = result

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

        scanResult.value.let { data ->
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


        val textStr = scanResult.value?.let {
            "结果: ${it.text} \n耗时: ${it.decodeTime} ms\n码制: ${it.format}"
        } ?: "Scanning..."

        Text(
            text = textStr,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)     // 四周留白
                .background(Color(0x88000000), RoundedCornerShape(8.dp))
                .padding(16.dp)     // 文字留白
        )
    }
}
```

### 引入Google ML Kit

如果用刚才的 ZXing 去扫一个很小、有点模糊、或者角度很刁钻的二维码，会发现它解不出来。这是因为 ZXing 采用的是传统的图形学算法（寻找定位角）。

现在，可以引入 Google ML Kit。它使用了**端侧机器学习（Machine Learning）**模型。这不仅带来了十倍的性能提升，而且它还能在全黑的背景里瞬间找出一张模糊的条形码！

#### 添加依赖

```kotlin
implementation("com.google.mlkit:barcode-scanning:17.2.0")
```

新建MlKitDecoder

```kotlin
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
```

### 引入WechatQR

对于国内的 Android 开发者来说，还有一个绕不开的神器：**微信开源扫码引擎 (WeChatQRCode)**。它在处理严重破损、远距离和小角度的二维码时，有着近乎玄学的成功率（因为微信团队引入了超分辨率模型）。

与纯 Java 编写的 ZXing 不同，微信扫码库底层是基于强大的 OpenCV 用 C++ 编写的。在 Android 中，要运行 C++ 代码，需要通过 JNI（Java Native Interface）调用编译好的 .so 动态链接库。这一块常常伴随着极易崩溃的 ABI 架构兼容问题。

所幸，国内开源社区的大佬 Jenly1314 将它完美封装成了一个 Android 库，我们只需要像之前一样调用即可。

#### 添加依赖

1. 引入 JitPack 仓库
   打开工程根目录的 settings.gradle.kts，找到 dependencyResolutionManagement 块，添加 JitPack：
   ```kotlin
   pluginManagement {
       repositories {
           google {
               content {
                   includeGroupByRegex("com\\.android.*")
                   includeGroupByRegex("com\\.google.*")
                   includeGroupByRegex("androidx.*")
               }
           }
           mavenCentral()
           maven { url = uri("https://jitpack.io") }        // 添加这一行
           gradlePluginPortal()
       }
   }
   ```
2. 添加依赖与 ABI 过滤
   打开 app/build.gradle.kts，在 defaultConfig { ... } 中添加 NDK 架构过滤
   ```kotlin
    defaultConfig {
        applicationId = "work.icu007.camerascandemo"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // add begin
        ndk {
            abiFilters += setOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
        }
        // add end
    }
   ```
   在 dependencies { ... } 块中添加微信扫码库（v2.5.0）：
   ```kotlin
    implementation("com.github.jenly1314.WeChatQRCode:wechat-qrcode:2.5.0")
    implementation("com.github.jenly1314.WeChatQRCode:opencv:2.5.0")
    implementation("com.github.jenly1314.WeChatQRCode:opencv-armv7a:2.5.0")
    implementation("com.github.jenly1314.WeChatQRCode:opencv-armv64:2.5.0")
   ```
3. 初始化微信扫码库：
   底层 C++ 库在运行时需要被“手动唤醒”（即通过 JNI 的  System.loadLibrary  把  .so  文件加载到内存中）。Jenly 的微信扫码库底层依赖了 OpenCV，但有时候它自身内部的自动唤醒机制会失效（特别是不同设备或不同版本库组合时）。

   解决方案：
   我们必须在初始化微信引擎之前，先手动显式唤醒 OpenCV。
   MainActivity.kt ，在  onCreate  里面

   // 1. 显式唤醒底层的 OpenCV C++ 核心库
   org.opencv.android.OpenCVLoader.initLocal()

   // 2. 然后再初始化微信扫码检测器
   com.king.wechat.qrcode.WeChatQRCodeDetector.init(this)
4. 编写 WeChatDecoder
   ```kotlin
    class WeChatDecoder : BarcodeDecoder {
    private val FORMAT = "QR_CODE"
    override fun decode(image: ImageProxy): ScanResultData? {
        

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
            }
        } catch (e: Exception) {
           e.printStackTrace()
        }
        return null
    }
    }
   ```
   

