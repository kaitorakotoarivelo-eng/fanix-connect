package com.fanix.connect.services

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import com.fanix.connect.core.Crypto
import com.fanix.connect.core.NetInfo
import com.fanix.connect.core.NetState
import com.fanix.connect.core.Notifier
import com.fanix.connect.core.Prefs
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class LinkState { DISCONNECTED, CONNECTING, CONNECTED }

data class Device(
    val id: String,
    val name: String,
    val host: String?,
    val port: Int,
    val visible: Boolean,
    val state: LinkState,
    val latencyMs: Long?,
)

/**
 * Cœur de FANIX CONNECT : chaque téléphone est à la fois hôte (serveur TCP) et client.
 *  - Découverte : NSD / DNS-SD (service « _fanixconnect._tcp. »)
 *  - Connexion  : TCP, messages chiffrés AES-256-GCM avec la clé dérivée du code famille
 *  - Vérification : le voyant ne devient VERT qu'après un échange PING/PONG réellement réussi
 *  - Surveillance : PING toutes les 3 s, rupture détectée après 9 s sans réponse
 */
class ConnectionManager(context: Context, private val prefs: Prefs) {

    private val ctx = context.applicationContext
    private val nsd = ctx.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private companion object {
        const val SERVICE_TYPE = "_fanixconnect._tcp."
        const val PREFIX = "FC-"
        // 8 téléphones au total : ce téléphone + 7 appareils distants.
        const val MAX_REMOTE_DEVICES = 7
    }

