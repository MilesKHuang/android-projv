// projv_jni.cpp -- the JNI bridge between the Android app and projv::Harness
// (design 07 section 3.3 C2/C3, design 08 M1).
//
// Shape of the boundary:
//   * every string crosses as UTF-8 bytes (byte[]), never as a jstring: JNI's
//     "modified UTF-8" mangles 4-byte characters (emoji) in both directions;
//   * every structured value (events, sessions, state, the config) is JSON text,
//     parsed on the Kotlin side with org.json -- one string, no field-by-field
//     JNI marshalling;
//   * the Kotlin side is the object com.projv.demo.ProjvBridge: its static
//     methods are the callbacks the engine calls back into (asset reader,
//     write veto, host tools, events).
#include <jni.h>

#include <projv/sdk.h>
#include "json.hpp"
#include "platform/process/system_util_android.h"

#include <memory>
#include <mutex>
#include <string>
#include <vector>

namespace {

JavaVM* g_vm = nullptr;
jclass g_bridge = nullptr;             // global ref to com/projv/demo/ProjvBridge
jmethodID g_readAsset = nullptr;       // static byte[] -> byte[]
jmethodID g_canWrite = nullptr;        // static byte[] -> boolean
jmethodID g_runTool = nullptr;         // static byte[] name, byte[] args -> byte[]
jmethodID g_onEvent = nullptr;         // static long, byte[] json -> void
jmethodID g_onTurnComplete = nullptr;  // static long -> void
jmethodID g_onState = nullptr;         // static long, byte[] json -> void

JNIEnv* envForCurrentThread() {
    if (!g_vm) return nullptr;
    JNIEnv* env = nullptr;
    const jint state = g_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6);
    if (state == JNI_OK) return env;
    if (state == JNI_EDETACHED) {
        if (g_vm->AttachCurrentThread(&env, nullptr) == JNI_OK) return env;
    }
    return nullptr;
}

std::string fromJBytes(JNIEnv* env, jbyteArray arr) {
    if (!arr) return {};
    const jsize n = env->GetArrayLength(arr);
    std::string out(static_cast<size_t>(n), '\0');
    if (n > 0) env->GetByteArrayRegion(arr, 0, n, reinterpret_cast<jbyte*>(&out[0]));
    return out;
}

jbyteArray toJBytes(JNIEnv* env, const std::string& s) {
    jbyteArray arr = env->NewByteArray(static_cast<jsize>(s.size()));
    if (arr && !s.empty()) {
        env->SetByteArrayRegion(arr, 0, static_cast<jsize>(s.size()),
                                reinterpret_cast<const jbyte*>(s.data()));
    }
    return arr;
}

// byte[] -> byte[] through one static Kotlin method. "" on any failure (a Java
// exception is cleared, never left pending across the boundary).
std::string callJavaString(JNIEnv* env, jmethodID mid, const std::string& arg) {
    if (!env || !g_bridge || !mid) return {};
    jbyteArray in = toJBytes(env, arg);
    jobject out = env->CallStaticObjectMethod(g_bridge, mid, in);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        out = nullptr;
    }
    std::string result;
    if (out) {
        result = fromJBytes(env, static_cast<jbyteArray>(out));
        env->DeleteLocalRef(out);
    }
    env->DeleteLocalRef(in);
    return result;
}

bool callCanWrite(const std::string& path) {
    JNIEnv* env = envForCurrentThread();
    if (!env || !g_bridge || !g_canWrite) return true;
    jbyteArray in = toJBytes(env, path);
    const jboolean ok = env->CallStaticBooleanMethod(g_bridge, g_canWrite, in);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        env->DeleteLocalRef(in);
        return false;
    }
    env->DeleteLocalRef(in);
    return ok == JNI_TRUE;
}

std::string callRunTool(const std::string& name, const std::string& args) {
    JNIEnv* env = envForCurrentThread();
    if (!env || !g_bridge || !g_runTool) return "Error: host tool bridge is not attached";
    jbyteArray jn = toJBytes(env, name);
    jbyteArray ja = toJBytes(env, args);
    jobject out = env->CallStaticObjectMethod(g_bridge, g_runTool, jn, ja);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        out = nullptr;
    }
    std::string result = "Error: host tool failed";
    if (out) {
        result = fromJBytes(env, static_cast<jbyteArray>(out));
        env->DeleteLocalRef(out);
    }
    env->DeleteLocalRef(jn);
    env->DeleteLocalRef(ja);
    return result;
}

