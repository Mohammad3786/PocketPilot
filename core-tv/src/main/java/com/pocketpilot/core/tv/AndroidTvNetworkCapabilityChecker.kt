package com.pocketpilot.core.tv

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import com.pocketpilot.core.data.model.CapabilityReport
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android implementation of [TvNetworkCapabilityChecker].
 */
@Singleton
class AndroidTvNetworkCapabilityChecker @Inject constructor(
    @ApplicationContext private val context: Context,
) : TvNetworkCapabilityChecker {

    override fun checkWifiAndNsd(): CapabilityReport {
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
        val nsdManager = context.getSystemService(NsdManager::class.java)
        val activeNetwork = connectivityManager?.activeNetwork
        val capabilities = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
        val hasWifiTransport = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

        return evaluateTvNetworkCapability(
            hasConnectivityService = connectivityManager != null,
            hasNsdService = nsdManager != null,
            hasActiveNetwork = activeNetwork != null,
            hasWifiTransport = hasWifiTransport,
        )
    }
}
