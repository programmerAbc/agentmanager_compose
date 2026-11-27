package com.agentmanager.data

import com.agentmanager.model.Project
import java.io.Closeable
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.sql.Connection
import java.sql.DriverManager
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * SQLite 项目存储（schema version 2，兼容 WAL 模式与损坏自动备份恢复）。
 */
class ProjectStore(private val dbPath: Path) : Closeable {
    private var conn: Connection

    init {
        Files.createDirectories(dbPath.parent)
        conn = openOrRecover(dbPath)
    }

    private fun openOrRecover(path: Path): Connection {
        return try {
            val c = openConnection(path)
            verifyIntegrity(c)
            migrateSchema(c)
            c
        } catch (_: Exception) {
            backupCorruptedFiles(path)
            try {
                val c = openConnection(path)
                migrateSchema(c)
                c
            } catch (_: Exception) {
                // 极端情况回退到内存数据库保证应用不崩溃
                DriverManager.getConnection("jdbc:sqlite::memory:").also { migrateSchema(it) }
            }
        }
    }

    private fun openConnection(path: Path): Connection {
        val c = DriverManager.getConnection("jdbc:sqlite:${path.toAbsolutePath()}")
        c.createStatement().use { st ->
            st.execute("PRAGMA journal_mode=WAL;")
            st.execute("PRAGMA synchronous=FULL;")
            st.execute("PRAGMA busy_timeout=3000;")
        }
        return c
    }

    private fun verifyIntegrity(c: Connection) {
        c.createStatement().use { st ->
            st.executeQuery("PRAGMA quick_check;").use { rs ->
                if (!rs.next() || rs.getString(1) != "ok") {
                    error("SQLite integrity check failed")
                }
            }
        }
    }

    private fun backupCorruptedFiles(path: Path) {
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        listOf(
            path,
            path.resolveSibling("${path.fileName}-wal"),
            path.resolveSibling("${path.fileName}-shm"),
        ).forEach { f ->
            if (Files.exists(f)) {
                runCatching {
                    Files.move(f, f.resolveSibling("${f.fileName}.bak-$stamp"))
                }
            }
        }
    }

    private fun migrateSchema(c: Connection) {
        val version = c.createStatement().use { st ->
            st.executeQuery("PRAGMA user_version;").use { rs ->
                if (rs.next()) rs.getInt(1) else 0
            }
        }
        if (version < 1) {
            c.autoCommit = false
            try {
                c.createStatement().use { st ->
                    st.execute(
                        """
                        CREATE TABLE IF NOT EXISTS projects (
                            id TEXT PRIMARY KEY,
                            name TEXT NOT NULL,
                            path TEXT NOT NULL,
                            path_key TEXT NOT NULL UNIQUE,
                            sort_order INTEGER NOT NULL,
                            created_at INTEGER NOT NULL,
                            last_opened_at INTEGER,
                            starred INTEGER NOT NULL DEFAULT 0
                        );
                        """.trimIndent(),
                    )
                    st.execute("PRAGMA user_version = 2;")
                }
                c.commit()
            } catch (e: Exception) {
                c.rollback()
                throw e
            } finally {
                c.autoCommit = true
            }
        } else if (version == 1) {
            c.autoCommit = false
            try {
                c.createStatement().use { st ->
                    st.execute("ALTER TABLE projects ADD COLUMN starred INTEGER NOT NULL DEFAULT 0;")
                    st.execute("PRAGMA user_version = 2;")
                }
                c.commit()
            } catch (e: Exception) {
                c.rollback()
                throw e
            } finally {
                c.autoCommit = true
            }
        }
    }

    @Synchronized
    fun list(): List<Project> {
        val result = mutableListOf<Project>()
        conn.prepareStatement(
            "SELECT id, name, path, created_at, last_opened_at, starred FROM projects ORDER BY sort_order ASC, created_at ASC",
        ).use { ps ->
            ps.executeQuery().use { rs ->
                while (rs.next()) {
                    val lastOpened = rs.getObject("last_opened_at")?.let { (it as Number).toLong() }
                    result += Project(
                        id = rs.getString("id"),
                        name = rs.getString("name"),
                        path = rs.getString("path"),
                        createdAt = rs.getLong("created_at"),
                        lastOpenedAt = lastOpened,
                        starred = rs.getInt("starred") != 0,
                    )
                }
            }
        }
        return result
    }

