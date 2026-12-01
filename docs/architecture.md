# Architecture — AgentManager Compose

## 1. 模块划分（Gradle Multi-Module）

```text
agentmanager-compose/
├── :winterm-core                  # 可复用高性能终端引擎（纯 Kotlin + JDK 25 FFM API，零 JNI / 零 C 代码）
│   ├── src/main/resources/win32-x86-64/
│   │   ├── OpenConsole.exe        # 微软官方 ConPTY 1.25
│   │   ├── conpty.dll
│   │   └── ghostty-vt.dll         # 官方 libghostty-vt 1.0.2 (Zig)
│   └── com.winterm.*              # NativeLoader (FFM SymbolLookup) / ConPtyNative (FFM) / GhosttyNative (FFM + critical + upcallStub) / Win32DialogNative (FFM COM) / Skia Renderer / TerminalView
└── :app                           # AgentManager Compose 桌面应用（JBR 25 LTS 运行时）
    └── com.agentmanager/
        ├── Main.kt                # 应用入口、--aot-train Leyden 训练模式、窗口生命周期、退出确认、全局快捷键
        ├── model/                 # Project, AppSettings, AgentKind/Status/Event, ShellId, GitSnapshot
        ├── data/                  # AppPaths, ProjectStore (SQLite JDBC), SettingsStore (atomic JSON)
        ├── service/               # ShellDetector, HookServer (Virtual Threads), AgyPluginManager, AgentLauncher,
        │                          # AgentStatusTracker, TerminalSessionManager, GitRepositoryMonitor (Virtual Threads), LinkOpener
        └── ui/
            ├── theme/             # MD3 Expressive 动态配色（Dark / Light White / Pure Black）与终端配色映射
            ├── sidebar/           # FuzzyMatcher, ActiveList, Sidebar, 右键菜单, 对话框
            ├── topbar/            # JbrCustomTitleBar (JBR 25 WindowDecorations), TopBar, AgentStatusBadge
            ├── terminal/          # TerminalArea（未启动面板 / 保活终端宿主 / 已退出提示）
            ├── git/               # GitRepositoriesPanel（右栏 / 窄屏浮层）
            └── settings/          # SettingsDialog, AboutDialog
```

## 2. 关键技术决策（What & Why）

1. **全面迁移至 JDK 25 FFM API（JEP 454），彻底消灭 JNI / C 胶水与 `winterm_native.dll`**
   - *What*：使用 `java.lang.foreign.*`（`Linker` / `SymbolLookup` / `MemorySegment` / `Arena`）完整重写 `Win32DialogNative`（`user32.dll` / `dwmapi.dll` / `ole32.dll` COM vtable）、`ConPtyNative`（`conpty.dll` + `kernel32.dll` + Job Object + `CREATE_UNICODE_ENVIRONMENT`）与 `GhosttyNative`（`ghostty-vt.dll` + `Linker.Option.critical(false)` 零 safepoint 热循环 + 持久化 scratch 缓冲区 + `Linker.upcallStub` PTY/标题回调），彻底删除 `winterm_native.dll`、`winterm-core/native/jni/*.c` 与 MSVC 编译依赖。
   - *Why*：零外部 C/MSVC 编译链，原生内存生命周期由 `Arena` 托管更安全；`DirectByteBuffer` 通过 `MemorySegment.ofBuffer` 零拷贝直通；ProGuard 7.10.0 配合 `-dontwarn java.lang.invoke.MethodHandle` 与 upcall 签名保留规则完全兼容。
