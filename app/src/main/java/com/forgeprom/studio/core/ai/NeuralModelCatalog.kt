package com.forgeprom.studio.core.ai

import java.security.MessageDigest

/**
 * كتالوج نماذج عصبية على الجهاز مع بصمة SHA-256 (مرحلة 4، SEC-11).
 *
 * حد صادق: لا بصمة معلنة مضمنة لأي حزمة هنا لأننا لم نتحقق من ملف
 * بعينه؛ اختراع بصمة أخطر من غيابها. حين تتوفر بصمة معلنة (من مصدر
 * النموذج أو يلصقها المستخدم) يُرفض أي ملف لا يطابقها قبل التثبيت،
 * وتُحفظ بصمة المثبّت فعليًا لعرضها في «بياناتي» وشاشة المحركات.
 */
data class NeuralModelEntry(
    val id: String,
    val nameAr: String,
    val sourceNoteAr: String,
    val declaredSha256: String? = null
)

object NeuralModelCatalog {
    val entries: List<NeuralModelEntry> = listOf(
        NeuralModelEntry(
            id = "gemma3-1b-it-int4",
            nameAr = "Gemma 3 1B (MediaPipe .task)",
            sourceNoteAr = "حزمة MediaPipe LLM من مصدرها الرسمي؛ الصق بصمة SHA-256 المعلنة قبل الاستيراد للتحقق."
        ),
        NeuralModelEntry(
            id = "qwen2.5-1.5b-instruct",
            nameAr = "Qwen2.5 1.5B Instruct (MediaPipe .task)",
            sourceNoteAr = "حزمة MediaPipe LLM متوافقة؛ الصق بصمة SHA-256 المعلنة قبل الاستيراد للتحقق."
        ),
        NeuralModelEntry(
            id = "custom-task",
            nameAr = "حزمة .task مخصصة",
            sourceNoteAr = "أي حزمة MediaPipe متوافقة من مصدر تثق به؛ البصمة اختيارية لكنها موصى بها بشدة."
        )
    )

    private val hexPattern = Regex("^[0-9a-fA-F]{64}$")

    fun isValidSha256(value: String): Boolean = hexPattern.matches(normalizeSha256(value))

    /**
     * تطبيع بصمة ملصوقة (تعميق 2): يقبل بادئة sha256: ومسافات ونقطتين
     * بين البايتات كما تنشرها بعض المصادر، ويعيد 64 حرفًا سداسيًا صغيرًا.
     */
    fun normalizeSha256(value: String): String = value.trim().lowercase()
        .removePrefix("sha256:")
        .replace(Regex("[\\s:_-]"), "")

    /**
     * قرار القبول: بلا بصمة معلنة يُقبل مع إعلان غياب التحقق؛ مع بصمة
     * معلنة صالحة يُرفض غير المطابق؛ بصمة معلنة مشوهة تُرفض أصلًا.
     */
    fun verify(actualSha256: String, declaredSha256: String?): Verification {
        val declared = declaredSha256?.trim().orEmpty()
        if (declared.isEmpty()) return Verification.AcceptedUnverified
        if (!isValidSha256(declared)) return Verification.RejectedMalformedDeclared
        val actual = normalizeSha256(actualSha256)
        val expected = normalizeSha256(declared)
        return if (MessageDigest.isEqual(actual.toByteArray(), expected.toByteArray())) {
            Verification.AcceptedVerified
        } else {
            Verification.RejectedMismatch
        }
    }

    sealed interface Verification {
        data object AcceptedVerified : Verification
        data object AcceptedUnverified : Verification
        data object RejectedMismatch : Verification
        data object RejectedMalformedDeclared : Verification
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    /**
     * سلامة ملف حزمة نموذج قبل الاستيراد (تعميق 2): امتداد .task وحجم
     * معقول. لا يدّعي فحص محتوى الحزمة؛ البصمة هي فحص المحتوى الحقيقي.
     */
    fun modelFileProblems(fileName: String, sizeBytes: Long): List<String> {
        val problems = mutableListOf<String>()
        if (!fileName.lowercase().endsWith(".task")) {
            problems += "حزمة النموذج يجب أن تكون ملف .task من MediaPipe."
        }
        if (sizeBytes <= 0) problems += "ملف النموذج فارغ."
        if (sizeBytes in 1 until MIN_MODEL_BYTES) {
            problems += "حجم الملف أصغر من أي نموذج حقيقي؛ غالبًا ملف خاطئ أو ناقص."
        }
        if (sizeBytes > MAX_MODEL_BYTES) {
            problems += "حجم الملف يتجاوز سقف الاستيراد الآمن على الجهاز."
        }
        return problems
    }

    const val MIN_MODEL_BYTES: Long = 10L * 1024 * 1024
    const val MAX_MODEL_BYTES: Long = 4L * 1024 * 1024 * 1024
}
