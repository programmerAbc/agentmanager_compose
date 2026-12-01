package com.agentmanager.service

import com.agentmanager.model.GitMonitorState
import com.agentmanager.model.GitScanState
import com.agentmanager.model.GitSnapshot
import com.agentmanager.model.RepoBranchState
import com.agentmanager.model.RepositoryBranch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.Closeable
import java.nio.charset.StandardCharsets
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardWatchEventKinds
import java.nio.file.WatchKey
import java.nio.file.WatchService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

data class DirtyCounts(
    val total: Int,
    val staged: Int,
    val modified: Int,
    val untracked: Int,
)

/**
 * Git 第一层子仓库与根仓库分支 + 未提交文件监控器（完整复刻 1.9.1 / 1.9.2 语义）：
 * - 仅扫描项目根目录和第一层直属子目录，不跟随符号链接 / junction；
 * - 使用 `--no-optional-locks status --porcelain=v1 -z --no-renames -unormal` 只读采集，严禁 trim；
 * - 监听根目录、第一层目录和实际 gitdir（HEAD / index）变更，辅以 5 秒校验与 30 秒发现重扫。
 */
class GitRepositoryMonitor(
    private val onSnapshot: (GitSnapshot) -> Unit,
) : Closeable {

    private val virtualExecutor = Executors.newThreadPerTaskExecutor(
        Thread.ofVirtual().name("agentmanager-git-", 0).factory(),
    )
    private val scope = CoroutineScope(SupervisorJob() + virtualExecutor.asCoroutineDispatcher())
    private val gitConcurrencyLimit = Semaphore(16)
    private val revisionCounter = AtomicLong(0)
    private val generationCounter = AtomicLong(0)

    private var activeProjectId: String? = null
    private var activeRootPath: Path? = null
    private var monitorJob: Job? = null
    private var watcherThread: Thread? = null
    private var activeWatchService: WatchService? = null

    @Volatile
    private var lastKnownRepos: List<DiscoveredRepo> = emptyList()

    private data class DiscoveredRepo(
        val id: String,
        val relativePath: String,
        val workTree: Path,
        val gitDir: Path,
    )

    fun startMonitoring(projectId: String, rootPathStr: String) {
        stopMonitoring()
        val gen = generationCounter.incrementAndGet()
        activeProjectId = projectId
        val rootPath = runCatching { Paths.get(rootPathStr).toAbsolutePath().normalize() }.getOrNull()
        activeRootPath = rootPath

        if (rootPath == null || !Files.isDirectory(rootPath)) {
            emitSnapshot(
                GitSnapshot(
                    projectId = projectId,
                    revision = revisionCounter.incrementAndGet(),
                    scanState = GitScanState.ERROR,
                    monitorState = GitMonitorState.POLLING,
                    error = "项目目录不存在",
                    checkedAt = System.currentTimeMillis(),
                ),
            )
            return
        }

        val gitExe = findGitExecutable()
        if (gitExe == null) {
            emitSnapshot(
                GitSnapshot(
                    projectId = projectId,
                    revision = revisionCounter.incrementAndGet(),
                    scanState = GitScanState.MISSING_GIT,
                    monitorState = GitMonitorState.POLLING,
                    error = "未在系统 PATH 中找到 git.exe",
                    checkedAt = System.currentTimeMillis(),
                ),
            )
            return
        }

        emitSnapshot(
            GitSnapshot(
                projectId = projectId,
                revision = revisionCounter.incrementAndGet(),
                scanState = GitScanState.SCANNING,
                monitorState = GitMonitorState.WATCHING,
                checkedAt = null,
            ),
        )

        monitorJob = scope.launch {
            var lastDiscoveryMs = 0L
            var watchOk = false

            suspend fun doFullScan(monitorState: GitMonitorState) {
                if (generationCounter.get() != gen) return
                val scanResult = discoverLevel1Repos(rootPath, gitExe)
                lastKnownRepos = scanResult.repos
                lastDiscoveryMs = System.currentTimeMillis()
                val branches = readAllRepoStatuses(scanResult.repos, gitExe)
                if (generationCounter.get() != gen) return
                val scanState = if (scanResult.skippedPaths.isNotEmpty()) GitScanState.PARTIAL else GitScanState.READY
                emitSnapshot(
                    GitSnapshot(
                        projectId = projectId,
                        revision = revisionCounter.incrementAndGet(),
                        scanState = scanState,
                        monitorState = monitorState,
                        scannedDirectories = scanResult.scannedDirectories,
                        skippedPaths = scanResult.skippedPaths,
                        repositories = branches,
                        checkedAt = System.currentTimeMillis(),
                    ),
                )
            }

            suspend fun doQuickRefresh(monitorState: GitMonitorState) {
                if (generationCounter.get() != gen) return
                val repos = lastKnownRepos
                val branches = readAllRepoStatuses(repos, gitExe)
                if (generationCounter.get() != gen) return
                emitSnapshot(
                    GitSnapshot(
                        projectId = projectId,
                        revision = revisionCounter.incrementAndGet(),
                        scanState = GitScanState.READY,
                        monitorState = monitorState,
                        scannedDirectories = repos.size,
                        repositories = branches,
                        checkedAt = System.currentTimeMillis(),
                    ),
                )
            }

            doFullScan(GitMonitorState.WATCHING)
            watchOk = startWatchers(gen, rootPath, lastKnownRepos) { needsRediscovery ->
                scope.launch {
                    delay(180L)
                    if (generationCounter.get() != gen) return@launch
                    val state = if (watchOk) GitMonitorState.WATCHING else GitMonitorState.POLLING
                    if (needsRediscovery) {
                        doFullScan(state)
                        watchOk = startWatchers(gen, rootPath, lastKnownRepos) { /* rebuilt on next cycle */ }
                    } else {
                        doQuickRefresh(state)
                    }
                }
            }

            while (isActive && generationCounter.get() == gen) {
                delay(5_000L)
                if (generationCounter.get() != gen) break
                val now = System.currentTimeMillis()
                val state = if (watchOk) GitMonitorState.WATCHING else GitMonitorState.POLLING
                if (now - lastDiscoveryMs >= 30_000L) {
                    doFullScan(state)
                } else {
                    doQuickRefresh(state)
                }
            }
        }
    }

    fun refreshNow() {
        val pid = activeProjectId ?: return
        val root = activeRootPath ?: return
        startMonitoring(pid, root.toString())
    }

    fun stopMonitoring() {
        generationCounter.incrementAndGet()
        monitorJob?.cancel()
        monitorJob = null
        closeWatchService()
        activeProjectId = null
        activeRootPath = null
        lastKnownRepos = emptyList()
    }

    private fun closeWatchService() {
        runCatching { activeWatchService?.close() }
        activeWatchService = null
        watcherThread?.interrupt()
        watcherThread = null
    }

    private fun startWatchers(
        gen: Long,
        rootPath: Path,
        repos: List<DiscoveredRepo>,
        onChange: (needsRediscovery: Boolean) -> Unit,
    ): Boolean {
        closeWatchService()
        val ws = runCatching { FileSystems.getDefault().newWatchService() }.getOrNull() ?: return false
        activeWatchService = ws

        val keyTypes = HashMap<WatchKey, Boolean>() // true = discovery dir, false = gitDir
        fun registerDir(dir: Path, isDiscovery: Boolean) {
            if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return
            runCatching {
                val key = dir.register(
                    ws,
                    StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_DELETE,
                    StandardWatchEventKinds.ENTRY_MODIFY,
                )
                keyTypes[key] = isDiscovery
            }
        }

        registerDir(rootPath, isDiscovery = true)
        for (repo in repos) {
            registerDir(repo.gitDir, isDiscovery = false)
        }

        watcherThread = Thread.ofVirtual().name("agentmanager-git-watch-$gen").start {
            var lastNotifyMs = 0L
            try {
                while (generationCounter.get() == gen) {
                    val key = ws.poll(1, TimeUnit.SECONDS) ?: continue
                    val isDiscovery = keyTypes[key] ?: false
                    var relevant = false
                    for (ev in key.pollEvents()) {
                        val name = ev.context()?.toString()?.lowercase().orEmpty()
                        if (isDiscovery) {
                            relevant = true
                        } else if (name == "head" || name == "index" || name.startsWith("head.") || name.startsWith("index.")) {
                            relevant = true
                        }
                    }
                    key.reset()
                    val now = System.currentTimeMillis()
                    if (relevant && now - lastNotifyMs >= 200L) {
                        lastNotifyMs = now
                        onChange(isDiscovery)
                    }
                }
            } catch (_: Exception) {
                // watch service closed
            }
        }
        return true
    }

    private suspend fun readAllRepoStatuses(
        repos: List<DiscoveredRepo>,
        gitExe: String,
    ): List<RepositoryBranch> {
        if (repos.size <= 1) {
            return repos.map { readRepoStatus(it, gitExe) }
        }
        return coroutineScope {
            repos.map { repo ->
                async {
                    gitConcurrencyLimit.withPermit {
                        readRepoStatus(repo, gitExe)
                    }
                }
            }.awaitAll()
        }
    }

    private fun emitSnapshot(snapshot: GitSnapshot) {
        onSnapshot(snapshot)
    }

    override fun close() {
        stopMonitoring()
        virtualExecutor.shutdownNow()
    }

    private data class DiscoveryResult(
        val repos: List<DiscoveredRepo>,
        val scannedDirectories: Int,
        val skippedPaths: List<String>,
    )

    private fun discoverLevel1Repos(rootPath: Path, gitExe: String): DiscoveryResult {
        val repos = mutableListOf<DiscoveredRepo>()
        val skipped = mutableListOf<String>()
        var scanned = 1

        // 1. 检查项目根目录自身
        probeGitDir(rootPath, gitExe)?.let { gitDir ->
            repos += DiscoveredRepo(
                id = ".",
                relativePath = "项目根目录",
                workTree = rootPath,
                gitDir = gitDir,
            )
        }

        // 2. 仅枚举第一层直属子目录（不跟随符号链接 / junction）
        try {
            Files.list(rootPath).use { stream ->
                val children = stream.toList().sortedBy { it.fileName.toString().lowercase() }
                for (child in children) {
                    val name = child.fileName?.toString() ?: continue
                    if (name.equals(".git", ignoreCase = true)) continue
                    if (isSymlinkOrReparse(child)) continue
                    if (!Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS)) continue
                    scanned++
                    probeGitDir(child, gitExe)?.let { gitDir ->
                        repos += DiscoveredRepo(
                            id = name,
                            relativePath = name,
                            workTree = child,
                            gitDir = gitDir,
                        )
                    }
                }
            }
        } catch (e: Exception) {
            skipped += rootPath.toString()
        }

        return DiscoveryResult(repos, scanned, skipped)
    }

    private fun isSymlinkOrReparse(path: Path): Boolean {
        if (Files.isSymbolicLink(path)) return true
        // Windows junction 检测：canonical path 与 normalized absolute path 不同通常为重解析点
        return runCatching {
            val abs = path.toAbsolutePath().normalize()
            val real = path.toRealPath()
            !abs.toString().equals(real.toString(), ignoreCase = true)
        }.getOrDefault(false)
    }

    private fun probeGitDir(dir: Path, gitExe: String): Path? {
        val dotGit = dir.resolve(".git")
        if (!Files.exists(dotGit, LinkOption.NOFOLLOW_LINKS)) return null
        if (Files.isDirectory(dotGit, LinkOption.NOFOLLOW_LINKS)) {
            return dotGit
        }
        if (Files.isRegularFile(dotGit, LinkOption.NOFOLLOW_LINKS)) {
            // worktree / submodule 的 .git 文件指针
            val content = runCatching { Files.readString(dotGit, StandardCharsets.UTF_8).trim() }.getOrNull()
            if (content != null && content.startsWith("gitdir:", ignoreCase = true)) {
                val rawTarget = content.substring(7).trim()
                val resolved = runCatching {
                    val p = Paths.get(rawTarget)
                    if (p.isAbsolute) p.normalize() else dir.resolve(p).normalize()
                }.getOrNull()
                if (resolved != null && Files.isDirectory(resolved)) {
                    return resolved
                }
            }
            // 回退到 git rev-parse --absolute-git-dir
            val out = runGit(gitExe, dir, null, listOf("rev-parse", "--absolute-git-dir"))
            if (out != null && out.exitCode == 0) {
                val p = runCatching { Paths.get(out.stdout.trim()).normalize() }.getOrNull()
                if (p != null && Files.isDirectory(p)) return p
            }
        }
        return null
    }

    private fun readRepoStatus(repo: DiscoveredRepo, gitExe: String): RepositoryBranch {
        val now = System.currentTimeMillis()
        // 1. 读取 HEAD
        val headFile = repo.gitDir.resolve("HEAD")
        val headText = runCatching { Files.readString(headFile, StandardCharsets.UTF_8).trim() }.getOrNull()

        var branch: String? = null
        var shortOid: String? = null
        var state = RepoBranchState.ERROR
        var errorMsg: String? = null

        if (headText != null && headText.startsWith("ref:", ignoreCase = true)) {
            val refName = headText.substring(4).trim()
            branch = refName.removePrefix("refs/heads/")
            // 检查是否为尚无提交（unborn）
            val revOut = runGit(gitExe, repo.workTree, repo.gitDir, listOf("rev-parse", "--short", "HEAD"))
            if (revOut != null && revOut.exitCode == 0 && revOut.stdout.trim().isNotEmpty()) {
                shortOid = revOut.stdout.trim()
                state = RepoBranchState.BRANCH
            } else {
                state = RepoBranchState.UNBORN
            }
        } else if (headText != null && headText.matches(Regex("^[0-9a-fA-F]{7,64}$"))) {
            shortOid = headText.take(7)
            state = RepoBranchState.DETACHED
        } else {
            // 回退用 git 命令读取
            val sym = runGit(gitExe, repo.workTree, repo.gitDir, listOf("symbolic-ref", "--short", "HEAD"))
            if (sym != null && sym.exitCode == 0 && sym.stdout.trim().isNotEmpty()) {
                branch = sym.stdout.trim()
                val rev = runGit(gitExe, repo.workTree, repo.gitDir, listOf("rev-parse", "--short", "HEAD"))
                if (rev != null && rev.exitCode == 0 && rev.stdout.trim().isNotEmpty()) {
                    shortOid = rev.stdout.trim()
                    state = RepoBranchState.BRANCH
                } else {
                    state = RepoBranchState.UNBORN
                }
            } else {
                val rev = runGit(gitExe, repo.workTree, repo.gitDir, listOf("rev-parse", "--short", "HEAD"))
                if (rev != null && rev.exitCode == 0 && rev.stdout.trim().isNotEmpty()) {
                    shortOid = rev.stdout.trim()
                    state = RepoBranchState.DETACHED
                } else {
                    state = RepoBranchState.ERROR
                    errorMsg = "无法读取 HEAD"
                }
            }
        }

        // 2. 采集未提交文件数（只读，--no-optional-locks，严禁对 -z 输出 trim）
        var dirtyCount: Int? = null
        var stagedCount = 0
        var modifiedCount = 0
        var untrackedCount = 0

        if (state != RepoBranchState.ERROR) {
            val statusOut = runGit(
                gitExe = gitExe,
                workTree = repo.workTree,
                gitDir = repo.gitDir,
                args = listOf("--no-optional-locks", "status", "--porcelain=v1", "-z", "--no-renames", "-unormal"),
            )
            if (statusOut != null && statusOut.exitCode == 0) {
                val parsed = parsePorcelainStatus(statusOut.stdout)
                dirtyCount = parsed.total
                stagedCount = parsed.staged
                modifiedCount = parsed.modified
                untrackedCount = parsed.untracked
            }
        }

        return RepositoryBranch(
            id = repo.id,
            relativePath = repo.relativePath,
            branch = branch,
            shortOid = shortOid,
            state = state,
            dirtyCount = dirtyCount,
            stagedCount = stagedCount,
            modifiedCount = modifiedCount,
            untrackedCount = untrackedCount,
            error = errorMsg,
            lastSuccessAt = if (state != RepoBranchState.ERROR) now else null,
        )
    }

    private data class GitExecResult(val exitCode: Int, val stdout: String)

    private fun runGit(gitExe: String, workTree: Path, gitDir: Path?, args: List<String>): GitExecResult? {
        return try {
            val cmd = mutableListOf(gitExe)
            if (gitDir != null) {
                cmd += "--git-dir=${gitDir.toAbsolutePath()}"
                cmd += "--work-tree=${workTree.toAbsolutePath()}"
            }
            cmd.addAll(args)

            val pb = ProcessBuilder(cmd)
            pb.directory(workTree.toFile())
            // 删除继承的 GIT_* 环境变量防止向上误读父仓库
            val env = pb.environment()
            env.keys.filter { it.startsWith("GIT_", ignoreCase = true) }.forEach { env.remove(it) }
            pb.redirectErrorStream(false)

            val proc = pb.start()
            val stdout = proc.inputStream.readBytes().toString(StandardCharsets.UTF_8)
            val finished = proc.waitFor(4, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return null
            }
            GitExecResult(proc.exitValue(), stdout)
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        fun findGitExecutable(): String? = ShellDetector.findInPath("git.exe")

        /**
         * 解析 `git status --porcelain=v1 -z --no-renames -unormal` 输出。
         * 注意：严禁对 output 调用 trim()，否则首行如 " M foo.txt" 的前导空格会被吞掉！
         */
        fun parsePorcelainStatus(output: String): DirtyCounts {
            if (output.isEmpty()) return DirtyCounts(0, 0, 0, 0)
            var total = 0
            var staged = 0
            var modified = 0
            var untracked = 0

            val records = output.split('\u0000')
            for (rec in records) {
                if (rec.length < 3) continue
                val x = rec[0]
                val y = rec[1]
                if (x == '!' && y == '!') continue
                if (x == '?' && y == '?') {
                    total++
                    untracked++
                } else {
                    total++
                    if (x != ' ' && x != '?') staged++
                    if (y != ' ' && y != '?') modified++
                }
            }
            return DirtyCounts(total = total, staged = staged, modified = modified, untracked = untracked)
        }
    }
}
