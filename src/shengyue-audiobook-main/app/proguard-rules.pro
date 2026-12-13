# ---------------------------------------------------------------------------
# 声阅 release 混淆规则（R8）
#
# 原则：只 keep 真正由系统 / 框架按类名或反射访问的入口，其余交给 R8 与各 AAR 自带的
# consumer 规则（Room 2.7、Media3 1.7、Compose、Coil 3、DataStore 都会自动合并）。
# 堆一大堆第三方 keep 规则会在库升级后变成过期配置，反而让 R8 失去裁剪能力。
# ---------------------------------------------------------------------------

# 崩溃堆栈可读性：release 包崩溃时必须能定位到源码行，否则线上问题无法排查。
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*

# ---- 应用入口：Android 系统按 Manifest 里的类名实例化 ----
-keep class com.shengyue.audiobook.AudiobookApp { *; }
-keep class com.shengyue.audiobook.ui.MainActivity { *; }
-keep class com.shengyue.audiobook.playback.PlaybackService { *; }
-keep class com.shengyue.audiobook.widget.PlayerWidgetProvider { *; }

# ---- Media3 会话服务 ----
# 系统媒体控件、Android Auto、蓝牙都会通过 Binder 代理跨进程调用会话服务；
# AAR 自带规则之外再显式 keep 子类，防止库升级后 consumer 规则漏项。
-keep class * extends androidx.media3.session.MediaSessionService { *; }
-keep class * extends androidx.media3.session.MediaLibraryService { *; }

# ---- Room ----
# RoomDatabase 通过反射按 "<实现类>_Impl" 的名字实例化生成的实现类。
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class com.shengyue.audiobook.data.db.**_Impl { *; }

# ---- 枚举 ----
# values()/valueOf() 在统计导出、偏好序列化等路径可能被反射调用，保留成本极低。
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# ---- 日志 ----
# release 包去掉 verbose/debug 日志，减少字符串常量与 IO；w/e 保留用于排障。
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}

# ---- 可选依赖的缺类告警 ----
# guava / media3 会引用一些只在编译期存在的注解类或可选实现，运行期并不会加载；
# 不抑制的话 R8 会以 "Missing classes detected" 直接失败。
-dontwarn com.google.errorprone.annotations.**
-dontwarn org.checkerframework.**
-dontwarn javax.annotation.**
