package com.pocketpilot.core.tv

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import com.pocketpilot.core.tv.protocol.AndroidTvProtocol
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local Wi-Fi mDNS/NSD discovery for Android TV Remote v2 (`_androidtvremote2._tcp.`).
 *
 * Privacy & battery invariants:
 * - Acquires a non-reference-counted [WifiManager.MulticastLock] only while actively scanning
 *   and releases it immediately on [stopDiscovery] or any discovery failure.
 * - Serializes `resolveService` requests so older Android releases (API < 34) do not fail with
 *   `FAILURE_ALREADY_ACTIVE`.
 */
@Singleton
class NsdTvDiscovery @Inject constructor(
    @ApplicationContext private val context: Context,
) : TvDiscovery {

    private val nsdManager: NsdManager? =
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val wifiManager: WifiManager? =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val stateLock = Any()
    private val discoveredById = LinkedHashMap<String, DiscoveredTv>()
    private val serviceNameToId = LinkedHashMap<String, String>()
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var isResolving = false
    private var activeListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private val _discoveredTvs = MutableStateFlow<List<DiscoveredTv>>(emptyList())
    override val discoveredTvs: StateFlow<List<DiscoveredTv>> = _discoveredTvs.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    override val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _discoveryError = MutableStateFlow<String?>(null)
    override val discoveryError: StateFlow<String?> = _discoveryError.asStateFlow()

    override fun startDiscovery() {
        val manager = nsdManager
        if (manager == null) {
            _discoveryError.value =
                "Local network discovery (NSD) is unavailable on this phone. Try adding your TV by IP address."
            _isScanning.value = false
            return
        }

        val listener = synchronized(stateLock) {
            if (activeListener != null) {
                return
            }
            discoveredById.clear()
            serviceNameToId.clear()
            resolveQueue.clear()
            isResolving = false
            _discoveredTvs.value = emptyList()
            _discoveryError.value = null

            acquireMulticastLock()
            createDiscoveryListener().also { activeListener = it }
        }

        try {
            manager.discoverServices(
                AndroidTvProtocol.NSD_SERVICE_TYPE,
                NsdManager.PROTOCOL_DNS_SD,
                listener,
            )
        } catch (e: IllegalArgumentException) {
            handleStartFailure(listener, "Couldn't start scanning for TVs on this network.")
        } catch (e: SecurityException) {
            handleStartFailure(
                listener,
                "Wi-Fi discovery permission is blocked. Check app permissions and try again.",
            )
        }
    }

    override fun stopDiscovery() {
        val listenerToStop = synchronized(stateLock) {
            val current = activeListener
            activeListener = null
            resolveQueue.clear()
            isResolving = false
            releaseMulticastLock()
            _isScanning.value = false
            current
        }

        if (listenerToStop != null) {
            try {
                nsdManager?.stopServiceDiscovery(listenerToStop)
            } catch (_: IllegalArgumentException) {
                // Listener was already unregistered by the platform.
            }
        }
    }

    private fun handleStartFailure(listener: NsdManager.DiscoveryListener, message: String) {
        synchronized(stateLock) {
            if (activeListener === listener) {
                activeListener = null
            }
            releaseMulticastLock()
        }
        _isScanning.value = false
        _discoveryError.value = message
    }

    private fun createDiscoveryListener(): NsdManager.DiscoveryListener =
        object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {
                handleStartFailure(
                    this,
                    mapNsdError(errorCode, isStart = true),
                )
            }

            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {
                synchronized(stateLock) {
                    if (activeListener === this) {
                        activeListener = null
                    }
                    releaseMulticastLock()
                }
                _isScanning.value = false
            }

            override fun onDiscoveryStarted(serviceType: String?) {
                val stillActive = synchronized(stateLock) { activeListener === this }
                if (stillActive) {
                    _isScanning.value = true
                    _discoveryError.value = null
                }
            }

            override fun onDiscoveryStopped(serviceType: String?) {
                synchronized(stateLock) {
                    if (activeListener === this) {
                        activeListener = null
                    }
                    releaseMulticastLock()
                }
                _isScanning.value = false
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo?) {
                if (serviceInfo == null) return
                val type = serviceInfo.serviceType ?: return
                if (!type.contains("_androidtvremote2", ignoreCase = true)) return

                synchronized(stateLock) {
                    if (activeListener !== this) return
                    resolveQueue.addLast(serviceInfo)
                    pumpResolveQueueLocked()
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo?) {
                if (serviceInfo == null) return
                val name = serviceInfo.serviceName ?: return
                synchronized(stateLock) {
                    val removedId = serviceNameToId.remove(name)
                    if (removedId != null) {
                        discoveredById.remove(removedId)
                        publishSortedLocked()
                    }
                }
            }
        }

    @Suppress("DEPRECATION")
    private fun pumpResolveQueueLocked() {
        if (isResolving || activeListener == null) return
        val next = resolveQueue.removeFirstOrNull() ?: return
        val manager = nsdManager ?: return

        isResolving = true
        try {
            manager.resolveService(next, createResolveListener())
        } catch (_: IllegalArgumentException) {
            isResolving = false
            pumpResolveQueueLocked()
        } catch (_: SecurityException) {
            isResolving = false
            _discoveryError.value = "Wi-Fi discovery permission is blocked. Check app permissions and try again."
        }
    }

    private fun createResolveListener(): NsdManager.ResolveListener =
        object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {
                synchronized(stateLock) {
                    isResolving = false
                    pumpResolveQueueLocked()
                }
            }

            override fun onServiceResolved(serviceInfo: NsdServiceInfo?) {
                synchronized(stateLock) {
                    isResolving = false
                    if (serviceInfo != null && activeListener != null) {
                        recordResolvedServiceLocked(serviceInfo)
                    }
                    pumpResolveQueueLocked()
                }
            }
        }

    @Suppress("DEPRECATION")
    private fun recordResolvedServiceLocked(serviceInfo: NsdServiceInfo) {
        val host = serviceInfo.host?.hostAddress?.takeIf { it.isNotBlank() } ?: return
        val displayName = serviceInfo.serviceName?.trim().takeUnless { it.isNullOrEmpty() } ?: host
        val btId = serviceInfo.attributes
            ?.get("bt")
            ?.toString(Charsets.UTF_8)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val stableId = btId ?: "$displayName@$host"
        val port = serviceInfo.port.takeIf { it in 1..65535 } ?: AndroidTvProtocol.REMOTE_PORT

        val tv = DiscoveredTv(
            id = stableId,
            name = displayName,
            host = host,
            port = port,
        )
        serviceNameToId[displayName] = stableId
        discoveredById[stableId] = tv
        publishSortedLocked()
    }

    private fun publishSortedLocked() {
        _discoveredTvs.value = discoveredById.values.sortedWith(
            compareBy({ it.name.lowercase() }, { it.host }),
        )
    }

    private fun acquireMulticastLock() {
        try {
            val lock = multicastLock ?: wifiManager?.createMulticastLock(MULTICAST_LOCK_TAG)?.apply {
                setReferenceCounted(false)
                multicastLock = this
            }
            if (lock != null && !lock.isHeld) {
                lock.acquire()
            }
        } catch (_: SecurityException) {
            // Normal permission; ignore gracefully if platform restricts multicast lock.
        }
    }

    private fun releaseMulticastLock() {
        try {
            val lock = multicastLock
            if (lock != null && lock.isHeld) {
                lock.release()
            }
        } catch (_: RuntimeException) {
            // Guard against platform double-release edge cases.
        }
    }

    private fun mapNsdError(errorCode: Int, isStart: Boolean): String = when (errorCode) {
        NsdManager.FAILURE_ALREADY_ACTIVE ->
            "A TV scan is already running. Wait a moment and try again."
        NsdManager.FAILURE_MAX_LIMIT ->
            "Too many network discovery requests are active on this phone. Close other remote apps and retry."
        else -> if (isStart) {
            "Couldn't scan for TVs on your Wi-Fi network. Make sure you're on home Wi-Fi and try again."
        } else {
            "Stopped scanning for TVs due to a network error."
        }
    }

    private companion object {
        const val MULTICAST_LOCK_TAG = "PocketPilot:NsdTvDiscovery"
    }
}
