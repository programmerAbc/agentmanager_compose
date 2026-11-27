package com.agentmanager.ui.sidebar

/**
 * 侧栏「活跃」分组（复刻 M22 规则）：
 * - 助手进入 working / waiting 时加入，新加入的排在最前；
 * - 已在列表中的项目不因再次工作而移动位置；
 * - 最多 10 个，第 11 个加入时移出静默最久（非忙碌优先，其次 lastActive 最小，再其次最早加入）的项目；
 * - 仅存内存，不持久化。
 */
class ActiveList(
    private val maxSize: Int = 10,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private data class Entry(
        val id: String,
        var busy: Boolean,
        var lastActive: Long,
        val joinedAt: Long,
    )

    private val entries = mutableListOf<Entry>()
    private var seq = 0L

    fun ids(): List<String> = entries.map { it.id }

    fun contains(id: String): Boolean = entries.any { it.id == id }

    /** 返回成员列表是否发生变化 */
    fun update(id: String, busy: Boolean): Boolean {
        val now = clock()
        val existing = entries.find { it.id == id }
        if (existing != null) {
            if (existing.busy != busy) {
                existing.busy = busy
                existing.lastActive = now
            }
            return false
        }
        if (!busy) return false

        // 新增到最前面
        val newEntry = Entry(id = id, busy = true, lastActive = now, joinedAt = ++seq)
        if (entries.size >= maxSize) {
            val victim = pickEvictionVictim()
            if (victim != null) {
                entries.remove(victim)
            }
        }
        entries.add(0, newEntry)
        return true
    }

    fun remove(id: String): Boolean = entries.removeAll { it.id == id }

    fun retain(validIds: Set<String>): Boolean = entries.removeAll { it.id !in validIds }

    private fun pickEvictionVictim(): Entry? {
        if (entries.isEmpty()) return null
        val idleCandidates = entries.filter { !it.busy }
        val pool = idleCandidates.ifEmpty { entries }
        return pool.minWithOrNull(compareBy<Entry>({ it.lastActive }, { it.joinedAt }))
    }
}
