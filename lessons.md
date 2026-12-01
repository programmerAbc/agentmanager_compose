# Lessons — AgentManager Compose

## Lesson: Kotlin `MutableList<java.nio.file.Path>` 不能用 `+=` 添加单个 `Path`
### Problem
在 `ShellDetector.kt` 中对 `val candidates = mutableListOf<Path>()` 执行 `candidates += Paths.get(...)` 报编译错误：`'val' cannot be reassigned` 与 `Assignment type mismatch: actual type is 'List<Path!>', but 'MutableList<Path!>' was expected`。
### Root Cause
`java.nio.file.Path` 实现了 `Iterable<Path>`，Kotlin 编译器优先将 `+=` 解析为 `List.plus(Iterable)` + 重新赋值，而不是 `MutableCollection.plusAssign(T)`。
### Solution
对 `MutableList<Path>` 显式调用 `candidates.add(path)`。
### Prevention
在 Kotlin 中操作 `java.nio.file.Path` 集合时，始终使用 `.add()` 而不是 `+=`。

## Lesson: `git status --porcelain=v1 -z` 严禁 `trim()`
### Problem
首行未暂存修改（如 `" M a.txt\u0000"`）以空格开头，若对输出整体 `trim()` 会破坏首条记录的 `XY` 状态列解析。
### Root Cause
Porcelain v1 格式依赖每条记录前两个字符精确表达暂存区 (`X`) 与工作树 (`Y`) 状态。
### Solution
`GitRepositoryMonitor.parsePorcelainStatus` 直接按 `\u0000` 切分，不调用 `trim()`，并配合 `--no-optional-locks` 防止触发 `index.lock` 循环。
### Prevention
用单元测试覆盖以 `" M "` 开头的 porcelain 输出。

## Lesson: Compose 拖拽调整面板宽度的分隔条严禁直接使用 `detectHorizontalDragGestures` 的局部 `dragAmount`
### Problem
拖拽左侧栏 4px 分隔条调整宽度时画面极其卡顿、抖动且跟手性极差。
### Root Cause
1. `detectHorizontalDragGestures` 的 `dragAmount` 基于分隔条自身局部坐标系；当宽度改变导致分隔条自身随布局移动时，下一帧局部坐标反向跳变，产生正负反馈震荡。
2. 在顶层组合函数作用域直接读取 `sidebarWidthDp` 状态会导致每次鼠标移动都触发整个窗口重组。
### Solution
1. 通过 `onGloballyPositioned { dividerXInWindow = it.positionInWindow().x }` 将指针位置换算为窗口绝对坐标 `dividerXInWindow + change.position.x`，基于按下时的起始窗口坐标与起始宽度计算目标宽度，彻底消除反馈震荡。
2. 将宽度状态读取下沉到 `Sidebar` 的 `Modifier.layout { ... }` 中，拖拽过程零重组，仅在松手时写入 `settings.json`。
### Prevention
凡是“拖拽组件本身会随拖拽位移”的分隔条/滑块，一律使用窗口/屏幕绝对坐标增量并把尺寸读取下沉至 `layout` 阶段。

## Lesson: OpenConsole.exe 对 win32-input-mode Shift+Enter 的行为与系统 conhost.exe 不同
### Problem
在 Claude Code 等基于 Node/libuv raw stdin 的 TUI 中，按 `Shift+Enter` / `Ctrl+Enter` 发送 `\u001B[13;28;10;1;16;1_\u001B[13;28;10;0;16;1_` 时无法换行，反而直接提交了输入。
### Root Cause
旧版系统 `conhost.exe` 会把该序列的字符 `10` (`\n`) 透传给 Node raw stdin，但 `:winterm-core` 内置的新版微软 `OpenConsole.exe`（`conpty.dll`）会按 `VK_RETURN (13)` 将其转写回 `0x0D` (`\r`)，导致 Claude Code 收到回车直接提交。
### Solution
在 `TerminalView.kt` 与 `KeyEncoder.kt` 中将 `Shift/Ctrl/Alt + Enter` 统一改为发送 `0x0A` (`\n`)。经 `OpenConsole.exe` 实测：Node raw stdin 稳定收到 `0x0a`（Claude Code 换行），PowerShell `Console.ReadKey` / crossterm 稳定收到 `Key=Enter; Char=10; Mod=Control`（PSReadLine / Codex 换行），且不再触发 ConPTY 的 win32-input-mode 吞 Esc 副作用。
### Prevention
涉及 ConPTY 输入序列的改动，必须在 `:winterm-core` 下针对实际内置的 `OpenConsole.exe` 写自动化探测/回归测试（覆盖 `Console.ReadKey` 与 Node raw stdin 两种读端），不可直接照搬系统 `conhost.exe` 的经验。

