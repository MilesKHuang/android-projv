# proJV for Android

住在手机里的私人助手：每天早上写一份**每日简报**，有一个把念头聊清楚的**想法树洞**，只推荐此刻在营业的**好玩的地方**卡片，一个能把目标拆成步骤和提醒的**通用助手**，还有两级**待办清单**。

它不是一个新引擎：每一轮对话都由 [`proJV`](../proJV) 的 C++ 引擎（`projv::Harness`）经一层薄薄的 JNI 桥驱动；这个仓库是 Android 宿主 —— 沙箱目录、通知、Keystore、待办库、常驻的日报调度器 —— 加一套 Jetpack Compose（Material 3）、proJV 配色的界面。

**中英双语**（英文 / 简体中文），跟随系统语言，设置页可随时切换；实现见 [`docs/bilingual.md`](docs/bilingual.md)。

| 首页 | 每日简报 | 想法树洞 | 好玩的地方 |
|---|---|---|---|
| ![home](demo/shots_en/s01_home.png) | ![daily](demo/shots_en/s02_daily_done.png) | ![ideas](demo/shots_en/s03_ideas.png) | ![places](demo/shots_en/s04_places.png) |

演示视频：[`demo/projv_demo.mp4`](demo/projv_demo.mp4)（中文）、[`demo/projv_demo_en.mp4`](demo/projv_demo_en.mp4)（English）。
制作方式见 [`demo/README.md`](demo/README.md)。

## 功能

- **每日简报** —— 常驻的 harness + `DailyScheduler` 线程：每天一份 Markdown 报告
  `projv_files/daily/reports/YYYY-MM-DD.md`，写好后推一条通知；先读上一份，只写真正新发生的事。
  议题和推送时间在设置页配置。
- **想法树洞** —— 多问少答，聊到清楚为止；结论和路径写进 `ideas.md` 记忆。会话按档保存：
  3 天缓冲续聊、保留最近 20 个库；「旧想法」可点开续聊、长按删除。
- **好玩的地方** —— 用定位和 `places.md` 记忆；模型调 `show_places` 出卡片（营业中徽标、
  人均、标签、地址、「在地图里看」、喜欢/不喜欢并写回记忆）。
- **通用助手** —— 能建目标和步骤（`add_goal`/`add_task`）、更新（`update_task`）、设到点提醒
  （`set_alarm`）、发通知（`notify`）；带会话列表与记忆页。
- **待办** —— 目标 → 步骤两级、`AlarmManager` 每日/每周提醒（`RECEIVE_BOOT_COMPLETED` 重新挂上）、
  勾选完成、右下角可手动加目标。目标做完（步骤全部勾完，或点「完成」/`update_goal` 标成 done）会收进
  底部折叠的「已完成」分区，点开还能翻看、可以重新打开；助手能删步骤或整个目标
  （`delete_task` / `delete_goal`，提醒一并取消）。
- **隐私** —— API Key 用 Android Keystore 的 AES-GCM 主密钥加密后存 DataStore
  （`allowBackup=false` + 备份规则排除）；其余数据都在应用私有目录。引擎以
  `BuiltinTools::NoShell` 运行：无 shell、无 pytool、Android 上无进程 runner。
- 工具调用在对话里只是安静的小标签（如「更新待办」），不把工具原始输出丢给用户。

## 目录

| 路径 | 是什么 |
|---|---|
| `app/src/main/java/com/projv/demo/` | Kotlin：`ProjvBridge`（JNI 表面）、`ProjvEngine`（实例 / 会话账本 / 事件）、`Profiles`（四档）、`HostTools`（宿主工具）、`TodoDb`+`Recurrence`、`Alarms`/`Notifications`、`Crypto`（Keystore）、`Prefs`（DataStore）、`Lang`（双语）、`ui/`（Compose） |
| `app/src/main/assets/projv_files/prompts/` | 角色提示词（Daily / Ideas / Places / Assistant）+ compactor，各带 `*.en.md` |
| `app/src/main/assets/projv_files/cacert.pem` | Mozilla CA 捆绑包（mbedTLS 在 Android 上没有系统信任库） |
| `native/projv_jni.cpp` | JNI 桥：UTF-8 `byte[]` 字符串、JSON 结构化数据；`hostReadAsset`/`hostCanWrite`/`hostRunTool`/`hostOnEvent` |
| `native/CMakeLists.txt` | mbedTLS 3.6.2 → libcurl 8.21（`CURL_USE_MBEDTLS`）→ `add_subdirectory(proJV)` → `projv_jni`；16 KB 页对齐 |
| `third_party/mbedtls-3.6.2/` | TLS 后端源码（NDK 不带 OpenSSL） |
| `scripts/` | `build_native.ps1`（两个 ABI → `app/src/main/jniLibs/`）、`test_all.ps1`（单测 + connected + assemble） |
| `docs/` | [`bilingual.md`](docs/bilingual.md)、[`evidence.md`](docs/evidence.md)（设计 07/08 验收对照）、截图 |
| `demo/` | 32 秒演示动画的源码（`web/`、`web_en/`）、截图集（`shots/`、`shots_en/`）、配乐合成与渲染脚本、两份 MP4 |

