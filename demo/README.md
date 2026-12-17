# proJV 演示视频（demo）

成片：`projv_demo.mp4`（1920×1080，30 fps，约 32 s，H.264 + AAC 立体声）。
无旁白；画面全部来自真机截图 + web 动画排版，配乐由 `music.py` 纯代码合成（无版权素材）。

## 时间线（`web/app.js` 的 `window.__seek(t)`，全部是 t 的纯函数）

| 时间 | 场 | 内容 | 截图来源 |
|---|---|---|---|
| 0.0–3.0 | 开场 | proJV 字标 + 「你手机里的 AI 助手」 | 文字动画 |
| 3.0–8.0 | ① 每日简报 | 每天早上 9:00，一份只讲你关心议题的简报 | `shots/s02_daily_done.png` |
| 8.0–13.0 | ② 想法树洞 | 把一个念头聊清楚、记下来（聊天 + 记忆页 + 三行打勾） | `shots/s03_ideas.png`、`shots/s07_ideas_memory.png` |
| 13.0–18.5 | ③ 好玩的地方 | 按你的口味找地方；只在营业的才推荐（营业中 / 赞踩 / 地图） | `shots/s04_places.png` |
| 18.5–23.0 | ④ 通用助手 | 聊一句，拆成目标、设好提醒（对话 → 待办清单） | `shots/s05_general.png`、`shots/s06_todo.png` |
| 23.0–27.5 | ⑤ 看得见的过程 | 搜网页 / 读记忆 / 整理卡片 / 更新待办 / 设提醒；数据在本机、Key 加密 | `shots/08_settings.png` |
| 27.5–32.0 | 收尾 | proJV · 你的私人 AI 助手 | 文字动画 |

## 文件清单

| 文件 | 说明 |
|---|---|
| `projv_demo.mp4` | 成片（中文） |
| `projv_demo_en.mp4` | 成片（English） |
| `demo_preview_zh.gif` / `demo_preview_en.gif` | README 里自动播放的动图预览（`make_gifs.py` 从两个 mp4 转的，880 宽 10 fps 调色板 GIF） |
| `make_gifs.py` | 生成上面两个 GIF（需要 imageio-ffmpeg） |
| `music.wav` / `music.py` | 配乐（生成脚本 + 32 s 44.1 kHz 立体声 WAV） |
| `web/index.html` `web/style.css` `web/app.js` | 动画页；`?play=1` 可浏览器实时预览，`window.__seek(t)` 画任意时刻帧 |
| `render.py` | 无头 Chrome（CDP）逐帧 `__seek(t)` 截图 → `frames/f00000.jpg…` → ffmpeg 合成 mp4 |
| `frames/` | 960 张帧（f00000…f00959，1920×1080 JPEG q92），可删；重渲 `python render.py` |
| `preview/` | 版式预览帧（t=1.2/5/10.5/16/21/25.8/29.5） |
| `shots/` | 真机截图素材（见上表，另有 s01_home、s02_daily_working 等） |
| `STATE.md` | 制作过程进度与踩坑记录 |
| `../docs/demo_video_plan.md` | 最初的分镜方案 |

## 重新生成

```bat
python music.py             :: 生成 music.wav
python render.py            :: 渲 960 帧 + ffmpeg → projv_demo.mp4
python render.py 5.0 16.0   :: 只出预览帧到 preview\
```
需要：Chrome（headless）、Python 3 + `websockets` + `imageio_ffmpeg`。

## 截图是怎么拍的（真机 24446acd，Android 17）

- 应用是 `D:\ws\android-projv` 的 debug 包；画图前 `install -r app-debug.apk`。
- 往某一档发消息用 `DemoReceiver`（仅用于录制）：
  `adb shell am broadcast -n com.projv.demo/.DemoReceiver -a com.projv.demo.DEMO_SEND --es profile ideas --es text "…"`
  必须带 `-n`（显式）：不带的话 App 不在前台时 Android 8+ 会把隐式广播丢掉。
- 截图：`adb exec-out screencap -p > shots/xxx.png`。
- 记忆文件：清数据后记忆为空；画面里的树洞/地点记忆是把 `backup\2026-12-17\bk_ideas.md`、`bk_places.md`
  （当天早些时候助手真实写入的）复制回 `files/projv_files/` 后拍的。

## English version

- `projv_demo_en.mp4` — same 32 s cut, English captions (sources: `web_en/`, rendered by `render_en.py` → `frames_en/`).
- Screens for the English cut are in `shots_en/`:
  - `s01_home.png` … `s07_ideas_memory.png` — the Chinese device screenshots with the UI text
    covered and redrawn in English (`build\enify.py`: cover each measured text band with its
    background colour, then draw the English line in the same palette/size). Translation table
    was reviewed before applying.
  - `s07_settings.png` — real English Settings screen from the emulator (projv_pixel, en-US),
    showing the Language selector (`System | 中文 | English`).
  - `s02_daily.png`, `s03_hollow.png`, `s04_places.png`, `s06_todo_empty.png`, `zh_check_home.png`
    — real emulator captures kept as evidence of the bilingual build (English UI + zh switch).
- The app itself is bilingual now: see `../docs/bilingual.md`.

## 在 GitHub README 里播放

- 提交进仓库的 mp4 用相对路径或 `<video src="…">` 在 github.com 上**不会**出现播放器（raw 返回 `application/octet-stream`）。
  所以 README 里嵌的是 **GIF 动图预览**（`demo_preview_*.gif`，自动播放、随处能看），旁边保留两个 mp4 链接下载原片。
- 想让带声音的完整视频在 README 里直接播：在 GitHub 网页的 README 编辑器里把 `projv_demo_en.mp4` 拖进去，
  GitHub 会插入一行 `https://github.com/user-attachments/assets/<uuid>`（单独一行，不要包在 `<video>` 标签里），
  保存后就是内嵌播放器——这条链接是上传后才有的，没法预先写进文件。
