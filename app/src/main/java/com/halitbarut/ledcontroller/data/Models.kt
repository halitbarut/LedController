package com.halitbarut.ledcontroller.data

import kotlinx.serialization.Serializable

/** What the server last sent to the LED. The LED itself cannot be asked for its state. */
@Serializable
data class Light(
    val power: Boolean? = null,
    val mode: String = "color",
    val color: String = "#FFFFFF",
    val brightness: Int = 100,
    val effect: String? = null,
    val speed: Int = 50,
) {
    val isOn get() = power == true
    val activeEffect get() = effect.takeIf { mode == "effect" }
}

@Serializable
data class LedDevice(val address: String, val name: String, val rssi: Int? = null)

@Serializable
data class LedStatus(
    val status: String = "disconnected",
    val error: String? = null,
    val device: LedDevice? = null,
    val state: Light = Light(),
)

@Serializable
data class ServerInfo(val name: String, val version: String, val idle_timeout: Int)

@Serializable
data class Status(val server: ServerInfo, val led: LedStatus)

@Serializable
data class Effect(val id: String, val group: String, val colors: List<String>)

@Serializable
data class Phone(val id: String, val name: String, val this_phone: Boolean)

/** A change to the light. Fields that are null are left as they are. */
@Serializable
data class Command(
    val power: Boolean? = null,
    val color: String? = null,
    val brightness: Int? = null,
    val effect: String? = null,
    val speed: Int? = null,
) {
    /** Combines waiting changes, so a fast finger on a slider does not build up a queue. */
    fun then(next: Command): Command = when {
        next.power == false -> next
        power == false -> next.copy(power = true)
        else -> Command(
            power = next.power ?: power,
            color = next.color ?: color.takeIf { next.effect == null },
            brightness = next.brightness ?: brightness,
            effect = next.effect ?: effect.takeIf { next.color == null },
            speed = next.speed ?: speed,
        )
    }

    /** How the light will look once the LED confirms this command. */
    fun preview(light: Light) = light.copy(
        power = power ?: true,
        mode = if (effect != null) "effect" else if (color != null) "color" else light.mode,
        color = color ?: light.color,
        brightness = brightness ?: light.brightness,
        effect = effect ?: light.effect,
        speed = speed ?: light.speed,
    )
}

/** A server this phone is paired with. */
@Serializable
data class Server(
    val hosts: List<String>,
    val port: Int,
    val fingerprint: String,
    val token: String,
)
