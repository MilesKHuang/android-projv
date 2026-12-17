package com.projv.demo

import android.app.Application
import android.content.res.AssetManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/**
 * 宿主的中枢（design 08 2.1）：谁活着、谁该开新库、事件往哪儿去。
 *
 *  - 日报 Harness 常驻（dailyPane=true，自带 DailyScheduler 线程）；
 *  - 用户三档 + 通用框按需实例化，退出即析构；
 *  - 会话账本（SessionLedger）每档一个 key：3 天内续上次的库，超过 3 天进新库；
 *  - 事件从 native 工作线程回来，全部经 StateFlow 送到界面。
 */
class ProjvEngine private constructor(private val app: Application) {

    companion object {
        private const val THREE_DAYS_MS = 3L * 24 * 60 * 60 * 1000
        private const val KEEP_SESSIONS = 20

        @Volatile
        private var INSTANCE: ProjvEngine? = null
        @Volatile
        private var appRef: Application? = null

        fun get(app: Application): ProjvEngine =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: ProjvEngine(app).also { INSTANCE = it; appRef = app }
            }

        fun rootOf(app: Application): File = File(app.filesDir, "projv_files")

        /** 某档的 memory 文件绝对路径；日报没有 memory（空串）。 */
        fun memoryFileOf(id: ProfileId): String {
            val name = Profiles.memoryFileName(id)
            if (name.isEmpty()) return ""
            val a = appRef ?: return ""
            return File(rootOf(a), name).absolutePath
        }

