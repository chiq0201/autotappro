package com.chiq.autoClick

import android.app.Application
import com.chiq.autoClick.core.ClickerCoordinator

class AppContext : Application() {
    companion object {
        @Volatile
        private var instance: AppContext? = null
        fun get(): AppContext? = instance
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        ClickerCoordinator.initialize(this)
    }
}
