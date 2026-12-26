package com.example.calllogbackup

import android.app.Application
import android.util.Log

/**
 * Records any uncaught crash to a file so the next launch of MainActivity can display it.
 * This makes launch crashes diagnosable without a USB/logcat connection.
 */
class App : Application() {

    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching {
                openFileOutput(CRASH_FILE, MODE_PRIVATE).use {
                    it.write(Log.getStackTraceString(e).toByteArray())
                }
            }
            previous?.uncaughtException(thread, e)
        }
    }

    companion object {
        const val CRASH_FILE = "last_crash.txt"
    }
}
