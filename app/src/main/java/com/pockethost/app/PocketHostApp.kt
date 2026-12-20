package com.pockethost.app

import android.app.Application
import com.pockethost.app.data.AppPreferences
import com.pockethost.app.data.HostRepository
import com.pockethost.app.tunnel.CloudflaredManager

class PocketHostApp : Application() {

    lateinit var preferences: AppPreferences
        private set

    lateinit var repository: HostRepository
        private set

    override fun onCreate() {
        super.onCreate()
        preferences = AppPreferences(this)
        repository = HostRepository()
        repository.updateState {
            it.copy(cloudflaredBinaryReady = CloudflaredManager.isBinaryAvailable(this))
        }
    }
}
