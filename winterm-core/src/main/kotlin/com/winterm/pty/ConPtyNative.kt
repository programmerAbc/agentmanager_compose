package com.winterm.pty

import com.winterm.nativebridge.NativeLoader
import java.io.IOException
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Windows ConPTY + Job Object 纯 JDK 25 FFM API 实现（零 JNI / 零 C 胶水）。
 * 优先使用随包解压的微软官方 `conpty.dll`（搭配同目录 `OpenConsole.exe`），缺失时回退系统 `kernel32.dll`。
 */
internal object ConPtyNative {
    private const val PROC_THREAD_ATTRIBUTE_PSEUDOCONSOLE = 0x00020016L
    private const val JOB_OBJECT_EXTENDED_LIMIT_INFORMATION_CLASS = 9
    private const val JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE = 0x00002000
    private const val STARTF_USESTDHANDLES = 0x00000100
    private const val EXTENDED_STARTUPINFO_PRESENT = 0x00080000
    private const val CREATE_UNICODE_ENVIRONMENT = 0x00000400
    private const val INFINITE = -1
    private const val STILL_ACTIVE = 259
    private const val INVALID_HANDLE_VALUE = -1L

    // Windows x64 LLP64 struct sizes & field offsets
    private const val SIZEOF_JOBOBJECT_EXTENDED_LIMIT_INFORMATION = 144L
    private const val OFFSET_JELI_LIMIT_FLAGS = 16L
    private const val SIZEOF_STARTUPINFOEXW = 112L
    private const val OFFSET_SI_CB = 0L
    private const val OFFSET_SI_DW_FLAGS = 60L
    private const val OFFSET_SIEX_LP_ATTRIBUTE_LIST = 104L
    private const val SIZEOF_PROCESS_INFORMATION = 24L
    private const val OFFSET_PI_HPROCESS = 0L
    private const val OFFSET_PI_HTHREAD = 8L

    private val linker: Linker = Linker.nativeLinker()
    private val kernel32: SymbolLookup by lazy {
        SymbolLookup.libraryLookup("kernel32.dll", Arena.global())
    }

    private data class ConPtyApiHandles(
        val createPseudoConsole: MethodHandle,
        val resizePseudoConsole: MethodHandle,
        val closePseudoConsole: MethodHandle,
    )

    private val conptyApis: ConPtyApiHandles by lazy {
        val conptyLib = NativeLoader.conptyLookup
        val createDesc = FunctionDescriptor.of(
            ValueLayout.JAVA_INT,
            ValueLayout.JAVA_INT, // COORD (SHORT X, SHORT Y) passed by value in 32-bit GP register on x64
            ValueLayout.ADDRESS,
            ValueLayout.ADDRESS,
            ValueLayout.JAVA_INT,
            ValueLayout.ADDRESS,
        )
        val resizeDesc = FunctionDescriptor.of(
            ValueLayout.JAVA_INT,
            ValueLayout.ADDRESS,
            ValueLayout.JAVA_INT, // COORD
        )
        val closeDesc = FunctionDescriptor.ofVoid(ValueLayout.ADDRESS)

        val pCreate = conptyLib.find("ConptyCreatePseudoConsole")
            .or { conptyLib.find("CreatePseudoConsole") }
            .or { kernel32.find("CreatePseudoConsole") }
            .orElseThrow()
        val pResize = conptyLib.find("ConptyResizePseudoConsole")
            .or { conptyLib.find("ResizePseudoConsole") }
            .or { kernel32.find("ResizePseudoConsole") }
            .orElseThrow()
        val pClose = conptyLib.find("ConptyClosePseudoConsole")
            .or { conptyLib.find("ClosePseudoConsole") }
            .or { kernel32.find("ClosePseudoConsole") }
            .orElseThrow()

        ConPtyApiHandles(
            createPseudoConsole = linker.downcallHandle(pCreate, createDesc),
            resizePseudoConsole = linker.downcallHandle(pResize, resizeDesc),
            closePseudoConsole = linker.downcallHandle(pClose, closeDesc),
        )
    }

