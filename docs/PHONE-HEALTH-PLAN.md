# خطة Phone Health — المرجع الثابت

آخر تحديث: 22 ديسمبر 2026، 22:15 (القاهرة)
المالك: زيزو (main). أي وكيل بيشتغل على المشروع يقرأ الملف ده الأول ويحدّث حالته في آخره.

## ٠) الهدف
تطبيق «عناية بالجهاز» يشتغل على موبايل مازن كتطبيق حقيقي: الشاشات native، المحادثة native، الهوية من الجلسة مش من البناء، والإشعارات شغالة. أي ادعاء «اتصلح» ممنوع قبل تأكيده على الجهاز أو من فيديو.

## ١) قواعد غير قابلة للنقاش
1. **APK والصفحة من نفس الـSHA دايمًا.** نشر صفحة لوحدها = كسر الصمت.
2. **مفيش «اتصلح»** — الصيغة: «اتغيّر في الكود (SHA)، محتاج تأكيدك على الجهاز».
3. **البناء في الكودسبيس بس** (`jubilant-eureka-96g97g4pvg9xhp5rv`)، kotlinc OOM بيتحل بـ `-Pkotlin.daemon.jvmargs=-Xmx3g` + `kotlin.compiler.execution.strategy=in-process`.
4. **مفيش deploy ولا push ولا لمس للـbridge worker** إلا بأمر صريح.
5. **كل وكيل يسلم STATE.md** (وصل لفين، الفاضل، الملفات، القرارات) عشان بديل يكمل من غير إعادة شغل.
6. **مفيش تخمين:** كل ادعاء بـ`file:line` أو مكتوب «محتاج تأكيد على الجهاز».
7. **حساب مازن الحقيقي ممنوع يتلمس** في أي اختبار. الاختبار بحساب `mazen-test`.
8. الترتيب في أي نشر للسيرفر: **migration → bridge → api**.

## ٢) المرحلة أ — نسخة تشتغل على جهازه (جارية الآن)
| # | البند | الحالة | المسؤول |
|---|---|---|---|
| A1 | (٣) الرجوع للـnative: رجوع من الصحة/الحساب/البروفايل/الإعدادات/الفحص بيرجع لنفس الشاشة، مع حماية من اللف (4 ثواني + الشاشة بتُنسى بعد الفتح) | كود جاهز `d3f9715e` (MainActivity +54/−1، app.js +8، حراس 53/0 14/0 22/0) | integrator |
| A2 | بناء APK arm64 legacy من `d3f9715e` | جاري | build runner |
| A3 | بناء bundle الصفحة من نفس الـSHA + رفعه برابط و sha256 | جاري | build runner |
| A4 | نشر الصفحة على `phone-health-preview` بالـsha256، مع نسخة احتياطية وفحوصات بعد 20 ثانية | جاهز السكربت، مستني الـbundle | deployer |
| A5 | تسليم مازن: لينك APK + قائمة اللي اتغير | بعد A2+A4 | زيزو |
| A6 | تأكيده على الجهاز (فيديو/فريمات) | مستني مازن | مازن |

## ٣) المرحلة ب — الهوية (الشرط قبل شات native)
المشكلة: `ChatEntry.kt:76-92` بياخد هوية الشات من `BuildConfig.BRIDGE_ACI/PNI/E164` (فاضية) مش من جلسة `/api/me`. `bridge.js:394-407` بيختار «أي حساب غيري».

| # | البند | الحالة | المسؤول |
|---|---|---|---|
| B1 | عقد السيرفر: `docs/bridge-identity-contract.md` (POST/GET/DELETE + أكواد الأخطاء + قواعد الpeer) | ✅ جاهز | server agent |
| B2 | **تصحيح العقد:** `sessions`/`users` في **D1** مش Turso؛ `bridge_*` في Turso. أي قراءة للجلسة من Turso = 401 لكل مستخدم حقيقي | مطلوب | server agent |
| B3 | **الـpasskey مش في المصدر:** `src/bridge.js` على `d3f9715e` فيه صفر `passkey`/`assetlinks`/`RP_ID` — الباسكي موجود في الـbundle المنشور بس. نشر الـbridge من المصدر يكسره. لازم يتنقل للمصدر الأول | مطلوب (خطر) | server agent + deployer |
| B4 | كود الربط في `src/bridge.js` + `src/api.js` + migration `bridge_links` (additive فقط) | جاري | server agent |
| B5 | أندرويد: الهوية من الجلسة، منع فتح المحادثة لو مش `link.state=="active"` و`peer != null`، `409 revoked` يقفل مش retry، والـseeder يرجّع IdentityMismatch بدون مسح (`BridgeSession.kt:139-154`) | جاري | integrator |
| B6 | نشر متزامن: migration → bridge → api | بعد B4 | deployer |
| B7 | اختبار الهوية: تثبيت نظيف + **تحديث APK فوق حساب مختلف** (لازم يرفض مش يمسح) | بعد B6 | زيزو + مازن |

