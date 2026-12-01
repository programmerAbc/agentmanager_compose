package com.agentmanager.data

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * 独立数据目录管理：%APPDATA%\AgentManagerCompose\
 * 与原 Electron 版 %APPDATA%\AgentManager\ 完全隔离。
 */
class AppPaths(val dataDir: Path = defaultDataDir()) {
    val dbFile: Path = dataDir.resolve("agentmanager.db")
    val settingsFile: Path = dataDir.resolve("settings.json")
    val agentHooksDir: Path = dataDir.resolve("agent-hooks")
    val logsDir: Path = dataDir.resolve("logs")
    val mainLogFile: Path = logsDir.resolve("main.log")

    fun ensureDirectories() {
        Files.createDirectories(dataDir)
        Files.createDirectories(agentHooksDir)
        Files.createDirectories(logsDir)
    }

    fun clearAgentHooks() {
        if (!Files.exists(agentHooksDir)) return
        Files.list(agentHooksDir).use { stream ->
            stream.forEach { path ->
                runCatching { Files.deleteIfExists(path) }
            }
        }
    }

    companion object {
        const val APP_NAME = "AgentManager Compose"
        const val APP_VERSION = "2.0.11"

        fun defaultDataDir(): Path {
            val override = System.getenv("AGENTMANAGER_COMPOSE_DATA_DIR")
            if (!override.isNullOrBlank()) {
                return Paths.get(override)
            }
            val appData = System.getenv("APPDATA")
            return if (!appData.isNullOrBlank()) {
                Paths.get(appData, "AgentManagerCompose")
            } else {
                Paths.get(System.getProperty("user.home"), ".agentmanager-compose")
            }
        }
    }
}
