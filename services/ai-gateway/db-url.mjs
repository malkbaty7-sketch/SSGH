// دفاع إضافي ضد CVE-2026-142201 في pg/pg-protocol المقفلين حالياً
// (لا إصدار مصحّح منشور بعد وقت الكتابة): حقن بايت NUL في معاملات بدء
// اتصال PostgreSQL. DATABASE_URL من بيئة المشغّل، لكن نرفض أي NUL خام
// أو مشفّر (%00) قبل إنشاء أي Pool حتى لا تصل قيم ملوثة إلى pg أصلاً.
export function assertSafeDatabaseUrl(connectionString) {
  if (typeof connectionString !== 'string' || !connectionString) {
    throw new Error('Configure DATABASE_URL');
  }
  let decoded = connectionString;
  try { decoded = decodeURIComponent(connectionString); } catch { /* يبقى الخام للفحص */ }
  if (connectionString.includes('\0') || decoded.includes('\0') || /%00/i.test(connectionString)) {
    throw new Error('DATABASE_URL must not contain NUL bytes');
  }
  return connectionString;
}