struct Bridge {
    jlong handle = 0;
    std::unique_ptr<projv::Harness> harness;
    std::mutex scriptMutex;
    size_t scriptCursor = 0;
    std::vector<projv::TestReply> scripted;
    std::string fakeReply;
    bool scriptedMode = false;
    std::unique_ptr<projv::DailyScheduler> daily;
};

void emitEvent(jlong handle, const projv::Event& e) {
    JNIEnv* env = envForCurrentThread();
    if (!env || !g_bridge || !g_onEvent) return;
    nlohmann::json j;
    j["kind"] = static_cast<int>(e.kind);
    j["seq"] = e.seq;
    j["text"] = e.text;
    j["name"] = e.name;
    j["role"] = e.role;
    j["sub"] = e.sub;
    j["id"] = e.id;
    j["phase"] = e.phase;
    j["reason"] = e.reason;
    j["path"] = e.path;
    j["cmd"] = e.cmd;
    j["activity"] = e.activity;
    j["ok"] = e.ok;
    j["hasDiff"] = e.hasDiff;
    j["hasExit"] = e.hasExit;
    j["exitCode"] = e.exitCode;
    j["prompt"] = e.prompt;
    j["completion"] = e.completion;
    // A stream delta or a truncated argument head can carry a partial UTF-8
    // sequence; the strict dump() throws on that, and on a worker thread the
    // uncaught exception is std::terminate (the phone showed SIGABRT with
    // nlohmann type_error.316). Replace invalid bytes, and never let an
    // exception cross back into the engine's turn thread.
    std::string text;
    try {
        text = j.dump(-1, ' ', false, nlohmann::json::error_handler_t::replace);
    } catch (...) {
        return;
    }
    jbyteArray arr = toJBytes(env, text);
    env->CallStaticVoidMethod(g_bridge, g_onEvent, handle, arr);
    if (env->ExceptionCheck()) env->ExceptionClear();
    env->DeleteLocalRef(arr);
}

projv::BuiltinTools builtinFrom(const std::string& s) {
    if (s == "all") return projv::BuiltinTools::All;
    if (s == "readonly") return projv::BuiltinTools::ReadOnly;
    if (s == "none") return projv::BuiltinTools::None;
    return projv::BuiltinTools::NoShell;
}

} // namespace

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*) {
    g_vm = vm;
    JNIEnv* env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
    jclass local = env->FindClass("com/projv/demo/ProjvBridge");
    if (!local) return JNI_ERR;
    g_bridge = static_cast<jclass>(env->NewGlobalRef(local));
    env->DeleteLocalRef(local);
    g_readAsset = env->GetStaticMethodID(g_bridge, "hostReadAsset", "([B)[B");
    g_canWrite = env->GetStaticMethodID(g_bridge, "hostCanWrite", "([B)Z");
    g_runTool = env->GetStaticMethodID(g_bridge, "hostRunTool", "([B[B)[B");
    g_onEvent = env->GetStaticMethodID(g_bridge, "hostOnEvent", "(J[B)V");
    g_onTurnComplete = env->GetStaticMethodID(g_bridge, "hostOnTurnComplete", "(J)V");
    if (!g_readAsset || !g_canWrite || !g_runTool || !g_onEvent) return JNI_ERR;
    return JNI_VERSION_1_6;
}

