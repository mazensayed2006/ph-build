# بناء الـAPK من غير Codespace

## الوضع دلوقتي

- **Codespaces** مش بيفتح (الرصيد/الفوترة). لينك الـAPK القديم 404 لأنه كان بيتقدّم من الـcodespace.
- **GitHub Actions** الـworkflow موجود (`.github/workflows/apk.yml`) وGitHub بيعمل run لكل push، بس
  **الوظيفة نفسها مش بتبدأ خالص**. نص GitHub بالحرف على الـrun:

  > The job was not started because recent account payments have failed or your spending limit needs
  > to be increased. Please check the 'Billing & plans' section in your settings

  الدليل: run `51319153336` (من push) و`51323337174` (من تشغيل يدوي)، الاتنين على `b5189687`، الاتنين
  خلصوا `failure` في ٨ ثواني **من غير أي step**، والـlogs فاضية. يعني مفيش build اتحاول أصلاً.
  عشان كده شلت الـ`push` trigger: مش منطقي كل push يطلّع run فاشل. الـworkflow سايبه `workflow_dispatch`
  وبيرجع يشتغل بزرار واحد يوم ما الفوترة تتظبط.

## الـworkflows اللي اتشالت

- `.github/workflows/bridge.yml` اتشال (٢٤ ديسمبر ٢٠٢٦). كان بيتبعت على كل push فيه `bridge/**`
  أو `src/bridge.js`، وكل مرة كان بيطلع run فاشل في ٦ ثواني **من غير أي step** (نفس سبب الفوترة فوق)
  وبعت إيميل فشل لمازن مع كل رفعة. الإثبات اللي كان بيشغّله (`node bridge/test/e2e.mjs`) بقى بيتشغّل
  في `android/check-all.sh` مع باقي الاختبارات، فمفيش حاجة اتضاعت.
- `.github/workflows/apk.yml` سايبه، وهو `workflow_dispatch` بس: مش بيتبعت على push فمش بيزعج حد،
  ويرجع يشتغل بزرار يوم ما الفوترة تتظبط.

## المسار الجديد: Codemagic (مجاني، لينكس، من غير كارت)

الملف `codemagic.yaml` في الريبو وجاهز. اللي بيعمله: Gradle 9.6، SDK 37 + build-tools 37 + NDK
27.0.12077973، `:app:assembleRelease -Pabi=arm64-v8a`، وبيطلع الـAPK كـartifact، وبيطبع بصمة التوقيع
عشان تتأكد قبل ما تركّب.

### اللي مازن بيعمله بنفسه — خمس خطوات

1. يفتح **codemagic.io** ويدوس **Sign up** → **Sign up with GitHub** (نفس حساب GitHub بتاعه).
2. **Add application** → يختار **GitHub** → يوافق على الوصول → يختار `mazensayed2006/phone-health`
   → **Finish**. (لو الريبو مش ظاهر: **Check permissions** ويسمح للريبو ده.)
3. في صفحة التطبيق: **Settings** → **Build configuration** → يختار **Use codemagic.yaml**
   (الملف في الريبو، فمش محتاج يكتب أي حاجة).
4. **مفتاح التوقيع** (خطوة واحدة بس، مرة واحدة في العمر):
   **Settings** → **Code signing identities** → **Android keystore** → **Upload**:
   - الاسم: `phone_health_keystore` (بالظبط كده، هو اللي `codemagic.yaml` بينادي عليه)
   - الملف: `phonehealth.jks`
   - الـalias: `phonehealth`
   - كلمة السر: اللي في ملف `ks.pass2`
5. يرجع لصفحة التطبيق → **Start new build** → **android-release** → يستنى (~١٥–٢٥ دقيقة) → ينزّل
   الـAPK من **Artifacts**.

### المفتاح — ليه الخطوة دي مهمة

أندرويد بيرفض تركيب نسخة جديدة لو توقيعها مختلف عن المتركّبة. المفتاح اللي وقّع كل النسخ اللي ركّبها
لحد دلوقتي هو `.secrets/phonehealth.jks` (alias `phonehealth`, CN=Phone Health, صالح لحد 2054)، وبصمته:

```
SHA256: 81:BB:37:E6:92:89:18:35:83:06:0D:3E:A4:3D:34:0E:0E:03:D3:AC:C7:B4:34:84:47:33:73:EF:02:72:CC:6E
```

اتأكدت إنها نفس بصمة الـAPK المنشور (`dist/phone-health-45.apk`): نفس الـOwner ونفس الـSHA256.
**ملحوظة:** الملف ده مش في الريبو (متجاهَل في `.gitignore` عن قصد). لازم يوصله الملف نفسه عشان يرفعه
في Codemagic، والطريقة الآمنة إنه يتبعتله في مكان خاص هو بس.

## بديل: تصليح GitHub Actions

لو حب يمشي على GitHub: **Settings → Billing & plans → Spending limit** و/أو يضيف طريقة دفع. بعدها
الـworkflow الحالي كفاية: **Actions → apk → Run workflow**، والـAPK بيطلع artifact. (الريبو private،
فدقايق Actions مش مجانية.)

## اللي البناء بيعمله بالظبط

```
gradle :app:assembleRelease -Pabi=arm64-v8a
```

- التوقيع بيقرا `PH_KEYSTORE` / `PH_KEYSTORE_PASSWORD` / `PH_KEY_ALIAS` من البيئة، ولو مش موجودين
  بيرجع لمسار الـcodespace القديم (`android/app/build.gradle`) — يعني البناء اللي بيحصل في نفس المكان
  القديم لسه بيعمل نفس الحاجة بالحرف.
