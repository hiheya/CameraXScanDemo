package work.icu007.camerascandemo.ui.scanner

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import work.icu007.camerascandemo.viewmodel.ScannerViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import work.icu007.camerascandemo.R
import work.icu007.camerascandemo.data.DecoderType


/*
 * Author: Charlie Liao
 * Time: 2026/6/27-14:16
 * E-mail: charlie.liao@icu007.work
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingScreen(
    onBack: () -> Unit,
    viewModel: ScannerViewModel = viewModel()
) {
    val selectedDecoderType by viewModel.currentDecoder.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {Text(stringResource(R.string.settings_title))},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Default.ArrowBack,
                            contentDescription = stringResource(R.string.back_desc)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier
            .padding(innerPadding)
            .fillMaxSize()
            .padding(16.dp)
        ) {
            Text(
                text = stringResource(R.string.select_decoder_engine),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            var decoderExpanded by remember { mutableStateOf(false) }

            ExposedDropdownMenuBox(
                expanded = decoderExpanded,
                onExpandedChange = { decoderExpanded = !decoderExpanded },
                modifier = Modifier.padding(bottom = 24.dp)
            ) {
                TextField(
                    value = selectedDecoderType.displayName,
                    onValueChange = {},
                    readOnly = true,
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = decoderExpanded)
                    },
                    modifier = Modifier
                        .menuAnchor(MenuAnchorType.PrimaryNotEditable, true)
                        .fillMaxWidth()
                )

                ExposedDropdownMenu(
                    expanded = decoderExpanded,
                    onDismissRequest = { decoderExpanded = false }
                ) {
                    DecoderType.entries.forEach { type ->
                        DropdownMenuItem(
                            text = { Text(type.displayName) },
                            onClick = {
                                viewModel.setDecoder(type)
                                decoderExpanded = false
                            }
                        )
                    }
                }
            }


            val scanInterval by viewModel.scanInterval.collectAsState()

            Text(
                text = stringResource(R.string.select_decoder_interval),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            var sliderPosition by remember(scanInterval) { mutableFloatStateOf(scanInterval.toFloat()) }

            Text(text = "${sliderPosition.toInt()} ms",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(bottom = 8.dp))

            Slider(
                value = sliderPosition,
                onValueChange = { sliderPosition = it },
                onValueChangeFinished = { viewModel.setScanInterval(sliderPosition.toInt()) },
                valueRange = 100f..2000f,
                steps = 18,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}