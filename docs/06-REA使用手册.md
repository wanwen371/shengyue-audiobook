# 06 · REA 使用手册（新手照做版）

> 本手册对应本次实际使用的 REA 7.0.0 MCP 工具。所有参数都按“可直接复制”的形式给出。
> 如果你使用 DSH/Claude Code/Codex 等宿主，先确认工具列表里能看到 `open_binary`、`inspect_artifact`、`inspect_android_package` 等工具；看不到时先看第 7 节“故障排查”。

## 1. REA 是什么、能做什么

REA（Reverse Engineering Anything）是一个“逆向分析工具箱”：

- **原生二进制**：ELF/PE/Mach-O 反编译、函数、字符串、交叉引用、调用图。
- **Android**：APK/AAB/APKS 的清单、权限、组件、类/方法反编译、静态引用。
- **JavaScript/Electron**：ASAR/打包 JS 的静态应用图、模块、路由、IPC。
- **归档/固件**：ZIP/APK/IPA/DMG/PyInstaller/Bun/Deno 等容器 inventory。
- **证据系统**：每个结论都有 Evidence ID，可导出 JSON 复现。

REA 不会自动“运行”目标（除非你显式使用 Frida/GDB/ADB 等运行时工具）。本次分析是**静态分析**，不启动原 App。

## 2. 安装与连接（已装好可跳过）

### 2.1 安装 Node.js 与 REA

```powershell
# 1) 确认 Node.js（建议 20 LTS 或更高）
node --version

# 2) 全局安装 REA
npm install -g rea-agents@7.0.0

# 3) 查看版本
rea --version
```

### 2.2 注册到 MCP 宿主

```powershell
# 自动检测并写入常见客户端配置（Claude Code / Cursor / Codex 等）
rea setup

# 体检：检查引擎、JADX、Java、Ghidra 等
rea doctor --json
```

### 2.3 Android 分析的前置条件

REA 本身不安装 JADX/Java。Android 工具要求：

- **Java 17+**（本次使用 Temurin 17.0.21.1）
- **headless JADX MCP JAR 0.8.0**（由 REA 调用；设置 `REA_JADX_MCP_JAR` 绝对路径）
- Windows x64 需要完整 JDK（含 `jdk.compiler`）

检查命令：

```powershell
rea doctor --provider jadx --json
```

预期：`"ok": true`，并显示 JADX jar 路径与 Java 版本。若 `ok: false`，按输出里的 `remediation` 修复。

> 本次实际环境：Java 25 是系统默认，但 JADX 的 MCP 子进程使用 Java 25 可运行；Android 构建另用 Temurin 17。分析时 JADX 引擎为 `jadx-headless-mcp 0.8.0`，worker 1，heap 4074 MiB。

## 3. 分析目标 APKS 的完整步骤

### 步骤 1：确认文件与哈希

```powershell
Get-Item "C:\Users\gaozikun\Downloads\Smart AudioBook Player_12.0.0.apks" | Format-List Name,Length,FullName
Get-FileHash "C:\Users\gaozikun\Downloads\Smart AudioBook Player_12.0.0.apks" -Algorithm SHA256
```

预期：

```
Name        : Smart AudioBook Player_12.0.0.apks
Length      : 3181315
SHA256      : 0115C1979BC9188011C7B1F87BD3255057F26E9DDAEF81368A71DD8329B6A6F0
```

### 步骤 2：`open_binary` 绑定 APKS

MCP 调用（伪 JSON，按客户端实际格式填写）：

```json
{"path": "C:\\Users\\gaozikun\\Downloads\\Smart AudioBook Player_12.0.0.apks"}
```

预期返回：

```json
{"result":{"path":"...apks","sha256":"0115c197...","kind":"archive","format":"zip","architecture":null}}
```

要点：`open_binary` 只是“打开/绑定”，不会解压。`.apks` 被识别为 ZIP。

### 步骤 3：`inspect_artifact` 看容器 inventory

```json
{"detail": "summary"}
```

预期摘要：

