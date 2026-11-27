package com.winterm.nativebridge

/**
 * Windows 原生 COM IFileOpenDialog（FOS_PICKFOLDERS）文件夹选择器，
 * 零外部依赖，在独立 STA 线程弹出系统现代资源管理器对话框，不阻塞 UI 线程。
 */
object Win32DialogNative {
    init {
        NativeLoader.ensureLoaded()
    }

    @JvmStatic external fun nativeGetForegroundWindow(): Long
    @JvmStatic external fun nativeApplyTitleBarTheme(
        windowTitle: String?,
        darkMode: Boolean,
        captionColorBgr: Int,
        textColorBgr: Int,
        borderColorBgr: Int,
    )
    @JvmStatic external fun nativePickFolder(title: String?, ownerHwnd: Long): String?

    private fun rgbToBgr(rgb: Int): Int {
        if (rgb < 0) return -1
        val r = (rgb shr 16) and 0xFF
        val g = (rgb shr 8) and 0xFF
        val b = rgb and 0xFF
        return (b shl 16) or (g shl 8) or r
    }

    fun applyTitleBarTheme(
        windowTitle: String,
        darkMode: Boolean,
        captionRgb: Int,
        textRgb: Int,
        borderRgb: Int = -1,
    ) {
        runCatching {
            nativeApplyTitleBarTheme(
                windowTitle = windowTitle,
                darkMode = darkMode,
                captionColorBgr = rgbToBgr(captionRgb),
                textColorBgr = rgbToBgr(textRgb),
                borderColorBgr = rgbToBgr(borderRgb),
            )
        }
    }

    fun pickFolderAsync(
        title: String = "选择项目目录",
        onResult: (String?) -> Unit,
    ) {
        val ownerHwnd = runCatching { nativeGetForegroundWindow() }.getOrDefault(0L)
        Thread({
            val selected = runCatching { nativePickFolder(title, ownerHwnd) }.getOrNull()
            onResult(selected)
        }, "win32-folder-picker").apply {
            isDaemon = true
            start()
        }
    }
}
