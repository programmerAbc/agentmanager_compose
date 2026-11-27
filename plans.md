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
  - 后续可按需执行 `.\gradlew.bat :app:run` 实机交互验收或 `.\gradlew.bat :app:createReleaseDistributable` 打包分发版。
