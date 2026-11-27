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