    private class Session(
        val socket: Socket,
        val peerId: String,
        val key: SecretKeySpec,
        val out: DataOutputStream,
        val inp: DataInputStream,
        val outgoing: Boolean,
    ) {
        @Volatile var closed = false
        fun close() {
            closed = true
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private class Peer(val id: String) {
        var name: String = "Téléphone " + id.take(4).uppercase()
        var host: String? = null
        var port: Int = 0
        var visible = false
        var state = LinkState.DISCONNECTED
        var session: Session? = null
        var latency: Long? = null
        var since = System.currentTimeMillis()
        var fails = 0
        var nextTry = 0L
    }

    // ---- État exposé à l'interface ----
    private val lock = Any()
    private val peers = LinkedHashMap<String, Peer>()

    private val _devices = MutableStateFlow<List<Device>>(emptyList())
    val devices: StateFlow<List<Device>> = _devices.asStateFlow()

    private val _net = MutableStateFlow(NetState(false, null, null, false, false))
    val net: StateFlow<NetState> = _net.asStateFlow()

    private val _port = MutableStateFlow(0)
    val port: StateFlow<Int> = _port.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _rejected = MutableStateFlow(0)
    val rejected: StateFlow<Int> = _rejected.asStateFlow()

    private fun publishLocked() {
        _devices.value = peers.values
            .map { Device(it.id, it.name, it.host, it.port, it.visible, it.state, it.latency) }
            .sortedWith(compareBy({ it.state != LinkState.CONNECTED }, { it.name.lowercase() }))
    }

    // ---- Cycle de vie ----
    @Volatile private var scope: CoroutineScope? = null
    private var running = false
    private var server: ServerSocket? = null
    private var key: SecretKeySpec? = null
    private var mcLock: WifiManager.MulticastLock? = null
    @Volatile private var regListener: NsdManager.RegistrationListener? = null
    @Volatile private var discListener: NsdManager.DiscoveryListener? = null
    private var netCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var boundNet: Network? = null
    private var lastIp: String? = null
    @Volatile private var manualUntil = 0L
    private val dialing = ConcurrentHashMap.newKeySet<String>()

    fun start() {
        synchronized(lock) {
            if (running) return
            if (prefs.pin.value.isBlank()) return
            running = true
        }
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = sc
        sc.launch { startInternal(sc) }
    }

    fun stop() {
        Thread { stopInternal() }.start()
    }

    fun restart() {
        Thread {
            stopInternal()
            start()
        }.start()
    }

    private fun startInternal(sc: CoroutineScope) {
        try {
            key = Crypto.deriveKey(prefs.pin.value)
            val wm = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
            mcLock = wm.createMulticastLock("fanix-connect").apply {
                setReferenceCounted(false)
                acquire()
            }
            registerNetworkCallback()
            val ss = ServerSocket(0)
            server = ss
            _port.value = ss.localPort
            lastIp = NetInfo.read(ctx).ip
            sc.launch { acceptLoop(ss) }
            registerService()
            if (prefs.autoDiscovery.value) startDiscovery()
            sc.launch { monitorLoop() }
        } catch (e: Exception) {
            stopInternal()
        }
    }

    private fun stopInternal() {
        synchronized(lock) {
            if (!running) return
            running = false
        }
        scope?.cancel()
        scope = null
        stopDiscovery()
        unregisterService()
        try { server?.close() } catch (_: Exception) {}
        server = null
        _port.value = 0
        netCallback?.let {
            try { cm.unregisterNetworkCallback(it) } catch (_: Exception) {}
        }
        netCallback = null
        try { cm.bindProcessToNetwork(null) } catch (_: Exception) {}
        boundNet = null
        mcLock?.let { if (it.isHeld) it.release() }
        mcLock = null
        val sessions = synchronized(lock) {
            val list = peers.values.mapNotNull { it.session }
            peers.values.forEach {
                it.session = null
                it.state = LinkState.DISCONNECTED
                it.visible = false
                it.latency = null
            }
            publishLocked()
            list
        }
        sessions.forEach { it.close() }
        synchronized(resolveLock) {
            resolveQueue.clear()
            resolving = false
        }
        dialing.clear()
        lastIp = null
    }

    // ---- Actions de l'interface ----
    fun refresh() {
        scope?.launch {
            manualUntil = System.currentTimeMillis() + 25_000
            _net.value = NetInfo.read(ctx)
            restartDiscovery()
        }
    }

    fun connect(id: String) {
        synchronized(lock) { peers[id]?.nextTry = 0L }
        scope?.launch { dial(id) }
    }

    fun reconnect(id: String) {
        val sc = scope ?: return
        sc.launch {
            val s = synchronized(lock) {
                val p = peers[id]
                p?.nextTry = 0L
                p?.session
            }
            s?.close()
            delay(500)
            dial(id)
        }
    }

    fun reregister() {
        scope?.launch {
            unregisterService()
            delay(600)
            registerService()
        }
    }

    // ---- Réseau ----
    private fun registerNetworkCallback() {
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                try {
                    cm.bindProcessToNetwork(network)
                    boundNet = network
                } catch (_: Exception) {}
            }

            override fun onLost(network: Network) {
                if (boundNet == network) {
                    try { cm.bindProcessToNetwork(null) } catch (_: Exception) {}
                    boundNet = null
                }
            }
        }
        netCallback = cb
        try {
            cm.registerNetworkCallback(
                NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
                cb
            )
        } catch (_: Exception) {
            netCallback = null
        }
    }

    // ---- Serveur TCP (rôle « hôte ») ----
    private fun acceptLoop(ss: ServerSocket) {
        val sc = scope ?: return
        while (!ss.isClosed) {
            try {
                val s = ss.accept()
                sc.launch { handleIncoming(s) }
            } catch (e: IOException) {
                if (ss.isClosed) break
                try { Thread.sleep(200) } catch (_: InterruptedException) {}
            }
        }
    }

    private fun handleIncoming(sock: Socket) {
        val k = key
        if (k == null) {
            try { sock.close() } catch (_: Exception) {}
            return
        }
        try {
            sock.tcpNoDelay = true
            sock.keepAlive = true
            sock.soTimeout = 5000
            val out = DataOutputStream(BufferedOutputStream(sock.getOutputStream()))
            val inp = DataInputStream(BufferedInputStream(sock.getInputStream()))
            val hello = readFrame(inp, k)
            if (hello == null) {
                // message illisible : mauvais code famille ou appareil inconnu
                _rejected.update { it + 1 }
                throw IOException("non autorisé")
            }
            val p = hello.split("|")
            if (p.size < 4 || p[0] != "HELLO" || !isId(p[1]) || p[1] == prefs.deviceId) {
                throw IOException("hello invalide")
            }
            writeFrame(out, k, "HELLO_OK|${prefs.deviceId}|${safe(prefs.name.value)}|${p[3]}")
            sock.soTimeout = 9000
            val s = Session(sock, p[1], k, out, inp, outgoing = false)
            if (!attach(s, p[2])) return
            runSession(s)
        } catch (e: Exception) {
            try { sock.close() } catch (_: Exception) {}
        }
    }

