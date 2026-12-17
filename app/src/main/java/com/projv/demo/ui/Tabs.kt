package com.projv.demo.ui

import android.Manifest
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projv.demo.AppSettings
import com.projv.demo.DailyReport
import com.projv.demo.Goal
import com.projv.demo.LocationProvider
import com.projv.demo.Lang
import com.projv.demo.t
import com.projv.demo.PlaceCard
import com.projv.demo.PlacesStore
import com.projv.demo.ProfileId
import com.projv.demo.Recurrence
import com.projv.demo.ProjvEngine
import com.projv.demo.SessionInfo
import com.projv.demo.Task
import com.projv.demo.TodoBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun fmtMillis(ms: Long): String =
    if (ms <= 0) "" else SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ms))

@Composable
private fun SectionTab(selected: Boolean, label: String, onClick: () -> Unit) {
    Tab(selected = selected, onClick = onClick, text = { Text(label, fontSize = 14.sp) })
}

// --- 想法树洞 ---------------------------------------------------------------

@Composable
fun IdeasTab(engine: ProjvEngine, settings: AppSettings) {
    DisposableEffect(Unit) { onDispose { engine.close(ProfileId.Ideas) } }
    var seg by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = seg, containerColor = ProjvPalette.windowBg, contentColor = ProjvPalette.accent) {
            SectionTab(seg == 0, t("聊一聊", "Chat")) { seg = 0 }
            SectionTab(seg == 1, t("旧想法", "Past ideas")) { seg = 1 }
            SectionTab(seg == 2, t("记忆", "Memory")) { seg = 2 }
        }
        when (seg) {
            0 -> ChatSection(engine, ProfileId.Ideas, settings, Modifier.weight(1f), t("说说你还没成形的想法…", "Share a thought that has not taken shape yet…"))
            1 -> OldIdeasList(engine) { path -> engine.resumeSession(ProfileId.Ideas, path); seg = 0 }
            else -> MemoryView(engine.memoryText(ProfileId.Ideas))
        }
    }
}

@Composable
fun OldIdeasList(engine: ProjvEngine, onResume: (String) -> Unit) =
    SessionList(engine, ProfileId.Ideas, t("还没有旧想法。聊完一段，这里就会多一条。", "No past ideas yet. After a conversation, one shows up here."), onResume)

/**
 * 会话列表（#6 通用入口 / #7 长按删除）：点开续聊，长按删除（弹确认）。
 * 树洞的「旧想法」和通用助手的「会话」是同一个组件。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SessionList(engine: ProjvEngine, profile: ProfileId, emptyText: String, onResume: (String) -> Unit) {
    var items by remember { mutableStateOf(listOf<SessionInfo>()) }
    var pending by remember { mutableStateOf<SessionInfo?>(null) }
    val scope = rememberCoroutineScope()
    suspend fun reload() {
        items = withContext(Dispatchers.IO) {
            engine.open(profile)
            engine.sessions(profile)
        }
    }
    LaunchedEffect(Unit) { reload() }
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(emptyText, color = ProjvPalette.textDisabled, fontSize = 14.sp)
        }
    } else {
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items) { s ->
                Surface(
                    color = ProjvPalette.frameBg, shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().combinedClickable(
                        onClick = { onResume(s.path) },
                        onLongClick = { pending = s },
                    ),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(s.title.ifBlank { t("（未命名）", "(untitled)") }, color = ProjvPalette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(3.dp))
                        Text(fmtMillis(s.updatedAt) + t(" · 点开继续聊 · 长按删除", " · tap to continue · long-press to delete"), color = ProjvPalette.textDisabled, fontSize = 12.sp)
                    }
                }
            }
        }
    }
    pending?.let { s ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(t("删除这个会话？", "Delete this session?")) },
            text = { Text(t("“" + s.title.ifBlank { "未命名" } + "” 的聊天记录会从手机上删掉，无法恢复。",
                            "\"" + s.title.ifBlank { "Untitled" } + "\" will be deleted from this phone and cannot be recovered.")) },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    scope.launch {
                        withContext(Dispatchers.IO) { engine.deleteSession(profile, s.path) }
                        reload()
                    }
                }) { Text(t("删除", "Delete"), color = ProjvPalette.error) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(t("取消", "Cancel")) } },
        )
    }
}

@Composable
fun MemoryView(text: String) {
    val body = text.ifBlank { t("# Memory\n\n（还没有记下任何东西）", "# Memory\n\n(Nothing recorded yet)") }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp)) {
        item { MarkdownText(body) }
    }
}

// --- 好玩的地方 -------------------------------------------------------------

/**
 * 从助手的回复里认卡片。两种写法都认：
 *   1. 列表行内联："- **名字** — 理由 #标签 人均¥88"；
 *   2. 模型实际写法：编号/粗体的标题行 "**名字**（地址）"，后面跟着理由段和一行 "标签：甲 · 乙"。
 */
