package com.agentmanager.service

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Project Leyden（JEP 483 / 515）本机自训练 AOT 缓存管理器。
 *
 * 原因：JDK 25 Leyden 严格校验 `runtime/lib/modules` 与全部 JAR 的文件大小及修改时间戳（mtime），
 * 随安装包预生成的 `.aot` 在安装解压后 mtime 变化会被拒绝。
 * 本管理器在用户首次启动安装版应用后，于后台静默执行两阶段自训练（`AOTMode=record` → `AOTMode=create`），
 * 生成与当前安装目录逐字节/逐时间戳完全匹配的 `agentmanager.aot` 并自动写入 `AgentManagerCompose.cfg`，
 * 第 2 次及以后启动即可 100% 命中 Leyden AOT 缓存。
 */
object AotCacheManager {
    private val started = AtomicBoolean(false)
    private const val AOT_FILE_NAME = "agentmanager.aot"
    private const val AOT_CFG_OPTION = "java-options=-XX:AOTCache=\$APPDIR/$AOT_FILE_NAME"

    fun ensureAotCacheAsync() {
        if (!started.compareAndSet(false, true)) return
        val exePathStr = System.getProperty("jpackage.app-path") ?: return
        val exePath = runCatching { Paths.get(exePathStr).toAbsolutePath().normalize() }.getOrNull() ?: return
        if (!Files.isRegularFile(exePath)) return

        val appDir = exePath.parent?.resolve("app") ?: return
        val cfgFile = appDir.resolve("AgentManagerCompose.cfg")
        val aotFile = appDir.resolve(AOT_FILE_NAME)
        if (!Files.isRegularFile(cfgFile) || !Files.isWritable(appDir)) return

        // 已有有效 AOT 缓存且 cfg 已配置时直接跳过（零开销）
        val cfgLines = runCatching { Files.readAllLines(cfgFile, StandardCharsets.UTF_8) }.getOrNull() ?: return
        val hasCfgOption = cfgLines.any { it.trim() == AOT_CFG_OPTION }
        if (hasCfgOption && Files.isRegularFile(aotFile) && runCatching { Files.size(aotFile) }.getOrDefault(0L) > 1_000_000L) {
            return
        }

        Thread.ofVirtual().name("agentmanager-aot-trainer").start {
            runCatching {
                // 等待主窗口完成启动动画后再静默后台训练，不抢占首帧资源
                Thread.sleep(2500L)
                trainAndEnable(exePath, cfgFile, aotFile)
            }
        }
    }

    private fun trainAndEnable(exePath: Path, cfgFile: Path, aotFile: Path) {
        val originalLines = Files.readAllLines(cfgFile, StandardCharsets.UTF_8)
        val cleanLines = originalLines.filterNot { it.contains("-XX:AOTCache") }
        if (cleanLines.size != originalLines.size) {
            writeAtomic(cfgFile, cleanLines)
        }

        val confFile = Files.createTempFile("agentmanager-", ".aotconf")
        val tempAotFile = aotFile.resolveSibling("$AOT_FILE_NAME.tmp")
        try {
            Files.deleteIfExists(confFile)
            Files.deleteIfExists(tempAotFile)

            // Step 1: AOTMode=record（静默离屏窗口完成真实类加载与方法 Profile 采集）
            val p1 = ProcessBuilder(exePath.toString(), "--aot-train")
                .apply {
                    environment()["JAVA_TOOL_OPTIONS"] = "-XX:AOTMode=record -XX:AOTConfiguration=${confFile.toAbsolutePath()}"
                }
                .redirectErrorStream(true)
                .start()
            val ok1 = p1.waitFor(45, TimeUnit.SECONDS)
            if (!ok1) {
                p1.destroyForcibly()
                return
            }
            if (p1.exitValue() != 0 || !Files.isRegularFile(confFile) || Files.size(confFile) < 100_000L) {
                return
            }

            // Step 2: AOTMode=create（纯 VM 内部组装缓存，不弹窗口，写入临时文件后原子替换）
            val p2 = ProcessBuilder(exePath.toString())
                .apply {
                    environment()["JAVA_TOOL_OPTIONS"] =
                        "-XX:AOTMode=create -XX:AOTConfiguration=${confFile.toAbsolutePath()} -XX:AOTCache=${tempAotFile.toAbsolutePath()}"
                }
                .redirectErrorStream(true)
                .start()
            val ok2 = p2.waitFor(60, TimeUnit.SECONDS)
            if (!ok2) {
                p2.destroyForcibly()
                return
            }
            if (p2.exitValue() != 0 || !Files.isRegularFile(tempAotFile) || Files.size(tempAotFile) < 1_000_000L) {
                return
            }

            Files.move(tempAotFile, aotFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            writeAtomic(cfgFile, cleanLines + AOT_CFG_OPTION)
        } finally {
            runCatching { Files.deleteIfExists(confFile) }
            runCatching { Files.deleteIfExists(tempAotFile) }
        }
    }

    private fun writeAtomic(target: Path, lines: List<String>) {
        val tmp = target.resolveSibling("${target.fileName}.tmp")
        Files.write(tmp, lines, StandardCharsets.UTF_8)
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
