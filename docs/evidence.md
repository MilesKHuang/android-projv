# 验收对照与证据（design 07 / 08）

机器：Windows + AVD `projv_pixel`（Android 16 / x86_64）；proJV 分支 `feat/platform-android`（`d621365`、`b936f57`）。
标 ✔ = 本机实跑通过；◐ = 代码就位、需要真机/真 Key 才能验证；✖ = 未做。

## 一、设计 07 §2.6 macOS 10.13/14

| 项 | 状态 | 证据 |
|---|---|---|
| 最低系统 10.13 可编（`PROJV_LEGACY_FS` + boost） | ◐ | `projv_harness/platform/fs_compat.h`（boost 垫片：时间、`weakly_canonical`、`relative`、`u8path`）；本机无 Mac 工具链，未编译 |
| toml11 替换，config 行为不变 | ✔ | `toml11 v4.4.0`；`tests/unit/test_config.cpp` 14/14；Windows ctest 22/22 |
| `01_ask` 在 10.13/14 / 现代 macOS 跑出 Hello proJV | ◐ | 需 Mac 机器 |
| 现代 macOS 不定义 legacy 宏仍用 std::filesystem | ✔ | `test_fs_compat.cpp` 断言 `fs::path == std::filesystem::path`（Windows 同样走该分支） |

## 二、设计 07 §3.5 Android

| 项 | 状态 | 证据 |
|---|---|---|
| NDK 编出 arm64-v8a / x86_64 静态库 | ✔ | `build/native-x86_64/libprojv_jni.so`、`build/native-arm64-v8a/libprojv_jni.so`（各带 `projv/libproJV_lib.a`，含 SQLiteCpp + mbedTLS + curl） |
| 最小链 `initHarness` + `ask`（fake responder）返回字符串 | ✔ | `ProjvBridgeTest.askReturnsTheScriptedReply`（connected 通过） |
| `builtin = NoShell`：文件读写/检索在，无 `exec_shell`/`task_output`/`pytool` | ✔ | `ProjvBridgeTest.noShellKeepsFileToolsAndDropsTheShell`；`platform_goal` 断言请求体里没有这三个名字、有 read_file/write_file/update_memory |
| `canWrite` 拒绝越权（每轮同步到线程生效） | ✔ | `ProjvBridgeTest.canWriteVetoRefusesTheDeniedWriteOnly`（写被拒、读仍通、被拒文件未被改）；`test_platform_hooks.cpp`（thread_local：一个线程的钩子另一个线程看不到；抛异常 = 拒绝） |
| prompts 从 assets 读（`readAsset`） | ✔ | `ProjvEngine.readAsset` + `ProjvBridge.hostReadAsset`；`platform_goal` 的 readAsset 两条；真机：四档的 role 全部来自 assets 的 `prompts/*.md`（请求体里出现 role 文本即证） |
| 桌面不设 `platform`/`NoShell` 行为不变 | ✔ | Windows ctest 22/22；`tests/baseline/run.py --check` 四条全 OK |

## 三、设计 08 §1.5 memoryPrompt

| 项 | 状态 | 证据 |
|---|---|---|
| 默认配置下 baseline `--check` 一致 | ✔ | `all baselines identical` |
| 传 `memoryPrompt` 后 `[MEMORY]` 块随之改变、其余不变 | ✔ | `platform_goal` 4 条（HOST BLOCK PROMPT 出现、内置抬头消失、三节与条目不变、空值回内置）；`test_platform_hooks.cpp` 2 条（含上限仍生效） |
| 两实例不同 memory_file + memoryPrompt + sessions_dir 互不可见 | ✔ | `ProjvBridgeTest.memoryFilesAreIsolatedBetweenTwoHarnesses`（A 写 likes tea，B 看不到） |
| 空 `memory_file` = 无 memory 块、无 update_memory | ✔ | 沿用未改动路径（`tools.cpp` `if (!memoryFile.empty())`）；`ProjvBridgeTest` 的 noShell 测试以 `memoryFile=""` 建实例，`update_memory` 不在表内 |

## 四、设计 08 §2.5 验收

