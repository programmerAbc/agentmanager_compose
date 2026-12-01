# Plans — AgentManager Compose

## 目标
使用 Compose Multiplatform Desktop + `:winterm-core`（`libghostty-vt` + `OpenConsole` ConPTY）按阶段完整复刻 `AgentManager` 1.9.2。

## 里程碑

- [x] **M0：工程脚手架与文档初始化**
  - 初始化 5 份项目知识文档、Gradle 多模块结构（`:winterm-core` + `:app`）、JDK 21 与 ProGuard 配置。
- [x] **M1：嵌入 `:winterm-core` 与核心项目管理 + 保活终端**
  - 迁入 `jetpackcomposeterminal` 核心代码与 4 个原生库；扩展 `conpty_jni.c` 支持 `CREATE_UNICODE_ENVIRONMENT` 并重编 `winterm_native.dll`。
  - 实现 `AppPaths`、`ProjectStore`（SQLite）、`SettingsStore`（原子 JSON）、`ShellDetector`、`TerminalSessionManager`。
  - 实现主窗口骨架：左侧项目列表（添加/重命名/移除/在资源管理器中打开/复制路径/拖拽宽度）、顶部栏（标题/结束终端）、右侧保活终端与未启动面板、退出确认。
- [x] **M2：侧栏全功能 + MD3 Expressive 主题 + 设置页 + 终端增强**
  - 实现 `FuzzyMatcher`、`ActiveList`、收藏/项目/活跃三分组、分组折叠、键盘导航与 `Ctrl+Shift+F`。
  - 实现 MD3 Expressive 动态配色（种子色暗色 / `#FFFFFF` 浅色 / `#000000` 纯黑）与终端配色映射。
  - 实现设置对话框（终端字体/字号/行高/光标/默认 Shell、主题色、AI 助手命令、关于对话框）。
  - 终端增强：行高、光标样式、`Shift/Ctrl/Alt+Enter` 换行序列 + Esc 修复、`Ctrl+单击` 打开链接/本机文件、`Ctrl+=/-/0` 全局字号。
- [x] **M3：AI 助手启动与工作状态（Claude / Codex / AGY）**
  - 实现 `HookServer`、`AgyPluginManager`、`AgentStatusTracker`（含 M20 非导航按键处理）。
  - 接入顶部栏/未启动面板/右键菜单启动按钮、侧栏状态图形、顶部栏状态标签与 MD3 形状变换动画。
- [x] **M4：Git 子仓库分支与未提交文件面板**
  - 实现 `GitRepositoryMonitor`（仅第一层 + 根仓库、worktree/submodule、`--no-optional-locks` porcelain 解析、`WatchService` + 5s/30s 兜底）。
  - 实现 `GitRepositoriesPanel`（可收起右栏 / ≤1100px 浮层、搜索、分支复制、`● N`/`✓`/`—` 徽标与明细提示、状态栏汇总）。
- [x] **M5：验证与单元测试**
  - 完成 `ConPtyEnvTest`、`FuzzyMatcherTest`、`ActiveListTest`、`AgentStatusTrackerTest`、`GitRepositoryMonitorTest`、`StorageTest`。
- [x] **v1.9.3–v2.0.7：实机打磨、视觉旗舰化与性能优化**
  - 已完成实机日常使用验证、Electron 77 个项目只读导入，并持续迭代发布至 `v2.0.7`（`D:\agnent_manager_release\AgentManagerCompose-2.0.7.exe`）：
    - 终端：`Shift/Ctrl/Alt+Enter` 改发 `0x0A`、原生 `Modifier.dragAndDropTarget` 文件拖放、搜索框/终端焦点与 IME 同步仲裁、`Segoe UI Emoji` 彩色 Emoji 稳定渲染、`Ctrl+单击` 中文/两行折行/一级子目录路径解析与手型光标。
    - 视觉与交互：六幕启动转场 Act 6 极光涟漪优化、官方 6 形态 MD3 `ContainedLoadingIndicator`、Gemini 流动极光（$C^\infty$ 解析波浪 + IGN 抖动 + 5 项持久化滑块）、Fluent Reveal 指针动态打光（含设置开关）、无回弹分组手风琴、MD3 右键菜单、侧栏与 Git 垂直滚动条、自定义极光 `>_` 图标；Liquid Glass 试验后按偏好回退为高光描边毛玻璃。
    - 性能：启动异步并行初始化（SQLite / `HookServer`）、0ms 体感退出 + 后台并行优雅关闭 ConPTY、ZGC 内存归还（`-XX:SoftMaxHeapSize=160m -XX:ZUncommitDelay=15`）。
- [x] **M6：运行时升级至 JBR 25 LTS + 100% FFM API + 原生自定义标题栏 + Leyden AOT + 虚拟线程（`v2.0.8`）**
  - 升级 Gradle Wrapper 至 `9.9.3`，将构建与打包运行时切换至 `D:\develop\jdk\jbrsdk-25.0.5.1-windows-x64-b635.102`，依赖全面升至最新稳定版（Kotlin `2.4.21` 原生 `JVM_25` 字节码、Compose Multiplatform `1.12.2`、Coroutines `1.11.0`、Serialization `1.13.0`、SQLite JDBC `3.54.1.0`、JUnit `6.1.3`、ProGuard `7.10.0`）。
  - JVM 参数启用 `-XX:+UseCompactObjectHeaders`（JEP 519）、清理已废弃 `-XX:+ZGenerational`（JEP 490 分代 ZGC 默认成熟）、补充 `--enable-native-access=ALL-UNNAMED`（JEP 472）。
  - 100% 完成 JNI → FFM API（JEP 454）迁移：`Win32DialogNative`、`ConPtyNative`、`GhosttyNative` 全部改为纯 Kotlin + `java.lang.foreign.*`（含 `Linker.Option.critical(false)` 与 `upcallStub`），彻底删除 `winterm_native.dll` 与全部 C/JNI 源文件。
  - 接入 `com.jetbrains:jbr-api:1.5.0` 实现 JBR 25 原生自定义标题栏（`JbrCustomTitleBar.kt`），与流动极光背景无缝融合并保留 Win11 原生圆角/阴影/Aero Snap/Snap Layouts。
  - 接入 Project Leyden AOT 缓存自动训练流水线（`--aot-train` + `generateReleaseAotCache` → 51.5 MB `agentmanager.aot`）及无 Pinning 虚拟线程（`HookServer`、`GitRepositoryMonitor`），成功产出 `D:\agnent_manager_release\AgentManagerCompose-2.0.8.exe`（81.26 MB）。
