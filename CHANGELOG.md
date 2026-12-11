# 变更日志

各版本的功能变更与缺陷修复记录如下。格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，条目按「修复 / 变更 / 测试 / 构建」分类。

## 1.0.2

对应 versionCode 3。本版本集中处理运行时崩溃、深色主题可读性与数据层误删问题，并将单元测试规模由 9 个扩充至 50 个。

### 修复

- **打开播放页时崩溃**。`SrtParser` 的 ASS 标签正则 `\{[^}]*}` 收尾花括号未转义。JDK 的 `java.util.regex` 允许该写法，Android 的 ICU 正则引擎拒绝裸 `}`，在类初始化阶段抛出 `PatternSyntaxException`，`object` 初始化失败导致整个类不可用，引用该类的播放页随之崩溃。已修正为 `\{[^}]*\}`。
- **深色主题下播放页文字不可见**。播放页根节点为 `Box` 而非 `Surface`，缺少 `LocalContentColor` 推导，未显式指定颜色的 `Text` 回退为默认黑色，在深色背景上不可读。已通过 `CompositionLocalProvider` 提供 `onBackground`。
- **数据层误删未遍历到的书籍**。子目录读取失败时部分结果仍被保留，而根目录被计入可读集合，差集清理因此将未遍历到的书籍判定为已删除。已改为仅在完整读取的根目录参与残留清理。
- **书库排序抛出异常**。`NaturalSort` 违反比较器契约，`sortedWith` 抛出 `IllegalArgumentException: Comparison method violates its general contract`。已将 Unicode 数字统一归一为 ASCII 数字，并对数字段先去除前导零再比较。
- **会话结果码取值错误**。`SessionResult.RESULT_ERROR_NOT_SUPPORTED` 使用有误，该常量应取自 `SessionError.ERROR_NOT_SUPPORTED`。原写法可编译但取值不正确，外部控制器会收到未定义的结果码。
- **API 级别不匹配**。`windowLightNavigationBar` 与 `windowLayoutInDisplayCutoutMode` 为 API 27 引入的属性，而 minSdk 为 26。已通过 `tools:targetApi="o_mr1"` 标注。
- **底部播放条下方露出页面底色**。`navigationBarsPadding()` 施加于 `Surface`，导致整个面板被向上推移，而 Scaffold 的 bottomBar 槽位本身已避开导航条，两处叠加在底部留下一条横带。已改为背景铺至屏幕底边，`navigationBarsPadding()` 仅施加于内容区域。

### 变更

- 单元测试规模由 9 个用例扩充至 50 个用例，覆盖音频格式识别、自动回听分档、CUE 解析、自然排序、SRT 解析与时间格式化
- 播放与暂停的判定逻辑收敛至 `PlayPauseAction` 单例，应用内按钮与桌面小组件共用同一实现
- 书库清理逻辑改为按根目录范围执行，读取不完整的根目录不参与清理
- 主题资源补充 API 级别标注，消除版本兼容性告警

### 测试

- 新增 `AudioFormatsTest`（7 个用例）、`AutoRewindTest`（8 个用例）、`CueParserTest`（13 个用例）、`NaturalSortTest`（7 个用例）、`SrtParserTest`（9 个用例）、`TimeFormatTest`（6 个用例），合计 6 个测试类、50 个用例，当前全部通过
- 单元测试覆盖比较器契约、字幕时间轴边界与自动回听档位边界

### 构建

- 编译警告由 11 条降至 0 条
- Lint error 由 43 个降至 0 个，当前保留 13 个 warning
- release 构建启用 R8 代码压缩与资源压缩，产物约 2.58 MB
- debug 与 release 产物均在 Android 15（API 36）模拟器上验证可正常启动与运行，release 产物经混淆后启动正常

## 1.0.1

本版本处理播放控制与书库识别的多处缺陷。

### 修复

- **单次点击触发两次起播**。导航层未去重（双击书卡压入两个播放页，两个 ViewModel 各自起播一次）、`playBook` 缺少幂等约束、缓冲期间图标状态错误诱导重复点击，三处缺陷叠加。已同时修正。
- **缓冲期间点击暂停无响应**。`playPause` 以 `isPlaying` 作为判定依据，该属性在缓冲期间为 `false`，点击暂停反而再次调用 `play()`。已改用 `playWhenReady`。
- **播放结束后播放键失效**。`STATE_ENDED` 状态下 `playWhenReady` 仍为 `true`，直接调用 `pause()` 不产生效果。已改为从当前集开头重新播放。
- **音频焦点被抢占时图标状态不一致**。来电或导航播报期间，应用内显示为暂停状态而通知栏显示为播放状态。已通过 `isPlayIntentActive` 统一判定。
- **桌面小组件与应用内行为不一致**。已抽出 `PlayPauseAction` 供两条调用路径共用。
- **书名显示为首个文件名**。`title` 已改为取文件夹名，ID3 `TITLE` 仅用于提取作者与封面。
- **云盘导入后书名为哈希值**。文件夹名改为通过 `COLUMN_DISPLAY_NAME` 反查获取。
- **多碟结构被识别为两本书**。本级包含音频时递归并入子目录内容。
- **字幕无法被匹配**。已修正将 document URI 当作 tree URI 使用的问题。
- **听书统计的倍速计算不准确**。`currentSpeed` 现已随播放状态更新。

### 变更

- 默认封面与启动图标统一为书本图形
- 项目文档全部重写

## 1.0.0

首个具备日常使用条件的版本。

### 新增

- 书架式书库：文件夹即书，支持搜索与四态分类
- 播放：断点续听、倍速、快退与快进、自动回听、跳过静音、睡眠定时（含淡出）、五段均衡器与音量增强
- 阅读辅助：CUE 章节、书签、人物表、SRT 字幕
- 系统集成：通知栏、锁屏、蓝牙耳机、Android Auto 媒体浏览、桌面小组件
- 主题：深浅色跟随系统，Android 12 及以上支持动态取色

### 变更

- 三千个文件导入耗时 20.6 秒，峰值内存 152 MB
- 发现阶段采用 `DocumentsContract` 单次 cursor 查询
- 文件级并发，并发上限由 `Semaphore(10)` 控制
- 分批事务写入，每批 50 本，批间可取消

### 已知问题

- 主线程 50 毫秒指标在软件渲染模拟器上未达标，最大阻塞 143 毫秒，来源于列表首帧合成
- 同名文件夹显示为同名书籍
- 未引入基线 Profile

## 版本号约定

版本号不完全遵循语义化版本规范。版本号递增表示功能或修复的批次更新，不构成对下游使用者的兼容性承诺。若后续出现外部使用者，将另行制定版本号规则。