2. **数据存储：SQLite JDBC + 原子 JSON**
   - *What*：`org.xerial:sqlite-jdbc` 管理 `agentmanager.db`（WAL + `PRAGMA user_version = 2` + 损坏自动备份）；`kotlinx.serialization.json` 管理 `settings.json`（临时文件 + `ATOMIC_MOVE` 退避重试）。
   - *Why*：与原版 schema 一致、零本地编译依赖，且数据目录独立位于 `%APPDATA%\AgentManagerCompose\` 避免影响运行中的 Electron 版。
3. **本地 Hook 服务使用 JDK 内置 `com.sun.net.httpserver.HttpServer`**
   - *What*：监听 `127.0.0.1:0`，随机 32 字符 hex token，路由 `/hook/<token>/<sessionId>/<event|codex|agy>`。
   - *Why*：JDK 21 自带，零第三方网络框架依赖，完全兼容原有 `curl.exe` 上报协议与 `report.cmd`。
4. **终端保活机制**
   - *What*：`TerminalSessionManager` 以 `projectId` 为键持有 `ManagedSession`（含 `TerminalSession`、shell 家族、运行状态、退出码）；切换项目时仅切换渲染的 `TerminalSession`，不调用 `close()`。
   - *Why*：Compose 中卸载旧项目的 `TerminalView` 仅释放其 UI 订阅，底层 `ConPtyProcess` 读线程与 `GhosttyTerminalEngine` 继续后台更新缓冲区，切回时立即渲染最新帧快照。
5. **Git 仓库监控**
   - *What*：协程调度 + `java.nio.file.WatchService` 监听根目录、第一层目录和实际 `gitdir`（HEAD / index），配合 5 秒 HEAD/status 校验与 30 秒发现重扫；只读执行 `git --no-optional-locks status --porcelain=v1 -z --no-renames -unormal`。
   - *Why*：与 1.9.2 语义完全一致，不递归监听工作树，不触发 `index.lock` 竞争，且严格禁止对 `-z` 输出 `trim()`。
6. **JBR 25 LTS 运行时 + 紧凑对象头 + 分代 ZGC + Project Leyden AOT + 虚拟线程 + 原生自定义标题栏**
   - *What*：
     - 工具链与打包运行时全面升级至 **Gradle `9.9.3` + JBR `25.0.5.1` (`jbrsdk-25.0.5.1-windows-x64-b635.102`) + Kotlin `2.4.21`（原生 `JVM_25` 字节码）+ Compose Multiplatform `1.12.2` + ProGuard `7.10.0`**。
     - JVM 启动参数：`-XX:+UseG1GC -XX:+UseCompactObjectHeaders -Xms24m -Xmx384m -XX:ParallelGCThreads=2 -XX:ConcGCThreads=1 -XX:G1ConcRefinementThreads=2 -XX:CICompilerCount=3 -XX:ReservedCodeCacheSize=96m -XX:MinHeapFreeRatio=15 -XX:MaxHeapFreeRatio=30 -XX:MaxGCPauseMillis=10 -XX:G1PeriodicGCInterval=15000 -XX:G1PeriodicGCSystemLoadThreshold=0 --enable-native-access=ALL-UNNAMED`（弃用 ZGC 以解锁 32-bit 压缩指针与完全体 Leyden AOT，并按桌面端规格收紧多核 CPU 下默认膨胀至 23 线程的 G1GC 工作队列，直省 ~45 MB 原生 GC 内存且保持并发定期归还零 STW 掉帧）。
     - **Project Leyden AOT 本机静默自训练（JEP 483 / 515）**：`AotCacheManager` 在安装版首次启动 2.5 秒后于后台静默执行两阶段自训练（`AOTMode=record` 离屏窗口采集 → `AOTMode=create` 组装 ~50 MB `app/agentmanager.aot`），随后原子写入 `java-options=-XX:AOTCache=$APPDIR/agentmanager.aot` 到 `AgentManagerCompose.cfg`；实测启用完全体 Leyden（`Using AOT-linked classes: true` + `full module graph: enabled`），冷启动由 `2023 ms`（无 AOT ZGC）降至 `1204 ms`（提速 819 ms / 40%）且安装包不膨胀。
     - **JBR 原生自定义标题栏**：通过 `com.jetbrains:jbr-api:1.5.0` 的 `JBR.getWindowDecorations().createCustomTitleBar()` 替换系统标题栏，在 `CustomTitleBarStrip` 中与极光背景无缝融合，保留 Win11 原生圆角、阴影、Aero Snap、Snap Layouts 悬浮分屏及明暗自适应控制按钮。
     - **无 Pinning 虚拟线程（JEP 491）**：`HookServer`（`jdk.httpserver`）与 `GitRepositoryMonitor`（协程调度器 + `WatchService` 监听线程 + `Semaphore(16)` 并发扫描所有一级子仓库 `git status`）全面迁至虚拟线程；`Win32DialogNative.pickFolderAsync` 因 COM STA 线程亲和性仍保留平台守护线程。
   - *Why*：在保持亚毫秒级 GC 停顿的同时显著压低堆内存（Compact Object Headers）与 OS 线程数，利用 Leyden AOT 加速 Compose/Skiko 冷启动，并吃满 JBR 25 的桌面高 DPI、中文 IME 与原生标题栏能力。
7. **Gemini 流动极光背景采用 $C^\infty$ 解析旋转波浪湍流 + IGN 抖动**
   - *What*：`ExpressiveComponents.kt` 的 `GEMINI_AURORA_SKSL` 摒弃基于 `floor/fract/hash` 的网格值噪声，改用 4-octave 解析旋转正余弦波浪湍流叠加，配合三角形分布 IGN 抖动（`±1.25/255`）与规范的 `1.0 - smoothstep(low, high, x)`。
   - *Why*：GPU 着色器快速数学优化会导致 `floor/fract/hash` 在域扭曲整数网格边界出现 1-ULP 撕裂接缝；$C^\infty$ 解析函数处处无限可微且零分支，彻底消除接缝与 8-bit 暗部色带。
8. **Fluent Design 指针动态打光（零重组 Draw 阶段渲染）**
   - *What*：`RevealPointerState` 通过 `CompositionLocal`（`LocalRevealPointer`）在根容器记录窗口坐标，`Modifier.fluentRevealHighlight` 仅在 `drawWithContent` 阶段读取坐标并绘制径向边框光斑与悬停表面高光。
   - *Why*：鼠标全屏高频移动时零 Compose 重组开销，保持高帧率流畅度。
9. **保持高光描边毛玻璃 `GlassContainer`（放弃 Liquid Glass 光学折射）**
   - *What*：v2.0.0–v2.0.1 曾试验 Skia `SaveLayerRec(backdrop = ImageFilter.makeRuntimeShader(...))` 实现真实实时折射 Liquid Glass，v2.0.2 按产品视觉偏好回退为高光描边半透明毛玻璃。
   - *Why*：高光描边毛玻璃在深/浅/纯黑三套 MD3 主题下可读性更清晰、无边缘折射畸变，且 GPU 离屏拷贝开销更低。
10. **终端交互与渲染关键边界修复**
    - *Shift/Ctrl/Alt+Enter*：统一发送 `0x0A`（`\n`）而非 `win32-input-mode` 序列，适配内置 `OpenConsole.exe` 对 `VK_RETURN` 的转写行为。
    - *文件拖放*：使用 Compose Multiplatform 原生 `Modifier.dragAndDropTarget`，避免 `JFrame.dropTarget` 被内部 `SkiaLayer` 遮蔽。
    - *焦点与 IME 仲裁*：`TerminalView` `Canvas` 在 `.onFocusChanged` 失焦瞬间同步调用 `imeHandler.stop()`，并用 `activeInput = isInputEnabled && isTerminalFocused` 门控 IME、光标与预编辑绘制，防止旧 `DesktopTextInputService` 误杀 `BasicTextField` 的 `DesktopTextInputService2`。
    - *彩色 Emoji 稳定性*：`FontManager` 预加载 `Segoe UI Emoji` 并针对 `0x1F300..0x1FAFF` / `0x1F1E6..0x1F1FF` 优先匹配，避免惰性回退被 `Segoe UI Symbol` 抢占。
    - *Ctrl+单击路径识别*：`LinkOpener` 支持 Unicode/CJK 路径、全角 2 列显示宽度列号映射、TUI 两行自动折行路径拼接及一级子目录回退查找。
