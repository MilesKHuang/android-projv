# 中英双语（App UI + 模型提示词）

## 界面语言怎么定

`Lang.kt`（`com.projv.demo`）：

- `Lang.zh`：当前是否中文。`Lang.init(ctx)`：先看设置页存的语言选择（`SharedPreferences("projv_lang").getString("lang","")`），
  - `""`（跟随系统）→ `ctx.resources.configuration.locales[0].language` 是否以 `zh` 开头（也吃 Android 13+ 的 per-app locale）；
  - `"zh"` / `"en"` → 直接用。
- `fun t(zh: String, en: String)`：顶层函数，按 `Lang.zh` 二选一。**中文原句和英文句子成对写在调用点**，改文案不用跳文件。
- 设置页顶部「语言 / Language」三选：`System` · `中文` · `English` → `Lang.setPref(ctx, v)` 写 SharedPreferences → `Activity.recreate()` 整界面重画。
- `MainActivity.onCreate` 每次 `Lang.init(application)`；`ProjvEngine.init` 也调一次。

## 哪些地方双语的

| 类别 | 位置 | 方式 |
|---|---|---|
| 所有 Compose 界面文案（首页、底部导航、树洞、地点、待办、设置、对话框、占位符、无障碍 desc） | `ui/Screens.kt` `ui/Tabs.kt` | `t(zh, en)`，共 176 处（脚本替换 + 人工校） |
| 档名/副标题、工具动作标签 | `Profiles.kt`（`ProfileId.title/subtitle` 改为 getter，`toolLabel`） | `t(zh, en)` |
| 通知通道名/说明、提醒/天气/日报通知文案、服务通知 | `Alarms.kt` `ProjvEngine.kt` `ProjvService.kt` `Weather.kt` | `t(zh, en)` |
| 定位描述（`[LOCATION]` 块、天气） | `LocationProvider.kt` `ProjvEngine.kt` | `t(zh, en)` |
| 宿主工具的描述与参数说明（给模型看的） | `HostTools.kt` | `t(zh, en)`（英文时模型收到英文描述） |
| 记忆提示词（Ideas/Places/General 三段） | `Profiles.kt` | 中文/英文两份，`t(zh, en)` 选 |
| 角色提示词 + 压缩提示词（5 个） | `assets/projv_files/prompts/*.md` + `*.en.md` | `ProjvEngine.readAsset`：英文时 `x.md` → `x.en.md`（没有英文就退回中文）；`prompts/` 列表把 `x.en.md` 映射回 `x.md` |
| 每日简报的 brief | `ProjvEngine.dailyPrompt` | `t(zh, en)` |

**不翻的**：解析模型中文输出的正则（`标签：`、`24小时/全天`、价格/营业时间正则）——继续认中文格式。

## 验证（模拟器 projv_pixel，locale en-US）

- 首页/设置/树洞/地点/待办英文文案全部生效（`demo/shots_en/s01_home.png`、`s07_settings.png` 等 1080×2400 模拟器真截图）。
- 设置页点「中文」→ recreate → 与原来逐字一致的中文界面；点「English」→ 回英文（`demo/shots_en/zh_check_home.png`）。
- 发一条消息后取会话库：P0 是 `ideas.en.md` 英文提示词（`You are a thinking partner…`，1993 字符）。
- `assembleDebug` + `testDebugUnitTest` 通过。
