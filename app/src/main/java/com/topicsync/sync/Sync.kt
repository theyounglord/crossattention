package com.topicsync.sync

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import com.topicsync.core.crdt.Op
import com.topicsync.data.repo.TopicRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

private const val SERVICE_TYPE = "_topicsync._tcp."
private const val MAX_BLOB = 25 * 1024 * 1024
private const val PORT_BASE = 47820
private const val PORT_TRIES = 20

@Serializable sealed interface Msg
@Serializable @SerialName("hello") data class Hello(val device: String, val topics: Map<String, String>) : Msg
@Serializable @SerialName("vv") data class VvMsg(val topicId: String, val vv: Map<String, Long>) : Msg
@Serializable @SerialName("ops") data class OpsMsg(val topicId: String, val ops: List<Op>) : Msg
@Serializable @SerialName("reqblob") data class ReqBlob(val hash: String) : Msg
@Serializable @SerialName("blob") data class BlobMsg(val hash: String, val b64: String) : Msg

data class SyncStatus(
    val advertising: Boolean = false,
    val peers: Int = 0,        // connected sockets
    val discovered: Int = 0,   // services seen via mDNS
    val address: String? = null, // this device ip:port to share
    val note: String? = null   // last status / error line
)

/**
 * Serverless LAN sync. Two ways to connect:
 *  1) Auto: NSD/mDNS discovery (works only if the Wi‑Fi/router allows multicast between clients).
 *  2) Manual: the host shows its IP:port; the joiner types it to connect directly over TCP.
 * Either way: TCP handshake verifies code↔topicId, reconciles by version vector, then streams ops live.
 */
