package com.ateliertime.android

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.ateliertime.domain.TimerNotificationStatus
import com.ateliertime.domain.TimerWakePolicy

/**
 * D166: one user-started foreground service protects the existing in-process
 * Class/Free clocks. The Compose loop remains the only clock and cue owner.
 * Partial CPU lock never wakes the display; 15s lease renewed by live ticks.
 * A finite finishing-cue window prevents dropping focus/CPU before playback.
 * No auto-restart, exact alarms, battery exemption or process-death claim.
 */
class ClassNotificationTaskService : Service() {
    private var classActive = false
    private var freeActive = false
    private var classTailUntil = 0L
    private var freeTailUntil = 0L
    private var foregroundId: Int? = null
    private var foregroundFinishing = false
    private var classTitle = "Atelier Time · Running"
    private var classDetail = "Class in progress"
    private var freeTitle = "Atelier Time · Free Timer"
    private var freeDetail = "Free Timer running"
    private val handler = Handler(Looper.getMainLooper())
    private var wake: PowerManager.WakeLock? = null
    private var lastRenewal = 0L
    private val expireTails = Runnable { reconcile() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        serviceRequested = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (taskClosed) {
            stopSelf()
            return START_NOT_STICKY
        }
        val now = SystemClock.elapsedRealtime()
        val tail = intent?.getLongExtra(EXTRA_TAIL, 0L) ?: 0L
        when (intent?.action) {
            ACTION_CLASS_START -> {
                classActive = true
                classTailUntil = 0L
                classTitle = intent.getStringExtra(EXTRA_TITLE) ?: classTitle
                classDetail = intent.getStringExtra(EXTRA_DETAIL) ?: classDetail
            }
            ACTION_FREE_START -> {
                freeActive = true
                freeTailUntil = 0L
                freeTitle = intent.getStringExtra(EXTRA_TITLE) ?: freeTitle
                freeDetail = intent.getStringExtra(EXTRA_DETAIL) ?: freeDetail
            }
            ACTION_CLASS_END -> {
                classActive = false
                classTailUntil = TimerWakePolicy.tailDeadline(now, tail)
            }
            ACTION_FREE_END -> {
                freeActive = false
                freeTailUntil = TimerWakePolicy.tailDeadline(now, tail)
            }
            else -> return START_NOT_STICKY
        }
        reconcile()
        return START_NOT_STICKY
    }

