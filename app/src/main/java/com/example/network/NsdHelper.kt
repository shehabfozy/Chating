package com.example.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LanRoom(
    val name: String,
    val hostAddress: String,
    val port: Int
)

class NsdHelper(context: Context) {
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val serviceType = "_lanchat._tcp"
    private val tag = "NsdHelper"

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    private val _discoveredRooms = MutableStateFlow<List<LanRoom>>(emptyList())
    val discoveredRooms: StateFlow<List<LanRoom>> = _discoveredRooms.asStateFlow()

    private val activeDiscoveries = mutableSetOf<String>()

    fun registerService(nickname: String, port: Int) {
        unregisterService()
        registrationListener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(NsdServiceInfo: NsdServiceInfo) {
                Log.d(tag, "Service registered: ${NsdServiceInfo.serviceName}")
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.e(tag, "Registration failed: $errorCode")
            }

            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                Log.d(tag, "Service unregistered: ${serviceInfo.serviceName}")
            }

            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.e(tag, "Unregistration failed: $errorCode")
            }
        }

        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "LAN_Chat_${nickname.replace(" ", "_")}"
            setServiceType(serviceType)
            setPort(port)
        }

        try {
            nsdManager.registerService(
                serviceInfo,
                NsdManager.PROTOCOL_DNS_SD,
                registrationListener
            )
        } catch (e: Exception) {
            Log.e(tag, "Error registering NSD service", e)
        }
    }

    fun unregisterService() {
        registrationListener?.let {
            try {
                nsdManager.unregisterService(it)
            } catch (e: Exception) {
                Log.e(tag, "Error unregistering service", e)
            }
            registrationListener = null
        }
    }

    fun startDiscovery() {
        stopDiscovery()
        _discoveredRooms.value = emptyList()
        activeDiscoveries.clear()

        discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.e(tag, "Discovery start failed: $errorCode")
                nsdManager.stopServiceDiscovery(this)
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.e(tag, "Discovery stop failed: $errorCode")
                nsdManager.stopServiceDiscovery(this)
            }

            override fun onDiscoveryStarted(regType: String) {
                Log.d(tag, "Discovery started: $regType")
            }

            override fun onDiscoveryStopped(regType: String) {
                Log.d(tag, "Discovery stopped: $regType")
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                Log.d(tag, "Service found: ${serviceInfo.serviceName}")
                if (serviceInfo.serviceType == serviceType || serviceInfo.serviceType.contains("lanchat")) {
                    resolveService(serviceInfo)
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                Log.d(tag, "Service lost: ${serviceInfo.serviceName}")
                val cleanName = cleanServiceName(serviceInfo.serviceName)
                _discoveredRooms.value = _discoveredRooms.value.filter { it.name != cleanName }
            }
        }

        try {
            nsdManager.discoverServices(
                serviceType,
                NsdManager.PROTOCOL_DNS_SD,
                discoveryListener
            )
        } catch (e: Exception) {
            Log.e(tag, "Error starting service discovery", e)
        }
    }

    fun stopDiscovery() {
        discoveryListener?.let {
            try {
                nsdManager.stopServiceDiscovery(it)
            } catch (e: Exception) {
                Log.e(tag, "Error stopping service discovery", e)
            }
            discoveryListener = null
        }
    }

    private fun resolveService(serviceInfo: NsdServiceInfo) {
        val uniqueKey = serviceInfo.serviceName
        if (activeDiscoveries.contains(uniqueKey)) return
        activeDiscoveries.add(uniqueKey)

        try {
            nsdManager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    Log.e(tag, "Resolve failed for ${serviceInfo.serviceName}: $errorCode")
                    activeDiscoveries.remove(uniqueKey)
                }

                override fun onServiceResolved(resolvedServiceInfo: NsdServiceInfo) {
                    Log.d(tag, "Service resolved: ${resolvedServiceInfo.serviceName} at ${resolvedServiceInfo.host?.hostAddress}")
                    activeDiscoveries.remove(uniqueKey)
                    val hostAddress = resolvedServiceInfo.host?.hostAddress ?: return
                    val port = resolvedServiceInfo.port
                    val cleanName = cleanServiceName(resolvedServiceInfo.serviceName)

                    val newRoom = LanRoom(
                        name = cleanName,
                        hostAddress = hostAddress,
                        port = port
                    )

                    val currentList = _discoveredRooms.value
                    if (currentList.none { it.hostAddress == hostAddress && it.port == port }) {
                        _discoveredRooms.value = currentList + newRoom
                    }
                }
            })
        } catch (e: Exception) {
            Log.e(tag, "Resolve service error", e)
            activeDiscoveries.remove(uniqueKey)
        }
    }

    private fun cleanServiceName(rawName: String): String {
        return rawName.replace("LAN_Chat_", "").replace("_", " ")
    }
}
