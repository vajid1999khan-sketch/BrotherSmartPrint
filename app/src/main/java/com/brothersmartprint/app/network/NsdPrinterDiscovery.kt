package com.brothersmartprint.app.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.brothersmartprint.app.model.DiscoveredPrinter
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Discovers local Wi-Fi IPP / IPPS printers via Android NsdManager (mDNS / Bonjour).
 * Uses a WifiManager.MulticastLock so Android Wi-Fi chipsets deliver mDNS replies reliably.
 */
class NsdPrinterDiscovery(private val context: Context) {

    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    fun discoverPrinters(): Flow<List<DiscoveredPrinter>> = callbackFlow {
        val multicastLock = wifiManager?.createMulticastLock("BrotherSmartPrintMdns")?.apply {
            setReferenceCounted(false)
            try {
                acquire()
            } catch (_: SecurityException) {
                // Continue gracefully if multicast lock cannot be acquired
            }
        }

        val foundMap = LinkedHashMap<String, DiscoveredPrinter>()
        val pendingResolveQueue = ConcurrentLinkedQueue<NsdServiceInfo>()
        val resolving = AtomicBoolean(false)
        val callbackExecutor = Executors.newSingleThreadExecutor()
        val registeredServiceCallbacks = mutableListOf<Any>()

        fun emitSnapshot() {
            val sorted = synchronized(foundMap) {
                foundMap.values.sortedWith(
                    compareByDescending<DiscoveredPrinter> { it.isBrotherMatch }
                        .thenBy { it.name.lowercase() }
                )
            }
            trySend(sorted)
        }

        fun recordResolved(info: NsdServiceInfo, fallbackServiceType: String) {
            @Suppress("DEPRECATION")
            val hostAddress = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                info.hostAddresses.firstOrNull { !it.isLoopbackAddress && it.hostAddress?.contains(':') == false }
                    ?.hostAddress
                    ?: info.hostAddresses.firstOrNull()?.hostAddress
            } else {
                info.host?.hostAddress
            } ?: return

            val port = if (info.port > 0) info.port else 631
            val rpBytes = info.attributes["rp"]
            val rpRaw = rpBytes?.let { String(it, StandardCharsets.UTF_8).trim() }.orEmpty()
            val resourcePath = when {
                rpRaw.isEmpty() -> "/ipp/print"
                rpRaw.startsWith("/") -> rpRaw
                else -> "/$rpRaw"
            }

            val tyBytes = info.attributes["ty"]
            val tyString = tyBytes?.let { String(it, StandardCharsets.UTF_8) }.orEmpty()
            val combinedText = "${info.serviceName} $tyString"
            val isBrother = combinedText.contains("brother", ignoreCase = true) ||
                combinedText.contains("dcp-t535", ignoreCase = true) ||
                combinedText.contains("dcp-t", ignoreCase = true)

            val printer = DiscoveredPrinter(
                name = info.serviceName.ifBlank { tyString.ifBlank { hostAddress } },
                host = hostAddress,
                port = port,
                resourcePath = resourcePath,
                serviceType = info.serviceType ?: fallbackServiceType,
                isBrotherMatch = isBrother
            )

            synchronized(foundMap) {
                foundMap["$hostAddress:$port"] = printer
            }
            emitSnapshot()
        }

        fun processNextResolveLegacy() {
            if (!resolving.compareAndSet(false, true)) return
            val next = pendingResolveQueue.poll()
            if (next == null) {
                resolving.set(false)
                return
            }
            @Suppress("DEPRECATION")
            nsdManager.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    resolving.set(false)
                    processNextResolveLegacy()
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    recordResolved(serviceInfo, serviceInfo.serviceType ?: "_ipp._tcp.")
                    resolving.set(false)
                    processNextResolveLegacy()
                }
            })
        }

        fun enqueueResolve(service: NsdServiceInfo) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val cb = object : NsdManager.ServiceInfoCallback {
                    override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {}
                    override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                        recordResolved(serviceInfo, service.serviceType ?: "_ipp._tcp.")
                    }
                    override fun onServiceLost() {}
                    override fun onServiceInfoCallbackUnregistered() {}
                }
                registeredServiceCallbacks.add(cb)
                try {
                    nsdManager.registerServiceInfoCallback(service, callbackExecutor, cb)
                } catch (_: Exception) {
                }
            } else {
                pendingResolveQueue.add(service)
                processNextResolveLegacy()
            }
        }

        val serviceTypes = listOf("_ipp._tcp.", "_ipps._tcp.")
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()

        for (type in serviceTypes) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onDiscoveryStarted(serviceType: String) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    enqueueResolve(serviceInfo)
                }
                override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
            }
            listeners.add(listener)
            try {
                nsdManager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
            } catch (_: Exception) {
            }
        }

        awaitClose {
            listeners.forEach { listener ->
                try {
                    nsdManager.stopServiceDiscovery(listener)
                } catch (_: Exception) {
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                registeredServiceCallbacks.forEach { cb ->
                    try {
                        nsdManager.unregisterServiceInfoCallback(cb as NsdManager.ServiceInfoCallback)
                    } catch (_: Exception) {
                    }
                }
            }
            callbackExecutor.shutdownNow()
            try {
                if (multicastLock?.isHeld == true) multicastLock.release()
            } catch (_: Exception) {
            }
        }
    }
}
