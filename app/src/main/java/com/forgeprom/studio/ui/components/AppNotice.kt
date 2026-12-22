package com.forgeprom.studio.ui.components

import android.content.Context
import android.widget.Toast

/**
 * آلية التنبيه العابر الوحيدة في التطبيق (نجاح نسخ/حفظ/تصدير وأخطاؤه).
 * التنبيهات داخل الشاشة القابلة لإعادة المحاولة تبقى ScreenNotice.
 * نقطة دخول واحدة حتى يمكن استبدال Toast بـ Snackbar لاحقاً من مكان واحد.
 */
fun Context.showAppNotice(message: String, long: Boolean = false) {
    Toast.makeText(this, message, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
}
