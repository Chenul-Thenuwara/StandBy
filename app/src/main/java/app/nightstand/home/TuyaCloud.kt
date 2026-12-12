package app.nightstand.home

import app.nightstand.i18n.T

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import app.nightstand.core.StandbyRuntime
import app.nightstand.data.readTextCapped
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Tuya / Smart Life devices straight from Tuya's cloud, for the ones Google Home won't share with
 * other apps (Tuya Zigbee lamps, for example). Uses the person's own Tuya cloud project: its Access
 * ID and Secret are kept encrypted on the phone (Android Keystore) and only ever sent to Tuya.
 */
object TuyaCloud {
    private const val TAG = "TuyaCloud"
    const val PREFIX = "tuya:"
    private const val PREFS = "nightstand_tuya" // not in backups: backup rules include settings only
    private const val KEY_ALIAS = "nightstand_tuya_keys"
    private const val POLL_MS = 120_000L

    /** Tuya's data centres. The cloud project must be in the same one as the Smart Life account. */
    enum class Region(val label: String, val host: String) {
        INDIA("India", "openapi.tuyain.com"),
        SINGAPORE("Singapore", "openapi-sg.iotbing.com"),
        CENTRAL_EUROPE("Central Europe", "openapi.tuyaeu.com"),
        WESTERN_EUROPE("Western Europe", "openapi-weaz.tuyaeu.com"),
        WESTERN_AMERICA("Western America", "openapi.tuyaus.com"),
        EASTERN_AMERICA("Eastern America", "openapi-ueaz.tuyaus.com"),
        CHINA("China", "openapi.tuyacn.com"),
    }

    data class Keys(val accessId: String, val secret: String, val region: Region)

    sealed interface Status {
        data object Off : Status
        data object Loading : Status
        data class Ok(val devices: Int) : Status
        data class Failed(val message: String) : Status
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private lateinit var prefs: SharedPreferences
    private var keys: Keys? = null
    private var token: String? = null
    private var tokenUntil = 0L
    private var lastFetch = 0L
    private var pollJob: Job? = null

    private val _status = MutableStateFlow<Status>(Status.Off)
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _tiles = MutableStateFlow<List<HomeTile>>(emptyList())
    /** Devices with an on/off switch, ids prefixed with [PREFIX]. */
    val tiles: StateFlow<List<HomeTile>> = _tiles.asStateFlow()

    /** The switch's data point (e.g. switch_led) for each device, by Tuya device id. */
    private val switchCodes = HashMap<String, String>()
    private val pending = HashMap<String, Pair<Boolean, Long>>()

    // --- Setup ---------------------------------------------------------------------------------------

    @Synchronized
    private fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        keys = runCatching {
            val id = prefs.getString("id", null)?.let(::decrypt)
            val secret = prefs.getString("secret", null)?.let(::decrypt)
            val region = Region.entries.firstOrNull { it.name == prefs.getString("region", null) }
            if (id != null && secret != null && region != null) Keys(id, secret, region) else null
        }.getOrNull()
        if (keys != null) _status.value = Status.Loading
    }

    fun savedRegion(ctx: Context): Region? { init(ctx); return keys?.region }
    fun savedAccessId(ctx: Context): String? { init(ctx); return keys?.accessId }
    fun isSetUp(ctx: Context): Boolean { init(ctx); return keys != null }

    /** Checks the keys by listing the devices; saves them if Tuya accepts. Returns null or a message. */
    suspend fun connect(ctx: Context, accessId: String, secret: String, region: Region): String? = withContext(Dispatchers.IO) {
        init(ctx)
        val candidate = Keys(accessId.trim(), secret.trim(), region)
        if (candidate.accessId.isEmpty() || candidate.secret.isEmpty()) return@withContext T("Enter both the Access ID and the Access Secret.")
        mutex.withLock {
            val old = keys
            keys = candidate
            token = null
            try {
                val list = fetchDevices(candidate)
                prefs.edit()
                    .putString("id", encrypt(candidate.accessId))
                    .putString("secret", encrypt(candidate.secret))
                    .putString("region", region.name)
                    .apply()
                publish(list)
                null
            } catch (e: TuyaException) {
                keys = old
                token = null
                e.message
            } catch (t: Throwable) {
                keys = old
                token = null
                Log.w(TAG, "connect", t)
                T("Couldn't reach Tuya. Check the internet connection and try again.")
            }
        }
    }

