package com.projv.demo

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * 用户 Todo 的两级表（design 08 2.3）：goal（层1）+ task（层2）。
 * task.goal_id = 0 表示不挂目标的独立提醒（set_alarm 建的）。
 */
class TodoDb(context: Context) : SQLiteOpenHelper(context, "projv_todo.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE goal (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "title TEXT NOT NULL, " +
                "start_date TEXT NOT NULL DEFAULT '', " +
                "due_date TEXT NOT NULL DEFAULT '', " +
                "status TEXT NOT NULL DEFAULT 'open')"
        )
        db.execSQL(
            "CREATE TABLE task (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "goal_id INTEGER NOT NULL DEFAULT 0, " +
                "title TEXT NOT NULL, " +
                "start_date TEXT NOT NULL DEFAULT '', " +
                "due_date TEXT NOT NULL DEFAULT '', " +
                "status TEXT NOT NULL DEFAULT 'todo', " +
                "scheduled INTEGER NOT NULL DEFAULT 0, " +
                "schedule_at TEXT NOT NULL DEFAULT '', " +
                "repeat TEXT NOT NULL DEFAULT 'none', " +
                "next_fire_at INTEGER, " +
                "done_at INTEGER)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun addGoal(title: String, startDate: String, dueDate: String): Long {
        val cv = ContentValues().apply {
            put("title", title)
            put("start_date", startDate)
            put("due_date", dueDate)
            put("status", "open")
        }
        return writableDatabase.insert("goal", null, cv)
    }

    fun addTask(
        goalId: Long, title: String, startDate: String, dueDate: String,
        scheduled: Boolean, scheduleAt: String, repeat: String, nextFireAt: Long?,
    ): Long {
        val cv = ContentValues().apply {
            put("goal_id", goalId)
            put("title", title)
            put("start_date", startDate)
            put("due_date", dueDate)
            put("status", "todo")
            put("scheduled", if (scheduled) 1 else 0)
            put("schedule_at", scheduleAt)
            put("repeat", repeat)
            if (nextFireAt != null) put("next_fire_at", nextFireAt)
        }
        return writableDatabase.insert("task", null, cv)
    }

    fun setTaskStatus(id: Long, status: String, doneAt: Long?, nextFireAt: Long?) {
        val cv = ContentValues().apply {
            put("status", status)
            if (doneAt != null) put("done_at", doneAt) else putNull("done_at")
            if (nextFireAt != null) put("next_fire_at", nextFireAt) else putNull("next_fire_at")
        }
        writableDatabase.update("task", cv, "id = ?", arrayOf(id.toString()))
    }

    fun setTaskFields(id: Long, title: String?, dueDate: String?): Boolean {
        val cv = ContentValues()
        if (title != null) cv.put("title", title)
        if (dueDate != null) cv.put("due_date", dueDate)
        if (cv.size() == 0) return false
        return writableDatabase.update("task", cv, "id = ?", arrayOf(id.toString())) > 0
    }

    fun goal(id: Long): Goal? {
        readableDatabase.rawQuery(
            "SELECT id,title,start_date,due_date,status FROM goal WHERE id=?",
            arrayOf(id.toString())
        ).use { c ->
            return if (c.moveToFirst()) Goal(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4)) else null
        }
    }

    fun setGoalStatus(id: Long, status: String): Boolean =
        writableDatabase.update("goal", ContentValues().apply { put("status", status) }, "id = ?", arrayOf(id.toString())) > 0

    /** 删掉一个步骤；true = 真删了一行。 */
    fun deleteTask(id: Long): Boolean =
        writableDatabase.delete("task", "id = ?", arrayOf(id.toString())) > 0

    /** 删掉一个目标连同它的全部步骤。返回被删的步骤 id（调用方据此取消提醒）；目标不存在返回 null。 */
    fun deleteGoal(id: Long): List<Long>? {
        if (goal(id) == null) return null
        val ids = tasksOf(id).map { it.id }
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("task", "goal_id = ?", arrayOf(id.toString()))
            db.delete("goal", "id = ?", arrayOf(id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return ids
    }

    /**
     * 目标的状态跟着步骤走：有步骤且全部 done → "done"（界面收进「已完成」分区）；
     * 只要还有没做完的步骤 → "open"。没有步骤的目标不动（留给 update_goal 手动标）。
     * 返回目标的新 status；goalId 为 0 或目标不存在返回 null。
     */
    fun syncGoalStatus(goalId: Long): String? {
        if (goalId == 0L) return null
        val g = goal(goalId) ?: return null
        val ts = tasksOf(goalId)
        if (ts.isEmpty()) return g.status
        val want = if (ts.all { it.status == "done" }) "done" else "open"
        if (want != g.status) setGoalStatus(goalId, want)
        return want
    }

    fun goals(): List<Goal> {
        val out = ArrayList<Goal>()
        readableDatabase.rawQuery("SELECT id,title,start_date,due_date,status FROM goal ORDER BY id", null)
            .use { c ->
                while (c.moveToNext()) {
                    out.add(Goal(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4)))
                }
            }
        return out
    }

    fun task(id: Long): Task? {
        readableDatabase.rawQuery(
            "SELECT id,goal_id,title,start_date,due_date,status,scheduled,schedule_at,repeat,next_fire_at,done_at FROM task WHERE id=?",
            arrayOf(id.toString())
        ).use { c -> return if (c.moveToFirst()) row(c) else null }
    }

    fun tasks(): List<Task> {
        val out = ArrayList<Task>()
        readableDatabase.rawQuery(
            "SELECT id,goal_id,title,start_date,due_date,status,scheduled,schedule_at,repeat,next_fire_at,done_at FROM task ORDER BY id",
            null
        ).use { c -> while (c.moveToNext()) out.add(row(c)) }
        return out
    }

    fun tasksOf(goalId: Long): List<Task> = tasks().filter { it.goalId == goalId }

    /** 到点要响的：scheduled 且 next_fire_at 存在且未完成。 */
    fun dueReminders(now: Long): List<Task> =
        tasks().filter { it.scheduled && it.status != "done" && it.nextFireAt != null && it.nextFireAt <= now }

    private fun row(c: android.database.Cursor) = Task(
        id = c.getLong(0),
        goalId = c.getLong(1),
        title = c.getString(2),
        startDate = c.getString(3),
        dueDate = c.getString(4),
        status = c.getString(5),
        scheduled = c.getInt(6) != 0,
        scheduleAt = c.getString(7),
        repeat = c.getString(8),
        nextFireAt = if (c.isNull(9)) null else c.getLong(9),
        doneAt = if (c.isNull(10)) null else c.getLong(10),
    )
}

