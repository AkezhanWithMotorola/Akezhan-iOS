package com.lormusic.app

import android.app.Application
import android.content.Intent
import android.os.Process
import android.util.Log
import java.io.File
import kotlin.system.exitProcess

class LorMusicApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // WebKit loads pages in processes of its own. They have nothing to do with the player.
        if (android.os.Build.VERSION.SDK_INT >= 28 && com.lormusic.app.browser.WebKit.serves(getProcessName())) return
        Strength.watch(this)
        Toasts.watch(this)
        com.lormusic.app.voids.VoidLinux.start(this)
        com.lormusic.app.ui.theme.EmojiFont.load(this)

        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                Log.e("LorMusicCrash", "Uncaught exception", throwable)
                val crashText = Log.getStackTraceString(throwable)
                // Whoever chose the interface in Swift must be able to leave it, even if it does not open.
                if ("com.akezhan.screens." in crashText || "com.akezhan.ui." in crashText) runCatching { com.lormusic.app.data.PreferencesRepository(this).leaveIosSwifter() }
                try {
                    val file = File(getExternalFilesDir(null) ?: filesDir, "crash.txt")
                    file.writeText(crashText)
                } catch (_: Throwable) {
                }

                val intent = Intent(this, CrashActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    putExtra("crash_stacktrace", crashText)
                }
                startActivity(intent)
                Process.killProcess(Process.myPid())
                exitProcess(10)
            } catch (t: Throwable) {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }
}
