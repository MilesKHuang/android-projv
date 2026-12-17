package com.projv.demo

/**
 * 档 = 一个实例的构造配置（design 08 2.1 / 2.2）：role + memoryFile + memoryPrompt +
 * sessionsDir + maxTokens + reasoningEffort。构造即隔离，没有运行时 setter。
 * 标题/副标题/工具名/记忆提示词都走 t(zh, en)（Lang.kt）——不在 enum 构造参数里求值
 * （那会在 Lang.init 之前定死），所以做成 getter。
 */
enum class ProfileId(val key: String) {
    Daily("daily"),
    Ideas("ideas"),
    Places("places"),
    General("general");

    val title: String
        get() = when (this) {
            Daily -> t("每日简报", "Daily Briefing")
            Ideas -> t("想法树洞", "Idea Hollow")
            Places -> t("好玩的地方", "Places to Go")
            General -> t("通用", "General")
        }

    val subtitle: String
        get() = when (this) {
            Daily -> t("只讲你关心的议题", "Only the topics you follow")
            Ideas -> t("把一个念头聊清楚", "Talk a thought through")
            Places -> t("按你的口味找地方", "Find places that match your taste")
            General -> t("聊天、拆解目标、设提醒", "Chat, break down goals, set reminders")
        }
}

object Profiles {

    /** 每档的 memory 提示词（design 08 附录 B）；空串 = SDK 内置。中文 / 英文两份。 */
    private val IDEAS_MEMORY_PROMPT_ZH = """
        [MEMORY] 用户想清楚过的想法（跨会话）。用 update_memory 写：section=profile|doing|achievement，action=append（加一条）或 replace（重写整节）；每条一行、用用户自己的话、≤120 字，不记项目结构、文件清单、代码。
        - Profile（≤10 条）：他思考时的偏好（爱举例还是先抽象、对风险的容忍度等）。
        - Doing（≤7 条）：最近在琢磨的题目。
        - Achievement（≤10 条）：想清楚并接受的结论 + 路径（最初想法、改变了它的问题、排除了什么、为什么）。
        非必要不读/写文件、不列目录；不要向用户提文件、路径或工具。
    """.trimIndent()

    private val IDEAS_MEMORY_PROMPT_EN = """
        [MEMORY] Ideas the user has thought through (cross-session). Write with update_memory: section=profile|doing|achievement, action=append (add one item) or replace (rewrite the section); one line per item, in the user's own words, <=120 chars, no project structure, file lists or code.
        - Profile (<=10): how they like to think (examples first or abstract first, tolerance for risk, ...).
        - Doing (<=7): what they are mulling over lately.
        - Achievement (<=10): conclusions they reached and accepted + the path (first idea, the questions that changed it, what was ruled out, why).
        Do not read/write files, list directories or search files unless necessary; never mention files, paths or tools to the user.
    """.trimIndent()

    private val PLACES_MEMORY_PROMPT_ZH = """
        [MEMORY] 用户对地点的偏好（跨会话）。用 update_memory 写：section=profile|doing|achievement，action=append（加一条）或 replace（重写整节）；每条一行、≤120 字，只记倾向与理由、不复述搜索原文。用户提到口味或想找的场景时，顺手记到 Profile / Doing。
        - Profile（≤10 条）：长期口味——爱吃什么、价位、安静/热闹、适合几人、忌口。
        - Doing（≤7 条）：最近想找的类型或场景（如「晚上想吃清淡的夜宵」）。
        - Achievement（≤10 条）：采纳过的地方与理由、👍/👎 的原因（like_place 会自动记一条，别重复）。
        位置和偏好上下文里已经给了：直接搜索并用 show_places 出卡片；非必要不读/写文件、不列目录；不要向用户提文件、路径或工具。
    """.trimIndent()

    private val PLACES_MEMORY_PROMPT_EN = """
        [MEMORY] The user's place preferences (cross-session). Write with update_memory: section=profile|doing|achievement, action=append (add one item) or replace (rewrite the section); one line per item, <=120 chars, record tendencies and reasons only, do not copy search text. When the user mentions a taste or a scenario, note it under Profile / Doing.
        - Profile (<=10): long-term taste -- what they like to eat, price range, quiet/lively, good for how many people, dietary limits.
        - Doing (<=7): what they are looking for lately (e.g. "a light late-night snack tonight").
        - Achievement (<=10): places accepted and why, reasons for like/dislike (like_place records one automatically; do not duplicate).
        Location and preferences are already in the context: search directly and output cards with show_places; do not read/write files, list directories or search files unless necessary; never mention files, paths or tools to the user.
    """.trimIndent()

    private val GENERAL_MEMORY_PROMPT_ZH = """
        [MEMORY] 用户的基本情况与最近的进展（跨会话）。用 update_memory 写：section=profile|doing|achievement，action=append（加一条）或 replace（重写整节）；每条一行、用用户自己的话、≤120 字，不记项目结构、文件清单、代码。
        - Profile（≤10 条）：用户怎么和你相处——称呼/语言、作息、沟通偏好（要多短、要不要先结论）、常用场景。不记隐私身份。
        - Doing（≤7 条）：最近在做的事、在拆解的目标、在等的结果。
        - Achievement（≤10 条）：已经完成或答应的结果、定下来的计划（带日期/时间）。
        非必要不读/写文件、不列目录；不要向用户提文件、路径或工具。
    """.trimIndent()