    // ---- Client TCP (rôle « client ») ----
    private fun dial(id: String) {
        val k = key ?: return
        if (!dialing.add(id)) return
        var sock: Socket? = null
        try {
            var host: String? = null
            var port = 0
            synchronized(lock) {
                val p = peers[id] ?: return
                if (p.state == LinkState.CONNECTED) return
                host = p.host
                port = p.port
                p.state = LinkState.CONNECTING
                publishLocked()
            }
            val h = host ?: throw IOException("adresse inconnue")
            if (port <= 0) throw IOException("port inconnu")
            val s = Socket()
            sock = s
            s.tcpNoDelay = true
            s.keepAlive = true
            s.connect(InetSocketAddress(h, port), 4000)
            s.soTimeout = 5000
            val out = DataOutputStream(BufferedOutputStream(s.getOutputStream()))
            val inp = DataInputStream(BufferedInputStream(s.getInputStream()))
            val nonce = Crypto.randomHex(8)
            writeFrame(out, k, "HELLO|${prefs.deviceId}|${safe(prefs.name.value)}|$nonce")
            val reply = readFrame(inp, k) ?: throw IOException("réponse illisible")
            val r = reply.split("|")
            if (r.size < 4 || r[0] != "HELLO_OK" || r[1] != id || r[3] != nonce) {
                throw IOException("réponse invalide")
            }
            s.soTimeout = 9000
            val session = Session(s, id, k, out, inp, outgoing = true)
            sock = null
            if (!attach(session, r[2])) return
            runSession(session)
        } catch (e: Exception) {
            try { sock?.close() } catch (_: Exception) {}
            synchronized(lock) {
                val p = peers[id]
                if (p != null && p.session == null) {
                    p.state = LinkState.DISCONNECTED
                    p.fails++
                    p.nextTry = System.currentTimeMillis() + minOf(15_000L, 2_000L * p.fails)
                    publishLocked()
                }
            }
        } finally {
            dialing.remove(id)
        }
    }

    /** Enregistre la session. Si deux connexions existent pour le même téléphone, on garde celle initiée par le plus petit identifiant. */
    private fun attach(s: Session, name: String): Boolean {
        var toClose: Session? = null
        var accepted = true
        synchronized(lock) {
            // Refuse un nouvel appareil lorsque les 8 places (ce téléphone inclus) sont occupées.
            val existing = peers[s.peerId]
            val occupied = peers.values.count { it.session != null || it.visible }
            if (existing == null && occupied >= MAX_REMOTE_DEVICES) {
                accepted = false
                toClose = s
                _rejected.update { it + 1 }
                return@synchronized
            }
            val p = existing ?: Peer(s.peerId).also { peers[s.peerId] = it }
            val old = p.session
            if (old != null && !old.closed) {
                val me = prefs.deviceId
                fun preferred(x: Session) = if (x.outgoing) me < x.peerId else x.peerId < me
                if (preferred(old) && !preferred(s)) {
                    accepted = false
                    toClose = s
                } else {
                    toClose = old
                }
            }
            if (accepted) {
                p.session = s
                val clean = name.trim().take(32)
                if (clean.isNotEmpty()) p.name = clean
                if (p.host == null) p.host = s.socket.inetAddress?.hostAddress
                if (p.state != LinkState.CONNECTED) p.state = LinkState.CONNECTING
            }
            publishLocked()
        }
        toClose?.close()
        return accepted
    }

