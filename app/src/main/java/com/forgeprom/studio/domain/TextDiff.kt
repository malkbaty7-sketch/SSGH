package com.forgeprom.studio.domain

enum class DiffLineKind { UNCHANGED, ADDED, REMOVED }

data class DiffLine(
    val kind: DiffLineKind,
    val text: String
)

/**
 * Pure Kotlin line-based diff (LCS) for comparing prompt versions in EditorScreen.
 */
object TextDiff {

    fun diffLines(oldText: String, newText: String): List<DiffLine> {
        val oldLines = if (oldText.isEmpty()) emptyList() else oldText.lines()
        val newLines = if (newText.isEmpty()) emptyList() else newText.lines()
        val n = oldLines.size
        val m = newLines.size

        // Guard against huge inputs to keep UI instant.
        if (n * m > 40_000) {
            return oldLines.map { DiffLine(DiffLineKind.REMOVED, it) } +
                newLines.map { DiffLine(DiffLineKind.ADDED, it) }
        }

        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i][j] = if (oldLines[i] == newLines[j]) {
                    dp[i + 1][j + 1] + 1
                } else {
                    maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }

        val result = mutableListOf<DiffLine>()
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                oldLines[i] == newLines[j] -> {
                    result.add(DiffLine(DiffLineKind.UNCHANGED, oldLines[i]))
                    i++
                    j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    result.add(DiffLine(DiffLineKind.REMOVED, oldLines[i]))
                    i++
                }
                else -> {
                    result.add(DiffLine(DiffLineKind.ADDED, newLines[j]))
                    j++
                }
            }
        }
        while (i < n) result.add(DiffLine(DiffLineKind.REMOVED, oldLines[i++]))
        while (j < m) result.add(DiffLine(DiffLineKind.ADDED, newLines[j++]))
        return result
    }

    /** ملخص عددي للفرق (تعميق 2): أسطر مضافة/محذوفة/ثابتة وتشابه 0..1. */
    data class DiffStats(
        val added: Int,
        val removed: Int,
        val unchanged: Int,
        val similarity: Double
    ) {
        val isIdentical: Boolean get() = added == 0 && removed == 0
        fun labelAr(): String =
            if (isIdentical) "لا فرق بين النسختين."
            else "أُضيف $added سطرًا وحُذف $removed وبقي $unchanged ثابتًا " +
                "(تشابه ${(similarity * 100).toInt()}٪)."
    }

    fun stats(oldText: String, newText: String): DiffStats {
        val lines = diffLines(oldText, newText)
        val added = lines.count { it.kind == DiffLineKind.ADDED }
        val removed = lines.count { it.kind == DiffLineKind.REMOVED }
        val unchanged = lines.count { it.kind == DiffLineKind.UNCHANGED }
        val total = added + removed + unchanged
        val similarity = if (total == 0) 1.0 else unchanged.toDouble() / total
        return DiffStats(added, removed, unchanged, similarity)
    }
}
