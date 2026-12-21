# IzmiliWidget 🧩

**قول اللي محتاج تشوفه، وحطّه على شاشتك.**

مصنع ويدجتات بالكلام: تقول لشات «اعملي ويدجت لماتشات الأهلي»، فيبعت وصف
تصريحي (JSON: قالب + بيانات + ألوان + مصدر بيانات) للبرنامج، والبرنامج
يتحقق منه ويرسمه ويدجت حقيقي على الشاشة الرئيسية، وانت تخصّصه براحتك.

## المعمارية

- **شات يصمم بس**: يختار المحتوى من مكونات معتمدة، ما بيخترعش واجهة كاملة.
- **البرنامج هو المحرك**: يتحقق من الـJSON schema، يرسم RemoteViews،
  ويجدول التحديث مركزيًا (منبّه واحد لكل الويدجتات، توفير بطارية).
- **الخصوصية**: شات يشوف أوصاف الويدجتات بس، مش بيانات أحمد الشخصية أو الـERP.
  البيانات بتتجاب وتتخزن على الموبايل، ولو المصدر وقع بتفضل آخر بيانات ناجحة
  مع وقت تحديثها.

## القوالب والستايلات

- قوالب: `big-number` / `list` / `progress-ring` / `chips` / `buttons` / `countdown` / `chart` (رسم بياني sparkline من `data.points`)
- ستايلات (Adaptive Soft Glass، مقروءة فوق أي خلفية، زوايا 22dp،
  لون أساسي + لون مميز واحد لكل ويدجت): زجاجي / داكن / ناعم / ملون / بسيط
- الأزرار لأكشنز معتمدة بس: `open-app` / `refresh` / `open-url` (https)
- تغيير الحجم يعيد ترتيب المحتوى (reflow) مش بيصغّر بس

## مصادر البيانات الجاهزة

| المصدر | البيانات |
|---|---|
| `ahly` | ماتشات الأهلي — TheSportsDB (مفتاح اختبار مجاني، فريق 138995): الماتش الجاي + عدّاد + آخر نتيجة |
| `prayer` | الصلاة الجاية — Aladhan، مدينة السلام (30.16, 31.43)، طريقة 5 |
| `myday` | يومي — بصمة يدوية محلية (دخول/خروج)، متعلمة «يدوي»، ما بتتبعتش لأي حتة |
| `http-json` | أي API https + مسارات نقطية (`rates.EGP`، وكمان `pointsPath`/`progressPath`/`deltaPath`) |
| `weather` | الجو — Open-Meteo من غير مفتاح (افتراضي مدينة السلام، `config.lat/lon/place`) |
| `battery` | البطارية محليًا (نسبة + شحن) |
| `countdown` | عدّاد لهدف `config.target` بصيغة `yyyy-MM-dd` |
| `static` | بيانات ثابتة في الوصف نفسه |

## ربط شات

ثلاث طرق، من الأبسط:

1. **لصق/مشاركة (شغالة دلوقتي)**: شات يكتب وصف JSON، أحمد يلصقه في البرنامج
   أو يشاركه له من أي تطبيق، فيتولد الويدجت فورًا.
2. **المستقبِل المحلي (شغال)**: من البرنامج «تشغيل المستقبِل المحلي» —
   `POST http://<ip الموبايل>:8765/widget` مع
   `Authorization: Bearer <سر الربط اللي في البرنامج>`.
3. **الـhub + MCP (منشور جاهز من v1.1)**:
   `https://izmili-widget-hub.usabahrawy.workers.dev` على Cloudflare بتاع أحمد
   (Worker + KV). الربط من شاشة «اربط بشات» في البرنامج، 3 خطوات:
   - انسخ سر الربط من البرنامج وحطه Secret باسم `CHAT_TOKEN` في
     Cloudflare ← Workers & Pages ← izmili-widget-hub ← Settings ←
     Variables and Secrets (مرة واحدة)
   - في ChatGPT: Plugins/Connectors ← Add custom MCP server ←
     الاسم `IzmiliWidget`، والصق «رابط MCP» المنسوخ من البرنامج
     (السر مضمّن في الرابط `/mcp/<token>`، ما تنشرهوش)
   - دوس «اختبر الربط» في البرنامج، وبعدها قوله «اعملي ويدجت لماتشات الأهلي»

مفيش حذف من شات (الحذف من البرنامج بس)، ومفيش أكشنز خطرة: إنشاء وتعديل وقراءة أوصاف بس (`create_widget`/`update_widget`/`get_widget`/`list_widgets`). الـhub بيتحقق من الوصف قبل ما يقبله، والبرنامج بيسحب الطابور مع كل تحديث دوري فالويدجت الجديد يوصل من غير فتح البرنامج.

## التحديث الذاتي

فحص صامت مع كل فتحة ورجوع للبرنامج من الخلفية (مرة كل دقيقة بالكتير،
وحوار مرة واحدة لكل نسخة) + زرار «البحث عن آخر تحديث». مصدر الحقيقة
`version.json` على فرع main: بيتقارن `versionCode` بتاعه بنسخة الجهاز
وبيتنزّل من `apkUrl` بتاعه (مع كسر كاش)؛ وGitHub Releases API بديل احتياطي
بس لو `version.json` ما اتجابش، وساعتها بتتقارن أسماء النسخ المنقطة
(1.3 > 1.2). التنزيل من جوه البرنامج من GitHub
(`ahmed15500/izmili-widget`)، من غير متصفح.
⚠ مع كل إصدار جديد: حدّث `version.json` على main (versionCode/versionName)
وانشر Release فيه `IzmiliWidget.apk` — من غير تحديث `version.json` محدش
هيشوف التحديث تلقائيًا.

## البناء

Java صافي من غير مكتبات (زي IzmiliDive): `aapt2 + javac + d8 + zipalign + apksigner`.

```sh
VERSION_CODE=5 VERSION_NAME=1.4 ./build-apk.sh   # IzmiliWidget-v1.4.apk
```

الاختبارات (محرك الوصف + منطق التحديث): تجميع `Json/Spec/NamesAr/TimeFmt/UpdateLogic` + `test/TestMain.java` على الهوست.

## مثال وصف

```json
{
  "id": "dollar", "title": "الدولار 💵", "template": "big-number",
  "style": "glass", "source": "http-json",
  "primary": "#14532D", "accent": "#16A34A", "sourceLabel": "من شات",
  "refreshMinutes": 360,
  "config": { "url": "https://open.er-api.com/v6/latest/USD",
              "bigPath": "rates.EGP", "headlinePath": "base_code" },
  "data": { "headline": "USD", "subline": "سعر الدولار بالجنيه" }
}
```
