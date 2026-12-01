package com.winterm.nativebridge

import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle
import java.nio.charset.StandardCharsets

/**
 * Windows 原生 Win32/DWM/COM IFileOpenDialog（FOS_PICKFOLDERS）桥接，
 * 使用 JDK 25 FFM API（`java.lang.foreign`）直连 `user32.dll`、`dwmapi.dll`、`ole32.dll`，
 * 零 JNI / 零 C 代码依赖。
 */
object Win32DialogNative {
    private const val DWMWA_USE_IMMERSIVE_DARK_MODE = 20
    private const val DWMWA_BORDER_COLOR = 34
    private const val DWMWA_CAPTION_COLOR = 35
    private const val DWMWA_TEXT_COLOR = 36

    private const val COINIT_APARTMENTTHREADED = 0x2
    private const val COINIT_DISABLE_OLE1DDE = 0x4
    private const val CLSCTX_INPROC_SERVER = 0x1
    private const val RPC_E_CHANGED_MODE = 0x80010106.toInt()

    private const val FOS_PICKFOLDERS = 0x20
    private const val FOS_FORCEFILESYSTEM = 0x40
    private const val FOS_PATHMUSTEXIST = 0x800
    private const val SIGDN_FILESYSPATH = 0x80058000.toInt()

    private val linker: Linker = Linker.nativeLinker()

    private val user32: SymbolLookup by lazy {
        SymbolLookup.libraryLookup("user32.dll", Arena.global())
    }
    private val dwmapi: SymbolLookup by lazy {
        SymbolLookup.libraryLookup("dwmapi.dll", Arena.global())
    }
    private val ole32: SymbolLookup by lazy {
        SymbolLookup.libraryLookup("ole32.dll", Arena.global())
    }

