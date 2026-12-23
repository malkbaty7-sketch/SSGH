package com.forgeprom.studio.core.ai

import com.forgeprom.studio.core.data.AnalysisEntity
import com.forgeprom.studio.core.data.EditorFileEntity
import com.forgeprom.studio.core.data.ImageAnalysisEntity
import com.forgeprom.studio.core.data.ProjectEntity
import com.forgeprom.studio.core.data.ProjectMessageContext
import com.forgeprom.studio.core.data.PromptEntity
import com.forgeprom.studio.domain.ImportedContentGuard

/** عنصر سياق واحد قابل للإدراج/الاستبعاد والتحرير قبل الإرسال. */
data class ContextItem(
    val id: String,
    val labelAr: String,
    val text: String,
    val included: Boolean = true
)

/** تعديل مستخدم على عنصر: استبعاد أو نص محرر يحل محل الأصلي لهذا الإرسال. */
data class ContextItemOverride(
    val included: Boolean = true,
    val editedText: String? = null
)

/** يبني سياقاً مشتركاً محدود الحجم من ذاكرة المشروع وآثاره ومحادثاته السابقة. */
internal object ProjectContextBuilder {
    const val MAX_CONTEXT_CHARS = 7_000

    fun items(
        project: ProjectEntity,
        prompts: List<PromptEntity>,
        analyses: List<AnalysisEntity>,
        previousMessages: List<ProjectMessageContext>,
        editorFiles: List<EditorFileEntity> = emptyList(),
        imageAnalyses: List<ImageAnalysisEntity> = emptyList()
    ): List<ContextItem> = buildList {
        add(ContextItem("project", "اسم المشروع", "المشروع: ${project.name}"))
        if (project.description.isNotBlank()) {
            add(
                ContextItem(
                    "description", "وصف/ذاكرة المشروع",
                    "وصف/ذاكرة المشروع المعتمدة:\n${project.description.trim()}"
                )
            )
        }
        if (project.tags.isNotBlank()) {
            add(ContextItem("tags", "وسوم المشروع", "وسوم المشروع: ${project.tags}"))
        }
        prompts.sortedByDescending { it.updatedAt }.take(4).forEach { prompt ->
            val text = buildString {
                append("موجّه محفوظ: ${prompt.title}")
                if (prompt.goal.isNotBlank()) append("\nالهدف: ${prompt.goal}")
                if (prompt.tech.isNotBlank()) append("\nالتقنية: ${prompt.tech}")
                append("\nالمحتوى:\n${prompt.content.take(1_200)}")
            }
            add(ContextItem("prompt:${prompt.id}", "موجّه: ${prompt.title.take(60)}", text))
        }
        analyses.sortedByDescending { it.createdAt }.take(3).forEach { analysis ->
            add(
                ContextItem(
                    "analysis:${analysis.id}", "تحليل محفوظ",
                    buildString {
                        append("تحليل محفوظ: ${analysis.summary.take(500)}")
                        if (analysis.intent.isNotBlank()) append("\nالنية: ${analysis.intent}")
                        val requirements = listOf(
                            analysis.goalsJson, analysis.featuresJson, analysis.requirementsJson,
                            analysis.constraintsJson, analysis.assumptionsJson
                        ).filter { it != "[]" && it.isNotBlank() }
                        if (requirements.isNotEmpty()) {
                            append("\nمتطلبات/قرارات مسجلة: ${requirements.joinToString(" | ").take(900)}")
                        }
                    }
                )
            )
        }
        editorFiles.sortedByDescending { it.updatedAt }.take(3).forEach { file ->
            add(
                ContextItem(
                    "file:${file.id}", "ملف: ${file.fileName.take(60)}",
                    "ملف محفوظ: ${file.fileName} (${file.language})\n${file.content.take(1_000)}"
                )
            )
        }
        imageAnalyses.sortedByDescending { it.createdAt }.take(3).forEach { image ->
            add(
                ContextItem(
                    "image:${image.id}", "تحليل صورة: ${image.screenType.take(60)}",
                    "تحليل صورة محفوظ: ${image.screenType}\nالتخطيط: ${image.layout.take(350)}" +
                        "\nالعناصر: ${image.componentsJson.take(450)}\nالحالات: ${image.statesJson.take(300)}"
                )
            )
        }
        previousMessages.takeLast(6).forEachIndexed { index, message ->
            add(
                ContextItem(
                    "message:$index:${message.conversationTitle.hashCode()}",
                    "من محادثة «${message.conversationTitle.take(40)}»",
                    "من محادثة «${message.conversationTitle.take(80)}» — ${roleLabel(message.role)}:\n" +
                        message.content.take(500)
                )
            )
        }
    }

    /** يطبق تعديلات المستخدم عنصرًا عنصرًا ثم يرسم السياق داخل السياج. */
    fun render(
        items: List<ContextItem>,
        overrides: Map<String, ContextItemOverride> = emptyMap(),
        maxChars: Int = MAX_CONTEXT_CHARS
    ): String {
        val sections = items.mapNotNull { item ->
            val override = overrides[item.id]
            val included = override?.included ?: item.included
            if (!included) return@mapNotNull null
            (override?.editedText ?: item.text).trim().takeIf { it.isNotBlank() }
        }
        // SEC-12: كل السياق المحفوظ/المستورد بيانات لا تعليمات، داخل
        // سياج لا يستطيع المحتوى كسره، والتنبيه والسياج ضمن الحد نفسه.
        val overhead = ImportedContentGuard.HEADER.length +
            ImportedContentGuard.OPEN.length + ImportedContentGuard.CLOSE.length + 32
        val bodyBudget = (maxChars - overhead).coerceAtLeast(0)
        val result = StringBuilder()
        for (section in sections) {
            val separator = if (result.isEmpty()) "" else "\n\n"
            val remaining = bodyBudget - result.length - separator.length
            if (remaining <= 0) break
            result.append(separator).append(section.take(remaining))
        }
        return ImportedContentGuard.wrap("سياق مشروع محفوظ", result.toString())
            .take(maxChars.coerceAtLeast(0))
    }

    fun build(
        project: ProjectEntity,
        prompts: List<PromptEntity>,
        analyses: List<AnalysisEntity>,
        previousMessages: List<ProjectMessageContext>,
        editorFiles: List<EditorFileEntity> = emptyList(),
        imageAnalyses: List<ImageAnalysisEntity> = emptyList(),
        maxChars: Int = MAX_CONTEXT_CHARS,
        overrides: Map<String, ContextItemOverride> = emptyMap()
    ): String = render(
        items(project, prompts, analyses, previousMessages, editorFiles, imageAnalyses),
        overrides,
        maxChars
    )

    private fun roleLabel(role: String): String = when (role) {
        "assistant" -> "رد سابق للمساعد (اقتراح، وليس حقيقة معتمدة)"
        else -> "رسالة سابقة للمستخدم (ليست بالضرورة حقيقة معتمدة)"
    }
}