    @Synchronized
    fun add(rawPath: String): Project {
        val normalizedPath = normalizeDisplayPath(rawPath)
        val pathKey = normalizePathKey(normalizedPath)

        // 若路径已存在则返回已有项目
        findByPathKey(pathKey)?.let { return it }

        val id = UUID.randomUUID().toString()
        val name = Paths.get(normalizedPath).fileName?.toString()?.takeIf { it.isNotBlank() } ?: normalizedPath
        val now = System.currentTimeMillis()
        val nextOrder = conn.createStatement().use { st ->
            st.executeQuery("SELECT COALESCE(MAX(sort_order), -1) + 1 FROM projects").use { rs ->
                if (rs.next()) rs.getInt(1) else 0
            }
        }

        conn.prepareStatement(
            """
            INSERT INTO projects (id, name, path, path_key, sort_order, created_at, last_opened_at, starred)
            VALUES (?, ?, ?, ?, ?, ?, NULL, 0)
            """.trimIndent(),
        ).use { ps ->
            ps.setString(1, id)
            ps.setString(2, name)
            ps.setString(3, normalizedPath)
            ps.setString(4, pathKey)
            ps.setInt(5, nextOrder)
            ps.setLong(6, now)
            ps.executeUpdate()
        }

        return Project(
            id = id,
            name = name,
            path = normalizedPath,
            createdAt = now,
            lastOpenedAt = null,
            starred = false,
        )
    }

    private fun findByPathKey(pathKey: String): Project? {
        conn.prepareStatement(
            "SELECT id, name, path, created_at, last_opened_at, starred FROM projects WHERE path_key = ?",
        ).use { ps ->
            ps.setString(1, pathKey)
            ps.executeQuery().use { rs ->
                if (rs.next()) {
                    val lastOpened = rs.getObject("last_opened_at")?.let { (it as Number).toLong() }
                    return Project(
                        id = rs.getString("id"),
                        name = rs.getString("name"),
                        path = rs.getString("path"),
                        createdAt = rs.getLong("created_at"),
                        lastOpenedAt = lastOpened,
                        starred = rs.getInt("starred") != 0,
                    )
                }
            }
        }
        return null
    }

    @Synchronized
    fun rename(id: String, newName: String): Boolean {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return false
        conn.prepareStatement("UPDATE projects SET name = ? WHERE id = ?").use { ps ->
            ps.setString(1, trimmed)
            ps.setString(2, id)
            return ps.executeUpdate() > 0
        }
    }

    @Synchronized
    fun remove(id: String): Boolean {
        conn.prepareStatement("DELETE FROM projects WHERE id = ?").use { ps ->
            ps.setString(1, id)
            return ps.executeUpdate() > 0
        }
    }

    @Synchronized
    fun touch(id: String): Boolean {
        conn.prepareStatement("UPDATE projects SET last_opened_at = ? WHERE id = ?").use { ps ->
            ps.setLong(1, System.currentTimeMillis())
            ps.setString(2, id)
            return ps.executeUpdate() > 0
        }
    }

    @Synchronized
    fun setStarred(id: String, starred: Boolean): Boolean {
        conn.prepareStatement("UPDATE projects SET starred = ? WHERE id = ?").use { ps ->
            ps.setInt(1, if (starred) 1 else 0)
            ps.setString(2, id)
            return ps.executeUpdate() > 0
        }
    }

    @Synchronized
    override fun close() {
        runCatching {
            conn.createStatement().use { it.execute("PRAGMA wal_checkpoint(TRUNCATE);") }
        }
        runCatching { conn.close() }
    }

    companion object {
        fun normalizeDisplayPath(raw: String): String {
            val resolved = Paths.get(raw.trim()).toAbsolutePath().normalize().toString()
            return if (resolved.length > 3 && (resolved.endsWith("\\") || resolved.endsWith("/"))) {
                resolved.trimEnd('\\', '/')
            } else {
                resolved
            }
        }

        fun normalizePathKey(raw: String): String {
            return normalizeDisplayPath(raw).lowercase()
        }
    }
}
