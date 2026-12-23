package com.lormusic.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.lormusic.app.data.PreferencesRepository
import com.lormusic.app.data.UpdateManager
import com.lormusic.app.data.UpdateState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Switches of the notices and of Lorraine's sounds. */
internal class NoticeSwitches private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("notices", Context.MODE_PRIVATE)
    var achievements by mutableStateOf(prefs.getBoolean("achievements", true)); private set
    var updates by mutableStateOf(prefs.getBoolean("updates", true)); private set
    var sounds by mutableStateOf(prefs.getBoolean("lorraine_sounds", true)); private set

    fun achievements(on: Boolean) { achievements = on; save("achievements", on) }
    fun updates(on: Boolean) { updates = on; save("updates", on) }
    fun sounds(on: Boolean) { sounds = on; save("lorraine_sounds", on) }
    private fun save(key: String, on: Boolean) = prefs.edit().putBoolean(key, on).apply()

    /** True once for every version, so that the daily check does not repeat itself. */
    fun firstTime(version: String): Boolean {
        if (prefs.getString("told_version", null) == version) return false
        prefs.edit().putString("told_version", version).apply()
        return true
    }

    companion object {
        @Volatile private var instance: NoticeSwitches? = null
        fun of(context: Context) = instance ?: synchronized(this) {
            instance ?: NoticeSwitches(context.applicationContext).also { instance = it }
        }
    }
}

/** Notifications in the shade. While the app is on the screen a banner takes their place. */
internal object AppNotices {
    private const val ACHIEVEMENTS = "achievements"
    private const val UPDATES = "updates"
    private const val OPEN_UPDATE = "open_update"
    private const val JOB = 7301
    private const val UPDATE_ID = 7302

    /** Set when the user came from the notification about an update. */
    var updateRequested by mutableStateOf(false)

    fun readIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(OPEN_UPDATE, false) != true) return
        intent.removeExtra(OPEN_UPDATE)
        updateRequested = true
    }

    fun achievement(context: Context, id: Int, title: String, name: String) =
        post(context, ACHIEVEMENTS, 7400 + id, title, name, false)

    fun update(context: Context, version: String) {
        val language = PreferencesRepository(context).getAppLanguage().contentLanguageCode
        post(context, UPDATES, UPDATE_ID, updateTitle(language), updateText(language, version), true)
    }

    fun updateTitle(language: String) = when (language) {
        "ru" -> "Доступно обновление"
        "uk" -> "Доступне оновлення"
        "de" -> "Update verfügbar"
        "pl" -> "Dostępna aktualizacja"
        else -> "Update available"
    }

    fun updateText(language: String, version: String) = "LorMusic $version · " + when (language) {
        "ru" -> "нажми, чтобы посмотреть"
        "uk" -> "натисни, щоб переглянути"
        "de" -> "zum Ansehen tippen"
        "pl" -> "dotknij, aby zobaczyć"
        else -> "tap to see what's new"
    }

    private fun channelName(channel: String, language: String) = if (channel == UPDATES) when (language) {
        "ru" -> "Обновления"; "uk" -> "Оновлення"; "de" -> "Updates"; "pl" -> "Aktualizacje"; else -> "Updates"
    } else when (language) {
        "ru" -> "Достижения"; "uk" -> "Досягнення"; "de" -> "Erfolge"; "pl" -> "Osiągnięcia"; else -> "Achievements"
    }

    private fun post(context: Context, channel: String, id: Int, title: String, text: String, update: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val language = PreferencesRepository(context).getAppLanguage().contentLanguageCode
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, channelName(channel, language), NotificationManager.IMPORTANCE_DEFAULT))
        val open = Intent(context, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(OPEN_UPDATE, update)
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_launcher_regular_mono)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // The permission can be taken back between the check and the call.
        }
    }

    /** Looks for a new version once a day, also while the app is closed. */
    fun schedule(context: Context, on: Boolean) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (!on) return scheduler.cancel(JOB)
        if (scheduler.getPendingJob(JOB) != null) return
        scheduler.schedule(JobInfo.Builder(JOB, ComponentName(context, UpdateCheckService::class.java))
            .setPeriodic(24L * 60 * 60 * 1000)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .build())
    }
}

class UpdateCheckService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartJob(params: JobParameters): Boolean {
        val switches = NoticeSwitches.of(this)
        if (!switches.updates) return false
        scope.launch {
            try {
                val found = UpdateManager(applicationContext).checkForUpdates() as? UpdateState.Available
                if (found != null && switches.firstTime(found.info.versionName)) AppNotices.update(applicationContext, found.info.versionName)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        scope.coroutineContext[kotlinx.coroutines.Job]?.children?.forEach { it.cancel() }
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
