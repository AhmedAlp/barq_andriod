package com.ahmedalp.barq.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Watches the network and the charger, for "Wi-Fi only" and "only while charging". */
class Conditions(private val context: Context) {
    data class State(val online: Boolean = true, val unmetered: Boolean = true, val charging: Boolean = true)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private val cm = context.getSystemService(ConnectivityManager::class.java)

    init {
        refreshNetwork()
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = refreshNetwork()
            override fun onLost(network: Network) = refreshNetwork()
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = refreshNetwork()
        })
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        val sticky = ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = refreshBattery(i)
        }, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        refreshBattery(sticky)
    }

    private fun refreshNetwork() {
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val unmetered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true ||
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        _state.value = _state.value.copy(online = online, unmetered = unmetered)
    }

    private fun refreshBattery(i: Intent?) {
        val bm = context.getSystemService(BatteryManager::class.java)
        val plugged = i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)?.let { it > 0 }
        val charging = when (i?.action) {
            Intent.ACTION_POWER_CONNECTED -> true
            Intent.ACTION_POWER_DISCONNECTED -> false
            else -> plugged ?: bm.isCharging
        }
        _state.value = _state.value.copy(charging = charging)
    }
}
