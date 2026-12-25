# عدسة — visual check لكل بناء

المكان في الريبو: `android/visual/`، والتست في `android/app/src/test/java/com/devicehealth/app/visual/`، والتعديلات المطلوبة على `app/build.gradle` في `build.gradle.patch` (تطبيقها بـ`git apply`، عشان ما تتعارضش مع شغل وكيل البناء). التشغيل من جوه `android/`.

ثلاث طرق للصور، كلها تطلع نفس التسمية ونفس المقارنة:

| الطريق | بيشتغل فين | محتاج إيه | الامتياز |
|---|---|---|---|
| `visual.sh` (JVM / Robolectric) | أي ماكينة، مفيش جهاز ولا إيميوليتور | JDK 17 + Android SDK + ذاكرة كفاية | مفيش ليميت، ثواني لكل بناء، مقارنة بكسل مضبوطة |
| `device-shots.sh` (إيميوليتور/موبايل) | ماكينة عليها Android Studio | `adb` + إيميوليتور | أقرب للحقيقة على الجهاز، مفيش ليميت |
| `testlab.sh` (Firebase Test Lab) | السحابة | حساب جوجل + مشروع + bucket | بيلف التطبيق لوحده ويصوّر كل شاشة يوصلها + فيديو |

> **تنبيه: Firebase Test Lab deprecated.** جوجل أعلنت إنه هيقفل نهائيًا ٣٠ سبتمبر ٢٠٢٧، والبديل هو Developer Device Platform على Google Cloud. يبقى Test Lab مجرد checkpoint مؤقت، ومش عمود أساسي نبني عليه: العمود الأساسي هو `visual.sh` (وبعده `device-shots.sh` على جهاز حقيقي).

## ١. الطريق الأساسي: `visual.sh`

بيسحب بيكسل حقيقي من الشاشة على الـJVM (Robolectric في وضع `NATIVE`، نفس المحرك اللي بيقف تحت Roborazzi)، من غير جهاز ولا حساب.

**مرة واحدة، في المشروع:**
1. حط `VisualScreensTest.java` في `app/src/test/java/com/devicehealth/app/visual/`.
2. في `app/build.gradle`:

```gradle
android {
    testOptions { unitTests { includeAndroidResources = true } }
}
dependencies {
    testImplementation 'junit:junit:4.13.2'
    testImplementation 'org.robolectric:robolectric:4.14.1'
    testImplementation 'androidx.test:core:1.6.1'
}
tasks.withType(Test).configureEach {
    def out = project.findProperty('visualOut') ?: "${buildDir}/visual"
    def screens = project.findProperty('visualScreens') ?: ''
    def sizes = project.findProperty('visualSizes') ?: ''
    systemProperty 'visual.out', out
    if (screens) systemProperty 'visual.screens', screens
    if (sizes) systemProperty 'visual.sizes', sizes
}
```
3. `app/src/test/resources/robolectric.properties` فيه `sdk=34`.
4. `visual-screens.txt` في جذر المشروع: شاشة في كل سطر.

**كل بناء:**
```bash
./visual.sh --label build-1042
./visual.sh --label build-1043 --previous build/visual-runs/build-1042
```

بيطلع `build/visual-runs/<label>/` فيها `main__411x891-420dpi.png` لكل شاشة×مقاس، و`index.json`، و`diff-vs-<label>/report.html` فيه الفرق جنب بعضه.

الافتراضي ٣ مقاسات: تليفون صغير 360dp، تليفون كبير 411dp، تابلت 800dp. غيّرها بـ`--sizes "w360dp-h780dp-xxhdpi,w600dp-h960dp-xhdpi"`.

## ٢. على جهاز مازن: `device-shots.sh`

```bash
./device-shots.sh --label build-1042 --start-avd Pixel_6_API_34
```
بيغيّر مقاس الشاشة والكثافة بـ`wm size`/`wm density`، يفتح كل شاشة بـ`am start`، ويصوّر بـ`screencap`. بيرجّع المقاس الأصلي في الآخر.

## ٣. Checkpoint: `testlab.sh`

```bash
./testlab.sh --apk app/build/outputs/apk/debug/app-debug.apk --label build-1042 \
             --project <PROJECT_ID> --bucket gs://<BUCKET>
```
Robo test بيلف التطبيق لوحده، بيصوّر كل شاشة بيوصلها، وبيسجّل فيديو، من غير ما نكتب تست.

## المقارنة لوحدها

```bash
python3 compare.py --current build/visual-runs/build-1043 --previous build/visual-runs/build-1042
```
بيطبع الشاشات اللي اتحركت ونسبة البكسل اللي اتغيّر، وبيكتب `report.html` و`diff-*.png` و`sbs-*.png`. بيخرج بـ0 لو مفيش حاجة اتحركت.

## شاشات Compose

نفس الطريقة بتشتغل مع شاشات Compose: `ActivityScenario` بيفتح الـActivity، و`decor.draw()` بيرسم شجرة الـCompose معاها، بشرط إن تبعيات الـcompose موجودة في `testImplementation` زي ما هي في `implementation` (أسهل طريقة: `testImplementation` على المشروع الفرعي أو نفس الـBOM).

## حدود لازم تتقال

- الصور دي للشاشات اللي بتفتح لوحدها. أي شاشة محتاجة تسجيل دخول أو بيانات بتتحدد في سطر الشاشة نفسه: `com.x.ChatActivity?conversationId=1`.
- الـJVM بيرسم الشاشة مرة واحدة ساكنة؛ مفيش أنيميشن ولا فيديو. الفيديو من `testlab.sh` أو من الجهاز.
- الحاجات اللي بتتقري من نظام التشغيل بره التطبيق (كاميرا، إشعارات النظام) مش بتظهر في وضع الـJVM؛ دي من الإيميوليتور أو Test Lab.
