#!/data/data/com.termux/files/usr/bin/bash
#
# 声阅有声书 · Termux 一键构建脚本
#
# 在 Android 手机的 Termux 中运行，产出可直接安装的 APK。
# 首次运行需联网下载 JDK、Android SDK 与 Gradle 依赖，约 1.5 GB 空间。
#
# 用法：
#   bash scripts/build-on-termux.sh              # 构建 debug 包（无需签名配置）
#   bash scripts/build-on-termux.sh release      # 构建 release 包（需 keystore.properties）
#   bash scripts/build-on-termux.sh clean        # 清理构建缓存
#
set -euo pipefail

# ── 配置 ────────────────────────────────────────────────────────────────
BUILD_TYPE="${1:-debug}"
PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SDK_ROOT="$HOME/android-sdk"
CMDLINE_TOOLS_VERSION="13114758"
PLATFORM="android-36"
BUILD_TOOLS="36.0.0"

# ── 输出 ────────────────────────────────────────────────────────────────
info()  { printf '\033[1;36m[信息]\033[0m %s\n' "$*"; }
ok()    { printf '\033[1;32m[完成]\033[0m %s\n' "$*"; }
warn()  { printf '\033[1;33m[警告]\033[0m %s\n' "$*"; }
fail()  { printf '\033[1;31m[失败]\033[0m %s\n' "$*" >&2; exit 1; }

# ── 前置检查 ────────────────────────────────────────────────────────────
check_env() {
  if [ ! -d "/data/data/com.termux" ]; then
    fail "本脚本需在 Termux 中运行。"
  fi

  if ! command -v pkg >/dev/null 2>&1; then
    fail "未找到 pkg 命令，请确认 Termux 环境完整。"
  fi

  local arch
  arch="$(uname -m)"
  info "设备架构：$arch"

  case "$arch" in
    aarch64|arm64) : ;;
    x86_64)        : ;;
    *)             fail "不支持的架构：$arch（仅支持 aarch64 与 x86_64）" ;;
  esac
}

# ── 依赖安装 ────────────────────────────────────────────────────────────
install_deps() {
  info "更新软件包索引…"
  pkg update -y >/dev/null 2>&1 || warn "软件包索引更新失败，继续尝试。"

  local pkgs=(openjdk-17 wget unzip git)
  local missing=()
  for p in "${pkgs[@]}"; do
    dpkg -s "$p" >/dev/null 2>&1 || missing+=("$p")
  done

  if [ ${#missing[@]} -gt 0 ]; then
    info "安装依赖：${missing[*]}"
    pkg install -y "${missing[@]}" || fail "依赖安装失败。"
  else
    ok "依赖已就绪。"
  fi
}

# ── JDK ─────────────────────────────────────────────────────────────────
setup_java() {
  local candidates=(
    "$PREFIX/opt/openjdk"
    "$PREFIX/lib/jvm/openjdk-17"
    "$PREFIX/opt/openjdk-17"
  )
  for dir in "${candidates[@]}"; do
    if [ -x "$dir/bin/java" ]; then
      export JAVA_HOME="$dir"
      break
    fi
  done

  if [ -z "${JAVA_HOME:-}" ]; then
    local found
    found="$(find "$PREFIX" -maxdepth 4 -type f -name java -path '*/bin/java' 2>/dev/null | head -1)"
    [ -n "$found" ] && export JAVA_HOME="$(dirname "$(dirname "$found")")"
  fi

  [ -n "${JAVA_HOME:-}" ] || fail "未找到 JDK 17。"

  export PATH="$JAVA_HOME/bin:$PATH"
  local ver
  ver="$("$JAVA_HOME/bin/java" -version 2>&1 | head -1)"
  info "JDK：$ver"

  # AGP 8.10.1 要求 JDK 17 至 21，JDK 25 会直接拒绝构建。
  if ! "$JAVA_HOME/bin/java" -version 2>&1 | grep -qE '"(17|18|19|20|21)'; then
    fail "JDK 版本不符，需 17 至 21。"
  fi
}

# ── Android SDK ─────────────────────────────────────────────────────────
setup_sdk() {
  export ANDROID_HOME="$SDK_ROOT"
  export ANDROID_SDK_ROOT="$SDK_ROOT"

  if [ -x "$SDK_ROOT/cmdline-tools/latest/bin/sdkmanager" ]; then
    ok "Android SDK 已存在。"
  else
    info "下载 Android 命令行工具…"
    local zip="$HOME/cmdline-tools.zip"
    wget -q --show-progress -O "$zip" \
      "https://dl.google.com/android/repository/commandlinetools-linux-${CMDLINE_TOOLS_VERSION}_latest.zip" \
      || fail "命令行工具下载失败，请检查网络。"

    mkdir -p "$SDK_ROOT/cmdline-tools"
    unzip -q -o "$zip" -d "$SDK_ROOT/cmdline-tools"
    mv "$SDK_ROOT/cmdline-tools/cmdline-tools" "$SDK_ROOT/cmdline-tools/latest" 2>/dev/null || true
    rm -f "$zip"
  fi

  local sdkmgr="$SDK_ROOT/cmdline-tools/latest/bin/sdkmanager"
  [ -x "$sdkmgr" ] || fail "sdkmanager 不可执行。"

  info "接受许可协议…"
  yes | "$sdkmgr" --licenses >/dev/null 2>&1 || true

  info "安装 platform-tools、$PLATFORM、build-tools;$BUILD_TOOLS…"
  "$sdkmgr" --install "platform-tools" "platforms;$PLATFORM" "build-tools;$BUILD_TOOLS" >/dev/null \
    || fail "SDK 组件安装失败。"

  export PATH="$SDK_ROOT/platform-tools:$PATH"
  ok "Android SDK 就绪：$SDK_ROOT"
}

# ── aapt2 架构适配 ──────────────────────────────────────────────────────
# AGP 通过 Maven 拉取 aapt2 二进制，官方 Linux 版仅提供 x86_64。
# 在 aarch64 设备上首次构建会报 "cannot execute binary file" 或
# "AAPT2 aapt2-*-linux Daemon startup failed"。
check_aapt2() {
  local arch
  arch="$(uname -m)"
  if [ "$arch" = "aarch64" ] || [ "$arch" = "arm64" ]; then
    warn "当前为 aarch64 架构。若构建在 aapt2 阶段失败，请改用云端构建："
    warn "  GitHub 仓库 → Actions → 构建 APK → Run workflow"
    warn "或使用 Termux 的 proot Ubuntu 环境构建。"
  fi
}

# ── 本地配置 ────────────────────────────────────────────────────────────
write_local_properties() {
  local f="$PROJECT_ROOT/local.properties"
  if [ -f "$f" ] && grep -q "^sdk.dir=" "$f" 2>/dev/null; then
    ok "local.properties 已存在。"
    return
  fi
  printf 'sdk.dir=%s\n' "$SDK_ROOT" > "$f"
  ok "已写入 local.properties。"
}

# ── 构建 ────────────────────────────────────────────────────────────────
do_build() {
  cd "$PROJECT_ROOT"

  local task
  case "$BUILD_TYPE" in
    debug)   task=":app:assembleDebug" ;;
    release) task=":app:assembleRelease" ;;
    *)       fail "未知构建类型：$BUILD_TYPE（可选 debug 或 release）" ;;
  esac

  # 手机内存有限，限制 Gradle 与 Kotlin 守护进程堆，避免被系统回收。
  local heap="${GRADLE_HEAP:-1536m}"
  info "开始构建（$task，堆上限 $heap）…"

  ./gradlew "$task" \
    --no-daemon \
    --console=plain \
    -Dorg.gradle.jvmargs="-Xmx${heap} -XX:MaxMetaspaceSize=512m" \
    -Dkotlin.daemon.jvm.options="-Xmx${heap}" \
    || fail "构建失败。请查看上方错误输出。"

  ok "构建完成。"
}

