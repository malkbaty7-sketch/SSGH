# معمارية Forgeprom Code Studio

## نظرة عامة

تطبيق Android أصلي: Kotlin 2.0.20، Jetpack Compose (BOM 2024.09.03)، Material 3، Room 2.6.1 (KSP)، DataStore، OkHttp 4.12.0، security-crypto. Gradle 8.9 / AGP 8.5.2، compileSdk 35، minSdk 26، JDK 17.

## الطبقات

```
core/common/ UiState (Loading/Content/Empty/Error) — وحدة Kotlin مستقلة
cloud/       عقود Auth/Entitlements/Quota/Sync مستقلة عن مزوّد؛ الافتراضي محلي فقط
ui/          Compose screens + navigation (AppNavHost، 5 تبويبات)
core/
  AppContainer    حقن يدوي: db + settings + auth + apiKeys + engines + session
  ai/             AiEngine (واجهة) + LocalRulesEngine + LocalNeuralEngine + GeminiEngine + OpenAiCompatEngine + AnthropicEngine + AiEngineManager + ProjectContextBuilder
  data/           Room v4: المشاريع والمخرجات والمحادثات + story_books/story_book_parts (ترحيل 1→2→3→4)
  settings/       DataStore: ثيم، لغة الموجه، موافقة السحابة، محرك كل مهمة
  security/       ApiKeyStore — EncryptedSharedPreferences
  editor/         DraftStore + DraftCodec — مسودات محرر محلية قابلة للاسترداد
  backup/         SimpleJson + BackupCodec + BackupRepository + PromptFile — تصدير/استعادة وملف موجّه
  jobs/           PendingSceneStore + SceneJobWorker + SceneNotifier — استئناف مهام الطابور في الخلفية
  ../ui/components/  مكوّنات واجهة قابلة للاختبار (TokenEstimateCard)
  ../ui/i18n/       UiCatalog + Text مُعرَّب (values-en) — العربية افتراضية
  registry/       FeatureRegistry — سجل ميزات صادق
  util/           Connectivity، Exporter (FileProvider + ACTION_SEND)
domain/            IdeaAnalyzer، PromptBuilder، QualityChecker، Critique، ArabicSearch، ProjectFilters، EndpointPolicy، UsageSummary، PromptTemplates — Kotlin نقي
```

## حالة الواجهة والوحدات

تملك ViewModels التوليد والمشاريع والمحرر والمحادثات ومكتبة الكتب، وتعرض StateFlow تجمعه الشاشات وفق دورة الحياة. تدعم واجهة المحركات `stream()` وأحداث النص والاستهلاك والاكتمال؛ المحركات غير المتدفقة تبقى متوافقة بنتيجة نهائية واحدة. Gemini وOpenAI-compatible وAnthropic تملك محللات بث، مع الإلغاء وإغلاق الاستجابة. لم يُتحقق من البث بمفاتيح مزوّدين حقيقية ضمن هذا التحديث.

وحدة `cloud` عقود تمهيدية للمصادقة والاشتراك والحصص والمزامنة، وليست خدمة سحابية منشورة. لا مزوّد مختار ولا مزامنة تلقائية للبيانات؛ LocalOnly هو الافتراضي، ولا تُعدّ الواجهات البديلة المحلية تطبيقاً لحصص إنتاجية.

## مكتبة الكتب والنسخ الاحتياطي

يحتفظ Room v4 بالكتب وأجزائها محلياً، مع فهرس فريد `(bookId, partIndex)` وحذف الأجزاء عند حذف الكتاب. تستورد المكتبة PDF/EPUB النصية ضمن حدود القراءة، وتدعم العنوان والمعاينة والحذف والاسترجاع ببحث كلمات محلي. يمكن إعادة تحميل أجزاء كتاب محفوظ من نافذة المشهد لفهرسته على البوابة بعد موافقة صريحة؛ حفظه محلياً لا يرفعه.

نسخة JSON v4 تقرأ الإصدارات 1–4 وتضم الكتب والأجزاء والمحادثات ونسخ الموجّهات. التصدير لقطة ضمن معاملة، بسقف 8 MiB محسوب ببايتات UTF-8؛ الاستيراد يطبق السقف نفسه ويرفض تكرار المعرّفات ومفاتيح الأجزاء ونسخ الموجّهات. الاستعادة دمجية بمعاملة وإعادة ربط المعرّفات الجديدة، وتتخطى المشروع الموجود مع ملحقاته وتعرض أعداد المستعاد والمتخطى. تستعيد حتى 20 نسخة لكل موجّه. لا تتضمن مفاتيح API أو أوزان النماذج أو مسودات المحرر غير المحفوظة.

حذف المشروع معاملة تمسح المخرجات ونسخ الموجّهات والمحادثات والكتب المرتبطة. ترحيل 3→4 إضافي فقط، دون إعادة إنشاء الجداول القديمة أو destructive fallback.

## ذاكرة المشروع والمحادثات

