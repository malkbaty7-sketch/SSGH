package com.forgeprom.studio.core.backup

import java.security.MessageDigest

/**
 * سلامة النسخة الاحتياطية ومعاينتها (تعميق 2):
 * - بصمة SHA-256 اختيارية داخل JSON (حقل checksum)؛ القارئ الأقدم
 *   يتجاهل الحقول غير المعروفة فلا ينكسر، والملفات القديمة بلا بصمة
 *   تبقى مقروءة مع إعلان غياب التحقق.
 * - فحص يتامى/تكرار قبل الاستعادة حتى لا تُستورد علاقات مكسورة بصمت.
 */
object BackupIntegrity {

    fun sha256Hex(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /** مقارنة ثابتة الزمن لبصمتين سداسيتين. */
    fun checksumMatches(expected: String, actual: String): Boolean {
        val a = expected.trim().lowercase()
        val b = actual.trim().lowercase()
        if (a.length != 64 || b.length != 64) return false
        return MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
    }

    data class Preview(
        val projects: Int,
        val prompts: Int,
        val conversations: Int,
        val messages: Int,
        val books: Int,
        val episodes: Int,
        val characters: Int,
        val totalTextChars: Long,
        val problemsAr: List<String>
    ) {
        val isClean: Boolean get() = problemsAr.isEmpty()
    }

    fun preview(document: BackupDocument): Preview {
        val problems = mutableListOf<String>()
        val projectIds = document.projects.map { it.id }
        if (projectIds.distinct().size != projectIds.size) {
            problems += "معرّفات مشاريع مكررة في الملف."
        }
        val projectIdSet = projectIds.toSet()
        val orphanPrompts = document.prompts.count { it.projectId !in projectIdSet }
        if (orphanPrompts > 0) problems += "$orphanPrompts موجّهًا بلا مشروع في الملف؛ سيُتخطى عند الاستعادة."
        val promptIds = document.prompts.map { it.id }.toSet()
        val orphanVersions = document.promptVersions.count { it.promptId !in promptIds }
        if (orphanVersions > 0) problems += "$orphanVersions نسخة موجّه بلا موجّه؛ ستُتخطى."
        val conversationIds = document.conversations.map { it.id }.toSet()
        val orphanMessages = document.messages.count { it.conversationId !in conversationIds }
        if (orphanMessages > 0) problems += "$orphanMessages رسالة بلا محادثة؛ ستُتخطى."
        val bookIds = document.storyBooks.map { it.id }.toSet()
        val orphanParts = document.storyBookParts.count { it.bookId !in bookIds }
        if (orphanParts > 0) problems += "$orphanParts جزء كتاب بلا كتاب؛ سيُتخطى."
        val badRoles = document.messages.count { it.role !in setOf("user", "assistant") }
        if (badRoles > 0) problems += "$badRoles رسالة بدور غير معروف؛ ستُتخطى."
        if (document.projects.any { it.name.isBlank() }) {
            problems += "مشروع بلا اسم في الملف."
        }
        val totalChars =
            document.prompts.sumOf { it.content.length.toLong() } +
                document.messages.sumOf { it.content.length.toLong() } +
                document.storyBookParts.sumOf { it.content.length.toLong() } +
                document.editorFiles.sumOf { it.content.length.toLong() }
        return Preview(
            projects = document.projects.size,
            prompts = document.prompts.size,
            conversations = document.conversations.size,
            messages = document.messages.size,
            books = document.storyBooks.size,
            episodes = document.episodes.size,
            characters = document.characters.size,
            totalTextChars = totalChars,
            problemsAr = problems
        )
    }
}
