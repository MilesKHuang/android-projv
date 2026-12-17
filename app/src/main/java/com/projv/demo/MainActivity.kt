package com.projv.demo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.projv.demo.ui.ProjvApp
import com.projv.demo.ui.ProjvTheme

/**
 * 一个 Activity，六个页面都在 Compose 里（首页 / 三入口 / 待办 / 设置 + 通用对话）。
 * 引擎是进程单例：日报的常驻 Harness 在 ProjvApp 的 LaunchedEffect 里拉起。
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val engine = ProjvEngine.get(application)
        Lang.init(application) // 双语文案：每次来到前台都按设置/系统 locale 重新判定
        requestStartupPermissions()
        handleIntent(intent)
        // 常驻后台默认开：前台服务 + 低优先级常驻通知（设计 08 §0：到点仍在运行）。
        ProjvService.start(this)
        setContent {
            ProjvTheme { ProjvApp(engine) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** 通知点开：带着 open_daily 进来，界面跳到最新一份简报全文。 */
    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra("open_daily", false) == true) NavIntent.request()
    }

    /** 启动时一次把要用的权限问了：通知 + 定位（地点档要用；同意后进「好玩的地方」会自动定位）。 */
    private fun requestStartupPermissions() {
        val wanted = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            wanted.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (fine != PackageManager.PERMISSION_GRANTED && coarse != PackageManager.PERMISSION_GRANTED) {
            wanted.add(Manifest.permission.ACCESS_FINE_LOCATION)
            wanted.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (wanted.isNotEmpty()) ActivityCompat.requestPermissions(this, wanted.toTypedArray(), 7)
    }
}
