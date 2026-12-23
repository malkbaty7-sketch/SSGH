# سياسة الخصوصية — Forgeprom Code Studio

آخر تحديث: 2026-12-23. مسودة بانتظار اعتماد محمد النهائي قبل البيع أو النشر التجاري، وليست استشارة قانونية.

## الخلاصة

التطبيق **محلي أولًا**: مشاريعك ومحادثاتك وكتبك ومسوداتك تُحفظ على جهازك. لا يوجد حساب سحابي ولا مزامنة ولا تتبّع ولا إعلانات ولا إرسال تلقائي لأي بيانات. لا يغادر أي محتوى جهازك إلا بفعل صريح منك وبموافقة سحابة تفعّلها بنفسك (مرفوضة افتراضيًا).

## ما يُحفظ على جهازك فقط

- المشاريع والموجّهات والمحادثات والتحليلات وملفات المحرر والكتب المستوردة وأجزاؤها.
- مفاتيح API مشفّرة على الجهاز (EncryptedSharedPreferences)؛ إن تعذّر التشفير على جهازك تُحفظ في الذاكرة فقط وتضيع عند إغلاق التطبيق، ويُعلن ذلك داخل التطبيق.
- عدّادات استعمال محلية (مرات نجاح/فشل كل خدمة) لا تُرسل أبدًا تلقائيًا؛ تراها في «بياناتي» داخل الإعدادات وتصدّرها يدويًا إن شئت.
- النسخ الاحتياطية التي تصدّرها بنفسك: ملف JSON نصي واضح (غير مشفّر) لا يحتوي مفاتيح API؛ احفظه في مكان تثق به.

## ما قد يغادر الجهاز — وبموافقتك فقط

عند تفعيل «موافقة السحابة» واستعمال محرك سحابي أو بوابة مهيّأة منك:

- يُرسل نص الطلب والسياق الذي تراه في معاينة السياق إلى المزوّد الذي اخترته بمفتاحك (Gemini أو متوافق OpenAI أو Anthropic أو اتصال أضفته)، وتخضع معالجته لسياسة ذلك المزوّد.
- بحث الويب عبر بوابتك يرسل عبارة البحث فقط.
- تحليل صورة سحابي يرسل الصورة بعد إعادة ترميزها لحذف بيانات EXIF.
- اختبار اتصال مزوّد يرسل مفتاح API إلى ذلك المزوّد نفسه، واختبار التوليد القصير قد يستهلك حصة.
- لا تُرسل مفاتيحك إلى أي جهة أخرى، ولا تُضمّن في النسخ الاحتياطي العادي أو تصدير إعدادات المزوّدين.

إيقاف موافقة السحابة يوقف الإرسال ويُلغي مهام المشاهد الخلفية المعلّقة.

## ما لا نفعله

- لا تتبّع، لا تحليلات خارجية، لا إعلانات، لا بيع بيانات.
- لا حسابات ولا مزامنة سحابية في هذه النسخة (وحدة `cloud` عقود فقط).
- بلاغ العطل داخل التطبيق قالب نصي تنسخه بنفسك: إصدار ونظام وجهاز فقط، دون أي محتوى من مشاريعك.

## حذف بياناتك

احذف المشاريع والكتب والمحادثات من داخل التطبيق، واحذف اتصالات المزوّدين ومفاتيحها من مركز المحركات، وامسح عدّادات الاستعمال من «بياناتي»، أو احذف بيانات التطبيق/أزله من إعدادات Android لمسح كل شيء محلي.

## حدود صادقة

- المحركات السحابية لم تُختبر بمفاتيح حقيقية في إنتاج فعلي بعد؛ تحقّق من شروط مزوّدك وحدوده قبل الاعتماد عليه.
- النسخة الاحتياطية غير مشفّرة حاليًا؛ من يصل إلى ملفها يقرأ نصوص مشاريعك.
- «الحساب المحلي» ليس قفل تطبيق؛ من يمسك هاتفك المفتوح يصل إلى بيانات التطبيق.

---

# Privacy Policy — Forgeprom Code Studio (English)

Last updated: 2026-12-23. Draft pending Mohamed's final approval before sale or commercial publication; not legal advice.

## Summary

The app is **local-first**: your projects, chats, books, and drafts stay on your device. There is no cloud account, no sync, no tracking, no ads, and no automatic sending of any data. Nothing leaves your device except through an explicit action by you with cloud consent you enable yourself (denied by default).

## Stored only on your device

- Projects, prompts, chats, analyses, editor files, imported books and their parts.
- API keys encrypted on-device (EncryptedSharedPreferences); if encryption is unavailable on your device, keys are kept in memory only and lost when the app closes, and the app says so.
- Local usage counters (success/failure counts per service) that are never sent automatically; you can view them under "My data" in Settings and export them manually if you wish.
- Backups you export yourself: a plain-text JSON file (not encrypted) containing no API keys; keep it somewhere you trust.

## What may leave the device — only with your consent

When you enable cloud consent and use a cloud engine or a gateway you configured:

- The request text and the context shown in the context preview go to the provider you chose with your key (Gemini, OpenAI-compatible, Anthropic, or a connection you added), under that provider's policy.
- Web search through your gateway sends only the search query.
- Cloud image analysis sends the image after re-encoding to strip EXIF data.
- A provider connection test sends your API key to that provider itself; the short generation test may consume quota.
- Your keys are never sent anywhere else and are not included in normal backups or provider-settings exports.

Turning cloud consent off stops sending and cancels pending background scene jobs.

## What we do not do

- No tracking, no external analytics, no ads, no selling data.
- No accounts or cloud sync in this version (the `cloud` module is contracts only).
- The in-app bug report is a text template you copy yourself: version, system, and device only, with none of your project content.

## Deleting your data

Delete projects, books, and chats in the app; delete provider connections and their keys in the engines center; clear usage counters under "My data"; or clear the app's data / uninstall it in Android settings to erase everything local.

## Honest limits

- Cloud engines have not yet been tested with real keys in actual production; check your provider's terms and limits before relying on it.
- Backups are currently unencrypted; anyone with the file can read your project texts.
- The "local account" is not an app lock; anyone holding your unlocked phone can reach the app's data.
