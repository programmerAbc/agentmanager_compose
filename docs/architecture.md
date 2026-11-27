# Architecture — AgentManager Compose

## 1. 模块划分（Gradle Multi-Module）

```text
agentmanager-compose/
├── :winterm-core                  # 可复用高性能终端引擎（源自 WinTerm Compose v1.0.0）
│   ├── native/jni/                # conpty_jni.c（含自定义环境块）、ghostty_jni.c、build_jni.bat
│   ├── src/main/resources/win32-x86-64/
│   │   ├── OpenConsole.exe        # 微软官方 ConPTY 1.25
│   │   ├── conpty.dll
│   │   ├── ghostty-vt.dll         # 官方 libghostty-vt 1.0.2 (Zig)
│   │   └── winterm_native.dll     # MSVC x64 编译的纯 JNI 桥接
│   └── com.winterm.*              # NativeLoader / ConPtyProcess / GhosttyTerminalEngine / Skia Renderer / TerminalView
└── :app                           # AgentManager Compose 桌面应用
    └── com.agentmanager/
        ├── Main.kt                # 应用入口、窗口生命周期、退出确认、全局快捷键
        ├── model/                 # Project, AppSettings, AgentKind/Status/Event, ShellId, GitSnapshot
        ├── data/                  # AppPaths, ProjectStore (SQLite JDBC), SettingsStore (atomic JSON)
        ├── service/               # ShellDetector, HookServer, AgyPluginManager, AgentLauncher,
        │                          # AgentStatusTracker, TerminalSessionManager, GitRepositoryMonitor, LinkOpener
        └── ui/
            ├── theme/             # MD3 Expressive 动态配色（Dark / Light White / Pure Black）与终端配色映射
            ├── sidebar/           # FuzzyMatcher, ActiveList, Sidebar, 右键菜单, 对话框
            ├── topbar/            # TopBar, AgentStatusBadge（含 MD3 形状变换动画）
            ├── terminal/          # TerminalArea（未启动面板 / 保活终端宿主 / 已退出提示）
            ├── git/               # GitRepositoriesPanel（右栏 / 窄屏浮层）
            └── settings/          # SettingsDialog, AboutDialog
```

## 2. 关键技术决策（What & Why）

1. **嵌入 `:winterm-core` 并扩展 `conpty_jni.c` 支持自定义环境块**
   - *What*：在 `conpty_jni.c` 中新增 `nativeStartWithEnv(cmdLine, workDir, envBlock, cols, rows)`，传入 UTF-16 双 `\0` 结尾环境块并启用 `CREATE_UNICODE_ENVIRONMENT`。
   - *Why*：AgentManager 需要为每个项目终端注入 `TERM`、`COLORTERM`、`FORCE_HYPERLINK=1`、`CHERE_INVOKING=1`、`AGENT_DESK_HOOK_URL`、`AGENT_DESK_CODEX_HOOKS`，并剥离父进程的 `CLAUDECODE` / `NO_COLOR` 等变量。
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
6. **JDK 21 分代 ZGC + Skia GPU**
   - *What*：运行参数启用 `-XX:+UseZGC -XX:+ZGenerational -Xmx512m`。
   - *Why*：多项目并发保活终端输出时保持亚毫秒级 GC 停顿与 400+ FPS 渲染流畅度。
