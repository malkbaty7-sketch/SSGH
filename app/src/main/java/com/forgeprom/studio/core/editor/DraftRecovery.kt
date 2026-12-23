package com.forgeprom.studio.core.editor

/**
 * قرار استعادة مسودة المحرر (تعميق 2) — منطق نقي: متى نعرض الاستعادة،
 * ومتى نتجاهل مسودة مطابقة للمحفوظ أو فارغة، ومتى نحذر من قدمها.
 * لا يحذف ولا يستعيد بنفسه؛ القرار للمستخدم دائمًا.
 */
enum class DraftRecoveryDecision {
    /** لا مسودة أو مسودة فارغة. */
    NONE,
    /** المسودة مطابقة للمحفوظ — لا شيء لاستعادته. */
    IDENTICAL_TO_SAVED,
    /** مسودة أحدث مختلفة — اعرض الاستعادة. */
    OFFER_RESTORE,
    /** مسودة مختلفة لكنها قديمة جدًا — اعرض مع تحذير قدم. */
    OFFER_RESTORE_STALE,
    /** مسودة أقدم من آخر حفظ ومختلفة — غالبًا تجاوزها حفظ أحدث. */
    OLDER_THAN_SAVED
}

data class DraftRecoveryPlan(
    val decision: DraftRecoveryDecision,
    val messageAr: String
)

object DraftRecovery {

    const val STALE_AFTER_MS: Long = 30L * 24 * 60 * 60 * 1000

    fun plan(
        draft: EditorDraft?,
        savedTitle: String,
        savedContent: String,
        savedAt: Long,
        nowMillis: Long
    ): DraftRecoveryPlan {
        if (draft == null || (draft.title.isBlank() && draft.content.isBlank())) {
            return DraftRecoveryPlan(DraftRecoveryDecision.NONE, "لا مسودة لاستعادتها.")
        }
        if (draft.title == savedTitle && draft.content == savedContent) {
            return DraftRecoveryPlan(
                DraftRecoveryDecision.IDENTICAL_TO_SAVED,
                "المسودة مطابقة للنص المحفوظ؛ لا حاجة للاستعادة."
            )
        }
        if (draft.savedAt in 1 until savedAt) {
            return DraftRecoveryPlan(
                DraftRecoveryDecision.OLDER_THAN_SAVED,
                "المسودة أقدم من آخر حفظ؛ غالبًا تجاوزها حفظ أحدث، فراجع قبل الاستعادة."
            )
        }
        val age = nowMillis - draft.savedAt
        return if (draft.savedAt > 0 && age > STALE_AFTER_MS) {
            DraftRecoveryPlan(
                DraftRecoveryDecision.OFFER_RESTORE_STALE,
                "مسودة مختلفة لكنها أقدم من 30 يومًا؛ استعدها فقط إن كنت تتذكر سياقها."
            )
        } else {
            DraftRecoveryPlan(
                DraftRecoveryDecision.OFFER_RESTORE,
                "توجد مسودة غير محفوظة مختلفة عن النص الحالي؛ يمكنك استعادتها."
            )
        }
    }
}