fun parsePlaceCards(text: String, votes: Map<String, PlacesStore.Vote>): List<PlaceCard> {
    val out = ArrayList<PlaceCard>()
    val lines = text.lines()
    val boldHead = Regex("^\\s*(?:[-*]\\s+|\\d+[.、)]\\s+)?\\*\\*(.+?)\\*\\*\\s*(.*)$")
    val listItem = Regex("^\\s*(?:[-*]\\s+|\\d+[.、)]\\s+)(.+)$")
    val prefix = Regex("^\\s*(?:[-*]\\s+|\\d+[.、)]\\s+)")

    fun isBoundary(idx: Int): Boolean =
        boldHead.matchEntire(lines[idx]) != null || listItem.matchEntire(lines[idx]) != null

    var i = 0
    while (i < lines.size && out.size < 6) {
        if (!isBoundary(i)) {
            i++
            continue
        }
        var name = ""
        var rest = ""
        var fromList = false
        val h = boldHead.matchEntire(lines[i])
        if (h != null) {
            name = h.groupValues[1].trim()
            rest = h.groupValues[2].trim()
            fromList = prefix.containsMatchIn(lines[i])
        } else {
            val b = listItem.matchEntire(lines[i])
            val body0 = b?.groupValues?.get(1)?.trim() ?: ""
            if (body0.isNotEmpty()) {
                var sep = body0.indexOfAny(charArrayOf('：', ':', '—', '－'))
                var sepLen = 1
                val dash = body0.indexOf(" - ")
                if (dash > 0 && (sep < 0 || dash < sep)) {
                    sep = dash
                    sepLen = 3
                }
                if (sep > 0) {
                    name = body0.substring(0, sep).trim()
                    rest = body0.substring(sep + sepLen).trim()
                } else {
                    name = body0.take(24)
                    rest = body0
                }
                fromList = true
            }
        }
        if (name.isEmpty()) {
            i++
            continue
        }

        // 标题之后的细节行，直到下一个列表项/粗体标题
        var j = i + 1
        val details = ArrayList<String>()
        while (j < lines.size && !isBoundary(j)) {
            val line = lines[j].trim()
            if (line.isNotEmpty()) details.add(line)
            j++
        }

        // 「标签：」可能单独成行，也可能接在某段话的末尾（模型两种写法都出现过）。
        val tagLine = details.firstOrNull { it.contains("标签：") || it.contains("标签:") }
        val tagSource = tagLine?.let { line ->
            when {
                line.contains("标签：") -> line.substringAfter("标签：")
                line.contains("标签:") -> line.substringAfter("标签:")
                else -> ""
            }
        } ?: ""
        val cleaned = details.map { d ->
            val cut = listOf(d.indexOf("标签："), d.indexOf("标签:")).filter { it >= 0 }.minOrNull() ?: -1
            if (cut >= 0) d.substring(0, cut).trim() else d
        }.filter { it.isNotEmpty() }
        val prose = cleaned.joinToString(" ")
        val body = listOf(rest, prose).filter { it.isNotBlank() }.joinToString(" ")
        if ((fromList || tagSource.isNotBlank()) && (body.isNotBlank() || tagSource.isNotBlank())) {
            val tags = ArrayList<String>()
            tagSource.split('·', '、', '/', '，', ',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { tags.add(it) }
            Regex("#([^\\s#]+)").findAll(body).forEach { tags.add(it.groupValues[1]) }
            val price = Regex("(¥\\s*\\d+(?:\\s*[~～–-]\\s*\\d+)?|人均\\s*约?\\s*¥?\\s*\\d+(?:\\s*[~～–-]\\s*\\d+)?|人均[^，。，（(\\s]*)").find(body)?.value ?: ""
            val reason = body.replace(Regex("#([^\\s#]+)"), "").replace(price, "").trim().trim('，', ',', '。', ' ')
            out.add(
                PlaceCard(
                    id = name, name = name, reason = reason.ifBlank { rest }, price = price,
                    tags = tags.distinct(), vote = votes[name]?.vote ?: 0,
                )
            )
        }
        i = if (j > i) j else i + 1
    }
    return out
}

/**
 * 营业状态：按 "HH:MM-HH:MM"（可多个时段、跨午夜如 17:00-02:00）、"24小时/全天" 判断现在是否营业。
 * true=营业中、false=已打烊、null=看不出（不显示徽标）。
 */
fun placeOpenStatus(hours: String, nowMin: Int = java.util.Calendar.getInstance().let {
    it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE)
}): Boolean? {
    val h = hours.trim()
    if (h.isEmpty()) return null
    if (h.contains("24小时") || h.contains("全天")) return true
    val re = Regex("(\\d{1,2})[:：](\\d{2})\\s*(?:-|–|—|~|～|至|到)\\s*(\\d{1,2})[:：](\\d{2})")
    val ranges = re.findAll(h).map { m ->
        val s = m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()
        val e = m.groupValues[3].toInt() * 60 + m.groupValues[4].toInt()
        s to e
    }.toList()
    if (ranges.isEmpty()) return null
    for ((s, e) in ranges) {
        if (e <= s) { if (nowMin >= s || nowMin < e) return true } // 跨午夜
        else if (nowMin in s until e) return true
    }
    return false
}

