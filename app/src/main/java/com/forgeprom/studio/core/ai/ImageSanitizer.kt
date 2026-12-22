package com.forgeprom.studio.core.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream

/**
 * تنقية صورة قبل أي إرسال سحابي: فكّها محليًا، تصغيرها، وإعادة ترميزها
 * JPEG من البكسلات فقط. بهذا لا تغادر بيانات EXIF (موقع/وقت/جهاز) الجهاز،
 * ويُشتق نوع MIME من الترميز الجديد لا من ادعاء النظام.
 */
internal object ImageSanitizer {

    data class Sanitized(val bytes: ByteArray, val mime: String = "image/jpeg")

    fun sanitizeForCloud(bytes: ByteArray, maxDimension: Int = 1600): Sanitized {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "صيغة الصورة غير مدعومة." }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDimension) sample *= 2
        val bitmap = requireNotNull(
            BitmapFactory.decodeByteArray(
                bytes, 0, bytes.size,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            )
        ) { "تعذّر فك الصورة." }
        try {
            val out = ByteArrayOutputStream()
            require(bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)) { "تعذّر ترميز الصورة." }
            return Sanitized(out.toByteArray())
        } finally {
            bitmap.recycle()
        }
    }
}
