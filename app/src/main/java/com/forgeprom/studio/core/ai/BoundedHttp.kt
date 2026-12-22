package com.forgeprom.studio.core.ai

import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okio.BufferedSource
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * حدود شبكية مشتركة لكل عميل يحمل مفتاح API أو محتوى مستخدم:
 * - لا إعادة توجيه أبداً، حتى لا تتسرب ترويسات المفتاح المخصصة أو جسم
 *   الطلب إلى مضيف آخر (OkHttp يحذف Authorization وحده، لا x-api-key).
 * - مهلة إجمالية للطلب (callTimeout) فوق مهلتي الاتصال والقراءة، حتى لا
 *   يبقي خادم بطيء التقطير الطلب حياً بلا نهاية.
 * - حد بايتات إجمالي لجسم الرد وحد لطول سطر البث وحد للنص المجموع،
 *   حتى لا يسبب رد ضخم أو معطوب نفاد ذاكرة أو تعليقاً على الهاتف.
 */
object BoundedHttp {

    /** أقصى حجم لجسم رد JSON عادي (قوائم نماذج، نتائج مهام، بوابة). */
    const val MAX_BODY_BYTES: Long = 2L * 1024 * 1024

    /** أقصى طول لسطر واحد في بث SSE. */
    const val MAX_LINE_BYTES: Long = 256L * 1024

    /** أقصى نص مجموع من بث واحد. */
    const val MAX_STREAM_CHARS: Int = 2_000_000

    fun client(connectSeconds: Long, readSeconds: Long, callSeconds: Long): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(connectSeconds, TimeUnit.SECONDS)
            .readTimeout(readSeconds, TimeUnit.SECONDS)
            .callTimeout(callSeconds, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
}

/** يقرأ جسم الرد كاملاً بشرط ألا يتجاوز [maxBytes]، وإلا يرمي IOException. */
fun ResponseBody?.readBounded(maxBytes: Long = BoundedHttp.MAX_BODY_BYTES): String {
    val source = this?.source() ?: return ""
    // request(n) يقرأ حتى n بايت أو نهاية الجسم دون تجاوزها في الذاكرة.
    source.request(maxBytes + 1)
    if (source.buffer.size > maxBytes) {
        throw IOException("تجاوز رد المزوّد حد الحجم المسموح")
    }
    return source.readUtf8()
}

/** كـ[BufferedSource.readUtf8Line] لكن يرفض سطراً أطول من [maxBytes]. */
fun BufferedSource.readBoundedLine(maxBytes: Long = BoundedHttp.MAX_LINE_BYTES): String? {
    request(maxBytes + 1)
    if (buffer.size > maxBytes && buffer.indexOf('\n'.code.toByte(), 0, maxBytes + 1) == -1L) {
        throw IOException("تجاوز سطر البث حد الحجم المسموح")
    }
    return readUtf8Line()
}

/** يضيف دلتا بث إلى المجموع بشرط بقاء الإجمالي ضمن [maxChars]. */
fun StringBuilder.appendBounded(delta: String, maxChars: Int = BoundedHttp.MAX_STREAM_CHARS) {
    if (length + delta.length > maxChars) {
        throw IOException("تجاوز نص البث حد الحجم المسموح")
    }
    append(delta)
}
