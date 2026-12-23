package com.forgeprom.studio.domain

/**
 * فحص ترويسة صورة من بايتاتها (تعميق 2) قبل أي تحليل محلي أو إرسال
 * بموافقة: النوع الحقيقي من التوقيع لا من الامتداد، الأبعاد إن أمكن
 * قراءتها من الترويسة، وحدود حجم/أبعاد تحمي الذاكرة. لا فك ترميز كامل.
 */
enum class ImageKind { PNG, JPEG, WEBP, GIF, UNKNOWN }

data class ImageHeaderInfo(
    val kind: ImageKind,
    val width: Int?,
    val height: Int?,
    val sizeBytes: Int,
    val problemsAr: List<String>
) {
    val isUsable: Boolean get() = kind != ImageKind.UNKNOWN && problemsAr.isEmpty()
}

object ImageHeaderCheck {

    const val MAX_IMAGE_BYTES = 20 * 1024 * 1024
    const val MAX_DIMENSION = 12_000
    const val MIN_DIMENSION = 16

    fun inspect(bytes: ByteArray, declaredExtension: String? = null): ImageHeaderInfo {
        val problems = mutableListOf<String>()
        if (bytes.isEmpty()) problems += "الملف فارغ."
        if (bytes.size > MAX_IMAGE_BYTES) {
            problems += "الصورة أكبر من ${MAX_IMAGE_BYTES / (1024 * 1024)} ميغابايت؛ صغّرها قبل التحليل."
        }
        val kind = detectKind(bytes)
        if (kind == ImageKind.UNKNOWN && bytes.isNotEmpty()) {
            problems += "توقيع الملف ليس PNG أو JPEG أو WebP أو GIF؛ قد لا يكون صورة أصلًا."
        }
        val (width, height) = dimensions(bytes, kind)
        if (width != null && height != null) {
            if (width < MIN_DIMENSION || height < MIN_DIMENSION) {
                problems += "أبعاد الصورة صغيرة جدًا (${width}×${height}) لتحليل موثوق."
            }
            if (width > MAX_DIMENSION || height > MAX_DIMENSION) {
                problems += "أبعاد الصورة ضخمة (${width}×${height})؛ صغّرها لحماية الذاكرة."
            }
        }
        val ext = declaredExtension?.lowercase()?.trim()?.removePrefix(".")
        if (!ext.isNullOrEmpty() && kind != ImageKind.UNKNOWN) {
            val expected = when (kind) {
                ImageKind.PNG -> setOf("png")
                ImageKind.JPEG -> setOf("jpg", "jpeg")
                ImageKind.WEBP -> setOf("webp")
                ImageKind.GIF -> setOf("gif")
                ImageKind.UNKNOWN -> emptySet()
            }
            if (ext !in expected) {
                problems += "امتداد الملف (.$ext) لا يطابق نوعه الحقيقي (${kind.name})؛ تعامل معه بحذر."
            }
        }
        return ImageHeaderInfo(kind, width, height, bytes.size, problems)
    }

    fun detectKind(bytes: ByteArray): ImageKind = when {
        bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() -> ImageKind.PNG
        bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte() -> ImageKind.JPEG
        bytes.size >= 12 &&
            bytes.copyOfRange(0, 4).contentEquals("RIFF".toByteArray()) &&
            bytes.copyOfRange(8, 12).contentEquals("WEBP".toByteArray()) -> ImageKind.WEBP
        bytes.size >= 6 &&
            (bytes.copyOfRange(0, 6).contentEquals("GIF87a".toByteArray()) ||
                bytes.copyOfRange(0, 6).contentEquals("GIF89a".toByteArray())) -> ImageKind.GIF
        else -> ImageKind.UNKNOWN
    }

    private fun dimensions(bytes: ByteArray, kind: ImageKind): Pair<Int?, Int?> = when (kind) {
        ImageKind.PNG -> {
            // IHDR: العرض والارتفاع big-endian عند 16 و20.
            if (bytes.size >= 24) be32(bytes, 16) to be32(bytes, 20) else null to null
        }
        ImageKind.GIF -> {
            if (bytes.size >= 10) le16(bytes, 6) to le16(bytes, 8) else null to null
        }
        ImageKind.JPEG -> jpegDimensions(bytes)
        ImageKind.WEBP -> webpDimensions(bytes)
        ImageKind.UNKNOWN -> null to null
    }

    private fun jpegDimensions(bytes: ByteArray): Pair<Int?, Int?> {
        var i = 2
        while (i + 9 <= bytes.size) {
            if (bytes[i] != 0xFF.toByte()) return null to null
            val marker = bytes[i + 1].toInt() and 0xFF
            // SOF0/SOF1/SOF2 تحمل الأبعاد: طول(2) دقة(1) ارتفاع(2) عرض(2)
            if (marker in setOf(0xC0, 0xC1, 0xC2)) {
                val height = be16(bytes, i + 5)
                val width = be16(bytes, i + 7)
                return width to height
            }
            if (marker == 0xD8 || marker in 0xD0..0xD7 || marker == 0x01) {
                i += 2
                continue
            }
            val length = be16(bytes, i + 2)
            if (length < 2) return null to null
            i += 2 + length
        }
        return null to null
    }

    private fun webpDimensions(bytes: ByteArray): Pair<Int?, Int?> {
        if (bytes.size < 30) return null to null
        val chunk = String(bytes.copyOfRange(12, 16), Charsets.US_ASCII)
        return when (chunk) {
            // VP8X: عرض-1 وارتفاع-1 بثلاثة بايتات little-endian عند 24 و27.
            "VP8X" -> (le24(bytes, 24) + 1) to (le24(bytes, 27) + 1)
            // VP8L: 14 بت عرض-1 ثم 14 بت ارتفاع-1 بعد بايت التوقيع عند 20.
            "VP8L" -> {
                val bits = le32(bytes, 21)
                ((bits and 0x3FFF) + 1) to (((bits shr 14) and 0x3FFF) + 1)
            }
            else -> null to null
        }
    }

    private fun be16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun be32(bytes: ByteArray, offset: Int): Int =
        (be16(bytes, offset) shl 16) or be16(bytes, offset + 2)

    private fun le16(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun le24(bytes: ByteArray, offset: Int): Int =
        le16(bytes, offset) or ((bytes[offset + 2].toInt() and 0xFF) shl 16)

    private fun le32(bytes: ByteArray, offset: Int): Int =
        le16(bytes, offset) or (le16(bytes, offset + 2) shl 16)
}
