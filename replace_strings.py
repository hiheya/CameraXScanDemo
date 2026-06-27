import os

file_path = r'D:\AndroidStudioProjects\CamScan\app\src\main\java\work\icu007\camerascandemo\MainActivity.kt'

with open(file_path, 'r', encoding='utf-8') as f:
    content = f.read()

# Replace import if needed
if 'import androidx.compose.ui.res.stringResource' not in content:
    content = content.replace('import androidx.compose.ui.unit.dp', 'import androidx.compose.ui.unit.dp\nimport androidx.compose.ui.res.stringResource\nimport work.icu007.camerascandemo.R')

# Replace the text assignment
target_text = '''        val textStr = scanResult?.let {
            "结果: ${it.text} \\n耗时: ${it.decodeTime} ms\\n码制: ${it.format}"
        } ?: "Scanning..."'''

replacement_text = '''        val textStr = scanResult?.let {
            stringResource(id = R.string.scan_result, it.text, it.decodeTime, it.format)
        } ?: stringResource(id = R.string.scanning)'''

if target_text in content:
    content = content.replace(target_text, replacement_text)
    with open(file_path, 'w', encoding='utf-8') as f:
        f.write(content)
    print("Replace successful!")
else:
    print("Target text not found. Let's try an alternate match.")
    
    # Alternate match in case whitespace differs
    target_text_alt = '''        val textStr = scanResult?.let {
            "结果: ${it.text} \n耗时: ${it.decodeTime} ms\n码制: ${it.format}"
        } ?: "Scanning..."'''
        
    if target_text_alt in content:
        content = content.replace(target_text_alt, replacement_text)
        with open(file_path, 'w', encoding='utf-8') as f:
            f.write(content)
        print("Replace successful (alt)!")
    else:
        print("Still not found. Printing context around textStr:")
        for line in content.split('\\n'):
            if 'textStr' in line:
                print(line)