    private val getForegroundWindowHandle: MethodHandle by lazy {
        linker.downcallHandle(
            user32.find("GetForegroundWindow").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.ADDRESS),
        )
    }

    private val findWindowWHandle: MethodHandle by lazy {
        linker.downcallHandle(
            user32.find("FindWindowW").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS),
        )
    }

    private val dwmSetWindowAttributeHandle: MethodHandle by lazy {
        linker.downcallHandle(
            dwmapi.find("DwmSetWindowAttribute").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
            ),
        )
    }

    private val coInitializeExHandle: MethodHandle by lazy {
        linker.downcallHandle(
            ole32.find("CoInitializeEx").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT),
        )
    }

    private val coUninitializeHandle: MethodHandle by lazy {
        linker.downcallHandle(
            ole32.find("CoUninitialize").orElseThrow(),
            FunctionDescriptor.ofVoid(),
        )
    }

    private val coCreateInstanceHandle: MethodHandle by lazy {
        linker.downcallHandle(
            ole32.find("CoCreateInstance").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
            ),
        )
    }

    private val coTaskMemFreeHandle: MethodHandle by lazy {
        linker.downcallHandle(
            ole32.find("CoTaskMemFree").orElseThrow(),
            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS),
        )
    }

    // COM vtable downcall templates (first arg is function pointer)
    private val comReleaseHandle: MethodHandle by lazy {
        linker.downcallHandle(FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS))
    }
    private val comShowHandle: MethodHandle by lazy {
        linker.downcallHandle(FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS))
    }
    private val comSetOptionsHandle: MethodHandle by lazy {
        linker.downcallHandle(FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT))
    }
    private val comGetOptionsHandle: MethodHandle by lazy {
        linker.downcallHandle(FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS))
    }
    private val comSetTitleHandle: MethodHandle by lazy {
        linker.downcallHandle(FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS))
    }
    private val comGetResultHandle: MethodHandle by lazy {
        linker.downcallHandle(FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS))
    }
    private val comGetDisplayNameHandle: MethodHandle by lazy {
        linker.downcallHandle(
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
            ),
        )
    }

    // CLSID_FileOpenDialog = {DC1C5A9C-E88A-4DDE-A5A1-60F82A20AEF7}
    private val clsidFileOpenDialog: MemorySegment by lazy {
        allocateGuid(
            Arena.global(),
            0xDC1C5A9C.toInt(),
            0xE88A.toShort(),
            0x4DDE.toShort(),
            byteArrayOf(0xA5.toByte(), 0xA1.toByte(), 0x60, 0xF8.toByte(), 0x2A, 0x20, 0xAE.toByte(), 0xF7.toByte()),
        )
    }

    // IID_IFileOpenDialog = {D57C7288-D4AD-4768-BE02-9D969532D960}
    private val iidFileOpenDialog: MemorySegment by lazy {
        allocateGuid(
            Arena.global(),
            0xD57C7288.toInt(),
            0xD4AD.toShort(),
            0x4768.toShort(),
            byteArrayOf(0xBE.toByte(), 0x02, 0x9D.toByte(), 0x96.toByte(), 0x95.toByte(), 0x32, 0xD9.toByte(), 0x60),
        )
    }

    private fun allocateGuid(
        arena: Arena,
        data1: Int,
        data2: Short,
        data3: Short,
        data4: ByteArray,
    ): MemorySegment {
        val seg = arena.allocate(16L, 4L)
        seg.set(ValueLayout.JAVA_INT_UNALIGNED, 0L, data1)
        seg.set(ValueLayout.JAVA_SHORT_UNALIGNED, 4L, data2)
        seg.set(ValueLayout.JAVA_SHORT_UNALIGNED, 6L, data3)
        MemorySegment.copy(data4, 0, seg, ValueLayout.JAVA_BYTE, 8L, 8)
        return seg
    }

    private fun comVtableEntry(comObj: MemorySegment, slotIndex: Int): MemorySegment {
        val vtablePtr = comObj.reinterpret(8L).get(ValueLayout.ADDRESS, 0L)
        val byteOffset = slotIndex.toLong() * ValueLayout.ADDRESS.byteSize()
        return vtablePtr.reinterpret(byteOffset + ValueLayout.ADDRESS.byteSize())
            .get(ValueLayout.ADDRESS, byteOffset)
    }

    @JvmStatic
    fun nativeGetForegroundWindow(): Long {
        val hwnd = getForegroundWindowHandle.invokeExact() as MemorySegment
        return hwnd.address()
    }

    @JvmStatic
    fun nativeApplyTitleBarTheme(
        windowTitle: String?,
        darkMode: Boolean,
        captionColorBgr: Int,
        textColorBgr: Int,
        borderColorBgr: Int,
    ) {
        Arena.ofConfined().use { arena ->
            var hwnd = MemorySegment.NULL
            if (!windowTitle.isNullOrEmpty()) {
                val wTitle = arena.allocateFrom(windowTitle, StandardCharsets.UTF_16LE)
                hwnd = findWindowWHandle.invokeExact(MemorySegment.NULL, wTitle) as MemorySegment
            }
            if (hwnd.address() == 0L) {
                hwnd = getForegroundWindowHandle.invokeExact() as MemorySegment
            }
            if (hwnd.address() == 0L) return

            val intBuf = arena.allocate(ValueLayout.JAVA_INT)

            intBuf.set(ValueLayout.JAVA_INT, 0L, if (darkMode) 1 else 0)
            dwmSetWindowAttributeHandle.invokeExact(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE, intBuf, 4) as Int

            if (captionColorBgr >= 0) {
                intBuf.set(ValueLayout.JAVA_INT, 0L, captionColorBgr)
                dwmSetWindowAttributeHandle.invokeExact(hwnd, DWMWA_CAPTION_COLOR, intBuf, 4) as Int
            }
            if (textColorBgr >= 0) {
                intBuf.set(ValueLayout.JAVA_INT, 0L, textColorBgr)
                dwmSetWindowAttributeHandle.invokeExact(hwnd, DWMWA_TEXT_COLOR, intBuf, 4) as Int
            }
            if (borderColorBgr >= 0) {
                intBuf.set(ValueLayout.JAVA_INT, 0L, borderColorBgr)
                dwmSetWindowAttributeHandle.invokeExact(hwnd, DWMWA_BORDER_COLOR, intBuf, 4) as Int
            }
        }
    }

    @JvmStatic
    fun nativePickFolder(title: String?, ownerHwnd: Long): String? {
        val hrInit = coInitializeExHandle.invokeExact(
            MemorySegment.NULL,
            COINIT_APARTMENTTHREADED or COINIT_DISABLE_OLE1DDE,
        ) as Int
        val needUninit = hrInit >= 0
        if (hrInit < 0 && hrInit != RPC_E_CHANGED_MODE) {
            return null
        }

        var result: String? = null
        try {
            Arena.ofConfined().use { arena ->
                val ppDialog = arena.allocate(ValueLayout.ADDRESS)
                val hrCreate = coCreateInstanceHandle.invokeExact(
                    clsidFileOpenDialog,
                    MemorySegment.NULL,
                    CLSCTX_INPROC_SERVER,
                    iidFileOpenDialog,
                    ppDialog,
                ) as Int

                val pDialog = if (hrCreate >= 0) ppDialog.get(ValueLayout.ADDRESS, 0L) else MemorySegment.NULL
                if (pDialog.address() != 0L) {
                    try {
                        val pOptions = arena.allocate(ValueLayout.JAVA_INT)
                        val hrGetOpt = comGetOptionsHandle.invokeExact(
                            comVtableEntry(pDialog, 10), // IFileDialog::GetOptions
                            pDialog,
                            pOptions,
                        ) as Int
                        if (hrGetOpt >= 0) {
                            val opts = pOptions.get(ValueLayout.JAVA_INT, 0L)
                            comSetOptionsHandle.invokeExact(
                                comVtableEntry(pDialog, 9), // IFileDialog::SetOptions
                                pDialog,
                                opts or FOS_PICKFOLDERS or FOS_FORCEFILESYSTEM or FOS_PATHMUSTEXIST,
                            ) as Int
                        }

                        if (!title.isNullOrEmpty()) {
                            val wTitle = arena.allocateFrom(title, StandardCharsets.UTF_16LE)
                            comSetTitleHandle.invokeExact(
                                comVtableEntry(pDialog, 17), // IFileDialog::SetTitle
                                pDialog,
                                wTitle,
                            ) as Int
                        }

                        val hwnd = if (ownerHwnd != 0L) {
                            MemorySegment.ofAddress(ownerHwnd)
                        } else {
                            getForegroundWindowHandle.invokeExact() as MemorySegment
                        }

                        val hrShow = comShowHandle.invokeExact(
                            comVtableEntry(pDialog, 3), // IModalWindow::Show
                            pDialog,
                            hwnd,
                        ) as Int
                        if (hrShow >= 0) {
                            val ppItem = arena.allocate(ValueLayout.ADDRESS)
                            val hrResult = comGetResultHandle.invokeExact(
                                comVtableEntry(pDialog, 20), // IFileDialog::GetResult
                                pDialog,
                                ppItem,
                            ) as Int
                            val pItem = if (hrResult >= 0) ppItem.get(ValueLayout.ADDRESS, 0L) else MemorySegment.NULL
                            if (pItem.address() != 0L) {
                                try {
                                    val ppszPath = arena.allocate(ValueLayout.ADDRESS)
                                    val hrName = comGetDisplayNameHandle.invokeExact(
                                        comVtableEntry(pItem, 5), // IShellItem::GetDisplayName
                                        pItem,
                                        SIGDN_FILESYSPATH,
                                        ppszPath,
                                    ) as Int
                                    val pszPath = if (hrName >= 0) ppszPath.get(ValueLayout.ADDRESS, 0L) else MemorySegment.NULL
                                    if (pszPath.address() != 0L) {
                                        try {
                                            result = pszPath.reinterpret(65536L).getString(0L, StandardCharsets.UTF_16LE)
                                        } finally {
                                            coTaskMemFreeHandle.invoke(pszPath)
                                        }
                                    }
                                } finally {
                                    comReleaseHandle.invokeExact(comVtableEntry(pItem, 2), pItem) as Int
                                }
                            }
                        }
                    } finally {
                        comReleaseHandle.invokeExact(comVtableEntry(pDialog, 2), pDialog) as Int
                    }
                }
            }
        } finally {
            if (needUninit) {
                coUninitializeHandle.invoke()
            }
        }
        return result
    }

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
        // COM STA (COINIT_APARTMENTTHREADED) 强绑定 OS 线程，使用平台守护线程而非虚拟线程
        Thread({
            val selected = runCatching { nativePickFolder(title, ownerHwnd) }.getOrNull()
            onResult(selected)
        }, "win32-folder-picker").apply {
            isDaemon = true
            start()
        }
    }
}