class SyncManager(
    private val context: Context,
    private val repo: TopicRepository,
    private val scope: CoroutineScope
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val nsd by lazy { context.getSystemService(Context.NSD_SERVICE) as NsdManager }
    private val wifi by lazy { context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager }
    private var multicastLock: WifiManager.MulticastLock? = null

    private val deviceId = "ts-" + Integer.toHexString((System.nanoTime() and 0xFFFFFF).toInt())
    private val active = ConcurrentHashMap<String, String>()    // codeHash -> topicId
    private val codeByHash = ConcurrentHashMap<String, String>() // codeHash -> code
    private val peers = CopyOnWriteArrayList<Peer>()
    private var server: ServerSocket? = null
    private var port = 0
    private var running = false

    val status = MutableStateFlow(SyncStatus())

    // ---- public API ----
    fun startTopic(topicId: String, code: String) {
        val h = hash(code); active[h] = topicId; codeByHash[h] = code
        ensureRunning()
        note("sharing ${active.size} topic(s)")
    }

    fun stopTopic(topicId: String) { active.entries.removeAll { it.value == topicId } }

    /** Manual pairing: connect directly to a host's "ip" or "ip:port". */
    fun connectTo(address: String, topicId: String, code: String) {
        startTopic(topicId, code)
        val parts = address.trim().split(":")
        val host = parts[0]
        val p = parts.getOrNull(1)?.toIntOrNull() ?: PORT_BASE
        scope.launch(Dispatchers.IO) {
            try { handle(Socket(host, p), incoming = false); note("connected to $host:$p") }
            catch (e: Exception) { note("couldn't reach $host:$p — ${e.message}") }
        }
    }

    fun addressString(): String? = localIp()?.let { "$it:$port" }

    // ---- engine ----
    private fun ensureRunning() {
        if (running) return
        running = true
        multicastLock = runCatching {
            wifi.createMulticastLock("topicsync").apply { setReferenceCounted(true); acquire() }
        }.getOrNull()

        val s = bindServer()
        server = s; port = s.localPort
        status.value = status.value.copy(address = addressString())
        scope.launch(Dispatchers.IO) { acceptLoop(s) }
        registerService()
        discover()
        scope.launch { repo.localOps.collect { broadcastLocal(it) } }
    }

    private fun bindServer(): ServerSocket {
        for (i in 0 until PORT_TRIES) {
            try { return ServerSocket(PORT_BASE + i) } catch (_: Exception) {}
        }
        return ServerSocket(0) // fall back to any free port
    }

    private fun acceptLoop(s: ServerSocket) {
        while (running) {
            try { handle(s.accept(), incoming = true) }
            catch (e: Exception) { if (!running) break }
        }
    }

    private fun registerService() {
        val info = NsdServiceInfo().apply {
            serviceName = deviceId; serviceType = SERVICE_TYPE; setPort(this@SyncManager.port)
        }
        runCatching {
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(i: NsdServiceInfo?) {
                    status.value = status.value.copy(advertising = true, address = addressString())
                }
                override fun onRegistrationFailed(i: NsdServiceInfo?, code: Int) { note("advertise failed ($code)") }
                override fun onServiceUnregistered(i: NsdServiceInfo?) {}
                override fun onUnregistrationFailed(i: NsdServiceInfo?, code: Int) {}
            })
        }.onFailure { note("advertise error: ${it.message}") }
    }

    // ---- NSD discovery with serialized resolve (concurrent resolves fail on Android) ----
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private val seen = CopyOnWriteArrayList<String>()

    private fun discover() {
        runCatching {
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, object : NsdManager.DiscoveryListener {
                override fun onServiceFound(info: NsdServiceInfo) {
                    if (info.serviceName == deviceId) return
                    status.value = status.value.copy(discovered = status.value.discovered + 1)
                    enqueueResolve(info)
                }
                override fun onServiceLost(info: NsdServiceInfo) {}
                override fun onDiscoveryStarted(t: String?) { note("looking for peers…") }
                override fun onDiscoveryStopped(t: String?) {}
                override fun onStartDiscoveryFailed(t: String?, code: Int) { note("discovery failed ($code) — use manual connect") }
                override fun onStopDiscoveryFailed(t: String?, code: Int) {}
            })
        }.onFailure { note("discovery error: ${it.message}") }
    }

    @Synchronized private fun enqueueResolve(info: NsdServiceInfo) {
        resolveQueue.add(info); pumpResolve()
    }

    @Synchronized private fun pumpResolve() {
        if (resolving) return
        val info = resolveQueue.poll() ?: return
        resolving = true
        runCatching {
            nsd.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(i: NsdServiceInfo?, code: Int) { resolving = false; pumpResolve() }
                override fun onServiceResolved(r: NsdServiceInfo) {
                    resolving = false
                    val key = "${r.host?.hostAddress}:${r.port}"
                    if (seen.addIfAbsent(key)) {
                        scope.launch(Dispatchers.IO) {
                            runCatching { handle(Socket(r.host, r.port), incoming = false) }
                        }
                    }
                    pumpResolve()
                }
            })
        }.onFailure { resolving = false; pumpResolve() }
    }

    // ---- connection handling ----
    private fun handle(sock: Socket, incoming: Boolean) {
        val peer = Peer(sock)
        peers.add(peer); status.value = status.value.copy(peers = peers.size)
        scope.launch(Dispatchers.IO) {
            try {
                peer.send(Hello(deviceId, HashMap(active)))
                var line: String?
                while (peer.reader.readLine().also { line = it } != null) {
                    val msg = runCatching { json.decodeFromString<Msg>(line!!) }.getOrNull() ?: continue
                    onMsg(peer, msg)
                }
            } catch (_: Exception) {
            } finally {
                peers.remove(peer); runCatching { sock.close() }
                status.value = status.value.copy(peers = peers.size)
            }
        }
    }

    private suspend fun onMsg(peer: Peer, msg: Msg) {
        when (msg) {
            is Hello -> {
                for ((codeHash, peerTopic) in msg.topics) {
                    val mine = active[codeHash] ?: continue
                    val shared = when {
                        mine.startsWith("pending-") && !peerTopic.startsWith("pending-") -> {
                            val code = codeByHash[codeHash] ?: continue
                            repo.adoptPending(code, peerTopic); active[codeHash] = peerTopic
                            note("enrolled — syncing"); peerTopic
                        }
                        mine == peerTopic -> mine
                        peerTopic.startsWith("pending-") -> mine
                        else -> continue   // same code, different topic → refuse
                    }
                    peer.subscribed.addIfAbsent(shared)
                    peer.send(VvMsg(shared, repo.versionVector(shared)))
                }
            }
            is VvMsg -> {
                val missing = repo.opsMissing(msg.topicId, msg.vv)
                if (missing.isNotEmpty()) peer.send(OpsMsg(msg.topicId, missing))
            }
            is OpsMsg -> {
                repo.applyRemoteOps(msg.ops)
                note("synced ${msg.ops.size} change(s)")
                repo.attachmentHashes(msg.topicId).filter { !repo.blobs.has(it) }.forEach { peer.send(ReqBlob(it)) }
            }
            is ReqBlob -> repo.blobs.read(msg.hash)?.let {
                if (it.size <= MAX_BLOB) peer.send(BlobMsg(msg.hash, Base64.getEncoder().encodeToString(it)))
            }
            is BlobMsg -> runCatching { Base64.getDecoder().decode(msg.b64) }.getOrNull()?.let { bytes ->
                if (verify(msg.hash, bytes)) repo.blobs.write(msg.hash, bytes)
            }
        }
    }

    private fun broadcastLocal(ops: List<Op>) {
        if (ops.isEmpty()) return
        for ((topicId, list) in ops.groupBy { it.topicId }) {
            val m = OpsMsg(topicId, list)
            peers.filter { it.subscribed.contains(topicId) }.forEach { runCatching { it.send(m) } }
        }
    }

    fun shutdown() {
        running = false
        runCatching { server?.close() }
        peers.forEach { runCatching { it.socket.close() } }
        multicastLock?.let { runCatching { it.release() } }
    }

    private fun note(s: String) { status.value = status.value.copy(note = s) }

    private fun localIp(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()

    private inner class Peer(val socket: Socket) {
        val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
        private val writer = OutputStreamWriter(socket.getOutputStream())
        val subscribed = CopyOnWriteArrayList<String>()
        @Synchronized fun send(m: Msg) { writer.write(json.encodeToString<Msg>(m)); writer.write("\n"); writer.flush() }
    }

    private fun hash(code: String): String =
        MessageDigest.getInstance("SHA-256").digest(code.uppercase().toByteArray())
            .joinToString("") { "%02x".format(it) }.take(16)

    private fun verify(hash: String, bytes: ByteArray): Boolean =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) } == hash
}
