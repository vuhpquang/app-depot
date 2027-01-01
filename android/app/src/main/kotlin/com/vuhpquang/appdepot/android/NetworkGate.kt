package com.vuhpquang.appdepot.android

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first

/**
 * Suspends until App Depot can use the network: there is a connection, and Android doesn't keep it from us. Android 15
 * and later do that a few seconds after the app has left the screen, unless a job of ours runs ([InstallJobService]).
 */
suspend fun awaitNetwork(context: Context) {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            // Always follows onAvailable, and comes again with every change.
            override fun onBlockedStatusChanged(network: Network, blocked: Boolean) { trySend(!blocked) }
        }
        cm.registerDefaultNetworkCallback(callback)
        awaitClose { cm.unregisterNetworkCallback(callback) }
    }.first { it }
}
