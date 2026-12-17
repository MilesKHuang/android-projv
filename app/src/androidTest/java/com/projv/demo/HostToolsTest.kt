package com.projv.demo

import android.app.Application
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** On-device: the host tools (user Todo table, alarms) and the Keystore BYOK crypto. */
class HostToolsTest {
    private lateinit var app: Application

    @Before
    fun setUp() {
        app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
        HostTools.init(app)
    }

    @Test
    fun addGoalAndTaskThenCompleteIt() {
        val goal = JSONObject(HostTools.dispatch("add_goal", JSONObject().put("title", "Learn Compose").toString()))
        val gid = goal.getLong("id")
        assertTrue(gid > 0)

        val args = JSONObject().put("goal_id", gid).put("title", "Read the docs")
            .put("scheduled", true).put("schedule_at", "09:30").put("repeat", "daily")
        val task = JSONObject(HostTools.dispatch("add_task", args.toString()))
        val tid = task.getLong("id")
        assertTrue(task.has("next_fire_at"))
        assertTrue(task.getLong("next_fire_at") > System.currentTimeMillis())

        val db = TodoDb(app)
        val stored = db.task(tid)!!
        assertEquals("09:30", stored.scheduleAt)
        assertEquals("daily", stored.repeat)
        assertNotNull(stored.nextFireAt)

        val upd = JSONObject(HostTools.dispatch("update_task", JSONObject().put("id", tid).put("status", "done").toString()))
        assertEquals("done", upd.getString("status"))
        assertNotNull(db.task(tid)!!.doneAt)

        val list = JSONObject(HostTools.dispatch("list_todo", "{}"))
        assertTrue(list.getJSONArray("goals").length() > 0)
    }

    @Test
    fun setAlarmCreatesAOneShotReminder() {
        val out = JSONObject(HostTools.dispatch("set_alarm", JSONObject().put("time", "23:59").put("label", "stretch").toString()))
        val t = TodoDb(app).task(out.getLong("id"))!!
        assertEquals(0L, t.goalId)
        assertEquals("none", t.repeat)
        assertTrue(t.scheduled)
        assertNotNull(t.nextFireAt)
    }

    @Test
    fun addTaskRejectsAnUnknownGoal() {
        val r = HostTools.dispatch("add_task", JSONObject().put("goal_id", 999999).put("title", "x").toString())
        assertTrue(r.startsWith("Error:"))
    }

    @Test
    fun finishedGoalMovesToDoneAndUncheckingReopensIt() {
        val db = TodoDb(app)
        val gid = JSONObject(HostTools.dispatch("add_goal", JSONObject().put("title", "Ship it").toString())).getLong("id")
        val tid = JSONObject(HostTools.dispatch("add_task",
            JSONObject().put("goal_id", gid).put("title", "step 1").toString())).getLong("id")

        HostTools.dispatch("update_task", JSONObject().put("id", tid).put("status", "done").toString())
        assertEquals("done", db.goal(gid)!!.status) // all steps done -> archived

        HostTools.dispatch("update_task", JSONObject().put("id", tid).put("status", "todo").toString())
        assertEquals("open", db.goal(gid)!!.status) // a step is open again -> back to active

        // explicit goal status via the model tool
        HostTools.dispatch("update_goal", JSONObject().put("id", gid).put("status", "done").toString())
        assertEquals("done", db.goal(gid)!!.status)
        HostTools.dispatch("update_goal", JSONObject().put("id", gid).put("status", "open").toString())
        assertEquals("open", db.goal(gid)!!.status)
    }

    @Test
    fun deleteTaskAndDeleteGoalRemoveTheRows() {
        val db = TodoDb(app)
        val gid = JSONObject(HostTools.dispatch("add_goal", JSONObject().put("title", "Tidy up").toString())).getLong("id")
        val t1 = JSONObject(HostTools.dispatch("add_task", JSONObject().put("goal_id", gid).put("title", "a").toString())).getLong("id")
        val t2 = JSONObject(HostTools.dispatch("add_task", JSONObject().put("goal_id", gid).put("title", "b").toString())).getLong("id")

        val r1 = JSONObject(HostTools.dispatch("delete_task", JSONObject().put("id", t1).toString()))
        assertTrue(r1.getBoolean("ok"))
        assertNull(db.task(t1))
        assertNotNull(db.task(t2))
        assertNotNull(db.goal(gid))

        val r2 = JSONObject(HostTools.dispatch("delete_goal", JSONObject().put("id", gid).toString()))
        assertTrue(r2.getBoolean("ok"))
        assertEquals(1, r2.getInt("tasks_deleted"))
        assertNull(db.goal(gid))
        assertNull(db.task(t2))

        assertTrue(HostTools.dispatch("delete_goal", JSONObject().put("id", 999999).toString()).startsWith("Error:"))
        assertTrue(HostTools.dispatch("delete_task", JSONObject().put("id", 999999).toString()).startsWith("Error:"))
    }

    @Test
    fun keystoreEncryptsAndDecrypts() {
        val blob = Crypto.encrypt("sk-test-123456")
        assertTrue(blob.contains("."))
        assertEquals("sk-test-123456", Crypto.decrypt(blob))
        assertNotEquals(blob, Crypto.encrypt("sk-test-123456")) // random IV each time
        assertNull(Crypto.decrypt("not-a-blob"))
        assertNull(Crypto.decrypt("AAAA.BBBB"))
    }
}
