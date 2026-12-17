package com.projv.demo

import android.content.Context

/**
 * 双语（中文 / English）。
 *
 * 语言来源的优先级：设置页的语言选择（"follow" 跟随系统 / "zh" / "en"，存 SharedPreferences
 * "projv_lang"）→ 否则看系统（或 Android 13+ 的 per-app locale）给这个应用的 locale。
 *
 * UI 文案用顶层函数 [t] 成对写在调用点（zh 原句，en 句子）；模型侧的提示词走 assets 里
 * 的 *.en.md，由 ProjvEngine.readAsset 按语言挑。
 */
object Lang {
    @Volatile
    var zh: Boolean = true

    fun init(ctx: Context) {
        val pref = ctx.getSharedPreferences("projv_lang", Context.MODE_PRIVATE).getString("lang", "") ?: ""
        val code = when (pref) {
            "zh" -> "zh"
            "en" -> "en"
            else -> ctx.resources.configuration.locales[0].language
        }
        zh = code.lowercase().startsWith("zh")
    }

    /** 设置页里选的值："" = 跟随系统，"zh"，"en"。 */
    fun pref(ctx: Context): String =
        ctx.getSharedPreferences("projv_lang", Context.MODE_PRIVATE).getString("lang", "") ?: ""

    fun setPref(ctx: Context, value: String) {
        ctx.getSharedPreferences("projv_lang", Context.MODE_PRIVATE).edit().putString("lang", value).apply()
        init(ctx)
    }
}

/** t(中文, English)：按当前语言二选一。 */
fun t(zh: String, en: String): String = if (Lang.zh) zh else en
