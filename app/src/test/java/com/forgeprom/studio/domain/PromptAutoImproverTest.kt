package com.forgeprom.studio.domain

import org.junit.Assert.assertTrue
import org.junit.Test

class PromptAutoImproverTest {
    @Test
    fun instructionCarriesScoreMissingFindingsAndOriginalPrompt() {
        val instruction = PromptAutoImprover.buildImprovementInstruction(
            currentPrompt = "موجهي الأصلي",
            report = QualityReportData(
                score = 55,
                missing = listOf("قسم الاختبارات"),
                findings = listOf("الهدف غير محدد")
            ),
            critique = CritiqueData(
                strengths = emptyList(),
                weaknesses = listOf("نطاق واسع"),
                risks = emptyList(),
                suggestions = listOf("ضيّق النطاق")
            )
        )
        assertTrue(instruction.contains("55/100"))
        assertTrue(instruction.contains("قسم الاختبارات"))
        assertTrue(instruction.contains("الهدف غير محدد"))
        assertTrue(instruction.contains("نطاق واسع"))
        assertTrue(instruction.contains("ضيّق النطاق"))
        assertTrue(instruction.endsWith("موجهي الأصلي"))
    }
}
