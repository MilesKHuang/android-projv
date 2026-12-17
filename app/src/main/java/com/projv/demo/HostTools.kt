package com.projv.demo

import android.app.Application
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 宿主工具（design 08 3.4）：App 自己的函数借给模型，经 JNI 的 hostRunTool 进来。
 * 每档只注册它自己那几个（Profiles.tools），模型看不到清单之外的任何东西。
 */
object HostTools {
    private lateinit var app: Application
    private val todo by lazy { TodoDb(app) }
    private val alarms by lazy { AlarmScheduler(app) }
    private val places by lazy { PlacesStore(app) }

    fun init(application: Application) {
        app = application
    }

    private fun param(name: String, type: String, description: String, required: Boolean) =
        JSONObject().put("name", name).put("type", type).put("description", description)
            .put("required", required)

    fun schemas(names: List<String>): JSONArray {
        val out = JSONArray()
        for (n in names) {
            val o = JSONObject()
            when (n) {
                "notify" -> o.put("name", "notify")
                    .put("description", t("立刻发一条系统通知（标题 + 一句摘要）。简报写好后、或用户让你提醒时用。", "Send a system notification right away (title + one-line summary). Use it when a briefing is ready or when the user asks you to remind them."))
                    .put("params", JSONArray()
                        .put(param("title", "string", t("通知标题", "Notification title"), true))
                        .put(param("body", "string", t("通知正文，一两句", "Notification body, one or two sentences"), true)))
                "set_alarm" -> o.put("name", "set_alarm")
                    .put("description", t("设一个到点提醒（一次性）。time 是 HH:MM 或 yyyy-MM-dd HH:mm，label 是响起时显示的一句话。", "Set a one-off reminder. time is HH:MM or yyyy-MM-dd HH:mm; label is the line shown when it fires."))
                    .put("params", JSONArray()
                        .put(param("time", "string", t("HH:MM 或 yyyy-MM-dd HH:mm", "HH:MM or yyyy-MM-dd HH:mm"), true))
                        .put(param("label", "string", t("提醒内容", "Reminder text"), true)))
                "add_goal" -> o.put("name", "add_goal")
                    .put("description", t("在用户待办表里建一个目标（层1）。日期用 yyyy-MM-dd，不知道就留空。", "Create a goal in the user's to-do table (level 1). Dates use yyyy-MM-dd; leave empty if unknown."))
                    .put("params", JSONArray()
                        .put(param("title", "string", t("目标标题", "Goal title"), true))
                        .put(param("start_date", "string", t("开始日期 yyyy-MM-dd", "Start date yyyy-MM-dd"), false))
                        .put(param("due_date", "string", t("截止日期 yyyy-MM-dd", "Due date yyyy-MM-dd"), false)))
                "add_task" -> o.put("name", "add_task")
                    .put("description", t("给目标加一个可执行步骤（层2）。要提醒就传 scheduled=true，schedule_at(HH:MM)，repeat(none|daily|weekly)。", "Add an actionable step to a goal (level 2). For a reminder pass scheduled=true, schedule_at (HH:MM), repeat (none|daily|weekly)."))
                    .put("params", JSONArray()
                        .put(param("goal_id", "integer", t("所属目标 id（add_goal 返回的 id）", "Goal id (as returned by add_goal)"), true))
                        .put(param("title", "string", t("步骤标题", "Step title"), true))
                        .put(param("start_date", "string", t("开始日期 yyyy-MM-dd", "Start date yyyy-MM-dd"), false))
                        .put(param("due_date", "string", t("截止日期 yyyy-MM-dd", "Due date yyyy-MM-dd"), false))
                        .put(param("scheduled", "boolean", t("是否需要到点提醒", "Whether it needs a reminder"), false))
                        .put(param("schedule_at", "string", t("提醒时间 HH:MM", "Reminder time HH:MM"), false))
                        .put(param("repeat", "string", "none|daily|weekly", false)))
                "update_task" -> o.put("name", "update_task")
                    .put("description", t("更新一个步骤：status 取 todo|doing|done；可改标题和截止日期。完成时传 status=done。", "Update a step: status is todo|doing|done; title and due date are optional. Pass status=done when finished."))
                    .put("params", JSONArray()
                        .put(param("id", "integer", "task id", true))
                        .put(param("status", "string", "todo|doing|done", false))
                        .put(param("title", "string", t("新标题", "New title"), false))
                        .put(param("due_date", "string", t("新截止日期 yyyy-MM-dd", "New due date yyyy-MM-dd"), false)))
                "update_goal" -> o.put("name", "update_goal")
                    .put("description", t("更新一个目标：status 取 open（进行中）或 done（完成，收进「已完成」，用户以后还能翻看）。", "Update a goal: status is open (in progress) or done (moves it to Completed, where the user can still look at it later)."))
                    .put("params", JSONArray()
                        .put(param("id", "integer", "goal id", true))
                        .put(param("status", "string", "open|done", true)))
                "delete_task" -> o.put("name", "delete_task")
                    .put("description", t("删掉一个步骤（按 id）：它的到点提醒一并取消，删了找不回来；不确定 id 就先 list_todo。", "Delete a step by id: its reminder is cancelled too and it cannot be restored; call list_todo first if unsure of the id."))
                    .put("params", JSONArray()
                        .put(param("id", "integer", "task id", true)))
                "delete_goal" -> o.put("name", "delete_goal")
                    .put("description", t("删掉一个目标连同它的全部步骤（按 id），提醒一并取消，删了找不回来；只是做完了想留着，就用 update_goal status=done。", "Delete a goal with all its steps (by id); reminders are cancelled too and it cannot be restored. If it is just finished and should be kept, use update_goal status=done instead."))
                    .put("params", JSONArray()
                        .put(param("id", "integer", "goal id", true)))
                "list_todo" -> o.put("name", "list_todo")
                    .put("description", t("列出用户的全部目标与步骤（两级表）。", "List all of the user's goals and steps (two-level table)."))
                    .put("params", JSONArray())
                "like_place" -> o.put("name", "like_place")
                    .put("description", t("记录用户对一个地点的赞或踩（good=true 是喜欢）。会写进地点记忆，下一轮推荐会用上。", "Record the user's like or dislike for a place (good=true is like). Written to place memory and used in later recommendations."))
                    .put("params", JSONArray()
                        .put(param("id", "string", t("地点名（卡片上的名字）", "Place name (as shown on the card)"), true))
                        .put(param("good", "boolean", t("true=喜欢 false=不喜欢", "true=like false=dislike"), true))
                        .put(param("reason", "string", t("一句理由（可选）", "One-line reason (optional)"), false)))
                "show_places" -> o.put("name", "show_places")
                    .put("description", t("把推荐的地方渲染成卡片（用户在界面上直接看到卡片，并能点喜欢/不喜欢）。每张卡片：地点名 name、一句推荐理由 reason、人均消费 price（不知道就空）、一两个标签 tags、营业时间 hours（如 11:00-02:00 或 24小时，不知道就空）、地址 address（不知道就空）。要出卡片就用这个工具，不要用文字排版。", "Render recommended places as cards (the user sees the cards in the UI and can tap like / dislike). Per card: name, one-line reason, price (average spend, empty if unknown), one or two tags, opening hours hours (e.g. 11:00-02:00 or 24h, empty if unknown), address (empty if unknown). Use this tool for cards instead of laying them out as text."))
                    .put("params", JSONArray()
                        .put(param("cards", "array", t("数组，每项 {\"name\":\"店名\",\"reason\":\"一句理由\",\"price\":\"¥28\",\"tags\":[\"热汤面\"],\"hours\":\"11:00-02:00\",\"address\":\"某某路1号\"}", "Array of {\"name\":\"place name\",\"reason\":\"one-line reason\",\"price\":\"¥28\",\"tags\":[\"hot noodles\"],\"hours\":\"11:00-02:00\",\"address\":\"1 Some Road\"}"), true)))
            }
            if (o.length() > 0) out.put(o)
        }
        return out
    }

