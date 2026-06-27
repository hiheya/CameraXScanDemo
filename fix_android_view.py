import os

file_path = r'D:\AndroidStudioProjects\CamScan\app\src\main\java\work\icu007\camerascandemo\ui\scanner\SimpleCameraPreview.kt'

with open(file_path, 'r', encoding='utf-8') as f:
    content = f.read()

# 1. We need to remember `imageAnalysis` outside the AndroidView.
# Find the start of AndroidView
android_view_idx = content.find('AndroidView(')

if android_view_idx != -1:
    image_analysis_code = """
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
        
        """
    # Insert it right before AndroidView
    content = content[:android_view_idx] + image_analysis_code + content[android_view_idx:]
    
# 2. Remove the old imageAnalysis initialization inside factory
# It looks like:
# val imageAnalysis = ImageAnalysis.Builder() ... .build()
# imageAnalysis.setAnalyzer(cameraExecutor, analyzer)
old_image_analysis_start = content.find('val imageAnalysis = ImageAnalysis.Builder()', android_view_idx)
old_image_analysis_end = content.find('// 选择后置摄像头', old_image_analysis_start)

if old_image_analysis_start != -1 and old_image_analysis_end != -1:
    # We remove this entire block
    content = content[:old_image_analysis_start] + content[old_image_analysis_end:]

# 3. Add update block to AndroidView
update_block = """,
            update = { view ->
                // 在 Compose 重组时（例如 analyzer 发生变化），更新分析器
                imageAnalysis.setAnalyzer(cameraExecutor, analyzer)
            }"""
            
modifier_idx = content.find(', modifier = Modifier.fillMaxSize()')
if modifier_idx != -1:
    content = content[:modifier_idx] + update_block + content[modifier_idx:]
    
with open(file_path, 'w', encoding='utf-8') as f:
    f.write(content)
print("Fix applied successfully!")
