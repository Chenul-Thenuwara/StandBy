package app.nightstand.home

import app.nightstand.i18n.T

import android.content.Context
import android.util.Log
import androidx.activity.result.ActivityResultCaller
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.home.ConnectivityState
import com.google.home.DeviceType
import com.google.home.FactoryRegistry
import com.google.home.Home
import com.google.home.HomeClient
import com.google.home.HomeConfig
import com.google.home.HomeDevice
import com.google.home.PermissionsResultStatus
import com.google.home.PermissionsState
import com.google.home.Room
import com.google.home.google.GoogleTVDevice
import com.google.home.matter.standard.AirPurifierDevice
import com.google.home.matter.standard.BasicVideoPlayerDevice
import com.google.home.matter.standard.ColorTemperatureLightDevice
import com.google.home.matter.standard.DimmableLightDevice
import com.google.home.matter.standard.DimmablePlugInUnitDevice
import com.google.home.matter.standard.ExtendedColorLightDevice
import com.google.home.matter.standard.FanDevice
import com.google.home.matter.standard.LevelControl
import com.google.home.matter.standard.MountedDimmableLoadControlDevice
import com.google.home.matter.standard.MountedOnOffControlDevice
import com.google.home.matter.standard.OnOff
import com.google.home.matter.standard.OnOffLightDevice
import com.google.home.matter.standard.OnOffPluginUnitDevice
import com.google.home.matter.standard.RoomAirConditionerDevice
import com.google.home.matter.standard.SpeakerDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What a device is, for its icon and colour. */
enum class DeviceKind { LIGHT, PLUG, FAN, TV, SPEAKER, AIR, OTHER }

/** One switch on the Home widget. [on] is null when the device hasn't reported yet. */
data class HomeTile(
    val id: String,
    val name: String,
    val room: String,
    val kind: DeviceKind,
    val on: Boolean?,
    val online: Boolean,
)

sealed interface HomeState {
    /** Google Play services is missing or too old (Home APIs need it). */
    data object Unavailable : HomeState
    /** Not connected yet: the person hasn't allowed Nightstand into their home. */
    data object NotConnected : HomeState
    data object Loading : HomeState
    data class Connected(val devices: List<HomeTile>) : HomeState
    data class Failed(val message: String) : HomeState
}

/**
 * Google Home, through Google's Home APIs: lists your lights, plugs and other on/off devices
 * and switches them. One client for the whole app, as Google asks.
 */
object SmartHome {
    private const val TAG = "SmartHome"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var client: HomeClient? = null
    private var watchJob: Job? = null

    private val _state = MutableStateFlow<HomeState>(HomeState.Loading)
    /** Google Home on its own, for its settings. */
    val googleState: StateFlow<HomeState> = _state.asStateFlow()

    /**
     * Everything the Home widget can switch: Google Home's devices plus Tuya's (see [TuyaCloud]).
     * A Tuya device with the same name as a Google one is left out, so nothing shows twice.
     */
    val state: StateFlow<HomeState> = combine(_state, TuyaCloud.tiles) { google, tuya ->
        if (tuya.isEmpty()) return@combine google
        val fromGoogle = (google as? HomeState.Connected)?.devices.orEmpty()
        val names = fromGoogle.map { it.name.trim().lowercase() }.toSet()
        HomeState.Connected(fromGoogle + tuya.filter { it.name.trim().lowercase() !in names })
    }.stateIn(scope, SharingStarted.Eagerly, HomeState.Loading)

    /** The OnOff trait of every device on screen, by device id, for sending commands. */
    private val switches = HashMap<String, OnOff>()
    /** Taps waiting for the device to confirm, so the switch flips at once. */
    private val pending = MutableStateFlow<Map<String, Boolean>>(emptyMap())

    private val registry by lazy {
        FactoryRegistry(
            traits = listOf(OnOff, LevelControl),
            types = listOf(
                OnOffLightDevice, DimmableLightDevice, ColorTemperatureLightDevice, ExtendedColorLightDevice,
                OnOffPluginUnitDevice, DimmablePlugInUnitDevice,
                MountedOnOffControlDevice, MountedDimmableLoadControlDevice,
                FanDevice, AirPurifierDevice, RoomAirConditionerDevice,
                SpeakerDevice, BasicVideoPlayerDevice, GoogleTVDevice,
            ),
        )
    }