@Composable
fun PlaceCardView(card: PlaceCard, onVote: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val open = remember(card.hours) { placeOpenStatus(card.hours) }
    Surface(color = ProjvPalette.frameBg, shape = RoundedCornerShape(16.dp), modifier = Modifier.width(250.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(card.name, color = ProjvPalette.mdH1, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (open != null || card.hours.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (open != null) {
                        val tint = if (open) ProjvPalette.done else ProjvPalette.textDisabled
                        Surface(color = tint.copy(alpha = 0.18f), shape = RoundedCornerShape(6.dp)) {
                            Text(if (open) t("营业中", "Open now") else t("已打烊", "Closed"), color = tint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                        }
                        if (card.hours.isNotBlank()) Spacer(Modifier.width(6.dp))
                    }
                    if (card.hours.isNotBlank()) Text(card.hours, color = ProjvPalette.textDisabled, fontSize = 11.sp)
                }
            }
            if (card.address.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(card.address, color = ProjvPalette.textDisabled, fontSize = 11.sp, maxLines = 2)
            }
            Spacer(Modifier.height(4.dp))
            Text(card.reason, color = ProjvPalette.text, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 4)
            if (card.price.isNotBlank() || card.tags.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    (listOf(card.price) + card.tags.map { "#" + it }).filter { it.isNotBlank() }.joinToString("  "),
                    color = ProjvPalette.cyan, fontSize = 12.sp,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                VoteChip(Icons.Filled.ThumbUp, t("喜欢", "Like"), card.vote == 1, ProjvPalette.done) { onVote(true) }
                Spacer(Modifier.width(8.dp))
                VoteChip(Icons.Filled.ThumbDown, t("不喜欢", "Dislike"), card.vote == -1, ProjvPalette.error) { onVote(false) }
                Spacer(Modifier.weight(1f))
                Surface(color = ProjvPalette.childBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.clickable {
                    val q = Uri.encode((card.name + " " + card.address).trim())
                    try {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q")))
                    } catch (t: Throwable) {
                        try {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://uri.amap.com/search?keyword=$q")))
                        } catch (t2: Throwable) {
                        }
                    }
                }) {
                    Text(t("在地图里看", "View on map"), color = ProjvPalette.accent, fontSize = 12.sp,
                         modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun VoteChip(icon: ImageVector, desc: String, active: Boolean, tint: Color, onClick: () -> Unit) {
    Surface(
        color = if (active) tint.copy(alpha = 0.22f) else ProjvPalette.childBg,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Icon(
            icon, contentDescription = desc,
            tint = if (active) tint else ProjvPalette.textDisabled,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).size(20.dp),
        )
    }
}

@Composable
fun PlacesTab(engine: ProjvEngine, settings: AppSettings) {
    DisposableEffect(Unit) { onDispose { engine.close(ProfileId.Places) } }
    var seg by remember { mutableStateOf(0) }
    val st by engine.stateFlow(ProfileId.Places).collectAsState()
    var votesTick by remember { mutableStateOf(0) }
    val votes = remember(votesTick) { engine.placesVotes() }
    val lastAssistant = st.rows.lastOrNull { it.role == "assistant" && it.text.isNotBlank() }?.text ?: ""
    // #3：卡片优先读 show_places 工具写进 store 的结构化结果；还没有才回退到文本解析。
    val cards = remember(lastAssistant, votes) {
        engine.placeCards().ifEmpty { parsePlaceCards(lastAssistant, votes) }
    }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = seg, containerColor = ProjvPalette.windowBg, contentColor = ProjvPalette.accent) {
            SectionTab(seg == 0, t("找地方", "Find places")) { seg = 0 }
            SectionTab(seg == 1, t("记忆", "Memory")) { seg = 1 }
        }
        if (seg == 1) {
            MemoryView(engine.memoryText(ProfileId.Places))
            return@Column
        }
        // 位置：系统 LocationManager，不依赖 Play 服务。拿到后关闭这一档的实例，下一次
        // 发送时按带 [LOCATION] 块的新配置重建（构造即注入，不走运行时 setter）。
        // 位置只用「灯 + 图标 + 一句话」表示；经纬度只进给模型的 [LOCATION] 块，不摆在脸上。
        val ctx = LocalContext.current
        var locFixed by remember { mutableStateOf(LocationProvider.summary != null) }
        var relocate by remember { mutableStateOf(false) }
        val onLocated: (String?) -> Unit = { s ->
            locFixed = s != null
            // 一轮对话进行中不拆实例（拆 = 取消这一轮 + 等 worker + 销毁）：等它结束再关，
            // 下一次发送才会按带新 [LOCATION] 块的配置重建。
            if (st.busy) relocate = true else engine.close(ProfileId.Places)
        }
        LaunchedEffect(st.busy, relocate) {
            if (!st.busy && relocate) {
                relocate = false
                engine.close(ProfileId.Places)
            }
        }
        val permLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { granted ->
            if (granted.values.any { it }) LocationProvider.refresh(ctx, onLocated) else locFixed = false
        }
        LaunchedEffect(Unit) {
            if (LocationProvider.hasPermission(ctx)) LocationProvider.refresh(ctx, onLocated)
        }
        val hasPerm = LocationProvider.hasPermission(ctx)
        val dotColor = when {
            locFixed -> ProjvPalette.done
            !hasPerm -> ProjvPalette.textDisabled
            else -> ProjvPalette.warn
        }
        val locLabel = when {
            locFixed -> t("已定位 · 推荐会参考附近", "Located · suggestions use nearby")
            !hasPerm -> t("未定位 · 开启后推荐附近", "Not located · enable to suggest nearby")
            else -> t("未定位", "Not located")
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).background(dotColor, CircleShape))
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Filled.MyLocation, null, tint = dotColor, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(locLabel, color = ProjvPalette.textDisabled, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1)
            Surface(
                color = ProjvPalette.frameBg, shape = RoundedCornerShape(10.dp),
                modifier = Modifier.clickable {
                    if (LocationProvider.hasPermission(ctx)) LocationProvider.refresh(ctx, onLocated)
                    else permLauncher.launch(
                        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                    )
                },
            ) {
                Text(
                    if (hasPerm) t("更新", "Refresh") else t("开启", "Enable"),
                    color = ProjvPalette.accent, fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        if (cards.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(cards, key = { it.id }) { c ->
                    PlaceCardView(c) { good -> engine.votePlace(c.name, good, c.reason); votesTick++ }
                }
            }
        }
        ChatSection(engine, ProfileId.Places, settings, Modifier.weight(1f), t("想找什么样的地方？", "What kind of place are you looking for?"))
    }
}

// --- 每日简报 ---------------------------------------------------------------

@Composable
fun DailyTab(engine: ProjvEngine, settings: AppSettings, onOpen: (DailyReport) -> Unit) {
    val st by engine.stateFlow(ProfileId.Daily).collectAsState()
    val tick by engine.reportsTick.collectAsState()
    var reports by remember { mutableStateOf(engine.reports()) }
    LaunchedEffect(tick, st.turnCompletedAt) { reports = engine.reports() }
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Surface(color = ProjvPalette.frameBg, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(t("每天 ", "Every day at ") + settings.dailyTime + t(" 自动写一份简报", " · auto-written briefing"), color = ProjvPalette.text, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (settings.topics.isBlank()) t("还没有设置关注议题 —— 到设置里填上。", "No topics set yet -- add them in Settings.") else t("议题：", "Topics: ") + settings.topics,
                    color = ProjvPalette.textDisabled, fontSize = 13.sp, maxLines = 3,
                )
                Spacer(Modifier.height(4.dp))
                // #4b：只显示「上次运行：时间 完成/未完成」，不带失败原因。
                val last = remember(st.turnCompletedAt, tick) { engine.dailyLastRun() }
                Text(
                    if (last.first == 0L) t("上次运行：还没有", "Last run: never")
                    else t("上次运行：", "Last run: ") + fmtMillis(last.first) + (if (last.second) t(" 完成", " · done") else t(" 未完成", " · not done")),
                    color = ProjvPalette.textDisabled, fontSize = 12.sp,
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = ProjvPalette.accent.copy(alpha = 0.18f), shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.clickable { engine.runDailyNow() },
                    ) {
                        Text(
                            if (st.busy) t("正在写…", "Writing…") else t("立即生成", "Generate now"), color = ProjvPalette.accent,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    if (!settings.hasKey) Text(t("先配置 API Key", "Set your API key first"), color = ProjvPalette.warn, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (reports.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(t("还没有简报", "No briefing yet"), color = ProjvPalette.textDisabled, fontSize = 14.sp)
            }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(reports) { r ->
                    Surface(
                        color = ProjvPalette.frameBg, shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().clickable { onOpen(r) },
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(r.name, color = ProjvPalette.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                r.text.lines().firstOrNull { it.isNotBlank() && !it.startsWith("#") } ?: "",
                                color = ProjvPalette.text, fontSize = 13.sp, maxLines = 2,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReportScreen(text: String) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp)) {
        item { MarkdownText(text) }
    }
}

// --- 用户待办 ---------------------------------------------------------------

@Composable
private fun TaskRow(task: Task, onToggle: (Boolean) -> Unit) {
    val done = task.status == "done"
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = done, onCheckedChange = { onToggle(it) },
            colors = CheckboxDefaults.colors(
                checkedColor = ProjvPalette.done,
                uncheckedColor = ProjvPalette.textDisabled,
                checkmarkColor = ProjvPalette.windowBg,
            ),
        )
        Column(Modifier.weight(1f)) {
            Text(task.title, color = if (done) ProjvPalette.textDisabled else ProjvPalette.text, fontSize = 14.sp)
            val bits = ArrayList<String>()
            if (task.dueDate.isNotBlank()) bits.add(t("截止 ", "Due ") + task.dueDate)
            if (task.scheduled && task.nextFireAt != null) {
                bits.add(t("提醒 ", "Remind ") + task.scheduleAt + (if (task.repeat != "none") " · " + task.repeat else ""))
            }
            if (bits.isNotEmpty()) Text(bits.joinToString(" · "), color = ProjvPalette.textDisabled, fontSize = 12.sp)
        }
    }
}

@Composable
private fun GoalCard(
    g: Goal, tasks: List<Task>, archived: Boolean = false,
    onToggle: (Task, Boolean) -> Unit, onArchive: (Boolean) -> Unit,
) {
    Surface(color = ProjvPalette.frameBg, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    g.title, color = if (archived) ProjvPalette.textDisabled else ProjvPalette.mdH1,
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                )
                Surface(
                    color = ProjvPalette.childBg, shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.clickable { onArchive(!archived) },
                ) {
                    Text(
                        if (archived) t("重新打开", "Reopen") else t("完成", "Done"),
                        color = if (archived) ProjvPalette.accent else ProjvPalette.textDisabled, fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            if (g.dueDate.isNotBlank()) Text(t("截止 ", "Due ") + g.dueDate, color = ProjvPalette.textDisabled, fontSize = 12.sp)
            for (task in tasks) TaskRow(task) { done -> onToggle(task, done) }
        }
    }
}

@Composable
fun TodoTab(engine: ProjvEngine, onBreakdown: () -> Unit = {}) {
    val tick by TodoBus.tick.collectAsState()
    var goals by remember { mutableStateOf(engine.goals()) }
    var tasks by remember { mutableStateOf(engine.tasks()) }
    var adding by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var due by remember { mutableStateOf("") }
    var showDone by remember { mutableStateOf(false) }
    LaunchedEffect(tick) { goals = engine.goals(); tasks = engine.tasks() }
    // 进行中的目标在主列表；做完的（全部步骤完成，或被「完成」/update_goal 标过）收进「已完成」折叠区
    val activeGoals = goals.filter { it.status != "done" }
    val doneGoals = goals.filter { it.status == "done" }

    Box(Modifier.fillMaxSize()) {
        if (goals.isEmpty() && tasks.isEmpty()) {
            Text(
                t("还没有待办。在通用助手里说「我要做 X」，它会拆成一个目标和几步；或者点右下角自己加。", "No to-dos yet. In the General Assistant say \"I want to do X\" and it turns into a goal plus a few steps -- or tap the button at the bottom right to add one yourself."),
                color = ProjvPalette.textDisabled, fontSize = 14.sp,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
        }
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Surface(
                        color = ProjvPalette.frameBg, shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.clickable { onBreakdown() },
                    ) {
                        Text(
                            t("让助手拆解目标 ›", "Ask the assistant to break it down ›"), color = ProjvPalette.accent, fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            items(activeGoals, key = { it.id }) { g ->
                GoalCard(g, tasks.filter { it.goalId == g.id },
                    onToggle = { task, done -> engine.setTaskDone(task.id, done) },
                    onArchive = { done -> engine.setGoalDone(g.id, done) })
            }
            val standalone = tasks.filter { it.goalId == 0L }
            if (standalone.isNotEmpty()) {
                item { Text(t("提醒", "Reminders"), color = ProjvPalette.textDisabled, fontSize = 12.sp) }
                items(standalone, key = { it.id }) { t ->
                    Surface(color = ProjvPalette.frameBg, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 8.dp)) {
                            TaskRow(t) { done -> engine.setTaskDone(t.id, done) }
                        }
                    }
                }
            }
            // 已完成的目标：收进一个折叠的桶，点开还能翻看；「重新打开」或把步骤勾回来就回到上面
            if (doneGoals.isNotEmpty()) {
                item {
                    Row(
                        Modifier.fillMaxWidth().clickable { showDone = !showDone },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            t("已完成", "Completed") + " · " + doneGoals.size + (if (showDone) " ▾" else " ▸"),
                            color = ProjvPalette.textDisabled, fontSize = 13.sp,
                        )
                    }
                }
                if (showDone) {
                    items(doneGoals, key = { it.id }) { g ->
                        GoalCard(g, tasks.filter { it.goalId == g.id }, archived = true,
                            onToggle = { task, done -> engine.setTaskDone(task.id, done) },
                            onArchive = { done -> engine.setGoalDone(g.id, done) })
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = { adding = true },
            containerColor = ProjvPalette.accent, contentColor = ProjvPalette.windowBg,
            modifier = Modifier.align(Alignment.BottomEnd).padding(18.dp),
        ) { Icon(Icons.Filled.Add, t("添加目标", "Add goal")) }
    }

    if (adding) {
        AlertDialog(
            onDismissRequest = { adding = false },
            containerColor = ProjvPalette.frameBg,
            title = { Text(t("新目标", "New goal"), color = ProjvPalette.text) },
            text = {
                Column {
                    OutlinedTextField(title, { title = it }, placeholder = { Text(t("目标标题", "Goal title")) }, colors = fieldColors(), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(due, { due = it }, placeholder = { Text(t("截止日期 yyyy-MM-dd（可空）", "Due date yyyy-MM-dd (optional)")) }, colors = fieldColors(), modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (title.isNotBlank()) engine.addGoal(title.trim(), due.trim())
                    title = ""; due = ""; adding = false
                }) { Text(t("添加", "Add"), color = ProjvPalette.accent) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(t("取消", "Cancel"), color = ProjvPalette.textDisabled) } },
        )
    }
}

// --- 设置 -------------------------------------------------------------------

/** 模型下拉：默认（引擎的 deepseek-flash）与 proJV 里出现过的几个 id。 */
private fun modelOptions(): List<Pair<String, String>> = listOf(
    "" to t("默认（deepseek-flash）", "Default (deepseek-flash)"),
    "deepseek-flash" to "deepseek-flash",
    "deepseek-v4-flash" to "deepseek-v4-flash",
    "deepseek-v4-pro" to "deepseek-v4-pro",
)

@Composable
private fun ModelDropdown(model: String, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = modelOptions().firstOrNull { it.first == model }?.second ?: model
    Box {
        Surface(
            color = ProjvPalette.childBg, shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().clickable { open = true },
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = ProjvPalette.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Icon(Icons.Filled.ArrowDropDown, t("展开模型列表", "Show model list"), tint = ProjvPalette.textDisabled)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            modelOptions().forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text(text, color = if (value == model) ProjvPalette.accent else ProjvPalette.text) },
                    onClick = { onChange(value); open = false },
                )
            }
        }
    }
}

/** 时间控件：点开是 Material3 的时钟盘 + 24 小时制；确定后写回 HH:MM。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeField(time: String, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val hm = Recurrence.parseHm(time)
    Surface(
        color = ProjvPalette.childBg, shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().clickable { open = true },
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Schedule, null, tint = ProjvPalette.accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(time.ifBlank { "08:00" }, color = ProjvPalette.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Text(t("点我改时间", "Tap to change the time"), color = ProjvPalette.textDisabled, fontSize = 12.sp)
        }
    }
    if (open) {
        val state = rememberTimePickerState(initialHour = hm?.hour ?: 8, initialMinute = hm?.minute ?: 0, is24Hour = true)
        AlertDialog(
            onDismissRequest = { open = false },
            containerColor = ProjvPalette.frameBg,
            title = { Text(t("简报推送时间", "Briefing delivery time"), color = ProjvPalette.text) },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(onClick = {
                    onChange("%02d:%02d".format(state.hour, state.minute)); open = false
                }) { Text(t("确定", "OK"), color = ProjvPalette.accent) }
            },
            dismissButton = {
                TextButton(onClick = { open = false }) { Text(t("取消", "Cancel"), color = ProjvPalette.textDisabled) }
            },
        )
    }
}

@Composable
fun SettingsScreen(engine: ProjvEngine, onBack: () -> Unit) {
    val settings by engine.prefs.flow.collectAsState(initial = AppSettings())
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf("") }
    var model by remember(settings.model) { mutableStateOf(settings.model) }
    var topics by remember(settings.topics) { mutableStateOf(settings.topics) }
    var time by remember(settings.dailyTime) { mutableStateOf(settings.dailyTime) }
    var msg by remember { mutableStateOf("") }
    val ctx = LocalContext.current

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 语言：跟随系统 / 中文 / English；改完重建 Activity，整界面按新语言重画。
        var langPref by remember { mutableStateOf(Lang.pref(ctx)) }
        Text(t("语言", "Language"), color = ProjvPalette.textDisabled, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("" to t("跟随系统", "System"), "zh" to "中文", "en" to "English").forEach { (v, label) ->
                val on = langPref == v
                Surface(
                    color = if (on) ProjvPalette.accent.copy(alpha = 0.22f) else ProjvPalette.childBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.clickable {
                        langPref = v
                        Lang.setPref(ctx, v)
                        (ctx as? android.app.Activity)?.recreate()
                    },
                ) {
                    Text(label, color = if (on) ProjvPalette.accent else ProjvPalette.text, fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }
        }
        Text("API Key", color = ProjvPalette.textDisabled, fontSize = 13.sp)
        OutlinedTextField(
            value = key, onValueChange = { key = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text(if (settings.hasKey) t("已保存（Keystore 加密）· 输入新的可覆盖", "Saved (Keystore-encrypted) · type a new one to replace") else "sk-…") },
            visualTransformation = PasswordVisualTransformation(), colors = fieldColors(),
        )
        Text(t("模型", "Model"), color = ProjvPalette.textDisabled, fontSize = 13.sp)
        ModelDropdown(model) { model = it }
        Text(t("每日简报的关注议题", "Topics for the daily briefing"), color = ProjvPalette.textDisabled, fontSize = 13.sp)
        OutlinedTextField(topics, { topics = it }, placeholder = { Text(t("例如：国产大模型、本地推理、独立游戏", "e.g. LLM releases, local inference, indie games")) }, maxLines = 3, colors = fieldColors(), modifier = Modifier.fillMaxWidth())
        Text(t("简报推送时间", "Briefing delivery time"), color = ProjvPalette.textDisabled, fontSize = 13.sp)
        TimeField(time) { time = it }

        // 常驻后台（默认开，无开关）：App 启动即起前台服务 + 低优先级常驻通知。
        // 这里只给说明和两个系统白名单入口（电池优化 / 自启动）。
        Surface(color = ProjvPalette.childBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(t("常驻后台 · 已开启", "Background service · on"), color = ProjvPalette.text, fontSize = 15.sp)
                Spacer(Modifier.height(2.dp))
                Text(
                    t("前台服务 + 常驻通知：日报调度器与提醒在后台不被冻结。若系统仍清理，请加入电池优化白名单并允许自启动。", "Foreground service + persistent notification keep the briefing scheduler and reminders from being frozen. If the system still clears the app, allow battery-optimisation exemption and autostart."),
                    color = ProjvPalette.textDisabled, fontSize = 12.sp, lineHeight = 16.sp,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { openBatteryWhitelist(ctx) }) {
                        Text(t("电池优化白名单", "Battery optimisation list"), color = ProjvPalette.accent, fontSize = 12.sp)
                    }
                    TextButton(onClick = { openAutostart(ctx) }) {
                        Text(t("自启动设置", "Autostart settings"), color = ProjvPalette.accent, fontSize = 12.sp)
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = {
                scope.launch {
                    if (key.isNotBlank()) { engine.prefs.saveKey(key); key = "" }
                    engine.prefs.setModel(model)
                    engine.prefs.setTopics(topics)
                    engine.prefs.setDailyTime(time)
                    msg = t("已保存", "Saved")
                    withContext(Dispatchers.IO) { engine.applySettings() }
                }
            }) { Text(t("保存", "Save")) }
            Spacer(Modifier.width(10.dp))
            if (msg.isNotBlank()) Text(msg, color = ProjvPalette.done, fontSize = 13.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = {
                scope.launch {
                    engine.prefs.clearKey()
                    msg = t("已清除 Key", "Key cleared")
                    withContext(Dispatchers.IO) { engine.applySettings() }
                }
            }) { Text(t("清除 Key", "Clear key"), color = ProjvPalette.warn) }
            TextButton(onClick = { engine.pingNotification() }) { Text(t("发一条测试通知", "Send a test notification"), color = ProjvPalette.accent) }
        }
        Text(
            t("Key 用 Android Keystore 的 AES-GCM 主密钥加密后存 DataStore；备份与设备迁移已排除。\n", "The key is encrypted with an AES-GCM master key in Android Keystore and kept in DataStore; backup and device transfer are excluded.\n") +
                t("会话库、记忆与简报都在应用私有目录里，卸载即清。", "Session databases, memory and briefings live in the app's private directory and are removed on uninstall."),
            color = ProjvPalette.textDisabled, fontSize = 12.sp, lineHeight = 18.sp,
        )
    }
}

/** 电池优化白名单：系统弹窗；拿不到就退到设置列表页。 */
private fun openBatteryWhitelist(ctx: Context) {
    try {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!pm.isIgnoringBatteryOptimizations(ctx.packageName)) {
            val i = Intent(
                android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:" + ctx.packageName),
            )
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
            return
        }
    } catch (t: Throwable) {
    }
    try {
        val i = Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    } catch (t: Throwable) {
    }
}

/** 小米的自启动管理页；其他 ROM 退到应用详情。 */
private fun openAutostart(ctx: Context) {
    try {
        val i = Intent()
        i.component = android.content.ComponentName(
            "com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"
        )
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        return
    } catch (t: Throwable) {
    }
    try {
        val i = Intent(
            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:" + ctx.packageName),
        )
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    } catch (t: Throwable) {
    }
}