    fun dispatch(name: String, argsJson: String): String {
        val a = try {
            if (argsJson.isBlank()) JSONObject() else JSONObject(argsJson)
        } catch (t: Throwable) {
            return "Error: arguments are not a JSON object"
        }
        return try {
            when (name) {
                "notify" -> notify(a)
                "set_alarm" -> setAlarm(a)
                "add_goal" -> addGoal(a)
                "add_task" -> addTask(a)
                "update_task" -> updateTask(a)
                "update_goal" -> updateGoal(a)
                "delete_task" -> deleteTask(a)
                "delete_goal" -> deleteGoal(a)
                "list_todo" -> listTodo()
                "like_place" -> likePlace(a)
                "show_places" -> showPlaces(a)
                else -> "Error: unknown host tool '" + name + "'"
            }
        } catch (t: Throwable) {
            "Error: " + (t.message ?: t.javaClass.simpleName)
        }
    }

    private fun notify(a: JSONObject): String {
        val title = a.optString("title", "proJV")
        val body = a.optString("body", "")
        Notifications.show(app, Notifications.CHANNEL_DAILY, 1001, title, body)
        return "{\"ok\":true}"
    }

    private fun setAlarm(a: JSONObject): String {
        val time = a.optString("time", "").trim()
        val label = a.optString("label", t("提醒", "Reminder")).trim()
        val at = parseWhen(time) ?: return "Error: time must be HH:MM or yyyy-MM-dd HH:mm"
        val now = System.currentTimeMillis()
        if (at <= now) return "Error: that time is in the past"
        val zoned = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
        val scheduleAt = "%02d:%02d".format(zoned.hour, zoned.minute)
        val id = todo.addTask(0, label, "", "", true, scheduleAt, "none", at)
        alarms.schedule(id, at, label)
        TodoBus.bump()
        return JSONObject().put("id", id).put("next_fire_at", at).toString()
    }

