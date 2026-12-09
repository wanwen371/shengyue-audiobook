# 声阅 · 一个自己写的 Android 有声书播放器

> 这是我业余时间从零写的一个有声书播放器。起因很简单：我想在通勤路上听自己攒的一堆 mp3/m4a，试过的几个 App 要么要登录账号，要么把「文件夹即一本书」这种最常见的整理方式搞得特别别扭。索性自己写一个，只做三件事——**把我硬盘里的文件夹变成书架、记得我听到哪、别在我开车时给我弹广告**。

---

## 目录

- [为什么会有这个项目](#为什么会有这个项目)
- [它长什么样](#它长什么样)
- [功能](#功能)
- [一些我在写的过程中反复纠结的决定](#一些我在写的过程中反复纠结的决定)
- [技术选型，以及为什么是这些](#技术选型以及为什么是这些)
- [项目结构](#项目结构)
- [跑起来](#跑起来)
- [代码里我认为写得最用力的几处](#代码里我认为写得最用力的几处)
- [踩过的坑](#踩过的坑)
- [已知限制](#已知限制)
- [接下来想做的](#接下来想做的)
- [许可证](#许可证)

---

## 为什么会有这个项目

我的有声书是按「一本书一个文件夹」整理的：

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

这套结构对人来说一目了然，但很多播放器要么要求你必须导入成一个「专辑」，要么把每集当成独立的一首歌塞进播放列表，听完一集不知道该接哪一集。我想要的是：**打开 App 就是书架，一本书是一个整体，点开就从我上次停下的地方接着播**。

另外几个硬性要求：

- **不要账号**。书在我的手机上，不需要上传到任何服务器。
- **不要联网**。我特意没有申请 `INTERNET` 权限——这个 App 从物理上就没法把我的书传出去。
- **要能处理大书库**。我有一个文件夹塞了三千多个音频文件，之前的 App 在这里卡死过。

所以这个项目本质上只服务于一个人的需求，但也正因为如此，每个决定都可以只考虑「这样用起来对不对」，不用考虑增长、留存、商业化。

## 它长什么样

书库是一列书脊，左边那道竖线是状态：黄铜色还没开始、松绿在读、灰绿已读完。

<img src="docs/screenshot-library-new.png" width="320" alt="书库">

播放页把封面放大，下面是进度、快退/快进、倍速、定时、书签、章节、均衡器、人物、字幕——这些都是我自己听书时会用到的东西。

<img src="docs/screenshot-player-new.png" width="320" alt="播放器">

导入是一个可以随时取消的进度面板。三千个文件大概二十秒，中途想停就停。

<img src="docs/screenshot-import.png" width="320" alt="导入">

## 功能

**书库**

- 「文件夹即书」：选中一个根文件夹，里面每个含音频的子文件夹是一本书
- 多碟结构（`卷一/disc1/`）会合并成同一本书，不会变成两本
- 书名为**文件夹名**，不是里面第一个文件的 ID3 标题（这条后面细说）
- 搜索覆盖书名、作者、文件夹名
- 全部 / 未开始 / 在听 / 已听完四个分类
- 长按或右侧菜单可以改状态、删除

**播放**

- Media3 ExoPlayer，后台播放 + 通知栏 + 锁屏 + 蓝牙耳机 + Android Auto 媒体浏览
- 断点续听，退出再进来接着播
- 倍速 0.5×–3.0×
- 快退 15 秒 / 快进 30 秒
- 自动回听：暂停久了再播放，自动往回退几秒（分档可调）
- 跳过静音段
- 睡眠定时，最后 30 秒淡出，也可以设成「本章结束」
- 5 段均衡器 + 音量增强

**阅读辅助**

- 章节：优先读 `.cue`，没有就按文件切
- 书签：随时记录位置，带备注
- 人物表：自己维护的角色清单
- 字幕：自动找同名 `.srt`，跟着播放进度显示

**其它**

- 深浅色主题，可以跟随系统，Android 12+ 支持取色
- 桌面小组件
- 听书统计

## 一些我在写的过程中反复纠结的决定

这部分大概是这个 README 里最有信息量的地方，因为每个决定背后都有一堆被推翻的方案。

### 书名到底该用文件夹名还是 ID3 标题？

我一开始写的是「优先用第一个文件的 ID3 `TITLE`，没有再用文件夹名」。听起来很合理——毕竟标签是作者写的元数据。

实际用了一周就受不了了。因为我那些有声书的每集 ID3 标题都是「第01集」「第02集」这种东西，结果书架上整整齐齐排着三十本叫「第01集」的书。更糟的是云盘 provider 的 `documentId` 是一串不透明哈希，`folderName` 取出来是 `1AbC...` 这样的乱码。

后来我改成：**书名一律等于文件夹名，ID3 只用来取作者和封面**。理由很朴素——我是一个「按文件夹整理」的人，文件夹名就是我给这本书起的名字，它比任何内嵌标签都更权威。

这个改动还带来一个副作用：升级后必须重扫一次，旧书名才会被纠正。我在 `writeBook()` 里让重扫无条件用文件夹名覆盖 `title`，就是为了这个。

### 「一次点击播两次」

这个 bug 我自己用的时候一直以为是「手滑」，直到有一次我盯着日志看，才发现一次点击真的触发了两次起播。查下来是三个问题叠在一起：

1. **导航没有去重**。`nav.navigate("player/$id")` 没有任何保护，双击书卡就压了两个 `player/{bookId}` 目的地，每个目的地各建一个 ViewModel，各调一次 `playBook`。第二次 `playBook` 会重新 `setMediaItems`，听感就是「从头又来一遍」。

2. **`playPause()` 用错了状态**。我原来写的是 `if (player.isPlaying) pause() else play()`。看起来天经地义，但 `isPlaying` 是「此刻真的在出声」，而缓冲期它是 `false`。于是用户在缓冲的时候点「暂停」，代码走 `else` 分支又发了一次 `play()` —— 暂停不掉。正确的判断依据是 `playWhenReady`，它表示的是「意图」。

3. **UI 图标跟着错的状态走**。图标同样读 `isPlaying`，缓冲期显示「播放」，用户以为没点上，再点一次，正好撞上第 2 条。

修的时候我没有只改这三处，而是做了两件事让它不会再回来：

- 把播放/暂停的所有分支（包括 `STATE_ENDED`、`STATE_IDLE` 两个边界）抽成一个 `PlayPauseAction` 单例，App 内按钮和桌面小组件共用同一份逻辑。之前这两条路径各写一份，改一处忘一处，问题就复发。
- 给 `playBook` 加了同书 800ms 的请求级幂等。这是启发式，不是严格正确——极端情况下用户 800ms 内真想重播会被吞掉一次。我认为这个取舍可接受，但值得写在这里让你知道。

有意思的是，我一开始还给 `playPause` 加了 300ms 防抖，后来自己用的时候发现「暂停→马上又播放」这种操作被吃掉了，体验更差，就删掉了。**重复起播的根因在导航和 `playBook`，不在点击频率**，这个认知我绕了一圈才想明白。

### 「文件夹即书」和多碟结构打架

`discover()` 一开始的逻辑是：目录里有音频就当作一本书，然后 `return` 不再往下走。这样多碟结构（`卷一/disc1/`）的 disc1 就永远发现不了。

后来我改成不 `return`，继续递归。结果父目录和子目录各生成了一本书——书架上凭空多出一本叫 `disc1` 的书。

最终方案是：**目录含音频时，把子目录里的音频递归并进来，然后停止下钻**。这样 `卷一/part01.mp3` + `卷一/disc1/part02.mp3` 合成一本「卷一」，包含两个文件。

但这里有个例外要处理：用户选的导入根目录通常只是「书架」，即使里面混了几个散落的音频，也不该把整个书架并成一本书。所以我加了 `isRoot` 参数——**只有根目录里一个子目录都没有时，才把根目录本身当成一本书**。

### 导入三千个文件为什么之前会卡死

不是「一次性把音频读进内存」那么简单。真正的原因是 SAF 的查询风暴：

`DocumentFile.name`、`.isFile`、`.length` 每个属性都可能触发一次 ContentProvider 查询。我的排序比较器又反复访问 `.name`，三千个文件轻松产生八九万次 Binder 调用。

我换成 `DocumentsContract` 直接查 cursor，**每个目录只查一次**，把结果缓存在 `DocEntry` 里。同时把并发粒度从「按书」改成「按文件」，全局 `Semaphore(10)`，这样单本书有三千个文件时也不会退化成单线程。

数据库写入也从「一个大事务」改成「每 50 本书一个事务」，每批之间检查 `ensureActive()`，取消才真的能生效。

现在三千个文件大约 20 秒，峰值内存 150MB 左右。

### 为什么要自己撸一个 AppContainer

没有用 Hilt。项目规模不大，依赖关系也就六个（database、settings、library、stats、player、application），手写一个 `AppContainer` 反而更好读——想知道某个东西从哪来，跳一次定义就到了，不用去猜注解处理器生成了什么。

## 技术选型，以及为什么是这些

| 选了什么 | 为什么 |
|---|---|
| **Kotlin 2.1** | 协程是处理 SAF 和媒体 IO 的正确工具，`suspend` 函数让「哪些操作在后台」变成类型系统的一部分，不靠自觉 |
| **Jetpack Compose + Material 3** | 这个 App 的界面几乎全是列表和状态联动（播放进度每 400ms 变一次），Compose 的声明式模型省掉了大量手动 `notifyItemChanged` |
| **Media3 (ExoPlayer + MediaSession)** | 后台播放、通知栏、锁屏、蓝牙、Android Auto 这一整套官方已经写好了。自己用 `AudioTrack` 撸一遍不值得 |
| **Room** | 书库需要按状态过滤、按最后播放时间排序，还要响应式更新。SQLite 裸写会写很多样板代码 |
| **DataStore** | 存主题、倍速、均衡器这些偏好。比 SharedPreferences 多了类型安全和 Flow |
| **Coil 3** | 加载封面，包括视频文件的缩略图 |
| **Navigation Compose** | 三个页面，够用 |

刻意**没有**用的东西：

- **没有 Hilt/Dagger**：见上，手写容器更清楚
- **没有 Retrofit/OkHttp**：不联网
- **没有 Firebase**：不需要
- **没有基线 Profile**：单人项目，先把功能做对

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

分层很朴素：`ui` 只依赖 ViewModel 和 `AppContainer`，`data` 不认识 UI，`playback` 被两边共用。没有为了「架构」而加的抽象层。

## 跑起来

**环境**：JDK 17、Android SDK 36、Gradle 8.13。

```bash
git clone <this-repo>
cd AudiobookPlayer
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Windows 下用 `gradle.bat`。

**测试**：

```bash
./gradlew :app:testDebugUnitTest
```

九个用例，覆盖 CUE 解析、SRT 解析、自然排序、时间格式化、自动回听分档。都是纯函数，跑得很快。

**打 release**：

```bash
./gradlew :app:assembleRelease
```

需要自己在 `keystore.properties` 里配置签名，格式见 `docs/04`。

**怎么用**：

1. 打开 App，点「导入」
2. 选一个根文件夹（比如 `Audiobooks/`）
3. 等扫描完成——三千文件约 20 秒，可以随时取消
4. 回到书库，点一本书就开始播

## 代码里我认为写得最用力的几处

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

四十行，但我改了四版。前两版分别用 `isPlaying` 和 `playWhenReady` 判断，都被边界情况打回来——播放结束后 `playWhenReady` 仍然是 `true`，直接 `pause()` 会让「播放」键变成哑火；`stop()` 之后不 `prepare()` 直接 `play()` 也没用。

抽成单例的另一个好处是：桌面小组件的 `onStartCommand` 和 App 内按钮现在共用它，不会再出现「App 里能暂停、小组件里暂停不掉」这种分叉。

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

这里每一行都是被真实目录结构逼出来的：`isRoot` 处理「导入根目录不该并成一本书」、`collectNestedAudio` 处理多碟、`folderDisplayName` 处理云盘的 `documentId` 不是人类可读名称的问题。

### 导入的四阶段

```text
DISCOVERING  每个目录一个 cursor，只拿 name/size/mime/uri
READING      每文件 async + Semaphore(10)，只读容器头和封面
SAVING       每 50 本一个 Room 事务，批间 ensureActive()
DONE         只清理「成功读取的根目录」下的残留书
```

最后一条是个安全设计：如果某个根目录读取失败（比如 SD 卡拔了），**绝不能**把它的书当成「已删除」清掉。

## 踩过的坑

**`MediaMetadataRetriever.extractMetadata(KEY_DURATION)` 会挂死**

某些文件上这个调用会卡几十秒。换成 `MediaExtractor` 读 `KEY_DURATION`，只解析容器头，不再解码。

**取消导入不生效**

`runCatching` 把 `CancellationException` 一起吞了。取消被当成「普通异常」处理，`ensureActive()` 永远等不到。现在所有 `catch` 都显式重抛 `CancellationException`。

**Compose 里 `LazyColumn` 的 `items` 必须显式导入**

`androidx.compose.foundation.lazy.items` 是个扩展函数，不导入的话 IDE 有时不报错，编译才炸，而且报错信息很难懂。

**`database.withTransaction` 在协程里和阻塞 DAO 不兼容**

我一开始用挂起 DAO + `withTransaction`，结果导入时死锁。改成 `runInTransaction` + 阻塞 DAO 放 `Dispatchers.IO`，问题消失。

**Windows 上 `lintVitalAnalyzeRelease` 会锁文件**

`assembleRelease` 有时会因为 lint 持有文件句柄失败。加 `-x lintVitalAnalyzeRelease` 绕过，release 本身不受影响。

## 已知限制

- **不支持从其它播放器迁移书库数据**。各家存储格式不同，我认为迁移器的成本高于重新导入一次。
- **同名文件夹会显示同名书**。数据库里靠 `uri` 唯一索引区分，数据是对的，但列表里两条同名看着有点糊。后面想加路径副标题。
- **主线程 50ms 指标在软件渲染模拟器上没达标**。导入区间最大阻塞 143ms，全部来自帧渲染和首次列表合成，应用逻辑已经没有主线程 IO。真机需要再测。
- **没有基线 Profile**。首次启动和首次导入会有可感知的 JIT 开销。
- **没有做 Cast**。Media3 的 Cast 需要额外依赖和 receiver app，暂时没用。

## 接下来想做的

- [ ] 同名文件夹用路径副标题区分
- [ ] 基线 Profile + 启动优化
- [ ] 书库接 Paging 3，三千本时首帧更快
- [ ] 手动编辑书名（现在只能靠文件夹名）
- [ ] 文件夹视图（除了按书，也能按目录浏览）
- [ ] 摇一摇重置进度

## 许可证

MIT，见 [LICENSE](LICENSE)。