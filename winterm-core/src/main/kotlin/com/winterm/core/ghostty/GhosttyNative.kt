package com.winterm.core.ghostty

import com.winterm.nativebridge.NativeLoader
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemoryLayout
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * 官方 `libghostty-vt 1.0.2` 纯 JDK 25 FFM API 实现（零 JNI / 零 C 胶水）。
 *
 * 性能与安全特点：
 * - 全部只读查询函数启用 `Linker.Option.critical(false)`，消除渲染热循环 safepoint 切换开销；
 * - 每个终端上下文复用持久化原生 scratch 缓冲区，渲染帧零 `Arena` / 零 `malloc` 分配；
 * - `DirectByteBuffer` 直接通过 `MemorySegment.ofBuffer` 零拷贝读写；
 * - PTY 响应与标题变更回调使用 `Linker.upcallStub` 直接回流至 [GhosttyTerminalEngine]。
 */
internal object GhosttyNative {
    // Matches com.winterm.core.model.CellAttr
    private const val WINTERM_ATTR_BOLD = 1 shl 0
    private const val WINTERM_ATTR_DIM = 1 shl 1
    private const val WINTERM_ATTR_ITALIC = 1 shl 2
    private const val WINTERM_ATTR_UNDERLINE = 1 shl 3
    private const val WINTERM_ATTR_INVERSE = 1 shl 4
    private const val WINTERM_ATTR_HIDDEN = 1 shl 5
    private const val WINTERM_ATTR_STRIKETHROUGH = 1 shl 6
    private const val WINTERM_ATTR_CURLY_UL = 1 shl 7
    private const val WINTERM_ATTR_WIDE_LEAD = 1 shl 8
    private const val WINTERM_ATTR_WIDE_CONT = 1 shl 9
    private const val WINTERM_ATTR_HAS_GRAPHEME = 1 shl 10

    // GhosttyResult
    private const val GHOSTTY_SUCCESS = 0

    // GhosttyTerminalOption
    private const val GHOSTTY_TERMINAL_OPT_USERDATA = 1
    private const val GHOSTTY_TERMINAL_OPT_WRITE_PTY = 2
    private const val GHOSTTY_TERMINAL_OPT_TITLE_CHANGED = 6
    private const val GHOSTTY_TERMINAL_OPT_COLOR_FOREGROUND = 12
    private const val GHOSTTY_TERMINAL_OPT_COLOR_BACKGROUND = 13
    private const val GHOSTTY_TERMINAL_OPT_SCROLLBACK_MAX_BYTES = 28
    private const val GHOSTTY_TERMINAL_OPT_SCROLLBACK_MAX_LINES = 29
    private const val GHOSTTY_TERMINAL_OPT_RESIZE_PULL_SCROLLBACK = 41

    // GhosttyTerminalData
    private const val GHOSTTY_TERMINAL_DATA_ACTIVE_SCREEN = 6
    private const val GHOSTTY_TERMINAL_DATA_SCROLLBAR = 9
    private const val GHOSTTY_TERMINAL_DATA_TITLE = 12
    private const val GHOSTTY_TERMINAL_DATA_MODE = 37

    // GhosttyTerminalScreen
    private const val GHOSTTY_TERMINAL_SCREEN_ALTERNATE = 1

    // GhosttyTerminalScrollViewportTag
    private const val GHOSTTY_TERMINAL_SCROLL_VIEWPORT_BOTTOM = 1
    private const val GHOSTTY_TERMINAL_SCROLL_VIEWPORT_DELTA = 2
    private const val GHOSTTY_TERMINAL_SCROLL_VIEWPORT_ROW = 3

    // GhosttyRenderStateDirty
    private const val GHOSTTY_RENDER_STATE_DIRTY_FALSE = 0
    private const val GHOSTTY_RENDER_STATE_DIRTY_FULL = 2

    // GhosttyRenderStateData
    private const val GHOSTTY_RENDER_STATE_DATA_COLS = 1
    private const val GHOSTTY_RENDER_STATE_DATA_ROWS = 2
    private const val GHOSTTY_RENDER_STATE_DATA_DIRTY = 3
    private const val GHOSTTY_RENDER_STATE_DATA_ROW_ITERATOR = 4
    private const val GHOSTTY_RENDER_STATE_DATA_CURSOR = 18

    // GhosttyRenderStateRowData
    private const val GHOSTTY_RENDER_STATE_ROW_DATA_DIRTY = 1
    private const val GHOSTTY_RENDER_STATE_ROW_DATA_RAW = 2
    private const val GHOSTTY_RENDER_STATE_ROW_DATA_CELLS = 3

    // GhosttyRowData
    private const val GHOSTTY_ROW_DATA_WRAP_CONTINUATION = 2

    // GhosttyRenderStateRowCellsData
    private const val GHOSTTY_RENDER_STATE_ROW_CELLS_DATA_RAW = 1
    private const val GHOSTTY_RENDER_STATE_ROW_CELLS_DATA_STYLE = 2
    private const val GHOSTTY_RENDER_STATE_ROW_CELLS_DATA_GRAPHEMES_LEN = 3
    private const val GHOSTTY_RENDER_STATE_ROW_CELLS_DATA_BG_COLOR = 5
    private const val GHOSTTY_RENDER_STATE_ROW_CELLS_DATA_HAS_STYLING = 8
    private const val GHOSTTY_RENDER_STATE_ROW_CELLS_DATA_GRAPHEMES_UTF8 = 9

