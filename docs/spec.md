# Spec — AgentManager Compose

基于 **Compose Multiplatform Desktop + Skia GPU + `libghostty-vt` + `OpenConsole` ConPTY** 复刻 `AgentManager`（Electron 1.9.2）全部核心功能。

## 1. 隔离与兼容决策
- **独立数据目录**：`%APPDATA%\AgentManagerCompose\`（`agentmanager.db`、`settings.json`、`agent-hooks\`、`logs\main.log`），与原 Electron 版 `%APPDATA%\AgentManager\` 完全隔离，互不干扰。
- **AGY 插件**：按 1.8.1 规范维护 `~/.gemini/config/plugins/agentmanager/`（`plugin.json`、`hooks.json`、`report.cmd`），仅在设置 `AGENT_DESK_AGY_URL` 时上报，不影响手动运行的 `agy` 或 Electron 版。
- **Codex Hooks 环境变量**：沿用 `AGENT_DESK_HOOK_URL` 与 `AGENT_DESK_CODEX_HOOKS` 名称，保持 hook 文本稳定，避免 Codex 重复弹出信任审查。

## 2. 功能规格（对标 1.9.2）

### 2.1 项目管理与保活终端（M1）
- 左侧项目列表 + 右侧每项目保活嵌入式终端（工作目录为 `Project.path`）。
- SQLite（`agentmanager.db`，WAL 模式，schema version 2：`id, name, path, path_key, sort_order, created_at, last_opened_at, starred`），损坏时自动备份 `*.bak-<时间戳>` 并以空库启动。
- 点击项目仅选中，不自动启动终端；在「终端尚未启动」面板点击、或点击「启动终端 / 启动 Claude / 启动 Codex / 启动 AGY」才启动。
- 切换项目时终端在后台继续运行，内容完整保留；「结束终端」终止整棵进程树（Win32 Job Object）并回到未启动状态。
- 右键菜单（MD3 Expressive 16dp 圆角容器、图标、分区头与 34dp 胶囊悬停项）：启动 Claude / 启动 Codex / 启动 AGY / 加星标（取消星标）/ 重命名（`F2`）/ 在资源管理器中打开 / 复制路径 / 结束终端 / 移除项目（应用内确认对话框）。
- 侧栏宽度可拖拽调整（180–400px，默认 272dp）；窗口位置/尺寸/最大化状态持久化；左侧项目列表与右侧 Git 仓库列表均配备可拖拽圆角胶囊垂直滚动条。
- 应用与 Windows 安装包使用自定义多分辨率极光 `>_` 图标（`app-icon.ico`，256/128/64/48/32/16）。
- 退出时若有运行中的终端，弹出确认对话框；确认退出后立即保存设置并隐藏窗口（0ms 体感退出），后台并行关闭全部 PTY 与 Job Object（保留 `ClosePseudoConsole` 优雅退出与上限超时兜底）。

### 2.2 侧栏分组、搜索、主题、视觉效果与设置（M2 & v1.9.3–v2.0.7）
- **三个分组**：
  1. **活跃（Active）**：仅内存，助手进入「工作中 / 等待确认」时加入（新的在前），上限 10 个，满员时移出静默最久的（忙碌优先保留），右键可「移出「活跃」」，搜索时隐藏。
  2. **收藏（Starred）**：加星标的项目移至此处，取消星标回到「项目」原位置；行右侧悬停显示空心星、已星标常显实心星。
  3. **项目（Projects）**：其余项目，按添加顺序排列。
- **分组折叠**：点击分组标题折叠/展开（折叠后仅显示「标题 (数量)」），采用无回弹平滑展开/收起动画（`tween(FastOutSlowInEasing)`），状态持久化至 `settings.json`；搜索时临时全部展开。
- **模糊搜索（`Ctrl+Shift+F`）**：子序列匹配（fzy 打分），多词空格分隔（AND），匹配项目名（权重优先）与侧栏缩写路径目录段（不跨 `\`），高亮命中字符；`↑/↓` 移动、`Enter` 打开、`Esc` 清空/返回终端；搜索框获焦时自动释放终端焦点与 IME，防止拼音组合态串入终端。
- **MD3 Expressive 主题与视觉动效**：
  - 由 `themeSeed`（默认 `#D97757` Claude 橙）生成暗色动态配色；`#FFFFFF` 为白色单色浅色主题（含浅色终端 ANSI 16 色）；`#000000` 为纯黑单色深色主题；原生 Windows 11 标题栏与边框实时同步主题色。
  - **六幕共享元素启动转场**：保留完整六幕转场与左上角 Logo 极光涟漪揭幕（不提供跳过开关）。
  - **Gemini 思考态流动极光帷幕背景**：基于 SkSL 4-octave $C^\infty$ 解析旋转波浪湍流 + 三角形 IGN 抖动，设置页提供 5 个持久化调参滑块（起伏幅度 `auroraUndulate`、帷幕柔化 `auroraCurtain`、纵深层次 `auroraDepth`、亮度强度 `auroraIntensity`、流动速度 `auroraSpeed`）。
  - **Fluent Design 指针动态打光（Reveal Highlight）**：鼠标在按钮、侧栏项目/搜索/设置与 Git 卡片/搜索框附近移动时显示近邻边框光斑与悬停表面微光，设置页提供持久化开关（`pointerRevealEnabled`）。
  - **毛玻璃容器**：保持顶部高光描边毛玻璃卡片风格（`GlassContainer`），弹窗打开时主界面实时高斯模糊。