    private fun runSession(s: Session) {
        val sc = scope
        val pinger = sc?.launch {
            while (isActive && !s.closed) {
                try {
                    writeFrame(s.out, s.key, "PING|" + System.currentTimeMillis())
                } catch (e: Exception) {
                    s.close()
                    break
                }
                delay(3000)
            }
        }
        try {
            while (!s.closed) {
                val msg = readFrame(s.inp, s.key) ?: break
                val parts = msg.split("|")
                when (parts[0]) {
                    "PING" -> writeFrame(s.out, s.key, "PONG|" + (parts.getOrNull(1) ?: "0"))
                    "PONG" -> {
                        val t = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                        val lat = (System.currentTimeMillis() - t).coerceIn(0L, 9999L)
                        markAlive(s, lat)
                    }
                    "BYE" -> break
                }
            }
        } catch (e: Exception) {
            // coupure, délai dépassé ou message invalide : la session se termine
        } finally {
            pinger?.cancel()
            s.close()
            ended(s)
        }
    }

    private fun markAlive(s: Session, lat: Long) {
        var event: String? = null
        synchronized(lock) {
            val p = peers[s.peerId] ?: return
            if (p.session !== s) return
            p.latency = lat
            p.fails = 0
            if (p.state != LinkState.CONNECTED) {
                p.state = LinkState.CONNECTED
                event = p.name + " est connecté"
            }
            publishLocked()
        }
        event?.let { pushEvent(it) }
    }

    private fun ended(s: Session) {
        var event: String? = null
        synchronized(lock) {
            val p = peers[s.peerId] ?: return
            if (p.session !== s) return
            if (p.state == LinkState.CONNECTED) event = p.name + " est déconnecté"
            p.session = null
            p.state = LinkState.DISCONNECTED
            p.latency = null
            p.since = System.currentTimeMillis()
            p.nextTry = p.since + 2000
            publishLocked()
        }
        event?.let { pushEvent(it) }
    }

    private fun pushEvent(text: String) {
        if (prefs.notifications.value) {
            try { Notifier.event(ctx, text) } catch (_: Exception) {}
        }
    }

