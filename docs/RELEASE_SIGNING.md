# خطوات توقيع الإصدار — بيد محمد وحده

لا يُنشئ المساعد مفتاح توقيع إنتاجيًا ولا يحفظه ولا يرفعه إلى المستودع أبدًا. هذه الخطوات لمحمد على جهازه، أو بأسرار CI يضعها هو بنفسه.

## تحذير

فقدان مفتاح التوقيع = فقد القدرة على تحديث التطبيق المثبّت لدى المشترين بنفس الهوية. احفظ نسختين مشفّرتين في مكانين مختلفين خارج المستودع، وكلمة المرور في مدير كلمات مرور لا في ملف نصي.

## إنشاء المفتاح (مرة واحدة، على جهاز محمد)

```bash
keytool -genkeypair -v -keystore forgeprom-release.jks \
  -alias forgeprom -keyalg RSA -keysize 4096 -validity 10000
```

- اختر كلمة مرور قوية مختلفة عن أي حساب.
- لا تضع ملف `.jks` داخل مجلد المستودع؛ `keystore.properties` المحلي مستثنى من git أصلًا فلا ترفعه.

## البناء المحلي الموقّع

أنشئ `keystore.properties` في جذر المشروع (محلي فقط، لا يُرفع):

```properties
storeFile=/absolute/path/forgeprom-release.jks
storePassword=...
keyAlias=forgeprom
keyPassword=...
```

ثم `./gradlew assembleRelease` — يقرأ `app/build.gradle.kts` هذا الملف، وغيابه يعني APK غير موقّع بصدق.

## البناء الموقّع في CI (اختياري، أسرار بيد محمد)

ضع في أسرار GitHub Actions بنفسك: `FORGEPROM_KEYSTORE` (مسار ملف يُفكّ من سرّ مشفّر في خطوة تضيفها أنت)، `FORGEPROM_STORE_PASSWORD`، `FORGEPROM_KEY_ALIAS`، `FORGEPROM_KEY_PASSWORD`. لا تُعدَّل ملفات `.github/workflows` إلا بقرارك، ولا تُطبع الأسرار في السجلات.

## قبل نشر أي إصدار موقّع

- قائمة قبول الهاتف مكتملة (`docs/PHONE_ACCEPTANCE.md`) بأرقام حقيقية مؤرخة.
- `versionName`/`versionCode` محدّثان وسجل تغييرات للمستخدم في `docs/CHANGELOG.md`.
- التحقق من بصمة الشهادة: `apksigner verify --print-certs app-release.apk` وتسجيل البصمة في صفحة الإصدار.
- صفحة إصدار GitHub بأصول قابلة للتنزيل وحدود صادقة (لا توليد فيديو داخل التطبيق).
