package com.pocketpilot.core.cast

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.pocketpilot.core.data.model.CapabilityReport
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android implementation of [CastCapabilityChecker] using read-only [ConnectivityManager] checks.
 */
@Singleton
class AndroidCastCapabilityChecker @Inject constructor(
    @ApplicationContext private val context: Context,
) : CastCapabilityChecker {

    override fun checkCastReadiness(): CapabilityReport {
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
        val activeNetwork = connectivityManager?.activeNetwork
        val capabilities = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
        val hasWifiTransport = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val hasEthernetTransport = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true

        return evaluateCastCapability(
            hasConnectivityService = connectivityManager != null,
            hasActiveNetwork = activeNetwork != null,
            hasWifiTransport = hasWifiTransport,
            hasEthernetTransport = hasEthernetTransport,
        )
    }
}
