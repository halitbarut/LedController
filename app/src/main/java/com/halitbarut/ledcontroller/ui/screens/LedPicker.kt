package com.halitbarut.ledcontroller.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.halitbarut.ledcontroller.R
import com.halitbarut.ledcontroller.ui.MainViewModel
import com.halitbarut.ledcontroller.ui.UiState
import com.halitbarut.ledcontroller.ui.errorText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LedPicker(state: UiState, viewModel: MainViewModel, onClose: () -> Unit) {
    LaunchedEffect(Unit) { viewModel.scan() }
    ModalBottomSheet({
        viewModel.cancelLedSelection()
        onClose()
    }) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.select_led), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.select_led_text), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.scanning) {
                Text(stringResource(R.string.searching_leds))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                state.scanError?.let { Text(errorText(it), color = MaterialTheme.colorScheme.error) }
                if (state.foundLeds?.isEmpty() == true) Text(stringResource(R.string.no_leds))
                state.foundLeds.orEmpty().forEach { led ->
                    ListItem(
                        headlineContent = { Text(led.name) },
                        supportingContent = {
                            Text(led.address + (led.rssi?.let { "\n" + stringResource(R.string.signal, it) } ?: ""))
                        },
                        leadingContent = { Icon(Icons.Rounded.Lightbulb, null) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clip(MaterialTheme.shapes.large).clickable {
                            viewModel.selectLed(led)
                            onClose()
                        },
                    )
                }
                FilledTonalButton(viewModel::scan, Modifier.fillMaxWidth()) { Text(stringResource(R.string.search_again)) }
            }
        }
    }
}
