package com.projv.demo

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.Locale

/**
 * 每天早上 7:00 的一句话天气提醒（待办 #3：穿暖 / 带伞 / 大风）。
 * 数据源 Open-Meteo（免 key）；位置用 LocationProvider 最近一次定位的经纬度。
 * 取不到（没定位 / 超时 / 解析失败）就静默跳过，不打扰用户。
 */
object Weather {
    private const val ID_WEATHER = 1002

    /** 把 Open-Meteo 的 daily 数据拼成一句人话（纯函数，方便单测）。 */
    fun oneLine(tmin: Int, tmax: Int, code: Int, rainProb: Int, windKmh: Int): String {
        val sky = when (code) {
            0 -> t("晴", "Sunny")
            1, 2 -> t("多云", "Partly cloudy")
            3 -> t("阴", "Overcast")
            45, 48 -> t("有雾", "Foggy")
            in 51..57 -> t("毛毛雨", "Drizzle")
            in 61..67 -> t("有雨", "Rain")
            in 71..77 -> t("有雪", "Snow")
            in 80..82 -> t("阵雨", "Showers")
            in 95..99 -> t("雷雨", "Thunderstorm")
            else -> ""
        }
        val head = t("今天 ", "Today ") + tmin + "~" + tmax + "℃" + (if (sky.isNotEmpty()) t("，", ", ") + sky else "")
        val tips = ArrayList<String>()
        if (tmin <= 5) tips.add(t("早晚冷，穿暖些", "Cold morning and evening -- dress warm")) else if (tmin <= 10) tips.add(t("早上凉，加件外套", "Cool in the morning -- bring a jacket"))
        val rainy = code in 51..67 || code in 80..82 || code in 95..99
        if (rainProb >= 40 || rainy) tips.add(t("可能下雨，带伞", "Rain likely -- take an umbrella"))
        if (windKmh >= 30) tips.add(t("风大", "Windy"))
        if (tips.isEmpty()) tips.add(t("天气平稳，正常穿就行", "Steady weather -- dress as usual"))
        return head + t("；", "; ") + tips.joinToString(t("，", ", ")) + t("。", ".")
    }

    fun fetchAndNotify(app: Application) {
        if (!LocationProvider.hasPermission(app)) return
        LocationProvider.refresh(app) // 同步那半截：有最后已知位置就立刻把 lat/lon 填上
        val lat = LocationProvider.lat
        val lon = LocationProvider.lon
        if (lat.isNaN() || lon.isNaN()) return
        val url = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.3f&longitude=%.3f" +
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max," +
                "wind_speed_10m_max,weather_code&timezone=auto&forecast_days=1",
            lat, lon,
        )
        val conn = (URL(url).openConnection() as HttpURLConnection)
        try {
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("Accept", "application/json")
            if (conn.responseCode != 200) return
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val daily = JSONObject(body).optJSONObject("daily") ?: return
            fun v(key: String, default: Int): Int {
                val arr = daily.optJSONArray(key) ?: return default
                if (arr.length() == 0 || arr.isNull(0)) return default
                return Math.round(arr.optDouble(0, default.toDouble())).toInt()
            }
            val tmin = v("temperature_2m_min", 0)
            val tmax = v("temperature_2m_max", 0)
            val code = v("weather_code", -1)
            val rain = v("precipitation_probability_max", 0)
            val wind = v("wind_speed_10m_max", 0)
            Notifications.show(app, Notifications.CHANNEL_DAILY, ID_WEATHER, t("今日天气", "Today's weather"), oneLine(tmin, tmax, code, rain, wind))
        } finally {
            conn.disconnect()
        }
    }
}

/** 每天 07:00 的闹钟（照 DailyAlarmScheduler 的写法）。request code 990002。 */
object WeatherAlarm {
    fun schedule(ctx: Context) {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 7)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        if (cal.timeInMillis <= System.currentTimeMillis()) cal.add(Calendar.DAY_OF_YEAR, 1)
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = PendingIntent.getBroadcast(
            ctx, 990002, Intent(ctx, WeatherWakeReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
            }
        } catch (se: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        }
    }
}

class WeatherWakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as Application
        WeatherAlarm.schedule(app)
        val pending = goAsync()
        Thread {
            try {
                Weather.fetchAndNotify(app)
            } catch (t: Throwable) {
            } finally {
                pending.finish()
            }
        }.start()
    }
}