/**
 * 提醒的规约（design 08 2.3）：schedule_at 只存时分用于展示，喂 AlarmManager 的是
 * next_fire_at（完整时间戳）。none 触发后置空并完成；daily/weekly 触发后顺延。
 * 纯函数、注入时钟与时区，JVM 单测直接覆盖。
 */
object Recurrence {
    fun parseHm(text: String): LocalTime? {
        val m = Regex("^(\\d{1,2}):(\\d{2})$").matchEntire(text.trim()) ?: return null
        val h = m.groupValues[1].toIntOrNull() ?: return null
        val mi = m.groupValues[2].toIntOrNull() ?: return null
        if (h !in 0..23 || mi !in 0..59) return null
        return LocalTime.of(h, mi)
    }

    fun parseDate(text: String): LocalDate? =
        try {
            LocalDate.parse(text.trim())
        } catch (t: Throwable) {
            null
        }

    /** 下一次触发：严格晚于 now 的第一个时刻。weekly 锚在 dueDate 的星期（没有则今天）。 */
    fun nextFire(
        scheduleAt: String,
        repeat: String,
        nowMs: Long,
        dueDate: String? = null,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        val at = parseHm(scheduleAt) ?: return null
        val now = Instant.ofEpochMilli(nowMs).atZone(zone)
        var day: LocalDate = now.toLocalDate()
        val anchorDow: DayOfWeek? =
            if (repeat == "weekly") (parseDate(dueDate ?: "") ?: day).dayOfWeek else null
        for (i in 0..8) {
            val candidate = LocalDateTime.of(day, at).atZone(zone).toInstant().toEpochMilli()
            val okDow = anchorDow == null || day.dayOfWeek == anchorDow
            if (candidate > nowMs && okDow) return candidate
            day = day.plusDays(1)
        }
        return null
    }

    /** 一次触发之后 next_fire_at 变成什么：none 置空并完成；daily/weekly 顺延。 */
    fun afterFire(
        repeat: String, scheduleAt: String, firedAtMs: Long, dueDate: String? = null,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        if (repeat != "daily" && repeat != "weekly") return null
        return nextFire(scheduleAt, repeat, firedAtMs + 1000, dueDate, zone)
    }
}
