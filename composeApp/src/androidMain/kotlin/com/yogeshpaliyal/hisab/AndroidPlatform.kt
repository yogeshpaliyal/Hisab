package com.yogeshpaliyal.hisab

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import android.util.Base64
import com.yogeshpaliyal.hisab.platform.CryptoProvider
import com.yogeshpaliyal.hisab.platform.GroupCipher
import com.yogeshpaliyal.hisab.platform.Peer
import com.yogeshpaliyal.hisab.platform.PeerDiscovery
import com.yogeshpaliyal.hisab.platform.PeerListener
import com.yogeshpaliyal.hisab.platform.PlatformDeps
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

fun androidPlatformDeps(context: Context): PlatformDeps {
    val app = context.applicationContext
    val deviceName = Settings.Global.getString(app.contentResolver, Settings.Global.DEVICE_NAME)
        ?: Build.MODEL
    return PlatformDeps(
        dataDir = app.filesDir.absolutePath,
        defaultName = deviceName,
        crypto = AesGcmCrypto,
        discovery = NsdDiscovery(app),
        nearby = NearbyConnectionsTransport(app),
        background = AndroidBackgroundSync(app),
        notifier = AndroidChangeNotifier(app),
        radios = AndroidRadios(app),
        qrScanner = null, // Android scans with Google's code scanner, from Compose
    )
}

/** AES-256-GCM; output is base64(12-byte nonce + ciphertext + 16-byte tag), same as iOS CryptoKit's `combined`. */
object AesGcmCrypto : CryptoProvider {
    private val random = SecureRandom()

    override fun generateKey(): String =
        Base64.encodeToString(ByteArray(32).also(random::nextBytes), Base64.NO_WRAP)

    override fun cipher(keyBase64: String): GroupCipher = object : GroupCipher {
        private val key = SecretKeySpec(Base64.decode(keyBase64, Base64.NO_WRAP), "AES")

        override fun seal(plain: String): String {
            val nonce = ByteArray(12).also(random::nextBytes)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce))
            return Base64.encodeToString(nonce + cipher.doFinal(plain.encodeToByteArray()), Base64.NO_WRAP)
        }

        override fun open(sealed: String): String? = runCatching {
            val bytes = Base64.decode(sealed, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12))
            cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
        }.getOrNull()
    }
}

/**
 * mDNS via NsdManager. Resolving is done one service at a time because older Android
 * versions fail a second resolveService() call while one is running.
 */
class NsdDiscovery(context: Context) : PeerDiscovery {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifi = context.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private var multicastLock: WifiManager.MulticastLock? = null
    private var registration: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var listener: PeerListener? = null

    override fun advertise(serviceName: String, port: Int) {
        stopAdvertising()
        val info = NsdServiceInfo().apply {
            this.serviceName = serviceName
            serviceType = PeerDiscovery.SERVICE_TYPE
            this.port = port
        }
        val l = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {}
            override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) {
                listener?.onError("Wi-Fi: couldn't announce this phone (error $code)")
            }
            override fun onServiceUnregistered(info: NsdServiceInfo) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) {}
        }
        registration = l
        nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, l)
    }

    override fun stopAdvertising() {
        registration?.let { runCatching { nsd.unregisterService(it) } }
        registration = null
    }

    override fun browse(listener: PeerListener) {
        stopBrowsing()
        this.listener = listener
        multicastLock = wifi.createMulticastLock("hisab-mdns").apply {
            setReferenceCounted(false)
            acquire()
        }
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, code: Int) {
                this@NsdDiscovery.listener?.onError("Wi-Fi: discovery failed to start (error $code)")
            }
            override fun onStopDiscoveryFailed(serviceType: String, code: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) = enqueueResolve(info)
            override fun onServiceLost(info: NsdServiceInfo) {
                this@NsdDiscovery.listener?.onPeerLost(info.serviceName)
            }
        }
        discoveryListener = l
        nsd.discoverServices(PeerDiscovery.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l)
    }

    override fun stopBrowsing() {
        discoveryListener?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        discoveryListener = null
        multicastLock?.release()
        multicastLock = null
        listener = null
        synchronized(resolveQueue) { resolveQueue.clear() }
    }

    private fun enqueueResolve(info: NsdServiceInfo) {
        synchronized(resolveQueue) {
            resolveQueue.addLast(info)
            if (resolving) return
            resolving = true
        }
        resolveNext()
    }

    @Suppress("DEPRECATION") // resolveService is fine through API 36; the callback API needs 34+.
    private fun resolveNext() {
        val next = synchronized(resolveQueue) {
            resolveQueue.removeFirstOrNull().also { if (it == null) resolving = false }
        } ?: return
        nsd.resolveService(next, object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, code: Int) = resolveNext()
            override fun onServiceResolved(info: NsdServiceInfo) {
                val host = info.host?.hostAddress
                if (host != null) listener?.onPeerFound(Peer(info.serviceName, host, info.port))
                resolveNext()
            }
        })
    }
}
