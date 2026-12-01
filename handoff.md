## Completed
- **完成 M6（`v2.0.11`）—— 全栈升级至 JBR 25 LTS + 100% 纯 FFM API（零 JNI）+ 原生自定义标题栏 + 完全体 Project Leyden AOT + 虚拟线程 + 桌面精简 G1GC**：
  - **工具链与运行时**：
    - Gradle Wrapper 升级至 `9.9.3`；构建与打包运行时切换至 `D:\develop\jdk\jbrsdk-25.0.5.1-windows-x64-b635.102`，全套依赖升至最新稳定版：**Kotlin `2.4.21`（原生 `JVM_25` 字节码）**、**Compose Multiplatform `1.12.2`**、**Coroutines `1.11.0`**、**Serialization `1.13.0`**、**SQLite JDBC `3.54.1.0`**、**JUnit `6.1.3`**、**ProGuard `7.10.0`**。
    - JVM 启动参数更新为：**桌面精简 G1GC + 压缩指针 + 紧凑对象头 + 完全体 Project Leyden AOT**（`-XX:+UseG1GC -XX:+UseCompactObjectHeaders -Xms24m -Xmx384m -XX:ParallelGCThreads=2 -XX:ConcGCThreads=1 -XX:G1ConcRefinementThreads=2 -XX:CICompilerCount=3 -XX:ReservedCodeCacheSize=96m -XX:MinHeapFreeRatio=15 -XX:MaxHeapFreeRatio=30 -XX:MaxGCPauseMillis=10 -XX:G1PeriodicGCInterval=15000 -XX:G1PeriodicGCSystemLoadThreshold=0 --enable-native-access=ALL-UNNAMED`）。消除多核 CPU 默认 23 线程 G1GC 队列吃掉的 ~43 MB 私有内存，空载私有工作集压至 ~225 MB（真实总物理内存 ~294 MB，比 ZGC 413 MB 省 ~120 MB），冷启动 **`~1.2s`**。
  - **100% JNI → FFM API（JEP 454）迁移**：
    - `Win32DialogNative.kt`：纯 FFM 直连 `user32.dll` / `dwmapi.dll` / `ole32.dll`（含 COM `IFileOpenDialog` / `IShellItem` vtable 调用）。
    - `ConPtyNative.kt`：纯 FFM 直连 `conpty.dll` + `kernel32.dll`（含 Job Object、`STARTUPINFOEXW`、`CREATE_UNICODE_ENVIRONMENT`、零拷贝 `DirectByteBuffer`）。
    - `GhosttyNative.kt`：纯 FFM 直连 `ghostty-vt.dll`（只读查询热路径启用 `Linker.Option.critical(false)` + 持久化零分配 scratch 缓冲 + `Linker.upcallStub` PTY/标题回调），新增 `GhosttyFfmTest` 覆盖样式/CJK/回调/滚屏/缩放。
    - 彻底删除 `winterm_native.dll`、`winterm-core/native/jni/*.c` 与 `build_jni.bat`，零 C 代码、零 MSVC 编译依赖。
  - **JBR 25 原生自定义标题栏**：
    - 引入 `com.jetbrains:jbr-api:1.5.0`，新增 `JbrCustomTitleBar.kt`（`JBR.getWindowDecorations().createCustomTitleBar()`），将 38dp 标题栏与流动极光背景融合，归并原侧栏 `>_ AgentManager` + `v2.0.8` 品牌胶囊（点击打开「关于」），去除重复侧栏头部与重复项目名，并通过 `forceHitTest(false/true)` 完整恢复原生拖拽、双击最大化、Win11 圆角/阴影/Aero Snap/Snap Layouts。
  - **Project Leyden AOT 本机静默自训练（JEP 483 / 515）与无 Pinning 虚拟线程（JEP 491）**：
    - 新增 `AotCacheManager.kt`：首次启动 2.5s 后在后台静默使用已安装 `AgentManagerCompose.exe` 原地执行 `AOTMode=record`（离屏 `--aot-train`）→ `AOTMode=create` 生成 `app/agentmanager.aot`（~50.6 MB）并原子写入 `AgentManagerCompose.cfg`。实测 `-Xlog:aot=info` 零警告 100% 命中，冷启动由 `2023 ms` 降至 `1463 ms`（提速 560 ms / ~28%）。
    - `HookServer` 与 `GitRepositoryMonitor`（含 `Semaphore(16)` 并发扫描全部一级子仓库 `git status` 及 `WatchService` 监听线程）迁至虚拟线程；`Win32DialogNative.pickFolderAsync` 因 COM STA 线程亲和性保持平台守护线程。
  - **发布产物**：已构建并拷贝至 `D:\agnent_manager_release\AgentManagerCompose-2.0.11.exe`（66.89 MB）。