namespace {

// Every JSON that crosses back to Kotlin goes through here. Model output, tool
// output and stored transcript rows can carry control or half UTF-8 bytes that the
// strict dump() rejects with type_error.316 -- and a C++ exception leaving a JNI
// entry point terminates the process (the phone died in nativeTranscript after
// hostOnTurnComplete).
std::string dumpSafe(const nlohmann::json& j) {
    try {
        return j.dump(-1, ' ', false, nlohmann::json::error_handler_t::replace);
    } catch (...) {
        return "{}";
    }
}

} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_projv_demo_ProjvBridge_nativeCreate(JNIEnv* env, jclass, jbyteArray cfgBytes) {
    const std::string text = fromJBytes(env, cfgBytes);
    nlohmann::json j;
    try {
        j = nlohmann::json::parse(text);
    } catch (...) {
        return 0;
    }
    auto bridge = std::make_unique<Bridge>();
    Bridge* raw = bridge.get();

    projv::HarnessConfig cfg;
    cfg.workspace = j.value("workspace", std::string());
    cfg.dirs.root = j.value("root", std::string());
    cfg.dirs.prompts_dir = j.value("promptsDir", std::string());
    cfg.dirs.squads_dir = j.value("squadsDir", std::string());
    cfg.dirs.skills_dir = j.value("skillsDir", std::string());
    cfg.dirs.sessions_dir = j.value("sessionsDir", std::string());
    cfg.dirs.memory_file = j.value("memoryFile", std::string());
    cfg.dirs.mcp_file = j.value("mcpFile", std::string());
    cfg.role = j.value("role", std::string());
    if (j.contains("blocks") && j["blocks"].is_array()) {
        for (const auto& blk : j["blocks"]) {
            projv::Block b;
            b.name = blk.value("name", std::string());
            b.text = blk.value("text", std::string());
            if (!b.name.empty()) cfg.blocks.push_back(std::move(b));
        }
    }
    cfg.memoryPrompt = j.value("memoryPrompt", std::string());
    cfg.apiKey = j.value("apiKey", std::string());
    cfg.model = j.value("model", std::string());
    cfg.baseUrl = j.value("baseUrl", std::string());
    cfg.maxTokens = j.value("maxTokens", 0);
    cfg.contextWindow = static_cast<size_t>(j.value("contextWindow", 0));
    cfg.maxToolIters = j.value("maxToolIters", 0);
    cfg.contextNotices = j.value("contextNotices", true);
    cfg.turnBlock = j.value("turnBlock", std::string());
    cfg.reasoningEffort = j.value("reasoningEffort", std::string());
    cfg.persistToDisk = j.value("persistToDisk", true);
    cfg.stream = j.value("stream", true);
    cfg.dailyPane = j.value("dailyPane", false);
    cfg.snapshots = false;
    cfg.dynamicBlocks = j.value("dynamicBlocks", true);
    cfg.builtin = builtinFrom(j.value("builtin", std::string("noshell")));

    // The scripted responder: the no-key seam, in order (one reply per model call).
    if (j.contains("scripted") && j["scripted"].is_array() && !j["scripted"].empty()) {
        for (const auto& s : j["scripted"]) {
            projv::TestReply r;
            r.text = s.value("text", std::string());
            if (s.contains("calls")) {
                for (const auto& c : s["calls"])
                    r.calls.push_back({c.value("name", std::string()),
                                       c.value("arguments", std::string())});
            }
            bridge->scripted.push_back(std::move(r));
        }
        bridge->scriptedMode = true;
    } else if (j.contains("fakeReply")) {
        bridge->fakeReply = j.value("fakeReply", std::string());
        bridge->scriptedMode = true;
    }
    if (bridge->scriptedMode) {
        cfg.testResponder = [raw](const std::vector<projv::TestMessage>&) {
            std::lock_guard<std::mutex> lk(raw->scriptMutex);
            if (raw->scripted.empty()) {
                projv::TestReply r;
                r.text = raw->fakeReply;
                return r;
            }
            const size_t i = raw->scriptCursor < raw->scripted.size() ? raw->scriptCursor
                                                                      : raw->scripted.size() - 1;
            ++raw->scriptCursor;
            return raw->scripted[i];
        };
    }

    // Host tools: each one calls back into Kotlin's ProjvBridge.hostRunTool.
    if (j.contains("customTools") && j["customTools"].is_array()) {
        for (const auto& t : j["customTools"]) {
            projv::CustomTool ct;
            ct.name = t.value("name", std::string());
            ct.description = t.value("description", std::string());
            if (t.contains("params")) {
                for (const auto& p : t["params"]) {
                    projv::ToolParam tp;
                    tp.name = p.value("name", std::string());
                    tp.type = p.value("type", std::string("string"));
                    tp.description = p.value("description", std::string());
                    tp.required = p.value("required", false);
                    ct.parameters.push_back(std::move(tp));
                }
            }
            const std::string name = ct.name;
            ct.run = [name](const std::string& args) { return callRunTool(name, args); };
            cfg.customTools.push_back(std::move(ct));
        }
    }

    // Platform hooks (design 07): the app's write veto and its packaged prompts.
    if (j.value("hooks", true)) {
        cfg.platform.canWrite = [](const std::string& path) { return callCanWrite(path); };
        cfg.platform.readAsset = [](const std::string& path) { return callJavaString(envForCurrentThread(), g_readAsset, path); };
    }

    bridge->harness = std::make_unique<projv::Harness>(cfg);
    if (!bridge->harness->ok()) return 0;

    const jlong handle = reinterpret_cast<jlong>(bridge.get());
    bridge->handle = handle;
    bridge->harness->onEvent = [raw](const projv::Event& e) { emitEvent(raw->handle, e); };
    if (g_onTurnComplete) {
        bridge->harness->onTurnComplete = [raw]() {
            JNIEnv* e2 = envForCurrentThread();
            if (e2 && g_bridge && g_onTurnComplete) {
                e2->CallStaticVoidMethod(g_bridge, g_onTurnComplete, raw->handle);
                if (e2->ExceptionCheck()) e2->ExceptionClear();
            }
        };
    }
    bridge.release();
    return handle;
}