    private fun parseWhen(text: String): Long? {
        val zone = ZoneId.systemDefault()
        val full = Regex("^(\\d{4})-(\\d{2})-(\\d{2})[ T](\\d{1,2}):(\\d{2})$").matchEntire(text)
        if (full != null) {
            return try {
                LocalDateTime.of(
                    full.groupValues[1].toInt(), full.groupValues[2].toInt(), full.groupValues[3].toInt(),
                    full.groupValues[4].toInt(), full.groupValues[5].toInt()
                ).atZone(zone).toInstant().toEpochMilli()
            } catch (t: Throwable) {
                null
            }
        }
        val hm = Recurrence.parseHm(text) ?: return null
        val nowM = System.currentTimeMillis()
        val today = Instant.ofEpochMilli(nowM).atZone(zone).toLocalDate()
        var candidate = LocalDateTime.of(today, hm).atZone(zone).toInstant().toEpochMilli()
        if (candidate <= nowM) {
            candidate = LocalDateTime.of(today.plusDays(1), hm).atZone(zone).toInstant().toEpochMilli()
        }
        return candidate
    }

    private fun addGoal(a: JSONObject): String {
        val title = a.optString("title", "").trim()
        if (title.isEmpty()) return "Error: title is required"
        val id = todo.addGoal(title, a.optString("start_date", ""), a.optString("due_date", ""))
        TodoBus.bump()
        return JSONObject().put("id", id).put("title", title).toString()
    }

    private fun addTask(a: JSONObject): String {
        val goalId = a.optLong("goal_id", 0L)
        val title = a.optString("title", "").trim()
        if (title.isEmpty()) return "Error: title is required"
        if (goalId != 0L && todo.goals().none { it.id == goalId }) {
            return "Error: goal " + goalId + " does not exist; call add_goal first or list_todo"
        }
        val scheduled = a.optBoolean("scheduled", false)
        val scheduleAt = a.optString("schedule_at", "")
        var repeat = a.optString("repeat", "none").lowercase()
        if (repeat != "none" && repeat != "daily" && repeat != "weekly") repeat = "none"
        val dueDate = a.optString("due_date", "")
        var nextFire: Long? = null
        if (scheduled) {
            if (Recurrence.parseHm(scheduleAt) == null) return "Error: schedule_at must be HH:MM"
            nextFire = Recurrence.nextFire(scheduleAt, repeat, System.currentTimeMillis(), dueDate)
        }
        val id = todo.addTask(goalId, title, a.optString("start_date", ""), dueDate, scheduled, scheduleAt, repeat, nextFire)
        if (scheduled && nextFire != null) alarms.schedule(id, nextFire, title)
        TodoBus.bump()
        val out = JSONObject().put("id", id).put("title", title)
        if (nextFire != null) out.put("next_fire_at", nextFire).put("schedule_at", scheduleAt).put("repeat", repeat)
        return out.toString()
    }

