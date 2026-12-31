package com.pocketpilot.core.hid

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.pocketpilot.core.data.model.CapabilityReport
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android implementation of [HidCapabilityChecker].
 * Performs explicit runtime permission checks on API 31+ and catches [SecurityException]
 * before delegating classification to [evaluateHidCapability].
 */
@Singleton
class AndroidHidCapabilityChecker @Inject constructor(
    @ApplicationContext private val context: Context,
) : HidCapabilityChecker {

    override fun checkBluetoothAndHid(): CapabilityReport {
        val apiLevel = Build.VERSION.SDK_INT
        val hasBluetoothHardware = context.packageManager.hasSystemFeature(
            PackageManager.FEATURE_BLUETOOTH,
        )
        if (!hasBluetoothHardware) {
            return evaluateHidCapability(
                apiLevel = apiLevel,
                hasBluetoothHardware = false,
                hasBluetoothConnectPermission = false,
                hasAdapter = false,
                isBluetoothEnabled = null,
            )
        }

        val hasBluetoothConnectPermission = if (apiLevel >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        if (apiLevel >= Build.VERSION_CODES.S && !hasBluetoothConnectPermission) {
            return evaluateHidCapability(
                apiLevel = apiLevel,
                hasBluetoothHardware = true,
                hasBluetoothConnectPermission = false,
                hasAdapter = false,
                isBluetoothEnabled = null,
            )
        }

        return readAdapterStateSafely(apiLevel, hasBluetoothConnectPermission)
    }

    @SuppressLint("MissingPermission")
    private fun readAdapterStateSafely(
        apiLevel: Int,
        hasBluetoothConnectPermission: Boolean,
    ): CapabilityReport {
        return try {
            val bluetoothManager = context.getSystemService(BluetoothManager::class.java)
            val adapter = bluetoothManager?.adapter
            if (adapter == null) {
                evaluateHidCapability(
                    apiLevel = apiLevel,
                    hasBluetoothHardware = true,
                    hasBluetoothConnectPermission = hasBluetoothConnectPermission,
                    hasAdapter = false,
                    isBluetoothEnabled = null,
                )
            } else {
                val isEnabled = when (adapter.state) {
                    BluetoothAdapter.STATE_ON -> true
                    BluetoothAdapter.STATE_OFF -> false
                    else -> null
                }
                evaluateHidCapability(
                    apiLevel = apiLevel,
                    hasBluetoothHardware = true,
                    hasBluetoothConnectPermission = hasBluetoothConnectPermission,
                    hasAdapter = true,
                    isBluetoothEnabled = isEnabled,
                )
            }
        } catch (_: SecurityException) {
            evaluateHidCapability(
                apiLevel = apiLevel,
                hasBluetoothHardware = true,
                hasBluetoothConnectPermission = hasBluetoothConnectPermission,
                hasAdapter = false,
                isBluetoothEnabled = null,
                securityExceptionThrown = true,
            )
        }
    }
}
