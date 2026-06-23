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
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

private const val SERVICE_TYPE = "_topicsync._tcp."
private const val MAX_BLOB = 25 * 1024 * 1024

@Serializable sealed interface Msg
@Serializable @SerialName("hello") data class Hello(val device: String, val topics: Map<String, String>) : Msg
@Serializable @SerialName("vv") data class VvMsg(val topicId: String, val vv: Map<String, Long>) : Msg
@Serializable @SerialName("ops") data class OpsMsg(val topicId: String, val ops: List<Op>) : Msg
@Serializable @SerialName("reqblob") data class ReqBlob(val hash: String) : Msg
@Serializable @SerialName("blob") data class BlobMsg(val hash: String, val b64: String) : Msg

data class SyncStatus(val advertising: Boolean = false, val peers: Int = 0)

/**
 * Serverless LAN sync. Discovers peers via NSD/mDNS, connects over TCP, reconciles each shared
 * topic by version vector, then streams new ops live. Code↔topicId is verified on handshake so
 * two unrelated topics sharing a code never merge. NOTE: validate on real devices/networks.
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

    private val deviceId = "ts-" + Ulidish()
    private val active = ConcurrentHashMap<String, String>()   // codeHash -> topicId
    private val codeByHash = ConcurrentHashMap<String, String>() // codeHash -> code
    private val peers = CopyOnWriteArrayList<Peer>()
    private var server: ServerSocket? = null
    private var port = 0

    val status = MutableStateFlow(SyncStatus())

    fun startTopic(topicId: String, code: String) {
        val h = hash(code); active[h] = topicId; codeByHash[h] = code
        ensureRunning()
    }
    fun stopTopic(topicId: String) { active.entries.removeAll { it.value == topicId }; updateStatus() }

    private var running = false
    private fun ensureRunning() {
        if (running) return
        running = true
        multicastLock = wifi.createMulticastLock("topicsync").apply { setReferenceCounted(true); acquire() }
        val s = ServerSocket(0); server = s; port = s.localPort   // bind first so NSD advertises a real port
        scope.launch(Dispatchers.IO) { acceptLoop(s) }
        registerService()
        discover()
        scope.launch { repo.localOps.collect { ops -> broadcastLocal(ops) } }
    }

    private fun acceptLoop(s: ServerSocket) {
        while (running) {
            try { val sock = s.accept(); handle(sock, incoming = true) }
            catch (e: Exception) { if (!running) break }
        }
    }

    private fun registerService() {
        val info = NsdServiceInfo().apply {
            serviceName = deviceId; serviceType = SERVICE_TYPE; port = this@SyncManager.port
        }
        runCatching {
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(p0: NsdServiceInfo?) { status.value = status.value.copy(advertising = true) }
                override fun onRegistrationFailed(p0: NsdServiceInfo?, p1: Int) {}
                override fun onServiceUnregistered(p0: NsdServiceInfo?) {}
                override fun onUnregistrationFailed(p0: NsdServiceInfo?, p1: Int) {}
            })
        }
    }

    private fun discover() {
        runCatching {
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, object : NsdManager.DiscoveryListener {
                override fun onServiceFound(info: NsdServiceInfo) {
                    if (info.serviceName == deviceId) return
                    resolve(info)
                }
                override fun onServiceLost(info: NsdServiceInfo) {}
                override fun onDiscoveryStarted(p0: String?) {}
                override fun onDiscoveryStopped(p0: String?) {}
                override fun onStartDiscoveryFailed(p0: String?, p1: Int) {}
                override fun onStopDiscoveryFailed(p0: String?, p1: Int) {}
            })
        }
    }

    private fun resolve(info: NsdServiceInfo) {
        runCatching {
            nsd.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(p0: NsdServiceInfo?, p1: Int) {}
                override fun onServiceResolved(resolved: NsdServiceInfo) {
                    scope.launch(Dispatchers.IO) {
                        runCatching {
                            val sock = Socket(resolved.host, resolved.port)
                            handle(sock, incoming = false)
                        }
                    }
                }
            })
        }
    }

    private fun handle(sock: Socket, incoming: Boolean) {
        val peer = Peer(sock)
        peers.add(peer); updateStatus()
        scope.launch(Dispatchers.IO) {
            try {
                peer.send(Hello(deviceId, HashMap(active)))
                var line: String?
                while (peer.reader.readLine().also { line = it } != null) {
                    val msg = runCatching { json.decodeFromString<Msg>(line!!) }.getOrNull() ?: continue
                    onMsg(peer, msg)
                }
            } catch (_: Exception) {
            } finally { peers.remove(peer); runCatching { sock.close() }; updateStatus() }
        }
    }

    private suspend fun onMsg(peer: Peer, msg: Msg) {
        when (msg) {
            is Hello -> {
                // intersect topics by code hash; verify / adopt topicId
                for ((codeHash, peerTopic) in msg.topics) {
                    val mine = active[codeHash] ?: continue
                    val shared = when {
                        mine.startsWith("pending-") && !peerTopic.startsWith("pending-") -> {
                            val code = codeForHash(codeHash) ?: continue
                            repo.adoptPending(code, peerTopic); active[codeHash] = peerTopic; peerTopic
                        }
                        mine == peerTopic -> mine
                        peerTopic.startsWith("pending-") -> mine
                        else -> continue // same code, different topic → refuse
                    }
                    peer.subscribed.add(shared)
                    peer.send(VvMsg(shared, repo.versionVector(shared)))
                }
            }
            is VvMsg -> {
                val missing = repo.opsMissing(msg.topicId, msg.vv)
                if (missing.isNotEmpty()) peer.send(OpsMsg(msg.topicId, missing))
            }
            is OpsMsg -> {
                repo.applyRemoteOps(msg.ops)
                // pull any blobs we now reference but don't have
                repo.attachmentHashes(msg.topicId).filter { !repo.blobs.has(it) }
                    .forEach { peer.send(ReqBlob(it)) }
            }
            is ReqBlob -> {
                val bytes = repo.blobs.read(msg.hash) ?: return
                if (bytes.size <= MAX_BLOB) peer.send(BlobMsg(msg.hash, Base64.getEncoder().encodeToString(bytes)))
            }
            is BlobMsg -> {
                val bytes = runCatching { Base64.getDecoder().decode(msg.b64) }.getOrNull() ?: return
                if (verify(msg.hash, bytes)) repo.blobs.write(msg.hash, bytes)
            }
        }
    }

    private fun broadcastLocal(ops: List<Op>) {
        if (ops.isEmpty()) return
        val byTopic = ops.groupBy { it.topicId }
        for ((topicId, list) in byTopic) {
            val m = OpsMsg(topicId, list)
            peers.filter { it.subscribed.contains(topicId) }.forEach { runCatching { it.send(m) } }
        }
    }

    private fun updateStatus() { status.value = status.value.copy(peers = peers.size) }

    fun shutdown() {
        running = false
        runCatching { server?.close() }
        peers.forEach { runCatching { it.socket.close() } }
        multicastLock?.let { runCatching { it.release() } }
    }

    private fun codeForHash(h: String): String? = codeByHash[h]

    private inner class Peer(val socket: Socket) {
        val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
        private val writer = OutputStreamWriter(socket.getOutputStream())
        val subscribed = CopyOnWriteArrayList<String>()
        @Synchronized fun send(m: Msg) {
            writer.write(json.encodeToString<Msg>(m)); writer.write("\n"); writer.flush()
        }
    }

    private fun hash(code: String): String =
        MessageDigest.getInstance("SHA-256").digest(code.uppercase().toByteArray())
            .joinToString("") { "%02x".format(it) }.take(16)

    private fun verify(hash: String, bytes: ByteArray): Boolean =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) } == hash

    private fun Ulidish() = Integer.toHexString((System.nanoTime() xor Thread.currentThread().id).toInt())
}