## 构建

前置：**JDK 17**、Android SDK（**platform 35**、**build-tools 35**、**NDK r27**（实测 `27.2.12479018`）、**SDK CMake 3.22.1**），以及与本目录同级的 [`proJV`](../proJV) 检出（提供 `projv::Harness` 与内置 libcurl）。

```powershell
# 1) 原生库（arm64-v8a + x86_64）-> app/src/main/jniLibs/
powershell -File scripts\build_native.ps1

# 2) debug APK
.\gradlew assembleDebug          # -> app\build\outputs\apk\debug\app-debug.apk

# 3) release APK（已签名；先把 keystore.properties.example 复制成 keystore.properties 填上自己的 keystore）
.\gradlew assembleRelease        # -> app\build\outputs\apk\release\app-release.apk
```

`scripts\build_native.ps1` 自动找 SDK（`ANDROID_HOME` 或 `%LOCALAPPDATA%\Android\Sdk`）、NDK（`ANDROID_NDK_HOME` 或 `sdk\ndk` 下最新一版）和 proJV（`..\..\proJV`，可用 `-ProjvRoot` 指定）。`local.properties`（`sdk.dir=...`）不入库。

安装：`adb install -r app\build\outputs\apk\debug\app-debug.apk`，打开 **proJV**，在设置页填 DeepSeek API Key。

## 测试

```powershell
.\gradlew testDebugUnitTest           # JVM 单测（不需要设备）
.\gradlew connectedDebugAndroidTest   # 模拟器/真机上的 10 条
powershell -File scripts\test_all.ps1 # 以上全部 + assembleDebug
```

- JVM 单测（`app/src/test`）：递推（`next_fire_at`）、记忆文档上限、地点卡片解析、会话账本 3 天策略 —— 16 条。
- Instrumented 测试（`app/src/androidTest`）：`ProjvBridgeTest`（脚本 ask、NoShell 去掉 shell、`canWrite` 拒写、memory 文件隔离、sessions / newChat / openSession、dailyPane 写报告）与 `HostToolsTest`（add_goal / add_task / update_task / list_todo / set_alarm、Keystore 往返）—— 10 条。

## 结构

```
Compose UI ── ProjvEngine ── ProjvBridge (Kotlin) ── JNI ── projv_jni.cpp ── projv::Harness (proJV)
     │            │                                                                  │
     │            ├─ 四档（Daily / Ideas / Places / General），每档一个 harness       │
     │            ├─ 会话账本（3 天续聊、保留 20 个库）                                │
     │            └─ 宿主工具回调（notify / set_alarm / add_goal / ...）              │
     └─ 事件：TextDelta、ToolCall、ToolResult、Phase、Notice、TurnEnd …
```

数据在 `files/projv_files/`（`ideas.md`、`places.md`、`memory.md`、`sessions/<档>/`、`daily/reports/`、`daily/db/`），证书包在 `files/cacert.pem`。

## 已知边界

- Android 上没有 shell：`BuiltinTools::NoShell` 把 `exec_shell`、`task_output`、`format_file` 和 python 工具从模型工具表里去掉。
- 日报调度器跑在进程内（前台服务 + `AlarmManager` 唤醒）；厂商省电策略仍可能清掉它 —— 设置页有电池优化白名单和自启动设置的入口。
- 没有 Key 时对话会真的打到 DeepSeek 并如实显示 HTTP 401。
- release 未开混淆（`isMinifyEnabled = false`）。

## 许可证

MIT —— 见 [LICENSE](LICENSE)。mbedTLS 为 Apache-2.0（`third_party/mbedtls-3.6.2/LICENSE`）；libcurl 与 proJV 在 proJV 仓库；Mozilla CA 捆绑包在 `app/src/main/assets/projv_files/cacert.pem`。