يحتوي Room على محادثات ورسائل مرتبطة بمشروع بعلاقات حذف متسلسل. وصف المشروع هو الذاكرة الأساسية القابلة للتحرير؛ `ProjectContextBuilder` يجهّز سياقاً محدوداً من الوصف، أحدث 4 موجّهات، 3 تحليلات، 3 ملفات، 3 تحليلات صور، و8 رسائل من محادثات المشروع الأخرى (حتى 7000 محرف). يرسل المحرك أيضاً آخر 6 أدوار للمحادثة الحالية. Gemini وOpenAI-compatible وMediaPipe المحلي يستقبلون المحادثة؛ المحرك القاعدي لا يدّعي دعمها. البوابة السحابية لا تُستدعى ما لم تكن الموافقة ممنوحة.

## تدفق التوليد

```
CreateScreen (فكرة) → IdeaAnalyzer.analyze → SessionHolder.draft
  → AnalysisScreen (تحرير/اعتماد) → AiEngineManager.defaultForTask("general").generate
  → PromptBuilder (12 قسماً) → QualityChecker (14 عنصراً) → Critique
  → ResultScreen (6 تبويبات: برومبت/فهم/نقد/افتراضات/جودة/تصدير)
  → حفظ في مشروع (Room) أو تصدير (MD/TXT/JSON)
```

## سياسة المحركات

- **local.rules** (افتراضي): محرك قاعدي قواعد عربي — دون إنترنت.
- **cloud.gemini**: Gemini 2.0 Flash (+Vision) — خلف بوابة `cloudGate()` ومفتاح مشفّر.
- **cloud.openai_compat**: أي مزود متوافق (baseUrl + model قابلان للضبط) — نفس البوابة.
- **cloud.anthropic**: واجهة Anthropic Messages ببث نصي ومفتاح مشفّر، خلف بوابة الموافقة نفسها.
- `SessionHolder` يمرر حالة الجلسة بين الشاشات دون تمرير نصوص ضخمة في المسارات.

## الخصوصية

- موافقة السحابة مرفوضة افتراضياً — لا استدعاء سحابي دونها.
- العناوين غير المشفّرة تُرفض في الإعدادات، و`network_security_config` يمنع النص الواضح إلا لتطوير محلي على localhost/10.0.2.2.
- قاعدة المشاريع والمفاتيح المشفرة والمسودات مستثناة من النسخ الاحتياطي للنظام؛ النسخ الصريح JSON يبقى بيد المستخدم.
- المفاتيح في EncryptedSharedPreferences (بديل InMemory عند فشل التهيئة).
- تحليل الصور المحلي يستخدم ML Kit دون رفع؛ خيار Gemini يرسل الصورة إلى Google فقط بعد الموافقة وإقرار «استلهام فقط».

## الاختبار وCI

- اختبارات JUnit4 لطبقة المجال (`app/src/test/...`) — تشمل الآن البحث العربي والتصفية وترميز المسودات والنسخ الاحتياطي.
- GitHub Actions: `testDebugUnitTest` (بما فيها وحدتا common وcloud) ثم `assembleDebug` و`assembleRelease` ورفع APKs؛ تُرفع تقارير الاختبارات حتى عند الفشل.
- سير عمل مستقل للبوابة (`gateway.yml`): `npm test` ثم بناء صورة Docker، عند تغيير `services/ai-gateway`.

## بناء الإصدار

- `assembleRelease` يفعّل R8 وتقليص الموارد. القواعد في `app/proguard-rules.pro`.
- التوقيع من `keystore.properties` (خارج git) أو متغيرات `FORGEPROM_*`، وبدونهما يخرج APK غير موقّع.
- اختبارات Compose تعمل على JVM عبر Robolectric؛ النشاط الفارغ معلن في `app/src/debug/AndroidManifest.xml` فقط.

## التعريب

- النصوص العربية هي المفتاح في `UiCatalog` وتُحلّ إلى مورد في `values/strings_ui.xml`، والإنجليزية في `values-en`.
- `ui.i18n.Text` يستبدل `material3.Text` في شاشات الواجهة ويترجم عند العرض؛ النصوص الديناميكية تمر كما هي.
- اللغة تُحفظ في `LanguageStore` وتُفرض في `MainActivity.attachBaseContext`، والاتجاه يُحسب من إعداد اللغة.

## نظام التصميم

- `ui/theme/`: `Color.kt` (لوحة موسّعة + ألوان حالة)، `Type.kt` (مقياس عربي)، `Shape.kt` (زوايا موحّدة)، `Theme.kt`.
- `ui/components/Components.kt`: `SectionCard`, `StatusChip`, `StatCard`, `QuickActionCard` (عادي/مضغوط/بارز), `ActivityRow`, `EmptyState`, `ErrorState`, `SkeletonCard`.
- `ic_brand.xml` شعار متجهي في الشريط العلوي وشريط التنقّل يستخدم أيقونات Material ممتلئة/محدّدة.
