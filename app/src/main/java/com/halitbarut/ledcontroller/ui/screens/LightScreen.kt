package com.halitbarut.ledcontroller.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.halitbarut.ledcontroller.R
import com.halitbarut.ledcontroller.data.Command
import com.halitbarut.ledcontroller.data.Settings
import com.halitbarut.ledcontroller.ui.Link
import com.halitbarut.ledcontroller.ui.MainViewModel
import com.halitbarut.ledcontroller.ui.UiState
import com.halitbarut.ledcontroller.ui.components.ColorWheel
import com.halitbarut.ledcontroller.ui.components.ErrorCard
import com.halitbarut.ledcontroller.ui.components.PercentSlider
import com.halitbarut.ledcontroller.ui.components.SectionCard
import com.halitbarut.ledcontroller.ui.effectName
import com.halitbarut.ledcontroller.ui.ledStatusText
import com.halitbarut.ledcontroller.ui.parseColor

private val PRESETS = listOf("#FFFFFF", "#FF9A3C", "#FF0000", "#FFD000", "#00FF00", "#00FFFF", "#0000FF", "#8000FF", "#FF00A0")

@Composable
fun LightScreen(
    state: UiState,
    settings: Settings,
    viewModel: MainViewModel,
    onPickLed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val usable = state.online && state.status?.led?.device != null
    Box(modifier.fillMaxSize(), Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                state.status?.led?.device?.name ?: stringResource(R.string.app_name),
                Modifier.padding(horizontal = 4.dp),
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            StatusRow(state)
            Problem(state, viewModel, onPickLed)
            PowerButton(state, usable) { viewModel.send(Command(power = !state.light.isOn)) }
            SectionCard(null) {
                PercentSlider(
                    stringResource(R.string.brightness), Icons.Rounded.BrightnessMedium,
                    state.light.brightness, usable, minimum = 1,
                ) { viewModel.send(Command(brightness = it)) }
            }
            ColorCard(state, settings, usable, viewModel)
        }
    }
}

@Composable
private fun StatusRow(state: UiState) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val good = Color(0xFF2E9E5B)
        val waiting = MaterialTheme.colorScheme.tertiary
        val bad = MaterialTheme.colorScheme.error
        val idle = MaterialTheme.colorScheme.outline
        val (serverText, serverColor) = when (state.link) {
            Link.CHECKING -> R.string.status_checking to waiting
            Link.ONLINE -> R.string.status_online to good
            Link.OFFLINE -> R.string.status_offline to bad
        }
        StatusPill(stringResource(R.string.server), stringResource(serverText), serverColor, Modifier.weight(1f))
        val led = state.ledStatus.takeIf { state.online }
        val ledColor = when (led) {
            "connected" -> good
            "connecting" -> waiting
            "error" -> bad
            else -> idle
        }
        StatusPill(stringResource(R.string.led), stringResource(ledStatusText(led)), ledColor, Modifier.weight(1f))
    }
}

@Composable
private fun StatusPill(name: String, status: String, color: Color, modifier: Modifier) {
    Surface(modifier, MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.padding(16.dp, 12.dp).semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(10.dp).background(color, CircleShape))
            Column {
                Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(status, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

@Composable
private fun Problem(state: UiState, viewModel: MainViewModel, onPickLed: () -> Unit) {
    val linkError = state.linkError
    val ledError = state.ledError
    when {
        state.link == Link.OFFLINE && linkError != null ->
            ErrorCard(linkError, action = stringResource(R.string.retry), onAction = viewModel::retry)
        !state.online -> Unit
        state.ledStatus == "not_configured" ->
            ErrorCard("led_not_configured", action = stringResource(R.string.select_led), onAction = onPickLed)
        ledError != null && state.ledStatus != "connecting" ->
            ErrorCard(ledError, action = stringResource(R.string.retry), onAction = viewModel::retry)
    }
}

@Composable
private fun PowerButton(state: UiState, enabled: Boolean, onClick: () -> Unit) {
    val light = state.light
    val haptics = LocalHapticFeedback.current
    val effectColors = state.effects.find { it.id == light.activeEffect }?.colors.orEmpty().map(::parseColor)
    val color by animateColorAsState(
        if (light.isOn) effectColors.firstOrNull() ?: parseColor(light.color)
        else MaterialTheme.colorScheme.surfaceContainerHighest,
        label = "light",
    )
    val glow by animateFloatAsState(if (light.isOn) 0.25f + light.brightness / 100f * 0.35f else 0f, label = "glow")
    val fill = if (light.isOn && effectColors.size > 1) {
        Brush.sweepGradient(effectColors + effectColors.first())
    } else {
        Brush.linearGradient(listOf(color, color))
    }
    val icon = when {
        !light.isOn -> MaterialTheme.colorScheme.onSurfaceVariant
        effectColors.size > 1 || color.luminance() > 0.4f -> Color.Black.copy(alpha = 0.8f)
        else -> Color.White
    }
    val action = stringResource(if (light.isOn) R.string.turn_off else R.string.turn_on)
    Column(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Box(
            Modifier.drawBehind {
                val radius = size.minDimension * 0.85f
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha = glow), Color.Transparent), center, radius), radius)
            },
            Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(148.dp)
                    .clip(CircleShape)
                    .background(fill, alpha = if (enabled) 1f else 0.5f)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    .clickable(enabled, role = Role.Switch) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onClick()
                    }
                    .semantics { contentDescription = action },
                Alignment.Center,
            ) { Icon(Icons.Rounded.PowerSettingsNew, null, Modifier.size(64.dp), tint = icon) }
            if (state.sending) CircularProgressIndicator(Modifier.size(168.dp), strokeWidth = 3.dp)
        }
        val description = when {
            state.sending -> stringResource(R.string.sending)
            light.power == null -> stringResource(R.string.light_unknown)
            !light.isOn -> stringResource(R.string.light_off)
            else -> light.activeEffect?.let { effectName(it) } ?: stringResource(R.string.light_on)
        }
        Text(description, style = MaterialTheme.typography.titleMedium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorCard(state: UiState, settings: Settings, enabled: Boolean, viewModel: MainViewModel) {
    val color = state.light.color.uppercase()
    val send = { value: String -> viewModel.send(Command(color = value)) }
    val saved = color in settings.favoriteColors
    SectionCard(null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.color), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            IconButton({ viewModel.toggleFavoriteColor(color) }) {
                Icon(
                    if (saved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    stringResource(if (saved) R.string.color_remove else R.string.color_save),
                    tint = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        ColorWheel(
            color, enabled, stringResource(R.string.color_wheel), send,
            Modifier.widthIn(max = 260.dp).fillMaxWidth().align(Alignment.CenterHorizontally),
        )
        Swatches(PRESETS, color.takeIf { state.light.activeEffect == null }, enabled, send)
        AnimatedVisibility(settings.favoriteColors.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.favorites), style = MaterialTheme.typography.titleSmall)
                Swatches(settings.favoriteColors, color.takeIf { state.light.activeEffect == null }, enabled, send)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Swatches(colors: List<String>, selected: String?, enabled: Boolean, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        colors.forEach { value ->
            val label = stringResource(R.string.color_value, value)
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(enabled, role = Role.Button) { onPick(value) }
                    .semantics { contentDescription = label },
                Alignment.Center,
            ) {
                val ring = if (value == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                Box(
                    Modifier
                        .size(38.dp)
                        .border(if (value == selected) 3.dp else 1.dp, ring, CircleShape)
                        .padding(5.dp)
                        .background(parseColor(value).copy(alpha = if (enabled) 1f else 0.38f), CircleShape)
                )
            }
        }
    }
}
