# 构建 APK

本项目提供三种构建方式。手机端构建无需电脑，但首次配置耗时较长；云端构建最省事且产物可靠。

---

## 方式一：GitHub Actions 云端构建（推荐）

无需任何本地环境，构建在 GitHub 服务器完成。

1. 打开仓库页面，进入 **Actions** 标签页。
2. 左侧选择 **构建 APK**，点击右侧 **Run workflow**。
3. 填写参数：
   - `build_type`：选择 `debug`（免签名，可直接安装）或 `release`（需配置签名 Secrets）。
   - `version`：填写 `0.1.3` 时，构建完成后会自动创建同名 Release 并附加 APK；留空则仅上传 artifact。
4. 运行结束后，在本次运行页面底部下载 `shengyue-debug-apk`。

### 配置 release 签名（可选）

在仓库 **Settings → Secrets and variables → Actions** 中添加：

| Secret 名称 | 内容 |
|---|---|
| `KEYSTORE_BASE64` | keystore 文件的 Base64 编码，生成命令见下 |
| `KEYSTORE_PASSWORD` | keystore 口令 |
| `KEY_ALIAS` | 密钥别名 |
| `KEY_PASSWORD` | 密钥口令 |

生成 Base64 编码：

```bash
# Linux / macOS
base64 -w 0 release.jks > keystore.b64

# Windows PowerShell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks")) > keystore.b64
```

未配置这些 Secrets 时，`release` 构建会产出未签名包，需自行用 `apksigner` 签名后才能安装。

---

## 方式二：Termux 手机端构建

在 Android 手机上直接构建，无需电脑，但首次运行需下载约 1.5 GB 依赖。

### 准备

1. 从 [F-Droid](https://f-droid.org/packages/com.termux/) 安装 Termux。**不要使用 Google Play 版本**，该版本已停止更新且包源失效。
2. 打开 Termux，执行：

```bash
pkg update && pkg install -y git
termux-setup-storage    # 授权访问共享存储，用于导出 APK
```

3. 获取源码：

```bash
git clone https://github.com/wanwen371/shengyue-audiobook.git
cd shengyue-audiobook
```

### 构建

```bash
bash scripts/build-on-termux.sh            # debug 包
bash scripts/build-on-termux.sh release    # release 包
bash scripts/build-on-termux.sh clean      # 清理缓存
```

脚本会自动完成：安装 JDK 17 与构建工具、下载 Android SDK、接受许可协议、写入 `local.properties`、限制 Gradle 堆内存、构建并导出 APK 到下载目录。

### 关于 aarch64 架构

AGP 通过 Maven 拉取的 `aapt2` 二进制仅提供 `x86_64` 版本。在 arm64 手机上，构建可能在资源编译阶段失败，报错形如：

```
AAPT2 aapt2-8.10.1-*-linux Daemon startup failed
cannot execute binary file: Exec format error
```

遇到该错误时有三种处理方式：

1. **改用方式一（云端构建）**，最省事。
2. **在 proot 容器中构建**：

```bash
pkg install -y proot-distro
proot-distro install ubuntu
proot-distro login ubuntu
# 在 Ubuntu 环境内安装 JDK 17 与 Android SDK 后执行 ./gradlew assembleDebug
```

3. **手动替换 aapt2 二进制**：从 [termux-packages](https://github.com/termux/termux-packages) 获取 aarch64 版 aapt2，覆盖 `~/.gradle/caches/modules-2/files-2.1/com.android.tools.build/aapt2/` 下的同名文件并赋予可执行权限。

### 内存不足

手机内存较小时，可调低堆上限：

```bash
GRADLE_HEAP=1024m bash scripts/build-on-termux.sh
```

若仍被系统回收，关闭其他应用后重试，或在 Termux 中执行 `termux-wake-lock` 防止休眠中断构建。

---

## 方式三：本地构建

需要 JDK 17、Android SDK Platform 36 与 Build-Tools 36.0.0。

```bash
# Linux / macOS
export JAVA_HOME=/path/to/jdk-17
./gradlew :app:assembleDebug

# Windows
set JAVA_HOME=D:\path\to\jdk-17
gradlew.bat :app:assembleDebug
```

产物位于 `app/build/outputs/apk/debug/app-debug.apk`。

### 环境要求

| 组件 | 版本 |
|---|---|
| JDK | 17（**必须**，AGP 8.10.1 不接受 JDK 21 及以上） |
| Gradle | 8.13（由 wrapper 自动下载） |
| Android SDK Platform | 36 |
| Build-Tools | 36.0.0 |

---

## 安装

```bash
adb install -r shengyue-0.1.3-debug.apk
```

或在手机文件管理器中点击 APK 安装。首次安装需在系统设置中允许「安装未知来源应用」。

当前处于阿尔法测试阶段，功能与数据格式可能发生变更，不建议作为唯一数据副本。
