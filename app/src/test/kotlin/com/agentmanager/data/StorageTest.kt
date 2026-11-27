package com.agentmanager.data

import com.agentmanager.model.AppSettings
import com.agentmanager.model.CursorStyle
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class StorageTest {
    @Test
    fun `ProjectStore persists, deduplicates case-insensitively, stars, and renames`(@TempDir tempDir: Path) {
        val dbFile = tempDir.resolve("agentmanager.db")
        ProjectStore(dbFile).use { store ->
            val p1 = store.add("D:\\Demo\\MyRepo\\")
            val p1Dup = store.add("d:\\demo\\myrepo")
            assertEquals(p1.id, p1Dup.id)
            assertEquals("MyRepo", p1.name)

            assertTrue(store.rename(p1.id, "RenamedRepo"))
            assertTrue(store.setStarred(p1.id, true))

            val listed = store.list()
            assertEquals(1, listed.size)
            assertEquals("RenamedRepo", listed.first().name)
            assertTrue(listed.first().starred)
        }
    }

    @Test
    fun `SettingsStore atomically saves and sanitizes out-of-range fields`(@TempDir tempDir: Path) {
        val file = tempDir.resolve("settings.json")
        val store = SettingsStore(file)
        val updated = store.update {
            it.copy(
                fontSize = 99,
                sidebarWidth = 50,
                themeSeed = "#ffffff",
                cursorStyle = CursorStyle.UNDERLINE.id,
            )
        }
        assertEquals(AppSettings.MAX_FONT_SIZE, updated.fontSize)
        assertEquals(AppSettings.MIN_SIDEBAR_WIDTH, updated.sidebarWidth)
        assertEquals("#FFFFFF", updated.themeSeed)
        assertEquals(CursorStyle.UNDERLINE, updated.cursorStyleEnum)

        // 重新加载验证落盘
        val reloaded = SettingsStore(file).get()
        assertEquals(updated, reloaded)
        assertTrue(Files.exists(file))
    }
}
