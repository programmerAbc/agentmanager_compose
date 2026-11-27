# AgentManager Compose

基于 **Compose Multiplatform Desktop + Skia GPU + `libghostty-vt` + `OpenConsole` ConPTY + 纯 JNI 零拷贝桥接** 复刻的 Windows 桌面项目终端管理器（对标 Electron 版 AgentManager 1.9.2）。

## 架构概览
- `:winterm-core`：复用的高性能终端内核与 Skia 渲染组件（支持自定义环境块注入、中文 IME 光标跟随、24-bit TrueColor、`DEC 2026` 同步输出、矢量方块/制表符）。
- `:app`：AgentManager 业务与 MD3 Expressive UI（SQLite 项目存储、保活终端、活跃/收藏/项目三分组、模糊搜索、Claude/Codex/AGY 启动与 Hook 状态机、Git 第一层子仓库分支与未提交指示器面板）。

## 数据目录
独立存放于 `%APPDATA%\AgentManagerCompose\`，与原 Electron 版互不干扰。

## 常用命令
```powershell
# 运行单元测试
.\gradlew.bat test

# 开发模式运行
.\gradlew.bat :app:run

# 构建发布版独立可执行程序
.\gradlew.bat :app:createReleaseDistributable
```

文档见 [docs/spec.md](docs/spec.md) 与 [docs/architecture.md](docs/architecture.md)。
