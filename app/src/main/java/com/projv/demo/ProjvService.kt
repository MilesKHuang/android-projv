package com.projv.demo

import android.app.Application
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import kotlin.concurrent.thread

/**
 * 常驻后台：前台服务 + 一条低优先级常驻通知（「proJV 运行中」）。
 *
 * 进程退到后台就不会被系统冻结/回收，日报的 DailyScheduler 线程和待办提醒才能按点触发。
 * 进程真的被杀时还有 AlarmManager 兜底（DailyWakeReceiver，见 Alarms.kt），两条路互补。
 * 设置页的「常驻后台」开关控制它；默认开。
 */
class ProjvService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = buildNotification(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
        // 拉起日报调度器（幂等）；放到后台线程，onStartCommand 不阻塞。
        thread(name = "projv-service-boot") {
            try {
                ProjvEngine.get(applicationContext as Application).ensureDailyStarted()
            } catch (t: Throwable) {
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val NOTIF_ID = 990002
        const val CHANNEL = "service"

        fun start(ctx: Context) {
            val i = Intent(ctx, ProjvService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i)
            else ctx.startService(i)
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, ProjvService::class.java))
        }

        fun buildNotification(ctx: Context): Notification {
            Notifications.ensureChannels(ctx)
            val pi = PendingIntent.getActivity(
                ctx, NOTIF_ID, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            return Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_projv)
                .setContentTitle(t("proJV 运行中", "proJV is running"))
                .setContentText(t("每日简报与提醒在后台待命", "Daily briefing and reminders on standby"))
                .setOngoing(true)
                .setContentIntent(pi)
                .build()
        }
    }
}
