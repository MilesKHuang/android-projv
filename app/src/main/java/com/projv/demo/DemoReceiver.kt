package com.projv.demo

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 仅用于录制演示素材：adb shell am broadcast 直接向某一档发一条消息（可带中文）。
 * 例：adb shell am broadcast -a com.projv.demo.DEMO_SEND --es profile places --es text "附近有什么好吃的"
 */
class DemoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val text = intent.getStringExtra("text") ?: return
        val engine = ProjvEngine.get(context.applicationContext as Application)
        val id = when (intent.getStringExtra("profile")) {
            "ideas" -> ProfileId.Ideas
            "places" -> ProfileId.Places
            else -> ProfileId.General
        }
        engine.send(id, text)
    }
}
