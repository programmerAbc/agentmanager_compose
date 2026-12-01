package com.winterm.nativebridge

import java.lang.foreign.Arena
import java.lang.foreign.SymbolLookup
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * 原生 DLL 加载器：按依赖顺序从 classpath 解压并加载 `OpenConsole.exe`、`conpty.dll` 与 `ghostty-vt.dll`，
 * 通过 JDK 25 FFM `SymbolLookup` 直接供 ConPTY 与 libghostty-vt 调用（零 JNI / 零 `winterm_native.dll`）。
 */
object NativeLoader {
    @Volatile
    private var loaded = false

    @Volatile
    private var _conptyLookup: SymbolLookup? = null

    @Volatile
    private var _ghosttyLookup: SymbolLookup? = null

    val conptyLookup: SymbolLookup
        get() {
            ensureLoaded()
            return _conptyLookup ?: error("conpty.dll SymbolLookup not initialized")
        }

    val ghosttyLookup: SymbolLookup
        get() {
            ensureLoaded()
            return _ghosttyLookup ?: error("ghostty-vt.dll SymbolLookup not initialized")
        }

    fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val tempDir = Files.createTempDirectory("winterm-native-")
            tempDir.toFile().deleteOnExit()

            // 解压微软官方 OpenConsole.exe + conpty.dll（同一目录，conpty.dll 自动拉起同目录 OpenConsole.exe）
            extractResource("/win32-x86-64/OpenConsole.exe", tempDir.resolve("OpenConsole.exe"))
            val conptyDll = extractResource("/win32-x86-64/conpty.dll", tempDir.resolve("conpty.dll"))
            val ghosttyDll = extractResource("/win32-x86-64/ghostty-vt.dll", tempDir.resolve("ghostty-vt.dll"))

            _conptyLookup = SymbolLookup.libraryLookup(conptyDll.toAbsolutePath(), Arena.global())
            _ghosttyLookup = SymbolLookup.libraryLookup(ghosttyDll.toAbsolutePath(), Arena.global())
            loaded = true
        }
    }

    private fun extractResource(resourcePath: String, target: Path): Path {
        val stream = NativeLoader::class.java.getResourceAsStream(resourcePath)
            ?: error("Missing native library resource: $resourcePath")
        stream.use { input ->
            Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING)
        }
        target.toFile().deleteOnExit()
        return target
    }
}
