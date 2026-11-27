package com.agentmanager.ui.sidebar

import com.agentmanager.model.Project

data class FuzzyMatchResult(
    val score: Double,
    val nameIndices: Set<Int>,
    val pathIndices: Set<Int>,
)

/**
 * 侧栏项目模糊搜索（fzy 风格动态规划，复刻 M11 规则）：
 * - 按空格拆分为多个词，全部命中（AND）才保留；
 * - 每个词优先匹配项目名称（+10000 分），其次匹配侧栏缩写路径的某一级目录名（不跨 \）；
 * - 返回码点索引集合供 UI 高亮。
 */
object FuzzyMatcher {
    /** 将完整路径缩写为「盘符:\…\上级\目录」格式 */
    fun abbreviatePath(rawPath: String): String {
        val normalized = rawPath.replace('/', '\\').trimEnd('\\')
        val parts = normalized.split('\\').filter { it.isNotEmpty() }
        if (parts.size <= 3) return normalized
        return "${parts.first()}\\…\\${parts[parts.size - 2]}\\${parts.last()}"
    }

    fun matchProject(project: Project, query: String): FuzzyMatchResult? {
        val terms = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (terms.isEmpty()) {
            return FuzzyMatchResult(0.0, emptySet(), emptySet())
        }
        val abbrPath = abbreviatePath(project.path)
        var totalScore = 0.0
        val nameHits = mutableSetOf<Int>()
        val pathHits = mutableSetOf<Int>()

        for (term in terms) {
            val nameMatch = scoreSubsequence(term, project.name)
            if (nameMatch != null) {
                totalScore += 10_000.0 + nameMatch.score
                nameHits.addAll(nameMatch.indices)
                continue
            }
            // 在缩写路径各目录段内匹配（跳过 "…" 且不跨 '\'）
            var bestPathMatch: SegmentMatch? = null
            var offset = 0
            val segments = abbrPath.split('\\')
            for (seg in segments) {
                if (seg != "…" && seg.isNotEmpty()) {
                    val m = scoreSubsequence(term, seg)
                    if (m != null && (bestPathMatch == null || m.score > bestPathMatch.score)) {
                        bestPathMatch = SegmentMatch(m.score, m.indices.map { it + offset })
                    }
                }
                offset += seg.length + 1
            }
            if (bestPathMatch == null) return null
            totalScore += bestPathMatch.score
            pathHits.addAll(bestPathMatch.indices)
        }
        return FuzzyMatchResult(totalScore, nameHits, pathHits)
    }

    data class SegmentMatch(val score: Double, val indices: List<Int>)

    fun scoreSubsequence(needleRaw: String, haystackRaw: String): SegmentMatch? {
        val needle = needleRaw.lowercase()
        val haystack = haystackRaw.lowercase()
        val n = needle.length
        val m = haystack.length
        if (n == 0) return SegmentMatch(0.0, emptyList())
        if (n > m) return null

        // 快速检查是否为子序列
        var ni = 0
        for (hi in 0 until m) {
            if (haystack[hi] == needle[ni]) {
                ni++
                if (ni == n) break
            }
        }
        if (ni < n) return null

        val bonus = DoubleArray(m) { j -> charBonus(haystackRaw, j) }
        val negInf = -1e12
        val d = Array(n) { DoubleArray(m) { negInf } }
        val mArr = Array(n) { DoubleArray(m) { negInf } }

        for (i in 0 until n) {
            var prevScore = negInf
            val gapPenalty = if (i == n - 1) -0.005 else -0.01
            for (j in i until m) {
                if (needle[i] == haystack[j]) {
                    val score = if (i == 0) {
                        j * -0.005 + bonus[j]
                    } else {
                        val consecutive = d[i - 1][j - 1] + 1.0
                        val nonConsecutive = mArr[i - 1][j - 1] + bonus[j]
                        maxOf(consecutive, nonConsecutive)
                    }
                    d[i][j] = score
                    prevScore = maxOf(score, prevScore + gapPenalty)
                    mArr[i][j] = prevScore
                } else {
                    d[i][j] = negInf
                    prevScore += gapPenalty
                    mArr[i][j] = prevScore
                }
            }
        }

        // 回溯最优匹配位置
        val positions = IntArray(n)
        var bestEnd = n - 1
        for (j in n until m) {
            if (d[n - 1][j] > d[n - 1][bestEnd]) {
                bestEnd = j
            }
        }
        var curI = n - 1
        var curJ = bestEnd
        var matchRequired = true
        while (curI >= 0) {
            while (curJ >= curI) {
                if (d[curI][curJ] > negInf / 2 && (matchRequired || d[curI][curJ] >= mArr[curI][curJ] - 1e-9)) {
                    positions[curI] = curJ
                    matchRequired = curI > 0 && curJ > 0 &&
                        kotlin.math.abs(d[curI][curJ] - (d[curI - 1][curJ - 1] + 1.0)) < 1e-9
                    curJ--
                    break
                }
                curJ--
            }
            curI--
        }
        return SegmentMatch(d[n - 1][bestEnd], positions.toList())
    }

    private fun charBonus(text: String, index: Int): Double {
        if (index == 0) return 0.9
        val prev = text[index - 1]
        val curr = text[index]
        return when {
            prev == '\\' || prev == '/' -> 0.9
            prev == '-' || prev == '_' || prev == ' ' -> 0.8
            prev == '.' -> 0.6
            prev.isLowerCase() && curr.isUpperCase() -> 0.7
            else -> 0.0
        }
    }
}
