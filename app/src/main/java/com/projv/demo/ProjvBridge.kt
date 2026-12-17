package com.projv.demo

import org.json.JSONObject

/**
 * The one door to the native engine (design 07 section 3.3, design 08 M1).
 *
 * Two rules keep this boundary small:
 *  - every string crosses as UTF-8 bytes, never as a jstring: JNI's modified UTF-8
 *    mangles 4-byte characters (emoji) in both directions;
 *  - every structured value is one JSON string, parsed here with org.json.
 *
 * The static `host*` methods are not called by Kotlin: the native library looks
 * them up by name in JNI_OnLoad and calls them back (asset reader, write veto,
 * host tools, events). Everything they touch is installed by ProjvEngine before
 * the first harness exists.
 */
object ProjvBridge {
    init {
        System.loadLibrary("projv_jni")
    }

    // --- the native surface --------------------------------------------------
    external fun nativeCreate(cfgJson: ByteArray): Long
    external fun nativeDestroy(handle: Long)
    external fun nativeAsk(handle: Long, text: ByteArray): ByteArray
    external fun nativeSubmit(handle: Long, text: ByteArray)
    external fun nativeCancel(handle: Long)
    external fun nativeWaitIdle(handle: Long)
    external fun nativeNewChat(handle: Long)
    external fun nativeOpenSession(handle: Long, path: ByteArray): Boolean
    external fun nativeSessions(handle: Long): ByteArray
    external fun nativeState(handle: Long): ByteArray
    external fun nativeTranscript(handle: Long, afterId: Long): ByteArray
    external fun nativeTurns(handle: Long): Int
    external fun nativeSetModel(handle: Long, model: ByteArray): Boolean
    external fun nativeDailyStart(handle: Long, routineJson: ByteArray, dailyRoot: ByteArray): Int
    external fun nativeDailyStop(handle: Long)
    external fun nativeSetCaBundle(path: ByteArray)
    external fun nativeSetHostDirs(filesDir: ByteArray, cacheDir: ByteArray)

    // --- host callbacks (called from native code) ---------------------------
    @Volatile var assetReader: ((String) -> String)? = null
    @Volatile var writeGuard: ((String) -> Boolean)? = null
    @Volatile var toolRunner: ((String, String) -> String)? = null
    @Volatile var eventSink: ((Long, JSONObject) -> Unit)? = null
    @Volatile var turnCompleteSink: ((Long) -> Unit)? = null

    @JvmStatic
    fun hostReadAsset(path: ByteArray): ByteArray {
        val key = String(path, Charsets.UTF_8)
        val value = try {
            assetReader?.invoke(key) ?: ""
        } catch (t: Throwable) {
            ""
        }
        return value.toByteArray(Charsets.UTF_8)
    }

    @JvmStatic
    fun hostCanWrite(path: ByteArray): Boolean {
        val full = String(path, Charsets.UTF_8)
        return try {
            writeGuard?.invoke(full) ?: true
        } catch (t: Throwable) {
            false
        }
    }

    @JvmStatic
    fun hostRunTool(name: ByteArray, args: ByteArray): ByteArray {
        val n = String(name, Charsets.UTF_8)
        val a = String(args, Charsets.UTF_8)
        val result = try {
            toolRunner?.invoke(n, a) ?: "Error: no host tool named $n"
        } catch (t: Throwable) {
            "Error: ${t.message ?: "host tool failed"}"
        }
        return result.toByteArray(Charsets.UTF_8)
    }

    @JvmStatic
    fun hostOnEvent(handle: Long, json: ByteArray) {
        val obj = JSONObject(String(json, Charsets.UTF_8))
        eventSink?.invoke(handle, obj)
    }

    @JvmStatic
    fun hostOnTurnComplete(handle: Long) {
        turnCompleteSink?.invoke(handle)
    }
}