## Lesson: Compose Multiplatform Desktop 必须使用 Modifier.dragAndDropTarget 而非 JFrame.dropTarget
### Problem
将文件从资源管理器拖入终端窗口时无响应，路径未自动输入到光标位置。
### Root Cause
`TerminalView.kt` 原本直接把 AWT `DropTarget` 挂在外层 `hostWindow`（`ComposeWindow` / `JFrame`）上，但 Compose Multiplatform 内部 `SkiaLayer` 自己注册了 `DropTarget` 并完整遮蔽了外层 `JFrame`，导致 `hostWindow.dropTarget` 收不到任何拖拽事件。
### Solution
改用 Compose Multiplatform 原生 `Modifier.dragAndDropTarget(...)` 挂在 `TerminalView` 根容器上，通过 `event.awtTransferable`（`DataFlavor.javaFileListFlavor`）与 `DragData.FilesList` 读取文件列表，并借助 `FileDropFormatter.formatPaths` 写入当前光标位置，同时提供拖入高亮边框反馈。
### Prevention
Compose Multiplatform Desktop 下的文件拖拽统一使用 `Modifier.dragAndDropTarget`，避免直接设置 `JFrame.dropTarget`。

## Lesson: Compose Desktop 终端 ImeHandler 必须在 onFocusChanged 失焦瞬间同步 stop()
### Problem
焦点从终端切换到侧边栏 `BasicTextField` 搜索框后，中文拼音输入法候选框停在搜索框下方，但拼音组合态（`preeditText`）依然落入终端或搜索框无法触发中文输入法。
### Root Cause
`TerminalView` 的 `ImeHandler` 使用旧 `LocalTextInputService`（`DesktopTextInputService`），而 `BasicTextField` 使用 `PlatformTextInputModifierNode`（`DesktopTextInputService2`）。如果等到下一帧重组才通过 `DisposableEffect` 调 `imeHandler.stop()`，则 `BasicTextField` 已先一步调了 `component.enableInput()`，随后 `DesktopTextInputService.stopInput()` 会再调 `component.disableInput()` 误杀搜索框 IME；同时未以 `isTerminalFocused` 门控会导致失焦后仍持有 IME 会话。
### Solution
在 `TerminalView` 的 `Canvas` 上通过 `.onFocusChanged` 维护 `isTerminalFocused`，并在 `!focused` 的同一同步回调中立刻调用 `imeHandler.stop()`（早于 `BasicTextField` 获焦时的 `startInput`）；同时用 `activeInput = isInputEnabled && isTerminalFocused` 统一门控 `ImeHandler`、光标矩形上报和 AWT `KeyEventDispatcher`，并在 `ImeHandler.handleEditCommands` 开头增加 `if (session == null) return` 兜底。
### Prevention
凡是自定义 `Canvas` 接入 `LocalTextInputService` 的组件，必须绑定自身 `.onFocusChanged` 并在失焦瞬间同步释放 `TextInputSession`，不可仅靠父级布尔状态跨帧释放。