    private fun reconcile() {
        val now = SystemClock.elapsedRealtime()
        handler.removeCallbacks(expireTails)
        val targetId = TimerWakePolicy.foregroundId(
            classActive, freeActive, classTailUntil, freeTailUntil, now)
        if (taskClosed || targetId == null) {
            releaseWake()
            removeAllNotifications()
            stopSelf()
            return
        }
        val notifications = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val isClass = targetId == ActiveClassStatusNotification.NOTIFICATION_ID
        val finishing = if (isClass) !classActive else !freeActive
        if (foregroundId != targetId || foregroundFinishing != finishing) {
            val channel = if (isClass) ActiveClassStatusNotification.CHANNEL_ID
                else ActiveFreeStatusNotification.CHANNEL_ID
            val openApp = PendingIntent.getActivity(
                this, 108, Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notification = Notification.Builder(this, channel)
                .setSmallIcon(R.drawable.ic_atelier_class_status)
                .setContentTitle(if (finishing) "Atelier Time · Finishing sound"
                    else if (isClass) classTitle else freeTitle)
                .setContentText(if (finishing) "Timer completion cue"
                    else if (isClass) classDetail else freeDetail)
                .setContentIntent(openApp).setOnlyAlertOnce(true).setOngoing(true)
                .setCategory(Notification.CATEGORY_STATUS)
                .setVisibility(Notification.VISIBILITY_PRIVATE).build()
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
                    startForeground(targetId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                else startForeground(targetId, notification)
                foregroundId = targetId
                foregroundFinishing = finishing
            } catch (failure: RuntimeException) {
                Log.w(TAG, "Foreground start failed", failure)
                releaseWake()
                stopSelf()
                return
            }
        }
        if (!classActive && targetId != ActiveClassStatusNotification.NOTIFICATION_ID)
            notifications.cancel(ActiveClassStatusNotification.NOTIFICATION_ID)
        if (!freeActive && targetId != ActiveFreeStatusNotification.NOTIFICATION_ID)
            notifications.cancel(ActiveFreeStatusNotification.NOTIFICATION_ID)
        refreshWake()
        // Handler only expires finite tails; it does NOT drive countdowns.
        listOf(classTailUntil, freeTailUntil).filter { it > now }.minOrNull()?.let {
            handler.postDelayed(expireTails, (it - now).coerceAtLeast(1L))
        }
    }

    private fun refreshWake() {
        val now = SystemClock.elapsedRealtime()
        if (taskClosed || foregroundId == null || !TimerWakePolicy.wantsWake(
                classActive, freeActive, classTailUntil, freeTailUntil, now)) {
            releaseWake()
            return
        }
        try {
            val lock = wake ?: (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AtelierTime:ActiveTimers")
                .apply { setReferenceCounted(false) }.also { wake = it }
            if (TimerWakePolicy.renew(lock.isHeld, lastRenewal, now)) {
                lock.acquire(TimerWakePolicy.LEASE_MS)
                lastRenewal = now
            }
        } catch (failure: RuntimeException) {
            Log.w(TAG, "CPU wake protection unavailable", failure)
        }
    }

    private fun releaseWake() {
        runCatching { wake?.let { if (it.isHeld) it.release() } }
        wake = null
        lastRenewal = 0L
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        taskClosed = true
        releaseWake()
        removeAllNotifications()
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(expireTails)
        releaseWake()
        removeAllNotifications()
        if (instance === this) {
            instance = null
            serviceRequested = false
        }
        super.onDestroy()
    }

    private fun removeAllNotifications() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(ActiveClassStatusNotification.NOTIFICATION_ID)
        manager.cancel(ActiveFreeStatusNotification.NOTIFICATION_ID)
        classActive = false
        freeActive = false
        classTailUntil = 0L
        freeTailUntil = 0L
        foregroundId = null
        foregroundFinishing = false
    }

    companion object {
        private const val TAG = "AtelierTimerService"
        private const val ACTION_CLASS_START = "com.ateliertime.android.CLASS_NOTIFICATION_START"
        private const val ACTION_FREE_START = "com.ateliertime.android.FREE_NOTIFICATION_START"
        private const val ACTION_CLASS_END = "com.ateliertime.android.CLASS_NOTIFICATION_END"
        private const val ACTION_FREE_END = "com.ateliertime.android.FREE_NOTIFICATION_END"
        private const val EXTRA_TITLE = "notification_title"
        private const val EXTRA_DETAIL = "notification_detail"
        private const val EXTRA_TAIL = "cue_tail_ms"
        @Volatile private var taskClosed = false
        @Volatile private var serviceRequested = false
        @Volatile private var instance: ClassNotificationTaskService? = null

        fun isTaskClosed(): Boolean = taskClosed
        fun allowNewTask() { taskClosed = false }

        /** Called on main by the existing live ticker, including finite cue tails.
         * If the ticker disappears, the lock expires without self-renewal. */
        fun heartbeat() { instance?.refreshWake() }
        fun diagnostics(): String =
            "fgsRequested=$serviceRequested; fgsActive=${instance?.foregroundId != null}; wakeHeld=${instance?.wake?.isHeld == true}"

        fun closeTask(context: Context) {
            taskClosed = true
            dismiss(context)
        }

        fun dismiss(context: Context) {
            instance?.releaseWake()
            serviceRequested = false
            context.stopService(Intent(context, ClassNotificationTaskService::class.java))
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(ActiveClassStatusNotification.NOTIFICATION_ID)
            manager.cancel(ActiveFreeStatusNotification.NOTIFICATION_ID)
        }

        private fun sendEnd(context: Context, action: String, id: Int, tailMs: Long) {
            if (!taskClosed && serviceRequested) {
                try {
                    context.startService(Intent(context, ClassNotificationTaskService::class.java)
                        .apply {
                            this.action = action
                            putExtra(EXTRA_TAIL, tailMs)
                        })
                } catch (failure: RuntimeException) {
                    Log.w(TAG, "Foreground end command failed", failure)
                    // Same-process fallback on main; never cancel the other timer.
                    instance?.let {
                        if (action == ACTION_CLASS_END) {
                            it.classActive = false
                            it.classTailUntil = 0L
                        } else {
                            it.freeActive = false
                            it.freeTailUntil = 0L
                        }
                        it.reconcile()
                    }
                }
            }
            if (tailMs <= 0L)
                (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(id)
        }

        fun dismissClass(context: Context, tailMs: Long = 0L) = sendEnd(
            context, ACTION_CLASS_END, ActiveClassStatusNotification.NOTIFICATION_ID, tailMs)
        fun dismissFree(context: Context, tailMs: Long = 0L) = sendEnd(
            context, ACTION_FREE_END, ActiveFreeStatusNotification.NOTIFICATION_ID, tailMs)

        fun start(context: Context, snapshot: TimerNotificationStatus): Boolean =
            startForegroundSlot(context, ACTION_CLASS_START, snapshot)
        fun startFree(context: Context, snapshot: TimerNotificationStatus): Boolean =
            startForegroundSlot(context, ACTION_FREE_START, snapshot)

        private fun startForegroundSlot(context: Context, actionName: String,
            snapshot: TimerNotificationStatus): Boolean {
            if (taskClosed) return false
            return try {
                context.startForegroundService(
                    Intent(context, ClassNotificationTaskService::class.java).apply {
                        action = actionName
                        putExtra(EXTRA_TITLE, snapshot.title)
                        putExtra(EXTRA_DETAIL, snapshot.summary)
                    })
                serviceRequested = true
                true
            } catch (failure: RuntimeException) {
                Log.w(TAG, "Foreground request failed", failure)
                false
            }
        }
    }
}
