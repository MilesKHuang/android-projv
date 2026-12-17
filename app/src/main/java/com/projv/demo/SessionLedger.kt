package com.projv.demo

/**
 * 会话账本的判定规则（design 08 2.2.1）：3 天缓冲。
 * 上次使用在 3 天之内且那个库还在 -> 续上；否则进新库（旧库仍在目录里可翻回）。
 * 纯函数，时钟注入，JVM 单测覆盖。
 */
object SessionLedger {
    const val THREE_DAYS_MS = 3L * 24 * 60 * 60 * 1000

    fun shouldResume(lastUsedMs: Long, lastSessionExists: Boolean, nowMs: Long): Boolean {
        if (!lastSessionExists) return false
        if (lastUsedMs <= 0L) return false
        if (nowMs < lastUsedMs) return true // clock moved backwards: err on resuming
        return nowMs - lastUsedMs < THREE_DAYS_MS
    }
}
