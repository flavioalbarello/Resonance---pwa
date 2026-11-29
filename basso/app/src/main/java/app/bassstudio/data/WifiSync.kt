package app.bassstudio.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import app.bassstudio.core.SyncMerge
import app.bassstudio.core.SyncState
import kotlinx.serialization.json.Json
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID

/**
 * Sincronizzazione diretta fra due dispositivi sulla stessa rete Wi-Fi, senza cloud né account.
 * Tutti e due aprono la finestra «Sincronizza»: si trovano via mDNS (NSD), uno dei due chiama
 * l'altro, si scambiano lo stato, lo uniscono allo stesso modo (SyncMerge) e si passano l'audio
 * che manca. Ascolta solo mentre la finestra è aperta e solo da indirizzi della rete locale.
 */
class WifiSync(
    private val ctx: Context,
    private val localState: () -> SyncState,
    private val apply: (merged: SyncState) -> Unit,
    private val log: (String) -> Unit,
) {
    companion object {
        const val PORT = 47321
        const val TYPE = "_bassstudio._tcp."
        fun deviceId(ctx: Context): String {
            val p = ctx.getSharedPreferences("p", 0)
            return p.getString("deviceId", null) ?: UUID.randomUUID().toString().take(8).also { p.edit().putString("deviceId", it).apply() }
        }
        fun localIp(): String? = NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
    }

    private val nsd = ctx.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val myId = deviceId(ctx)
    private val myName = "BassStudio-${Build.MODEL.replace(Regex("[^A-Za-z0-9]"), "")}-$myId"
    private var server: ServerSocket? = null
    @Volatile private var running = false
    private val done = mutableSetOf<String>()
    private var regListener: NsdManager.RegistrationListener? = null
    private var discListener: NsdManager.DiscoveryListener? = null
    private val audioDir get() = File(ctx.filesDir, "audio").apply { mkdirs() }

    fun start() {
        running = true
        val ss = runCatching { ServerSocket(PORT) }.getOrElse { ServerSocket(0) }
        server = ss
        log("Pronto: questo dispositivo è ${Build.MODEL} · ${localIp() ?: "nessuna rete Wi-Fi"}" + if (ss.localPort != PORT) ":${ss.localPort}" else "")
        Thread {
            while (running) {
                val s = runCatching { ss.accept() }.getOrNull() ?: break
                if (s.inetAddress.isSiteLocalAddress || s.inetAddress.isLoopbackAddress) Thread { session(s, client = false) }.start() else s.close()
            }
        }.start()
        register(ss.localPort)
        discover()
    }

    fun stop() {
        running = false
        runCatching { regListener?.let(nsd::unregisterService) }
        runCatching { discListener?.let(nsd::stopServiceDiscovery) }
        runCatching { server?.close() }
    }

    /** Per le reti che bloccano la ricerca automatica: l'indirizzo che l'altro dispositivo mostra. */
    fun connect(host: String) = Thread {
        val (h, p) = host.trim().split(":").let { it[0] to (it.getOrNull(1)?.toIntOrNull() ?: PORT) }
        runCatching { Socket().apply { connect(InetSocketAddress(h, p), 4000) } }
            .onSuccess { session(it, client = true) }
            .onFailure { log("Non raggiungo $h: ${it.message}") }
    }.start()

    private fun register(port: Int) {
        val info = NsdServiceInfo().apply { serviceName = myName; serviceType = TYPE; setPort(port) }
        regListener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) {}
            override fun onRegistrationFailed(i: NsdServiceInfo, e: Int) { log("Ricerca automatica non disponibile (errore $e): usa l'indirizzo.") }
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, e: Int) {}
        }
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, regListener) }
    }

    private fun discover() {
        discListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) { log("Cerco l'altro dispositivo… (apri «Sincronizza» anche lì)") }
            override fun onServiceFound(i: NsdServiceInfo) {
                val other = i.serviceName.substringAfterLast('-')
                if (!i.serviceName.startsWith("BassStudio-") || other == myId || other in done) return
                // chiama solo uno dei due: quello con l'identificativo minore
                if (myId > other) return
                @Suppress("DEPRECATION")
                nsd.resolveService(i, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(s: NsdServiceInfo, e: Int) { log("Trovato ${s.serviceName} ma non riesco a raggiungerlo ($e)") }
                    override fun onServiceResolved(s: NsdServiceInfo) {
                        @Suppress("DEPRECATION") val host = s.host?.hostAddress ?: return
                        connect("$host:${s.port}")
                    }
                })
            }
            override fun onServiceLost(i: NsdServiceInfo) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, e: Int) { log("Ricerca automatica non partita (errore $e): usa l'indirizzo.") }
            override fun onStopDiscoveryFailed(t: String, e: Int) {}
        }
        runCatching { nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, discListener) }
    }

    private fun session(sock: Socket, client: Boolean) = synchronized(this) {
        val r = SyncProtocol.session(sock, client, localState().copy(device = "${Build.MODEL}|$myId"), audioDir, apply, log)
        r?.let { done += it }
    }
}