    private val createPipeHandle: MethodHandle by lazy {
        linker.downcallHandle(
            kernel32.find("CreatePipe").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
            ),
        )
    }

    private val closeHandleHandle: MethodHandle by lazy {
        linker.downcallHandle(
            kernel32.find("CloseHandle").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS),
        )
    }

    private val initProcThreadAttrListHandle: MethodHandle by lazy {
        linker.downcallHandle(
            kernel32.find("InitializeProcThreadAttributeList").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
            ),
        )
    }

    private val updateProcThreadAttrHandle: MethodHandle by lazy {
        linker.downcallHandle(
            kernel32.find("UpdateProcThreadAttribute").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
                ValueLayout.JAVA_LONG,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_LONG,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
            ),
        )
    }

    private val deleteProcThreadAttrListHandle: MethodHandle by lazy {
        linker.downcallHandle(
            kernel32.find("DeleteProcThreadAttributeList").orElseThrow(),
            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS),
        )
    }

    private val createJobObjectWHandle: MethodHandle by lazy {
        linker.downcallHandle(
            kernel32.find("CreateJobObjectW").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS),
        )
    }

    private val setInfoJobObjectHandle: MethodHandle by lazy {
        linker.downcallHandle(
            kernel32.find("SetInformationJobObject").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
            ),
        )
    }

    private val assignProcessToJobObjectHandle: MethodHandle by lazy {
        linker.downcallHandle(
            kernel32.find("AssignProcessToJobObject").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS),
        )
    }

    private val createProcessWHandle: MethodHandle by lazy {
        linker.downcallHandle(
            kernel32.find("CreateProcessW").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
            ),
        )
    }

    private val readFileHandle: MethodHandle by lazy {
        linker.downcallHandle(
            kernel32.find("ReadFile").orElseThrow(),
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

    private val writeFileHandle: MethodHandle by lazy {
        linker.downcallHandle(
            kernel32.find("WriteFile").orElseThrow(),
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

    private val waitForSingleObjectHandle: MethodHandle by lazy {
        linker.downcallHandle(
            kernel32.find("WaitForSingleObject").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT),
        )
    }

    private val getExitCodeProcessHandle: MethodHandle by lazy {
        linker.downcallHandle(
            kernel32.find("GetExitCodeProcess").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS),
        )
    }

    private val terminateProcessHandle: MethodHandle by lazy {
        linker.downcallHandle(
            kernel32.find("TerminateProcess").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT),
        )
    }

    private class ConPtySessionCtx(
        val arena: Arena,
        @Volatile var hPC: MemorySegment,
        @Volatile var hPipeInWrite: MemorySegment,
        @Volatile var hPipeOutRead: MemorySegment,
        @Volatile var hProcess: MemorySegment,
        @Volatile var hThread: MemorySegment,
        @Volatile var hJob: MemorySegment,
        @Volatile var attrList: MemorySegment,
        val ptyClosed: AtomicBoolean = AtomicBoolean(false),
    )

    private val nextHandle = AtomicLong(1L)
    private val sessions = ConcurrentHashMap<Long, ConPtySessionCtx>()

    private fun packCoord(cols: Int, rows: Int): Int {
        val x = cols.coerceIn(1, 32767)
        val y = rows.coerceIn(1, 32767)
        return (x and 0xFFFF) or ((y and 0xFFFF) shl 16)
    }

    private fun isValidHandle(h: MemorySegment): Boolean {
        val addr = h.address()
        return addr != 0L && addr != INVALID_HANDLE_VALUE
    }

    private fun closeHandleIfValid(h: MemorySegment): MemorySegment {
        if (isValidHandle(h)) {
            closeHandleHandle.invokeExact(h) as Int
        }
        return MemorySegment.NULL
    }

    @JvmStatic
    fun nativeStart(commandLine: String, workingDir: String?, cols: Int, rows: Int): Long {
        return nativeStartWithEnv(commandLine, workingDir, null, cols, rows)
    }

    @JvmStatic
    fun nativeStartWithEnv(
        commandLine: String,
        workingDir: String?,
        envBlock: String?,
        cols: Int,
        rows: Int,
    ): Long {
        val apis = conptyApis
        var hPipeInRead = MemorySegment.NULL
        var hPipeInWrite = MemorySegment.NULL
        var hPipeOutRead = MemorySegment.NULL
        var hPipeOutWrite = MemorySegment.NULL
        var hPC = MemorySegment.NULL
        var hJob = MemorySegment.NULL
        var attrList = MemorySegment.NULL
        var attrListInitialized = false
        val sessionArena = Arena.ofShared()

        try {
            Arena.ofConfined().use { tmp ->
                val pRead = tmp.allocate(ValueLayout.ADDRESS)
                val pWrite = tmp.allocate(ValueLayout.ADDRESS)

                if ((createPipeHandle.invokeExact(pRead, pWrite, MemorySegment.NULL, 64 * 1024) as Int) == 0) {
                    throw IOException("CreatePipe (stdin) failed")
                }
                hPipeInRead = pRead.get(ValueLayout.ADDRESS, 0L)
                hPipeInWrite = pWrite.get(ValueLayout.ADDRESS, 0L)

                if ((createPipeHandle.invokeExact(pRead, pWrite, MemorySegment.NULL, 256 * 1024) as Int) == 0) {
                    throw IOException("CreatePipe (stdout) failed")
                }
                hPipeOutRead = pRead.get(ValueLayout.ADDRESS, 0L)
                hPipeOutWrite = pWrite.get(ValueLayout.ADDRESS, 0L)

                val pHPC = tmp.allocate(ValueLayout.ADDRESS)
                val hr = apis.createPseudoConsole.invokeExact(
                    packCoord(cols, rows),
                    hPipeInRead,
                    hPipeOutWrite,
                    0,
                    pHPC,
                ) as Int
                if (hr < 0) {
                    throw IOException("CreatePseudoConsole failed (HRESULT=0x${hr.toUInt().toString(16)})")
                }
                hPC = pHPC.get(ValueLayout.ADDRESS, 0L)

                val pAttrSize = tmp.allocate(ValueLayout.JAVA_LONG)
                pAttrSize.set(ValueLayout.JAVA_LONG, 0L, 0L)
                initProcThreadAttrListHandle.invokeExact(MemorySegment.NULL, 1, 0, pAttrSize) as Int
                val attrSize = pAttrSize.get(ValueLayout.JAVA_LONG, 0L)
                if (attrSize <= 0L) {
                    throw IOException("InitializeProcThreadAttributeList size query failed")
                }

                attrList = sessionArena.allocate(attrSize, 8L)
                if ((initProcThreadAttrListHandle.invokeExact(attrList, 1, 0, pAttrSize) as Int) == 0) {
                    throw IOException("InitializeProcThreadAttributeList failed")
                }
                attrListInitialized = true

                if ((updateProcThreadAttrHandle.invokeExact(
                        attrList,
                        0,
                        PROC_THREAD_ATTRIBUTE_PSEUDOCONSOLE,
                        hPC,
                        ValueLayout.ADDRESS.byteSize(),
                        MemorySegment.NULL,
                        MemorySegment.NULL,
                    ) as Int) == 0
                ) {
                    throw IOException("UpdateProcThreadAttribute(PSEUDOCONSOLE) failed")
                }

                val candidateJob = createJobObjectWHandle.invokeExact(MemorySegment.NULL, MemorySegment.NULL) as MemorySegment
                if (isValidHandle(candidateJob)) {
                    val jeli = tmp.allocate(SIZEOF_JOBOBJECT_EXTENDED_LIMIT_INFORMATION, 8L)
                    jeli.fill(0)
                    jeli.set(ValueLayout.JAVA_INT, OFFSET_JELI_LIMIT_FLAGS, JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE)
                    val okJob = setInfoJobObjectHandle.invokeExact(
                        candidateJob,
                        JOB_OBJECT_EXTENDED_LIMIT_INFORMATION_CLASS,
                        jeli,
                        SIZEOF_JOBOBJECT_EXTENDED_LIMIT_INFORMATION.toInt(),
                    ) as Int
                    if (okJob != 0) {
                        hJob = candidateJob
                    } else {
                        closeHandleIfValid(candidateJob)
                    }
                }

                val siEx = tmp.allocate(SIZEOF_STARTUPINFOEXW, 8L)
                siEx.fill(0)
                siEx.set(ValueLayout.JAVA_INT, OFFSET_SI_CB, SIZEOF_STARTUPINFOEXW.toInt())
                siEx.set(ValueLayout.JAVA_INT, OFFSET_SI_DW_FLAGS, STARTF_USESTDHANDLES)
                siEx.set(ValueLayout.ADDRESS, OFFSET_SIEX_LP_ATTRIBUTE_LIST, attrList)

                val cmdBuf = tmp.allocateFrom(commandLine, StandardCharsets.UTF_16LE)
                val workDirBuf = if (!workingDir.isNullOrEmpty()) {
                    tmp.allocateFrom(workingDir, StandardCharsets.UTF_16LE)
                } else {
                    MemorySegment.NULL
                }

                var creationFlags = EXTENDED_STARTUPINFO_PRESENT
                val envSeg = if (!envBlock.isNullOrEmpty()) {
                    val chars = envBlock.toCharArray()
                    val seg = tmp.allocate((chars.size + 2L) * 2L, 2L)
                    MemorySegment.copy(chars, 0, seg, ValueLayout.JAVA_CHAR_UNALIGNED, 0L, chars.size)
                    seg.set(ValueLayout.JAVA_CHAR_UNALIGNED, chars.size * 2L, '\u0000')
                    seg.set(ValueLayout.JAVA_CHAR_UNALIGNED, (chars.size + 1L) * 2L, '\u0000')
                    creationFlags = creationFlags or CREATE_UNICODE_ENVIRONMENT
                    seg
                } else {
                    MemorySegment.NULL
                }

                val pi = tmp.allocate(SIZEOF_PROCESS_INFORMATION, 8L)
                pi.fill(0)

                val okProc = createProcessWHandle.invokeExact(
                    MemorySegment.NULL,
                    cmdBuf,
                    MemorySegment.NULL,
                    MemorySegment.NULL,
                    0,
                    creationFlags,
                    envSeg,
                    workDirBuf,
                    siEx,
                    pi,
                ) as Int

                hPipeInRead = closeHandleIfValid(hPipeInRead)
                hPipeOutWrite = closeHandleIfValid(hPipeOutWrite)

                if (okProc == 0) {
                    throw IOException("CreateProcessW failed")
                }

                val hProcess = pi.get(ValueLayout.ADDRESS, OFFSET_PI_HPROCESS)
                val hThread = pi.get(ValueLayout.ADDRESS, OFFSET_PI_HTHREAD)
                if (isValidHandle(hJob)) {
                    assignProcessToJobObjectHandle.invokeExact(hJob, hProcess) as Int
                }

                val ctx = ConPtySessionCtx(
                    arena = sessionArena,
                    hPC = hPC,
                    hPipeInWrite = hPipeInWrite,
                    hPipeOutRead = hPipeOutRead,
                    hProcess = hProcess,
                    hThread = hThread,
                    hJob = hJob,
                    attrList = attrList,
                )
                val id = nextHandle.getAndIncrement()
                sessions[id] = ctx
                return id
            }
        } catch (t: Throwable) {
            closeHandleIfValid(hPipeInRead)
            closeHandleIfValid(hPipeOutWrite)
            if (attrListInitialized && attrList.address() != 0L) {
                deleteProcThreadAttrListHandle.invoke(attrList)
            }
            if (isValidHandle(hPC)) {
                apis.closePseudoConsole.invoke(hPC)
            }
            closeHandleIfValid(hPipeInWrite)
            closeHandleIfValid(hPipeOutRead)
            closeHandleIfValid(hJob)
            sessionArena.close()
            if (t is IOException) throw t
            throw IOException("ConPTY start failed: ${t.message}", t)
        }
    }

    @JvmStatic
    fun nativeReadDirect(handle: Long, directBuf: ByteBuffer, maxLen: Int): Int {
        val ctx = sessions[handle] ?: return -1
        val pipe = ctx.hPipeOutRead
        if (!isValidHandle(pipe) || maxLen <= 0) return -1
        val seg = MemorySegment.ofBuffer(directBuf)
        Arena.ofConfined().use { tmp ->
            val pRead = tmp.allocate(ValueLayout.JAVA_INT)
            pRead.set(ValueLayout.JAVA_INT, 0L, 0)
            val ok = readFileHandle.invokeExact(pipe, seg, maxLen, pRead, MemorySegment.NULL) as Int
            val bytesRead = pRead.get(ValueLayout.JAVA_INT, 0L)
            if (ok == 0 || bytesRead == 0) return -1
            return bytesRead
        }
    }

    @JvmStatic
    fun nativeRead(handle: Long, buffer: ByteArray, maxLen: Int): Int {
        val ctx = sessions[handle] ?: return -1
        val pipe = ctx.hPipeOutRead
        if (!isValidHandle(pipe) || maxLen <= 0) return -1
        Arena.ofConfined().use { tmp ->
            val buf = tmp.allocate(maxLen.toLong())
            val pRead = tmp.allocate(ValueLayout.JAVA_INT)
            pRead.set(ValueLayout.JAVA_INT, 0L, 0)
            val ok = readFileHandle.invokeExact(pipe, buf, maxLen, pRead, MemorySegment.NULL) as Int
            val bytesRead = pRead.get(ValueLayout.JAVA_INT, 0L)
            if (ok == 0 || bytesRead == 0) return -1
            MemorySegment.copy(buf, ValueLayout.JAVA_BYTE, 0L, buffer, 0, bytesRead)
            return bytesRead
        }
    }

    @JvmStatic
    fun nativeWrite(handle: Long, data: ByteArray, offset: Int, length: Int): Int {
        val ctx = sessions[handle] ?: return 0
        val pipe = ctx.hPipeInWrite
        if (!isValidHandle(pipe) || length <= 0) return 0
        Arena.ofConfined().use { tmp ->
            val buf = tmp.allocate(length.toLong())
            MemorySegment.copy(data, offset, buf, ValueLayout.JAVA_BYTE, 0L, length)
            val pWritten = tmp.allocate(ValueLayout.JAVA_INT)
            var total = 0
            while (total < length) {
                pWritten.set(ValueLayout.JAVA_INT, 0L, 0)
                val slice = if (total == 0) buf else buf.asSlice(total.toLong())
                val ok = writeFileHandle.invokeExact(pipe, slice, length - total, pWritten, MemorySegment.NULL) as Int
                val written = pWritten.get(ValueLayout.JAVA_INT, 0L)
                if (ok == 0 || written == 0) break
                total += written
            }
            return total
        }
    }

    @JvmStatic
    fun nativeResize(handle: Long, cols: Int, rows: Int) {
        val ctx = sessions[handle] ?: return
        val hPC = ctx.hPC
        if (!isValidHandle(hPC) || ctx.ptyClosed.get()) return
        conptyApis.resizePseudoConsole.invokeExact(hPC, packCoord(cols, rows)) as Int
    }

    @JvmStatic
    fun nativeWaitForExit(handle: Long): Int {
        val ctx = sessions[handle] ?: return -1
        val proc = ctx.hProcess
        if (!isValidHandle(proc)) return -1
        waitForSingleObjectHandle.invokeExact(proc, INFINITE) as Int
        Arena.ofConfined().use { tmp ->
            val pCode = tmp.allocate(ValueLayout.JAVA_INT)
            pCode.set(ValueLayout.JAVA_INT, 0L, 0)
            getExitCodeProcessHandle.invokeExact(proc, pCode) as Int
            return pCode.get(ValueLayout.JAVA_INT, 0L)
        }
    }

    @JvmStatic
    fun nativeIsAlive(handle: Long): Boolean {
        val ctx = sessions[handle] ?: return false
        val proc = ctx.hProcess
        if (!isValidHandle(proc)) return false
        Arena.ofConfined().use { tmp ->
            val pCode = tmp.allocate(ValueLayout.JAVA_INT)
            pCode.set(ValueLayout.JAVA_INT, 0L, 0)
            val ok = getExitCodeProcessHandle.invokeExact(proc, pCode) as Int
            return ok != 0 && pCode.get(ValueLayout.JAVA_INT, 0L) == STILL_ACTIVE
        }
    }

    @JvmStatic
    fun nativeClosePseudoConsole(handle: Long) {
        val ctx = sessions[handle] ?: return
        if (!ctx.ptyClosed.compareAndSet(false, true)) return
        ctx.hPipeInWrite = closeHandleIfValid(ctx.hPipeInWrite)
        val hPC = ctx.hPC
        if (isValidHandle(hPC)) {
            ctx.hPC = MemorySegment.NULL
            conptyApis.closePseudoConsole.invoke(hPC)
        }
    }

    @JvmStatic
    fun nativeFree(handle: Long) {
        val ctx = sessions.remove(handle) ?: return
        ctx.hPipeInWrite = closeHandleIfValid(ctx.hPipeInWrite)
        val hPC = ctx.hPC
        if (isValidHandle(hPC)) {
            ctx.hPC = MemorySegment.NULL
            conptyApis.closePseudoConsole.invoke(hPC)
        }
        ctx.hPipeOutRead = closeHandleIfValid(ctx.hPipeOutRead)
        ctx.hJob = closeHandleIfValid(ctx.hJob)
        val proc = ctx.hProcess
        if (isValidHandle(proc)) {
            Arena.ofConfined().use { tmp ->
                val pCode = tmp.allocate(ValueLayout.JAVA_INT)
                pCode.set(ValueLayout.JAVA_INT, 0L, 0)
                val ok = getExitCodeProcessHandle.invokeExact(proc, pCode) as Int
                if (ok != 0 && pCode.get(ValueLayout.JAVA_INT, 0L) == STILL_ACTIVE) {
                    terminateProcessHandle.invokeExact(proc, 1) as Int
                }
            }
            ctx.hProcess = closeHandleIfValid(proc)
        }
        ctx.hThread = closeHandleIfValid(ctx.hThread)
        val attr = ctx.attrList
        if (attr.address() != 0L) {
            ctx.attrList = MemorySegment.NULL
            deleteProcThreadAttrListHandle.invoke(attr)
        }
        ctx.arena.close()
    }
}
