package com.naldo.gamepad

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Logger.init(this)
    }
}
