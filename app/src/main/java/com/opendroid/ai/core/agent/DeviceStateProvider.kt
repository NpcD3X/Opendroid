package com.opendroid.ai.core.agent

import android.bluetooth.BluetoothManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads REAL device sensor state for WiFi, connectivity, battery,
 * and Bluetooth. No location is read. Used by WorkingMemory and LLM system prompt.
 *
 * Uses modern NetworkCapabilities API (not deprecated activeNetworkInfo).
 * Includes network change listener for real-time state updates.
 */
@Singleton
class DeviceStateProvider @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val TAG = "DeviceStateProvider"
    }

    // Callback reference for cleanup
    private var registeredNetworkCallback: ConnectivityManager.NetworkCallback? = null

    // Listener for state changes — set by WorkingMemory to receive updates
    var onStateChanged: (() -> Unit)? = null

    // ── WiFi ────────────────────────────────────────────

    fun getWifiState(): String {
        return try {
            val wifiManager = context.applicationContext
                .getSystemService(Context.WIFI_SERVICE) as WifiManager

            when {
                // Check if WiFi is enabled first
                !wifiManager.isWifiEnabled -> "Inactive"

                // WiFi enabled — check if actually connected
                else -> {
                    val connectivityManager = context
                        .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        val network = connectivityManager.activeNetwork
                        val capabilities = connectivityManager.getNetworkCapabilities(network)

                        if (capabilities?.hasTransport(
                                NetworkCapabilities.TRANSPORT_WIFI
                            ) == true
                        ) {
                            "Active"      // WiFi on AND connected
                        } else {
                            "Enabled"     // WiFi on but not connected
                        }
                    } else {
                        // Older Android
                        @Suppress("DEPRECATION")
                        val networkInfo = connectivityManager
                            .getNetworkInfo(ConnectivityManager.TYPE_WIFI)
                        if (networkInfo?.isConnected == true) "Active" else "Enabled"
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "WiFi state read failed: ${e.message}")
            "Unknown"
        }
    }

    val isWifiConnected: Boolean
        get() = getWifiState() == "Active"

    // ── Connectivity (Internet) ─────────────────────────

    fun getConnectivityState(): String {
        return try {
            val connectivityManager = context
                .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val network = connectivityManager.activeNetwork
                    ?: return "None"   // no active network at all

                val capabilities = connectivityManager
                    .getNetworkCapabilities(network)
                    ?: return "None"

                when {
                    // Has actual internet access
                    capabilities.hasCapability(
                        NetworkCapabilities.NET_CAPABILITY_INTERNET
                    ) &&
                    capabilities.hasCapability(
                        NetworkCapabilities.NET_CAPABILITY_VALIDATED
                    ) -> {
                        // Determine connection type
                        when {
                            capabilities.hasTransport(
                                NetworkCapabilities.TRANSPORT_WIFI
                            ) -> "WiFi"

                            capabilities.hasTransport(
                                NetworkCapabilities.TRANSPORT_CELLULAR
                            ) -> "Mobile Data"

                            capabilities.hasTransport(
                                NetworkCapabilities.TRANSPORT_ETHERNET
                            ) -> "Ethernet"

                            else -> "Connected"
                        }
                    }

                    // Network exists but no validated internet
                    capabilities.hasCapability(
                        NetworkCapabilities.NET_CAPABILITY_INTERNET
                    ) -> "Limited"

                    else -> "None"
                }
            } else {
                // API < 23 fallback
                @Suppress("DEPRECATION")
                val activeNetwork = connectivityManager.activeNetworkInfo
                when {
                    activeNetwork == null -> "None"
                    !activeNetwork.isConnected -> "None"
                    activeNetwork.type == ConnectivityManager.TYPE_WIFI -> "WiFi"
                    activeNetwork.type == ConnectivityManager.TYPE_MOBILE -> "Mobile Data"
                    else -> "Connected"
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Connectivity read failed: ${e.message}")
            "Unknown"
        }
    }

    fun isInternetAvailable(): Boolean {
        val connectivity = getConnectivityState()
        return connectivity != "None" &&
               connectivity != "Unknown" &&
               connectivity != "Limited"
    }

    val hasInternet: Boolean
        get() = isInternetAvailable()

    // ── Battery ─────────────────────────────────────────

    fun getBatteryLevel(): Int {
        return try {
            val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        } catch (e: Exception) {
            Log.e(TAG, "Battery read failed: ${e.message}")
            -1
        }
    }

    fun isCharging(): Boolean {
        return try {
            val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            batteryManager?.isCharging ?: false
        } catch (e: Exception) {
            false
        }
    }

    // ── Bluetooth ───────────────────────────────────────

    fun getBluetoothState(): String {
        return try {
            val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = btManager?.adapter
            when {
                adapter == null -> "Not available"
                !adapter.isEnabled -> "Off"
                else -> "On"
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Bluetooth permission denied: ${e.message}")
            "Permission denied"
        } catch (e: Exception) {
            Log.e(TAG, "Bluetooth read failed: ${e.message}")
            "Unknown"
        }
    }

    // Keep old method name for backward compatibility
    fun getConnectivity(): String = getConnectivityState()

    // ── Network Change Listener ─────────────────────────

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {

        override fun onAvailable(network: Network) {
            Log.d(TAG, "Network became available")
            onStateChanged?.invoke()
        }

        override fun onLost(network: Network) {
            Log.d(TAG, "Network lost")
            onStateChanged?.invoke()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities
        ) {
            Log.d(TAG, "Network capabilities changed")
            onStateChanged?.invoke()
        }
    }

    fun registerListeners() {
        try {
            val connectivityManager = context
                .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()

            connectivityManager.registerNetworkCallback(request, networkCallback)
            registeredNetworkCallback = networkCallback
            Log.d(TAG, "Network callback registered")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register network callback: ${e.message}")
        }
    }

    fun unregisterListeners() {
        try {
            val connectivityManager = context
                .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            registeredNetworkCallback?.let {
                connectivityManager.unregisterNetworkCallback(it)
                registeredNetworkCallback = null
                Log.d(TAG, "Network callback unregistered")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to unregister network callback: ${e.message}")
        }
    }

    // ── Full State String ───────────────────────────────

    /**
     * Build a complete device state string for LLM context.
     * Called each time the agent processes a request — always fresh.
     */
    fun getFullStateString(): String {
        val battery = getBatteryLevel()
        val batteryStr = if (battery >= 0) "$battery%" else "Unknown"
        val charging = if (isCharging()) " (charging)" else ""
        val wifi = getWifiState()
        val connectivity = getConnectivityState()
        val internetAvailable = isInternetAvailable()
        val bluetooth = getBluetoothState()
        val timezone = TimeZone.getDefault().id

        // Current date/time — essential for LLM temporal awareness
        val dateFormat = java.text.SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault())
        val timeFormat = java.text.SimpleDateFormat("h:mm a", Locale.getDefault())
        val now = java.util.Date()
        val currentDate = dateFormat.format(now)
        val currentTime = timeFormat.format(now)

        val internetStr = if (internetAvailable) connectivity else "NOT AVAILABLE"

        return buildString {
            append("Date: $currentDate, ")
            append("Time: $currentTime, ")
            append("Timezone: $timezone, ")
            append("Battery: $batteryStr$charging, ")
            append("WiFi: $wifi, ")
            append("Internet: $internetStr, ")
            append("Bluetooth: $bluetooth")
        }
    }
}