| 项 | 状态 | 证据 |
|---|---|---|
| NDK 编出 arm64-v8a，App 能开对话 | ✔ | 见上；模拟器实拍 `docs/screenshots/01..09` |
| `ask` 流式显示 | ◐ | `stream=true`，`TextDelta` → `ChatState.streaming` → 气泡；本机无 Key，真实流式未演示（401 前没有 delta） |
| BYOK：key → Keystore 加密 → 重启可用 | ✔ | `HostToolsTest.keystoreEncryptsAndDecrypts`（AES-GCM 往返、随机 IV、坏密文 null）；主密钥在 AndroidKeyStore，进程重建后仍在 |
| 简报：`DailyScheduler` 定时生成 md → TurnEnd 推送 → md 阅读器能看 | ◐ | 生成与写盘：`dailyPaneCanWriteItsReport`；推送：`notifyDailyReady`；阅读器：`DailyTab` + `ReportScreen`（实拍 02）；**到点自动触发**未在模拟器等表，而「立即生成」与调度器用同一份提交文本 |
| 简报不发散：只讲配置议题 | ◐ | 由 `prompts/daily.md` 约束；模型行为需真 Key |
| 树洞：落盘 ideas 记忆，旧想法能翻回、能续聊 | ✔ | memory 隔离测试；`sessionsListAndNewChat`（newChat 后 2 个库，`openSession` 翻回旧库有第一轮内容）；`IdeasTab` 三页签 |
| 地点：卡片 + 👍/👎 写入 places 记忆 | ✔ | `PlaceCardsTest`（三种写法解析、投票附着）；`HostTools.dispatch("like_place")` → `PlacesStore.vote` + `MemoryDoc.appendToFile(places.md, Achievement)`，`MemoryDocTest` 覆盖格式与上限 |
| 通用：拆解目标写入 Todo 表，App 显示、可完成、到点提醒 | ✔ | `HostToolsTest`（add_goal/add_task/update_task/list_todo/set_alarm、next_fire_at 在未来、done_at 落库）；`TodoTab`（实拍 05/07）；`AlarmScheduler` + `AlarmReceiver` |
| 隔离：四入口记忆与历史互不串 | ✔ | 每档独立 `sessions/<档>` 与 memory 文件（`Profiles.sessionsSubdir/memoryFileName`）；隔离测试见上 |
| 3 天开新库；旧库仍能在该入口历史里翻回 | ✔ | `SessionLedger.shouldResume` 7 条断言（71h 续、73h 不续、库不存在不续）；`ProjvEngine.open` 调用它 |
| 日报独立：写 `daily/reports/` 成功，用户入口无该权限 | ✔ | `dailyPaneCanWriteItsReport`（dailyPane=true 可写）；非 resident 入口该目录是隐藏根（`ToolPaths::forSession`，既有行为 + ctest） |
| `builtin=NoShell`；`canWrite` 拒绝越权 | ✔ | 见 §二 |
| 桌面行为不变（原测试全绿） | ✔ | Windows ctest 22/22；baseline 4/4 |

## 五、本机跑过的命令与结果

```
proJV（Windows, C++17）
  ctest --test-dir build -C Release          -> 100% tests passed, 0 tests failed out of 22
  python tests/baseline/run.py --check        -> all baselines identical

Demo（Android）
  scripts\build_native.ps1                    -> x86_64 与 arm64-v8a 的 libprojv_jni.so（strip 后 6.6 / 6.3 MB）
  gradle testDebugUnitTest                    -> MemoryDocTest 4/4, PlaceCardsTest 3/3, RecurrenceTest 7/7
  gradle connectedDebugAndroidTest            -> Starting 10 tests, Finished 10 tests, BUILD SUCCESSFUL
  gradle assembleDebug                        -> app-debug.apk（两 ABI，约 28.8 MB）

模拟器手动验证
  未配置 Key 发一句 hello -> HTTP 401 auth error 原文显示（TLS 校验通过、请求抵达 api.deepseek.com）
```

## 六、本轮在真机上才会暴露、已修的问题