    fun disconnect(ctx: Context) {
        init(ctx)
        prefs.edit().clear().apply()
        keys = null
        token = null
        switchCodes.clear()
        _tiles.value = emptyList()
        _status.value = Status.Off
    }

    /** Keeps the devices fresh while StandBy is on screen (safe to call again). */
    fun start(ctx: Context) {
        init(ctx)
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            StandbyRuntime.visible.collectLatest { visible ->
                if (!visible) return@collectLatest
                while (true) {
                    update()
                    delay(POLL_MS)
                }
            }
        }
        refresh()
    }

    /** Fetches again now, unless it did so in the last 20 seconds. */
    fun refresh(force: Boolean = false) {
        if (!::prefs.isInitialized || keys == null) return
        if (!force && SystemClock.elapsedRealtime() - lastFetch < 20_000) return
        scope.launch { update() }
    }

    private suspend fun update() {
        val k = keys ?: return
        mutex.withLock {
            try {
                publish(fetchDevices(k))
            } catch (e: TuyaException) {
                _status.value = Status.Failed(e.message ?: "Tuya said no.")
            } catch (t: Throwable) {
                Log.w(TAG, "update", t)
                // Keep the last devices on screen; just note that the refresh failed.
                if (_tiles.value.isEmpty()) _status.value = Status.Failed("Couldn't reach Tuya.")
            }
        }
    }

    private fun publish(list: List<Pair<HomeTile, String>>) {
        lastFetch = SystemClock.elapsedRealtime()
        synchronized(switchCodes) {
            switchCodes.clear()
            list.forEach { (t, code) -> switchCodes[t.id.removePrefix(PREFIX)] = code }
        }
        _tiles.value = withPending(list.map { it.first })
        _status.value = Status.Ok(list.size)
    }

    private fun withPending(tiles: List<HomeTile>): List<HomeTile> {
        val now = SystemClock.elapsedRealtime()
        synchronized(pending) {
            pending.entries.removeAll { now - it.value.second > 6_000 }
            return tiles.map { t -> pending[t.id]?.let { t.copy(on = it.first) } ?: t }
        }
    }

    // --- Switching -----------------------------------------------------------------------------------

    fun toggle(tile: HomeTile) {
        val on = tile.on != true
        synchronized(pending) { pending[tile.id] = on to SystemClock.elapsedRealtime() }
        _tiles.value = withPending(_tiles.value)
        scope.launch {
            val k = keys ?: return@launch
            val id = tile.id.removePrefix(PREFIX)
            val code = synchronized(switchCodes) { switchCodes[id] } ?: return@launch
            val body = JSONObject().put(
                "commands", JSONArray().put(JSONObject().put("code", code).put("value", on)),
            ).toString()
            try {
                mutex.withLock { call(k, "POST", "/v1.0/iot-03/devices/$id/commands", emptyMap(), body) }
            } catch (t: Throwable) {
                Log.w(TAG, "command", t)
                synchronized(pending) { pending.remove(tile.id) }
                _tiles.value = withPending(_tiles.value)
            }
            // Let the device report its new state, then show the real one.
            delay(2_000)
            update()
        }
    }

    // --- Tuya cloud ----------------------------------------------------------------------------------

    class TuyaException(message: String) : Exception(message)

    /** Every device of the linked Smart Life account(s) that can be switched on and off. */
    private fun fetchDevices(k: Keys): List<Pair<HomeTile, String>> {
        val out = ArrayList<Pair<HomeTile, String>>()
        var lastRow: String? = null
        for (page in 0 until 10) {
            val query = buildMap {
                put("size", "50")
                lastRow?.let { put("last_row_key", it) }
            }
            val result = call(k, "GET", "/v1.0/iot-01/associated-users/devices", query, "") as? JSONObject ?: break
            val devices = result.optJSONArray("devices") ?: JSONArray()
            for (i in 0 until devices.length()) {
                devices.optJSONObject(i)?.let { d -> tileOf(d)?.let(out::add) }
            }
            if (!result.optBoolean("has_more", false)) break
            val next = result.optString("last_row_key")
            if (next.isEmpty() || next == lastRow) break
            lastRow = next
        }
        return out.sortedBy { it.first.name.lowercase() }
    }

    private val SAFE_ID = Regex("[A-Za-z0-9_-]{1,64}")

    private val switchCandidates = listOf("switch_led", "switch", "switch_1", "led_switch", "switch_main", "power", "switch_on")

    private fun tileOf(d: JSONObject): Pair<HomeTile, String>? {
        // The id goes into request paths, so take only plain ids.
        val id = d.optString("id").takeIf { it.matches(SAFE_ID) } ?: return null
        // Only lights, plugs, fans, air conditioners and TVs. Switches can work without unlocking,
        // so anything else with an on/off data point (door locks, garage doors, alarms, valves,
        // sirens, ...) is never offered on StandBy.
        val kind = kindOf(d.optString("category"))
        if (kind == DeviceKind.OTHER) return null
        val status = d.optJSONArray("status") ?: JSONArray()
        val bools = LinkedHashMap<String, Boolean>()
        for (i in 0 until status.length()) {
            val s = status.optJSONObject(i) ?: continue
            val v = s.opt("value")
            if (v is Boolean) bools[s.optString("code")] = v
        }
        val code = switchCandidates.firstOrNull { it in bools } ?: bools.keys.firstOrNull { it.startsWith("switch") } ?: return null
        val tile = HomeTile(
            id = PREFIX + id,
            name = d.optString("name").ifBlank { "Tuya device" },
            room = "",
            kind = kind,
            on = bools[code],
            online = d.optBoolean("online", true),
        )
        return tile to code
    }

    /** Tuya's product categories, mapped to the widget's icons. */
    private fun kindOf(category: String): DeviceKind = when (category) {
        "dj", "dd", "xdd", "fwd", "fwl", "dc", "tgq", "tgkg", "gyd", "sxd", "tyndj" -> DeviceKind.LIGHT
        "cz", "pc", "kg", "tdq", "dlq", "qjdcz" -> DeviceKind.PLUG
        "fs", "fsd", "fskg" -> DeviceKind.FAN
        "kt", "ktkzq", "infrared_ac", "kj", "jsq", "cs" -> DeviceKind.AIR
        "ds", "tv", "infrared_tv" -> DeviceKind.TV
        else -> DeviceKind.OTHER
    }

    /** One signed call; returns the "result" field, or throws [TuyaException] with a readable reason. */
    private fun call(k: Keys, method: String, path: String, query: Map<String, String>, body: String, retry: Boolean = true): Any? {
        val accessToken = tokenFor(k)
        val json = request(k, accessToken, method, path, query, body)
        if (!json.optBoolean("success", false)) {
            val code = json.optInt("code")
            if (retry && code == 1010) { // token expired or invalid
                token = null
                return call(k, method, path, query, body, retry = false)
            }
            throw TuyaException(explain(code, json.optString("msg")))
        }
        return json.opt("result")
    }

    private fun tokenFor(k: Keys): String {
        token?.let { if (SystemClock.elapsedRealtime() < tokenUntil) return it }
        val json = request(k, null, "GET", "/v1.0/token", mapOf("grant_type" to "1"), "")
        if (!json.optBoolean("success", false)) throw TuyaException(explain(json.optInt("code"), json.optString("msg")))
        val r = json.optJSONObject("result") ?: throw TuyaException(T("Tuya sent an empty answer."))
        val t = r.optString("access_token").ifEmpty { throw TuyaException(T("Tuya sent no access token.")) }
        token = t
        tokenUntil = SystemClock.elapsedRealtime() + (r.optLong("expire_time", 3600) - 120).coerceAtLeast(60) * 1000
        return t
    }

    private fun request(k: Keys, accessToken: String?, method: String, path: String, query: Map<String, String>, body: String): JSONObject {
        val url = signedUrl(path, query)
        val t = System.currentTimeMillis().toString()
        val sign = sign(k.accessId, k.secret, accessToken, t, nonce = "", method = method, signedHeaders = emptyList(), body = body, url = url)
        val conn = URL("https://${k.region.host}$url").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.setRequestProperty("client_id", k.accessId)
            conn.setRequestProperty("sign", sign)
            conn.setRequestProperty("sign_method", "HMAC-SHA256")
            conn.setRequestProperty("t", t)
            if (accessToken != null) conn.setRequestProperty("access_token", accessToken)
            if (body.isNotEmpty()) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.readTextCapped().orEmpty()
            return runCatching { JSONObject(text) }.getOrElse {
                throw TuyaException("Tuya answered with an error (HTTP ${conn.responseCode}).")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun explain(code: Int, msg: String): String = when (code) {
        1004 -> T("The Access Secret doesn't match. Copy it again from your Tuya cloud project.")
        1005, 2009 -> T("Tuya doesn't know this Access ID in that data centre. Check the Access ID and the data centre.")
        1010 -> T("Tuya's sign-in expired. Try again.")
        1106, 28841105 -> T("This cloud project isn't allowed to read devices yet. In the Tuya console, open the project's Service API tab and make sure IoT Core and Authorization are added.")
        28841101, 28841002 -> T("Your Tuya cloud plan has expired. Extend the IoT Core trial in the Tuya console (Cloud > Cloud Services), then tap Try again.")
        2406, 1114 -> T("Your Smart Life account isn't linked to this cloud project. In the Tuya console, open Devices > Link App Account and scan the code with the Smart Life app.")
        else -> "Tuya said: ${msg.ifBlank { "error $code" }}"
    }

    // --- Signing (Tuya's "new signature" scheme) ---------------------------------------------------

    /** The path with its query sorted by key, exactly as Tuya signs it. */
    internal fun signedUrl(path: String, query: Map<String, String>): String {
        if (query.isEmpty()) return path
        return path + "?" + query.toSortedMap().entries.joinToString("&") { (key, v) ->
            "$key=${URLEncoder.encode(v, "UTF-8")}"
        }
    }

    internal fun sign(
        clientId: String, secret: String, accessToken: String?, t: String, nonce: String,
        method: String, signedHeaders: List<Pair<String, String>>, body: String, url: String,
    ): String {
        val headers = signedHeaders.joinToString("") { (key, v) -> "$key:$v\n" }
        val stringToSign = method + "\n" + sha256Hex(body) + "\n" + headers + "\n" + url
        val str = clientId + (accessToken ?: "") + t + nonce + stringToSign
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256")) }
        return mac.doFinal(str.toByteArray(Charsets.UTF_8)).toHex().uppercase()
    }

    private fun sha256Hex(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).toHex()

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    /** Checks [sign] against Tuya's two worked examples from its documentation. */
    internal fun selfTest(): Boolean {
        val headers = listOf("area_id" to "29a33e8796834b1efa6", "call_id" to "8afdb70ab2ed11eb85290242ac130003")
        val id = "1KAD46OrT9HafiKdsXeg"
        val secret = "4OHBOnWOqaEC1mWXOpVL3yV50s0qGSRC"
        val t = "1588925778000"
        val nonce = "5138cc3a9033d69856923fd07b491173"
        val a = sign(id, secret, null, t, nonce, "GET", headers, "", signedUrl("/v1.0/token", mapOf("grant_type" to "1")))
        val b = sign(
            id, secret, "3f4eda2bdec17232f67c0b188af3eec1", t, nonce, "GET", headers, "",
            signedUrl("/v2.0/apps/schema/users", mapOf("page_size" to "50", "page_no" to "1")),
        )
        return a == "9E48A3E93B302EEECC803C7241985D0A34EB944F40FB573C7B5C2A82158AF13E" &&
            b == "AE4481C692AA80B25F3A7E12C3A5FD9BBF6251539DD78E565A1A72A508A88784"
    }

    // --- Keys at rest: AES-GCM with a key that never leaves the Android Keystore -------------------

    private fun keystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keystoreKey())
        val data = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(data, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val data = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keystoreKey(), GCMParameterSpec(128, data, 0, 12))
        return String(cipher.doFinal(data, 12, data.size - 12), Charsets.UTF_8)
    }
}