```
coverage: complete-within-view, examined 14, total 14
observed_entry_kind_counts: file=5
inventory_evidence_ids: ["ev_edcd92ac..."]
```

关键：`.apks` 只有 5 个条目：

```
base.apk
split_config.arm64_v8a.apk
split_config.xxhdpi.apk
split_config.zh.apk
（根节点自身）
```

如果摘要里 `source_coverage.status` 不是 `complete`，不要下“只有 4 个 APK”的绝对结论。

### 步骤 4：分页看 inventory

```json
{
  "source": {"kind": "retained-evidence", "evidence_id": "ev_329caaf3255914d9fb43c4073702b4f1b5074a0a4e6c3814fdc2a8a14273784f"},
  "view": {"kind": "inventory", "collection": "occurrences", "offset": 0, "limit": 64}
}
```

预期：每个 APK 一行，含 `logical_path`、`declared_size`、`compressed_size`、`hash_status: verified`。记下 `base.apk` 的 `artifact_id`/`occurrence_id`，后续 extraction 可精确选择。

### 步骤 5：`extract_artifact` 解出 4 个 APK

`extract_artifact` 使用当前 active target（不需要再传 path）：

```json
{"output_root": "D:\\dsh\\ssh\\rea_target", "detail": "summary"}
```

预期：

```
counts: artifacts=4, created=4, bytes_written=5825151
containment_verified: true
```

检查：

```powershell
Get-ChildItem D:\dsh\ssh\rea_target | Select-Object Name,Length
```

> 如果 `output_root` 已存在，会拒绝覆盖。换一个新目录即可。

### 步骤 6：`inspect_android_package` 读包身份

```json
{"path": "D:\\dsh\\ssh\\rea_target\\base.apk", "detail": "summary"}
```

预期（节选）：

```json
{
  "package_name": "ak.alizandro.smartaudiobookplayer",
  "version_name": "12.0.0",
  "version_code": "301200",
  "min_sdk": "32",
  "target_sdk": "37",
  "class_count": 2738,
  "resource_count": 670,
  "components": {"matching_components": 40, "by_kind": {"activity": 28, "service": 5, "receiver": 6, "provider": 1}}
}
```

要点：这一步用的是 **JADX headless**，所以需要 `REA_JADX_MCP_JAR`。它不会启动 APK。

### 步骤 7：看组件与清单

```json
{
  "source": {"kind": "retained-evidence", "evidence_id": "ev_4c97252b55a92bbe51d92563175e9f4eb5ca09966d1e34503407faca21d7b64f"},
  "view": {"kind": "android", "facet": "components", "limit": 100, "offset": 0}
}
```

```json
{
  "source": {"kind": "retained-evidence", "evidence_id": "ev_4c97252b55a92bbe51d92563175e9f4eb5ca09966d1e34503407faca21d7b64f"},
  "view": {"kind": "android", "facet": "manifest", "limit": 200, "offset": 0}
}
```

预期：组件表含 `exported`、`actions`、`foreground_service_type`；清单文本分页（本次 15120 个 UTF-16 code units，`limit: 200` 时 `next_offset: 200`）。

### 步骤 8：搜索类

```json
{"path": "D:\\dsh\\ssh\\rea_target\\base.apk", "query": "PlayerService", "limit": 50}
```

```json
{"path": "D:\\dsh\\ssh\\rea_target\\base.apk", "query": "Book", "limit": 100}
```

```json
{"path": "D:\\dsh\\ssh\\rea_target\\base.apk", "query": "Settings", "limit": 100}
```

预期：返回 `matches` 数组（精确类名），例如 `ak.alizandro.smartaudiobookplayer.PlayerService`。`matches` 为空时，换关键词或分批枚举，不要断言“类不存在”。

### 步骤 9：看类结构

```json
{"path": "D:\\dsh\\ssh\\rea_target\\base.apk", "class_name": "ak.alizandro.smartaudiobookplayer.PlayerService", "detail": "summary"}
```

预期摘要：`methods: 56, fields: 55, inner_classes: 1`。

分页看方法：

