package com.projv.demo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import android.widget.Toast
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.projv.demo.AppSettings
import com.projv.demo.ChatRow
import com.projv.demo.DailyReport
import com.projv.demo.NavIntent
import com.projv.demo.ProfileId
import com.projv.demo.ProjvEngine
import com.projv.demo.Profiles
import com.projv.demo.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = ProjvPalette.text,
    unfocusedTextColor = ProjvPalette.text,
    focusedBorderColor = ProjvPalette.accent,
    unfocusedBorderColor = ProjvPalette.border,
    cursorColor = ProjvPalette.accent,
    focusedContainerColor = ProjvPalette.childBg,
    unfocusedContainerColor = ProjvPalette.childBg,
    focusedPlaceholderColor = ProjvPalette.textDisabled,
    unfocusedPlaceholderColor = ProjvPalette.textDisabled,
)

@Composable
fun navItemColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = ProjvPalette.accent,
    selectedTextColor = ProjvPalette.accent,
    indicatorColor = ProjvPalette.bubbleUser,
    unselectedIconColor = ProjvPalette.textDisabled,
    unselectedTextColor = ProjvPalette.textDisabled,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjvApp(engine: ProjvEngine) {
    val settings by engine.prefs.flow.collectAsState(initial = AppSettings())
    var tab by remember { mutableStateOf(0) }
    var route by remember { mutableStateOf<String?>(null) }
    var report by remember { mutableStateOf<DailyReport?>(null) }
    var homeDraft by remember { mutableStateOf("") }
    var chatDraft by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { engine.ensureDailyStarted() } }
    val openDaily by NavIntent.openReport.collectAsState()
    LaunchedEffect(openDaily) {
        if (openDaily > 0) {
            val newest = engine.reports().firstOrNull()
            if (newest != null) { report = newest; route = "report" } else { route = null; tab = 1 }
        }
    }

    val tabTitles = listOf("proJV", t("每日简报", "Daily Briefing"), t("想法树洞", "Idea Hollow"), t("好玩的地方", "Places to Go"), t("待办", "To-dos"))
    val title = when (route) {
        "settings" -> t("设置", "Settings")
        "chat" -> t("通用助手", "General Assistant")
        "report" -> t("简报 · ", "Briefing · ") + (report?.name ?: "")
        else -> tabTitles[tab]
    }

    Scaffold(
        containerColor = ProjvPalette.windowBg,
        topBar = {
            TopAppBar(
                title = { Text(title, color = ProjvPalette.text, fontWeight = FontWeight.SemiBold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ProjvPalette.windowBg),
                navigationIcon = {
                    if (route != null) {
                        IconButton(onClick = { route = null; report = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, t("返回", "Back"), tint = ProjvPalette.text)
                        }
                    }
                },
                actions = {
                    if (route == null) {
                        IconButton(onClick = { route = "settings" }) {
                            Icon(Icons.Filled.Settings, t("设置", "Settings"), tint = ProjvPalette.text)
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (route == null) {
                NavigationBar(containerColor = ProjvPalette.menuBarBg) {
                    NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Filled.Home, null) }, label = { Text(t("首页", "Home")) }, colors = navItemColors())
                    NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Filled.WbSunny, null) }, label = { Text(t("简报", "Briefing")) }, colors = navItemColors())
                    NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Icon(Icons.Filled.Lightbulb, null) }, label = { Text(t("树洞", "Hollow")) }, colors = navItemColors())
                    NavigationBarItem(selected = tab == 3, onClick = { tab = 3 }, icon = { Icon(Icons.Filled.Place, null) }, label = { Text(t("地点", "Places")) }, colors = navItemColors())
                    NavigationBarItem(selected = tab == 4, onClick = { tab = 4 }, icon = { Icon(Icons.Filled.Checklist, null) }, label = { Text(t("待办", "To-dos")) }, colors = navItemColors())
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize().background(ProjvPalette.windowBg).consumeWindowInsets(pad).imePadding()) {
            when (route) {
                "settings" -> SettingsScreen(engine, onBack = { route = null })
                "chat" -> ChatScreen(engine, settings, chatDraft, onNewChat = { engine.newChat(ProfileId.General) })
                "report" -> ReportScreen(report?.text ?: "")
                else -> when (tab) {
                    0 -> HomeScreen(settings, homeDraft, { homeDraft = it }, onTab = { tab = it },
                        onOpenChat = { text -> chatDraft = text; homeDraft = ""; route = "chat" })
                    1 -> DailyTab(engine, settings, onOpen = { report = it; route = "report" })
                    2 -> IdeasTab(engine, settings)
                    3 -> PlacesTab(engine, settings)
                    else -> TodoTab(engine) { chatDraft = t("帮我拆解目标：", "Break down a goal for me: "); homeDraft = ""; route = "chat" }
                }
            }
        }
    }
}

@Composable
private fun EntryCard(title: String, subtitle: String, icon: ImageVector, tint: Color, onClick: () -> Unit) {
    Surface(
        color = ProjvPalette.frameBg,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(color = tint.copy(alpha = 0.16f), shape = CircleShape, modifier = Modifier.size(44.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = tint) }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = ProjvPalette.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = ProjvPalette.textDisabled, fontSize = 13.sp)
            }
            Text("›", color = ProjvPalette.textDisabled, fontSize = 22.sp)
        }
    }
}

