package com.projv.demo

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * 地点页的位置（design 08 2.2 好玩的地方）：用系统 LocationManager，不依赖 Play 服务
 * （国产机没有）。拿到后由 ProjvEngine 写进「地点」档的 [LOCATION] 固定块，模型据此
 * 推"附近"。权限用运行时申请，拒绝了就退回原来的纯文字推荐。
 */
object LocationProvider {
    @Volatile
    var summary: String? = null
        private set

    /** 最近一次定位的经纬度（天气用）；没定位到就是 NaN。 */
    @Volatile
    var lat: Double = Double.NaN
        private set
    @Volatile
    var lon: Double = Double.NaN
        private set

    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    fun hasPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun describe(l: Location): String {
        val whenText = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(l.time))
        return t("纬度 %.5f，经度 %.5f（精度约 %d 米，%s 定位）", "lat %.5f, lon %.5f (accuracy ~%d m, %s fix)").format(l.latitude, l.longitude, l.accuracy.toInt(), whenText)
    }

    @SuppressLint("MissingPermission")
    fun refresh(ctx: Context, onDone: ((String?) -> Unit)? = null) {
        if (!hasPermission(ctx)) {
            main.post { onDone?.invoke(null) }
            return
        }
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (lm == null) {
            main.post { onDone?.invoke(null) }
            return
        }
        var best: Location? = null
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)) {
            try {
                val l = lm.getLastKnownLocation(p) ?: continue
                if (best == null || l.time > best.time) best = l
            } catch (t: Throwable) {
            }
        }
        if (best != null) {
            summary = describe(best)
            lat = best.latitude
            lon = best.longitude
            main.post { onDone?.invoke(summary) }
            return
        }
        // 没有最后已知位置：要一次当前位置（Android 11+ 有 getCurrentLocation；更老的系统到此为止）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val provider = when {
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                else -> null
            }
            if (provider != null) {
                try {
                    lm.getCurrentLocation(provider, CancellationSignal(), executor) { loc ->
                        if (loc != null) {
                            summary = describe(loc)
                            lat = loc.latitude
                            lon = loc.longitude
                        }
                        main.post { onDone?.invoke(summary) }
                    }
                    return
                } catch (t: Throwable) {
                }
            }
        }
        main.post { onDone?.invoke(summary) }
    }
}