- المخرَج: `android/app/build/outputs/apk/release/app-release.apk` (arm64 بس، حوالي ٧٥ ميجا).
- `google-services.json` متسجّل في الريبو، فـFirebase بيتبني من غير أي سر إضافي.

## نفس الحاجة على أي جهاز تاني (Codespace جديد / لابتوب)

**البيئة بتتجهّز لوحدها.** أي Codespace جديد على الريبو ده بيتبني من `.devcontainer/devcontainer.json`،
والـ`postCreateCommand` بينادي `android/devcontainer-setup.sh`، وده اللي بيعمله:

- بينزّل Android command line tools ويتحقق من حجمها (172,115,615 بايت) وsha1 بتاعها قبل ما يفكّها،
  ويفكّها في `$HOME/android-sdk/cmdline-tools/latest`.
- بيقبل الlicences تلقائي، وبعدها يثبّت `platforms;android-37.0` و`build-tools;37.0.0` و
  `platform-tools` و`ndk;27.0.12077973`.
- بيكتب `android/local.properties` بـ`sdk.dir` (الملف ده gitignored، لأنه بيسّم مسار على الجهاز).

السكربت idempotent: لو الـSDK موجود بيتخطاه، ولو الحزم مثبّتة مابيعملش حاجة — فإعادة تشغيله بعد
rebuild أو بعد `postCreateCommand` تاني آمنة. تشغيله بإيدك: `bash android/devcontainer-setup.sh`.

**البناء بأمر واحد** بعد كده:

```
android/build-arm64.sh /path/to/phonehealth.jks /path/to/ks.pass2
```

السكربت بيصدّر `PH_KEYSTORE` و`PH_KEYSTORE_PASSWORD` و`PH_KEY_ALIAS` من الملفين، ويشغّل
`gradle :app:assembleRelease -Pabi=arm64-v8a`، ويطبع بصمة التوقيع في الآخر. ولو عايز بناء من غير
توقيع: `gradle :app:assembleRelease -Pabi=arm64-v8a` على طول.

**المفتاح مش جوه الريبو.** `phonehealth.jks` وكلمة السر بيتنقلوا من برّه (Drive أو أي مكان آمن)،
والسكربت بياخد مساراتهم كوسائط ويمرّرهم كمتغيّرات بيئة — مفيش أي مفتاح أو كلمة سر متسجّلة هنا.

## بوابة الدمج: اختبارات الـJVM قبل أي push

كل bug وصل التليفون الأسبوع ده كان ممكن يتقفّل قبل البناء: layout بينادي class مش موجود
(`ControllableViewPager`)، شاشة بتتفتح من الكود ومش متسجّلة في الـmanifest (`PassphraseCreateActivity`
و٤٣ غيرها)، و`onResume` مكرّر ما ظهرش غير وقت البناء. التلاتة بيتقفلوا على الـJVM، من غير موبايل.
وزرار "الرسائل المؤقتة" الميت (action مش موجود، من غير crash ومن غير log) بيتبني في الكوميت اللي بعده
على نفس البرانش.

**الأمر قبل أي push على `integration/chat`:**

```
bash ci/merge-gate.sh
```

- بياخد الشغل اللي على القرص زي ما هو (بما فيه اللي لسه ما اتعملوش commit).
- لو عايز تفحص برانش تاني: `bash ci/merge-gate.sh origin/feat/chat-store`. بيجيبه لو مش موجود،
  ويفتحه في worktree مؤقت في `/tmp/merge-gate-<sha>`، وبيمسحه في الآخر. مش بيلمس الشغل اللي انت فيه
  ومش بيعمل push.
- بيعمل حاجتين: يترجم `:app:compileReleaseKotlin` و`:app:compileReleaseJavaWithJavac`، وبعدين يشغّل
  الـharness. بيطبع `GATE PASSED` مع الـSHA، أو بيقف عند أول خطوة فاشلة ويقول اللوج فين.
- `--checks` بيشغّل `android/check-all.sh` كمان (أبطأ بحوالي دقيقتين).
- التكلفة: ٦ لـ١٢ دقيقة على codespace بـ٤ كور، وحوالي ٣ دقايق لو الكاش سخن.

**الharness لوحده** (لو عايز تشوف تقريره كامل): `bash android/harness.sh`. التقرير بيتطبع في الآخر
وفي `android/app/build/harness/report.txt` بالـstack كامل.

**مربوط فين:** `android/check-all.sh` بيشغّله في الآخر، و`ci/build-release.sh` بيشغّله قبل ما Gradle
يعمل أي APK، فأي فشل بيوقف البناء. (لو عايز تتخطاه في check-all عن قصد: `PH_SKIP_HARNESS=1`.)

**أول تشغيل بيكون أحمر عن قصد.** فيه شاشات كتير في التطبيق ده مش بتفتح من غير حساب أو database،
وده مش bug، فهو بيسجّلها في `android/harness/baseline.tsv` بالاسم ونوع الاستثناء. أول مرة بيطبع
بالظبط السطور اللي عايزها، ومش بيضيفها لوحده لحد ما حد يقراها:

```
bash android/harness.sh
bash android/harness.sh --accept-baseline
git diff -- android/harness/baseline.tsv
```

**اللي الـbaseline مش بيعفيه أبداً:** أي فشل سببه إن class مش موجود (`ClassNotFoundException`,
`NoClassDefFoundError`, `VerifyError`, `ActivityNotFoundException`)، وأي حاجة بيقولها فحص الصفوف
(`DeadRowTargetsTest`). دي بالظبط أشكال الـcrashes اللي الـharness اتعمل عشانها.

التفاصيل الكاملة، وكل test بيمسك إيه، في `android/HARNESS.md`.