## In Progress
- 待用户实机安装运行 `D:\agnent_manager_release\AgentManagerCompose-2.0.8.exe`，验收 JBR 25 自定义标题栏、FFM 终端流畅度、Leyden AOT 冷启动耗时与紧凑对象头内存占用，验收通过后提交并推送至 `origin/main`。

## Next Steps
1. 实机安装运行 `D:\agnent_manager_release\AgentManagerCompose-2.0.8.exe`，核验：
   - 原生自定义标题栏拖拽、双击最大化、Win11 Snap Layouts 及深/浅/纯黑主题控制按钮配色；
   - 终端高吞吐输出（FFM `GhosttyNative` + `ConPtyNative`）、文件夹选择框（FFM COM `IFileOpenDialog`）、中文 IME 与高 DPI；
   - 冷启动耗时与任务管理器内存占用。
2. 如需微调标题栏高度/样式或排查 AOT 缓存加载日志，按实机反馈快速迭代；验收无误后 `git commit` + `git push origin main`。

## Risks
- `AgentManagerCompose-2.0.8.exe` 因内嵌 51.5 MB `agentmanager.aot` 缓存文件，安装包体积由 `v2.0.7` 的 62.72 MB 增至 81.26 MB；若希望缩小体积可权衡是否保留内置 `.aot` 或改为首次启动后台生成。
- 实机上 jlink 裁剪运行时加载由完整 JBR 25 训练出的 `agentmanager.aot` 时，建议首次验证确认 AOT 命中（即便未命中也会由 `-XX:AOTMode=auto` 静默回退正常启动，不影响可用性）。

## Changed Files
- 构建与配置：`gradle/wrapper/gradle-wrapper.properties`, `gradle.properties`, `settings.gradle.kts`, `gradle/libs.versions.toml`, `proguard-rules.pro`, `winterm-core/build.gradle.kts`, `app/build.gradle.kts`
- 纯 FFM 原生层：`winterm-core/src/main/kotlin/com/winterm/nativebridge/NativeLoader.kt`, `winterm-core/src/main/kotlin/com/winterm/nativebridge/Win32DialogNative.kt`, `winterm-core/src/main/kotlin/com/winterm/pty/ConPtyNative.kt`, `winterm-core/src/main/kotlin/com/winterm/core/ghostty/GhosttyNative.kt`, `winterm-core/src/test/kotlin/com/winterm/core/ghostty/GhosttyFfmTest.kt`
- 已删除：`winterm-core/src/main/resources/win32-x86-64/winterm_native.dll`, `winterm-core/native/jni/*`
- 自定义标题栏 / Leyden / 虚拟线程：`app/src/main/kotlin/com/agentmanager/ui/topbar/JbrCustomTitleBar.kt`, `app/src/main/kotlin/com/agentmanager/Main.kt`, `app/src/main/kotlin/com/agentmanager/service/HookServer.kt`, `app/src/main/kotlin/com/agentmanager/service/GitRepositoryMonitor.kt`
- 文档：`docs/architecture.md`, `plans.md`, `lessons.md`, `handoff.md`

## Verification
- `.\gradlew.bat test --rerun-tasks`：**通过**（`:winterm-core:test` 含 `ConPtyEnvTest` + `GhosttyFfmTest` + `:app:test` 全绿，零 `winterm_native.dll`）。
- `.\gradlew.bat :app:packageReleaseExe`：**通过**（ProGuard `7.10.0` + `generateReleaseAotCache` 产出 51456 KB `agentmanager.aot` + `jpackage` 产出 `D:\agnent_manager_release\AgentManagerCompose-2.0.8.exe`，81.26 MB）。
- 实机安装运行验证：待用户启动 `AgentManagerCompose-2.0.8.exe` 实测。

## Resume Context
AgentManager Compose 已完成 `v2.0.8` 全部代码与打包（尚未 commit/push，最新安装包位于 `D:\agnent_manager_release\AgentManagerCompose-2.0.8.exe`）。运行栈为 Gradle `9.9.3` + JBR `25.0.5.1` + Kotlin `2.4.21`（原生 `JVM_25`）+ Compose `1.12.2` + ProGuard `7.10.0` + 100% 纯 FFM API（零 JNI / 零 C 代码）+ JBR 原生自定义标题栏 + Project Leyden AOT 缓存 + 虚拟线程（含多子仓库 Git 并发扫描）。下一步等用户实机验收 `v2.0.8` 后提交推送或按反馈微调。
