package com.projv.demo

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "projv")

/** 设置页的内容：model / 关注议题 / 推送时间 / key 是否已存。 */
data class AppSettings(
    val hasKey: Boolean = false,
    val model: String = "",
    val topics: String = "",
    val dailyTime: String = "08:00",
    val dailyEnabled: Boolean = true,
)

/**
 * DataStore：设置 + 会话账本（SessionLedger，design 08 2.2.1）。
 * 每档一个 key（lastUsed / lastSessionPath），写都走 DataStore 自己的串行化 edit，
 * 所以日报线程和用户档不会互相踩。
 */
class Prefs(private val ctx: Context) {

    private object K {
        val apiKeyCipher = stringPreferencesKey("api_key_cipher")
        val model = stringPreferencesKey("model")
        val topics = stringPreferencesKey("topics")
        val dailyTime = stringPreferencesKey("daily_time")
        val dailyEnabled = booleanPreferencesKey("daily_enabled")
        val dailyAt = longPreferencesKey("daily_last_at")
        val dailyOk = booleanPreferencesKey("daily_last_ok")
        fun used(profile: ProfileId) = longPreferencesKey("used_" + profile.key)
        fun session(profile: ProfileId) = stringPreferencesKey("session_" + profile.key)
    }

    val flow: Flow<AppSettings> = ctx.dataStore.data.map { p ->
        AppSettings(
            hasKey = !p[K.apiKeyCipher].isNullOrEmpty(),
            model = p[K.model] ?: "",
            topics = p[K.topics] ?: "",
            dailyTime = p[K.dailyTime] ?: "08:00",
            dailyEnabled = p[K.dailyEnabled] ?: true,
        )
    }

    suspend fun saveKey(plain: String) {
        val trimmed = plain.trim()
        ctx.dataStore.edit { p ->
            if (trimmed.isEmpty()) p.remove(K.apiKeyCipher) else p[K.apiKeyCipher] = Crypto.encrypt(trimmed)
        }
    }

    suspend fun clearKey() {
        ctx.dataStore.edit { it.remove(K.apiKeyCipher) }
    }

    suspend fun setModel(model: String) = ctx.dataStore.edit { it[K.model] = model.trim() }
    suspend fun setTopics(topics: String) = ctx.dataStore.edit { it[K.topics] = topics.trim() }
    suspend fun setDailyTime(t: String) = ctx.dataStore.edit { it[K.dailyTime] = t.trim() }
    suspend fun setDailyEnabled(on: Boolean) = ctx.dataStore.edit { it[K.dailyEnabled] = on }

    /** 解密后的 API Key；没有就空串。 */
    fun apiKeyNow(): String {
        val cipher = runBlocking { ctx.dataStore.data.first()[K.apiKeyCipher] } ?: return ""
        return Crypto.decrypt(cipher) ?: ""
    }

    fun settingsNow(): AppSettings = runBlocking { flow.first() }

    // --- 会话账本 ---------------------------------------------------------
    suspend fun lastUsed(profile: ProfileId): Long = ctx.dataStore.data.first()[K.used(profile)] ?: 0L
    suspend fun lastSession(profile: ProfileId): String? = ctx.dataStore.data.first()[K.session(profile)]
    suspend fun recordUsed(profile: ProfileId, at: Long) = ctx.dataStore.edit { it[K.used(profile)] = at }
    suspend fun recordSession(profile: ProfileId, path: String) = ctx.dataStore.edit { it[K.session(profile)] = path }

    // --- 日报最近一次运行（只记时间与成/没成，不记原因：#4b） -------------------
    suspend fun recordDailyRun(at: Long, ok: Boolean) = ctx.dataStore.edit {
        it[K.dailyAt] = at
        it[K.dailyOk] = ok
    }
    suspend fun dailyLastAt(): Long = ctx.dataStore.data.first()[K.dailyAt] ?: 0L
    suspend fun dailyLastOk(): Boolean = ctx.dataStore.data.first()[K.dailyOk] ?: false
}
