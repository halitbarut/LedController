package com.halitbarut.ledcontroller

import com.halitbarut.ledcontroller.data.Command
import com.halitbarut.ledcontroller.data.Light
import com.halitbarut.ledcontroller.data.PairingLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommandTest {
    @Test
    fun `newer changes replace older ones`() {
        val merged = Command(brightness = 10).then(Command(brightness = 20)).then(Command(color = "#FF0000"))
        assertEquals(Command(brightness = 20, color = "#FF0000"), merged)
    }

    @Test
    fun `color and effect are never sent together`() {
        assertEquals(Command(effect = "jump_3"), Command(color = "#FF0000").then(Command(effect = "jump_3")))
        assertEquals(Command(color = "#FF0000"), Command(effect = "jump_3").then(Command(color = "#FF0000")))
    }

    @Test
    fun `turning off drops everything else and a later change turns on again`() {
        val off = Command(brightness = 10).then(Command(power = false))
        assertEquals(Command(power = false), off)
        assertEquals(Command(power = true, brightness = 5), off.then(Command(brightness = 5)))
    }

    @Test
    fun `preview shows the expected light`() {
        val light = Command(effect = "crossfade_7").preview(Light(power = false))
        assertEquals("crossfade_7", light.activeEffect)
        assertEquals(true, light.isOn)
        assertNull(Command(color = "#00FF00").preview(light).activeEffect)
    }

    @Test
    fun `pairing links are checked`() {
        val print = "a".repeat(43)
        val link = PairingLink.parse("ledcontroller://pair?h=192.168.1.5%2Cpi.local&p=18331&f=$print&c=xyz")
        assertEquals(PairingLink(listOf("192.168.1.5", "pi.local"), 18331, print, "xyz"), link)
        fun hosts(value: String) = PairingLink.parse("ledcontroller://pair?h=$value&p=18331&f=$print&c=xyz")?.hosts
        assertEquals(listOf("pi.example:10000", "pi.local"), hosts("pi.example%3A10000%2Cpi.local"))
        for (bad in listOf("pi%3A0", "pi%3A99999", "pi%3A", "pi%3A1%3A2")) assertNull(bad, hosts(bad))
        for (bad in listOf(
            "", "https://example.com", "ledcontroller://pair", "ledcontroller://pair?h=a&p=1&f=short&c=x",
            "ledcontroller://pair?h=a/b&p=1&f=$print&c=x", "ledcontroller://pair?h=a&p=99999&f=$print&c=x",
        )) assertNull(bad, PairingLink.parse(bad))
    }
}
