package com.projv.demo

import java.io.File

/**
 * memory.md 的读写（与 projv_harness/core/context/memory.cpp 同一份格式）：
 * "# Memory" 标题，三个固定小节 Profile / Doing / Achievement，每条 "- item"。
 *
 * App 只在两处直接写它：地点页的赞/踩，以及页面上的记忆展示。模型那一侧仍走
 * update_memory 工具（同一个文件，同一份 schema）。
 */
object MemoryDoc {
    val sections = listOf("Profile", "Doing", "Achievement")
    private val limits = mapOf("Profile" to 10, "Doing" to 7, "Achievement" to 10)
    private const val MAX_ITEM_CHARS = 120

    fun parse(text: String): MutableMap<String, MutableList<String>> {
        val out = linkedMapOf<String, MutableList<String>>(
            "Profile" to mutableListOf(), "Doing" to mutableListOf(), "Achievement" to mutableListOf()
        )
        var cur: String? = null
        for (raw in text.split('\n')) {
            val line = raw.trim()
            if (line.startsWith("## ")) {
                val name = line.substring(3).trim()
                cur = if (name in out) name else null
                continue
            }
            if (line.startsWith("#")) {
                cur = null
                continue
            }
            if (cur != null && (line.startsWith("- ") || line.startsWith("* "))) {
                val item = line.substring(2).trim()
                if (item.isNotEmpty()) out[cur]!!.add(item)
            }
        }
        return out
    }

    fun render(map: Map<String, List<String>>): String {
        val sb = StringBuilder("# Memory\n\n")
        for (name in sections) {
            sb.append("## ").append(name).append('\n')
            for (item in map[name].orEmpty()) sb.append("- ").append(item).append('\n')
            if (name != "Achievement") sb.append('\n')
        }
        return sb.toString()
    }

    /** 追加一条到某节；超出上限按最旧丢弃，单条截到 120 字。返回新全文。 */
    fun appendItem(text: String, section: String, item: String): String {
        val map = parse(text)
        val list = map[section] ?: return text
        val clean = item.replace(Regex("\\s+"), " ").trim().let {
            if (it.length <= MAX_ITEM_CHARS) it else it.take(MAX_ITEM_CHARS - 3) + "..."
        }
        if (clean.isEmpty()) return text
        list.add(clean)
        val cap = limits[section] ?: 10
        while (list.size > cap) list.removeAt(0)
        return render(map)
    }

    fun appendToFile(file: File, section: String, item: String) {
        file.parentFile?.mkdirs()
        val old = if (file.exists()) file.readText(Charsets.UTF_8) else render(emptyMap())
        file.writeText(appendItem(old, section, item), Charsets.UTF_8)
    }

    fun read(file: File): String = if (file.exists()) file.readText(Charsets.UTF_8) else ""
}
