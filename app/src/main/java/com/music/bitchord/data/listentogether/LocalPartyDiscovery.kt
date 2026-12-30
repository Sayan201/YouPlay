package com.music.bitchord.data.listentogether

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

data class NearbyParty(
    val code: String,
    val hostName: String,
    val hostIp: String,
    val port: Int,
    val memberCount: Int,
    val maxMembers: Int,
    val lastSeenMs: Long,
) {
    val serverUrl: String get() = "http://$hostIp:$port"
}

@Serializable
private data class LanBeacon(
    val service: String = BEACON_SERVICE,
    val code: String,
    val hostName: String,
    val port: Int,
    val members: Int,
    val maxMembers: Int,
)

private const val BEACON_SERVICE = "youplay_party"
private const val BEACON_PORT = 45679
private const val NSD_TYPE = "_youplay._tcp."

/**
 * Discovers and advertises local Listen Together parties on the same Wi-Fi or mobile
 * hotspot using both Android NSD (`_youplay._tcp.`) and UDP broadcast beacons so
 * discovery stays reliable even on hotspot ROMs that filter mDNS multicast.
 */
object LocalPartyDiscovery {
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _nearby = MutableStateFlow<List<NearbyParty>>(emptyList())
    val nearbyParties: StateFlow<List<NearbyParty>> = _nearby.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val found = LinkedHashMap<String, NearbyParty>()
    private val lock = Any()

    private var advertiseJob: Job? = null
    private var listenJob: Job? = null
    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    @Volatile private var hostedCode: String? = null
    private var advertisingActive = false
    private var registeredNsdCode: String? = null
    private var registeredNsdHost: String? = null
    private var pendingNsdCode: String? = null
    private var pendingNsdHost: String? = null