@Composable
fun HomeScreen(
    settings: AppSettings, draft: String, onDraft: (String) -> Unit,
    onTab: (Int) -> Unit, onOpenChat: (String) -> Unit,
) {
    val kbd = LocalSoftwareKeyboardController.current
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        // Header and cards scroll; the input row stays pinned to the bottom. Without
        // the scroll the keyboard squeezed the column and pushed the input (and its
        // text and send icon) off-screen.
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
        Text(t("今天想做点什么？", "What would you like to do today?"), color = ProjvPalette.mdH1, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            LocalDate.now().toString() + "  ·  " + (if (settings.hasKey) t("模型已就绪", "Model ready") else t("未配置 API Key（到设置里填）", "No API key -- set it in Settings")),
            color = ProjvPalette.textDisabled, fontSize = 13.sp,
        )
        Spacer(Modifier.height(22.dp))
        EntryCard(t("每日简报", "Daily Briefing"), t("只讲你关心的议题 · 每天 ", "Only the topics you follow · daily at ") + settings.dailyTime, Icons.Filled.WbSunny, ProjvPalette.accent) { onTab(1) }
        Spacer(Modifier.height(12.dp))
        EntryCard(t("想法树洞", "Idea Hollow"), t("把一个念头聊清楚，记下结论和路径", "Talk a thought through; keep the conclusion and the path"), Icons.Filled.Lightbulb, ProjvPalette.purple) { onTab(2) }
        Spacer(Modifier.height(12.dp))
        EntryCard(t("好玩的地方", "Places to Go"), t("按你的口味找地方，赞/踩越用越准", "Places that match your taste; likes and dislikes sharpen it"), Icons.Filled.Place, ProjvPalette.tools) { onTab(3) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = draft, onValueChange = onDraft, modifier = Modifier.weight(1f),
                placeholder = { Text(t("聊点什么，或者让我拆解一个目标…", "Say something, or let me break down a goal…")) },
                maxLines = 4, shape = RoundedCornerShape(16.dp), colors = fieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    if (draft.isNotBlank()) { kbd?.hide(); onOpenChat(draft.trim()) }
                }),
            )
            Spacer(Modifier.width(6.dp))
            IconButton(onClick = { if (draft.isNotBlank()) { kbd?.hide(); onOpenChat(draft.trim()) } }) {
                Icon(Icons.Filled.Send, t("发送", "Send"), tint = ProjvPalette.accent)
            }
        }
    }
}

