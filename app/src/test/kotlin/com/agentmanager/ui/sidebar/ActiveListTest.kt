package com.agentmanager.ui.sidebar

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ActiveListTest {
    @Test
    fun `adds busy items to front and does not reorder existing items`() {
        var now = 100L
        val list = ActiveList(maxSize = 3, clock = { ++now })

        assertFalse(list.update("a", busy = false))
        assertTrue(list.update("a", busy = true))
        assertTrue(list.update("b", busy = true))
        assertEquals(listOf("b", "a"), list.ids())

        // 已存在项再次进入 busy 不挪位置
        assertFalse(list.update("a", busy = false))
        assertFalse(list.update("a", busy = true))
        assertEquals(listOf("b", "a"), list.ids())
    }

    @Test
    fun `evicts longest-idle non-busy item first when exceeding maxSize`() {
        var now = 100L
        val list = ActiveList(maxSize = 3, clock = { ++now })

        list.update("p1", busy = true)
        list.update("p2", busy = true)
        list.update("p3", busy = true)
        // p2 先变空闲，p1 保持 busy，p3 稍后变空闲
        list.update("p2", busy = false)
        now += 50
        list.update("p3", busy = false)

        // 加入 p4，应淘汰静默最久的 p2
        assertTrue(list.update("p4", busy = true))
        assertEquals(listOf("p4", "p3", "p1"), list.ids())
    }
}