## Lesson: GPU SkSL 着色器中 `floor/fract/hash` 网格噪声会产生快速数学接缝，应用 $C^\infty$ 解析波浪替代
### Problem
Gemini 极光背景在 CPU 栅格化单元测试（`Surface.makeRasterN32Premul`）中像素差极小（`maxDelta=2`），但在真实 GPU 窗口中会出现明显的弧形明暗锐利接缝与暗部色带。
### Root Cause
1. GPU 驱动程序启用快速数学（fast-math）优化，在域扭曲（domain-warped）坐标经过 `floor(p)` / `fract(p)` 的整数边界时，`sin/dot` 哈希会因 1-ULP 精度差异跳变到相邻晶格，形成肉眼可见的弯曲接缝。
2. 8-bit 帧缓冲在极暗渐变区域天然存在量化色带。
### Solution
彻底移除网格值噪声，改为 4-octave 旋转正余弦解析波浪湍流（处处 $C^\infty$ 连续、无 `floor`/`fract`/分支），并在输出端叠加三角形分布 IGN（Interleaved Gradient Noise）抖动（`±1.25/255`），同时确保所有 `smoothstep(low, high, x)` 保持 `low < high`（反向用 `1.0 - smoothstep(...)`）。
### Prevention
在 Compose Desktop / Skia GPU 背景着色器中，平滑极光/流体效果优先使用解析三角波叠加而非晶格噪声，并始终配合 IGN 抖动消除 8-bit 色带。

## Lesson: 终端字体惰性回退列表顺序会导致 Emoji 在单色与彩色之间随机跳变
### Problem
同一终端中不同 Emoji 或不同启动会话下的相同 Emoji，有时渲染为单色线框（`Segoe UI Symbol`），有时渲染为彩色（`Segoe UI Emoji`）。
### Root Cause
`FontManager` 原本按字符首次出现顺序惰性向 `fallbackFonts` 追加系统字体，一旦先遇到被 `Segoe UI Symbol` 命中的符号，后续 Emoji 也会优先命中列表靠前的 `Segoe UI Symbol`。
### Solution
在 `FontManager.kt` 初始化时预加载 `Segoe UI Emoji`，并在解析 `0x1F300..0x1FAFF` 及国旗区 `0x1F1E6..0x1F1FF` 时优先尝试 `Segoe UI Emoji`，再回退到其余字体。
### Prevention
对有明确字体偏好的 Unicode 区间（如彩色 Emoji、Nerd Font 图标），应显式预加载并做区间优先路由，而非依赖全局惰性缓存顺序。

## Lesson: 终端 Ctrl+单击路径解析必须处理全角 2 列宽度映射与 TUI 两行折行
### Problem
点击 AGY 等 TUI 输出的中文文档路径（如 `.doc/评审/EBZP-42...-日志评审.md`）或跨行折行路径时无法打开，且悬停不显示手型光标。
### Root Cause
1. `PATH_TOKEN_REGEX` 仅匹配 ASCII 字符，遇到中文路径立即截断。
2. 鼠标命中的终端列号 `col` 是显示列（中文占 2 列），直接拿去索引 Kotlin `String` 的 UTF-16 字符下标会错位。
3. 长路径在终端右侧自动折行到下一行后，仅扫描单行只能拿到半截路径。
### Solution
扩展 `PATH_TOKEN_REGEX` 支持 Unicode/CJK；新增 `buildDisplayColumnOffsets` 将显示列精确映射到字符下标；新增 `findExistingPathInLines` 支持上下相邻两行拼接尝试及一级子目录回退解析，并透传 `onCanCtrlClickCell` 在 `TerminalView` 中动态切换手型光标。
### Prevention
凡涉及终端行文本与屏幕坐标互转的功能，必须区分显示列宽（wcwidth）与 UTF-16 索引，并考虑终端自动折行场景。

## Lesson: 退出时严禁在 EDT 上串行阻塞等待每个 ConPTY 进程关闭
### Problem
打开 3–4 个保活终端后点击关闭窗口，确认退出后界面会冻结 1.5–2 秒才消失。
### Root Cause
`shutdownAndExit()` 在 EDT 上同步遍历所有会话并调用 `close()`，每个 `ConPtyProcess` 为保证子进程收到 `CTRL_CLOSE_EVENT` 会 `join(500)`，多终端叠加导致主线程长时间无响应。
### Solution
确认退出后立刻在主线程保存配置并隐藏窗口（`window.isVisible = false`），随后在后台守护线程中并行关闭所有 `TerminalSession`（`CountDownLatch` 800ms 总体上限，单终端仍保留 `ClosePseudoConsole` + 500ms 优雅退出），最后结束进程。
### Prevention
桌面应用退出清理 I/O 与子进程时，应先完成轻量持久化并立刻隐藏窗口，再在后台线程并行回收底层句柄。

