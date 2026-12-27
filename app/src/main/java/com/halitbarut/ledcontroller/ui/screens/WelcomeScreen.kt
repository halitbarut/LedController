package com.halitbarut.ledcontroller.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.halitbarut.ledcontroller.R
import com.halitbarut.ledcontroller.ui.MainViewModel
import com.halitbarut.ledcontroller.ui.UiState
import com.halitbarut.ledcontroller.ui.components.SectionCard
import com.halitbarut.ledcontroller.ui.errorText
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

const val PROJECT_URL = "https://github.com/halitbarut/LedController"

@Composable
fun WelcomeScreen(state: UiState, viewModel: MainViewModel) {
    var typing by rememberSaveable { mutableStateOf(false) }
    val prompt = stringResource(R.string.scan_prompt)
    val browser = LocalUriHandler.current
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let(viewModel::pair)
    }
    Box(Modifier.fillMaxSize().safeDrawingPadding(), Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(24.dp))
            Box(
                Modifier
                    .size(112.dp)
                    .background(
                        Brush.linearGradient(listOf(Color(0xFFFF5F6D), Color(0xFFB04DFF), Color(0xFF2F9BFF))),
                        CircleShape,
                    ),
                Alignment.Center,
            ) { Icon(Icons.Rounded.Lightbulb, null, Modifier.size(56.dp), tint = Color.White) }
            Text(
                stringResource(R.string.welcome_title),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                stringResource(R.string.welcome_text),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            SectionCard(null) {
                listOf(R.string.step_install, R.string.step_pair, R.string.step_scan).forEachIndexed { index, step ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(32.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                            Alignment.Center,
                        ) { Text("${index + 1}", color = MaterialTheme.colorScheme.onPrimaryContainer) }
                        Text(stringResource(step), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                TextButton({ browser.openUri("$PROJECT_URL#readme") }, Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.install_guide))
                }
            }
            state.pairingError?.let {
                Text(errorText(it), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            }
            Button(
                onClick = {
                    scanner.launch(
                        ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt(prompt)
                            .setBeepEnabled(false).setOrientationLocked(false)
                    )
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                enabled = !state.pairing,
            ) {
                if (state.pairing) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.QrCodeScanner, null)
                }
                Text(
                    stringResource(if (state.pairing) R.string.pairing else R.string.scan_qr),
                    Modifier.padding(start = 12.dp),
                )
            }
            TextButton({ typing = true }, enabled = !state.pairing) { Text(stringResource(R.string.enter_link)) }
        }
    }
    if (typing) {
        var link by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { typing = false },
            title = { Text(stringResource(R.string.enter_link)) },
            text = {
                OutlinedTextField(
                    link, { link = it }, label = { Text(stringResource(R.string.link_label)) },
                    placeholder = { Text("ledcontroller://pair?…") }, maxLines = 5,
                )
            },
            confirmButton = {
                TextButton({
                    typing = false
                    viewModel.pair(link)
                }, enabled = link.isNotBlank()) { Text(stringResource(R.string.pair)) }
            },
            dismissButton = { TextButton({ typing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