extern "C" JNIEXPORT void JNICALL
Java_com_projv_demo_ProjvBridge_nativeDestroy(JNIEnv*, jclass, jlong handle) {
    auto* b = reinterpret_cast<Bridge*>(handle);
    if (b && b->daily) { b->daily->stop(); b->daily.reset(); }
    delete b; // the Harness destructor stops the worker and joins it
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_projv_demo_ProjvBridge_nativeAsk(JNIEnv* env, jclass, jlong handle, jbyteArray text) {
    auto* b = reinterpret_cast<Bridge*>(handle);
    nlohmann::json out;
    if (!b || !b->harness) {
        out["text"] = "";
        out["error"] = "no harness";
        return toJBytes(env, dumpSafe(out));
    }
    // One turn = one scripted reply lineage: reset the cursor so a second ask
    // starts from the top of the script again.
    {
        std::lock_guard<std::mutex> lk(b->scriptMutex);
        b->scriptCursor = 0;
    }
    const std::string answer = b->harness->ask(fromJBytes(env, text));
    out["text"] = answer;
    out["error"] = b->harness->askError();
    return toJBytes(env, dumpSafe(out));
}

extern "C" JNIEXPORT void JNICALL
Java_com_projv_demo_ProjvBridge_nativeSubmit(JNIEnv* env, jclass, jlong handle, jbyteArray text) {
    auto* b = reinterpret_cast<Bridge*>(handle);
    if (!b || !b->harness) return;
    {
        std::lock_guard<std::mutex> lk(b->scriptMutex);
        b->scriptCursor = 0;
    }
    b->harness->submitAsync(fromJBytes(env, text));
}

extern "C" JNIEXPORT void JNICALL
Java_com_projv_demo_ProjvBridge_nativeCancel(JNIEnv*, jclass, jlong h) {
    auto* b = reinterpret_cast<Bridge*>(h);
    if (b && b->harness) b->harness->cancel();
}

extern "C" JNIEXPORT void JNICALL
Java_com_projv_demo_ProjvBridge_nativeWaitIdle(JNIEnv*, jclass, jlong h) {
    auto* b = reinterpret_cast<Bridge*>(h);
    if (b && b->harness) b->harness->waitIdle();
}

extern "C" JNIEXPORT void JNICALL
Java_com_projv_demo_ProjvBridge_nativeNewChat(JNIEnv*, jclass, jlong h) {
    auto* b = reinterpret_cast<Bridge*>(h);
    if (b && b->harness) b->harness->newChat();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_projv_demo_ProjvBridge_nativeOpenSession(JNIEnv* env, jclass, jlong h, jbyteArray path) {
    auto* b = reinterpret_cast<Bridge*>(h);
    if (!b || !b->harness) return JNI_FALSE;
    return b->harness->openSession(fromJBytes(env, path)) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_projv_demo_ProjvBridge_nativeSessions(JNIEnv* env, jclass, jlong h) {
    auto* b = reinterpret_cast<Bridge*>(h);
    nlohmann::json out = nlohmann::json::array();
    if (b && b->harness) {
        for (const auto& s : b->harness->sessions()) {
            out.push_back({{"path", s.path}, {"title", s.title}, {"updatedAt", s.updatedAt}});
        }
    }
    return toJBytes(env, dumpSafe(out));
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_projv_demo_ProjvBridge_nativeState(JNIEnv* env, jclass, jlong h) {
    auto* b = reinterpret_cast<Bridge*>(h);
    nlohmann::json out;
    if (b && b->harness) {
        const projv::HarnessState s = b->harness->state();
        out["phase"] = s.phase;
        out["activity"] = s.activity;
        out["busy"] = s.busy;
        out["promptTokens"] = s.promptTokens;
        out["completionTokens"] = s.completionTokens;
        out["messageCount"] = s.messageCount;
        out["pressure"] = s.pressure;
        out["errorText"] = s.errorText;
    }
    return toJBytes(env, dumpSafe(out));
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_projv_demo_ProjvBridge_nativeTranscript(JNIEnv* env, jclass, jlong h, jlong afterId) {
    auto* b = reinterpret_cast<Bridge*>(h);
    nlohmann::json out = nlohmann::json::array();
    if (b && b->harness) {
        for (const auto& it : b->harness->transcriptSince(static_cast<long long>(afterId))) {
            nlohmann::json o;
            o["id"] = it.id;
            o["role"] = it.role;
            o["text"] = it.text;
            o["name"] = it.name;
            o["toolCallId"] = it.toolCallId;
            o["reasoning"] = it.reasoning;
            o["diff"] = it.diff;
            nlohmann::json calls = nlohmann::json::array();
            for (const auto& c : it.calls)
                calls.push_back({{"name", c.name}, {"arguments", c.arguments}});
            o["calls"] = calls;
            out.push_back(o);
        }
    }
    return toJBytes(env, dumpSafe(out));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_projv_demo_ProjvBridge_nativeTurns(JNIEnv*, jclass, jlong h) {
    auto* b = reinterpret_cast<Bridge*>(h);
    return (b && b->harness) ? b->harness->turns() : 0;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_projv_demo_ProjvBridge_nativeSetModel(JNIEnv* env, jclass, jlong h, jbyteArray model) {
    auto* b = reinterpret_cast<Bridge*>(h);
    if (!b || !b->harness) return JNI_FALSE;
    return b->harness->setModel(fromJBytes(env, model)) ? JNI_TRUE : JNI_FALSE;
}

// --- the daily scheduler (design 08 M4) -------------------------------------
// The routine.json is the schema documented in projv/sdk.h (DailyRoutine); the
// scheduler owns its thread, submits its due tasks through the harness, and the
// app hears about the finished report through the same event stream (TurnEnd).
extern "C" JNIEXPORT jint JNICALL
Java_com_projv_demo_ProjvBridge_nativeDailyStart(JNIEnv* env, jclass, jlong h,
                                                 jbyteArray routineJson, jbyteArray dailyRoot) {
    auto* b = reinterpret_cast<Bridge*>(h);
    if (!b || !b->harness) return 2;
    projv::DailyRoutine routine;
    std::string err;
    if (!projv::parseRoutine(fromJBytes(env, routineJson), routine, err)) return 1;
    if (b->daily) {
        b->daily->stop();
        b->daily.reset();
    }
    b->daily = std::make_unique<projv::DailyScheduler>(*b->harness, routine,
                                                       fromJBytes(env, dailyRoot));
    if (!b->daily->error().empty()) {
        b->daily.reset();
        return 3;
    }
    b->daily->start();
    return 0;
}

extern "C" JNIEXPORT void JNICALL
Java_com_projv_demo_ProjvBridge_nativeDailyStop(JNIEnv*, jclass, jlong h) {
    auto* b = reinterpret_cast<Bridge*>(h);
    if (b && b->daily) {
        b->daily->stop();
        b->daily.reset();
    }
}

// --- TLS trust on Android -----------------------------------------------------
// mbedTLS has no CA store of its own and the NDK ships none, so libcurl would
// refuse every certificate. The app copies the Mozilla bundle (shipped as an
// asset) into its files dir and names it here before the first request; curl
// reads CURL_CA_BUNDLE when it creates the easy handle.
extern "C" JNIEXPORT void JNICALL
Java_com_projv_demo_ProjvBridge_nativeSetCaBundle(JNIEnv* env, jclass, jbyteArray path) {
    const std::string p = fromJBytes(env, path);
    if (!p.empty()) {
        setenv("PROJV_CA_BUNDLE", p.c_str(), 1);
        setenv("SSL_CERT_FILE", p.c_str(), 1);
    }
}


// --- host directories (design 07 B1) -----------------------------------------
// The one thing SystemUtil needs from an Android host: the app's sandbox dirs.
// Called once from ProjvEngine before any harness exists.
extern "C" JNIEXPORT void JNICALL
Java_com_projv_demo_ProjvBridge_nativeSetHostDirs(JNIEnv* env, jclass, jbyteArray filesDir,
                                                  jbyteArray cacheDir) {
    projv::android::setHostDirs(fromJBytes(env, filesDir), fromJBytes(env, cacheDir));
}