    private fun updateTask(a: JSONObject): String {
        val id = a.optLong("id", 0L)
        val t = todo.task(id) ?: return "Error: task " + id + " does not exist"
        val status = a.optString("status", "").lowercase()
        val title = if (a.has("title")) a.optString("title") else null
        val due = if (a.has("due_date")) a.optString("due_date") else null
        if (title != null || due != null) todo.setTaskFields(id, title, due)
        if (status == "todo" || status == "doing" || status == "done") {
            if (status == "done") {
                alarms.cancel(id)
                todo.setTaskStatus(id, "done", System.currentTimeMillis(), null)
            } else {
                todo.setTaskStatus(id, status, null, t.nextFireAt)
            }
            // 目标状态跟着步骤走：全部完成 → 进「已完成」；又有了没做完的 → 回到进行中
            if (t.goalId != 0L) todo.syncGoalStatus(t.goalId)
        }
        TodoBus.bump()
        val now = todo.task(id)
        return JSONObject().put("id", id).put("status", now?.status ?: t.status).toString()
    }

    private fun updateGoal(a: JSONObject): String {
        val id = a.optLong("id", 0L)
        todo.goal(id) ?: return "Error: goal " + id + " does not exist"
        val status = a.optString("status", "").lowercase()
        if (status != "open" && status != "done") return "Error: status must be open or done"
        todo.setGoalStatus(id, status)
        TodoBus.bump()
        return JSONObject().put("id", id).put("status", status).toString()
    }

    private fun deleteTask(a: JSONObject): String {
        val id = a.optLong("id", 0L)
        val task = todo.task(id) ?: return "Error: task " + id + " does not exist"
        alarms.cancel(id)
        todo.deleteTask(id)
        if (task.goalId != 0L) todo.syncGoalStatus(task.goalId)
        TodoBus.bump()
        return JSONObject().put("ok", true).put("deleted", id).toString()
    }

    private fun deleteGoal(a: JSONObject): String {
        val id = a.optLong("id", 0L)
        val doomed = todo.deleteGoal(id) ?: return "Error: goal " + id + " does not exist"
        for (tid in doomed) alarms.cancel(tid)
        TodoBus.bump()
        return JSONObject().put("ok", true).put("deleted", id).put("tasks_deleted", doomed.size).toString()
    }

    private fun listTodo(): String {
        val goals = JSONArray()
        for (g in todo.goals()) {
            val tasks = JSONArray()
            for (t in todo.tasksOf(g.id)) tasks.put(taskJson(t))
            goals.put(
                JSONObject().put("id", g.id).put("title", g.title).put("start_date", g.startDate)
                    .put("due_date", g.dueDate).put("status", g.status).put("tasks", tasks)
            )
        }
        val reminders = JSONArray()
        for (t in todo.tasks().filter { it.goalId == 0L && it.status != "done" }) reminders.put(taskJson(t))
        return JSONObject().put("goals", goals).put("reminders", reminders).toString()
    }

    private fun taskJson(t: Task): JSONObject {
        val o = JSONObject().put("id", t.id).put("title", t.title).put("status", t.status)
            .put("start_date", t.startDate).put("due_date", t.dueDate)
        if (t.scheduled) {
            o.put("scheduled", true).put("schedule_at", t.scheduleAt).put("repeat", t.repeat)
            if (t.nextFireAt != null) o.put("next_fire_at", t.nextFireAt)
        }
        if (t.doneAt != null) o.put("done_at", t.doneAt)
        return o
    }

