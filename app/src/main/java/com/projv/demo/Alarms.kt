package com.projv.demo

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow

/** 待办/提醒改了之后，页面上要能立刻看到：接收器跑在同一个进程里，bump 一下即可。 */
object TodoBus {
    val tick = MutableStateFlow(0)
    fun bump() {
        tick.value = tick.value + 1
    }
}

object Notifications {
    const val CHANNEL_DAILY = "daily_report"
    const val CHANNEL_REMINDER = "reminder"
    const val CHANNEL_SERVICE = "service"

    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val daily = NotificationChannel(CHANNEL_DAILY, t("每日简报", "Daily Briefing"), NotificationManager.IMPORTANCE_DEFAULT)
        daily.description = t("简报写好后推送一条摘要", "Pushes a summary when the briefing is ready")
        nm.createNotificationChannel(daily)
        val reminder = NotificationChannel(CHANNEL_REMINDER, t("提醒", "Reminder"), NotificationManager.IMPORTANCE_HIGH)
        reminder.description = t("用户待办到点提醒", "Reminders for your to-dos")
        nm.createNotificationChannel(reminder)
        val service = NotificationChannel(CHANNEL_SERVICE, t("后台常驻", "Background service"), NotificationManager.IMPORTANCE_LOW)
        service.description = t("常驻后台时的低优先级通知", "Low-priority notification while running in the background")
        service.setShowBadge(false)
        nm.createNotificationChannel(service)
    }

    fun show(ctx: Context, channel: String, id: Int, title: String, body: String,
             openDaily: Boolean = false) {
        ensureChannels(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val intent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_daily", openDaily)
        }
        val pi = PendingIntent.getActivity(
            ctx, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat_projv)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(id, n)
        } catch (se: SecurityException) {
            // POST_NOTIFICATIONS not granted yet: the in-app views still show everything.
        }
    }
}

class AlarmScheduler(private val ctx: Context) {

    fun schedule(taskId: Long, at: Long, label: String) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = pendingIntent(taskId, label)
        val whenAt = maxOf(at, System.currentTimeMillis() + 1000)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenAt, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenAt, pi)
            }
        } catch (se: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenAt, pi)
        }
    }

    fun cancel(taskId: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(pendingIntent(taskId, ""))
    }

    /** 开机后把 next_fire_at 还在未来的提醒重新交给 AlarmManager。 */
    fun rescheduleAll() {
        val db = TodoDb(ctx)
        for (t in db.tasks()) {
            val at = t.nextFireAt ?: continue
            if (t.status == "done" || !t.scheduled) continue
            schedule(t.id, at, t.title)
        }
    }

    private fun pendingIntent(taskId: Long, label: String): PendingIntent {
        val intent = Intent(ctx, AlarmReceiver::class.java)
            .putExtra("taskId", taskId)
            .putExtra("label", label)
        return PendingIntent.getBroadcast(
            ctx, taskId.toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

/** 到点：发一条通知，然后按 repeat 顺延（none 触发后置空并标完成）。 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("taskId", 0L)
        val labelExtra = intent.getStringExtra("label") ?: ""
        val db = TodoDb(context)
        val task = db.task(id)
        val now = System.currentTimeMillis()
        val label = task?.title?.takeIf { it.isNotBlank() } ?: labelExtra.ifBlank { t("提醒", "Reminder") }
        Notifications.show(context, Notifications.CHANNEL_REMINDER, 2000 + id.toInt(), t("提醒", "Reminder"), label)
        if (task != null) {
            val next = Recurrence.afterFire(task.repeat, task.scheduleAt, now, task.dueDate)
            if (next == null) {
                db.setTaskStatus(task.id, "done", now, null)
            } else {
                db.setTaskStatus(task.id, "todo", null, next)
                AlarmScheduler(context).schedule(task.id, next, task.title)
            }
        }
        TodoBus.bump()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            AlarmScheduler(context).rescheduleAll()
            DailyAlarmScheduler(context).schedule(Prefs(context).settingsNow().dailyTime)
            WeatherAlarm.schedule(context)
        }
    }
}

/**
 * 后台唤醒（design 08 0 / 2.1）：AlarmManager 到点把进程拉起来 —— 进程被冻结时
 * DailyScheduler 的线程不会自己醒。接收器只拉起日报 harness（它自带的调度器线程
 * 在启动后的第一次 poll 会把今天到期的那份提交掉）并排下一天；这里**不再**调用
 * runDailyNow()——那会和调度器自己提交的一份撞车，同一份简报提交两次（2026-12-16
 * 那天就是这样在同一会话里堆了 4 个满轮 run，把上下文撑到 120K 撞闸门）。
 */
class DailyAlarmScheduler(private val ctx: Context) {
    fun schedule(hhmm: String) {
        val at = Recurrence.nextFire(hhmm, "daily", System.currentTimeMillis()) ?: return
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            ctx, 990001, Intent(ctx, DailyWakeReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (se: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }
}

class DailyWakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val engine = ProjvEngine.get(context.applicationContext as Application)
        engine.ensureDailyStarted()
        engine.scheduleDailyAlarm()
    }
}

/** 通知点「今日简报已生成」→ 打开最新一份全文（design 08 2.2）。 */
object NavIntent {
    val openReport = MutableStateFlow(0)
    fun request() {
        openReport.value = openReport.value + 1
    }
}