    // ---- Annonce et découverte (NSD / DNS-SD) ----
    private fun registerService() {
        val p = _port.value
        if (p <= 0) return
        val info = NsdServiceInfo().apply {
            serviceName = PREFIX + prefs.deviceId
            serviceType = SERVICE_TYPE
            setPort(p)
            setAttribute("n", prefs.name.value.take(24))
        }
        val l = object : NsdManager.RegistrationListener {
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                if (regListener === this) regListener = null
            }
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {}
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
        }
        regListener = l
        try {
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, l)
        } catch (e: Exception) {
            regListener = null
        }
    }

    private fun unregisterService() {
        val l = regListener
        regListener = null
        if (l != null) {
            try { nsd.unregisterService(l) } catch (_: Exception) {}
        }
    }

    private fun startDiscovery() {
        if (discListener != null) return
        val l = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                if (discListener === this) {
                    discListener = null
                    _scanning.value = false
                }
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onDiscoveryStarted(serviceType: String) {
                if (discListener === this) _scanning.value = true
            }
            override fun onDiscoveryStopped(serviceType: String) {
                if (discListener == null || discListener === this) _scanning.value = false
            }
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                val id = parseId(serviceInfo.serviceName) ?: return
                if (id != prefs.deviceId) enqueueResolve(serviceInfo)
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                val id = parseId(serviceInfo.serviceName) ?: return
                synchronized(lock) {
                    peers[id]?.let {
                        it.visible = false
                        publishLocked()
                    }
                }
            }
        }
        discListener = l
        try {
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l)
        } catch (e: Exception) {
            discListener = null
            _scanning.value = false
        }
    }

    private fun stopDiscovery() {
        val l = discListener
        discListener = null
        if (l != null) {
            try { nsd.stopServiceDiscovery(l) } catch (_: Exception) {}
        }
        _scanning.value = false
    }

    private fun restartDiscovery() {
        stopDiscovery()
        synchronized(resolveLock) { resolveQueue.clear() }
        synchronized(lock) {
            peers.values.forEach { it.visible = false }
            publishLocked()
        }
        startDiscovery()
    }

    // Android < 14 n'autorise qu'une seule résolution NSD à la fois : on les met en file.
    private val resolveLock = Any()
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var resolveStart = 0L

    private fun enqueueResolve(si: NsdServiceInfo) {
        synchronized(resolveLock) { resolveQueue.addLast(si) }
        pumpResolve()
    }

    private fun pumpResolve() {
        val next = synchronized(resolveLock) {
            if (resolving) null
            else resolveQueue.removeFirstOrNull()?.also {
                resolving = true
                resolveStart = System.currentTimeMillis()
            }
        } ?: return
        try {
            nsd.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    synchronized(resolveLock) { resolving = false }
                    pumpResolve()
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    try { handleResolved(serviceInfo) } catch (_: Exception) {}
                    synchronized(resolveLock) { resolving = false }
                    pumpResolve()
                }
            })
        } catch (e: Exception) {
            synchronized(resolveLock) { resolving = false }
        }
    }

    private fun handleResolved(si: NsdServiceInfo) {
        val id = parseId(si.serviceName) ?: return
        if (id == prefs.deviceId) return
        val host = si.host?.hostAddress ?: return
        if (host.contains(":")) return // on n'utilise que l'IPv4 du réseau local
        val nm = si.attributes["n"]?.let { String(it, Charsets.UTF_8) }
        synchronized(lock) {
            val existing = peers[id]
            val occupied = peers.values.count { it.session != null || it.visible }
            if (existing == null && occupied >= MAX_REMOTE_DEVICES) return
            val p = existing ?: Peer(id).also { peers[id] = it }
            p.host = host
            p.port = si.port
            if (!nm.isNullOrBlank() && p.state != LinkState.CONNECTED) p.name = nm.take(32)
            if (!p.visible) {
                p.visible = true
                if (p.state == LinkState.DISCONNECTED) p.since = System.currentTimeMillis()
            }
            publishLocked()
        }
    }

    // ---- Surveillance et reconnexion automatique ----
    private suspend fun monitorLoop() {
        while (currentCoroutineContext().isActive) {
            try {
                val n = NetInfo.read(ctx)
                _net.value = n
                val auto = prefs.autoDiscovery.value
                val now = System.currentTimeMillis()

                if (n.ip != lastIp) {
                    val changed = n.ip != null
                    lastIp = n.ip
                    if (changed) {
                        unregisterService()
                        delay(500)
                        registerService()
                        if (discListener != null) restartDiscovery()
                    }
                }
                if (regListener == null && _port.value > 0 && n.localOk) registerService()

                if (auto && discListener == null && n.localOk) startDiscovery()
                if (!auto && discListener != null && now > manualUntil) stopDiscovery()

                synchronized(resolveLock) {
                    if (resolving && now - resolveStart > 12_000) resolving = false
                }
                pumpResolve()

                if (auto && n.localOk) autoConnect(now)
            } catch (e: Exception) {
                // la boucle ne doit jamais s'arrêter
            }
            delay(2500)
        }
    }

    private fun autoConnect(now: Long) {
        val me = prefs.deviceId
        val sc = scope ?: return
        val targets = synchronized(lock) {
            peers.values.filter { p ->
                p.visible && p.host != null && p.port > 0 &&
                    p.state == LinkState.DISCONNECTED && p.session == null &&
                    now >= p.nextTry &&
                    (me < p.id || now - p.since > 12_000)
            }.map { it.id }
        }
        targets.forEach { id -> sc.launch { dial(id) } }
    }

    // ---- Utilitaires ----
    private fun parseId(serviceName: String): String? {
        if (serviceName.length < PREFIX.length + 32 || !serviceName.startsWith(PREFIX)) return null
        val id = serviceName.substring(PREFIX.length, PREFIX.length + 32)
        return if (isId(id)) id else null
    }

    private fun isId(s: String): Boolean =
        s.length == 32 && s.all { it in '0'..'9' || it in 'a'..'f' }

    private fun safe(s: String): String = s.replace("|", " ").replace("\n", " ").take(24)
}

private fun writeFrame(out: DataOutputStream, key: SecretKeySpec, text: String) {
    val enc = Crypto.encrypt(key, text.toByteArray(Charsets.UTF_8))
    synchronized(out) {
        out.writeInt(enc.size)
        out.write(enc)
        out.flush()
    }
}

private fun readFrame(inp: DataInputStream, key: SecretKeySpec): String? {
    val len = inp.readInt()
    if (len < 28 || len > 65536) return null
    val buf = ByteArray(len)
    inp.readFully(buf)
    return Crypto.decrypt(key, buf)?.toString(Charsets.UTF_8)
}
