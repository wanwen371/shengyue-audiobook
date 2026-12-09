# 声阅有声书 · 现代 Android 有声书播放器

> **作者：wanwen（GitHub：[@wanwen371](https://github.com/wanwen371)）**
> 本项目为作者原创设计与实现：独立重写的 Android 有声书播放器，参考了同类产品的公开功能形态，不包含任何原软件代码、资源或商业库。

![Android](https://img.shields.io/badge/Android-8.0%2B-2F5D50)
![Kotlin](https://img.shields.io/badge/Kotlin-2.1.21-7F52FF)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4)
![License](https://img.shields.io/badge/License-MIT-C98B4B)

一个基于 Kotlin + Jetpack Compose + Media3 的**独立原创** Android 有声书播放器：把「文件夹即书」的听书体验，做成结构清晰、可维护、可扩展的现代应用。

![书库](docs/screenshot-library.png)

| 播放器 | 设置 |
|---|---|
| ![播放器](docs/screenshot-player.png) | ![设置](docs/screenshot-settings.png) |

| 空书库 |
|---|
| ![空书库](docs/screenshot-home.png) |


## 0. 项目说明与假设

1. **目标设备是 Android 手机/平板**：原版 `minSdk=32`（Android 12L），新实现放宽到 `minSdk=26`（Android 8.0），`targetSdk=36`。
2. **用户已有本地有声书文件**：项目不内置版权内容，也不提供下载源；需要你把自己的 `mp3/m4a/m4b/flac/opus` 等文件放进手机文件夹。
3. **原版仅做静态分析**：本次未运行原版商业 App，不绕过 PairIP/Billing；所有结论来自清单、反编译与资源。
4. **不自动导入原版数据**：`position.sabp.dat`、`bookmarks.sabp.xml`、`BooksDatabase_v6`、统计目录不会自动迁移；原文件不会被修改或删除。
5. **Windows + JDK 17 + Android SDK 36** 是本次验证环境；项目本身跨平台（macOS/Linux 也可用 Gradle 构建）。
6. **默认不请求网络权限**：新版不上传书库、不内置 Gemini API；如需 AI 辅助，走系统分享/剪贴板（路线图）。
7. **首版功能取舍**：完整实现书库/播放/睡眠/书签/章节/字幕/人物/统计基础；部分原版长尾功能（Cast、MP3→Opus、文件夹视图、摇动重置）列为路线图，见 `docs/03-新旧对比.md`。

## 1. 这是什么

| | 内容 |
|---|---|
| 原目标 | `Smart AudioBook Player 12.0.0.apks`（`ak.alizandro.smartaudiobookplayer`） |
| 原目标 SHA-256 | `0115c1979bc9188011c7b1f87bd3255057f26e9ddaef81368a71dd8329b6a6f0` |
| 新应用 | 声阅有声书 `com.shengyue.audiobook` |
| 新应用版本 | 1.0.0（versionCode 1） |
| 技术栈 | Kotlin 2.1.21、Compose BOM 2025.06.01、Material 3、Media3 1.7.1、Room 2.7.2、DataStore 1.1.7、Coil 3.2.0 |
| 构建 | Gradle 8.13 + AGP 8.10.1 + JDK 17 |
| 验证 | `BUILD SUCCESSFUL`；9 个 JVM 单测全部通过；Android 36 模拟器安装/扫描/播放/字幕/统计实测 |

## 2. 下载与安装

- **Release 下载**：<https://github.com/wanwen371/shengyue-audiobook/releases/latest>
- 直接安装：下载 `ShengYue-1.0.0-release.apk`，在 Android 手机上允许「安装未知来源应用」后安装。
- 命令行安装：

```powershell
adb install -r ShengYue-1.0.0-release.apk
adb shell am start -n com.shengyue.audiobook/com.shengyue.audiobook.ui.MainActivity
```

## 3. 5 分钟快速开始（从源码构建）

```powershell
# 0) 克隆仓库
git clone https://github.com/wanwen371/shengyue-audiobook.git
cd shengyue-audiobook

# 1) 环境（本次已准备；新机器见 docs/04）
$env:JAVA_HOME="D:\dsh\ssh\tools\jdk17"
$env:Path="D:\dsh\ssh\tools\jdk17\bin;D:\dsh\ssh\tools\gradle-8.13\bin;$env:Path"

# 2) 构建（首次会自动下载 Gradle 8.13 发行包）
.\gradlew.bat :app:assembleDebug

# 3) 安装（确保模拟器/真机已连接；也可直接用 dist 下已签名 release）
adb install -r dist\ShengYue-1.0.0-release.apk
# 或：adb install -r app\build\outputs\apk\debug\app-debug.apk

# 4) 启动
adb shell am start -n com.shengyue.audiobook.debug/com.shengyue.audiobook.ui.MainActivity
```

首次使用：点「选择书库文件夹」→ 进入你的 `Audiobooks/书名` 文件夹 → `USE THIS FOLDER` → `ALLOW`。

## 4. 文档导航

| 文档 | 内容 |
|---|---|
| [01 · 逆向分析报告](docs/01-逆向分析报告.md) | 包身份、权限/组件、功能全景、模块关系、关键逻辑、原版设计问题、REA 证据索引 |
| [02 · 架构设计与技术选型](docs/02-架构设计.md) | 为什么选 Compose/Media3/Room、目录结构、数据模型、播放架构、扫描架构、测试策略 |
| [03 · 新旧对比](docs/03-新旧对比.md) | 原版 vs 新版架构、功能对照表、代码级对比、迁移建议 |
| [04 · 运行调试与验证](docs/04-运行调试与验证.md) | 从零构建、模拟器、安装、功能验证清单、调试命令、Release 签名、实测结果 |
| [05 · 常见问题与注意事项](docs/05-常见问题与注意事项.md) | 环境/扫描/播放/睡眠/隐私/REA/路线图 |
| [06 · REA 使用手册](docs/06-REA使用手册.md) | REA 安装、`open_binary`→`inspect_artifact`→`inspect_android_package`→反编译的完整步骤与失败回退 |
| [07 · 核心代码导读](docs/07-核心代码导读.md) | 按文件讲解入口/数据/播放/UI/测试，以及如何扩展功能 |
| [08 · 交付清单](docs/08-交付清单.md) | APK 哈希、测试素材、复现记录、5 分钟验收 |

## 5. 功能一览

- **书库**：多根文件夹（SAF）、每本书独立子文件夹、All/New/Started/Finished 页签、搜索、封面、时长、进度。
- **播放**：播放/暂停、上一/下一文件、15s 后退/30s 前进、0.5–3.0x 变速、跳过静音、音量增强、5 段均衡器、自动回退（精确复刻原版 Small/Medium 分档）。
- **睡眠**：5–90 分钟 / 本文件结束，最后 30 秒淡出。
- **阅读辅助**：书签（增删/跳转）、章节（CUE + 每文件）、SRT 字幕、人物表。
- **系统集成**：MediaSession 媒体通知、锁屏、蓝牙/耳机媒体键、Android Auto 媒体库、桌面小组件、媒体会话。
- **数据**：Room 6 张表、DataStore 设置、统计会话（累计时长）。
- **隐私**：无网络权限、不上传、不内置广告/统计 SDK。

## 6. 目录结构

```
AudiobookPlayer/
├─ app/src/main/java/com/shengyue/audiobook/
│  ├─ AudiobookApp.kt          # Application + 手写 DI
│  ├─ data/                    # Room + DataStore + Repository
│  ├─ playback/                # MediaLibraryService + MediaController + EQ
│  ├─ ui/                      # 单 Activity + Compose 页面/主题
│  ├─ util/                    # 纯 Kotlin：时间/排序/CUE/SRT/自动回退
│  └─ widget/                  # 桌面小组件
├─ app/src/test/               # 9 个 JVM 单测
├─ docs/                       # 本套文档 + 截图
├─ build.gradle.kts
├─ settings.gradle.kts
└─ gradle.properties
```

> 本仓库是源码仓库：`analysis/`（第三方反编译分析产物）与 `dist/`（本地构建产物）不提交到 Git；APK 请从 [Releases](https://github.com/wanwen371/shengyue-audiobook/releases/latest) 下载。

## 7. 实测结果（本机）

| 项目 | 结果 |
|---|---|
| `gradle :app:assembleDebug` | `BUILD SUCCESSFUL` |
| `gradle :app:testDebugUnitTest` | 5 个测试类 / 9 个用例，0 失败 |
| 模拟器 | Android 36 `google_apis` x86_64 |
| 安装 | `Success` |
| 扫描测试书 | 1 本 / 2 文件 / 3 章节（CUE 解析） |
| 播放测试 | 20s + 15s 连续播放，结束状态 `FINISHED`，会话 14,981 ms |
| 字幕 | SRT 按播放位置显示 |
| 媒体会话 | `cmd media_session list-sessions` 可见 |
| 设置 | 主题/速度/跳过静音/自动回退/睡眠/统计 UI 可用 |

## 8. 原创与合规声明

- **本项目由 wanwen（GitHub：[@wanwen371](https://github.com/wanwen371)）原创设计与实现**，是独立重写的 Android 有声书播放器。
- 项目不包含原版 Smart AudioBook Player 的代码、图标、BASS 库、PairIP 或 Google Billing；仅参考了同类产品的公开功能形态。
- 原版功能与名称归其权利人所有，本项目与原软件权利人无隶属关系；商业分发前请自行完成法律与商标审查。
- 第三方依赖使用其各自许可证（AndroidX/Media3/Kotlin 为 Apache-2.0；Coil 为 Apache-2.0）。
- 本项目采用 MIT License，详见 [LICENSE](LICENSE)。