    /** #3：卡片由 show_places 工具写进 store，界面直接读结构化结果（不再解析模型文字）。 */
    private fun showPlaces(a: JSONObject): String {
        val arr = a.optJSONArray("cards") ?: return "Error: cards array is required"
        val list = ArrayList<PlacesStore.Card>()
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val name = c.optString("name", "").trim()
            if (name.isEmpty()) continue
            val tags = ArrayList<String>()
            c.optJSONArray("tags")?.let { ta -> for (j in 0 until ta.length()) tags.add(ta.optString(j)) }
            list.add(PlacesStore.Card(name, c.optString("reason", "").trim(), c.optString("price", "").trim(), tags,
                c.optString("hours", "").trim(), c.optString("address", "").trim()))
        }
        if (list.isEmpty()) return "Error: no card had a name"
        places.saveCards(list)
        return JSONObject().put("ok", true).put("count", list.size).toString()
    }

    /** 给界面用：当前卡片（show_places 最近一次的结果）。 */
    fun placeCards(): List<PlacesStore.Card> = places.cards()

    private fun likePlace(a: JSONObject): String {
        val id = a.optString("id", "").trim()
        if (id.isEmpty()) return "Error: id (the place name) is required"
        val good = a.optBoolean("good", true)
        val reason = a.optString("reason", "")
        places.vote(id, good, reason)
        // 反馈进 SDK memory（places.md 的 Achievement 节），下一轮 memory 块会重建。
        val memFile = File(ProjvEngine.memoryFileOf(ProfileId.Places))
        val mark = if (good) t("喜欢", "Liked") else t("不喜欢", "Disliked")
        val tail = if (reason.isBlank()) "" else t("：", ": ") + reason
        MemoryDoc.appendToFile(memFile, "Achievement", t("$mark「$id」$tail", "$mark \"$id\"$tail"))
        return "{\"ok\":true}"
    }
}

/** 地点卡片的两键反馈存这里（SharedPreferences，进程内一直有效）。 */
class PlacesStore(context: Context) {
    private val prefs = context.getSharedPreferences("projv_places", Context.MODE_PRIVATE)

    data class Vote(val vote: Int, val reason: String)

    data class Card(val name: String, val reason: String, val price: String, val tags: List<String>,
                    val hours: String = "", val address: String = "")

    /** show_places 最近一次给出的卡片（#3）。 */
    fun cards(): List<Card> {
        val raw = prefs.getString("cards", "") ?: ""
        if (raw.isBlank()) return emptyList()
        val out = ArrayList<Card>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val tags = ArrayList<String>()
                o.optJSONArray("tags")?.let { ta -> for (j in 0 until ta.length()) tags.add(ta.optString(j)) }
                out.add(Card(o.optString("name"), o.optString("reason"), o.optString("price"), tags,
                    o.optString("hours", ""), o.optString("address", "")))
            }
        } catch (t: Throwable) {
        }
        return out
    }

    fun saveCards(list: List<Card>) {
        val arr = JSONArray()
        for (c in list) {
            val t = JSONArray()
            for (x in c.tags) t.put(x)
            arr.put(JSONObject().put("name", c.name).put("reason", c.reason).put("price", c.price).put("tags", t)
                .put("hours", c.hours).put("address", c.address))
        }
        prefs.edit().putString("cards", arr.toString()).apply()
    }

    fun all(): Map<String, Vote> {
        val raw = prefs.getString("votes", "") ?: ""
        val out = LinkedHashMap<String, Vote>()
        if (raw.isBlank()) return out
        try {
            val o = JSONObject(raw)
            for (k in o.keys()) {
                val v = o.optJSONObject(k) ?: continue
                out[k] = Vote(v.optInt("vote", 0), v.optString("reason", ""))
            }
        } catch (t: Throwable) {
        }
        return out
    }

    fun vote(id: String, good: Boolean, reason: String) {
        val m = LinkedHashMap(all())
        m[id] = Vote(if (good) 1 else -1, reason)
        val o = JSONObject()
        for ((k, v) in m) o.put(k, JSONObject().put("vote", v.vote).put("reason", v.reason))
        prefs.edit().putString("votes", o.toString()).apply()
    }
}
