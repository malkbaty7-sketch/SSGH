# إشعارات الطرف الثالث — THIRD_PARTY_NOTICES

Forgeprom Code Studio يستخدم مكتبات مفتوحة المصدر تبقى خاضعة لرخصها الأصلية، ولا تغيّر رخصة التطبيق (LICENSE) أي حق لك فيها. هذه القائمة من تبعيات البناء المعلنة في `app/build.gradle.kts` و`core/common` و`cloud` بتاريخ 2026-12-23؛ عند ترقية أي تبعية حدّث هذه القائمة من ملف رخصتها الرسمي.

Forgeprom Code Studio uses open-source libraries that remain under their original licenses; the app license (LICENSE) does not change your rights in them. This list is taken from the build dependencies declared in `app/build.gradle.kts`, `core/common`, and `cloud` as of 2026-12-23; when upgrading any dependency, refresh this list from its official license file.

## AndroidX / Jetpack (Apache License 2.0)

- androidx.core:core-ktx, androidx.activity:activity-compose
- androidx.compose (BOM 2024.09.03): ui, ui-graphics, material3, material-icons-extended
- androidx.navigation:navigation-compose
- androidx.lifecycle: lifecycle-runtime-ktx, lifecycle-viewmodel-ktx, lifecycle-viewmodel-compose, lifecycle-runtime-compose
- androidx.datastore:datastore-preferences
- androidx.work:work-runtime-ktx
- androidx.profileinstaller:profileinstaller
- androidx.room: room-runtime, room-ktx, room-compiler
- androidx.security:security-crypto
- اختبارات فقط / test only: androidx.test:core-ktx, androidx.test.ext:junit-ktx, androidx.compose.ui:ui-test-junit4, ui-test-manifest, ui-tooling (debug)

## Kotlin / JetBrains (Apache License 2.0)

- Kotlin, kotlinx-coroutines-android, kotlinx-coroutines-core, kotlinx-coroutines-test (test)

## شبكة / Network (Apache License 2.0)

- com.squareup.okhttp3:okhttp (ومعه Okio)

## مستندات / Documents

- com.tom-roush:pdfbox-android — Apache License 2.0 (مشتق من Apache PDFBox)

## تعلّم آلي على الجهاز / On-device ML

- com.google.mediapipe:tasks-genai — Apache License 2.0
- com.google.mlkit:image-labeling, com.google.mlkit:text-recognition — شروط Google ML Kit (ML Kit Terms of Service)؛ النماذج المدمجة تخضع لشروط Google، فراجعها قبل أي توزيع تجاري.

## اختبارات / Tests

- junit:junit — Eclipse Public License 1.0
- org.robolectric:robolectric — MIT License

## بوابة الخدمة / Service gateway (`services/ai-gateway`)

- Node.js وتبعيات `package.json` هناك تخضع لرخصها في `node_modules`؛ راجعها قبل نشر البوابة تجاريًا. البوابة اختيارية ولا تُرفق داخل APK.

## نص Apache License 2.0

النص الكامل متاح لدى مؤسسة Apache: https://www.apache.org/licenses/LICENSE-2.0 — ويشمل إشعار حقوق النشر وشرط الإسناد وإخلاء الضمان. عند توزيع التطبيق تجاريًا أرفق نص الرخصة الكامل وأي ملفات NOTICE الخاصة بالمكتبات أعلاه كما تطلب رخصها.

The full Apache License 2.0 text is available from the Apache Software Foundation at the URL above, including its copyright notice, attribution condition, and warranty disclaimer. When distributing the app commercially, include the full license text and any NOTICE files of the libraries above as their licenses require.
