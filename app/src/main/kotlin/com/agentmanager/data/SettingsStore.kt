package com.agentmanager.data

import com.agentmanager.model.AppSettings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * settings.json 原子读写管理（临时文件 + ATOMIC_MOVE 退避重试 + 损坏备份）。
 */
class SettingsStore(private val file: Path) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    private var cached: AppSettings = loadInternal()

    fun get(): AppSettings = cached

    @Synchronized
    fun update(transform: (AppSettings) -> AppSettings): AppSettings {
        val next = transform(cached).sanitized()
        cached = next
        writeAtomic(next)
        return next
    }

    private fun loadInternal(): AppSettings {
        if (!Files.exists(file)) return AppSettings()
        return try {
            val raw = Files.readString(file, StandardCharsets.UTF_8)
            json.decodeFromString<AppSettings>(raw).sanitized()
        } catch (_: Exception) {
            backupCorrupted()
            AppSettings()
        }
    }

    private fun backupCorrupted() {
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        runCatching {
            Files.move(file, file.resolveSibling("${file.fileName}.bak-$stamp"))
        }
    }

    private fun writeAtomic(settings: AppSettings) {
        Files.createDirectories(file.parent)
        val content = json.encodeToString(settings)
        val tmp = file.resolveSibling("${file.fileName}.tmp-${ProcessHandle.current().pid()}-${System.nanoTime()}")
        Files.writeString(tmp, content, StandardCharsets.UTF_8)
        var lastError: Exception? = null
        for (attempt in 0 until 5) {
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                return
            } catch (e: Exception) {
                lastError = e
                try {
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
                    return
                } catch (e2: Exception) {
                    lastError = e2
                    Thread.sleep(30L * (attempt + 1))
                }
            }
        }
        runCatching { Files.deleteIfExists(tmp) }
        if (lastError != null) {
            System.err.println("Failed to write settings.json: ${lastError.message}")
        }
    }
}
