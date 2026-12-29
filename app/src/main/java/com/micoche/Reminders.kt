package com.micoche

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

private const val CHANNEL = "avisos"
private const val CHECK_HOUR = 10

/** Revisión diaria, sobre las 10 de la mañana. */
fun scheduleReminders(context: Context) {
    val now = LocalDateTime.now()
    val today = now.toLocalDate().atTime(CHECK_HOUR, 0)
    val next = if (now < today) today else today.plusDays(1)
    val work = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
        .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES).build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork("avisos", ExistingPeriodicWorkPolicy.KEEP, work)
}

fun canNotify(context: Context) = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        notifyReminders(applicationContext)
        return Result.success()
    }
}

private suspend fun notifyReminders(context: Context) {
    val manager = NotificationManagerCompat.from(context)
    // Sin permiso no se da nada por avisado: se avisará cuando lo haya.
    if (!manager.areNotificationsEnabled()) return
    manager.createNotificationChannel(
        NotificationChannel(CHANNEL, "Vencimientos y mantenimiento", NotificationManager.IMPORTANCE_DEFAULT),
    )
    val prefs = context.getSharedPreferences("avisos", Context.MODE_PRIVATE)
    val done = prefs.getStringSet("done", null).orEmpty()
    val reminders = reminders(CarDatabase.get(context).dao().garage().first(), LocalDate.now())
    val open = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )
    reminders.filter { it.key !in done }.forEach {
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_event)
            .setContentTitle(it.title)
            .setContentText(it.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(it.text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            // La misma cosa en otra fase sustituye a su aviso anterior.
            manager.notify(it.key.split(':').take(2).joinToString(":"), 0, notification)
        } catch (_: SecurityException) { // permiso retirado justo ahora
            return
        }
    }
    prefs.edit { putStringSet("done", reminders.map { it.key }.toSet()) }
}
