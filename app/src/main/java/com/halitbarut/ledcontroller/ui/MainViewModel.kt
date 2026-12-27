package com.halitbarut.ledcontroller.ui

import android.app.Application
import android.os.Build
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.halitbarut.ledcontroller.data.ApiException
import com.halitbarut.ledcontroller.data.Command
import com.halitbarut.ledcontroller.data.Effect
import com.halitbarut.ledcontroller.data.LedApi
import com.halitbarut.ledcontroller.data.LedDevice
import com.halitbarut.ledcontroller.data.Light
import com.halitbarut.ledcontroller.data.PairingLink
import com.halitbarut.ledcontroller.data.Phone
import com.halitbarut.ledcontroller.data.Preferences
import com.halitbarut.ledcontroller.data.Server
import com.halitbarut.ledcontroller.data.Settings
import com.halitbarut.ledcontroller.data.Status
import com.halitbarut.ledcontroller.data.ThemeMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Link { CHECKING, ONLINE, OFFLINE }

data class UiState(
    val settings: Settings? = null,
    val link: Link = Link.CHECKING,
    val linkError: String? = null,
    val status: Status? = null,
    /** The light as it will be once waiting commands are confirmed. */
    val light: Light = Light(),
    val sending: Boolean = false,
    val effects: List<Effect> = emptyList(),
    val pairing: Boolean = false,
    val pairingError: String? = null,
    /** A link opened from another app. It is used only after the user agrees. */
    val offeredLink: PairingLink? = null,
    val scanning: Boolean = false,
    val scanError: String? = null,
    val foundLeds: List<LedDevice>? = null,
    val phones: List<Phone> = emptyList(),
    /** Error code for a short message at the bottom of the screen. */
    val notice: String? = null,
) {
    val online get() = link == Link.ONLINE
    val ledStatus get() = status?.led?.status
    val ledError get() = status?.led?.error
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = Preferences(application)
    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    private var api: LedApi? = null
    private var session: Job? = null
    private var visible = false

    // Commands are only touched on the main thread. Waiting ones are merged into `pending`.
    private var worker: Job? = null
    private var pending: Command? = null
    private var inFlight: Command? = null
    private var failed: Command? = null

    init {
        viewModelScope.launch {
            preferences.settings.collect { settings -> _state.update { it.copy(settings = settings) } }
        }
    }

    // Connection ---------------------------------------------------------------------------

    fun onVisible() {
        visible = true
        connect()
    }

    /** Closing the live connection tells the server that it may release the LED soon. */
    fun onHidden() {
        visible = false
        session?.cancel()
    }

    /** Checks the server and then the LED. A command that failed before is sent again. */
    fun retry() {
        val lost = failed
        failed = null
        if (_state.value.online) {
            if (lost != null) send(lost) else connectLed()
        } else {
            session?.cancel()
            connect()
        }
    }

    private fun connect() {
        if (session?.isActive == true) return
        session = viewModelScope.launch {
            val server = preferences.settings.first().server ?: return@launch
            keepConnected(LedApi(server, ::language).also { api = it })
        }
    }

    private suspend fun keepConnected(api: LedApi) {
        var wasOnline = false
        while (true) {
            _state.update { it.copy(link = Link.CHECKING, linkError = null) }
            try {
                api.locate()
                coroutineScope {
                    var first = true
                    api.live().collect { status ->
                        wasOnline = true
                        show(status)
                        if (first) {
                            first = false
                            launch { prepare(api, status) }
                        }
                    }
                }
            } catch (error: ApiException) {
                if (error.code == ApiException.UNAUTHORIZED) {
                    forgetServer()
                    _state.update { it.copy(pairingError = error.code) }
                    return
                }
                if (wasOnline) {
                    // Probably a short network change: try once more before bothering the user.
                    wasOnline = false
                    delay(1_000)
                } else {
                    _state.update { it.copy(link = Link.OFFLINE, linkError = error.code) }
                    return
                }
            }
        }
    }

    private suspend fun prepare(api: LedApi, status: Status) {
        try {
            if (_state.value.effects.isEmpty()) {
                val effects = api.effects()
                _state.update { it.copy(effects = effects) }
            }
            if (status.led.device != null) api.connectLed()
        } catch (_: ApiException) {
            // LED problems arrive through the live status, lost connections through the session.
        }
    }

    private fun connectLed() = request { show(it.connectLed()) }

    private fun show(status: Status) {
        _state.update { it.copy(link = Link.ONLINE, linkError = null, status = status) }
        refreshLight()
    }

    private fun refreshLight() = _state.update { state ->
        var light = state.status?.led?.state ?: Light()
        inFlight?.let { light = it.preview(light) }
        pending?.let { light = it.preview(light) }
        state.copy(light = light, sending = inFlight != null || pending != null)
    }

    // Light --------------------------------------------------------------------------------

    fun send(command: Command) {
        pending = pending?.then(command) ?: command
        failed = null
        refreshLight()
        if (worker?.isActive != true) worker = viewModelScope.launch { sendPending() }
    }

    private suspend fun sendPending() {
        while (true) {
            val command = pending ?: return
            val api = api ?: return
            pending = null
            inFlight = command
            try {
                val status = api.send(command)
                inFlight = null
                show(status)
            } catch (error: ApiException) {
                inFlight = null
                failed = pending?.let(command::then) ?: command
                pending = null
                refreshLight()
                if (!error.code.startsWith("led_")) _state.update { it.copy(notice = error.code) }
            }
        }
    }

    fun toggleFavoriteEffect(id: String) = save { toggleEffect(id) }
    fun toggleFavoriteColor(color: String) = save { toggleColor(color) }

    // Pairing ------------------------------------------------------------------------------

    fun offerLink(text: String) {
        val link = PairingLink.parse(text)
        if (link == null) reportPairing("link_invalid") else _state.update { it.copy(offeredLink = link) }
    }

    fun declineLink() = _state.update { it.copy(offeredLink = null) }

    fun pair(text: String) {
        val link = PairingLink.parse(text)
        if (link == null) _state.update { it.copy(pairingError = "link_invalid") } else pair(link)
    }

    fun pair(link: PairingLink) {
        if (_state.value.pairing) return
        _state.update { it.copy(pairing = true, pairingError = null, offeredLink = null) }
        viewModelScope.launch {
            try {
                val api = LedApi(link.hosts, link.port, link.fingerprint, language = ::language)
                api.locate()
                val token = api.pair(link.code, phoneName())
                session?.cancel()
                _state.update { UiState(settings = it.settings) }
                preferences.setServer(Server(link.hosts, link.port, link.fingerprint, token))
                if (visible) connect()
            } catch (error: ApiException) {
                reportPairing(error.code)
            } finally {
                _state.update { it.copy(pairing = false) }
            }
        }
    }

    /** The pairing screen is only visible while no server is paired. */
    private fun reportPairing(code: String) = viewModelScope.launch {
        val paired = preferences.settings.first().server != null
        _state.update { if (paired) it.copy(notice = code) else it.copy(pairingError = code) }
    }

    fun unpair() {
        val current = api
        viewModelScope.launch {
            try {
                if (_state.value.online) current?.removePhone("me")
            } catch (_: ApiException) {
                // The phone forgets the server anyway; `ledcontroller revoke` can clean up later.
            }
            forgetServer()
            session?.cancel()
        }
    }

    private suspend fun forgetServer() {
        api = null
        pending = null
        failed = null
        preferences.setServer(null)
        _state.update { UiState(settings = it.settings?.copy(server = null)) }
    }

    // LED selection and settings -----------------------------------------------------------

    fun scan() {
        if (_state.value.scanning) return
        _state.update { it.copy(scanning = true, scanError = null, foundLeds = null) }
        viewModelScope.launch {
            try {
                val leds = api?.scan().orEmpty()
                _state.update { it.copy(foundLeds = leds) }
            } catch (error: ApiException) {
                _state.update { it.copy(scanError = error.code) }
            } finally {
                _state.update { it.copy(scanning = false) }
            }
        }
    }

    /** Searching releases the current LED, so connect to it again if no other one was picked. */
    fun cancelLedSelection() {
        if (_state.value.status?.led?.device != null) connectLed()
    }

    fun selectLed(led: LedDevice) = request {
        show(it.selectLed(led.address, led.name))
        show(it.connectLed())
    }

    fun renameLed(name: String) = request { api ->
        _state.value.status?.led?.device?.let { show(api.selectLed(it.address, name)) }
    }

    fun setIdleTimeout(seconds: Int) = request { show(it.setIdleTimeout(seconds)) }

    fun loadPhones() = request { api ->
        val phones = api.phones()
        _state.update { it.copy(phones = phones) }
    }

    fun removePhone(id: String) = request {
        it.removePhone(id)
        loadPhones()
    }

    fun setTheme(theme: ThemeMode) = save { setTheme(theme) }
    fun setDynamicColor(enabled: Boolean) = save { setDynamicColor(enabled) }
    fun noticeShown() = _state.update { it.copy(notice = null) }

    private fun save(change: suspend Preferences.() -> Unit) {
        viewModelScope.launch { preferences.change() }
    }

    private fun request(block: suspend (LedApi) -> Unit) {
        val api = api ?: return
        viewModelScope.launch {
            try {
                block(api)
            } catch (error: ApiException) {
                // LED errors stay visible in the status card.
                if (!error.code.startsWith("led_")) _state.update { it.copy(notice = error.code) }
            }
        }
    }

    private fun language() =
        ConfigurationCompat.getLocales(getApplication<Application>().resources.configuration)[0]?.language ?: "en"

    private fun phoneName(): String {
        val maker = Build.MANUFACTURER.replaceFirstChar(Char::uppercase)
        return (if (Build.MODEL.startsWith(maker, ignoreCase = true)) Build.MODEL else "$maker ${Build.MODEL}").take(60)
    }
}