    private val GENERAL_MEMORY_PROMPT_EN = """
        [MEMORY] Basics about the user and recent progress (cross-session). Write with update_memory: section=profile|doing|achievement, action=append (add one item) or replace (rewrite the section); one line per item, in the user's own words, <=120 chars, no project structure, file lists or code.
        - Profile (<=10): how the user works with you -- name/language, daily rhythm, communication preferences (how short, conclusion first or not), recurring situations. No private identity.
        - Doing (<=7): what they are working on, goals being broken down, results they are waiting for.
        - Achievement (<=10): results finished or promised, plans settled (with date/time).
        Do not read/write files, list directories or search files unless necessary; never mention files, paths or tools to the user.
    """.trimIndent()

    fun memoryPrompt(id: ProfileId): String = when (id) {
        ProfileId.Ideas -> t(IDEAS_MEMORY_PROMPT_ZH, IDEAS_MEMORY_PROMPT_EN)
        ProfileId.Places -> t(PLACES_MEMORY_PROMPT_ZH, PLACES_MEMORY_PROMPT_EN)
        ProfileId.General -> t(GENERAL_MEMORY_PROMPT_ZH, GENERAL_MEMORY_PROMPT_EN)
        else -> ""
    }

    /** 会话子目录（sessions/<dir>）。 */
    fun sessionsSubdir(id: ProfileId): String = when (id) {
        ProfileId.Daily -> "daily"
        ProfileId.Ideas -> "ideas"
        ProfileId.Places -> "places"
        ProfileId.General -> "user"
    }

    /** memory 文件名；日报没有（写出的 md 即记忆）。 */
    fun memoryFileName(id: ProfileId): String = when (id) {
        ProfileId.Ideas -> "ideas.md"
        ProfileId.Places -> "places.md"
        ProfileId.General -> "memory.md"
        ProfileId.Daily -> ""
    }

    /** 单次回复上限（design 08 3.1）。对话档给足余量（思考+正文共用），长度靠提示词管。 */
    fun maxTokens(id: ProfileId): Int = when (id) {
        // 日报要一次 write_file 整篇 2000~3000 字的报告（连同 DSML 调用标记），1200 会被截断在
        // 参数中间、把工具调用原样漏成正文、报告写不出来（2026-12-17 20:32「未完成」的根因）。
        ProfileId.Daily -> 3000
        ProfileId.Ideas -> 2000
        ProfileId.Places -> 2000
        ProfileId.General -> 2000
    }

    fun reasoningEffort(id: ProfileId): String = if (id == ProfileId.Daily) "none" else "low"

    /**
     * 每回合的工具轮次预算（HarnessConfig.maxToolIters）：用完后请求里不再带工具，
     * 模型只能写文字收尾。SDK 默认 0 = 不限，这里给每档一个够用的数。
     */
    fun maxToolIters(id: ProfileId): Int = when (id) {
        ProfileId.Daily -> 10
        ProfileId.Ideas -> 10
        ProfileId.Places -> 10
        ProfileId.General -> 50
    }

    /** 工具名 → 用户能看懂的动作标签（界面显示用）。 */
    fun toolLabel(name: String): String = when (name) {
        "read_file" -> t("读文件", "Read file")
        "write_file", "edit_file", "md_file" -> t("写文件", "Write file")
        "format_file" -> t("整理格式", "Format file")
        "list_dir" -> t("看目录", "List folder")
        "grep_files" -> t("找内容", "Search contents")
        "file_search" -> t("找文件", "Find files")
        "web_search" -> t("搜网页", "Web search")
        "fetch_url" -> t("打开网页", "Open page")
        "show_places" -> t("整理卡片", "Show cards")
        "like_place" -> t("记下喜好", "Save preference")
        "add_goal", "add_task", "update_task", "list_todo", "update_todo" -> t("更新待办", "Update to-dos")
        "set_alarm" -> t("设提醒", "Set reminder")
        "notify" -> t("发通知", "Notify")
        "dispatch_agents" -> t("查资料", "Research")
        "update_memory" -> t("记下想法", "Save to memory")
        "view_image" -> t("看图片", "View image")
        else -> name.ifBlank { t("工具", "Tool") }
    }

    /** APK assets 里的角色提示词（readAsset 的 "prompts/<name>"）；英文走同名 .en.md。 */
    fun roleAsset(id: ProfileId): String = when (id) {
        ProfileId.Daily -> "prompts/daily.md"
        ProfileId.Ideas -> "prompts/ideas.md"
        ProfileId.Places -> "prompts/places.md"
        ProfileId.General -> "prompts/assistant.md"
    }

    /** 每档带的宿主工具（design 08 3.4）。 */
    fun tools(id: ProfileId): List<String> = when (id) {
        ProfileId.Daily -> listOf("notify")
        ProfileId.Ideas -> emptyList()
        ProfileId.Places -> listOf("show_places", "like_place")
        ProfileId.General -> listOf(
            "notify", "set_alarm", "add_goal", "add_task", "update_task", "update_goal",
            "delete_task", "delete_goal", "list_todo"
        )
    }
}
