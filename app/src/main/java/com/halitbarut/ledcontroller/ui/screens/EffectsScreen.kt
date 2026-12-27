package com.halitbarut.ledcontroller.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.halitbarut.ledcontroller.R
import com.halitbarut.ledcontroller.data.Command
import com.halitbarut.ledcontroller.data.Effect
import com.halitbarut.ledcontroller.data.Settings
import com.halitbarut.ledcontroller.ui.EFFECT_GROUPS
import com.halitbarut.ledcontroller.ui.MainViewModel
import com.halitbarut.ledcontroller.ui.UiState
import com.halitbarut.ledcontroller.ui.components.ErrorCard
import com.halitbarut.ledcontroller.ui.components.PercentSlider
import com.halitbarut.ledcontroller.ui.components.SectionCard
import com.halitbarut.ledcontroller.ui.effectName
import com.halitbarut.ledcontroller.ui.parseColor

@Composable
fun EffectsScreen(state: UiState, settings: Settings, viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val enabled = state.online && state.status?.led?.device != null
    val active = state.light.activeEffect.takeIf { state.light.isOn }
    val favorites = settings.favoriteEffects.mapNotNull { id -> state.effects.find { it.id == id } }

    fun LazyListScope.effects(section: String, list: List<Effect>) = items(list, key = { "$section/${it.id}" }) {
        EffectRow(
            it, it.id == active, it.id in settings.favoriteEffects, enabled,
            onSelect = { viewModel.send(Command(effect = it.id)) },
            onFavorite = { viewModel.toggleFavoriteEffect(it.id) },
        )
    }

    Box(modifier.fillMaxSize(), Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = 600.dp),
            contentPadding = PaddingValues(16.dp, 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.nav_effects), Modifier.padding(horizontal = 4.dp),
                    style = MaterialTheme.typography.headlineMedium,
                )
            }
            val error = state.linkError ?: state.ledError
            if (error != null) {
                item { ErrorCard(error, action = stringResource(R.string.retry), onAction = viewModel::retry) }
            }
            if (state.effects.isEmpty()) {
                item { Text(stringResource(R.string.effects_empty), Modifier.padding(4.dp)) }
            }
            if (active != null) {
                item {
                    SectionCard(effectName(active)) {
                        PercentSlider(
                            stringResource(R.string.speed), Icons.Rounded.Speed, state.light.speed, enabled, minimum = 1,
                        ) { viewModel.send(Command(speed = it)) }
                    }
                }
            }
            if (favorites.isNotEmpty()) {
                item { Heading(stringResource(R.string.favorites)) }
                effects("favorites", favorites)
            }
            EFFECT_GROUPS.forEach { (group, title) ->
                val members = state.effects.filter { it.group == group }
                if (members.isEmpty()) return@forEach
                item { Heading(stringResource(title), if (group == "strobe") stringResource(R.string.strobe_warning) else null) }
                effects(group, members)
            }
        }
    }
}

@Composable
private fun Heading(text: String, note: String? = null) {
    Column(Modifier.padding(start = 4.dp, top = 16.dp, end = 4.dp)) {
        Text(
            text, Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        )
        if (note != null) {
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun EffectRow(
    effect: Effect,
    selected: Boolean,
    favorite: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    onFavorite: () -> Unit,
) {
    val name = effectName(effect.id)
    val colors = effect.colors.map(::parseColor)
    val scheme = MaterialTheme.colorScheme
    ListItem(
        headlineContent = { Text(name) },
        leadingContent = {
            Box(Modifier.size(40.dp).background(preview(effect.group, colors), CircleShape))
        },
        trailingContent = {
            IconButton(onFavorite) {
                Icon(
                    if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    stringResource(if (favorite) R.string.favorite_remove else R.string.favorite_add, name),
                    tint = if (favorite) scheme.tertiary else scheme.onSurfaceVariant,
                )
            }
        },
        colors = ListItemDefaults.colors(
            containerColor = if (selected) scheme.secondaryContainer else scheme.surfaceContainer,
            headlineColor = if (selected) scheme.onSecondaryContainer else scheme.onSurface,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .selectable(selected, enabled, Role.RadioButton, onClick = onSelect),
    )
}

/** Soft transitions for fading effects, hard edges for jumping and flashing ones. */
private fun preview(group: String, colors: List<Color>): Brush {
    val soft = group == "crossfade" || group == "fade"
    val shown = if (colors.size == 1) listOf(colors[0], colors[0].copy(alpha = 0.15f)) else colors
    if (soft) return if (colors.size == 1) Brush.verticalGradient(shown) else Brush.sweepGradient(shown + shown[0])
    val stops = shown.flatMapIndexed { index, color ->
        listOf(index.toFloat() / shown.size to color, (index + 1f) / shown.size to color)
    }
    return Brush.sweepGradient(*stops.toTypedArray())
}