    fun playServicesOk(context: Context): Boolean =
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS

    @Synchronized
    private fun client(context: Context): HomeClient? {
        client?.let { return it }
        if (!playServicesOk(context)) return null
        return try {
            Home.getClient(context.applicationContext, HomeConfig(coroutineContext = Dispatchers.IO, factoryRegistry = registry))
                .also { client = it }
        } catch (t: Throwable) {
            Log.w(TAG, T("Home APIs unavailable"), t)
            null
        }
    }

    /** Lets [activity] show Google's T("allow access to your home") screen. Call in onCreate. */
    fun registerForPermissions(context: Context, activity: ActivityResultCaller) {
        try {
            client(context)?.registerActivityResultCallerForPermissions(activity)
        } catch (t: Throwable) {
            Log.w(TAG, T("register failed"), t)
        }
    }

    /** Starts following the home's devices (safe to call again). */
    fun start(context: Context) {
        TuyaCloud.start(context)
        if (watchJob?.isActive == true || samples != null) return
        val c = client(context)
        if (c == null) {
            _state.value = HomeState.Unavailable
            return
        }
        watchJob = scope.launch {
            try {
                c.hasPermissions().collect { p ->
                    when (p) {
                        PermissionsState.GRANTED -> follow(c)
                        PermissionsState.NOT_GRANTED -> {
                            stopFollowing()
                            _state.value = HomeState.NotConnected
                        }
                        PermissionsState.PERMISSIONS_STATE_UNAVAILABLE -> {
                            stopFollowing()
                            _state.value = HomeState.Unavailable
                        }
                        else -> Unit // still finding out
                    }
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c // stopped on purpose; leave the state alone
            } catch (t: Throwable) {
                Log.w(TAG, "permissions", t)
                _state.value = HomeState.Failed(t.message ?: T("Couldn't reach Google Home"))
            }
        }
    }

    /**
     * Asks Google again when the last answer was empty or failed. Google can answer with no devices
     * while the app is in the background (for example started behind the lock screen) and not update
     * it later, so this runs whenever a screen of the app comes to the front.
     */
    fun refresh(context: Context) {
        TuyaCloud.start(context)
        TuyaCloud.refresh()
        if (samples != null) return
        val s = _state.value
        if ((s is HomeState.Connected && s.devices.isEmpty()) || s is HomeState.Failed) {
            stopFollowing()
            watchJob?.cancel()
            watchJob = null
        }
        start(context)
    }

    /**
     * Shows Google's consent screen (pick a home, allow access). Needs [registerForPermissions]
     * first. Returns null on success, or a message to show.
     */
    suspend fun connect(context: Context, again: Boolean = false): String? {
        val c = client(context) ?: return T("Google Play services is needed for Google Home.")
        return try {
            val r = c.requestPermissions(forceLaunch = again)
            when (r.status) {
                PermissionsResultStatus.SUCCESS -> {
                    start(context)
                    null
                }
                PermissionsResultStatus.CANCELLED -> T("Cancelled.")
                else -> r.errorMessage ?: T("Google Home said no. Check GOOGLE_HOME_SETUP.md.")
            }
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (t: Throwable) {
            Log.w(TAG, "requestPermissions", t)
            t.message ?: T("Couldn't open Google Home sign-in.")
        }
    }

    private var followJob: Job? = null

    private fun stopFollowing() {
        followJob?.cancel()
        followJob = null
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun follow(c: HomeClient) {
        if (followJob?.isActive == true) return
        if (_state.value !is HomeState.Connected) _state.value = HomeState.Loading
        followJob = scope.launch {
            val rooms: Flow<Map<String, String>> = c.rooms().map { set -> set.associate { r: Room -> r.id.id to r.name } }
            val tiles: Flow<List<Pair<HomeTile, OnOff>>> = c.devices().flatMapLatest { devices ->
                if (devices.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    combine(devices.map { d -> tileFlow(d) }) { arr -> arr.filterNotNull() }
                }
            }
            combine(tiles, rooms, pending) { list, roomNames, waiting ->
                synchronized(switches) {
                    switches.clear()
                    list.forEach { (t, sw) -> switches[t.id] = sw }
                }
                list.map { (t, _) ->
                    t.copy(
                        room = roomNames[t.room].orEmpty(),
                        on = waiting[t.id] ?: t.on,
                    )
                }.sortedWith(compareBy<HomeTile> { it.room.lowercase() }.thenBy { it.name.lowercase() })
            }
                .catch { t ->
                    Log.w(TAG, "devices", t)
                    _state.value = HomeState.Failed(t.message ?: T("Couldn't load your devices"))
                }
                .collect { _state.value = HomeState.Connected(it) }
        }
    }

    /** A device's tile, or null if it has nothing to switch on or off. */
    private fun tileFlow(d: HomeDevice): Flow<Pair<HomeTile, OnOff>?> =
        d.types().map { types ->
            val primary = types.filter { it.metadata.isPrimaryType }.ifEmpty { types }
            val withSwitch: DeviceType = primary.firstOrNull { it.trait(OnOff) != null }
                ?: types.firstOrNull { it.trait(OnOff) != null }
                ?: return@map null
            val sw = withSwitch.trait(OnOff) ?: return@map null
            val online = d.sourceConnectivity.connectivityState != ConnectivityState.OFFLINE
            HomeTile(
                id = d.id.id,
                name = d.name.ifBlank { "Device" },
                room = d.roomId?.id.orEmpty(), // swapped for the room's name later
                kind = kindOf(types),
                on = sw.onOff,
                online = online,
            ) to sw
        }.catch { emit(null) }

    private fun kindOf(types: Set<DeviceType>): DeviceKind {
        fun has(vararg f: com.google.home.DeviceTypeFactory<out DeviceType>) = types.any { t -> f.any { it == t.factory } }
        return when {
            has(OnOffLightDevice, DimmableLightDevice, ColorTemperatureLightDevice, ExtendedColorLightDevice) -> DeviceKind.LIGHT
            has(OnOffPluginUnitDevice, DimmablePlugInUnitDevice, MountedOnOffControlDevice, MountedDimmableLoadControlDevice) -> DeviceKind.PLUG
            has(FanDevice) -> DeviceKind.FAN
            has(AirPurifierDevice, RoomAirConditionerDevice) -> DeviceKind.AIR
            has(GoogleTVDevice, BasicVideoPlayerDevice) -> DeviceKind.TV
            has(SpeakerDevice) -> DeviceKind.SPEAKER
            else -> DeviceKind.OTHER
        }
    }

    /** Switches a device on or off. Returns false if the device didn't take it. */
    suspend fun setOn(id: String, on: Boolean): Boolean {
        val sw = synchronized(switches) { switches[id] } ?: return false
        pending.value = pending.value + (id to on)
        return try {
            if (on) sw.on() else sw.off()
            true
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (t: Throwable) {
            Log.w(TAG, "command", t)
            false
        } finally {
            // Give the device a moment to report its new state before showing the real one.
            scope.launch {
                delay(2_500)
                pending.value = pending.value - id
            }
        }
    }

    /**
     * The devices for the Home widget: the ones chosen in settings, in that order, or else the
     * first few (lights first, then plugs and the rest).
     */
    fun pick(all: List<HomeTile>, chosen: List<String>, max: Int = 5): List<HomeTile> {
        if (chosen.isNotEmpty()) {
            val byId = all.associateBy { it.id }
            val picked = chosen.mapNotNull { byId[it] }
            if (picked.isNotEmpty()) return picked.take(max)
        }
        return all.sortedBy { it.kind.ordinal }.take(max)
    }

    fun toggle(tile: HomeTile) {
        if (tile.id.startsWith(TuyaCloud.PREFIX)) {
            TuyaCloud.toggle(tile)
            return
        }
        samples?.let { list ->
            samples = list.map { if (it.id == tile.id) it.copy(on = it.on != true) else it }
            _state.value = HomeState.Connected(samples!!)
            return
        }
        scope.launch { setOn(tile.id, tile.on != true) }
    }

    /** Debug builds only: pretend to be connected, with made-up devices, to check the layout. */
    private var samples: List<HomeTile>? = null

    fun showSamples(tiles: List<HomeTile>?) {
        samples = tiles
        if (tiles != null) {
            watchJob?.cancel()
            stopFollowing()
            _state.value = HomeState.Connected(tiles)
        } else {
            _state.value = HomeState.NotConnected
        }
    }
}
