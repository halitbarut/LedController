package com.halitbarut.ledcontroller.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.halitbarut.ledcontroller.R

private val ERRORS = mapOf(
    "server_unreachable" to R.string.error_server_unreachable,
    "server_changed" to R.string.error_server_changed,
    "unauthorized" to R.string.error_unauthorized,
    "pairing_invalid" to R.string.error_pairing_invalid,
    "too_many_attempts" to R.string.error_too_many_attempts,
    "link_invalid" to R.string.error_link_invalid,
    "led_not_configured" to R.string.error_led_not_configured,
    "led_not_found" to R.string.error_led_not_found,
    "led_connection_failed" to R.string.error_led_connection_failed,
    "led_no_reply" to R.string.error_led_no_reply,
    "led_unsupported" to R.string.error_led_unsupported,
    "bluetooth_unavailable" to R.string.error_bluetooth_unavailable,
)

private val EFFECTS = mapOf(
    "jump_3" to R.string.effect_jump_3,
    "jump_7" to R.string.effect_jump_7,
    "crossfade_3" to R.string.effect_crossfade_3,
    "crossfade_7" to R.string.effect_crossfade_7,
    "crossfade_red_green" to R.string.effect_crossfade_red_green,
    "crossfade_red_blue" to R.string.effect_crossfade_red_blue,
    "crossfade_green_blue" to R.string.effect_crossfade_green_blue,
    "fade_red" to R.string.effect_fade_red,
    "fade_green" to R.string.effect_fade_green,
    "fade_blue" to R.string.effect_fade_blue,
    "fade_yellow" to R.string.effect_fade_yellow,
    "fade_cyan" to R.string.effect_fade_cyan,
    "fade_magenta" to R.string.effect_fade_magenta,
    "fade_white" to R.string.effect_fade_white,
    "strobe_7" to R.string.effect_strobe_7,
    "strobe_red" to R.string.effect_strobe_red,
    "strobe_green" to R.string.effect_strobe_green,
    "strobe_blue" to R.string.effect_strobe_blue,
    "strobe_yellow" to R.string.effect_strobe_yellow,
    "strobe_cyan" to R.string.effect_strobe_cyan,
    "strobe_magenta" to R.string.effect_strobe_magenta,
    "strobe_white" to R.string.effect_strobe_white,
)

/** Effect groups in the order they are shown. */
val EFFECT_GROUPS: Map<String, Int> = linkedMapOf(
    "crossfade" to R.string.group_crossfade,
    "fade" to R.string.group_fade,
    "jump" to R.string.group_jump,
    "strobe" to R.string.group_strobe,
)

@Composable
fun errorText(code: String): String =
    ERRORS[code]?.let { stringResource(it) } ?: stringResource(R.string.error_unknown, code)

/** A newer server may know effects that this version of the app has no name for. */
@Composable
fun effectName(id: String): String =
    EFFECTS[id]?.let { stringResource(it) } ?: id.replace('_', ' ').replaceFirstChar(Char::uppercase)

@StringRes
fun ledStatusText(status: String?): Int = when (status) {
    "connected" -> R.string.status_connected
    "connecting" -> R.string.status_connecting
    "disconnected" -> R.string.status_disconnected
    "not_configured" -> R.string.status_not_configured
    "error" -> R.string.status_error
    else -> R.string.status_unknown
}

fun parseColor(hex: String): Color = Color(0xFF000000 or hex.removePrefix("#").toLong(16))