1. **`newChat` 同秒撞库**（`engine.cpp`）：`session_YYYYMMDD_HHMMSS.db` 同秒重名 → 新会话落进旧库。改为撞名时 `_2/_3` 顺延。`sessionsListAndNewChat` 先红后绿。
2. **Android HTTPS 无信任根**（`deepseek.cpp`）：mbedTLS 无 CA 库，curl 8.21 又不读 `CURL_CA_BUNDLE` 环境变量。加 `PROJV_CA_BUNDLE` → `CURLOPT_CAINFO`，APK 带 `cacert.pem`。
3. **首页草稿没交给对话页**、**system 行被当成气泡画**（`ui/Screens.kt`）：修后实拍。

## 七、文档复核（逐句读 07 / 08 对代码，`7d1fdfc` 之后）

第一轮交付后把两份文档重新逐句对了一遍，找出 6 处「文档要求而没做 / 做了一半」的缺口，已全部补掉；1 处刻意保留。

| 文档出处 | 要求 | 复核前 | 现在 |
|---|---|---|---|
| 07 §2.4 | `PROJV_LEGACY_FS`「由 CMake 在旧 mac / 需要时定义」 | 宏只在 `fs_compat.h` 里，CMake 从未定义它，也没有 Boost 查找 | `CMakeLists.txt` 新增 `option(PROJV_LEGACY_FS)` + `find_package(Boost COMPONENTS filesystem)` + 链接；默认 OFF，现代构建零变化 |
| 07 §4 | ARM64「留一条说明」 | 无 | `docs/en/01_build.md`、`docs/zh/01_build.md` 第 6 节：三条自编命令 + Android 嵌入说明 + 包名 `-x64` 的说明 |
| 07 §3.2 B1 | `system_util_android.cpp` 提供 `getFilesDir`/`getExternalFilesDir` | `setHostDirs` 写了但**没有任何调用方** | `projv_jni.cpp` 新增 `nativeSetHostDirs`，`ProjvEngine` 初始化时传 `filesDir`/`cacheDir` |
| 08 §0 / §2.1 | 用户三入口「进入才 new，退出即析构」 | `close()` 写了但 UI 从不调用（打开后活到进程结束） | `ChatScreen`/`IdeasTab`/`PlacesTab` 的 `DisposableEffect.onDispose` 调 `engine.close(...)` |
| 08 §0 / §2.1 | 后台靠 `AlarmManager`/`WorkManager` 拉活，到点继续 | 只有进程活着时 `DailyScheduler` 线程会触发，进程被杀就没了 | `DailyAlarmScheduler`（`nextFire` 算下一次）+ `DailyWakeReceiver`（拉起引擎 → `runDailyNow` → 排下一天）+ 开机重排 + 设置变更重排；request code 固定 990001 |
| 08 §2.2 | 简报通知「点开看全文」 | 通知点击只打开 App 首页 | `Notifications.show(..., openDaily=true)` 带 `open_daily` extra；`MainActivity` 处理 `onNewIntent`；`ProjvApp` 收到 `NavIntent` 后直接打开最新一份简报全文 |
| 08 附录 A.3/A.4 | 四段 prompt 逐字 | places、assistant 两段被我改过三处（👍/👎 改成文字、「活动/或」、直引号改弯引号） | 四段从文档代码块直接同步，`diff_prompts.py` 比对：A.1–A.4 全部 IDENTICAL |
| 08 §3.3 | 「用后清 char 数组」 | `Crypto.wipe` 存在但从未调用（解密出来是 `String`） | **保留未做**：`HarnessConfig.apiKey` 是 `std::string` 按值传，Kotlin 侧清 `CharArray` 只是表演；如实记在这里 |

复核后重跑：Windows `ctest` 22/22、`baseline --check` 四份一致；Android 两个 ABI 重编、JVM 14/14、connected 10/10、`assembleDebug` 成功、装回模拟器正常打开。

仍未达成的（与第一轮相同，属客观条件）：macOS 未真编译（无 Mac 工具链；`PROJV_LEGACY_FS` 路径现在只差 Boost 与一台 10.13/14 的机器）、Linux 未编译、真 Key 的流式与模型行为未验。

## 八、真机（小米 25113PN0EC，Android 17，arm64-v8a）上的三个问题与修复

用户在真机上试用后报出三处，逐条定位并修掉：