- **设置页（`Ctrl+,`）**：默认终端（自动 / PowerShell 7 / Windows PowerShell / 命令提示符 / Git Bash，列出本机检测状态）、终端字体（本机等宽字体，默认 `Maple Mono NF CN` 回退 `Cascadia Mono` / `Consolas`，彩色 Emoji 优先使用 `Segoe UI Emoji`）、字号（8–32，默认 14，`Ctrl+=/-/0` 全局调节）、行高（1.0–1.6）、光标样式（竖线 / 下划线 / 方块）、主题色预设与自定义、极光 5 项参数滑块、指针动态打光开关、Claude / Codex / AGY 启动命令、关于（版本与打开数据/日志目录）。
- **终端增强**：
  - `Shift+Enter` / `Ctrl+Enter` / `Alt+Enter` 统一发送 `0x0A`（`\n`），兼容内置 `OpenConsole.exe` 下的 Claude Code / Codex / PSReadLine 换行。
  - 支持从资源管理器拖拽文件到终端自动输入格式化路径（带拖入高亮边框反馈）。
  - `Ctrl+单击` 打开 URL 与本机存在的文件路径（支持中文/Unicode 路径、全角字符 2 列显示宽度映射、TUI 两行自动折行路径拼接、一级子目录回退解析、悬停手型光标；可执行文件仅在资源管理器中定位）。

### 2.3 AI 助手启动与工作状态（M3）
- 本地 HTTP `HookServer` 监听 `127.0.0.1:0` + 随机 token。
- **Claude**：生成会话级 `agent-hooks/<sessionId>.json`，启动命令追加 `--settings "<文件>"`，不修改 `~/.claude/settings.json`。
- **Codex**：注入 12 个生命周期 hooks 至 `AGENT_DESK_CODEX_HOOKS` 与 `AGENT_DESK_HOOK_URL`，按 shell 家族（PowerShell `try/finally`、cmd `&`、bash `;`）串联退出上报。
- **AGY**：维护 `~/.gemini/config/plugins/agentmanager/`（`plugin.json` / `hooks.json` / `report.cmd`），仅在设置 `AGENT_DESK_AGY_URL` 时上报。
- **状态机**：无状态 / 就绪 / 工作中（MD3 形状变换动画）/ 等待确认 / 已完成；「已完成」在切换到项目或终端输入后转就绪；「等待确认」在终端按下非导航键后转工作中（排除鼠标/焦点上报与方向键/Tab/Home/End/PgUp/PgDn）；助手运行时顶部栏隐藏启动按钮仅显示状态标签。

### 2.4 Git 子仓库分支与未提交文件面板（M4）
- 选中项目后，顶部栏「仓库」按钮展开/收起右侧 320px 面板（窗口宽度 ≤ 1100px 时默认收起并以浮层展示）。
- 仅扫描项目根目录（`项目根目录`）和第一层直属子目录，不跟随符号链接/junction，不扫描更深层。
- 显示仓库相对路径、当前分支（支持分离 HEAD 短提交号、尚无提交、worktree/submodule）与未提交文件指示器：`● <数量>`（>999 显示 `999+`，悬停显示已暂存/已修改/未跟踪细分）、`✓`（干净）、`—`（失败/未知）。
- 支持搜索仓库、点击分支胶囊复制分支名、状态栏汇总（`N 个未提交` / `全部已提交`）。
- 监控机制：目录 `WatchService`（监听根目录、第一层目录及实际 gitdir 的 `HEAD`/`index`）+ 5 秒 HEAD/状态校验 + 30 秒发现重扫；面板收起时暂停监控，展开时立即刷新；使用 `git --no-optional-locks status --porcelain=v1 -z --no-renames -unormal` 只读采集。

## 3. 非目标
- 不迁移或修改 Electron 版 `%APPDATA%\AgentManager\` 数据（单次手动只读导入项目清单除外）。
- 不做 Git 写操作（checkout / commit / fetch 等）。
- 不做 AI 仪表板（已在 Electron 1.7.1 撤销）。
- 不引入 Liquid Glass 光学折射玻璃（v2.0.0–v2.0.1 验证后于 v2.0.2 回退，保持清爽高光描边毛玻璃卡片）。
- 不引入任何 Java Swing UI 组件。
