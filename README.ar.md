<p align="center">
  <img src="docs/feature-graphic-1825.png" alt="قاموس شِنجِكاي — قاموس ياباني عربي يعمل دون إنترنت" width="720" />
</p>

<h1 align="center">قاموس شِنجِكاي · 深辞海</h1>

<p align="center"><a href="./README.md">English</a> · <b>العربية</b></p>

<div dir="rtl">

<p align="center">قاموس ياباني ⇄ عربي لأندرويد يعمل بالكامل دون اتصال بالإنترنت، مبني بلغة Kotlin وJetpack Compose.</p>

<p align="center">
  <a href="https://play.google.com/store/apps/details?id=com.shinjikai.dictionary"><img src="https://img.shields.io/badge/Google%20Play-Get%20it-800000?logo=googleplay&logoColor=white&style=for-the-badge" alt="حمّله من Google Play" height="36" /></a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-7.0%2B-800000?style=flat-square&logo=android&logoColor=white" alt="Android 7.0+" />
  <img src="https://img.shields.io/badge/Kotlin-2.2-800000?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.2" />
  <img src="https://img.shields.io/badge/License-MIT-800000?style=flat-square" alt="MIT" />
</p>

---

## الميزات

- **ابحث بأي كتابة:** باليابانية (كانجي أو كانا) أو بالعربية أو بالروماجي. يُرجع التطبيق الأفعال والصفات المصرّفة إلى صيغتها القاموسية تلقائيًا.
- **أكثر من 80 ألف مدخل دون إنترنت:** يأتي القاموس مع فهرس بحث مضغوط من نوع SQLite FTS، ويعمل البحث وعرض الكلمات دون اتصال.
- **صفحة غنية لكل كلمة:** فيها الفوريغانا، ومستوى JLPT، ودرجة الشيوع، والتصنيفات، والمعاني العربية، والشرح الياباني، والكلمات ذات الصلة، والنطق الصوتي.
- **تصفّح القاموس** حسب التصنيف، أو استعرض كلمات عشوائية.
- **المحفوظات وسجل البحث:** احفظ الكلمات، وارجع إلى عمليات البحث السابقة، وصدّر محفوظاتك إلى ملف CSV.
- **التصدير إلى أنكي:** أرسل أي كلمة إلى AnkiDroid كبطاقة مراجعة بلمسة واحدة.
- **استيراد قواميس Yomitan:** أضف أرشيفات قواميسك الخاصة إلى جانب البيانات المدمجة.
- **واجهة Material 3** مصممة للعربية أولًا (من اليمين إلى اليسار)، مع المظهر الفاتح والداكن والألوان الديناميكية.

## البناء والتشغيل

استخدم Android Studio مع Android SDK 36. يحتاج Gradle إلى JDK 21، ويستهدف التطبيق JVM 17.

```bash
git clone https://github.com/objx0/Shinjikai-Android.git
```

1. افتح المشروع في Android Studio وانتظر حتى يكتمل Gradle Sync.
2. شغّل إعداد `app` على جهاز أو محاكي بنظام Android 7.0 (API 24) أو أحدث.

خدمات Firebase (Analytics وCrashlytics) اختيارية، ولا تُفعَّل إلا عند وجود الملف `app/google-services.json`. يعمل البناء بشكل طبيعي من دونه.

## القاموس المدمج

