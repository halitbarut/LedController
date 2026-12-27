package com.halitbarut.ledcontroller.ui

import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.halitbarut.ledcontroller.R
import com.halitbarut.ledcontroller.data.Settings
import com.halitbarut.ledcontroller.ui.components.ConfirmDialog
import com.halitbarut.ledcontroller.ui.screens.EffectsScreen
import com.halitbarut.ledcontroller.ui.screens.LedPicker
import com.halitbarut.ledcontroller.ui.screens.LightScreen
import com.halitbarut.ledcontroller.ui.screens.SettingsScreen
import com.halitbarut.ledcontroller.ui.screens.WelcomeScreen
import com.halitbarut.ledcontroller.ui.theme.LedControllerTheme
import com.halitbarut.ledcontroller.ui.theme.isDark

private enum class Tab(val title: Int, val icon: ImageVector) {
    LIGHT(R.string.nav_light, Icons.Rounded.Lightbulb),
    EFFECTS(R.string.nav_effects, Icons.Rounded.AutoAwesome),
    SETTINGS(R.string.nav_settings, Icons.Rounded.Settings),
}

@Composable
fun App(viewModel: MainViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings = state.settings ?: return
    val dark = isDark(settings.theme)
    val activity = LocalActivity.current as? AppCompatActivity
    LaunchedEffect(dark) {
        // Status bar icons must follow the theme chosen in the app, not only the system theme.
        val style = SystemBarStyle.auto(Color.Transparent.toArgb(), Color.Transparent.toArgb()) { dark }
        activity?.enableEdgeToEdge(style, style)
    }
    LedControllerTheme(dark, settings.dynamicColor) {
        Surface(Modifier.fillMaxSize()) {
            if (settings.server == null) WelcomeScreen(state, viewModel) else Home(state, settings, viewModel)
        }
        state.offeredLink?.let { link ->
            ConfirmDialog(
                title = stringResource(R.string.pair_confirm_title),
                text = stringResource(R.string.pair_confirm_text, link.hosts.first()),
                confirm = stringResource(R.string.pair),
                onDismiss = viewModel::declineLink,
                onConfirm = { viewModel.pair(link) },
            )
        }
    }
}

@Composable
private fun Home(state: UiState, settings: Settings, viewModel: MainViewModel) {
    var tab by rememberSaveable { mutableStateOf(Tab.LIGHT) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val notice = state.notice?.let { errorText(it) }
    LaunchedEffect(notice) {
        if (notice != null) {
            snackbar.showSnackbar(notice)
            viewModel.noticeShown()
        }
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach {
                    NavigationBarItem(
                        selected = tab == it,
                        onClick = { tab = it },
                        icon = { Icon(it.icon, null) },
                        label = { Text(stringResource(it.title)) },
                    )
                }
            }
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (tab) {
            Tab.LIGHT -> LightScreen(state, settings, viewModel, { picking = true }, modifier)
            Tab.EFFECTS -> EffectsScreen(state, settings, viewModel, modifier)
            Tab.SETTINGS -> SettingsScreen(state, settings, viewModel, { picking = true }, modifier)
        }
    }
    if (picking) LedPicker(state, viewModel) { picking = false }
}