    // GhosttyCellData
    private const val GHOSTTY_CELL_DATA_CODEPOINT = 1
    private const val GHOSTTY_CELL_DATA_CONTENT_TAG = 2
    private const val GHOSTTY_CELL_DATA_WIDE = 3

    // GhosttyCellWide
    private const val GHOSTTY_CELL_WIDE_WIDE = 1
    private const val GHOSTTY_CELL_WIDE_SPACER_TAIL = 2

    // GhosttyCellContentTag
    private const val GHOSTTY_CELL_CONTENT_BG_COLOR_PALETTE = 2
    private const val GHOSTTY_CELL_CONTENT_BG_COLOR_RGB = 3

    // GhosttyStyleColorTag
    private const val GHOSTTY_STYLE_COLOR_PALETTE = 1
    private const val GHOSTTY_STYLE_COLOR_RGB = 2

    // GhosttyStyleFlags & underline
    private const val GHOSTTY_STYLE_FLAG_BOLD = 1 shl 0
    private const val GHOSTTY_STYLE_FLAG_ITALIC = 1 shl 1
    private const val GHOSTTY_STYLE_FLAG_FAINT = 1 shl 2
    private const val GHOSTTY_STYLE_FLAG_INVERSE = 1 shl 4
    private const val GHOSTTY_STYLE_FLAG_INVISIBLE = 1 shl 5
    private const val GHOSTTY_STYLE_FLAG_STRIKETHROUGH = 1 shl 6
    private const val GHOSTTY_STYLE_UNDERLINE_SHIFT = 8
    private const val GHOSTTY_STYLE_UNDERLINE_MASK = 0x7 shl GHOSTTY_STYLE_UNDERLINE_SHIFT
    private const val GHOSTTY_SGR_UNDERLINE_NONE = 0
    private const val GHOSTTY_SGR_UNDERLINE_CURLY = 3

    // Struct sizes & layouts (x64)
    private const val SIZEOF_CURSOR = 24L
    private const val SIZEOF_STYLE = 16L
    private const val SIZEOF_SCROLLBAR = 24L
    private const val SIZEOF_GHOSTTY_BUFFER = 24L
    private const val SIZEOF_GHOSTTY_STRING = 16L
    private const val GRAPHEME_UTF8_CAP = 256L

    private val SCROLL_VIEWPORT_LAYOUT = MemoryLayout.structLayout(
        ValueLayout.JAVA_INT.withName("tag"),
        MemoryLayout.paddingLayout(4),
        ValueLayout.JAVA_LONG.withName("v0"),
        ValueLayout.JAVA_LONG.withName("v1"),
    )

    private val linker: Linker = Linker.nativeLinker()
    private val criticalOpt: Linker.Option = Linker.Option.critical(false)
    private val lib by lazy { NativeLoader.ghosttyLookup }