يأتي التطبيق مزوّدًا ببيانات [`1Selxo/Shinjikai`](https://github.com/1Selxo/Shinjikai). لتحديثها شغّل:

```powershell
.\scripts\fetch-bundled-dictionary.ps1
```

ينزّل السكربت البيانات إلى `app/src/main/assets/bundled_dictionary/`، ويضغط ملفات `data_*.jsonl` بصيغة `.jsonl.xz`، ويحزم الصور في أرشيفات `tar.xz` مجزأة ومتوافقة مع Git.

عند بناء التطبيق، يشغّل Gradle المهمة `:dictionary-builder:buildDictionary` لإعداد قاعدة بيانات Room وفهرس البحث مسبقًا وضغطهما بصيغة gzip. تُحفظ صفحات الكلمات في ملفات XZ صغيرة، وتُخزّن الإحالات والجمل وأحرف الكانجي المتكررة مرة واحدة. قد يستغرق البناء الأول بضع دقائق، ويعيد Gradle استخدام الملفات الناتجة حتى تتغيّر المدخلات أو تُنظّف مجلدات البناء. عند تعديل مخطط Room أو رقم إصداره، حدّث ملف `dictionary-builder/src/main/resources/schema.sql` أيضًا.

تفكّ المهمة `:dictionary-builder:buildPictures` ضغط أرشيف الصور أثناء البناء. تُحفظ نسخة واحدة من كل صورة بأبعادها وجودتها الأصليتين مع فهرس يربط الأسماء الأصلية بالملفات. لا تُضمّن الأرشيفات في ملف APK.

عند التشغيل الأول، يفكّ Room ضغط قاعدة البحث في الخلفية. يقرأ التطبيق الصور من ملف APK مباشرةً، ويُحمّل الأمثلة والكلمات ذات الصلة عند الحاجة. للصور المحلية الأولوية، وتبقى هذه الصور والقواميس المستوردة والمحفوظات عند الترقية. عند تحديث القاموس المدمج تُستبدل مداخله وحدها.

للتحقق من معرّفات الكلمات وفهرس البحث والصفحات والصور الأصلية وملفات التحديث، شغّل الأوامر التالية من مجلد المشروع. يحتاج سكربت التحقق الاختياري إلى Python 3.9 أو أحدث مع دعم SQLite FTS4.

```bash
bash gradlew :app:testDebugUnitTest :app:assembleDebug
python3 scripts/verify-bundled-index.py
```

لإجراء اختبارات إضافية تحاكي أندرويد 15 دون جهاز، شغّل `bash gradlew -PandroidHostTests=true :app:testDebugUnitTest`. تتحقق هذه الاختبارات من فتح قاعدة البيانات وإصلاحها وأولوية الصور المحلية وعرض النص العربي بحجم 200% بالوضعين الرأسي والأفقي. تُنزّل بيئة الاختبار عند التشغيل الأول.

بعد توصيل جهاز أندرويد للاختبار، شغّل `bash gradlew :app:generateBaselineProfile` لتسجيل مسارات بدء التشغيل والتنقل بين التبويبات والبحث عن 猫 وفتح النتيجة والتمرير بين المعاني.

## هيكل المشروع

| المسار | المحتوى |
| --- | --- |
| `app/src/main/java/com/shinjikai/dictionary/` | واجهة Compose والتنقل والشاشات |
| `…/data/` | النماذج وقاعدة بيانات Room والمستودعات وأدوات الاستيراد والبحث |
| `…/integration/` | التصدير إلى أنكي وإلى CSV |
| `app/src/main/res/` | النصوص والأيقونات والخطوط |
| `dictionary-builder/` | إعداد فهرس البحث وصفحات الكلمات المضغوطة والصور |
| `scripts/` | أدوات تجهيز القاموس المدمج |

## التقنيات المستخدمة

Kotlin · Jetpack Compose (Material 3) · Room مع FTS · Paging 3 · DataStore · Coroutines · Coil · Baseline Profiles

## الشكر والمصادر

- بيانات القاموس: [موقع شِنجِكاي](http://shinjikai.app)
- البيانات المدمجة: [1Selxo/Shinjikai](https://github.com/1Selxo/Shinjikai)
- قواعد إرجاع التصريفات اليابانية: [Yomitan](https://github.com/yomidevs/yomitan/tree/master/ext/js/language/ja) (بترخيص GPL-3.0-or-later)

<blockquote dir="rtl" align="right"><p dir="rtl" align="right"><b>تطبيق غير رسمي.</b> محتوى القاموس مأخوذ من <a href="http://shinjikai.app">موقع شِنجِكاي</a> وحقوقه محفوظة لأصحابه. هذا التطبيق مشروع مستقل لا يتبعهم ولا يحظى باعتماد رسمي منهم.</p></blockquote>

## الترخيص

الشيفرة المصدرية للتطبيق منشورة بموجب [ترخيص MIT](./LICENSE). أما بيانات القاموس فلا يشملها هذا الترخيص، وتخضع لشروط مصدرها الأصلي.

</div>
