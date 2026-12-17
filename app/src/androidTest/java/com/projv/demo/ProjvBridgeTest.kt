package com.projv.demo

import android.app.Application
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * On-device acceptance of the JNI bridge and the SDK surface the demo relies on
 * (design 07 3.5, design 08 M1/M3/M4/M5). Every test drives the real native
 * library through ProjvBridge with the scripted responder: no key, no network.
 */
class ProjvBridgeTest {

    private val app: Application
        get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application

    private fun ws(tag: String): File =
        File(app.filesDir, "test_" + tag).apply { deleteRecursively(); mkdirs() }

    private fun cfg(ws: File, scripted: JSONArray, tweak: (JSONObject) -> Unit = {}): ByteArray {
        val root = File(ws, "projv_files").apply { mkdirs() }
        val sessions = File(ws, "sessions").apply { mkdirs() }
        val j = JSONObject()
            .put("workspace", ws.absolutePath)
            .put("root", root.absolutePath)
            .put("sessionsDir", sessions.absolutePath)
            .put("memoryFile", "")
            .put("builtin", "noshell")
            .put("persistToDisk", true)
            .put("stream", true)
            .put("hooks", true)
            .put("scripted", scripted)
        tweak(j)
        return j.toString().toByteArray(Charsets.UTF_8)
    }

    private fun scripted(vararg replies: JSONObject): JSONArray {
        val a = JSONArray()
        for (r in replies) a.put(r)
        return a
    }

    private fun reply(text: String, vararg calls: Pair<String, JSONObject>): JSONObject {
        val o = JSONObject().put("text", text)
        if (calls.isNotEmpty()) {
            val arr = JSONArray()
            for ((name, args) in calls) arr.put(JSONObject().put("name", name).put("arguments", args.toString()))
            o.put("calls", arr)
        }
        return o
    }

    private fun ask(h: Long, text: String): JSONObject =
        JSONObject(String(ProjvBridge.nativeAsk(h, text.toByteArray(Charsets.UTF_8)), Charsets.UTF_8))

    private fun toolResults(events: MutableList<Pair<String, Boolean>>) {
        ProjvBridge.eventSink = { _, o ->
            if (o.optInt("kind") == EventKind.ToolResult.ordinal) {
                events.add(o.optString("name") to o.optBoolean("ok"))
            }
        }
    }

    @Test
    fun askReturnsTheScriptedReply() {
        val w = ws("ask")
        val h = ProjvBridge.nativeCreate(cfg(w, scripted(reply("hello from projv"))))
        assertNotEquals(0L, h)
        try {
            val r = ask(h, "hi")
            assertEquals("hello from projv", r.optString("text"))
            assertEquals(1, ProjvBridge.nativeTurns(h))
        } finally {
            ProjvBridge.nativeDestroy(h)
        }
    }

    @Test
    fun noShellKeepsFileToolsAndDropsTheShell() {
        val w = ws("noshell")
        val target = File(w, "ok.txt")
        val events = ArrayList<Pair<String, Boolean>>()
        toolResults(events)
        val h = ProjvBridge.nativeCreate(
            cfg(
                w,
                scripted(
                    reply(
                        "trying",
                        "exec_shell" to JSONObject().put("command", "echo hi"),
                        "write_file" to JSONObject().put("path", target.absolutePath).put("content", "hi"),
                    ),
                    reply("done"),
                )
            )
        )
        assertNotEquals(0L, h)
        try {
            ask(h, "try the shell and write a file")
            assertEquals(2, events.size)
            assertEquals("exec_shell", events[0].first)
            assertFalse(events[0].second)
            assertEquals("write_file", events[1].first)
            assertTrue(events[1].second)
            assertTrue(target.exists())
            assertEquals("hi", target.readText())
        } finally {
            ProjvBridge.eventSink = null
            ProjvBridge.nativeDestroy(h)
        }
    }