        fun dailyRootOf(app: Application): File = File(rootOf(app), "daily")
        fun reportsDirOf(app: Application): File = File(dailyRootOf(app), "reports")
    }

    val root: File = rootOf(app)
    val prefs = Prefs(app)
    private val assets: AssetManager = app.assets

    private class Active(val profile: ProfileId, val handle: Long, val state: MutableStateFlow<ChatState>) {
        val lock = Any()
        // close() 摘掉实例后先标 dead 再销毁：后台的节流刷新在 lock 里看到 dead 就不调 native，
        // 防止拿已销毁的 handle 调 nativeTranscript 闪退（2026-12-16 22:09 点定位时的那次）。
        @Volatile var dead = false
    }

    private val active = HashMap<ProfileId, Active>()
    // One StateFlow per profile, created before the harness exists so the UI can
    // collect it from the first frame; open() fills the same object.
    private val flows = HashMap<ProfileId, MutableStateFlow<ChatState>>()
    private val byHandle = HashMap<Long, Active>()
    private val guard = Any()

    @Volatile private var dailyHandle: Long = -1
    @Volatile private var dailyProfile: Active? = null
    // 日报完成判定（前端）：turns() 是真正跑完的轮数——排队没跑的提交也会回调
    // onTurnComplete，turns 不增加就不是一轮；完成 = 无错 + 报告文件在本轮开始后被写过。
    @Volatile private var dailySeenTurns = 0
    @Volatile private var dailyTurnStartedAt = 0L
    @Volatile private var dailyLastSubmitAt = 0L
    // daily 单例的构造期设置快照：只有它们变了才需要动调度器/模型（Key 变了才重建）。
    @Volatile private var dailyKey = ""
    @Volatile private var dailyTopics = ""
    @Volatile private var dailyTime = ""
    @Volatile private var dailyModel = ""

    // --- 事件驱动的 transcript 刷新（约 200ms 节流，后台线程） --------------------
    // 以前只在整轮结束时刷新：用户消息、工具行、叙述全憋到最后一起出现。
    private val tempRowId = java.util.concurrent.atomic.AtomicLong(-1)
    private val refreshExec = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "projv-refresh").apply { isDaemon = true }
    }
    private val refreshQueued = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun scheduleRefresh(a: Active) {
        if (!refreshQueued.compareAndSet(false, true)) return
        refreshExec.schedule({
            refreshQueued.set(false)
            try {
                synchronized(a.lock) {
                    if (!a.dead) refreshTranscript(a, completed = false)
                }
            } catch (t: Throwable) {
            }
        }, 200, java.util.concurrent.TimeUnit.MILLISECONDS)
    }
    private val _reportsTick = MutableStateFlow(0)
    val reportsTick: StateFlow<Int> = _reportsTick

    private val todoDb by lazy { TodoDb(app) }
    private val placesStore by lazy { PlacesStore(app) }

    init {
        appRef = app
        Lang.init(app)
        root.mkdirs()
        Notifications.ensureChannels(app)
        HostTools.init(app)
        installCaBundle()
        // SystemUtil::GetExeDir on Android answers the app files dir (design 07 B1).
        ProjvBridge.nativeSetHostDirs(
            app.filesDir.absolutePath.toByteArray(Charsets.UTF_8),
            app.cacheDir.absolutePath.toByteArray(Charsets.UTF_8)
        )
        // The native callbacks: read-only prompts come from the APK assets, writes are
        // confined to the app sandbox, host tools go to HostTools.
        ProjvBridge.assetReader = { path -> readAsset(path) }
        ProjvBridge.writeGuard = { path -> isInsideSandbox(path) }
        ProjvBridge.toolRunner = { name, args -> HostTools.dispatch(name, args) }
        ProjvBridge.eventSink = { handle, o -> onEvent(handle, o) }
        ProjvBridge.turnCompleteSink = { handle -> onTurnComplete(handle) }
        scheduleDailyAlarm()
        WeatherAlarm.schedule(app)
    }

    /** 排下一次日报的 AlarmManager 唤醒（进程死了也能被拉起来）。 */
    fun scheduleDailyAlarm() {
        val s = prefs.settingsNow()
        if (s.dailyEnabled) DailyAlarmScheduler(app).schedule(s.dailyTime)
    }

    // --- the asset reader (PlatformHooks::readAsset) -------------------------

    /** "prompts/" lists, "prompts/x.md" reads; everything lives under assets/projv_files/.
     *  English: a *.en.md copy wins when it exists (x.md -> x.en.md); the listing maps the
     *  English names back to x.md so the engine sees the same names in both languages. */
    fun readAsset(path: String): String {
        return try {
            if (path.endsWith("/")) {
                val dir = "projv_files/" + path.trimEnd('/')
                val names = (assets.list(dir) ?: emptyArray()).toList()
                if (Lang.zh) names.joinToString("\n")
                else {
                    val out = LinkedHashSet<String>()
                    for (n in names) {
                        if (n.endsWith(".en.md")) out.add(n.removeSuffix(".en.md") + ".md")
                        else if (!names.contains(n.removeSuffix(".md") + ".en.md")) out.add(n)
                    }
                    out.joinToString("\n")
                }
            } else {
                if (!Lang.zh && path.endsWith(".md") && !path.endsWith(".en.md")) {
                    try {
                        return assets.open("projv_files/" + path.dropLast(3) + ".en.md")
                            .use { it.readBytes().toString(Charsets.UTF_8) }
                    } catch (t: Throwable) {
                        // no English copy: fall through to the original
                    }
                }
                assets.open("projv_files/$path").use { it.readBytes().toString(Charsets.UTF_8) }
            }
        } catch (t: Throwable) {
            ""
        }
    }

    /** mbedTLS has no CA store of its own (and the NDK ships none): the Mozilla bundle
     *  travels as an asset and is handed to curl through CURL_CA_BUNDLE once. */
    private fun installCaBundle() {
        try {
            val target = File(app.filesDir, "cacert.pem")
            if (!target.exists() || target.length() == 0L) {
                assets.open("projv_files/cacert.pem").use { input ->
                    target.outputStream().use { out -> input.copyTo(out) }
                }
            }
            ProjvBridge.nativeSetCaBundle(target.absolutePath.toByteArray(Charsets.UTF_8))
        } catch (t: Throwable) {
            // No bundle: HTTPS will fail with a certificate error, which the engine reports as is.
        }
    }

    private fun isInsideSandbox(path: String): Boolean {
        return path.startsWith(app.filesDir.absolutePath)
    }

    // --- harness lifecycle ----------------------------------------------------

    private fun configJson(id: ProfileId, settings: AppSettings, apiKey: String): JSONObject {
        val j = JSONObject()
        j.put("workspace", app.filesDir.absolutePath)
        j.put("root", root.absolutePath)
        j.put("promptsDir", File(root, "prompts").absolutePath)
        // 清数据后 sessions/ 可能不存在：先把目录建出来，否则 sqlite 建不了库 → 会话不落盘、
        // nativeTranscript 永远为空（聊天区一直「还没有消息」）。
        val sdir = File(root, "sessions/" + Profiles.sessionsSubdir(id))
        sdir.mkdirs()
        j.put("sessionsDir", sdir.absolutePath)
        j.put("memoryFile", memoryFileOf(id))
        j.put("role", readAsset(Profiles.roleAsset(id)))
        j.put("memoryPrompt", Profiles.memoryPrompt(id))
        j.put("apiKey", apiKey)
        j.put("model", settings.model)
        j.put("baseUrl", "https://api.deepseek.com")
        j.put("maxTokens", Profiles.maxTokens(id))
        j.put("contextWindow", 128000)
        j.put("maxToolIters", Profiles.maxToolIters(id))
        j.put("contextNotices", false)
        j.put("reasoningEffort", Profiles.reasoningEffort(id))
        j.put("builtin", "noshell")
        j.put("persistToDisk", true)
        j.put("stream", true)
        j.put("dailyPane", id == ProfileId.Daily)
        j.put("hooks", true)
        j.put("customTools", HostTools.schemas(if (id == ProfileId.Daily) listOf("notify") else Profiles.tools(id)))
        // 地点档：turnBlock 每轮请求注入（不落会话）——只放每轮变化的 [LOCATION]；
        // 「别翻文件 / 用 show_places 出卡片」在角色提示词和 memoryPrompt 里（每轮 [MEMORY] 块）。
        if (id == ProfileId.Places) {
            val sb = StringBuilder()
            val loc = LocationProvider.summary
            if (loc != null) {
                sb.append(t("[LOCATION] 用户此刻的位置：", "[LOCATION] User's current position: ")).append(loc)
                    .append(t("。先把「附近」当原点：能步行或短途到达的优先；拿不准的地方就说没把握，不要编距离。", ". Treat nearby as the origin: prefer places reachable on foot or by a short trip; when unsure whether something is close, say so -- do not invent distances."))
                    .append(t("（这是最新定位，以此为准，优先于会话里此前出现过的位置。）", " (This is the latest fix; trust it over any earlier position in the conversation.)"))
            }
            j.put("turnBlock", sb.toString())
        }
        return j
    }

    /** 开一档：构造自己的 Harness；3 天内用过就续上次的库，否则等第一次 ask 懒建新库。 */
    fun open(id: ProfileId): Long = synchronized(guard) {
        active[id]?.let { return it.handle }
        if (id == ProfileId.Daily) return openDailyLocked()
        val settings = prefs.settingsNow()
        val key = prefs.apiKeyNow()
        val cfg = configJson(id, settings, key)
        val h = ProjvBridge.nativeCreate(cfg.toString().toByteArray(Charsets.UTF_8))
        if (h == 0L) return 0L
        val a = Active(id, h, mutableFlow(id))
        active[id] = a
        byHandle[h] = a
        // 会话账本：3 天缓冲（design 08 2.2.1）。超时则什么都不做，第一次 ask 懒建新库。
        val used = runBlocking { prefs.lastUsed(id) }
        val last = runBlocking { prefs.lastSession(id) }
        val now = System.currentTimeMillis()
        if (last != null && SessionLedger.shouldResume(used, File(last).exists(), now)) {
            ProjvBridge.nativeWaitIdle(h)
            ProjvBridge.nativeOpenSession(h, last.toByteArray(Charsets.UTF_8))
        }
        refreshTranscript(a)
        h
    }

    fun close(id: ProfileId) {
        // 从表里摘掉在锁里做，销毁放到锁外：销毁一个 Harness 会 join 它的 worker，
        // 而正在跑的回合发事件时又要进 onEvent（同一把锁）——拿着锁 destroy 会死锁，
        // 还会让析构和 mid-turn 回调抢同一批 std::function（arm64 上就是 SIGSEGV）。
        val a = synchronized(guard) {
            if (id == ProfileId.Daily) return // 日报常驻
            val removed = active.remove(id) ?: return
            byHandle.remove(removed.handle)
            removed
        }
        // 等可能正在进行的后台刷新退出后再销毁（refreshTranscript 拿着 a.lock）。
        synchronized(a.lock) { a.dead = true }
        destroyHarness(a.handle)
    }

    /** 顺序不能反：先取消正在跑的回合，等 worker 收尾，再销毁实例。 */
    private fun destroyHarness(handle: Long) {
        ProjvBridge.nativeCancel(handle)
        ProjvBridge.nativeWaitIdle(handle)
        ProjvBridge.nativeDestroy(handle)
    }

    private fun mutableFlow(id: ProfileId): MutableStateFlow<ChatState> =
        synchronized(guard) { flows.getOrPut(id) { MutableStateFlow(ChatState()) } }

    fun stateFlow(id: ProfileId): StateFlow<ChatState> = mutableFlow(id)

    fun state(id: ProfileId): StateFlow<ChatState> = stateFlow(id)

    fun send(id: ProfileId, text: String) {
        val h = open(id)
        if (h == 0L) return
        // 自己发的话立刻上屏（乐观行）；TurnStart 后的刷新会用真实行替换它。
        val a = synchronized(guard) { active[id] }
        if (a != null) {
            val st = a.state.value
            a.state.value = st.copy(rows = st.rows + ChatRow(id = tempRowId.decrementAndGet(), role = "user", text = text))
        }
        ProjvBridge.nativeSubmit(h, text.toByteArray(Charsets.UTF_8))
    }

    fun cancel(id: ProfileId) {
        val h = synchronized(guard) { active[id]?.handle } ?: return
        ProjvBridge.nativeCancel(h)
    }

    fun newChat(id: ProfileId) {
        val h = synchronized(guard) { active[id]?.handle } ?: return
        ProjvBridge.nativeWaitIdle(h)
        ProjvBridge.nativeNewChat(h)
        val a = synchronized(guard) { active[id] } ?: return
        a.state.value = ChatState()
        runBlocking { prefs.recordSession(id, "") }
    }

    fun sessions(id: ProfileId): List<SessionInfo> {
        val h = synchronized(guard) { active[id]?.handle } ?: open(id)
        if (h == 0L) return emptyList()
        val raw = String(ProjvBridge.nativeSessions(h), Charsets.UTF_8)
        val out = ArrayList<SessionInfo>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(SessionInfo(o.optString("path"), o.optString("title"), o.optLong("updatedAt")))
            }
        } catch (t: Throwable) {
        }
        return out
    }

    /** 旧想法：等引擎空闲后切到那个库，继续聊（design 08 M7）。 */
    fun resumeSession(id: ProfileId, path: String) {
        val h = synchronized(guard) { active[id]?.handle } ?: open(id)
        if (h == 0L) return
        ProjvBridge.nativeWaitIdle(h)
        ProjvBridge.nativeOpenSession(h, path.toByteArray(Charsets.UTF_8))
        synchronized(guard) { active[id] }?.let { refreshTranscript(it) }
        runBlocking {
            prefs.recordSession(id, path)
            prefs.recordUsed(id, System.currentTimeMillis())
        }
    }

    /** 长按删除会话（#7）：删的是当前库就先 newChat，再删库文件并清账本。 */
    fun deleteSession(id: ProfileId, path: String) {
        val h = synchronized(guard) { active[id]?.handle } ?: open(id)
        if (h != 0L) ProjvBridge.nativeWaitIdle(h)
        val cur = runBlocking { prefs.lastSession(id) }
        if (cur == path && h != 0L) {
            ProjvBridge.nativeNewChat(h)
            synchronized(guard) { active[id] }?.let { refreshTranscript(it) }
            runBlocking { prefs.recordSession(id, "") }
        }
        for (suffix in listOf("", "-wal", "-shm", "-journal")) File(path + suffix).delete()
    }

    fun memoryText(id: ProfileId): String {
        val f = memoryFileOf(id)
        if (f.isEmpty()) return ""
        return MemoryDoc.read(File(f))
    }

    // --- events -----------------------------------------------------------------

    private fun onEvent(handle: Long, o: JSONObject) {
        val a = synchronized(guard) { byHandle[handle] } ?: dailyProfile?.takeIf { it.handle == handle } ?: return
        val kind = EventKind.of(o.optInt("kind", 7))
        val cur = a.state.value
        when (kind) {
            EventKind.TurnStart -> {
                a.state.value = cur.copy(busy = true, streaming = "", thinking = "", error = null, toolName = "")
                if (a.profile == ProfileId.Daily) dailyTurnStartedAt = System.currentTimeMillis()
                scheduleRefresh(a) // 用户消息已经写进会话：立刻刷出来
            }
            EventKind.TextDelta -> a.state.value = cur.copy(streaming = cur.streaming + o.optString("text"))
            EventKind.ThinkingDelta -> a.state.value = cur.copy(thinking = cur.thinking + o.optString("text"))
            EventKind.ToolCall -> {
                // 这段文字说完了、开始调工具：文字收进 transcript（刷新后成正式行），
                // 「正在…」行和文字气泡同时显示，不再互相顶掉。
                a.state.value = cur.copy(streaming = "", toolName = o.optString("name"))
                scheduleRefresh(a)
            }
            EventKind.ToolResult -> {
                a.state.value = cur.copy(toolName = "")
                scheduleRefresh(a)
            }
            EventKind.Phase -> {
                val ph = o.optString("phase")
                a.state.value = cur.copy(busy = ph != "idle" && cur.busy)
                if (ph == "executing_tools" || ph == "streaming") scheduleRefresh(a)
            }
            EventKind.Error -> a.state.value = cur.copy(error = o.optString("text"))
            EventKind.TurnEnd -> {
                a.state.value = cur.copy(busy = false, streaming = "", toolName = "")
                scheduleRefresh(a)
            }
            else -> {}
        }
    }

    private fun onTurnComplete(handle: Long) {
        val a = synchronized(guard) { byHandle[handle] } ?: dailyProfile?.takeIf { it.handle == handle }
        if (a == null) return
        refreshTranscript(a)
        if (a.dead) return
        if (a.profile == ProfileId.Daily) {
            // 前端完成判定：turns() 没涨 = 这次只是被排队/没真跑（onTurnComplete 在
            // submit 返回 false 时也会来），直接忽略，不写状态也不弹通知。
            val turns = ProjvBridge.nativeTurns(a.handle)
            if (turns <= dailySeenTurns) return
            dailySeenTurns = turns
            // 完成 = 本轮没有报错，且报告文件在本轮开始之后被写过（真的有产出）。
            val started = dailyTurnStartedAt
            val reportAt = reports().firstOrNull()?.modifiedAt ?: 0L
            val ok = a.state.value.error == null && started > 0 && reportAt >= started
            runBlocking { prefs.recordDailyRun(System.currentTimeMillis(), ok) }
            if (ok) notifyDailyReady() else _reportsTick.value = _reportsTick.value + 1
            return
        }
        val sess = sessions(a.profile)
        if (sess.isNotEmpty()) {
            runBlocking {
                prefs.recordSession(a.profile, sess.first().path)
                prefs.recordUsed(a.profile, System.currentTimeMillis())
            }
        }
        pruneSessions(a.profile)
    }

    private fun refreshTranscript(a: Active, completed: Boolean = true) {
        synchronized(a.lock) {
            // 实例已被 close() 摘走（dead）就不再碰 native：onTurnComplete 可能拿着刚
            // 关掉的 handle 进来（一轮刚好结束时用户离开页面），这里挡在 native 调用前，
            // 并且和 close() 的 `synchronized(a.lock) { dead = true }` 串行。
            if (a.dead) return
            val raw = String(ProjvBridge.nativeTranscript(a.handle, 0), Charsets.UTF_8)
            val rows = ArrayList<ChatRow>()
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val calls = ArrayList<String>()
                    val ca = o.optJSONArray("calls")
                    if (ca != null) for (k in 0 until ca.length()) calls.add(ca.getJSONObject(k).optString("name"))
                    rows.add(
                        ChatRow(
                            id = o.optLong("id"), role = o.optString("role"), text = o.optString("text"),
                            name = o.optString("name"), calls = calls,
                        )
                    )
                }
            } catch (t: Throwable) {
            }
            val cur = a.state.value
            a.state.value = if (completed) cur.copy(rows = rows, turnCompletedAt = System.currentTimeMillis())
                            else cur.copy(rows = rows)
        }
    }

    private fun pruneSessions(id: ProfileId) {
        val dir = File(root, "sessions/" + Profiles.sessionsSubdir(id))
        val dbs = dir.listFiles { f -> f.isFile && f.name.endsWith(".db") }?.sortedByDescending { it.lastModified() }
            ?: return
        for (old in dbs.drop(KEEP_SESSIONS)) old.delete()
    }

    // --- daily: resident harness + DailyScheduler (design 08 M4) ---------------

    private fun openDailyLocked(): Long {
        if (dailyHandle > 0) return dailyHandle
        val settings = prefs.settingsNow()
        val key = prefs.apiKeyNow()
        // 没配 API Key 就不建日报实例/调度器：否则会用默认设置（08:00、空议题）先起一套
        // 调度器，等用户配好 Key/时间/议题保存后又新建一套——两个不同 at 的调度器轮流
        // 写 state.json 的 slot，每 60 秒互相触发。没 Key 时这个功能本来也用不了。
        if (key.isEmpty()) return 0L
        val cfg = configJson(ProfileId.Daily, settings, key)
        val h = ProjvBridge.nativeCreate(cfg.toString().toByteArray(Charsets.UTF_8))
        if (h == 0L) return 0L
        val a = Active(ProfileId.Daily, h, mutableFlow(ProfileId.Daily))
        dailyProfile = a
        byHandle[h] = a
        dailyHandle = h
        dailySeenTurns = ProjvBridge.nativeTurns(h)
        dailyKey = key
        dailyTopics = settings.topics
        dailyTime = normalizeTime(settings.dailyTime)
        dailyModel = settings.model
        startDailyScheduler(h, settings)
        refreshTranscript(a)
        return h
    }

    private fun startDailyScheduler(h: Long, settings: AppSettings) {
        val routine = JSONObject()
            .put("paneTitle", t("每日简报", "Daily Briefing"))
            .put("retention", JSONObject().put("dbDays", 7))
            .put(
                "tasks", JSONArray().put(
                    JSONObject()
                        .put("id", "brief").put("period", "daily").put("at", normalizeTime(settings.dailyTime))
                        .put("prompt", dailyPrompt(settings))
                        .put("output", "reports/{date}.md")
                        .put("format", "markdown")
                )
            )
        ProjvBridge.nativeDailyStart(
            h, routine.toString().toByteArray(Charsets.UTF_8),
            dailyRootOf(app).absolutePath.toByteArray(Charsets.UTF_8)
        )
    }

    private fun normalizeTime(t: String): String {
        val m = Regex("^(\\d{1,2}):(\\d{2})$").matchEntire(t.trim()) ?: return "08:00"
        return "%02d:%s".format(m.groupValues[1].toIntOrNull() ?: 8, m.groupValues[2])
    }

    private fun dailyPrompt(settings: AppSettings): String {
        val topics = settings.topics.ifBlank { t("（用户还没有设置关注议题：用一句很短的话说明需要先在设置里选议题）", "(The user has not set any topics yet: say in one short sentence that they need to pick topics in Settings first.)") }
        return t("写今天的每日简报。只覆盖这些关注议题：$topics。\n读上一份简报（如果存在）接着写，只说之后真正新发生的事。", "Write today's daily briefing. Cover only these topics: $topics.\nRead the previous briefing (if it exists) and continue from it; only report what is genuinely new since then.")
    }

    /** 「立即生成」：不等到点，直接把同一个提交喂给日报 harness。正在写/刚提交过就不再堆一份。 */
    fun runDailyNow() {
        val h = open(ProfileId.Daily)
        if (h == 0L) return
        val a = dailyProfile
        val now = System.currentTimeMillis()
        if (a != null && (a.state.value.busy || now - dailyLastSubmitAt < 2000)) return
        dailyLastSubmitAt = now
        val settings = prefs.settingsNow()
        val date = LocalDate.now().toString()
        val out = File(reportsDirOf(app), "$date.md").absolutePath
        val submission = "[brief . daily]\n" + dailyPrompt(settings) + "\n\nOutput: $out\nFormat: markdown\n\n" +
            "Write the report with md_file/write_file to the path above. Do not print the whole report in the chat: a short summary of what changed is enough."
        ProjvBridge.nativeSubmit(h, submission.toByteArray(Charsets.UTF_8))
    }

    fun applySettings() {
        // 设置变了。用户档（通用/树洞/地点）重建即可（构造即配置）。
        val doomed = LinkedHashSet<Long>()
        synchronized(guard) {
            for (id in listOf(ProfileId.General, ProfileId.Ideas, ProfileId.Places)) {
                active.remove(id)?.let { doomed.add(it.handle); byHandle.remove(it.handle) }
            }
        }
        for (h in doomed) destroyHarness(h)

        // daily 是进程内单例：不因保存设置而销毁重建（重建会换掉调度器；曾经两个
        // 不同 at 的调度器轮流写 state.json 的 slot 造成每 60 秒互相触发）。
        //  - 议题/时间变了 → 同一个 handle 上重新 nativeDailyStart（内部先停旧调度器）；
        //  - 模型变了 → nativeSetModel；
        //  - 只有 API Key 变了才必须重建 harness（Key 是构造字段），且只销毁一次。
        val s = prefs.settingsNow()
        val key = prefs.apiKeyNow()
        val rebuildKey = synchronized(guard) { dailyHandle > 0 && key != dailyKey }
        if (rebuildKey) {
            val old = synchronized(guard) {
                val h = dailyProfile?.handle ?: dailyHandle
                dailyProfile?.let { byHandle.remove(it.handle) }
                dailyProfile = null
                dailyHandle = -1
                h
            }
            if (old > 0) destroyHarness(old)
            synchronized(guard) { openDailyLocked() }
        } else {
            synchronized(guard) {
                val h = if (dailyHandle > 0) dailyHandle else openDailyLocked()
                if (h > 0) {
                    if (s.topics != dailyTopics || normalizeTime(s.dailyTime) != dailyTime) {
                        dailyTopics = s.topics
                        dailyTime = normalizeTime(s.dailyTime)
                        startDailyScheduler(h, s) // 同一 handle：停旧调度器，routine 换新
                    }
                    if (s.model != dailyModel) {
                        dailyModel = s.model
                        ProjvBridge.nativeSetModel(h, s.model.toByteArray(Charsets.UTF_8))
                    }
                }
            }
        }
        scheduleDailyAlarm()
    }

    fun ensureDailyStarted() {
        synchronized(guard) { openDailyLocked() }
    }

    fun reports(): List<DailyReport> {
        val dir = reportsDirOf(app)
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".md") } ?: return emptyList()
        return files.sortedByDescending { it.lastModified() }.map {
            DailyReport(it.name.removeSuffix(".md"), it.readText(Charsets.UTF_8), it.lastModified())
        }
    }

    private fun notifyDailyReady() {
        _reportsTick.value = _reportsTick.value + 1
        val reports = reports()
        val newest = reports.firstOrNull() ?: return
        val firstLine = newest.text.lineSequence().map { it.trim() }
            .firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: t("点开看全文", "Tap to read")
        Notifications.show(app, Notifications.CHANNEL_DAILY, 1000, t("今日简报已生成", "Today's briefing is ready"), firstLine.take(120),
            openDaily = true)
    }

    // --- 用户 Todo（待办页读它；工具那条路走 HostTools，同一个库） ---------------
    fun goals(): List<Goal> = todoDb.goals()
    fun tasks(): List<Task> = todoDb.tasks()
    fun addGoal(title: String, due: String) {
        todoDb.addGoal(title, LocalDate.now().toString(), due)
        TodoBus.bump()
    }
    fun setTaskDone(id: Long, done: Boolean) {
        val t = todoDb.task(id) ?: return
        if (done) {
            AlarmScheduler(app).cancel(id)
            todoDb.setTaskStatus(id, "done", System.currentTimeMillis(), null)
        } else {
            todoDb.setTaskStatus(id, "todo", null, t.nextFireAt)
        }
        // 目标状态跟着步骤走：全部做完 → 收进「已完成」；又勾回来 → 回到进行中
        if (t.goalId != 0L) todoDb.syncGoalStatus(t.goalId)
        TodoBus.bump()
    }

    /** 把一个目标标为完成（进「已完成」桶）/ 重新打开：界面的「完成」「重新打开」按钮，模型用 update_goal。 */
    fun setGoalDone(id: Long, done: Boolean) {
        todoDb.setGoalStatus(id, if (done) "done" else "open")
        TodoBus.bump()
    }

    /** 删掉一个步骤（delete_task）：提醒一并取消，目标状态跟着重算。 */
    fun deleteTask(id: Long) {
        val t = todoDb.task(id) ?: return
        AlarmScheduler(app).cancel(id)
        todoDb.deleteTask(id)
        if (t.goalId != 0L) todoDb.syncGoalStatus(t.goalId)
        TodoBus.bump()
    }

    /** 删掉一个目标连同它的全部步骤（delete_goal）：提醒一并取消。 */
    fun deleteGoal(id: Long) {
        val doomed = todoDb.deleteGoal(id) ?: return
        for (tid in doomed) AlarmScheduler(app).cancel(tid)
        TodoBus.bump()
    }

    // --- 地点偏好（两键反馈） ----------------------------------------------
    fun placesVotes(): Map<String, PlacesStore.Vote> = placesStore.all()
    /** 卡片（#3）：show_places 工具存的结构化结果，带赞/踩；空 = 回退文本解析。 */
    /** #4b：上次日报运行（时间戳, 是否完成）；0 = 还没有记录。 */
    fun dailyLastRun(): Pair<Long, Boolean> = runBlocking { prefs.dailyLastAt() to prefs.dailyLastOk() }

    fun placeCards(): List<PlaceCard> {
        val votes = placesVotes()
        return HostTools.placeCards().map { c ->
            PlaceCard(id = c.name, name = c.name, reason = c.reason, price = c.price, tags = c.tags,
                      vote = votes[c.name]?.vote ?: 0, hours = c.hours, address = c.address)
        }
    }

    fun votePlace(name: String, good: Boolean, reason: String = "") {
        val args = JSONObject().put("id", name).put("good", good).put("reason", reason).toString()
        HostTools.dispatch("like_place", args)
        _reportsTick.value = _reportsTick.value + 1
    }

    /** 测试/调试：发一条本机通知（通知权限的冒烟）。 */
    fun pingNotification() {
        Notifications.show(app, Notifications.CHANNEL_DAILY, 1999, "proJV", t("通知通道正常", "Notification channel is working"))
    }
}