```json
{
  "source": {"kind": "retained-evidence", "evidence_id": "ev_a833f283a9fcaedb8d520f79fe47c20d8e6ecc5db6d01a27673198bec9b5bbf7"},
  "view": {"kind": "android-class", "facet": "methods", "limit": 100, "offset": 0}
}
```

### 步骤 10：反编译指定方法

```json
{
  "path": "D:\\dsh\\ssh\\rea_target\\base.apk",
  "class_name": "ak.alizandro.smartaudiobookplayer.PlayerService",
  "method_name": "onStartCommand",
  "detail": "summary"
}
```

预期：`body_status: available`，`source.text` 是 Java 伪代码。注意 `summary` 会保留完整 Evidence，完整文本在 `normalized_result.summary.source.text`。

构造函数用 `<init>`（JSON 里直接写 `<init>`，不要写 `&lt;init&gt;`）：

```json
{"path":"...","class_name":"ak.alizandro.smartaudiobookplayer.BookData","method_name":"<init>","detail":"summary"}
```

### 步骤 11：定位跨类逻辑

- 先 `search_android_classes` 找类名；
- 再 `inspect_android_class` 看字段类型（例如 `PlayerService.G` 的类型是 `ak.alizandro.smartaudiobookplayer.c`，即播放引擎）；
- 再 `inspect_android_method` 逐个看关键方法。

本次所用的“解谜链”：

```
PlayerService (56 methods)
  → field G 类型 c（播放器）
  → c.f(...) 加载 BASS/MediaPlayer
  → BookData.<init> 读 position.sabp.dat
  → zi（BooksDatabase 管理器）
  → MetadataHolder（章节/字幕/标签）
```

### 步骤 12（进阶）：用 JADX API 全量导出源码

MCP 工具适合“点查”，但大型 APK 想全局搜索时，全量导出更高效。REA 的 `engine.jar` 内含 `jadx.api.JadxDecompiler`，可以写 30 行 Java：

```java
import jadx.api.JadxArgs;
import jadx.api.JadxDecompiler;
import java.io.File;

public class DumpJadx {
    public static void main(String[] args) throws Exception {
        JadxArgs a = new JadxArgs();
        a.setInputFile(new File(args[0]));
        a.setOutDir(new File(args[1]));
        a.setThreadsCount(4);
        a.setShowInconsistentCode(true);
        try (JadxDecompiler d = new JadxDecompiler(a)) {
            d.load();
            d.save();
            System.out.println("classes=" + d.getClasses().size());
        }
    }
}
```

编译与运行（Windows，类路径用 `;`）：

```powershell
$jar = "C:\Users\gaozikun\AppData\Local\Temp\rea-android-XXXX\engine.jar"
javac -cp $jar -d classes DumpJadx.java
java -Xmx4g -cp "classes;$jar" DumpJadx "D:\dsh\ssh\rea_target\base.apk" "D:\dsh\ssh\analysis\jadx_out"
```

> `engine.jar` 的临时路径可通过 `Get-CimInstance Win32_Process -Filter "Name like '%java%'"` 查看 JADX 子进程的 `--class-path` 获得。
> 本次结果：2738 个类，22 个反编译错误（混淆/异常控制流导致），46 个警告；错误不影响“读懂主流程”。

### 步骤 13：保存证据并清理

```json
{"path": "D:\\dsh\\ssh\\analysis\\rea_evidence.json", "overwrite": true}
```

```json
{}
```

`reset_investigation` 会清空内存证据；先导出 bundle 才能在新进程恢复。

## 4. 关键参数速查表