    fun startAdvertising(context: Context, statsProvider: () -> LocalPartyServer.LiveStats?, port: Int) {
        stopAdvertising()
        val initial = statsProvider() ?: return

        val mgr = context.applicationContext.getSystemService(NsdManager::class.java)
        synchronized(lock) {
            hostedCode = initial.code
            nsdManager = mgr
            advertisingActive = true
            if (mgr != null) {
                updateNsdRegistrationLocked(mgr, initial, port)
            }
        }

        advertiseJob = scope.launch {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                while (isActive) {
                    val live = statsProvider() ?: break
                    val active = synchronized(lock) {
                        if (!advertisingActive) {
                            false
                        } else {
                            refreshAdvertisingWithStatsLocked(live, port)
                            true
                        }
                    }
                    if (!active) break
                    val payload = json.encodeToString(
                        LanBeacon(
                            code = live.code,
                            hostName = live.hostName.take(40),
                            port = port,
                            members = live.memberCount,
                            maxMembers = live.maxMembers,
                        ),
                    ).toByteArray(StandardCharsets.UTF_8)
                    val targets = buildSet {
                        add("255.255.255.255")
                        findLocalLanIpv4()?.let { ip ->
                            val prefix = ip.substringBeforeLast('.')
                            add("$prefix.255")
                        }
                    }
                    targets.forEach { dest ->
                        runCatching {
                            val packet = DatagramPacket(payload, payload.size, InetAddress.getByName(dest), BEACON_PORT)
                            socket.send(packet)
                        }
                    }
                    delay(1_500L)
                }
            }
        }
    }

    fun refreshAdvertising(statsProvider: () -> LocalPartyServer.LiveStats?, port: Int) {
        val live = statsProvider() ?: return
        synchronized(lock) {
            refreshAdvertisingWithStatsLocked(live, port)
        }
    }

    private fun refreshAdvertisingWithStatsLocked(stats: LocalPartyServer.LiveStats, port: Int) {
        if (!advertisingActive) return
        hostedCode = stats.code
        val mgr = nsdManager ?: return
        val currentCode = pendingNsdCode ?: registeredNsdCode
        val currentHost = pendingNsdHost ?: registeredNsdHost
        if (stats.code != currentCode || stats.hostName != currentHost) {
            updateNsdRegistrationLocked(mgr, stats, port)
        }
    }

    private fun updateNsdRegistrationLocked(mgr: NsdManager, stats: LocalPartyServer.LiveStats, port: Int) {
        if (!advertisingActive) return
        val prev = registrationListener
        registrationListener = null
        registeredNsdCode = null
        registeredNsdHost = null
        pendingNsdCode = null
        pendingNsdHost = null
        if (prev != null) {
            runCatching { mgr.unregisterService(prev) }
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {
                synchronized(lock) {
                    if (registrationListener !== this) return
                    registrationListener = null
                    pendingNsdCode = null
                    pendingNsdHost = null
                    registeredNsdCode = null
                    registeredNsdHost = null
                }
            }

            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}

            override fun onServiceRegistered(serviceInfo: NsdServiceInfo?) {
                synchronized(lock) {
                    if (registrationListener !== this) return
                    registeredNsdCode = stats.code
                    registeredNsdHost = stats.hostName
                    pendingNsdCode = null
                    pendingNsdHost = null
                }
            }

            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo?) {}
        }
        val info = NsdServiceInfo().apply {
            serviceName = "YouPlay-${stats.code}"
            serviceType = NSD_TYPE
            this.port = port
            setAttribute("code", stats.code)
            setAttribute("host", stats.hostName.take(32))
        }
        registrationListener = listener
        pendingNsdCode = stats.code
        pendingNsdHost = stats.hostName
        val started = runCatching {
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }.isSuccess
        if (!started) {
            registrationListener = null
            pendingNsdCode = null
            pendingNsdHost = null
        }
    }

    fun stopAdvertising() {
        advertiseJob?.cancel()
        advertiseJob = null
        val (mgr, listener) = synchronized(lock) {
            advertisingActive = false
            hostedCode = null
            registeredNsdCode = null
            registeredNsdHost = null
            pendingNsdCode = null
            pendingNsdHost = null
            val current = registrationListener
            registrationListener = null
            nsdManager to current
        }
        if (listener != null) {
            runCatching { mgr?.unregisterService(listener) }
        }
    }

    fun startScanning(context: Context) {
        if (_scanning.value) return
        _scanning.value = true

        val mgr = context.applicationContext.getSystemService(NsdManager::class.java)
        nsdManager = mgr
        if (mgr != null) {
            runCatching {
                val listener = object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(regType: String?) {}
                    override fun onDiscoveryStopped(serviceType: String?) {}
                    override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {}
                    override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {}
                    override fun onServiceLost(serviceInfo: NsdServiceInfo?) {}
                    override fun onServiceFound(serviceInfo: NsdServiceInfo?) {
                        val info = serviceInfo ?: return
                        if (info.serviceType?.contains("_youplay") != true) return
                        runCatching {
                            mgr.resolveService(
                                info,
                                object : NsdManager.ResolveListener {
                                    override fun onResolveFailed(si: NsdServiceInfo?, err: Int) {}
                                    override fun onServiceResolved(resolved: NsdServiceInfo?) {
                                        val r = resolved ?: return
                                        val ip = r.host?.hostAddress ?: return
                                        if (!LanAddressRules.isPrivateLanHost(ip)) return
                                        val code = r.attributes["code"]?.toString(StandardCharsets.UTF_8)
                                            ?: r.serviceName?.removePrefix("YouPlay-").orEmpty()
                                        if (code.length != LocalPartyServer.CODE_LENGTH || code == hostedCode) return
                                        val hostName = r.attributes["host"]?.toString(StandardCharsets.UTF_8).orEmpty()
                                            .ifBlank { "Nearby host" }
                                        record(
                                            NearbyParty(
                                                code = code.uppercase(),
                                                hostName = hostName,
                                                hostIp = ip,
                                                port = r.port,
                                                memberCount = 1,
                                                maxMembers = 5,
                                                lastSeenMs = System.currentTimeMillis(),
                                            ),
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
                discoveryListener = listener
                mgr.discoverServices(NSD_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
            }
        }

        listenJob = scope.launch {
            val socket = runCatching {
                DatagramSocket(null).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(BEACON_PORT))
                    soTimeout = 1_500
                }
            }.getOrNull() ?: return@launch

            val buf = ByteArray(1024)
            socket.use {
                while (isActive) {
                    val packet = DatagramPacket(buf, buf.size)
                    val received = runCatching { socket.receive(packet) }.isSuccess
                    if (received) {
                        val senderIp = packet.address?.hostAddress
                        if (senderIp != null && LanAddressRules.isPrivateLanHost(senderIp)) {
                            val raw = String(packet.data, 0, packet.length, StandardCharsets.UTF_8)
                            val beacon = runCatching { json.decodeFromString(LanBeacon.serializer(), raw) }.getOrNull()
                            if (beacon != null &&
                                beacon.service == BEACON_SERVICE &&
                                beacon.code.length == LocalPartyServer.CODE_LENGTH &&
                                beacon.code != hostedCode
                            ) {
                                record(
                                    NearbyParty(
                                        code = beacon.code.uppercase(),
                                        hostName = beacon.hostName.ifBlank { "Nearby host" },
                                        hostIp = senderIp,
                                        port = beacon.port,
                                        memberCount = beacon.members.coerceAtLeast(1),
                                        maxMembers = beacon.maxMembers.coerceIn(2, 10),
                                        lastSeenMs = System.currentTimeMillis(),
                                    ),
                                )
                            }
                        }
                    }
                    pruneStale()
                }
            }
        }
    }

    fun stopScanning() {
        _scanning.value = false
        listenJob?.cancel()
        listenJob = null
        val listener = discoveryListener
        discoveryListener = null
        if (listener != null) {
            runCatching { nsdManager?.stopServiceDiscovery(listener) }
        }
        synchronized(lock) {
            found.clear()
            _nearby.value = emptyList()
        }
    }

    private fun record(entry: NearbyParty) {
        synchronized(lock) {
            found[entry.code] = entry
            _nearby.value = found.values.sortedByDescending { it.lastSeenMs }
        }
    }

    private fun pruneStale() {
        val cutoff = System.currentTimeMillis() - STALE_MS
        synchronized(lock) {
            val iter = found.entries.iterator()
            var changed = false
            while (iter.hasNext()) {
                if (iter.next().value.lastSeenMs < cutoff) {
                    iter.remove()
                    changed = true
                }
            }
            if (changed) _nearby.value = found.values.sortedByDescending { it.lastSeenMs }
        }
    }

    private const val STALE_MS = 6_000L
}
