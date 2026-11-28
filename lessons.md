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