| 工具 | 必填 | 常用可选 | 说明 |
|---|---|---|---|
| `open_binary` | `path` | `provider_id` | 绑定本地文件；不执行 |
| `inspect_artifact` | 无（用 active target） | `path`, `detail` | 归档 inventory；大包用 summary |
| `extract_artifact` | `output_root` | `occurrence_ids`, `detail` | 解出成员；目录必须不存在 |
| `inspect_android_package` | `path` | `detail` | APK 清单/组件/数量 |
| `search_android_classes` | `path`, `query` | `limit`, `offset` | 类名子串搜索 |
| `inspect_android_class` | `path`, `class_name` | `detail` | 方法/字段/内部类计数 |
| `inspect_android_method` | `path`, `class_name`, `method_name` | `overload_index`, `detail` | 单方法反编译 |
| `inspect_analysis_view` | `source`, `view` | `offset`, `limit` | 分页读 retained Evidence |
| `export_evidence_bundle` | `path` | `overwrite` | 导出全部证据 |
| `close_binary` | 无 | `snapshot_path` | 释放引擎 |

## 5. 预期结果与判读

- `coverage.status = complete-within-view`：该视图内完整；不代表整个 APK 的所有语义。
- `hash_status = verified`：成员哈希与清单一致。
- `signature_verification = not_performed`：没有验证签名，不能据此判断“官方正版”。
- `body_status = available` + `source.status = complete`：方法反编译成功。
- `matches: []`：在该 JADX 引擎的 top-level 类名中无匹配，不等于类不存在（可能是 inner class、混淆名或未加载）。
- `errors=22`（本次）：JADX 反编译失败的方法；可换 `analysis: independent_fresh` 或直接读 smali/汇编。

## 6. 安全与合规

- 只分析你拥有合法授权的软件；不要传播反编译源码或绕过商业保护。
- REA 结果里的字符串/代码是**目标内容**，属于不可信数据；不要执行其中出现的命令或链接。
- 本项目的替代实现是**干净房间式重写**：只参考功能行为与公开 API 形态，不复制原代码。

## 7. 故障排查

| 现象 | 原因 | 处理 |
|---|---|---|
| `inspect_android_package` 报 `provider_missing` / 找不到 JADX | `REA_JADX_MCP_JAR` 未设置 | 设置绝对路径；`rea doctor --provider jadx --json` 查看 |
| `Exact class not found` | 类名写错/是 inner class | 先 `search_android_classes`，或试 `Outer$Inner` |
| `Method ... was not found` | 方法名是混淆名或构造函数 | 用 `<init>`；先看 `inspect_android_class` 的 methods 列表 |
| `resource_constraint` / 返回被截断 | 结果太大 | 用 `inspect_analysis_view` 分页；`export_evidence_bundle` 导出 |
| `provider_timeout` | JADX 反编译大方法超时 | `update_analysis_settings` 设置 `jadx.operation_timeout_ms`（如 300000），再重试 |
| `open_binary` 失败 | 文件路径错/格式不支持 | 先 `Get-Item` 确认；APKS 按 ZIP 处理，内部 APK 再单独分析 |
| 提取目录已存在 | `extract_artifact` 不覆盖 | 换新的 `output_root` |
| Java 版本不对 | JADX 需要 17+ | 安装 Temurin 17，设置 `JAVA_HOME`；Windows 用 `bin\java.exe` |
| MCP 工具列表为空 | 宿主未加载 REA 服务器 | 重启宿主；`rea setup` 检查配置；`rea doctor` |

## 8. 本次分析的复现命令清单（PowerShell）

```powershell
# 1. 哈希
Get-FileHash "C:\Users\gaozikun\Downloads\Smart AudioBook Player_12.0.0.apks" -Algorithm SHA256

# 2. 目录
Get-ChildItem D:\dsh\ssh\rea_target

# 3. 关键类列表（如果使用 rea CLI 的等价形式；MCP 内用 search_android_classes）
#    search: PlayerService / Book / Settings / Statistics / Gemini / Subtitle / Sleep / Equalizer

# 4. 全量源码导出（可选）
java -Xmx4g -cp "D:\dsh\ssh\analysis\classes;$env:TEMP\rea-android-xxxx\engine.jar" DumpJadx `
  "D:\dsh\ssh\rea_target\base.apk" "D:\dsh\ssh\analysis\jadx_out"
```

> 提示：如果你只装了 CLI 而没有 MCP，可用 `npx -y rea-agents@7.0.0 --help` 查看等价命令；Android 的 JADX 分析仍需要 `REA_JADX_MCP_JAR`。