/** 长按复制气泡文本（体验项 #8）。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.copyOnLongPress(text: String): Modifier {
    val clip = LocalClipboardManager.current
    val ctx = LocalContext.current
    return this.combinedClickable(onClick = {}, onLongClick = {
        clip.setText(AnnotatedString(text))
        Toast.makeText(ctx, t("已复制", "Copied"), Toast.LENGTH_SHORT).show()
    })
}

@Composable
fun ChatBubble(row: ChatRow) {
    when (row.role) {
        "user" -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Surface(color = ProjvPalette.bubbleUser, shape = RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp)) {
                Text(row.text, color = ProjvPalette.text, fontSize = 15.sp,
                     modifier = Modifier.padding(12.dp).copyOnLongPress(row.text))
            }
        }
        "assistant" -> if (row.text.isNotBlank()) {
            Surface(
                color = ProjvPalette.bubbleAssistant,
                shape = RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp),
                modifier = Modifier.fillMaxWidth(0.94f).copyOnLongPress(row.text),
            ) { MarkdownText(row.text, Modifier.padding(12.dp)) }
        }
        // Only a quiet name chip: the model reads the tool output, the user does not
        // need raw list_dir / read_file dumps in the conversation.
        "tool" -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Surface(color = ProjvPalette.toolBg, shape = RoundedCornerShape(8.dp)) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Settings, null, tint = ProjvPalette.cyan, modifier = Modifier.size(11.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(Profiles.toolLabel(row.name), color = ProjvPalette.cyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        "system" -> Text(row.text, color = ProjvPalette.textDisabled, fontSize = 12.sp)
        else -> {}
    }
}

@Composable
fun ChatSection(
    engine: ProjvEngine, profile: ProfileId, settings: AppSettings,
    modifier: Modifier = Modifier, placeholderText: String = t("说点什么…", "Say something…"),
    initialDraft: String = "",
) {
    val st by engine.stateFlow(profile).collectAsState()
    val kbd = LocalSoftwareKeyboardController.current
    var draft by remember { mutableStateOf(initialDraft) }
    LaunchedEffect(initialDraft) { if (initialDraft.isNotBlank()) draft = initialDraft }
    LaunchedEffect(profile, settings.hasKey) { withContext(Dispatchers.IO) { engine.open(profile) } }

    val visibleRows = st.rows.filter { it.role != "system" }
    val tail = (if (st.streaming.isNotEmpty()) 1 else 0) + (if (st.busy && st.streaming.isEmpty()) 1 else 0) +
        (if (st.error != null) 1 else 0)
    val total = visibleRows.size + tail
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // 像聊天 App 一样贴底（#9）：reverseLayout 让 index 0 就是最底一行；在底部时跟着
    // 新消息/流式文字走，用户自己往上翻着看历史时不抢滚动。
    LaunchedEffect(visibleRows.size, tail, st.streaming.length) {
        if (listState.firstVisibleItemIndex <= 1) listState.scrollToItem(0)
    }
    Column(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            reverseLayout = true,
            modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // reverseLayout: item 0 在底部，所以顺序是 错误 → 进行中 → 流式气泡 → 空提示 → 消息倒序
            st.error?.let { e -> item { Text(t("出错：", "Error: ") + e, color = ProjvPalette.error, fontSize = 13.sp) } }
            if (st.busy) {
                item {
                    Text(
                        if (st.toolName.isNotBlank()) t("正在", "Running ") + Profiles.toolLabel(st.toolName) + "…" else t("思考中…", "Thinking…"),
                        color = if (st.toolName.isNotBlank()) ProjvPalette.cyan else ProjvPalette.accent,
                        fontSize = 13.sp, modifier = Modifier.padding(8.dp),
                    )
                }
            }
            if (st.streaming.isNotEmpty()) {
                item { ChatBubble(ChatRow(id = -1, role = "assistant", text = st.streaming)) }
            }
            // The transcript also carries the fixed system prompt rows; a chat view shows
            // the conversation, not the prompt (design 08: the system rows are not bubbles).
            if (visibleRows.isEmpty() && !st.busy && st.error == null) {
                item {
                    Text(
                        t("还没有消息，说一句开始吧。", "No messages yet -- say something to start."),
                        color = ProjvPalette.textDisabled, fontSize = 13.sp,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
            items(visibleRows.asReversed()) { row -> ChatBubble(row) }
        }
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = draft, onValueChange = { draft = it }, modifier = Modifier.weight(1f),
                placeholder = { Text(placeholderText) }, maxLines = 4,
                shape = RoundedCornerShape(16.dp), colors = fieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    if (draft.isNotBlank()) {
                        val t = draft.trim(); draft = ""; engine.send(profile, t); kbd?.hide()
                        scope.launch { listState.scrollToItem(0) }
                    }
                }),
            )
            Spacer(Modifier.width(6.dp))
            if (st.busy) {
                IconButton(onClick = { engine.cancel(profile) }) { Icon(Icons.Filled.Stop, t("停止", "Stop"), tint = ProjvPalette.error) }
            } else {
                IconButton(onClick = {
                    if (draft.isNotBlank()) { val t = draft.trim(); draft = ""; engine.send(profile, t); kbd?.hide(); scope.launch { listState.scrollToItem(0) } }
                }) { Icon(Icons.Filled.Send, t("发送", "Send"), tint = ProjvPalette.accent) }
            }
        }
    }
}

@Composable
fun ChatScreen(engine: ProjvEngine, settings: AppSettings, initialDraft: String = "", onNewChat: () -> Unit) {
    // 退出即析构（design 08 0）：离开这一屏就把通用档的 Harness 关掉，回来再按需重建。
    DisposableEffect(Unit) { onDispose { engine.close(ProfileId.General) } }
    // #6 通用助手的会话入口：和树洞的旧想法同一个列表组件（点开续聊、长按删除）；
    // 记忆页同树洞/地点一样读 memory.md。mode: 0=聊天 1=会话 2=记忆。
    var mode by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(t("聊天、拆解目标、设提醒", "Chat, break down goals, set reminders"), color = ProjvPalette.textDisabled, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Surface(color = ProjvPalette.frameBg, shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.clickable { mode = if (mode == 1) 0 else 1 }) {
                Text(if (mode == 1) t("返回聊天", "Back to chat") else t("会话", "Sessions"), color = ProjvPalette.accent, fontSize = 13.sp,
                     modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            }
            Spacer(Modifier.width(8.dp))
            Surface(color = ProjvPalette.frameBg, shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.clickable { mode = if (mode == 2) 0 else 2 }) {
                Text(if (mode == 2) t("返回聊天", "Back to chat") else t("记忆", "Memory"), color = ProjvPalette.accent, fontSize = 13.sp,
                     modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            }
            Spacer(Modifier.width(8.dp))
            Surface(color = ProjvPalette.frameBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.clickable(onClick = onNewChat)) {
                Text(t("新对话", "New chat"), color = ProjvPalette.accent, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
        when (mode) {
            1 -> SessionList(engine, ProfileId.General, t("还没有会话。聊一句，这里就会多一条。", "No sessions yet. Send a message and one will show up here.")) { path ->
                engine.resumeSession(ProfileId.General, path)
                mode = 0
            }
            2 -> MemoryView(engine.memoryText(ProfileId.General))
            else -> ChatSection(engine, ProfileId.General, settings, Modifier.weight(1f), placeholderText = t("说点什么，或者让我拆解一个目标…", "Say something, or let me break down a goal…"), initialDraft = initialDraft)
        }
    }
}