## ٤) المرحلة ج — فتح الشات native
| # | البند | الحالة | المسؤول |
|---|---|---|---|
| C1 | `ConversationHostActivity` بيطبّق `MainNavigationEventSink` (`ConversationHostActivity.kt:59`) و`onEvent` متعمّلة (`:308`) — البناء عدّى على `d43faf48` | **خلص** | integrator |
| C2 | `MediaSendLauncher` بيوجّه `camera`/`gallery`/`editor` على `OurMediaSendActivity` (`:37-83`، `ourIntent` `:111`)، والمنادي `ConversationActivityResultContracts.kt:111/122`، والأكتيفيتي في المانيفست `:76`. الفاضي المتبقي بس `addToGroupStory` و`share` (مفيش stories ولا إرسال متعدد) | **خلص** | integrator |
| C3 | `MicrophoneRecorderView.java` بقى التنفيذ الكامل (سحب للإلغاء، سحب لفوق للقفل، `AudioRecorder` + `AudioRecordingHandler`)، و`InputPanel.java:112` بيمسكه، واللayout `conversation_input_panel.xml:197` | **خلص** | integrator |
| C4 | البوابة المخفية native (`native-door-63a10a0a.patch`، `NATIVE_DOOR` OFF) | جاهز ومحبوس لحد B5 | integrator |

## ٥) المرحلة د — الشاشات
| # | البند | الحالة | المسؤول |
|---|---|---|---|
| D1 | ⋮ في الصحة Native يفتح `NativeSettings` مش إعدادات الويب | مفتوح | integrator |
| D2 | بروفايل الطرف: الكتم من غير WebView مخفي | مفتوح | integrator |
| D3 | لون الشات native (palette + مخصص) — patch جاهز | جاهز، محتاج قرار الدمج | integrator |
| D4 | شاشة القياس native — patch جاهز | جاهز | integrator |
| D5 | داشبورد المالك (شكل + توصيل) | مستني قرار مازن | مازن |

## ٦) المرحلة هـ — الإشعارات والاستقرار
| # | البند | الحالة |
|---|---|---|
| E1 | إشعار واحد بنقطة حمرا بلا رقم | مفتوح |
| E2 | اختبار: فتح بارد/دافئ، وضع طيران، عربي/إنجليزي، light/dark، قتل العملية، رجوع من الخلفية | لكل بناء |

## ٧) المرحلة و — الأمان والاسترداد
| # | البند | الحالة |
|---|---|---|
| F1 | استرداد المفاتيح على جهاز جديد (كود استرداد + نسخة مقفولة) | متوقف على APK شغال |
| F2 | تغيير الباسورد/PIN من داخل التطبيق بدون ويب | مفتوح |

## ٨) أرشيف الشغل المنجز (مش محتاج إعادة)
- دمج `fix/native-integration`: ألوان الشات `760826c9`، داشبورد المالك `6e911d63`، شاشة القياس `1ca7f451`.
- إخفاء الشاشة في الـrecents على 15 Activity (`Recents.java`).
- 17 قناة إشعار → 3 بأسماء الجهاز، خصوصية الإشعار `none` + نسخة عامة.
- Firebase موصول (google-services 4.6.0 + AGP 9.4)، `BridgeFcmService`، push data-only.
- إصلاحات: حلقة `phCheckBuild`، `__phResume`، مسار البداية على شاشة الدخول، حارس الـPIN في `show()`، شاشة PIN واحدة، شاشة صحة واحدة.
- حساب اختبار `mazen-test` (id 27) على الـpreview.
- تحليل فيديو فريم-بفريم (0.1 ث) لمرتين + مستند تحليل هندسي (MD + PDF عربي).

## ٩) الحالة اللحظية
- آخر SHA: `d3f9715e4618d739b939a62d4cc14d7c9ca4f788` (فرع `fix/native-integration`).
- آخر APK شغال عند مازن: `8d002c0` (arm64 legacy، 100,612,895 بايت، sha256 `8f41fdd1…`).
- آخر نشر للصفحة: `23538dd4-c935-429c-a9ce-3faea000c445`.
- الوكلا: integrator `agent-01MA7AT09…`، runner `agent-01MADYV3S…`، deployer `agent-01MAE7FA9…`، server identity `agent-01MAFNX6Q…`.