# ── 导出 APK ────────────────────────────────────────────────────────────
export_apk() {
  local apk
  if [ "$BUILD_TYPE" = "release" ]; then
    apk="$(find "$PROJECT_ROOT/app/build/outputs/apk/release" -name '*.apk' 2>/dev/null | head -1)"
  else
    apk="$(find "$PROJECT_ROOT/app/build/outputs/apk/debug" -name '*.apk' 2>/dev/null | head -1)"
  fi

  [ -n "$apk" ] || fail "未找到构建产物。"

  local size
  size="$(du -h "$apk" | cut -f1)"
  ok "产物：$apk（$size）"

  # 复制到共享存储，便于用文件管理器安装。
  if [ -d "$HOME/storage/downloads" ]; then
    local dest="$HOME/storage/downloads/$(basename "$apk")"
    cp -f "$apk" "$dest" && ok "已复制到：$dest"
  else
    warn "未授权共享存储。执行 termux-setup-storage 后可自动导出到下载目录。"
    warn "当前产物路径：$apk"
  fi
}

# ── 清理 ────────────────────────────────────────────────────────────────
do_clean() {
  cd "$PROJECT_ROOT"
  info "清理构建缓存…"
  ./gradlew clean --no-daemon --console=plain || true
  rm -rf "$PROJECT_ROOT/.gradle" "$PROJECT_ROOT/.kotlin" "$PROJECT_ROOT/build" "$PROJECT_ROOT/app/build"
  ok "清理完成。"
}

# ── 主流程 ──────────────────────────────────────────────────────────────
main() {
  info "声阅有声书 · Termux 构建脚本"
  info "项目目录：$PROJECT_ROOT"

  if [ "$BUILD_TYPE" = "clean" ]; then
    do_clean
    return
  fi

  check_env
  install_deps
  setup_java
  setup_sdk
  check_aapt2
  write_local_properties
  do_build
  export_apk

  printf '\n'
  ok "全部完成。安装命令："
  printf '  adb install -r <APK 路径>\n'
}

main "$@"