    @Test
    fun canWriteVetoRefusesTheDeniedWriteOnly() {
        val w = ws("canwrite")
        val allowed = File(w, "allowed.txt")
        val denied = File(w, "denied.txt")
        denied.writeText("hand-written")
        var asked = 0
        ProjvBridge.writeGuard = { path -> asked++; path.contains("allowed") }
        val h = ProjvBridge.nativeCreate(
            cfg(
                w,
                scripted(
                    reply("", "write_file" to JSONObject().put("path", allowed.absolutePath).put("content", "yes")),
                    reply("", "write_file" to JSONObject().put("path", denied.absolutePath).put("content", "nope")),
                    reply("done"),
                )
            )
        )
        assertNotEquals(0L, h)
        try {
            ask(h, "write both")
            assertEquals("yes", allowed.readText())
            assertEquals("hand-written", denied.readText())
            assertTrue("the hook was asked", asked >= 2)
        } finally {
            ProjvBridge.writeGuard = null
            ProjvBridge.nativeDestroy(h)
        }
    }

    @Test
    fun memoryFilesAreIsolatedBetweenTwoHarnesses() {
        val w = ws("memory")
        val memA = File(w, "memory_a.md")
        val memB = File(w, "memory_b.md")
        val seed = "# Memory\n\n## Profile\n\n## Doing\n\n## Achievement\n"
        memA.writeText(seed)
        memB.writeText(seed)
        val update = JSONObject().put("section", "profile").put("action", "append").put("text", "likes tea")
        val script = scripted(reply("", "update_memory" to update), reply("done"))
        val hA = ProjvBridge.nativeCreate(
            cfg(w, script) { it.put("memoryFile", memA.absolutePath).put("memoryPrompt", "[MEMORY] HOST-A") }
        )
        val hB = ProjvBridge.nativeCreate(
            cfg(w, script) { it.put("memoryFile", memB.absolutePath).put("memoryPrompt", "[MEMORY] HOST-B") }
        )
        assertNotEquals(0L, hA)
        assertNotEquals(0L, hB)
        try {
            ask(hA, "remember this")
            assertTrue(memA.readText().contains("likes tea"))
            assertFalse("B must not see A's memory", memB.readText().contains("likes tea"))
        } finally {
            ProjvBridge.nativeDestroy(hA)
            ProjvBridge.nativeDestroy(hB)
        }
    }

    @Test
    fun sessionsListAndNewChat() {
        val w = ws("sessions")
        val h = ProjvBridge.nativeCreate(cfg(w, scripted(reply("ok"), reply("ok"))))
        assertNotEquals(0L, h)
        try {
            ask(h, "first")
            val one = JSONArray(String(ProjvBridge.nativeSessions(h), Charsets.UTF_8))
            assertEquals(1, one.length())
            val first = one.getJSONObject(0).optString("path")
            assertTrue(first.endsWith(".db"))
            ProjvBridge.nativeNewChat(h)
            ask(h, "second")
            val two = JSONArray(String(ProjvBridge.nativeSessions(h), Charsets.UTF_8))
            assertEquals(2, two.length())
            // reopening the first database brings the first conversation back
            ProjvBridge.nativeWaitIdle(h)
            assertTrue(ProjvBridge.nativeOpenSession(h, first.toByteArray(Charsets.UTF_8)))
            val transcript = JSONArray(String(ProjvBridge.nativeTranscript(h, 0), Charsets.UTF_8))
            var found = false
            for (i in 0 until transcript.length()) {
                if (transcript.getJSONObject(i).optString("text").contains("first")) found = true
            }
            assertTrue(found)
        } finally {
            ProjvBridge.nativeDestroy(h)
        }
    }

    @Test
    fun dailyPaneCanWriteItsReport() {
        val w = ws("daily")
        val report = File(w, "projv_files/daily/reports/2099-01-01.md")
        val h = ProjvBridge.nativeCreate(
            cfg(
                w,
                scripted(
                    reply(
                        "",
                        "write_file" to JSONObject().put("path", report.absolutePath)
                            .put("content", "# 简报\n- 今天没有重要新进展\n"),
                    ),
                    reply("done"),
                )
            ) { it.put("dailyPane", true) }
        )
        assertNotEquals(0L, h)
        try {
            ask(h, "[brief . daily] write the report")
            assertTrue("the resident pane may write under daily/", report.exists())
            assertTrue(report.readText().contains("重要新进展"))
        } finally {
            ProjvBridge.nativeDestroy(h)
        }
    }
}
