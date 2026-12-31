package com.example.xgglassapp

import android.app.Application

class BlindHelperApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Apply the saved light/dark/follow-phone theme before any activity is created.
        ThemeManager.apply(this)
    }
}
