package com.agentmanager.ui.sidebar

import com.agentmanager.model.Project
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FuzzyMatcherTest {
    private fun proj(name: String, path: String) = Project(
        id = name,
        name = name,
        path = path,
        createdAt = 0L,
    )

    @Test
    fun `matches subsequence in project name and prioritizes name over path`() {
        val byName = proj("agentmanager", "D:\\workspace\\repo1")
        val byPath = proj("other", "D:\\develop\\workspace_lab3\\agentmanager")

        val m1 = FuzzyMatcher.matchProject(byName, "agm")
        val m2 = FuzzyMatcher.matchProject(byPath, "agm")

        assertNotNull(m1)
        assertNotNull(m2)
        assertTrue(m1!!.score > m2!!.score)
        assertTrue(m1.nameIndices.containsAll(listOf(0, 1, 5)))
    }

    @Test
    fun `multi-term query requires all terms and ignores hidden ellipsis path segments`() {
        val p = proj("demo", "D:\\very_secret_hidden\\workspace_lab3\\demo")
        assertEquals("D:\\…\\workspace_lab3\\demo", FuzzyMatcher.abbreviatePath(p.path))
        assertNull(FuzzyMatcher.matchProject(p, "secret"))
        assertNotNull(FuzzyMatcher.matchProject(p, "demo lab3"))
    }
}