## Lesson: Kotlin 调用 FFM `ofVoid` 句柄时切勿盲用 `invokeExact`，且 ProGuard 需忽略 `MethodHandle`
### Problem
1. 将 JNI 迁移至 JDK 25 FFM API 后，`FunctionDescriptor.ofVoid(...)` 对应的 `MethodHandle.invokeExact(...)` 在 lambda 末尾表达式处抛出 `WrongMethodTypeException: handle's method type (...)void but found (...)Object`，而用 `asType(Object)` 适配后在普通 `Unit` 语句处又反过来报 `(...)Object but found (...)void`。
2. ProGuard 7.10.0 优化时对所有 `MethodHandle.invokeExact` / `invoke` 报 34 条 `can't find referenced method` 错误导致打包失败。
### Root Cause
1. Kotlin 编译器对 `@PolymorphicSignature` 方法在 lambda 末尾会按 `Object` 返回类型生成调用点，在普通语句位置则按 `void` 生成调用点，导致 `invokeExact` 签名随上下文漂移。
2. ProGuard 不识别 JDK 的 `@PolymorphicSignature` 虚拟方法描述符。
### Solution
1. 所有 `ofVoid` 句柄（均为非热循环的生命周期/写流调用）统一使用 `.invoke(...)`；热循环中的 `Int`/`Boolean` 查询句柄继续使用 `.invokeExact(...) as Int/Boolean` 并配合 `Linker.Option.critical(false)`。
2. 在 `proguard-rules.pro` 中添加 `-dontwarn java.lang.invoke.MethodHandle`，并为 `MethodHandles.lookup().findStatic` 查找的 FFM upcall 方法添加显式 `-keep` 规则。
### Prevention
在 Kotlin 中编写 FFM 代码时：`ofVoid` 一律用 `invoke(...)`，有返回值的热路径用 `invokeExact(...) as T`；接入 ProGuard 时固定添加 `-dontwarn java.lang.invoke.MethodHandle` 并保留所有反射/MethodHandle 查找的 upcall 入口。

## Lesson: Project Leyden `.aot` 缓存不可随 Windows 安装包预分发，必须改为本机首次启动两阶段自训练
### Problem
在 Gradle 打包阶段预先生成 `agentmanager.aot` 并打进 `jpackage` `.exe` 安装包后，用户安装运行发现冷启动无提速，通过 `-Xlog:aot=info` 依次暴露三个校验失败：`runtime/lib/modules` 大小不一致、`app.classpath` 主 JAR 顺位不一致、以及安装器解压后 JAR 修改时间戳（`mtime`）变化导致 `Unable to map shared spaces`。
### Root Cause
JDK 25 Leyden 严格校验运行时 `lib/modules`、classpath 顺位以及每个 JAR 的文件大小与 `mtime`，Windows MSI/EXE 安装器解压 JAR 时会写入新的时间戳，导致构建机预生成的 `.aot` 必然失效且白白增加约 20 MB 安装包体积。
### Solution
放弃构建期预打 `.aot`，新增 `AotCacheManager`：在用户首次启动安装版应用后，后台静默以已安装的 `AgentManagerCompose.exe` 执行 JEP 483 两阶段自训练（`AOTMode=record` 离屏 `--aot-train` → `AOTMode=create` 生成 `app/agentmanager.aot`），再将 `java-options=-XX:AOTCache=$APPDIR/agentmanager.aot` 原子追加至 `AgentManagerCompose.cfg`。实测 100% 零告警命中，启动耗时由 `2023 ms` 降至 `1463 ms`（提速 560 ms / ~28%），安装包体积回落至 ~60 MB。
### Prevention
凡面向 `jpackage` 桌面安装包的 Project Leyden AOT 缓存，一律在目标机安装目录通过两阶段 `AOTMode=record` + `AOTMode=create` 原地自训练（且避免 `-XX:AOTCache` 与 `-XX:AOTMode=record` 同时传入），并用 `-Xlog:aot=info` 实测验证零警告命中。

