package com.ateliertime.android

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.ateliertime.domain.TimerNotificationFormatter
import com.ateliertime.domain.TimerNotificationStatus
import com.ateliertime.domain.TimerStatus
import com.ateliertime.domain.TimerView
import com.ateliertime.domain.SessionRules
import com.ateliertime.domain.ActiveTimerNotificationSlots

/**
 * D-107 — quiet, permission-aware ongoing Class status notification.
 *
 * The existing Compose Timer remains the sole clock/cue owner. This observer
 * only mirrors snapshots. D-108's small notification-only foreground service
 * handles Recents task removal; it never controls the timer or audio.
 *
 * If the user declined POST_NOTIFICATIONS, the timer works as before.
 */
class ActiveClassStatusNotification(context: Context) {
    private val appContext = context.applicationContext
    private val notifications =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private var lastSnapshot: TimerNotificationStatus? = null
    private var lastPostedSecond: Long? = null
    private var posted = false
    private var serviceStarted = false
    private val handler = Handler(Looper.getMainLooper())
    private var retainedUntilMs = 0L
    private val releaseAudioHold = Runnable { clear(force = true) }

    /** Android 15+ audio focus may require the existing foreground slot until
     * the final cue finishes. A bounded hold never restarts a stopped timer. */
    fun retainForCompletionCue(seconds: Int) {
        if (!serviceStarted) return
        handler.removeCallbacks(releaseAudioHold)
        val hold = seconds.coerceIn(5, 60) * 1000L + 3000L
        retainedUntilMs = SystemClock.elapsedRealtime() + hold
        handler.postDelayed(releaseAudioHold, hold)
    }
    private fun cancelAudioHold() {
        handler.removeCallbacks(releaseAudioHold)
        retainedUntilMs = 0L
    }

    init {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Active class status",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Live session and class time remaining while Atelier Time runs"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        notifications.createNotificationChannel(channel)
    }

    fun update(className: String, view: TimerView, classRemainingSeconds: Int, nowEpochMs: Long, rules: SessionRules? = null) {
        if (ClassNotificationTaskService.isTaskClosed()) {
            clear()
            return
        }
        if (view.status != TimerStatus.RUNNING &&
            view.status != TimerStatus.PAUSED &&
            view.status != TimerStatus.STOPPED) {
            clear()
            return
        }
        // POST_NOTIFICATIONS gates only notification drawer visibility, not
        // a user-started foreground service (required for background audio focus).
        cancelAudioHold()
        val canPost = (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            appContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED) && notifications.areNotificationsEnabled()

        val snapshot = TimerNotificationFormatter.forActiveClass(
            className, view, classRemainingSeconds, rules,
        )
        val nowSecond = nowEpochMs / 1000L
        // Start task-lifecycle monitoring only after the user begins a Class.
        // Android's onTaskRemoved removes this notification after Recents swipe.
        if (!serviceStarted) {
            serviceStarted = ClassNotificationTaskService.start(appContext, snapshot)
        }
        // The underlying clock updates every 200ms, but avoid posting five
        // identical notification updates per second; its chronometer handles ticks.
        if (!canPost) return
        if (posted && nowSecond == lastPostedSecond &&
            snapshot.title == lastSnapshot?.title &&
            snapshot.summary == lastSnapshot?.summary) return

        try {
            val openApp = PendingIntent.getActivity(
                appContext,
                107,
                Intent(appContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notification = Notification.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_atelier_class_status)
                .setContentTitle(snapshot.title)
                .setContentText(snapshot.summary)
                .setStyle(Notification.BigTextStyle().bigText(snapshot.detail))
                .setContentIntent(openApp)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_STATUS)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setShowWhen(false)
                // If the process is lost unexpectedly, expire the notification
                // near the original Class deadline instead of leaving it stale.
                .setTimeoutAfter(classRemainingSeconds.coerceAtLeast(1).toLong() *
                    1_000L + 2_000L)

            if (snapshot.countdownMillis != null) {
                notification.setWhen(nowEpochMs + snapshot.countdownMillis)
                    .setShowWhen(true)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)
            }

            notifications.notify(NOTIFICATION_ID, notification.build())
            posted = true
            lastSnapshot = snapshot
            lastPostedSecond = nowSecond
        } catch (_: RuntimeException) {
            // Optional status UI must never crash a running Class, including
            // when Android settings, notification icons or permissions change.
            // Keep previous posted-state so Exit still cancels an older item.
        }
    }

    fun clear(force: Boolean = false) {
        if (!force && !ClassNotificationTaskService.isTaskClosed() &&
            SystemClock.elapsedRealtime() < retainedUntilMs) return
        cancelAudioHold()
        if (posted || serviceStarted) {
            // End the Class slot only. The Free foreground notification, if active,
            // must remain visible. Cancel
            // unconditionally: a stale item can survive while this instance
            // has lost its in-memory posted flag.
            ClassNotificationTaskService.dismissClass(appContext)
        }
        posted = false
        serviceStarted = false
        lastSnapshot = null
        lastPostedSecond = null
    }

    companion object {
        internal const val CHANNEL_ID = "atelier_active_class_v1"
        internal const val NOTIFICATION_ID = ActiveTimerNotificationSlots.CLASS_ID
    }
}
