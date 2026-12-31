package com.pocketpilot.core.data.repository

import com.pocketpilot.core.data.model.SavedDevice
import kotlinx.coroutines.flow.Flow

interface DeviceRepository {
    val savedDevices: Flow<List<SavedDevice>>
    suspend fun save(device: SavedDevice)
    suspend fun rename(id: String, newName: String)
    suspend fun remove(id: String)
}
