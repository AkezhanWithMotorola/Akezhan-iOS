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
    var keys by mutableStateOf(prefs.getBoolean("keyboard_sounds", true)); private set
    var haptics by mutableStateOf(prefs.getBoolean("haptics", true)); private set
    var parallax by mutableStateOf(prefs.getBoolean("parallax", true)); private set
    /** The version which the user asked to download at night. */
    var tonight by mutableStateOf(prefs.getString("tonight", null)); private set

    fun achievements(on: Boolean) { achievements = on; save("achievements", on) }
    fun updates(on: Boolean) { updates = on; save("updates", on) }
    fun sounds(on: Boolean) { sounds = on; save("lorraine_sounds", on) }
    fun keys(on: Boolean) { keys = on; save("keyboard_sounds", on) }
    fun haptics(on: Boolean) { haptics = on; save("haptics", on) }
    fun parallax(on: Boolean) { parallax = on; save("parallax", on) }
    fun tonight(version: String?) { tonight = version; prefs.edit().putString("tonight", version).apply() }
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
    internal const val NIGHT_JOB = 7303
    private const val NIGHT = 3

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
        "kk" -> "Жаңарту бар"
        "uk" -> "Доступне оновлення"
        "de" -> "Update verfügbar"
        "pl" -> "Dostępna aktualizacja"
        else -> "Update available"
    }

    fun updateText(language: String, version: String) = "LorMusic $version · " + when (language) {
        "ru" -> "нажми, чтобы посмотреть"
        "kk" -> "көру үшін бас"
        "uk" -> "натисни, щоб переглянути"
        "de" -> "zum Ansehen tippen"
        "pl" -> "dotknij, aby zobaczyć"
        else -> "tap to see what's new"
    }

    private fun channelName(channel: String, language: String) = if (channel == UPDATES) when (language) {
        "ru" -> "Обновления"; "kk" -> "Жаңартулар"; "uk" -> "Оновлення"; "de" -> "Updates"; "pl" -> "Aktualizacje"; else -> "Updates"
    } else when (language) {
        "ru" -> "Достижения"; "kk" -> "Жетістіктер"; "uk" -> "Досягнення"; "de" -> "Erfolge"; "pl" -> "Osiągnięcia"; else -> "Achievements"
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

    /** The update has been downloaded at night and waits for the user, because Android asks before it installs. */
    fun ready(context: Context, version: String) {
        val language = PreferencesRepository(context).getAppLanguage().contentLanguageCode
        val title = when (language) {
            "ru" -> "Обновление готово"; "kk" -> "Жаңарту дайын"; "uk" -> "Оновлення готове"; "de" -> "Update bereit"; "pl" -> "Aktualizacja gotowa"; else -> "The update is ready"
        }
        post(context, UPDATES, UPDATE_ID, title, updateText(language, version), true)
    }

    /** Milliseconds until the next three o'clock in the morning. */
    internal fun untilNight(now: java.time.ZonedDateTime): Long {
        val three = now.withHour(NIGHT).truncatedTo(java.time.temporal.ChronoUnit.HOURS)
        return java.time.Duration.between(now, if (three.isAfter(now)) three else three.plusDays(1)).toMillis()
    }

    /** Downloads [version] at night, or forgets about it when null. */
    fun tonight(context: Context, version: String?) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        NoticeSwitches.of(context).tonight(version)
        if (version == null) return scheduler.cancel(NIGHT_JOB)
        val wait = untilNight(java.time.ZonedDateTime.now())
        scheduler.schedule(JobInfo.Builder(NIGHT_JOB, ComponentName(context, UpdateCheckService::class.java))
            .setMinimumLatency(wait)
            // By the morning it runs even without Wi-Fi.
            .setOverrideDeadline(wait + 4L * 60 * 60 * 1000)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
            .setPersisted(false)
            .build())
    }

    /** Looks for a new version once a day, also while the app is closed. */
    fun schedule(context: Context, on: Boolean) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        // A restart of the phone forgets the download planned for the night.
        NoticeSwitches.of(context).tonight?.let { if (scheduler.getPendingJob(NIGHT_JOB) == null) tonight(context, it) }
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
        if (params.jobId == AppNotices.NIGHT_JOB) return night(params, switches)
        if (!switches.updates) return false
        scope.launch {
            try {
                val found = UpdateManager(applicationContext).checkForUpdates(includeBeta = PreferencesRepository(applicationContext).getEnableBetaUpdates()) as? UpdateState.Available
                if (found != null && switches.firstTime(found.info.versionName)) AppNotices.update(applicationContext, found.info.versionName)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    private fun night(params: JobParameters, switches: NoticeSwitches): Boolean {
        if (switches.tonight == null) return false
        scope.launch {
            var again = true
            try {
                val manager = UpdateManager(applicationContext)
                val found = manager.checkForUpdates(includeBeta = PreferencesRepository(applicationContext).getEnableBetaUpdates())
                if (found is UpdateState.Available && (manager.downloaded(found.info) ?: manager.downloadUpdate(found.info) { _, _, _ -> }) != null) {
                    again = false
                    switches.tonight(null)
                    AppNotices.ready(applicationContext, found.info.versionName)
                } else if (found is UpdateState.UpToDate) { again = false; switches.tonight(null) }
            } finally {
                jobFinished(params, again)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        scope.coroutineContext[kotlinx.coroutines.Job]?.children?.forEach { it.cancel() }
        // An interrupted download goes on when there is a network again.
        return params.jobId == AppNotices.NIGHT_JOB
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
