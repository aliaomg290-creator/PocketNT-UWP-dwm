package com.example.pocketnt

import android.app.Application
import com.example.pocketnt.data.ReportBuilder

class PocketNtApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ReportBuilder.installCrashHandler(this)
    }
}
