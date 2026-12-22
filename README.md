# روشتة AI — قارئ الروشتات الطبية الذكي (الإصدار 2.0)

![Android](https://img.shields.io/badge/Android-Kotlin%20%2B%20Jetpack%20Compose-3DDC84?logo=android&logoColor=white)
![Gemini Vision](https://img.shields.io/badge/AI-Google%20Gemini%20Vision%20Two--Pass-3949AB)
![Database](https://img.shields.io/badge/SQLite-31%2C497%20Egyptian%20Drugs-006D77)
![License](https://img.shields.io/badge/License-MIT-green)

تطبيق أندرويد أصلي (**Kotlin + Jetpack Compose + Material 3**) مبني خصيصًا لفك وقراءة **أصعب خطوط الأطباء اليدوية في الروشتات المصرية** عبر محرك رؤية مزدوج المراحل يجمع بين **Google Gemini Multimodal Vision AI** وقاعدة بيانات الأدوية المصرية المدمجة (**31,497 منتج دوائي، 290,205 اسم بديل وهيكل ساكن وصوتي، 469 اختصار جرعات، و374 مادة جدول**).

> **تنبيه طبي هام:** التطبيق أداة استرشادية مساعدة لقراءة الروشتات فقط. مهما بلغت دقة الذكاء الاصطناعي، قد تحتمل خطوط اليد المتشابكة خطأ في القراءة أو التركيز، ولا يغني التطبيق أبدًا عن مراجعة الصيدلي أو الطبيب المعالج قبل صرف أو تناول أي دواء.

---

## ما الجديد في الإحلال والتجديد الشامل (v2.0.0)؟

1. **اعتماد Gemini Vision AI كمحرك أساسي ذكي ثنائي المراحل (Two-Pass Pharmacist Pipeline):**
   - **المرحلة الأولى (التفكيك البصري والإكلينيكي + الرؤية المزدوجة):** يرسل التطبيق الصورة الملونة عالية الدقة (`2560px`) بجانب نسخة **محسّنة التباين لإبراز الحبر الباهت** في نفس الطلب، ليحدد تخصص الطبيب، السياق العلاجي، الجرعات بالعربية، والقراءة الأساسية مع **3–4 فرضيات مصرية بديلة** لأي كلمة متشابكة الحروف.
   - **المطابقة السداسية مع قاعدة الأدوية المصرية (`31,497` دواء):** يطابق المحرك كل الفرضيات عبر 6 قنوات متزامنة تشمل **الهيكل الساكن للحروف (`Consonant Skeleton`)**، **البصمة الصوتية (`OCR Phonetic`)**، النقل الصوتي العربي-الإنجليزي، `FTS5`، والمادة الفعالة.
   - **المرحلة الثانية (التدقيق البصري المزدوج وفحص التداخلات):** يعيد Gemini فحص رسم الحروف في الصورة مباشرةً أمام الأصناف المصرية الحقيقية المستخرجة من قاعدة البيانات لاختيار الصنف الأدق برقم `product_id`، مع فحص الروشتة بالكامل لاكتشاف **تكرار المادة الفعالة أو التداخلات الدوائية**.
2. **تبديل تلقائي ذكي بين أحدث موديلات Gemini:**
   - يدعم أحدث موديلات Gemini (`gemini-helium`, `gemini-4-neon`, `gemini-4-carbon`, `gemini-3.8-flash`, `gemini-3.6-flash`, `gemini-3.5-flash-lite`) مع **تحويل تلقائي فوري (Failover)** في حال استنفاد الحصة أو عدم توفر موديل معين على المفتاح، بالإضافة إلى زر **اختبار الاتصال المباشر** واكتشاف الموديلات المتاحة.
3. **استوديو كاميرا احترافي للروشتات (`CameraX`):**
   - **تركيز بؤري وضبط إضاءة باللمس (`Tap-to-Focus & AE`)** مع حلقة تركيز مرئية.
   - **أزرار تقريب سريع (`1x`, `1.5x`, `2x`, `3x`) وتقريب بالإصبعين** لتصوير الخط الدقيق بدون إسقاط ظل الهاتف على الورقة.
   - **كشاف إضاءة مستمر (`Torch`)** لإلغاء الظلال واللمعان قبل الالتقاط، وتدوير الصورة `90°`، ومعاينة بالتكبير الكامل (`Pinch-to-Zoom`).
4. **وضع الفحص الفائق للخطوط المستعصية + سجل الروشتات + المشاركة:**
   - إمكانية إضافة ملاحظة سياقية للذكاء الاصطناعي (مثلاً: *«روشتة أطفال عمر سنتين»* أو *«دكتور عظام»*) وإعادة الفحص العميق بضغطة زر.
   - تبديل فوري بين البدائل القريبة بضغطة واحدة مع حساب **إجمالي التكلفة التقريبية للروشتة بالجنيه المصري** ومشاركتها عبر واتساب، وحفظ تلقائي في **سجل الروشتات السابقة**.
5. **تشفير مفتاح API محليًا (`EncryptedSharedPreferences`):**
   - يُحفظ مفتاح Gemini API مشفرًا على الجهاز عبر `AndroidX Security Crypto`، مع إتاحة تمريره اختياريًا وقت البناء عبر `local.properties` أو `GitHub Secrets`.

---

## طريقة التشغيل وإعداد مفتاح Gemini API

### 1. من داخل التطبيق مباشرةً (الأسهل لأي مستخدم)
1. ثبّت التطبيق وافتحه.
2. اضغط **«جلب مفتاح»** لفتح صفحة [Google AI Studio API Keys](https://aistudio.google.com/apikey) وإنشاء مفتاح مجاني في ثوانٍ.
3. الصق المفتاح في البطاقة الرئيسية أو في شاشة **الإعدادات** واضغط **«اختبار الاتصال»** ثم ابدأ تصوير أي روشتة فورًا!

### 2. التشغيل والبناء من الكود المصدري (Android Studio / Gradle)
يمكنك فتح المشروع مباشرة في **Android Studio** أو البناء عبر الطرفية:

```bash
# تشغيل اختبارات الوحدة والتكامل مع قاعدة بيانات الأدوية المصرية (31,497 دواء)
./gradlew testDebugUnitTest

# بناء ملف الـ APK للتثبيت على الهاتف
./gradlew assembleDebug
```

> **اختياري للمطورين:** لتضمين مفتاح افتراضي أثناء البناء المحلي دون رفعه إلى Git، أضف السطر التالي داخل ملف `local.properties` (المستبعد تلقائيًا في `.gitignore`):
> ```properties
> GEMINI_API_KEY=AIzaSyYourKeyHere
> ```
> أو أضفه كـ Repository Secret باسم `GEMINI_API_KEY` في إعدادات مستودع GitHub لبناء APK جاهز عبر **GitHub Actions**.

---

## هيكل المشروع

```text
Roushita/
├── .github/workflows/android-ci.yml    # بناء APK وتشغيل اختبارات القاعدة تلقائيًا على GitHub Actions
├── app/src/main/
│   ├── assets/databases/
│   │   └── egyptian_prescription_drugs.sqlite
│   └── java/com/roshetareader/app/
│       ├── MainActivity.kt
│       ├── data/                       # Encrypted Preferences, History Store, SQLite DataSource & Helper
│       ├── domain/matching/            # TextNormalizer (Skeleton/Phonetic), FuzzyMetrics, PrescriptionMatcher
│       ├── domain/ocr/                 # Two-Pass OnlineAiVisionClient (Gemini), High-Res ImagePreprocessor
│       └── ui/                         # Jetpack Compose Screens (Home, Camera, Results, History, Search, Details, Settings)
├── app/src/test/                       # اختبارات الوحدة والتكامل الفعلي مع قاعدة SQLite المصرية
├── docs/                               # توثيق قاعدة البيانات وخوارزمية المطابقة ومصادر أدوية الجدول
└── gradlew                             # Gradle 8.9 Wrapper
```

## المصادر والتراخيص

- الكود المصدري مرخّص تحت رخصة **MIT** (انظر `LICENSE`).
- قاعدة بيانات الأدوية المصرية مجمّعة من `mahmoudfalous/eg-drugs` (CC BY 4.0) و`karem505/egyptian-drug-database` (CC0 1.0) وجداول هيئة الدواء المصرية (التفاصيل في `docs/DATABASE_README_AR.md` و`docs/controlled_sources.md`).
