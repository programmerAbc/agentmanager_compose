## Completed
- 2026-11-27：完成 **AgentManager Compose**（对标 Electron 版 `AgentManager 1.9.2` 全量功能）的架构搭建、核心复刻与测试验证：
  - **`:winterm-core` 终端引擎模块**：完整复用 `E:\develop\workspace\jetpackcomposeterminal`（`libghostty-vt 1.0.2` + `OpenConsole.exe` ConPTY + Skia DirectWrite GPU 渲染），并扩展 `conpty_jni.c` 新增 `nativeStartWithEnv`（支持 `CREATE_UNICODE_ENVIRONMENT` 自定义环境块），用 MSVC x64 重编 `winterm_native.dll`；增强 `TerminalSession` / `TerminalRenderer` / `TerminalView` 支持 `onUserInput`（排除鼠标上报）、行高、光标样式（竖线/下划线/方块）、`Shift/Ctrl/Alt+Enter` win32-input-mode 换行序列 + Esc 防吞保护、`Ctrl+单击` 链接/本机文件回调。
  - **数据层（独立目录 `%APPDATA%\AgentManagerCompose\`）**：`AppPaths`、`ProjectStore`（SQLite JDBC，WAL 模式，schema v2，损坏自动备份恢复）、`SettingsStore`（原子写 `settings.json` + 限幅校验）。
  - **核心服务层**：`ShellDetector`（auto / pwsh / powershell / cmd / gitbash 检测与父 Claude 环境变量剥离）、`HookServer`（JDK `HttpServer` `127.0.0.1:0` + 随机 token，兼容 Claude `--settings`、Codex 12 hooks TOML + `try/finally`/`&`/`;`、AGY `AGENT_DESK_AGY_URL` 门控）、`AgyPluginManager`（`~/.gemini/config/plugins/agentmanager/`）、`AgentStatusTracker`（含 M20 非导航键处理）、`TerminalSessionManager`（每项目保活终端）、`GitRepositoryMonitor`（仅第一层子目录 + 根仓库、`--no-optional-locks status --porcelain=v1 -z` 无 `trim` 解析、`WatchService` + 5s/30s 兜底）、`LinkOpener`（安全打开链接/文件、禁止 UNC、可执行文件仅资源管理器定位）。
  - **MD3 Expressive 旗舰视觉 + 主题同步原生 Windows 11 标题栏**：全面升级桌面排版与控件尺寸比例（默认窗口 1380×880、侧栏 272dp、FAB 48dp、TopBar 64dp、字号 13.5–21sp）；保留原生 Windows 11 标题栏（完整支持贴靠布局/分屏/系统菜单），通过 `win32_dialog_jni.c` 的 `DWMWA_USE_IMMERSIVE_DARK_MODE` / `DWMWA_CAPTION_COLOR` / `DWMWA_TEXT_COLOR` / `DWMWA_BORDER_COLOR` 让原生标题栏背景色、标题文字色、窗口边框色及自定义 `>_` 矢量窗口图标全部实时跟随 MD3 主题色；GPU 极光氛围背景 + 顶部高光描边毛玻璃卡片 + 弹窗打开时主界面实时 Skia `Modifier.blur(14.dp)` 高斯模糊 + 按钮按压圆角形变/回弹、分组箭头弹簧旋转、Git 面板弹簧展开、顶部栏 `AnimatedContent` 切换与 1:1 对齐 MD3 官网的 `ContainedLoadingIndicator`（`primaryContainer` 圆底 + 6 种饱满有机几何体含真圆角五边形与果冻弹簧形变）。
  - **六幕电影级共享元素启动转场与极光涟漪揭幕**：`SplashChoreographyOverlay` 完整实现 1:1 确认稿编排（Logo 淡入 → 上抬 + 进度条浮现 → 后台并行预热 Skia 多档 Blur PSO / SkSL / WinTerm 原生 DLL / Shell / DirectWrite 字体缓存 → 单条三次贝塞尔曲线一气呵成向下兜弧飞入左上角真实 Logo 坐标并连续形变 → 落位压缩微振聚能 → 弹性挣开引爆宽幅四色极光涟漪 + `BlendMode.DstIn` / `DstOut` 羽化圆形揭幕主界面；优化 Act 6 扩散曲线 `revealWaveEase`、初始亮度 `0.58→0.96` 与 `16dp→maxR` 半径起步，确保光环肉眼可见地从左上角 Logo 边缘诞生并扫过全屏）。原型留档于 `docs/design/splash-transition.html`。
  - **零 Swing 原生 UI 组件**：在 `win32_dialog_jni.c` 中实现纯 Win32 COM `IFileOpenDialog (FOS_PICKFOLDERS)` 并经 `Win32DialogNative.pickFolderAsync` 在独立 STA 线程弹出 Windows 11 原生文件夹选择器，彻底替换 `JFileChooser`，消除卡顿与 Swing 视觉割裂。

## In Progress
- 无（M0–M5 编码与自动化单元测试已全部完成）。

## Next Steps
- 用户可运行 `.\gradlew.bat :app:run` 进行实机桌面界面与真实 `claude` / `codex` / `agy` 交互验收。
- 如需打包独立 Windows 可执行程序或安装包，运行 `.\gradlew.bat :app:createReleaseDistributable` 或 `.\gradlew.bat :app:packageExe`。

## Risks
- 尚未启动 GUI 实机交互验收（未运行 `:app:run`）；实机高 DPI 布局、真实中文输入法及真实 `claude`/`codex`/`agy` 联调待用户启动确认。
- 修改 `winterm-core/native/jni/*.c` 后需执行 `cmd.exe /c winterm-core\native\jni\build_jni.bat` 刷新 DLL。

## Changed Files
- 根配置与文档：`settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `proguard-rules.pro`, `.gitignore`, `README.md`, `docs/spec.md`, `docs/architecture.md`, `plans.md`, `handoff.md`, `lessons.md`
- `:winterm-core`：`build.gradle.kts`, `native/jni/*`, `src/main/resources/win32-x86-64/*`, `src/main/kotlin/com/winterm/**`, `src/test/kotlin/com/winterm/pty/ConPtyEnvTest.kt`
- `:app`：`build.gradle.kts`, `src/main/kotlin/com/agentmanager/**`, `src/test/kotlin/com/agentmanager/**`

## Verification
- `cmd.exe /c winterm-core\native\jni\build_jni.bat`：**通过**（MSVC x64 零警告编译 `winterm_native.dll`）。
- `.\gradlew.bat test --rerun-tasks`：**通过**（`:winterm-core:test` 与 `:app:test` 全绿，包含 `ConPtyEnvTest` 真实 ConPTY 自定义环境变量块透传、`FuzzyMatcherTest`、`ActiveListTest`、`AgentStatusTrackerTest`、`GitRepositoryMonitorTest`、`StorageTest`）。
- `.\gradlew.bat :app:createReleaseDistributable`：**通过**（ProGuard 7.6.1 优化 + jpackage 打包，产出 `app\build\compose\binaries\main-release\app\AgentManagerCompose\AgentManagerCompose.exe`）。
- `.\gradlew.bat :app:packageReleaseExe`：**通过**（产出 Windows 安装包 `AgentManagerCompose-1.9.7.exe` 并拷贝至 `D:\agnent_manager_release\AgentManagerCompose-1.9.7.exe`，含 Emoji 统一优先走彩色 `Segoe UI Emoji`、MD3 `ContainedLoadingIndicator` 无跳变连续弹簧形变、终端失焦同步释放 IME 与隐藏光标、侧栏/Git 搜索框 `hasFocus` 焦点隔离、Compose 原生 `Modifier.dragAndDropTarget` 文件拖入路径输入、`0x0A` 换行修复）。

## Resume Context
AgentManager Compose 已完成对标 Electron 1.9.2 的全量代码实现与单元/JNI 集成测试。下一步可直接运行 `.\gradlew.bat :app:run` 实机体验，或根据实际使用反馈做细节微调与打包。