## Lesson: 多核桌面上 G1GC 默认工作线程队列会白吃 ~80 MB 原生内存（且 ZGC 在任务管理器存在统计盲区）
### Problem
从 ZGC 切换到 G1GC 后，尽管 Java 堆仅使用 28–36 MB，Windows 任务管理器显示的「内存」（`Working Set - Private`）却从 ~220 MB 涨至 ~290 MB（带终端子进程显示 322 MB）。
### Root Cause
1. `NativeMemoryTracking=summary` 实测暴露：在 32 逻辑线程桌面上，G1GC 默认按服务器规格拉起 `ParallelGCThreads=23`、`G1ConcRefinementThreads=23`、`ConcGCThreads=6`、`CICompilerCount=15`，仅 G1GC 线程任务窃取队列与位图就 `malloc` 占用 `82,168 KB`（80.2 MB）私有内存。
2. Windows 下 ZGC 使用 `CreateFileMapping`（`Mapped` 共享节）分配 Java 堆，任务管理器的 `Private Working Set` 完全漏算 ZGC 堆（ZGC 看似 230 MB，实测 `Total Working Set` 高达 413 MB）；而 G1GC 使用 `VirtualAlloc(MEM_PRIVATE)` 全额计入任务管理器。
### Solution
按桌面端规格配置 `-Xms24m -Xmx384m -XX:ParallelGCThreads=2 -XX:ConcGCThreads=1 -XX:G1ConcRefinementThreads=2 -XX:CICompilerCount=3 -XX:ReservedCodeCacheSize=96m`，保留默认并发定期回收（避免 `-XX:-G1PeriodicGCInvokesConcurrent` 引入周期性 STW 掉帧）。实测 GC 元数据立减 ~43 MB，任务管理器私有工作集回落至 ~225 MB，真实总物理内存降至 ~294 MB（比 ZGC 省 ~120 MB）。
### Prevention
桌面客户端使用 G1GC 时必须显式限制 `ParallelGCThreads` / `ConcGCThreads` / `G1ConcRefinementThreads` / `CICompilerCount` 与 `-Xms`，切勿依赖面向高核数服务器的默认线程启发式；评估内存时同时核对 NMT、`Private Working Set` 与 `Total Working Set`。
### Problem
1. Compose Desktop 应用在 `--aot-train` 模式下仅调用 `exitApplication()` 后进程并未立即退出，导致 `generateReleaseAotCache` 任务挂起超时。
2. Windows `IFileOpenDialog`（`COINIT_APARTMENTTHREADED`）若运行在虚拟线程上，跨阻塞点切换载体 OS 线程会破坏 COM STA 线程亲和性。
### Root Cause
1. Compose `exitApplication()` 仅退出主组合循环，AWT/Skiko 后台线程可能延缓 JVM 进程自然终止，而 Leyden 依赖 JVM 正常退出触发 AOT 缓存落盘。
2. COM STA 强绑定 OS 线程，虚拟线程的 M:N 调度会打破单线程套间约束。
### Solution
1. `--aot-train` 完成首帧渲染与资源关闭后显式调用 `kotlin.system.exitProcess(0)`，同时在 Gradle 训练任务中增加 90 秒 `waitFor` 超时保护。
2. 仅将 `HookServer` 与 `GitRepositoryMonitor` 迁至虚拟线程，`Win32DialogNative.pickFolderAsync` 保持使用平台守护线程。
### Prevention
任何自动化 Leyden 训练入口均应以 `exitProcess(0)` 收尾并配构建超时；凡涉及 Windows COM STA 或线程局部原生句柄的逻辑一律使用平台线程。