    // Lifecycle & mutating calls (standard downcalls; vt_write may trigger upcalls!)
    private val terminalNew: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_terminal_new").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_SHORT,
                ValueLayout.JAVA_SHORT,
            ),
        )
    }

    private val terminalFree: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_terminal_free").orElseThrow(),
            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS),
        )
    }

    private val terminalSet: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_terminal_set").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
            ),
        )
    }

    private val terminalGet: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_terminal_get").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
            ),
            criticalOpt,
        )
    }

    private val terminalVtWrite: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_terminal_vt_write").orElseThrow(),
            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG),
        )
    }

    private val terminalResize: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_terminal_resize").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_SHORT,
                ValueLayout.JAVA_SHORT,
                ValueLayout.JAVA_INT,
                ValueLayout.JAVA_INT,
            ),
        )
    }

    private val terminalScrollViewport: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_terminal_scroll_viewport").orElseThrow(),
            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, SCROLL_VIEWPORT_LAYOUT),
        )
    }

    private val renderStateNew: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_render_state_new").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS),
        )
    }

    private val renderStateFree: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_render_state_free").orElseThrow(),
            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS),
        )
    }

    private val renderStateBeginUpdate: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_render_state_begin_update").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS),
        )
    }

    private val renderStateEndUpdate: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_render_state_end_update").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS),
        )
    }

    private val renderStateClean: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_render_state_clean").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS),
            criticalOpt,
        )
    }

    private val renderStateGet: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_render_state_get").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
            ),
            criticalOpt,
        )
    }

    private val rowIterNew: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_render_state_row_iterator_new").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS),
        )
    }

    private val rowIterFree: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_render_state_row_iterator_free").orElseThrow(),
            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS),
        )
    }

    private val rowIterNext: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_render_state_row_iterator_next").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_BOOLEAN, ValueLayout.ADDRESS),
            criticalOpt,
        )
    }

    private val rowGet: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_render_state_row_get").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
            ),
            criticalOpt,
        )
    }

    private val rawRowGet: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_row_get").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.JAVA_LONG,
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
            ),
            criticalOpt,
        )
    }

    private val rowCellsNew: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_render_state_row_cells_new").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS),
        )
    }

    private val rowCellsFree: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_render_state_row_cells_free").orElseThrow(),
            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS),
        )
    }

    private val rowCellsNext: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_render_state_row_cells_next").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_BOOLEAN, ValueLayout.ADDRESS),
            criticalOpt,
        )
    }

    private val rowCellsGet: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_render_state_row_cells_get").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
            ),
            criticalOpt,
        )
    }

    private val cellGet: MethodHandle by lazy {
        linker.downcallHandle(
            lib.find("ghostty_cell_get").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.JAVA_LONG,
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
            ),
            criticalOpt,
        )
    }

    // Global upcall stubs (zero per-terminal stub allocation)
    private val writePtyStub: MemorySegment by lazy {
        val mh = MethodHandles.lookup().findStatic(
            GhosttyNative::class.java,
            "onWritePtyUpcall",
            MethodType.methodType(
                Void.TYPE,
                MemorySegment::class.java,
                MemorySegment::class.java,
                MemorySegment::class.java,
                Long::class.javaPrimitiveType,
            ),
        )
        linker.upcallStub(
            mh,
            FunctionDescriptor.ofVoid(
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_LONG,
            ),
            Arena.global(),
        )
    }

    private val titleChangedStub: MemorySegment by lazy {
        val mh = MethodHandles.lookup().findStatic(
            GhosttyNative::class.java,
            "onTitleChangedUpcall",
            MethodType.methodType(
                Void.TYPE,
                MemorySegment::class.java,
                MemorySegment::class.java,
            ),
        )
        linker.upcallStub(
            mh,
            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS),
            Arena.global(),
        )
    }

    @JvmStatic
    @Suppress("unused")
    private fun onWritePtyUpcall(
        terminal: MemorySegment,
        userdata: MemorySegment,
        data: MemorySegment,
        len: Long,
    ) {
        if (len <= 0L || data.address() == 0L) return
        val ctx = sessions[userdata.address()] ?: return
        val target = ctx.callbackTarget ?: return
        val bytes = data.reinterpret(len).toArray(ValueLayout.JAVA_BYTE)
        target.onNativeResponse(bytes)
    }

    @JvmStatic
    @Suppress("unused")
    private fun onTitleChangedUpcall(
        terminal: MemorySegment,
        userdata: MemorySegment,
    ) {
        val ctx = sessions[userdata.address()] ?: return
        val target = ctx.callbackTarget ?: return
        Arena.ofConfined().use { tmp ->
            val strSeg = tmp.allocate(SIZEOF_GHOSTTY_STRING, 8L)
            strSeg.fill(0)
            val res = terminalGet.invokeExact(terminal, GHOSTTY_TERMINAL_DATA_TITLE, strSeg) as Int
            if (res == GHOSTTY_SUCCESS) {
                val ptr = strSeg.get(ValueLayout.ADDRESS, 0L)
                val len = strSeg.get(ValueLayout.JAVA_LONG, 8L)
                if (ptr.address() != 0L && len > 0L) {
                    val bytes = ptr.reinterpret(len).toArray(ValueLayout.JAVA_BYTE)
                    target.onNativeTitleChanged(bytes)
                }
            }
        }
    }

    private class GhosttySessionCtx(
        val arena: Arena,
        val terminal: MemorySegment,
        val renderState: MemorySegment,
        val rowIter: MemorySegment,
        val rowCells: MemorySegment,
        val callbackTarget: GhosttyTerminalEngine?,
        // Reusable render-thread scratch buffers (serialized by GhosttyTerminalEngine.renderLock)
        val scratchShort: MemorySegment,
        val scratchInt: MemorySegment,
        val scratchLong: MemorySegment,
        val scratchBool: MemorySegment,
        val scratchPtr: MemorySegment,
        val scratchCursor: MemorySegment,
        val scratchStyle: MemorySegment,
        val scratchRgb: MemorySegment,
        val scratchUtf8: MemorySegment,
        val scratchGhosttyBuf: MemorySegment,
        val scratchUtf8Bytes: ByteArray,
    )

    private val nextHandle = AtomicLong(1L)
    private val sessions = ConcurrentHashMap<Long, GhosttySessionCtx>()

    private fun packStyleColor(styleSeg: MemorySegment, offset: Long): Int {
        val tag = styleSeg.get(ValueLayout.JAVA_BYTE, offset).toInt() and 0xFF
        return when (tag) {
            GHOSTTY_STYLE_COLOR_PALETTE -> {
                val pal = styleSeg.get(ValueLayout.JAVA_BYTE, offset + 1L).toInt() and 0xFF
                (1 shl 24) or pal
            }
            GHOSTTY_STYLE_COLOR_RGB -> {
                val r = styleSeg.get(ValueLayout.JAVA_BYTE, offset + 1L).toInt() and 0xFF
                val g = styleSeg.get(ValueLayout.JAVA_BYTE, offset + 2L).toInt() and 0xFF
                val b = styleSeg.get(ValueLayout.JAVA_BYTE, offset + 3L).toInt() and 0xFF
                (2 shl 24) or (r shl 16) or (g shl 8) or b
            }
            else -> 0
        }
    }

    @JvmStatic
    fun nativeCreate(callbackTarget: Any, cols: Int, rows: Int): Long {
        val sessionArena = Arena.ofShared()
        var terminal = MemorySegment.NULL
        var renderState = MemorySegment.NULL
        var rowIter = MemorySegment.NULL
        var rowCells = MemorySegment.NULL

        try {
            val pOut = sessionArena.allocate(ValueLayout.ADDRESS)
            if ((terminalNew.invokeExact(MemorySegment.NULL, pOut, cols.toShort(), rows.toShort()) as Int) != GHOSTTY_SUCCESS) {
                sessionArena.close()
                return 0L
            }
            terminal = pOut.get(ValueLayout.ADDRESS, 0L)

            if ((renderStateNew.invokeExact(MemorySegment.NULL, pOut) as Int) != GHOSTTY_SUCCESS) {
                throw IllegalStateException("ghostty_render_state_new failed")
            }
            renderState = pOut.get(ValueLayout.ADDRESS, 0L)

            if ((rowIterNew.invokeExact(MemorySegment.NULL, pOut) as Int) != GHOSTTY_SUCCESS) {
                throw IllegalStateException("ghostty_render_state_row_iterator_new failed")
            }
            rowIter = pOut.get(ValueLayout.ADDRESS, 0L)

            if ((rowCellsNew.invokeExact(MemorySegment.NULL, pOut) as Int) != GHOSTTY_SUCCESS) {
                throw IllegalStateException("ghostty_render_state_row_cells_new failed")
            }
            rowCells = pOut.get(ValueLayout.ADDRESS, 0L)

            // Windows ConPTY compatibility: do not pull scrollback on resize
            val boolBuf = sessionArena.allocate(ValueLayout.JAVA_BOOLEAN)
            boolBuf.set(ValueLayout.JAVA_BOOLEAN, 0L, false)
            terminalSet.invokeExact(terminal, GHOSTTY_TERMINAL_OPT_RESIZE_PULL_SCROLLBACK, boolBuf) as Int

            val sizeBuf = sessionArena.allocate(ValueLayout.JAVA_LONG)
            sizeBuf.set(ValueLayout.JAVA_LONG, 0L, 10000L)
            terminalSet.invokeExact(terminal, GHOSTTY_TERMINAL_OPT_SCROLLBACK_MAX_LINES, sizeBuf) as Int
            sizeBuf.set(ValueLayout.JAVA_LONG, 0L, 32L * 1024L * 1024L)
            terminalSet.invokeExact(terminal, GHOSTTY_TERMINAL_OPT_SCROLLBACK_MAX_BYTES, sizeBuf) as Int

            val scratchUtf8 = sessionArena.allocate(GRAPHEME_UTF8_CAP, 1L)
            val scratchGhosttyBuf = sessionArena.allocate(SIZEOF_GHOSTTY_BUFFER, 8L)

            val id = nextHandle.getAndIncrement()
            val ctx = GhosttySessionCtx(
                arena = sessionArena,
                terminal = terminal,
                renderState = renderState,
                rowIter = rowIter,
                rowCells = rowCells,
                callbackTarget = callbackTarget as? GhosttyTerminalEngine,
                scratchShort = sessionArena.allocate(ValueLayout.JAVA_SHORT),
                scratchInt = sessionArena.allocate(ValueLayout.JAVA_INT),
                scratchLong = sessionArena.allocate(ValueLayout.JAVA_LONG),
                scratchBool = sessionArena.allocate(ValueLayout.JAVA_BOOLEAN),
                scratchPtr = sessionArena.allocate(ValueLayout.ADDRESS),
                scratchCursor = sessionArena.allocate(SIZEOF_CURSOR, 8L),
                scratchStyle = sessionArena.allocate(SIZEOF_STYLE, 4L),
                scratchRgb = sessionArena.allocate(4L, 1L),
                scratchUtf8 = scratchUtf8,
                scratchGhosttyBuf = scratchGhosttyBuf,
                scratchUtf8Bytes = ByteArray(GRAPHEME_UTF8_CAP.toInt()),
            )
            sessions[id] = ctx

            if (ctx.callbackTarget != null) {
                terminalSet.invokeExact(terminal, GHOSTTY_TERMINAL_OPT_USERDATA, MemorySegment.ofAddress(id)) as Int
                terminalSet.invokeExact(terminal, GHOSTTY_TERMINAL_OPT_WRITE_PTY, writePtyStub) as Int
                terminalSet.invokeExact(terminal, GHOSTTY_TERMINAL_OPT_TITLE_CHANGED, titleChangedStub) as Int
            }
            return id
        } catch (_: Throwable) {
            if (rowCells.address() != 0L) rowCellsFree.invoke(rowCells)
            if (rowIter.address() != 0L) rowIterFree.invoke(rowIter)
            if (renderState.address() != 0L) renderStateFree.invoke(renderState)
            if (terminal.address() != 0L) terminalFree.invoke(terminal)
            sessionArena.close()
            return 0L
        }
    }

    @JvmStatic
    fun nativeDestroy(handle: Long) {
        val ctx = sessions.remove(handle) ?: return
        rowCellsFree.invoke(ctx.rowCells)
        rowIterFree.invoke(ctx.rowIter)
        renderStateFree.invoke(ctx.renderState)
        terminalFree.invoke(ctx.terminal)
        ctx.arena.close()
    }

    @JvmStatic
    fun nativeSetDefaultColors(handle: Long, fgArgb: Int, bgArgb: Int) {
        val ctx = sessions[handle] ?: return
        Arena.ofConfined().use { tmp ->
            val rgb = tmp.allocate(4L, 1L)
            rgb.set(ValueLayout.JAVA_BYTE, 0L, ((fgArgb shr 16) and 0xFF).toByte())
            rgb.set(ValueLayout.JAVA_BYTE, 1L, ((fgArgb shr 8) and 0xFF).toByte())
            rgb.set(ValueLayout.JAVA_BYTE, 2L, (fgArgb and 0xFF).toByte())
            terminalSet.invokeExact(ctx.terminal, GHOSTTY_TERMINAL_OPT_COLOR_FOREGROUND, rgb) as Int

            rgb.set(ValueLayout.JAVA_BYTE, 0L, ((bgArgb shr 16) and 0xFF).toByte())
            rgb.set(ValueLayout.JAVA_BYTE, 1L, ((bgArgb shr 8) and 0xFF).toByte())
            rgb.set(ValueLayout.JAVA_BYTE, 2L, (bgArgb and 0xFF).toByte())
            terminalSet.invokeExact(ctx.terminal, GHOSTTY_TERMINAL_OPT_COLOR_BACKGROUND, rgb) as Int
        }
    }

    @JvmStatic
    fun nativeVtWriteDirect(handle: Long, directBuf: ByteBuffer, offset: Int, length: Int) {
        if (length <= 0) return
        val ctx = sessions[handle] ?: return
        val seg = MemorySegment.ofBuffer(directBuf)
        val slice = if (offset == 0) seg else seg.asSlice(offset.toLong(), length.toLong())
        terminalVtWrite.invoke(ctx.terminal, slice, length.toLong())
    }

    @JvmStatic
    fun nativeVtWrite(handle: Long, data: ByteArray, offset: Int, length: Int) {
        if (length <= 0) return
        val ctx = sessions[handle] ?: return
        Arena.ofConfined().use { tmp ->
            val seg = tmp.allocate(length.toLong(), 1L)
            MemorySegment.copy(data, offset, seg, ValueLayout.JAVA_BYTE, 0L, length)
            terminalVtWrite.invoke(ctx.terminal, seg, length.toLong())
        }
    }

    @JvmStatic
    fun nativeResize(handle: Long, cols: Int, rows: Int, cellW: Int, cellH: Int): Boolean {
        val ctx = sessions[handle] ?: return false
        val res = terminalResize.invokeExact(
            ctx.terminal,
            cols.toShort(),
            rows.toShort(),
            cellW,
            cellH,
        ) as Int
        return res == GHOSTTY_SUCCESS
    }

    @JvmStatic
    fun nativeQueryDecMode(handle: Long, modeNum: Int): Boolean {
        val ctx = sessions[handle] ?: return false
        Arena.ofConfined().use { tmp ->
            val cfg = tmp.allocate(4L, 2L)
            cfg.set(ValueLayout.JAVA_SHORT, 0L, (modeNum and 0x7FFF).toShort())
            cfg.set(ValueLayout.JAVA_BOOLEAN, 2L, false)
            val res = terminalGet.invokeExact(ctx.terminal, GHOSTTY_TERMINAL_DATA_MODE, cfg) as Int
            return res == GHOSTTY_SUCCESS && cfg.get(ValueLayout.JAVA_BOOLEAN, 2L)
        }
    }

    @JvmStatic
    fun nativeScrollDelta(handle: Long, deltaLines: Int) {
        val ctx = sessions[handle] ?: return
        Arena.ofConfined().use { tmp ->
            val behavior = tmp.allocate(SCROLL_VIEWPORT_LAYOUT)
            behavior.fill(0)
            behavior.set(ValueLayout.JAVA_INT, 0L, GHOSTTY_TERMINAL_SCROLL_VIEWPORT_DELTA)
            behavior.set(ValueLayout.JAVA_LONG, 8L, -deltaLines.toLong())
            terminalScrollViewport.invoke(ctx.terminal, behavior)
        }
    }

    @JvmStatic
    fun nativeScrollToRow(handle: Long, rowOffset: Long) {
        val ctx = sessions[handle] ?: return
        Arena.ofConfined().use { tmp ->
            val behavior = tmp.allocate(SCROLL_VIEWPORT_LAYOUT)
            behavior.fill(0)
            behavior.set(ValueLayout.JAVA_INT, 0L, GHOSTTY_TERMINAL_SCROLL_VIEWPORT_ROW)
            behavior.set(ValueLayout.JAVA_LONG, 8L, rowOffset.coerceAtLeast(0L))
            terminalScrollViewport.invoke(ctx.terminal, behavior)
        }
    }

    @JvmStatic
    fun nativeScrollToBottom(handle: Long) {
        val ctx = sessions[handle] ?: return
        Arena.ofConfined().use { tmp ->
            val behavior = tmp.allocate(SCROLL_VIEWPORT_LAYOUT)
            behavior.fill(0)
            behavior.set(ValueLayout.JAVA_INT, 0L, GHOSTTY_TERMINAL_SCROLL_VIEWPORT_BOTTOM)
            terminalScrollViewport.invoke(ctx.terminal, behavior)
        }
    }

    @JvmStatic
    fun nativeGetScrollbar(handle: Long, out3: LongArray) {
        val ctx = sessions[handle] ?: return
        Arena.ofConfined().use { tmp ->
            val sb = tmp.allocate(SIZEOF_SCROLLBAR, 8L)
            sb.fill(0)
            terminalGet.invokeExact(ctx.terminal, GHOSTTY_TERMINAL_DATA_SCROLLBAR, sb) as Int
            out3[0] = sb.get(ValueLayout.JAVA_LONG, 0L)
            out3[1] = sb.get(ValueLayout.JAVA_LONG, 8L)
            out3[2] = sb.get(ValueLayout.JAVA_LONG, 16L)
        }
    }

    @JvmStatic
    fun nativeBeginUpdate(handle: Long, outMeta4: LongArray) {
        val ctx = sessions[handle] ?: return
        renderStateBeginUpdate.invokeExact(ctx.renderState, ctx.terminal) as Int
        Arena.ofConfined().use { tmp ->
            val screenSeg = tmp.allocate(ValueLayout.JAVA_INT)
            screenSeg.set(ValueLayout.JAVA_INT, 0L, 0)
            terminalGet.invokeExact(ctx.terminal, GHOSTTY_TERMINAL_DATA_ACTIVE_SCREEN, screenSeg) as Int

            val sb = tmp.allocate(SIZEOF_SCROLLBAR, 8L)
            sb.fill(0)
            terminalGet.invokeExact(ctx.terminal, GHOSTTY_TERMINAL_DATA_SCROLLBAR, sb) as Int

            outMeta4[0] = if (screenSeg.get(ValueLayout.JAVA_INT, 0L) == GHOSTTY_TERMINAL_SCREEN_ALTERNATE) 1L else 0L
            outMeta4[1] = sb.get(ValueLayout.JAVA_LONG, 0L)
            outMeta4[2] = sb.get(ValueLayout.JAVA_LONG, 8L)
            outMeta4[3] = sb.get(ValueLayout.JAVA_LONG, 16L)
        }
    }

    @JvmStatic
    fun nativeEndUpdateAndReadDirtyDirect(
        handle: Long,
        cursorMeta6: IntArray,
        expectedCols: Int,
        expectedRows: Int,
        dirtyRowsBuf: ByteBuffer,
        wrappedRowsBuf: ByteBuffer,
        codePointsBuf: ByteBuffer,
        fgBuf: ByteBuffer,
        bgBuf: ByteBuffer,
        attrsBuf: ByteBuffer,
        graphemes: Array<String?>,
    ): Int {
        val ctx = sessions[handle] ?: return GHOSTTY_RENDER_STATE_DIRTY_FALSE

        renderStateEndUpdate.invokeExact(ctx.renderState) as Int

        val sShort = ctx.scratchShort
        val sInt = ctx.scratchInt
        val sLong = ctx.scratchLong
        val sBool = ctx.scratchBool
        val sPtr = ctx.scratchPtr
        val sCursor = ctx.scratchCursor
        val sStyle = ctx.scratchStyle
        val sRgb = ctx.scratchRgb

        sShort.set(ValueLayout.JAVA_SHORT, 0L, 0)
        renderStateGet.invokeExact(ctx.renderState, GHOSTTY_RENDER_STATE_DATA_COLS, sShort) as Int
        val rsCols = sShort.get(ValueLayout.JAVA_SHORT, 0L).toInt() and 0xFFFF

        sShort.set(ValueLayout.JAVA_SHORT, 0L, 0)
        renderStateGet.invokeExact(ctx.renderState, GHOSTTY_RENDER_STATE_DATA_ROWS, sShort) as Int
        val rsRows = sShort.get(ValueLayout.JAVA_SHORT, 0L).toInt() and 0xFFFF

        sInt.set(ValueLayout.JAVA_INT, 0L, GHOSTTY_RENDER_STATE_DIRTY_FALSE)
        renderStateGet.invokeExact(ctx.renderState, GHOSTTY_RENDER_STATE_DATA_DIRTY, sInt) as Int
        val dirty = sInt.get(ValueLayout.JAVA_INT, 0L)

        sCursor.fill(0)
        sCursor.set(ValueLayout.JAVA_LONG, 0L, SIZEOF_CURSOR)
        renderStateGet.invokeExact(ctx.renderState, GHOSTTY_RENDER_STATE_DATA_CURSOR, sCursor) as Int
        val viewportHasValue = sCursor.get(ValueLayout.JAVA_BOOLEAN, 8L)
        val viewportX = sCursor.get(ValueLayout.JAVA_SHORT, 10L).toInt() and 0xFFFF
        val viewportY = sCursor.get(ValueLayout.JAVA_SHORT, 12L).toInt() and 0xFFFF
        val cursorVisible = sCursor.get(ValueLayout.JAVA_BOOLEAN, 15L)
        val visualStyle = sCursor.get(ValueLayout.JAVA_INT, 20L)

        cursorMeta6[0] = rsCols
        cursorMeta6[1] = rsRows
        cursorMeta6[2] = if (viewportHasValue) viewportX else 0
        cursorMeta6[3] = if (viewportHasValue) viewportY else 0
        cursorMeta6[4] = if (cursorVisible && viewportHasValue) 1 else 0
        cursorMeta6[5] = visualStyle

        if (rsCols != expectedCols || rsRows != expectedRows) {
            return -1
        }
        if (dirty == GHOSTTY_RENDER_STATE_DIRTY_FALSE) {
            return dirty
        }

        val dirtyFlags = MemorySegment.ofBuffer(dirtyRowsBuf)
        val wrappedFlags = MemorySegment.ofBuffer(wrappedRowsBuf)
        val codePoints = MemorySegment.ofBuffer(codePointsBuf)
        val fgArr = MemorySegment.ofBuffer(fgBuf)
        val bgArr = MemorySegment.ofBuffer(bgBuf)
        val attrArr = MemorySegment.ofBuffer(attrsBuf)

        val fullRedraw = dirty == GHOSTTY_RENDER_STATE_DIRTY_FULL

        sPtr.set(ValueLayout.ADDRESS, 0L, ctx.rowIter)
        if ((renderStateGet.invokeExact(ctx.renderState, GHOSTTY_RENDER_STATE_DATA_ROW_ITERATOR, sPtr) as Int) == GHOSTTY_SUCCESS) {
            var r = 0
            while ((rowIterNext.invokeExact(ctx.rowIter) as Boolean) && r < rsRows) {
                var rowDirty = fullRedraw
                if (!rowDirty) {
                    sBool.set(ValueLayout.JAVA_BOOLEAN, 0L, false)
                    rowGet.invokeExact(ctx.rowIter, GHOSTTY_RENDER_STATE_ROW_DATA_DIRTY, sBool) as Int
                    rowDirty = sBool.get(ValueLayout.JAVA_BOOLEAN, 0L)
                }
                dirtyFlags.set(ValueLayout.JAVA_BYTE, r.toLong(), if (rowDirty) 1 else 0)
                if (!rowDirty) {
                    r++
                    continue
                }

                sLong.set(ValueLayout.JAVA_LONG, 0L, 0L)
                rowGet.invokeExact(ctx.rowIter, GHOSTTY_RENDER_STATE_ROW_DATA_RAW, sLong) as Int
                val rawRow = sLong.get(ValueLayout.JAVA_LONG, 0L)

                sBool.set(ValueLayout.JAVA_BOOLEAN, 0L, false)
                rawRowGet.invokeExact(rawRow, GHOSTTY_ROW_DATA_WRAP_CONTINUATION, sBool) as Int
                val isWrapped = sBool.get(ValueLayout.JAVA_BOOLEAN, 0L)
                wrappedFlags.set(ValueLayout.JAVA_BYTE, r.toLong(), if (isWrapped) 1 else 0)

                val base = r * rsCols
                sPtr.set(ValueLayout.ADDRESS, 0L, ctx.rowCells)
                if ((rowGet.invokeExact(ctx.rowIter, GHOSTTY_RENDER_STATE_ROW_DATA_CELLS, sPtr) as Int) == GHOSTTY_SUCCESS) {
                    var c = 0
                    while ((rowCellsNext.invokeExact(ctx.rowCells) as Boolean) && c < rsCols) {
                        val idx = base + c
                        val idxLong = idx.toLong()

                        sLong.set(ValueLayout.JAVA_LONG, 0L, 0L)
                        rowCellsGet.invokeExact(ctx.rowCells, GHOSTTY_RENDER_STATE_ROW_CELLS_DATA_RAW, sLong) as Int
                        val rawCell = sLong.get(ValueLayout.JAVA_LONG, 0L)

                        sInt.set(ValueLayout.JAVA_INT, 0L, 0)
                        cellGet.invokeExact(rawCell, GHOSTTY_CELL_DATA_CODEPOINT, sInt) as Int
                        val cp = sInt.get(ValueLayout.JAVA_INT, 0L)
                        codePoints.setAtIndex(ValueLayout.JAVA_INT, idxLong, if (cp == 0) 0x20 else cp)

                        sInt.set(ValueLayout.JAVA_INT, 0L, 0)
                        cellGet.invokeExact(rawCell, GHOSTTY_CELL_DATA_WIDE, sInt) as Int
                        val wide = sInt.get(ValueLayout.JAVA_INT, 0L)
                        var cellAttr = 0
                        if (wide == GHOSTTY_CELL_WIDE_WIDE) {
                            cellAttr = cellAttr or WINTERM_ATTR_WIDE_LEAD
                        } else if (wide == GHOSTTY_CELL_WIDE_SPACER_TAIL) {
                            cellAttr = cellAttr or WINTERM_ATTR_WIDE_CONT
                        }

                        sInt.set(ValueLayout.JAVA_INT, 0L, 0)
                        rowCellsGet.invokeExact(ctx.rowCells, GHOSTTY_RENDER_STATE_ROW_CELLS_DATA_GRAPHEMES_LEN, sInt) as Int
                        val gLen = sInt.get(ValueLayout.JAVA_INT, 0L)
                        if (gLen > 1) {
                            ctx.scratchGhosttyBuf.set(ValueLayout.ADDRESS, 0L, ctx.scratchUtf8)
                            ctx.scratchGhosttyBuf.set(ValueLayout.JAVA_LONG, 8L, GRAPHEME_UTF8_CAP)
                            ctx.scratchGhosttyBuf.set(ValueLayout.JAVA_LONG, 16L, 0L)
                            val gRes = rowCellsGet.invokeExact(
                                ctx.rowCells,
                                GHOSTTY_RENDER_STATE_ROW_CELLS_DATA_GRAPHEMES_UTF8,
                                ctx.scratchGhosttyBuf,
                            ) as Int
                            val written = ctx.scratchGhosttyBuf.get(ValueLayout.JAVA_LONG, 16L).toInt()
                            if (gRes == GHOSTTY_SUCCESS && written > 0) {
                                val safeLen = written.coerceAtMost(ctx.scratchUtf8Bytes.size)
                                MemorySegment.copy(ctx.scratchUtf8, ValueLayout.JAVA_BYTE, 0L, ctx.scratchUtf8Bytes, 0, safeLen)
                                graphemes[idx] = String(ctx.scratchUtf8Bytes, 0, safeLen, StandardCharsets.UTF_8)
                                cellAttr = cellAttr or WINTERM_ATTR_HAS_GRAPHEME
                            }
                        }

                        var fgPacked = 0
                        var bgPacked = 0
                        sBool.set(ValueLayout.JAVA_BOOLEAN, 0L, false)
                        rowCellsGet.invokeExact(ctx.rowCells, GHOSTTY_RENDER_STATE_ROW_CELLS_DATA_HAS_STYLING, sBool) as Int
                        if (sBool.get(ValueLayout.JAVA_BOOLEAN, 0L)) {
                            if ((rowCellsGet.invokeExact(ctx.rowCells, GHOSTTY_RENDER_STATE_ROW_CELLS_DATA_STYLE, sStyle) as Int) == GHOSTTY_SUCCESS) {
                                fgPacked = packStyleColor(sStyle, 0L)
                                bgPacked = packStyleColor(sStyle, 4L)
                                val flags = sStyle.get(ValueLayout.JAVA_SHORT, 12L).toInt() and 0xFFFF
                                if ((flags and GHOSTTY_STYLE_FLAG_BOLD) != 0) cellAttr = cellAttr or WINTERM_ATTR_BOLD
                                if ((flags and GHOSTTY_STYLE_FLAG_ITALIC) != 0) cellAttr = cellAttr or WINTERM_ATTR_ITALIC
                                if ((flags and GHOSTTY_STYLE_FLAG_FAINT) != 0) cellAttr = cellAttr or WINTERM_ATTR_DIM
                                if ((flags and GHOSTTY_STYLE_FLAG_INVERSE) != 0) cellAttr = cellAttr or WINTERM_ATTR_INVERSE
                                if ((flags and GHOSTTY_STYLE_FLAG_INVISIBLE) != 0) cellAttr = cellAttr or WINTERM_ATTR_HIDDEN
                                if ((flags and GHOSTTY_STYLE_FLAG_STRIKETHROUGH) != 0) cellAttr = cellAttr or WINTERM_ATTR_STRIKETHROUGH
                                val ul = (flags and GHOSTTY_STYLE_UNDERLINE_MASK) ushr GHOSTTY_STYLE_UNDERLINE_SHIFT
                                if (ul == GHOSTTY_SGR_UNDERLINE_CURLY) {
                                    cellAttr = cellAttr or WINTERM_ATTR_CURLY_UL
                                } else if (ul != GHOSTTY_SGR_UNDERLINE_NONE) {
                                    cellAttr = cellAttr or WINTERM_ATTR_UNDERLINE
                                }
                            }
                        }

                        if (bgPacked == 0) {
                            sInt.set(ValueLayout.JAVA_INT, 0L, 0)
                            cellGet.invokeExact(rawCell, GHOSTTY_CELL_DATA_CONTENT_TAG, sInt) as Int
                            val ctag = sInt.get(ValueLayout.JAVA_INT, 0L)
                            if (ctag == GHOSTTY_CELL_CONTENT_BG_COLOR_PALETTE || ctag == GHOSTTY_CELL_CONTENT_BG_COLOR_RGB) {
                                sRgb.set(ValueLayout.JAVA_INT, 0L, 0)
                                if ((rowCellsGet.invokeExact(ctx.rowCells, GHOSTTY_RENDER_STATE_ROW_CELLS_DATA_BG_COLOR, sRgb) as Int) == GHOSTTY_SUCCESS) {
                                    val rVal = sRgb.get(ValueLayout.JAVA_BYTE, 0L).toInt() and 0xFF
                                    val gVal = sRgb.get(ValueLayout.JAVA_BYTE, 1L).toInt() and 0xFF
                                    val bVal = sRgb.get(ValueLayout.JAVA_BYTE, 2L).toInt() and 0xFF
                                    bgPacked = (2 shl 24) or (rVal shl 16) or (gVal shl 8) or bVal
                                }
                            }
                        }

                        fgArr.setAtIndex(ValueLayout.JAVA_INT, idxLong, fgPacked)
                        bgArr.setAtIndex(ValueLayout.JAVA_INT, idxLong, bgPacked)
                        attrArr.setAtIndex(ValueLayout.JAVA_SHORT, idxLong, cellAttr.toShort())
                        c++
                    }
                    while (c < rsCols) {
                        val idxLong = (base + c).toLong()
                        codePoints.setAtIndex(ValueLayout.JAVA_INT, idxLong, 0x20)
                        fgArr.setAtIndex(ValueLayout.JAVA_INT, idxLong, 0)
                        bgArr.setAtIndex(ValueLayout.JAVA_INT, idxLong, 0)
                        attrArr.setAtIndex(ValueLayout.JAVA_SHORT, idxLong, 0)
                        c++
                    }
                } else {
                    for (c in 0 until rsCols) {
                        val idxLong = (base + c).toLong()
                        codePoints.setAtIndex(ValueLayout.JAVA_INT, idxLong, 0x20)
                        fgArr.setAtIndex(ValueLayout.JAVA_INT, idxLong, 0)
                        bgArr.setAtIndex(ValueLayout.JAVA_INT, idxLong, 0)
                        attrArr.setAtIndex(ValueLayout.JAVA_SHORT, idxLong, 0)
                    }
                }
                r++
            }
            while (r < rsRows) {
                dirtyFlags.set(ValueLayout.JAVA_BYTE, r.toLong(), 1)
                wrappedFlags.set(ValueLayout.JAVA_BYTE, r.toLong(), 0)
                val base = r * rsCols
                for (c in 0 until rsCols) {
                    val idxLong = (base + c).toLong()
                    codePoints.setAtIndex(ValueLayout.JAVA_INT, idxLong, 0x20)
                    fgArr.setAtIndex(ValueLayout.JAVA_INT, idxLong, 0)
                    bgArr.setAtIndex(ValueLayout.JAVA_INT, idxLong, 0)
                    attrArr.setAtIndex(ValueLayout.JAVA_SHORT, idxLong, 0)
                }
                r++
            }
        }

        renderStateClean.invokeExact(ctx.renderState) as Int
        return dirty
    }
}
