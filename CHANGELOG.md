# 变更日志

## 1.0.0

第一个我敢自己天天用的版本。

### 功能

- 书架式书库：文件夹即书，支持多碟合并、搜索、四态分类
- 播放：断点续听、倍速、快退快进、自动回听、跳静音、睡眠定时（含淡出）、5 段均衡器 + 音量增强
- 阅读辅助：CUE 章节、书签、人物表、SRT 字幕
- 系统集成：通知栏、锁屏、蓝牙耳机、Android Auto 媒体浏览、桌面小组件
- 主题：深浅色跟随系统，Android 12+ 取色

### 性能

- 3000 文件导入 20.6 秒，峰值内存 152MB
- 发现阶段用 `DocumentsContract` 单次 cursor，替代 `DocumentFile` 属性访问
- 文件级并发（`Semaphore(10)`），大单本不会退化成串行
- 分批事务（50 本/批），批间可取消

### 修复

- **重复起播**：导航去重 + `playBook` 800ms 幂等 + 自动起播一次性门闩
- **缓冲期无法暂停**：`playPause` 改用 `playWhenReady` 判定意图，而非 `isPlaying`
- **播完后播放键哑火**：单独处理 `STATE_ENDED`，从当前集开头重播
- **音频焦点被抢占时图标不一致**：`playing` 排除 `playbackSuppressionReason != NONE`
- **桌面小组件与 App 内行为分叉**：抽出 `PlayPauseAction` 供两条路径共用
- **书名错误**：`title` 改为文件夹名，不再用首个文件的 ID3 `TITLE`
- **云盘书名是哈希**：递归传递 `COLUMN_DISPLAY_NAME`，不再截取 `documentId`
- **多碟结构生成两本书**：本级含音频时递归并入子目录
- **字幕失效**：用 `DocumentsContract` 列子项，不再拿 document URI 当 tree URI
- **听书统计倍速不准**：`currentSpeed` 现在会随 `onPlaybackParametersChanged` 更新

### 已知问题

- 主线程 50ms 指标在软件渲染模拟器上未达标（最大 143ms，来自列表首帧合成）
- 同名文件夹显示同名书（DB 层面靠 `uri` 区分，UI 未做消歧）
- 没有基线 Profile，首次启动有 JIT 开销
- 不支持导入其他 App 的数据

---

## 关于版本号

我暂时不打算严格按语义化版本。这个 App 只服务我自己，版本号表示「我又改了一轮」，不是给下游消费者的兼容性承诺。

如果将来真有别人用，再改规则。