package com.halitbarut.ledcontroller.ui.screens

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.halitbarut.ledcontroller.BuildConfig
import com.halitbarut.ledcontroller.R
import com.halitbarut.ledcontroller.data.Phone
import com.halitbarut.ledcontroller.data.Settings
import com.halitbarut.ledcontroller.data.ThemeMode
import com.halitbarut.ledcontroller.ui.MainViewModel
import com.halitbarut.ledcontroller.ui.UiState
import com.halitbarut.ledcontroller.ui.components.ConfirmDialog
import com.halitbarut.ledcontroller.ui.components.SectionCard
import com.halitbarut.ledcontroller.ui.theme.supportsDynamicColor

private val RELEASE_TIMES = listOf(30, 120, 600)

@Composable
fun SettingsScreen(
    state: UiState,
    settings: Settings,
    viewModel: MainViewModel,
    onPickLed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(state.online) { if (state.online) viewModel.loadPhones() }
    Box(modifier.fillMaxSize(), Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.nav_settings), Modifier.padding(horizontal = 4.dp),
                style = MaterialTheme.typography.headlineMedium,
            )
            LedCard(state, viewModel, onPickLed)
            ServerCard(state, settings, viewModel)
            AppearanceCard(settings, viewModel)
            AboutCard(state)
        }
    }
}

@Composable
private fun LedCard(state: UiState, viewModel: MainViewModel, onPickLed: () -> Unit) {
    var renaming by rememberSaveable { mutableStateOf(false) }
    val device = state.status?.led?.device
    SectionCard(stringResource(R.string.led)) {
        if (device != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(device.name)
                    Text(device.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton({ renaming = true }, enabled = state.online) { Text(stringResource(R.string.rename)) }
            }
        }
        OutlinedButton(onPickLed, Modifier.fillMaxWidth(), enabled = state.online) {
            Text(stringResource(if (device == null) R.string.select_led else R.string.change_led))
        }
        val current = state.status?.server?.idle_timeout
        Text(stringResource(R.string.release_after))
        Choices(
            // A value set with the command line is shown as well.
            (RELEASE_TIMES + listOfNotNull(current)).distinct().sorted(), current, state.online,
            label = {
                if (it % 60 == 0) stringResource(R.string.minutes, it / 60) else stringResource(R.string.seconds, it)
            },
            onSelect = viewModel::setIdleTimeout,
        )
        Note(stringResource(R.string.release_after_text))
    }
    if (renaming && device != null) {
        var name by rememberSaveable { mutableStateOf(device.name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.led_name)) },
            text = { OutlinedTextField(name, { name = it.take(60) }, singleLine = true) },
            confirmButton = {
                TextButton({
                    renaming = false
                    viewModel.renameLed(name.trim())
                }, enabled = name.isNotBlank()) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton({ renaming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun ServerCard(state: UiState, settings: Settings, viewModel: MainViewModel) {
    var removing by remember { mutableStateOf<Phone?>(null) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    SectionCard(stringResource(R.string.server)) {
        Column {
            state.status?.server?.let { Text(it.name) }
            Note(settings.server?.hosts.orEmpty().joinToString("\n"))
        }
        if (state.phones.isNotEmpty()) {
            Text(stringResource(R.string.phones), style = MaterialTheme.typography.titleSmall)
            state.phones.forEach { phone ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(phone.name)
                        if (phone.this_phone) Note(stringResource(R.string.this_phone))
                    }
                    if (!phone.this_phone) {
                        TextButton({ removing = phone }, enabled = state.online) { Text(stringResource(R.string.remove)) }
                    }
                }
            }
        }
        OutlinedButton({ leaving = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.unpair)) }
    }
    removing?.let { phone ->
        ConfirmDialog(
            stringResource(R.string.remove_phone_title), stringResource(R.string.remove_phone_text, phone.name),
            stringResource(R.string.remove), { removing = null },
        ) { viewModel.removePhone(phone.id) }
    }
    if (leaving) {
        ConfirmDialog(
            stringResource(R.string.unpair_title), stringResource(R.string.unpair_text),
            stringResource(R.string.remove), { leaving = false }, viewModel::unpair,
        )
    }
}

@Composable
private fun AppearanceCard(settings: Settings, viewModel: MainViewModel) = SectionCard(stringResource(R.string.appearance)) {
    Text(stringResource(R.string.theme))
    val themes = mapOf(
        ThemeMode.SYSTEM to R.string.theme_system,
        ThemeMode.LIGHT to R.string.theme_light,
        ThemeMode.DARK to R.string.theme_dark,
    )
    Choices(themes.keys.toList(), settings.theme, true, { stringResource(themes.getValue(it)) }, viewModel::setTheme)
    if (supportsDynamicColor) {
        Row(
            Modifier.fillMaxWidth().toggleable(settings.dynamicColor, role = Role.Switch, onValueChange = viewModel::setDynamicColor),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.dynamic_color), Modifier.weight(1f))
            Switch(settings.dynamicColor, null)
        }
    }
    Text(stringResource(R.string.language))
    val language = AppCompatDelegate.getApplicationLocales()[0]?.language ?: ""
    Choices(
        listOf("", "en", "tr"), language, true,
        label = {
            when (it) {
                "en" -> "English"
                "tr" -> "Türkçe"
                else -> stringResource(R.string.language_system)
            }
        },
        onSelect = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(it)) },
    )
}

@Composable
private fun AboutCard(state: UiState) = SectionCard(stringResource(R.string.about)) {
    val browser = LocalUriHandler.current
    Column {
        Text(stringResource(R.string.app_version, BuildConfig.VERSION_NAME))
        state.status?.server?.let { Text(stringResource(R.string.server_version, it.version)) }
    }
    TextButton({ browser.openUri(PROJECT_URL) }) { Text(stringResource(R.string.source_code)) }
}

@Composable
private fun Note(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun <T> Choices(options: List<T>, selected: T?, enabled: Boolean, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                enabled = enabled,
                icon = {},
            ) { Text(label(option), maxLines = 1) }
        }
    }
}