| 问题 | 根因 | 修复 | 验证 |
|---|---|---|---|
| 输入框按 Enter 换行；键盘弹起后看不到正在输入的字和发送箭头 | ① 输入框没设 IME 动作，回车 = 换行；② 首页的 `Column` 不可滚动，键盘把高度压小后三张入口卡把底部输入行挤出了屏幕（聊天页列表可压缩，所以只有首页坏） | 首页改成「头部+卡片可滚动 + 输入行钉底」；两个输入框都设 `imeAction = Send`，回车/键盘「发送」键即发送并收键盘；首页发送后把草稿交接给对话页 | 真机：首页输入 → 键盘右下角变成「发送」→ 点它跳到通用助手并带上草稿、键盘收起；对话页输入 ping → 发送 → 收到 Pong，键盘收起 |
| 好玩的地方用到一半闪退 | `events::toolArgsHead()` 按 400 **字节**截断工具参数，把中文 UTF-8 截成半截；JNI 桥 `nlohmann::json::dump()` 默认严格校验 UTF-8，抛 `type_error.316`，工作线程未捕获 → SIGABRT（crash 缓冲区原文可查） | ① 根因：`toolArgsHead` 回退到 UTF-8 字符边界（proJV `a24a4e4`，3 个 doctest / 37 断言）；② JNI 桥 `dump()` 改用 `error_handler_t::replace` 并 try/catch | 真机：地点页发中文查询 → 模型 `list_dir`/`read_file` 工具调用 → 中文回复三家店，进程存活、crash 缓冲区无新记录 |
| 系统提示 .so 没有 16 KB 对齐 | NDK r27c 默认 `max-page-size=4096`，LOAD 段对齐 `0x1000` | `native/CMakeLists.txt` 加 `add_link_options(-Wl,-z,max-page-size=16384)` | `llvm-readelf -l`：三个 LOAD 段 Align 均为 `0x4000`（x86_64 与 arm64-v8a 都重编） |

顺带修的两处体验问题：回复落在屏幕下方、聊天不自动滚动（`rememberLazyListState` + 滚动到最新一行）；地点卡片解析只认「- **名字** — 理由」的行内写法，而模型实际写的是「编号 + **名字**（地址）+ 理由段 + 标签：甲 · 乙」，卡片条出不来（`parsePlaceCards` 重写，`PlaceCardsTest` 增一条真实写法用例，4/4）。

真机实拍：`docs/screenshots/10_device_home.png`（首页）、`11_device_places_cards.png`（卡片条 + 真实中文回复）。

## 九、第二轮真机反馈：再闪退 + 位置

| 事项 | 根因 / 设计 | 修复 / 落点 | 验证 |
|---|---|---|---|
| 还是闪退 | 上次只修了事件流 `emitEvent`；`nativeTranscript`（回合结束刷新转录时调用）等 5 个 JNI JSON 出口仍用严格 `dump()`。模型回复里的控制字节（0x08）让 `nlohmann::json::dump()` 抛 `type_error.316`，C++ 异常越过 JNI 边界 → SIGABRT（栈：`hostOnTurnComplete → ProjvEngine$5 → nativeTranscript`） | `projv_jni.cpp` 全部 JSON 出口统一 `dumpSafe()`（`error_handler_t::replace` + try/catch），删掉未用的 `toJsonBytes` | 真机地点页完整走完一轮（工具调用 + 长中文回复），进程存活，crash 缓冲区无新记录 |
| 「好玩的地方」不能拿定位 | 之前没接位置 | 新增 `LocationProvider.kt`：系统 `LocationManager`（GPS/NETWORK/PASSIVE 最后已知位置，否则 API 30+ `getCurrentLocation`），不依赖 Play 服务；Manifest 加 `ACCESS_FINE/COARSE_LOCATION`；地点页顶部显示位置 + 「允许定位/重新定位」按钮（运行时权限）；JNI `nativeCreate` 解析 `blocks`，位置作为 `[LOCATION]` 固定块注入「地点」档（拿到新位置后关闭该档实例，下一轮按新配置重建） | 真机：`位置：纬度 31.19352，经度 121.52862（精度约 30 米，22:16 定位）`；发查询后模型回复「…离你在南码头一带的定位不近，打车大概半小时」 |
