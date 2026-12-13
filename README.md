# 声阅（ShengYue）

> 面向 Android 平台的本地有声书播放器。设计目标为在移动场景下播放设备本地的音频文件，不依赖网络、账号与云端服务。

> **状态：阿尔法测试（Alpha，0.1.x）。** 当前版本尚未达到稳定发布标准，功能与数据格式可能发生变更，不建议用于生产环境或将本项目作为唯一数据副本。

---

## 目录

- [项目定位](#项目定位)
- [界面预览](#界面预览)
- [功能特性](#功能特性)
- [核心设计决策](#核心设计决策)
- [技术选型](#技术选型)
- [项目结构](#项目结构)
- [构建与运行](#构建与运行)
- [测试](#测试)
- [实现要点](#实现要点)
- [已知限制](#已知限制)
- [后续计划](#后续计划)
- [许可证](#许可证)

---

## 项目定位

该项目的设计目标为在移动场景下播放设备本地的音频文件。现有同类应用普遍要求账号登录，或将「文件夹即一本书」的整理方式实现为专辑导入流程，与既有的书库组织习惯不匹配。因此本项目的功能范围限定为三项：将本地文件夹映射为书架、记录并恢复播放位置、在无网络环境下稳定播放。

有声书按「一本书一个文件夹」的方式组织：

```
Audiobooks/
├── 三体/
│   ├── 001.mp3
│   ├── 002.mp3
│   └── ...
├── 明朝那些事儿/
│   ├── 第一卷/
│   │   ├── 001.mp3
│   │   └── ...
│   └── 第二卷/
└── 一个单文件的有声书.m4b
```

该结构对使用者而言含义明确，但部分播放器要求先导入为「专辑」，或将每一集作为独立曲目加入播放列表，导致集与集之间缺少连续播放关系。本项目的处理方式为：应用启动后直接呈现书架，一本书作为一个整体，进入播放页后从上次停止的位置继续播放。

设计约束如下：

- **不设账号体系**。书籍数据保存在设备本地，不上传至任何服务器。
- **不申请 `INTERNET` 权限**。应用不具备网络访问能力。
- **支持大容量书库**。单个文件夹包含三千余个音频文件时可正常完成扫描与导入。

### 版本信息

| 项 | 值 |
|---|---|
| 应用名 | 声阅（ShengYue） |
| 包名 | `com.shengyue.audiobook` |
| versionName | 0.1.4（阿尔法测试） |
| versionCode | 5 |
| minSdk | 26（Android 8.0） |
| targetSdk / compileSdk | 36 |
| 声明权限 | `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_MEDIA_PLAYBACK`、`WAKE_LOCK`、`POST_NOTIFICATIONS`、`MODIFY_AUDIO_SETTINGS` |
| 许可证 | MIT |

## 界面预览

书库以书脊列表呈现，条目左侧的竖线表示阅读状态：黄铜色表示未开始，松绿色表示在听，灰绿色表示已读完。

<img src="docs/screenshot-library-new.png" width="320" alt="书库">

播放页放大显示封面，下方依次提供进度、快退与快进、倍速、定时、书签、章节、均衡器、人物表、字幕等操作入口。

<img src="docs/screenshot-player-new.png" width="320" alt="播放器">

导入过程以可随时取消的进度面板呈现，三千个文件约需二十秒。

<img src="docs/screenshot-import.png" width="320" alt="导入">

## 功能特性

**书库**

- 文件夹即书：选定一个根文件夹后，其中每个包含音频文件的子文件夹构成一本书
- 多碟结构（如 `卷一/disc1/`）合并为同一本书，不产生重复条目
- 书名取文件夹名，不取首个音频文件的 ID3 标题
- 搜索覆盖书名、作者与文件夹名
- 顶部「正在收听」Spotlight 卡片展示当前进度并支持一键续播；底部悬浮胶囊导航切换「书库 / 在听 / 统计 / 设置」
- 支持通过长按或条目右侧菜单修改阅读状态与删除书籍

**播放**

- 基于 Media3 ExoPlayer，支持后台播放、通知栏控制、锁屏控制、蓝牙耳机控制与 Android Auto 媒体浏览
- 断点续听：退出应用后再次进入，从上次停止的位置继续播放
- 倍速范围 0.5× 至 3.0×
- 快退 15 秒，快进 30 秒
- 自动回听：暂停时间越长，恢复播放时回退的秒数越多，回退幅度分档可调
- 支持跳过静音段
- 睡眠定时：到达设定时间后音量淡出并暂停播放，亦可设定为本章结束时停止
- 五段均衡器与音量增强

**阅读辅助**

- 章节：优先读取 `.cue` 文件，缺失时按音频文件切分
- 书签：记录播放位置，可附加备注
- 人物表：维护书籍相关的角色清单
- 字幕：自动匹配同目录下的同名 `.srt` 文件，随播放进度显示

**系统集成与外观**

- 深浅色主题，支持跟随系统；Android 12 及以上支持动态取色
- 桌面小组件提供播放控制
- 记录累计收听时长

## 核心设计决策

### 书名取文件夹名而非 ID3 标题

初期实现为「优先取首个文件的 ID3 `TITLE`，缺失时回退到文件夹名」。实际使用中该策略不可行：有声书每一集的 ID3 标题通常为「第01集」「第02集」，书架会因此出现大量同名条目。此外，云盘 provider 返回的 `documentId` 为不透明哈希，由其推导的 `folderName` 不具备可读性。

现实现为：书名一律等于文件夹名，ID3 仅用于提取作者与封面。依据在于该应用面向以文件夹组织音频的使用者，文件夹名即为书籍的命名依据，其权威性高于内嵌标签。

该变更带来一项副作用：升级后需重新扫描一次，历史书名才会被纠正。`writeBook()` 在重扫时无条件以文件夹名覆盖 `title`，即为此目的。

### 重复起播问题的成因与处理

现象为单次点击触发两次起播。排查结果为三个独立缺陷叠加：

1. **导航未去重**。`nav.navigate("player/$id")` 缺少保护，双击书卡会压入两个 `player/{bookId}` 目的地，每个目的地各创建一个 ViewModel 并各自调用一次 `playBook`。第二次 `playBook` 重新执行 `setMediaItems`，表现为从头重新播放。

2. **`playPause()` 判定依据错误**。原实现为 `if (player.isPlaying) pause() else play()`。`isPlaying` 表示当前是否正在输出音频，缓冲期间其值为 `false`，因此在缓冲阶段点击暂停会进入 `else` 分支并再次调用 `play()`，暂停不生效。正确的判定依据为 `playWhenReady`，该属性表示播放意图。

3. **界面图标依据错误状态**。图标同样读取 `isPlaying`，缓冲期间显示为「播放」，使用者据此重复点击，触发第 2 项缺陷。

处理方式除修正上述三处外，另采取两项措施以防止复发：

- 将播放与暂停的全部分支（含 `STATE_ENDED`、`STATE_IDLE` 两个边界）收敛为 `PlayPauseAction` 单例，应用内按钮与桌面小组件共用同一实现，避免两处逻辑各自演化
- 为 `playBook` 增加同一书籍 800 毫秒的请求级幂等约束。该约束为启发式处理，不构成严格正确性保证：极端情况下，800 毫秒内针对同一本书的重复播放请求会被丢弃一次

早期实现曾为 `playPause` 增加 300 毫秒防抖，实际使用中「暂停后立即恢复播放」的操作会被吞掉，故已移除。重复起播的根因位于导航层与 `playBook`，与点击频率无关。

### 文件夹即书与多碟结构的冲突

`discover()` 的初期逻辑为：目录中包含音频即视为一本书并立即返回，不再下钻。该逻辑无法发现多碟结构（如 `卷一/disc1/`）中的 `disc1`。

改为继续递归后，父目录与子目录各生成一本书，书架出现名为 `disc1` 的冗余条目。

最终规则为：目录包含音频时，将子目录中的音频递归并入本书，随后停止下钻。`卷一/part01.mp3` 与 `卷一/disc1/part02.mp3` 因此合并为一本「卷一」，共包含两个文件。

该规则存在一项例外：导入根目录通常仅作为书架使用，即使其中包含若干散落的音频文件，亦不应将整个书架合并为一本书。因此引入 `isRoot` 参数，仅在根目录不含任何子目录时，才将根目录本身视为一本书。

### 大容量书库的导入性能

三千个文件导入耗时的成因并非「一次性读入音频数据」，而在于 SAF 查询次数。

`DocumentFile.name`、`.isFile`、`.length` 每个属性均可能触发一次 ContentProvider 查询，排序比较器又会反复访问 `.name`，三千个文件可产生八万至九万次 Binder 调用。

现实现改为通过 `DocumentsContract` 直接查询 cursor，每个目录仅查询一次，结果缓存在 `DocEntry` 中。并发粒度由「按书」调整为「按文件」，并以全局 `Semaphore(10)` 限制并发数，使单本书包含三千个文件时不会退化为单线程。

数据库写入由单个大事务改为每 50 本书一个事务，批次之间调用 `ensureActive()`，使取消操作能够实际生效。

当前指标：三千个文件约 20 秒完成导入，峰值内存约 152 MB。

### 依赖容器采用手写实现

未引入 Hilt。项目规模有限，依赖关系共六项（database、settings、library、stats、player、application），手写 `AppContainer` 的可读性优于注解处理。依赖来源可通过一次定义跳转确定，无需推断注解处理器的生成结果。

## 技术选型

| 组件 | 版本 | 选型依据 |
|---|---|---|
| Kotlin | 2.1.21 | 协程适用于 SAF 与媒体 IO 场景，`suspend` 函数将后台操作的边界纳入类型系统 |
| Jetpack Compose（BOM 2025.06.01）+ Material 3 | — | 界面以列表与状态联动为主（播放进度每 400 毫秒更新一次），声明式模型可减少手动调用 `notifyItemChanged` |
| Media3（ExoPlayer + MediaLibraryService） | 1.7.1 | 后台播放、通知栏、锁屏、蓝牙与 Android Auto 由官方组件提供完整实现 |
| Room（KSP） | 2.7.2 | 书库需按状态过滤、按最后播放时间排序并支持响应式更新，直接使用 SQLite 会产生大量样板代码 |
| DataStore Preferences | 1.1.7 | 存储主题、倍速、均衡器等偏好，具备类型安全与 Flow 支持 |
| Coil | 3.2.0 | 加载封面，含视频文件缩略图 |
| Navigation Compose | 2.9.0 | 页面数量为三，满足导航需求 |
| kotlinx-coroutines | 1.10.2 | 并发控制与 Flow 数据流 |
| Android Gradle Plugin / Gradle | 8.10.1 / 8.13 | 构建工具链，Java 与 Kotlin 编译目标均为 17 |

未采用的组件及原因：

- **未采用 Hilt/Dagger**：依赖规模有限，手写容器的可读性更高
- **未采用 Retrofit/OkHttp**：应用不进行网络访问
- **未采用 Firebase**：无相关需求
- **未引入基线 Profile**：优先保证功能正确性，性能优化列为后续事项

## 项目结构

```
app/src/main/java/com/shengyue/audiobook/
├── AudiobookApp.kt              # Application + 手写依赖容器
├── data/
│   ├── db/                      # Room：实体、DAO、数据库
│   ├── prefs/                   # DataStore 偏好
│   └── repository/
│       ├── LibraryRepository.kt # SAF 扫描、导入、书籍写入
│       └── StatsRepository.kt   # 听书时长
├── playback/
│   ├── PlayPauseAction.kt       # 播放/暂停的唯一裁决点
│   ├── PlayerController.kt      # UI 侧的 MediaController 封装
│   ├── PlaybackService.kt       # ExoPlayer + MediaSessionService
│   └── EqualizerManager.kt
├── ui/
│   ├── MainActivity.kt          # 单 Activity + NavHost
│   ├── library/                 # 书库、导入
│   ├── player/                  # 播放页
│   ├── settings/
│   └── theme/
├── util/                        # CUE/SRT 解析、自然排序、时间格式化
└── widget/
```

分层关系：`ui` 仅依赖 ViewModel 与 `AppContainer`，`data` 不依赖 UI 层，`playback` 由两者共用。未引入以「架构」为目的的额外抽象层。

## 构建与运行

**环境要求**：JDK 17、Android SDK 36、Gradle 8.13。

```bash
git clone <this-repo>
cd AudiobookPlayer
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Windows 环境下使用 `gradlew.bat`：

```powershell
.\gradlew.bat :app:assembleDebug
```

**单元测试**：

```bash
./gradlew :app:testDebugUnitTest
```

**静态检查**：

```bash
./gradlew :app:lintDebug
```

当前 Lint 结果为 0 error、13 warning。

**release 构建**：

```bash
./gradlew :app:assembleRelease
```

release 构建默认启用 R8 代码压缩与资源压缩。签名材料通过项目根目录的 `keystore.properties` 配置，字段格式参见 [docs/03-构建与调试.md](docs/03-构建与调试.md)。未提供签名材料时，产物为 `app-release-unsigned.apk`。

**产物与体积**：

| 构建类型 | 产物 | 体积 |
|---|---|---|
| debug | `app-debug.apk` | 约 22.9 MB |
| release | `app-release-unsigned.apk` | 约 2.58 MB |

debug 与 release 产物均已在 Android 15（API 36）模拟器上验证可正常启动与运行；release 产物经 R8 混淆后启动正常。

**使用流程**：

1. 启动应用，选择「导入」
2. 选择一个根文件夹（如 `Audiobooks/`）
3. 等待扫描完成，三千个文件约需 20 秒，过程中可随时取消
4. 返回书库，选择一本书开始播放

## 测试

单元测试共 6 个测试类、50 个用例，当前全部通过。

| 测试类 | 用例数 | 覆盖内容 |
|---|---|---|
| `AudioFormatsTest` | 7 | 音频扩展名识别、大小写处理与无扩展名文件 |
| `AutoRewindTest` | 8 | 自动回听分档、档位边界与单调性 |
| `CueParserTest` | 13 | CUE 索引解析、帧到毫秒换算与文件名匹配 |
| `NaturalSortTest` | 7 | 自然排序、前导零处理与比较器契约 |
| `SrtParserTest` | 9 | SRT 时间轴解析、字幕选取与文本清洗 |
| `TimeFormatTest` | 6 | 时长格式化、边界收敛与剩余时间 |

测试对象均为纯函数，执行不依赖 Android 运行时。

## 实现要点

### `PlayPauseAction`

```kotlin
fun toggle(player: Player): Boolean = when {
    player.playbackState == Player.STATE_ENDED -> {
        player.seekTo(player.currentMediaItemIndex, 0L)
        player.play()
        true
    }
    player.playbackState == Player.STATE_IDLE -> {
        player.prepare()
        player.play()
        true
    }
    player.playWhenReady -> { player.pause(); true }
    else -> { player.play(); true }
}
```

该实现覆盖三种边界：播放结束（`STATE_ENDED` 时 `playWhenReady` 仍为 `true`，直接调用 `pause()` 会使播放键失效）、`stop()` 之后（`STATE_IDLE` 需先调用 `prepare()`）、以及正常的播放意图翻转。此前两版分别以 `isPlaying` 与 `playWhenReady` 作为判定依据，均在边界场景下失效。

收敛为单例的另一作用为：桌面小组件的 `onStartCommand` 与应用内按钮共用同一实现，避免出现应用内可暂停而小组件无法暂停的行为差异。

### `LibraryRepository.discover()`

```kotlin
val treatAsBook = audio.isNotEmpty() && (!isRoot || subDirs.isEmpty())
if (treatAsBook) {
    val allFiles = ArrayList(accepted)
    collectNestedAudio(treeUri, children, allFiles, allChildren)
    out += BookSeed(folderName = folderDisplayName ?: fallback, files = allFiles.sortedWith(...))
    return
}
subDirs.forEach { discover(treeUri, childId, rootUri, out, child.name) }
```

各分支对应实际的目录结构约束：`isRoot` 处理导入根目录不应合并为单本书的情形，`collectNestedAudio` 处理多碟目录，`folderDisplayName` 处理云盘 `documentId` 不具备可读名称的问题。

### 导入的四个阶段

```text
DISCOVERING  每个目录一个 cursor，只拿 name/size/mime/uri
READING      每文件 async + Semaphore(10)，只读容器头和封面
SAVING       每 50 本一个 Room 事务，批间 ensureActive()
DONE         只清理「成功读取的根目录」下的残留书
```

最后一条为安全设计：若某个根目录读取失败（例如存储卡被移除），其下的书籍不得被判定为已删除而清除。

### 已修复的典型缺陷

**`MediaMetadataRetriever.extractMetadata(KEY_DURATION)` 阻塞**

部分文件上该调用会阻塞数十秒。现改为通过 `MediaExtractor` 读取 `KEY_DURATION`，仅解析容器头，不再解码音频数据。

**取消导入不生效**

`runCatching` 会一并捕获 `CancellationException`，导致取消操作被当作普通异常处理，`ensureActive()` 无法生效。现所有 `catch` 分支均显式重新抛出 `CancellationException`。

**Compose 中 `LazyColumn` 的 `items` 需显式导入**

`androidx.compose.foundation.lazy.items` 为扩展函数，缺少导入时部分集成开发环境不报错，编译阶段才失败，且错误信息可读性较差。

**`database.withTransaction` 与阻塞式 DAO 在协程中不兼容**

挂起式 DAO 配合 `withTransaction` 在导入时产生死锁。现改为 `runInTransaction` 配合阻塞式 DAO，并置于 `Dispatchers.IO`。

**Windows 环境下 `lintVitalAnalyzeRelease` 占用文件**

`assembleRelease` 可能因 lint 持有文件句柄而失败。构建配置中已将 release 前的静态检查交由 `:app:lintDebug` 单独执行。

**`SrtParser` 的 ASS 正则导致类初始化失败**

正则 `\{[^}]*}` 的收尾花括号未转义。JDK 的 `java.util.regex` 允许该写法，Android 的 ICU 正则引擎拒绝裸 `}`，在类初始化阶段抛出 `PatternSyntaxException`，表现为打开播放页时崩溃。已修正为 `\{[^}]*\}`。

**深色主题下播放页文字不可见**

播放页根节点为 `Box` 而非 `Surface`，缺少 `LocalContentColor` 推导，未显式指定颜色的 `Text` 回退为默认黑色，在深色背景上不可读。已通过 `CompositionLocalProvider` 提供 `onBackground`。

## 已知限制

- **不支持从其他播放器迁移书库数据**。各应用的存储格式存在差异，迁移实现的成本高于重新导入一次。
- **同名文件夹显示为同名书籍**。数据库以 `uri` 唯一索引区分，数据本身正确，但列表中的同名条目存在歧义，后续计划以路径副标题区分。
- **主线程 50 毫秒指标在软件渲染模拟器上未达标**。导入区间最大阻塞为 143 毫秒，来源于帧渲染与列表首次合成，应用逻辑已无主线程 IO 操作；真机指标待测。
- **未引入基线 Profile**。首次启动与首次导入存在可感知的 JIT 开销。
- **未实现 Cast 支持**。Media3 的 Cast 需要额外依赖与 receiver 应用。

## 后续计划

- [ ] 同名文件夹以路径副标题区分
- [ ] 引入基线 Profile 并优化启动耗时
- [ ] 书库接入 Paging 3，降低三千本书籍时的首帧耗时
- [ ] 支持手动编辑书名（当前书名仅由文件夹名决定）
- [ ] 增加文件夹视图，支持按目录浏览
- [ ] 摇动重置播放进度

## 许可证

MIT，见 [LICENSE](LICENSE)。
