/* Device Health — client */
(function(){
'use strict';
const $ = s => document.querySelector(s);

/* ---------- i18n: follow the device language ---------- */
const LANG = (() => {
  /* no in-app switch any more: the app follows the phone's language, and nothing else */
  try {
    const q = new URLSearchParams(location.search).get('lang');
    if(q === 'ar' || q === 'en') return q;
  } catch(e){}
  /* follow the phone, which is the only rule now that the language row is gone: an English phone
     gets the English app, including the health screens, and an Arabic one gets Arabic. */
  try {
    const b = window.PhoneHealthBridge;
    if(b && typeof b.locale === 'function'){
      const bl = String(b.locale() || '').toLowerCase();
      if(bl) return bl.indexOf('ar') === 0 ? 'ar' : 'en';
    }
  } catch(e){}
  const list = (navigator.languages && navigator.languages.length) ? navigator.languages : [navigator.language || 'ar'];
  const l = String(list[0] || 'ar').toLowerCase();
  return l.indexOf('ar') === 0 ? 'ar' : 'en';
})();
const EN = LANG === 'en';
/* the compose field follows the interface's direction, as their ComposeText does (it takes the
   locale's textDirection): with dir="auto" alone an empty field kept the document's direction, so
   an English placeholder sat at the far end of the field, hard against the camera icon.
   unicode-bidi:plaintext keeps Arabic text rendering right to left inside an LTR field. */
try { const _ti = $('#textInput'); if(_ti) _ti.dir = EN ? 'ltr' : 'rtl'; } catch(e){}
const L = (a, e) => EN ? e : a;
const LOCALE = EN ? 'en-GB' : 'ar-EG';
const DICT = {" أنوية": " cores", " جيجا": " GB", " جيجا · متاح ": " GB · free ", " د": " m", " س ": " h ", " ميجابت/ث": " Mbps", "--٪": "--%", "Device Health 1.4.2 — مراجعة صحة الجهاز": "Device Health 1.4.2 — device health review", "آخر فحص: ": "Last scan: ", "آمن": "Secure", "أدخل اسم المستخدم وكلمة المرور": "Enter username and password", "أدخل رقم PIN": "Enter PIN", "أمس": "Yesterday", "أنشئ حساب المزامنة. يُسمح بحسابين فقط على هذا الجهاز.": "Create the sync account. Only two accounts are allowed on this device.", "إخفاء": "Hide", "إدارة الحساب": "Account management", "إدارة حساب الطرف الآخر": "Manage the other account", "إرسال": "Send", "إشعارات عند تغيّر حالة الجهاز": "Alerts when device status changes", "إظهار": "Show", "إعادة الاتصال…": "Reconnecting…", "إعادة ترتيب الذاكرة": "Reordering memory", "إغلاق التطبيقات غير الضرورية": "Closing unnecessary apps", "إلغاء": "Cancel", "إنشاء الحساب": "Create account", "إنشاء حساب جديد": "Create new account", "اتركها فاضية لو مش عايز تغيّرها. لما تحفظ، صاحبك هيخرج ويدخل بالباسورد الجديد.": "Leave it empty to keep it. On save he signs out and back in with the new password.", "استرجاع القفل": "Recover lock", "اسم الطرف الآخر": "Other person's name", "اسم المستخدم": "Username", "اسم المستخدم الجديد": "New username", "اسمك": "Your name", "اكتب اسم المستخدم الجديد": "Enter the new username", "اكتب اسمك": "Enter your name", "اكتب كلمة المرور الأول": "Type the password first", "اكتمل": "Done", "الأمان": "Security", "الإشعارات غير مدعومة على هذا المتصفح": "Notifications are not supported in this browser", "الإصدار": "Version", "الإعدادات": "Settings", "الاسم الظاهر": "Display name", "الاسم الظاهر (اختياري)": "Display name (optional)", "البطارية": "Battery", "التأكيد لا يطابق": "Confirmation does not match", "التحسين التلقائي": "Auto optimisation", "التخزين": "Storage", "التطبيقات": "Apps", "الجهاز سليم": "Device is healthy", "الحالة العامة": "Overall status", "الحد الأقصى 25 ميجا": "Maximum 25 MB", "الحرارة": "Temperature", "الحساب المرتبط": "Linked account", "الحمل ": "Load ", "الذاكرة": "Memory", "الرقم الحالي": "Current PIN", "الرقم السري": "PIN", "الرقم السري (٤-٦ أرقام)": "PIN (4-6 digits)", "الرقم غير صحيح": "Wrong PIN", "الرقم لازم ٤-٦ أرقام": "PIN must be 4-6 digits", "الرقم ماتسجلش صح، جرب تاني": "PIN didn't save correctly, try again", "الشبكة": "Network", "عناية بالجهاز": "Device care", "المزامنة": "Sync", "المساحة مش كافية للصورة": "Not enough space for the image", "المظهر": "Appearance", "المعالج": "Processor", "المكالمات الصوتية هتتضاف في التحديث الجاي": "Voice calls are coming in the next update", "اليوم": "Today", "انتهت الجلسة": "Session expired", "انتهت الجلسة، سجّل الدخول من جديد": "Session expired, sign in again", "تأكيد الرقم": "Confirm PIN", "تأكيد كلمة المرور الجديدة": "Confirm new password", "تحتاج شحن": "Needs charging", "تحديد رقم سري للدردشة": "Set a chat PIN", "تحسين استهلاك البطارية": "Optimising battery use", "تحسين الجهاز": "Optimise device", "تسجيل الخروج": "Sign out", "تسجيل صوتي": "Record voice", "تعذر الاتصال، جرب تاني": "Could not connect, try again", "تعذر قراءة الصورة": "Could not read the image", "تعذّر الإرسال: ": "Send failed: ", "تعذّر الاتصال": "Could not connect", "تعذّر التحميل": "Could not load", "تعذّر الحفظ": "Could not save", "تغيير اسم المستخدم": "Change username", "تغيير الاسم الظاهر": "Change display name", "تغيير رقم قفل الدردشة": "Change chat lock PIN", "تغيير كلمة المرور": "Change password", "تلقائي": "Automatic", "تم": "Done", "تم إلغاء القفل": "Lock removed", "تم إيقاف تنبيهات الجهاز": "Device alerts turned off", "تم الحفظ": "Saved", "تم الحفظ. صاحبك هيدخل من جديد بالباسورد الجديد": "Saved. He will sign in again with the new password", "تم تحسين الجهاز · تحرير ١٫٢ جيجا من الملفات المؤقتة": "Device optimised · 1.2 GB of cache freed", "تم تغيير اسم المستخدم إلى ": "Username changed to ", "تم تغيير الاسم الظاهر": "Display name changed", "تم تغيير الخلفية": "Wallpaper changed", "تم تغيير كلمة المرور": "Password changed", "تم تفعيل تنبيهات الجهاز": "Device alerts turned on", "تم تفعيل تنبيهات صحة الجهاز": "Device health alerts turned on", "تم تفعيل قفل الدردشة": "Chat lock turned on", "تنبيهات الجهاز": "Device alerts", "تنظيف الملفات المؤقتة يوميًا": "Clean cache daily", "جارٍ الإرسال…": "Sending…", "جارٍ الاتصال…": "Connecting…", "جارٍ الرفع…": "Uploading…", "جارٍ الفحص…": "Checking…", "جارٍ تحسين الجهاز…": "Optimising device…", "جارٍ فحص النظام": "Scanning the system", "جيدة": "Good", "حفظ": "Save", "حفظ كلمة المرور": "Save password", "خلفية الدردشة": "Chat wallpaper", "خيارات": "Options", "داكن": "Dark", "الداشبورد": "Dashboard", "دودل": "Doodle", "ربط الجهاز": "Link device", "رجوع": "Back", "رسالة": "Message", "سجّل الدخول لمزامنة بيانات الجهاز بين أجهزتك.": "Sign in to sync device data across your devices.", "سجّل الدخول لمزامنة بيانات صحة الجهاز بين أجهزتك.": "Sign in to sync device health data across your devices.", "سليمة": "OK", "شاومي": "Xiaomi", "شبه ممتلئ": "Almost full", "شكل الواجهة": "Look", "شكل الواجهة: ": "Look: ", "صوتية · ": "Voice · ", "صورة": "Image", "ضغط عالٍ": "High pressure", "ضمن المعدل الطبيعي": "Within normal range", "طبيعية": "Normal", "عن التطبيق": "About", "فاتح": "Light", "فحص الجهاز": "Device scan", "فشل إرسال الصوت": "Voice send failed", "فشل الرفع: ": "Upload failed: ", "قاعدة البيانات": "Database", "قفل الجهاز": "Device lock", "قفل الدردشة برقم سري": "Chat lock with a PIN", "قيد الاستخدام": "In use", "قيد الشحن": "Charging", "كاميرا": "Camera", "كلمة المرور": "Password", "كلمة المرور الجديدة (٨ أحرف على الأقل)": "New password (8 characters or more)", "كلمة المرور الجديدة قصيرة": "New password is too short", "كلمة المرور الحالية": "Current password", "كلمة المرور غير صحيحة": "Wrong password", "كلمة مرور الحساب": "Account password", "كلمة مرور جديدة": "New password", "لا أخطاء": "No errors", "لا توجد تهديدات": "No threats", "لا يمكن الوصول للميكروفون": "Cannot access the microphone", "لديّ حساب بالفعل": "I already have an account", "لم يتم العثور على مشاكل": "No problems found", "لم يتم الفحص بعد": "Not scanned yet", "لم يتم تفعيل الإشعارات": "Notifications were not enabled", "لون": "Colour", "م": "M", "مالك": "Owner", "متبقي ": "Left ", "متزامنة مع الجهاز": "Synced with device", "متصل الآن": "Online now", "متصلة": "Connected", "محدّثة": "Up to date", "محمي": "Protected", "مرتفعة": "High", "مرتفعة قليلًا": "Slightly high", "مرفق": "Attach", "مزامنة": "Sync", "مزامنة الجهاز": "Device sync", "مسح الملفات المؤقتة": "Clearing cache", "مفيش تغيير": "Nothing changed", "مقفل": "Locked", "مكالمة صوتية (قريبًا)": "Voice call (soon)", "مكتملة": "Complete", "ملفات النظام": "System files", "ممتازة": "Excellent", "من أصل ": "of ", "منخفضة": "Low", "منذ آخر إعادة تشغيل": "Since last reboot", "مسح الكود": "Scan the code", "ارفع الكود": "Upload the code", "حفظ صورة الكود": "Save the code picture", "التحقق من كود الطرف التاني": "Verify the other person's code", "نسخ": "Copy", "نسيت الرقم؟": "Forgot PIN?", "وقت التشغيل": "Uptime", "يتبع إعداد النظام": "Follows system setting", "يتم تحليل مكونات الجهاز…": "Analysing device components…", "يعمل": "Working", "يكتمل الشحن قريبًا": "Charging almost complete", "يمكنك إيقافها من إعدادات المتصفح": "You can turn it off in browser settings", "٤ أرقام على الأقل": "At least 4 digits", "٪": "%", "الملف الشخصي": "Profile", "لا توجد عناصر": "Nothing here", "ميديا": "Media", "ملفات": "Files", "روابط": "Links", "كتم": "Mute", "إلغاء الكتم": "Unmute", "خدمة المراقبة": "Monitoring service", "محتاجة إذن": "Needs permission", "الرسايل بتوصل والتطبيق مقفول": "Messages arrive while the app is closed", "خدمة الطرف التاني": "Other phone service", "محتاجة ضبط": "Needs setup", "فتح ببصمة الصباع": "Fingerprint unlock", "افتح ببصمة الصباع": "Unlock with fingerprint", "تُحفظ الخلفية على هذا الجهاز فقط.": "Wallpaper is saved on this device only.", "اختر من الصور": "Choose from photos", "أرقام الأمان": "Safety numbers", "رقم الأمان": "Safety number", "النسخة الاحتياطية": "Backup", "المساحة والتخزين": "Storage", "القفز لتاريخ": "Jump to date", "التشفير": "Encryption", "تشفير الرسايل القديمة": "Encrypt old messages", "شكل الدردشة": "Chat appearance", "لون الدردشة": "Chat color", "الخلفية": "Wallpaper", "مفعّل": "On", "مش مفعّل": "Off", "استطلاع": "Poll", "الأمس": "Yesterday", "المعرض": "Gallery", "ملف": "File", "جهة اتصال": "Contact", "الموقع": "Location", "سؤال": "Question", "استطلاع جديد": "New poll", "إضافة خيار": "Add option", "إضافة وسائط": "Add media", "إضافة ميديا": "Add media", "صور متعددة": "Multiple photos", "اللون": "Colour", "قلم": "Pen", "ماركر": "Marker", "نص": "Text", "تمويه": "Blur", "قص وتدوير": "Crop & rotate", "تدوير": "Rotate", "فلاتر": "Filters", "قلب": "Flip", "تراجع": "Undo", "إعادة": "Redo", "تشغيل": "Play", "إيقاف مؤقت": "Pause", "تصوير": "Capture", "تبديل الكاميرا": "Switch camera", "إغلاق": "Close", "حذف": "Delete", "تحميل الميديا": "Load media", "جودة الوسائط": "Media quality", "أصلي": "Original", "عادي": "Standard", "أسرع، بيانات أقل": "Faster, less data", "أبطأ، بيانات أكثر": "Slower, more data", "نسبة الأبعاد": "Aspect ratio", "إظهار الكلمات": "Show the words", "نسخ الكود": "Copy the code", "كود الاسترجاع": "Recovery code", "التحقق": "Verify", "إعادة المحاولة": "Retry", "التالي": "Next", "النتيجة السابقة": "Previous result", "النتيجة التالية": "Next result", "بحث": "Search", "بحث في الرسايل": "Search messages", "إغلاق البحث": "Close search", "إلغاء الرد": "Cancel reply", "إضافة شرح توضيحي…": "Add a caption…", "اطرَح سؤالًا": "Ask a question", "كل": "All", "دائمًا": "Always", "اللغة": "Language", "العربية": "Arabic", "الإنجليزية": "English", "آخر الرسايل": "Latest messages", "أبدًا": "Never", "أخضر": "Green", "أزرق": "Blue", "إنشاء نسخة احتياطية": "Create a backup", "إيموجي": "Emoji", "استرجاع من نسخة": "Restore from a backup", "اسحب الصورة وظبط الكادر، وزوّم بالشريط تحت": "Drag the picture to frame it, and zoom with the slider below", "اسحب للإلغاء": "Slide to cancel", "افتح الإعدادات": "Open settings", "التغيّرات في رقم الأمان": "Changes in the safety number", "الخيارات": "Options", "الرسايل نفسها مش بتتمسح. الميديا بس بتتشال من التليفون وبتنزل تاني لما تفتحها.": "The messages themselves are not deleted. Only the media is removed from the phone, and it downloads again when you open it.", "السماح بالتصويت عدة مرّات": "Allow voting more than once", "الشات وكل الرسايل والصور والصوت من السيرفر ومن التليفونين.": "The chat, all the messages, pictures and voice notes, from the server and from both phones.", "الكود ده واحد ليكم انتوا الاتنين، وبيفتح النسخة الاحتياطية. اكتبوه أو صورتوه وحطوه برة الفون. لو ضاع من حد فيكم، التاني يديهوله.": "This code is one for both of you, and it opens the backup. Write it down or photograph it and keep it off the phone. If one of you loses it, the other gives it to him.", "المساحة اللي الشات واخدها على التليفون": "The space the chat takes on the phone", "امسح الكود ده بكاميرا التطبيق على فون الطرف التاني. لو الكودين اتطابقوا، يبقى المحادثة هي هي ومفيش حد في النص.": "Scan this code with the app camera on the other phone. If the two codes match, it is the same conversation and nobody is in the middle.", "تحويل": "Forward", "تعذّر تشغيل الفيديو": "Could not play the video", "صورة البروفايل": "Profile picture", "قبول": "Accept", "كتم الصوت": "Mute", "لسه معملتش نسخة.": "No backup made yet.", "مسح الميديا الأقدم من ٣٠ يوم": "Delete media older than 30 days", "مسح كل الشاتات": "Clear all chats", "مسح كل الميديا": "Delete all media", "مسح نهائي": "Delete for good", "مفيش رجوع في المسح.": "Deleting cannot be undone.", "ملصقات": "Stickers", "ملف واحد مشفّر بيتحفظ في التنزيلات على تليفونك: كل الرسايل والإعدادات. الكلمة اللي بتكتبها هي اللي بتفتحه — من غيرها مفيش حد يقدر يقراه.": "One encrypted file is saved to Downloads on your phone: every message and every setting. The word you type is what opens it - without it nobody can read it.", "هيتشال": "Will be removed", "واي فاي بس": "Wi-Fi only", "الحد الأقصى 10": "Maximum 10", "الرسايل والصور المصغّرة": "Messages and thumbnails", "الكيبورد": "Keyboard", "عدد الرسايل": "Number of messages", "اسحب لإعادة الترتيب": "Drag to reorder", "رسالة محفوظة على التليفون": "Message saved on the phone", "ميديا محفوظة على التليفون": "Media saved on the phone", "رسالة من عندك؟": "A message from you?", "رسالة للجميع؟": "Message for everyone?", "من غير نت": "No connection", "الأصلي": "Original", "قديم": "Old", "أبيض وأسود": "Black and white", "ميجا": "MB", "كيلو": "KB", "صوت": "Voice", "دقيقة": "minute", "خيار": "Option", "كمّل": "Continue", "وقف عند": "Stopped at", "اتمسح": "Deleted", "اترجعت": "Restored", "ناعم": "Soft", "دافئ": "Warm", "بارد": "Cool", "وجوه": "Faces", "إيدين وقلوب": "Hands & hearts", "حاجات": "Things", "ميديا فشلت": "Media failed", "ميديا — مفيش حاجة اختفت": "Media - nothing disappeared", " ملف · ": " File · "};

/* the dashboard's words, for the English build */
Object.assign(DICT, {"الحساب": "Account", "تعديل الصورة": "Edit photo", "الاسم": "Name", "اسم المستخدم": "Username", "كلمة المرور": "Password", "تغيير": "Change", "قفل التطبيق": "Lock the app", "رقم سري": "PIN", "رقم سري + بصمة": "PIN + fingerprint", "مش مقفول": "Off", "الاستخدام": "Usage", "التليفون التاني": "The other phone", "ربط جهازه من جديد": "Set up his device again", "كود ٨ حروف · صالح ساعة · بيشتغل مرة واحدة": "8 characters · valid for an hour · works once", "إزالة الجهاز": "Remove the device", "الجهاز القديم مش هيقرا أي جديد": "The old device will not read anything new", "الخصوصية والأمان": "Privacy and security", "التشفير قبل الرفع": "Encrypted before it leaves the phone", "الصورة والصوت بيتقفلوا على التليفون قبل ما يسيبوه، والمفاتيح مش بتطلع منه": "Photos and voice are sealed on the phone before they leave it, and the keys never leave it", "الميديا على Backblaze": "Media on Backblaze", "١٠ جيجا مجانًا · مخزن خاص · من غير كارت ولا رقم": "10 GB free · a private store · no card, no number", "السيرفر مش بيفتح حاجة، ومفيش نسخة من أي كود عنده. اللي يرجّع حسابك هو مفتاح المرور، أو الكود اللي على الورق.": "The server cannot open anything and keeps no copy of any code. Your passkey, or the code on paper, is what brings the account back.", "الاسترداد": "Recovery", "مفتاح المرور": "Passkey", "كود الاسترداد بتاعي": "My recovery code", "٢٤ كلمة · اطبعها وحطها برة الفون": "24 words · print it and keep it off the phone",   "مش مفعّل": "Off", "متصل الآن": "Online now"});
/* words that had no English: the dashboard's own rows, the editor's controls, the empty states and
   the measurements. Kept as one block so the next review reads them together. */
Object.assign(DICT, {
  "لوحة المالك": "Owner dashboard",
  "الحسابان، والتشفير، والشروط، والاسترداد": "Both accounts, encryption, terms and recovery",
  "دخول": "Sign in",
  "تعديل الرسالة": "Edit message",
  "كلمة المرور مش بتتعرض ومش بتتنسخ. اللي تقدر تعمله هو إنك تحط واحدة جديدة تحت.": "The password is never shown and never copied. What you can do is set a new one below.",
  "لون الدردشة والخلفية": "Chat colour and wallpaper",
  "الوسائط المشتركة": "Shared media",
  "القياسات": "Measurements",
  "أبطأ ١٠ حاجات": "10 slowest things",
  "كل حاجة بالترتيب": "Everything in order",
  "كود": "Code",
  "تأكيد": "Confirm",
  "تعديل بيانات الطرف التاني": "Edit the other person's details",
  "لون واحد": "One colour",
  "تدرّج": "Gradient",
  "بدون": "None",
  "إزيك، وصلت؟": "Hi, did it arrive?",
  "وصلت، الحمد لله": "It arrived, thank God",
  "تمام، أشوفك بكرة": "Alright, see you tomorrow",
  "بكرة إن شاء الله": "Tomorrow, God willing",
  "درجة اللون": "Hue",
  "التشبّع": "Saturation",
  "درجة اللون (التانية)": "Hue (second)",
  "التشبّع (التانية)": "Saturation (second)",
  "أنت": "You",
  "إزالة الكل": "Remove all",
  "ارسم في أي مكان لتمويهه": "Draw anywhere to blur it",
  "الانتقال إلى تاريخ": "Go to a date",
  "النتيجة الأقدم": "Older result",
  "النتيجة الأحدث": "Newer result",
  "إلغاء التعديل": "Cancel the edit",
  "حفظ التعديل": "Save the edit",
  "رجوع إلى الوراء": "Undo",
  "إعادة توجيه": "Forward",
  "مشاركة": "Share",
  "خيارات أكثر": "More options",
  "موضع التشغيل": "Playback position",
  "إرجاع للوراء": "Rewind",
  "تقديم سريع": "Fast forward",
  "سماكة القلم": "Pen thickness",
  "تشغيل الفيديو": "Play the video",
  "التفاعلات": "Reactions",
  "لسه مفيش قياس": "Nothing measured yet",
  "اختار من الصور": "Choose from photos",
  "خلفيات جاهزة": "Ready-made wallpapers",
  "طلب: ": "req: ",
  "فتح: ": "open: ",
  "فتح الشات": "open chat",
  "تغيير اللون": "change colour"
});

/* the worker's refusals. The worker answers in the page's own language, and the screen shows the
   answer as it arrives, so every one of them needs its English here. check-i18n.py refuses a new
   Arabic error in src/api.js that has no entry in this block. */
Object.assign(DICT, {
  "السيرفر وصل حده النهاردة، الشات شغال من التليفون": "The server has hit today's limit; the chat keeps working from the phone",
  "اسم مستخدم غير صالح": "That username is not valid",
  "كلمة المرور قصيرة": "That password is too short",
  "اسم المستخدم مستخدم بالفعل": "That username is taken",
  "اكتمل عدد الحسابات على هذا الخادم": "This server already has its two accounts",
  "محاولات كتير، استنى عشر دقايق وجرب تاني": "Too many attempts, wait ten minutes and try again",
  "بيانات الدخول غير صحيحة": "Those sign-in details are wrong",
  "الجهاز ده مسحوب. محتاج كود من المالك عشان يرجع": "This device was removed. It needs a code from the owner to come back",
  "اكتب الاسم": "Enter the name",
  "تغيير اسم المستخدم من حساب المالك فقط": "Only the owner's account can change the username",
  "كلمة المرور الحالية خطأ": "The current password is wrong",
  "اسم المستخدم غير صالح (٣-٢٤ حرف لاتيني أو أرقام)": "That username is not valid (3-24 Latin letters or digits)",
  "الاسم مستخدم بالفعل": "That name is taken",
  "هذا الإعداد للمالك فقط": "Only the owner can change this",
  "لا يوجد حساب آخر": "There is no other account",
  "كلمة المرور قصيرة (٨ أحرف على الأقل)": "That password is too short (8 characters or more)",
  "اكتب اسم الحساب": "Enter the account name",
  "الحساب مش موجود": "No such account",
  "مش ممكن تربط الحساب بنفسه": "An account cannot be linked to itself",
  "اكتب اسم الحساب الأول": "Enter the account name first",
  "فيه ربط قائم بالفعل": "A link already exists",
  "الربط فشل": "The link failed",
  "الربط مش متماثل": "The two sides do not match",
  "مش ممكن تفك الحساب بتاعك": "You cannot unlink your own account",
  "مفتاح غير صالح": "That key is not valid",
  "الطلب انتهى، جرب تاني": "The request expired, try again",
  "مفيش مفتاح مرور على الحساب ده": "This account has no passkey",
  "التوقيع مش مطابق": "The signature does not match",
  "الرقم السري لازم ٤-٦ أرقام": "The PIN must be 4-6 digits",
  "الرقم الحالي غير صحيح": "The current PIN is wrong",
  "الرقم غير صحيح": "Wrong PIN",
  "محتاج اسم المستخدم وكلمة المرور": "A username and a password are needed",
  "البيانات غير صحيحة": "Those details are wrong",
  "كلمة المرور غير صحيحة": "Wrong password",
  "تغيير كلمة المرور من حساب المالك فقط": "Only the owner's account can change the password",
  "نوع غير مدعوم": "That type is not supported",
  "رسالة فارغة": "Empty message",
  "ملف مفقود": "The file is missing",
  "تصويت غير صالح": "That poll is not valid",
  "جهة اتصال غير صالحة": "That contact is not valid",
  "موقع غير صالح": "That place is not valid",
  "الحساب مش مربوط بجهاز تاني": "The account is not linked to another device",
  "ملف فارغ": "Empty file",
  "بيانات ناقصة": "Some details are missing"
});

/* every string the sweep could not translate, named once: an Arabic string must never sit on an
   English phone without anyone knowing which key is missing */
/* a string counts as Arabic only when it carries a real Arabic letter: Arabic-Indic digits
   (U+0660-0669), the decimal separator (U+066B) and the percent sign (U+066A) are numbers and
   units, so a reading like 34\u066B1\u00B0C is not an untranslated string */
const AR_TEXT = /[\u0621-\u065F\u066E-\u06D3]/;
const langMissSeen = new Set();
const langMiss = [];
let langTranslated = 0;
function missKey(t){
  if(langMissSeen.has(t)) return;
  langMissSeen.add(t);
  if(langMiss.length < 400) langMiss.push(t);
  try { console.warn('[i18n] no key for: ' + t); } catch(e){}
}
function trText(s){
  if(!EN || !s) return s;
  const t = s.trim();
  if(!t) return s;
  const hit = Object.prototype.hasOwnProperty.call(DICT, t);
  let out = hit ? DICT[t] : t;
  out = out.replace(/[\u0660-\u0669]/g, d => String(d.charCodeAt(0) - 0x0660)).replace(/\u066B/g, '.').replace(/\u066A/g, '%');
  if(!hit && AR_TEXT.test(t)) missKey(t);
  if(out === t) return s;
  const lead = s.match(/^\s*/)[0], trail = s.match(/\s*$/)[0];
  return lead + out + trail;
}
function trNode(n){
  const p = n.parentElement;
  if(!p || p.closest('#msgList')) return;
  const tag = p.tagName;
  if(tag === 'SCRIPT' || tag === 'STYLE') return;
  const v = trText(n.nodeValue);
  if(v !== n.nodeValue){ n.nodeValue = v; langTranslated++; }
}
function trAll(root){
  if(!EN || !root) return;
  if(root.nodeType === 3){ trNode(root); return; }
  const w = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  let n; while((n = w.nextNode())) trNode(n);
  if(root.querySelectorAll){
    root.querySelectorAll('[placeholder],[aria-label],[title],[alt]').forEach(el => {
      ['placeholder','aria-label','title','alt'].forEach(a => {
        const v = el.getAttribute(a);
        if(v){ const t = trText(v); if(t !== v){ el.setAttribute(a, t); langTranslated++; } }
      });
    });
  }
}
function langStats(){
  return { lang: EN ? 'en' : 'ar', dictKeys: Object.keys(DICT).length, translated: langTranslated, missing: langMiss.length, missingKeys: langMiss.slice(0, 200) };
}
try { window.__phLangStats = langStats; } catch(e){}
function initLang(){
  document.documentElement.lang = EN ? 'en' : 'ar';
  document.documentElement.dir = EN ? 'ltr' : 'rtl';
  if(!EN) return;
  trAll(document.body);
  const mo = new MutationObserver(muts => {
    muts.forEach(m => {
      if(m.type === 'characterData') trNode(m.target);
      else if(m.addedNodes) m.addedNodes.forEach(n => trAll(n));
    });
  });
  mo.observe(document.documentElement, {subtree: true, childList: true, characterData: true});
}

const state = {
  token: localStorage.getItem('ph_t') || '',
  me: null, lastId: parseInt(localStorage.getItem('ph_last') || '0', 10) || 0,
  pollTimer: null, screen: 'home', taps: 0, tapT: 0,
  rec: null, recChunks: [], recT0: 0, recTimer: null, recStream: null,
  authMode: 'login', health: {}, peer: null, sending: false, hasPin: false,
  msgs: {}, chgTs: 0
};

/* ---------- helpers ---------- */
const seed = (() => { const d = new Date(); return d.getFullYear() * 372 + (d.getMonth() + 1) * 31 + d.getDate(); })();
function pseudo(n){ const x = Math.sin(seed * 12.9898 + n * 78.233) * 43758.5453; return x - Math.floor(x); }
function clamp(v,a,b){ return Math.max(a, Math.min(b, v)); }
function fmtDur(ms){ const s = Math.round(ms/1000); return Math.floor(s/60) + ':' + String(s%60).padStart(2,'0'); }
const AR_DIGITS = '٠١٢٣٤٥٦٧٨٩';
function ar(v){ return EN ? String(v) : String(v).replace(/[0-9]/g, d => AR_DIGITS[+d]); }
function fmtHours(h){ const H = Math.floor(h), M = Math.round((h-H)*60); return L(H + ' س ' + M + ' د', H + ' h ' + M + ' m'); }
function toast(msg){ const t = $('#toast'); t.textContent = msg; t.classList.remove('hidden'); clearTimeout(t._h); t._h = setTimeout(()=>t.classList.add('hidden'), 2600); }
function b64urlToBytes(s){ s = s.replace(/-/g,'+').replace(/_/g,'/'); const pad = '='.repeat((4 - s.length % 4) % 4); const bin = atob(s + pad); const u = new Uint8Array(bin.length); for(let i=0;i<bin.length;i++) u[i] = bin.charCodeAt(i); return u; }

/* a single 401 is not a sign-out: a redeploy or a slow edge can answer it once, and signing him
   out in the middle of the chat looks like the app threw him out. Ask the server who we are, and
   only a real "session ended" signs out; anything else retries the call once. */
let authProbeBusy = false;
async function sessionAlive(){
  if(authProbeBusy) return true;
  authProbeBusy = true;
  try {
    for(let i=0;i<2;i++){
      if(i) await new Promise(r => setTimeout(r, 800));
      const r = await fetch('/api/me', {headers:{'Authorization':'Bearer ' + state.token}, cache:'no-store'});
      if(r.status !== 401) return true;
    }
    return false;
  } catch(e){ return true; }        /* no network is not a sign-out */
  finally { authProbeBusy = false; }
}
/* ---------- two addresses, one database ----------
   The worker and its standby are the same code reading the same database. The phone keeps
   both addresses and uses whichever answered last: a request that fails - a 5xx, a timeout,
   the edge refusing because the day's allowance is gone - is retried on the other address in
   the same breath, so nothing waits for a person to notice. Both addresses read the same rows,
   so the message cursor (the last id on this phone) stays correct across a switch: nothing is
   replayed twice and nothing is skipped.
   The standby address comes from the build, from /api/ping, or from a line typed in settings. */
let phGoodBase = '';
function phAltUrl(){
  try { return String(localStorage.getItem('ph_alt') || '').replace(/\/+$/, ''); } catch(e){ return ''; }
}
function phBases(){
  const out = [];
  const add = u => { u = String(u || '').trim().replace(/\/+$/, ''); if(out.indexOf(u) < 0) out.push(u); };
  add(phGoodBase);
  add(phAltUrl());
  add((typeof PH_STANDBY === 'string') ? PH_STANDBY : '');
  return out;
}
/* one plain line at the top of the screen while the server is out of allowance. the chat keeps
   working from the phone's own copy underneath it: no error screen, no blank page */
function phLimitNote(on){
  try {
    let el = document.getElementById('phLimitNote');
    if(!on){ if(el) el.remove(); return; }
    if(el) return;
    el = document.createElement('div');
    el.id = 'phLimitNote';
    el.textContent = L('السيرفر وصل حده النهاردة — الشات شغال من التليفون',
                       'The server reached its daily limit - the chat keeps working from this phone');
    el.style.cssText = 'position:fixed;left:0;right:0;top:0;z-index:9999;padding:6px 10px;text-align:center;' +
      'font:13px system-ui,-apple-system,sans-serif;background:#7a5c00;color:#fff;';
    document.body.appendChild(el);
  } catch(e){}
}
async function phFetch(path, opts){
  const bases = phBases();
  let last = null;
  for(const base of bases){
    const ctl = (typeof AbortController !== 'undefined') ? new AbortController() : null;
    const to = ctl ? setTimeout(() => { try { ctl.abort(); } catch(e){} }, 32000) : null;
    try {
      const r = await fetch(base + path, Object.assign({}, opts, ctl ? {signal: ctl.signal} : {}));
      if(to) clearTimeout(to);
      const ra = Number(r.headers.get('x-ph-retry-after') || 0);
      state.retryAfter = ra > 0 ? ra : 0;
      /* the database's own allowance is one for both addresses, so a quota answer is not a
         reason to knock on the other door - it is a reason to wait */
      /* only the worker's own quota answer raises the banner: it is the one that carries the
         header. Any other 503 - a deploy window, an upstream hiccup - is not the daily limit and
         must not say so. */
      const quota = r.headers.get('x-ph-quota') === '1' || Number(r.headers.get('x-ph-pct') || 0) > 100;
      state.limited = (r.status === 503 && quota);
      phLimitNote(state.limited);
      if(r.status === 503 && quota){ return r; }
      if(r.status === 503 || r.status >= 500){ last = new Error('HTTP ' + r.status); last.status = r.status; continue; }
      phGoodBase = base;
      return r;
    } catch(e){
      if(to) clearTimeout(to);
      last = e;
    }
  }
  throw last || new Error('net');
}

async function api(path, opts){
  const route = String(path).replace(/^\/api\//, '');
  const _p = perfStart(L('طلب: ','req: ') + route, 'request', route);
  try { return await apiInner(path, opts); } finally { perfEnd(_p); }
}
async function apiInner(path, opts){
  opts = opts || {};
  const headers = Object.assign({'Authorization': 'Bearer ' + state.token}, opts.headers || {});
  if(opts.body && !(opts.body instanceof Blob) && typeof opts.body !== 'string'){ opts.body = JSON.stringify(opts.body); }
  if(opts.json && typeof opts.body === 'string'){ headers['content-type'] = 'application/json'; }
  let r = await phFetch(path, Object.assign({}, opts, {headers}));
  /* a 401 from the sign-in call itself means the username or password is wrong, and it has to reach
     the form as that. Every other 401 means the session died and is worth one retry. */
  const signingIn = path === '/api/login' || path === '/api/register';
  if(r.status === 401 && !signingIn){
    if(!(await sessionAlive())){ logoutLocal(); throw new Error('auth'); }
    r = await phFetch(path, Object.assign({}, opts, {headers}));
    if(r.status === 401){ logoutLocal(); throw new Error('auth'); }
  }
  const txt = await r.text();
  let data = null; try { data = txt ? JSON.parse(txt) : null; } catch(e){ data = {raw: txt}; }
  if(!r.ok){
    const e = new Error((data && (data.error || data.message)) || ('HTTP ' + r.status));
    e.status = r.status; e.data = data;
    throw e;
  }
  return data;
}

/* ---------- peer profile ---------- */
let profItems = { media: [], files: [], links: [] };
let viewerMsg = null;
let profTab = 'media';

/* one value, two readers: the app's copy (WebSession, which the notifications follow) wins when it
   has one, and localStorage is what this page shows before the bridge has been asked */
function mutedPeer(){
  try {
    const b = nativeBridge();
    if(b && typeof b.getPref === 'function'){
      const v = b.getPref('ph_mute');
      if(v === '1' || v === '0') return v === '1';
    }
  } catch(e){}
  try { return localStorage.getItem('ph_mute') === '1'; } catch(e){ return false; }
}
function fmtBytes(n){
  n = Number(n) || 0;
  if(!n) return '';
  if(n < 1024) return n + ' B';
  if(n < 1024 * 1024) return Math.round(n / 1024) + ' KB';
  return (n / 1048576).toFixed(1) + ' MB';
}
function profEsc(t){ return String(t == null ? '' : t).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c])); }

function refreshMute(){
  const on = mutedPeer();
  const b = nativeBridge();
  try { if(b && b.setMuted) b.setMuted(on); } catch(e){}
  const t = $('#profMuteTxt'); if(t) t.textContent = on ? L('إلغاء الكتم','Unmute') : L('كتم','Mute');
  const btn = $('#profMute'); if(btn) btn.classList.toggle('on', on);
}

function setProfSeen(p){
  const el = $('#profSeen'); if(!el) return;
  if(p && p.online){ el.textContent = L('متصل الآن','Online now'); el.classList.add('onl'); return; }
  el.classList.remove('onl');
  el.textContent = (p && p.lastSeen) ? fmtSeen(p.lastSeen) : L('غير متصل','Offline');
}

/* the profile tabs read one list from the server: every picture, clip, voice note, document and
   link in the whole conversation, from both sides, oldest to newest */
function profItem(m){
  return {id: m.id, mediaKey: m.mediaKey, mediaType: m.mediaType, mediaSize: m.mediaSize,
          body: m.body, at: m.createdAt || m.at || 0, mine: !!m.mine};
}
function buildProfData(d){
  const links = (d.links || []).map(l => ({url: l.url, at: l.at || 0, id: l.id, mine: !!l.mine}));
  /* a message written while encryption is on is sealed on the server, so its link is only
     readable here, once this phone has opened it: those are added to the index's own list */
  try {
    const seen = {};
    links.forEach(l => { seen[l.id + '|' + l.url] = 1; });
    Object.keys(state.msgs).forEach(k => {
      const m = state.msgs[k];
      if(!m || m.deletedAt || typeof m.body !== 'string' || !m.body) return;
      const found = m.body.match(/https?:\/\/[^\s<>"']+/g);
      if(!found) return;
      found.forEach(u => {
        const sig = m.id + '|' + u;
        if(seen[sig]) return;
        seen[sig] = 1;
        links.push({url: u, at: m.createdAt || 0, id: m.id, mine: !!m.mine});
      });
    });
    links.sort((a, b) => (a.at || 0) - (b.at || 0));
  } catch(e){}
  profItems = {
    media: (d.media || []).map(profItem),
    files: (d.files || []).map(profItem),
    links: links
  };
  profSave();
  paintProfTab();
}
/* the list is kept on the phone too: the tabs open instantly and the server copy only refreshes them */
function profSave(){
  try { localStorage.setItem('ph_prof', JSON.stringify(profItems)); } catch(e){}
}
function profLoad(){
  try {
    const o = JSON.parse(localStorage.getItem('ph_prof') || 'null');
    if(o && Array.isArray(o.media)){ profItems = o; return true; }
  } catch(e){}
  return false;
}
function buildProf(msgs){
  const media = [], files = [], links = [];
  (msgs || []).forEach(m => {
    if(m.deletedAt) return;
    if(m.mediaKey){
      const t = String(m.mediaType || '');
      const it = profItem(m);
      if(/^(image|video|audio)\//.test(t)) media.push(it); else files.push(it);
    }
    if(m.body){
      const found = String(m.body).match(/https?:\/\/[^\s<>"']+/g);
      if(found) found.forEach(u => links.push({url: u, at: m.createdAt || 0, id: m.id, mine: !!m.mine}));
    }
  });
  profItems = {media: media.reverse(), files: files.reverse(), links: links.reverse()};
  paintProfTab();
}

function profMonthLabel(ts){
  try { return new Date(ts).toLocaleDateString(LOCALE, {month: 'long', year: 'numeric'}); } catch(e){ return ''; }
}
let profPaint = 0;
function profTile(m, grid){
  if(profTab === 'media'){
    const d = document.createElement('button');
    d.className = 'ptile';
    const t = String(m.mediaType || '');
    if(/^video\//.test(t)){
      /* a clip in the profile grid is a still with their play glyph, the same as everywhere else:
         no video element, and the glyph is theirs, not a character */
      const im = document.createElement('img'); im.alt = ''; im.loading = 'lazy';
      d.appendChild(im);
      videoPoster(m).then(u => { if(u) im.src = u; });
      const bd = document.createElement('span'); bd.className = 'pbadge';
      bd.innerHTML = '<svg viewBox="0 0 24 24" width="14" height="14" fill="currentColor" aria-hidden="true"><path d="M20.93 13.51c1.15-0.68 1.15-2.34 0-3.02L7.76 2.72C6.6 2.03 5.12 2.88 5.12 4.23v15.54c0 1.35 1.48 2.2 2.64 1.51l13.17-7.77Z"/></svg>';
      d.appendChild(bd);
    } else if(/^audio\//.test(t)){
      d.classList.add('paud');
      const ic = document.createElement('span'); ic.className = 'paudic'; ic.innerHTML = MIC_SVG; d.appendChild(ic);
      const bd = document.createElement('span'); bd.className = 'pbadge'; bd.textContent = '▶'; d.appendChild(bd);
    } else {
      const img = document.createElement('img');
      img.loading = 'lazy'; img.alt = '';
      mediaSrc(m.mediaKey).then(u => { if(u) img.src = u; else d.classList.add('pblank'); }).catch(() => { d.classList.add('pblank'); });
      d.appendChild(img);
    }
    d.addEventListener('click', () => openViewer(m));
    grid.appendChild(d);
    return;
  }
  if(profTab === 'files'){
    const b = document.createElement('div');
    b.className = 'prow';
    const t = String(m.mediaType || '');
    const nm = m.body || (t.split('/').pop() || L('ملف','File')).toUpperCase();
    b.innerHTML = '<span class="pic">📄</span><span class="ptxt"><b dir="auto">' + profEsc(nm) +
      '</b><small dir="ltr">' + profEsc(fmtBytes(m.mediaSize)) + '</small></span>';
    b.insertAdjacentHTML('beforeend', '<button class="psave" type="button" aria-label="حفظ"><svg viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 4v10"/><path d="M8 11l4 4 4-4"/><path d="M5 19h14"/></svg></button>');
    const sv = b.querySelector('.psave');
    if(sv) sv.addEventListener('click', ev => { ev.stopPropagation(); saveMediaItem(m); });
    grid.appendChild(b);
    return;
  }
  const b = document.createElement('button');
  b.className = 'prow';
  b.innerHTML = '<span class="pic">🔗</span><span class="ptxt"><b dir="ltr">' + profEsc(m.url) + '</b></span>';
  b.addEventListener('click', () => openExternal(m.url));
  grid.appendChild(b);
}
function paintProfTab(){
  const g = $('#profGrid'); if(!g) return;
  g.className = 'profwrap';
  g.innerHTML = '';
  /* newest first, oldest last, for every tab: the grid reads the same way the thread does */
  const list = (profItems[profTab] || []).slice().sort((a, b) => (b.at || 0) - (a.at || 0));
  const empty = $('#profEmpty'); if(empty) empty.classList.toggle('hidden', list.length > 0);
  const token = ++profPaint;
  if(!list.length) return;
  /* grouped by month, newest first, and drawn in small batches so a long list never hangs */
  const groups = [];
  list.forEach(it => {
    const k = profMonthLabel(it.at || 0);
    if(!groups.length || groups[groups.length - 1].k !== k) groups.push({k: k, items: []});
    groups[groups.length - 1].items.push(it);
  });
  const slots = groups.map(gr => {
    const sec = document.createElement('section'); sec.className = 'ptgroup';
    const lab = document.createElement('div'); lab.className = 'ptlabel'; lab.textContent = gr.k;
    const grid = document.createElement('div'); grid.className = 'profgrid' + (profTab === 'media' ? '' : ' rows');
    sec.appendChild(lab); sec.appendChild(grid); g.appendChild(sec);
    return {items: gr.items, grid: grid, i: 0};
  });
  const pump = () => {
    if(token !== profPaint) return;
    let n = 0;
    while(n < 24){
      const s = slots.find(x => x.i < x.items.length);
      if(!s) return;
      profTile(s.items[s.i++], s.grid);
      n++;
    }
    setTimeout(pump, 16);
  };
  pump();
}

/* saving is explicit: nothing reaches the gallery or Downloads until the user taps حفظ */
function mediaName(m){
  const t = String((m && m.mediaType) || '');
  const ext = /jpeg/.test(t) ? 'jpg' : /png/.test(t) ? 'png' : /webp/.test(t) ? 'webp'
            : /mp4/.test(t) ? 'mp4' : /webm/.test(t) ? 'webm' : /ogg/.test(t) ? 'ogg'
            : /mpeg/.test(t) ? 'mp3' : /pdf/.test(t) ? 'pdf' : 'bin';
  const kind = t.startsWith('image/') ? 'IMG' : t.startsWith('video/') ? 'VID' : t.startsWith('audio/') ? 'AUD' : 'DOC';
  const d = new Date((m && m.createdAt) || Date.now());
  const pad = n => (n < 10 ? '0' : '') + n;
  return kind + '_' + d.getFullYear() + pad(d.getMonth() + 1) + pad(d.getDate()) + '_' + pad(d.getHours()) + pad(d.getMinutes()) + pad(d.getSeconds()) + '.' + ext;
}
function saveMediaItem(m){
  if(!m || !m.mediaKey){ toast(L('لا يوجد ملف','No file')); return; }
  const b = nativeBridge();
  const mime = m.mediaType || 'application/octet-stream';
  /* with a key on, the file on the server is sealed: it is opened here and the plain bytes are saved */
  if(EK && b && b.saveMediaB64){
    (async () => {
      try {
        let buf = null;
        const rec = await mediaGet(m.mediaKey);          /* the copy on this phone first */
        if(rec && rec.blob) buf = await rec.blob.arrayBuffer();
        if(!buf){
          const r = await fetch(mediaUrl(m.mediaKey));
          if(!r.ok) throw new Error('HTTP ' + r.status);
          buf = await r.arrayBuffer();
        }
        const plain = await decBytes(buf);
        b.saveMediaB64(ekB64(plain), mediaName(m), mime);
      } catch(e){ toast(L('تعذّر الحفظ','Could not save')); }
    })();
    return;
  }
  if(b && b.saveMedia){
    try { phIntentStart(); b.saveMedia(mediaUrl(m.mediaKey), mediaName(m), mime); return; } catch(e){}
  }
  toast(L('الحفظ متاح من داخل التطبيق','Saving works inside the app'));
}

/* ---------- full-screen viewer: every picture and clip of the thread, one swipe apart ---------- */
let viewerList = [], viewerIdx = 0, viewerLoaded = new Set(), viewerTrack = null;

function viewerMedia(){
  return Object.values(state.msgs || {})
    .filter(m => !m.deletedAt && m.mediaKey && (m.kind === 'image' || m.kind === 'video'))
    .sort((a, b) => a.id - b.id);
}

/* one slide is filled the moment it is needed, or sits next to the one on screen:
   a thread with a hundred pictures does not fetch a hundred files to show one */
function viewerFill(i){
  const tr = viewerTrack;
  if(!tr || i < 0 || i >= viewerList.length) return;
  const slide = tr.children[i];
  if(!slide || viewerLoaded.has(i)) return;
  const it = viewerList[i];
  if(!it || !it.mediaKey) return;
  viewerLoaded.add(i);
  if(/^video\//.test(String(it.mediaType || ''))){
    /* a clip here is the same still and the same glyph as in the bubble, and the tap opens their
       player - the browser's own control bar does not appear on this screen either */
    const thumb = document.createElement('div'); thumb.className = 'vthumb vfull';
    const img = document.createElement('img'); img.alt = '';
    thumb.appendChild(img);
    const badge = document.createElement('button');
    badge.type = 'button'; badge.className = 'vbadge'; badge.setAttribute('aria-label', L('تشغيل','Play'));
    badge.innerHTML = '<svg viewBox="0 0 24 24" width="24" height="24" fill="currentColor" aria-hidden="true"><path d="M20.93 13.51c1.15-0.68 1.15-2.34 0-3.02L7.76 2.72C6.6 2.03 5.12 2.88 5.12 4.23v15.54c0 1.35 1.48 2.2 2.64 1.51l13.17-7.77Z"/></svg>';
    thumb.appendChild(badge);
    videoPoster(it).then(u => { if(u) img.src = u; });
    thumb.addEventListener('click', () => { try { vpOpenView(it); } catch(e){} });
    slide.appendChild(thumb);
  } else {
    const el = document.createElement('img');
    el.alt = '';
    mediaSrc(it.mediaKey).then(u => { el.src = u; });
    slide.appendChild(el);
  }
}

function viewerCounter(){
  const c = $('#viewerCount');
  if(!c) return;
  const it = viewerList[viewerIdx] || viewerList[0];
  const when = it && it.createdAt ? fmtViewerDate(it.createdAt) : '';
  if(viewerList.length < 2 && !when){ c.classList.add('hidden'); return; }
  c.classList.remove('hidden');
  c.innerHTML = '';
  if(viewerList.length > 1){
    const n = document.createElement('b');
    n.textContent = (viewerIdx + 1) + ' / ' + viewerList.length;
    c.appendChild(n);
  }
  if(when){
    const d = document.createElement('span');
    d.textContent = when;
    c.appendChild(d);
  }
}
/* the same shape Signal shows under the title: the day, then the hour */
function fmtViewerDate(ts){
  try {
    const d = new Date(ts), now = new Date();
    const t0 = new Date(now.getFullYear(), now.getMonth(), now.getDate());
    const d0 = new Date(d.getFullYear(), d.getMonth(), d.getDate());
    const diff = Math.round((t0 - d0) / 86400000);
    const time = d.toLocaleTimeString(LOCALE, {hour: '2-digit', minute: '2-digit', hour12: true});
    if(diff <= 0) return L('اليوم ', 'Today ') + time;
    if(diff === 1) return L('الأمس ', 'Yesterday ') + time;
    return d.toLocaleDateString(LOCALE, {day: 'numeric', month: 'short', year: 'numeric'}) + ' · ' + time;
  } catch(e){ return ''; }
}

function viewerGo(i){
  const tr = viewerTrack;
  if(!tr) return;
  i = Math.max(0, Math.min(viewerList.length - 1, i));
  viewerIdx = i;
  tr.scrollTo({left: i * tr.clientWidth, behavior: 'smooth'});
  viewerFill(i); viewerFill(i - 1); viewerFill(i + 1);
  viewerCounter();
}

function openViewer(m){
  const box = $('#viewerBody'); const v = $('#viewer');
  if(!box || !v) return;
  viewerMsg = m;
  const sv = $('#viewerSave'); if(sv) sv.classList.toggle('hidden', !!(m && m.avatarOnly));
  const audio = /^audio\//.test(String(m.mediaType || ''));
  viewerList = (m && m.mediaKey && !audio) ? viewerMedia() : [];
  viewerIdx = Math.max(0, viewerList.findIndex(x => m && x.id === m.id));
  if(!viewerList.length) viewerList = [m];
  viewerLoaded = new Set();
  box.innerHTML = '';
  const tr = document.createElement('div');
  tr.className = 'vtrack'; tr.id = 'vTrack';
  viewerList.forEach(() => {
    const s = document.createElement('div'); s.className = 'vslide';
    tr.appendChild(s);
  });
  box.appendChild(tr);
  viewerTrack = tr;
  v.classList.remove('hidden');
  v.style.transform = ''; v.style.opacity = '';
  if(audio){
    const el = document.createElement('audio');
    el.controls = true; el.autoplay = true;
    mediaSrc(m.mediaKey).then(u => { el.src = u; });
    tr.firstChild.appendChild(el);
    viewerLoaded.add(0);
  }
  /* the strip is laid out the moment it is in the page, so the jump to his picture and the
     first picture are done here, not after a frame that may never come */
  tr.scrollLeft = viewerIdx * tr.clientWidth;
  viewerFill(viewerIdx); viewerFill(viewerIdx - 1); viewerFill(viewerIdx + 1);
  viewerCounter();
  requestAnimationFrame(() => { tr.scrollLeft = viewerIdx * tr.clientWidth; });
  tr.addEventListener('scroll', () => {
    const w = Math.max(1, tr.clientWidth);
    const i = Math.round(tr.scrollLeft / w);
    if(i !== viewerIdx){ viewerIdx = i; viewerCounter(); }
    viewerFill(i); viewerFill(i - 1); viewerFill(i + 1);
  }, {passive: true});
}

function closeViewer(){
  const v = $('#viewer'); const box = $('#viewerBody');
  if(box) box.innerHTML = '';
  if(v){ v.classList.add('hidden'); v.style.transform = ''; v.style.opacity = ''; }
  viewerMsg = null; viewerTrack = null; viewerList = []; viewerLoaded = new Set();
}

/* ---------- the viewer's gestures: pinch to zoom, drag a zoomed picture, pull down to close ---------- */
(function bindViewerGestures(){
  const v = $('#viewer');
  if(!v) return;
  const pts = new Map();
  let mode = null;          /* 'pinch' | 'pan' | 'dismiss' | 'side' */
  let st = null;            /* the gesture's starting numbers */
  let lastTapAt = 0, lastTapX = 0, lastTapY = 0;

  const slideAt = el => (el && el.closest ? el.closest('.vslide') : null);
  const imgAt = sl => (sl ? sl.querySelector('img') : null);
  function zof(sl){ if(!sl._vz) sl._vz = {scale: 1, x: 0, y: 0}; return sl._vz; }
  function track(){ return $('#vTrack'); }
  function apply(sl){
    const img = imgAt(sl);
    if(!img) return;
    const z = zof(sl);
    img.style.transform = 'translate(' + z.x + 'px,' + z.y + 'px) scale(' + z.scale + ')';
    const zoomed = z.scale > 1.01;
    sl.classList.toggle('zoomed', zoomed);
    const tr = track();
    if(tr) tr.classList.toggle('locked', zoomed);
  }
  /* the picture may be dragged only as far as its own edges */
  function clamp(sl){
    const img = imgAt(sl), z = zof(sl);
    const w = img ? img.clientWidth : 0, h = img ? img.clientHeight : 0;
    const mx = Math.max(0, (w * z.scale - w) / 2), my = Math.max(0, (h * z.scale - h) / 2);
    z.x = Math.max(-mx, Math.min(mx, z.x));
    z.y = Math.max(-my, Math.min(my, z.y));
  }
  function reset(sl){ if(!sl) return; sl._vz = {scale: 1, x: 0, y: 0}; apply(sl); }
  function toggleZoom(sl, cx, cy){
    const z = zof(sl);
    if(z.scale > 1.01){ reset(sl); return; }
    const img = imgAt(sl);
    const r = img ? img.getBoundingClientRect() : {left: 0, top: 0, width: 0, height: 0};
    const ox = (cx - (r.left + r.width / 2)) || 0;
    const oy = (cy - (r.top + r.height / 2)) || 0;
    z.scale = 2.5;
    z.x = -ox * 1.5; z.y = -oy * 1.5;
    clamp(sl); apply(sl);
  }
  window.__phViewerZoom = function(scale){          /* the test hook, and the demo's */
    const sl = track() ? track().children[viewerIdx] : null;
    if(!sl) return;
    const z = zof(sl); z.scale = scale; z.x = 0; z.y = 0;
    if(scale <= 1.01) reset(sl); else apply(sl);
  };

  v.addEventListener('pointerdown', e => {
    if(e.target && e.target.closest && e.target.closest('button')) return;
    const sl = slideAt(e.target);
    pts.set(e.pointerId, {x: e.clientX, y: e.clientY});
    if(pts.size === 2 && sl){
      const a = [...pts.values()];
      mode = 'pinch';
      st = {d: Math.hypot(a[0].x - a[1].x, a[0].y - a[1].y) || 1, scale: zof(sl).scale, x: zof(sl).x, y: zof(sl).y, sl: sl};
      if(sl) sl.classList.add('dragging');
      return;
    }
    if(pts.size === 1){
      const now = Date.now();
      if(now - lastTapAt < 300 && sl && Math.abs(e.clientX - lastTapX) < 30 && Math.abs(e.clientY - lastTapY) < 30){
        toggleZoom(sl, e.clientX, e.clientY);
        lastTapAt = 0; mode = null; return;
      }
      lastTapAt = now; lastTapX = e.clientX; lastTapY = e.clientY;
      if(sl && zof(sl).scale > 1.01){
        mode = 'pan';
        st = {x0: e.clientX, y0: e.clientY, x: zof(sl).x, y: zof(sl).y, sl: sl};
        sl.classList.add('dragging');
      } else {
        mode = null;
        st = {y: e.clientY, x: e.clientX, dy: 0, side: false};
      }
    }
  }, {passive: true});

  v.addEventListener('pointermove', e => {
    if(!pts.has(e.pointerId)) return;
    pts.set(e.pointerId, {x: e.clientX, y: e.clientY});
    if(mode === 'pinch' && pts.size >= 2 && st){
      const a = [...pts.values()];
      const d = Math.hypot(a[0].x - a[1].x, a[0].y - a[1].y) || 1;
      const z = zof(st.sl);
      z.scale = Math.max(1, Math.min(4, st.scale * (d / st.d)));
      clamp(st.sl); apply(st.sl);
      return;
    }
    if(mode === 'pan' && st){
      const z = zof(st.sl);
      z.x = st.x + (e.clientX - st.x0);
      z.y = st.y + (e.clientY - st.y0);
      clamp(st.sl); apply(st.sl);
      return;
    }
    if(!st) return;
    const dy = e.clientY - st.y, dx = e.clientX - st.x;
    if(!st.side && Math.abs(dx) > Math.abs(dy)) st.side = true;
    if(st.side) return;
    if(dy <= 0){ st.dy = 0; v.style.transform = ''; v.style.opacity = ''; return; }
    st.dy = dy;
    v.style.transform = 'translateY(' + dy + 'px)';
    v.style.opacity = String(Math.max(.4, 1 - dy / 480));
    /* Signal fades the chrome out faster than the picture, so the drag ends on the picture alone */
    v.style.setProperty('--chrome', String(Math.max(0, 1 - dy / 200)));
  }, {passive: true});

  const drop = e => {
    if(e && e.pointerId != null) pts.delete(e.pointerId);
    if(mode === 'pinch'){
      if(pts.size < 2){
        const sl = st ? st.sl : null;
        if(sl){
          sl.classList.remove('dragging');
          if(zof(sl).scale < 1.15){ reset(sl); }
        }
        mode = pts.size === 1 ? 'pan' : null;
        if(mode === 'pan' && sl){ st = {x0: (e ? e.clientX : 0), y0: (e ? e.clientY : 0), x: zof(sl).x, y: zof(sl).y, sl: sl}; }
        else st = null;
      }
      return;
    }
    if(mode === 'pan'){
      if(st && st.sl) st.sl.classList.remove('dragging');
      if(pts.size === 0){ mode = null; st = null; }
      return;
    }
    const dy = st ? st.dy : 0;
    st = null; mode = null;
    v.style.transform = ''; v.style.opacity = ''; v.style.setProperty('--chrome', '1');
    if(dy > 130) closeViewer();
  };
  v.addEventListener('pointerup', drop);
  v.addEventListener('pointercancel', drop);
})();

/* the tabs follow the conversation: a message that lands while the profile is open shows up */
let profRefreshT = null;
function refreshProfileData(){
  const scr = $('#scrProfile');
  if(!scr || scr.classList.contains('hidden')) return;
  clearTimeout(profRefreshT);
  profRefreshT = setTimeout(async () => {
    try {
      const r = await api('/api/profile');
      buildProfData(r || {});
    } catch(e){}
  }, 700);
}
/* the row labels are the app's own words in whichever language the phone is in, the same way
   every other label on every other screen is */
function paintProfLabels(){
  const set = (sel, v) => { const el = $(sel); if(el) el.textContent = v; };
  set('#profMsgTxt', L('رسالة','Message'));
  set('#profMuteTxt', L(state.muted ? 'إلغاء الكتم' : 'كتم', state.muted ? 'Unmute' : 'Mute'));
  set('#profColorTxt', L('لون الدردشة والخلفية','Chat color & wallpaper'));
  set('#profUserTxt', L('اسم المستخدم','Username'));
  set('#profSafetyTxt', L('عرض رقم الأمان','View safety number'));
  set('#profMediaTxt', L('الوسائط المشتركة','Shared media'));
}

async function openProfile(){
  try {
    show('profile');
    const p = state.peer || {};
    const nm = p.displayName || p.username || '';
    const nmEl = $('#profName'); if(nmEl) nmEl.textContent = nm || '—';
    /* their screen puts the name in the top bar as well as under the avatar */
    const tEl = $('#profTitle'); if(tEl) tEl.textContent = nm || '—';
    paintProfLabels();
    paintPeerAvatar();
    const uEl = $('#profUser'); if(uEl) uEl.textContent = p.username ? '@' + p.username : '—';
    setProfSeen(state.peerPresence);
    refreshMute();
    paintDashRow();
    /* what the server already indexed last time is on the phone: the tabs are full before the call */
    if(!profLoad()) paintProfTab(); else paintProfTab();
    try { const pr = await api('/api/presence'); if(pr && pr.peer){ state.peerPresence = pr.peer; setProfSeen(pr.peer); } } catch(e){}
    const r = await api('/api/profile');
    buildProfData(r || {});
  } catch(e){}
}

/* ---------- the owner dashboard ---------- */
/* One page for everything that was agreed: the two accounts, what protects them, the terms
   themselves and how they come back. The look comes first, so nothing here is wired to a button
   yet; opening it reads what the app already knows and changes nothing. */
function paintDash(){
  const me = state.me || {}, pe = state.peer || {};
  const set = (sel, v) => { const el = $(sel); if(el && v) el.textContent = v; };
  const nm = me.displayName || me.username || '';
  set('#dashName', nm);
  set('#dashUser', me.username ? '@' + me.username : '');
  const av = $('#dashAv');
  if(av && !av.classList.contains('hasimg') && nm) av.textContent = nm.trim().charAt(0);
  let lock = L('مش مقفول','Off');
  if(state.hasPin) lock = (typeof BIO !== 'undefined' && BIO.enabled) ? L('رقم سري + بصمة','PIN + fingerprint') : L('رقم سري','PIN');
  set('#dashLockVal', lock);
  const pn = pe.displayName || pe.username || '';
  set('#dashPeerName', pn);
  set('#dashPeerUser', pe.username ? '@' + pe.username : '');
  set('#dashPeerState', L('متصل الآن','Online now'));
  const pav = $('#dashPeerAv');
  if(pav && pn) pav.textContent = pn.trim().charAt(0);
  /* the passkey row asks the app: the app holds the session and can reach the routes */
  pkRefresh();

  /* the day's usage, from GET /api/usage: {used, limit, percent, level, degraded, exact}. The count
     is the worker's own ledger, so it is shown as approximate (≈) and never as a measured number;
     when the route is missing or answers null the line stays "—". */
  (async () => {
    const txt = $('#dashUsageText'), bar = $('#dashUsageBar'), fill = $('#dashUsageFill');
    const dash = () => { if(txt) txt.textContent = '—'; if(bar) bar.hidden = true; };
    try {
      const u = await api('/api/usage');
      const used = Number(u && u.used), limit = Number(u && u.limit);
      if(!u || u.used === null || u.used === undefined || !isFinite(used) || !isFinite(limit) || limit <= 0) return dash();
      const pct = (u.percent !== null && u.percent !== undefined && isFinite(Number(u.percent)))
        ? Math.max(0, Math.min(100, Math.round(Number(u.percent))))
        : Math.max(0, Math.min(100, Math.round(used / limit * 100)));
      const nf = n => Number(n).toLocaleString(EN ? 'en-GB' : 'ar-EG');
      let line = L('≈ ' + nf(used) + ' من ' + nf(limit) + ' · ' + pct + '٪',
                   '≈ ' + nf(used) + ' of ' + nf(limit) + ' · ' + pct + '%');
      if(u.degraded) line += L(' · الرقم تقديري', ' · estimated');
      if(txt) txt.textContent = line;
      const hot = pct >= 90 || String(u.level || '') === 'critical';
      if(fill){ fill.style.width = pct + '%'; fill.classList.toggle('hi', hot); }
      if(bar) bar.hidden = false;
    } catch(e){ dash(); }
  })();
}
function openDash(){
  /* the dashboard reads the account and the other phone, so it asks the session who is looking
     instead of trusting the row that opened it: a non-owner gets a word, not the screen. */
  if(!(state.me && state.me.isOwner)){ toast(L('الداشبورد للمالك بس','The dashboard is for the owner')); return; }
  try { show('dash'); paintDash(); } catch(e){}
}
window.__phDash = openDash;      /* the test hook: a screenshot harness opens the screen with it */
window.__phProfile = openProfile;  /* the same hook for the peer profile */
/* the way in: one row on the settings page, and only the owner's page shows it. The dashboard
   itself changes nothing it does not have to - opening it reads and paints. */
$('#dashRow') && $('#dashRow').addEventListener('click', () => openDash());
function paintDashRow(){
  const row = $('#dashRow');
  if(row) row.classList.toggle('hidden', !(state.me && state.me.isOwner));
}


/* ---------- the dashboard's buttons ----------
 * Each row here does the thing it names, and each thing is the server's answer, not the screen's.
 * The password is never shown, never copied and never filled in for anyone: the row offers a change
 * and nothing else. The provision code and the 24 words are shown once, to the person holding the
 * phone, and are kept nowhere after that.
 */
function phDeviceId(){
  try {
    let v = localStorage.getItem('ph_dev');
    if(!v || !/^[a-z0-9]{8,64}$/.test(v)){
      const u = crypto.getRandomValues(new Uint8Array(16));
      v = Array.from(u).map(b => b.toString(16).padStart(2, '0')).join('');
      localStorage.setItem('ph_dev', v);
    }
    return v;
  } catch(e){ return ''; }
}
function dashRefresh(){ try { paintDash(); } catch(e){} }

/* one sheet for a code, one for the words, one that asks before something irreversible */
function dashCode(title, code, note){
  const t = $('#codeTitle'), v = $('#codeValue'), n = $('#codeNote');
  if(t) t.textContent = title;
  if(v) v.textContent = code;
  if(n) n.textContent = note || '';
  $('#codeCopy').onclick = async () => {
    const ok = await copyText(code);
    toast(ok ? L('تم النسخ','Copied') : L('تعذّر النسخ','Could not copy'));
  };
  $('#codeSheet').classList.remove('hidden');
}
let askYes = null;
function dashAsk(title, text, yesLabel, onYes){
  const t = $('#askTitle'), x = $('#askText'), y = $('#askYes');
  if(t) t.textContent = title;
  if(x) x.textContent = text;
  if(y) y.textContent = yesLabel || L('تأكيد','Confirm');
  askYes = onYes;
  $('#askSheet').classList.remove('hidden');
}
$('#askNo') && $('#askNo').addEventListener('click', () => { askYes = null; $('#askSheet').classList.add('hidden'); });
$('#askClose') && $('#askClose').addEventListener('click', () => { askYes = null; $('#askSheet').classList.add('hidden'); });
$('#askYes') && $('#askYes').addEventListener('click', async () => {
  const fn = askYes; askYes = null;
  $('#askSheet').classList.add('hidden');
  if(typeof fn === 'function'){ try { await fn(); } catch(e){ toast(e.message || L('تعذّر','Could not do it')); } }
});
$('#codeClose') && $('#codeClose').addEventListener('click', () => $('#codeSheet').classList.add('hidden'));
$('#codeOk') && $('#codeOk').addEventListener('click', () => $('#codeSheet').classList.add('hidden'));

/* the picture: the same picker and the same round crop the settings sheet uses */
$('#dashPhotoBtn') && $('#dashPhotoBtn').addEventListener('click', () => { try { pickAvatar(); } catch(e){} });

/* the name: display only, and the server is what changes it */
$('#dashNameRow') && $('#dashNameRow').addEventListener('click', () => {
  const me = state.me || {};
  openForm(L('الاسم','Name'), [{key: 'name', label: L('الاسم الظاهر','Display name'), value: me.displayName || ''}], async v => {
    const nm = String(v.name || '').trim();
    if(!nm) throw new Error(L('اكتب الاسم','Type a name'));
    const r = await api('/api/account/display', {method: 'POST', json: true, body: {displayName: nm}});
    state.me = Object.assign({}, state.me, {displayName: r.displayName});
    try { paintNames(); } catch(e){}
    paintMyAvatar(); dashRefresh();
    toast(L('تم تغيير الاسم','Name changed'));
  });
});

/* the username: changeable, and the conversation does not ride on it */
$('#dashUserRow') && $('#dashUserRow').addEventListener('click', () => {
  const me = state.me || {};
  openForm(L('اسم المستخدم','Username'), [
    {key: 'current', label: L('كلمة المرور الحالية','Current password'), type: 'password'},
    {key: 'username', label: L('اسم المستخدم الجديد','New username'), value: me.username || ''}
  ], async v => {
    const un = String(v.username || '').trim().toLowerCase();
    if(!un) throw new Error(L('اكتب اسم المستخدم','Type a username'));
    const r = await api('/api/account/username', {method: 'POST', json: true, body: {current: v.current || '', username: un}});
    state.me = Object.assign({}, state.me, {username: r.username});
    dashRefresh();
    toast(L('تم. المحادثة زي ما هي','Changed. The conversation is untouched'));
  });
});

/* the password: a change, never a look */
$('#dashPwRow') && $('#dashPwRow').addEventListener('click', () => {
  openForm(L('كلمة المرور','Password'), [
    {key: 'current', label: L('كلمة المرور الحالية','Current password'), type: 'password'},
    {key: 'next', label: L('كلمة المرور الجديدة','New password'), type: 'password', autocomplete: 'new-password'},
    {key: 'confirm', label: L('تأكيد الجديدة','Repeat it'), type: 'password', autocomplete: 'new-password'}
  ], async v => {
    const next = String(v.next || '');
    if(next.length < 8) throw new Error(L('كلمة المرور قصيرة (٨ أحرف على الأقل)','Too short (8 characters at least)'));
    if(next !== v.confirm) throw new Error(L('التأكيد لا يطابق','The two do not match'));
    await api('/api/password', {method: 'POST', json: true, body: {current: v.current || '', next: next}});
    toast(L('اتغيرت كلمة المرور','Password changed'));
  });
});

/* the lock: a PIN, and the fingerprint with it when the phone has one */
$('#dashLockRow') && $('#dashLockRow').addEventListener('click', () => { try { pinSetupForm(() => dashRefresh()); } catch(e){} });

/* the other side's username and password, both set from here */
$('#dashPeerUserRow') && $('#dashPeerUserRow').addEventListener('click', () => {
  const pe = state.peer || {};
  openForm(L('اسم مستخدم الطرف التاني','Their username'), [{key: 'username', label: L('اسم المستخدم','Username'), value: pe.username || ''}], async v => {
    const un = String(v.username || '').trim().toLowerCase();
    if(!un) throw new Error(L('اكتب اسم المستخدم','Type a username'));
    const r = await api('/api/manage/peer', {method: 'POST', json: true, body: {newUsername: un}});
    if(r && r.peer){ state.peer = Object.assign({}, state.peer, {username: r.peer.username, displayName: r.peer.displayName}); }
    mngPeer = r.peer;
    dashRefresh();
    toast(L('تم','Saved'));
  });
});
$('#dashPeerPwRow') && $('#dashPeerPwRow').addEventListener('click', () => {
  openForm(L('كلمة مرور الطرف التاني','Their password'), [
    {key: 'next', label: L('كلمة المرور الجديدة','New password'), type: 'password', autocomplete: 'new-password'},
    {key: 'confirm', label: L('تأكيد الجديدة','Repeat it'), type: 'password', autocomplete: 'new-password'}
  ], async v => {
    const next = String(v.next || '');
    if(next.length < 8) throw new Error(L('كلمة المرور قصيرة (٨ أحرف على الأقل)','Too short (8 characters at least)'));
    if(next !== v.confirm) throw new Error(L('التأكيد لا يطابق','The two do not match'));
    const r = await api('/api/manage/peer', {method: 'POST', json: true, body: {newPassword: next}});
    if(r && r.peer) mngPeer = r.peer;
    toast(L('اتغيرت. هيدخل من جديد بالجديدة','Changed. They sign in again with the new one'));
  });
});

/* re-provision: eight characters, an hour, once */
$('#dashReprovRow') && $('#dashReprovRow').addEventListener('click', async () => {
  try {
    const r = await api('/api/manage/peer/provision', {method: 'POST', json: true, body: {}});
    const until = new Date(Number(r.expiresAt) || (Date.now() + 3600000));
    const hh = String(until.getHours()).padStart(2, '0'), mm = String(until.getMinutes()).padStart(2, '0');
    dashCode(L('إعادة تجهيز جهازه','Re-provision his device'), r.code,
      L('صالح لحد ' + hh + ':' + mm + ' · مرة واحدة · اقروه بصوت',
        'Valid until ' + hh + ':' + mm + ' · once · read it aloud'));
  } catch(e){ toast(e.message || L('تعذّر','Could not do it')); }
});

/* revoke: the server stops the other phone, it is not a hidden button */
$('#dashRevokeRow') && $('#dashRevokeRow').addEventListener('click', () => {
  dashAsk(L('إزالة الجهاز','Remove the device'),
    L('الجهاز التاني هيقف عن القراءة على السيرفر حالًا، ومش هيرجع غير بكود منك. الرسايل اللي عنده بتفضل عنده.',
      'The other phone stops reading on the server at once, and only a code from you brings it back. What it already holds stays on it.'),
    L('أزيل الجهاز','Remove it'), async () => {
      await api('/api/manage/peer/revoke', {method: 'POST', json: true, body: {}});
      dashRefresh();
      toast(L('اتشال. اعمله كود من «ربط جهازه من جديد» لما يرجع','Removed. Give it a code when it comes back'));
    });
});

/* the passkey is the phone's own: Android's Credential Manager holds it and signs with it, and the
   routes it talks to live on the bridge. The page asks the native side and paints the answer,
   because the routes and this page are not the same origin and the session belongs to the app. */
let __pkBusy = false;

function pkBridge(){
  const b = window.PhoneHealthBridge;
  return b && typeof b.passkeyRegister === 'function' ? b : null;
}

function pkText(failure){
  switch(failure){
    case 'CANCELED': return '';
    case 'UNSUPPORTED': return L('مش مدعوم على الجهاز ده','Not supported on this device');
    case 'NO_CREDENTIAL': return L('مفيش مفتاح مرور للحساب ده على الجهاز. اعمل واحد الأول.','No passkey for this account on this device. Set one up first.');
    case 'EXPIRED': return L('خد وقت أكتر من اللازم. ابدأ من جديد.','This took too long. Start again.');
    case 'ALREADY_REGISTERED': return L('فيه مفتاح مرور متسجل بالفعل على الحساب ده.','A passkey is already set up for this account.');
    case 'COUNTER_REGRESSION': return L('مفتاح المرور ده شكله منسوخ. ادخل بطريقة تانية وبعدين سجّله من جديد.','This passkey looks copied. Sign in another way, then set it up again.');
    case 'UNKNOWN_CREDENTIAL': return L('مفتاح المرور ده مش متسجل هنا. سجّله من جديد.','This passkey is not set up here. Set it up again.');
    case 'ORIGIN_NOT_ALLOWED': return L('الجهاز ده مش قادر يسجّل مفتاح مرور على السيرفر ده لسه.','This device cannot set up a passkey for this server yet.');
    case 'NETWORK': return L('تعذّر الاتصال','Could not connect');
    case 'NO_SESSION': return L('انتهت الجلسة','Session expired');
    case 'BAD_REQUEST': case 'MALFORMED': case 'CEREMONY_FAILED': return L('حصلت مشكلة. جرّب تاني.','Something went wrong. Try again.');
    default: return L('مفتاح المرور ده ماشتغلش. جرّب تاني.','That passkey did not work. Try again.');
  }
}

function pkSet(text){ const el = $('#dashPkVal'); if (el) el.textContent = text; }

/* the row's own state, asked of the app: it holds the session and it is the side that can reach the
   routes. A device that cannot run a ceremony says so instead of the row disappearing. */
function pkRefresh(){
  const b = pkBridge();
  if (!b || typeof b.passkeyStatus !== 'function'){ pkSet(L('مش مدعوم','Not supported')); return; }
  try { b.passkeyStatus(state.token || ''); } catch(e){ pkSet(L('—','—')); }
}

window.__phPasskeyState = function(r){
  try {
    const o = typeof r === 'string' ? JSON.parse(r) : r;
    if (!o || o.supported === false){ pkSet(L('مش مدعوم','Not supported')); return; }
    pkSet(o.registered ? L('متسجل','Set up') : L('مش متسجل','Not set up'));
  } catch(e){}
};

window.__phPasskey = function(r){
  try {
    const o = typeof r === 'string' ? JSON.parse(r) : r;
    __pkBusy = false;
    if (o && o.ok){
      toast(o.action === 'register'
        ? L('تمت إضافة مفتاح المرور','Passkey added')
        : L('تم الدخول بمفتاح المرور','Signed in with a passkey'));
      dashRefresh();
      pkRefresh();
      return;
    }
    const t = pkText(o && o.failure);
    if (t) toast(t);
    pkRefresh();
  } catch(e){ __pkBusy = false; }
};

$('#dashPkRow') && $('#dashPkRow').addEventListener('click', () => {
  if (__pkBusy) return;
  const b = pkBridge();
  if (!b){ toast(L('مش مدعوم على الجهاز ده','Not supported on this device')); return; }
  try {
    if (typeof b.passkeySupported === 'function' && !b.passkeySupported()){
      toast(L('مش مدعوم على الجهاز ده','Not supported on this device'));
      return;
    }
    __pkBusy = true;
    pkSet(L('…','…'));
    b.passkeyRegister(state.token || '');
  } catch(e){
    __pkBusy = false;
    pkSet(L('—','—'));
    toast(L('حصلت مشكلة. جرّب تاني.','Something went wrong. Try again.'));
  }
});

/* the paper code is the app's own: one code for the two phones, sealed to the other side's key and
   kept as a box the server cannot open. The row opens that sheet rather than inventing a second
   code beside it. */
$('#dashOwnCodeRow') && $('#dashOwnCodeRow').addEventListener('click', () => { try { recOpen(); } catch(e){} });

$('#dashBack') && $('#dashBack').addEventListener('click', () => show('settings'));
/* the door to the dashboard is on the owner's own profile: the other side has no rows there to
   press - every one of them writes to an account */
$('#dashOpen') && $('#dashOpen').addEventListener('click', () => {
  try { $('#sheet').classList.add('hidden'); } catch(e){}
  try { openDash(); } catch(e){}
});
function dashEntryPaint(){
  const b = $('#dashOpen'); if(!b) return;
  let owner = false;
  try { owner = !!(state.me && state.me.isOwner); } catch(e){}
  b.classList.toggle('hidden', !owner);
}

/* ---------- native bridge (APK wrapper) ---------- */
function nativeBridge(){
  try { if(window.PhoneHealthBridge && typeof window.PhoneHealthBridge.startWatch === 'function') return window.PhoneHealthBridge; } catch(e){}
  return null;
}

/* Four keys a native screen reads: the session token, the two switches, and when the phone was
   last scanned (the native scan screen writes that one, and this page shows it). The page still owns
   them, and they stay in localStorage; a native screen cannot read another context's localStorage,
   so every write goes across the bridge here, in one place, and the app keeps the copy
   (WebSession.java). One hook instead of a call at each of the eight places that write them. */
/* the page's keys a native screen reads: every write of one is pushed across the bridge into the
   app's own copy (WebSession), which is what the native screens read. 'ph_last_scan' is here so the
   native health screen and this page read one value for one scan, not two. */
/* 'ph_mute' is here too: the mute is one value, and the notifications read the app's copy of
   it, so a mute set on the page has to reach that copy the moment it is set. */
const NATIVE_KEYS = ['ph_t', 'ph_notif', 'ph_auto', 'ph_last_scan', 'ph_mute', 'ph_wall'];
function nativePrefPush(k, v){
  try { const b = nativeBridge(); if(b && typeof b.pref === 'function') b.pref(k, v == null ? '' : String(v)); } catch(e){}
}
(function(){
  try {
    const set = localStorage.setItem.bind(localStorage), rem = localStorage.removeItem.bind(localStorage);
    localStorage.setItem = (k, v) => { set(k, v); if(NATIVE_KEYS.indexOf(k) >= 0) nativePrefPush(k, v); };
    localStorage.removeItem = (k) => { rem(k); if(NATIVE_KEYS.indexOf(k) >= 0) nativePrefPush(k, ''); };
    /* and the values already on the phone, so a screen opened before the next write has them.
       The last scan is the one key a native screen writes too, so it is not copied over blindly:
       the newer of the two wins, or a reload of this page would put an older scan back. */
    NATIVE_KEYS.forEach(k => {
      const v = localStorage.getItem(k);
      if(v == null) return;
      /* the wallpaper is written by a native screen too, so the app's copy is the newer one: this
         page takes it instead of putting an older value back on every load */
      if(k === 'ph_wall'){
        let theirs = '';
        try { const b = nativeBridge(); if(b && typeof b.getPref === 'function') theirs = String(b.getPref(k) || ''); } catch(e){}
        if(theirs){ set(k, theirs); return; }
      }
      if(k === 'ph_last_scan'){
        const mine = parseInt(v, 10) || 0;
        let theirs = 0;
        try { const b = nativeBridge(); if(b && typeof b.getPref === 'function') theirs = parseInt(String(b.getPref(k) || '0'), 10) || 0; } catch(e){}
        if(theirs > mine){ set(k, String(theirs)); return; }
      }
      nativePrefPush(k, v);
    });
  } catch(e){}
})();
function syncWatch(){
  const b = nativeBridge(); if(!b) return;
  try {
    if(state.token && localStorage.getItem('ph_notif') !== '0') b.startWatch(state.token, location.origin);
    else if(b.stopWatch) b.stopWatch();
  } catch(e){}
}
/* ---------- delivery health: never fail silently ---------- */
function natHealth(){
  try { const b = nativeBridge(); if(b && typeof b.health === 'function') return JSON.parse(b.health()); } catch(e){}
  return null;
}
function natOpen(what){
  try { const b = nativeBridge(); if(b && typeof b.openSettings === 'function') { phIntentStart(); b.openSettings(what); return true; } } catch(e){}
  return false;
}
function healthIssue(h){
  if(!h) return null;
  if(!h.notif) return {kind:'notif',
    msg:L('الإشعارات مقفولة — الرسايل مش هتوصلك غير لما تفتح التطبيق','Notifications are off — messages will not arrive until you open the app'),
    act:L('افتح إعدادات الإشعارات','Open notification settings'),
    sub:L('الإشعارات مقفولة','Notifications are off')};
  if(!h.battery) return {kind:'battery',
    msg:L('قد تتأخر الإشعارات في الوصول بسبب بعض التحسينات في استخدام البطارية.','Notifications may be delayed due to battery optimizations'),
    act:L('افتح إعدادات البطارية','Open battery settings'),
    sub:L('محتاج استثناء البطارية','Needs a battery exemption')};
  if(!h.service) return {kind:'service',
    msg:(Number(h.alarm) >= 0 && Number(h.alarm) <= 20)
      ? L('خدمة الخلفية واقفة — الرسايل بتوصل بس كل ٩ دقايق تقريبًا. شغّلها عشان توصل في ثانية','The background service is stopped — messages arrive only every ~9 minutes. Start it for instant delivery')
      : L('خدمة الخلفية واقفة — الرسايل هتتأخر لحد ما تشغّلها','The background service is stopped — messages will be late until you start it'),
    act:L('شغّلها','Start it'),
    sub:L('الخدمة واقفة','Service stopped')};
  return null;
}
function paintHealth(){
  /* the last-scan line is painted here too: coming back from the native scan screen lands on this
     function, and the number it left has to be on the page by then */
  try { renderLastScan(); } catch(e){}
  const h = natHealth();
  const bar = $('#healthBar');
  if(bar){
    const iss = healthIssue(h);
    if(!iss){ bar.classList.add('hidden'); }
    else {
      bar.classList.remove('hidden');
      bar.querySelector('.hmsg').textContent = iss.msg;
      const btn = bar.querySelector('.hbtn');
      btn.textContent = iss.act;
      btn.onclick = () => {
        if(iss.kind === 'service'){ try { nativeBridge().startWatch(state.token, location.origin); } catch(e){} }
        else natOpen(iss.kind);
        setTimeout(paintHealth, 2000);
      };
    }
  }
  const row = $('#setSvcFixRow');
  if(row){
    const iss = healthIssue(h);
    $('#setSvcVal').textContent = !h ? '—' : (iss ? L('محتاجة ضبط','Needs setup') : L('شغالة','Running'));
    try { dashEntryPaint(); } catch(e){}
    if(iss){
      row.classList.remove('hidden');
      $('#setSvcFixWhy').textContent = iss.msg;
      const b = $('#setSvcFix');
      b.textContent = iss.act;
      b.onclick = () => {
        if(iss.kind === 'service'){ try { nativeBridge().startWatch(state.token, location.origin); } catch(e){} }
        else natOpen(iss.kind);
        setTimeout(paintHealth, 2000);
      };
    } else row.classList.add('hidden');
  }
}
function setChatNative(open){
  const b = nativeBridge(); if(!b) return;
  try { if(b.setChatOpen) b.setChatOpen(!!open); } catch(e){}
  try { if(open && b.cancelMsgNotif) b.cancelMsgNotif(); } catch(e){}
}
window.__phHome = function(){
  try {
    /* the chat is open right in front of him: a stray native callback must not pull him out of it */
    if(state.screen === 'chat' && !document.hidden) return;
    setChatNative(false); show('home');
  } catch(e){}
};
setInterval(() => { try { if(document.hidden) return; if(!document.querySelector('#scrChat').classList.contains('hidden') || !document.querySelector('#scrSettings').classList.contains('hidden')) paintHealth(); } catch(e){} }, 5000);
/* ---------- the cover over the native camera ----------
   the camera screen is a trip, not a place: it is not in the chat and the page is not what he is
   looking at. when he leaves from it, the health page goes up over it (MainActivity asks the page
   for this on the resume that follows a leave while a camera is open), and passing the page hands
   the camera back instead of restoring the chat. the flag is kept in sessionStorage so a page that
   reloads under the cover (a new build landing) still hands the camera back. */
const PH_CAM_COVER = 'ph_cam_cover';
function phCamCoverOn(){ try { sessionStorage.setItem(PH_CAM_COVER, '1'); } catch(e){} }
function phCamCoverOff(){ try { sessionStorage.removeItem(PH_CAM_COVER); } catch(e){} }
function phCamCoverUp(){ try { return sessionStorage.getItem(PH_CAM_COVER) === '1'; } catch(e){ return false; } }
window.__phCameraCover = function(){
  phCamCoverOn();
  try { setChatNative(false); show('home'); } catch(e){}
};
window.__phCameraClear = function(){ phCamCoverOff(); };
document.addEventListener('visibilitychange', () => { if(!document.hidden) setTimeout(paintHealth, 800); });

/* background reset that tolerates system overlays (autofill sheet, keyboard, permission dialog):
   on pause we hide the hidden screen immediately (so Recents never shows it), but if the activity
   never actually stops within the grace window we restore the screen the user was on. */
let phGraceScreen = null, phGraceTimer = null, phGraceAt = 0, phGraceSheet = false;
let phCover = null;   /* what was on screen when the cover went up */
let phRestoring = false;   /* true only while a screen is being put back after the cover */
let phAfterPin = null;   /* the same record, held until the PIN is accepted */
/* the cover's record has to outlive the page: his phone can throw the web layer away while he is
   away, and a record that only lived in memory went with it - the unlock then had nothing to hand
   back and opened the thread instead of the screen he left. it is written here, on the phone. */
const PH_COVER_KEY = 'ph_cover';
function phCoverStore(c){
  try { localStorage.setItem(PH_COVER_KEY, JSON.stringify(Object.assign({at: Date.now()}, c))); } catch(e){}
}
function phCoverLoad(){
  try {
    const o = JSON.parse(localStorage.getItem(PH_COVER_KEY) || 'null');
    if(!o || !o.screen) return null;
    /* a leave is not always minutes long: closing the app from the recents list kills the process
       and he may open it again the next morning. the place he left is still the place he wants,
       so the record lives for a week instead of half an hour. */
    if(Date.now() - (o.at || 0) > 7 * 24 * 3600 * 1000) return null;
    return o;
  } catch(e){ return null; }
}
function phCoverClear(){ try { localStorage.removeItem(PH_COVER_KEY); } catch(e){} }
/* the pause hook is a call into the page, and a process being torn down - a back press, a swipe
   out of recents, a phone going to sleep - can take the page before that call lands. so the place
   is also written while he is in it: as he scrolls, as the screen changes, as he types. whatever
   ends the app, the phone already holds the last place he was actually at. */
let phCoverTouchT = null;
function phCoverTouch(){
  try {
    if(document.hidden) return;
    const sc = state.screen;
    /* the cover screens are not places he is in: writing the health page here would erase the
       chat he left a second earlier */
    if(!sc || sc === 'home' || sc === 'pin' || sc === 'auth') return;
    clearTimeout(phCoverTouchT);
    phCoverTouchT = setTimeout(() => {
      try {
        const l = $('#msgList');
        const mvNow = (phOverlayOpen('mvView') && mvMsg && mvMsg.id) ? {id: mvMsg.id, index: mvIndex} : null;
        phCoverStore({screen: state.screen, sheet: !!document.querySelector('.sheet:not(.hidden)'),
                      scroll: (l && l.scrollTop) || 0, y: window.scrollY || 0, mv: mvNow});
      } catch(e){}
    }, 250);
  } catch(e){}
}
/* ---------- the draft, kept on the phone ----------
   the cover's record holds the screen and the scroll, but not what he had typed. a process kill is
   the one leave that takes the page with it, so the words in the composer are written on the phone
   as he types and put back when the chat comes up again. the reply he had armed is kept with them,
   because a draft that loses its quote is not the draft he left. */
const PH_LEFT_KEY = 'ph_left_by';   /* how the app was last left, when the page itself knew */
const PH_DRAFT_KEY = 'ph_draft';
let phDraftTimer = null;
function phDraftSave(){
  try {
    const el = $('#textInput');
    const text = el ? String(el.value || '') : '';
    const rid = replyTo && replyTo.id ? replyTo.id : null;
    if(!text && !rid){ localStorage.removeItem(PH_DRAFT_KEY); return; }
    localStorage.setItem(PH_DRAFT_KEY, JSON.stringify({text: text, replyId: rid, at: Date.now()}));
  } catch(e){}
}
function phDraftSaveSoon(){
  clearTimeout(phDraftTimer);
  phDraftTimer = setTimeout(phDraftSave, 120);
}
function phDraftLoad(){
  try {
    const o = JSON.parse(localStorage.getItem(PH_DRAFT_KEY) || 'null');
    if(!o) return null;
    if(Date.now() - (o.at || 0) > 7 * 24 * 3600 * 1000) return null;   /* a week is not a draft any more */
    return o;
  } catch(e){ return null; }
}
function phDraftRestore(){
  const o = phDraftLoad();
  if(!o) return;
  const el = $('#textInput');
  if(el && o.text){
    el.value = o.text;
    try { el.dispatchEvent(new Event('input', {bubbles: true})); } catch(e){}
    try { if(window.syncComposer) window.syncComposer(); else { syncInputDir(); window.autoGrow(el); } } catch(e){}
  }
  if(o.replyId && state.msgs && state.msgs[o.replyId]){
    try { replyTo = state.msgs[o.replyId]; if(window.setReplyBar) setReplyBar(); } catch(e){}
  }
}

/* TEMPORARY DIAG (comes out with the rest of the instrumentation): what the cover recorded, what
   the unlock asked for and what came back, kept on the phone and sent up so the record survives a
   page that is thrown away between the leave and the return */
const phBootAt = Date.now();
function phDiagRing(){ try { return JSON.parse(localStorage.getItem('ph_diag') || '[]'); } catch(e){ return []; } }
function phDiag(kind, data){
  const rec = Object.assign({kind: kind, t: Date.now() - phBootAt, boot: phBootAt,
                             build: (typeof PH_BUILD !== 'undefined' ? PH_BUILD : '')}, data || {});
  try { const a = phDiagRing(); a.push(rec); while(a.length > 80) a.shift(); localStorage.setItem('ph_diag', JSON.stringify(a)); } catch(e){}
  try {
    if(state && state.token) fetch('/api/diag/client', {method:'POST', headers:{'Authorization':'Bearer '+state.token,'content-type':'application/json'},
      body: JSON.stringify({rid: 'cover', size: 0, outcome: kind, client: rec})});
  } catch(e){}
}
function phClearGrace(){ clearTimeout(phGraceTimer); phGraceTimer = null; phGraceScreen = null; phGraceAt = 0; phGraceSheet = false; }
/* anything left open over the chat is shut before the app leaves the screen, so a sheet he was in
   can never be what he finds when he comes back */
/* the app hands itself to another activity for the camera, the gallery, the contact list or a save
   dialog, and the system pauses us on the way out. that pause is our own doing, not him leaving the
   app, so it must not close what he was doing: the capture has to come back into the editor. every
   bridge call that starts one of those activities marks the trip, and the result clears it. */
let phIntentAwayAt = 0;
function phIntentStart(){ phIntentAwayAt = Date.now(); }
/* OURS: the native Edit screen is one of those trips, and it is started from the Android side, so
   the page has to be told the same way the camera's launch tells it. Without this the pause on the
   way out looked like a real leave and the health page covered the chat he was in. */
window.__phIntentStart = function(){ try { phIntentStart(); } catch(e){} };
function phIntentActive(){ return !!phIntentAwayAt && (Date.now() - phIntentAwayAt) < 180000; }
function phIntentDone(){ phIntentAwayAt = 0; }
/* a result that comes back from the camera, the picker or the editor lands BEFORE the activity
   resumes, so clearing the intent there made the resume that follows look like a real leave and
   the app dropped him on the health page with the photo still waiting. the mark outlives the
   resume by a few seconds and the resume honours it. */
let phReturnAt = 0;
function phIntentDoneSoon(){ phReturnAt = Date.now(); setTimeout(phIntentDone, 2000); }
function phReturning(){ return !!phReturnAt && (Date.now() - phReturnAt) < 8000; }
function phCloseSheets(){
  try { document.querySelectorAll('.sheet').forEach(el => el.classList.add('hidden')); } catch(e){}
  try { document.querySelectorAll('.menu, .popmenu').forEach(el => el.classList.add('hidden')); } catch(e){}
}
/* ---------- the native door lock ----------
   PinActivity asks for the PIN when the app opens or comes back to the front (MainActivity calls
   PinActivity.gate), and it tells the page when it has opened: window.__phPinPassed. The page then
   does not ask for the same PIN again in the same open - one open, one screen. The flag lives in
   memory only and is dropped when the app leaves the front, so the next open is locked either way,
   and a build with the native screen off never sets it and keeps this page's own lock. */
let phDoorAt = 0;
window.__phPinPassed = function(){
  phDoorAt = Date.now();
  /* The native screen accepted the PIN, and it is the app's door: the page was left on the health
     cover underneath, so finishing the native screen alone put him back on the cover he unlocked
     past. Passing the door now opens the hidden entry - the same path the five taps take - and the
     page's own lock screen, if it was the one asking, finishes here instead of asking twice. */
  try {
    if(state.screen === 'pin'){ afterUnlock(); return; }
    openHidden();
  } catch(e){}
};
function phDoorPassed(){ return !!phDoorAt; }
function phDoorClear(){ phDoorAt = 0; }
window.__phPause = function(){
  try {
    /* on the way out of the front the door is armed again: the next open asks, whichever screen
       asked last time */
    phDoorClear();
    /* our own trip to the camera or the picker: the system pauses us on the way out, and that is
       not him leaving the app. nothing closes, nothing moves. */
    if(phIntentActive()){ phDiag('cover-skip', {why: 'intent'}); return; }
    const s = state.screen;
    const hadSheet = !!document.querySelector('.sheet:not(.hidden)');
    /* the health page is a cover, not a reset: what he was doing stays exactly as it is underneath
       it - the draft in the composer, the picture open in the editor, the sheet, the scroll of the
       thread, the search he ran. only the screen on top changes, and the way back puts it back.
       nothing is closed here any more, which is what used to wipe the edit and the draft. */
    const mvNow = (phOverlayOpen('mvView') && mvMsg && mvMsg.id) ? {id: mvMsg.id, index: mvIndex} : null;
    phCover = {screen: s, sheet: hadSheet, scroll: (($('#msgList') || {}).scrollTop) || 0, y: (window.scrollY || 0), mv: mvNow};
    phCoverStore(phCover);
    try { phDraftSave(); } catch(e){}   /* the composer is written on the phone on the way out too */
    phDiag('cover', {screen: s, y: phCover.y, listTop: phCover.scroll, sheet: hadSheet, hasPin: !!state.hasPin});
    setChatNative(false);
    show('home');
    /* the cover goes over everything, not only the chat: a photo, a clip, the editor or a sheet
       left on top of the health page is exactly the exposure the cover exists to prevent. each of
       them is remembered before it is closed and put back once the health page has been passed. */
    try { phCloseAllOverlays(); } catch(e){}
    if(s === 'chat' || s === 'pin' || s === 'auth'){
      /* only an overlay that never actually took the app away may come back where it was: the
         keyboard or an autofill sheet pauses the activity for a moment and closing the chat on
         that would be its own bug. A real trip out of the app is longer than this, and it always
         lands on the health screen with the chat locked behind the PIN again. */
      phGraceScreen = s; phGraceAt = Date.now(); phGraceSheet = hadSheet;
    } else {
      phClearGrace();
    }
  } catch(e){}
};
window.__phStopped = function(){ phClearGrace(); };
document.addEventListener('visibilitychange', () => {
  /* the same rule when the page itself sees the app go away (a browser, or a shell that never
     calls pause): nothing of ours stays on top of the chat */
  if(document.hidden){ try { phCloseAllOverlays(); } catch(e){} }
});
/* a deploy has to reach this phone on the next open, not the next launch. the page and the script
   are asked for over the network now, but a WebView that is resumed rather than reopened asks for
   nothing: it keeps the document it was left on, so his phone kept running yesterday's script while
   the server already had the new one and every reading was of the old code. on every return the
   served build is read once and, if it is not the one running, the caches go and the page reloads.
   never under him: with the editor, the camera or the attach sheet open, or while a clip records,
   the reload waits for the next return. */
let phBuildChecked = 0;
let phLastResumeAt = 0;   /* the last return to the front, so a build check never reloads on it */
function phBusyNow(){
  try{
    if(typeof ed !== 'undefined' && ed && ed.open) return true;
    const att = document.querySelector('#attachPanel');
    if(att && !att.classList.contains('hidden')) return true;
    if(typeof recording !== 'undefined' && recording) return true;
    if(typeof busy !== 'undefined' && busy) return true;
  }catch(e){}
  return false;
}
async function phCheckBuild(force){
  const now = Date.now();
  if(!force && now - phBuildChecked < 60000) return;
  phBuildChecked = now;
  try{
    const r = await fetch('/api/ping', {cache: 'no-store'});
    if(!r.ok) return;
    const j = await r.json();
    const b = String((j && j.b) || '');
    /* an empty or malformed answer is not a build: a server that has not been deployed with this
       page answered nothing useful, and reloading on it is how the page reloaded itself every
       minute and threw the screen back to the cover */
    if(!/^[0-9]{6,}$/.test(b)) return;
    if(typeof PH_BUILD === 'undefined' || b === String(PH_BUILD)) return;
    if(phBusyNow()) return;
    /* never under him: not on the return from a native screen, and not right after a resume */
    if(phReturning()) return;
    if(Date.now() - phLastResumeAt < 2500) return;
    try { if(window.caches && caches.keys){ const ks = await caches.keys(); await Promise.all(ks.map(k => caches.delete(k))); } } catch(e){}
    /* the build id is the barrier: ask for that build by name, so a cache cannot answer with the
       copy it already has and put the same old page back */
    try {
      const u = new URL(location.href);
      u.searchParams.set('v', b);
      location.replace(u.toString());
    } catch(e) { location.reload(); }
  }catch(e){}
}
document.addEventListener('visibilitychange', () => { if(!document.hidden){ try { phCheckBuild(false); } catch(e){} } });

window.__phResume = function(){
  phLastResumeAt = Date.now();
  /* coming back from the camera or the picker: the result is on its way into the editor */
  if(phIntentActive()) return;
  /* the plus is waiting on a pick: the set and the picture being edited are not torn down, whatever
     the intent mark did while the gallery was in front */
  if(edAddPending) return;
  /* a new build on the server is picked up here, on the way back in */
  try { phCheckBuild(false); } catch(e){}
  /* a result has just landed (shutter, picker, editor): this resume is the way back into the
     chat, not a leave, so nothing is closed and nothing is reset */
  if(phReturning()){ phReturnAt = 0; return; }
  /* A pause that was the keyboard or a password manager, not the user leaving the app. The grace
     record is written on the way out for exactly this case, and nothing read it until now: an
     autofill sheet over the sign-in screen paused us, the resume ran the cover rule below, and he
     was thrown back to the health page mid-entry. Inside the grace the screen he was typing on
     comes back as it was, with what he had typed still in the fields. */
  if(phGraceScreen && (Date.now() - phGraceAt) < 8000 && (phGraceScreen === 'auth' || phGraceScreen === 'pin')){
    const back = phGraceScreen, sheet = phGraceSheet;
    phClearGrace();
    phCover = null;
    phDiag('resume-grace', {screen: back, sheet: sheet});
    try {
      setChatNative(false);
      show(back);
      if(sheet){ const sh = $('#sheet'); if(sh) sh.classList.remove('hidden'); }
    } catch(e){}
    return;
  }
  /* a chat PIN: the cover stays and the lock sits on the way in, never on the state behind it.
     what he was doing is remembered and handed back the moment the PIN is accepted. */
  if(state.hasPin || phPinOnPhone()){
    phAfterPin = phCover || phAfterPin || phCoverLoad(); phCover = null;
    phDiag('resume-gate', {screen: phAfterPin && phAfterPin.screen, y: phAfterPin && phAfterPin.y});
    phClearGrace();
    try { setChatNative(false); show('home'); } catch(e){}
    return;
  }
  /* the cover is not bypassed on the way back. a return always lands on the health page, with or
     without a PIN, and the place he left is handed back only after the health page is passed (the
     five taps, or the PIN). handing it back here opened the app straight onto the photo or the
     chat, which is the exposure the cover exists to prevent. */
  phAfterPin = phCover || phAfterPin || phCoverLoad();
  phCover = null;
  phDiag('resume-gate', {screen: phAfterPin && phAfterPin.screen, y: phAfterPin && phAfterPin.y});
  phClearGrace();
  try { phCloseAllOverlays(); } catch(e){}
  /* A return puts him back on the screen he was on, not on the cover: forcing the health page here
     sent every visit to a native screen back to the web page, which read as the two layers fighting.
     The cover stays the last resort - no record, or a record that was the cover itself. */
  const back = phAfterPin && phAfterPin.screen;
  if(back && back !== 'home' && back !== 'pin' && back !== 'auth'){
    try {
      setChatNative(back === 'chat');
      phRestoring = true;
      show(back);
      phRestoring = false;
      if(phAfterPin.sheet){ const sh = $('#sheet'); if(sh) sh.classList.remove('hidden'); }
      phRestoreScroll(phAfterPin.scroll, phAfterPin.y);
      return;
    } catch(e) { phRestoring = false; }
  }
  /* the app screen he was on, not the page: the two layers were fighting over every return */
  try {
    const b = nativeBridge();
    if(b && typeof b.reopenLastNative === 'function' && typeof b.lastNative === 'function' && b.lastNative()){
      b.reopenLastNative();
      return;
    }
  } catch(e){}
  try { setChatNative(false); show('home'); } catch(e){}
};

/* ---------- look: HyperOS / Funtouch skins + light/dark ---------- */
const SKINS = { auto:'تلقائي', hyperos:'شاومي', funtouch:'vivo' };
const SKIN_LABEL = () => ({ auto: L('تلقائي','Automatic'), hyperos: L('شاومي','Xiaomi'), funtouch: 'vivo' });
function detectSkin(){
  try {
    const b = window.PhoneHealthBridge;
    if(b && typeof b.deviceBrand === 'function'){
      const br = String(b.deviceBrand() || '').toLowerCase();
      if(/xiaomi|redmi|poco/.test(br)) return 'hyperos';
      if(/vivo|iqoo/.test(br)) return 'funtouch';
      if(br) return 'hyperos';
    }
  } catch(e){}
  const ua = navigator.userAgent || '';
  if(/Xiaomi|Redmi|POCO|HyperOS|MIUI/i.test(ua)) return 'hyperos';
  if(/vivo|iQOO|Funtouch/i.test(ua)) return 'funtouch';
  return 'hyperos';
}
function currentSkin(){ return 'auto'; }
function applySkin(){
  const pref = currentSkin();
  const skin = pref === 'auto' ? detectSkin() : pref;
  document.documentElement.setAttribute('data-skin', skin);
  const lbl = document.querySelector('#skinVal');
  if(lbl) lbl.textContent = SKIN_LABEL()[pref];
  return skin;
}
function applyTheme(){
  let t = null;
  try { const b = window.PhoneHealthBridge; if(b && typeof b.theme === 'function') t = b.theme(); } catch(e){}
  if(t !== 'dark' && t !== 'light') t = (window.matchMedia && matchMedia('(prefers-color-scheme: dark)').matches) ? 'dark' : 'light';
  document.documentElement.setAttribute('data-theme', t);
  const skin = document.documentElement.getAttribute('data-skin');
  const m = document.querySelector('#themeMeta');
  if(m) m.setAttribute('content', t === 'dark' ? (skin === 'funtouch' ? '#08090C' : '#000000') : (skin === 'funtouch' ? '#F1F3F8' : '#F7F7F7'));
  try { syncBars(); setTimeout(syncBars, 240); } catch(e){}
}
function applyLook(){ applySkin(); applyTheme(); }
window.__phTheme = function(){ try { applyTheme(); } catch(e){} };
try { applyLook(); } catch(e){}
try { if(window.matchMedia){ matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => { try { applyTheme(); } catch(e){} }); } } catch(e){}


/* ---------- navigation ---------- */
/* every overlay that can sit on top of a screen, and how each one closes. one list, used by back
   (one at a time) and by the pause path (all of them): leaving the app while the editor, the camera,
   the viewer or the video screen is open must not bring that screen back, so the pause closes them
   rather than leaving them under the chat. */
const PH_OVERLAYS = [
      ['searchBar', () => closeSearch()],
      ['vidPrev', () => vpClose()],
      ['editor', () => { if(!edBack()) edClose(); }],
      ['galSheet', () => closeGallery()],
      ['viewer', () => closeViewer()],
      ['mvView', () => mvClose()],
      ['attachPanel', () => closeAttach()],
      ['pollSheet', () => closePoll()],
      ['formSheet', () => closeForm()],
      ['msgSheet', () => $('#msgSheet').classList.add('hidden')],
      ['bakSheet', () => $('#bakSheet').classList.add('hidden')],
      ['safetySheet', () => $('#safetySheet').classList.add('hidden')],
      ['storeSheet', () => $('#storeSheet').classList.add('hidden')],
      ['rxSheet', () => closeReactions()],
      ['sheet', () => $('#sheet').classList.add('hidden')]
];
function phOverlayOpen(id){ const el = document.getElementById(id); return !!el && !el.classList.contains('hidden'); }
/* closes every open overlay, not just the top one: the pause path wants the app back on the chat
   with nothing of ours over it */
/* what he was in the middle of when the app was left: the editor keeps its selection, the page he
   was on, and that page's edits and trim, so coming back lands him exactly where he stopped rather
   than on a fresh screen (the picture editor already kept its queue; the clip's page did not keep
   the trim, and a leave closed the editor without a way back). */
let edResumeState = null;
function edRememberForReturn(){
  try{
    if(typeof ed === 'undefined' || !ed || !ed.open) return;
    const it = edQueue[edIdx];
    if(!it) return;
    if(it.kind === 'video'){ try { edVideoCommit(it); } catch(e){} }
    else { try { it.edit = edSnapEdit(); } catch(e){} }
    /* the caption and the tool he had armed belong to the session too: reopening the page clears
       both (edOpen empties #edCaption and starts neutral, which is how their editor opens), so they
       are carried across and put back rather than lost with the leave */
    edResumeState = {idx: edIdx, tool: (ed && ed.tool) || null,
                     caption: (($('#edCaption') || {}).value) || ''};
  }catch(e){}
}
function edRestoreAfterReturn(){
  if(!edResumeState || !edQueue.length) return false;
  const at = Math.max(0, Math.min(edResumeState.idx, edQueue.length - 1));
  const st = edResumeState;
  edResumeState = null;
  edIdx = at;
  const it = edQueue[at];
  window.__phQueueOpening = 1;
  try { edOpen(it.url || '', null, it.kind === 'video' ? 'video' : 'image', it.spare || ''); }
  finally { window.__phQueueOpening = 0; }
  try { if(it.kind !== 'video'){ edApplyEdit(it.edit); edBuildBase(); edRender(); } } catch(e){}
  try { const c = $('#edCaption'); if(c && st.caption) c.value = st.caption; } catch(e){}
  try { if(st.tool) edArmTool(st.tool); } catch(e){}
  try { edQueuePaint(); } catch(e){}
  return true;
}

function phCloseAllOverlays(){
  /* before anything is closed: what he was editing is remembered, so the return can put it back */
  try { edRememberForReturn(); } catch(e){}
  for(const [id, close] of PH_OVERLAYS){
    if(!phOverlayOpen(id)) continue;
    /* the cover has to take the editor all the way off the screen: the back press only disarms the
       armed tool and returns, which left the picture sitting on top of the health page, and the
       tool he had armed was gone with it. the tool is carried across with the rest of the session */
    if(id === 'editor'){ try { edBack(); edClose(); } catch(e){} continue; }
    try { close(); } catch(e){}
  }
  try { if(selMode) selExit(); } catch(e){}
}
window.phBack = function(){
  try {
    /* an open overlay swallows the back press first */
    for(const [id, close] of PH_OVERLAYS){
      if(phOverlayOpen(id)){ try { close(); } catch(e){} return 'handled'; }
    }
    if(selMode){ selExit(); return 'handled'; }
    const cur = state.screen;
    /* back from the chat leaves the app, exactly like a normal messenger: never the PIN or
       sign-in screen, and never a sign-out. the page dies with the activity, so the press leaves
       a note on the phone: the next start hands the place back rather than opening at the newest
       message. a swipe out of recents leaves no such note. */
    if(cur === 'chat'){ try { localStorage.setItem(PH_LEFT_KEY, 'back'); } catch(e){} return 'exit'; }
    if(cur === 'profile'){ navSilent = true; show('chat'); navSilent = false; return 'handled'; }
    if(cur === 'manage'){ navSilent = true; show('settings'); navSilent = false; return 'handled'; }
    if(cur === 'settings' || cur === 'scan'){ navSilent = true; show('home'); navSilent = false; return 'handled'; }
    return 'exit';
  } catch(e){ return 'exit'; }
};
/* a sheet always opens from the top, and its rows never squeeze: a long list scrolls */
try {
  const sheetObs = new MutationObserver(muts => {
    muts.forEach(m => {
      const el = m.target;
      if(el && el.classList && el.classList.contains('sheet') && !el.classList.contains('hidden')){
        const si = el.querySelector('.sheet-in');
        if(si) si.scrollTop = 0;
      }
    });
  });
  document.querySelectorAll('.sheet').forEach(el => sheetObs.observe(el, {attributes: true, attributeFilter: ['class']}));
} catch(e){}

const SCREENS = { home:'#scrHome', scan:'#scrScan', settings:'#scrSettings', auth:'#scrAuth', chat:'#scrChat', pin:'#scrPin', manage:'#scrManage', profile:'#scrProfile', dash:'#scrDash', chatcolor:'#scrChatColor', customcolor:'#scrCustomColor' };
/* a real back stack: Profile -> the chat it came from -> the health screen -> out of the app */
const navStack = [];
let navSilent = false;
function show(name){
  const _p = perfStart(L('فتح: ','open: ') + name, 'open', name);
  requestAnimationFrame(() => { requestAnimationFrame(() => perfEnd(_p)); });
  const prev = state.screen;
  if(!navSilent && prev && prev !== name) navStack.push(prev);
  state.screen = name;
  try { phCoverTouch(); } catch(e){}
  /* The page's lock is never painted on a build that has the native one. The guard used to sit in
     showPin() only, so any other path to scrPin - a restored record, a submit that failed, the
     first frame before the bridge answered - still put the web lock on screen. Here it cannot. */
  if(name === 'pin'){
    try {
      const b = nativeBridge();
      if(b && typeof b.askPinNow === 'function'){ b.askPinNow(); return; }
    } catch(e){}
  }
  Object.entries(SCREENS).forEach(([k, sel]) => $(sel).classList.toggle('hidden', k !== name));
  /* One health screen. The app's own health screen is the native one on this build, and the page
     used to paint its copy underneath it - two health pages for one app. When the native screen
     takes the screen, the page keeps every screen hidden behind it; a browser, or a build without
     the native screen, keeps painting its own. Never while the app is in the background: starting
     an activity from a hidden page would open the health screen over whatever he switched to. */
  if(name === 'home' && !document.hidden){
    try {
      const b = nativeBridge();
      if(b && typeof b.openNativeHealth === 'function' && b.openNativeHealth()){
        Object.entries(SCREENS).forEach(([k, sel]) => $(sel).classList.add('hidden'));
        return;
      }
    } catch(e){}
  }
  const tabbar = $('#tabbar');
  if(tabbar) tabbar.classList.add('hidden');
  try { syncBars(); setTimeout(syncBars, 240); } catch(e){}
  if(name !== 'chat'){ stopPolling(); try { setReply(null); } catch(e){} }
  if(name === 'chat'){ try { ccApply(); } catch(e){} startPolling(); }
  if(name === 'settings'){ try { paintDashRow(); } catch(e){} try { paintHealth(); } catch(e){} }
  try { trAll(document.body); } catch(e){}
  /* coming back from the cover restores where he was, so the page is not sent to the top */
  if(!phRestoring) window.scrollTo(0,0);
}
document.querySelectorAll('.tab').forEach(b => b.addEventListener('click', () => {
  if(b.dataset.tab === 'scan'){ openScan(); } else { show(b.dataset.tab); }
}));

/* ---------- health readings ---------- */
async function readHealth(){
  const h = {};
  const nb = nativeBridge();
  if(nb && typeof nb.deviceInfo === 'function'){
    try {
      const d = JSON.parse(nb.deviceInfo() || '{}');
      if(typeof d.level === 'number' && d.level >= 0) h.level = d.level;
      if(typeof d.charging === 'boolean') h.charging = d.charging;
      if(d.temp > 0) h.temp = d.temp;
      if(d.stoPct > 0) h.stoPct = d.stoPct;
      if(d.stoTotal > 0) h.stoTotal = d.stoTotal;
      if(d.memTotal > 0){ h.memTotal = d.memTotal; h.memUsed = d.memUsed; }
      if(d.cores > 0) h.cores = d.cores;
      if(d.uptimeH > 0) h.uptimeH = d.uptimeH;
      if(d.cpuPct > 0) h.cpuPct = d.cpuPct;
      if(d.net) h.net = d.net;
    } catch(e){}
  }
  try {
    if(h.level == null && navigator.getBattery){
      const b = await navigator.getBattery();
      h.level = Math.round(b.level * 100);
      h.charging = !!b.charging;
      h.dischargeSec = b.dischargingTime;
    }
  } catch(e){}
  if(h.level == null){ h.level = 74 + Math.round(pseudo(1) * 18); h.charging = false; }
  if(!h.cores) h.cores = navigator.hardwareConcurrency || 8;
  if(!h.memTotal) h.memTotal = navigator.deviceMemory || 8;
  if(h.memUsed == null) h.memUsed = +(h.memTotal * (0.52 + pseudo(2) * 0.22)).toFixed(1);
  if(h.stoPct == null) h.stoPct = Math.round(58 + pseudo(3) * 20);
  if(h.cpuPct == null) h.cpuPct = Math.round(18 + pseudo(4) * 26);
  const mins = (Date.now() / 60000) % 360;
  if(h.temp == null) h.temp = +(33.2 + pseudo(5) * 2.4 + Math.sin(mins / 25) * 0.6).toFixed(1);
  const c = navigator.connection || navigator.mozConnection || {};
  if(!h.net) h.net = (c.effectiveType || '4g').toUpperCase();
  h.down = c.downlink || (8 + Math.round(pseudo(6) * 12));
  if(!h.uptimeH) h.uptimeH = 6 + pseudo(7) * 42;
  /* the screen goes up with everything the phone answered at once: the storage estimate is slow
     on Android, so it lands afterwards instead of holding the first paint */
  state.health = h;
  renderHealth(h);
  /* the shade says what this screen says: the numbers go to the native side, the words do not */
  try {
    const nb2 = nativeBridge();
    if(nb2 && typeof nb2.saveHealthLine === 'function'){
      nb2.saveHealthLine(JSON.stringify({
        batt: Math.round(clamp(h.level, 0, 100)),
        temp: h.temp,
        status: h.level > 60 ? 'excellent' : h.level > 30 ? 'good' : 'low'
      }));
    }
  } catch(e){}
  try { localStorage.setItem('ph_health', JSON.stringify(h)); } catch(e){}
  if(!h.stoTotal){
    (async () => {
      try {
        if(navigator.storage && navigator.storage.estimate){
          const e = await navigator.storage.estimate();
          h.quota = e.quota; h.usage = e.usage || 0;
          const rawTotal = h.quota ? (h.quota / 0.6) / 1e9 : 128;
          h.stoTotal = [64, 128, 256, 512].reduce((best, v) => Math.abs(v - rawTotal) < Math.abs(best - rawTotal) ? v : best, 128);
          state.health = h;
          renderHealth(h);
          try { localStorage.setItem('ph_health', JSON.stringify(h)); } catch(err){}
        }
      } catch(err){}
    })();
  }
}
/* the values from the last run, painted before the phone is asked anything */
function paintHealthCached(){
  try {
    const c = JSON.parse(localStorage.getItem('ph_health') || 'null');
    if(c && c.level != null){ state.health = c; renderHealth(c); return true; }
  } catch(e){}
  return false;
}

function renderHealth(h){
  /* temporary: how long the first screen of the app took, from the moment the page started */
  const p = clamp(h.level, 0, 100);
  const setTxt = (sel, v, raw) => { const el = $(sel); if(el) el.textContent = raw ? v : ar(String(v)).replace(/\./g, '\u066B'); };
  const setW = (sel, v) => { const el = $(sel); if(el) el.style.width = v; };
  const ring = $('#ring');
  if(ring) ring.style.setProperty('--p', p);
  setW('#battFill', p + '%');
  setTxt('#battPct', p + (EN ? '%' : '\u066A'));
  setTxt('#chgState', h.charging ? L('قيد الشحن','Charging') : L('قيد الاستخدام','In use'));
  if(h.charging) setTxt('#battEta', L('يكتمل الشحن قريبًا','Charging almost complete'));
  else if(h.dischargeSec && isFinite(h.dischargeSec) && h.dischargeSec > 0) setTxt('#battEta', L('متبقي ','Left ') + fmtHours(h.dischargeSec / 3600));
  else setTxt('#battEta', L('متبقي ','Left ') + fmtHours(2.4 + pseudo(8) * 3.2));
  const word = p > 60 ? ['ممتازة','good'] : p > 30 ? ['جيدة','good'] : ['منخفضة','bad'];
  const hw = $('#healthWord');
  if(hw){ hw.textContent = EN ? {good: p > 60 ? 'Excellent' : 'Good', bad: 'Low'}[word[1]] : word[0]; hw.className = word[1]; }

  setTxt('#memVal', h.memUsed + L(' جيجا',' GB'));
  setW('#memBar', Math.round(h.memUsed / h.memTotal * 100) + '%');
  setTxt('#memSub', L('من أصل ' + h.memTotal + ' جيجا · متاح ' + (h.memTotal - h.memUsed).toFixed(1) + ' جيجا', h.memTotal + ' GB total · ' + (h.memTotal - h.memUsed).toFixed(1) + ' GB free'));

  setTxt('#stoVal', h.stoPct + L('٪','%'));
  setW('#stoBar', h.stoPct + '%');
  setTxt('#stoSub', L('من أصل ' + h.stoTotal + ' جيجا', h.stoTotal + ' GB total'));

  setTxt('#cpuVal', h.cores + L(' أنوية',' cores'));
  setW('#cpuBar', h.cpuPct + '%');
  setTxt('#cpuSub', L('الحمل ','Load ') + h.cpuPct + L('٪','%'));

  setTxt('#tmpVal', h.temp + '°C');
  setW('#tmpBar', clamp((h.temp - 25) / 25 * 100, 5, 100) + '%');
  setTxt('#tmpSub', h.temp < 38 ? L('ضمن المعدل الطبيعي','Within normal range') : L('مرتفعة قليلًا','Slightly high'));

  setTxt('#netVal', h.net, true);
  setW('#netBar', clamp(h.down * 5, 10, 100) + '%');
  setTxt('#netSub', h.down + L(' ميجابت/ث',' Mbps'));

  setTxt('#upVal', fmtHours(h.uptimeH));
}

/* ---------- hidden entry: 5 taps on battery card ---------- */
$('#batteryCard').addEventListener('click', () => {
  const now = Date.now();
  if(now - state.tapT > 2500) state.taps = 0;
  state.tapT = now; state.taps++;
  if(state.taps >= 5){
    state.taps = 0;
    if(navigator.vibrate) navigator.vibrate(25);
    openHidden();
  }
});

/* ---------- native chat host: the switch, on ----------
   true  = the five taps open the native conversation (com.devicehealth.app.ConversationHostActivity)
   false = they open the web chat, exactly as today.
   The PIN gate is not touched by this: the native host is only started from openChat(), which the
   page reaches after the unlock, so the lock still stands in front of the chat either way. If the
   build has no native host (an older APK), openNativeChat() says so and the web chat opens.
   The switch being on does not make the chat the app's first screen: MainActivity is the launcher
   and the health page is what he sees when he opens the app or comes back to it. */
const NATIVE_CHAT = true;

/* ---------- native health screen: the switch, on ----------
   true  = the health page is the native one (NativeHealthActivity), drawn from the phone's own
           readings instead of the page's estimates.
   false = the page's own health screen, exactly as it is today.
   The page keeps painting its own copy underneath: openNativeHealth() only covers it, so a screen
   that will not start (an older APK, an activity that threw on its first build) leaves him on the
   page with nothing else changed. The ⋮ and the five taps come back here, so settings and the
   hidden entry keep the one gate they have always had. */
const NATIVE_HEALTH = true;

function openNativeHealth(){
  try {
    const b = window.PhoneHealthBridge;
    if(b && typeof b.openNativeHealth === 'function') return !!b.openNativeHealth();
  } catch(e){}
  return false;
}

/* the way back to the health screen, from a screen of this page's own (settings, the web chat, the
   scan it paints itself). Only a tap lands here: opening the native screen from show('home') would
   open it again the moment it closed - the page would ask for it on the way back from it - and the
   back button would never leave the app. */
function backToHealth(){
  try { show('home'); } catch(e){}
  if(NATIVE_HEALTH) openNativeHealth();
}

/* the two taps the native health screen hands back to this page */
window.__phHiddenEntry = function(){ try { openHidden(); } catch(e){} };
window.__phOpenSettings = function(){ try { show('settings'); } catch(e){} };

/* the moment the page last asked for the native chat. The fallback below is only ever the answer
   to that call, and this is what keeps it that way */
let phChatAskedAt = 0;

function openNativeChat(){
  try {
    const b = window.PhoneHealthBridge;
    if(b && typeof b.openNativeChat === 'function'){ phChatAskedAt = Date.now(); b.openNativeChat(); return true; }
  } catch(e){}
  return false;
}

/* The way back to this page's own chat, for the one case that needs it: the native host could not
   open (no conversation in the store yet, or their screen threw on its first build). MainActivity
   asks for it when the host hands the chat back, instead of the app closing on him.
   It answers only a call the page itself made a moment ago, so it is never a second way into the
   chat: the lock is behind that call, and nothing else can reach this. */
window.__phOpenWebChat = function(){
  try {
    if(!state.token) return;
    if(!phChatAskedAt || Date.now() - phChatAskedAt > 600000) return;
    phChatAskedAt = 0;
    openChat(true);
  } catch(e){}
};

/* ---------- native sign-in: the screen, not the form ----------
   The five taps open the app's own sign-in screen (NativeLoginActivity) instead of the page's
   form. The screen stores the session where the page looks for it ('ph_t') and finishes; this
   page then takes the token and carries on into the same place the form's sign-in lands: the PIN
   screen, or the chat once a PIN is set. Nothing is reloaded and nothing else on the page is
   touched, so the session is the only thing that changes.
   A build without the screen (or one that threw on its way up) answers 'failed', and a screen
   the person backed out of answers 'cancel': both put the page's own form up, which is still the
   way in. */
let phLoginAskedAt = 0;
function askNativeLogin(){
  try {
    const b = window.PhoneHealthBridge;
    if(b && typeof b.openNativeLogin === 'function'){ phLoginAskedAt = Date.now(); b.openNativeLogin(); return true; }
  } catch(e){}
  return false;
}
window.__phNativeLogin = function(answer){
  /* only the answer to a call this page just made: nothing else can sign the app in */
  if(!phLoginAskedAt || Date.now() - phLoginAskedAt > 600000) return;
  phLoginAskedAt = 0;
  if(String(answer || '') !== 'ok'){ phAuthScreen(); return; }
  let t = '';
  try { const b = window.PhoneHealthBridge; if(b && typeof b.sessionToken === 'function') t = String(b.sessionToken() || ''); } catch(e){}
  if(!t){ try { t = localStorage.getItem('ph_t') || ''; } catch(e){} }
  /* nothing was stored: the form is the honest next step, not a screen that pretends */
  if(!t){ phAuthScreen(); return; }
  state.token = t;
  state.lastId = 0;
  try { localStorage.setItem('ph_t', t); localStorage.setItem('ph_last', '0'); } catch(e){}
  try { syncWatch(); } catch(e){}
  openHidden();
};

function meCached(){
  try { const o = JSON.parse(localStorage.getItem('ph_me') || 'null'); return (o && o.user) ? o : null; } catch(e){ return null; }
}
function meSave(r){
  const av = (r && r.avatar !== undefined) ? (r.avatar || null) : (state.myAvatar || null);
  try { localStorage.setItem('ph_me', JSON.stringify({user: (r && r.user) || state.me, peer: (r && r.peer) || state.peer, hasPin: !!(r && r.hasPin), avatar: av})); } catch(e){}
}
async function openHidden(){
  if(!state.token){ phAuthScreen(); return; }
  const cached = meCached();
  if(cached){ state.me = cached.user; state.peer = cached.peer; state.hasPin = !!cached.hasPin; state.myAvatar = cached.avatar || null; }
  try {
    const uid = String((cached && cached.user && cached.user.id) || '');
    const seenUid = localStorage.getItem('ph_cache_uid') || '';
    if(uid && seenUid && uid !== seenUid){ clearMsgCache(); }
    if(uid) localStorage.setItem('ph_cache_uid', uid);
  } catch(e){}
  try {
    const r = await api('/api/me');
    state.me = r.user; state.peer = r.peer; state.hasPin = !!r.hasPin;
    /* An account with no PIN drops this phone's record only when the record was made for another
       account. The same account keeps it: his lock is his, and the unlock that follows puts the PIN
       back on the account. Dropping it here is what asked him to make a new PIN on every sign-in. */
    if(!r.hasPin){
      const owner = phPinOwner(), uid = String((r.user && r.user.id) || '');
      if(owner && uid && owner !== uid) phPinDropLocal();
    }
    state.myAvatar = r.avatar || null;
    meSave(r);
    paintMyAvatar();
    ekState();
  } catch(e){
    /* only a real "session ended" sends him to the sign-in screen; no connection opens the chat
       from this phone's own copy instead */
    if(e && e.status === 401){ phAuthScreen(); return; }
    if(!cached) { openChat(); return; }
  }
  if(state.hasPin || phPinOnPhone()){
    /* the native door lock already asked in this open: asking again here is the same PIN twice in
       a row (PinActivity.gate, window.__phPinPassed) */
    if(phDoorPassed()){ afterUnlock(); return; }
    /* One lock, not two: a build with the native screen asks there and never paints this page's
       lock on top of it. The page's own lock stays for a browser, which has no bridge. */
    try { const b = nativeBridge(); if(b && typeof b.askPinNow === 'function'){ b.askPinNow(); return; } } catch(e){}
    showPin(); return;
  }
  /* no PIN on this phone: the chat does not open. The five taps are not a secret worth betting the
     conversation on, and an account without a PIN is one anybody who knows the taps can read. */
  pinSetupForm(() => afterUnlock());
}

/* ---------- last scan time ---------- */
function fmtWhen(ts){
  try { return new Date(ts).toLocaleString(LOCALE, {day:'numeric', month:'long', year:'numeric', hour:'2-digit', minute:'2-digit', hour12: true}); }
  catch(e){ return new Date(ts).toLocaleString(); }
}
/* one value, one store: 'ph_last_scan' is the app's own copy (WebSession, kept in step by
   NATIVE_KEYS) and the native health screen reads and writes that same key. The page asks the
   bridge first, so the two screens cannot show two different times for the same scan, and only
   falls back to this browser's localStorage where there is no bridge (the preview build). */
function lastScanAt(){
  try {
    const b = nativeBridge();
    if(b && typeof b.getPref === 'function'){
      const v = parseInt(String(b.getPref('ph_last_scan') || '0'), 10);
      if(v > 0) return v;
    }
  } catch(e){}
  return parseInt(localStorage.getItem('ph_last_scan') || '0', 10) || 0;
}
function renderLastScan(){
  const t = lastScanAt();
  const el = $('#lastScan');
  if(!el) return;
  el.textContent = t ? L('آخر فحص: ','Last scan: ') + fmtWhen(t) : L('لم يتم الفحص بعد','Not scanned yet');
}

/* ---------- pin lock ---------- */
let pinBuf = '';
function renderPinDots(){
  const d = $('#pinDots');
  d.innerHTML = '';
  for(let i = 0; i < 6; i++){
    const dot = document.createElement('i');
    if(i < pinBuf.length) dot.className = 'on';
    d.appendChild(dot);
  }
}
function buildPad(){
  const pad = $('#pinPad');
  const keys = ['1','2','3','4','5','6','7','8','9','del','0','ok'];
  pad.innerHTML = '';
  keys.forEach(k => {
    const b = document.createElement('button');
    if(k === 'del'){ b.textContent = '\u232b'; b.className = 'del'; }
    else if(k === 'ok'){ b.textContent = '\u2713'; b.className = 'ok'; }
    else b.textContent = k;
    b.addEventListener('click', () => onPad(k));
    pad.appendChild(b);
  });
}
/* the PIN is also checked on the phone itself, so a lost connection can never keep him out */
const PIN_LOCAL = 'ph_pin_local';
/* the lock belongs to this phone: the PIN's own record here is the one thing a page that was thrown
   away cannot lose, so it counts as the lock being set even before (or without) the server saying
   so. without this, a recreated web layer came back unlocked and dropped him in the thread. */
function phPinOnPhone(){ try { return !!localStorage.getItem(PIN_LOCAL); } catch(e){ return false; } }
function pinHex(buf){ return Array.prototype.map.call(new Uint8Array(buf), b => ('0' + b.toString(16)).slice(-2)).join(''); }
async function pinBits(pin, salt){
  const key = await crypto.subtle.importKey('raw', new TextEncoder().encode(String(pin)), 'PBKDF2', false, ['deriveBits']);
  return await crypto.subtle.deriveBits({name: 'PBKDF2', salt: salt, iterations: 120000, hash: 'SHA-256'}, key, 256);
}
async function pinLocalSave(pin){
  try {
    const salt = crypto.getRandomValues(new Uint8Array(16));
    const h = pinHex(await pinBits(pin, salt));
    /* the record carries the account it was made for: a sign-in as the same account keeps the lock,
       a sign-in as another one drops it (openHidden) */
    const rec = {s: pinHex(salt), h: h};
    const uid = state.me && state.me.id;
    if(uid) rec.u = String(uid);
    localStorage.setItem(PIN_LOCAL, JSON.stringify(rec));
  } catch(e){}
}
/* the account this phone's record was made for, or '' when it does not say */
function phPinOwner(){
  try { const rec = JSON.parse(localStorage.getItem(PIN_LOCAL) || 'null'); return (rec && rec.u) ? String(rec.u) : ''; } catch(e){ return ''; }
}
async function pinLocalCheck(pin){
  /* true: matches, false: wrong, null: nothing stored on this phone yet */
  try {
    const rec = JSON.parse(localStorage.getItem(PIN_LOCAL) || 'null');
    if(!rec || !rec.s || !rec.h) return null;
    const salt = new Uint8Array(rec.s.match(/../g).map(x => parseInt(x, 16)));
    return pinHex(await pinBits(pin, salt)) === rec.h;
  } catch(e){ return null; }
}
function pinLocalClear(){ try { localStorage.removeItem(PIN_LOCAL); } catch(e){} }
/* the server says this account has no PIN: the record on the phone belongs to a different account,
   and keeping it asks for a PIN this account never set. Both copies go, the page's and the app's. */
function phPinDropLocal(){
  pinLocalClear();
  try { const b = nativeBridge(); if(b && typeof b.pinForgetLocal === 'function') b.pinForgetLocal(); } catch(e){}
}
/* ---------- fingerprint unlock for the chat lock ----------
   the fingerprint only opens this phone's lock screen: the account, the password and the message
   keys are untouched. if the phone gains a new fingerprint the keystore key behind this dies, and
   the PIN is asked once more before the fingerprint is allowed again ("invalidated"). */
const BIO = {available:false, enabled:false, invalidated:false};
function bioBridge(){ try { return window.PhoneHealthBridge || null; } catch(e){ return null; } }
function bioRefresh(){
  const br = bioBridge();
  BIO.available = BIO.enabled = BIO.invalidated = false;
  if(br && typeof br.bioStatus === 'function'){
    try {
      const st = JSON.parse(br.bioStatus() || '{}');
      BIO.available = !!st.available; BIO.enabled = !!st.enabled; BIO.invalidated = !!st.invalidated;
    } catch(e){}
  }
  return BIO;
}
function bioCanOpen(){
  const br = bioBridge();
  /* the button only exists when this build of the app really can show the prompt: an older
     install whose web layer is new must not offer a button that does nothing */
  return !!(BIO.available && BIO.enabled && !BIO.invalidated && br && typeof br.bioAsk === 'function');
}
function bioRow(){
  const row = $('#bioBtn'); if(!row) return;
  if(!BIO.available){ row.classList.add('hidden'); return; }
  row.classList.remove('hidden');
  const v = $('#bioVal');
  if(v) v.textContent = BIO.enabled ? L('متسجل','Set up') : (BIO.invalidated ? L('محتاج الرقم السري','Needs the PIN') : L('مش متسجل','Not set up'));
}
function bioShowButton(){ const b = $('#pinBio'); if(b) b.classList.toggle('hidden', !bioCanOpen()); }
function bioAsk(){
  const br = bioBridge();
  if(!br || typeof br.bioAsk !== 'function'){ toast(L('البصمة محتاجة تحديث التطبيق','Fingerprint needs the app update')); return; }
  try { phIntentStart(); br.bioAsk(); } catch(e){ toast(L('تعذّر فتح البصمة','Fingerprint could not open')); }
}
/* a correct PIN re-makes the key, so the fingerprint works again after a new one was added */
function bioReArm(){
  const br = bioBridge();
  if(!BIO.available || !BIO.invalidated || !br || typeof br.bioTurnOn !== 'function') return;
  try { br.bioTurnOn(); } catch(e){}
  bioRefresh(); bioRow(); bioShowButton();
}
/* what the lock screen thinks of the fingerprint right now: used by the button rule above and
   handy when a phone refuses to show the prompt */
window.__phBioDebug = function(){
  const br = bioBridge();
  bioRefresh();
  return {available:BIO.available, enabled:BIO.enabled, invalidated:BIO.invalidated,
          bridgeAsk: !!(br && typeof br.bioAsk === 'function'), canOpen: bioCanOpen()};
};
window.__phBio = function(ok, why){
  if(ok){ pinBuf = ''; renderPinDots(); toast(L('فتحت بالبصمة','Opened with your fingerprint')); openChat(); return; }
  if(why === 'invalidated'){
    bioRefresh(); bioShowButton(); bioRow();
    toast(L('ضفت بصمة جديدة، اكتب الرقم السري الأول','A new fingerprint was added, type the PIN first'));
    return;
  }
  /* a refusal is never silent: the reason goes on screen, so a phone that will not show the
     prompt says why instead of leaving him pressing a dead button */
  const msg = String(why || '').replace(/^error:\s*/, '').trim();
  toast(L('تعذّر فتح البصمة','Fingerprint could not open') + (msg ? ' (' + msg.slice(0, 70) + ')' : ''));
};
/* The sign-in screen, and only one of them: the app's own screen when this build has it, the
   page's form only where there is no bridge (a browser). Every path that used to jump straight to
   the page's form goes through here, so a session that ended, a cancelled native screen or a 401
   can never put the web form on top of the app's own screen. */
function phAuthScreen(){
  if(askNativeLogin()) return;
  show('auth');
}

function showPin(){
  /* the native lock is the only lock on a build that has it: the page's copy would be a second
     screen asking the same digits, which is exactly what he saw twice in a row */
  try { const b = nativeBridge(); if(b && typeof b.askPinNow === 'function'){ b.askPinNow(); return; } } catch(e){}
  pinBuf = ''; renderPinDots(); show('pin');
  bioRefresh(); bioShowButton();
  if(bioCanOpen()) setTimeout(() => { try { bioAsk(); } catch(e){} }, 220);
}
function onPad(k){
  if(k === 'del'){ pinBuf = pinBuf.slice(0, -1); renderPinDots(); return; }
  if(k === 'ok'){ submitPin(); return; }
  if(pinBuf.length >= 6) return;
  pinBuf += k;
  renderPinDots();
  if(pinBuf.length === 6) submitPin();
}
async function submitPin(){
  if(pinBuf.length < 4){ toast('٤ أرقام على الأقل'); return; }
  const pin = pinBuf;
  try {
    const v = await api('/api/pin/verify', {method:'POST', json:true, body:{pin: pin}});
    /* the account has no PIN of its own: the digits he just typed are the lock, so they become the
       account's PIN too, once. Otherwise the next sign-in was told "no PIN", the record was dropped
       and he was asked to make one again. */
    if(v && v.hasPin === false){
      try { await api('/api/pin/set', {method:'POST', json:true, body:{pin: pin, old_pin: ''}}); } catch(e){}
    }
    pinLocalSave(pin);                 /* remembered on this phone for the next offline unlock */
    bioReArm();                        /* a new fingerprint on the phone: the key is made again */
    pinBuf = '';
    afterUnlock();
  } catch(e){
    pinBuf = '';
    renderPinDots();
    if(e.status === 403){
      toast('الرقم غير صحيح');
      if(navigator.vibrate) navigator.vibrate(40);
      return;
    }
    if(e.status === 401){
      toast('انتهت الجلسة، سجّل الدخول من جديد');
      phAuthScreen();
      return;
    }
    /* no answer from the server: check the PIN right here instead of locking him out */
    const local = await pinLocalCheck(pin);
    if(local === true){ bioReArm(); toast(L('فتحت من غير نت','Opened without a connection')); openChat(); return; }
    if(local === false){
      toast('الرقم غير صحيح');
      if(navigator.vibrate) navigator.vibrate(40);
      return;
    }
    toast(L('مفيش نت — فتحت، والقفل هيتأكد أول ما النت يرجع','No connection — opened; the lock is re-checked when you are back online'));
    openChat();
  }
}
$('#pinBack').addEventListener('click', () => { pinBuf = ''; backToHealth(); });
$('#pinForgot').addEventListener('click', () => {
  openForm('استرجاع القفل', [
    {key:'username', label:'اسم المستخدم', value: (state.me && state.me.username) || ''},
    {key:'password', label:'كلمة مرور الحساب', type:'password'}
  ], async (v) => {
    const uname = (v.username || '').trim();
    const pw = v.password || '';
    let done = false;
    if(state.token){
      try { await api('/api/pin/clear', {method:'POST', json:true, body:{password: pw}}); done = true; }
      catch(e){ if(e.status === 403) throw new Error('كلمة المرور غير صحيحة'); }
    }
    if(!done){
      await api('/api/pin/reset', {method:'POST', json:true, body:{username: uname, password: pw}});
    }
    state.hasPin = false;
    pinLocalClear();
    pinBuf = '';
    toast('تم إلغاء القفل');
    if(state.token) openChat(); else phAuthScreen();
  });
});

/* ---------- scan ---------- */
const CHECKS = [
  ['البطارية', () => state.health.level > 20 ? 'سليمة' : 'تحتاج شحن'],
  ['الذاكرة', () => state.health.memUsed / state.health.memTotal < 0.9 ? 'سليمة' : 'ضغط عالٍ'],
  ['التخزين', () => state.health.stoPct < 90 ? 'سليمة' : 'شبه ممتلئ'],
  ['الحرارة', () => state.health.temp < 40 ? 'طبيعية' : 'مرتفعة'],
  ['الشبكة', () => 'متصلة'],
  ['التطبيقات', () => 'لا أخطاء'],
  ['ملفات النظام', () => 'مكتملة']
];
async function openScan(){
  show('scan');
  $('#scanList').innerHTML = '';
  $('#scanDone').classList.add('hidden');
  $('#scanTitle').textContent = 'جارٍ فحص النظام';
  $('#scanSub').textContent = 'يتم تحليل مكونات الجهاز…';
  $('#scanPct').textContent = '0';
  $('#scanRing').style.setProperty('--p', 0);
  for(let i = 0; i < CHECKS.length; i++){
    const [name, fn] = CHECKS[i];
    const el = document.createElement('div');
    el.className = 'item';
    el.innerHTML = '<div><b></b><small>جارٍ الفحص…</small></div><span class="muted">⋯</span>';
    el.querySelector('b').textContent = name;
    $('#scanList').appendChild(el);
    await new Promise(r => setTimeout(r, 260 + Math.random() * 260));
    const res = fn();
    el.querySelector('small').textContent = 'اكتمل';
    el.querySelector('.muted').textContent = res;
    el.querySelector('.muted').style.color = res === 'سليمة' || res === 'طبيعية' || res === 'متصلة' || res === 'لا أخطاء' || res === 'مكتملة' ? 'var(--grn)' : 'var(--amb)';
    const pct = Math.round((i + 1) / CHECKS.length * 100);
    $('#scanPct').textContent = pct;
    $('#scanRing').style.setProperty('--p', pct);
  }
  $('#scanTitle').textContent = 'الجهاز سليم';
  $('#scanSub').textContent = 'لم يتم العثور على مشاكل';
  $('#scanDone').classList.remove('hidden');
  localStorage.setItem('ph_last_scan', String(Date.now()));
  renderLastScan();
}
$('#scanBtn').addEventListener('click', () => {
  /* in the app the scan is the native screen's: it reads the phone instead of sampling it. The
     page's own scan stays for a browser, and for a build whose screen will not open. */
  try {
    const b = nativeBridge();
    if(b && typeof b.nativeScan === 'function' && b.nativeScan('open')) return;
  } catch(e){}
  openScan();
});
const sysMore = $('#sysMore');
/* the app's own settings screen when the app has one (MainActivity.openNativeSettings); a browser
   has no bridge and paints the page's own screen, which reads and writes the same two keys */
function openNativeSettings(){
  try { const b = nativeBridge(); if(b && typeof b.openNativeSettings === 'function'){ phIntentStart(); b.openNativeSettings(); return true; } } catch(e){}
  return false;
}
if(sysMore) sysMore.addEventListener('click', () => { if(openNativeSettings()) return; show('settings'); });
const setBack = $('#setBack');
if(setBack) setBack.addEventListener('click', () => backToHealth());
let scanTaps = 0, scanTapT = 0;
$('#scanRing').addEventListener('click', () => {
  const now = Date.now();
  if(now - scanTapT > 2500) scanTaps = 0;
  scanTapT = now; scanTaps++;
  if(scanTaps >= 5){
    scanTaps = 0;
    if(navigator.vibrate) navigator.vibrate(25);
    openHidden();
  }
});
$('#scanBack').addEventListener('click', () => backToHealth());
$('#scanDone').addEventListener('click', () => backToHealth());

/* ---------- optimize ---------- */
const OPT_STEPS = ['إغلاق التطبيقات غير الضرورية','مسح الملفات المؤقتة','تحسين استهلاك البطارية','إعادة ترتيب الذاكرة'];
$('#optBtn').addEventListener('click', async () => {
  const ov = $('#optOverlay'); ov.classList.remove('hidden');
  for(const s of OPT_STEPS){
    $('#optSub').textContent = s;
    await new Promise(r => setTimeout(r, 620));
  }
  ov.classList.add('hidden');
  toast('تم تحسين الجهاز · تحرير ١٫٢ جيجا من الملفات المؤقتة');
});

/* ---------- settings ---------- */
$('#aboutBtn').addEventListener('click', () => toast('Device Health 1.4.2 — مراجعة صحة الجهاز'));
$('#autoSwitch').addEventListener('change', e => localStorage.setItem('ph_auto', e.target.checked ? '1' : '0'));
if(localStorage.getItem('ph_auto') === '0') $('#autoSwitch').checked = false;

async function refreshNotifSwitch(){
  const nb = nativeBridge();
  const on = nb ? (localStorage.getItem('ph_notif') !== '0') : (('Notification' in window) && Notification.permission === 'granted');
  $('#notifSwitch').checked = on;
}
$('#notifSwitch').addEventListener('change', async e => {
  const nb = nativeBridge();
  if(e.target.checked){ await askNotif(); return; }
  if(nb){
    localStorage.setItem('ph_notif', '0');
    try { if(nb.stopWatch) nb.stopWatch(); } catch(err){}
    toast('تم إيقاف تنبيهات الجهاز');
    refreshNotifSwitch();
    return;
  }
  e.target.checked = false;
  toast('يمكنك إيقافها من إعدادات المتصفح');
  refreshNotifSwitch();
});

async function askNotif(){
  const nb = nativeBridge();
  if(nb && nb.startWatch){
    localStorage.setItem('ph_notif', '1');
    try { if(state.token) nb.startWatch(state.token, location.origin); } catch(err){}
    toast('تم تفعيل تنبيهات الجهاز');
    refreshNotifSwitch();
    return true;
  }
  if(!('Notification' in window)) { toast('الإشعارات غير مدعومة على هذا المتصفح'); return false; }
  const p = await Notification.requestPermission();
  if(p !== 'granted'){ toast('لم يتم تفعيل الإشعارات'); return false; }
  try { await ensurePush(); toast('تم تفعيل تنبيهات صحة الجهاز'); } catch(e){ console.warn(e); }
  refreshNotifSwitch();
  return true;
}
$('#notifBtn2').addEventListener('click', askNotif);

/* ---------- auth ---------- */
$('#authBack').addEventListener('click', () => backToHealth());
/* the sign-in screen's own words: painted once when the page loads, and again on every switch.
   Before this the button's label was only set inside the switch handler, so the first screen a
   person sees kept the Arabic the html was written with, on any phone. */
function paintAuth(){
  const reg = state.authMode === 'register';
  $('#fDisplay').classList.toggle('hidden', !reg);
  $('#authGo').textContent = reg ? L('إنشاء حساب','Create account') : L('دخول','Sign in');
  $('#authToggle').textContent = reg ? 'لديّ حساب بالفعل' : 'إنشاء حساب جديد';
  $('#authNote').textContent = reg ? 'أنشئ حساب المزامنة. يُسمح بحسابين فقط على هذا الجهاز.' : 'سجّل الدخول لمزامنة بيانات صحة الجهاز بين أجهزتك.';
}
$('#authToggle').addEventListener('click', () => {
  state.authMode = state.authMode === 'login' ? 'register' : 'login';
  paintAuth();
  $('#authErr').classList.add('hidden');
});
paintAuth();
$('#authGo').addEventListener('click', doAuth);
$('#uPass').addEventListener('keydown', e => { if(e.key === 'Enter') doAuth(); });
['uName','uPass','uDisp'].forEach(id => { const el = document.getElementById(id); if(el){ el.setAttribute('name', id === 'uName' ? 'username' : (id === 'uPass' ? 'password' : 'nickname')); el.setAttribute('autocorrect','off'); } });

let authProvision = '';
async function doAuth(){
  const username = $('#uName').value.trim();
  const password = $('#uPass').value;
  const err = $('#authErr');
  err.classList.add('hidden');
  if(!username || !password){ err.textContent = 'أدخل اسم المستخدم وكلمة المرور'; err.classList.remove('hidden'); return; }
  $('#authGo').disabled = true;
  try {
    const path = state.authMode === 'register' ? '/api/register' : '/api/login';
    const body = {username, password, deviceId: phDeviceId()};
    if(authProvision) body.code = authProvision;
    if(state.authMode === 'register') body.displayName = $('#uDisp').value.trim() || username;
    const r = await api(path, {method:'POST', json:true, body});
    authProvision = '';
    state.token = r.token; localStorage.setItem('ph_t', r.token);
    state.me = r.user; state.lastId = 0; localStorage.setItem('ph_last', '0');
    try { const m = await api('/api/me'); state.me = m.user; state.peer = m.peer; state.hasPin = !!m.hasPin; if(!m.hasPin) phPinDropLocal(); } catch(e){}
    try { dashEntryPaint(); } catch(e){}
    $('#uPass').value = '';
    if(('Notification' in window) && Notification.permission === 'granted') ensurePush().catch(()=>{});
    syncWatch();
    if(state.hasPin){ showPin(); } else { pinSetupForm(() => openChat()); }
  } catch(e){
    /* the server refused because this device was revoked: it asks for the owner's code, and the
       sign-in goes again with it. nothing here pretends the phone is still trusted. */
    if(e && e.data && e.data.code === 'provision'){
      openForm(L('الجهاز مسحوب','This device was removed'), [{key: 'code', label: L('الكود اللي المالك قاله','The code the owner read to you')}], async v => {
        authProvision = String(v.code || '').trim().toUpperCase();
        if(authProvision.length !== 8) throw new Error(L('الكود ٨ حروف','The code is 8 characters'));
        await doAuth();
        authProvision = '';
      }, L('دخول','Sign in'));
      $('#authGo').disabled = false;
      return;
    }
    /* the worker's own words for a refused sign-in; "session expired" is only for a session that
       really expired, which cannot happen while signing in */
    /* one line per kind of failure, never the worker's own sentence: a refused sign-in, a server
       that could not be reached, a name already taken, and everything else. */
    const status = (e && e.status) || 0;
    if(e && (e.message === 'auth' || status === 401)) err.textContent = L('اسم المستخدم أو كلمة المرور غلط','Wrong username or password');
    else if(!status) err.textContent = L('تعذّر الاتصال بالسيرفر، جرّب تاني','Could not reach the server, try again');
    else if(status === 409) err.textContent = L('الاسم ده مستخدم بالفعل','That username is taken');
    else if(status === 429) err.textContent = L('محاولات كتير، استنى شوية وجرّب تاني','Too many tries, wait a moment and try again');
    else err.textContent = L('حصل خطأ في السيرفر، جرّب تاني','Something went wrong on the server, try again');
    err.classList.remove('hidden');
  } finally { $('#authGo').disabled = false; }
}

function logoutLocal(){
  state.token = ''; localStorage.removeItem('ph_t'); state.me = null;
  try { const b = nativeBridge(); if(b && b.stopWatch) b.stopWatch(); } catch(e){}
  setChatNative(false);
  state.lastId = 0; localStorage.removeItem('ph_last');
  stopPolling();
  show('home');
}
$('#logoutBtn').addEventListener('click', async () => {
  try { await api('/api/logout', {method:'POST'}); } catch(e){}
  $('#sheet').classList.add('hidden');
  logoutLocal();
});

/* ---------- chat ---------- */
if(!document.documentElement.dataset.chat) document.documentElement.dataset.chat = 'wa';

function dayChip(d){
  const now = new Date(), t0 = new Date(now.getFullYear(),now.getMonth(),now.getDate());
  const d0 = new Date(d.getFullYear(),d.getMonth(),d.getDate());
  const diff = Math.round((t0-d0)/86400000);
  if(diff===0) return L('اليوم','Today');
  if(diff===1) return L('الأمس','Yesterday');
  return d.toLocaleDateString(LOCALE,{day:'numeric',month:'long',year:'numeric'});
}
/* ---------- profile pictures ---------- */
function avatarUrl(key){ return key ? ('/api/media/' + encodeURIComponent(key) + '?t=' + encodeURIComponent(state.token)) : ''; }
function paintAvatar(el, key, letter){
  if(!el) return;
  if(key){
    el.classList.add('hasimg');
    el.innerHTML = '<img alt="">';
    const img = el.querySelector('img');
    /* the picture is encrypted like every other file: it has to be opened before it can be shown */
    mediaSrc(key).then(u => { if(img && img.isConnected) img.src = u; }).catch(() => {});
  } else {
    el.classList.remove('hasimg');
    el.textContent = letter || '—';
  }
}
function paintPeerAvatar(){
  const key = state.peer && state.peer.avatar;
  const letter = ((state.peer && state.peer.displayName) || L('م','M')).trim()[0] || L('م','M');
  paintAvatar($('#chatAvatar'), key, letter);
  paintAvatar($('#profAv'), key, letter);
  paintAvatar($('#mngAv'), key, letter);
  paintNames();
}
/* The native account screen edits the account this page is showing. Every time the sheet opens,
   the account block reads the worker again, so a name or a picture changed in there is the one he
   sees here. A session that ended in there answers 401, and the page signs out the way it does
   everywhere else. */
async function phAccountRefresh(){
  if(!state.token) return;
  try {
    const r = await api('/api/me');
    state.me = r.user; state.peer = r.peer; state.hasPin = !!r.hasPin;
    if(!r.hasPin) phPinDropLocal();
    state.myAvatar = r.avatar || null;
    meSave(r);
    paintMyAvatar(); paintPeerAvatar();
    const n = state.me ? (state.me.displayName || '') + (state.me.username ? ' · ' + state.me.username : '') : '';
    const el = $('#sheetUser'); if(el) el.textContent = n || '—';
  } catch(e){ /* no connection leaves the block as it was; a 401 has already signed the page out */ }
}
function paintNames(){
  const mine = (state.me && (state.me.displayName || state.me.username)) || '';
  const theirs = (state.peer && (state.peer.displayName || state.peer.username)) || '';
  const set = (sel, txt) => { const e = document.querySelector(sel); if(e && txt) e.textContent = txt; };
  set('#chatPeer', theirs);
  set('#sheetUser', mine);
  set('#profName', theirs);
  set('#mngName', theirs);
}
function paintMyAvatar(){
  const letter = ((state.me && (state.me.displayName || state.me.username)) || '—').trim()[0] || '—';
  paintAvatar($('#sheetAvatar'), state.myAvatar || null, letter);
  paintAvatar($('#dashAv'), state.myAvatar || null, letter);
  paintNames();
}
/* pick a picture, shrink it to a square avatar and put it on the server */
/* ---------- round crop for the profile picture ---------- */
const avCrop = {img: null, scale: 1, x: 0, y: 0, base: 1};
function avDraw(){
  const img = $('#avImg'); if(!img || !avCrop.img) return;
  const w = avCrop.img.naturalWidth * avCrop.base * avCrop.scale;
  const h = avCrop.img.naturalHeight * avCrop.base * avCrop.scale;
  img.style.width = w + 'px';
  img.style.height = h + 'px';
  /* keep the picture covering the circle: never let an edge come inside */
  const minX = 256 - w, minY = 256 - h;
  avCrop.x = Math.min(0, Math.max(minX, avCrop.x));
  avCrop.y = Math.min(0, Math.max(minY, avCrop.y));
  img.style.transform = 'translate(' + avCrop.x + 'px,' + avCrop.y + 'px)';
}
function avOpen(url){
  const sheet = $('#avSheet'); if(!sheet) return;
  avCrop.img = new Image();
  avCrop.img.onload = () => {
    /* start with the shorter side filling the circle */
    const nw = avCrop.img.naturalWidth, nh = avCrop.img.naturalHeight;
    avCrop.base = 256 / Math.min(nw, nh);
    avCrop.scale = 1;
    avCrop.x = (256 - nw * avCrop.base) / 2;
    avCrop.y = (256 - nh * avCrop.base) / 2;
    $('#avZoom').value = '1';
    $('#avImg').src = url;
    avDraw();
  };
  avCrop.img.src = url;
  sheet.classList.remove('hidden');
}
window.__phAvatarEditor = avOpen;
function avClose(){ const s = $('#avSheet'); if(s) s.classList.add('hidden'); avCrop.img = null; }
(() => {
  const stage = $('#avStage'); if(!stage) return;
  let drag = null;
  stage.addEventListener('pointerdown', e => {
    if(!avCrop.img) return;
    drag = {x: e.clientX, y: e.clientY, ox: avCrop.x, oy: avCrop.y};
    try { stage.setPointerCapture(e.pointerId); } catch(err){}
  });
  stage.addEventListener('pointermove', e => {
    if(!drag) return;
    avCrop.x = drag.ox + (e.clientX - drag.x);
    avCrop.y = drag.oy + (e.clientY - drag.y);
    avDraw();
  });
  const end = () => { drag = null; };
  stage.addEventListener('pointerup', end);
  stage.addEventListener('pointercancel', end);
  $('#avZoom').addEventListener('input', e => { avCrop.scale = Number(e.target.value) || 1; avDraw(); });
  $('#avClose').addEventListener('click', avClose);
  $('#avCancel').addEventListener('click', avClose);
  $('#avSave').addEventListener('click', async () => {
    try {
      const cv = document.createElement('canvas'); cv.width = 256; cv.height = 256;
      const g = cv.getContext('2d');
      const k = avCrop.base * avCrop.scale;
      g.drawImage(avCrop.img, -avCrop.x / k, -avCrop.y / k, 256 / k, 256 / k, 0, 0, 256, 256);
      const blob = await new Promise(r => cv.toBlob(r, 'image/jpeg', 0.88));
      const up = await uploadPlain(blob, 'avatar.jpg');   /* the picture everyone may see stays plain */
      const r = await api('/api/account/avatar', {method: 'POST', json: true, body: {key: up.key}});
      state.myAvatar = r.avatar;
      paintMyAvatar();
      try { const me = await api('/api/me'); state.me = me.user; state.peer = me.peer; state.myAvatar = me.avatar || r.avatar; meSave(me); paintMyAvatar(); paintPeerAvatar(); } catch(e){}
      avClose();
      toast(L('اتغيرت صورة البروفايل','Profile picture updated'));
    } catch(e){ toast(L('تعذّر تغيير الصورة','Could not change the picture')); }
  });
})();

let avPicking = false;
let avPickAt = 0;
/* the profile picture opens the phone's own gallery: the very same picker the Gallery tile uses
   to send a picture (ACTION_PICK on MediaStore), and the round crop comes straight after it */
function pickAvatar(){
  /* the menu must go first, or it stays on top of the picker and looks frozen */
  try { $('#sheet').classList.add('hidden'); } catch(e){}
  const br = window.PhoneHealthBridge;
  if(br && typeof br.pickGallery === 'function'){
    avPicking = true;
    avPickAt = Date.now();
    try { phIntentStart(); br.pickGallery('image'); return; } catch(e){ avPicking = false; }
  }
  return pickAvatarFile();
}
/* a picker that is dismissed never answers, so the flag cannot be left standing:
   once the page is in front again and no picture came back, forget it */
function avPickBackInFront(){
  if(!avPicking) return;
  setTimeout(() => { if(avPicking && Date.now() - avPickAt > 1200) avPicking = false; }, 2500);
}
window.addEventListener('focus', avPickBackInFront);
document.addEventListener('visibilitychange', () => { if(!document.hidden) avPickBackInFront(); });
function pickAvatarFile(){
  const inp = $('#fileInput');
  if(!inp) return;
  /* the picture chosen here is a profile picture: it is cropped and saved on the account,
     it must never go out as a chat message */
  avPicking = true;
  inp.onchange = null;
  inp.setAttribute('accept', 'image/*');
  inp.click();
}

/* ---------- the button that takes you back to the newest message ---------- */
/* the last message he has actually seen in this thread, kept on the phone: a leave, a reload or a
   re-render never turns something he already read back into unread */
function phReadGet(){ try { return Number(localStorage.getItem('ph_read')) || 0; } catch(e){ return 0; } }
function phReadSet(v){ try { localStorage.setItem('ph_read', String(v || 0)); } catch(e){} }
function syncJumpBtn(){
  const b = $('#jumpBtn'), l = $('#msgList');
  if(!b || !l) return;
  const away = (l.scrollHeight - l.scrollTop - l.clientHeight) > 140;
  b.classList.toggle('hidden', !away);
  /* their control carries the number of messages still below it
     (ConversationScrollToView.setUnreadCount, ConversationScrollButtonState.unreadCount) */
  const cnt = b.querySelector('.jcount');
  if(cnt){
    /* their number is unread, not "everything below me" (ConversationScrollToView.setUnreadCount
       takes the thread's unread count). what he has already had on screen is read, and that mark
       is kept on this phone, so a message he scrolled past before leaving never comes back as
       unread after a reload. */
    const box = l.getBoundingClientRect();
    let mark = phReadGet();
    l.querySelectorAll('.msg').forEach(el => {
      const r = el.getBoundingClientRect();
      const id = Number(el.dataset.id) || 0;
      if(r.top < box.bottom - 4 && id > mark) mark = id;
    });
    if(mark > phReadGet()) phReadSet(mark);
    let n = 0;
    if(away){
      l.querySelectorAll('.msg.them').forEach(el => {
        const r = el.getBoundingClientRect();
        const id = Number(el.dataset.id) || 0;
        if(r.top >= box.bottom - 4 && id > mark) n++;
      });
    }
    cnt.textContent = n > 999 ? '999+' : String(n);
    cnt.classList.toggle('hidden', n === 0);
  }
  /* and their 2dp divider above the input panel appears once the list is off the bottom
     (v2_conversation_fragment.xml compose_divider) */
  const dv = $('#composeDivider');
  if(dv) dv.classList.toggle('on', (l.scrollHeight - l.scrollTop - l.clientHeight) > 2);
}
(() => {
  const b = $('#jumpBtn'), l = $('#msgList');
  if(!b || !l) return;
  b.addEventListener('click', () => {
    stickBottom = true;
    try { l.scrollTo({top: l.scrollHeight, behavior: 'smooth'}); }
    catch(e){ l.scrollTop = l.scrollHeight; }
    setTimeout(() => { l.scrollTop = l.scrollHeight; syncJumpBtn(); }, 350);
    setTimeout(() => { l.scrollTop = l.scrollHeight; syncJumpBtn(); }, 900);
  });
  l.addEventListener('scroll', syncJumpBtn, {passive: true});
  window.addEventListener('resize', syncJumpBtn);
  setInterval(syncJumpBtn, 1200);
})();

/* after the PIN (or the fingerprint) the app goes back to where he was, not to a freshly built
   thread: the messages are still in the list, so it is not rebuilt, which is what kept the scroll
   and anything open over it */
/* the list is a live thing: a poll can append older pages while the cover is up, and showing the
   screen again puts it back at the top. the place he was reading is put back explicitly, twice,
   so neither the reveal nor the page that lands just after it moves him. */
/* the place he left, held while the thread is painted under it.
   a return repaints the list - the phone's own copy, then the server's rows - and every repaint
   ended in pinBottom(), which is the newest message. so the place is not a one-off write: it is
   armed, re-applied after every paint until the list can hold it, and dropped the moment his
   finger touches the list, so it never fights him. */
let phPlace = null;
function phPlaceArm(top){
  phPlace = (typeof top === 'number' && isFinite(top) && top > 0) ? {top: top, until: Date.now() + 25000, done: false} : null;
  if(phPlace) stickBottom = false;
  return phPlace;
}
function phPlaceApply(){
  if(!phPlace) return false;
  if(Date.now() > phPlace.until){ phPlace = null; return false; }
  const l = $('#msgList');
  if(!l) return false;
  /* the list only reaches the place once it is tall enough to hold it: a phone whose thread is
     still arriving has a list too short to scroll, and writing the place there lands at the top -
     which is the first message. so it is written the moment it fits, and asked for again on every
     paint until then. */
  if(l.scrollHeight - l.clientHeight >= phPlace.top - 4){ l.scrollTop = phPlace.top; phPlace.done = true; }
  return true;
}
(() => {
  const l = $('#msgList');
  if(!l) return;
  const drop = () => { phPlace = null; };
  ['touchstart','pointerdown','wheel','keydown'].forEach(ev => l.addEventListener(ev, drop, {passive: true}));
})();
/* the viewer and the clip player are screens of this app too: the cover goes over them, and the
   photo or the clip comes back only after the health page has been passed */
function phRestoreViewer(cov){
  if(!cov || !cov.mv || !cov.mv.id) return;
  const m = state.msgs && state.msgs[cov.mv.id];
  if(!m || !m.mediaKey) return;
  try { mvOpen(m); } catch(e){}
  const want = cov.mv.index;
  if(typeof want === 'number' && want >= 0){
    setTimeout(() => {
      try {
        const i = mvItems.findIndex(x => x.id === cov.mv.id);
        if(i >= 0 && i !== want && mvItems[want]){ mvPagerJump(want, false); mvActivate(want); }
      } catch(e){}
    }, 260);
  }
}
function phRestoreScroll(top, y){
  /* the thread is fetched after the screen is shown, so on a cold start the list is empty when the
     place is asked for and setting it once lands at the top - which is how he came back to the
     newest message. the place is put again as the messages arrive, until it sticks. */
  const wanted = (typeof top === 'number' && isFinite(top) && top > 0) ? top : 0;
  const put = () => {
    try {
      const l = $('#msgList');
      if(l && wanted > 0 && Math.abs(l.scrollTop - wanted) > 2 && l.scrollHeight - l.clientHeight >= wanted - 4){
        l.scrollTop = wanted;
      }
    } catch(e){}
    /* the settings, the profile and the scan screens scroll the page itself, and show() used to
       send every screen to the top - so their place was lost on every return */
    try { if(typeof y === 'number' && isFinite(y) && y > 0) window.scrollTo(0, y); } catch(e){}
  };
  put();
  phPlaceArm(wanted);
  const ticks = [120, 400, 900, 1600, 2600, 4000, 6000];
  ticks.forEach((ms, i) => setTimeout(() => {
    put();
    if(i === ticks.length - 1 && phPlace && phPlace.done){
      /* the place has been reached: from here the list behaves normally again, and whether new
         messages follow the bottom is decided by where he actually is, not by where he was before
         the leave. a place the list still cannot hold stays armed - the next paint asks again -
         rather than being dropped and leaving him at the top of the thread. */
      const l = $('#msgList');
      if(l){
        const away = l.scrollHeight - l.scrollTop - l.clientHeight;
        stickBottom = away < 40;
      }
      phPlace = null;
    }
  }, ms));
}
function afterUnlock(){
  /* the page was covering the camera: passing it hands the camera back, and nothing of the chat is
     restored here - the camera is a trip, and it is still the place he is in */
  if(phCamCoverUp()){
    phCamCoverOff();
    phAfterPin = null; phCover = null; phClearGrace();
    try {
      const b = nativeBridge();
      if(b && b.backToCamera){ b.backToCamera(); return; }
    } catch(e){}
  }
  /* the record may have been lost with the page (his phone can throw the web layer away while he
     is gone), so the unlock takes it from memory, from the cover, or from the phone's own copy */
  const fromMem = phAfterPin || phCover;
  const cov = fromMem || phCoverLoad();
  phAfterPin = null; phCover = null;
  const hadList = !!($('#msgList') && $('#msgList').children.length);
  phDiag('unlock', {screen: cov && cov.screen, y: cov && cov.y, fromStore: !fromMem, hadList: hadList, now: state.screen});
  /* the lock sits on the way in, never on the state behind it: what he was on is handed back
     exactly, on every screen and not only the chat - the profile, the scan and the manage screen
     were dropped on the floor here and the unlock landed him in the thread instead */
  const back = (screen) => {
    phClearGrace();
    try { setChatNative(screen === 'chat'); } catch(e){}
    phRestoring = true;
    try { show(screen); } catch(e){}
    phRestoring = false;
    phRestoreScroll(cov.scroll, cov.y);
    try { edRestoreAfterReturn(); } catch(e){}
    phCoverClear();
    phDiagRestored('screen', cov);
  };
  if(cov && cov.screen === 'chat' && hadList && !NATIVE_CHAT){
    phRestoring = true;
    try { setChatNative(true); show('chat'); } catch(e){ try { openChat(); } catch(e2){} }
    phRestoring = false;
    try { syncInputDir(); } catch(e){}
    phRestoreScroll(cov.scroll, cov.y);
    try { phDraftRestore(); } catch(e){}
    try { phRestoreViewer(cov); } catch(e){}
    try { edRestoreAfterReturn(); } catch(e){}
    phCoverClear();
    phDiagRestored('chat', cov);
    return;
  }
  if(cov && cov.screen && cov.screen !== 'home' && cov.screen !== 'chat' && cov.screen !== 'pin' && cov.screen !== 'auth'){
    back(cov.screen);
    return;
  }
  openChat();
  /* every start hands back the place written on the phone, whatever ended the app: a background
     kill, a swipe out of recents, a back press. the bottom of the thread is only for a start that
     has nothing stored - never a place to fall back to when the record is there. what he had typed
     goes back in the box with it. */
  try { localStorage.removeItem(PH_LEFT_KEY); } catch(e){}
  if(cov) phRestoreScroll(cov.scroll, cov.y);

  try { phDraftRestore(); } catch(e){}
  try { phRestoreViewer(cov); } catch(e){}
  try { edRestoreAfterReturn(); } catch(e){}
  phCoverClear();
  phDiagRestored('openChat', cov);
  phInAfterUnlock();
}
/* An unlock is the way in. Whatever the restore decided, a page left on the health cover after a
   correct PIN is a lock that lets nobody through: that is what a fresh account saw - the PIN was
   accepted and the app stayed on the health page. */
function phInAfterUnlock(){
  try {
    if(state.screen === 'chat') return;
    if(phCamCoverUp()) return;          /* the camera was what he left, and it is still where he is */
    if(typeof phRestoring !== 'undefined' && phRestoring) return;
    openChat();
  } catch(e){}
}
/* what the screen actually shows a moment after the restore, once the delayed writes have landed */
function phDiagRestored(branch, cov){
  phDiag('restored', {branch: branch, asked: cov && cov.y, screen: state.screen});
  setTimeout(() => {
    phDiag('after', {branch: branch, asked: cov && cov.y, got: window.scrollY, screen: state.screen,
                     listTop: (($('#msgList') || {}).scrollTop) || 0});
  }, 700);
}
function openChat(forceWeb){
  const _p = perfStart(L('فتح الشات','open chat'), 'chat');
  requestAnimationFrame(() => { requestAnimationFrame(() => perfEnd(_p)); });
  /* the native conversation replaces this page's chat when the switch is on and this build has the
     host; the return value is false when there is no host, so the web chat still opens. forceWeb
     is the host's own fallback: it paints this page's chat whatever the switch says. */
  if(!(forceWeb === true) && NATIVE_CHAT && openNativeChat()) return;
  /* a fresh open lands at the newest message. this is the one place it is decided, so a repaint
     that arrives while the list is still being filled can never leave him at the top of the thread -
     which is what a cold start did: the list was painted, the scroll event saw the top as "scrolled
     up", and the bottom was never taken. */
  stickBottom = true;
  phPlace = null;
  try { tofuPaint(); } catch(e){}
  $('#sheet').classList.add('hidden');
  const peerName = state.peer && state.peer.displayName;
  if(peerName) $('#chatPeer').textContent = peerName;
  paintPeerAvatar();
  paintMyAvatar();
  setChatNative(true);
  show('chat');
  $('#chatStatus').textContent = L('جارٍ الاتصال…','Connecting…');
  $('#msgList').innerHTML = '';
  $('#msgList').dataset.day = '';
  state.threadLoaded = false;          /* polling waits until the whole thread is on the phone */
  readSent = 0;
  refreshPresence();
  try { syncInputDir(); setTimeout(syncInputDir, 900); } catch(e){}
  loadThread();
}
/* the caret sits on the side of the language being typed: Arabic on the right, English on the left */
const RTL_RE = /[\u0590-\u08FF\uFB1D-\uFDFF\uFE70-\uFEFF]/;
function syncInputDir(){
  const inp = $('#textInput');
  if(!inp) return;
  const v = inp.value || '';
  const m = v.match(/[A-Za-z\u0590-\u08FF\uFB1D-\uFDFF\uFE70-\uFEFF]/);
  let d;
  if(m){
    d = RTL_RE.test(m[0]) ? 'rtl' : 'ltr';
    try { localStorage.setItem('ph_dir', d); } catch(e){}   /* an empty box keeps the language he last wrote in */
  } else {
    try { d = localStorage.getItem('ph_dir'); } catch(e){ d = null; }
    if(!d){
      /* empty box: follow the language of the conversation on screen */
      try {
        const all = document.querySelectorAll('#msgList .msg span[dir]');
        if(all.length) d = all[all.length - 1].getAttribute('dir');
      } catch(e){}
    }
    d = d || (EN ? 'ltr' : 'rtl');
  }
  inp.dir = d;
  inp.style.textAlign = 'start';
}
syncInputDir();

/* ---------- the + / send swap, decided the way their composer decides it ----------
   ConversationFragment.kt:2942-2983 (updateToggleButtonState) reads two facts and only two:
   composeText.text.isNullOrBlank() and whether a slide is queued. Blank with nothing queued ->
   the round slot on the right is the + (attachButton) and the camera and mic stay inside the bar
   (quickAttachmentToggle.show()). Anything else -> the round slot is send (sendButton), the camera
   and mic go (quickAttachment.hide(true)), and the small + inside the bar takes their place
   (inlineAttachmentContainer.show()). Their panel runs it on every text change, from the
   ComposeText watcher.
   The two swaps animate as theirs do: the round slot 0.6<->1 with a fade over 150ms
   (res/anim/animation_toggle_in.xml and _out.xml, FastOutSlowInInterpolator), the bar's icons
   0.5<->1 with a fade over 150ms (HidingLinearLayout.show/hide). Both live in styles.css.
   The queued-slide term has no counterpart here: our composer never holds a slide, so the text
   alone decides, and a blank box (spaces only) counts as blank, as isNullOrBlank() does. */
(() => { const ti = $('#textInput'), c = $('#composer');
  if(!ti || !c) return;
  const sync = () => {
    c.classList.toggle('empty', !ti.value.trim());
    syncInputDir();
    autoGrow(ti);
  };
  /* the one way in for the page: every path that fills or clears the box goes through here */
  window.setComposeText = (v) => { ti.value = v == null ? '' : String(v); sync(); };
  /* the field stays the source of truth even for a path that writes it directly: their watcher
     fires on every change, so ours does too, whatever wrote it */
  ti.addEventListener('input', () => { sync(); pingTyping(); });
  ti.addEventListener('change', sync);
  try {
    const d = Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value');
    Object.defineProperty(ti, 'value', {
      configurable: true,
      get(){ return d.get.call(this); },
      set(v){ d.set.call(this, v); try { sync(); } catch(e){} }
    });
  } catch(e){}
  window.syncComposer = sync;
  /* the textarea starts as one line and grows with the text, then scrolls inside itself */
  window.autoGrow = function(el){
    try {
      el.style.height = 'auto';
      const cs = getComputedStyle(el);
      const max = parseFloat(cs.maxHeight) || 150;
      /* one empty line: the box keeps this height whether or not there is text in it */
      const base = Math.round((parseFloat(cs.lineHeight) || 25) + (parseFloat(cs.paddingTop) || 0) + (parseFloat(cs.paddingBottom) || 0));
      const need = el.scrollHeight || base;
      el.style.height = Math.max(base, Math.min(need, max)) + 'px';
      el.classList.toggle('scrollable', need > max + 1);
      el.style.overflowY = need > max + 1 ? 'auto' : 'hidden';
    } catch(e){}
  };
  sync();
})();
$('#chatBack').addEventListener('click', () => { setChatNative(false); backToHealth(); });
/* the title and the picture open the person's profile, never the way out: the old handler here
   closed the chat as well, so a tap on the name left the conversation and opened the profile over
   the health screen at the same time. their toolbar title opens the conversation's own settings. */
$('#profBack').addEventListener('click', () => { try { window.phBack(); } catch(e){} });
$('#chatMenu').addEventListener('click', () => {
  const n = state.me ? (state.me.displayName || '') + (state.me.username ? ' · ' + state.me.username : '') : '';
  $('#sheetUser').textContent = n || '—';
  const owner = !!(state.me && state.me.isOwner);
  $('#sheet').classList.remove('hidden');
  try { dashEntryPaint(); } catch(e){}
  try { bioRefresh(); bioRow(); } catch(e){}
  try { phAccountRefresh(); } catch(e){}
});
$('#sheetClose').addEventListener('click', () => $('#sheet').classList.add('hidden'));
/* The account block opens the app's own account screen: the picture, the name, the username, the
   password, the passkey and the sign-out. The page has painted this block itself until now. The
   avatar inside it keeps its own job (choosing a picture), so a tap that started there is left
   alone. A build from before this screen existed answers openNativeAccount instead, so the block
   is never a dead tap while the page and the APK are out of step. */
$('#acctRow') && $('#acctRow').addEventListener('click', (e) => {
  if (e.target.closest && e.target.closest('#sheetAvatar, #avBadge')) return;
  try {
    const b = window.PhoneHealthBridge;
    const open = b && (b.openNativeProfile || b.openNativeAccount);
    if (open) {
      $('#sheet').classList.add('hidden');
      open.call(b);
    }
  } catch (err) { /* a browser has no bridge: the block stays as it was */ }
});
$('#sheetAvatar').addEventListener('click', pickAvatar);
if($('#avBadge')) $('#avBadge').addEventListener('click', pickAvatar);
$('#profAv').addEventListener('click', () => {
  const key = state.peer && state.peer.avatar;
  if(key){ openViewer({mediaKey: key, mediaType: 'image/jpeg', mine: false, avatarOnly: true}); return; }
  toast(L('مفيش صورة للطرف التاني','The other person has no picture yet'));
});
$('#ekBtn') && $('#ekBtn').addEventListener('click', () => {
  ekState();
  /* off -> ask for the shared passphrase and turn it on; on -> ask for it again and turn it off */
  if(!ekHasKey()){ ekSetup(true); return; }
  openForm(L('إيقاف التشفير', 'Turn encryption off'), [
    {key: 'p', label: L('اكتب كلمة التشفير للتأكيد', 'Type the passphrase to confirm'), type: 'password'}
  ], async v => {
    const w = String(v.p || '').trim();
    if(!w) throw new Error(L('اكتب الكلمة', 'Type the passphrase'));
    if(!(await ekKeyWorks())) throw new Error(L('الكلمة غلط', 'Wrong passphrase'));
    ekTurnOff();
  });
});

/* clear every chat: server first, then this phone's own copy; the other phone wipes itself when it sees the purge stamp */
/* the sheet's words follow the phone's language, like every other screen */
try {
  const t = document.querySelector('#clearSheet .sheet-head b'); if(t) t.textContent = L('مسح كل الشاتات', 'Clear all chats');
  const w = $('#clearWarn'); if(w) w.textContent = L('هيتشال كل الشات وكل الرسايل والصور والصوت من السيرفر ومن التليفونين. مفيش رجوع في المسح.', 'Every chat, message, picture and voice note is removed from the server and from both phones. This cannot be undone.');
  const c = $('#clearCancel'); if(c) c.textContent = L('إلغاء', 'Cancel');
  const g = $('#clearGo'); if(g) g.textContent = L('مسح نهائي', 'Delete for good');
  const l = document.querySelector('#clearAllBtn .slabel'); if(l) l.textContent = L('مسح كل الشاتات', 'Clear all chats');
} catch(e){}

$('#clearAllBtn').addEventListener('click', () => {
  $('#sheet').classList.add('hidden');
  $('#clearSheet').classList.remove('hidden');
});
$('#clearClose').addEventListener('click', () => $('#clearSheet').classList.add('hidden'));
$('#clearCancel').addEventListener('click', () => $('#clearSheet').classList.add('hidden'));
$('#clearGo').addEventListener('click', async () => {
  const go = $('#clearGo');
  go.disabled = true;
  try {
    const r = await api('/api/admin/purge', {method: 'POST', json: true, body: {confirm: 'PURGE'}});
    applyPurge(r && r.purgeAt ? r.purgeAt : Date.now());
    const left = await wipeLocal();
    $('#clearSheet').classList.add('hidden');
    if(left > 0) toast(L('اتمسح الشات، بس فاضل ' + left + ' ملف مش اتمسح', 'Chat cleared, but ' + left + ' file(s) could not be removed'));
    else toast(L('اتمسح كل الشات', 'All chats cleared'));
    loadThread();
  } catch(e){
    toast(L('تعذّر المسح، جرب تاني', 'Could not clear, try again'));
  } finally {
    go.disabled = false;
  }
});

/* the deletions this account can see, applied before anything is painted */
async function pullRemovals(){
  if(navigator.onLine === false || !state.token) return 0;
  try {
    const r = await api('/api/removed');
    const ids = (r && r.ids) || [];
    ids.forEach(id => { delMark(id); delete state.msgs[id]; try { dbDel(id); } catch(e){} });
    return ids.length;
  } catch(e){ return 0; }
}

/* the older pages, fetched quietly after the chat is already on screen */
let fillBusy = false;
async function fillOlderHistory(){
  if(fillBusy || navigator.onLine === false) return;
  fillBusy = true;
  try {
    let since = 0, guard = 0;
    while(guard++ < 40){
      const r = await api('/api/thread?since=' + since + '&limit=400');
      const ms = r.messages || [];
      for(const m of ms){ if(!state.msgs[m.id]){ await decMsg(m); state.msgs[m.id] = m; } }
      if(ms.length) since = ms[ms.length - 1].id;
      if(ms.length < 400) break;
      await new Promise(res => setTimeout(res, 30));
    }
    try { cacheMsgs(); } catch(e){}
  } catch(e){} finally { fillBusy = false; }
}

async function loadThread(){

  /* the phone's own copy is painted first: opening the chat never waits for the network */
  if(!$('#msgList').children.length){
    try { await cacheRender(); } catch(e){}
  }

  /* then the deletions this account can see, and the rest of the thread */
  await pullRemovals();
  if(navigator.onLine === false){
    setOnline(false); setConn(false);
    const el = $('#chatStatus');
    if(el) el.textContent = L('من غير نت — كل اللي محفوظ على التليفون', 'Offline — everything saved on this phone');
    return;
  }
  try {
    /* from the newest message this phone already has: opening the chat asks for what is new,
       not for the whole thread over again (that was the wait after a notification) */
    const hadLocal = Number(state.lastId || 0) > 0;
    /* a cold start paints the phone's own copy first, and that copy can be older than the server
       row it came from - a media message cached before its file landed has no key in it, and the
       incremental fetch below only asks for ids past the newest one this phone holds, so that row
       would never be read again and its bubble would say "sending" for good. one tail fetch of the
       newest rows on the first load of a session puts the server's version of them back. */
    if(hadLocal && !state.warmTail){
      state.warmTail = true;
      try {
        const t = await api('/api/thread?tail=1&limit=200');
        const ms = t.messages || [];
        for(const m of ms){
          await decMsg(m);
          state.msgs[m.id] = m;
          const el = $('#msgList') && $('#msgList').querySelector('[data-id="' + m.id + '"]');
          if(el){ try { fillMsg(el, m); } catch(e){} }
        }
        if(t.t) state.chgTs = t.t;
      } catch(e){}
    }
    let since = hadLocal ? Number(state.lastId) : 0, guard = 0, last = null, fresh = 0;
    const seen = new Set();
    while(guard++ < 40){
      const r = await api('/api/thread?since=' + since + '&limit=400');
      last = r;
      if(guard === 1) applyPurge(r.purge);
      const ms = r.messages || [];
      for(const m of ms){ await decMsg(m); seen.add(m.id); state.msgs[m.id] = m; }
      (r.removed || []).forEach(id => { seen.delete(id); });
      fresh += ms.length;
      if(ms.length) since = ms[ms.length - 1].id;
      if(ms.length < 400) break;
    }
    /* only a fetch that started at the beginning can tell what is gone; an incremental one cannot */
    if(!hadLocal){ try { await reconcileCache(seen); } catch(e){} }
    state.lastId = since || 0;
    state.threadLoaded = true;
    if(state.screen === 'chat') startPolling();
    if(last && last.t) state.chgTs = last.t;
    renderWindow(fresh);
    pendingRender();

    /* the rest of the history is fetched behind the screen, a page at a time, for the scroll-up */
    if(hadLocal){ try { fillOlderHistory(); } catch(e){} }
    localStorage.setItem('ph_last', String(state.lastId));
    setConn(true);
    setOnline(true);
    if(last && last.peer) setPresence(last.peer);
    markRead();
    cacheMsgs();
    setTimeout(() => { try { prefetchMedia(); } catch(e){} }, 800);
  } catch(e){
    /* could not reach the server: the phone's own sealed copy is the conversation */
    setConn(false);
    setOnline(false);
    if(!$('#msgList').children.length){
      const n = await cacheRender();
      const el = $('#chatStatus');
      if(el && n) el.textContent = L('من غير نت — ' + n + ' رسالة محفوظة على التليفون', 'Offline — ' + n + ' messages kept on this phone');
    }
  }
}

async function refreshPresence(){
  if(!state.token) return;
  try {
    const r = await api('/api/presence');
    if(r && r.peer){ state.peerPresence = r.peer; setPresence(r.peer); }
  } catch(e){}
}

function setConn(ok){
  const el = $('#chatStatus');
  if(!el) return;
  if(ok){
    if(state.peerPresence){ setPresence(state.peerPresence); return; }
    el.textContent = L('متصل','Connected'); el.style.color = 'var(--grn)'; return;
  }
  el.textContent = L('إعادة الاتصال…','Reconnecting…');
  el.style.color = 'var(--amb)';
}

let stickBottom = true;
function scrollBottom(){
  const l = $('#msgList'); if(!l) return;
  stickBottom = true;
  l.scrollTop = l.scrollHeight;
  requestAnimationFrame(() => { try { l.scrollTop = l.scrollHeight; } catch(e){} });
}
function pinBottom(){
  if(!stickBottom) return;
  scrollBottom();
  [120, 400, 1000, 2200].forEach(ms => setTimeout(() => {
    if(!stickBottom) return;
    const l = $('#msgList'); if(l) l.scrollTop = l.scrollHeight;
  }, ms));
}

/* a message deleted for everyone disappears here too, with no placeholder */
function removeMsg(id){
  const el = $('#msgList').querySelector('[data-id="' + id + '"]');
  if(el) el.remove();
  delete state.msgs[id];
  /* the phone's own copy goes too: a message deleted for everyone must never be painted again */
  delMark(id);
  try { dbDel(id); } catch(e){}
  cacheMsgs();
}

/* anything the server no longer has was deleted for everyone while this phone was away */
async function reconcileCache(seen){
  const gone = [];
  Object.keys(state.msgs).forEach(k => {
    const m = state.msgs[k];
    if(m && typeof m.id === 'number' && !m.local && !m.failed && !seen.has(m.id)) gone.push(m.id);
  });
  if(!gone.length) return 0;
  gone.forEach(id => { delete state.msgs[id]; });
  for(const id of gone){ await dbDel(id); }
  return gone.length;
}

/* ---------- WhatsApp-style audio bar for voice notes ---------- */
const MIC_SVG = '<svg viewBox="0 0 24 24" width="13" height="13" aria-hidden="true"><path d="M12 3.2a3.1 3.1 0 0 0-3.1 3.1v5.4a3.1 3.1 0 0 0 6.2 0V6.3A3.1 3.1 0 0 0 12 3.2z" fill="currentColor"/><path d="M5.8 11.4a6.2 6.2 0 0 0 12.4 0" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round"/><path d="M12 17.6v3.2" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round"/></svg>';

const AUD_ICONS = {
  play: '<svg viewBox="0 0 24 24" width="15" height="15" fill="currentColor"><path d="M8 5.4v13.2L19 12z"/></svg>',
  pause: '<svg viewBox="0 0 24 24" width="15" height="15" fill="currentColor"><rect x="7" y="5" width="3.3" height="14" rx="1.1"/><rect x="13.7" y="5" width="3.3" height="14" rx="1.1"/></svg>',
  spk: '<svg viewBox="0 0 24 24" width="16" height="16"><path d="M4 9.4h3.1L11.4 6v12L7.1 14.6H4z" fill="currentColor"/><path d="M14.6 9.2a4 4 0 0 1 0 5.6M17 7a7.4 7.4 0 0 1 0 10" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/></svg>',
  mute: '<svg viewBox="0 0 24 24" width="16" height="16"><path d="M4 9.4h3.1L11.4 6v12L7.1 14.6H4z" fill="currentColor"/><path d="M15 10.2l4 3.6M19 10.2l-4 3.6" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/></svg>',
  more: '<svg viewBox="0 0 24 24" width="16" height="16" fill="currentColor"><circle cx="12" cy="5" r="1.6"/><circle cx="12" cy="12" r="1.6"/><circle cx="12" cy="19" r="1.6"/></svg>'
};

function fmtClock(sec){
  sec = Math.max(0, Math.round(Number(sec) || 0));
  const t = Math.floor(sec / 60) + ':' + ((sec % 60) < 10 ? '0' : '') + (sec % 60);
  return EN ? t : t.replace(/[0-9]/g, d => String.fromCharCode(0x0660 + Number(d)));
}

/* one playback speed for every voice note on this phone, like a messenger should remember */
function voiceSpeed(){
  try { const v = parseFloat(localStorage.getItem('ph_vspeed') || '1'); if(v === 1.5 || v === 2) return v; } catch(e){}
  return 1;
}
function setVoiceSpeed(sp){
  try { localStorage.setItem('ph_vspeed', String(sp)); } catch(e){}
  document.querySelectorAll('audio').forEach(a => { try { a.playbackRate = sp; } catch(e){} });
}
function nextVoice(m){
  const ids = Object.keys(state.msgs).map(Number).filter(x => isFinite(x)).sort((a, b) => a - b);
  const i = ids.indexOf(Number(m.id));
  for(let j = i + 1; j < ids.length; j++){
    const n = state.msgs[ids[j]];
    if(n && n.kind === 'voice' && !n.deletedAt && n.mediaKey) return n;
  }
  return null;
}
function autoPlayVoice(m){
  const n = nextVoice(m);
  if(!n) return;
  const el = $('#msgList').querySelector('[data-id="' + n.id + '"]');
  if(!el) return;
  const bar = el.querySelector('.abar');
  const a = bar && bar._audio;
  if(!a) return;
  try {
    a.playbackRate = voiceSpeed();
    a.play().catch(() => {});
    el.scrollIntoView({block: 'nearest'});
  } catch(e){}
}

/* Signal's voice note: a round play button, the wave of the file itself, the length and the speed.
   The wave is read from the audio that was actually recorded, not drawn from nothing. */
const waveCache = new Map();
const WAVE_BARS = 34;
async function wavePeaks(m){
  const key = m.mediaKey || ('id:' + m.id);
  if(waveCache.has(key)) return waveCache.get(key);
  let peaks = null;
  try {
    const url = await mediaSrc(m.mediaKey);
    const buf = await (await fetch(url)).arrayBuffer();
    const AC = window.AudioContext || window.webkitAudioContext;
    if(!AC) throw new Error('no audio context');
    const ac = new AC();
    const audio = await ac.decodeAudioData(buf.slice(0));
    const ch = audio.getChannelData(0);
    const step = Math.max(1, Math.floor(ch.length / WAVE_BARS));
    const raw = [];
    for(let i = 0; i < WAVE_BARS; i++){
      let mx = 0;
      const from = i * step, to = Math.min(ch.length, from + step);
      for(let j = from; j < to; j++){ const v = ch[j] < 0 ? -ch[j] : ch[j]; if(v > mx) mx = v; }
      raw.push(mx);
    }
    const top = Math.max.apply(null, raw) || 1;
    peaks = raw.map(v => Math.max(0.08, Math.min(1, v / top)));
    try { ac.close(); } catch(e){}
  } catch(e){ peaks = null; }
  waveCache.set(key, peaks);
  return peaks;
}
function drawWave(cv, peaks, progress){
  const dpr = window.devicePixelRatio || 1;
  const w = cv.clientWidth || 200, h = cv.clientHeight || 40;
  if(cv.width !== Math.round(w * dpr) || cv.height !== Math.round(h * dpr)){
    cv.width = Math.round(w * dpr); cv.height = Math.round(h * dpr);
  }
  const g = cv.getContext('2d');
  if(!g) return;
  g.setTransform(dpr, 0, 0, dpr, 0, 0);
  g.clearRect(0, 0, w, h);
  const n = peaks.length;
  const gap = 2;
  const bw = Math.max(1.6, (w - gap * (n - 1)) / n);
  const mid = h / 2;
  const dark = document.documentElement.getAttribute('data-theme') === 'dark';
  for(let i = 0; i < n; i++){
    const bh = Math.max(2.5, peaks[i] * (h - 6));
    const x = i * (bw + gap);
    const done = (i + 0.5) / n <= progress;
    g.fillStyle = done ? (dark ? '#8FB4FF' : '#2C6BED') : (dark ? 'rgba(255,255,255,.42)' : 'rgba(44,107,237,.38)');
    const y = mid - bh / 2;
    const r = Math.min(bw / 2, 2);
    g.beginPath();
    if(g.roundRect) g.roundRect(x, y, bw, bh, r); else g.rect(x, y, bw, bh);
    g.fill();
  }
}
function audioBar(m, opts){
  opts = opts || {};
  const wrap = document.createElement('div');
  wrap.className = 'abar' + (opts.flat ? ' flat' : '');
  wrap.dir = 'ltr';
  const audio = document.createElement('audio');
  audio.preload = 'metadata';
  try { audio.playbackRate = voiceSpeed(); } catch(e){}
  mediaSrc(m.mediaKey).then(u => { audio.src = u; });
  wrap._audio = audio;

  const play = document.createElement('button');
  play.type = 'button'; play.className = 'abtn aplay'; play.innerHTML = AUD_ICONS.play;
  const wave = document.createElement('canvas'); wave.className = 'awave';
  const meta = document.createElement('div'); meta.className = 'ameta';
  const time = document.createElement('span'); time.className = 'atime';
  const spd = document.createElement('span'); spd.className = 'aspd';
  meta.appendChild(time); meta.appendChild(spd);
  const col = document.createElement('div'); col.className = 'acol';
  col.appendChild(wave); col.appendChild(meta);
  const more = document.createElement('button');
  more.type = 'button'; more.className = 'abtn amore'; more.innerHTML = AUD_ICONS.more;

  let peaks = null;
  const paintWave = () => {
    const d = dur();
    const pr = d ? Math.min(1, (audio.currentTime || 0) / d) : 0;
    if(peaks) drawWave(wave, peaks, pr);
  };
  const dur = () => (isFinite(audio.duration) && audio.duration > 0) ? audio.duration : (m.durationMs ? m.durationMs / 1000 : 0);
  const paintMeta = () => {
    const rate = audio.playbackRate || 1;
    /* at rest the length of the note, while it plays what is left of it — the way a messenger shows it */
    const left = Math.max(0, dur() - (audio.currentTime || 0));
    time.textContent = fmtClock(audio.paused && !audio.currentTime ? dur() : left);
    spd.textContent = rate !== 1 ? ' · ' + rate + '\u00D7' : '';
  };
  paintMeta();
  wavePeaks(m).then(p => { peaks = p; paintWave(); });

  play.addEventListener('click', e => {
    e.stopPropagation();
    if(audio.paused){
      document.querySelectorAll('audio').forEach(a => { if(a !== audio) a.pause(); });
      audio.play().catch(() => toast(L('تعذّر التشغيل','Could not play')));
    } else audio.pause();
  });
  audio.addEventListener('play', () => { play.innerHTML = AUD_ICONS.pause; paintMeta(); });
  audio.addEventListener('pause', () => { play.innerHTML = AUD_ICONS.play; paintMeta(); });
  audio.addEventListener('timeupdate', () => { paintWave(); paintMeta(); });
  audio.addEventListener('loadedmetadata', () => { paintWave(); paintMeta(); });
  audio.addEventListener('ended', () => {
    play.innerHTML = AUD_ICONS.play;
    try { audio.currentTime = 0; } catch(e){}
    paintWave(); paintMeta();
    autoPlayVoice(m);
  });
  const seek = ev => {
    const r = wave.getBoundingClientRect();
    const x = (ev.touches ? ev.touches[0].clientX : ev.clientX) - r.left;
    const ratio = Math.min(1, Math.max(0, x / Math.max(1, r.width)));
    const d = dur();
    if(d){ try { audio.currentTime = ratio * d; } catch(e){} paintWave(); paintMeta(); }
  };
  let dragging = false;
  wave.addEventListener('pointerdown', ev => { dragging = true; try { wave.setPointerCapture(ev.pointerId); } catch(e){} seek(ev); ev.stopPropagation(); });
  wave.addEventListener('pointermove', ev => { if(dragging){ seek(ev); ev.stopPropagation(); } });
  wave.addEventListener('pointerup', ev => { dragging = false; ev.stopPropagation(); });
  wave.addEventListener('pointercancel', () => { dragging = false; });
  window.addEventListener('resize', paintWave);
  more.addEventListener('click', e => { e.stopPropagation(); openAudioMenu(more, audio, m); });

  wrap.appendChild(play); wrap.appendChild(col); wrap.appendChild(more); wrap.appendChild(audio);
  setTimeout(paintWave, 60);
  return wrap;
}


function closeAudioMenu(){ const m = document.getElementById('audioMenu'); if(m) m.remove(); }

function openAudioMenu(anchor, audio, m){
  closeAudioMenu();
  const menu = document.createElement('div');
  menu.className = 'amenu'; menu.id = 'audioMenu';
  [1, 1.5, 2].forEach(sp => {
    const b = document.createElement('button');
    b.type = 'button';
    b.className = 'amenuitem' + (Math.abs((audio.playbackRate || 1) - sp) < 0.01 ? ' on' : '');
    b.textContent = L('سرعة ', 'Speed ') + (sp === 1 ? '1×' : sp + '×');
    b.addEventListener('click', ev => { ev.stopPropagation(); setVoiceSpeed(sp); closeAudioMenu(); });
    menu.appendChild(b);
  });
  if(m && m.mediaKey){
    const sv = document.createElement('button');
    sv.type = 'button'; sv.className = 'amenuitem';
    sv.textContent = L('حفظ الصوت','Save voice note');
    sv.addEventListener('click', ev => { ev.stopPropagation(); closeAudioMenu(); saveMediaItem(m); });
    menu.appendChild(sv);
  }
  if(m && m.id && !m.local){
    const mk = (label, scope) => {
      const b = document.createElement('button');
      b.type = 'button'; b.className = 'amenuitem danger'; b.textContent = label;
      b.addEventListener('click', async ev => {
        ev.stopPropagation(); closeAudioMenu();
        try { await api('/api/msg/delete', {method:'POST', json:true, body:{id:m.id, scope:scope}}); removeMsg(m.id); await mediaDropForMessage(m); }
        catch(e){ toast(L('تعذّر الحذف','Could not delete')); }
      });
      return b;
    };
    menu.appendChild(mk(L('حذف من عندي','Delete for me'), 'me'));
    if(m.mine) menu.appendChild(mk(L('حذف للجميع','Delete for everyone'), 'all'));
  }
  document.body.appendChild(menu);
  const r = anchor.getBoundingClientRect();
  const w = menu.offsetWidth || 170;
  let left = r.right - w;
  left = Math.max(8, Math.min(left, window.innerWidth - w - 8));
  menu.style.left = left + 'px';
  const mh = menu.offsetHeight;
  let top = r.bottom + 6;
  if(top + mh > window.innerHeight - 8) top = r.top - mh - 6;
  menu.style.top = Math.max(8, top) + 'px';
  setTimeout(() => document.addEventListener('click', closeAudioMenu, {once:true}), 0);
}

/* ---------- attachment cards (file / poll / contact / location) ---------- */
const FILE_SVG = '<svg viewBox="0 0 24 24" width="21" height="21" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M14 3.5H7.5A2.5 2.5 0 0 0 5 6v12a2.5 2.5 0 0 0 2.5 2.5h9A2.5 2.5 0 0 0 19 18V8.5z"/><path d="M14 3.5V8.5H19"/></svg>';
const PIN_SVG = '<svg viewBox="0 0 24 24" width="19" height="19" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 21s6.5-6.1 6.5-11a6.5 6.5 0 1 0-13 0C5.5 14.9 12 21 12 21z"/><circle cx="12" cy="10" r="2.4"/></svg>';
const pollSel = {};   /* msg id -> the options this phone picked (survives list refreshes) */
function pollData(m){ try { const p = JSON.parse(m.body || '{}'); return {q: String(p.q || ''), o: Array.isArray(p.o) ? p.o : [], multi: !!p.multi}; } catch(e){ return {q:'', o:[], multi:false}; } }
function contactData(m){ try { const c = JSON.parse(m.body || '{}'); return {n: String(c.n || ''), p: String(c.p || '')}; } catch(e){ return {n:'', p:''}; } }
function locData(m){ try { const l = JSON.parse(m.body || '{}'); return {lat:Number(l.lat), lng:Number(l.lng), acc:Number(l.acc) || 0}; } catch(e){ return {lat:NaN, lng:NaN, acc:0}; } }

function fileNode(m){
  const box = document.createElement('div'); box.className = 'mfile';
  const ic = document.createElement('div'); ic.className = 'fico'; ic.innerHTML = FILE_SVG; box.appendChild(ic);
  const meta = document.createElement('div'); meta.className = 'fmeta';
  const nm = document.createElement('span'); nm.className = 'fname'; nm.textContent = m.body || L('ملف','File'); meta.appendChild(nm);
  const sz = document.createElement('span'); sz.className = 'fsize'; sz.textContent = fmtBytes(m.mediaSize) || L('اضغط للتحميل','Tap to open'); meta.appendChild(sz);
  box.appendChild(meta);
  box.addEventListener('click', () => { if(m.mediaKey) window.open(mediaUrl(m.mediaKey), '_blank'); });
  return box;
}

function pollNode(m){
  const wrap = document.createElement('div'); wrap.className = 'mpoll';
  const p = pollData(m);
  const q = document.createElement('div'); q.className = 'pq'; q.textContent = p.q; wrap.appendChild(q);
  const multi = !!p.multi;
  const btns = [];
  const metas = [];
  let votes = Array.isArray(m.votes) && m.votes.length === p.o.length ? m.votes.slice() : new Array(p.o.length).fill(0);
  let mine = Array.isArray(pollSel[m.id]) ? pollSel[m.id].slice()
    : (Array.isArray(m.myVotes) ? m.myVotes.slice() : (typeof m.myVote === 'number' && m.myVote >= 0 ? [m.myVote] : []));
  const meta = document.createElement('div'); meta.className = 'pmeta';

  function paint(){
    const total = votes.reduce((a, b) => a + b, 0);
    p.o.forEach((opt, i) => {
      const b = btns[i];
      if(!b) return;
      const on = mine.indexOf(i) >= 0;
      b.classList.toggle('on', on);
      const bar = b.querySelector('.bar');
      if(bar) bar.style.width = (total ? Math.round(votes[i] * 100 / total) : 0) + '%';
      const chk = b.querySelector('.pchk');
      if(chk) chk.textContent = on ? '✓' : '';
      const cnt = b.querySelector('.pcnt');
      if(cnt) cnt.textContent = String(votes[i] || 0);
    });
    meta.textContent = (total ? L(total + ' صوت', total + (total === 1 ? ' vote' : ' votes')) : L('لا أصوات بعد','No votes yet'))
      + (multi ? ' · ' + L('اختيار متعدد','multiple choice') : '');
    m.votes = votes.slice();
    m.myVotes = mine.slice();
    m.myVote = mine.length ? mine[0] : -1;
    pollSel[m.id] = mine.slice();
  }

  p.o.forEach((opt, i) => {
    const b = document.createElement('button'); b.className = 'popt';
    const bar = document.createElement('i'); bar.className = 'bar'; b.appendChild(bar);
    const sp = document.createElement('span');
    const left = document.createElement('em'); left.style.fontStyle = 'normal'; left.style.display = 'flex'; left.style.alignItems = 'center'; left.style.gap = '.45em'; left.style.minWidth = '0';
    if(multi){ const c = document.createElement('i'); c.className = 'pchk'; left.appendChild(c); }
    const t = document.createElement('i'); t.style.fontStyle = 'normal'; t.textContent = opt; left.appendChild(t);
    const r = document.createElement('b'); r.className = 'pcnt'; r.style.fontWeight = '600';
    sp.appendChild(left); sp.appendChild(r); b.appendChild(sp);
    b.addEventListener('click', async ev => {
      ev.stopPropagation();
      if(m.local || m.pending || m.deletedAt) return;
      const base = mine.slice();
      let next;
      if(multi){
        next = base;
        const at = next.indexOf(i);
        if(at >= 0) next.splice(at, 1); else next.push(i);
      } else {
        next = [i];
      }
      const before = mine.slice();
      mine = next.slice(); paint();          /* optimistic, then corrected by the server */
      try {
        const r2 = await api('/api/vote', {method: 'POST', json: true, body: {id: m.id, opts: next}});
        votes = Array.isArray(r2.votes) ? r2.votes.slice() : votes;
        mine = Array.isArray(r2.myVotes) ? r2.myVotes.slice() : next;
        paint();
      } catch(e){
        mine = before; paint();
        toast(L('تعذّر التصويت','Could not vote'));
      }
    });
    btns.push(b);
    wrap.appendChild(b);
  });
  wrap.appendChild(meta);
  paint();
  return wrap;
}

function contactNode(m){
  const c = contactData(m);
  const box = document.createElement('div'); box.className = 'mcontact';
  const av = document.createElement('div'); av.className = 'cav'; av.textContent = (c.n || '?').trim().charAt(0).toUpperCase(); box.appendChild(av);
  const meta = document.createElement('div'); meta.className = 'cmeta';
  const nm = document.createElement('span'); nm.className = 'cname'; nm.textContent = c.n || L('جهة اتصال','Contact'); meta.appendChild(nm);
  const ph = document.createElement('span'); ph.className = 'cnum'; ph.textContent = c.p; meta.appendChild(ph);
  box.appendChild(meta);
  box.addEventListener('click', () => { if(c.p) openExternal('tel:' + c.p.replace(/[^\d+]/g, '')); });
  return box;
}

function locationNode(m){
  const l = locData(m);
  const box = document.createElement('div'); box.className = 'mloc';
  const head = document.createElement('div'); head.className = 'lhead';
  const pin = document.createElement('div'); pin.className = 'lpin'; pin.innerHTML = PIN_SVG; head.appendChild(pin);
  const t = document.createElement('span'); t.textContent = L('الموقع الحالي','Current location'); head.appendChild(t);
  box.appendChild(head);
  if(isFinite(l.lat) && isFinite(l.lng)){
    const co = document.createElement('div'); co.className = 'lco';
    co.textContent = l.lat.toFixed(5) + ', ' + l.lng.toFixed(5) + (l.acc ? '  ±' + Math.round(l.acc) + 'm' : '');
    box.appendChild(co);
    box.addEventListener('click', () => {
      try { window.open('https://maps.google.com/?q=' + l.lat + ',' + l.lng, '_blank'); } catch(e){}
    });
  }
  return box;
}

/* a link in a message opens in the app that owns it: YouTube in YouTube, a map pin in Maps,
   anything else in the browser. On the phone that goes through Android's own intent chooser;
   in a plain browser it is a new tab. */
function openExternal(url){
  const u = String(url || '').trim();
  if(!u) return false;
  const b = nativeBridge();
  if(b && typeof b.openUrl === 'function'){
    try { phIntentStart(); if(b.openUrl(u)) return true; } catch(e){}
  }
  try { window.open(u, '_blank'); return true; } catch(e){}
  return false;
}
const URL_RE = /((?:https?:\/\/|www\.)[^\s<>"'\u0600-\u06FF]+)/gi;
/* the text of a bubble, with every link turned into something he can press */
function linkifyInto(el, text){
  const s = String(text == null ? '' : text);
  URL_RE.lastIndex = 0;
  let last = 0, m;
  while((m = URL_RE.exec(s))){
    if(m.index > last) el.appendChild(document.createTextNode(s.slice(last, m.index)));
    const raw = m[0];
    const url = raw.indexOf('://') > 0 ? raw : ('https://' + raw);
    const a = document.createElement('span');
    a.className = 'lnk';
    a.textContent = raw;
    a.setAttribute('dir', 'ltr');
    a.addEventListener('click', ev => { ev.stopPropagation(); ev.preventDefault(); openExternal(url); });
    el.appendChild(a);
    last = m.index + raw.length;
  }
  if(last < s.length) el.appendChild(document.createTextNode(s.slice(last)));
}
function mediaPlaceholder(m, label){
  const b = document.createElement('button');
  b.type = 'button';
  b.className = 'mediaph';
  b.innerHTML = '<svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3v11M8 11l4 4 4-4"/><path d="M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2"/></svg>';
  const sp = document.createElement('span');
  sp.textContent = label + (m.mediaSize ? ' · ' + fmtBytes(m.mediaSize) : '') + ' — ' + L('اضغط للتحميل', 'tap to download');
  b.appendChild(sp);
  b.addEventListener('click', e => {
    e.stopPropagation();
    forcedLoad.add(m.id);
    const host = b.parentNode;
    if(host) fillMsg(host, m);
    /* a video opens full screen, the way a picture does: a 176px-wide player inside a bubble is
       not a player anyone can use, and it was what a tapped clip used to get */
    if(m.kind === 'video') setTimeout(() => { try { openViewer(m); } catch(err){} }, 0);
  });
  return b;
}
/* their bubble shows a still of the clip, not a player: MediaUtil.getVideoThumbnail takes a frame
   with the platform's own decoder (app/.../util/MediaUtil.java:496-555) and the bubble draws it with
   their play glyph on top. here the frame is taken the same way - the browser's own decoder, off
   screen, one seek, one canvas - and what goes in the bubble is an image. */
const vidPosters = new Map();
const stillWaiters = {};
window.__phStill = function(tag, url){
  const f = stillWaiters[tag];
  if(!f) return;
  delete stillWaiters[tag];
  f(url || '');
};
/* the shell takes the frame with their own two calls when the build has the bridge, and the page
   falls back to its own decode only when it does not */
function videoStillNative(key, atMs){
  return new Promise(resolve => {
    const br = window.PhoneHealthBridge;
    if(!br || typeof br.videoStill !== 'function'){ resolve(''); return; }
    const tag = 'st' + Math.random().toString(36).slice(2, 8);
    stillWaiters[tag] = resolve;
    try { br.videoStill(mediaUrl(key), atMs == null ? 100 : atMs, 720, tag); }
    catch(e){ delete stillWaiters[tag]; resolve(''); }
    setTimeout(() => { if(stillWaiters[tag]){ delete stillWaiters[tag]; resolve(''); } }, 15000);
  });
}
function videoPoster(m, atMs){
  const base = m && m.mediaKey;
  if(!base) return Promise.resolve('');
  const at = atMs == null ? 100 : atMs;
  const key = base + '@' + at;
  if(vidPosters.has(key)) return vidPosters.get(key);
  /* the page draws the still from the decrypted file; the native decoder was being handed the
     sealed bytes, which is why a clip's tile showed a fragment of text instead of a picture */
  const p = videoPosterCanvas(base, at).then(url => {
    if(url){ vidPosters.set(key, Promise.resolve(url)); return url; }
    return videoStillNative(base, at);
  });
  vidPosters.set(key, p);
  return p;
}
function videoPosterCanvas(key, atMs){
  const p = new Promise(resolve => {
    let done = false;
    const finish = url => { if(done) return; done = true; resolve(url || ''); };
    const v = document.createElement('video');
    v.muted = true; v.playsInline = true; v.preload = 'auto'; v.crossOrigin = 'anonymous';
    const to = setTimeout(() => finish(''), 8000);
    v.addEventListener('loadeddata', () => {
      const want = (atMs == null ? 100 : atMs) / 1000;
      try { v.currentTime = Math.min(want, Math.max(0, (v.duration || 1) - 0.05)); } catch(e){ finish(''); }
    });
    v.addEventListener('seeked', () => {
      try {
        const w = v.videoWidth, h = v.videoHeight;
        if(!w || !h){ clearTimeout(to); finish(''); return; }
        const max = 720, k = Math.min(1, max / Math.max(w, h));
        const cv = document.createElement('canvas');
        cv.width = Math.round(w * k); cv.height = Math.round(h * k);
        cv.getContext('2d').drawImage(v, 0, 0, cv.width, cv.height);
        clearTimeout(to);
        finish(cv.toDataURL('image/jpeg', 0.82));
      } catch(e){ clearTimeout(to); finish(''); }
    });
    v.addEventListener('error', () => { clearTimeout(to); finish(''); });
    mediaSrc(key).then(u => { if(u) v.src = u; else { clearTimeout(to); finish(''); } })
      .catch(() => { clearTimeout(to); finish(''); });
  });
  return p;
}

/* the rows this session is still filling in: added when the row is created, dropped when the file
   has landed or the attempt failed. the bubble's pending ring reads this and nothing else. */
const sendingIds = new Set();
function fillMsg(el, m){
  el.innerHTML = '';
  el.classList.remove('deleted');
  const q = m.reply || (m.replyTo ? state.msgs[m.replyTo] : null);
  if(m.replyTo && !m.deletedAt) el.appendChild(quoteNode(q || {id: m.replyTo, deleted: true}));
  if(m.fwd && !m.deletedAt){
    const fw = document.createElement('div');
    fw.className = 'fwd';
    fw.textContent = L('محوّل','Forwarded');
    el.appendChild(fw);
  }
  if(m.kind === 'text'){
    const s = document.createElement('span'); linkifyInto(s, m.body || ''); s.setAttribute('dir', 'auto'); el.appendChild(s);
  } else if(m.kind === 'image'){
    if(!m.mediaKey && sendingIds.has(m.id)){
      /* the row is here, the file is still going up: Signal draws the transfer on the bubble itself
         (TransferControls.kt, the progress ring on the message) */
      const w = document.createElement('div'); w.className = 'mpend';
      w.innerHTML = '<span class="pring spin"></span>' + L('بيتبعت…','Sending…');
      el.appendChild(w);
    } else if(!m.mediaKey){
      /* a row this session is not sending, with no file on it: a placeholder, never a sending state */
      el.appendChild(mediaPlaceholder(m, L('صورة', 'Photo')));
    } else if(!autoMediaOn() && !forcedLoad.has(m.id) && !mediaBlobs.has(m.mediaKey)){
      el.appendChild(mediaPlaceholder(m, L('صورة', 'Photo')));
    } else {
      const img = document.createElement('img'); img.loading = 'lazy'; img.alt = '';
      mediaSrc(m.mediaKey).then(u => { img.src = u; });
      img.addEventListener('click', () => openViewer(m));
      el.appendChild(img);
    }
  } else if(m.kind === 'video'){
    if(!m.mediaKey && sendingIds.has(m.id)){
      const w = document.createElement('div'); w.className = 'mpend';
      w.innerHTML = '<span class="pring spin"></span>' + L('بيتبعت…','Sending…');
      el.appendChild(w);
    } else if(!m.mediaKey){
      el.appendChild(mediaPlaceholder(m, L('فيديو', 'Video')));
    } else if(!autoMediaOn() && !forcedLoad.has(m.id) && !mediaBlobs.has(m.mediaKey)){
      el.appendChild(mediaPlaceholder(m, L('فيديو', 'Video')));
      el.appendChild(document.createTextNode(''));
    } else {
    /* the bubble is a still with their play glyph on it - no video element, so there is no player
       and no chrome to strip. the tap opens the clip in the player we ported from theirs. */
    const thumb = document.createElement('div'); thumb.className = 'vthumb';
    const img = document.createElement('img'); img.alt = ''; img.decoding = 'async';
    thumb.appendChild(img);
    const badge = document.createElement('button');
    badge.type = 'button'; badge.className = 'vbadge'; badge.setAttribute('aria-label', L('تشغيل','Play'));
    badge.innerHTML = '<svg viewBox="0 0 24 24" width="24" height="24" fill="currentColor" aria-hidden="true"><path d="M20.93 13.51c1.15-0.68 1.15-2.34 0-3.02L7.76 2.72C6.6 2.03 5.12 2.88 5.12 4.23v15.54c0 1.35 1.48 2.2 2.64 1.51l13.17-7.77Z"/></svg>';
    thumb.appendChild(badge);
    videoPoster(m).then(url => { if(url) img.src = url; else { img.style.width = '200px'; img.style.height = '140px'; img.style.background = '#111'; } });
    thumb.addEventListener('click', () => { try { vpOpenView(m); } catch(e){} });
    el.appendChild(thumb);
    }
  }
  if((m.kind === 'image' || m.kind === 'video') && m.body){
    const cap = document.createElement('span'); cap.className = 'mcap'; cap.textContent = m.body; cap.setAttribute('dir', 'auto');
    el.appendChild(cap);
  } else if(m.kind === 'voice'){
    el.appendChild(audioBar(m));
  } else if(m.kind === 'file'){
    el.appendChild(fileNode(m));
  } else if(m.kind === 'poll'){
    el.appendChild(pollNode(m));
  } else if(m.kind === 'contact'){
    el.appendChild(contactNode(m));
  } else if(m.kind === 'location'){
    el.appendChild(locationNode(m));
  }
  const t = document.createElement('span');
  t.className = 't';
  if(m.kind === 'voice'){
    const vm = document.createElement('span');
    vm.className = 'vmic'; vm.innerHTML = MIC_SVG;
    t.appendChild(vm);
  }
  if(m.editedAt && !m.deletedAt){
    const ed = document.createElement('i'); ed.className = 'ed'; ed.textContent = L('تم التعديل','Edited'); t.appendChild(ed);
  }
  const tt = document.createElement('span');
  tt.textContent = new Date(m.createdAt || Date.now()).toLocaleTimeString(LOCALE, {hour:'2-digit', minute:'2-digit', hour12: true});
  t.appendChild(tt);
/* Signal's delivery-status drawables, used as they are: a single tick for sent, two overlapping
   ticks for delivered, the same pair tinted for read (core/ui/src/main/res/drawable/
   symbol_messagestatus_sent_24.xml, symbol_messagestatus_delivered_24.xml,
   symbol_messagestatus_read_24.xml). No circle, no redraw. */
const TICK_SVG = {
  /* two sets, and the theme picks one. blue is Signal exactly as it draws it: symbol_messagestatus_sent_24
     (one check in a ring) and _delivered_24 (two checks, each in a ring), pathData untouched.
     green is the plain pair he asked for on 21 dec: one check, two overlapping checks, no ring. */
  oneRing: '<svg viewBox="0 0 12 12" width="12" height="12" fill="currentColor" aria-hidden="true"><path d="M8.46 4.3c0.17-0.26 0.1-0.6-0.16-0.76-0.26-0.17-0.6-0.1-0.76 0.16L5.22 7.3 4.19 5.92c-0.18-0.24-0.53-0.3-0.77-0.11-0.24 0.18-0.3 0.53-0.11 0.77l1.5 2c0.1 0.14 0.28 0.23 0.46 0.22 0.18 0 0.34-0.1 0.44-0.25L8.46 4.3Z"/><path d="M6 0C2.69 0 0 2.69 0 6s2.69 6 6 6 6-2.69 6-6-2.69-6-6-6ZM1.1 6c0-2.7 2.2-4.9 4.9-4.9s4.9 2.2 4.9 4.9-2.2 4.9-4.9 4.9S1.1 8.7 1.1 6Z"/></svg>',
  twoRing: '<svg viewBox="0 0 24 12" width="24" height="12" fill="currentColor" aria-hidden="true"><path d="M6 0c0.67 0 1.32 0.11 1.92 0.31-0.36 0.26-0.7 0.55-1 0.88C6.62 1.13 6.32 1.1 6 1.1 3.3 1.1 1.1 3.3 1.1 6s2.2 4.9 4.9 4.9c0.31 0 0.62-0.03 0.92-0.09 0.3 0.33 0.64 0.62 1 0.88C7.32 11.89 6.67 12 6 12c-3.31 0-6-2.69-6-6s2.69-6 6-6Z"/><path d="M4.19 5.92l0.9 1.2c0.09 0.55 0.24 1.09 0.46 1.6C5.46 8.76 5.37 8.8 5.27 8.8c-0.18 0-0.35-0.08-0.46-0.22l-1.5-2C3.13 6.34 3.18 5.99 3.42 5.81c0.24-0.18 0.59-0.13 0.77 0.11Z"/><g transform="translate(6 0)"><path d="M14.3 3.54c0.25 0.16 0.33 0.5 0.16 0.76l-2.75 4.25c-0.1 0.15-0.26 0.24-0.44 0.25-0.18 0-0.35-0.08-0.46-0.22l-1.5-2C9.13 6.34 9.18 5.99 9.42 5.81c0.24-0.18 0.59-0.13 0.77 0.11l1.03 1.37 2.32-3.59c0.16-0.25 0.5-0.33 0.76-0.16Z"/><path d="M6 6c0-3.31 2.69-6 6-6s6 2.69 6 6-2.69 6-6 6-6-2.69-6-6Zm6-4.9C9.3 1.1 7.1 3.3 7.1 6s2.2 4.9 4.9 4.9 4.9-2.2 4.9-4.9-2.2-4.9-4.9-4.9Z"/></g></svg>',
  /* green: the three glyphs cut straight out of his own pictures (21 dec) - one grey check,
     two overlapping grey checks, two overlapping blue checks - kept as masks so the shape,
     stroke weight and spacing are his pixels, and only the colour is set by the theme. */
  /* their read glyph, verbatim from symbol_messagestatus_read_24.xml (18x12dp): the same pair of
     circles as delivered, but the circles are filled, which is what makes read look different
     from delivered. without it the two states drew the identical pair. */
  readRing: '<svg viewBox="0 0 18 12" width="18" height="12" fill="currentColor" fill-rule="evenodd" aria-hidden="true"><path d="M6 0.25c0.69 0 1.35 0.12 1.96 0.34C6.3 1.82 5.25 3.8 5.25 6c0 0.37 0.03 0.74 0.09 1.1L5.22 7.29 4.19 5.92c-0.18-0.24-0.53-0.3-0.77-0.11-0.24 0.18-0.3 0.53-0.11 0.77l1.5 2c0.1 0.14 0.28 0.23 0.46 0.22 0.18 0 0.34-0.1 0.44-0.25L5.73 8.5c0.47 1.16 1.25 2.16 2.23 2.9-0.61 0.22-1.27 0.34-1.96 0.34-3.18 0-5.75-2.57-5.75-5.75S2.82 0.25 6 0.25Z"/><path d="M12 0.25C8.82 0.25 6.25 2.82 6.25 6s2.57 5.75 5.75 5.75S17.75 9.18 17.75 6 15.18 0.25 12 0.25Zm2.3 3.29c0.25 0.16 0.33 0.5 0.16 0.76l-2.75 4.25c-0.1 0.15-0.26 0.24-0.44 0.25-0.18 0-0.35-0.08-0.46-0.22l-1.5-2C9.13 6.34 9.18 5.99 9.42 5.81c0.24-0.18 0.59-0.13 0.77 0.11l1.03 1.37 2.32-3.59c0.16-0.25 0.5-0.33 0.76-0.16Z"/></svg>',
  /* their pending glyph, verbatim from symbol_messagestatus_sending_24.xml (12x12dp): the ring of
     dashes DeliveryStatusView.setPending draws while a message is on its way. we were showing a
     plain circle character there, which is ours, not theirs. */
  sendingRing: '<svg viewBox="0 0 12 12" width="12" height="12" fill="currentColor" aria-hidden="true"><path d="M6.19 1.1H5.8c-0.3 0.02-0.56-0.22-0.57-0.53C5.23 0.27 5.47 0.02 5.77 0h0.46c0.3 0.02 0.54 0.27 0.53 0.58-0.01 0.3-0.27 0.54-0.57 0.52Z"/><path d="M8.06 0.92C8.2 0.65 8.53 0.55 8.8 0.7l0.4 0.23c0.25 0.17 0.33 0.5 0.17 0.76s-0.5 0.34-0.76 0.17C8.51 1.8 8.4 1.72 8.3 1.67 8.02 1.52 7.9 1.19 8.06 0.92Z"/><path d="M3.95 0.92C4.09 1.2 3.98 1.52 3.7 1.67L3.4 1.85c-0.26 0.17-0.6 0.09-0.76-0.17-0.16-0.26-0.08-0.6 0.17-0.76L3.2 0.7c0.27-0.14 0.6-0.04 0.75 0.23Z"/><path d="M10.32 2.63c0.26-0.16 0.6-0.08 0.76 0.17l0.23 0.4c0.14 0.27 0.04 0.6-0.23 0.75-0.27 0.14-0.6 0.03-0.75-0.24L10.15 3.4c-0.17-0.26-0.09-0.6 0.17-0.76Z"/><path d="M1.68 2.63c0.26 0.16 0.34 0.5 0.17 0.76C1.8 3.49 1.72 3.6 1.67 3.72 1.52 3.98 1.19 4.09 0.92 3.94 0.65 3.8 0.55 3.47 0.7 3.2l0.23-0.4c0.17-0.25 0.5-0.33 0.76-0.17Z"/><path d="M0.58 5.24c0.3 0.01 0.54 0.27 0.52 0.57V6.2c0.02 0.3-0.22 0.56-0.52 0.57C0.28 6.77 0.02 6.53 0 6.23V5.77c0.02-0.3 0.27-0.54 0.58-0.53Z"/><path d="M11.43 5.24c0.3-0.01 0.55 0.23 0.57 0.53v0.46c-0.02 0.3-0.27 0.54-0.58 0.53-0.3-0.01-0.54-0.27-0.52-0.57V5.8c-0.02-0.3 0.22-0.56 0.53-0.57Z"/><path d="M0.92 8.05C1.2 7.91 1.52 8.02 1.67 8.3L1.85 8.6c0.17 0.26 0.09 0.6-0.17 0.76-0.26 0.16-0.6 0.08-0.76-0.17L0.7 8.8C0.55 8.53 0.65 8.2 0.92 8.05Z"/><path d="M11.08 8.06c0.27 0.14 0.37 0.47 0.23 0.74l-0.23 0.4c-0.17 0.25-0.5 0.33-0.76 0.17s-0.34-0.5-0.17-0.76c0.06-0.1 0.13-0.21 0.18-0.33 0.15-0.26 0.48-0.37 0.75-0.22Z"/><path d="M2.63 10.32c0.16-0.26 0.5-0.34 0.76-0.17 0.1 0.06 0.21 0.13 0.33 0.18 0.26 0.15 0.37 0.48 0.23 0.75-0.15 0.27-0.48 0.37-0.75 0.23l-0.4-0.23c-0.25-0.17-0.33-0.5-0.17-0.76Z"/><path d="M9.37 10.32c0.16 0.26 0.08 0.6-0.17 0.76L8.8 11.3c-0.27 0.14-0.6 0.04-0.75-0.23-0.14-0.27-0.03-0.6 0.24-0.75l0.32-0.18c0.26-0.17 0.6-0.09 0.76 0.17Z"/><path d="M5.24 11.42c0.01-0.3 0.27-0.54 0.57-0.52H6.2c0.3-0.02 0.56 0.22 0.57 0.53 0.01 0.3-0.23 0.55-0.53 0.57H5.77c-0.3-0.02-0.54-0.27-0.53-0.58Z"/></svg>',
  /* plain ticks, side by side, no rings: the same check as the sent glyph, the second one shifted
     right, so the pair is two ticks at one spacing and nothing else. */
  oneFlat: '<svg viewBox="0 0 14 12" width="14" height="12" fill="currentColor" aria-hidden="true"><path d="M10.46 3.3c0.17-0.26 0.1-0.6-0.16-0.76-0.26-0.17-0.6-0.1-0.76 0.16L7.22 6.3 6.19 4.92c-0.18-0.24-0.53-0.3-0.77-0.11-0.24 0.18-0.3 0.53-0.11 0.77l1.5 2c0.1 0.14 0.28 0.23 0.46 0.22 0.18 0 0.34-0.1 0.44-0.25L10.46 3.3Z"/></svg>',
  twoFlat: '<svg viewBox="0 0 22 12" width="22" height="12" fill="currentColor" aria-hidden="true"><path d="M8.46 3.3c0.17-0.26 0.1-0.6-0.16-0.76-0.26-0.17-0.6-0.1-0.76 0.16L5.22 6.3 4.19 4.92c-0.18-0.24-0.53-0.3-0.77-0.11-0.24 0.18-0.3 0.53-0.11 0.77l1.5 2c0.1 0.14 0.28 0.23 0.46 0.22 0.18 0 0.34-0.1 0.44-0.25L8.46 3.3Z"/><path d="M18.46 3.3c0.17-0.26 0.1-0.6-0.16-0.76-0.26-0.17-0.6-0.1-0.76 0.16L15.22 6.3l-1.03-1.38c-0.18-0.24-0.53-0.3-0.77-0.11-0.24 0.18-0.3 0.53-0.11 0.77l1.5 2c0.1 0.14 0.28 0.23 0.46 0.22 0.18 0 0.34-0.1 0.44-0.25L18.46 3.3Z"/></svg>',
  onePlain: '<i class="tkm one"></i>',
  twoPlain: '<i class="tkm two"></i>',
};
  /* a picture or a clip of mine whose file has not landed yet is still on its way, whatever the row
     says: without this the keyless row drew a sent tick next to the word "Sending...", which is the
     one combination that cannot be true (Signal draws the pending ring for an unfilled attachment) */
  /* pending is a client-side state for a row this session is still sending, never a guess made from
     a missing key: a row the server has finished with must not wear the ring because this phone has
     not caught up yet */
  const mediaWaiting = !m.mediaKey && m.mine && !m.deletedAt && (m.kind === 'image' || m.kind === 'video') && sendingIds.has(m.id);
  if(m.failed){ const k = document.createElement('span'); k.className = 'ticks fail'; k.textContent = '!'; t.appendChild(k); }
  else if(m.pending || mediaWaiting){
    /* their sending ring, turning like theirs does (DeliveryStatusView.startRotation) */
    const k = document.createElement('span');
    k.className = 'tick pend';
    /* the ring is theirs (DeliveryStatusView.startRotation): one shape, whatever the chat colour */
    k.innerHTML = '<span class="tk-a spin">' + TICK_SVG.sendingRing + '</span>';
    k.setAttribute('role','img');
    k.setAttribute('aria-label', L('بيتبعت','Sending'));
    t.appendChild(k);
  }
  else if(m.mine && !m.deletedAt){
    /* two shapes only, Signal's own: one tick for sent, the overlapping pair for delivered.
       A read message keeps the pair — Signal's read glyph is a check inside a circle, and he
       does not want a circle on the bubble, so that shape is not used at all. */
    /* three states, three of their drawables: symbol_messagestatus_sent_24 (12x12, one ring),
       _delivered_24 (18x12, two hollow rings) and _read_24 (18x12, the same pair filled). the
       filled pair is the only thing that tells read from delivered in their app, and we were
       drawing the delivered glyph for both. */
    const shape = m.readAt ? 'read' : ((m.deliveredAt) ? 'two' : 'one');
    const k = document.createElement('span');
    k.className = 'tick ' + (shape === 'read' ? 'two read' : shape) + (m.readAt ? ' read' : '');
    /* both sets live in the bubble and the stylesheet shows the one this theme wants, so a theme
       switch never needs the list to be rebuilt */
    /* one set only, chosen here from the accent this phone is on. the row used to carry both and
       let a stylesheet selector decide, which meant a page running an older stylesheet - or any
       rule that hid the green half - silently drew the blue glyphs in a green thread. now a green
       thread has nothing but his pictures in the row, and a blue thread nothing but theirs. */
    /* their ringed glyphs, with one change he asked for on 21 dec: the two ticks in the pair sit side
       by side instead of on top of each other. the rings stay - that is the styling he likes - the
       spacing between them is what was wrong. */
    const ringKey = shape === 'read' ? 'readRing' : (shape + 'Ring');
    k.innerHTML = '<span class="tk-a">' + TICK_SVG[ringKey] + '</span>';
    k.setAttribute('role','img');
    k.setAttribute('aria-label', m.readAt ? L('اتقريت','Read') : (m.deliveredAt ? L('وصلت','Delivered') : L('اتبعتن','Sent')));
    t.appendChild(k);
  }
  el.appendChild(t);
  if(!m.deletedAt && (m.reactions || []).length){
    /* their pill row (ReactionsConversationView.setReactions/buildSortedReactionsList):
       strongest first, never more than three, and the third carries the rest as "+N";
       the count is only drawn when a pill stands for more than one person */
    const rb = document.createElement('div');
    rb.className = 'reacts';
    const list = m.reactions.slice().sort((a, b) => (b.n || 0) - (a.n || 0));
    let shown = list, extra = 0;
    if(list.length > 3){ shown = list.slice(0, 2); extra = list.slice(2).reduce((n, r) => n + (r.n || 1), 0); }
    const pill = (cls, html) => {
      const b = document.createElement('button');
      b.type = 'button'; b.className = 'rx' + cls; b.innerHTML = html;
      return b;
    };
    shown.forEach(r => {
      const b = pill(r.mine ? ' mine' : '',
        '<span class="e">' + r.e + '</span>' + (r.n > 1 ? '<span class="n">' + r.n + '</span>' : ''));
      b.addEventListener('click', ev => { ev.stopPropagation(); openReactionSheet(m, r.e); });
      rb.appendChild(b);
    });
    if(extra){
      /* their third pill is the remainder as "+N", and it opens the same sheet as the others */
      const more = document.createElement('button');
      more.type = 'button';
      more.className = 'rx more';
      more.innerHTML = '<span class="n">+' + extra + '</span>';
      more.addEventListener('click', ev => { ev.stopPropagation(); openReactionSheet(m, list[2].e); });
      rb.appendChild(more);
    }
    el.appendChild(rb);
  }
}

/* the owner purged the chat: drop everything on screen and start the id counter over,
   so both phones look clean without a reinstall */
async function wipeLocal(){
  /* this phone's copy goes too: the mirror, the media cache and anything still waiting to send */
  try {
    const d = await dbOpen();
    await new Promise(res => {
      try {
        const tx = d.transaction(STORE_MSGS, 'readwrite');
        tx.objectStore(STORE_MSGS).clear();
        tx.oncomplete = res; tx.onerror = res; tx.onabort = res;
      } catch(e){ res(); }
    });
  } catch(e){}
  let mediaLeft = 0;
  try { mediaLeft = await mediaWipeAll(); } catch(e){}
  try { localStorage.removeItem('ph_media_at'); } catch(e){}
  try { localStorage.removeItem('ph_pending'); localStorage.removeItem('ph_last'); } catch(e){}
  state.msgs = {}; state.lastId = 0; state.chgTs = 0;
  try {
    const l = $('#msgList');
    if(l){ l.innerHTML = ''; l.dataset.day = ''; }
  } catch(e){}
  return mediaLeft;
}

function applyPurge(p){
  if(!p) return false;
  const seen = parseInt(localStorage.getItem('ph_purge') || '0', 10) || 0;
  if(p <= seen) return false;
  localStorage.setItem('ph_purge', String(p));
  state.lastId = 0;
  localStorage.setItem('ph_last', '0');
  try {
    const l = $('#msgList');
    if(l){ l.innerHTML = ''; l.dataset.day = ''; }
  } catch(e){}
  wipeLocal();   /* the mirror is cleared too, or the old messages would come back on the next open */
  return true;
}

/* ---------- this phone's own copy of the whole thread ----------
   every message is kept in IndexedDB and every picture/voice note/video/file in the service
   worker's media cache, so the chat opens complete with no connection at all */
const DB_NAME = 'ph-db';
const STORE_MSGS = 'msgs';
let dbPromise = null;
const dirtyIds = new Set();
let cacheTimer = null;

/* a different account on the same phone starts from an empty copy */
function clearMsgCache(){
  try {
    state.msgs = {};
    if(dbPromise){ try { dbPromise.then(d => { try { d.close(); } catch(e){} }); } catch(e){} }
    dbPromise = null;
    indexedDB.deleteDatabase(DB_NAME);
  } catch(e){}
}
function dbOpen(){
  if(dbPromise) return dbPromise;
  dbPromise = new Promise((res, rej) => {
    try {
      const r = indexedDB.open(DB_NAME, 1);
      r.onupgradeneeded = () => {
        const d = r.result;
        if(!d.objectStoreNames.contains(STORE_MSGS)) d.createObjectStore(STORE_MSGS, {keyPath: 'id'});
      };
      r.onsuccess = () => res(r.result);
      r.onerror = () => rej(r.error);
    } catch(e){ rej(e); }
  });
  return dbPromise;
}
function slimMsg(m){
  return {id: m.id, mine: !!m.mine, kind: m.kind, body: m.body, mediaKey: m.mediaKey || null, mediaType: m.mediaType || null,
    mediaSize: m.mediaSize || null, durationMs: m.durationMs || null, createdAt: m.createdAt, deliveredAt: m.deliveredAt || null,
    readAt: m.readAt || null, replyTo: m.replyTo || null, reply: m.reply || null, reactions: m.reactions || null,
    votes: m.votes || null, myVotes: m.myVotes || null, myVote: typeof m.myVote === 'number' ? m.myVote : null,
    editedAt: m.editedAt || null, deletedAt: m.deletedAt || null};
}
/* ---------- the phone's own copy of the conversation ----------
   every message that is loaded once is kept here, so the chat opens with its history even with no
   network at all. What is written is sealed with the same key as the messages: nothing readable
   sits on the disk. A record is {id, v, enc:<bytes>} — or {id, v, plain} when encryption is off. */
const CACHE_VER = 2;
async function packMsg(m){
  const slim = slimMsg(m);
  if(EK){
    try {
      const bytes = new TextEncoder().encode(JSON.stringify(slim));
      const sealed = await encBytes(bytes.buffer);
      return {id: m.id, v: CACHE_VER, enc: sealed};
    } catch(e){}
  }
  return {id: m.id, v: CACHE_VER, plain: slim};
}
async function unpackMsg(rec){
  if(!rec) return null;
  if(rec.enc){
    if(!EK) return {id: rec.id, v: CACHE_VER, locked: true};
    try {
      const buf = await decBytes(rec.enc);
      const m = JSON.parse(new TextDecoder().decode(buf));
      if(m && typeof m.id === 'number') return m;
    } catch(e){}
    return {id: rec.id, v: CACHE_VER, locked: true};
  }
  if(rec.plain) return rec.plain;
  return rec;                       /* older records: the message itself */
}
const packedRef = new Map();     /* the object that was last written for each id */
function cacheMsgs(){
  /* only what changed: re-sealing the whole thread on every poll was burning the phone */
  Object.keys(state.msgs).forEach(k => {
    const m = state.msgs[k];
    if(!m || typeof m.id !== 'number' || m.local) return;
    if(packedRef.get(m.id) === m) return;
    dirtyIds.add(m.id);
  });
  if(cacheTimer) return;
  cacheTimer = setTimeout(async () => {
    cacheTimer = null;
    const ids = Array.from(dirtyIds);
    dirtyIds.clear();
    if(!ids.length) return;
    try {
      const recs = [];
      for(const id of ids){ const m = state.msgs[id]; if(m) recs.push(await packMsg(m)); }
      if(!recs.length) return;
      const db = await dbOpen();
      const tx = db.transaction(STORE_MSGS, 'readwrite');
      const st = tx.objectStore(STORE_MSGS);
      recs.forEach(rec => { try { st.put(rec); } catch(e){} });
      ids.forEach(id => { if(state.msgs[id]) packedRef.set(id, state.msgs[id]); });
      try { snapSave(); } catch(e){}
      await new Promise((res, rej) => { tx.oncomplete = res; tx.onerror = () => rej(tx.error); });
    } catch(e){}
  }, 400);
}
async function cacheLoad(){
  try {
    const db = await dbOpen();
    const tx = db.transaction(STORE_MSGS, 'readonly');
    const st = tx.objectStore(STORE_MSGS);
    const all = await new Promise((res, rej) => { const rq = st.getAll(); rq.onsuccess = () => res(rq.result || []); rq.onerror = () => rej(rq.error); });
    const gone = delKnown();
    const out = [];
    for(const rec of all){
      const m = await unpackMsg(rec);
      if(!m || typeof m.id !== 'number') continue;
      if(m.locked){ m.kind = 'text'; m.body = lockText(); m.enc = true; }
      if(m.deletedAt || gone.has(Number(m.id))) continue;
      out.push(m);
    }
    return out.sort((a, b) => a.id - b.id);
  } catch(e){ return []; }
}
/* ids this phone already knows were deleted for everyone: kept across restarts, so a stale
   local copy can never be painted again, even before the server is asked */
function delKnown(){ try { return new Set(JSON.parse(localStorage.getItem('ph_del') || '[]')); } catch(e){ return new Set(); } }
function delMark(id){
  try {
    const s = delKnown(); s.add(Number(id));
    const arr = Array.from(s).slice(-500);
    localStorage.setItem('ph_del', JSON.stringify(arr));
  } catch(e){}
}

async function dbDel(id){
  try {
    const db = await dbOpen();
    const tx = db.transaction(STORE_MSGS, 'readwrite');
    tx.objectStore(STORE_MSGS).delete(id);
    await new Promise((res, rej) => { tx.oncomplete = res; tx.onerror = () => rej(tx.error); });
  } catch(e){}
}

/* the newest slice only: opening the chat decrypts 200 messages, not the whole thread, and the
   rest of the history is opened behind the screen for the scroll-up that comes later */
async function cacheLoadRecent(n){
  try {
    const db = await dbOpen();
    const tx = db.transaction(STORE_MSGS, 'readonly');
    const st = tx.objectStore(STORE_MSGS);
    const recs = await new Promise((res, rej) => {
      const out = [];
      const rq = st.openCursor(null, 'prev');
      rq.onsuccess = () => {
        const c = rq.result;
        if(!c || out.length >= n){ res(out); return; }
        out.push(c.value);
        c.continue();
      };
      rq.onerror = () => rej(rq.error);
    });
    const gone = delKnown();
    const out = [];
    for(const rec of recs){
      const m = await unpackMsg(rec);
      if(!m || typeof m.id !== 'number') continue;
      if(m.locked){ m.kind = 'text'; m.body = lockText(); m.enc = true; }
      if(m.deletedAt || gone.has(Number(m.id))) continue;
      out.push(m);
    }
    return out.sort((a, b) => a.id - b.id);
  } catch(e){ return []; }
}
/* ---------- the newest few messages, ready before IndexedDB even opens ----------
   a sealed snapshot of the last 40 lives in localStorage, so the first paint of the chat needs no
   database open, no network and no full history: forty small decryptions and the screen is his. */
const SNAP_KEY = 'ph_snap';
let snapLast = 0;
function snapSave(){
  try {
    const all = allMsgs().slice(-40);
    if(!all.length) return;
    const newest = all[all.length - 1].id;
    if(newest === snapLast) return;
    snapLast = newest;
    Promise.all(all.map(m => packMsg(m))).then(recs => {
      const slim = recs.map(r => ({id: r.id, v: r.v,
        enc: r.enc ? Array.prototype.slice.call(new Uint8Array(r.enc)) : null,
        plain: r.plain || null}));
      localStorage.setItem(SNAP_KEY, JSON.stringify({v: CACHE_VER, recs: slim}));
    }).catch(() => {});
  } catch(e){}
}
async function snapLoad(){
  try {
    const o = JSON.parse(localStorage.getItem(SNAP_KEY) || 'null');
    if(!o || o.v !== CACHE_VER || !Array.isArray(o.recs)) return [];
    const out = [];
    for(const rec of o.recs){
      if(rec.enc && !(rec.enc instanceof Uint8Array)) rec.enc = new Uint8Array(rec.enc);
      const m = await unpackMsg(rec);
      if(!m || typeof m.id !== 'number') continue;
      if(m.locked){ m.kind = 'text'; m.body = lockText(); m.enc = true; }
      if(m.deletedAt) continue;
      out.push(m);
    }
    return out.sort((a, b) => a.id - b.id);
  } catch(e){ return []; }
}
async function cacheRender(){
  let recent = await snapLoad();
  if(!recent.length) recent = await cacheLoadRecent(60);
  if(!recent.length) return 0;
  recent.forEach(m => { if(!state.msgs[m.id]) state.msgs[m.id] = m; state.lastId = Math.max(state.lastId, m.id); });
  renderWindow(recent.length);
  setTimeout(() => {
    cacheLoad().then(all => {
      all.forEach(m => { if(!state.msgs[m.id]) state.msgs[m.id] = m; });
    }).catch(() => {});
  }, 60);
  return recent.length;
}

/* the DOM holds a window of the conversation, not every message ever: hundreds of messages stay fast */
let winCount = 80;
let rendering = false;
function renderWindow(total){
  const all = Object.keys(state.msgs).map(k => state.msgs[k])
    .filter(m => m && typeof m.id === 'number' && !m.deletedAt)
    .sort((a, b) => a.id - b.id);
  if(!all.length) return;
  const list = $('#msgList');
  /* the scroll events of a repaint are not him scrolling: they used to be read as "he scrolled up"
     the moment the list was emptied, which cancelled the bottom for the whole session */
  phPainting = true;
  const keep = (!phPlace && !stickBottom) ? anchorOf(list) : null;
  list.innerHTML = '';
  list.dataset.day = '';
  const n = Math.min(all.length, Math.max(80, winCount));
  const slice = all.slice(-n);
  rendering = true;
  try { slice.forEach(m => addMsg(m, false)); } finally { rendering = false; }
  /* a return is mid-restore: the list is being painted under the place he left, so the bottom is
     not where it goes */
  if(phPlace){ phPlaceApply(); syncJumpBtn(); }
  else if(stickBottom){ pinBottom(); }
  else if(keep){ restoreAnchor(list, keep, 0); }
  requestAnimationFrame(() => { phPainting = false; });
}
let olderBusy = false;
/* Signal keeps the item under the top edge pinned while older pages come in
   (ConversationLayoutManager.scrollToPositionWithOffset). Same idea here: remember the message at
   the top and how far it sits from the edge, and put it back exactly there afterwards. */
function anchorOf(list){
  const top = list.getBoundingClientRect().top;
  const items = list.querySelectorAll('.msg');
  for(const el of items){
    const r = el.getBoundingClientRect();
    if(r.bottom > top) return {id: el.dataset.id, offset: Math.round(r.top - top)};
  }
  return null;
}
function restoreAnchor(list, anchor, delta){
  if(anchor){
    const el = list.querySelector('[data-id="' + anchor.id + '"]');
    if(el){
      const top = list.getBoundingClientRect().top;
      const now = Math.round(el.getBoundingClientRect().top - top);
      list.scrollTop += (now - anchor.offset);
      return;
    }
  }
  list.scrollTop += delta;
}
function allMsgs(){
  return Object.keys(state.msgs).map(k => state.msgs[k])
    .filter(m => m && typeof m.id === 'number' && !m.deletedAt)
    .sort((a, b) => a.id - b.id);
}
/* scroll to the top and the next older batch is laid in above, without repainting what is
   already on screen: the scroll position stays exactly where his finger left it */
async function showOlder(){
  if(olderBusy) return;
  const list = $('#msgList');
  const shown = list.querySelectorAll('.msg');
  if(!shown.length) return;
  const firstShown = Number(shown[0].dataset.id);
  const all = allMsgs();
  const idx = all.findIndex(m => m.id === firstShown);
  if(idx <= 0) return;                        /* the first message of the thread is already there */
  olderBusy = true;
  stickBottom = false;
  const anchor = anchorOf(list);
  const chip = document.createElement('div');
  chip.className = 'daychip loading';
  chip.textContent = L('جارٍ تحميل رسايل أقدم…','Loading older messages…');
  list.insertBefore(chip, list.firstChild);
  const before = list.scrollHeight;
  try {
    const from = Math.max(0, idx - 60);
    const slice = all.slice(from, idx);
    const frag = document.createDocumentFragment();
    let prevDay = from > 0 ? new Date(all[from - 1].createdAt || 0).toDateString() : null;
    slice.forEach(m => {
      const d = new Date(m.createdAt || 0);
      const key = d.toDateString();
      if(key !== prevDay){ frag.appendChild(dayChipEl(d)); prevDay = key; }
      frag.appendChild(bubbleEl(m));
    });
    list.insertBefore(frag, chip);
    winCount = Math.min(all.length, Math.max(winCount, list.querySelectorAll('.msg').length));
  } finally {
    chip.remove();
    const delta = list.scrollHeight - before;
    restoreAnchor(list, anchor, delta);
    /* one corrective pass on the next frame, in case a picture changed height while we inserted */
    requestAnimationFrame(() => { try { restoreAnchor(list, anchor, delta); } catch(e){} });
    olderBusy = false;
  }
}
let phPainting = false;
document.addEventListener('scroll', e => {
  const list = e.target;
  if(list && list.id === 'msgList' && !phPainting){
    const away = list.scrollHeight - list.scrollTop - list.clientHeight;
    if(away > 200) stickBottom = false;
    if(away < 40) stickBottom = true;
  }
  if(list && list.id === 'msgList' && list.scrollTop < 300 && !olderBusy){
    showOlder();
  }
  if(list && list.id === 'msgList'){ try { phCoverTouch(); } catch(e){} }
}, true);
window.addEventListener('scroll', () => { try { phCoverTouch(); } catch(e){} }, {passive: true});

/* ---------- keep every picture, voice note, video and file on the phone ----------
   each one is downloaded exactly once and then served from the phone's own cache; a slow background
   pass, two at a time, so the app never freezes and the progress is visible */
/* ---------- one encrypted file on this phone: messages + settings ---------- */
const BAK_MAGIC = 'PHBAK1';
function bakPlain(){
  const settings = {};
  ['ph_wall','ph_cc','ph_autodl','ph_vspeed','ph_emoji_recent'].forEach(k => {
    try { const v = localStorage.getItem(k); if(v !== null) settings[k] = v; } catch(e){}
  });
  const msgs = Object.keys(state.msgs).map(k => state.msgs[k])
    .filter(m => m && typeof m.id === 'number')
    .map(m => ({id: m.id, mine: !!m.mine, kind: m.kind, body: m.body || null, mediaKey: m.mediaKey || null,
      mediaType: m.mediaType || null, mediaSize: m.mediaSize || null, durationMs: m.durationMs || null,
      createdAt: m.createdAt || 0, editedAt: m.editedAt || null, deletedAt: m.deletedAt || null,
      replyTo: m.replyTo || null, fwd: m.fwd || null, readAt: m.readAt || null, deliveredAt: m.deliveredAt || null,
      reactions: m.reactions || null}));
  return {v: 1, app: 'phone-health', at: Date.now(), settings: settings, msgs: msgs};
}
async function bakDerive(pass, salt, usage){
  const km = await crypto.subtle.importKey('raw', new TextEncoder().encode(pass), 'PBKDF2', false, ['deriveKey']);
  return crypto.subtle.deriveKey({name: 'PBKDF2', salt: salt, iterations: 200000, hash: 'SHA-256'},
    km, {name: 'AES-GCM', length: 256}, false, [usage]);
}
function b64(buf){
  const u = new Uint8Array(buf);
  let s = '';
  for(let i = 0; i < u.length; i += 4096) s += String.fromCharCode.apply(null, u.subarray(i, i + 4096));
  return btoa(s);
}
function unb64(str){
  const raw = atob(str);
  const u = new Uint8Array(raw.length);
  for(let i = 0; i < raw.length; i++) u[i] = raw.charCodeAt(i);
  return u;
}
async function bakMake(){
  openForm(L('نسخة احتياطية', 'Backup'), [
    {key: 'p', label: L('كلمة تفتح بيها النسخة (٨ حروف على الأقل)', 'Passphrase (8 characters or more)'), type: 'password'},
    {key: 'p2', label: L('تأكيد الكلمة', 'Confirm passphrase'), type: 'password'}
  ], async v => {
    const pass = String(v.p || '');
    if(pass.length < 8) throw new Error(L('الكلمة قصيرة', 'Passphrase is too short'));
    if(pass !== String(v.p2 || '')) throw new Error(L('التأكيد مش مطابق', 'Confirmation does not match'));
    const salt = crypto.getRandomValues(new Uint8Array(16));
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const key = await bakDerive(pass, salt, 'encrypt');
    const data = new TextEncoder().encode(JSON.stringify(bakPlain()));
    const ct = await crypto.subtle.encrypt({name: 'AES-GCM', iv: iv}, key, data);
    const file = JSON.stringify({m: BAK_MAGIC, kdf: 'PBKDF2-200000-SHA256', salt: b64(salt), iv: b64(iv), d: b64(ct)});
    const name = 'phone-health-' + new Date().toISOString().slice(0, 10) + '.phbak';
    const br = window.PhoneHealthBridge;
    let saved = false;
    try {
      if(br && typeof br.saveMediaB64 === 'function'){ br.saveMediaB64(btoa(unescape(encodeURIComponent(file))), name, 'application/octet-stream'); saved = true; }
    } catch(e){ saved = false; }
    if(!saved){
      const a = document.createElement('a');
      a.href = URL.createObjectURL(new Blob([file], {type: 'application/octet-stream'}));
      a.download = name; a.click();
      setTimeout(() => URL.revokeObjectURL(a.href), 4000);
    }
    try { localStorage.setItem('ph_bak_at', String(Date.now())); } catch(e){}
    bakPaint();
    toast(L('النسخة اتحفظت في التنزيلات', 'Backup saved to Downloads'));
  }, L('إنشاء', 'Create'));
}
async function bakRestoreFile(file){
  const text = await file.text();
  let box = null;
  try { box = JSON.parse(text); } catch(e){ throw new Error(L('الملف مش نسخة صالحة', 'Not a valid backup file')); }
  if(!box || box.m !== BAK_MAGIC || !box.salt || !box.iv || !box.d) throw new Error(L('الملف مش نسخة صالحة', 'Not a valid backup file'));
  openForm(L('استرجاع نسخة', 'Restore'), [
    {key: 'p', label: L('كلمة النسخة', 'Backup passphrase'), type: 'password'}
  ], async v => {
    const pass = String(v.p || '');
    if(!pass) throw new Error(L('اكتب الكلمة', 'Type the passphrase'));
    let plain = null;
    try {
      const key = await bakDerive(pass, unb64(box.salt), 'decrypt');
      plain = await crypto.subtle.decrypt({name: 'AES-GCM', iv: unb64(box.iv)}, key, unb64(box.d));
    } catch(e){ throw new Error(L('الكلمة غلط أو الملف باظ', 'Wrong passphrase or damaged file')); }
    const payload = JSON.parse(new TextDecoder().decode(plain));
    if(!payload || !Array.isArray(payload.msgs)) throw new Error(L('النسخة فاضية', 'The backup is empty'));
    const d = await dbOpen();
    await new Promise((res, rej) => {
      try {
        const tx = d.transaction(STORE_MSGS, 'readwrite');
        const st = tx.objectStore(STORE_MSGS);
        payload.msgs.forEach(m => { try { st.put(m); } catch(e){} });
        tx.oncomplete = res; tx.onerror = () => rej(tx.error); tx.onabort = () => rej(tx.error);
      } catch(e){ rej(e); }
    });
    try {
      Object.keys(payload.settings || {}).forEach(k => { try { localStorage.setItem(k, payload.settings[k]); } catch(e){} });
    } catch(e){}
    toast(L('اترجعت ' + payload.msgs.length + ' رسالة — جارٍ إعادة التحميل', 'Restored ' + payload.msgs.length + ' messages — reloading'));
    setTimeout(() => location.reload(), 1200);
  }, L('استرجاع', 'Restore'));
}
/* ---------- asking for a fresh session ----------
   when an E2 message cannot be opened, the phone that could not open it asks the other side to
   start a new session from its published bundle and send that one message again. the request sits
   on the server until the other phone next talks to it, so an offline phone costs nothing but time. */
async function resetRequest(msgId){
  if(!msgId) return;
  try {
    const pend = JSON.parse(localStorage.getItem('ph_reset_pending') || '[]');
    if(!pend.some(x => String(x) === String(msgId))){ pend.push(msgId); localStorage.setItem('ph_reset_pending', JSON.stringify(pend.slice(-50))); }
  } catch(e){}
  try { await api('/api/reset', {method: 'POST', json: true, body: {msgId: msgId}}); } catch(e){}
}
function resetPendingList(){ try { return JSON.parse(localStorage.getItem('ph_reset_pending') || '[]'); } catch(e){ return []; } }
function resetPendingClear(msgId){
  try { const p = resetPendingList().filter(x => String(x) !== String(msgId)); localStorage.setItem('ph_reset_pending', JSON.stringify(p)); } catch(e){}
}
/* the local copy of a message that has been superseded is dropped: one message, not two */
async function msgDropLocal(id){
  if(!id) return;
  try { delete state.msgs[id]; } catch(e){}
  try {
    const d = await dbOpen();
    await new Promise(res => {
      try { const tx = d.transaction(STORE_MSGS, 'readwrite'); tx.objectStore(STORE_MSGS).delete(id); tx.oncomplete = res; tx.onerror = res; tx.onabort = res; }
      catch(e){ res(); }
    });
  } catch(e){}
  try { const el = document.querySelector('[data-id="' + id + '"]'); if(el) el.remove(); } catch(e){}
}
/* the sending side: read the requests, drop the dead session, re-seal that message on a new one */
let resetBusy = false;
async function resetServe(){
  if(resetBusy || !state.token) return;
  resetBusy = true;
  try {
    const r = await api('/api/reset', {method: 'GET'});
    const list = (r && r.list) || [];
    /* the requests are worked out first: several messages can lose the same session at once, and
       they all have to come back on ONE new session. a separate session per message would leave
       the other phone able to open only the last one */
    let sent = [];
    try { sent = JSON.parse(localStorage.getItem('ph_resent') || '[]'); } catch(e){}
    const work = [];
    for(const item of list){
      const id = Number(item && item.id);
      if(!id) continue;
      if(sent.some(x => String(x) === String(id))){ try { await api('/api/reset', {method: 'POST', json: true, body: {ack: id}}); } catch(e){} continue; }
      const m = state.msgs[id];
      if(!m || typeof m.body !== 'string' || !m.body || m.mine !== false){
        /* nothing to re-send (it is gone or it was ours): drop the request so it does not loop */
        try { await api('/api/reset', {method: 'POST', json: true, body: {ack: id}}); } catch(e){}
        continue;
      }
      work.push({id: id, text: m.body, kind: m.kind || 'text'});
    }
    work.sort((a, b) => a.id - b.id);
    if(work.length){
      /* one new session for the whole batch: the old one is thrown away and started again from
         the other phone's bundle. the first message carries the ephemeral key, the rest follow on
         the same session in the order they were sent */
      try { const k = await idInit(); const blob = k.blob; if(blob && blob.sess){ delete blob.sess; await idStoreWrite(blob); } } catch(e){}
      for(const w of work){
        let sealed = null;
        try { sealed = await ratchetSeal(w.text); } catch(e){}
        if(!sealed) continue;                    /* the other phone has no bundle yet: try next time */
        try {
          await api('/api/send', {method: 'POST', json: true, body: {kind: w.kind, body: sealed, resendOf: w.id}});
          sent.push(w.id); localStorage.setItem('ph_resent', JSON.stringify(sent.slice(-100)));
          await api('/api/reset', {method: 'POST', json: true, body: {ack: w.id}});
        } catch(e){}
      }
    }
  } catch(e){}
  resetBusy = false;
}

/* ---------- trust on first use ----------
   the peer's identity key is trusted the first time it is seen. if it ever changes, the thread says
   so in red and sending stops until he accepts the new key - the same job Signal's
   "safety number changed" notice and its accept dialog do. */
function tofuKey(){ try { return localStorage.getItem('ph_peer_ik') || ''; } catch(e){ return ''; } }
function tofuPending(){ try { return localStorage.getItem('ph_peer_ik_new') || ''; } catch(e){ return ''; } }
function tofuChanged(){ const p = tofuPending(); return !!(p && p !== tofuKey()); }
function tofuPaint(){
  const chip = $('#keyWarnChip');
  if(!chip) return;
  if(tofuChanged()){
    chip.classList.remove('hidden');
    chip.textContent = L('تم تغيير رقم الأمان مع ' + ((state.peer && (state.peer.displayName || state.peer.username)) || '') + '. اضغط للمراجعة.',
                         'Your safety number with ' + ((state.peer && (state.peer.displayName || state.peer.username)) || 'them') + ' has changed. Tap to review.');
  } else chip.classList.add('hidden');
}
function tofuCheck(pub){
  if(!pub) return;
  const cur = tofuKey();
  if(!cur){ try { localStorage.setItem('ph_peer_ik', pub); } catch(e){} tofuPaint(); return; }
  if(pub !== cur){ try { localStorage.setItem('ph_peer_ik_new', pub); } catch(e){} }
  tofuPaint();
}
function tofuAccept(){
  const p = tofuPending();
  if(p){ try { localStorage.setItem('ph_peer_ik', p); localStorage.removeItem('ph_peer_ik_new'); } catch(e){} }
  try { RAT_PEER = null; } catch(e){}
  try { const k = idInit(); k.then(() => { const blob = idBlobParse(ekStored()); if(blob && blob.sess){ delete blob.sess; idStoreWrite(blob); } }); } catch(e){}
  tofuPaint();
  toast(L('تم قبول المفتاح الجديد', 'The new key was accepted'));
}
$('#keyWarnChip') && $('#keyWarnChip').addEventListener('click', () => {
  const name = (state.peer && (state.peer.displayName || state.peer.username)) || '';
  const body = $('#keyBody');
  if(body) body.textContent = L('رقم الأمان مع ' + name + ' اتغير. ده بيحصل لو الطرف التاني أعاد تثبيت التطبيق أو غيّر فونه. راجع الرقم معاه قبل ما تقبل.',
                                 'The safety number with ' + name + ' has changed. That happens if they reinstalled the app or changed phones. Check the number with them before you accept.');
  $('#keySheet') && $('#keySheet').classList.remove('hidden');
});
$('#keyClose') && $('#keyClose').addEventListener('click', () => $('#keySheet').classList.add('hidden'));
$('#keyAccept') && $('#keyAccept').addEventListener('click', () => { $('#keySheet').classList.add('hidden'); tofuAccept(); });

/* ---------- the conversation's twelve-word recovery code ----------
   one code for the two people in the conversation. the first phone that opens the app makes it and
   sends it to the other phone sealed to that phone's identity key; the server only ever holds a
   box it cannot open. the words are kept on the phone inside the same sealed blob as the keys. */
let REC_WORDS = '', REC_REVEALED = false;
function pinIsSet(){ return !!(state.hasPin || phPinOnPhone()); }
/* asks for the chat PIN and checks it with the server before anything behind it is shown */
function pinAsk(label){
  return new Promise((resolve, reject) => {
    openForm(L('الرقم السري', 'PIN'), [{key: 'p', label: label || L('الرقم السري', 'PIN'), type: 'password', numeric: true}], async v => {
      const pin = String(v.p || '');
      if(pin.length < 4) throw new Error(L('٤ أرقام على الأقل', 'At least 4 digits'));
      await api('/api/pin/verify', {method: 'POST', json: true, body: {pin: pin}});
      resolve(true);
    }, L('تأكيد', 'Confirm'));
    /* if he closes the form the promise never settles, which only means nothing is revealed */
  });
}
function wordLib(){
  return new Promise((res, rej) => {
    if(window.PH_WORDS && window.PH_WORDS.length === 2048){ res(window.PH_WORDS); return; }
    const sc = document.createElement('script');
    sc.src = '/wordlist.js';
    sc.onload = () => (window.PH_WORDS && window.PH_WORDS.length === 2048) ? res(window.PH_WORDS) : rej(new Error('wordlist'));
    sc.onerror = () => rej(new Error('wordlist'));
    document.head.appendChild(sc);
  });
}
async function recWordsGet(){
  if(REC_WORDS) return REC_WORDS;
  const blob = idBlobParse(ekStored());
  if(blob && blob.rec && blob.rec.w){ REC_WORDS = blob.rec.w; return REC_WORDS; }
  return '';
}
async function recStore(words){
  const k = await idInit();
  const blob = k.blob || idBlobParse(ekStored());
  if(!blob) return;
  blob.rec = {w: words, at: Date.now()};
  REC_WORDS = words;
  await idStoreWrite(blob);
}
async function recGenerate(){
  /* 24 words: 256 bits of the phone's own randomness, one word per 11 bits, so the paper code is
     as long as the design says it is. */
  const list = await wordLib();
  const bytes = crypto.getRandomValues(new Uint8Array(24 * 2));
  const words = [];
  for(let i = 0; i < 24; i++){
    const hi = bytes[i * 2], lo = bytes[i * 2 + 1];
    words.push(list[((hi << 8) | lo) % 2048]);
  }
  return words.join(' ');
}
async function ecdhShared(privKey, pubB64){
  const pub = await crypto.subtle.importKey('raw', ekBuf(pubB64), {name: 'ECDH', namedCurve: 'P-256'}, false, []);
  return new Uint8Array(await crypto.subtle.deriveBits({name: 'ECDH', public: pub}, privKey, 256));
}
async function recAes(shared, usage){
  const base = await crypto.subtle.importKey('raw', shared, 'HKDF', false, ['deriveKey']);
  return crypto.subtle.deriveKey({name: 'HKDF', hash: 'SHA-256', salt: new Uint8Array(32),
    info: new TextEncoder().encode('ph-rec-code')}, base, {name: 'AES-GCM', length: 256}, false, [usage]);
}
async function recSealFor(peerPub, words){
  const kp = await crypto.subtle.generateKey({name: 'ECDH', namedCurve: 'P-256'}, true, ['deriveBits']);
  const ephPub = ekB64(new Uint8Array(await crypto.subtle.exportKey('raw', kp.publicKey)));
  const key = await recAes(await ecdhShared(kp.privateKey, peerPub), 'encrypt');
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ct = await crypto.subtle.encrypt({name: 'AES-GCM', iv: iv}, key, new TextEncoder().encode(words));
  return JSON.stringify({e: ephPub, iv: b64(iv), d: b64(ct)});
}
async function recOpenMine(boxStr){
  try {
    const box = JSON.parse(boxStr);
    if(!box || !box.e || !box.d) return '';
    const me = await idInit();
    const key = await recAes(await ecdhShared(me.key, box.e), 'decrypt');
    const pt = await crypto.subtle.decrypt({name: 'AES-GCM', iv: unb64(box.iv)}, key, unb64(box.d));
    return new TextDecoder().decode(pt);
  } catch(e){ return ''; }
}
/* which phone makes the code is fixed by the two account ids, not by who opens first: the lower
   id makes it. that way the two phones can never end up holding two different codes, and the one
   that is waiting knows exactly what it is waiting for. */
async function recEnsure(){
  const have = await recWordsGet();
  if(have) return have;
  let me = state.me, peer = state.peer;
  if(!me || !peer || !me.id || !peer.id){ try { const m = await api('/api/me'); state.me = m.user; state.peer = m.peer; me = m.user; peer = m.peer; } catch(e){} }
  const mineId = (me && me.id) || 0, peerId = (peer && peer.id) || 0;
  const maker = mineId && peerId ? (mineId < peerId) : true;
  if(!maker){
    /* the other phone owns the code: take the box it left for this account */
    try {
      const r = await api('/api/rec', {method: 'GET'});
      if(r && r.box){ const w = await recOpenMine(r.box); if(w){ await recStore(w); return w; } }
    } catch(e){}
    return '';
  }
  /* the maker still takes an existing box if the other side already left one */
  try {
    const r = await api('/api/rec', {method: 'GET'});
    if(r && r.box){ const w = await recOpenMine(r.box); if(w){ await recStore(w); return w; } }
  } catch(e){}
  const words = await recGenerate();
  await recStore(words);
  try {
    const peerKeys = await api('/api/keys', {method: 'GET'});
    if(peerKeys && peerKeys.pub){
      const box = await recSealFor(peerKeys.pub, words);
      await api('/api/rec', {method: 'POST', json: true, body: {box: box, at: Date.now()}});
    }
  } catch(e){}
  return words;
}
function recPaint(){
  const g = $('#recGrid'); if(!g) return;
  g.innerHTML = '';
  const words = (REC_WORDS || '').split(' ').filter(Boolean);
  /* a code written down before this change is twelve words and still opens the same box; only the
     ones made now are twenty-four */
  if(words.length !== 24 && words.length !== 12){
    const d = document.createElement('div'); d.className = 'wallnote';
    d.textContent = L('الكود بيتعمل على فون الطرف التاني، وهيظهر هنا أول ما يفتح التطبيق.',
                      'The code is made on the other phone and appears here as soon as it opens the app.');
    g.appendChild(d); return;
  }
  words.forEach((w, i) => {
    const d = document.createElement('div');
    d.className = 'recw' + (REC_REVEALED ? '' : ' masked');
    const n = document.createElement('i'); n.textContent = String(i + 1);
    const b = document.createElement('b'); b.textContent = w;
    d.appendChild(n); d.appendChild(b);
    g.appendChild(d);
  });
}
async function recOpen(){
  $('#bakSheet') && $('#bakSheet').classList.add('hidden');
  $('#recSheet') && $('#recSheet').classList.remove('hidden');
  REC_REVEALED = false;
  recPaint();
  try { await recEnsure(); } catch(e){}
  recPaint();
  /* hidden behind the chat PIN: knowing the code opens the backup, so it is not on the screen for
     whoever happens to be holding the phone */
  if(!REC_REVEALED && pinIsSet()){ try { await pinAsk(L('اكتب الرقم السري لعرض الكود', 'Enter the PIN to show the code')); REC_REVEALED = true; recPaint(); } catch(e){} }
}

/* ---------- automatic daily backup ----------
   the phone seals the backup and puts it on the server; the server keeps bytes it cannot open.
   the key comes from the conversation's recovery code, so a backup is only worth making once that
   code exists - before then there is nothing that could be restored after losing the phone. */
function bakAutoOn(){ try { return localStorage.getItem('ph_bak_auto') !== '0'; } catch(e){ return true; } }
function recWords(){ try { return localStorage.getItem('ph_rec_words') || ''; } catch(e){ return ''; } }
let bakBusy = false;
async function bakAuto(){
  if(bakBusy || !bakAutoOn() || !state.token) return;
  let at = 0; try { at = parseInt(localStorage.getItem('ph_bak_at') || '0', 10) || 0; } catch(e){}
  if(at && (Date.now() - at) < 24 * 3600 * 1000) return;
  const words = await recWordsGet();
  if(!words) return;                       /* no code yet: a backup nobody could open is not one */
  bakBusy = true;
  try {
    /* the salt is the account's row id, not its username: a rename is a rename, and a backup must
       not start keying on a name that can change or be given up */
    const salt = new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode('phone-health-backup:' + ((state.me && state.me.id) || ''))));
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const key = await bakDerive(words, salt, 'encrypt');
    const data = new TextEncoder().encode(JSON.stringify(bakPlain()));
    const ct = await crypto.subtle.encrypt({name: 'AES-GCM', iv: iv}, key, data);
    const box = JSON.stringify({m: BAK_MAGIC, kdf: 'PBKDF2-200000-SHA256', salt: b64(salt), iv: b64(iv), d: b64(ct), auto: 1});
    await api('/api/backup', {method: 'POST', body: box, headers: {'content-type': 'application/json'}});
    try { localStorage.setItem('ph_bak_at', String(Date.now())); } catch(e){}
    bakPaint();
  } catch(e){}
  bakBusy = false;
}
function bakAutoSchedule(){
  try { setTimeout(() => { bakAuto(); }, 20000); } catch(e){}
  setInterval(() => { bakAuto(); }, 60 * 60 * 1000);
}
function bakPaint(){
  const el = $('#bakWhen'), v = $('#bakVal');
  let at = 0;
  try { at = parseInt(localStorage.getItem('ph_bak_at') || '0', 10) || 0; } catch(e){}
  const auto = bakAutoOn();
  let txt = at ? L('آخر نسخة: ', 'Last backup: ') + new Date(at).toLocaleString(LOCALE) : L('لسه معملتش نسخة.', 'No backup yet.');
  txt = (auto ? L('تلقائي · كل يوم. ', 'Automatic, daily. ') : L('يدوي. ', 'Manual. ')) + txt;
  if(auto && !REC_WORDS) txt += L(' بيبدأ بعد ما كود الاسترجاع يتعمل.', ' Starts once the recovery code exists.');
  if(el) el.textContent = txt;
  if(v) v.textContent = at ? new Date(at).toLocaleDateString(LOCALE) : '—';
}
$('#bakBtn') && $('#bakBtn').addEventListener('click', () => {
  $('#sheet').classList.add('hidden');
  bakPaint();
  $('#bakSheet').classList.remove('hidden');
});
$('#bakClose') && $('#bakClose').addEventListener('click', () => $('#bakSheet').classList.add('hidden'));
$('#bakMake') && $('#bakMake').addEventListener('click', bakMake);
$('#recBtn') && $('#recBtn').addEventListener('click', () => { recOpen(); });
$('#recClose') && $('#recClose').addEventListener('click', () => $('#recSheet').classList.add('hidden'));
$('#recReveal') && $('#recReveal').addEventListener('click', async () => {
  if(!REC_REVEALED && pinIsSet()){
    try { await pinAsk(L('اكتب الرقم السري', 'Enter the PIN')); } catch(e){ return; }
  }
  REC_REVEALED = !REC_REVEALED;
  recPaint();
});
$('#recCopy') && $('#recCopy').addEventListener('click', async () => {
  const w = await recWordsGet();
  if(!w){ toast(L('الكود لسه مش جاهز', 'The code is not ready yet')); return; }
  const ok = await copyText(w);
  toast(ok ? L('تم النسخ', 'Copied') : L('تعذّر النسخ', 'Could not copy'));
});
$('#bakRestore') && $('#bakRestore').addEventListener('click', () => { const i = $('#bakFile'); if(i){ i.value = ''; i.click(); } });
$('#bakFile') && $('#bakFile').addEventListener('change', e => {
  const f = e.target.files && e.target.files[0];
  if(!f) return;
  $('#bakSheet').classList.add('hidden');
  bakRestoreFile(f).catch(err => toast(err.message || L('تعذّر الاسترجاع', 'Restore failed')));
});

/* ---------- safety numbers: the same number on both phones ---------- */
function safetyDigits(n){
  const s = String(n || '');
  const out = [];
  for(let i = 0; i < s.length; i += 5) out.push(s.slice(i, i + 5));
  return out.join('  ');
}
/* the code the other person sends arrives as a picture. it is read on this phone with the
   vendored decoder and compared with the number this phone computed - nothing leaves the device. */
let qrPicking = false, lastFp = null;
function jsqrLib(){
  return new Promise((res, rej) => {
    if(typeof jsQR === 'function'){ res(); return; }
    const sc = document.createElement('script');
    sc.src = '/vendor-jsqr.js';
    sc.onload = () => res();
    sc.onerror = () => rej(new Error('jsqr lib'));
    document.head.appendChild(sc);
  });
}
async function qrDecodePath(path){
  try {
    const b = nativeBridge();
    const url = (b && typeof b.localVideoUrl === 'function') ? b.localVideoUrl(path) : path;
    const img = new Image();
    await new Promise((res, rej) => { img.onload = res; img.onerror = rej; img.src = url; });
    await jsqrLib();
    const cv = document.createElement('canvas');
    cv.width = img.naturalWidth || img.width; cv.height = img.naturalHeight || img.height;
    const ctx = cv.getContext('2d');
    ctx.drawImage(img, 0, 0, cv.width, cv.height);
    const d = ctx.getImageData(0, 0, cv.width, cv.height);
    const code = window.jsQR ? window.jsQR(d.data, d.width, d.height) : null;
    if(!code){ toast(L('مفيش كود في الصورة', 'No code in that picture')); return; }
    const val = String(code.data || '');
    if(!/^[0-9]{60}$/.test(val)){ toast(L('الصورة دي مش كود رقم أمان', 'That picture is not a safety number code')); return; }
    if(!lastFp){ toast(L('افتح الشاشة تاني وحاول من جديد', 'Open this screen again and retry')); return; }
    if(val === lastFp){
      try { await api('/api/verify', {method: 'POST', json: true, body: {ok: 1}}); } catch(e){}
      toast(L('الكودين متطابقين ✓', 'The two codes match'));
      safetyOpen();
    } else {
      toast(L('الكود مش مطابق — ده كود محادثة تانية', 'The code does not match - it belongs to another chat'));
    }
  } catch(e){ toast(L('تعذّر قراءة الصورة', 'Could not read the picture')); }
}
function qrPick(how){
  const b = nativeBridge();
  if(!b){ toast(L('الكاميرا والمعرض في التطبيق بس', 'Camera and gallery work in the app')); return; }
  qrPicking = true;
  try {
    if(how === 'cam' && typeof b.startCam === 'function'){ phIntentStart(); b.startCam(); return; }
    if(typeof b.pickGallery === 'function'){ phIntentStart(); b.pickGallery('image'); return; }
  } catch(e){}
  qrPicking = false;
  toast(L('تعذّر الفتح', 'Could not open'));
}
function qrLib(){
  return new Promise((res, rej) => {
    if(typeof qrcode === 'function'){ res(); return; }
    const sc = document.createElement('script');
    sc.src = '/vendor-qrcode.js';
    sc.onload = () => res();
    sc.onerror = () => rej(new Error('qr lib'));
    document.head.appendChild(sc);
  });
}
async function safetyOpen(){
  $('#sheet') && $('#sheet').classList.add('hidden');
  $('#safetySheet').classList.remove('hidden');
  const box = $('#safetyQr'), rows = $('#safetyRows'), st = $('#safetyState');
  if(box) box.innerHTML = '';
  if(rows) rows.innerHTML = '';
  if(st){ st.classList.remove('hidden'); st.textContent = L('جارٍ حساب الكود…', 'Working out the code…'); }
  try {
    const mine = await idInit();
    await idPublish();
    const r = await api('/api/keys', {method: 'GET'});
    /* the other phone has not published a key yet: there is nothing to compare against, and an
       empty box says nothing. the screen says what is missing and what to do about it. */
    if(!r || !r.pub){
      if(st) st.textContent = L('مستنيين فون الطرف التاني. افتح التطبيق عنده مرة واحدة وبعدين افتح الشاشة دي تاني، وهتلاقي الكود هنا.',
                                'Waiting for the other phone. Open the app on their phone once, then open this screen again and the code will be here.');
      return;
    }
    /* the code is over the two accounts, by row id: a username can be changed or given up, and the
       conversation's code must not move when one is */
    const myId = (state.me && state.me.id) ? ('acct:' + state.me.id) : ((state.me && state.me.username) || '');
    const peerId = r.id ? ('acct:' + r.id) : (r.username || (state.peer && state.peer.username) || '');
    /* the arguments were in the wrong order: this passed the peer's key as our identifier and our
       username where the key belongs, so fpSide() handed a username to atob() and the screen fell
       into its "could not work out the code" branch every time */
    const n = await fingerprintOf(mine.pub, myId, r.pub, peerId);
    lastFp = n;
    await qrLib();
    if(box){
      box.innerHTML = '';
      const q = qrcode(0, 'M'); q.addData(n); q.make();
      const cnt = q.getModuleCount(), s = 8, pad = 2, W = (cnt + pad * 2) * s;
      const cv = document.createElement('canvas'); cv.width = W; cv.height = W;
      const ctx = cv.getContext('2d');
      ctx.fillStyle = '#fff'; ctx.fillRect(0, 0, W, W);
      ctx.fillStyle = '#000';
      for(let y = 0; y < cnt; y++) for(let x = 0; x < cnt; x++) if(q.isDark(y, x)) ctx.fillRect((x + pad) * s, (y + pad) * s, s, s);
      box.appendChild(cv);
    }
    if(st){
      if(r.verified){
        st.classList.remove('hidden');
        st.textContent = L('متحقق ✓ — الرقمين اتقارنوا', 'Verified - the two codes were compared');
      } else st.classList.add('hidden');
    }
  } catch(e){
    if(box) box.innerHTML = '';
    if(st){
      st.classList.remove('hidden');
      st.textContent = L('تعذّر حساب الكود. اقفل الشاشة وافتحها تاني.', 'Could not work out the code. Close this screen and open it again.');
    }
  }
}

/* ---------- identity key + the real safety number ----------
   the fingerprint is libsignal's own algorithm: rust/protocol/src/fingerprint.rs, version bytes
   0x0000, 5200 rounds of SHA-512 over (version||key||id||key) then (prev||key), 30 digits per
   side, and the smaller half printed first so both phones show the same 60 digits. */
const FP_ITER = 5200;
let IDK = null;
function idBlobParse(raw){
  if(!raw || raw.trim().charAt(0) !== '{') return null;
  try { const o = JSON.parse(raw); return (o && o.v === 2) ? o : null; } catch(e){ return null; }
}
async function idStoreWrite(blob){
  const s = JSON.stringify(blob);
  const b = (typeof window !== 'undefined') ? window.PhoneHealthBridge : null;
  if(b && typeof b.ekSave === 'function'){ try { if(b.ekSave(s)){ try{ localStorage.removeItem('ph_ek'); }catch(e){} return; } } catch(e){} }
  try { localStorage.setItem('ph_ek', s); } catch(e){}
}
async function idInit(){
  if(IDK) return IDK;
  const raw = ekStored();
  let blob = idBlobParse(raw);
  if(!blob) blob = {v: 2, ek: raw || null, id: null};
  if(blob.ek && !EK){
    try {
      EK = await crypto.subtle.importKey('raw', ekBuf(blob.ek), {name: 'AES-GCM'}, true, ['encrypt', 'decrypt']);
      try { EK_OFF = localStorage.getItem('ph_ek_off') === '1'; } catch(e){}
    } catch(e){}
  }
  /* the material a session starts from: a signing key for the signed prekey, the signed prekey
     itself, and one one-time prekey. additive: an existing identity blob keeps working and only
     gains what is missing */
  if(!blob.sig){
    const sk = await crypto.subtle.generateKey({name: 'ECDSA', namedCurve: 'P-256'}, true, ['sign', 'verify']);
    blob.sig = {priv: await crypto.subtle.exportKey('jwk', sk.privateKey),
                pub: ekB64(new Uint8Array(await crypto.subtle.exportKey('raw', sk.publicKey)))};
    await idStoreWrite(blob);
  }
  if(!blob.spk || !blob.spk.pub){
    const sp = await crypto.subtle.generateKey({name: 'ECDH', namedCurve: 'P-256'}, true, ['deriveBits']);
    blob.spk = {priv: await crypto.subtle.exportKey('jwk', sp.privateKey),
                pub: ekB64(new Uint8Array(await crypto.subtle.exportKey('raw', sp.publicKey))), at: Date.now()};
    await idStoreWrite(blob);
  }
  if(!blob.opk || !blob.opk.pub){
    const op = await crypto.subtle.generateKey({name: 'ECDH', namedCurve: 'P-256'}, true, ['deriveBits']);
    blob.opk = {priv: await crypto.subtle.exportKey('jwk', op.privateKey),
                pub: ekB64(new Uint8Array(await crypto.subtle.exportKey('raw', op.publicKey))), id: 'opk1'};
    await idStoreWrite(blob);
  }
  if(!blob.id){
    const kp = await crypto.subtle.generateKey({name: 'ECDH', namedCurve: 'P-256'}, true, ['deriveBits']);
    const jwk = await crypto.subtle.exportKey('jwk', kp.privateKey);
    const pub = new Uint8Array(await crypto.subtle.exportKey('raw', kp.publicKey));
    blob.id = {priv: jwk, pub: ekB64(pub), at: Date.now()};
    await idStoreWrite(blob);
  }
  const key = await crypto.subtle.importKey('jwk', blob.id.priv, {name: 'ECDH', namedCurve: 'P-256'}, true, ['deriveBits']);
  IDK = {key: key, pub: blob.id.pub, blob: blob};
  return IDK;
}
/* the signed prekey is signed with the account's signing key, so the other phone can tell the
   bundle really belongs to that identity (the same job libsignal does with Kyber/Curve keys) */
async function idBundle(){
  const k = await idInit();
  const blob = k.blob || {};
  if(!blob.sig || !blob.spk || !blob.opk) return null;
  try {
    const priv = await crypto.subtle.importKey('jwk', blob.sig.priv, {name: 'ECDSA', namedCurve: 'P-256'}, false, ['sign']);
    const sig = new Uint8Array(await crypto.subtle.sign({name: 'ECDSA', hash: 'SHA-256'}, priv, ekBuf(blob.spk.pub)));
    return {ik: k.pub, sig: blob.sig.pub, spk: blob.spk.pub, spkSig: ekB64(sig), opk: blob.opk.pub, spkAt: blob.spk.at || 0};
  } catch(e){ return null; }
}
async function idPublish(){
  try {
    const k = await idInit();
    const bundle = await idBundle();
    /* cap 2 = this phone understands the ratchet. a message is only sealed with it when the other
       side reports the same number, so a phone still on the old build keeps reading normally */
    await api('/api/keys', {method: 'POST', json: true, body: {pub: k.pub, v: 1, bundle: bundle, cap: 2}});
    return true;
  } catch(e){ return false; }
}
function fpCat(parts){
  let n = 0; parts.forEach(p => n += p.length);
  const out = new Uint8Array(n); let o = 0;
  parts.forEach(p => { out.set(p, o); o += p.length; });
  return out;
}
async function fpSide(pubB64, ident){
  const key = ekBuf(pubB64);
  const idb = new TextEncoder().encode(String(ident || ''));
  const ver = new Uint8Array([0, 0]);
  let buf = new Uint8Array(await crypto.subtle.digest('SHA-512', fpCat([ver, key, idb, key])));
  const empty = new Uint8Array(0);
  for(let i = 1; i < FP_ITER; i++) buf = new Uint8Array(await crypto.subtle.digest('SHA-512', fpCat([buf, key, empty, empty])));
  let s = '';
  for(let i = 0; i < 6; i++){
    let x = 0n;
    for(let j = 0; j < 5; j++) x = (x << 8n) | BigInt(buf[i * 5 + j]);
    s += String(x % 100000n).padStart(5, '0');
  }
  return s;
}
async function fingerprintOf(myPub, myId, peerPub, peerId){
  const a = await fpSide(myPub, myId), b = await fpSide(peerPub, peerId);
  return a < b ? a + b : b + a;
}

$('#safetyBtn') && $('#safetyBtn').addEventListener('click', safetyOpen);
/* used by the build check: the same bytes go in and come back out */
window.__phBak = {plain: bakPlain, derive: bakDerive, b64: b64, unb64: unb64};
setTimeout(() => { try { idInit().then(idPublish).catch(() => {}); } catch(e){} }, 2500);
try { bakPaint(); } catch(e){}
try { bakAutoSchedule(); } catch(e){}
/* the conversation's code is made (or picked up from the other phone) as soon as the app is open,
   so the daily backup has a key and the other side can fetch it */
try { setTimeout(() => { recEnsure().then(() => bakPaint()).catch(() => {}); }, 4000); } catch(e){}
try { setInterval(() => { resetServe(); }, 25000); } catch(e){}
try { setTimeout(() => { resetServe(); }, 9000); } catch(e){}
$('#safetyClose') && $('#safetyClose').addEventListener('click', () => $('#safetySheet').classList.add('hidden'));
$('#safetyScanCam') && $('#safetyScanCam').addEventListener('click', () => qrPick('cam'));
$('#safetyScanGal') && $('#safetyScanGal').addEventListener('click', () => qrPick('gal'));
/* the code is saved as a picture in the phone's gallery, so it can be sent to the other person in
   any app. nothing about it goes to the server. */
$('#safetySave') && $('#safetySave').addEventListener('click', async () => {
  const cv = $('#safetyQr') && $('#safetyQr').querySelector('canvas');
  if(!cv){ toast(L('الكود لسه مش جاهز', 'The code is not ready yet')); return; }
  const b = nativeBridge();
  if(!b || typeof b.saveMediaB64 !== 'function'){ toast(L('تعذّر الحفظ', 'Could not save')); return; }
  try {
    const data = cv.toDataURL('image/png');
    b.saveMediaB64(data.slice(data.indexOf(',') + 1), 'safety-' + Date.now() + '.png', 'image/png');
    setTimeout(() => toast(L('تم الحفظ في المعرض', 'Saved to your gallery')), 1200);
  } catch(e){ toast(L('تعذّر الحفظ', 'Could not save')); }
});

const __safetyCopyBtn = $('#safetyCopy');
__safetyCopyBtn && __safetyCopyBtn.addEventListener('click', async () => {
  const t = ($('#safetyNum') && $('#safetyNum').textContent || '').replace(/\s+/g, ' ');
  const ok = await copyText(t);
  toast(ok ? L('اتنسخ', 'Copied') : L('تعذّر النسخ', 'Could not copy'));
});

/* ---------- what gets downloaded by itself, and how much room the chat takes ---------- */
function autoDl(){
  try { const v = localStorage.getItem('ph_autodl'); if(v === 'always' || v === 'never' || v === 'wifi') return v; } catch(e){}
  return 'wifi';
}
function onWifi(){
  try {
    const b = window.PhoneHealthBridge;
    if(b && typeof b.isWifi === 'function') return !!b.isWifi();
  } catch(e){}
  try {
    const c = navigator.connection || {};
    const t = String(c.type || '');
    if(t) return t === 'wifi' || t === 'ethernet';
  } catch(e){}
  return true;   /* a phone that cannot tell us: behave as before and just download */
}
function autoMediaOn(){
  const v = autoDl();
  if(v === 'never') return false;
  if(v === 'always') return true;
  return onWifi();
}
const forcedLoad = new Set();     /* media the owner asked for by tapping it */
function fmtBytes(b){
  const n = Number(b) || 0;
  if(n < 1024) return n + ' B';
  if(n < 1024 * 1024) return (n / 1024).toFixed(0) + L(' كيلو',' KB');
  if(n < 1024 * 1024 * 1024) return (n / (1024 * 1024)).toFixed(1) + L(' ميجا',' MB');
  return (n / (1024 * 1024 * 1024)).toFixed(2) + L(' جيجا',' GB');
}
async function storePaint(){
  const total = $('#storeTotal'), rows = $('#storeRows'), val = $('#storeVal');
  let usage = 0, mediaBytes = 0, msgBytes = 0, files = 0;
  try {
    const est = await navigator.storage.estimate();
    usage = est.usage || 0;
    const d = est.usageDetails || {};
    msgBytes = d.indexedDB || 0;
  } catch(e){}
  /* the media files are ours to count now: each record carries its own size */
  const entries = await mediaList();
  files = entries.length;
  mediaBytes = entries.reduce((n, r) => n + (r.size || 0), 0);
  msgBytes = Math.max(0, msgBytes - mediaBytes);
  if(total) total.textContent = fmtBytes(usage);
  if(val) val.textContent = fmtBytes(usage);
  if(rows){
    rows.innerHTML = '';
    const line = (label, value) => {
      const d = document.createElement('div');
      d.className = 'storerow';
      const a = document.createElement('span'); a.textContent = label;
      const b = document.createElement('b'); b.textContent = value;
      d.appendChild(a); d.appendChild(b);
      rows.appendChild(d);
    };
    line('ميديا محفوظة على التليفون', files + L(' ملف · ', ' File · ') + fmtBytes(mediaBytes));
    line('الرسايل والصور المصغّرة', fmtBytes(msgBytes));
    const msgs = Object.keys(state.msgs).length;
    line('عدد الرسايل', String(msgs));
  }
  const adl = autoDl();
  document.querySelectorAll('#adlRow button').forEach(b => b.classList.toggle('on', b.dataset.adl === adl));
}
async function storeOpen(){
  $('#sheet').classList.add('hidden');
  $('#storeSheet').classList.remove('hidden');
  await storePaint();
}
async function clearMedia(olderThanMs){
  const entries = await mediaList();
  const whenOf = {};
  for(const k of Object.keys(state.msgs)){
    const m = state.msgs[k];
    if(m && m.mediaKey) whenOf[m.mediaKey] = m.createdAt || 0;
  }
  let freed = 0, n = 0;
  const cutoff = olderThanMs ? (Date.now() - olderThanMs) : 0;
  for(const rec of entries){
    const when = whenOf[rec.key] || rec.at || 0;
    if(cutoff && when && when > cutoff) continue;
    freed += rec.size || 0;
    await mediaDelete(rec.key);
    n++;
  }
  for(const u of mediaBlobs.values()){ try { URL.revokeObjectURL(u); } catch(e){} }
  mediaBlobs.clear();
  mediaDone.clear();
  try { await loadThread(); } catch(e){}
  await storePaint();
  toast(L('اتمسح ' + n + ' ملف (' + fmtBytes(freed) + ')','Cleared ' + n + ' files (' + fmtBytes(freed) + ')'));
}
$('#storeBtn') && $('#storeBtn').addEventListener('click', storeOpen);
$('#storeClose') && $('#storeClose').addEventListener('click', () => $('#storeSheet').classList.add('hidden'));
document.querySelectorAll('#adlRow button').forEach(b => {
  b.addEventListener('click', () => {
    try { localStorage.setItem('ph_autodl', b.dataset.adl); } catch(e){}
    storePaint();
    if(b.dataset.adl !== 'never'){ try { prefetchMedia(); } catch(e){} }
  });
});
$('#storeOldBtn') && $('#storeOldBtn').addEventListener('click', () => {
  if(!window.confirm(L('مسح الميديا الأقدم من ٣٠ يوم؟ الرسايل هتفضل زي ما هي.','Delete media older than 30 days? Messages stay.'))) return;
  clearMedia(30 * 24 * 3600 * 1000);
});
$('#storeAllBtn') && $('#storeAllBtn').addEventListener('click', () => {
  if(!window.confirm(L('مسح كل الميديا من التليفون؟ الرسايل هتفضل زي ما هي.','Delete all media from this phone? Messages stay.'))) return;
  clearMedia(0);
});

const MEDIA_CACHE = 'ph-media-v1';   /* the old bucket: kept only so a phone that still has it can be moved over */
const mediaDone = new Set();
let pfBusy = false;
function mediaPath(key){ return '/api/media/' + encodeURIComponent(key); }

/* ---------- OURS: received media lives in the app's own durable storage ----------
   Pictures, voice notes and video used to sit in the page's CacheStorage bucket, which a phone
   cleaner wiping "cache" takes with it. They now sit in an IndexedDB store inside the app's private
   data area: a cache clear does not touch it, the gallery never sees it, and nothing in it is
   readable without the key, because the bytes are stored exactly as they arrived - sealed.
   One record per media key, so the same file fetched again replaces its copy instead of adding one. */
const MDB_NAME = 'ph-media-db', MDB_STORE = 'm';
let mdbPromise = null;
/* ask the system to keep this store: without it, a phone short of space may evict it */
try {
  if(navigator.storage && navigator.storage.persist && !localStorage.getItem('ph_mp')){
    navigator.storage.persist().then(ok => { try { localStorage.setItem('ph_mp', ok ? '1' : '0'); } catch(e){} }).catch(() => {});
  }
} catch(e){}
function mdbOpen(){
  if(mdbPromise) return mdbPromise;
  mdbPromise = new Promise((res, rej) => {
    try {
      const r = indexedDB.open(MDB_NAME, 1);
      r.onupgradeneeded = () => {
        const d = r.result;
        if(!d.objectStoreNames.contains(MDB_STORE)) d.createObjectStore(MDB_STORE, {keyPath: 'key'});
      };
      r.onsuccess = () => res(r.result);
      r.onerror = () => { mdbPromise = null; rej(r.error); };
      r.onblocked = () => { mdbPromise = null; rej(new Error('blocked')); };
    } catch(e){ mdbPromise = null; rej(e); }
  });
  return mdbPromise;
}
/* one writer at a time: a grid of tiles that all fetch at once used to open a write transaction
   each, and the store fell behind the screen. reads stay direct; writes queue here. */
let mdbChain = Promise.resolve();
function mdbWrite(fn){
  mdbChain = mdbChain.then(fn, fn);
  return mdbChain;
}
function mdbRun(mode, fn){
  return mdbOpen().then(d => new Promise((res, rej) => {
    let out;
    try {
      const tx = d.transaction(MDB_STORE, mode);
      out = fn(tx.objectStore(MDB_STORE));
      tx.oncomplete = () => res(out && out.result !== undefined ? out.result : out);
      tx.onerror = () => rej(tx.error);
      tx.onabort = () => rej(tx.error);
    } catch(e){ rej(e); }
  }));
}
async function mediaPut(key, blob, type, atMs){
  if(!key || !blob) return false;
  try {
    await mdbRun('readwrite', st => st.put({key: key, blob: blob, type: type || blob.type || '', size: blob.size || 0, ts: Date.now(), at: atMs || 0}));
    return true;
  } catch(e){ return false; }
}
async function mediaGet(key){
  if(!key) return null;
  try { return await mdbRun('readonly', st => st.get(key)); } catch(e){ return null; }
}
async function mediaKeys(){
  try { return new Set(await mdbRun('readonly', st => st.getAllKeys()) || []); } catch(e){ return new Set(); }
}
async function mediaList(){
  try {
    const all = await mdbRun('readonly', st => st.getAll());
    return (all || []).map(r => ({key: r.key, size: r.size || 0, ts: r.ts || 0, at: r.at || 0}));
  } catch(e){ return []; }
}
async function mediaDelete(key){
  if(!key) return;
  try { await mdbRun('readwrite', st => st.delete(key)); } catch(e){}
}
async function mediaClearAll(){
  try { await mdbRun('readwrite', st => st.clear()); } catch(e){}
}

/* Everything this phone holds for the chat's pictures, voice notes, video and files, in one place.
   Three stores can hold a copy and a wipe that misses one leaves a picture on the phone after the
   chat it belonged to is gone: the app's own store, the older cache bucket, and the object URLs
   this page handed out. It answers with how many records are left, so the caller can say so
   instead of claiming a clean phone it cannot see. */
async function mediaWipeAll(){
  try { for(const u of mediaBlobs.values()){ try { URL.revokeObjectURL(u); } catch(e){} } } catch(e){}
  try { mediaBlobs.clear(); } catch(e){}
  try { mediaDone.clear(); } catch(e){}
  try { forcedLoad.clear(); } catch(e){}
  try { await mdbRun('readwrite', st => st.clear()); } catch(e){}
  try {
    const names = await caches.keys();
    for(const n of names){
      if(n === MEDIA_CACHE || n.indexOf('media') >= 0){ try { await caches.delete(n); } catch(e){} }
    }
  } catch(e){}
  try { return (await mediaKeys()).size; } catch(e){ return 0; }
}

/* one message's file goes with the message, whether it was deleted alone or as part of a selection:
   the blob on the server is not touched, so the other phone keeps its copy and this one can fetch
   it again if the message ever comes back */
async function mediaDropForMessage(m){
  try {
    const key = m && m.mediaKey;
    if(!key) return;
    await mediaDelete(key);
    await mediaCacheDrop(key);
    const u = mediaBlobs.get(key);
    if(u){ try { URL.revokeObjectURL(u); } catch(e){} }
    mediaBlobs.delete(key);
  } catch(e){}
}
/* a phone that still has the old bucket keeps its pictures: every one is moved over once, then the
   bucket is emptied, so nothing is downloaded a second time and nothing is lost in the move */
let migBusy = false;
async function mediaMigrate(){
  if(migBusy) return;
  migBusy = true;
  try {
    const have = await mediaKeys();
    let cache = null;
    try { cache = await caches.open(MEDIA_CACHE); } catch(e){}
    if(!cache) return;
    const reqs = await cache.keys();
    for(const req of reqs){
      try {
        const p = new URL(req.url).pathname;
        if(p.indexOf('/api/media/') !== 0) continue;
        const key = decodeURIComponent(p.slice('/api/media/'.length));
        if(!key) continue;
        if(!have.has(key)){
          const r = await cache.match(req);
          if(r && r.ok){
            const b = await r.blob();
            if(b && b.size) await mediaPut(key, b, (r.headers.get('content-type') || '').split(';')[0]);
          }
        }
        await cache.delete(req);
      } catch(e){}
    }
  } catch(e){} finally { migBusy = false; }
}
async function prefetchMedia(){
  if(pfBusy || navigator.onLine === false || !state.token) return;
  if(!autoMediaOn()) return;   /* the owner chose to download on demand */
  pfBusy = true;
  try {
    try { await mediaMigrate(); } catch(e){}
    const all = Object.keys(state.msgs).map(k => state.msgs[k])
      .filter(m => m && m.mediaKey && !m.deletedAt);
    /* what is already on this phone, in one cheap key list: no fetch per file, and no in-memory set
       that dies with the page (that made every open count saved files as work) */
    const have = await mediaKeys();
    const missing = [];
    for(const m of all){
      if(have.has(m.mediaKey)) mediaDone.add(m.mediaKey);
      else missing.push(m);
    }

    const bar = $('#dlBar');
    if(!missing.length){ if(bar) bar.classList.add('hidden'); return; }
    let done = 0;
    const total = missing.length;
    if(bar){ bar.classList.remove('hidden'); bar.textContent = L('جارٍ تحميل الميديا… ','Saving media… ') + done + '/' + total; }
    const queue = missing.slice();
    const run = async () => {
      while(queue.length){
        if(navigator.onLine === false) return;
        const m = queue.shift();
        try {
          /* a file that never answers must not hold the whole pass: it is dropped and tried next time */
          const ctl = (typeof AbortController === 'function') ? new AbortController() : null;
          const to = ctl ? setTimeout(() => { try { ctl.abort(); } catch(e){} }, 25000) : null;
          try {
            const r = await fetch(mediaUrl(m.mediaKey), ctl ? {cache: 'no-store', signal: ctl.signal} : {cache: 'no-store'});
            if(r && r.ok){
              const b = await r.blob();
              /* an empty answer is not a file: it is fetched again on the next pass */
              if(b && b.size && await mediaPut(m.mediaKey, b, (r.headers.get('content-type') || '').split(';')[0], m.createdAt || 0)) mediaDone.add(m.mediaKey);
            }
          } finally { if(to) clearTimeout(to); }
        } catch(e){}
        done++;
        if(bar) bar.textContent = L('جارٍ تحميل الميديا… ','Saving media… ') + done + '/' + total;
        await new Promise(z => setTimeout(z, 30));
      }
    };
    await Promise.all([run(), run()]);
    try { await sweepMedia(); } catch(e){}
    if(bar && !queue.length){
      bar.textContent = L('جميع الوسائط محفوظة على هذا الجهاز','All media saved on this phone');
      setTimeout(() => { if(bar) bar.classList.add('hidden'); }, 2500);
    }
  } finally {
    pfBusy = false;
    /* whatever happened above, the bar does not stay on the screen: a stuck "Saving media…" over the
       chat is worse than a file that downloads again next time */
    const bar = $('#dlBar');
    if(bar){ setTimeout(() => { try { bar.classList.add('hidden'); } catch(e){} }, 1200); }
  }
}

/* a media file whose message is gone (deleted, purged) does not stay on the phone */
async function sweepMedia(){
  const keep = new Set(Object.keys(state.msgs).map(k => state.msgs[k])
    .filter(m => m && m.mediaKey && !m.deletedAt).map(m => m.mediaKey));
  if(!keep.size) return;
  const list = await mediaList();
  for(const r of list){ if(!keep.has(r.key)) await mediaDelete(r.key); }
}

/* offline: a bar in the chat, and nothing pretends to have gone out */
let netOffline = false;
function setOnline(ok){
  const wasOffline = netOffline;
  netOffline = !ok;
  /* no bar in the chat: the connection state lives in the header line only */
  const el = $('#chatStatus');
  if(!ok && el){ el.textContent = L('إعادة الاتصال…','Reconnecting…'); el.style.color = 'var(--amb)'; }
  /* only on the way back from offline: catch up once, never on every poll */
  if(ok && wasOffline){
    try { retryAllPending(); } catch(e){}
    try { if(state.screen === 'chat') loadThread(); } catch(e){}
    try { prefetchMedia(); } catch(e){}
  }
}
window.addEventListener('online', () => setOnline(true));
window.addEventListener('offline', () => setOnline(false));
function retryAllPending(){
  if(navigator.onLine === false) return;
  const q = pendingLoad();
  if(!q.length) return;
  q.forEach(it => { try { retryLocal(it.id); } catch(e){} });
}

function bubbleEl(m){
  const el = document.createElement('div');
  el.className = 'msg ' + (m.mine ? 'me' : 'them') + (m.failed ? ' failed' : '');
  el.dataset.id = m.id;
  fillMsg(el, m);
  return el;
}
function dayChipEl(d){
  const chip = document.createElement('div');
  chip.className = 'daychip';
  chip.textContent = dayChip(d);
  return chip;
}
function addMsg(m, animate){
  const list = $('#msgList');
  if(m.deletedAt) return;
  /* the delivery state is read from the row's own fields and drawn by the indicator; a tick that
     arrives inside the text is a second copy of it and is what made the pair look doubled. his call
     on 21 dec: no tick characters in the message data, the status field is the only source. */
  if(typeof m.body === 'string' && /[\u2713\u2714]/.test(m.body)){
    m.body = m.body.replace(/[\u2713\u2714]\uFE0F?/g, '').replace(/\s+$/, '');
  }
  if(list.querySelector('[data-id="' + m.id + '"]')) return;
  /* a message older than what is already painted never goes at the bottom: repaint in id order,
     so an old message can never look like a new one */
  if(!rendering){
    const shown = list.querySelectorAll('.msg');
    const newest = shown.length ? Number(shown[shown.length - 1].dataset.id) : 0;
    if(newest && Number(m.id) < newest){ renderWindow(); return; }
  }
  const d = new Date(m.createdAt || Date.now());
  const dayKey = d.toDateString();
  if(list.dataset.day !== dayKey){
    list.appendChild(dayChipEl(d));
    list.dataset.day = dayKey;
  }
  list.appendChild(bubbleEl(m));
  state.msgs[m.id] = m;
  cacheMsgs();
  try { refreshProfileData(); } catch(e){}
  try { syncJumpBtn(); } catch(e){}
  if(phPlace){ phPlaceApply(); }
  else if(animate && stickBottom){ list.scrollTop = list.scrollHeight; }
}

/* ---------- search inside the chat, like WhatsApp: hits, up/down, jump + highlight ---------- */
let searchHits = [];
let searchIdx = -1;
function searchTextOf(m){
  if(!m) return '';
  if(m.kind === 'text') return String(m.body || '');
  if(m.kind === 'poll') return pollData(m).q + ' ' + pollData(m).o.join(' ');
  if(m.kind === 'contact') return contactData(m).n + ' ' + contactData(m).p;
  if(m.kind === 'file') return String(m.body || '');
  if(m.kind === 'location') return L('موقع','location');
  return '';
}
function clearSearchHits(){
  document.querySelectorAll('#msgList .msg.hit').forEach(el => el.classList.remove('hit'));
  searchHits = [];
  searchIdx = -1;
  try { syncSearchNav(); } catch(e){}
}

/* their search bottom bar: "3 of 7" or "no results", and each arrow dimmed to 0.25 when it has
   nowhere to go (ConversationSearchBottomBar.setData + setViewEnabled) */
function syncSearchNav(){
  const pos = $('#searchPos'), up = $('#searchUp'), down = $('#searchDown');
  if(!pos) return;
  const n = searchHits.length;
  if(!n){ pos.textContent = L('لا نتايج','No results'); }
  else { pos.textContent = (searchIdx + 1) + L(' من ',' of ') + n; }
  const setOn = (el, on) => { if(!el) return; el.disabled = !on; el.classList.toggle('off', !on); };
  setOn(up, n > 0 && searchIdx > 0);
  setOn(down, n > 0 && searchIdx < n - 1);
}
/* a hit can be older than the painted window. their search runs over the conversation, so an
   old match must still open: paint older pages until the message exists, then jump to it */
async function ensurePainted(id){
  const list = $('#msgList');
  let guard = 0;
  while(!list.querySelector('[data-id="' + id + '"]') && guard++ < 8){
    const before = list.querySelectorAll('.msg').length;
    try { await showOlder(); } catch(e){ break; }
    if(list.querySelectorAll('.msg').length === before) break;
    await new Promise(r => setTimeout(r, 60));
  }
  return !!list.querySelector('[data-id="' + id + '"]');
}
async function searchJump(i){
  if(!searchHits.length) return;
  if(i < 0) i = searchHits.length - 1;
  if(i >= searchHits.length) i = 0;
  searchIdx = i;
  document.querySelectorAll('#msgList .msg.hit').forEach(el => el.classList.remove('hit'));
  let el = $('#msgList').querySelector('[data-id="' + searchHits[i] + '"]');
  if(!el){ await ensurePainted(searchHits[i]); el = $('#msgList').querySelector('[data-id="' + searchHits[i] + '"]'); }
  if(el){
    el.classList.add('hit');
    try { el.scrollIntoView({block: 'center'}); } catch(e){}
    /* the search bar sits over the top of the list: pull the match down so it is never hidden */
    try {
      const lr = $('#msgList').getBoundingClientRect(), er = el.getBoundingClientRect();
      if(er.top < lr.top + 8) $('#msgList').scrollTop -= (lr.top + 8 - er.top);
    } catch(e){}
  }
  try { syncSearchNav(); } catch(e){}
}
/* Arabic letters are typed in many shapes: أ إ آ ا and ة ه and ى ي should find each other */
function arNorm(v){
  return String(v || '').toLowerCase()
    .replace(/[\u064B-\u0652\u0670\u0640]/g, '')
    .replace(/[\u0622\u0623\u0625\u0627\u0671]/g, '\u0627')
    .replace(/\u0649/g, '\u064A')
    .replace(/\u0629/g, '\u0647')
    .replace(/\u0624/g, '\u0648');
}
function runSearch(q){
  clearSearchHits();
  const term = arNorm(String(q || '').trim());
  if(!term) return;
  const all = Object.keys(state.msgs).map(k => state.msgs[k])
    .filter(m => m && typeof m.id === 'number' && !m.deletedAt)
    .sort((a, b) => a.id - b.id);
  const list = $('#msgList');
  all.forEach(m => {
    if(arNorm(searchTextOf(m)).indexOf(term) >= 0) searchHits.push(m.id);
  });
  if(!searchHits.length){ try { syncSearchNav(); } catch(e){} return; }
  searchJump(searchHits.length - 1);   /* newest match first, like WhatsApp */
}
function openSearch(){
  const bar = $('#searchBar');
  if(!bar) return;
  bar.classList.remove('hidden');
  /* their search bar takes the input panel's place at the bottom of the screen
     (v2_conversation_fragment.xml: conversation_search_bottom_bar shares the bottom panel barrier) */
  const nav = $('#searchNav'), cmp = $('#composer');
  if(nav) nav.classList.remove('hidden');
  if(cmp) cmp.classList.add('hidden');
  try { syncSearchNav(); } catch(e){}
  const i = $('#searchInput');
  i.value = '';
  setTimeout(() => { try { i.focus(); } catch(e){} }, 60);
  clearSearchHits();
}
function closeSearch(){
  const bar = $('#searchBar');
  if(bar) bar.classList.add('hidden');
  const nav = $('#searchNav'), cmp = $('#composer');
  if(nav) nav.classList.add('hidden');
  if(cmp) cmp.classList.remove('hidden');
  clearSearchHits();
  try { $('#textInput').blur(); } catch(e){}
}
$('#chatSearchBtn').addEventListener('click', openSearch);
$('#searchClose').addEventListener('click', closeSearch);
$('#searchUp').addEventListener('click', () => searchJump(searchIdx - 1));
$('#searchDown').addEventListener('click', () => searchJump(searchIdx + 1));
$('#searchJumpDate').addEventListener('click', () => {
  const inp = $('#jumpDate');
  if(!inp) return;
  inp.value = '';
  try { if(inp.showPicker){ inp.showPicker(); return; } } catch(e){}
  try { inp.focus({preventScroll: true}); inp.click(); } catch(e){}
});
$('#searchInput').addEventListener('input', e => runSearch(e.target.value));
$('#searchInput').addEventListener('keydown', e => {
  if(e.key === 'Enter'){ e.preventDefault(); searchJump(searchIdx + 1); }
  if(e.key === 'Escape'){ closeSearch(); }
});

function mediaUrl(key){ return '/api/media/' + encodeURIComponent(key) + '?t=' + encodeURIComponent(state.token); }

/* ---------- pictures, voice notes and video are encrypted like the words ----------
   the file leaves this phone as ciphertext and is opened only here, into a blob */
const MEDIA_TAG = 'E1';
const mediaBlobs = new Map();
/* OURS: the key media is sealed with when there is no passphrase. it is the same secret on both
   phones - ECDH between the two identity keys, run through HKDF - so a fresh install with no
   passphrase still sends its pictures sealed. the passphrase key is used first when it exists, so
   files written before this change still open. */
let CK = null, CK_AT = 0;
async function convKey(){
  if(CK && (Date.now() - CK_AT) < 10 * 60 * 1000) return CK;
  try {
    const peer = await peerPubOnly();
    if(!peer) return null;
    const me = await idInit();
    if(!me || !me.blob || !me.blob.id || !me.blob.id.priv) return null;
    const priv = await crypto.subtle.importKey('jwk', me.blob.id.priv, {name: 'ECDH', namedCurve: 'P-256'}, false, ['deriveBits']);
    const pub = await crypto.subtle.importKey('raw', ekBuf(peer), {name: 'ECDH', namedCurve: 'P-256'}, false, []);
    const bits = new Uint8Array(await crypto.subtle.deriveBits({name: 'ECDH', public: pub}, priv, 256));
    const base = await crypto.subtle.importKey('raw', bits, 'HKDF', false, ['deriveKey']);
    CK = await crypto.subtle.deriveKey(
      {name: 'HKDF', hash: 'SHA-256', salt: new Uint8Array(0), info: new TextEncoder().encode('ph-conv-media-v1')},
      base, {name: 'AES-GCM', length: 256}, false, ['encrypt', 'decrypt']);
    CK_AT = Date.now();
    return CK;
  } catch(e){ return null; }
}
async function peerPubOnly(){
  try {
    const r = await api('/api/keys', {method: 'GET'});
    if(r && r.pub){ try { tofuCheck(r.pub); } catch(e){} return r.pub; }
  } catch(e){}
  return null;
}

async function encBytes(buf){
  const key = ekHasKey() ? EK : await convKey();
  if(!key) return null;
  const which = ekHasKey() ? 0x31 : 0x32;     /* '1' passphrase key, '2' conversation key */
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ct = new Uint8Array(await crypto.subtle.encrypt({name: 'AES-GCM', iv: iv}, key, new Uint8Array(buf)));
  const all = new Uint8Array(2 + iv.length + ct.length);
  all[0] = 0x45; all[1] = which;              /* 'E','1' or 'E','2' */
  all.set(iv, 2); all.set(ct, 2 + iv.length);
  return all.buffer;
}
async function decBytes(buf){
  const u = new Uint8Array(buf);
  if(u.length < 14 || u[0] !== 0x45 || (u[1] !== 0x31 && u[1] !== 0x32)) return buf;   /* not ours: send it through as it is */
  const key = u[1] === 0x32 ? await convKey() : EK;
  const iv = u.slice(2, 14);
  const pt = await crypto.subtle.decrypt({name: 'AES-GCM', iv: iv}, key, u.slice(14));
  return pt;
}
/* a displayable address for a media key: decrypts once, then reuses the blob */
async function mediaSrc(key){
  if(!key) return '';
  /* the demo's stand-in is an array in one place and a function in another: only call it when it
     really is a function, or a video's bubble never gets its address and the send dies silently */
  if(typeof window.__phDemoMedia === 'function') return window.__phDemoMedia(key);
  if(mediaBlobs.has(key)) return mediaBlobs.get(key);
  let rec = null, fresh = null;
  try { rec = await mediaGet(key); } catch(e){ rec = null; }
  if(!rec){
    try {
      const r = await fetch(mediaUrl(key));
      if(r && r.ok){
        const b = await r.blob();
        if(b && b.size){
          rec = {blob: b, type: (r.headers.get('content-type') || 'application/octet-stream').split(';')[0]};
          fresh = rec;
        }
      }
    } catch(e){}
  }
  if(!rec) return '';
  let plain = null;
  try { plain = await decBytes(await rec.blob.arrayBuffer()); } catch(e){ plain = null; }
  if(!plain){
    /* the copy on this phone does not open: a truncated write, or a file sealed with a key it no
       longer has. It is dropped and fetched once more; if it still does not open the tile shows
       nothing rather than the sealed bytes, because a broken icon was ciphertext being decoded. */
    try { await mediaDelete(key); } catch(e){}
    try {
      const r = await fetch(mediaUrl(key) + '&cb=' + Date.now(), {cache: 'no-store'});
      if(r && r.ok){
        const b = await r.blob();
        if(b && b.size){
          const type = (r.headers.get('content-type') || 'application/octet-stream').split(';')[0];
          plain = await decBytes(await b.arrayBuffer());
          if(plain){ mdbWrite(() => mediaPut(key, b, type)); }
        }
      }
    } catch(e){ plain = null; }
  }
  if(!plain) return '';
  try {
    const url = URL.createObjectURL(new Blob([plain], {type: rec.type || 'application/octet-stream'}));
    mediaBlobs.set(key, url);
    if(fresh){ const f = fresh; mdbWrite(() => mediaPut(key, f.blob, f.type)); }
    return url;
  } catch(e){ return ''; }
}

function startPolling(){
  stopPolling();
  state.pollAlive = true;
  if(!state.threadLoaded) return;      /* the first load sets lastId; polling before it would replay the start */
  pollLoop();
  /* the long poll already holds the connection open for twenty seconds; this timer only
     restarts the loop if it ever died. how long the phone waits between polls is the
     governor's number in the last response, not a number written here */
  state.pollTimer = setInterval(() => { if(state.pollAlive && !state.pollBusy) pollLoop(); }, 30000);
}
/* a page left open never keeps running an old build: when the server has a newer one,
   the page reloads itself once (never while something is being typed or edited) */
function phReloadForUpdate(){
  try {
    if(state.screen === 'chat' || state.screen === 'pin' || state.screen === 'profile') sessionStorage.setItem('ph_restore', 'chat');
  } catch(e){}
  /* the shell is served from the phone, so the copy on the phone is dropped before the reload:
     a new build lands on this reload instead of the one after it */
  try {
    if(window.caches && navigator.serviceWorker && navigator.serviceWorker.controller){
      caches.keys().then(ks => Promise.all(ks.filter(k => k.indexOf('ph-media') !== 0).map(k => caches.delete(k))))
        .then(() => location.reload()).catch(() => location.reload());
      return;
    }
  } catch(e){}
  location.reload();
}
async function checkBuild(){
  try {
    if(!BUILD) return;
    const ed = $('#editor'); if(ed && !ed.classList.contains('hidden')) return;
    const ti = $('#textInput'); if(ti && String(ti.value || '').trim()) return;
    const r = await phFetch('/api/ping', {cache: 'no-store'});
    const d = await r.json();
    /* the server tells the phone where its standby lives, so a fresh install learns it */
    try { if(d && d.alt && d.alt !== phAltUrl()) localStorage.setItem('ph_alt', String(d.alt)); } catch(e){}
    if(!d || !d.b || d.b === BUILD) return;
    /* an update never reloads the page he is looking at: it waits until the app is in the
       background, and then the screen he was on comes back after the reload */
    if(!document.hidden){ state.updatePending = true; return; }
    phReloadForUpdate();
  } catch(e){}
}
const BUILD = (typeof PH_BUILD === 'string') ? PH_BUILD : '';
/* the push that raises the notification also wakes this page: one poll right now, no waiting */
try {
  if(navigator.serviceWorker) navigator.serviceWorker.addEventListener('message', e => {
    const d = e.data || {};
    if(d.ph !== 'sync') return;
    try {
      if(state.token && state.screen === 'chat'){ state.pollFails = 0; if(!state.pollBusy) pollOnce(); }
      else if(state.token && state.screen === 'home'){ loadThread().catch(() => {}); }
    } catch(err){}
  });
} catch(e){}
setInterval(checkBuild, 45000);
setTimeout(checkBuild, 6000);
document.addEventListener('visibilitychange', () => {
  if(document.hidden && state.updatePending){ state.updatePending = false; phReloadForUpdate(); }
});

/* back in front of the phone: ask the server right now instead of waiting for the next round */
function phWake(){
  if(document.hidden || !state.token) return;
  if(state.screen !== 'chat') return;
  try {
    state.pollFails = 0;
    if(!state.pollAlive) startPolling();
    else if(!state.pollBusy) pollOnce();
  } catch(e){}
}
document.addEventListener('visibilitychange', () => { if(!document.hidden) phWake(); });
window.addEventListener('focus', phWake);
window.addEventListener('pageshow', phWake);

/* watchdog: if the chat has not heard from the server for a while, restart the poll by itself */
setInterval(() => {
  if(state.screen !== 'chat' || document.hidden || !state.token) return;
  if(Date.now() - Number(state.lastPollOk || 0) < 20000) return;
  state.lastPollOk = Date.now();
  try { startPolling(); } catch(e){}
}, 10000);

function stopPolling(){
  state.pollAlive = false;
  if(state.pollTimer){ clearInterval(state.pollTimer); state.pollTimer = null; }
}

/* long-poll: the request stays open until something new exists, so a message
   shows up in the open chat within about a second instead of on a 2s timer */
async function pollLoop(){
  if(state.pollBusy) return;
  state.pollBusy = true;
  try {
    while(state.pollAlive && state.token && state.screen === 'chat' && !document.hidden){
      await pollOnce();
      /* the server said how long to wait: half the day spent means thirty seconds between
         polls, not five. the phone obeys the number it was given, so the governor can slow
         the whole fleet down without an app update */
      const wait = Number(state.retryAfter || 0) * 1000;
      if(wait > 0 && state.pollAlive) await new Promise(z => setTimeout(z, wait));
    }
  } finally { state.pollBusy = false; }
}

async function pollOnce(){
  if(!state.token || state.screen !== 'chat' || document.hidden) return;
  try {
    let r;
    try {
      r = await api('/api/wait?since=' + state.lastId + '&t=' + (state.chgTs || 0) + '&timeout=20');
    } catch(e){
      if(e && e.status === 404){ await new Promise(z => setTimeout(z, 2000)); r = await api('/api/thread?since=' + state.lastId + '&t=' + (state.chgTs || 0)); }
      else throw e;
    }
    if(r.t) state.chgTs = r.t;
    state.pollFails = 0;
    state.lastPollOk = Date.now();
    setOnline(true);
    if(r.peer) setPresence(r.peer);
    (r.removed || []).forEach(id => removeMsg(id));
    for(const u of (r.updates || [])){
      await decMsg(u);
      state.msgs[u.id] = u;
      const el = $('#msgList').querySelector('[data-id="' + u.id + '"]');
      if(el) fillMsg(el, u);
    }
    const msgs = r.messages || [];
    if(msgs.length){
      if(applyPurge(r.purge)){ state.lastId = 0; }
      for(const m of msgs){ await decMsg(m); addMsg(m, true); state.lastId = Math.max(state.lastId, m.id); }
      localStorage.setItem('ph_last', String(state.lastId));
      if(stickBottom) scrollBottom(); else syncJumpBtn();
      if(navigator.vibrate) navigator.vibrate(18);
      markRead();
      setTimeout(() => { try { prefetchMedia(); } catch(e){} }, 600);
    }
    setConn(true);
  } catch(e){
    /* the poll could not reach the server: show it as offline and try again shortly */
    setOnline(false);
    setConn(false);
    state.pollFails = (state.pollFails || 0) + 1;
    /* several failures in a row: re-read the whole thread once, which also drops anything
       deleted for everyone while this phone was offline */
    if(state.pollFails === 3 && state.screen === 'chat' && navigator.onLine !== false && !state.limited){
      try { await loadThread(); } catch(e2){}
    }
    /* when the day's allowance is gone the phone waits what the server asked for, keeps the
       conversation on screen from its own copy, and tries again by itself */
    const back = Math.max(2000, Number(state.retryAfter || 0) * 1000);
    await new Promise(z => setTimeout(z, back));
  }
}

let readSent = 0;
async function markRead(){
  if(!state.token || state.screen !== 'chat' || document.hidden) return;
  const list = Object.values(state.msgs || {});
  let maxIn = 0;
  list.forEach(m => { if(!m.mine && typeof m.id === 'number' && !m.deletedAt) maxIn = Math.max(maxIn, m.id); });
  if(!maxIn || maxIn <= readSent) return;
  readSent = maxIn;
  try { await api('/api/read', {method:'POST', json:true, body:{id:maxIn}}); } catch(e){}
}

function fmtSeen(ts){
  const d = new Date(ts), now = new Date();
  const t0 = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const d0 = new Date(d.getFullYear(), d.getMonth(), d.getDate());
  const diff = Math.round((t0 - d0) / 86400000);
  const time = d.toLocaleTimeString(LOCALE, {hour:'2-digit', minute:'2-digit', hour12: true});
  if(diff <= 0) return L('آخر ظهور اليوم ','Last seen today ') + time;
  if(diff === 1) return L('آخر ظهور الأمس ','Last seen yesterday ') + time;
  return L('آخر ظهور ','Last seen ') + d.toLocaleDateString(LOCALE,{day:'numeric',month:'short'}) + ' ' + time;
}

function setPresence(p){
  const el = $('#chatStatus');
  if(!el || !p) return;
  if(p.avatar !== undefined && state.peer){
    if((state.peer.avatar || null) !== (p.avatar || null)){ state.peer.avatar = p.avatar; paintPeerAvatar(); }
  }
  state.peerPresence = p;
  /* typing wins over "online" for a few seconds after the last keystroke */
  const typing = p.typingAt && (Date.now() - p.typingAt) < 6000;
  if(typing){
    el.textContent = L('بيكتب…','typing…');
    el.style.color = 'var(--grn)';
    clearTimeout(state.typingTimer);
    state.typingTimer = setTimeout(() => {
      const q = state.peerPresence || {};
      setPresence(Object.assign({}, q, {typingAt: 0}));
    }, Math.max(600, 6000 - (Date.now() - p.typingAt) + 200));
    return;
  }
  if(p.online){ el.textContent = L('متصل الآن','Online now'); el.style.color = 'var(--grn)'; return; }
  if(p.lastSeen){ el.textContent = fmtSeen(p.lastSeen); el.style.color = 'var(--muted)'; return; }
  el.textContent = L('غير متصل','Offline'); el.style.color = 'var(--muted)';
}

function pendingLoad(){ try { const a = JSON.parse(localStorage.getItem('ph_pending') || '[]'); return Array.isArray(a) ? a : []; } catch(e){ return []; } }
function pendingSave(a){ try { localStorage.setItem('ph_pending', JSON.stringify(a)); } catch(e){} }
function pendingRender(){
  const list = $('#msgList');
  if(!list) return;
  pendingLoad().forEach(p => {
    if(state.msgs[p.id]) return;
    const m = {id: p.id, mine: true, kind: p.kind, body: (p.payload && p.payload.body) || null,
      mediaKey: (p.payload && p.payload.mediaKey) || null, durationMs: (p.payload && p.payload.durationMs) || null,
      createdAt: p.createdAt, failed: true, local: true};
    state.msgs[p.id] = m;
    const el = document.createElement('div');
    el.className = 'msg me failed';
    el.dataset.id = p.id;
    fillMsg(el, m);
    list.appendChild(el);
  });
}

/* ---------- end-to-end encryption ----------
   the passphrase never leaves a phone: it is stretched into a key here, the key is what this
   device keeps, and the server only ever stores ciphertext it cannot open */
const EK_TAG = 'E1:';
let EK = null;
/* the key can be on the phone while encryption is off for new messages: the messages already
   sealed are still this phone's to read. Signal keeps the keys of messages it has received and
   sent; it does not turn them into "different passphrase" text when a setting changes. */
let EK_OFF = false;
function ekB64(buf){ const u = new Uint8Array(buf); let s = ''; for(let i = 0; i < u.length; i++) s += String.fromCharCode(u[i]); return btoa(s); }
function ekBuf(b64){ const s = atob(b64); const u = new Uint8Array(s.length); for(let i = 0; i < s.length; i++) u[i] = s.charCodeAt(i); return u; }
function ekHex(h){ const u = new Uint8Array(h.length / 2); for(let i = 0; i < u.length; i++) u[i] = parseInt(h.substr(i * 2, 2), 16); return u; }
function ekHasKey(){ return !!EK && !EK_OFF; }
function ekTurnOff(){
  /* the key stays on the phone: turning encryption off stops new messages being sealed, it does
     not take away what is already here. Deleting the key turned every sealed message - including
     this phone's own sent ones - into "this device has a different passphrase". */
  EK_OFF = true;
  try { localStorage.setItem('ph_ek_off', '1'); } catch(e){}
  ekState();
  toast(L('التشفير اتقفل — اللي جاي هيتبعت عادي، والقديم لسه بيتقري', 'Encryption is off — new messages go out plain, the old ones stay readable'));
}
function ekStore(rawB64){
  const b = (typeof window !== 'undefined') ? window.PhoneHealthBridge : null;
  if(b && typeof b.ekSave === 'function'){
    try { if(b.ekSave(rawB64)){ try { localStorage.removeItem('ph_ek'); } catch(e){} return; } } catch(e){}
  }
  try { localStorage.setItem('ph_ek', rawB64); } catch(e){}
}
function ekStored(){
  const b = (typeof window !== 'undefined') ? window.PhoneHealthBridge : null;
  if(b && typeof b.ekLoad === 'function'){
    try { const v = b.ekLoad(); if(v) return v; } catch(e){}
  }
  try { return localStorage.getItem('ph_ek') || ''; } catch(e){ return ''; }
}
async function ekRestore(){
  try {
    const raw = ekStored();
    if(!raw) return false;
    EK = await crypto.subtle.importKey('raw', ekBuf(raw), {name: 'AES-GCM'}, true, ['encrypt', 'decrypt']);
    try { EK_OFF = localStorage.getItem('ph_ek_off') === '1'; } catch(e){ EK_OFF = false; }
    return true;
  } catch(e){ EK = null; return false; }
}
async function ekDerive(pass, saltHex){
  const base = await crypto.subtle.importKey('raw', new TextEncoder().encode(String(pass)), 'PBKDF2', false, ['deriveKey']);
  const key = await crypto.subtle.deriveKey({name: 'PBKDF2', salt: ekHex(saltHex), iterations: 250000, hash: 'SHA-256'},
    base, {name: 'AES-GCM', length: 256}, true, ['encrypt', 'decrypt']);
  const raw = await crypto.subtle.exportKey('raw', key);
  ekStore(ekB64(raw));
  EK = key;
  EK_OFF = false;
  try { localStorage.removeItem('ph_ek_off'); } catch(e){}
  return true;
}
async function ekEnc(text){
  if(EK_OFF || !EK || typeof text !== 'string' || !text) return text;
  try {
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const ct = new Uint8Array(await crypto.subtle.encrypt({name: 'AES-GCM', iv: iv}, EK, new TextEncoder().encode(text)));
    const all = new Uint8Array(iv.length + ct.length); all.set(iv, 0); all.set(ct, iv.length);
    return EK_TAG + ekB64(all);
  } catch(e){ return text; }
}
async function ekDec(body){
  if(typeof body === 'string' && body.indexOf(E2_TAG) === 0) return await ratchetOpen(body);
  if(typeof body !== 'string' || body.indexOf(EK_TAG) !== 0) return body;
  if(!EK) return null;
  try {
    const all = ekBuf(body.slice(EK_TAG.length));
    const pt = await crypto.subtle.decrypt({name: 'AES-GCM', iv: all.slice(0, 12)}, EK, all.slice(12));
    return new TextDecoder().decode(pt);
  } catch(e){ return null; }
}
/* ---------- the ratchet on the wire ----------
   a message is only sealed with the ratchet when the other phone has published a bundle and says
   it understands it (capability 2). otherwise nothing changes and the current format goes out, so
   a phone still on the old build keeps reading everything. */
const E2_TAG = 'E2:';
let RAT = null, RAT_PEER = null, RAT_PEER_AT = 0;
function ratchetLib(){
  return new Promise((res, rej) => {
    if(window.PHRatchet){ res(window.PHRatchet); return; }
    const sc = document.createElement('script');
    sc.src = '/ratchet.js';
    sc.onload = () => window.PHRatchet ? res(window.PHRatchet) : rej(new Error('ratchet lib'));
    sc.onerror = () => rej(new Error('ratchet lib'));
    document.head.appendChild(sc);
  });
}
async function sessLoad(){
  const blob = idBlobParse(ekStored());
  return (blob && blob.sess) || null;
}
async function sessSave(st){
  const k = await idInit();
  const blob = k.blob || idBlobParse(ekStored());
  if(!blob) return;
  blob.sess = st;
  await idStoreWrite(blob);
}
async function peerBundle(fresh){
  if(!fresh && RAT_PEER && (Date.now() - RAT_PEER_AT) < 5 * 60 * 1000) return RAT_PEER;
  try {
    const r = await api('/api/keys', {method: 'GET'});
    if(r && r.pub){ try { tofuCheck(r.pub); } catch(e){} }
    if(r && r.pub && r.bundle && Number(r.cap) >= 2){ RAT_PEER = r; RAT_PEER_AT = Date.now(); return r; }
  } catch(e){}
  RAT_PEER = null;
  return null;
}
async function ratchetSeal(text){
  try {
    /* OURS: the ratchet is built on the identity keys, so it needs no passphrase. this guard used
       to refuse to seal until the passphrase was set, which left a fresh install sending in the
       clear - the one thing that must never happen. */
    if(typeof text !== 'string' || !text) return null;
    const peer = await peerBundle();
    if(!peer) return null;
    const R = await ratchetLib();
    const me = await idInit();
    let st = await sessLoad();
    let first = false;
    if(!st){
      const eph = await R.newRatchetPair();
      const sk = await R.x3dhInit(me.blob.id.priv, me.pub, eph.privJwk, eph.pub, peer.bundle.ik, peer.bundle.spk, peer.bundle.opk);
      st = await R.initSender(sk, peer.bundle.spk);
      st.eph = eph.pub;
      st.peerIk = peer.bundle.ik;
      first = true;
    }
    const msg = await R.encrypt(st, text);
    if(first) msg.e = st.eph;
    await sessSave(st);
    return E2_TAG + JSON.stringify(msg);
  } catch(e){ return null; }
}
async function ratchetOpen(body){
  try {
    if(typeof body !== 'string' || body.indexOf(E2_TAG) !== 0) return null;
    const R = await ratchetLib();
    const me = await idInit();
    const msg = JSON.parse(body.slice(E2_TAG.length));
    let st = await sessLoad();
    if(!st){
      /* the first message of a session carries the sender's ephemeral key, which is what the
         answering side needs to work out the same shared secret */
      if(!msg.e || !me.blob || !me.blob.spk || !me.blob.opk) return null;
      const peer = await api('/api/keys', {method: 'GET'});
      if(!peer || !peer.pub) return null;
      const sk = await R.x3dhRespond(me.blob.id.priv, me.blob.spk.priv, me.blob.opk.priv, peer.pub, msg.e);
      st = await R.initReceiver(sk, {privJwk: me.blob.spk.priv, pub: me.blob.spk.pub}, msg.h.dh);
      st.peerIk = peer.pub;
    }
    let text;
    try {
      text = await R.decrypt(st, msg);
    } catch(e){
      /* this phone still had a session, but the other side had lost its own and started a new one:
         a message that carries the ephemeral key brings that new session with it, so it is used
         here instead of asking for a re-send */
      if(!msg.e || !me.blob || !me.blob.spk || !me.blob.opk) return null;
      const peer = await api('/api/keys', {method: 'GET'});
      if(!peer || !peer.pub) return null;
      const sk2 = await R.x3dhRespond(me.blob.id.priv, me.blob.spk.priv, me.blob.opk.priv, peer.pub, msg.e);
      st = await R.initReceiver(sk2, {privJwk: me.blob.spk.priv, pub: me.blob.spk.pub}, msg.h.dh);
      st.peerIk = peer.pub;
      text = await R.decrypt(st, msg);
    }
    await sessSave(st);
    return text;
  } catch(e){ return null; }
}

/* a message that arrives encrypted is opened here, once, and kept open in this phone's copy */
async function decMsg(m){
  if(!m) return m;
  /* the other phone re-sent this message on a fresh session: the copy that could not be opened is
     dropped here, so the thread shows the message once, normally */
  if(m.resendOf){ try { await msgDropLocal(Number(m.resendOf)); } catch(e){} }
  if(typeof m.body === 'string' && m.body.indexOf(E2_TAG) === 0){
    const t = await ratchetOpen(m.body);
    m.enc = true;
    if(t === null){
      /* the session this was written with is gone on this phone. nothing is shown as an error: the
         other side is asked to open a new session and send the message again */
      m.body = L('…', '…');
      m.pendingOpen = 1;
      m.deletedAt = m.deletedAt || Date.now();     /* hidden locally until the re-send lands */
      try { await resetRequest(m.id); } catch(e){}
    } else m.body = t;
    return m;
  }
  /* the quoted message travels inside the reply, so it has to be opened too: without this the
     quote under a bubble showed the sealed E1: text after the app was reopened */
  if(m.reply && typeof m.reply === 'object' && !m.reply.opened){ try { await decMsg(m.reply); m.reply.opened = true; } catch(e){} }
  if(typeof m.body !== 'string' || m.body.indexOf(EK_TAG) !== 0) return m;
  const t = await ekDec(m.body);
  m.enc = true;
  if(t === null){ m.locked = true; m.body = L('🔒 رسالة مشفرة — الكلمة مختلفة على الجهاز ده', '🔒 Encrypted — this device has a different passphrase'); }
  else m.body = t;
  return m;
}
function ekState(){
  const v = $('#ekVal'); if(!v) return;
  v.textContent = ekHasKey() ? L('مفعّل', 'On') : L('مش مفعّل', 'Off');
  try { ekOldShow(ekHasKey()); } catch(e){}
}

/* does this key open what is already stored? any one of the recent encrypted messages is enough */
async function ekKeyWorks(){
  try {
    const chk = await api('/api/thread?since=0&limit=400');
    const enc = (chk.messages || []).filter(m => typeof m.body === 'string' && m.body.indexOf(EK_TAG) === 0);
    if(!enc.length) return true;
    for(const m of enc.slice(-8)){
      if(await ekDec(m.body) !== null) return true;
    }
    return false;
  } catch(e){ return true; }
}

/* the old thread stays on the key it was written with, forever. this phone keeps that key sealed
   and nothing removes it: not a cleanup, not a sign-out, not a settings row. */


/* turn the key on for this phone: the same words on both phones give the same key */
function ekSetup(first){
  openForm(L('كلمة سر التشفير — نفس الحروف بالظبط على التليفونين', 'Encryption passphrase — exactly the same letters on both phones'), [
    {key: 'p1', label: L('الكلمة (٦ حروف على الأقل) — مش هتتبعت للسيرفر', 'Passphrase (6+ characters) — it never goes to the server'), type: 'password'},
    {key: 'p2', label: L('اكتبها تاني بنفس الحروف', 'Type the same letters again'), type: 'password'}
  ], async v => {
    const p1 = String(v.p1 || '').trim();
    if(p1.length < 6) throw new Error(L('الكلمة قصيرة', 'The passphrase is too short'));
    if(p1 !== String(v.p2 || '').trim()) throw new Error(L('التأكيد مش مطابق', 'The two do not match'));
    const r = await api('/api/ek');
    if(!r || !r.salt) throw new Error(L('تعذّر تجهيز التشفير', 'Could not set encryption up'));
    await ekDerive(p1, r.salt);
    const okKey = await ekKeyWorks();
    if(!okKey){
      /* the key on this phone is what opens the old thread: a different passphrase is refused,
         it never replaces or deletes it */
      throw new Error(L('الكلمة مش هي اللي على الجهاز التاني', 'That is not the passphrase the other phone uses'));
    }
    ekState();
    toast(L('التشفير اتفعّل على الجهاز ده', 'Encryption is on for this phone'));
  });
}

/* ---------- old messages: encrypt in place, from one phone, resumable ----------
   the same passphrase on both phones gives the same key, so only one phone has to run this.
   every message keeps its own id, date and place in the thread: only the body is rewritten.
   anything that already starts with E1: is skipped, so a second run never re-encrypts, and a
   run that dies half way simply carries on from where it stopped. */
let ekOldBusy = false;
function ekOldProgress(){ try { return JSON.parse(localStorage.getItem('ph_ekmig') || 'null'); } catch(e){ return null; } }
function ekOldProgressSave(o){ try { if(o) localStorage.setItem('ph_ekmig', JSON.stringify(o)); else localStorage.removeItem('ph_ekmig'); } catch(e){} }
function ekOldLabel(){
  const v = $('#ekOldVal'); if(!v || ekOldBusy) return;
  const p = ekOldProgress();
  if(p && p.mediaFail > 0){ v.textContent = L('ميديا فشلت — دوس تاني', 'Media failed — tap again'); return; }
  if(p && p.left > 0){ v.textContent = L('كمّل ' + p.done + '/' + p.total, 'Resume ' + p.done + '/' + p.total); return; }
  if(p && p.left === 0){ v.textContent = L('خلص ✓', 'Done ✓'); return; }
  v.textContent = L('ابدأ', 'Start');
}
function ekOldShow(on){
  /* there is no migration any more: the old thread stays on its own key and nothing in the UI
     offers to rewrite it */
  return;
  const row = $('#ekOldBtn'); if(!row) return;
  row.classList.toggle('hidden', !on);
  if(on) ekOldLabel();
}
async function ekLoadAll(){
  let since = 0, all = [];
  for(let g = 0; g < 60; g++){
    const r = await api('/api/thread?since=' + since + '&limit=400');
    const ms = r.messages || [];
    all = all.concat(ms);
    if(ms.length < 400) break;
    since = ms[ms.length - 1].id;
  }
  return all;
}
/* the phone keeps a copy of every picture for offline use, keyed by path: after a blob changes
   on the server that copy has to go, otherwise every read here sees the old plaintext */
async function mediaCacheDrop(key){
  try { await mediaDelete(key); } catch(e){}
  try { const c = await caches.open('ph-media-v1'); await c.delete('/api/media/' + encodeURIComponent(key)); } catch(e){}
}
/* is this blob already sealed? ask for its first two bytes only */
async function mediaSealed(key){
  try {
    await mediaCacheDrop(key);
    const r = await fetch(mediaUrl(key) + '&cb=' + Date.now(), {headers: {'Range': 'bytes=0-1'}, cache: 'no-store'});
    if(!r.ok && r.status !== 206) return true;
    const b = new Uint8Array(await r.arrayBuffer());
    return b.length >= 2 && b[0] === 0x45 && b[1] === 0x31;
  } catch(e){ return true; }        /* cannot tell: leave it alone */
}
/* seal one blob in place: download, seal, write back to the same key, read it again to prove it,
   and put the original bytes back if anything at all goes wrong */
async function ekSealMedia(m){
  const r = await fetch(mediaUrl(m.mediaKey));
  if(!r.ok) throw new Error('media ' + r.status);
  const type = (r.headers.get('content-type') || 'application/octet-stream').split(';')[0];
  const buf = await r.arrayBuffer();
  const u = new Uint8Array(buf);
  if(u.length >= 2 && u[0] === 0x45 && u[1] === 0x31) return 'skip';
  const put = (bytes) => fetch('/api/media-put?key=' + encodeURIComponent(m.mediaKey), {
    method: 'POST',
    headers: {'Authorization': 'Bearer ' + state.token, 'content-type': type},
    body: bytes
  });
  const sealed = await encBytes(buf);
  await mediaCacheDrop(m.mediaKey);
  const w = await put(sealed);
  if(!w.ok) throw new Error('media-put ' + w.status);
  await mediaCacheDrop(m.mediaKey);
  const back = new Uint8Array(await (await fetch(mediaUrl(m.mediaKey) + '&cb=' + Date.now(), {cache: 'no-store'})).arrayBuffer());
  if(!(back.length >= 2 && back[0] === 0x45 && back[1] === 0x31)){
    await put(buf).catch(() => {});
    throw new Error(L('التحقق فشل — رجّعت الأصل','Check failed — original restored'));
  }
  try { mediaBlobs.delete(m.mediaKey); } catch(e){}
  return 'sealed';
}
function ekOldPending(all){
  return (all || []).filter(m => m.kind === 'text' && typeof m.body === 'string' && m.body && m.body.indexOf(EK_TAG) !== 0);
}
async function ekOldStats(){
  const all = await ekLoadAll();
  const media = all.filter(m => m.mediaKey && (m.kind === 'image' || m.kind === 'video' || m.kind === 'voice' || m.kind === 'file'));
  let plainMedia = 0;
  for(const m of media){ if(!(await mediaSealed(m.mediaKey))) plainMedia++; }
  return {total: all.length, plain: ekOldPending(all).length, plainMedia: plainMedia};
}
async function ekMigrateOld(){
  /* there is no migration: this never rewrites a message. kept only so an old cached page that
     still calls it does nothing instead of starting a rewrite */
  return;
  if(ekOldBusy) return;
  if(!ekHasKey()){ toast(L('شغّل التشفير الأول','Turn encryption on first')); return; }
  ekOldBusy = true;
  const v = $('#ekOldVal');
  const prevOk = $('#fsOk') ? $('#fsOk').textContent : '';
  try {
    if(!(await ekKeyWorks())) throw new Error(L('الكلمة مش بتفتح الرسايل المشفّرة — وقفت','The key does not open the encrypted messages — stopped'));
    const all = await ekLoadAll();
    const todo = ekOldPending(all);
    const total = todo.length;
    const media = all.filter(m => m.mediaKey && (m.kind === 'image' || m.kind === 'video' || m.kind === 'voice' || m.kind === 'file'));
    if(!total && !media.length){ ekOldProgressSave(null); toast(L('كله متشفر خلاص','Everything is already encrypted')); return; }
    let done = 0;
    ekOldProgressSave({done:0, total:total, left:total, media:0, mediaTotal:media.length, at:Date.now()});
    if(v) v.textContent = '0 / ' + total;
    for(const m of todo){
      const sealed = await ekEnc(m.body);
      if(!sealed || sealed.indexOf(EK_TAG) !== 0) throw new Error(L('تعذّر التشفير','Could not encrypt'));
      await api('/api/msg/rewrite', {method:'POST', json:true, body:{id: m.id, body: sealed}});
      done++;
      ekOldProgressSave({done:done, total:total, left:total - done, media:0, mediaTotal:media.length, at:Date.now()});
      if(v) v.textContent = done + ' / ' + total;
      if(done % 20 === 0) await new Promise(r => setTimeout(r, 150));
    }
    let md = 0, mFail = 0;
    for(const m of media){
      let st = 'skip';
      try { st = await ekSealMedia(m); }
      catch(e){ mFail++; }
      if(st === 'sealed') md++;
      if(v) v.textContent = L('ميديا ' + md + ' / ' + media.length, 'media ' + md + ' / ' + media.length);
      ekOldProgressSave({done:done, total:total, left:0, media:md, mediaTotal:media.length, mediaFail:mFail, at:Date.now()});
    }
    if(mFail) throw new Error(L('ميديا فشلت ' + mFail + ' — دوس تاني', mFail + ' media failed — tap again'));
    toast(L('خلص: ' + done + ' رسالة و' + md + ' ميديا — مفيش حاجة اختفت','Done: ' + done + ' messages and ' + md + ' media — nothing disappeared'));
  } catch(e){
    const p = ekOldProgress();
    toast(L('وقف عند ' + ((p && p.done) || 0) + ' من ' + ((p && p.total) || '?') + ' — دوس تاني يكمّل من هنا',
            'Stopped at ' + ((p && p.done) || 0) + ' of ' + ((p && p.total) || '?') + ' — tap again to continue'));
  } finally {
    ekOldBusy = false;
    if($('#fsOk')) $('#fsOk').textContent = prevOk || L('حفظ','Save');
    ekOldLabel();
    try { await loadThread(); } catch(e){}
  }
}
async function send(kind, payload){
  const cid = 'c' + Date.now().toString(36) + Math.random().toString(36).slice(2, 6);
  const now = Date.now();
  const quoted = replyTo;
  /* the reply preview goes the instant he sends, not when the server answers: the quote is already
     captured in `quoted`, so the bar has nothing left to say while the message is in flight */
  setReply(null);
  const local = {id: cid, mine: true, kind: kind, body: payload.body || null,
    mediaKey: payload.mediaKey || null, mediaType: payload.mediaType || null, mediaSize: payload.mediaSize || null,
    durationMs: payload.durationMs || null, createdAt: now, pending: true, local: true, fwd: payload.fwd || null,
    trimStart: payload.trimStart || null, trimEnd: payload.trimEnd || null, muted: payload.muted || null,
    replyTo: quoted ? quoted.id : null, reply: quoted || null};
  const list = $('#msgList');
  let el = document.createElement('div');
  el.className = 'msg me pending';
  el.dataset.id = cid;
  fillMsg(el, local);
  list.appendChild(el);
  list.scrollTop = list.scrollHeight;
  state.msgs[cid] = local;
  if(navigator.onLine === false){
    /* nothing leaves the phone while offline: it waits here and goes out when the link is back */
    const q0 = pendingLoad(); q0.push({id: cid, kind: kind, payload: payload, createdAt: now}); pendingSave(q0);
    setOnline(false);
    toast(L('مفيش نت — هتتبعت لما يرجع','No connection — will send when it is back'));
    return;
  }
  try {
    const body = Object.assign({kind}, payload, {clientId: cid});
    if(quoted && quoted.id) body.replyTo = quoted.id;
    /* nothing goes out to a key he has not accepted: the banner explains it and the tap accepts */
    if(tofuChanged()){ if(el) el.remove(); delete state.msgs[cid]; toast(L('اقبل المفتاح الجديد الأول', 'Accept the new key first')); tofuPaint(); return; }
    /* OURS: nothing leaves this phone in the clear. the ratchet is the path for every message; the
       passphrase key stays only as a second path for threads written with it. when neither can seal -
       the other phone has not published its keys yet - the message is held and goes out by itself,
       it is never sent as plaintext. */
    if(typeof body.body === 'string' && body.body){
      const e2 = await ratchetSeal(body.body);
      if(e2){ body.body = e2; }
      else if(ekHasKey()){ body.body = await ekEnc(body.body); }
      const sealedNow = typeof body.body === 'string' && (body.body.indexOf('E2:') === 0 || body.body.indexOf(EK_TAG) === 0);
      if(!sealedNow){
        local.pending = false;
        state.msgs[cid] = local;
        el.classList.remove('pending'); el.classList.add('failed');
        fillMsg(el, local);
        const qh = pendingLoad(); qh.push({id: cid, kind: kind, payload: payload, createdAt: now}); pendingSave(qh);
        toast(L('مستنيين مفتاح الطرف التاني — هتتبعت لوحدها','Waiting for the other phone key - it will send by itself'));
        return;
      }
    }
    const r = await api('/api/send', {method:'POST', json:true, body});
    try { window.__phMark && window.__phMark('post'); } catch(e){}
    if(el) el.remove();
    delete state.msgs[cid];
    pendingSave(pendingLoad().filter(x => x.id !== cid));
    try { toggleEmoji(false); } catch(e){}
    if(r.message){
      /* the server hands back what it stored (ciphertext): this phone keeps the words it typed */
      if(typeof payload.body === 'string') r.message.body = payload.body;
      /* the reply we just sent quotes a message this phone already has in the clear: keep that
         copy, the server hands the quote back sealed */
      if(quoted) r.message.reply = quoted;
      addMsg(r.message, true); state.lastId = Math.max(state.lastId, r.message.id); localStorage.setItem('ph_last', String(state.lastId));
    }
    setReply(null);
  } catch(e){
    local.pending = false; local.failed = true;
    state.msgs[cid] = local;
    el.classList.remove('pending'); el.classList.add('failed');
    fillMsg(el, local);
    const q = pendingLoad(); q.push({id: cid, kind: kind, payload: payload, createdAt: now}); pendingSave(q);
    toast(L('تعذّر الإرسال: ','Send failed: ') + (e.message || ''));
  }
}

function dropLocal(cid){
  const el = $('#msgList').querySelector('[data-id="' + cid + '"]');
  if(el) el.remove();
  delete state.msgs[cid];
  pendingSave(pendingLoad().filter(x => x.id !== cid));
}

function retryLocal(cid){
  const it = pendingLoad().find(x => x.id === cid);
  if(!it) return;
  dropLocal(cid);
  send(it.kind, it.payload || {});
}

$('#sendBtn').addEventListener('click', sendText);
/* the composer buttons must not take the caret out of the message box, or the keyboard drops
   as soon as one is tapped. mousedown only: cancelling touchstart would cancel the tap itself
   and every one of these buttons would stop answering while the keyboard is up. */
['#sendBtn','#micBtn','#emojiBtn','#attachBtn','#camBtn','#inlineAttBtn'].forEach(sel => {
  const b = document.querySelector(sel);
  if(!b) return;
  b.addEventListener('mousedown', e => { e.preventDefault(); });
});
$('#textInput').addEventListener('focus', () => { try { if(!$('#textInput').value) syncInputDir(); } catch(e){} });
/* every keystroke is a draft on the phone, so a process kill cannot take it */
$('#textInput').addEventListener('input', phDraftSaveSoon);
$('#textInput').addEventListener('keydown', e => {
  if(e.key === 'Enter' && !e.shiftKey && !e.isComposing){ e.preventDefault(); sendText(); }
});
function sendText(){
  const inp = $('#textInput');
  const v = inp.value.trim();
  if(!v) return;
  window.setComposeText('');
  try { phDraftSave(); } catch(e){}
  send('text', {body: v});
  /* sending must not take the keyboard away: the box stays focused and ready for the next line */
  const keep = () => { try { inp.focus({preventScroll: true}); } catch(e){ try { inp.focus(); } catch(e2){} } };
  keep();
  setTimeout(keep, 30);
  setTimeout(keep, 250);
}

/* attach */
/* the + panel is Signal's attachment keyboard: it docks above the composer instead of covering
   the chat (AttachmentKeyboard.java), with the newest media in one scrolling strip on top */
function attOpen(){ const p = $('#attachPanel'); return !!(p && !p.classList.contains('hidden')); }
/* the panel takes the keyboard's place, so it is as tall as the keyboard was (Signal sizes its
   attachment keyboard the same way; 260dp is its fallback, ak_dimens default_custom_keyboard_size) */
let phKbH = 0;
function phMeasureKb(){
  try {
    const vv = window.visualViewport;
    if(!vv) return;
    const kb = Math.round(window.innerHeight - vv.height - (vv.offsetTop || 0));
    if(kb > 140 && kb < Math.round(window.innerHeight * 0.62)) phKbH = kb;
  } catch(e){}
}
try { window.visualViewport && window.visualViewport.addEventListener('resize', phMeasureKb); } catch(e){}
window.__phKbH = function(px){ phKbH = Math.max(0, Math.round(+px || 0)); };   /* the test hook */
const EMOJI_SVG = '<svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><circle cx="12" cy="12" r="9"/><path d="M8.5 14.5a4.2 4.2 0 0 0 7 0"/><circle cx="9" cy="10" r="1.1" fill="currentColor" stroke="none"/><circle cx="15" cy="10" r="1.1" fill="currentColor" stroke="none"/></svg>';
const KEYBOARD_SVG = '<svg viewBox="0 0 24 24" width="23" height="23" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><rect x="2.6" y="6" width="18.8" height="12" rx="2.6"/><path d="M6 9.6h.01M9.4 9.6h.01M12.8 9.6h.01M16.2 9.6h.01M18 9.6h.01M6 12.8h.01M9.4 12.8h.01M12.8 12.8h.01M16.2 12.8h.01M18 12.8h.01M8 15.6h8"/></svg>';
function setEmojiBtnMode(mode){
  const b = $('#emojiBtn'); if(!b) return;
  b.innerHTML = mode === 'kb' ? KEYBOARD_SVG : EMOJI_SVG;
  b.classList.toggle('on', mode === 'kb');
  b.setAttribute('aria-label', mode === 'kb' ? 'الكيبورد' : 'إيموجي');
}
function openAttach(){
  const p = $('#attachPanel'); if(!p) return;
  try { toggleEmoji(false); } catch(e){}
  try { $('#textInput').blur(); } catch(e){}
  p.style.height = (phKbH || 260) + 'px';
  p.classList.remove('hidden');
  setEmojiBtnMode('kb');
  attLoadMedia();
  try { scrollBottom(); } catch(e){}
}
function closeAttach(){
  const p = $('#attachPanel'); if(p) p.classList.add('hidden');
  setEmojiBtnMode('emoji');
}
/* ---------- scheduled messages ----------
   their feature, ported: ScheduleMessageContextMenu.kt decides the times (the preset hours 8, 12,
   18 and 21, the next three of them, plus Monday 08:00 when today is a Friday or a Saturday, plus
   "Pick Date & Time"), ScheduleMessageTimePickerBottomSheet.kt is the sheet, and
   ScheduledMessageManager holds the message until its time and sends it then - their own disclaimer
   says a message that could not go at its time goes when the device reconnects, which is what the
   flush on open does here. */
const SCHED_KEY = 'ph_sched';
const SCHED_PRESETS = [8, 12, 18, 21];   /* ScheduleMessageContextMenu.kt:21 */
function schedAll(){
  try { const a = JSON.parse(localStorage.getItem(SCHED_KEY) || '[]'); return Array.isArray(a) ? a : []; } catch(e){ return []; }
}
function schedSave(list){ try { localStorage.setItem(SCHED_KEY, JSON.stringify(list)); } catch(e){} }
function schedHour(ts){ return new Date(ts).getHours(); }
function schedDayLabel(ts){
  const d = new Date(ts), now = new Date();
  const sameDay = d.toDateString() === now.toDateString();
  const tmr = new Date(now); tmr.setDate(now.getDate() + 1);
  if(sameDay) return schedHour(ts) >= 19 ? L('الليلة','Tonight') : L('اليوم','Today');   /* DateUtils.kt:292-297 */
  if(d.toDateString() === tmr.toDateString()) return L('غدًا','Tomorrow');
  return d.toLocaleDateString(LOCALE, {weekday: 'long'});
}
function schedTimeLabel(ts){
  return new Date(ts).toLocaleTimeString(LOCALE, {hour: 'numeric', minute: '2-digit', hour12: true});
}
/* DateUtils.getScheduledMessageDateString: "%1$s at %2$s" */
function schedLabel(ts){ return L(schedDayLabel(ts) + ' الساعة ' + schedTimeLabel(ts), schedDayLabel(ts) + ' at ' + schedTimeLabel(ts)); }
function schedNextTimes(){
  const now = new Date();
  const out = [];
  let day = new Date(now); day.setMinutes(0, 0, 0);
  let idx = SCHED_PRESETS.findIndex(h => h > now.getHours());
  if(idx === -1){ day.setDate(day.getDate() + 1); idx = 0; }
  while(out.length < 3){
    day.setHours(SCHED_PRESETS[idx]);
    out.push(day.getTime());
    idx++;
    if(idx >= SCHED_PRESETS.length){
      idx = 0;
      const n = new Date(day); n.setDate(n.getDate() + 1); day = n;
    }
  }
  const dow = now.getDay();
  if(dow === 5 || dow === 6){
    /* their Friday/Saturday row: the next Monday at 08:00 */
    const mon = new Date(now);
    mon.setDate(mon.getDate() + ((8 - dow) % 7 || 7));
    mon.setHours(8, 0, 0, 0);
    out.push(mon.getTime());
  }
  out.push(-1);              /* their sentinel for "Pick Date & Time" */
  return out.reverse();      /* theirs reverses it, so the picker is the top row */
}
const SCHED_DAY_ICON = '<svg viewBox="0 0 24 24" width="24" height="24" fill="currentColor" aria-hidden="true"><path d="M12 6.75a5.25 5.25 0 1 0 0 10.5 5.25 5.25 0 0 0 0-10.5ZM5.5 12a6.5 6.5 0 1 1 13 0 6.5 6.5 0 0 1-13 0Z"/><path d="M12 1.5c0.48 0 0.88 0.4 0.88 0.88v1.5a0.88 0.88 0 1 1-1.76 0v-1.5c0-0.49 0.4-0.88 0.88-0.88Zm0 17.74c0.48 0 0.88 0.4 0.88 0.88v1.5a0.88.88 0 1 1-1.76 0v-1.5c0-0.48 0.4-0.88 0.88-0.88ZM1.5 12c0-0.48 0.4-0.88 0.88-0.88h1.5a0.88.88 0 1 1 0 1.76h-1.5A0.88.88 0 0 1 1.5 12Zm17.74 0c0-0.48 0.4-0.88 0.88-0.88h1.5a0.88.88 0 1 1 0 1.76h-1.5a0.88.88 0 0 1-0.88-0.88Z"/></svg>';
const SCHED_NIGHT_ICON = '<svg viewBox="0 0 24 24" width="24" height="24" fill="currentColor" aria-hidden="true"><path d="M12.6 2.4a0.9 0.9 0 0 1 0.3 0.98 7.1 7.1 0 0 0 9.1 9.1 0.9 0.9 0 0 1 1.16 1.1A9.6 9.6 0 1 1 11.5 2.1a0.9 0.9 0 0 1 1.1 0.3Z"/></svg>';
const SCHED_CAL_ICON = '<svg viewBox="0 0 24 24" width="24" height="24" fill="currentColor" aria-hidden="true"><path d="M7.5 2.25c0.48 0 0.88 0.4 0.88 0.88V4.5h7.24V3.13a0.88.88 0 1 1 1.76 0V4.5h1.12A2.88 2.88 0 0 1 21.38 7.38v11.5A2.88 2.88 0 0 1 18.5 21.75h-13a2.88 2.88 0 0 1-2.88-2.87V7.38A2.88 2.88 0 0 1 5.5 4.5h1.12V3.13c0-0.49 0.4-0.88 0.88-0.88ZM4.38 9.13v9.75c0 0.62 0.5 1.12 1.12 1.12h13c0.62 0 1.12-0.5 1.12-1.12V9.13H4.38Z"/></svg>';

/* their bar and their two sheets. the count is their plural ("1 message scheduled" / "%d messages
   scheduled"), "See all" opens the list, and the first-time sheet is shown once and never again
   (a flag on the phone), which is how theirs behaves. */
const SCHED_FTUX_KEY = 'ph_sched_ftux';
function schedBarPaint(){
  const bar = document.getElementById('schedBar');
  const txt = document.getElementById('schedBarText');
  if(!bar || !txt) return;
  const n = schedAll().length;
  bar.classList.toggle('hidden', n === 0);
  if(!n) return;
  txt.textContent = n === 1
    ? L('رسالة واحدة مجدولة','1 message scheduled')
    : L(n + ' رسايل مجدولة', n + ' messages scheduled');
  const see = document.getElementById('schedSeeAll');
  if(see) see.textContent = L('شوف الكل','See all');
}
function schedListOpen(){
  const sh = document.getElementById('schedList');
  const rows = document.getElementById('schedRows');
  if(!sh || !rows) return;
  rows.innerHTML = '';
  const items = schedAll();
  if(!items.length){
    const empty = document.createElement('div');
    empty.className = 'schedrow';
    empty.textContent = L('مفيش رسايل مجدولة','No scheduled messages');
    rows.appendChild(empty);
  }
  items.forEach(it => {
    const row = document.createElement('div');
    row.className = 'schedrow';
    const t = document.createElement('div');
    t.className = 't';
    const b = document.createElement('div');
    b.className = 'b';
    b.dir = 'auto';
    b.textContent = it.body;
    const w = document.createElement('div');
    w.className = 'w';
    w.textContent = schedLabel(it.at);
    t.appendChild(b); t.appendChild(w);
    const more = document.createElement('button');
    more.type = 'button';
    more.setAttribute('aria-label', L('خيارات','Options'));
    more.innerHTML = '<svg viewBox="0 0 24 24" width="22" height="22" fill="currentColor" aria-hidden="true"><path d="M12 4.5a1.75 1.75 0 1 0 0 3.5 1.75 1.75 0 0 0 0-3.5ZM12 10.25a1.75 1.75 0 1 0 0 3.5 1.75 1.75 0 0 0 0-3.5ZM12 16a1.75 1.75 0 1 0 0 3.5 1.75 1.75 0 0 0 0-3.5Z"/></svg>';
    more.addEventListener('click', e => { e.stopPropagation(); schedItemMenu(it, e); });
    row.appendChild(t);
    row.appendChild(more);
    row.addEventListener('click', () => schedItemMenu(it, null));
    rows.appendChild(row);
  });
  sh.classList.remove('hidden');
  try { syncBars(); } catch(e){}
}
function schedListClose(){ const sh = document.getElementById('schedList'); if(sh) sh.classList.add('hidden'); }
function schedFtuxNeeded(){ try { return localStorage.getItem(SCHED_FTUX_KEY) !== '1'; } catch(e){ return true; } }
function schedFtuxShow(){
  const sh = document.getElementById('schedFtux');
  if(!sh) return;
  const body = document.getElementById('schedFtuxBody');
  if(body) body.textContent = L('لما تبعت رسالة مجدولة، خلّي بالك إن التليفون هيكون شغال ومتصل بالنت في وقت الإرسال. لو مكنش، الرسالة هتتبعت أول ما يرجع يتصل.',
    'When you send a scheduled message, make sure your device will be on and connected to the internet at the time of sending. If not, your message will send when your device reconnects.');
  const ok = document.getElementById('schedFtuxOk');
  if(ok) ok.textContent = L('تمام','Okay');
  sh.classList.remove('hidden');
  try { syncBars(); } catch(e){}
}
function schedFtuxDone(){
  try { localStorage.setItem(SCHED_FTUX_KEY, '1'); } catch(e){}
  const sh = document.getElementById('schedFtux'); if(sh) sh.classList.add('hidden');
}
(function(){
  const see = document.getElementById('schedSeeAll');
  if(see) see.addEventListener('click', () => schedListOpen());
  const ok = document.getElementById('schedFtuxOk');
  if(ok) ok.addEventListener('click', () => { schedFtuxDone(); schedSheetOpen(); });
})();
function schedMenuClose(){ const m = document.getElementById('schedMenu'); if(m){ m.classList.add('hidden'); m.innerHTML = ''; } }
function schedMenuOpen(){
  const menu = document.getElementById('schedMenu');
  const btn = document.getElementById('sendBtn');
  if(!menu || !btn) return;
  menu.innerHTML = '';
  const add = (icon, label, fn) => {
    const b = document.createElement('button');
    b.type = 'button';
    b.innerHTML = icon + '<span>' + label + '</span>';
    b.addEventListener('click', () => { schedMenuClose(); try { fn(); } catch(e){} });
    menu.appendChild(b);
  };
  schedNextTimes().forEach(ts => {
    if(ts > 0) add(schedHour(ts) >= 18 ? SCHED_NIGHT_ICON : SCHED_DAY_ICON, schedLabel(ts), () => {
      if(schedFtuxNeeded()){ schedPick = ts; schedFtuxShow(); }
      else schedAdd(ts);
    });
    else add(SCHED_CAL_ICON, L('اختر التاريخ والوقت','Pick Date & Time'), () => {
      if(schedFtuxNeeded()) schedFtuxShow(); else schedSheetOpen();
    });
  });
  menu.classList.remove('hidden');
  const r = btn.getBoundingClientRect();
  const mr = menu.getBoundingClientRect();
  /* their menu opens above the anchor, offset by 12dp (ScheduleMessageContextMenu.kt:40-42) */
  const left = Math.max(8, Math.min(window.innerWidth - mr.width - 8, r.right - mr.width + 12));
  const top = Math.max(8, r.top - mr.height - 12);
  menu.style.left = left + 'px';
  menu.style.top = top + 'px';
}
/* the sheet's own numbers: it opens on now rounded up to the next 5 minutes, and a time in the past
   asks first and then sends at once (ScheduleMessageTimePickerBottomSheet.kt:60-79) */
let schedPick = 0;
let schedHeld = false;   /* a hold on the send button just opened the menu */
function schedSheetOpen(){
  const inp = document.getElementById('textInput');
  if(!inp || !String(inp.value || '').trim()){ toast(L('اكتب رسالة الأول','Type a message first')); return; }
  const now = new Date();
  now.setSeconds(0, 0);
  now.setMinutes(now.getMinutes() + (5 - (now.getMinutes() % 5)));
  schedPick = now.getTime();
  schedSheetPaint();
  const sh = document.getElementById('schedSheet');
  if(sh){ sh.classList.remove('hidden'); try { syncBars(); } catch(e){} }
}
function schedSheetPaint(){
  const d = new Date(schedPick);
  const day = document.getElementById('schedDayText'); if(day) day.textContent = schedDayLabel(schedPick);
  const time = document.getElementById('schedTimeText'); if(time) time.textContent = schedTimeLabel(schedPick);
  const tz = document.getElementById('schedTz');
  if(tz){
    const off = -d.getTimezoneOffset();
    const sign = off < 0 ? '-' : '+';
    const hh = String(Math.floor(Math.abs(off) / 60)).padStart(2, '0');
    const mm = String(Math.abs(off) % 60).padStart(2, '0');
    const zone = (Intl.DateTimeFormat().resolvedOptions().timeZone || '').replace(/_/g, ' ');
    tz.textContent = L('كل الأوقات بتوقيت (' + sign + hh + ':' + mm + ') ' + zone,
                       'All times in (' + sign + hh + ':' + mm + ') ' + zone);
  }
}
function schedSheetClose(){ const sh = document.getElementById('schedSheet'); if(sh) sh.classList.add('hidden'); }
function schedAdd(at, body){
  const inp = document.getElementById('textInput');
  const text = (body != null ? body : (inp ? inp.value : '')).trim();
  if(!text) { toast(L('اكتب رسالة الأول','Type a message first')); return; }
  if(at < Date.now()){ /* their warning before sending immediately */
    if(!window.confirm(L('الوقت اللي اخترته عدّى. الرسالة هتتبعت على طول.','Selected time is in the past. This will send the message immediately.'))) return;
    send('text', {body: text});
    if(inp){ window.setComposeText(''); try { phDraftSave(); } catch(e){} }
    return;
  }
  const list = schedAll();
  list.push({cid: 's' + Date.now() + Math.floor(Math.random() * 1000), at: at, body: text, createdAt: Date.now()});
  list.sort((a, b) => a.at - b.at);
  schedSave(list);
  if(inp){ window.setComposeText(''); try { phDraftSave(); } catch(e){} }
  schedPaint();
  schedBarPaint();
  schedArm();
  toast(L('هتتبعت ' + schedLabel(at), 'Scheduled for ' + schedLabel(at)));
}
function schedRemove(cid){
  schedSave(schedAll().filter(x => x.cid !== cid));
  schedPaint();
  try { schedBarPaint(); } catch(e){}
  try { if(!document.getElementById('schedList').classList.contains('hidden')) schedListOpen(); } catch(e){}
  schedArm();
}
function schedSendNow(cid){
  const it = schedAll().find(x => x.cid === cid);
  if(!it) return;
  schedRemove(cid);
  send('text', {body: it.body});
}
/* a scheduled message sits at the end of the thread, marked with its time - theirs keeps it in the
   conversation until it is sent, and so does this */
function schedPaint(){
  const list = document.getElementById('msgList');
  if(!list) return;
  list.querySelectorAll('.msg.sched').forEach(el => el.remove());
  const items = schedAll();
  items.forEach(it => {
    const row = document.createElement('div');
    row.className = 'msg me sched';
    row.dataset.cid = it.cid;
    const b = document.createElement('div');
    b.className = 'bub';
    const body = document.createElement('span');
    body.className = 'bub-body';
    body.dir = 'auto';
    body.textContent = it.body;
    b.appendChild(body);
    const t = document.createElement('div');
    t.className = 'meta';
    const clock = document.createElement('span');
    clock.className = 'schedclock';
    clock.innerHTML = '<svg viewBox="0 0 24 24" width="12" height="12" fill="currentColor" aria-hidden="true"><path d="M12 2.25A9.75 9.75 0 1 0 21.75 12 9.76 9.76 0 0 0 12 2.25Zm0 17.75A8 8 0 1 1 20 12a8 8 0 0 1-8 8Zm0.88-12.5v4.06l2.86 1.72a0.88.88 0 1 1-0.9 1.5l-3.3-1.98a0.88 0.88 0 0 1-0.42-0.75V7.5a0.88.88 0 1 1 1.76 0Z"/></svg>';
    t.appendChild(clock);
    const lbl = document.createElement('span');
    lbl.textContent = schedLabel(it.at);
    t.appendChild(lbl);
    b.appendChild(t);
    row.appendChild(b);
    row.addEventListener('contextmenu', e => { e.preventDefault(); schedItemMenu(it, e); });
    let hold = null;
    row.addEventListener('pointerdown', e => { hold = setTimeout(() => { hold = null; schedItemMenu(it, e); }, 500); });
    ['pointerup','pointercancel','pointerleave'].forEach(ev => row.addEventListener(ev, () => { clearTimeout(hold); }));
    list.appendChild(row);
  });
  if(items.length){ try { if(stickBottom) scrollBottom(); } catch(e){} }
}
/* their list menu: Send now, Reschedule, Delete (ScheduledMessagesBottomSheet) */
function schedItemMenu(it, ev){
  const menu = document.getElementById('schedMenu');
  if(!menu) return;
  menu.innerHTML = '';
  const add = (icon, label, fn) => {
    const b = document.createElement('button');
    b.type = 'button';
    b.innerHTML = icon + '<span>' + label + '</span>';
    b.addEventListener('click', () => { schedMenuClose(); try { fn(); } catch(e){} });
    menu.appendChild(b);
  };
  add('<svg viewBox="0 0 24 24" width="24" height="24" fill="currentColor" aria-hidden="true"><path d="M5.54 3.06c-0.83-0.4-1.79 0.2-1.79 1.13V8.9c0 0.58 0.4 1.08 0.96 1.21L12.59 12l-7.88 1.88C4.15 14 3.75 14.5 3.75 15.09v4.72c0 0.92 0.96 1.53 1.79 1.13l16.5-7.81c0.95-0.45 0.95-1.8 0-2.26L5.53 3.06Z"/></svg>', L('ابعت دلوقتي','Send now'), () => schedSendNow(it.cid));
  add(SCHED_CAL_ICON, L('غيّر الوقت','Reschedule'), () => {
    const inp = document.getElementById('textInput');
    if(inp){ window.setComposeText(it.body); }
    schedRemove(it.cid);
    schedSheetOpen();
  });
  add('<svg viewBox="0 0 24 24" width="24" height="24" fill="currentColor" aria-hidden="true"><path d="M9.5 3.25h5a0.88 0.88 0 1 1 0 1.75h-5a0.88.88 0 0 1 0-1.75ZM4.5 5.88c0-0.49 0.4-0.88 0.88-0.88h13.24a0.88.88 0 1 1 0 1.75H5.38a0.88.88 0 0 1-0.88-0.87Zm1.75 3.5c0-0.48 0.4-0.88 0.88-0.88h9.74a0.88.88 0 1 1 0 1.76H7.13a0.88.88 0 0 1-0.88-0.88Zm1.75 4.5v5.5c0 0.62 0.5 1.12 1.12 1.12h5.76c0.62 0 1.12-0.5 1.12-1.12v-5.5H18.5v5.5A2.88 2.88 0 0 1 15.63 22H8.37a2.88 2.88 0 0 1-2.87-2.87v-5.5H8Z"/></svg>', L('امسح','Delete'), () => {
    if(window.confirm(L('امسح الرسالة المجدولة؟','Delete selected scheduled message?'))) schedRemove(it.cid);
  });
  menu.classList.remove('hidden');
  const mr = menu.getBoundingClientRect();
  const x = ev && ev.clientX ? ev.clientX : window.innerWidth / 2;
  const y = ev && ev.clientY ? ev.clientY : window.innerHeight / 2;
  menu.style.left = Math.max(8, Math.min(window.innerWidth - mr.width - 8, x - mr.width / 2)) + 'px';
  menu.style.top = Math.max(8, Math.min(window.innerHeight - mr.height - 8, y - mr.height - 12)) + 'px';
}
/* their manager: the oldest message decides when the phone next wakes */
let schedTimer = null;
function schedArm(){
  clearTimeout(schedTimer);
  const items = schedAll();
  if(!items.length) return;
  const next = Math.min.apply(null, items.map(x => x.at));
  const delay = Math.max(0, next - Date.now());
  schedTimer = setTimeout(() => { schedFlush(); }, Math.min(delay, 2147483000));
}
function schedFlush(){
  const items = schedAll();
  if(!items.length){ schedArm(); return; }
  const now = Date.now();
  const due = items.filter(x => x.at <= now);
  const rest = items.filter(x => x.at > now);
  if(due.length){
    due.forEach(it => { try { send('text', {body: it.body}); } catch(e){} });
    schedSave(rest);
    schedPaint();
    try { schedBarPaint(); } catch(e){}
  }
  schedArm();
}
document.addEventListener('visibilitychange', () => { if(!document.hidden){ try { schedFlush(); } catch(e){} } });
setTimeout(() => { try { schedArm(); schedFlush(); schedBarPaint(); } catch(e){} }, 2500);
(function(){
  const btn = document.getElementById('sendBtn');
  if(btn){
    let t = null;
    /* a hold opens their menu; the release that follows must not also send the message, which is
       what a plain click on this button does */
    btn.addEventListener('pointerdown', e => {
      t = setTimeout(() => { t = null; schedHeld = true; try { schedMenuOpen(); } catch(err){} }, 500);
      if(navigator.vibrate) navigator.vibrate(8);
    });
    ['pointerup','pointercancel','pointerleave'].forEach(ev => btn.addEventListener(ev, () => { clearTimeout(t); }));
    btn.addEventListener('click', e => {
      if(schedHeld){ schedHeld = false; e.stopPropagation(); e.preventDefault(); }
    }, true);
  }
  const send = document.getElementById('schedSend');
  if(send) send.addEventListener('click', () => {
    const at = schedPick;
    schedSheetClose();
    if(at < Date.now()){ schedAdd(at); return; }
    schedAdd(at);
  });
  const day = document.getElementById('schedDay');
  if(day) day.addEventListener('click', () => {
    /* their sheet opens a calendar; this moves a day at a time, which is the same choice without a
       calendar widget of ours on top of their sheet */
    const d = new Date(schedPick); d.setDate(d.getDate() + 1); schedPick = d.getTime(); schedSheetPaint();
  });
  const time = document.getElementById('schedTime');
  if(time) time.addEventListener('click', () => {
    const d = new Date(schedPick);
    const inp = document.createElement('input');
    inp.type = 'time';
    inp.value = String(d.getHours()).padStart(2, '0') + ':' + String(d.getMinutes()).padStart(2, '0');
    inp.style.position = 'fixed'; inp.style.opacity = '0'; inp.style.pointerEvents = 'none';
    document.body.appendChild(inp);
    const done = () => {
      const v = String(inp.value || '');
      const m = v.match(/^(\d{1,2}):(\d{2})/);
      if(m){ const nd = new Date(schedPick); nd.setHours(Number(m[1]), Number(m[2]), 0, 0); schedPick = nd.getTime(); }
      schedSheetPaint();
      try { inp.remove(); } catch(e){}
    };
    inp.addEventListener('change', done);
    inp.addEventListener('blur', done);
    try { inp.showPicker ? inp.showPicker() : inp.focus(); } catch(e){ try { inp.focus(); } catch(e2){} }
  });
  document.addEventListener('click', e => {
    const m = document.getElementById('schedMenu');
    if(m && !m.classList.contains('hidden') && !e.target.closest('#schedMenu') && !e.target.closest('#sendBtn')) schedMenuClose();
  }, true);
})();

function armPick(){ phPicking = true; setTimeout(() => { phPicking = false; }, 120000); }
$('#attachBtn').addEventListener('click', () => { if(attOpen()) closeAttach(); else openAttach(); });
/* the small + that takes the mic's place once there is text: the same attachment panel */
$('#inlineAttBtn').addEventListener('click', () => { if(attOpen()) closeAttach(); else openAttach(); });
/* tapping the message box takes the panel away and brings the keyboard back, like Signal */
$('#textInput').addEventListener('focus', () => { if(attOpen()) closeAttach(); });
/* a tap anywhere on the compose pill is a tap on the field: the attachment keyboard goes away and
   the caret lands in the box. Signal's input panel closes the same way (InputPanel.java). */
(() => {
  const cf = document.querySelector('#composer .cf');
  if(!cf) return;
  const grab = e => {
    if(e && e.target && e.target.closest && e.target.closest('button')) return;
    if(attOpen()) closeAttach();
    const ti = $('#textInput');
    if(ti){ try { ti.focus({preventScroll: true}); } catch(err){ try { ti.focus(); } catch(e2){} } }
  };
  cf.addEventListener('touchstart', grab, {passive: true});
  cf.addEventListener('click', grab);
})();

/* ---------- the newest pictures and videos, one scrolling row ---------- */
function attDur(item){
  let ms = 0;
  ['durationMs','duration','dur'].forEach(k => { if(!ms && item[k]) ms = +item[k]; });
  if(!ms) return '';
  let t = Math.round(ms / 1000);
  const m = Math.floor(t / 60); t = t % 60;
  return m + ':' + (t < 10 ? '0' + t : t);
}
function attSendMedia(item){
  const br = window.PhoneHealthBridge;
  const tile = document.querySelector('.amtile[data-id="' + item.id + '"]');
  if(!tile || tile.querySelector('.amspin')) return;
  const kind = galKind(item.mime);
  /* Signal's order, ported: the tap opens the preview and NOTHING is uploaded yet. the selection
     goes into the send flow as a handle to the picked item
     (conversation/AttachmentKeyboardMediaAdapter.java:136 -> listener.onMediaClicked;
      feature/media-send/.../MediaSendFlowActivityContract.kt:161,169 PreUploadHandle/SelectedMedia),
     and the upload happens when he confirms (MediaSendFlowActivityContract.kt:43 createIntent).
     the picture he edits is uploaded by edSendBlob when he taps send, which is that same order. */
  if(kind === 'image' && br){
    /* their Edit screen, not the web editor */
    let ep = '';
    try { if(typeof br.mediaPath === 'function') ep = br.mediaPath(item.id) || ''; } catch(e){ ep = ''; }
    if(ep && phEditNative(ep)) return;
    const u = phUrlOfId(item.id, item.mime);
    if(u){ phOpenQueue([{url: u, spare: phAltUrlOfId(item.id, item.mime), id: item.id, mime: item.mime, kind: 'image', edit: null}], ''); return; }
  }
  if(!br){ toast(L('الاختيار مش متاح','Picking is not available')); return; }
  /* a clip opens the trim screen, which is Signal's path for a video and the only place a clip is
     edited before it goes (MediaEditScreen for video, then send). it used to hand the raw file to
     the uploader here, and on his phone that did nothing at all - no screen, no bubble, no word.
     a path is what the trim screen needs, so the id is turned into one first. */
  if(kind === 'video'){
    /* the same queue the pictures go through, with the clip's own review step */
    let path = '';
    try { if(typeof br.mediaPath === 'function') path = br.mediaPath(item.id) || ''; } catch(e){ path = ''; }
    if(!path){ toast(L('تعذّر فتح الفيديو','Could not open the video')); return; }
    phOpenQueue([{url: '', path: path, id: item.id, mime: item.mime || 'video/mp4', kind: 'video', edit: null}], '');
    return;
  }
  if(typeof br.uploadMedia !== 'function'){ toast(L('الرفع مش متاح على النسخة دي','Uploading is not available in this build')); return; }
  const sp = document.createElement('span'); sp.className = 'amspin'; sp.textContent = '…'; tile.appendChild(sp);
  galPending = {kind, mime: item.mime, name: item.name};
  try { br.uploadMedia(item.id, item.mime, item.name, kind); }
  catch(e){ sp.remove(); galPending = null; toast(L('تعذّر الرفع','Upload failed')); }
}
/* one frame out of a video, drawn in the page: the phone hands over its own copy, a hidden <video>
   is seeked a second in, and the frame is taken from it. used only when the media store gives no
   thumbnail, so a video tile is never an empty image. */
function videoFrameThumb(item){
  return new Promise(resolve => {
    const br = window.PhoneHealthBridge;
    let url = '';
    try { url = (br && typeof br.stageMedia === 'function') ? (br.stageMedia(item.id, item.mime) || '') : ''; } catch(e){ url = ''; }
    if(!url){ resolve(''); return; }
    const v = document.createElement('video');
    v.muted = true; v.playsInline = true; v.preload = 'auto'; v.crossOrigin = 'anonymous';
    let done = false;
    const finish = out => { if(done) return; done = true; try { v.removeAttribute('src'); v.load(); } catch(e){} resolve(out); };
    v.addEventListener('loadeddata', () => {
      try { v.currentTime = Math.min(1, (v.duration || 2) / 3); } catch(e){}
    }, {once: true});
    v.addEventListener('seeked', () => {
      try {
        const c = document.createElement('canvas');
        const side = Math.min(v.videoWidth || 240, v.videoHeight || 240);
        c.width = 240; c.height = 240;
        const g = c.getContext('2d');
        g.drawImage(v, ((v.videoWidth || side) - side) / 2, ((v.videoHeight || side) - side) / 2, side, side, 0, 0, 240, 240);
        finish(c.toDataURL('image/jpeg', 0.7));
      } catch(e){ finish(''); }
    }, {once: true});
    v.addEventListener('error', () => finish(''), {once: true});
    setTimeout(() => finish(''), 4000);
    v.src = url;
    try { v.load(); } catch(e){}
  });
}
function attLoadMedia(){
  const strip = $('#attMedia'), panel = $('#attachPanel');
  if(!strip || !panel) return;
  const br = window.PhoneHealthBridge;
  let list = null;
  if(br && typeof br.mediaList === 'function'){
    let allowed = true;
    try { allowed = br.mediaAllowed ? !!br.mediaAllowed() : true; } catch(e){ allowed = true; }
    if(allowed){ try { list = JSON.parse(br.mediaList(20) || '[]'); } catch(e){ list = []; } }
  } else if(window.__phDemoMedia){
    list = window.__phDemoMedia;    /* the demo build's stand-in for the phone's media store */
  }
  strip.innerHTML = '';
  if(!list || !list.length){
    strip.classList.add('hidden');
    panel.classList.add('nomedia');
    return;
  }
  panel.classList.remove('nomedia');
  strip.classList.remove('hidden');
  /* the newest item sits against the start padding: Chrome starts an RTL row scrolled past it */
  const pinStart = () => { try { strip.scrollLeft = 0; } catch(e){} };
  requestAnimationFrame(pinStart); setTimeout(pinStart, 60);
  list.slice(0, 20).forEach((item, i) => {
    const t = document.createElement('button');
    t.type = 'button'; t.className = 'amtile'; t.dataset.id = item.id;
    if(galKind(item.mime) === 'video'){
      const v = document.createElement('span'); v.className = 'amv';
      v.innerHTML = '<svg viewBox="0 0 24 24" width="34" height="34" fill="currentColor"><path d="M8 5.5v13l11-6.5z"/></svg>';
      t.appendChild(v);
      const d = attDur(item);
      if(d){ const b = document.createElement('span'); b.className = 'amd'; b.textContent = d; t.appendChild(b); }
    }
    t.addEventListener('click', () => attSendMedia(item));
    strip.appendChild(t);
    /* thumbnails arrive one by one, only the row on screen, like the gallery sheet */
    setTimeout(() => {
      let src = '';
      try { src = (br && typeof br.mediaThumb === 'function') ? (br.mediaThumb(item.id, 420) || '') : (item.thumb || ''); }
      catch(e){ src = item.thumb || ''; }
      const put = (u) => {
        if(!u || !t.isConnected || t.querySelector('img')) return;
        const im = document.createElement('img'); im.src = u; im.alt = '';
        t.insertBefore(im, t.firstChild);
      };
      if(src){ put(src); return; }
      /* no thumbnail came back. for a video that is the common case on phones whose media store
         will not hand one out, and an empty <img> is what drew the grey broken tile. so the frame
         is pulled out of the clip itself: the phone's own copy is served to the page, one frame is
         drawn off it, and the play badge stays on top. Signal's media keyboard shows a real frame
         with its play badge, never an empty box. */
      if(galKind(item.mime) === 'video'){
        videoFrameThumb(item).then(put).catch(() => {});
      }
    }, 16 * i);
  });
}
/* the phone's own gallery app (vivo Gallery, MIUI Gallery ...), not Google Photos */
function pickFromPhoneGallery(kind){
  closeAttach();
  avPicking = false;
  const br = window.PhoneHealthBridge;
  if(br && typeof br.pickGallery === 'function'){ try { phIntentStart(); br.pickGallery(kind); return; } catch(e){} }
  armPick(); $('#fileInput').click();
}
/* the Gallery tile opens this app's own media screen: photos and videos in one grid, the way
   Signal's does. The phone's stock gallery answers an image-only ACTION_PICK, so a video could
   never be reached from here (MainActivity.pickFromGallery("image")). */
$('#attGallery').addEventListener('click', () => {
  /* one entry for media, the way Signal has it: photos and video in the same picker, several at a
     time, and the album selector at the top of that picker. it is the app's own picker screen,
     which is where the folder control lives now - the separate "several pictures" tile is gone
     because it only ever opened this same screen. */
  closeAttach();
  const br = window.PhoneHealthBridge;
  if(br && typeof br.openPicker === 'function'){ try { phIntentStart(); br.openPicker(); return; } catch(e){} }
  galSelMode = true;
  galSel = [];
  openGallery();
});

/* File uses the phone's own document picker: it comes straight back to the chat and needs no
   all-files access */
$('#attFile').addEventListener('click', () => { closeAttach(); armPick(); $('#docInput').click(); });
/* poll composer: question, 2..12 options, optional multiple answers */
let pollOpts = 0;
function pollRenumber(){
  document.querySelectorAll('#pollOpts input').forEach((el, i) => { el.placeholder = L('خيار ' + (i + 1), 'Option ' + (i + 1)); });
  pollOpts = document.querySelectorAll('#pollOpts input').length;
  const add = $('#pollAdd');
  if(add) add.style.display = pollOpts >= 12 ? 'none' : '';
}
function pollAddOption(value){
  const box = $('#pollOpts');
  if(box.querySelectorAll('input').length >= 12) return;
  const row = document.createElement('div'); row.className = 'pollrow popt';
  const i = document.createElement('input'); i.type = 'text'; i.autocomplete = 'off'; i.spellcheck = false; i.className = 'pfield';
  if(value) i.value = value;
  /* Signal's option rows carry a drag handle on the trailing edge (CreatePollFragment), and a
     second tap on the handle removes the row when there are more than two */
  /* Signal's own drag handle glyph (ic_drag_handle.xml, two bars) and the drag itself: the row
     follows the finger and swaps with whatever row it passes (CreatePollFragment, dragHandleWidth 56dp) */
  const h = document.createElement('button'); h.type = 'button'; h.className = 'pdrag';
  h.innerHTML = '<svg viewBox="0 0 24 24" width="20" height="20" fill="currentColor" aria-hidden="true"><path d="M5,9.125C4.517,9.125 4.125,9.517 4.125,10C4.125,10.483 4.517,10.875 5,10.875H19C19.483,10.875 19.875,10.483 19.875,10C19.875,9.517 19.483,9.125 19,9.125H5Z"/><path d="M5,13.125C4.517,13.125 4.125,13.517 4.125,14C4.125,14.483 4.517,14.875 5,14.875H19C19.483,14.875 19.875,14.483 19.875,14C19.875,13.517 19.483,13.125 19,13.125H5Z"/></svg>';
  h.setAttribute('aria-label', 'اسحب لإعادة الترتيب');
  h.addEventListener('pointerdown', ev => {
    ev.preventDefault();
    try { h.setPointerCapture(ev.pointerId); } catch(err){}
    row.classList.add('dragging');
    const move = e2 => {
      const rows = [...box.children];
      const over = rows.find(r => { const b = r.getBoundingClientRect(); return e2.clientY >= b.top && e2.clientY <= b.bottom; });
      if(over && over !== row){
        if(rows.indexOf(over) < rows.indexOf(row)) box.insertBefore(row, over);
        else box.insertBefore(row, over.nextSibling);
        pollRenumber();
      }
    };
    const up = () => {
      row.classList.remove('dragging');
      h.removeEventListener('pointermove', move); h.removeEventListener('pointerup', up); h.removeEventListener('pointercancel', up);
      try { h.releasePointerCapture(ev.pointerId); } catch(err){}
    };
    h.addEventListener('pointermove', move); h.addEventListener('pointerup', up); h.addEventListener('pointercancel', up);
  });
  row.appendChild(i); row.appendChild(h); box.appendChild(row);
  pollRenumber();
}
function openPoll(){
  $('#pollQ').value = '';
  $('#pollMulti').checked = false;
  $('#pollOpts').innerHTML = '';
  pollAddOption(); pollAddOption();
  $('#pollErr').classList.add('hidden');
  $('#pollSheet').classList.remove('hidden');
  setTimeout(() => { try { $('#pollQ').focus(); } catch(e){} }, 60);
}
function closePoll(){ $('#pollSheet').classList.add('hidden'); }
$('#attPoll').addEventListener('click', () => { closeAttach(); openPoll(); });
$('#pollClose').addEventListener('click', closePoll);
$('#pollAdd').addEventListener('click', () => pollAddOption());
$('#pollOk').addEventListener('click', async () => {
  const err = $('#pollErr');
  err.classList.add('hidden');
  const q = String($('#pollQ').value || '').trim();
  const o = [...document.querySelectorAll('#pollOpts input')].map(i => String(i.value || '').trim()).filter(x => x);
  if(!q){ err.textContent = L('اكتب سؤال التصويت','Type the poll question'); err.classList.remove('hidden'); return; }
  if(o.length < 2){ err.textContent = L('محتاج خيارين على الأقل','At least two options'); err.classList.remove('hidden'); return; }
  const multi = !!$('#pollMulti').checked;
  closePoll();
  try { await send('poll', {body: JSON.stringify({q: q.slice(0, 200), o: o, multi: multi})}); }
  catch(e){ toast(L('تعذّر إنشاء التصويت','Could not create the poll')); }
});

/* contact: the phone's own contacts list (native bridge); manual entry only when there is no
   bridge, e.g. the browser preview */
window.__phPresence = function(p){ try { setPresence(p); } catch(e){} };
window.__phContact = function(data){
  try {
    const c = typeof data === 'string' ? JSON.parse(data) : (data || {});
    const n = String(c.n || '').slice(0, 80), p = String(c.p || '').slice(0, 40);
    if(!n && !p) return;
    send('contact', {body: JSON.stringify({n: n, p: p})}).catch(() => {});
  } catch(e){}
};
$('#attContact').addEventListener('click', () => {
  closeAttach();
  const b = window.PhoneHealthBridge;
  if(b && typeof b.pickContact === 'function'){
    try { phIntentStart(); b.pickContact(); return; } catch(e){}
  }
  openForm(L('مشاركة جهة اتصال','Share a contact'), [
    {key:'n', label: L('الاسم','Name')},
    {key:'p', label: L('رقم الهاتف','Phone number'), type:'tel', numeric:true}
  ], async v => {
    const n = String(v.n || '').trim();
    const p = String(v.p || '').trim();
    if(!n && !p) throw new Error(L('اكتب اسم أو رقم','Type a name or a number'));
    await send('contact', {body: JSON.stringify({n: n.slice(0, 80), p: p.slice(0, 40)})});
  });
});
$('#attLocation').addEventListener('click', () => {
  closeAttach();
  if(!navigator.geolocation){ toast(L('الموقع مش متاح على الجهاز ده','Location is not available on this device')); return; }
  toast(L('جارٍ تحديد موقعك…','Getting your location…'));
  /* on a WebView build without the location permission the request never answers, so say so
     instead of leaving him waiting with nothing on screen */
  let settled = false;
  const guard = setTimeout(() => {
    if(settled) return;
    settled = true;
    toast(L('تحديد الموقع محتاج إذن الموقع في نسخة التطبيق الجديدة','Location needs the permission in the new app build'));
  }, 12000);
  navigator.geolocation.getCurrentPosition(pos => {
    settled = true; clearTimeout(guard);
    const c = pos.coords || {};
    send('location', {body: JSON.stringify({lat: c.latitude, lng: c.longitude, acc: Math.round(c.accuracy || 0)})})
      .catch(() => {});
  }, () => {
    settled = true; clearTimeout(guard);
    toast(L('تعذّر تحديد الموقع، راجع إذن الموقع','Could not get your location, check the permission'));
  }, {enableHighAccuracy: true, timeout: 15000, maximumAge: 60000});
});
$('#docInput').addEventListener('change', async e => {
  phPicking = false;
  const f = e.target.files && e.target.files[0];
  e.target.value = '';
  if(!f) return;
  if(f.size > 25 * 1024 * 1024){ toast('الحد الأقصى 25 ميجا'); return; }
  try {
    toast(L('جارٍ الرفع…','Uploading…'));
    const up = await uploadBlob(f, f.name);
    await send('file', {mediaKey: up.key, mediaType: up.type || f.type, mediaSize: up.size, body: f.name});
  } catch(err){ toast(L('فشل الرفع: ','Upload failed: ') + err.message); }
});
/* the camera is drawn by the app itself when the bridge exists: the WebView's media stack on some
   phones refuses to open it at all */
/* a picture that came back from their editor, natively. it is finished: no queue, no second
   editor, straight onto the send path with the caption the editor gave it. */
window.__phPhotoEdited = async function(path, cap){
  phIntentDoneSoon();
  if(!path) return;
  try {
    const u = phUrlOfPath(path, 'image/jpeg');
    if(!u){ toast(L('تعذّر فتح الصورة','Could not open the picture')); return; }
    const r = await fetch(u);
    const blob = await r.blob();
    await sendMediaRowFirst(blob, cap || '', 'image');
  } catch(e){ toast(L('تعذّر الإرسال','Could not send')); }
};
window.__phCamShot = function(path){
  phIntentDoneSoon();
  if(!path) return;
  /* a picture taken or picked to read the other person's code is decoded, never sent */
  if(qrPicking){ qrPicking = false; qrDecodePath(path); return; }
  const br = window.PhoneHealthBridge;
  /* a profile picture: the gallery answered, go straight to the round crop and upload nothing */
  if(avPicking){
    avPicking = false;
    let avThumb = '';
    try { if(br && typeof br.localThumb === 'function') avThumb = br.localThumb(path, 1600); } catch(e){}
    if(avThumb) avOpen(avThumb);
    else toast(L('تعذّر فتح الصورة','Could not open the picture'));
    return;
  }
  /* the camera's shot opens the editor and stops there. it used to open the editor and upload the
     file in the same breath, so the picture went out while he was still looking at it */
  /* their Edit screen, not the web editor */
  if(phEditNative(path)) return;
  const u = phUrlOfPath(path, 'image/jpeg');
  if(u){ phOpenQueue([{url: u, spare: phAltUrlOfPath(path), id: 0, path: path, mime: 'image/jpeg', kind: 'image', edit: null}], ''); }
  else toast(L('تعذّر فتح الصورة','Could not open the picture'));
};
/* their clip screen, natively: the bridge hands the clip over and gets the range back, the same
   shape the camera returns (path, trimStart, trimEnd, muted). a build whose bridge has no such call
   keeps the web page, so an old install still has a working video path. */
window.__phVideoEdited = function(raw){
  phIntentDoneSoon();
  let o = null;
  try { o = JSON.parse(raw); } catch(e){ o = null; }
  if(!o || !o.path) return;
  const it = {url: '', spare: '', id: 0, path: o.path, mime: 'video/mp4', kind: 'video', edit: null,
              dur: o.trimEnd || 0,
              /* the quality he picked on their screen rides with this clip, not the app's setting */
              quality: o.quality === 'high' ? 'high' : 'standard',
              trim: {trimStart: o.trimStart || 0, trimEnd: o.trimEnd || 0, muted: o.muted ? 1 : 0}};
  try { sendVideoRowFirst(it, o.caption || ''); } catch(e){ toast(L('تعذّر الإرسال','Could not send')); }
};
window.__phVideoEditFail = function(){ toast(L('تعذّر فتح الفيديو','Could not open the video')); };
function phNativeVideo(path){
  const br = window.PhoneHealthBridge;
  if(!br || typeof br.openVideoEditor !== 'function') return false;
  try { phIntentStart(); br.openVideoEditor(path); return true; } catch(e){ return false; }
}
window.__phCamVideo = function(path){
  phIntentDoneSoon();
  if(!path) return;
  /* their clip screen when this build has it; the web page below is the fallback */
  if(phNativeVideo(path)) return;
  vpLocalPath = path;
  /* nothing is uploaded here. the clip opens on the trim screen and leaves when he taps send
     there, which is the same order the pictures follow and the order he asked for: it used to go
     up the moment the screen opened, before he had cut a single frame */
  /* the editor screen, not the phone's plain player: a clip on its way out has to be cut and can
     be muted before it leaves, so both the camera and the picker land on the same screen */
  vpShell(null);
  /* the clip plays from the phone itself, straight away: the app serves the file to the page over
     a loopback address, so there is no upload, no download and no waiting for either */
  let local = '';
  try {
    const b = window.PhoneHealthBridge;
    if(b && typeof b.localVideoUrl === 'function') local = b.localVideoUrl(path);
    if(!local && b && typeof b.videoThumbAsync === 'function') b.videoThumbAsync(path, 900);
  } catch(e){}
  if(local) vpSetSrc(local);
};
/* the one way a picked picture reaches the editor. Signal's send flow carries the picked handles
   into the editor and uploads on confirm (MediaSendFlowActivityContract.kt:43,161,169), so nothing
   here touches the network: the editor's send is the only place a file leaves.
   the url is the phone's own copy served over the loopback (it answers with CORS so the canvas can
   read it), which keeps the full resolution the editor renders from. */
/* one queue for both kinds, like theirs: a picked picture and a picked clip enter the same send
   flow (MediaSendFlowActivityContract.kt collects MediaItem for image and video alike), the review
   step comes before anything leaves, and the upload happens on send. a clip's review step is the
   trim screen, which is also where their flow cuts it; a picture's is the editor. the entry point
   and the order are the same for both. */
/* ---------- a clip's page carries the player and the trim strip ----------
   Signal's media edit screen keeps the clip and its trim handles on the same page as the rest of the
   selection (feature/media-send/.../screens/edit/MediaEditScreen.kt, one pager page per item). the
   strip here is the one the trim screen already draws - same geometry constants, same hit test,
   same drag - moved onto the page instead of duplicated, so there is no second implementation to
   drift. leaving the page puts it back where it came from. */
let edVideoBound = false;
function edVideoMount(it){
  const holder = $('#edVideoHolder');
  const src = $('#vidPrev');
  if(!holder || !src || !it || !it.path) return false;
  const stage = src.querySelector('.vp-stage');
  const trim = $('#vpTrim');
  if(!stage || !trim) return false;
  /* the page is the clip playing, the way theirs is: their edit page puts a VideoPlayer in the
     main area, hides its controls, loops it, mutes it and plays it (VideoEditorFragment.kt:116-120),
     and a tap on the player pauses it (:125-127). the trim bar sits under the player and the mute
     is a toolbar button shown only for a clip (MediaEditorToolbar.kt:181-184, isMuteVisible). */
  holder.appendChild(stage);
  holder.appendChild(trim);
  holder.classList.remove('hidden');
  vpLocalPath = it.path;
  vpTrimReset();
  trim.classList.remove('hidden');
  /* their player's error block is not part of the page: it belongs to the trim screen */
  const err = $('#vpErr'); if(err) err.classList.add('hidden');
  const v = $('#vpVideo');
  if(v){
    v.setAttribute('playsinline', '');
    v.controls = false;      /* player.hideControls() */
    /* a clip is not a gif: theirs only loops and mutes the gif branch (VideoEditorFragment.kt:100-119);
       a normal clip opens paused on its first frame with the play button showing, and the sound is
       whatever the clip's mute says (:165-190, player.mute()/unmute() from VideoTrimData.isMuted) */
    v.loop = false;
    v.muted = !!(it.trim && it.trim.muted);
  }
  let url = '';
  try {
    const b = window.PhoneHealthBridge;
    if(b && typeof b.localVideoUrl === 'function') url = b.localVideoUrl(it.path) || '';
  } catch(e){ url = ''; }
  if(url){
    vpSetSrc(url);
    /* paused on the first frame, play button showing: theirs does not autoplay a clip */
    try { if(v){ v.pause(); } } catch(e){}
    try { const pb = $('#edPlayBadge'); if(pb) pb.classList.remove('hidden'); } catch(e){}
    try { vpPlayPaint(); } catch(e){}
  }
  else if(it.dur){ try { vpTrim.dur = it.dur; vpTrim.end = it.dur; } catch(e){} }
  /* a tap on the player pauses it, as theirs does */
  if(v && !v.dataset.tapBound){
    v.dataset.tapBound = '1';
    v.addEventListener('click', () => { try { v.pause(); } catch(e){} try { vpPlayPaint(); } catch(e){} });
    /* the play button fades out while the clip runs and comes back when it stops
       (VideoEditorFragment.kt:100-135: onPlaying -> hud.fadePlayButton(), onStopped -> showPlayButton) */
    const badge = $('#edPlayBadge');
    const paint = () => { try { if(badge) badge.classList.toggle('hidden', !v.paused && !v.ended); } catch(e){} };
    v.addEventListener('play', paint);
    v.addEventListener('pause', paint);
    v.addEventListener('ended', paint);
  }
  /* the play badge belongs to the page, not to the picture container: the picture is hidden while
     a clip is up, and a badge inside it would go with it. theirs puts the play control on the
     player itself (VideoEditorPlayButtonLayout, VideoEditorFragment.kt:121-123). */
  const badge = $('#edPlayBadge');
  if(badge && !holder.contains(badge)) holder.appendChild(badge);
  /* the mute rides in the editor's tool row while a clip is up, and goes back when it is not */
  const mute = $('#vpMute');
  const row = document.querySelector('#editor .edtop');
  if(mute && row && !row.contains(mute)){
    mute.dataset.home = 'tools';
    row.insertBefore(mute, document.querySelector('#edAdd') || null);
    mute.classList.remove('hidden');
  }
  try { if(!edVideoBound){ vpTrimBind(); edVideoBound = true; } } catch(e){}
  try { vpTrimDraw(); } catch(e){}
  edVideoApplyTrim(it);
  if(v){
    v.addEventListener('loadedmetadata', () => { try { edVideoApplyTrim(it); } catch(e){} }, {once: true});
  }
  return true;
}
function edVideoUnmount(){
  const holder = $('#edVideoHolder');
  const src = $('#vidPrev');
  if(!holder || !src) return;
  const stage = holder.querySelector('.vp-stage');
  const trim = holder.querySelector('#vpTrim');
  const v = $('#vpVideo');
  if(v){ try { v.pause(); } catch(e){} try { v.loop = false; } catch(e){} }
  if(stage) src.insertBefore(stage, src.firstChild);
  if(trim){
    const bottom = src.querySelector('.vp-bottom');
    if(bottom) bottom.insertBefore(trim, bottom.firstChild); else src.appendChild(trim);
    trim.classList.add('hidden');
  }
  const badge = holder.querySelector('#edPlayBadge');
  if(badge){
    const wrap = $('#edWrap');
    if(wrap) wrap.appendChild(badge);
  }
  const mute = $('#vpMute');
  if(mute && mute.dataset.home === 'tools'){
    const tools = src.querySelector('.vp-tools');
    if(tools) tools.insertBefore(mute, tools.firstChild); else src.appendChild(mute);
    delete mute.dataset.home;
  }
  holder.classList.add('hidden');
  vpLocalPath = null;
}
/* what the page's handles say, kept on the item so it survives a turn of the page */
function edVideoCommit(it){
  if(!it) return;
  try {
    /* the range itself, not the send payload: the payload only carries a cut when it counts as one,
       and a page that comes back must show the handles where he left them */
    it.trim = {trimStart: vpTrim.start || 0, trimEnd: vpTrim.end || vpTrim.dur || 0,
               muted: ($('#vpMute') && $('#vpMute').classList.contains('on')) ? 1 : 0};
    it.dur = it.trim.trimEnd || vpTrim.dur || it.dur || 0;
    if(vpTrim && vpTrim.still) it.poster = vpTrim.still;
  } catch(e){}
}
function edVideoApplyTrim(it){
  if(!it || !it.trim) return;
  try {
    vpTrim.start = Math.max(0, it.trim.trimStart || 0);
    vpTrim.end = it.trim.trimEnd || vpTrim.dur || 0;
    vpTrimDraw();
    try { vpTrimTime(null); } catch(e){}
  } catch(e){}
}

/* OURS: one road into their native Edit screen for a picture that came from the gallery, so the
   page's own entry points (the attachment strip's tiles, a picture handed back by the picker) stop
   opening the web editor. The camera already ends there; this is the same destination for the rest. */
function phEditNative(path){
  const br = window.PhoneHealthBridge;
  if(br && path && typeof br.editPhoto === 'function'){ try { br.editPhoto(path); return true; } catch(e){} }
  return false;
}
function phOpenQueue(items, caption){
  if(!items || !items.length){ toast(L('تعذّر فتح الصورة','Could not open the picture')); return false; }
  try { closeAttach(); } catch(e){}
  /* the selection goes in first, then the page opens on its first item, and the page opens as what
     that item is. this used to open with a hardcoded 'image' and an empty url for anything that was
     not a picture, so a picked clip was handed to the picture loader, the loader had nothing to
     decode, and the editor closed with 'could not open the image - every source was tried'. theirs
     carries the whole selection into the flow and opens each item as its own kind
     (MediaSendFlowActivityContract.kt:43,161,169; one pager page per item in MediaEditScreen.kt). */
  const prevQueue = edQueue, prevIdx = edIdx;
  edQueue = items.slice();
  edIdx = 0;
  const first = edQueue[0];
  window.__phQueueOpening = 1;
  try { edOpen(first.url || '', null, first.kind === 'video' ? 'video' : 'image', first.spare || ''); }
  catch(e){ window.__phQueueOpening = 0; edQueue = prevQueue; edIdx = prevIdx; return false; }
  window.__phQueueOpening = 0;
  try { edQueuePaint(); } catch(e){}
  const c = $('#edCaption');
  if(c && caption){ c.value = caption; }
  return true;
}
/* two ways to hand the editor a picture, in this order:
   1. the phone's own JPEG, as a data URL. this is the same call the attachment strip uses for its
      thumbnails, so it is known to render on his handset.
   2. the full-resolution copy over the loopback, which the canvas can also read.
   the loopback was tried first and his phone refused it outright - the toast came the instant he
   tapped - so the proven path leads now and the other one is the spare. */
function phUrlOfPath(path, mime){
  const br = window.PhoneHealthBridge;
  if(!br) return '';
  const sizes = [1600, 800, 420];
  for(let i = 0; i < sizes.length; i++){
    let u = '';
    try { if(typeof br.localThumb === 'function') u = br.localThumb(path, sizes[i]) || ''; } catch(e){ u = ''; }
    if(u) return u;
  }
  let u2 = '';
  try { if(typeof br.localVideoUrl === 'function') u2 = br.localVideoUrl(path) || ''; } catch(e){ u2 = ''; }
  return u2;
}
/* the picture, asked for at a few sizes before anything is given up on. the strip asks at 420 and
   those thumbnails render on his phone, so the smaller sizes are known-good fallbacks rather than
   guesses: 1600 first for the editor's quality, then 800, then the proven 420, and only then the
   loopback copy. */
function phUrlOfId(id, mime){
  const br = window.PhoneHealthBridge;
  if(!br) return '';
  const sizes = [1600, 800, 420];
  for(let i = 0; i < sizes.length; i++){
    let u = '';
    try { if(typeof br.mediaThumb === 'function') u = br.mediaThumb(String(id), sizes[i]) || ''; } catch(e){ u = ''; }
    if(u) return u;
  }
  let u2 = '';
  try { if(typeof br.stageMedia === 'function') u2 = br.stageMedia(id, mime) || ''; } catch(e){ u2 = ''; }
  return u2;
}
function phAltUrlOfId(id, mime){
  const br = window.PhoneHealthBridge;
  try { if(br && typeof br.stageMedia === 'function') return br.stageMedia(id, mime) || ''; } catch(e){}
  return '';
}
function phAltUrlOfPath(path){
  const br = window.PhoneHealthBridge;
  try { if(br && typeof br.localVideoUrl === 'function') return br.localVideoUrl(path) || ''; } catch(e){}
  return '';
}
/* a clip among the picked files keeps its own trim screen; it is opened once the pictures that
   came with it have gone, so a mixed pick never loses the video */
let phPickedVideos = [];
function phPickedDrainVideos(){
  if(!phPickedVideos.length) return;
  const next = phPickedVideos.shift();
  try { window.__phCamVideo(next); } catch(e){}
}
window.__phOpenGallery = function(){ try { openGallery(); } catch(e){} };
window.__phPickMedia = function(id, mime, name){
  phIntentDone();
  const br = window.PhoneHealthBridge;
  if(!br) return;
  const kind = String(mime || '').indexOf('video') === 0 ? 'video' : 'image';
  if(kind === 'video'){ phPickedVideos.push(String(id)); phPickedDrainVideos(); return; }
  /* their Edit screen, on the phone's own copy of the picture */
  let np = '';
  try { if(typeof br.mediaPath === 'function') np = br.mediaPath(id) || ''; } catch(e){ np = ''; }
  if(np && phEditNative(np)) return;
  const u = phUrlOfId(id, mime || 'image/jpeg');
  if(!u){ toast(L('تعذّر فتح الصورة','Could not open the picture')); return; }
  phOpenQueue([{url: u, spare: phAltUrlOfId(id, mime || 'image/jpeg'), id: id, mime: mime || 'image/jpeg', kind: 'image', edit: null}], '');
};
window.__phCamFail = function(){
  phIntentDone(); toast(L('تعذّر فتح الكاميرا','Could not open the camera')); };
$('#camBtn').addEventListener('click', () => {
  avPicking = false;
  const br = window.PhoneHealthBridge;
  if(br && typeof br.startCam === 'function'){
    try { phIntentStart(); br.startCam(); return; } catch(e){}
  }
  toast(L('تعذّر فتح الكاميرا','Could not open the camera'));
});
$('#fileInput').addEventListener('click', () => { try { $('#fileInput').removeAttribute('capture'); } catch(e){} });
$('#fileInput').addEventListener('change', async e => {
  phPicking = false;
  const f = e.target.files && e.target.files[0];
  e.target.value = '';
  if(!f) return;
  /* the profile picture uses this same input: it opens the round crop and stops there */
  if(avPicking){
    avPicking = false;
    try { avOpen(URL.createObjectURL(f)); }
    catch(err){ toast(L('تعذّر فتح الصورة','Could not open the picture')); }
    return;
  }
  if(f.size > 25 * 1024 * 1024){ toast('الحد الأقصى 25 ميجا'); return; }
  try {
    let blob = f, kind = f.type.startsWith('video') ? 'video' : (f.type.startsWith('audio') ? 'voice' : 'image');
    if(kind === 'image') blob = await compressImage(f);
    toast('جارٍ الرفع…');
    const up = await uploadBlob(blob, f.name);
    await send(kind, {mediaKey: up.key, mediaType: up.type, mediaSize: up.size});
  } catch(err){ toast(L('فشل الرفع: ','Upload failed: ') + err.message); }
});

/* ---------- editor before sending: pen, text, emoji, rotate, crop, filters, HD, caption ---------- */
/* no tool is armed when the editor opens: Signal's editor starts in Mode.NONE
   (ImageController.kt:88 `var mode: Mode by mutableStateOf(Mode.NONE)`), and a tool only
   becomes active when one of its buttons is tapped */
const ed = {open: false, img: null, base: null, rot: 0, crop: 0, filter: 'none', hd: false,
  tool: null, color: '#ff3b30', strokes: [], items: [], drag: null, mediaKey: null, kind: 'image', caption: ''};
const ED_FILTERS = [
  ['none', 'الأصلي', 'none'],
  ['bw', 'أبيض وأسود', 'grayscale(1)'],
  ['sepia', 'قديم', 'sepia(0.85)'],
  ['warm', 'دافئ', 'saturate(1.35) contrast(1.05)'],
  ['cool', 'بارد', 'hue-rotate(-12deg) saturate(1.1)'],
  ['soft', 'ناعم', 'brightness(1.08) contrast(0.92) saturate(1.05)']
];

/* ---------- media quality: Signal's two tiers, and both really change the file ----------
   SentMediaQuality.STANDARD/HIGH (core/util-jvm/.../models/media/SentMediaQuality.kt:12-14).
   Photos: PushMediaConstraints.MediaConfig LEVEL_1 = 1600 px at JPEG 70, LEVEL_3 = 4096 px at
   JPEG 75 (PushMediaConstraints.java:127-133, chosen at :103-113).
   Video: VideoConstants.DEFAULT_LVL1_STANDARD = 480 short edge at 1.0 Mbps; DEFAULT_HIGH = 720 at
   4.0 Mbps (VideoConstants.kt:20,25), chosen at PushMediaConstraints.java:99-101. */
const PHQ = { standard: {photo: 1600, jpeg: 0.70, videoShort: 480, videoBitrate: 1000000}, high: {photo: 4096, jpeg: 0.75, videoShort: 720, videoBitrate: 4000000} };
function phQTier(){ return PHQ[state.quality === 'high' ? 'high' : 'standard']; }
function phQPaint(){
  const hi = state.quality === 'high';
  ['#edQuality','#vpQuality'].forEach(s => { const b = $(s); if(b) b.classList.toggle('lowq', !hi); });
  const qs = $('#qSheet');
  if(qs){ const st = $('#qStandard'), hg = $('#qHigh'); if(st) st.classList.toggle('on', !hi); if(hg) hg.classList.toggle('on', hi); }
}
function phQOpen(){ const q = $('#qSheet'); if(!q) return; phQPaint(); q.classList.remove('hidden'); }
function phQClose(){ const q = $('#qSheet'); if(q) q.classList.add('hidden'); }
function phQSet(v){ state.quality = (v === 'high') ? 'high' : 'standard'; try { localStorage.setItem('ph_quality', state.quality); } catch(e){} phQPaint(); phQClose(); }
['#edQuality','#vpQuality'].forEach(s => { const b = $(s); if(b) b.addEventListener('click', phQOpen); });
$('#qStandard') && $('#qStandard').addEventListener('click', () => phQSet('standard'));
$('#qHigh') && $('#qHigh').addEventListener('click', () => phQSet('high'));
$('#qSheet') && $('#qSheet').addEventListener('click', e => { if(e.target && e.target.id === 'qSheet') phQClose(); });
try { const q0 = localStorage.getItem('ph_quality'); if(q0 === 'high' || q0 === 'standard') state.quality = q0; } catch(e){}
setTimeout(() => { try { phQPaint(); } catch(e){} }, 0);


function edBuildBase(){
  const img = ed.img;
  if(!img) return;
  const rot = ((ed.rot % 360) + 360) % 360;
  /* work on a screen-sized copy: a 12-megapixel photo has no business being redrawn
     for every stroke, and the full picture is used again only when the file is saved */
  const nw = img.naturalWidth, nh = img.naturalHeight;
  const cap = phQTier().photo;
  const k = Math.max(nw, nh) > cap ? cap / Math.max(nw, nh) : 1;
  const w0 = Math.round(nw * k), h0 = Math.round(nh * k);
  const rotW = (rot === 90 || rot === 270) ? h0 : w0;
  const rotH = (rot === 90 || rot === 270) ? w0 : h0;
  /* turn the picture first, at its own proportions, then take the crop out of that:
     the canvas is never stretched to a shape the picture does not have */
  const full = document.createElement('canvas');
  full.width = rotW; full.height = rotH;
  const fg = full.getContext('2d');
  const f = (ED_FILTERS.find(x => x[0] === ed.filter) || ED_FILTERS[0])[2];
  try { fg.filter = f; } catch(e){}
  fg.save();
  fg.translate(rotW / 2, rotH / 2);
  fg.rotate(rot * Math.PI / 180);
  fg.drawImage(img, -w0 / 2, -h0 / 2, w0, h0);
  fg.restore();
  /* the dial's fine angle, on top of the 90s: the canvas grows to the turned picture's own bounds,
     the way their model does it (EditorModel.java rotate), so nothing is clipped off at 10 degrees */
  let src = full, sw = rotW, sh = rotH;
  const fine = edFine || 0;
  if(fine % 360 !== 0){
    /* the picture turns inside the crop and is scaled just enough that the crop stays covered, the
       way their model does it (EditorModel.java:157-161 setMainImageEditorMatrixRotation ->
       scaleMainImageEditorMatrixToFitInsideCropBounds :163-184). growing the canvas under a fixed
       crop instead leaves empty corners inside the frame. */
    const a = fine * Math.PI / 180, ca = Math.abs(Math.cos(a)), sa = Math.abs(Math.sin(a));
    const cover = Math.max(rotW / (rotW * ca + rotH * sa), rotH / (rotW * sa + rotH * ca));
    const fc = document.createElement('canvas');
    fc.width = rotW; fc.height = rotH;
    const fx = fc.getContext('2d');
    fx.translate(rotW / 2, rotH / 2); fx.rotate(a); fx.scale(cover, cover); fx.drawImage(full, -rotW / 2, -rotH / 2);
    src = fc; sw = rotW; sh = rotH;
  }
  let cw = sw, ch = sh, cx = 0, cy = 0;
  if(ed.crop){
    const target = ed.crop;                 /* width / height */
    let w = sw, h = Math.round(sw / target);
    if(h > sh){ h = sh; w = Math.round(sh * target); }
    cw = w; ch = h; cx = Math.round((sw - w) / 2); cy = Math.round((sh - h) / 2);
  }
  if(cw === sw && ch === sh){ ed.base = src; return; }
  const c = document.createElement('canvas');
  c.width = cw; c.height = ch;
  const g = c.getContext('2d');
  g.drawImage(src, cx, cy, cw, ch, 0, 0, cw, ch);
  ed.base = c;
}
/* Signal draws a stroke as a cubic Bezier through the sampled points, with control points solved
   from a tridiagonal system (AutomaticControlPointBezierLine.java:150-197, "bezier splines",
   particleincell 2012), and drops samples closer together than the brush
   (AutomaticControlPointBezierLine.java:64-73 addPointFiltered). our strokes were straight
   lineTo segments through every raw point, which is why a fast drag looked like a polygon.
   this is that algorithm, on normalised 0..1 points. */
function bezControls(k){
  const n = k.length - 1;
  if(n < 2) return null;
  const a = new Array(n), b = new Array(n), c = new Array(n), r = new Array(n), p1 = new Array(n), p2 = new Array(n);
  a[0] = 0; b[0] = 2; c[0] = 1; r[0] = k[0] + 2 * k[1];
  for(let i = 1; i < n - 1; i++){ a[i] = 1; b[i] = 4; c[i] = 1; r[i] = 4 * k[i] + 2 * k[i + 1]; }
  a[n - 1] = 2; b[n - 1] = 7; c[n - 1] = 0; r[n - 1] = 8 * k[n - 1] + k[n];
  for(let i = 1; i < n; i++){
    const m = a[i] / b[i - 1];
    b[i] = b[i] - m * c[i - 1];
    r[i] = r[i] - m * r[i - 1];
  }
  p1[n - 1] = r[n - 1] / b[n - 1];
  for(let i = n - 2; i >= 0; --i) p1[i] = (r[i] - c[i] * p1[i + 1]) / b[i];
  for(let i = 0; i < n - 1; i++) p2[i] = 2 * k[i + 1] - p1[i + 1];
  p2[n - 1] = 0.5 * (k[n] + p1[n - 1]);
  return {p1: p1, p2: p2};
}
function strokePath(g, pts, w, h){
  if(pts.length < 2) return;
  const xs = pts.map(p => p.x), ys = pts.map(p => p.y);
  const cx = bezControls(xs), cy = bezControls(ys);
  g.moveTo(xs[0] * w, ys[0] * h);
  if(!cx){ g.lineTo(xs[1] * w, ys[1] * h); return; }
  for(let i = 1; i < pts.length - 1; i++){
    g.bezierCurveTo(cx.p1[i - 1] * w, cy.p1[i - 1] * h, cx.p2[i - 1] * w, cy.p2[i - 1] * h, xs[i + 1] * w, ys[i + 1] * h);
  }
}
/* one repaint per frame, the way Android's invalidate() lands on the next frame. the editor used to
   repaint the whole picture on every pointermove, which is the stutter he felt. */
let edRaf = 0;
function edRenderSoon(){
  if(edRaf) return;
  edRaf = requestAnimationFrame(() => { edRaf = 0; try { edRender(); } catch(e){} });
}
let pxCache = null, pxScratch = null;
function edRender(){
  const cv = $('#edCanvas');
  if(!cv || !ed.base) return;
  try { edHuePaint(); } catch(e){}
  cv.width = ed.base.width;
  cv.height = ed.base.height;
  const g = cv.getContext('2d');
  g.clearRect(0, 0, cv.width, cv.height);
  g.drawImage(ed.base, 0, 0);
  /* strokes */
  g.lineCap = 'round'; g.lineJoin = 'round';
  ed.strokes.forEach(st => {
    if(st.points.length < 2) return;
    if(st.kind === 'pixelate'){
      /* the blur brush is one shape, not a disc per sample. Signal's blur is a drawing session that
         renders as a live mask (ImageEditorTouchHandler.setDrawing(drawing, blur); the blur tools in
         feature/media-send/.../edit/image/BlurFacesBar.kt and DrawAnywhereToBlurPill.kt arm it).
         here the same shape is used as a mask over one downscaled copy of the picture: one
         downscale for the whole frame and two draws per stroke. it used to build a small canvas and
         a clip for EVERY sample point on EVERY repaint, which is what made blurring stutter. */
      const lw = Math.max(8, (st.width || 0.052) * cv.width);
      if(!pxCache){ pxCache = document.createElement('canvas'); }
      const sw = Math.max(6, Math.round(cv.width / 12)), sh = Math.max(6, Math.round(cv.height / 12));
      if(pxCache.width !== sw || pxCache.height !== sh){ pxCache.width = sw; pxCache.height = sh; }
      const pg = pxCache.getContext('2d');
      try { pg.drawImage(ed.base, 0, 0, sw, sh); } catch(e){}
      if(!pxScratch){ pxScratch = document.createElement('canvas'); }
      if(pxScratch.width !== cv.width || pxScratch.height !== cv.height){ pxScratch.width = cv.width; pxScratch.height = cv.height; }
      const sg = pxScratch.getContext('2d');
      sg.setTransform(1, 0, 0, 1, 0, 0);
      sg.clearRect(0, 0, cv.width, cv.height);
      sg.lineCap = 'round'; sg.lineJoin = 'round'; sg.strokeStyle = '#fff'; sg.lineWidth = lw;
      sg.beginPath(); strokePath(sg, st.points, cv.width, cv.height); sg.stroke();
      sg.globalCompositeOperation = 'source-in';
      sg.imageSmoothingEnabled = false;
      sg.drawImage(pxCache, 0, 0, cv.width, cv.height);
      sg.globalCompositeOperation = 'source-over';
      g.drawImage(pxScratch, 0, 0);
      return;
    }
    if(st.kind === 'marker'){ g.globalAlpha = 0x60 / 255; g.lineWidth = Math.max(8, st.width * cv.width); }
    g.strokeStyle = st.color;
    g.lineWidth = Math.max(2, st.width * cv.width);
    g.beginPath();
    strokePath(g, st.points, cv.width, cv.height);
    g.stroke();
    g.globalAlpha = 1;
  });
  /* text and emoji */
  ed.items.forEach((it, idx) => {
    const size = it.size * cv.width;
    g.font = (it.type === 'emoji' ? '' : '600 ') + size + 'px sans-serif';
    g.textAlign = 'center';
    g.textBaseline = 'middle';
    const cx = it.x * cv.width, cy = it.y * cv.height;
    const wpx = g.measureText(it.text).width;
    /* a text element can carry its own background plate, which is the style toggle in their text bar
       (TextModeColorBar.kt:74 TextStyleToggle) */
    if(it.type === 'text' && it.bg){
      const pad = size * 0.28;
      g.fillStyle = 'rgba(0,0,0,.55)';
      const bw = wpx + pad * 2, bh = size * 1.25;
      const rr2 = Math.min(bh / 2, size * 0.3);
      g.beginPath();
      if(g.roundRect) g.roundRect(cx - bw / 2, cy - bh / 2, bw, bh, rr2);
      else g.rect(cx - bw / 2, cy - bh / 2, bw, bh);
      g.fill();
    }
    if(it.type === 'text'){
      g.lineWidth = Math.max(2, size * 0.08);
      g.strokeStyle = 'rgba(0,0,0,.55)';
      g.strokeText(it.text, cx, cy);
      g.fillStyle = it.color || '#ffffff';
    } else {
      g.fillStyle = '#ffffff';
    }
    g.fillText(it.text, cx, cy);
    /* the selected element shows its box and its scale handle, the way a selected renderer does in
       their editor (SelectedElementGuideRenderer.kt, and ElementScaleEditSession.kt:27 for the drag) */
    if(ed.sel === idx){
      const bw = wpx + size * 0.5, bh = size * 1.35;
      g.strokeStyle = 'rgba(255,255,255,.85)';
      g.lineWidth = Math.max(2, cv.width * 0.003);
      g.strokeRect(cx - bw / 2, cy - bh / 2, bw, bh);
      const hx = cx + bw / 2, hy = cy + bh / 2;
      g.fillStyle = '#ffffff';
      g.beginPath(); g.arc(hx, hy, Math.max(9, cv.width * 0.018), 0, Math.PI * 2); g.fill();
      g.strokeStyle = 'rgba(0,0,0,.35)';
      g.beginPath(); g.arc(hx, hy, Math.max(9, cv.width * 0.018), 0, Math.PI * 2); g.stroke();
      ed.handle = {x: hx / cv.width, y: hy / cv.height, item: idx};
    }
  });
  if(ed.sel === null || ed.sel === undefined) ed.handle = null;
}
const edTiming = {local: null, fetch: null, decode: null, base: null, paint: null};
window.__edTiming = edTiming;
/* the editor is put on screen straight away with a spinner: the decode of a 12MP photo used to
   happen while the screen was still the camera, which is what made the preview feel slow */
let edAwait = 0;
function edWait(){
  ed.open = true;
  ed.mediaKey = null; ed.kind = 'image'; ed.img = null;
  ed.rot = 0; ed.crop = 0; ed.filter = 'none'; ed.strokes = []; ed.items = []; ed.hd = false;
  edHist = {undo: [], redo: []}; ed.brushWidth = ed.brushWidth || 0.008;
  /* Signal's editor opens with nothing armed: no tool selected, no colour row, no brush controls
     (ImageEditorToolbar.kt - the tools are toggle buttons whose selected state is the tool in use,
     and the colour bar belongs to the draw state). ours kept the last tool and the .draw class, so
     it could open already in the drawing state with the colour row showing. */
  ed.tool = null; ed.mediaKind = null;
  try { const eb0 = $('#editor'); if(eb0) eb0.classList.remove('draw'); } catch(e){}
  try { edSetTool(null); } catch(e){}
  ed.caption = '';
  /* every image opens neutral: the next one in a batch starts with nothing armed either */
  ed.tool = null;
  document.querySelectorAll('#editor .edtop .edrb').forEach(b => b.classList.remove('on'));
  ['#edPenBar','#edFilterBar'].forEach(sel => { const x = $(sel); if(x) x.classList.add('hidden'); });
  const cap = $('#edCaption'); if(cap) cap.value = '';
  const e = $('#editor'); if(e) e.classList.remove('hidden');
  const l = $('#edLoading'); if(l) l.classList.remove('hidden');
  edAwait = performance.now();
}
function edLoaded(){ const l = $('#edLoading'); if(l) l.classList.add('hidden'); }
function edSay(ms){ edAwait = 0; }
/* the picture the phone made for us, off the JS thread */
window.__phThumb = function(path, dataUrl){
  if(!dataUrl){ toast(L('تعذّر فتح الصورة','Could not open the image')); edAwait = 0; edLoaded(); edClose(); return; }
  window.__phQueueOpening = 1;
  try { edOpen(dataUrl, null, 'image'); } catch(e){ edAwait = 0; edLoaded(); } finally { window.__phQueueOpening = 0; }
};
function edOpen(url, key, kind, spareUrl){
  const t0 = performance.now();
  ed.spareUrl = spareUrl || '';
  edTiming.decode = null; edTiming.base = null; edTiming.paint = null;
  ed.open = true;
  ed.mediaKey = key || null;
  ed.kind = kind || 'image';
  ed.videoPath = (kind === 'video') ? (edQueue[edIdx] && edQueue[edIdx].path) || null : null;
  ed.rot = 0; ed.crop = 0; ed.filter = 'none'; ed.strokes = []; ed.items = []; ed.hd = false;
  ed.caption = '';
  const cap = $('#edCaption'); if(cap) cap.value = '';
  const edBox = $('#editor');
  edBox.classList.remove('hidden');
  edBox.classList.toggle('vidpage', kind === 'video');
  try {
    if(kind === 'video') edVideoMount(edQueue[edIdx] || {});
    else edVideoUnmount();
  } catch(e){}
  const pb = $('#edPlayBadge'); if(pb) pb.classList.toggle('hidden', kind !== 'video');
  try { if(!window.__phQueueOpening){ edQueue = []; edIdx = 0; edQueuePaint(); } } catch(e){}
  try { edSetTool(null); } catch(e){}
  try { edStatePaint(); } catch(e){}
  phEdPush();
  edBuildFilterBar();
  const img = new Image();
  img.crossOrigin = 'anonymous';
  img.onload = () => {
    ed.img = img;
    edTiming.decode = Math.round(performance.now() - t0);
    edBuildBase();
    edTiming.base = Math.round(performance.now() - t0);
    edRender();
    edTiming.paint = Math.round(performance.now() - t0);
    edLoaded();
    if(edAwait) edSay(performance.now() - edAwait);
  };
  /* a picture that will not load gets one more try from the other source before the editor gives
     up, so a single refused path cannot close the editor on him */
  if(kind === 'video'){
    const it = edQueue[edIdx] || {};
    if(!url && it.poster) url = it.poster;
    if(!url){
      /* the frame the phone draws for this clip, the same call the strip's tiles use */
      const br = window.PhoneHealthBridge;
      window.__phVidThumb = function(pth, dataUrl){
        if(!dataUrl){ toast(L('تعذّر فتح الفيديو','Could not open the video')); edClose(); return; }
        const at = edIdx;
        if(edQueue[at]) edQueue[at].poster = dataUrl;
        if(!ed.open || ed.kind !== 'video') return;
        /* the poster arriving must not reset the queue: this is the same page, redrawn with its
           frame. without the guard edOpen treated it as a fresh open and emptied the selection. */
        window.__phQueueOpening = 1;
        try { edOpen(dataUrl, key, 'video', spareUrl); } finally { window.__phQueueOpening = 0; }
        edIdx = at;
        try { edQueuePaint(); } catch(e){}
      };
      try { if(br && typeof br.videoThumbAsync === 'function' && it.path){ br.videoThumbAsync(it.path, 900); return; } } catch(e){}
    }
  }
  let triedSpare = false;
  img.onerror = () => {
    if(!triedSpare && ed.spare && ed.spare !== url){
      triedSpare = true;
      img.src = ed.spare;
      return;
    }
    toast(L('تعذّر فتح الصورة — جرّبت الطرق كلها','Could not open the image - every source was tried'));
    edClose();
  };
  ed.spare = ed.spareUrl || '';
  img.src = url;
}
/* ---------- the editor carries every picked item, one page each ----------
   Signal's media send flow opens the editor on the whole selection and pages between the items
   (feature/media-send/.../screens/edit/MediaEditScreen.kt:246-260, one pager page per
   SelectedMedia, each with its own EditorState; the dots under it are the pager's indicator). edits
   are kept per item, and nothing is uploaded until send. */
let edQueue = [];       /* [{url, id, mime, kind, edit, path, poster, trim}] */
let vpQueueItem = null; /* the item the trim screen was opened for, when it came from the pager */
let edAddMode = false;  /* the plus was tapped inside the pager: the next pick adds, it does not replace */
/* the plus outlives the trip to the picker. their selection lives in the flow's view model, which
   the gallery screen is a destination inside, so going to pick more and coming back finds the set
   exactly as it was (MediaSendFlowViewModel.addMedia :423-470). ours kept the intent in a flag that
   only survived while the editor stayed open, so when the return tore the editor down the pick came
   back as a fresh selection and the picture he was editing was gone. */
let edAddPending = false;
let edIdx = 0;
function edSnapEdit(){
  return {strokes: (ed.strokes || []).map(st => ({...st, points: st.points.slice()})), items: (ed.items || []).slice(),
          rot: ed.rot || 0, crop: ed.crop || 0, filter: ed.filter || 'none'};
}
function edApplyEdit(st){
  ed.strokes = (st && st.strokes) ? st.strokes : [];
  ed.items = (st && st.items) ? st.items : [];
  ed.rot = (st && st.rot) || 0; ed.crop = (st && st.crop) || 0; ed.filter = (st && st.filter) || 'none';
}
/* their thumbnail row (ThumbnailRow.kt): 44dp previews, 8dp corners, 4dp apart, the row padded by
   (screen - 44) / 2 so the centred preview is centred, with up to 8dp of extra padding on the one
   under the pager, the centred preview carrying the trash overlay (ThumbnailRow.kt:172-215,
   MediaSendMetrics.kt:21-22). */
const ED_THUMB = 44, ED_THUMB_GAP = 4, ED_THUMB_MAXPAD = 8;
function edQueuePaint(){
  const box = $('#edDots');
  if(!box) return;
  if(edQueue.length < 2){ box.classList.add('hidden'); box.innerHTML = ''; return; }
  box.classList.remove('hidden');
  const host = box.parentElement || box;
  const edge = Math.max(0, ((host.clientWidth || box.clientWidth) - ED_THUMB) / 2);
  box.style.paddingLeft = Math.max(0, edge - ED_THUMB_MAXPAD) + 'px';
  box.style.paddingRight = (edge + ED_THUMB_MAXPAD) + 'px';
  box.innerHTML = '';
  edQueue.forEach((it, i) => {
    const d = document.createElement('button');
    d.className = 'edth' + (i === edIdx ? ' on' : '');
    d.type = 'button';
    d.setAttribute('aria-label', 'صورة ' + (i + 1));
    const url = edQueueThumbUrl(it);
    if(url){ const im = document.createElement('img'); im.src = url; im.alt = ''; d.appendChild(im); }
    if(i === edIdx){
      const del = document.createElement('span');
      del.className = 'del';
      del.innerHTML = '<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M15 4V3H9v1H4v2h1v13c0 1.1.9 2 2 2h10c1.1 0 2-.9 2-2V6h1V4h-5zm2 15H7V6h10v13zM9 8h2v9H9V8zm4 0h2v9h-2V8z"/></svg>';
      del.addEventListener('click', ev => { ev.stopPropagation(); edQueueDrop(i); });
      d.appendChild(del);
    }
    d.addEventListener('click', () => { if(i !== edIdx) edQueueGo(i); });
    box.appendChild(d);
  });
  const on = box.querySelector('.edth.on');
  if(on) { try { on.scrollIntoView({block: 'nearest', inline: 'center'}); } catch(e){} }
}
function edQueueThumbUrl(it){
  try {
    if(it.thumb) return it.thumb;
    const br = window.PhoneHealthBridge;
    if(br && br.mediaThumb){
      if(it.id !== undefined && it.id !== null){ const u = br.mediaThumb(it.id, 96); if(u) return u; }
      if(it.key){ const u2 = br.mediaThumb(it.key, 96); if(u2) return u2; }
    }
    if(it.url) return it.url;
  } catch(e){}
  return '';
}
/* their row drives the pager: dragging it moves the pages, and a flick past 500px/s turns exactly
   one page (ThumbnailRow.kt:160-170), while a long press starts a reorder (rememberReorderableListState). */
(function(){
  const box = $('#edDots');
  if(!box) return;
  const STRIDE = ED_THUMB + ED_THUMB_GAP;
  let id = null, x0 = 0, lastX = 0, lastT = 0, vx = 0, moved = false, reorder = null, holdTimer = 0, holdIdx = -1;
  const at = e => { const r = box.getBoundingClientRect(); return e.clientX - r.left + box.scrollLeft; };
  const start = (ev) => {
    if(edQueue.length < 2) return;
    id = ev.pointerId; x0 = ev.clientX; lastX = ev.clientX; lastT = performance.now(); vx = 0; moved = false; reorder = null; holdIdx = -1;
    try { box.setPointerCapture(ev.pointerId); } catch(e){}
    const t = ev.target.closest && ev.target.closest('.edth');
    if(t){
      holdIdx = Array.prototype.indexOf.call(box.querySelectorAll('.edth'), t);
      holdTimer = setTimeout(() => { reorder = holdIdx; holdIdx = -1; try { navigator.vibrate && navigator.vibrate(10); } catch(e){} }, 400);
    }
  };
  const move = (ev) => {
    if(id === null || ev.pointerId !== id) return;
    const dx = ev.clientX - lastX;
    const now = performance.now();
    vx = dx / Math.max(1, now - lastT) * 1000; lastT = now; lastX = ev.clientX;
    if(Math.abs(ev.clientX - x0) > 6){ moved = true; clearTimeout(holdTimer); }
    if(reorder !== null){
      ev.preventDefault();
      const r = box.getBoundingClientRect();
      const over = Math.max(0, Math.min(edQueue.length - 1, Math.floor((ev.clientX - r.left + box.scrollLeft) / STRIDE)));
      if(over !== reorder){
        const it = edQueue.splice(reorder, 1)[0];
        edQueue.splice(over, 0, it);
        if(edIdx === reorder) edIdx = over;
        else if(reorder < edIdx && over >= edIdx) edIdx--;
        else if(reorder > edIdx && over <= edIdx) edIdx++;
        reorder = over;
        edQueuePaint();
      }
      return;
    }
    const pages = Math.round((ev.clientX - x0) / STRIDE);
    if(pages && moved){
      ev.preventDefault();
      const target = Math.max(0, Math.min(edQueue.length - 1, edIdx + pages));
      if(target !== edIdx){ edQueueGo(target); x0 = ev.clientX; }
    }
  };
  const end = () => {
    clearTimeout(holdTimer);
    if(id === null) return;
    if(reorder !== null){ reorder = null; edQueuePaint(); }
    else if(!moved && vx === 0){ /* a tap is the tile's own click */ }
    else if(Math.abs(vx) > 500){ edQueueGo(edIdx + (vx < 0 ? 1 : -1)); }
    id = null;
  };
  box.addEventListener('pointerdown', start);
  box.addEventListener('pointermove', move);
  box.addEventListener('pointerup', end);
  box.addEventListener('pointercancel', end);
})();
/* the overlay's trash takes the preview out of the queue, the way their DeleteBox does */
function edQueueDrop(i){
  if(edQueue.length <= 1) return;
  edQueue.splice(i, 1);
  if(edIdx >= edQueue.length) edIdx = edQueue.length - 1;
  edQueuePaint();
  const it = edQueue[edIdx];
  if(it){ try { edOpen(it.url, it.key || null, it.kind === 'video' ? 'video' : 'image', it.spare || ''); } catch(e){} }
}
function edQueueGo(i){
  if(i < 0 || i >= edQueue.length || i === edIdx) return;
  if(edQueue[edIdx].kind === 'video') edVideoCommit(edQueue[edIdx]);
  edQueue[edIdx].edit = edSnapEdit();
  edIdx = i;
  const it = edQueue[i];
  window.__phQueueOpening = 1;
  try { edOpen(it.url, null, it.kind === 'video' ? 'video' : 'image', it.spare || ''); } finally { window.__phQueueOpening = 0; }
  edApplyEdit(it.edit);
  try { edBuildBase(); edRender(); } catch(e){}
  edQueuePaint();
}
/* a hook so a mixed queue can be exercised without the phone bridge (browser checks only) */
window.__phQueueMixed = function(items){
  edQueue = (items || []).map(it => Object.assign({edit: null}, it));
  edIdx = 0;
  window.__phQueueOpening = 1;
  try { edOpen(edQueue[0].url, null, edQueue[0].kind === 'video' ? 'video' : 'image', edQueue[0].spare || ''); } finally { window.__phQueueOpening = 0; }
  edQueuePaint();
  return edQueue.length;
};
/* a hook so the queue can be exercised without the phone bridge (browser checks only) */
window.__phQueueUrls = function(urls){
  edQueue = (urls || []).map(u => ({url: u, kind: 'image', edit: null}));
  edIdx = 0;
  window.__phQueueOpening = 1;
  try { edOpen(edQueue[0].url, null, 'image'); } finally { window.__phQueueOpening = 0; }
  edQueuePaint();
  return edQueue.length;
};
function edOpenQueue(list){
  const br = window.PhoneHealthBridge;
  const items = [];
  (list || []).forEach(it => {
    if(galKind(it.mime) !== 'image') return;                 /* videos keep their own trim screen */
    let u = '';
    try { u = (br && typeof br.stageMedia === 'function') ? (br.stageMedia(it.id, it.mime) || '') : ''; } catch(e){ u = ''; }
    if(u) items.push({url: u, id: it.id, mime: it.mime, kind: 'image', edit: null});
  });
  if(!items.length) return false;
  edQueue = items; edIdx = 0;
  edOpen(items[0].url, null, 'image', items[0].spare || '');
  edQueuePaint();
  return true;
}
/* the swipe is handled on the canvas itself, in the same pointer session as the stroke, so there is
   no second listener to be shadowed and no state that outlives the gesture */
/* the editor's send: everything in the queue goes out now, each item with its own edits, the caption
   on the first one. this is the button that had no handler at all - the editor could not send. */
/* Signal's send order, ported: the message row goes out first with a pointer to the attachment and
   the bubble shows its own transfer state, then the file is rendered, sealed and uploaded, and the
   row is filled in with the key (POST /api/attach). if the upload fails the row stays, the bubble
   says "Send failed" with a retry, and retrying re-uploads the same file into the same message -
   nothing is lost and nothing is duplicated. */
async function sendMediaRowFirst(blobOrNull, cap, kind){
  const pb = pendingBubble(null, cap);
  let id = 0;
  try {
    const r = await api('/api/send', {method: 'POST', json: true, body: {kind: kind || 'image', body: cap || null, pending: true}});
    phMark('rowCreated');
    id = (r && r.message && r.message.id) || 0;
    if(id) sendingIds.add(id);
  } catch(e){ id = 0; }
  if(!id){ if(pb){ pendingSet(pb, 'failed'); } return; }
  const push = async () => {
    try {
      phMark('sendResp');
      pendingSet(pb, 'processing');
      phMark('blobStart');
      const blob = blobOrNull ? blobOrNull : await edBlob();
      phMark('blobDone');
      const up = await uploadBlob(blob, 'photo.jpg');
      await api('/api/attach', {method: 'POST', json: true, body: {id: id, mediaKey: up.key, mediaType: up.type || 'image/jpeg', mediaSize: up.size || 0}});
      pendingDone(pb);
      sendingIds.delete(id);
      try { await loadThread(); } catch(e){}
    } catch(e){
      pendingFail(pb, push);       /* the row is safe; the retry only re-sends the file */
    }
  };
  await push();
}
/* a clip out of the same pager: the row and its bubble go out first with the transfer state, then
   the file is cut (only if he trimmed it) and uploaded, then the row is filled in. same order as a
   picture, which is what one queue means. */
async function sendVideoRowFirst(it, cap){
  const pb = pendingBubble((it && it.poster) || '', cap);
  let id = 0;
  /* TEMPORARY: the same stage marks the photo path keeps, on the same clock. a clip never goes
     through the JS upload, so without these its send left no reading at all - the cut is the
     native trimVideo, the upload is the native uploadPathTagged, and the only thing the page did
     was wait. every mark is absolute; the deltas are subtractions between them. */
  let vStage = 'send';
  phMark('videoSend');
  try {
    phMark('sendStart');
    const r = await api('/api/send', {method: 'POST', json: true, body: {kind: 'video', body: cap || null, pending: true}});
    phMark('rowCreated');
    id = (r && r.message && r.message.id) || 0;
    if(id) sendingIds.add(id);
  } catch(e){ id = 0; }
  if(!id){ if(pb) pendingSet(pb, 'failed'); phVideoRecord(it, 'no-row', vStage); return; }
  const push = async () => {
    try {
      pendingSet(pb, 'processing');
      const path = it.path || '';
      if(!path) throw new Error('no path');
      const br = window.PhoneHealthBridge;
      const cut = it.trim && (it.trim.trimStart != null || it.trim.muted);
      let finalPath = path;
      if(cut && br && typeof br.trimVideo === 'function'){
        vStage = 'trim';
        phMark('trimStart');
        finalPath = await new Promise((resolve, reject) => {
          const t0 = Date.now();
          window.__phTrimDone = p2 => { try { resolve(p2); } catch(e){ reject(e); } };
          window.__phTrimFail = w => reject(new Error(w || 'trim'));
          const hiQ = it.quality ? it.quality === 'high' : state.quality === 'high';
          try { br.trimVideo(path, Math.round(it.trim.trimStart || 0), Math.round(it.trim.trimEnd || (it.dur || 0)), !!it.trim.muted, hiQ); }
          catch(e){ reject(e); }
          setTimeout(() => { if(Date.now() - t0 > 180000) reject(new Error('trim timeout')); }, 180000);
        });
        phMark('trimDone');
      } else {
        phMark('trimSkip');
      }
      vStage = 'upload';
      phMark('upStart');
      const up = await new Promise((resolve, reject) => {
        const tag = 'v' + Date.now().toString(36);
        multiWaiters[tag] = resolve;
        try { br.uploadPathTagged(finalPath, 'video/mp4', tag); } catch(e){ delete multiWaiters[tag]; reject(e); }
        setTimeout(() => { if(multiWaiters[tag]){ delete multiWaiters[tag]; reject(new Error('timeout')); } }, 300000);
      });
      phMark('upDone');
      if(!up || !up.key) throw new Error('upload');
      vStage = 'attach';
      phMark('attachStart');
      await api('/api/attach', {method: 'POST', json: true, body: {id: id, mediaKey: up.key, mediaType: up.type || 'video/mp4', mediaSize: up.size || 0, durationMs: it.dur || 0}});
      phMark('attachResp');
      pendingDone(pb);
      sendingIds.delete(id);
      vStage = 'thread';
      phMark('threadStart');
      try { await loadThread(); } catch(e){}
      phMark('threadDone');
      phVideoRecord(it, 'ok', vStage, up);
    } catch(e){ pendingFail(pb, push); phVideoRecord(it, 'fail:' + vStage, vStage, null, String((e && e.message) || e)); }
  };
  await push();
}
/* TEMPORARY: the clip's reading, in the same shape as the photo's, so the two can be read side by
   side on the server. absolute marks, deltas computed here, and the stage that was running when it
   failed. */
function phVideoRecord(it, outcome, stage, up, why){
  try {
    const m = phMarks;
    const d = (a, b) => (a && b) ? Math.round(b - a) : null;
    const marks = {};
    Object.keys(m).forEach(k => { marks[k] = Math.round(m[k]); });
    const rec = {
      rid: 'video', size: (up && up.size) || (it && it.mediaSize) || 0, outcome: outcome, stage: stage, why: why || '',
      durMs: (it && it.dur) || 0, trimmed: !!(it && it.trim && (it.trim.trimStart != null || it.trim.muted)),
      tapAbs: Math.round(m.tap || 0), sendAbs: Math.round(m.sendStart || 0), rowAbs: Math.round(m.rowCreated || 0),
      trimAbs: Math.round(m.trimStart || 0), trimDoneAbs: Math.round(m.trimDone || 0),
      upAbs: Math.round(m.upStart || 0), upDoneAbs: Math.round(m.upDone || 0),
      attachAbs: Math.round(m.attachStart || 0), attachDoneAbs: Math.round(m.attachResp || 0),
      threadAbs: Math.round(m.threadStart || 0), threadDoneAbs: Math.round(m.threadDone || 0),
      tapToRow: d(m.tap, m.rowCreated), rowToTrim: d(m.rowCreated, m.trimStart),
      trimMs: d(m.trimStart, m.trimDone), rowToUp: d(m.rowCreated, m.upStart),
      upMs: d(m.upStart, m.upDone), upToAttach: d(m.upDone, m.attachStart),
      attachMs: d(m.attachStart, m.attachResp), attachToThread: d(m.attachResp, m.threadStart),
      threadMs: d(m.threadStart, m.threadDone),
      tapToDone: d(m.tap, m.threadDone || m.attachResp || m.upDone),
      marks: marks
    };
    fetch('/api/diag/client', {method:'POST', headers:{'Authorization':'Bearer '+state.token,'content-type':'application/json'},
      body: JSON.stringify(rec)});
  } catch(e){}
}
/* a timing mark the page can record if it is there, and nothing at all if it is not */
function phMark(name){ try { if(typeof window.__phMark === 'function') window.__phMark(name); } catch(e){} }
async function edSendAll(){
  phMark('editorSend');
  const cap = (($('#edCaption') && $('#edCaption').value) || '').trim();
  if(edQueue.length){
    if(edQueue[edIdx].kind === 'video') edVideoCommit(edQueue[edIdx]);
    edQueue[edIdx].edit = edSnapEdit();
    const list = edQueue.slice();
    const at = edIdx;
    edClose();
    for(let i = 0; i < list.length; i++){
      const it = list[i];
      const kind = it.kind === 'video' ? 'video' : 'image';
      if(kind === 'video'){
        await sendVideoRowFirst(it, i === 0 ? cap : '');
        continue;
      }
      if(i !== at){
        window.__phQueueOpening = 1;
        try { edOpen(it.url, null, 'image', it.spare || ''); } finally { window.__phQueueOpening = 0; }
        edApplyEdit(it.edit);
        try { edBuildBase(); edRender(); } catch(e){}
        await new Promise(r => setTimeout(r, 60));
      }
      await sendMediaRowFirst(null, i === 0 ? cap : '', 'image');
    }
    edClose();
    try { phPickedDrainVideos(); } catch(e){}
    return;
  }
  edClose();
  await sendMediaRowFirst(null, cap, 'image');
  try { phPickedDrainVideos(); } catch(e){}
}
/* opens the editor with any image url (used by the camera/gallery flow, and by previews) */
window.__phOpenEditor = function(url){ try { edOpen(url, null, 'image'); } catch(e){} };
window.__phEdDbg = function(){ return {open: ed.open, tool: ed.tool, kind: ed.kind, strokes: ed.strokes.length, items: ed.items.length, queue: edQueue.length, idx: edIdx, trim: (edQueue[edIdx] && edQueue[edIdx].trim) || null, vpStart: (typeof vpTrim !== 'undefined' ? vpTrim.start : null), vpEnd: (typeof vpTrim !== 'undefined' ? vpTrim.end : null), vpDur: (typeof vpTrim !== 'undefined' ? vpTrim.dur : null), penOn: $('#edPen') ? $('#edPen').classList.contains('on') : null, strokeKinds: (ed.strokes || []).map(x => x.kind), strokeWidths: (ed.strokes || []).map(x => Math.round((x.width || 0) * 10000) / 10000), sel: (ed.sel === undefined ? null : ed.sel), handle: ed.handle || null, itemSizes: (ed.items || []).map(x => Math.round((x.size || 0) * 1000) / 1000), itemBgs: (ed.items || []).map(x => !!x.bg), lit: Array.from(document.querySelectorAll('#editor .edrb.on')).map(b => b.id)}; };
window.__phEdBack = function(){ return edBack(); };
/* Signal's back order (ImageController.kt:196-225): while a tool is up, back puts the tool away
   and the editor stays; with nothing armed, back leaves the editor */
function edBack(){
  if(ed.tool){
    ed.tool = null;
    document.querySelectorAll('#editor .edtop .edrb').forEach(b => b.classList.remove('on'));
    ['#edPenBar','#edFilterBar'].forEach(sel => { const x = $(sel); if(x) x.classList.add('hidden'); });
    return true;
  }
  return false;
}
function edClose(){
  try { if(edQueue[edIdx] && edQueue[edIdx].kind === 'video') edVideoCommit(edQueue[edIdx]); } catch(e){}
  try { edVideoUnmount(); } catch(e){}
  { const eb = $('#editor'); if(eb) eb.classList.remove('draw'); }
  ed.open = false;
  const e = $('#editor'); if(e) e.classList.add('hidden');
  if(phEdHist){ phEdHist = false; try { history.back(); } catch(x){} }
  ['#edPenBar','#edFilterBar'].forEach(sel => { const x = $(sel); if(x) x.classList.add('hidden'); });
  ed.img = null; ed.base = null;
}
/* the filter bar is gone: Signal's editor toolbar is crop/rotate, pen, draw, text, sticker and blur
   (feature/media-send/.../edit/image/ImageEditorToolbar.kt:84-155) and it has no filter tool, so
   the row of coloured filter tiles was ours and is removed rather than repaired. */
function edBuildFilterBar(){}
/* drawing and dragging on the picture
   ported from Signal's touch layer: one session per gesture, every pointer fed in, and a second
   finger commits the stroke instead of smearing it (lib/image-editor/.../ImageEditorTouchHandler.kt
   onDown/onMove/onSecondPointerDown/onUp:49-120). the pointer is captured so a stroke that leaves
   the canvas keeps going, every intermediate sample the system gives us is used
   (getCoalescedEvents - the web's equivalent of Android's historical motion events), samples
   closer together than the brush are dropped (AutomaticControlPointBezierLine.java:64-73), and the
   repaint happens once per frame instead of once per event. */
(function(){
  const cv = $('#edCanvas');
  let swId = null, swX = 0, swY = 0, swMoved = false;
  if(!cv) return;
  let cur = null, pid = null;
  const pos = (ev) => {
    const r = cv.getBoundingClientRect();
    return {x: Math.min(1, Math.max(0, (ev.clientX - r.left) / r.width)), y: Math.min(1, Math.max(0, (ev.clientY - r.top) / r.height))};
  };
  const endStroke = () => {
    /* a drag that ends on the trash deletes the element, as theirs does */
    if(ed.drag){
      const idx = ed.items.indexOf(ed.drag);
      const onTrash = idx >= 0 && edTrashHit({x: ed.drag.x, y: ed.drag.y});
      ed.drag = null; cur = null; pid = null;
      try { edTrashShow(false); } catch(e){}
      if(onTrash){ try { edTrashDrop(idx); return; } catch(e){} }
      edRenderSoon();
      return;
    }
    cur = null; pid = null; edRenderSoon();
  };
  const addPoint = p => {
    if(!cur) return;
    const w = Math.max(2, cur.width * (cv.width || 1));
    const last = cur.points[cur.points.length - 1];
    const dx = (p.x - last.x) * (cv.width || 1), dy = (p.y - last.y) * (cv.height || 1);
    if(dx * dx + dy * dy < w * w) return;      /* Signal's addPointFiltered */
    cur.points.push(p);
  };
  
/* their TrashRenderer, as behaviour: the target appears when an element is picked up, grows when the
   element is over it, and the drop deletes the element (ImageController deletes the selected element
   when the drag ends on the trash). */
function edTrashEl(){ return $('#edTrash'); }
function edTrashShow(on){
  const t = edTrashEl(); if(!t) return;
  t.classList.toggle('hidden', !on);
  if(!on){ t.classList.remove('hot'); return; }
  /* their target sits under the media, 16dp above its bottom edge (TrashRenderer.kt:66-68) */
  const cv = $('#edCanvas');
  if(cv){
    const c = cv.getBoundingClientRect();
    t.style.left = Math.round(c.left + c.width / 2) + 'px';
    t.style.bottom = Math.round((window.innerHeight - c.bottom) + 16) + 'px';
    t.style.top = 'auto';
  }
}
function edTrashHit(p){
  const t = edTrashEl(), cv = $('#edCanvas');
  if(!t || !cv || t.classList.contains('hidden')) return false;
  const r = t.getBoundingClientRect(), c = cv.getBoundingClientRect();
  const cx = (r.left + r.width / 2 - c.left) / c.width;
  const cy = (r.top + r.height / 2 - c.top) / c.height;
  const rad = (r.width / 2) / c.width;
  return Math.hypot(p.x - cx, p.y - cy) <= rad;
}
function edTrashDrop(i){
  const it = ed.items[i];
  if(!it) return;
  edPushHistory();
  ed.items.splice(i, 1);
  if(ed.sel === i) ed.sel = null;
  edTrashShow(false);
  edRender();
}
/* one gesture, two meanings, decided on pointerdown the way their touch handler decides it: with
     no tool armed the session is a page turn and never a stroke; with a tool armed it is a stroke
     and never a page turn (ImageEditorTouchHandler.onDown only begins a session for a drawing
     tool). the swipe used to be listened for on the wrapper, which never saw it once the canvas
     had the pointer, and an armed tool from a previous open made it dead as well. */
  cv.addEventListener('pointerdown', ev => {
    /* a selected element owns the gesture that starts on it: its scale handle, or its own box.
       this has to come before the page turn, because with no tool armed the canvas would otherwise
       hand every touch to the pager and the handle could never be dragged. */
    if(ed.tool === null || ed.tool === undefined){
      const p0 = pos(ev);
      if(ed.handle && ed.sel !== null && ed.sel !== undefined){
        const dx = (p0.x - ed.handle.x) * cv.width, dy = (p0.y - ed.handle.y) * cv.height;
        if(Math.sqrt(dx * dx + dy * dy) < Math.max(24, cv.width * 0.055)){
          const it = ed.items[ed.sel];
          if(it){
            edPushHistory();
            ed.scaling = {item: ed.sel, startSize: it.size, startDist: Math.max(0.0001, Math.hypot(p0.x - it.x, p0.y - it.y))};
            pid = ev.pointerId;
            try { cv.setPointerCapture(pid); } catch(e){}
            try { ev.preventDefault(); } catch(e){}
            return;
          }
        }
      }
      for(let i = ed.items.length - 1; i >= 0; i--){
        const it = ed.items[i];
        if(Math.abs(it.x - p0.x) < 0.14 && Math.abs(it.y - p0.y) < 0.07){
          edPushHistory();
          ed.sel = i;
          ed.drag = it; pid = ev.pointerId;
          try { cv.setPointerCapture(pid); } catch(e){}
          try { edTrashShow(true); } catch(e){}
          const now = Date.now();
          if(ed.lastTap && ed.lastTap.idx === i && now - ed.lastTap.t < 400 && it.type === 'text'){ ed.lastTap = null; edEditText(i); }
          else ed.lastTap = {idx: i, t: now};
          edRenderSoon();
          try { ev.preventDefault(); } catch(e){}
          return;
        }
      }
    }
    if(ed.tool === null || ed.tool === undefined){
      swId = ev.pointerId; swX = ev.clientX; swY = ev.clientY; swMoved = false;
      /* the page turn claims the gesture here, so the browser does not get to scroll instead and
         cancel the stream. this is the call whose absence killed the swipe on his phone. */
      try { ev.preventDefault(); } catch(e){}
      try { cv.setPointerCapture(ev.pointerId); } catch(e){}
      return;
    }
    if(pid !== null){
      /* a second finger: the stroke is committed as it stands and drawing stops here, exactly the
         transition ImageEditorTouchHandler.onSecondPointerDown makes before a pinch takes over */
      try { cv.releasePointerCapture(pid); } catch(e){}
      endStroke();
      return;
    }
    ev.preventDefault();
    const p = pos(ev);
    /* the scale handle first: it sits at the element's corner and is the only thing that resizes it */
    if(ed.handle && ed.sel !== null && ed.sel !== undefined){
      const h = ed.handle;
      const dx = (p.x - h.x) * cv.width, dy = (p.y - h.y) * cv.height;
      if(Math.sqrt(dx * dx + dy * dy) < Math.max(22, cv.width * 0.05)){
        ed.scaling = {item: h.item, startSize: ed.items[h.item].size, startDist: Math.max(1, Math.hypot(p.x - ed.items[h.item].x, p.y - ed.items[h.item].y))};
        pid = ev.pointerId;
        try { cv.setPointerCapture(pid); } catch(e){}
        edPushHistory();
        return;
      }
    }
    for(let i = ed.items.length - 1; i >= 0; i--){
      const it = ed.items[i];
      if(Math.abs(it.x - p.x) < 0.14 && Math.abs(it.y - p.y) < 0.07){
        edPushHistory();
        ed.sel = i;
        ed.drag = it; pid = ev.pointerId;
        try { cv.setPointerCapture(pid); } catch(e){}
        try { edTrashShow(true); } catch(e){}
        /* a second tap on the same element opens its words again, which is their double-tap
           (ImageController.beginTextEditing at ImageController.kt:530) */
        const now = Date.now();
        if(ed.lastTap && ed.lastTap.idx === i && now - ed.lastTap.t < 400 && it.type === 'text'){
          ed.lastTap = null;
          edEditText(i);
        } else {
          ed.lastTap = {idx: i, t: now};
        }
        edRenderSoon();
        return;
      }
    }
    ed.sel = null;
    edRenderSoon();
    if(!ed.tool) return;
    pid = ev.pointerId;
    try { cv.setPointerCapture(pid); } catch(e){}
    edPushHistory();      /* one snapshot per stroke, so undo takes the whole stroke back */
    cur = {color: ed.color, width: edStrokeWidth(ed.tool), kind: ed.tool, points: [p]};
    ed.strokes.push(cur);
    edRenderSoon();
  });
  cv.addEventListener('pointermove', ev => {
    if(ed.scaling && ev.pointerId === pid){
      const p = pos(ev);
      const it = ed.items[ed.scaling.item];
      if(it){
        const d = Math.hypot(p.x - it.x, p.y - it.y);
        it.size = Math.max(0.03, Math.min(0.5, ed.scaling.startSize * (d / ed.scaling.startDist)));
        edRenderSoon();
      }
      return;
    }
    if(swId !== null){
      if(ev.pointerId !== swId) return;
      if(Math.abs(ev.clientX - swX) > 10 || Math.abs(ev.clientY - swY) > 10) swMoved = true;
      return;
    }
    if(pid === null || ev.pointerId !== pid) return;
    if(ed.drag){
      const p = pos(ev);
      ed.drag.x = p.x; ed.drag.y = p.y;
      try { const t = edTrashEl(); if(t) t.classList.toggle('hot', edTrashHit(p)); } catch(e){}
      edRenderSoon(); return;
    }
    if(!cur) return;
    ev.preventDefault();
    let evs = null;
    try { evs = ev.getCoalescedEvents ? ev.getCoalescedEvents() : null; } catch(e){ evs = null; }
    if(evs && evs.length){ for(const e of evs) addPoint(pos(e)); }
    else addPoint(pos(ev));
    edRenderSoon();
  });
  cv.addEventListener('pointerup', ev => {
    if(ed.scaling && ev.pointerId === pid){ ed.scaling = null; endStroke(); return; }
    if(swId !== null && ev.pointerId === swId){
      const dx = ev.clientX - swX, dy = ev.clientY - swY;
      swId = null;
      if(swMoved && Math.abs(dx) >= 50 && Math.abs(dx) > Math.abs(dy)) edQueueGo(dx < 0 ? edIdx + 1 : edIdx - 1);
      return;
    }
    if(pid === null || ev.pointerId === pid) endStroke();
  });
  cv.addEventListener('pointercancel', ev => {
    /* a cancel after a horizontal drag is the browser taking the gesture back. the page turn is
       still what he asked for, so it completes on the accumulated distance instead of dying */
    if(swId !== null){
      const dx = (ev.clientX || swX) - swX, dy = (ev.clientY || swY) - swY;
      swId = null;
      if(swMoved && Math.abs(dx) >= 40 && Math.abs(dx) > Math.abs(dy)) edQueueGo(dx < 0 ? edIdx + 1 : edIdx - 1);
      return;
    }
    endStroke();
  });
  /* some WebViews hand the page touch events and never a usable pointer stream. the same rule runs
     here so the page turn does not depend on which family of events arrives. */
  cv.addEventListener('touchstart', ev => {
    if(ed.tool) return;
    if(ev.touches.length !== 1){ swId = null; return; }
    const t = ev.touches[0];
    swId = 't'; swX = t.clientX; swY = t.clientY; swMoved = false;
    try { ev.preventDefault(); } catch(e){}
  }, {passive: false});
  cv.addEventListener('touchmove', ev => {
    if(swId !== 't') return;
    if(ev.touches.length !== 1){ swId = null; return; }
    const t = ev.touches[0];
    if(Math.abs(t.clientX - swX) > 10 || Math.abs(t.clientY - swY) > 10) swMoved = true;
    try { ev.preventDefault(); } catch(e){}
  }, {passive: false});
  cv.addEventListener('touchend', ev => {
    if(swId !== 't') return;
    const t = (ev.changedTouches && ev.changedTouches[0]) || null;
    swId = null;
    if(!t || !swMoved) return;
    const dx = t.clientX - swX, dy = t.clientY - swY;
    if(Math.abs(dx) >= 40 && Math.abs(dx) > Math.abs(dy)) edQueueGo(dx < 0 ? edIdx + 1 : edIdx - 1);
  }, {passive: false});
  cv.addEventListener('lostpointercapture', endStroke);
})();
$('#edClose').addEventListener('click', edClose);
/* the video page's trim control: the trim screen opens on this item, and its commit stores the cut
   on the queue item instead of sending, so the pager stays the one place a selection is reviewed */
$('#edPlayBadge') && $('#edPlayBadge').addEventListener('click', () => {
  const v = $('#vpVideo');
  if(!v){ return; }
  try {
    if(v.paused){ const p = v.play(); if(p && p.catch) p.catch(() => {}); }
    else v.pause();
  } catch(e){}
  try { vpPlayPaint(); } catch(e){}
});
$('#edAdd') && $('#edAdd').addEventListener('click', () => {
  edAddMode = true;      /* what comes back from the picker joins the selection, it does not replace it */
  edAddPending = true;   /* and it is still an add after the trip closes and reopens the editor */
  const br = window.PhoneHealthBridge;
  if(br && typeof br.openPicker === 'function'){ try { phIntentStart(); br.openPicker(); return; } catch(e){} }
  if(br && typeof br.pickGallery === 'function'){ try { phIntentStart(); br.pickGallery('image'); return; } catch(e){} }
  try { pickFromPhoneGallery('image'); } catch(e){}
});
/* exactly one tool may be lit, and only while it is the active one. Signal's toolbar is a row of
   toggle buttons whose selected state is the tool in use (ImageEditorToolbar.kt:22-23
   iconToggleButtonColors, and each tool's onClick begins that edit at :84-155). our pen button was
   lit on tap and never cleared, so it stayed highlighted with no tool active. */
/* the armed tool is one value and it is the only thing that decides what a drag makes. Signal's
   toolbar is a row of toggles over a single tool id (ImageEditorToolbar: each button sets the
   tool), and their touch handler reads that id when a session begins (ImageEditorTouchHandler:
   a session only starts for a drawing tool, and the stroke it builds is that tool's). here the id
   used to live in two fields at once - `ed.kind` meant both the media kind and the stroke kind -
   so the pen always won and the marker and the blur drew nothing at all. */
/* every button that arms a drawing tool, including the pen in the draw bar (#edPen2): that one is
   the pen he taps once a tool bar is open, and it was missing from this map, so arming it set the
   armed tool to null while the button still lit up - the pen that would not draw. */
/* ---------- undo and redo, per edit ----------
   theirs keeps an undo and a redo stack of edit commands for the session (core/model/UndoRedoStacks.java,
   ImageController.undo/redo at ImageController.kt:415,419) and both buttons sit on the drawing
   toolbar (ImageEditorUndoRedoButtons.kt:51,64). a snapshot here is the same thing in one value:
   every stroke, every placed element, the rotation and the crop. */
let edHist = {undo: [], redo: []};
/* the selected element, the scale handle it shows, and the text element's own colour and plate */
ed.sel = null; ed.handle = null; ed.scaling = null; ed.lastTap = null;
function edSnapshot(){
  return JSON.stringify({
    strokes: (ed.strokes || []).map(st => ({color: st.color, width: st.width, kind: st.kind, points: st.points.map(p => ({x: p.x, y: p.y}))})),
    items: (ed.items || []).map(it => Object.assign({}, it)),
    rot: ed.rot || 0, crop: ed.crop || 0
  });
}
function edRestore(snap){
  let v = null; try { v = JSON.parse(snap); } catch(e){ return; }
  ed.strokes = (v.strokes || []).map(st => Object.assign({}, st, {points: st.points.map(p => ({x: p.x, y: p.y}))}));
  ed.items = (v.items || []).map(it => Object.assign({}, it));
  ed.rot = v.rot || 0; ed.crop = v.crop || 0;
  try { edBuildBase(); edRender(); } catch(e){}
  try { edHistPaint(); } catch(e){}
}
function edPushHistory(){
  try {
    edHist.undo.push(edSnapshot());
    if(edHist.undo.length > 40) edHist.undo.shift();
    edHist.redo.length = 0;
  } catch(e){}
  try { edHistPaint(); } catch(e){}
}
function edUndo(){
  if(!edHist.undo.length) return;
  edHist.redo.push(edSnapshot());
  edRestore(edHist.undo.pop());
}
function edRedo(){
  if(!edHist.redo.length) return;
  edHist.undo.push(edSnapshot());
  edRestore(edHist.redo.pop());
}
function edHistPaint(){
  const u = $('#edUndo'), r = $('#edRedo');
  if(u) u.classList.toggle('dim', !edHist.undo.length);
  if(r) r.classList.toggle('dim', !edHist.redo.length);
}
const ED_TOOL_OF = {'#edPen': 'pen', '#edPen2': 'pen', '#edPixel': 'pixelate'};
function edPillPaint(){
  const p = $('#edBlurPill');
  if(!p) return;
  p.classList.toggle('hidden', ed.tool !== 'pixelate');
}
function edArmTool(name){
  ed.tool = name || null;
  try { if(ed.tool && ed.hues) ed.color = edHueToColor(ed.tool, ed.hues[ed.tool] || 0); } catch(e){}
  try { document.querySelectorAll('#editor .edrb').forEach(b => b.classList.remove('on')); } catch(e){}
  const b = $('#edPen2');
  if(b && (name === 'pen' || name === 'marker')) b.classList.add('on');
  try { const edb = $('#editor'); if(edb) edb.classList.toggle('draw', !!name); } catch(e){}
  try { edPillPaint(); } catch(e){}
  try { edStatePaint(); } catch(e){}
  try { edHuePaint(); } catch(e){}
  try { edStylePaint(); } catch(e){}
}
function edSetTool(sel){
  /* a known tool id sets the armed tool; no id clears it; an id this map does not know leaves the
     armed tool exactly as the button's own handler set it, instead of silently clearing it */
  if(!sel) ed.tool = null;
  else if(ED_TOOL_OF[sel]) ed.tool = ED_TOOL_OF[sel];
  /* arming a tool brings that tool's own colour back: the bar is per mode (DrawModeColorBar.kt:30) */
  try { if(ed.tool && ed.hues) ed.color = edHueToColor(ed.tool, ed.hues[ed.tool] || 0); } catch(e){}
  try { document.querySelectorAll('#editor .edrb').forEach(b => b.classList.remove('on')); } catch(e){}
  if(sel){ const b = $(sel); if(b) b.classList.add('on'); }
  /* arming a drawing tool puts the editor in its draw state, whichever control armed it: their
     drawing toolbar is the state, not a side effect of one particular button */
  try {
    const edb = $('#editor');
    if(edb){
      const drawTool = !!ed.tool && ed.tool !== 'crop';
      edb.classList.toggle('draw', drawTool);
    }
  } catch(e){}
  try { edPillPaint(); } catch(e){}
  try { edStatePaint(); } catch(e){}
  try { edHuePaint(); } catch(e){}
  try { edStylePaint(); } catch(e){}
}
/* their toolbar has three states and each shows only its own buttons
   (ImageEditorToolbar.kt:60-71: crop -> crop toolbar, drawing -> draw toolbar, otherwise the
   none-state toolbar). ours had every button in one row at all times, which is why his screenshot
   did not look like theirs. */
function edStatePaint(){
  const box = $('#editor');
  if(!box) return;
  const state = box.classList.contains('cropmode') ? 'crop' : (ed.tool ? 'draw' : 'none');
  box.classList.remove('statenone', 'statedraw', 'statecrop');
  box.classList.add('state' + state);
  /* X and check belong to an edit session, not to the idle screen */
  const x = $('#edDrawX'), ck = $('#edCheck');
  if(x) x.classList.toggle('hidden', state === 'none');
  if(ck) ck.classList.toggle('hidden', state === 'none');
}
$('#edPen').addEventListener('click', () => {
  ed.tool = 'pen';
  const edb = $('#editor'); if(edb) edb.classList.add('draw');
  edSetTool('#edPen');
});
/* draw state: the marker and the pixelate brush are real strokes, the check leaves the mode */
$('#edUndo') && $('#edUndo').addEventListener('click', () => { edUndo(); });
$('#edRedo') && $('#edRedo').addEventListener('click', () => { edRedo(); });
/* clear all: every edit goes in one tap (ImageEditorClearAllButton.kt:26, ImageController.kt:423) */
$('#edClear') && $('#edClear').addEventListener('click', () => {
  edPushHistory();
  ed.strokes = []; ed.items = []; ed.rot = 0; ed.crop = 0;
  try { edBuildBase(); edRender(); } catch(e){}
  try { edHistPaint(); } catch(e){}
});
/* brush width: the same control their drawing toolbar carries (BrushWidthBar.kt:45), which feeds
   the stroke's width (ImageController.kt:498 setBrushWidthFraction) */
/* their width control is a fraction of the armed tool's own range, not one width for every tool
   (BrushWidths.kt:25-31): marker 0.01-0.05, highlighter 0.03-0.08, blur 0.052-0.092. the highlighter
   also carries its own alpha (BrushWidths.kt:17, HIGHLIGHTER_ALPHA 0x60). */
const ED_WIDTHS = {pen: [0.01, 0.05], marker: [0.03, 0.08], pixelate: [0.052, 0.092]};
function edWidthFraction(){ return Math.max(0, Math.min(1, (parseInt(($('#edWidth') || {}).value || '8', 10) - 2) / 38)); }
function edStrokeWidth(tool){
  const r = ED_WIDTHS[tool] || ED_WIDTHS.pen;
  return r[0] + (r[1] - r[0]) * edWidthFraction();
}
$('#edWidth') && $('#edWidth').addEventListener('input', () => {
  ed.brushWidth = edStrokeWidth(ed.tool || 'pen');
});
$('#edDrawX') && $('#edDrawX').addEventListener('click', () => { const eb = $('#editor'); if(eb) eb.classList.remove('draw'); ed.tool = null; edSetTool(null); });
$('#edCheck') && $('#edCheck').addEventListener('click', () => { const eb = $('#editor'); if(eb) eb.classList.remove('draw'); ed.tool = null; edSetTool(null); });
$('#edPen2') && $('#edPen2').addEventListener('click', () => { ed.tool = 'pen'; edSetTool('#edPen2'); });
$('#edPixel') && $('#edPixel').addEventListener('click', () => { ed.tool = 'pixelate'; edSetTool('#edPixel'); });
/* their colour bar's one toggle (DrawModeColorBar.kt:38-58, TextModeColorBar.kt:74): with a text
   element selected it cycles the text style, otherwise it switches the brush and the highlighter.
   the glyph follows the mode - TextSquare for text, the pen and highlighter icons for drawing. */
const ED_GLYPH = {
  text: 'M8.94 16.9l0.87-2.4h4.38l0.87 2.4c0.13 0.36 0.47 0.6 0.85 0.6 0.64 0 1.08-0.63 0.86-1.22l-3.25-8.96c-0.17-0.5-0.64-0.82-1.17-0.82h-0.7c-0.53 0-1 0.33-1.17 0.82l-3.25 8.96c-0.22 0.6 0.22 1.22 0.86 1.22 0.38 0 0.72-0.24 0.85-0.6ZM12 8.47l1.6 4.4h-3.2l1.6-4.4Z',
  pen: 'M1.13 12C1.13 6 5.99 1.12 12 1.12 18 1.13 22.88 6 22.88 12c0 6-4.87 10.88-10.88 10.88C6 22.88 1.12 18 1.12 12ZM12 2.87c-5.04 0-9.13 4.09-9.13 9.13 0 2.73 1.2 5.18 3.1 6.85l1.2-3.4c0.07-0.22 0.17-0.52 0.38-0.76 0.17-0.2 0.4-0.36 0.64-0.45 0.1-0.05 0.22-0.07 0.32-0.09l1.51-4.41c0.23-0.66 0.4-1.18 0.57-1.56 0.16-0.36 0.36-0.73 0.7-0.91 0.44-0.24 0.98-0.24 1.42 0 0.34 0.18 0.54 0.55 0.7 0.9 0.17 0.39 0.34 0.91 0.57 1.57l1.5 4.41c0.11 0.02 0.22 0.04 0.33 0.09 0.25 0.1 0.47 0.25 0.64 0.45 0.2 0.24 0.31 0.54 0.39 0.76l1.19 3.4c1.9-1.67 3.1-4.12 3.1-6.85 0-5.04-4.09-9.13-9.13-9.13Zm0 18.25c1.65 0 3.2-0.44 4.54-1.2l-1.41-4.05H8.87l-1.41 4.05c1.33 0.76 2.89 1.2 4.54 1.2Z',
  highlighter: 'M1.13 12C1.13 6 5.99 1.12 12 1.12 18 1.13 22.88 6 22.88 12c0 6-4.87 10.88-10.88 10.88C6 22.88 1.12 18 1.12 12ZM12 2.87c-5.04 0-9.13 4.09-9.13 9.13 0 2.82 1.29 5.34 3.3 7.02l1.24-3.57C7.5 15.23 7.6 14.93 7.8 14.7c0.17-0.2 0.4-0.36 0.64-0.45 0.14-0.06 0.28-0.08 0.4-0.1L8.08 9.5c-0.08-0.46 0.21-0.9 0.67-1l6.13-1.36C15.47 7 16 7.5 15.92 8.1l-0.8 6.04c0.14 0.01 0.3 0.04 0.44 0.1 0.25 0.1 0.47 0.25 0.64 0.45 0.2 0.24 0.31 0.54 0.39 0.76l1.24 3.57c2.01-1.68 3.3-4.2 3.3-7.02 0-5.04-4.09-9.13-9.13-9.13Zm0 18.25c1.57 0 3.04-0.4 4.33-1.09l-1.45-4.15H9.12l-1.45 4.15c1.29 0.7 2.76 1.1 4.33 1.1Z'
};
function edStylePaint(){
  const b = $('#edAa'); if(!b) return;
  const i = ed.sel;
  const textMode = i !== null && i !== undefined && ed.items[i] && ed.items[i].type === 'text';
  const svg = b.querySelector('svg path');
  if(svg) svg.setAttribute('d', textMode ? ED_GLYPH.text : (ed.tool === 'marker' ? ED_GLYPH.highlighter : ED_GLYPH.pen));
  b.setAttribute('aria-label', textMode ? L('تبديل شكل النص','Switch the text style') : L('التبديل بين القلم والماركر','Switch between the pen and the marker'));
  b.classList.toggle('on', textMode || ed.tool === 'marker');
}
$('#edAa') && $('#edAa').addEventListener('click', () => {
  const i = ed.sel;
  if(i !== null && i !== undefined && ed.items[i] && ed.items[i].type === 'text'){
    edPushHistory();
    ed.items[i].bg = !ed.items[i].bg;
    edRender(); edStylePaint();
    return;
  }
  /* their toggle swaps the armed paint mode: brush <-> highlighter (DrawModeColorBar.kt:38-58) */
  edArmTool(ed.tool === 'marker' ? 'pen' : 'marker');
});
$('#edText2') && $('#edText2').addEventListener('click', edOpenTextEntry);
/* one colour bar per mode, each with its own state: the draw bar reads drawColorBarState
   (DrawModeColorBar.kt:30) and the text bar reads textColorBarState (TextModeColorBar.kt:31), so a
   colour picked for the marker is still the marker's when the marker comes back, and picking a text
   colour never repaints the pen. */
function edHueMode(){
  const i = ed.sel;
  if(i !== null && i !== undefined && ed.items[i] && ed.items[i].type === 'text') return 'text';
  return ED_WIDTHS[ed.tool] ? ed.tool : 'pen';
}
function edHueToColor(m, v){
  return m === 'text' ? 'hsl(' + v + ',85%,60%)' : 'hsl(' + v + ',85%,55%)';
}
function edHuePaint(){
  const h = $('#edHue'); if(!h) return;
  const m = edHueMode();
  h.value = String(ed.hues[m] || 0);
  h.setAttribute('aria-label', m === 'text' ? L('لون النص','Text colour') : L('لون القلم','Pen colour'));
}
$('#edHue') && $('#edHue').addEventListener('input', e => {
  const v = e.target.value, m = edHueMode();
  ed.hues[m] = v;
  const col = edHueToColor(m, v);
  if(m === 'text'){
    const i = ed.sel;
    if(i !== null && i !== undefined && ed.items[i] && ed.items[i].type === 'text'){
      ed.items[i].color = col;
      ed.textColor = col;
      edRender();
    }
    return;
  }
  /* the slider sets the colour of the armed tool, it does not arm one: Signal's colour bar is part
     of the draw state (ImageEditorHudV2.kt:124-138 onColorChanged) */
  ed.color = col;
});
/* text is an element, not a stamp: it is added, it stays selected so it can be moved or scaled, and
   tapping it twice opens its words again - their enterTextMode / beginTextEditing /
   finishTextEditing order (ImageController.kt:522,530,535), where empty text is dropped and text
   that was typed stays selected */
function edAddText(t){
  const txt = String(t || '').trim();
  if(!txt) return;
  edPushHistory();
  ed.items.push({type: 'text', text: txt.slice(0, 80), x: 0.5, y: 0.5, size: 0.09, color: ed.textColor || '#ffffff', bg: !!ed.textBg});
  ed.sel = ed.items.length - 1;
  edRender();
}
function edEditText(i){
  const it = ed.items[i];
  if(!it) return;
  openForm(L('تعديل النص','Edit the text'), [{key: 't', label: L('النص','Text'), value: it.text}], async v => {
    const t = String(v.t || '').trim();
    edPushHistory();
    if(!t){ ed.items.splice(i, 1); ed.sel = null; }   /* empty drops the element, as theirs does */
    else { it.text = t.slice(0, 80); }
    edRender();
  });
}
window.__phEdAddText = edAddText;
/* their text tool lives in the draw toolbar, not the idle one: the none-state toolbar is
   CropRotate, BrushPen and the shared buttons, and Text is a toggle inside the draw toolbar
   (ImageEditorToolbar.kt:85-100 and :117-155). one entry point, so there is no hidden duplicate. */
function edOpenTextEntry(){
  openForm(L('نص على الصورة','Text on the picture'), [{key: 't', label: L('النص','Text')}], async v => {
    edAddText(v.t);
  });
}
/* their text bar carries its own colour (TextModeColorBar.kt:31) and a style toggle (:74) */
/* their emoji button opens the message entry with the emoji keyboard already up
   (AddAMessageRow.kt:117-125, AddMessageClick(startWithEmojiKeyboard = true)). our field sits on this
   same row, so the tap puts the caret in it and raises the keyboard, which is where the emoji are. */
$('#edEmojiOpen') && $('#edEmojiOpen').addEventListener('click', () => {
  const c = $('#edCaption'); if(!c) return;
  c.focus();
  const n = c.value.length;
  try { c.setSelectionRange(n, n); } catch(e){}
});
/* one icon for rotate and crop, like the reference: it opens a small row */
/* ---------- crop screen ---------- */
const edCrop = {on: false, rect: {x: .06, y: .06, w: .88, h: .88}, lock: 0, undo: [], redo: [], drag: null};
let edFine = 0;
if(!ed.hues) ed.hues = {pen: 0, marker: 0, pixelate: 0, text: 0};   /* the rotation dial's angle, on top of ed.rot's 90s */
function edCropSnap(){
  try {
    const c = document.createElement('canvas');
    c.width = ed.base.width; c.height = ed.base.height;
    c.getContext('2d').drawImage(ed.base, 0, 0);
    return {base: c, strokes: ed.strokes.map(s => ({...s, points: s.points.slice()})), items: ed.items.slice()};
  } catch(e){ return null; }
}
function edCropPush(){
  const s = edCropSnap(); if(!s) return;
  edCrop.undo.push(s); if(edCrop.undo.length > 12) edCrop.undo.shift();
  edCrop.redo = [];
}
function edCropRestore(s){
  if(!s) return;
  ed.base = s.base; ed.strokes = s.strokes.map(x => ({...x, points: x.points.slice()})); ed.items = s.items.slice();
  edRender(); edCropPaint();
}
function edCropPaint(){
  const fr = $('#cropFrame'), cv = $('#edCanvas');
  if(!fr || !cv) return;
  const r = cv.getBoundingClientRect();
  fr.style.left = (r.left + edCrop.rect.x * r.width) + 'px';
  fr.style.top = (r.top + edCrop.rect.y * r.height) + 'px';
  fr.style.width = (edCrop.rect.w * r.width) + 'px';
  fr.style.height = (edCrop.rect.h * r.height) + 'px';
}
/* the frame is placed from the picture's own box (the canvas), so it is placed again whenever that
   box changes: the crop screen's own layout, the picture finishing its load, the phone turning, the
   keyboard closing. it used to be placed once when the crop screen opened, which left the frame at
   whatever size the box had at that moment - a frame smaller than the picture. */
function edCropRelayout(){
  if(!edCrop.on) return;
  edCropPlace();
  edCropPaint();
  try { edDialPaint(); } catch(e){}
}
let edCropRO = null;
function edCropWatch(){
  if(edCropRO || !window.ResizeObserver) return;
  edCropRO = new ResizeObserver(() => { edCropRelayout(); });
  ['#edCanvas', '#edWrap'].forEach(s => { const e = $(s); if(e) edCropRO.observe(e); });
}
window.addEventListener('resize', () => { if(edCrop.on) edCropRelayout(); });
window.addEventListener('orientationchange', () => { setTimeout(() => { if(edCrop.on) edCropRelayout(); }, 250); });
/* the crop overlay covers the MEDIA area, not the screen. Signal measures the chrome around the
   media and fits the picture into what is left, then hands that rect to the editor as its content
   viewport (MediaEditChromeInsets.kt:120-140 measures each bar, :96-100 mirrors and adds the gutter;
   MediaSendMetrics.kt:26 MediaProjectionGutter = 16.dp; ImageEditorState.kt:245-258 subtracts the
   insets from the visible viewport with a 100px floor, MIN_CONTENT_VIEW_PORT at :32). ours was
   position:fixed inset:0, so the frame and the buttons sat on top of the picture. */
function edCropPlace(){
  const ui = $('#cropUi'), wrap = $('#edWrap');
  if(!ui || !wrap) return;
  const r = wrap.getBoundingClientRect();
  ui.style.position = 'fixed';
  ui.style.left = r.left + 'px';
  ui.style.top = r.top + 'px';
  ui.style.width = r.width + 'px';
  ui.style.height = r.height + 'px';
  ui.style.right = 'auto';
  ui.style.bottom = 'auto';
  /* the ruler sits in its own band under the media, and the button row in its own band at the
     bottom of the screen - the layout of their crop screen: media, ruler, buttons, nothing over the
     picture. */
  const dialEl = $('#rotDial');
  if(dialEl){
    dialEl.style.top = (r.bottom + 16) + 'px';
    dialEl.style.bottom = 'auto';
    try { edDialPaint(); } catch(e){}
  }
  const row = ui.querySelector('.croprow');
  if(row){
    row.style.position = 'fixed';
    row.style.left = '0';
    row.style.right = '0';
    row.style.bottom = 'calc(14px + env(safe-area-inset-bottom, 0px))';
    row.style.top = 'auto';
    row.style.justifyContent = 'space-between';
    row.style.padding = '0 18px';
  }
  const top = ui.querySelector('.croptop');
  if(top){ top.style.display = 'none'; }   /* their crop screen has no undo/redo band above the media */
}
/* their rotation dial (feature/media-send/.../edit/image/RotationDial.kt): a 56dp pill, ticks every
   12dp, a 12dp minor and a 24dp major mark every fifth, the degree readout at the start, the drag
   mapping -dragAmount / spaceBetweenIndicators, a dial reading that rounds to 0 snapping the whole
   rotation to the nearest 90, and the angle handing over to the 90s past ±45. */
const ED_DIAL_SPACE = 12;
const ED_DIAL_MAX = 44.99999;
/* their dial (RotationDial.kt:190-205 getDialDegrees): the reading cycles through -45..45 */
function edDialValue(deg){
  const alpha = ((deg % 360) + 360) % 360;
  if(alpha % 90 === 0) return 0;
  const beta = Math.floor(alpha / 90);
  const off = alpha - beta * 90;
  return off > 45 ? off - 90 : off;
}
/* their snap (:207-224 calculateSnapDegrees): while the finger is down, the rotation snaps onto a
   multiple of 90 only when the reading rounds to zero; the rest of the time the accumulated degrees
   are the rotation itself. */
function edDialSnap(deg, inGesture){
  if(!inGesture) return deg;
  const d = edDialValue(deg);
  return Math.round(d) === 0 ? deg - d : deg;
}
/* the accumulator. it is never reset to the snapped value - that reset is what made a slow drag do
   nothing: every small step was thrown away and the reading stayed at 0. */
let edDialDeg = 0;
function edDialApply(deg, inGesture){
  edDialDeg = deg;
  const rot = edDialSnap(deg, inGesture);
  const q = Math.round(rot / 90);
  ed.rot = (((q * 90) % 360) + 360) % 360;
  edFine = rot - q * 90;
  edBuildBase(); edRender(); edDialPaint();
  try { edCropPaint(); } catch(e){}
}
function edDialPaint(){
  const t = $('#rotDeg'); if(t) t.textContent = String(Math.round(edDialValue(edDialDeg)));
  const cv = $('#rotTicks'); if(!cv) return;
  const w = cv.clientWidth || 200, h = 56, dpr = window.devicePixelRatio || 1;
  if(cv.width !== Math.round(w * dpr)){ cv.width = Math.round(w * dpr); cv.height = Math.round(h * dpr); }
  const g = cv.getContext('2d');
  g.setTransform(dpr, 0, 0, dpr, 0, 0);
  g.clearRect(0, 0, w, h);
  const dial = edDialValue(edDialDeg);
  const approx = Math.round(dial);
  const off = ED_DIAL_SPACE * (dial - approx);
  const cx = w / 2, cy = h / 2;
  for(let i = -Math.ceil(w / ED_DIAL_SPACE); i <= Math.ceil(w / ED_DIAL_SPACE); i++){
    const deg = approx + i;
    const x = Math.round(cx + i * ED_DIAL_SPACE - off);
    if(x < 0 || x > w) continue;
    const major = (((deg % 5) + 5) % 5) === 0;
    const hh = major ? 24 : 12;
    g.globalAlpha = major ? 0.9 : 0.4;
    g.fillRect(x, Math.round(cy - hh / 2), 1, hh);
  }
  g.globalAlpha = 1;
}
/* the drag itself (:91-118): the increment is -dragAmount / spaceBetweenIndicators, the accumulator
   passes through 45 into the next turn (the two offEndOf cases), and the gesture starts from the
   rotation the picture already has. */
function edDialStart(){
  edDialDeg = ed.rot + edFine;
  edDialApply(edDialDeg, true);
}
function edDialMove(dx){
  const inc = -dx / ED_DIAL_SPACE;
  const prev = edDialValue(edDialDeg);
  const next = edDialValue(edDialDeg + inc);
  const offEndOfMax = prev >= ED_DIAL_MAX / 2 && next <= -ED_DIAL_MAX / 2;
  const offEndOfMin = next >= ED_DIAL_MAX / 2 && prev <= -ED_DIAL_MAX / 2;
  const nd = offEndOfMax ? edDialDeg + (ED_DIAL_MAX - prev)
           : offEndOfMin ? edDialDeg - (ED_DIAL_MAX - Math.abs(prev))
           : edDialDeg + inc;
  edDialApply(nd, true);
}
function edDialEnd(){ edDialApply(edDialDeg, false); }
(function(){
  const d = $('#rotDial'); if(!d) return;
  let live = false, lastX = 0;
  const down = x => { if(!edCrop.on) return; live = true; lastX = x; edDialStart(); };
  const moveTo = x => { if(!live) return; const dx = x - lastX; lastX = x; if(dx) edDialMove(dx); };
  const up = () => { if(!live) return; live = false; edDialEnd(); };
  d.addEventListener('pointerdown', ev => { ev.preventDefault(); down(ev.clientX); try { d.setPointerCapture(ev.pointerId); } catch(e){} });
  d.addEventListener('pointermove', ev => { if(!live) return; ev.preventDefault(); moveTo(ev.clientX); });
  d.addEventListener('pointerup', up);
  d.addEventListener('pointercancel', up);
  d.addEventListener('touchstart', ev => { if(!ev.touches.length) return; ev.preventDefault(); down(ev.touches[0].clientX); }, {passive: false});
  d.addEventListener('touchmove', ev => { if(!ev.touches.length) return; ev.preventDefault(); moveTo(ev.touches[0].clientX); }, {passive: false});
  d.addEventListener('touchend', up);
  d.addEventListener('touchcancel', up);
})();
window.__phDialDbg = () => ({fine: edFine, rot: ed.rot, abs: edDialDeg, reading: edDialValue(edDialDeg), text: ($('#rotDeg') || {}).textContent});
window.addEventListener('resize', () => { if(edCrop.on) edCropPlace(); });
function edCropOpen(){
  edCrop.on = true;
  edCrop.undo = []; edCrop.redo = [];
  edCrop.rect = {x: 0, y: 0, w: 1, h: 1};
  const ui = $('#cropUi'); if(ui) ui.classList.remove('hidden');
  try { edCropLockPaint(); } catch(e){}
  try { edCropWatch(); } catch(e){}
  edCropPlace();
  const edb0 = $('#editor'); if(edb0) edb0.classList.add('cropmode');
  /* the crop class changes the media box's own height, so the frame is placed again once that layout
     has landed, and once more after it settles */
  requestAnimationFrame(() => { edCropRelayout(); });
  setTimeout(() => { edCropRelayout(); }, 120);
  setTimeout(() => { edCropRelayout(); }, 400);
  ['#edPenBar','#edFilterBar'].forEach(sel => { const x = $(sel); if(x) x.classList.add('hidden'); });
  const eb = $('#editor'); if(eb) eb.classList.remove('draw');
  edCropPaint();
}
function edCropClose(){ edCrop.on = false; const ui = $('#cropUi'); if(ui) ui.classList.add('hidden'); const edb = $('#editor'); if(edb) edb.classList.remove('cropmode'); }
$('#edCrop').addEventListener('click', edCropOpen);
$('#cropX') && $('#cropX').addEventListener('click', edCropClose);
$('#cropCheck') && $('#cropCheck').addEventListener('click', () => {
  try {
    const c = document.createElement('canvas');
    c.width = Math.max(1, Math.round(ed.base.width * edCrop.rect.w));
    c.height = Math.max(1, Math.round(ed.base.height * edCrop.rect.h));
    c.getContext('2d').drawImage(ed.base,
      ed.base.width * edCrop.rect.x, ed.base.height * edCrop.rect.y,
      ed.base.width * edCrop.rect.w, ed.base.height * edCrop.rect.h,
      0, 0, c.width, c.height);
    edCropPush(); ed.base = c; edRender();
    edFine = 0; try { edDialPaint(); } catch(e){}
  } catch(e){}
  edCropClose();
});
/* their rotate button turns the picture 90 degrees anticlockwise (ImageController.kt:762-764 ->
   EditorModel.rotate90anticlockwise :1045-1047) and the crop overlay turns with it, because it is a
   child of the same flipRotate node (EditorElementHierarchy.java:126-136, flipRotate :447-455), so
   the crop rect is carried through the same quarter turn. */
$('#cropRot') && $('#cropRot').addEventListener('click', () => {
  try {
    edCropPush();
    const b = ed.base, c = document.createElement('canvas');
    c.width = b.height; c.height = b.width;
    const g = c.getContext('2d');
    g.translate(0, c.height); g.rotate(-Math.PI / 2);
    g.drawImage(b, 0, 0);
    ed.base = c;
    const r = edCrop.rect;
    edCrop.rect = {x: r.y, y: 1 - r.x - r.w, w: r.h, h: r.w};
    edRender(); edCropPaint();
  } catch(e){}
});
/* flip mirrors the picture and the crop rect with it (ImageController.kt:758-760 ->
   EditorModel.flipHorizontal :1049-1051, the same flipRotate node). the frame's rectangle keeps its
   shape: a flip changes what is under the frame, not the frame. */
$('#cropFlip') && $('#cropFlip').addEventListener('click', () => {
  try {
    edCropPush();
    const b = ed.base, c = document.createElement('canvas');
    c.width = b.width; c.height = b.height;
    const g = c.getContext('2d');
    g.translate(c.width, 0); g.scale(-1, 1); g.drawImage(b, 0, 0);
    ed.base = c;
    const r = edCrop.rect;
    edCrop.rect = {x: 1 - r.x - r.w, y: r.y, w: r.w, h: r.h};
    edRender(); edCropPaint();
  } catch(e){}
});
/* their lock is a toggle whose glyph is CropLock or CropUnlock (ImageEditorToolbar.kt:186-200), and the
   picture starts unlocked, so the glyph is painted from the state every time the crop screen opens
   rather than being whatever the markup happened to carry. */
const ED_CROP_LOCK_GLYPH = {
  locked: '<path d="M6.88 2.5c0-0.48-0.4-0.88-0.88-0.88S5.12 2.02 5.12 2.5v2.63H2.5C2.02 5.13 1.62 5.52 1.62 6s0.4 0.88 0.88 0.88h12.75c1.04 0 1.88 0.83 1.88 1.87 0 0.48 0.39 0.88 0.87 0.88s0.88-0.4 0.88-0.88c0-2-1.63-3.62-3.63-3.62H6.87V2.5Z"/><path d="M6 8.38c0.48 0 0.88 0.39 0.88 0.87v3.95c0 0.85 0 1.44 0.03 1.9 0.04 0.45 0.1 0.69 0.2 0.86 0.2 0.4 0.53 0.73 0.93 0.93 0.17 0.1 0.41 0.16 0.86 0.2 0.46 0.03 1.05 0.04 1.9 0.04h0.7c0.48 0 0.88 0.39 0.88 0.87s-0.4 0.88-0.88 0.88h-0.74c-0.8 0-1.47 0-2-0.05C8.2 18.8 7.7 18.7 7.24 18.45c-0.73-0.37-1.32-0.96-1.7-1.7-0.23-0.46-0.33-0.95-0.37-1.5-0.05-0.54-0.05-1.2-0.04-2.01V9.25c0-0.48 0.39-0.88 0.87-0.88Z"/><path d="M15.13 14c0-1.59 1.28-2.88 2.87-2.88s2.88 1.3 2.88 2.88v2.2l0.03 0.02c0.37 0.19 0.68 0.5 0.87 0.87 0.13 0.24 0.17 0.5 0.2 0.78 0.02 0.27 0.02 0.6 0.02 1v0.75c0 0.4 0 0.74-0.02 1-0.03 0.29-0.07 0.55-0.2 0.79-0.19 0.37-0.5 0.68-0.87 0.87-0.24 0.13-0.5 0.17-0.78 0.2-0.27 0.02-0.6 0.02-1 0.02h-2.25c-0.4 0-0.74 0-1-0.02-0.29-0.03-0.55-0.07-0.79-0.2-0.37-0.19-0.68-0.5-0.87-0.87-0.13-0.24-0.17-0.5-0.2-0.78-0.02-0.27-0.02-0.6-0.02-1v-0.75c0-0.4 0-0.74 0.02-1 0.03-0.29 0.07-0.55 0.2-0.79 0.19-0.37 0.5-0.68 0.87-0.87l0.04-0.02V14Zm1.74 2h2.25v-2c0-0.62-0.5-1.13-1.12-1.13-0.62 0-1.13 0.5-1.13 1.13v2Z"/>',
  unlocked: '<path d="M6.88 2.5c0-0.48-0.4-0.88-0.88-0.88S5.12 2.02 5.12 2.5v2.63H2.5C2.02 5.13 1.62 5.51 1.62 6s0.4 0.88 0.88 0.88H15c1.17 0 2.13 0.95 2.13 2.12 0 0.48 0.39 0.88 0.87 0.88s0.88-0.4 0.88-0.88c0-2.14-1.74-3.88-3.88-3.88H6.87V2.5Z"/><path d="M6 8.38c0.48 0 0.88 0.39 0.88 0.87v4.25c0 0.71 0 1.2 0.02 1.58 0.03 0.38 0.07 0.58 0.14 0.73 0.21 0.52 0.63 0.94 1.15 1.15 0.15 0.07 0.35 0.11 0.73 0.14 0.38 0.02 0.87 0.02 1.58 0.02 0.48 0 0.88 0.4 0.88 0.88s-0.4 0.88-0.88 0.88h-0.03c-0.67 0-1.22 0-1.67-0.04-0.46-0.03-0.88-0.1-1.28-0.26-0.95-0.4-1.7-1.15-2.1-2.1-0.17-0.4-0.23-0.82-0.26-1.28-0.04-0.45-0.04-1-0.04-1.67V9.25c0-0.48 0.4-0.88 0.88-0.88Z"/><path d="M23.38 14c0-1.59-1.3-2.88-2.88-2.88-1.59 0-2.88 1.3-2.88 2.88v2h-1.74c-0.4 0-0.74 0-1 0.02-0.29 0.03-0.55 0.07-0.79 0.2-0.37 0.19-0.68 0.5-0.87 0.87-0.13 0.24-0.17 0.5-0.2 0.78-0.02 0.27-0.02 0.6-0.02 1v0.75c0 0.4 0 0.74 0.02 1 0.03 0.29 0.07 0.55 0.2 0.79 0.19 0.37 0.5 0.68 0.87 0.87 0.24 0.13 0.5 0.17 0.78 0.2 0.27 0.02 0.6 0.02 1 0.02h1.75c0.4 0 0.74 0 1-0.02 0.29-0.03 0.55-0.07 0.79-0.2 0.37-0.19 0.68-0.5 0.87-0.87 0.13-0.24 0.17-0.5 0.2-0.78 0.02-0.27 0.02-0.6 0.02-1v-0.75c0-0.4 0-0.74-0.02-1-0.03-0.29-0.07-0.55-0.2-0.79-0.19-0.37-0.5-0.68-0.87-0.87l-0.04-0.02V14c0-0.62 0.5-1.13 1.13-1.13 0.62 0 1.13 0.5 1.13 1.13v1c0 0.48 0.39 0.88 0.87 0.88s0.88-0.4 0.88-0.88v-1Z"/>'
};
function edCropLockPaint(){
  const b = $('#cropAspect'); if(!b) return;
  b.classList.toggle('on', !!edCrop.lock);
  b.setAttribute('aria-label', edCrop.lock ? L('نسبة الأبعاد مقفولة','Aspect ratio locked') : L('نسبة الأبعاد غير مقفولة','Aspect ratio unlocked'));
  const g = b.querySelector('svg');
  if(g){ g.innerHTML = edCrop.lock ? ED_CROP_LOCK_GLYPH.locked : ED_CROP_LOCK_GLYPH.unlocked; g.style.opacity = edCrop.lock ? .55 : 1; }
}
$('#cropAspect') && $('#cropAspect').addEventListener('click', () => {
  edCrop.lock = edCrop.lock ? 0 : (edCrop.rect.w / edCrop.rect.h);
  edCropLockPaint();
});
$('#cropClear') && $('#cropClear').addEventListener('click', () => {
  edCropPush();
  try { edCrop.undo = []; ed.strokes = []; ed.items = []; ed.rot = 0; edFine = 0; ed.crop = 0; ed.filter = 'none'; edBuildBase(); edRender(); edCropPaint(); edDialPaint(); } catch(e){}
});
$('#cropUndo') && $('#cropUndo').addEventListener('click', () => {
  const s = edCrop.undo.pop(); if(!s) return;
  edCrop.redo.push(edCropSnap()); edCropRestore(s);
});
$('#cropRedo') && $('#cropRedo').addEventListener('click', () => {
  const s = edCrop.redo.pop(); if(!s) return;
  edCrop.undo.push(edCropSnap()); edCropRestore(s);
});
/* their minimum crop (EditorModel.java:642-660 currentCropIsAcceptable): the output has to be at
   least 100 square pixels unless the picture itself is smaller, no side may be more than fifteen
   times the other (:55 MINIMUM_RATIO), and the crop has to stay inside the picture
   (:668 cropIsWithinMainImageBounds). the picture is the ceiling too: the crop cannot be dragged past
   its edge. while a thumb is down, a rect that fails the test is simply not applied, which is what
   their inBoundsMemory does - the last acceptable rect stays. */
const MIN_CROP_PIXELS = 100, MIN_CROP_RATIO = 15;
function edRatioAtLeast(w, h, rw, rh){
  const small = Math.min(w, h), large = Math.max(w, h), rs = Math.min(rw, rh), rl = Math.max(rw, rh);
  return small * rl >= rs * large;
}
function edCropAcceptable(rect){
  const b = ed.base; if(!b) return false;
  const ow = Math.max(1, Math.round(rect.w * b.width)), oh = Math.max(1, Math.round(rect.h * b.height));
  if(ow * oh < Math.min(b.width * b.height, MIN_CROP_PIXELS)) return false;
  let rw = MIN_CROP_RATIO, rh = 1;
  if(!edRatioAtLeast(b.width, b.height, rw, rh)){ rw = b.width; rh = b.height; }
  return edRatioAtLeast(ow, oh, rw, rh);
}
(function(){
  const fr = $('#cropFrame');
  if(!fr) return;
  const move = (ev) => {
    if(!edCrop.drag) return;
    ev.preventDefault();
    const cv = $('#edCanvas'); if(!cv) return;
    const r = cv.getBoundingClientRect();
    const px = (ev.clientX - r.left) / r.width, py = (ev.clientY - r.top) / r.height;
    const rc = edCrop.rect, h = edCrop.drag;
    const x0 = rc.x, y0 = rc.y, x1 = rc.x + rc.w, y1 = rc.y + rc.h;
    let nx0 = x0, ny0 = y0, nx1 = x1, ny1 = y1;
    if(h.includes('l')) nx0 = Math.min(px, x1);
    if(h.includes('r')) nx1 = Math.max(px, x0);
    if(h.includes('t')) ny0 = Math.min(py, y1);
    if(h.includes('b')) ny1 = Math.max(py, y0);
    /* the lock binds the corner thumbs only; an edge thumb still moves its one edge, as theirs does
       (ThumbDragEditSession.java:101-121, aspectLocked only when the thumb is not a centre one) */
    if(edCrop.lock && h.length === 2){
      /* their locked corner drag (ThumbDragEditSession.java:101-121): scale by the smaller of the two
         axis factors, about the corner opposite the thumb, so the ratio cannot drift - deriving one
         side from the other instead lets the picture edge clamp one axis and break the ratio. */
      const ox = h.includes('l') ? x1 : x0, oy = h.includes('t') ? y1 : y0;
      const cx0 = h.includes('l') ? x0 : x1, cy0 = h.includes('t') ? y0 : y1;
      const denx = cx0 - ox, deny = cy0 - oy;
      let s = 1;
      if(Math.abs(denx) > 1e-9) s = Math.min(s, (px - ox) / denx);
      if(Math.abs(deny) > 1e-9) s = Math.min(s, (py - oy) / deny);
      s = Math.max(s, 0);
      nx0 = Math.min(ox, ox + denx * s); nx1 = Math.max(ox, ox + denx * s);
      ny0 = Math.min(oy, oy + deny * s); ny1 = Math.max(oy, oy + deny * s);
    }
    nx0 = Math.max(0, nx0); ny0 = Math.max(0, ny0); nx1 = Math.min(1, nx1); ny1 = Math.min(1, ny1);
    const cand = {x: nx0, y: ny0, w: nx1 - nx0, h: ny1 - ny0};
    if(cand.w <= 0 || cand.h <= 0) return;
    /* a locked drag never lands on a different ratio: if the picture's edge clipped one axis, the
       last acceptable rect stays instead */
    if(edCrop.lock && h.length === 2 && Math.abs(cand.w / cand.h - edCrop.lock) > 1e-3) return;
    if(!edCropAcceptable(cand)) return;
    edCrop.rect = cand;
    edCropPaint();
  };
  fr.addEventListener('pointerdown', ev => {
    const t = ev.target.closest && ev.target.closest('.ch');
    if(!t) return;
    edCrop.drag = t.dataset.h; try { t.setPointerCapture(ev.pointerId); } catch(e){}
  });
  fr.addEventListener('pointermove', move);
  const stop = () => { edCrop.drag = null; };
  fr.addEventListener('pointerup', stop);
  fr.addEventListener('pointercancel', stop);
})();
window.__phCropDbg = () => ({on: edCrop.on, rect: edCrop.rect, undo: edCrop.undo.length, redo: edCrop.redo.length});
$('#edSend') && $('#edSend').addEventListener('click', () => {
  phMark('editorSend');   /* the moment he taps send, before anything else happens */
  edSendAll().catch(() => toast(L('تعذّر الإرسال','Could not send')));
});
$('#edSave').addEventListener('click', async () => {
  try {
    const blob = await edBlob();
    const up = await uploadBlob(blob, 'photo.jpg');
    const br = window.PhoneHealthBridge;
    if(br && typeof br.saveMedia === 'function'){
      /* the app downloads the picture itself, so it needs the full address, not a page-relative one */
      phIntentStart(); br.saveMedia(location.origin + mediaUrl(up.key), 'IMG_' + Date.now() + '.jpg', 'image/jpeg');
    } else { toast(L('الحفظ متاح جوه التطبيق','Saving works inside the app')); }
  } catch(e){ toast(L('تعذّر الحفظ','Could not save')); }
});
function edBlob(){
  return new Promise(resolve => {
    const cv = $('#edCanvas');
    const tier = phQTier();
    const max = tier.photo;
    let w = cv.width, h = cv.height;
    if(Math.max(w, h) > max){ const k = max / Math.max(w, h); w = Math.round(w * k); h = Math.round(h * k); }
    const out = document.createElement('canvas');
    out.width = w; out.height = h;
    out.getContext('2d').drawImage(cv, 0, 0, w, h);
    out.toBlob(b => resolve(b), 'image/jpeg', tier.jpeg);
  });
}
/* ---------- the bubble that is on its way ----------
   the moment the arrow is tapped the message is already in the conversation with its own progress,
   the way Signal draws a message while it uploads (TransferControls.kt: ProgressLabel / calculateProgress,
   the ring on the bubble itself). When the upload lands the placeholder goes and the real bubble from
   the server takes its place; when it fails the bubble says so and offers a retry instead of silence. */
let activePending = null;
function pendingBubble(src, caption){
  const list = $('#msgList');
  if(!list) return null;
  const el = document.createElement('div');
  el.className = 'msg mine pending';
  el.dataset.pending = '1';
  const card = document.createElement('div');
  card.className = 'pcard';
  const th = document.createElement('div');
  th.className = 'pthumb';
  if(src){ const im = document.createElement('img'); im.src = src; im.alt = ''; th.appendChild(im); }
  card.appendChild(th);
  const lbl = document.createElement('div');
  lbl.className = 'plbl';
  card.appendChild(lbl);
  const ring = document.createElement('div');
  ring.className = 'pring spin';
  card.appendChild(ring);
  el.appendChild(card);
  if(caption){ const c = document.createElement('span'); c.className = 'pcap'; c.textContent = caption; c.setAttribute('dir','auto'); el.appendChild(c); }
  const st = document.createElement('div');
  st.className = 'pstate';
  st.textContent = L('الآن','Now');
  el.appendChild(st);
  list.appendChild(el);
  try { list.scrollTop = list.scrollHeight; } catch(e){}
  const pb = {el: el, ring: ring, st: st, lbl: lbl, card: card};
  activePending = pb;
  return pb;
}
/* processing -> uploading with the bytes -> gone when it lands, or Retry when it does not */
function pendingSet(pb, state, sent, total){
  if(!pb) return;
  if(state === 'processing'){
    pb.lbl.textContent = L('جارٍ المعالجة…','Processing…');
    pb.lbl.classList.remove('hidden');
    pb.ring.className = 'pring spin';
    pb.ring.style.background = '';
    return;
  }
  if(state === 'upload'){
    const p = total ? Math.max(0, Math.min(100, (sent || 0) / total * 100)) : 0;
    pb.lbl.textContent = (total ? upBytes(sent) + ' / ' + upBytes(total) : L('بيتبعت…','Sending…'));
    pb.ring.className = 'pring';
    pb.ring.style.background = 'conic-gradient(#00A884 ' + p + '%, rgba(255,255,255,.30) 0)';
    return;
  }
  if(state === 'failed'){
    /* Signal's own footer for a send that did not go: ConversationItem_error_network_not_delivered
       ("Send failed" / «فشل الإرسال.») beside the retry control */
    pb.lbl.textContent = L('فشل الإرسال.', 'Send failed');
    pb.lbl.classList.remove('hidden');
    pb.lbl.classList.add('pfail');
    pb.ring.className = 'pring hidden';
    if(!pb.retry){
      const b = document.createElement('button');
      b.type = 'button'; b.className = 'pretry';
      b.innerHTML = '<span class="pup">\u2191</span>' + L('إعادة المحاولة','Retry');
      pb.retry = b;
      pb.card.appendChild(b);
    }
  }
}
function pendingProgress(pb, pct){
  if(!pb) return;
  const p = Math.max(0, Math.min(100, pct || 0));
  pb.ring.className = 'pring';
  pb.ring.style.background = 'conic-gradient(#00A884 ' + p + '%, rgba(255,255,255,.30) 0)';
}
function pendingDone(pb){
  if(pb && pb.el && pb.el.parentNode) pb.el.parentNode.removeChild(pb.el);
  if(activePending === pb) activePending = null;
}
function pendingFail(pb, retry){
  if(!pb) return;
  pendingSet(pb, 'failed');
  if(pb.retry){ pb.retry.onclick = () => { pendingDone(pb); try { retry(); } catch(e){} }; }
}

/* the test hook: put a bubble in each transfer state without a real upload, so the four states
   can be looked at (and photographed) on their own */
window.__phPend = function(state){
  try {
    if(activePending){ pendingDone(activePending); }
    const src = (typeof window.__phDemoMedia === 'function') ? (window.__phDemoMedia('photo') || null) : null;
    const pb = pendingBubble(src, '');
    if(!pb) return 'no bubble';
    if(state === 'processing'){ pendingSet(pb, 'processing'); }
    else if(state === 'upload'){ pendingSet(pb, 'upload', 1258291, 3740982); }
    else if(state === 'failed'){ pendingFail(pb, () => {}); }
    return 'ok';
  } catch(e){ return String(e && e.message); }
};

/* the same send again, for the retry on a bubble that failed */
async function edSendBlob(blob, cap){
  if(!blob) return;
  let pb = null;
  try { pb = pendingBubble(URL.createObjectURL(blob), cap); pendingSet(pb, 'processing'); } catch(e){ pb = null; }
  try {
    const up = await uploadBlob(blob, 'photo.jpg');
    pendingSet(pb, 'upload', blob.size, blob.size);
    ed.sentKey = up.key;
    await send('image', {mediaKey: up.key, mediaType: up.type || 'image/jpeg', mediaSize: up.size, body: cap || null});
    pendingDone(pb);
  } catch(e){
    pendingFail(pb, () => { try { edSendBlob(blob, cap); } catch(e2){} });
  }
}

/* ---------- the phone's own video player answers here ---------- */
let vpSendCaption = null;      /* the caption he typed in that player */
function trySendVideo(){
  if(vpSendCaption === null) return;
  if(!vpPending || !vpPending.key){ upPill(true, '', 0, 0, 0); return; }
  const cap = vpSendCaption;
  vpSendCaption = null;
  upPill(false);
  send('video', Object.assign({mediaKey: vpPending.key, mediaType: vpPending.type || 'video/mp4', mediaSize: vpPending.size || 0, body: cap || null}, vpEditPayload()));
}
window.__phVideoDone = function(caption){ vpSendCaption = String(caption || ''); trySendVideo(); };
window.__phVideoCancel = function(){ vpSendCaption = null; upPill(false); };
window.__phVideoFail = function(){ if(vpLocalPath) vpShell(null); };

/* ---------- several pictures at once ----------
   the phone's picker hands back a list; they are shown together, any of them can be dropped, one
   caption covers them all, and they go up one after another so a weak link is never asked for six
   uploads at the same time. */
let multiPaths = [];
const multiWaiters = {};
function multiOpen(paths){
  paths = paths || [];
  /* one video on its own goes through the trim editor like any other clip; a batch of several
     stays as it is (Signal gives every item its own editor, ours sends a batch as picked) */
  if(paths.length === 1 && /\.(mp4|mov|m4v|3gp|mkv|webm)$/i.test(String(paths[0]))){
    try { window.__phCamVideo(paths[0]); return; } catch(e){}
  }
  multiPaths = paths.slice();
  const box = $('#multiPrev'); if(!box) return;
  const grid = $('#multiGrid'); if(grid) grid.innerHTML = '';
  multiPaths.forEach((p, i) => {
    const cell = document.createElement('div'); cell.className = 'mp-cell';
    const img = document.createElement('img'); img.alt = '';
    try { const b = window.PhoneHealthBridge; if(b && typeof b.localThumb === 'function') img.src = b.localThumb(p, 360); } catch(e){}
    const x = document.createElement('button'); x.type = 'button'; x.textContent = '\u2715';
    x.addEventListener('click', () => { const rest = multiPaths.slice(); rest.splice(i, 1); multiOpen(rest); });
    cell.appendChild(img); cell.appendChild(x); grid.appendChild(cell);
  });
  const c = $('#mpCount'); if(c) c.textContent = String(multiPaths.length);
  const cap = $('#multiCap'); if(cap) cap.value = '';
  box.classList.remove('hidden');
}
function multiClose(){
  const box = $('#multiPrev'); if(box) box.classList.add('hidden');
  multiPaths = [];
}
async function multiSend(){
  const cap = (($('#multiCap') && $('#multiCap').value) || '').trim();
  const list = multiPaths.slice();
  const br = window.PhoneHealthBridge;
  multiClose();
  if(!list.length || !br || typeof br.uploadPathTagged !== 'function') return;
  let first = true;
  for(let i = 0; i < list.length; i++){
    const tag = 'm' + Date.now().toString(36) + i;
    try {
      const r = await new Promise((res, rej) => {
        multiWaiters[tag] = res;
        try { br.uploadPathTagged(list[i], 'image/jpeg', tag); } catch(e){ delete multiWaiters[tag]; rej(e); return; }
        setTimeout(() => { if(multiWaiters[tag]){ delete multiWaiters[tag]; rej(new Error('timeout')); } }, 180000);
      });
      if(r && r.key){
        await send('image', {mediaKey: r.key, mediaType: r.type || 'image/jpeg', mediaSize: r.size || 0, body: (first && cap) ? cap : null});
        first = false;
      } else {
        toast(L('تعذّر رفع صورة','Could not upload a picture'));
      }
    } catch(e){
      toast(L('تعذّر رفع صورة','Could not upload a picture'));
    }
  }
  upPill(false);
}
window.__phUploadedTag = function(tag, raw){
  const f = multiWaiters[tag];
  if(!f) return;
  delete multiWaiters[tag];
  let r = {}; try { r = JSON.parse(raw); } catch(e){ r = {}; }
  f(r);
};
window.__phMulti = function(paths){ try { multiOpen(Array.isArray(paths) ? paths : []); } catch(e){} };

/* the app's own media screen hands back what he picked, with the caption typed there: each file
   goes up through the phone's chunked uploader, then each one is sent as its own message */
window.__phPickedNative = function(raw, caption){
  let list = [];
  try { list = typeof raw === 'string' ? JSON.parse(raw) : (raw || []); } catch(e){ list = []; }
  if(!Array.isArray(list) || !list.length) return;
  const cap = String(caption || '').trim();
  /* every picked item becomes a page, in the order he picked it, pictures and clips alike. nothing
     is moved to another list and nothing is skipped when a thumbnail cannot be made: an item with no
     picture yet is still his item, and its frame arrives on the page. this is where a selection of
     four came out as three - the clip was taken out of the queue, and any picture whose copy could
     not be staged was dropped without a word. */
  const items = [];
  list.forEach(it => {
    if(!it || !it.path) return;
    const isVid = String(it.mime || '').indexOf('video') === 0;
    if(isVid){
      items.push({url: '', spare: '', id: 0, path: it.path, mime: it.mime || 'video/mp4', kind: 'video', edit: null, dur: it.dur || 0});
      return;
    }
    const u = phUrlOfPath(it.path, it.mime || 'image/jpeg');
    items.push({url: u || '', spare: phAltUrlOfPath(it.path), id: 0, path: it.path,
                mime: it.mime || 'image/jpeg', kind: 'image', edit: null});
  });
  if(!items.length){ toast(L('تعذّر فتح الصور','Could not open the pictures')); return; }
  /* one clip on its own goes to their native screen when the bridge has it */
  if(!edAddPending && items.length === 1 && items[0].kind === 'video' && phNativeVideo(items[0].path)) return;
  /* the plus inside the pager adds to the selection instead of replacing it. this is their
     addMedia (MediaSendFlowViewModel.kt:423-470): the selection is the list, each item keeps its
     own editor state, an item already in the list keeps the instance we hold so its edits stay,
     and focus stays on the item he was on unless the caller asked to move it. */
  if(edAddPending || (edAddMode && ed.open)){
    edAddPending = false;
    edAddMode = false;
    const at = Math.max(0, Math.min(edIdx, edQueue.length - 1));
    /* the page he is on has its edits in the live editor, not yet on the item: put them there
       first, the way their editorStateMap already holds them per uri */
    if(ed.open && edQueue[at]){ try { edQueue[at].edit = edSnapEdit(); } catch(e){} }
    const have = {};
    edQueue.forEach(x => { have[String(x.path || x.url || x.id || '')] = 1; });
    let added = 0;
    items.forEach(x => {
      const k = String(x.path || x.url || x.id || '');
      if(have[k]) return;
      have[k] = 1;
      edQueue.push(x);
      added++;
    });
    /* the trip may have closed the editor under us: put it back on the same item, with its edit */
    if(!ed.open && edQueue[at]){
      const cur = edQueue[at];
      window.__phQueueOpening = 1;
      try { edOpen(cur.url, null, cur.kind === 'video' ? 'video' : 'image', cur.spare || ''); }
      finally { window.__phQueueOpening = 0; }
      try { edApplyEdit(cur.edit); edBuildBase(); edRender(); } catch(e){}
    }
    edIdx = at;
    try { edQueuePaint(); } catch(e){}
    try { toast(L('اتضاف ' + added, added + ' added')); } catch(e){}
    return;
  }
  edAddMode = false;
  edAddPending = false;
  phOpenQueue(items, cap);
};
$('#mpClose') && $('#mpClose').addEventListener('click', multiClose);
$('#mpSend') && $('#mpSend').addEventListener('click', multiSend);


/* ---------- a video is watched before it goes out ----------
   the file uploads in the background the moment it is recorded, but nothing is sent until he has
   seen it and pressed send: the same rule the photos already follow. */
let vpPending = null;
let vpLocalPath = '';
const VP_EMOJI = ['\u{1F600}','\u{1F602}','\u2764\uFE0F','\u{1F44D}','\u{1F525}','\u{1F60D}','\u{1F62E}','\u{1F622}','\u{1F64F}','\u2728'];
function vpBuildEmoji(){
  const bar = $('#vpEmojiBar'); if(!bar || bar.dataset.built) return;
  VP_EMOJI.forEach(e => {
    const b = document.createElement('button');
    b.type = 'button'; b.textContent = e;
    b.addEventListener('click', () => {
      const cap = $('#vpCap'); if(!cap) return;
      cap.value = (cap.value || '') + e;
      try { cap.focus(); } catch(x){}
    });
    bar.appendChild(b);
  });
  bar.dataset.built = '1';
}
let vpAwait = 0;
/* Signal's media edit screen composes no close button at the top: its chrome is the bottom stack
   plus a top band that only holds the summary pill (MediaEditScreen.kt:552-591), and the way out
   is the system back gesture. The phone's back has to land here, not leave the app, so one
   history entry is pushed while an editor is open. */
let phEdHist = false;
function phEdPush(){
  if(phEdHist) return;
  try { history.pushState({phEd:1}, ''); phEdHist = true; } catch(e){}
}
function phEdPop(){
  phEdHist = false;
  const c = $('#cropUi');
  if(c && !c.classList.contains('hidden')){ try { edCropClose(); } catch(e){} return true; }
  const ed = $('#editor');
  if(ed && !ed.classList.contains('hidden')){ try { edClose(); } catch(e){} return true; }
  const v = $('#vidPrev');
  if(v && !v.classList.contains('hidden')){ try { vpClose(); } catch(e){} return true; }
  const mp = $('#multiPrev');
  if(mp && !mp.classList.contains('hidden')){ try { mp.classList.add('hidden'); } catch(e){} return true; }
  return false;
}
window.addEventListener('popstate', () => { if(phEdPop()) return; });
/* the video screen is on at once, with the first frame as a still; the playable file is attached
   when the upload comes back, so nothing waits on the network to show the screen */
function vpShell(meta){
  const box = $('#vidPrev'); if(!box) return;
  vpPending = meta || null;
  vpBuildEmoji();
  const eb = $('#vpEmojiBar'); if(eb) eb.classList.add('hidden');
  const sv = $('#vpSave');
  if(sv) sv.style.display = (vpLocalPath && window.PhoneHealthBridge && typeof window.PhoneHealthBridge.savePathToGallery === 'function') ? '' : 'none';
  const v = $('#vpVideo');
  if(v){ try { v.pause(); } catch(e){} try { v.removeAttribute('src'); v.poster = ''; v.load(); } catch(e){} }
  const cap = $('#vpCap'); if(cap) cap.value = '';
  const err0 = $('#vpErr'); if(err0) err0.classList.add('hidden');
  vpTrimReset();
  const tw = $('#vpTrim'); if(tw) tw.classList.add('hidden');
  try { vpTrimWatch(); } catch(e){}
  box.classList.remove('hidden');
  phEdPush();
  vpAwait = performance.now();
}
function vpSetSrc(url){
  const v = $('#vpVideo'); if(!v || !url) return;
  const err = $('#vpErr'); if(err) err.classList.add('hidden');
  v.src = url;
  try { vpTrimWatch(); } catch(e){}
  if(v.readyState >= 1) { try { vpTrimReady(v); } catch(e){} }
  try { v.load(); } catch(e){}
  /* the editor opens on a still frame with the play control showing, the way Signal's preview does;
     autoplaying here also stole the seeks the filmstrip needs */
  try { v.pause(); } catch(e){}
  try { vpPlayPaint(); } catch(e){}
}
/* one tap on the preview plays or pauses it, and the glyph follows the state (ours: see styles.css) */
function vpPlayPaint(){
  const b = $('#vpPlay'), v = $('#vpVideo'); if(!b || !v) return;
  const playing = !v.paused && !v.ended;
  b.classList.toggle('off', playing);
  const pi = $('#vpPauseIco'), tr = b.querySelector('svg');
  if(pi) pi.style.display = playing ? '' : 'none';
  if(tr && tr.id !== 'vpPauseIco') tr.style.display = playing ? 'none' : '';
}
try {
  const vv = $('#vpVideo');
  if(vv){ ['play','pause','ended','loadeddata'].forEach(ev => vv.addEventListener(ev, () => { try { vpPlayPaint(); } catch(e){} })); }
  const pb = $('#vpPlay');
  if(pb) pb.addEventListener('click', () => {
    const v = $('#vpVideo'); if(!v) return;
    if(v.paused || v.ended){ try { const p = v.play(); if(p && p.catch) p.catch(() => {}); } catch(e){} }
    else { try { v.pause(); } catch(e){} }
    try { vpPlayPaint(); } catch(e){}
  });
} catch(e) {}
function vpFail(){
  const err = $('#vpErr'); if(err) err.classList.remove('hidden');
}
try {
  const vv = $('#vpVideo');
  if(vv) vv.addEventListener('error', vpFail);
  const rt = $('#vpRetry');
  if(rt) rt.addEventListener('click', () => {
    if(vpLocalPath){
      let local = '';
      try { const b = window.PhoneHealthBridge; if(b && typeof b.localVideoUrl === 'function') local = b.localVideoUrl(vpLocalPath); } catch(e){}
      if(local){ vpSetSrc(local); return; }
    }
    if(vpPending && vpPending.key){
      mediaSrc(vpPending.key).then(u => vpSetSrc(u)).catch(vpFail);
      return;
    }
    vpFail();
  });
} catch(e) {}
/* a video picked from the gallery: the phone's own copy arrives before the upload finishes */
window.__phVidLocal = function(path){
  if(!path) return;
  vpLocalPath = path;
  /* the editor screen stays: the trimmer has to be on the video before it goes out, and the
     playable copy arrives from the upload (the WebView cannot play the phone's own file path) */
  const v = $('#vpVideo');
  if(!v || v.getAttribute('src')) return;
  let local = '';
  try { const b = window.PhoneHealthBridge; if(b && typeof b.localVideoUrl === 'function') local = b.localVideoUrl(path); } catch(e){}
  if(local) vpSetSrc(local);
};
window.__phVidThumb = function(path, dataUrl){
  const v = $('#vpVideo');
  if(v && dataUrl) v.poster = dataUrl;
  if(vpAwait){ vpAwait = 0; }
};

/* ---------- trim + mute, ported from Signal's video editor ----------
   Signal draws this bar in Compose (feature/media-send/.../video/trim/VideoTrimBar.kt) with the
   numbers in VideoTrimBarGeometry.kt, and clamps the range in VideoTrimBarPresenter.kt
   (MINIMUM_RANGE_US = 500_000). The bar here is a canvas that draws the same shapes and reports
   the same three drag targets: the two handles and the playhead. */
const VPT = {
  BarHeight: 56, PillTop: 4, PillHeight: 48, PillRadius: 16,
  StripInset: 20, StripTop: 8, StripHeight: 40, StripRadius: 8,
  HandleWidth: 4, HandleHeight: 28, HandleTop: 14, HandleRadius: 2,
  HandleOffset: 10, PlayheadWidth: 6, PlayheadRadius: 3, TouchRadius: 24,
  MinRangeMs: 500, Dim: 0.72
};
let vpTrim = { dur: 0, start: 0, end: 0, muted: false, drag: null, thumbs: [] };
function vpTrimReset(){
  vpTrim = { dur: 0, start: 0, end: 0, muted: false, drag: null, thumbs: [] };
  const b = $('#vpMute'); if(b){ b.classList.remove('on'); b.classList.remove('muted'); }
  const t = $('#vpTrimTime'); if(t) t.classList.add('hidden');
}
function vpTrimEls(){ return { cv: $('#vpTrimCv'), wrap: $('#vpTrim') }; }
function vpTrimGeom(){
  const { cv } = vpTrimEls();
  const w = cv ? cv.getBoundingClientRect().width : 0;
  const inset = VPT.StripInset;
  return { w: w, left: inset, right: Math.max(w - inset, inset), sw: Math.max(w - inset * 2, 1) };
}
function vpTrimX(ms){
  const g = vpTrimGeom();
  const d = vpTrim.dur || 1;
  return g.left + g.sw * Math.max(0, Math.min(1, ms / d));
}
function vpTrimMs(x){
  const g = vpTrimGeom();
  return Math.round(Math.max(0, Math.min(1, (x - g.left) / g.sw)) * (vpTrim.dur || 0));
}
function vpTrimDraw(){
  const { cv } = vpTrimEls();
  if(!cv || !cv.getContext) return;
  const g = vpTrimGeom();
  if(!g.w) return;
  const dpr = Math.min(window.devicePixelRatio || 1, 3);
  const H = VPT.BarHeight;
  if(cv.width !== Math.round(g.w * dpr) || cv.height !== Math.round(H * dpr)){
    cv.width = Math.round(g.w * dpr); cv.height = Math.round(H * dpr);
  }
  const c = cv.getContext('2d');
  c.setTransform(dpr, 0, 0, dpr, 0, 0);
  c.clearRect(0, 0, g.w, H);
  const rr = (x, y, w2, h2, r) => {
    c.beginPath();
    if(c.roundRect) c.roundRect(x, y, w2, h2, r);
    else { c.moveTo(x + r, y); c.arcTo(x + w2, y, x + w2, y + h2, r); c.arcTo(x + w2, y + h2, x, y + h2, r); c.arcTo(x, y + h2, x, y, r); c.arcTo(x, y, x + w2, y, r); c.closePath(); }
  };
  /* the pill behind the strip */
  c.fillStyle = 'rgba(255,255,255,.12)';
  rr(0, VPT.PillTop, g.w, VPT.PillHeight, VPT.PillRadius); c.fill();
  /* the thumbnail strip */
  const strip = {x: g.left, y: VPT.StripTop, w: g.sw, h: VPT.StripHeight};
  c.save();
  rr(strip.x, strip.y, strip.w, strip.h, VPT.StripRadius); c.clip();
  c.fillStyle = '#2b2f33'; c.fillRect(strip.x, strip.y, strip.w, strip.h);
  const n = 8;
  const slot = strip.w / n;
  const vEl = $('#vpVideo');
  if(!vpTrim.still && vEl) vpTrimStill(vEl);   /* the first frame stands in until the strip's own arrive */
  const still = vpTrim.still;
  for(let i = 0; i < n; i++){
    const im = vpTrim.thumbs[i] || still;
    if(im) { try { c.drawImage(im, strip.x + i * slot, strip.y, slot + .5, strip.h); } catch(e){} }
  }
  c.restore();
  const x0 = vpTrimX(vpTrim.start), x1 = vpTrimX(vpTrim.end);
  const trimmed = vpTrim.start > 0 || (vpTrim.dur && vpTrim.end < vpTrim.dur - 1);
  if(trimmed){
    c.save();
    rr(strip.x, strip.y, strip.w, strip.h, VPT.StripRadius); c.clip();
    c.fillStyle = 'rgba(0,0,0,' + VPT.Dim + ')';
    c.fillRect(strip.x, strip.y, Math.max(0, x0 - strip.x), strip.h);
    c.fillRect(x1, strip.y, Math.max(0, strip.x + strip.w - x1), strip.h);
    c.restore();
    c.fillStyle = '#34B7F1';
    rr(x0 - VPT.StripInset, VPT.PillTop, (x1 - x0) + VPT.StripInset * 2, VPT.PillHeight, VPT.PillRadius); c.fill();
    c.save();
    rr(x0, strip.y, Math.max(1, x1 - x0), strip.h, VPT.StripRadius); c.clip();
    c.fillStyle = '#2b2f33'; c.fillRect(x0, strip.y, Math.max(1, x1 - x0), strip.h);
    for(let i = 0; i < n; i++){
      const im = vpTrim.thumbs[i] || still;
      if(im) { try { c.drawImage(im, strip.x + i * slot, strip.y, slot + .5, strip.h); } catch(e){} }
    }
    c.restore();
  }
  /* the two handles */
  const handle = (cx) => {
    c.fillStyle = trimmed ? '#ffffff' : '#8fa3ad';
    rr(cx - VPT.HandleWidth / 2, VPT.HandleTop, VPT.HandleWidth, VPT.HandleHeight, VPT.HandleRadius); c.fill();
  };
  handle(x0 - VPT.HandleOffset);
  handle(x1 + VPT.HandleOffset);
  /* the playhead, hidden while a handle is being dragged */
  const v = $('#vpVideo');
  if(v && vpTrim.dur && !(vpTrim.drag === 'start' || vpTrim.drag === 'end')){
    const ms = (v.currentTime || 0) * 1000;
    if(ms >= vpTrim.start && ms <= vpTrim.end){
      const px = Math.max(x0, Math.min(x1 - VPT.PlayheadWidth, vpTrimX(ms) - VPT.PlayheadWidth / 2));
      c.fillStyle = 'rgba(0,0,0,.25)';
      rr(px + .5, 1.5, VPT.PlayheadWidth, H - 3, VPT.PlayheadRadius); c.fill();
      c.fillStyle = '#ffffff';
      rr(px, 0, VPT.PlayheadWidth, H, VPT.PlayheadRadius); c.fill();
    }
  }
}
function vpTrimTime(which){
  const t = $('#vpTrimTime');
  if(!t) return;
  if(!which){ t.classList.add('hidden'); return; }
  const ms = which === 'start' ? vpTrim.start : vpTrim.end;
  t.textContent = vpClock(ms);
  const x = vpTrimX(ms) + (which === 'start' ? -VPT.HandleOffset : VPT.HandleOffset);
  const g = vpTrimGeom();
  const w = t.offsetWidth || 40;
  t.style.left = Math.round(Math.max(w / 2, Math.min(g.w - w / 2, x))) + 'px';
  t.classList.remove('hidden');
}
function vpClock(ms){
  let sec = Math.max(0, Math.round(ms / 1000));
  const m = Math.floor(sec / 60); sec = sec % 60;
  return m + ':' + (sec < 10 ? '0' + sec : sec);
}
function vpTrimHit(x){
  const x0 = vpTrimX(vpTrim.start) - VPT.HandleOffset;
  const x1 = vpTrimX(vpTrim.end) + VPT.HandleOffset;
  const d0 = Math.abs(x - x0), d1 = Math.abs(x - x1);
  if(d0 <= d1 && d0 <= VPT.TouchRadius) return 'start';
  if(d1 < d0 && d1 <= VPT.TouchRadius) return 'end';
  return 'playhead';
}
/* Signal's clampRange: the shorter side keeps a 500 ms floor, and the range never leaves the file */
function vpTrimMove(which, ms){
  const min = Math.min(VPT.MinRangeMs, vpTrim.dur);
  if(which === 'start'){
    vpTrim.start = Math.max(0, Math.min(ms, vpTrim.end - min));
  } else if(which === 'end'){
    vpTrim.end = Math.min(vpTrim.dur, Math.max(ms, vpTrim.start + min));
  } else {
    const v = $('#vpVideo');
    if(v) { try { v.currentTime = Math.max(vpTrim.start, Math.min(vpTrim.end, ms)) / 1000; } catch(e){} }
  }
}
function vpTrimBind(){
  const { cv } = vpTrimEls();
  if(!cv || cv.dataset.bound) return;
  cv.dataset.bound = '1';
  const at = e => { const r = cv.getBoundingClientRect(); return e.clientX - r.left; };
  const move = e => {
    if(!vpTrim.drag) return;
    vpTrimMove(vpTrim.drag, vpTrimMs(at(e)));
    vpTrimDraw();
    try { vpMetaPaint(); } catch(e){}
    if(vpTrim.drag !== 'playhead') vpTrimTime(vpTrim.drag);
  };
  cv.addEventListener('pointerdown', e => {
    if(!vpTrim.dur) return;
    e.preventDefault();
    try { cv.setPointerCapture(e.pointerId); } catch(err){}
    const x = at(e);
    vpTrim.drag = vpTrimHit(x);
    vpTrimMove(vpTrim.drag, vpTrimMs(x));
    vpTrimDraw(); vpTrimTime(vpTrim.drag === 'playhead' ? null : vpTrim.drag);
  });
  cv.addEventListener('pointermove', move);
  const end = () => { if(!vpTrim.drag) return; vpTrim.drag = null; vpTrimTime(null); vpTrimDraw(); try { vpMetaPaint(); } catch(e){} };
  cv.addEventListener('pointerup', end);
  cv.addEventListener('pointercancel', end);
}
/* the strip's thumbnails: a handful of frames read off the video, like Signal's strip */
function vpTrimStill(v){
  try {
    if(v && v.readyState < 2 && v.poster){
      if(vpTrim.still || vpTrim.stillLoading) return !!vpTrim.still;
      vpTrim.stillLoading = true;
      const im = new Image();
      im.onload = () => { vpTrim.still = im; vpTrim.stillLoading = false; try { vpTrimDraw(); } catch(e){} };
      im.onerror = () => { vpTrim.stillLoading = false; };
      im.src = v.poster;
      return false;
    }
    if(!v || v.readyState < 2 || !v.videoWidth) return false;
    const c = document.createElement('canvas');
    c.width = 48; c.height = 48;
    const x = c.getContext('2d');
    const vw = v.videoWidth, vh = v.videoHeight;
    const s2 = Math.max(48 / vw, 48 / vh);
    x.drawImage(v, (48 - vw * s2) / 2, (48 - vh * s2) / 2, vw * s2, vh * s2);
    vpTrim.still = c;
    return true;
  } catch(e){ return false; }
}
function vpTrimFrames(v){
  const n = 8;
  const dur = v.duration || 0;
  if(!dur || !isFinite(dur)) return;
  /* the strip is cut from a paused player: a seek during playback never lands */
  try { v.pause(); } catch(e){}
  const tmp = document.createElement('canvas');
  tmp.width = 48; tmp.height = 48;
  const tc = tmp.getContext('2d');
  let i = 0;
  const grab = () => {
    if(i >= n) { try { v.currentTime = vpTrim.start / 1000; } catch(e){} return; }
    const t = dur * (i + 0.5) / n;
    const done = () => {
      try {
        const vw = v.videoWidth || 1, vh = v.videoHeight || 1;
        const s = Math.max(48 / vw, 48 / vh);
        const dw = vw * s, dh = vh * s;
        tc.clearRect(0, 0, 48, 48);
        tc.drawImage(v, (48 - dw) / 2, (48 - dh) / 2, dw, dh);
        vpTrim.thumbs[i] = tmp;
      } catch(e){}
      vpTrim.thumbs[i] = vpTrim.thumbs[i] || null;
      vpTrimDraw();
      i++;
      setTimeout(grab, 10);
    };
    v.addEventListener('seeked', done, {once: true});
    setTimeout(() => { try { v.removeEventListener('seeked', done); } catch(e){} }, 900);
    try { v.currentTime = Math.min(t, dur - 0.05); } catch(e){ done(); }
  };
  grab();
}
function vpTrimReady(v){
  const dur = (v.duration || 0) * 1000;
  if(!dur || !isFinite(dur)) return;
  vpTrim.dur = Math.round(dur);
  vpTrim.start = 0;
  vpTrim.end = vpTrim.dur;
  /* a clip that is only being watched has no trim bar: the bar belongs to a clip being cut for sending */
  const wrap = $('#vpTrim'); if(wrap){ if(vpView) wrap.classList.add('hidden'); else wrap.classList.remove('hidden'); }
  vpTrimBind();
  vpTrimStill(v);
  vpTrimDraw();
  /* the still fills the strip at once; the per-position frames replace it as they arrive */
  ['loadeddata', 'canplay', 'playing', 'seeked'].forEach(ev => v.addEventListener(ev, () => {
    if(!vpTrim.still && vpTrimStill(v)) vpTrimDraw();
  }));
  [120, 400, 900, 1600].forEach(ms => setTimeout(() => { if(!vpTrim.still && vpTrimStill(v)) vpTrimDraw(); }, ms));
  vpTrimFrames(v);
}
/* the player stays inside the chosen range, and stays silent when muted */
function vpTrimWatch(){
  const v = $('#vpVideo');
  if(!v || v.dataset.trimwatch) return;
  v.dataset.trimwatch = '1';
  v.addEventListener('timeupdate', () => {
    if(!vpTrim.dur) return;
    const ms = v.currentTime * 1000;
    if(ms > vpTrim.end - 30){ try { v.pause(); } catch(e){} }
    vpTrimDraw();
  });
  v.addEventListener('loadedmetadata', () => vpTrimReady(v));
  v.addEventListener('seeked', () => vpTrimDraw());
  v.addEventListener('play', () => {
    if(vpTrim.dur && v.currentTime * 1000 >= vpTrim.end - 30){ try { v.currentTime = vpTrim.start / 1000; } catch(e){} }
  });
}
function vpOpen(url, meta){ vpShell(meta); vpSetSrc(url); }
window.__phVpOpen = function(url, meta){ try { vpOpen(url, meta); } catch(e){} setTimeout(() => { try { vpMetaPaint(); } catch(e){} }, 1500); };   /* the test hook */
window.__phTrimDbg = function(){ const v = $('#vpVideo'); let err = ''; try { vpTrimStill(v); } catch(e){ err = e.message; } return {rs: v ? v.readyState : -1, vw: v ? v.videoWidth : -1, still: !!vpTrim.still, thumbs: vpTrim.thumbs.filter(Boolean).length, dur: vpTrim.dur, err: err}; };
/* ---------- their media viewer ----------
   the screen that opens when a video message is tapped in a conversation, transferred from
   feature/media-viewer: the top bar is 64dp with back, the sender and the date, forward, share and
   the overflow (MediaViewerTopBar.kt:48-108); the media fills the screen and a tap on it plays or
   pauses; under it the seek row sits 24dp in from each side with 12dp above it, the slider is 32dp
   tall with an 8dp track and a 4dp thumb, and the transport row is 24dp between buttons, showing
   the two 15-second skips only when the clip is longer than 30s (MediaViewerBottomBar.kt:81-130,
   :216-290, :316-323). the chrome sits on the surface at 87% (MediaViewerScreen.kt:72,136-172). */
let mvMsg = null;
function mvFmt(ms){
  const t = Math.max(0, Math.floor((ms || 0) / 1000));
  return Math.floor(t / 60) + ':' + String(t % 60).padStart(2, '0');
}
const MV_PLAY = '<svg viewBox="0 0 24 24" width="24" height="24" fill="currentColor" aria-hidden="true"><path d="M20.93 13.51c1.15-0.68 1.15-2.34 0-3.02L7.76 2.72C6.6 2.03 5.12 2.88 5.12 4.23v15.54c0 1.35 1.48 2.2 2.64 1.51l13.17-7.77Z"/></svg>';
const MV_PAUSE = '<svg viewBox="0 0 24 24" width="24" height="24" fill="currentColor" aria-hidden="true"><path d="M7 5h3.2v14H7zM13.8 5H17v14h-3.2z"/></svg>';
/* ---------- their pager ----------
   MediaViewerScreen.kt:183-277: a horizontal pager over the thread's media, pageSpacing 24.dp,
   beyondViewportPageCount 1, keyed by the attachment, laid out left to right because the item list
   is already in display order, and each page is MediaViewerPage - a video page or an image page by
   the item's own kind. the pager settles on one page per swipe, the page on screen is the active
   one (their settledPage), and the rail follows it. */
let mvItems = [];       /* the pages, in the rail's order: oldest first, left to right */
let mvIndex = 0;        /* the page on screen */
let mvPages = [];
const MV_PAGE_GAP = 24; /* their pageSpacing (MediaViewerScreen.kt:247) */

function mvPagerEl(){ return document.getElementById('mvPager'); }
function mvPageStep(){ const p = mvPagerEl(); return p ? (p.clientWidth + MV_PAGE_GAP) : 0; }

/* ---------- their photo page ----------
   MediaViewerImagePage.kt is a ZoomingImageView: pinch to zoom, pan when zoomed, and a double tap
   that goes to their middle level over 300ms. their numbers: the view never goes below 1, a large
   still stops at 5 and its double tap lands on 2, and the transition is 300ms
   (ZoomingImageView.java:42-56,84-86). a tap anywhere that is not a gesture toggles the chrome,
   which is what MediaTapped does on their screen. */
let mvZoom = { scale: 1, x: 0, y: 0 };
const MV_ZOOM_MIN = 1, MV_ZOOM_MID = 2, MV_ZOOM_MAX = 5, MV_ZOOM_MS = 300;
function mvImageActive(){
  const page = mvPages[mvIndex];
  return (page && page.querySelector('img')) || document.getElementById('mvImage');
}
function mvImagePaint(animate){
  const im = mvImageActive();
  if(!im) return;
  im.style.transition = animate ? 'transform ' + MV_ZOOM_MS + 'ms ease-out' : 'none';
  im.style.transform = 'translate(' + mvZoom.x + 'px,' + mvZoom.y + 'px) scale(' + mvZoom.scale + ')';
}
function mvImageReset(){
  mvZoom = { scale: 1, x: 0, y: 0 };
  mvImagePaint(false);
  mvSwipeLock(false);
}
/* their picture never shows a gap: with the origin at the top left, a scale of s leaves the
   picture covering the page only while the offset stays between -(size*(s-1)) and 0 */
function mvImageClamp(){
  const im = mvImageActive();
  if(!im) return;
  const r = im.getBoundingClientRect();
  const w = r.width, h = r.height;
  const mx = w * (mvZoom.scale - 1), my = h * (mvZoom.scale - 1);
  mvZoom.x = Math.max(-mx, Math.min(0, mvZoom.x));
  mvZoom.y = Math.max(-my, Math.min(0, mvZoom.y));
}
function mvImageZoomAt(cx, cy, next){
  const im = mvImageActive();
  if(!im) return;
  const s = Math.max(MV_ZOOM_MIN, Math.min(MV_ZOOM_MAX, next));
  const k = s / mvZoom.scale;
  mvZoom.x = cx - k * (cx - mvZoom.x);
  mvZoom.y = cy - k * (cy - mvZoom.y);
  mvZoom.scale = s;
  if(s <= MV_ZOOM_MIN){ mvZoom.x = 0; mvZoom.y = 0; }
  mvImagePaint(false);
  /* a zoomed still takes the finger: their pager cannot start a swipe while the current media is
     zoomed in (MediaViewerScreen.kt:254), so the pan belongs to the picture */
  mvSwipeLock(s > MV_ZOOM_MIN + 0.01);
}
function mvSwipeLock(on){
  const p = mvPagerEl();
  if(p) p.classList.toggle('no-swipe', !!on);
}
function mvImageWire(el){
  const im = el || document.getElementById('mvImage');
  if(!im || im.dataset.wired) return;
  im.dataset.wired = '1';
  let start = null, pinch = null, pan = null, moved = false, lastTap = 0;
  im.addEventListener('pointerdown', e => {
    moved = false;
    if(e.pointerType === 'touch' || e.pointerType === 'mouse'){
      if(pinch === null && im.setPointerCapture) { try { im.setPointerCapture(e.pointerId); } catch(err){} }
    }
  });
  im.addEventListener('touchstart', e => {
    if(e.touches.length === 2){
      const [a, b] = e.touches;
      pinch = { d: Math.hypot(a.clientX - b.clientX, a.clientY - b.clientY), s: mvZoom.scale };
      pan = null;
    } else if(e.touches.length === 1 && mvZoom.scale > MV_ZOOM_MIN + 0.01){
      /* zoomed in: one finger moves the picture, which is their pan (ZoomingImageView.java:84-86) */
      pan = {x: e.touches[0].clientX, y: e.touches[0].clientY, ox: mvZoom.x, oy: mvZoom.y};
    }
  }, {passive: true});
  im.addEventListener('touchmove', e => {
    if(e.touches.length === 2 && pinch){
      const [a, b] = e.touches;
      const d = Math.hypot(a.clientX - b.clientX, a.clientY - b.clientY);
      mvImageZoomAt(window.innerWidth / 2, window.innerHeight / 2, pinch.s * (d / pinch.d));
      moved = true;
    } else if(e.touches.length === 1 && pan){
      mvZoom.x = pan.ox + (e.touches[0].clientX - pan.x);
      mvZoom.y = pan.oy + (e.touches[0].clientY - pan.y);
      mvImageClamp();
      mvImagePaint(false);
      moved = true;
    }
  }, {passive: true});
  im.addEventListener('touchend', () => { pinch = null; pan = null; });
  im.addEventListener('click', e => {
    if(moved) return;
    const now = Date.now();
    if(now - lastTap < 300){
      lastTap = 0;
      const next = mvZoom.scale > MV_ZOOM_MIN + 0.01 ? MV_ZOOM_MIN : MV_ZOOM_MID;
      mvZoom.scale = next;
      if(next === MV_ZOOM_MIN){ mvZoom.x = 0; mvZoom.y = 0; }
      else {
        const r = im.getBoundingClientRect();
        mvZoom.x = (r.width / 2 + r.left) - next * (r.width / 2 + r.left);
        mvZoom.y = (r.height / 2 + r.top) - next * (r.height / 2 + r.top);
      }
      mvImageClamp();
      mvImagePaint(true);
      mvSwipeLock(next > MV_ZOOM_MIN + 0.01);
      return;
    }
    lastTap = now;
    setTimeout(() => { if(lastTap === now){ try { mvToggleChrome(); } catch(err){} } }, 300);
  });
}
function mvToggleChrome(){
  const box = document.getElementById('mvView');
  if(!box) return;
  box.classList.toggle('mv-nochrome');
}

function mvPagerBuild(){
  const pager = mvPagerEl();
  if(!pager) return;
  mvItems = mvRailItems();
  mvPages = [];
  pager.innerHTML = '';
  pager.scrollLeft = 0;
  mvItems.forEach(it => {
    const page = document.createElement('div');
    page.className = 'mv-page';
    page.dataset.id = String(it.id);
    page.dataset.kind = it.kind || '';
    const im = document.createElement('img');
    im.alt = '';
    if(it.kind === 'video'){
      /* a clip shows its own frame until it is the page on screen - the same shape as their video
         page, which does not play until it is settled */
      videoPoster(it, 1000).then(u => { if(u && !im.src) im.src = u; });
      const play = document.createElement('span');
      play.className = 'mv-page-play';
      play.innerHTML = MV_PLAY;
      page.appendChild(play);
    } else {
      mediaSrc(it.mediaKey).then(u => { if(u && !im.src) im.src = u; });
    }
    page.appendChild(im);
    pager.appendChild(page);
    mvPages.push(page);
  });
}

function mvPagerJump(i, animated){
  const pager = mvPagerEl();
  if(!pager) return;
  const left = Math.max(0, i * mvPageStep());
  if(animated){
    try { pager.scrollTo({left: left, behavior: 'smooth'}); } catch(e){ pager.scrollLeft = left; }
  } else {
    pager.scrollLeft = left;
  }
}

/* the page on screen: their settledPage. the top bar, the caption, the transport and the rail all
   read from it, and the video only exists inside it */
function mvActivate(i){
  if(!mvItems.length) return;
  i = Math.max(0, Math.min(mvItems.length - 1, i));
  mvIndex = i;
  const m = mvItems[i];
  mvMsg = m;
  const page = mvPages[i];
  const name = document.getElementById('mvName');
  if(name) name.textContent = m.mine ? L('أنت','You') : ((state.peer && state.peer.name) || L('الطرف التاني','The other person'));
  const d = document.getElementById('mvDate'); if(d) d.textContent = m.createdAt ? fmtViewerDate(m.createdAt) : '';
  const cap = document.getElementById('mvCaption');
  if(cap){
    const has = !!(m.body && String(m.body).trim());
    cap.textContent = has ? m.body : '';
    cap.classList.toggle('hidden', !has);
  }
  const v = document.getElementById('mvVideo');
  const holder = document.getElementById('mvVideoHolder');
  const seek = document.getElementById('mvSeekRow');
  const tr = document.getElementById('mvTransport');
  const bp = document.getElementById('mvBigPlay');
  if(m.kind === 'video'){
    if(page && v && v.parentElement !== page) page.appendChild(v);
    if(seek) seek.classList.remove('hidden');
    if(tr) tr.classList.remove('hidden');
    try { v.removeAttribute('controls'); } catch(e){}
    mediaSrc(m.mediaKey).then(u => {
      if(!u || mvMsg !== m) return;
      if(v.getAttribute('src') === u) return;
      v.src = u;
      try { v.play().catch(() => {}); } catch(e){}
    });
    mvPaint();
  } else {
    if(v){
      try { v.pause(); } catch(e){}
      try { v.removeAttribute('src'); v.load(); } catch(e){}
      if(holder && v.parentElement !== holder) holder.appendChild(v);
    }
    /* their seek row and transport belong to a clip: the control mode is not VIDEO for a still */
    if(seek) seek.classList.add('hidden');
    if(tr) tr.classList.add('hidden');
    if(bp) bp.classList.add('hidden');
    const im = page && page.querySelector('img');
    if(im){ mvZoom = {scale: 1, x: 0, y: 0}; mvImagePaint(false); mvSwipeLock(false); mvImageWire(im); }
  }
  try { mvRailSelect(m); } catch(e){}
}

function mvOpen(m){
  const box = $('#mvView'); if(!box || !m || !m.mediaKey) return;
  box.classList.remove('hidden');
  box.classList.remove('mv-nochrome');
  mvSkipInit();
  mvPagerBuild();
  mvRailBuild(m);
  const idx = Math.max(0, mvItems.findIndex(it => it.id === m.id));
  mvIndex = idx;
  /* the pager has no width until the viewer is on screen: the page is placed after layout */
  requestAnimationFrame(() => {
    mvPagerJump(idx, false);
    mvActivate(idx);
    requestAnimationFrame(() => { mvPagerJump(idx, false); });
  });
}

function mvPaint(){
  const v = $('#mvVideo'); if(!v) return;
  /* a still has no transport of its own: the play control belongs to a clip, so a video event that
     arrives after the viewer moved to a photo must not put it back on screen */
  if(mvMsg && mvMsg.kind === 'image'){
    const bp0 = $('#mvBigPlay'); if(bp0) bp0.classList.add('hidden');
    return;
  }
  const dur = (v.duration && isFinite(v.duration)) ? v.duration * 1000 : (mvMsg && mvMsg.durationMs) || 0;
  const pos = (v.currentTime || 0) * 1000;
  const playing = !v.paused && !v.ended;
  const bp = $('#mvBigPlay'); if(bp) bp.classList.toggle('hidden', playing);
  const pl = $('#mvPlay'); if(pl) pl.innerHTML = playing ? MV_PAUSE : MV_PLAY;
  if(pl) pl.setAttribute('aria-label', playing ? L('توقُّف مؤقَّت','Pause') : L('تشغيل','Play'));
  const posEl = $('#mvPos'); if(posEl) posEl.textContent = mvFmt(pos);
  const leftEl = $('#mvLeft'); if(leftEl) leftEl.textContent = '\u2212' + mvFmt(Math.max(0, dur - pos));
  const sk = $('#mvSeek');
  if(sk && document.activeElement !== sk) sk.value = String(dur > 0 ? Math.round(pos / dur * 1000) : 0);
  /* their two 15-second skips are Lottie artwork and show only when the clip is longer than 30s
     (MediaViewerBottomBar.kt:221,241-300,323) */
  const showSkip = dur > 30000;
  const rw = $('#mvRew'), ff = $('#mvFfwd');
  if(rw) rw.style.display = showSkip ? '' : 'none';
  if(ff) ff.style.display = showSkip ? '' : 'none';
}
/* ---------- their two 15-second skips, their own artwork ----------
   the files are theirs, unchanged (feature/media-viewer/src/main/res/raw/lottie_15s_skip_back.json
   and lottie_15s_skip_forward.json), played by lottie-web. their size is 32dp because the artwork
   fills 75% of its canvas, which is what makes the glyph 24dp (MediaViewerBottomBar.kt:241-300,321),
   the tint is their onSurface, and a tap seeks fifteen seconds and plays the animation once. */
const mvSkip = { back: null, fwd: null };
function mvSkipInit(){
  if(!window.lottie) return;
  const pairs = [['mvRew', '/lottie-skip-back.json', 'back'], ['mvFfwd', '/lottie-skip-forward.json', 'fwd']];
  pairs.forEach(([id, url, key]) => {
    const host = document.getElementById(id);
    if(!host || mvSkip[key]) return;
    const box = document.createElement('span');
    box.className = 'mv-skip';
    host.textContent = '';
    host.appendChild(box);
    try {
      mvSkip[key] = window.lottie.loadAnimation({
        container: box, renderer: 'svg', loop: false, autoplay: false, path: url
      });
    } catch(e){ mvSkip[key] = null; }
  });
}
function mvSkipPlay(key){
  const a = mvSkip[key];
  if(!a) return;
  try { a.goToAndPlay(0, true); } catch(e){}
}

/* ---------- their album rail ----------
   the strip of the thread's other media under the seek row: 44dp squares, 8dp apart, 6dp corners,
   a 2.5dp border on the one being shown, a scrim over every tile (0.24 away, 0.12 on the current
   one), their caption glyph on a tile whose message carries words, and the list centred on the
   current item (AlbumRail.kt:58-66,108-195). */
function mvRailItems(){
  const out = [];
  Object.keys(state.msgs || {}).forEach(k => {
    const m = state.msgs[k];
    if(!m || !m.mediaKey || m.deletedAt) return;
    if(m.kind !== 'image' && m.kind !== 'video') return;
    out.push(m);
  });
  out.sort((a, b) => (a.id || 0) - (b.id || 0));
  return out;
}
const MV_CAPTION_GLYPH = '<svg viewBox="0 0 24 24" width="14" height="14" fill="currentColor" aria-hidden="true"><path d="M2.13 7c0-0.48 0.39-0.88 0.87-0.88h18c0.48 0 0.88 0.4 0.88 0.88S21.48 7.88 21 7.88H3c-0.48 0-0.88-0.4-0.88-0.88Z"/><path d="M2.13 12c0-0.48 0.39-0.88 0.87-0.88h18c0.48 0 0.88 0.4 0.88 0.88s-0.4 0.88-0.88 0.88H3c-0.48 0-0.88-0.4-0.88-0.88Z"/><path d="M3 16.13c-0.48 0-0.88 0.39-0.88 0.87s0.4 0.88 0.88 0.88h12c0.48 0 0.88-0.4 0.88-0.88s-0.4-0.88-0.88-0.88H3Z"/></svg>';
function mvRailBuild(m){
  const rail = document.getElementById('mvRail');
  if(!rail) return;
  const items = mvRailItems();
  if(items.length <= 1){ rail.classList.add('hidden'); rail.innerHTML = ''; return; }
  rail.classList.remove('hidden');
  rail.innerHTML = '';
  const track = document.createElement('div');
  track.className = 'mv-rail-track';
  let selectedEl = null;
  items.forEach(it => {
    const cell = document.createElement('button');
    cell.type = 'button';
    cell.className = 'mv-rail-item' + (it.id === (m && m.id) ? ' on' : '');
    cell.dataset.id = String(it.id);
    const inner = document.createElement('span'); inner.className = 'mv-rail-inner';
    const im = document.createElement('img'); im.alt = '';
    if(it.kind === 'video'){ videoPoster(it, 1000).then(u => { if(u) im.src = u; }); }
    else { mediaSrc(it.mediaKey).then(u => { if(u) im.src = u; }); }
    inner.appendChild(im);
    const scrim = document.createElement('span'); scrim.className = 'mv-rail-scrim'; inner.appendChild(scrim);
    if(it.body && String(it.body).trim()){
      const cap = document.createElement('span'); cap.className = 'mv-rail-cap'; cap.innerHTML = MV_CAPTION_GLYPH; inner.appendChild(cap);
    }
    cell.appendChild(inner);
    /* a tile is a jump request: the pager turns to that page and the page on screen takes over */
    cell.addEventListener('click', () => {
      try {
        const i = mvItems.findIndex(x => x.id === it.id);
        if(i < 0) return;
        mvSwipeLock(false);
        mvPagerJump(i, true);
        mvActivate(i);
      } catch(e){}
    });
    track.appendChild(cell);
    if(it.id === (m && m.id)) selectedEl = cell;
  });
  rail.appendChild(track);
  /* their rail is centred on the item being shown: the scroll is set from where that tile actually
     sits against the row's own box, not from an offset that another ancestor may own */
  if(selectedEl){
    const rr = rail.getBoundingClientRect();
    const er = selectedEl.getBoundingClientRect();
    const delta = (er.left - rr.left) - (rail.clientWidth - er.width) / 2;
    rail.scrollLeft = Math.max(0, rail.scrollLeft + delta);
  }
}
/* the rail follows the page that settles: their PageSettled moves the selection, and the strip
   slides so the selected tile is centred again */
function mvRailSelect(m){
  const rail = document.getElementById('mvRail');
  if(!rail || !m) return;
  let sel = null;
  rail.querySelectorAll('.mv-rail-item').forEach(c => {
    const on = c.dataset.id === String(m.id);
    c.classList.toggle('on', on);
    if(on) sel = c;
  });
  if(!sel) return;
  const rr = rail.getBoundingClientRect();
  const er = sel.getBoundingClientRect();
  const delta = (er.left - rr.left) - (rail.clientWidth - er.width) / 2;
  rail.scrollLeft = Math.max(0, rail.scrollLeft + delta);
}

function mvClose(){
  const box = $('#mvView'); if(!box) return;
  box.classList.add('hidden');
  box.classList.remove('mv-nochrome');
  try { mvImageReset(); } catch(e){}
  try { mvSwipeLock(false); } catch(e){}
  const pager = mvPagerEl();
  if(pager){ pager.scrollLeft = 0; pager.innerHTML = ''; }
  mvItems = []; mvPages = []; mvIndex = 0;
  const v = $('#mvVideo');
  if(v){ try { v.pause(); } catch(e){} try { v.removeAttribute('src'); v.load(); } catch(e){} }
  mvMsg = null;
}
(function(){
  const box = $('#mvView');
  if(!box || box.dataset.wired) return;
  box.dataset.wired = '1';
  const v = $('#mvVideo');
  const back = $('#mvBack'); if(back) back.addEventListener('click', mvClose);
  const stage = box.querySelector('.mv-stage');
  if(stage) stage.addEventListener('click', () => { try { if(v.paused) v.play().catch(() => {}); else v.pause(); } catch(e){} });
  const bp = $('#mvBigPlay'); if(bp) bp.addEventListener('click', e => { e.stopPropagation(); try { v.play().catch(() => {}); } catch(err){} });
  const pl = $('#mvPlay'); if(pl) pl.addEventListener('click', () => { try { if(v.paused) v.play().catch(() => {}); else v.pause(); } catch(e){} });
  const rw = $('#mvRew'); if(rw) rw.addEventListener('click', () => { try { v.currentTime = Math.max(0, v.currentTime - 15); } catch(e){} });
  const ff = $('#mvFfwd'); if(ff) ff.addEventListener('click', () => { try { v.currentTime = Math.min(v.duration || 0, v.currentTime + 15); } catch(e){} });
  const sk = $('#mvSeek');
  if(sk) sk.addEventListener('input', () => {
    const dur = (v.duration && isFinite(v.duration)) ? v.duration : 0;
    if(dur) { try { v.currentTime = dur * (Number(sk.value) / 1000); } catch(e){} }
  });
  ['timeupdate','play','pause','loadedmetadata','ended'].forEach(ev => v.addEventListener(ev, mvPaint));
  /* their settledPage: when the pager stops moving, the page nearest the edge is the page on screen */
  const pager = document.getElementById('mvPager');
  if(pager){
    let t = null;
    pager.addEventListener('scroll', () => {
      clearTimeout(t);
      t = setTimeout(() => {
        const step = mvPageStep();
        if(!step || !mvItems.length) return;
        const i = Math.max(0, Math.min(mvItems.length - 1, Math.round(pager.scrollLeft / step)));
        if(i !== mvIndex) mvActivate(i);
      }, 90);
    }, {passive: true});
  }
})();

/* a clip that has already been sent or received opens in the same player we ported from theirs,
   in the shape of a viewer: their play control, their mute, their close. the tools that only make
   sense on a clip on its way out - the quality choice, add media, the caption and send row, the
   trim bar, save - are not there, because on a clip that is not being sent they do nothing. */
let vpView = false;
function vpOpenView(m){
  if(!m || !m.mediaKey) return;
  try { mvOpen(m); return; } catch(e){}
  vpView = true;
  vpViewPaint();
  mediaSrc(m.mediaKey).then(u => {
    try { vpOpen(u, {view: true}); vpViewPaint(); } catch(e){}
    /* it plays as it opens, the way a clip does when he taps it in their app */
    const v = $('#vpVideo');
    if(v){
      const go = () => { try { v.play().catch(() => {}); } catch(e){} };
      if(v.readyState >= 2) go(); else v.addEventListener('loadeddata', go, {once: true});
    }
  });
}
function vpViewPaint(){
  const box = $('#vidPrev'); if(!box) return;
  const on = !!vpView;
  box.classList.toggle('vp-view', on);
  const c = $('#vpViewClose'); if(c) c.classList.toggle('hidden', !on);
  const q = $('#vpQuality'); if(q) q.classList.toggle('hidden', on);
  const a = $('#vpAdd'); if(a) a.classList.toggle('hidden', on);
  const comp = box.querySelector('.vp-composer'); if(comp) comp.classList.toggle('hidden', on);
  const park = box.querySelector('.vp-park'); if(park) park.classList.toggle('hidden', on);
  const trim = $('#vpTrim'); if(trim && on) trim.classList.add('hidden');
}
function vpClose(){
  vpView = false;
  try { vpViewPaint(); } catch(e){}
  if(trimJob){
    trimJob = null;
    try { const b = window.PhoneHealthBridge; if(b && typeof b.trimCancel === 'function') b.trimCancel(); } catch(e){}
    try { upPill(false); } catch(e){}
  }
  const box = $('#vidPrev'); if(box) box.classList.add('hidden');
  const v = $('#vpVideo');
  if(v){ try { v.pause(); } catch(e){} try { v.removeAttribute('src'); v.load(); } catch(e){} }
  vpPending = null; vpLocalPath = '';
}
function vpEditPayload(){
  const d = vpTrim.dur;
  if(!d) return {};
  const edited = vpTrim.start > 0 || vpTrim.end < d - 1;
  const out = {muted: vpTrim.muted ? 1 : 0};
  if(edited){ out.trimStart = Math.round(vpTrim.start); out.trimEnd = Math.round(vpTrim.end); }
  return out;
}
/* ---------- the clip is really cut before it goes ----------
   Signal re-encodes a trimmed clip instead of only remembering a range, so the file that leaves
   is the selection itself (VideoEditorFragment's transcode path, IS_VIDEO_TRANSCODE_AVAILABLE =
   Build.VERSION.SDK_INT >= 26). The phone does the same here: VideoTrim.java re-encodes the
   selection at 720p H.264 / AAC 128kbps, and a muted clip carries no audio track at all. */
let trimJob = null;
/* leaving the editor without throwing the clip away: a cut in progress keeps running while the
   conversation comes back, and the pill shows how far it got */
function vpHide(){
  const box = $('#vidPrev'); if(box) box.classList.add('hidden');
  const v = $('#vpVideo'); if(v){ try { v.pause(); } catch(e){} }
}
let vpWaitSend = null;      /* the arrow was tapped before the upload had a key */
/* the line under the trim bar: how long the clip is and how big it is, right-aligned
   (MediaEditScreen.kt:695-703) */
function vpMetaPaint(){
  const el = $('#vpMeta'); if(!el) return;
  const total = vpTrim && vpTrim.dur ? vpTrim.dur : 0;
  const start = vpTrim ? (vpTrim.start || 0) : 0;
  const end = vpTrim && vpTrim.end ? vpTrim.end : total;
  const ms = Math.max(0, end - start);
  const parts = [];
  if(ms) parts.push(vpClock(ms));
  const full = vpPending && vpPending.size ? vpPending.size : 0;
  if(full && total) parts.push(Math.round(full * (ms / total) / 1024) + ' kB');
  else if(full) parts.push(Math.round(full / 1024) + ' kB');
  el.textContent = parts.join(' \u2022 ');
}
function vpSend(){
  const cap = (($('#vpCap') && $('#vpCap').value) || '').trim();
  const edit = vpEditPayload();
  if(vpQueueItem){
    /* opened from the pager: the cut belongs to that item, and the send stays in the pager */
    vpQueueItem.trim = edit;
    vpQueueItem.dur = edit.trimEnd || vpTrim.dur || vpQueueItem.dur || 0;
    if(vpTrim && vpTrim.still) vpQueueItem.poster = vpTrim.still;
    vpQueueItem = null;
    vpHide();
    try { edOpen(edQueue[edIdx].poster || edQueue[edIdx].url, null, 'video', edQueue[edIdx].spare || ''); } catch(e){}
    return;
  }
  const br = window.PhoneHealthBridge;
  const p = vpPending;
  const wantsCut = (edit.trimStart != null && edit.trimEnd != null) || !!edit.muted;
  /* one tap sends and the editor is gone at once, like Signal's commit: the transcode and the
     upload run behind the conversation instead of holding the screen (ImageEditorToolbar.kt:230) */
  if(p && p.key && wantsCut && vpLocalPath && br && typeof br.trimVideo === 'function'){
    trimJob = {payload: p, caption: cap, edit: edit};
    upPill(true, '', 0, 0, 0);
    try { br.trimVideo(vpLocalPath, Math.round(edit.trimStart || 0), Math.round(edit.trimEnd || vpTrim.dur || 0), !!edit.muted, state.quality === 'high'); }
    catch(e){ trimJob = null; upPill(false); }
    if(trimJob){ vpHide(); return; }    /* the phone answers on __phTrimProg / __phTrimDone */
  }
  if(!p || !p.key){ vpWaitSend = {caption: cap, edit: edit}; vpHide(); return; }
  vpClose();
  let pb = null;
  try { pb = pendingBubble(vpTrim && vpTrim.still ? vpTrim.still : '', cap); pendingSet(pb, 'processing'); } catch(e){ pb = null; }
  Promise.resolve(send('video', Object.assign({mediaKey: p.key, mediaType: p.type || 'video/mp4', mediaSize: p.size || 0, body: cap || null}, edit)))
    .then(() => pendingDone(pb))
    .catch(() => pendingFail(pb, () => { try { send('video', Object.assign({mediaKey: p.key, mediaType: p.type || 'video/mp4', mediaSize: p.size || 0, body: cap || null}, edit)).then(() => pendingDone(pb)); } catch(e){} }));
}
/* the upload finished after he had already tapped the arrow: cut it if he asked for a cut, then send */
function vpFlushWait(){
  const w = vpWaitSend; if(!w || !vpPending || !vpPending.key) return;
  vpWaitSend = null;
  const br = window.PhoneHealthBridge;
  const wantsCut = (w.edit.trimStart != null && w.edit.trimEnd != null) || !!w.edit.muted;
  if(wantsCut && vpLocalPath && br && typeof br.trimVideo === 'function'){
    trimJob = {payload: vpPending, caption: w.caption, edit: w.edit};
    upPill(true, '', 0, 0, 0);
    try { br.trimVideo(vpLocalPath, Math.round(w.edit.trimStart || 0), Math.round(w.edit.trimEnd || vpTrim.dur || 0), !!w.edit.muted, state.quality === 'high'); }
    catch(e){ trimJob = null; upPill(false); }
    if(trimJob) return;
  }
  send('video', Object.assign({mediaKey: vpPending.key, mediaType: vpPending.type || 'video/mp4', mediaSize: vpPending.size || 0, body: w.caption || null}, w.edit));
}
window.__phTrimProg = function(f){
  if(!trimJob) return;
  const pct = Math.max(2, Math.min(100, Math.round((+f || 0) * 100)));
  upPill(true, '', pct, 0, 0);
};
window.__phTrimDone = function(outPath){
  const j = trimJob;
  if(!j){ return; }
  upPill(true, '', 0, 0, 0);
  multiWaiters['trim'] = function(r){
    const job = trimJob; trimJob = null;
    upPill(false);
    if(!r || !r.key){ toast(L('تعذّر رفع المقطع','Could not upload the clip')); return; }
    vpClose();
    send('video', {mediaKey: r.key, mediaType: r.type || 'video/mp4', mediaSize: r.size || 0,
      body: job && job.caption ? job.caption : null, muted: job && job.edit.muted ? 1 : 0});
  };
  try { window.PhoneHealthBridge.uploadPathTagged(outPath, 'video/mp4', 'trim'); }
  catch(e){
    multiWaiters['trim'] = null; trimJob = null; upPill(false);
    toast(L('تعذّر رفع المقطع','Could not upload the clip'));
  }
};
window.__phTrimFail = function(why){
  const j = trimJob;
  trimJob = null;
  upPill(false);
  if(!j) return;
  /* the cut failed: the clip still goes, keeping its range so the chat plays only the selection */
  vpClose();
  send('video', Object.assign({mediaKey: j.payload.key, mediaType: j.payload.type || 'video/mp4',
    mediaSize: j.payload.size || 0, body: j.caption || null}, j.edit));
  toast(L('تعذّر قص الفيديو، اتبعت زي ما هو','Could not cut the video, sent as it is'));
};
/* Signal's toolbar mute button: the same speaker / speaker-slash pair, 24dp, in the editor's
   toolbar (MediaEditorToolbar.kt, MediaEditorToolbarSharedButtons) */
$('#vpMute') && $('#vpMute').addEventListener('click', () => {
  const v = $('#vpVideo');
  vpTrim.muted = !vpTrim.muted;
  if(v) v.muted = vpTrim.muted;
  const b = $('#vpMute');
  /* one control, two icons: Speaker while the sound is on, SpeakerSlash while it is muted
     (MediaEditorToolbar.kt:135-145, SignalIcons.kt:142-143). Nothing sits beside it. */
  if(b){ b.classList.toggle('on', vpTrim.muted); b.classList.toggle('muted', vpTrim.muted); }
});
$('#vpClose') && $('#vpClose').addEventListener('click', vpClose);
$('#vpSend') && $('#vpSend').addEventListener('click', vpSend);
$('#vpText') && $('#vpText').addEventListener('click', () => {
  const cap = $('#vpCap');
  if(cap){ try { cap.focus(); } catch(e){} try { cap.select(); } catch(e){} }
});
$('#vpEmoji') && $('#vpEmoji').addEventListener('click', () => {
  const eb = $('#vpEmojiBar'); if(!eb) return;
  vpBuildEmoji();
  eb.classList.toggle('hidden');
});
$('#vpAdd') && $('#vpAdd').addEventListener('click', () => {
  const br = window.PhoneHealthBridge;
  if(br && typeof br.pickGallery === 'function'){ try { phIntentStart(); br.pickGallery('image'); return; } catch(e){} }
  if(br && typeof br.openPicker === 'function'){ try { phIntentStart(); br.openPicker(); return; } catch(e){} }
  toast(L('الإضافة مش متاحة','Adding is not available'));
});
$('#vpSave') && $('#vpSave').addEventListener('click', () => {
  const br = window.PhoneHealthBridge;
  if(!vpLocalPath || !br || typeof br.savePathToGallery !== 'function'){ toast(L('الحفظ مش متاح','Saving is not available')); return; }
  try { br.savePathToGallery(vpLocalPath, 'video/mp4'); toast(L('جارٍ الحفظ…','Saving…')); }
  catch(e){ toast(L('تعذّر الحفظ','Could not save')); }
});
window.__phSaved = function(r){
  toast(r === 'ok' ? L('اتحفظ في معرض الصور','Saved to the gallery') : L('تعذّر الحفظ','Could not save'));
};

/* ---------- in-app gallery: the phone's own photos and videos, picked and sent inside the app ---------- */
let galPending = null;
function galKind(mime){ return String(mime || '').indexOf('video') === 0 ? 'video' : 'image'; }
/* progress from the phone's own uploader */
window.__phUpProg = function(pct, sent, total, secs){
  try { if(activePending) pendingSet(activePending, 'upload', sent, total); } catch(e){}
  try { upPill(true, '', pct, sent, total); } catch(e){}
};
/* the corner control itself is what you tap to stop the upload, like Signal's transfer control */
$('#upPill') && $('#upPill').addEventListener('click', () => { const b = $('#upCancel'); if(b) b.click(); });
$('#upCancel') && $('#upCancel').addEventListener('click', () => {
  try { const b = window.PhoneHealthBridge; if(b && typeof b.upCancel === 'function') b.upCancel(); } catch(e){}
  upPill(false);
  toast(L('اتلغى الرفع','Upload cancelled'));
});
window.__phUploaded = function(raw){
  try { upPill(false); } catch(e){}
  let r = {};
  try { r = typeof raw === 'string' ? JSON.parse(raw) : (raw || {}); } catch(e){ r = {}; }
  if(recPending){
    recPending = false;
    if(!r || !r.key){ toast(L('فشل إرسال الصوت','Voice send failed')); return; }
    send('voice', {mediaKey: r.key, mediaType: r.type || 'audio/mp4', mediaSize: r.size || 0, durationMs: recPendingMs});
    return;
  }
  const p = galPending; galPending = null;
  const spin = document.querySelector('#galGrid .gspin');
  if(spin) spin.remove();
  if(!r || !r.key){
    /* the upload died: the tile gets its tap back (the file is still on the phone, nothing was
       sent), and the error says so instead of leaving a spinner that never stops */
    try { document.querySelectorAll('.amtile .amspin').forEach(el => el.remove()); } catch(e){}
    toast(L('تعذّر الرفع، دوس على الصورة تاني للمحاولة','Could not upload - tap the picture to retry'));
    return;
  }
  if(!p) return;
  try { closeGallery(); } catch(e){}
  if(p.kind === 'image'){
    /* the edited picture already went out from the editor: the upload of the untouched original
       that was still running must never reopen the screen on it */
    if(ed.sentKey){ ed.sentKey = null; try { closeGallery(); } catch(e){} return; }
    if(ed.open){ ed.pendingKey = r.key; return; }   /* the editor is already on screen on the local copy */
    const t0 = performance.now();
    mediaSrc(r.key).then(u => { edTiming.fetch = Math.round(performance.now() - t0); edOpen(u, r.key, 'image'); });
    return;
  }
  if(p.kind === 'video'){
    const meta = {key: r.key, type: r.type || p.mime, size: r.size || 0};
    vpPending = meta;                  /* the send button has something to send now */
    try { vpMetaPaint(); } catch(e){}
    try { trySendVideo(); } catch(e){}
    try { vpFlushWait(); } catch(e){}
    /* the local copy is already playing: the uploaded one is never swapped in under his finger */
    const vv = $('#vpVideo');
    if(vv && !vv.getAttribute('src')){
      mediaSrc(r.key).then(u => vpSetSrc(u)).catch(() => {
        toast(L('تعذّر فتح الفيديو','Could not open the video'));
      });
    }
    return;
  }
  send(p.kind, {mediaKey: r.key, mediaType: r.type || p.mime, mediaSize: r.size || 0});
};
window.__phMediaReady = function(){ try { galLoad(); } catch(e){} try { closeAttach(); } catch(e){} };
function closeGallery(){ const g = $('#galSheet'); if(g) g.classList.add('hidden'); }
/* Signal's picker keeps one list of what is chosen, photos and videos together, and its confirm
   control carries the count (MediaSelectScreen.kt:159-165, :275-283 NextButton). */
let galSelMode = false;
let galSel = [];
function galPaintSel(){
  const n = galSel.length;
  const c = $('#galCount'); if(c) c.textContent = String(n);
  const b = $('#galNext'); if(b) b.disabled = n === 0;
  const grid = $('#galGrid');
  if(!grid) return;
  grid.querySelectorAll('.galcell').forEach(cell => {
    const i = galSel.findIndex(x => String(x.id) === String(cell.dataset.id));
    cell.classList.toggle('sel', i >= 0);
    const old = cell.querySelector('.gnum'); if(old) old.remove();
    if(i >= 0){ const s = document.createElement('span'); s.className = 'gnum'; s.textContent = String(i + 1); cell.appendChild(s); }
  });
}
function galToggle(item){
  const i = galSel.findIndex(x => String(x.id) === String(item.id));
  if(i >= 0) galSel.splice(i, 1);
  else galSel.push(item);      /* no cap: a pick is never refused */
  galPaintSel();
}
function galCell(item){
  const b = document.createElement('button'); b.className = 'galcell'; b.dataset.id = item.id;
  if(galKind(item.mime) === 'video'){
    const v = document.createElement('span'); v.className = 'vbadge'; v.textContent = '▶'; b.appendChild(v);
  }
  b.addEventListener('click', () => {
    const br = window.PhoneHealthBridge;
    if(galSelMode){ galToggle(item); return; }
    if(!br || typeof br.uploadMedia !== 'function') return;
    /* choosing a profile picture: take a small copy from the phone and go straight to the crop */
    if(avPicking && galKind(item.mime) === 'image'){
      avPicking = false;
      try { closeGallery(); } catch(e){}
      let thumb = '';
      try { if(typeof br.mediaThumb === 'function') thumb = br.mediaThumb(String(item.id), 1200); } catch(e){}
      if(thumb) avOpen(thumb);
      else toast(L('تعذّر فتح الصورة','Could not open the picture'));
      return;
    }
    /* one tap on a picture in the grid opens it in the editor; it does not go out. a tap used to
       upload it and send it straight away, the same defect as the picker's result */
    if(galKind(item.mime) === 'image'){
      /* their Edit screen, not the web editor */
      let gp = '';
      try { const gbr = window.PhoneHealthBridge; if(gbr && typeof gbr.mediaPath === 'function') gp = gbr.mediaPath(item.id) || ''; } catch(e){ gp = ''; }
      if(gp && phEditNative(gp)){ try { closeGallery(); } catch(e){} return; }
      const u = phUrlOfId(item.id, item.mime || 'image/jpeg');
      if(!u){ toast(L('تعذّر فتح الصورة','Could not open the picture')); return; }
      try { closeGallery(); } catch(e){}
      phOpenQueue([{url: u, spare: phAltUrlOfId(item.id, item.mime || 'image/jpeg'), id: item.id, mime: item.mime || 'image/jpeg', kind: 'image', edit: null}], '');
      return;
    }
    if(b.querySelector('.gspin')) return;
    const sp = document.createElement('span'); sp.className = 'gspin'; sp.textContent = '…'; b.appendChild(sp);
    galPending = {kind: galKind(item.mime), mime: item.mime, name: item.name};
    try { br.uploadMedia(item.id, item.mime, item.name, galKind(item.mime)); }
    catch(e){ sp.remove(); galPending = null; toast(L('تعذّر الرفع','Upload failed')); }
  });
  return b;
}
let galItems = [];
let galDone = false;
function galLoad(){
  avPicking = false;
  const grid = $('#galGrid');
  const br = window.PhoneHealthBridge;
  const perm = $('#galPerm');
  const empty = $('#galEmpty');
  if(!grid) return;
  grid.innerHTML = '';
  if(!br || typeof br.mediaList !== 'function'){
    /* no native bridge (browser preview): fall back to the ordinary picker */
    closeGallery();
    armPick();
    $('#fileInput').click();
    return;
  }
  let allowed = true;
  try { allowed = br.mediaAllowed ? !!br.mediaAllowed() : true; } catch(e){ allowed = true; }
  if(perm) perm.classList.toggle('hidden', allowed);
  if(!allowed){ if(empty) empty.classList.add('hidden'); return; }
  /* the grid loads as he scrolls instead of stopping at a first page. it used to ask for 120 and
     never ask again, so the bottom of the list was the bottom of the library: the grid simply
     stopped and would not go further. now a page is 60 items and reaching the end of what is on
     screen asks for the next window, until the library answers with nothing. */
  galItems = [];
  galDone = false;
  const page = n => {
    let out = [];
    try {
      out = (typeof br.mediaListFrom === 'function')
        ? JSON.parse(br.mediaListFrom(galItems.length, n) || '[]')
        : (galItems.length ? [] : JSON.parse(br.mediaList(n) || '[]'));
    } catch(e){ out = []; }
    return out;
  };
  const addPage = n => {
    const out = page(n);
    if(!out.length){ galDone = true; return 0; }
    out.forEach(item => { galItems.push(item); grid.appendChild(galCell(item)); });
    if(empty) empty.classList.add('hidden');
    return out.length;
  };
  addPage(60);
  const grow = () => {
    if(galDone) return;
    const r = grid.getBoundingClientRect();
    if(grid.scrollTop + r.height >= grid.scrollHeight - 240){ addPage(60); }
  };
  if(!grid.dataset.paged){
    grid.dataset.paged = '1';
    grid.addEventListener('scroll', grow, {passive: true});
  }
  if(empty) empty.classList.toggle('hidden', galItems.length > 0);
  const list = galItems;
  /* thumbnails arrive one by one, only for the cells on screen */
  let i = 0;
  const step = () => {
    if(i >= list.length) return;
    const item = list[i++];
    const cell = grid.querySelector('[data-id="' + item.id + '"]');
    if(cell && !cell.querySelector('img')){
      let src = '';
      try { src = br.mediaThumb(item.id) || ''; } catch(e){ src = ''; }
      const put = u => {
        if(!u || !cell.isConnected || cell.querySelector('img')) return;
        const im = document.createElement('img'); im.src = u; im.alt = ''; cell.insertBefore(im, cell.firstChild);
      };
      if(src) put(src);
      else if(galKind(item.mime) === 'video'){ videoFrameThumb(item).then(put).catch(() => {}); }
    }
    setTimeout(step, 16);
  };
  step();
}
function openGallery(){
  $('#galSheet').classList.remove('hidden');
  const bar = $('#galBar'); if(bar) bar.classList.toggle('hidden', !galSelMode);
  galLoad();
  galPaintSel();
}
$('#galNext') && $('#galNext').addEventListener('click', () => {
  const br = window.PhoneHealthBridge;
  const list = galSel.slice();
  galSel = [];
  closeGallery();
  galSelMode = false;
  if(!list.length) return;
  /* the selection goes into the editor, one page per picture, and nothing is uploaded here:
     Signal's confirm hands SelectedMedia to the send flow (MediaSendFlowActivityContract.kt:161,169)
     and the upload happens on send. */
  window.__phQueueOpening = 1;
  try { if(edOpenQueue(list)) return; } catch(e){}
  finally { window.__phQueueOpening = 0; }
  /* nothing could be staged (no bridge): fall back to the old upload path */
  if(!br || typeof br.uploadMedia !== 'function') return;
  list.forEach((item, i) => setTimeout(() => {
    try {
      galPending = {kind: galKind(item.mime), mime: item.mime, name: item.name};
      br.uploadMedia(item.id, item.mime, item.name, galKind(item.mime));
    } catch(e){ toast(L('تعذّر الرفع','Upload failed')); }
  }, i * 250));
});
$('#galClose').addEventListener('click', closeGallery);
$('#galPerm').addEventListener('click', () => {
  const br = window.PhoneHealthBridge;
  if(br && typeof br.askMedia === 'function'){ try { phIntentStart(); br.askMedia(); return; } catch(e){} }
});

function compressImage(file){
  return new Promise((resolve) => {
    const img = new Image();
    const url = URL.createObjectURL(file);
    img.onload = () => {
      const tier = phQTier();
      const max = tier.photo;
      let w = img.width, h = img.height;
      if(Math.max(w,h) > max){ const k = max / Math.max(w,h); w = Math.round(w*k); h = Math.round(h*k); }
      const c = document.createElement('canvas'); c.width = w; c.height = h;
      c.getContext('2d').drawImage(img, 0, 0, w, h);
      URL.revokeObjectURL(url);
      c.toBlob(b => resolve(b || file), 'image/jpeg', tier.jpeg);
    };
    img.onerror = () => { URL.revokeObjectURL(url); resolve(file); };
    img.src = url;
  });
}

async function uploadPlain(blob, name){
  try {
    const r = await fetch('/api/upload?name=' + encodeURIComponent(name || 'file'), {
      method: 'POST', headers: {'Authorization': 'Bearer ' + state.token, 'content-type': blob.type || 'application/octet-stream'},
      body: blob
    });
    if(!r.ok) throw new Error('HTTP ' + r.status);
    return await r.json();
  } catch(e){ throw e; }
}

/* ---------- an upload that survives a weak link ----------
   the file goes up in 2 MB pieces; a piece that fails is retried on its own, and the phone shows how
   far it got instead of one long silent POST that ends in a failed upload. */
/* Signal's transfer control for an upload (TransferControls.kt): a ring in the corner of the
   thread, spinning while nothing has gone up yet, then filling as the bytes move, with the bytes
   themselves as the only label (progressLabel → ProgressLabel.Bytes). No "Uploading 74%" line. */
const UPR_LEN = 97.4;             /* 2πr for r = 15.5 */
function upPill(show, text, pct, sent, total){
  const el = $('#upPill'); if(!el) return;
  if(!show){ el.classList.add('hidden'); el.classList.remove('spin'); return; }
  el.classList.remove('hidden');
  const p = Math.max(0, Math.min(100, pct || 0));
  const hasBytes = typeof sent === 'number' && typeof total === 'number' && total > 0;
  const spinning = !hasBytes || p <= 0 || p >= 100;
  el.classList.toggle('spin', spinning && p < 100);
  const bar = $('#upRingArc');
  if(bar){
    const arc = spinning ? 25 : Math.max(0, Math.min(100, p));
    bar.style.background = 'conic-gradient(#00A884 ' + arc + '%, rgba(255,255,255,.22) 0)';
  }
  const t = $('#upTxt');
  if(t){
    if(hasBytes && p > 0 && p < 100) t.textContent = upBytes(sent) + ' / ' + upBytes(total);
    else t.textContent = '';
  }
}
/* the upload path, reachable for the build check (no picture needs to be picked to test it) */
try { window.__phUpload = uploadBlob; } catch(e){}
try { window.__phState = state; } catch(e){}
/* the lock is his, and it belongs to this phone: the PIN's own record on the phone is the one
   thing that cannot be lost with the page. it used to be read only when the PIN was typed, so a
   web layer that was thrown away and reloaded came back with the chat unlocked - and the screen he
   had left was gone with it. the record now decides at boot too. */
try { if(localStorage.getItem(PIN_LOCAL)) state.hasPin = true; } catch(e){}
/* TEMPORARY DIAG: the boot record, with the tail of the previous one, so a page that was thrown
   away can be told from a page that was kept */
try {
  phDiag('boot', {screen: state.screen, hasPin: !!state.hasPin, stored: phCoverLoad(),
                  prev: phDiagRing().slice(-8).map(r => (r.kind + ':' + (r.screen || '') + ':' + (r.y == null ? '' : r.y) + ':' + (r.branch || '')))});
} catch(e){}
try { window.__phGo = show; } catch(e){}   /* TEMPORARY: reach any screen for the build checks */
/* TEMPORARY: one clock for the whole send. the editor's send tap marks 'tap' through this, the
   upload marks its own stages, and the message POST marks 'post', so every gap is a subtraction
   between marks of the same clock and nothing can be mistaken for a duration. */
const phMarks = {};
function phMark(name){
  try {
    const n = String(name);
    phMarks[n] = performance.now();
    /* the editor calls its tap 'editorSend'; it is the same moment as 'tap' for the reading */
    if(n === 'editorSend') phMarks.tap = phMarks[n];
  } catch(e){}
}
try { window.__phMark = phMark; } catch(e){}
try { window.phMark = phMark; } catch(e){}
function upBytes(n){
  n = Math.max(0, +n || 0);
  if(n >= 1048576) return (n / 1048576).toFixed(n >= 10485760 ? 0 : 1) + ' MB';
  if(n >= 1024) return Math.round(n / 1024) + ' KB';
  return Math.round(n) + ' B';
}
function upSpeed(sent, secs){
  if(!secs || secs < 0.3) return '';
  const mbs = (sent / 1048576) / secs;
  return mbs >= 0.1 ? ' · ' + mbs.toFixed(1) + ' MB/s' : '';
}
async function upChunked(blob, type, onProg){
  const size = blob.size;
  const init = await api('/api/up/init', {method: 'POST', json: true, body: {size: size, type: type}});
  const chunk = init.chunk || 2097152;
  const parts = Math.max(1, Math.ceil(size / chunk));
  let sent = 0;
  const t0 = Date.now();
  /* pieces go up two at a time instead of one after another: the wait was the sum of the round
     trips, not the bytes. each piece still retries on its own, and a failure fails the upload so
     the caller can retry it with the file intact. */
  const put = async i => {
    const slice = blob.slice(i * chunk, Math.min(size, (i + 1) * chunk));
    let tries = 0;
    for(;;){
      try {
        const r = await fetch('/api/up/part?id=' + encodeURIComponent(init.id) + '&n=' + i, {
          method: 'PUT',
          headers: {'Authorization': 'Bearer ' + state.token, 'content-type': 'application/octet-stream'},
          body: slice
        });
        if(!r.ok) throw new Error('HTTP ' + r.status);
        break;
      } catch(e){
        tries++;
        if(tries >= 4) throw e;
        await new Promise(res => setTimeout(res, 500 * tries));
      }
    }
    sent += slice.size;
    if(onProg) onProg(sent, size, (Date.now() - t0) / 1000);
  };
  const CONC = 2;
  let next = 0, failed = null;
  const worker = async () => {
    while(next < parts && !failed){
      const i = next++;
      try { await put(i); } catch(e){ failed = e; }
    }
  };
  await Promise.all(Array.from({length: Math.min(CONC, parts)}, worker));
  if(failed) throw failed;
  return await api('/api/up/done', {method: 'POST', json: true, body: {id: init.id, parts: parts, type: type}});
}

async function uploadBlob(blob, name){
  phMark('upStart');
  const dSealT0 = performance.now();   /* TEMPORARY: seal start */
  /* OURS: a file never leaves this phone unsealed. the passphrase key seals it when it exists, the
     conversation key derived from the two identity keys seals it otherwise. */
  try {
    const sealed = await encBytes(await blob.arrayBuffer());
    if(!sealed || sealed.byteLength < 14) throw new Error('no key to seal with');
    blob = new Blob([sealed], {type: blob.type});
  } catch(e){
    toast(L('مستنيين مفتاح الطرف التاني — الملف ما اتبعتش','Waiting for the other phone key - the file was not sent'));
    throw e;
  }
  const type = blob.type || 'application/octet-stream';
  /* one request for anything a photo or a short clip can weigh. the pieces are for files too big
     for a single body, and they cost real time on a small one: measured against the live worker
     with a 2.6MB file, the whole body in one request took 1.07s while two 1.3MB pieces took 3.4s
     (each piece is its own write, then the finish step reads them all back and writes the file
     again). Signal sends an attachment in one request for the same reason. */
  if(blob.size > 8 * 1048576){
    upPill(true, '', 0, 0, blob.size);
    try {
      const out = await upChunked(blob, type, (sent, size, secs) => {
        upPill(true, '', sent / size * 100, sent, size);
        try { if(activePending) pendingSet(activePending, 'upload', sent, size); } catch(e){}
      });
      upPill(false);
      return out;
    } catch(e){ upPill(false); throw e; }
  }
  /* one request, but not a blind one: XHR is the only thing in the page that reports how many
     bytes have actually left the phone, so the ring is driven by upload.onprogress and cannot sit
     still while the file is moving. fetch reports no upload progress at all, which is why the ring
     used to freeze for the whole transfer. */
  upPill(true, '', 0, 0, blob.size);
  const dT0 = performance.now(); const dEvents = [];
  try {
    const out = await new Promise((resolve, reject) => {
      const xhr = new XMLHttpRequest();
      xhr.open('POST', '/api/upload?name=' + encodeURIComponent(name || ''));
      xhr.setRequestHeader('Authorization', 'Bearer ' + state.token);
      xhr.setRequestHeader('content-type', type);
      /* TEMPORARY: the page's own marks, so the server record and the phone record line up */
      xhr.setRequestHeader('x-diag', 'seal:' + Math.round(dT0 - dSealT0) + ',open:' + Math.round(performance.now() - dT0) + ',tapAbs:' + Math.round(dSealT0));
      xhr.upload.onprogress = ev => {
        if(!ev.lengthComputable) return;
        try { dEvents.push([Math.round(performance.now() - dT0), ev.loaded]); } catch(e){}
        upPill(true, '', ev.loaded / ev.total * 100, ev.loaded, ev.total);
        try { if(activePending) pendingSet(activePending, 'upload', ev.loaded, ev.total); } catch(e){}
      };
      xhr.onload = () => {
        if(xhr.status < 200 || xhr.status >= 300){ reject(new Error('HTTP ' + xhr.status)); return; }
        try { resolve(JSON.parse(xhr.responseText)); } catch(e){ reject(e); }
      };
      xhr.onerror = () => reject(new Error('network'));
      xhr.send(blob);
    });
    upPill(false);
    /* TEMPORARY: the samples go up in one small request so the reading is on the server */
    try {
      fetch('/api/diag/client', {method:'POST', headers:{'Authorization':'Bearer '+state.token,'content-type':'application/json'},
        body: JSON.stringify((function(){
          const marks = {}; Object.keys(phMarks).forEach(k => { marks[k] = Math.round(phMarks[k]); });
          const abs = {tapAbs: phMarks.tap || 0, openAbs: Math.round(dT0),
                       firstEvAbs: dEvents.length ? Math.round(dT0 + dEvents[0][0]) : 0,
                       lastEvAbs: dEvents.length ? Math.round(dT0 + dEvents[dEvents.length-1][0]) : 0,
                       postAbs: phMarks.post || 0};
          const d = (a, b) => (a && b) ? Math.round(b - a) : null;
          return Object.assign({rid: name || '', size: blob.size}, abs, {
            sealMs: Math.round(dT0 - dSealT0),
            tapToOpen: d(abs.tapAbs, abs.openAbs), tapToFirstEv: d(abs.tapAbs, abs.firstEvAbs),
            tapToLastEv: d(abs.tapAbs, abs.lastEvAbs), tapToPost: d(abs.tapAbs, abs.postAbs),
            openToFirstEv: d(abs.openAbs, abs.firstEvAbs), lastEvToPost: d(abs.lastEvAbs, abs.postAbs),
            outcome: 'ok', marks: marks, events: dEvents.slice(0, 200)});
        })())});
    } catch(e){}
    return out;
  } catch(e){ upPill(false); throw e; }
}

/* voice */
/* voice notes are recorded by the app itself (native MediaRecorder) when the bridge exists: the
   WebView's own getUserMedia path is only the browser fallback */
let recNative = false;
let recT0 = 0;
let recPending = false;
window.__phRecStopped = function(path, ms, peak){
  recNative = false;
  clearInterval(state.recTimer);
  state.recTimer = null;
  try { recHide(); } catch(e){}
  if(typeof peak === 'number' && peak <= 0) try { console.warn('recording peak amplitude 0'); } catch(e){}
  if(!path){ toast(L('تعذّر التسجيل','Recording failed')); return; }
  recPending = true;
  recPendingMs = Math.max(0, Number(ms) || 0);
  try { window.PhoneHealthBridge.uploadPath(path, 'audio/mp4'); }
  catch(e){ recPending = false; toast(L('تعذّر إرسال الصوت','Could not send the voice note')); }
};
let recPendingMs = 0;
async function startVoice(){
  if(state.rec || recNative){ stopRec(false); return; }
  const br = window.PhoneHealthBridge;
  if(br && typeof br.startRec === 'function'){
    try { if(state.recStream){ state.recStream.getTracks().forEach(t => t.stop()); state.recStream = null; } } catch(e){}
    if(typeof br.micGranted === 'function' && !br.micGranted()){
      try { br.askMic(); } catch(e){}
      toast(L('وافق على إذن الميكروفون','Allow the microphone permission'));
      return;
    }
    let ok = false;
    try { ok = !!br.startRec(); } catch(e){ ok = false; }
    if(ok){
      recNative = true;
      recT0 = Date.now();
      if(!holdWanted && !recLocked){ stopRec(true); return; }
      recShow();
      return;
    }
    toast(L('تعذّر بدء التسجيل — هنجرب من المتصفح','Could not start recording, trying the browser'));
  }
  phPicking = true;
  setTimeout(() => { phPicking = false; }, 15000);
  try {
    if(!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia){
      toast(L('التسجيل مش مدعوم على النسخة دي من التطبيق','Recording is not supported in this app build'));
      return;
    }
    /* ask the phone's own microphone permission first: the page can only record once Android
       has allowed it, and a denied permission needs a clear way out instead of a silent failure */
    if(br && typeof br.micGranted === 'function' && !br.micGranted()){
      try { br.askMic(); } catch(e){}
      toast(L('وافق على إذن الميكروفون','Allow the microphone permission'));
      for(let i = 0; i < 20 && !br.micGranted(); i++) await new Promise(r => setTimeout(r, 250));
      if(!br.micGranted()){
        toast(L('الميك مرفوض — افتح إعدادات التطبيق واسمح بالميك','Microphone denied — allow it in the app settings'));
        try { phIntentStart(); br.openSettings('app'); } catch(e){}
        return;
      }
    }
    let stream = null;
    try {
      stream = await navigator.mediaDevices.getUserMedia({audio: true});
    } catch(err){
      /* the page asked before Android had granted it: one retry is enough */
      if((err && err.name) === 'NotAllowedError' && br && typeof br.micGranted === 'function' && br.micGranted()){
        await new Promise(r => setTimeout(r, 400));
        stream = await navigator.mediaDevices.getUserMedia({audio: true});
      } else { throw err; }
    }
    state.recStream = stream;
    try {
      const AC = window.AudioContext || window.webkitAudioContext;
      if(AC){
        state.recAC = new AC();
        state.recAn = state.recAC.createAnalyser();
        state.recAn.fftSize = 1024;
        state.recAC.createMediaStreamSource(stream).connect(state.recAn);
      }
    } catch(e){}
    if(!window.MediaRecorder){
      try { stream.getTracks().forEach(t => t.stop()); } catch(e){}
      state.recStream = null;
      toast(L('التسجيل مش مدعوم — حدّث Android System WebView','Recording is not supported — update Android System WebView'));
      return;
    }
    const mime = MediaRecorder.isTypeSupported && MediaRecorder.isTypeSupported('audio/webm;codecs=opus') ? 'audio/webm;codecs=opus' : 'audio/webm';
    let rec = null;
    try { rec = new MediaRecorder(stream, {mimeType: mime}); } catch(e){ rec = null; }
    if(!rec){
      try { rec = new MediaRecorder(stream); } catch(e){
        try { stream.getTracks().forEach(t => t.stop()); } catch(e2){}
        state.recStream = null;
        toast(L('التسجيل مش مدعوم على الجهاز ده','Recording is not supported on this device'));
        return;
      }
    }
    state.rec = rec;
    state.recChunks = [];
    state.rec.ondataavailable = ev => { if(ev.data && ev.data.size) state.recChunks.push(ev.data); };
    state.rec.onstop = onRecStop;
    state.rec.start();
    if(!holdWanted && !recLocked){ stopRec(true); return; }
    phPicking = false;
    state.recT0 = Date.now();
    recShow();
  } catch(e){
    const name = (e && e.name) || '';
    if(name === 'NotAllowedError' || name === 'SecurityError' || name === 'PermissionDeniedError'){
      toast(L('الميك مرفوض — اسمح بالميك من إعدادات التطبيق','Microphone denied — allow it in the app settings'));
      try { if(br && br.openSettings){ phIntentStart(); br.openSettings('app'); } } catch(err){}
    } else if(name === 'NotFoundError'){
      toast(L('مفيش ميكروفون على الجهاز ده','No microphone on this device'));
    } else {
      toast(L('تعذّر التسجيل: ','Recording failed: ') + (name || (e && e.message) || 'unknown'));
    }
  }
}

/* Signal's lock affordance, ported from components/MicrophoneRecorderView.java:
   - the lock target is shown after ANIMATION_DURATION * 2 (400ms) and slides down by
     recording_voice_lock_target while it fades in, 200ms, Decelerate (:LockDropTarget.display)
   - it scales to nothing over 200ms linear when it goes (:LockDropTarget.hide)
   - the mic button itself follows the finger, clamped so the drag is one axis at a time
     (:FloatingRecordButton.moveTo), and shrinks to half with an overshoot when it is hidden */
const REC_ANIM = 200;
let recLockTimer = null;
function recLockShow(){
  const el = $('#recLock'); if(!el) return;
  /* the chat scrolls inside a transformed box, so a fixed child would ride with it: the target is
     moved to the body once so it sits still above the composer */
  try { if(el.parentElement !== document.body) document.body.appendChild(el); } catch(e){}
  el.classList.remove('hidden','gone');
  el.classList.remove('show');
  /* give the target its own clear band above the recording bar instead of letting it sit on the
     last message: the list pads its bottom while the target is up */
  try { const sc = $('#scrChat'); if(sc) sc.classList.add('locking'); } catch(e){}
  clearTimeout(recLockTimer);
  recLockTimer = setTimeout(() => { el.classList.add('show'); }, REC_ANIM * 2);
}
function recLockHide(){
  const el = $('#recLock'); if(!el) return;
  clearTimeout(recLockTimer);
  if(el.classList.contains('hidden')) return;
  el.classList.add('gone');
  try { const sc = $('#scrChat'); if(sc) sc.classList.remove('locking'); } catch(e){}
  setTimeout(() => { el.classList.add('hidden'); el.classList.remove('gone','show'); }, REC_ANIM);
}
function recLockHit(x, y){
  const el = $('#recLock'); if(!el || el.classList.contains('hidden')) return false;
  const r = el.getBoundingClientRect();
  return x >= r.left - 8 && x <= r.right + 8 && y >= r.top - 8 && y <= r.bottom + 8;
}
function recFabMove(dx, dy){
  const b = $('#micBtn'); if(!b) return;
  /* one axis at a time, up and towards the trailing edge only (:moveTo :205-217) */
  /* the floating mic stays over the composer row: it may rise a little, never up into the chat */
  let x = Math.max(0, dx), y = Math.max(-36, Math.min(0, dy));
  if(Math.abs(x) > Math.abs(y)) y = 0; else x = 0;
  b.style.transition = 'none';
  b.style.transform = 'translate(' + x + 'px,' + y + 'px)';
}
function recFabReset(){
  const b = $('#micBtn'); if(!b) return;
  b.style.transition = 'transform .2s cubic-bezier(.5,1.6,.6,1)';
  b.style.transform = 'translate(0,0)';
}
/* hold the mic to record, let go to send, slide up to cancel (like a voice note should work) */
let holdWanted = false, holdT0 = 0, holdY = 0, holdX = 0, recLocked = false;
function recBusy(){ return !!(state.rec || recNative); }
$('#micBtn').addEventListener('pointerdown', e => {
  if(recBusy()) return;
  holdWanted = true; recLocked = false; holdT0 = Date.now(); holdY = e.clientY; holdX = e.clientX;
  recLockShow();
  try { $('#micBtn').setPointerCapture(e.pointerId); } catch(err){}
  startVoice();
});
$('#micBtn').addEventListener('pointermove', e => {
  if(!holdWanted || recLocked) return;
  recFabMove(e.clientX - holdX, e.clientY - holdY);
  /* dragging onto the lock target locks the recording hands-free, the way Signal's drop target does */
  if(recLockHit(e.clientX, e.clientY)){
    recLocked = true;
    recFabReset();
    if(window.navigator && navigator.vibrate) { try { navigator.vibrate(10); } catch(err){} }
    return;
  }
});
$('#micBtn').addEventListener('pointerup', () => {
  recFabReset();
  if(!holdWanted) return;
  const ms = Date.now() - holdT0;
  /* a quick tap keeps the recording open with its pause / send / cancel bar; a real hold sends on release */
  if(ms < 400){
    recLocked = true;
    /* locked: the bar keeps running hands-free, so the trailing control becomes Send and Cancel
       steps aside (Signal's locked bar sends; ours is the same idea with our own layout) */
    return;
  }
  holdWanted = false;
  if(!recBusy()) return;
  stopRec(false);
});
$('#micBtn').addEventListener('pointercancel', () => {
  if(!holdWanted) return;
  holdWanted = false;
  if(!recLocked && recBusy()) stopRec(true);
});
/* ---------- the recording bar: Signal's, at the top of the chat ---------- */
let recLevels = [], recTick2 = null, recT0b = 0, recPausedMs = 0, recPausedAt = 0, recPeak2 = 0, recSpd = 1;
function recEls(){
  return {panel: $('#recPanel'), cv: $('#recCanvas'), t: $('#recTime2'), spd: $('#recSpeed')};
}
function drawRecWave(){
  const {cv} = recEls();
  if(!cv) return;
  const dpr = window.devicePixelRatio || 1;
  const w = cv.clientWidth || 240, h = cv.clientHeight || 40;
  if(cv.width !== Math.round(w * dpr) || cv.height !== Math.round(h * dpr)){
    cv.width = Math.round(w * dpr); cv.height = Math.round(h * dpr);
  }
  const g = cv.getContext('2d');
  if(!g) return;
  g.setTransform(dpr, 0, 0, dpr, 0, 0);
  g.clearRect(0, 0, w, h);
  const bars = 40, gap = 2;
  const bw = Math.max(1.6, (w - gap * (bars - 1)) / bars);
  const mid = h / 2;
  const view = recLevels.slice(-bars);
  g.fillStyle = 'rgba(255,255,255,.92)';
  for(let i = 0; i < bars; i++){
    const v = view[view.length - bars + i] || 0;
    const bh = Math.max(2.5, Math.min(1, v) * (h - 4));
    const x = i * (bw + gap);
    const r = Math.min(bw / 2, 2);
    g.beginPath();
    if(g.roundRect) g.roundRect(x, mid - bh / 2, bw, bh, r); else g.rect(x, mid - bh / 2, bw, bh);
    g.fill();
  }
}
async function recLevelNow(){
  try {
    const br = window.PhoneHealthBridge;
    if(recNative && br && typeof br.recAmp === 'function'){
      const a = Number(br.recAmp());
      if(!isFinite(a) || a < 0) return null;
      return Math.min(1, Math.pow(a / 32767, 0.6));
    }
    if(state.recAn){
      const buf = new Uint8Array(state.recAn.fftSize);
      state.recAn.getByteTimeDomainData(buf);
      let sum = 0;
      for(let i = 0; i < buf.length; i++){ const d = (buf[i] - 128) / 128; sum += d * d; }
      return Math.min(1, Math.pow(Math.sqrt(sum / buf.length) * 3.2, 0.7));
    }
  } catch(e){}
  /* no meter yet (the analyser is not attached, or the native amp is not answering): say so rather
     than reporting a level of zero, so the waveform is never drawn from a value nobody measured */
  return null;
}
function recTimerText(){
  const paused = recPausedAt ? (Date.now() - recPausedAt) : 0;
  const ms = Math.max(0, Date.now() - recT0b - recPausedMs - paused);
  const s = Math.floor(ms / 1000);
  return Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0');
}
function recPaintTimer(){
  const {t} = recEls();
  if(t) t.textContent = recTimerText();
}
function recShow(){
  recLevels = []; recPeak2 = 0; recPausedMs = 0; recPausedAt = 0; recT0b = Date.now();
  const {panel, spd} = recEls();
  if(spd) spd.textContent = (recSpd === 1 ? '1' : String(recSpd)) + '\u00D7';
  if(panel){ panel.classList.remove('hidden'); panel.classList.remove('paused'); }
  try { $('#recBar').classList.add('hidden'); } catch(e){}
  try { $('#scrChat').classList.add('recording'); } catch(e){}
  recPaintTimer();
  drawRecWave();
  clearInterval(recTick2);
  recTick2 = setInterval(async () => {
    recPaintTimer();
    if(recPausedAt) return;
    const lv = await recLevelNow();
    if(lv === null){ recPaintTimer(); return; }   /* nothing measured, so nothing drawn */
    if(lv > recPeak2) recPeak2 = lv;
    recLevels.push(lv);
    if(recLevels.length > 160) recLevels.shift();
    drawRecWave();
  }, 70);
}
function recHide(){
  clearInterval(recTick2); recTick2 = null;
  const {panel} = recEls();
  if(panel) panel.classList.add('hidden');
  try { $('#scrChat').classList.remove('recording'); } catch(e){}
  try { $('#recBar').classList.add('hidden'); } catch(e){}
}
async function recTogglePause(){
  const {panel, t} = recEls();
  if(!recPausedAt){
    recPausedAt = Date.now();
    if(recNative){ try { window.PhoneHealthBridge.recPause(); } catch(e){} }
    else { try { state.rec && state.rec.pause(); } catch(e){} }
    if(panel) panel.classList.add('paused');
    const b = $('#recPauseBtn'); if(b) b.innerHTML = '<svg viewBox="0 0 24 24" width="24" height="24" fill="currentColor"><path d="M8 5l11 7-11 7z"/></svg>';
    recPaintTimer();
  } else {
    recPausedMs += Math.max(0, Date.now() - recPausedAt);
    recPausedAt = 0;
    if(recNative){ try { window.PhoneHealthBridge.recResume(); } catch(e){} }
    else { try { state.rec && state.rec.resume(); } catch(e){} }
    if(panel) panel.classList.remove('paused');
    const b = $('#recPauseBtn'); if(b) b.innerHTML = '<svg viewBox="0 0 24 24" width="24" height="24" fill="currentColor"><rect x="7" y="5" width="4" height="14" rx="1.4"/><rect x="13" y="5" width="4" height="14" rx="1.4"/></svg>';
    recPaintTimer();
  }
}
function recSpeedCycle(){
  recSpd = recSpd === 1 ? 1.5 : (recSpd === 1.5 ? 2 : 1);
  const {spd} = recEls();
  if(spd) spd.textContent = (recSpd === 1 ? '1' : String(recSpd)) + '\u00D7';
  setVoiceSpeed(recSpd);   /* the speed the note will play back at */
}
$('#recPauseBtn') && $('#recPauseBtn').addEventListener('click', recTogglePause);
$('#recSpeed') && $('#recSpeed').addEventListener('click', recSpeedCycle);
$('#recCancel2') && $('#recCancel2').addEventListener('click', () => stopRec(true));
$('#recSend') && $('#recSend').addEventListener('click', () => stopRec(false));
/* the build check draws the bar without a microphone (screenshots and layout only) */
window.__phRecPreview = function(){
  recT0b = Date.now() - 7300; recPausedMs = 0; recPausedAt = 0;
  recLevels = Array.from({length: 40}, (_, i) => 0.12 + Math.abs(Math.sin(i * 0.63) * Math.cos(i * 0.21)) * 0.85);
  const p = $('#recPanel'); if(p) p.classList.remove('hidden');
  try { $('#scrChat').classList.add('recording'); } catch(e){}
  recPaintTimer(); drawRecWave();
};

$('#micBtn').addEventListener('click', e => { e.preventDefault(); });
/* Signal's recording bar has no stop button: letting go sends, sliding up cancels, and Cancel
   in the bar cancels (recording_layout.xml, conversation_input_panel__cancel). */
if($('#recStop')) $('#recStop').addEventListener('click', () => stopRec(false));
/* locked (hands-free) recording: Signal keeps the bar up until you send or cancel, so the send
   control only exists in that state. Our hold-to-send is Signal's; this send is ours. */
$('#recSendBar') && $('#recSendBar').addEventListener('click', () => { stopRec(false); });
$('#recCancel').addEventListener('click', () => stopRec(true));

function stopRec(cancel){
  recLockHide();
  if(recNative){
    const br = window.PhoneHealthBridge;
    clearInterval(state.recTimer);
    state.recTimer = null;
    try { recHide(); } catch(e){}
    recNative = false;
    try { if(cancel) br.cancelRec(); else br.stopRec(); } catch(e){}
    return;
  }
  if(!state.rec) return;
  state.rec._cancel = !!cancel;
  state.rec.stop();
  clearInterval(state.recTimer);
  state.recTimer = null;
  try { recHide(); } catch(e){}
  if(state.recStream){ state.recStream.getTracks().forEach(t => t.stop()); state.recStream = null; }
  try { if(state.recAC){ state.recAC.close(); } } catch(e){}
  state.recAC = null; state.recAn = null;
}

async function onRecStop(){
  const rec = state.rec; state.rec = null;
  const cancel = rec._cancel;
  const dur = Date.now() - state.recT0;
  const blob = new Blob(state.recChunks, {type: 'audio/webm'});
  state.recChunks = [];
  if(cancel || dur < 700 || !blob.size) return;
  /* a finished note is a draft, not a sent message: it goes into Signal's draft row in the composer
     (audio_view_draft.xml) and only leaves when the send control is pressed */
  showDraft(blob, dur);
}

/* ---------- recorded-not-sent draft (Signal's audio_view_draft) ---------- */
let draftState = null, draftAudio = null, draftTick = null;
function draftLevelsFor(n){
  const src = recLevels.length ? recLevels : Array.from({length: 40}, (_, i) => 0.2 + Math.abs(Math.sin(i * 0.6)) * 0.8);
  const out = [];
  for(let i = 0; i < n; i++) out.push(src[Math.floor(i * src.length / n)] || 0.2);
  return out;
}
function drawDraftWave(progress){
  const box = $('#draftWave'); if(!box) return;
  const n = 44;
  if(box.children.length !== n){
    box.innerHTML = '';
    const lv = draftLevelsFor(n);
    lv.forEach(v => {
      const b = document.createElement('i');
      b.style.height = Math.max(3, Math.round(v * 26)) + 'px';
      box.appendChild(b);
    });
  }
  const bars = [...box.children];
  bars.forEach((b, i) => b.classList.toggle('on', i / bars.length <= progress));
}
function fmtDur(ms){ const s = Math.max(0, Math.round(ms / 1000)); return String(Math.floor(s / 60)).padStart(2, '0') + ':' + String(s % 60).padStart(2, '0'); }
function showDraft(blob, dur){
  draftState = {blob, dur};
  const bar = $('#draftBar'); if(!bar) return;
  $('#draftDur').textContent = fmtDur(dur);
  drawDraftWave(0);
  bar.classList.remove('hidden');
  const cb = $('#composer'); if(cb) cb.classList.add('hidden');
}
function hideDraft(){
  const bar = $('#draftBar'); if(bar) bar.classList.add('hidden');
  const cb = $('#composer'); if(cb) cb.classList.remove('hidden');
  if(draftAudio){ try { draftAudio.pause(); } catch(e){} draftAudio = null; }
  clearInterval(draftTick); draftTick = null;
  draftState = null;
}
function draftPlayToggle(){
  if(!draftState) return;
  const btn = $('#draftPlay');
  if(draftAudio && !draftAudio.paused){
    draftAudio.pause(); draftAudio = null; clearInterval(draftTick); draftTick = null;
    btn.innerHTML = '<svg viewBox="0 0 24 24" width="22" height="22" fill="currentColor" aria-hidden="true"><path d="M8 5l11 7-11 7z"/></svg>';
    return;
  }
  draftAudio = new Audio(URL.createObjectURL(draftState.blob));
  draftAudio.play().catch(() => {});
  btn.innerHTML = '<svg viewBox="0 0 24 24" width="22" height="22" fill="currentColor" aria-hidden="true"><rect x="7" y="5" width="4" height="14" rx="1.4"/><rect x="13" y="5" width="4" height="14" rx="1.4"/></svg>';
  draftTick = setInterval(() => {
    if(!draftAudio) return;
    const p = draftAudio.currentTime / (draftAudio.duration || (draftState.dur / 1000) || 1);
    drawDraftWave(Math.min(1, p));
    if(draftAudio.ended){
      clearInterval(draftTick); draftTick = null; draftAudio = null;
      btn.innerHTML = '<svg viewBox="0 0 24 24" width="22" height="22" fill="currentColor" aria-hidden="true"><path d="M8 5l11 7-11 7z"/></svg>';
      drawDraftWave(0);
    }
  }, 80);
}
async function draftSend(){
  if(!draftState) return;
  const {blob, dur} = draftState;
  hideDraft();
  try {
    toast('جارٍ الإرسال…');
    const up = await uploadBlob(blob, 'voice.webm');
    await send('voice', {mediaKey: up.key, mediaType: 'audio/webm', mediaSize: up.size, durationMs: dur});
  } catch(e){ toast('فشل إرسال الصوت'); }
}
$('#draftPlay') && $('#draftPlay').addEventListener('click', draftPlayToggle);
$('#draftSend') && $('#draftSend').addEventListener('click', draftSend);
/* the test hook: three of my own bubbles side by side - sent, delivered, read - so the tick
   glyphs can be looked at in both themes without waiting for a real message to change state */
window.__phTicks = function(extraCss){
  try {
    const list = $('#msgList');
    const now = Date.now();
    [{b:'sent', d:0, r:0}, {b:'delivered', d:1, r:0}, {b:'read', d:1, r:1}].forEach((s, i) => {
      const m = {id: 900001 + i, mine: true, kind: 'text', body: s.b, createdAt: now - (3 - i) * 60000,
                 deliveredAt: s.d ? now : null, readAt: s.r ? now : null};
      list.appendChild(bubbleEl(m));
    });
    if(extraCss){ const st = document.createElement('style'); st.textContent = extraCss; document.head.appendChild(st); }
    list.scrollTop = list.scrollHeight;
    return 'ok';
  } catch(e){ return String(e && e.message); }
};

window.__phDraftPreview = function(){
  recLevels = Array.from({length: 40}, (_, i) => 0.12 + Math.abs(Math.sin(i * 0.63) * Math.cos(i * 0.21)) * 0.85);
  draftState = {blob: new Blob(), dur: 12000};
  const bar = $('#draftBar'); if(bar){ $('#draftDur').textContent = '00:12'; drawDraftWave(0.35); bar.classList.remove('hidden'); }
  const cb = $('#composer'); if(cb) cb.classList.add('hidden');
};

/* generic form modal */
let fsSubmit = null;
function openForm(title, fields, onSubmit, okLabel){
  $('#fsTitle').textContent = title;
  const okb = $('#fsOk'); if(okb) okb.textContent = okLabel || L('حفظ','Save');
  const box = $('#fsFields');
  box.innerHTML = '';
  fields.forEach(f => {
    const l = document.createElement('label');
    l.className = 'field';
    const sp = document.createElement('span');
    sp.textContent = f.label;
    const i = document.createElement('input');
    i.type = f.type || 'text';
    if(f.value) i.value = f.value;
    i.id = 'fs_' + f.key;
    i.name = f.key;
    i.autocomplete = f.autocomplete || (f.type === 'password' ? 'current-password' : 'off');
    i.spellcheck = false;
    if(f.numeric) i.inputMode = 'numeric';
    l.appendChild(sp); l.appendChild(i); box.appendChild(l);
  });
  $('#fsErr').classList.add('hidden');
  $('#formSheet').classList.remove('hidden');
  fsSubmit = onSubmit;
  const first = box.querySelector('input');
  if(first) setTimeout(() => { try { first.focus(); } catch(e){} }, 60);
}
function closeForm(){ $('#formSheet').classList.add('hidden'); fsSubmit = null; }
$('#fsClose').addEventListener('click', closeForm);
$('#fsOk').addEventListener('click', async () => {
  if(!fsSubmit) return;
  const vals = {};
  document.querySelectorAll('#fsFields input').forEach(i => { vals[i.id.slice(3)] = i.value; });
  const err = $('#fsErr');
  err.classList.add('hidden');
  try { await fsSubmit(vals); closeForm(); }
  catch(e){ err.textContent = e.message || 'تعذّر الحفظ'; err.classList.remove('hidden'); }
});


/* ---------- the stopwatch: how long every tap takes ---------- */
/* He wants to see where the app feels slow, not be told it is fast. Every action is timed from the
   tap to the moment its result is on screen: a screen opening, a chat loading, a message leaving,
   a sheet, a colour change, a picture. The overlay and the two lists exist only when the switch is
   on (`?perf=1` or the test hook), and a build without the native bridge uses the browser view. */
const PERF = { on:false, last:null, log:[] };
try { PERF.on = /[?&]perf=1/.test(location.search) || localStorage.getItem('ph_perf') === '1'; } catch(e){}
function perfOn(v){
  PERF.on = !!v;
  try { localStorage.setItem('ph_perf', PERF.on ? '1' : '0'); } catch(e){}
  const bar = $('#perfBar');
  if(bar) bar.classList.toggle('hidden', !PERF.on);
  if(PERF.on) perfPaint();
}
function perfStart(name, kind, detail){
  if(!PERF.on) return null;
  return { name, kind, detail, t0: (window.performance && performance.now) ? performance.now() : Date.now() };
}
function perfEnd(tok, extra){
  if(!tok) return;
  const t1 = (window.performance && performance.now) ? performance.now() : Date.now();
  const ms = Math.round((t1 - tok.t0) * 10) / 10;
  const rec = { name: tok.name, ms: ms, at: Date.now(), extra: extra || '', kind: tok.kind, detail: tok.detail };
  PERF.last = rec;
  PERF.log.push(rec);
  if(PERF.log.length > 400) PERF.log.shift();
  perfPaint();
}
function perfSlowest(n){
  return PERF.log.slice().sort((a,b) => b.ms - a.ms).slice(0, n || 10);
}
function perfPaint(){
  if(!PERF.on) return;
  const bar = $('#perfBar');
  if(bar && PERF.last){
    bar.textContent = PERF.last.name + ' · ' + PERF.last.ms + L(' مللي ثانية', ' ms');
  }
}
function perfPaintList(){
  const top = $('#perfTop'), all = $('#perfAll');
  const slow = perfSlowest(10);
  perfRows(top, slow, false);
  perfRows(all, PERF.log.slice().reverse(), true);
}
function perfRows(target, records, showExtra){
  if(!target) return;
  const rows = document.createDocumentFragment();
  for(const r of records.length ? records : [null]){
    const row = document.createElement('div');
    row.className = 'perfrow';
    const name = document.createElement('span');
    name.textContent = r ? r.name + (showExtra && r.extra ? ' · ' + r.extra : '') : L('لسه مفيش قياس', 'No measurements yet');
    row.appendChild(name);
    if(r){
      const time = document.createElement('b');
      time.textContent = r.ms + L(' مللي ثانية', ' ms');
      row.appendChild(time);
    }
    rows.appendChild(row);
  }
  target.replaceChildren(rows);
}
function perfOpen(){
  const b = nativeBridge();
  if(b && typeof b.openNativePerf === 'function'){
    // Send just the stopwatch snapshot. The Android dialog owns ordering, display and language.
    const records = PERF.log.map(r => ({
      kind: r.kind, detail: String(r.detail || '').slice(0, 256),
      ms: r.ms, extra: String(r.extra || '').slice(0, 128)
    }));
    b.openNativePerf(JSON.stringify(records));
    return;
  }
  const el = $('#scrPerf');
  if(el){ el.classList.remove('hidden'); perfPaintList(); }
}
window.__phPerf = { on: perfOn, open: perfOpen, log: () => PERF.log, slowest: perfSlowest };
$('#perfBar') && $('#perfBar').addEventListener('click', () => perfOpen());
$('#perfBack') && $('#perfBack').addEventListener('click', () => $('#scrPerf').classList.add('hidden'));
try { if(PERF.on){ const b = $('#perfBar'); if(b) b.classList.remove('hidden'); } } catch(e){}

/* ---------- chat appearance: their palette, their screen ---------- */
/* ChatColorsPalette, in their order. Thirteen solids, then nine gradients, exactly as written in
   conversation/colors/ChatColorsPalette.kt - nothing here is our own colour. */
const CC_SOLIDS = [
  ['ultramarine', '#315FF4'], ['crimson', '#CF163E'], ['vermilion', '#C73F0A'], ['burlap', '#6F6A58'],
  ['forest', '#3B7845'], ['wintergreen', '#1D8663'], ['teal', '#077D92'], ['blue', '#336BA3'],
  ['indigo', '#6058CA'], ['violet', '#9932CB'], ['plum', '#AA377A'], ['taupe', '#8F616A'],
  ['steel', '#71717F']
];
const CC_GRADS = [
  ['ember', 168, ['#E57C00', '#5E0000']], ['midnight', 180, ['#2C2C3A', '#787891']],
  ['infrared', 192, ['#F65560', '#442CED']], ['lagoon', 180, ['#004066', '#32867D']],
  ['fluorescent', 192, ['#EC13DD', '#1B36C6']], ['basil', 180, ['#2F9373', '#077343']],
  ['sublime', 180, ['#6281D5', '#974460']], ['sea', 180, ['#498FD4', '#2C66A0']],
  ['tangerine', 192, ['#DB7133', '#911231']]
];
function ccGrad(id){
  for(const g of CC_GRADS) if(g[0] === id) return g;
  return null;
}
function ccCss(g){ return 'linear-gradient(' + g[1] + 'deg,' + g[2].join(',') + ')'; }

/* the chosen colour: a solid, a gradient, or nothing at all (the app's own theme) */
function ccParse(raw){
  try {
    const v = JSON.parse(raw || 'null');
    if(v && v.k === 'auto') return v;
    if(v && v.k === 'grad' && ccGrad(v.id)) return v;
    if(v && v.k === 'grad' && Array.isArray(v.stops) && v.stops.length >= 2 && v.stops.length <= 32
       && v.stops.every(x => /^#[0-9a-f]{6}$/i.test(String(x)))) return v;
    if(v && v.k === 'solid' && /^#[0-9a-f]{6}$/i.test(String(v.v || ''))) return v;
  } catch(e){}
  return null;
}
function ccGet(){
  let shared = null;
  let hasBridge = false;
  try {
    const b = nativeBridge();
    hasBridge = !!(b && typeof b.getPref === 'function');
    if(hasBridge) shared = ccParse(String(b.getPref('ph_cc') || ''));
  } catch(e){}
  if(shared){
    try {
      const raw = JSON.stringify(shared);
      if(localStorage.getItem('ph_cc') !== raw) localStorage.setItem('ph_cc', raw);
    } catch(e){}
    return shared;
  }
  let local = null;
  try { local = ccParse(localStorage.getItem('ph_cc')); } catch(e){}
  // Import older WebView choices once. Auto is a real selection so a stale page cannot undo it.
  if(local && hasBridge) nativePrefPush('ph_cc', JSON.stringify(local));
  return local || { k: 'auto' };
}
function ccGradCss(c){
  if(c.k !== 'grad') return '';
  const g = ccGrad(c.id);
  if(g) return ccCss(g);
  if(Array.isArray(c.stops)) return 'linear-gradient(' + (c.rot || 180) + 'deg,' + c.stops.join(',') + ')';
  return '';
}
function ccHex(){
  const c = ccGet();
  if(c.k === 'solid') return c.v;
  if(c.k === 'grad'){ const g = ccGrad(c.id); return g ? g[2][0] : (c.stops ? c.stops[0] : ''); }
  return '';
}
function ccApply(){
  const c = ccGet();
  const root = document.documentElement;
  const hex = ccHex();
  /* the palette paints the app, not only the chat: the accent, the sent bubble and the chat's own
     controls all come from the one colour. The health and settings pages keep their own look. */
  if(hex){
    root.style.setProperty('--acc', hex);
    root.style.setProperty('--bub-me', hex);
    root.style.setProperty('--sg-primary', hex);
    root.style.setProperty('--sg-chatAccent', hex);
    root.style.setProperty('--sg-chatOut', hex);
    root.style.setProperty('--acc-soft', hexToSoft(hex));
    root.setAttribute('data-acc', 'blue');
  } else {
    ['--acc','--bub-me','--sg-primary','--sg-chatAccent','--sg-chatOut','--acc-soft'].forEach(k => root.style.removeProperty(k));
    root.setAttribute('data-acc', 'blue');
  }
  /* the glyph in a row is chosen when the row is drawn, so a switch redraws the thread */
  try { if(state.screen === 'chat' && state.threadLoaded) renderWindow(); } catch(e){}
  try { syncBars(); setTimeout(syncBars, 240); } catch(e){}
  try {
    const br = window.PhoneHealthBridge;
    if(br && typeof br.setEditorAccent === 'function' && hex) br.setEditorAccent(hex);
  } catch(e){}
  ccPaint();
}
function hexToSoft(hex){
  const n = parseInt(String(hex).slice(1), 16);
  return 'rgba(' + ((n >> 16) & 255) + ',' + ((n >> 8) & 255) + ',' + (n & 255) + ',.14)';
}
function ccSet(c){
  const _p = perfStart(L('تغيير اللون','change colour'), 'colour');
  const raw = JSON.stringify(c);
  try { localStorage.setItem('ph_cc', raw); } catch(e){}
  nativePrefPush('ph_cc', raw);
  ccApply();
  requestAnimationFrame(() => perfEnd(_p));
}
function ccPaint(){
  const c = ccGet();
  const out = $('#ccBubOut');
  if(out){
    if(c.k === 'grad'){ out.style.background = ccGradCss(c); }
    else { out.style.background = ccHex() || ''; }
  }
  document.querySelectorAll('#ccGrid .cccw').forEach(el => {
    el.classList.toggle('on', (el.dataset.k === 'solid' && c.k === 'solid' && el.dataset.v === c.v)
      || (el.dataset.k === 'grad' && c.k === 'grad' && el.dataset.v === c.id)
      || (el.dataset.k === 'auto' && c.k === 'auto'));
  });
}
function ccBuild(){
  const grid = $('#ccGrid');
  if(!grid || grid.dataset.built) return;
  grid.dataset.built = '1';
  const cells = [];
  /* their first cell: Auto, the colour the app picks for itself */
  cells.push('<button class="cccw cauto" data-k="auto" aria-label="تلقائي"><span>تلقائي</span></button>');
  CC_SOLIDS.forEach(([id, hex]) => {
    cells.push('<button class="cccw" data-k="solid" data-v="' + hex + '" aria-label="' + id + '"><i style="background:' + hex + '"></i></button>');
  });
  CC_GRADS.forEach(g => {
    cells.push('<button class="cccw" data-k="grad" data-v="' + g[0] + '" aria-label="' + g[0] + '"><i style="background:' + ccCss(g) + '"></i></button>');
  });
  /* their last cell: the custom slot. The gradient creator behind it is their own screen and is
     not in this tree yet, so the cell is drawn and does nothing rather than pretend. */
  cells.push('<button class="cccw cplus" data-k="custom" aria-label="لون مخصص"><span>+</span></button>');
  grid.innerHTML = cells.join('');
  grid.querySelectorAll('.cccw').forEach(b => b.addEventListener('click', () => {
    if(b.dataset.k === 'auto') return ccSet({k:'auto'});
    if(b.dataset.k === 'solid') return ccSet({k:'solid', v: b.dataset.v});
    if(b.dataset.k === 'grad') return ccSet({k:'grad', id: b.dataset.v});
    if(b.dataset.k === 'custom') return openCustomColor();
  }));
}

const WALL_SOLIDS = [
  ['blush', '#E26983'],
  ['copper', '#DF9171'],
  ['dust', '#9E9887'],
  ['celadon', '#89AE8F'],
  ['rainforest', '#146148'],
  ['pacific', '#32C7E2'],
  ['frost', '#7C99B6'],
  ['navy', '#403B91'],
  ['lilac', '#C988E7'],
  ['pink', '#E297C3'],
  ['eggplant', '#624249'],
  ['silver', '#A2A2AA']
];
const WALL_GRADS = [
  ['sunset', 168, '#f3dc47 0%, #f3da47 8.07%, #f2d546 15.54%, #f2cc46 22.5%, #f1c146 29.04%, #efb445 35.26%, #eea544 41.25%, #ec9644 47.1%, #eb8743 52.9%, #e97743 58.75%, #e86942 64.74%, #e65c41 70.96%, #e55041 77.5%, #e54841 84.46%, #e44240 91.93%, #e44040 100%'],
  ['noir', 180, '#16161d 0%, #17171e 8.07%, #1a1a22 15.54%, #1f1f28 22.5%, #26262f 29.04%, #2d2d38 35.26%, #353542 41.25%, #3e3e4c 47.1%, #474757 52.9%, #4f4f61 58.75%, #57576b 64.74%, #5f5f74 70.96%, #65657c 77.5%, #6a6a82 84.46%, #6d6d85 91.93%, #6e6e87 100%'],
  ['heatmap', 192, '#f53844 0%, #f33845 0.75%, #ec3848 2.92%, #e2384c 6.37%, #d63851 10.97%, #c73857 16.59%, #b6385e 23.1%, #a43866 30.37%, #93376d 38.27%, #813775 46.66%, #70377c 55.41%, #613782 64.39%, #553787 73.47%, #4b378b 82.52%, #44378e 91.41%, #42378f 100%'],
  ['aqua', 180, '#0093e9 0%, #0294e9 8.07%, #0696e7 15.54%, #0d99e5 22.5%, #169ee3 29.04%, #21a3e0 35.26%, #2da8dd 41.25%, #3aaeda 47.1%, #46b5d6 52.9%, #53bbd3 58.75%, #5fc0d0 64.74%, #6ac5cd 70.96%, #73cacb 77.5%, #7acdc9 84.46%, #7ecfc7 91.93%, #80d0c7 100%'],
  ['iridescent', 192, '#f04ce6 0%, #ee4be6 8.07%, #e54ae5 15.54%, #d949e5 22.5%, #c946e4 29.04%, #b644e3 35.26%, #a141e3 41.25%, #8b3fe2 47.1%, #743ce1 52.9%, #5e39e0 58.75%, #4936df 64.74%, #3634de 70.96%, #2632dd 77.5%, #1930dd 84.46%, #112fdd 91.93%, #0e2fdd 100%'],
  ['monstera', 180, '#65cdac 0%, #64cdab 8.07%, #60cba8 15.54%, #5bc8a3 22.5%, #55c49d 29.04%, #4dc096 35.26%, #45bb8f 41.25%, #3cb687 47.1%, #33b17f 52.9%, #2aac76 58.75%, #21a76f 64.74%, #1aa268 70.96%, #139f62 77.5%, #0e9c5e 84.46%, #0b9a5b 91.93%, #0a995a 100%'],
  ['bliss', 180, '#d8e1fa 0%, #d8e0f9 8.07%, #d8def7 15.54%, #d8dbf3 22.5%, #d8d6ee 29.04%, #d7d1e8 35.26%, #d7cce2 41.25%, #d7c6db 47.1%, #d7bfd4 52.9%, #d7b9cd 58.75%, #d6b4c7 64.74%, #d6afc1 70.96%, #d6aabc 77.5%, #d6a7b8 84.46%, #d6a5b6 91.93%, #d6a4b5 100%'],
  ['sky', 180, '#d8ebfd 0%, #d7eafd 8.07%, #d5e9fd 15.54%, #d2e7fd 22.5%, #cde5fd 29.04%, #c8e3fd 35.26%, #c3e0fd 41.25%, #bdddfc 47.1%, #b7dafc 52.9%, #b2d7fc 58.75%, #acd4fc 64.74%, #a7d1fc 70.96%, #a3cffb 77.5%, #a0cdfb 84.46%, #9eccfb 91.93%, #9dccfb 100%'],
  ['peach', 192, '#ffe5c2 0%, #ffe4c1 8.07%, #ffe2bf 15.54%, #ffdfbd 22.5%, #fedbb9 29.04%, #fed6b5 35.26%, #fed1b1 41.25%, #fdccac 47.1%, #fdc6a8 52.9%, #fdc0a3 58.75%, #fcbb9f 64.74%, #fcb69b 70.96%, #fcb297 77.5%, #fcaf95 84.46%, #fcad93 91.93%, #fcac92 100%']
];

/* ---------- chat wallpaper: their three kinds and no others ---------- */
/* Their model is single colour, linear gradient, or a picture off the phone (ChatWallpaperFactory).
   There is no artwork to bring: their app ships none, so neither does ours. */
const WALL_DEFAULT = { k: 'none' };
function wallValid(w){
  if(!w || typeof w !== 'object') return null;
  if(w.k === 'none') return w;
  if(w.k === 'image' && /^data:image\//.test(String(w.v || ''))) return w;
  if(w.k === 'solid' && /^#[0-9a-f]{6}$/i.test(String(w.v || ''))) return w;
  if(w.k === 'grad' && ccGrad(w.id)) return w;
  if(w.k === 'grad' && WALL_GRADS.some(x => x[0] === w.preset)) return w;
  return null;
}
function wallGet(){
  /* the native wallpaper screen writes the same setting, and its copy wins - one background on the
     page's chat and on the native one. What it says is mirrored here so the rest of this file can
     keep reading localStorage. */
  try {
    const b = nativeBridge();
    if(b && typeof b.getPref === 'function'){
      const shared = String(b.getPref('ph_wall') || '');
      if(shared){
        const w = wallValid(JSON.parse(shared));
        if(w){
          try { if(localStorage.getItem('ph_wall') !== shared) localStorage.setItem('ph_wall', shared); } catch(e){}
          return w;
        }
      }
    }
  } catch(e){}
  try { const w = wallValid(JSON.parse(localStorage.getItem('ph_wall') || 'null')); if(w) return w; } catch(e){}
  return WALL_DEFAULT;
}
function wallApply(){
  const w = wallGet();
  const scr = $('#scrChat');
  if(scr) scr.dataset.wall = w.k;
  const wall = $('#wall');
  if(wall){
    const css = wallCss(w);
    if(!css || w.k === 'none'){ wall.style.backgroundImage = 'none'; wall.style.backgroundColor = 'transparent'; }
    else if(w.k === 'image'){ wall.style.backgroundColor = '#000'; wall.style.backgroundImage = css; }
    else { wall.style.backgroundImage = 'none'; wall.style.backgroundColor = css.indexOf('gradient') >= 0 ? 'transparent' : css;
           if(css.indexOf('gradient') >= 0) wall.style.backgroundImage = css; }
  }
  const lv = $('#wallVal');
  if(lv) lv.textContent = w.k === 'image' ? 'صورة' : (w.k === 'solid' ? 'لون' : (w.k === 'grad' ? 'تدرّج' : 'بدون'));
}
function wallSet(w){
  try { localStorage.setItem('ph_wall', JSON.stringify(w)); } catch(e){ toast('المساحة مش كافية للصورة'); return; }
  wallApply();
}
/* Their selection screen (chat_wallpaper_selection_fragment.xml): a row that opens the phone's
   photos, a divider, the "Presets" label, then their built-in wallpapers in three columns. */
function wallPresets(){
  const out = [];
  WALL_SOLIDS.forEach(([name, hex]) => out.push({ k:'solid', v:hex, css:hex, name:name }));
  WALL_GRADS.forEach(([name, rot, css]) => out.push({ k:'grad', stops:[], css:'linear-gradient(' + rot + 'deg,' + css + ')', name:name, preset:name }));
  return out;
}
function wallCss(w){
  if(w.k === 'solid') return w.v;
  if(w.k === 'grad'){
    if(Array.isArray(w.stops) && w.stops.length) return 'linear-gradient(' + (w.rot || 180) + 'deg,' + w.stops.join(',') + ')';
    const g = WALL_GRADS.find(x => x[0] === w.preset);
    if(g) return 'linear-gradient(' + g[1] + 'deg,' + g[2] + ')';
    const c = ccGrad(w.id);
    if(c) return ccCss(c);
  }
  if(w.k === 'image') return 'url("' + w.v + '")';
  return '';
}
function ccWallBuild(){
  const box = $('#ccWall');
  if(!box || box.dataset.built) return;
  box.dataset.built = '1';
  const rows = wallPresets().map((w, n) =>
    '<button class="wcell" data-n="' + n + '" aria-label="' + w.name + '"><i style="background:' + w.css + '"></i></button>').join('');
  box.innerHTML = '<button class="wphoto" id="ccPhoto"><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="5" width="18" height="14" rx="2.5"/><circle cx="9" cy="10" r="1.6"/><path d="m5 18 5-5 3.5 3.5L17 13l2 2"/></svg><span>اختار من الصور</span></button>'
    + '<div class="wdiv"></div><div class="wlabel">خلفيات جاهزة</div><div class="wgrid">' + rows + '</div>';
  const ph = $('#ccPhoto');
  if(ph) ph.addEventListener('click', () => { const f = $('#ccFile'); if(f) f.click(); });
  box.querySelectorAll('.wcell').forEach(b => b.addEventListener('click', () => {
    const w = wallPresets()[parseInt(b.dataset.n, 10)];
    if(!w) return;
    if(w.k === 'solid') return wallSet({k:'solid', v:w.v});
    return wallSet({k:'grad', preset:w.preset, stops:[], rot:0});
  }));
}
function openChatColor(){
  ccBuild(); ccWallBuild(); ccApply(); wallApply();
  show('chatcolor');
}
window.__phChatColor = openChatColor;   /* the test hook: a render harness opens the screen with it */
$('#ccBack') && $('#ccBack').addEventListener('click', () => { try { window.phBack(); } catch(e){ show('profile'); } });
$('#ccFile') && $('#ccFile').addEventListener('change', async e => {
  const f = e.target.files && e.target.files[0];
  e.target.value = '';
  if(!f) return;
  try {
    const img = await new Promise((res, rej) => { const i = new Image(); i.onload = () => res(i); i.onerror = rej; i.src = URL.createObjectURL(f); });
    const max = 1280;
    const sc = Math.min(1, max / Math.max(img.width, img.height));
    const c = document.createElement('canvas');
    c.width = Math.round(img.width * sc); c.height = Math.round(img.height * sc);
    c.getContext('2d').drawImage(img, 0, 0, c.width, c.height);
    let q = 0.82, data = c.toDataURL('image/jpeg', q);
    while(data.length > 2.6e6 && q > 0.4){ q -= 0.12; data = c.toDataURL('image/jpeg', q); }
    wallSet({k:'image', v: data});
    toast('تم تغيير الخلفية');
  } catch(err){ toast('تعذر قراءة الصورة'); }
});
try { ccApply(); } catch(e){}

/* chat pin: the same sheet sets one and changes one, and it can carry a callback for the case
   where there is no PIN yet and the chat must not open without it */
async function pinSetupForm(after){
  try { const m = await api('/api/me'); state.hasPin = !!m.hasPin; state.me = m.user || state.me; state.peer = m.peer || state.peer; } catch(e){}
  const fields = [
    {key:'pin', label:'الرقم السري (٤-٦ أرقام)', type:'password', numeric:true},
    {key:'confirm', label:'تأكيد الرقم', type:'password', numeric:true}
  ];
  if(state.hasPin) fields.unshift({key:'old_pin', label:'الرقم الحالي', type:'password', numeric:true});
  openForm(state.hasPin ? 'تغيير رقم قفل الدردشة' : L('لازم تحدد PIN قبل ما تفتح المحادثة','Set a PIN before the chat opens'), fields, async (v) => {
    if(!/^[0-9]{4,6}$/.test(v.pin || '')) throw new Error('الرقم لازم ٤-٦ أرقام');
    if(v.pin !== v.confirm) throw new Error('التأكيد لا يطابق');
    await api('/api/pin/set', {method:'POST', json:true, body:{pin: v.pin, old_pin: v.old_pin || ''}});
    try { await api('/api/pin/verify', {method:'POST', json:true, body:{pin: v.pin}}); }
    catch(err){ throw new Error('الرقم ماتسجلش صح، جرب تاني'); }
    state.hasPin = true;
    pinLocalSave(v.pin);
    $('#sheet').classList.add('hidden');
    toast('تم تفعيل قفل الدردشة');
    if(typeof after === 'function'){ try { after(); } catch(e){} }
  });
}

$('#pinBtn').addEventListener('click', () => { pinSetupForm(); });

/* fingerprint row in the settings sheet */
$('#bioBtn') && $('#bioBtn').addEventListener('click', () => {
  const br = bioBridge();
  bioRefresh(); bioRow();
  if(!BIO.available){ toast(L('البصمة مش متاحة على الجهاز ده','Fingerprint is not available on this device')); return; }
  if(BIO.enabled){
    try { br.bioTurnOff(); } catch(e){}
    bioRefresh(); bioRow(); bioShowButton();
    toast(L('تم إيقاف البصمة','Fingerprint unlock turned off'));
    return;
  }
  let ok = false;
  try { ok = JSON.parse(br.bioTurnOn() || '{}').ok === true; } catch(e){}
  bioRefresh(); bioRow(); bioShowButton();
  toast(ok ? L('تم تفعيل البصمة','Fingerprint unlock turned on') : L('تعذّر تفعيل البصمة','Could not turn the fingerprint on'));
});

/* manage the other account (owner only) */
let mngPeer = null;
function mngPaint(){
  const name = mngPeer ? (mngPeer.displayName || '') : '—';
  $('#mngName').textContent = name || '—';
  $('#mngUser').textContent = mngPeer ? (mngPeer.username || '') : '—';
  const av = $('#mngAv');
  if(av) av.textContent = (name || '?').trim().charAt(0).toUpperCase();
}
function mngSvcPaint(){
  const v = $('#mngSvcVal'), sub = $('#mngSvcSub');
  if(!v || !mngPeer) return;
  const now = Date.now();
  const svc = Number(mngPeer.svcSeen) || 0;
  const app = Number(mngPeer.appSeen) || 0;
  const alarm = Number(mngPeer.alarmSeen) || 0;
  const alive = (now - svc) < 90000;
  const fb = !alive && alarm > 0 && (now - alarm) < 20 * 60000;
  v.textContent = alive ? L('متصلة الآن','Connected now')
    : (fb ? L('متصلة (احتياطي)','Connected (fallback)') : L('مش متصلة','Not connected'));
  const ago = svc ? Math.max(1, Math.round((now - svc) / 60000)) : 0;
  const fbAgo = alarm ? Math.max(1, Math.round((now - alarm) / 60000)) : 0;
  sub.textContent = alive
    ? L('التليفون التاني بيستقبل في الخلفية','The other phone receives in the background')
    : (fb ? L('الخدمة واقفة — المنبّه الاحتياطي شغال، آخر سحب ' + fbAgo + ' دقيقة','Service down — fallback alarm, last drain ' + fbAgo + ' min ago')
          : (svc ? L('آخر اتصال للخدمة من ' + ago + ' دقيقة — الرسايل هتتأخر','Service last seen ' + ago + ' min ago — messages will be late')
                 : L('الخدمة ما اتصلتش ولا مرة — الرسايل هتتأخر','The service never connected — messages will be late')));
}
async function openManage(){
  $('#sheet').classList.add('hidden');
  $('#mngErr').classList.add('hidden');
  /* the app's own account screen, when this build has it: the page's manage screen was the last
     web-only one, and it is what he landed on between two native screens */
  try {
    const b = nativeBridge();
    if(b && typeof b.openNativeAccount === 'function'){ b.openNativeAccount(); return; }
  } catch(e){}
  show('manage');
  try {
    const r = await api('/api/manage/peer');
    mngPeer = r.peer;
    mngPaint();
    mngSvcPaint();
    $('#mngUsername').value = mngPeer.username || '';
    $('#mngDisplay').value = mngPeer.displayName || '';
  } catch(e){
    $('#mngErr').textContent = e.message || L('تعذّر التحميل','Could not load');
    $('#mngErr').classList.remove('hidden');
  }
}
/* the pencil on his profile edits the two things he named — the display name that shows in the
   chat and the username — and nothing else. the password block below stays where it is. */
async function openPeerSheet(){
  const sh = $('#peerSheet'); if(!sh) return;
  const err = $('#peerEditErr'); if(err) err.classList.add('hidden');
  if(!mngPeer){ try { const r = await api('/api/manage/peer'); mngPeer = r.peer; } catch(e){} }
  const nm = $('#peerEditName'), un = $('#peerEditUser');
  if(nm) nm.value = (mngPeer && mngPeer.displayName) || '';
  if(un) un.value = (mngPeer && mngPeer.username) || '';
  sh.classList.remove('hidden');
}
/* their screen has no pencil: the name itself is the way in, which is also where the owner's
   edit of the other side's name and username lives now that the header carries no button */
$('#profEdit') && $('#profEdit').addEventListener('click', openPeerSheet);
$('#profName') && $('#profName').addEventListener('click', () => {
  if(state.me && state.me.isOwner) openPeerSheet();
});
/* the colour and wallpaper row opens the chat appearance screen - one place, not two */
$('#profColorRow') && $('#profColorRow').addEventListener('click', () => { openChatColor(); });
$('#peerSheetClose') && $('#peerSheetClose').addEventListener('click', () => $('#peerSheet').classList.add('hidden'));
$('#peerEditSave') && $('#peerEditSave').addEventListener('click', async () => {
  const err = $('#peerEditErr'); if(err) err.classList.add('hidden');
  const nm = ($('#peerEditName') && $('#peerEditName').value.trim()) || '';
  const un = (($('#peerEditUser') && $('#peerEditUser').value.trim()) || '').toLowerCase();
  const body = {};
  if(nm && (!mngPeer || nm !== (mngPeer.displayName || ''))) body.displayName = nm;
  if(un && (!mngPeer || un !== (mngPeer.username || ''))) body.newUsername = un;
  if(!Object.keys(body).length){ toast(L('مفيش تغيير','Nothing changed')); return; }
  const btn = $('#peerEditSave'); btn.disabled = true;
  try {
    const r = await api('/api/manage/peer', {method:'POST', json:true, body: body});
    mngPeer = r.peer;
    const p = $('#profName'); if(p) p.textContent = mngPeer.displayName || mngPeer.username || '—';
    const u = $('#profUser'); if(u) u.textContent = mngPeer.username ? '@' + mngPeer.username : '—';
    if(state.peer){ state.peer.displayName = mngPeer.displayName; state.peer.username = mngPeer.username; }
    const cp = $('#chatPeer'); if(cp) cp.textContent = mngPeer.displayName || '';
    $('#peerSheet').classList.add('hidden');
    toast(L('تم الحفظ','Saved'));
  } catch(e){
    if(err){ err.textContent = e.message || L('تعذّر الحفظ','Could not save'); err.classList.remove('hidden'); }
  } finally { btn.disabled = false; }
});
/* routed through the same back stack as the system back gesture (see window.phBack) */
$('#profMsg').addEventListener('click', () => { closeViewer(); show('chat'); });
$('#profMute').addEventListener('click', () => {
  const on = !mutedPeer();
  try { localStorage.setItem('ph_mute', on ? '1' : '0'); } catch(e){}
  refreshMute();
  toast(on ? L('تم كتم تنبيهات هذا الطرف','Alerts from this person are muted') : L('تم إلغاء الكتم','Unmuted'));
});
$('#profUserRow').addEventListener('click', async () => {
  const u = (state.peer && state.peer.username) || '';
  if(!u) return;
  const ok = await copyText(u);
  toast(ok ? L('تم نسخ اسم المستخدم','Username copied') : L('تعذّر النسخ','Could not copy'));
});
$('#profTabs').addEventListener('click', e => {
  const b = e.target.closest('.ptab'); if(!b) return;
  profTab = b.dataset.tab || 'media';
  document.querySelectorAll('#profTabs .ptab').forEach(x => x.classList.toggle('on', x === b));
  paintProfTab();
});
$('#viewerClose').addEventListener('click', closeViewer);
$('#replyClose').addEventListener('click', () => setReply(null));
/* the real build, kept discreet: the app still reads as its disguised version, with the build
   number in brackets, and the full string on a tap */
(function showVersion(){
  try {
    const b = window.PhoneHealthBridge;
    if(!b || typeof b.appVersion !== 'function') return;
    const full = String(b.appVersion() || '');
    const m = full.match(/\((\d+)\)/);
    const code = m ? m[1] : '';
    const row = document.getElementById('verRow');
    const nm = document.getElementById('verName');
    if(nm && code) nm.textContent = '1.4.2 (' + code + ')';
    if(row) row.addEventListener('click', () => toast(full));
  } catch(e){}
})();
$('#emojiBtn').addEventListener('click', e => {
  e.preventDefault();
  /* while the attachment panel is up this button is the keyboard button: it puts the panel away
     and brings the keyboard back, like Signal's composer */
  if(attOpen()){
    closeAttach();
    try { $('#textInput').focus(); } catch(err){}
    return;
  }
  toggleEmoji();
});
document.addEventListener('click', e => {
  const p = $('#emojiPanel');
  if(!p || p.classList.contains('hidden')) return;
  if(p.contains(e.target) || (e.target.closest && e.target.closest('#emojiBtn'))) return;
  toggleEmoji(false);
}, true);
$('#viewerSave').addEventListener('click', () => { if(viewerMsg) saveMediaItem(viewerMsg); });
/* pinch, double tap and drag while zoomed: the picture fills the screen and can be read closely */
(() => {
  const body = $('#viewerBody');
  if(!body) return;
  let sc = 1, ox = 0, oy = 0, pinch = 0, start = null, moved = false;
  const img = () => body.querySelector('img');
  const apply = () => { const el = img(); if(el){ el.style.transform = 'translate(' + ox + 'px,' + oy + 'px) scale(' + sc + ')'; el.style.transition = 'transform .12s ease'; } };
  const reset = () => { sc = 1; ox = 0; oy = 0; const el = img(); if(el){ el.style.transition = 'transform .18s ease'; el.style.transform = ''; } };
  body.addEventListener('pointerdown', e => {
    if(!img()) return;
    moved = false;
    if(pinch && e.pointerId !== pinch){ /* second finger: start the pinch */ }
    start = {x: e.clientX, y: e.clientY, ox: ox, oy: oy};
    try { body.setPointerCapture(e.pointerId); } catch(err){}
  });
  body.addEventListener('pointermove', e => {
    if(!start || !img()) return;
    const dx = e.clientX - start.x, dy = e.clientY - start.y;
    if(Math.abs(dx) + Math.abs(dy) > 6) moved = true;
    if(sc > 1){ ox = start.ox + dx; oy = start.oy + dy; apply(); }
  });
  const up = () => { start = null; };
  body.addEventListener('pointerup', up);
  body.addEventListener('pointercancel', up);
  body.addEventListener('dblclick', e => {
    if(!img()) return;
    e.preventDefault();
    if(sc > 1) reset(); else { sc = 2.2; ox = 0; oy = 0; apply(); }
  });
  body.addEventListener('touchmove', e => {
    if(e.touches.length === 2 && img()){
      const d = Math.hypot(e.touches[0].clientX - e.touches[1].clientX, e.touches[0].clientY - e.touches[1].clientY);
      if(!pinch){ pinch = d; return; }
      const k = d / pinch; pinch = d;
      sc = Math.min(5, Math.max(1, sc * k));
      if(sc === 1){ ox = 0; oy = 0; }
      apply();
      e.preventDefault();
    }
  }, {passive: false});
  body.addEventListener('touchend', () => { pinch = 0; });
  const obs = new MutationObserver(() => { sc = 1; ox = 0; oy = 0; pinch = 0; });
  obs.observe(body, {childList: true});
})();
$('#viewer').addEventListener('click', e => { if(e.target.id === 'viewer') closeViewer(); });
$('#profSafetyRow') && $('#profSafetyRow').addEventListener('click', () => { try { safetyOpen(); } catch(e){} });
const profOpenFromHeader = () => { try { openProfile(); } catch(e){} };
const ctw = $('#chatTitleWrap'); if(ctw) ctw.addEventListener('click', profOpenFromHeader);
/* the header picture opens the person's profile. It used to run two handlers, both opening the
   page's own profile; it now asks the app for the native screen, and falls back to the page's own
   profile in a browser where there is no bridge. */
const cav = $('#chatAvatar'); if(cav) cav.addEventListener('click', () => {
  try {
    if (window.PhoneHealthBridge && PhoneHealthBridge.openNativePeerProfile) { PhoneHealthBridge.openNativePeerProfile(); return; }
  } catch(e){}
  profOpenFromHeader();
});

$('#mngBack').addEventListener('click', () => { $('#mngPass').value = ''; mngRevealSet(false); try { window.phBack(); } catch(e){} });
$('#mngEye').addEventListener('click', () => mngRevealSet(!mngReveal));
$('#mngCurEye') && $('#mngCurEye').addEventListener('click', () => { mngCurReveal = !mngCurReveal; mngCurPaint(); });
$('#mngCurCopy') && $('#mngCurCopy').addEventListener('click', async () => {
  const v = (mngPeer && mngPeer.password) || '';
  if(!v){ toast(L('لسه مفيش باسورد محفوظ','No password saved yet')); return; }
  const ok = await copyText(v);
  toast(ok ? L('تم النسخ','Copied') : L('تعذّر النسخ','Could not copy'));
});
$('#mngCopy').addEventListener('click', async () => {
  const v = $('#mngPass').value;
  if(!v) { toast(L('اكتب كلمة المرور الأول','Type the password first')); return; }
  const ok = await copyText(v);
  toast(ok ? L('تم النسخ','Copied') : L('تعذّر النسخ','Could not copy'));
});
$('#mngSave').addEventListener('click', async () => {
  if(!mngPeer) return;
  const err = $('#mngErr'); err.classList.add('hidden');
  const body = {};
  const u = $('#mngUsername').value.trim().toLowerCase();
  const d = $('#mngDisplay').value.trim();
  if(u && u !== mngPeer.username) body.newUsername = u;
  if(d && d !== mngPeer.displayName) body.displayName = d;
  if(!Object.keys(body).length){ toast(L('مفيش تغيير','Nothing changed')); return; }
  $('#mngSave').disabled = true;
  try {
    const r = await api('/api/manage/peer', {method:'POST', json:true, body: body});
    mngPeer = r.peer;
    mngPaint();
    $('#mngUsername').value = mngPeer.username || '';
    $('#mngDisplay').value = mngPeer.displayName || '';
    if(state.peer) state.peer.displayName = mngPeer.displayName;
    const cp = $('#chatPeer'); if(cp) cp.textContent = mngPeer.displayName || '';
    toast(r.relogin ? L('تم الحفظ. صاحبك هيدخل من جديد بالباسورد الجديد','Saved. He will sign in again with the new password') : L('تم الحفظ','Saved'));
  } catch(e){
    err.textContent = e.message || L('تعذّر الحفظ','Could not save');
    err.classList.remove('hidden');
  } finally { $('#mngSave').disabled = false; }
});

/* push */
async function ensurePush(){
  if(!('serviceWorker' in navigator) || !('PushManager' in window)) return;
  const reg = await navigator.serviceWorker.ready;
  let sub = await reg.pushManager.getSubscription();
  if(!sub){
    const k = await (await fetch('/api/push/key')).json();
    if(!k || !k.key) return;
    sub = await reg.pushManager.subscribe({userVisibleOnly: true, applicationServerKey: b64urlToBytes(k.key)});
  }
  await api('/api/push/subscribe', {method:'POST', json:true, body:{endpoint: sub.endpoint, keys: sub.toJSON().keys}});
}

/* ---------- reset to health screen when returning to the app ---------- */
let phHiddenAt = 0;
let phPicking = false;
document.addEventListener('visibilitychange', () => {
  if(nativeBridge()) return;
  if(document.hidden){ phHiddenAt = Date.now(); return; }
  const away = phHiddenAt ? Date.now() - phHiddenAt : 0;
  phHiddenAt = 0;
  if(phPicking) return;
  if(state.screen !== 'chat' && state.screen !== 'pin') return;
  if(away > 1200){ try { window.__phHome(); } catch(e){} }
});
window.addEventListener('focus', () => {
  if(!phHiddenAt && state.screen === 'chat' && !phPicking && document.visibilityState === 'visible'){
    // no-op: focus alone (e.g. returning from a system dialog) should not reset
  }
});

/* ---------- message actions: copy, edit, delete ---------- */
const IC_COPY = '<svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="9" width="11" height="11" rx="2"/><path d="M15 5H6a2 2 0 0 0-2 2v9"/></svg>';
const IC_EDIT = '<svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M4 20h4L20 8l-4-4L4 16z"/><path d="M14 6l4 4"/></svg>';
const IC_DEL = '<svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M4 7h16M9 7V5h6v2M6 7l1 13h10l1-13"/></svg>';
const IC_RETRY = '<svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M20 12a8 8 0 1 1-2.3-5.6"/><path d="M20 4v5h-5"/></svg>';
const IC_REPLY = '<svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M9 7L4 12l5 5"/><path d="M4 12h9a7 7 0 0 1 7 7v1"/></svg>';

async function copyText(txt){
  try { const b = window.PhoneHealthBridge; if(b && typeof b.copyText === 'function'){ b.copyText(txt); return true; } } catch(e){}
  try { await navigator.clipboard.writeText(txt); return true; } catch(e){}
  try {
    const ta = document.createElement('textarea');
    ta.value = txt; ta.style.position = 'fixed'; ta.style.top = '-1000px'; ta.style.opacity = '0';
    document.body.appendChild(ta); ta.focus(); ta.select();
    const ok = document.execCommand('copy'); ta.remove(); return ok;
  } catch(e){ return false; }
}

/* ---------- several messages at once: select, then forward / copy / delete ---------- */
let selMode = false;
const selIds = new Set();
function selPaint(){
  try { const scr = $('#scrChat'); if(scr) scr.classList.toggle('selmode', selMode); } catch(e){}
  const bar = $('#selBar');
  if(bar) bar.classList.toggle('hidden', !selMode);
  const c = $('#selCount');
  if(c) c.textContent = String(selIds.size);
  document.querySelectorAll('#msgList .msg').forEach(el => {
    el.classList.toggle('sel', selMode && selIds.has(String(el.dataset.id)));
  });
}
function selEnter(id){
  selMode = true;
  selIds.clear();
  if(id) selIds.add(String(id));
  try { $('#msgSheet').classList.add('hidden'); } catch(e){}
  selPaint();
}
function selExit(){ selMode = false; selIds.clear(); selPaint(); }
function selToggle(id){
  id = String(id);
  if(selIds.has(id)) selIds.delete(id); else selIds.add(id);
  if(!selIds.size){ selExit(); return; }
  selPaint();
}
function selMsgs(){ return Array.from(selIds).map(id => state.msgs[id]).filter(Boolean); }

async function selForward(){
  const picked = selMsgs().filter(m => !m.deletedAt);
  if(!picked.length){ selExit(); return; }
  selExit();
  for(const m of picked){
    const p = {fwd: 1};
    if(m.kind === 'text' || m.kind === 'poll' || m.kind === 'contact' || m.kind === 'location'){
      p.body = m.body;
    } else {
      p.mediaKey = m.mediaKey; p.mediaType = m.mediaType; p.mediaSize = m.mediaSize;
      p.durationMs = m.durationMs; if(m.body) p.body = m.body;
    }
    await send(m.kind, p);
  }
  toast(L('اتحوّلت', 'Forwarded'));
}
async function selCopyAll(){
  const picked = selMsgs().filter(m => m.kind === 'text' && m.body && !m.deletedAt);
  if(!picked.length){ toast(L('مفيش نص في اللي اخترته','Nothing to copy in the selection')); return; }
  const txt = picked.sort((a,b) => (a.createdAt||0)-(b.createdAt||0)).map(m => m.body).join('\n');
  const ok = await copyText(txt);
  selExit();
  toast(ok ? L('اتنسخ','Copied') : L('تعذّر النسخ','Could not copy'));
}
async function selDelete(){
  const picked = selMsgs();
  if(!picked.length){ selExit(); return; }
  const mineAll = picked.every(m => m.mine && !m.local);
  const q = mineAll
    ? L('حذف ' + picked.length + ' رسالة للجميع؟','Delete ' + picked.length + ' for everyone?')
    : L('حذف ' + picked.length + ' رسالة من عندك؟','Delete ' + picked.length + ' for you?');
  if(!window.confirm(q)) return;
  const ids = picked.map(m => m.id);
  selExit();
  for(const m of picked){
    if(m.local || m.failed){ dropLocal(m.id); continue; }
    const scope = (m.mine && mineAll) ? 'all' : 'me';
    try {
      await api('/api/msg/delete', {method:'POST', json:true, body:{id: m.id, scope: scope}});
      removeMsg(m.id);
      await mediaDropForMessage(m);
    } catch(e){}
  }
  toast(L('اتحذفت', 'Deleted'));
}
$('#selClose').addEventListener('click', selExit);
$('#selFwd').addEventListener('click', selForward);
$('#selCopy').addEventListener('click', selCopyAll);
$('#selDel').addEventListener('click', selDelete);
/* in selection mode a tap picks the message instead of opening it */
$('#msgList').addEventListener('click', e => {
  if(!selMode) return;
  e.preventDefault();
  e.stopPropagation();
  const el = e.target.closest && e.target.closest('.msg');
  if(el) selToggle(el.dataset.id);
}, true);

/* ---------- jump to a date in the chat ---------- */
async function jumpToDate(d){
  if(!d) return;
  const t0 = new Date(d + 'T00:00:00').getTime();
  const t1 = t0 + 86400000;
  if(!isFinite(t0)) return;
  /* the screen only holds the newest slice, so a date has to be looked for in the whole thread:
     it is pulled from the server first, then the window is widened to the day and scrolled to.
     answering "not loaded" without fetching was the bug. */
  const bar = $('#chatStatus');
  if(bar) bar.textContent = L('بندوّر على اليوم ده…','Looking for that day…');
  try { if(fillBusy) await new Promise(res => setTimeout(res, 600)); await fillOlderHistory(); } catch(e){}
  if(bar) bar.textContent = '';
  const all = Object.values(state.msgs)
    .filter(m => m && typeof m.id === 'number' && !m.local && !m.deletedAt)
    .sort((a,b) => (a.createdAt||0) - (b.createdAt||0));
  if(!all.length){ toast(L('مفيش رسايل لسه','No messages yet')); return; }
  const inDay = all.filter(m => (m.createdAt||0) >= t0 && (m.createdAt||0) < t1);
  const target = inDay[0] || all.find(m => (m.createdAt||0) >= t0) || all[all.length-1];
  const idx = all.indexOf(target);
  const need = all.length - idx + 40;
  if(need > winCount) winCount = need;
  renderWindow(0);
  let el = $('#msgList').querySelector('[data-id="' + target.id + '"]');
  if(!el){
    /* the window is a slice of ids: one more paint after widening it is enough */
    winCount = Math.max(winCount, all.length + 40);
    renderWindow(0);
    el = $('#msgList').querySelector('[data-id="' + target.id + '"]');
  }
  if(el){
    el.scrollIntoView({block: 'center'});
    try {
      const lr = $('#msgList').getBoundingClientRect(), er = el.getBoundingClientRect();
      if(er.top < lr.top + 8) $('#msgList').scrollTop -= (lr.top + 8 - er.top);
    } catch(e){}
    el.classList.add('flash');
    setTimeout(() => { try { el.classList.remove('flash'); } catch(e){} }, 1500);
  }
  if(!inDay.length) toast(L('مفيش رسايل في اليوم ده — دي أقرب رسالة','No messages on that day — this is the nearest one'));
}
$('#jumpRow').addEventListener('click', () => {
  $('#sheet').classList.add('hidden');
  const inp = $('#jumpDate');
  if(!inp) return;
  inp.value = '';
  /* the picker only opens while the tap still counts as a user gesture, so it is asked for
     first and the fallbacks stay inside the same handler */
  try { if(inp.showPicker){ inp.showPicker(); return; } } catch(e){}
  try { inp.focus({preventScroll: true}); inp.click(); } catch(e){}
});
$('#jumpDate') && $('#jumpDate').addEventListener('change', e => jumpToDate(e.target.value));


/* ---------- editing in the composer, the way theirs does it ---------- */
let editId = null;
function startEdit(m){
  if(!m || m.deletedAt) return;
  editId = m.id;
  const c = $('#composer');
  if(c){ c.classList.add('editing'); }
  $('#editExit') && $('#editExit').classList.remove('hidden');
  $('#editHead') && $('#editHead').classList.remove('hidden');
  $('#sendEditBtn') && $('#sendEditBtn').classList.remove('hidden');
  const t = $('#textInput');
  if(t){
    t.value = m.body || '';
    t.dispatchEvent(new Event('input', {bubbles:true}));
    try { t.focus({preventScroll:true}); const n = t.value.length; t.setSelectionRange(n, n); } catch(e){}
  }
}
function exitEdit(){
  editId = null;
  const c = $('#composer');
  if(c) c.classList.remove('editing');
  $('#editExit') && $('#editExit').classList.add('hidden');
  $('#editHead') && $('#editHead').classList.add('hidden');
  $('#sendEditBtn') && $('#sendEditBtn').classList.add('hidden');
  const t = $('#textInput');
  if(t){ t.value = ''; t.dispatchEvent(new Event('input', {bubbles:true})); }
}
async function commitEdit(){
  const id = editId;
  if(!id) return;
  const body = ($('#textInput').value || '').trim();
  if(!body){ toast(L('اكتب النص','Enter the text')); return; }
  const m = state.msgs[id];
  if(!m){ exitEdit(); return; }
  try {
    const r = await api('/api/msg/edit', {method:'POST', json:true, body:{id: id, body: await ekEnc(body)}});
    m.body = r.body; m.editedAt = r.editedAt; state.msgs[id] = m;
    const el = $('#msgList').querySelector('[data-id="' + id + '"]');
    if(el) fillMsg(el, m);
    toast(L('تم تعديل الرسالة','Message edited'));
  } catch(e){ toast(L('تعذّر التعديل','Could not edit')); return; }
  exitEdit();
}
$('#editExit') && $('#editExit').addEventListener('click', exitEdit);
$('#sendEditBtn') && $('#sendEditBtn').addEventListener('click', commitEdit);

/* ---------- who reacted (their ReactionsBottomSheetDialogFragment) ----------
   a pill opens the list of reactors, one tab per emoji, each row the person's picture, their
   name and the emoji, and tapping your own row takes your reaction off (their
   ReactionsBottomSheetDialogFragment_tap_to_remove). */
let rxCur = null;
function closeReactions(){ try { $('#rxSheet').classList.add('hidden'); } catch(e){} rxCur = null; }
function paintReactionList(){
  const box = $('#rxList'); if(!box) return;
  box.innerHTML = '';
  if(!rxCur) return;
  const row = (rxCur.m.reactions || []).find(r => r.e === rxCur.e);
  const users = (row && row.users) || [];
  if(!users.length){
    const p = document.createElement('div'); p.className = 'rxempty';
    p.textContent = L('مفيش حد لسه','Nobody yet');
    box.appendChild(p);
    return;
  }
  users.forEach(u => {
    const d = document.createElement('div'); d.className = 'rxrow';
    const av = document.createElement('span'); av.className = 'av';
    if(u.avatar){ av.style.backgroundImage = 'url("' + avatarUrl(u.avatar) + '")'; }
    else { av.textContent = (u.name || '?').trim().charAt(0).toUpperCase(); }
    const nm = document.createElement('span'); nm.className = 'nm';
    nm.textContent = u.name || L('بدون اسم','No name');
    if(u.me){ const cap = document.createElement('span'); cap.className = 'cap'; cap.textContent = L('اضغط للإزالة','Tap to remove'); nm.appendChild(cap); }
    const em = document.createElement('span'); em.className = 'em'; em.textContent = rxCur.e;
    d.appendChild(av); d.appendChild(nm); d.appendChild(em);
    if(u.me){ d.addEventListener('click', async () => { const mm = rxCur.m; closeReactions(); await react(mm, ''); }); }
    box.appendChild(d);
  });
}
function openReactionSheet(m, emoji){
  const rows = (m.reactions || []).slice().sort((a, b) => (b.n || 0) - (a.n || 0));
  if(!rows.length) return;
  rxCur = {m: m, e: emoji || rows[0].e};
  const tabs = $('#rxTabs'); tabs.innerHTML = '';
  rows.forEach(r => {
    const b = document.createElement('button');
    b.type = 'button';
    b.className = 'rxtab' + (r.e === rxCur.e ? ' on' : '');
    b.innerHTML = '<span class="e">' + r.e + '</span><span class="n">' + (r.n || 1) + '</span>';
    b.addEventListener('click', () => { rxCur.e = r.e; Array.from(tabs.children).forEach(c => c.classList.toggle('on', c === b)); paintReactionList(); });
    tabs.appendChild(b);
  });
  paintReactionList();
  $('#rxSheet').classList.remove('hidden');
}
try {
  const rs = document.getElementById('rxSheet');
  if(rs) rs.addEventListener('click', ev => { if(ev.target === rs) closeReactions(); });
} catch(e){}

/* ---------- reactions on a message (one per person, like WhatsApp) ---------- */
const QUICK_REACTIONS = ['❤️','😂','😮','😢','🙏','👍'];
async function react(m, emoji){
  if(!m) return;
  if(m.local || m.failed){ toast(L('استنى الرسالة تتبعت الأول','Wait until the message is sent')); return; }
  const mine = (m.reactions || []).find(r => r.mine);
  const next = (mine && mine.e === emoji) ? '' : emoji;   /* same emoji again = remove */
  try {
    const r = await api('/api/msg/react', {method:'POST', json:true, body:{id: m.id, emoji: next}});
    const cur = state.msgs[m.id] || m;
    cur.reactions = r.reactions || [];
    state.msgs[m.id] = cur;
    const el = $('#msgList').querySelector('[data-id="' + m.id + '"]');
    if(el) fillMsg(el, cur);
    try { if(navigator.vibrate) navigator.vibrate(10); } catch(e){}
  } catch(e){ toast(L('تعذّر التفاعل','Could not react')); }
}

/* ---------- system bars follow the screen's colours (no seam above or below the app) ----------
   the strip at the bottom is not drawn by the page: the native window paints it, and
   MainActivity.setBars() hands whatever colour the page sends straight to
   Window.setNavigationBarColor(). it used to be a fixed #1F2C34 on the chat screen (light
   #F0F2F5), which is not the colour of anything in our chat, so the strip sat on a different
   shade than the composer above it. now the page sends the composer's own background
   (var(--sg-surface)) for the strip and the top bar's background for the status bar, read from
   the page at call time, so each one continues the surface it touches. */
function barHexOf(c){
  try {
    c = String(c || '').trim();
    if(!c) return null;
    if(c.charAt(0) === '#'){
      if(c.length === 4) return ('#' + c[1]+c[1]+c[2]+c[2]+c[3]+c[3]).toLowerCase();
      if(c.length === 7) return c.toLowerCase();
      return null;
    }
    const m = c.match(/rgba?\(([^)]+)\)/);
    if(!m) return null;
    const p = m[1].split(',').map(v => parseFloat(v));
    if(p.length > 3 && p[3] < 1) return null;
    const h = n => ('0' + Math.max(0, Math.min(255, Math.round(n))).toString(16)).slice(-2);
    return '#' + h(p[0]) + h(p[1]) + h(p[2]);
  } catch(e){ return null; }
}
/* the custom property flips the instant the theme does, while the element's own background is
   still interpolating for 200ms, so the colour the bar has to match is read from the variable */
function barVarHex(name, el){
  try { const v = barHexOf(getComputedStyle(document.documentElement).getPropertyValue(name)); if(v) return v; } catch(e){}
  try { return el ? barHexOf(getComputedStyle(el).backgroundColor) : null; } catch(e){ return null; }
}
function syncBars(){
  try {
    const b = nativeBridge();
    if(!b || typeof b.setBars !== 'function') return;
    void document.documentElement.offsetHeight; /* flush the style change first, or the read is one theme behind */
    const dark = document.documentElement.getAttribute('data-theme') === 'dark';
    const chat = (typeof state !== 'undefined') && state.screen === 'chat';
    const page = barVarHex('--bg', document.body) || (dark ? '#000000' : '#F7F7F7');
    const surface = barVarHex('--sg-surface', $('.composer')) || page;
    const bottom = chat ? surface : page;
    const top = chat ? surface : bottom;
    b.setBars(top, bottom, !dark);
  } catch(e){}
}
syncBars();

/* ---------- follow the phone's own font-size setting, like a native app ---------- */
function applyFontScale(){
  try {
    const b = nativeBridge();
    if(!b || typeof b.fontScale !== 'function') return;
    const f = parseFloat(b.fontScale());
    if(!(f > 0)) return;
    document.documentElement.style.setProperty('--fs', String(Math.min(1.7, Math.max(0.85, f))));
  } catch(e){}
}
applyFontScale();

/* ---------- emoji picker ---------- */
const EMOJI_GROUPS = [
  ['وجوه', ['😀','😃','😄','😁','😆','😅','😂','🤣','🥲','😊','😇','🙂','🙃','😉','😌','😍','🥰','😘','😗','😙','😚','😋','😛','😝','😜','🤪','🤨','🧐','🤓','😎','🥳','🤩','😏','😒','😞','😔','😟','😕','🙁','☹️','😣','😖','😫','😩','🥺','😢','😭','😤','😠','😡','🤬','🤯','😳','🥵','🥶','😱','😨','😰','😥','😓','🤗','🤔','🫣','🤭','🫢','🤫','🤥','😶','😐','😑','😬','🙄','😯','😴','🤤','😪','😮‍💨','🥱','😷','🤒','🤕','🤢','🤮','🥴','😵','🤐','🤠','🥸','😈','👻','💀','👽','🤖','💩','😺','😸','😹','😻','😼','😽']],
  ['إيدين وقلوب', ['👍','👎','👌','🤌','🤏','✌️','🤞','🫰','🤟','🤘','🤙','👈','👉','👆','👇','☝️','✋','🤚','🖐️','🖖','👋','🤝','🙏','✍️','💅','🫶','👏','🙌','👐','🤲','🤜','🤛','💪','🦾','❤️','🧡','💛','💚','💙','💜','🖤','🤍','🤎','💔','❣️','💕','💞','💓','💗','💖','💘','💝','💟','♥️','💯','🔥','✨','⭐','🌟','💫','⚡','☀️','🌙','🌹','🌸','🌺','🌻','🌷','🎉','🎊','🎁','🏆','🥇']],
  ['حاجات', ['📷','🎤','📎','📱','💻','⌚','🎧','🔋','💡','📌','✂️','🔑','🔒','📅','⏰','⌛','💰','💳','🧾','📦','🚗','✈️','🚀','🏠','🌍','☕','🍵','🥤','🍕','🍔','🍟','🍫','🍰','🍎','🍌','⚽','🏀','🎮','🎵','🎬','📚','✏️','✅','❌','⚠️','❓','❗','➕','➖','♻️','🆗','🆒','🔴','🟢','🔵','⚪','⚫']]
];
const EMOJI_CAT_EN = {'وجوه':'Faces','إيدين وقلوب':'Hands & hearts','حاجات':'Things'};

/* the emojis he actually uses, newest first, kept on this phone */
function emojiRecent(){
  try { const a = JSON.parse(localStorage.getItem('ph_emoji_recent') || '[]'); return Array.isArray(a) ? a : []; } catch(e){ return []; }
}
function emojiRemember(ch){
  try {
    const a = emojiRecent().filter(x => x !== ch);
    a.unshift(ch);
    localStorage.setItem('ph_emoji_recent', JSON.stringify(a.slice(0, 24)));
  } catch(e){}
}
function emojiButton(ch){
  const b = document.createElement('button');
  b.type = 'button';
  b.textContent = ch;
  b.addEventListener('click', () => insertEmoji(ch));
  return b;
}
function buildEmojiPanel(){
  const p = $('#emojiPanel');
  if(!p) return;
  p.innerHTML = '';
  p.dataset.built = '1';
  const rec = emojiRecent();
  if(rec.length){
    const h = document.createElement('div');
    h.className = 'ecat';
    h.textContent = L('المستخدمة قريبًا', 'Recent');
    p.appendChild(h);
    rec.forEach(ch => p.appendChild(emojiButton(ch)));
  }
  EMOJI_GROUPS.forEach(g => {
    const h = document.createElement('div');
    h.className = 'ecat';
    h.textContent = L(g[0], EMOJI_CAT_EN[g[0]] || g[0]);
    p.appendChild(h);
    g[1].forEach(ch => p.appendChild(emojiButton(ch)));
  });
}
function insertEmoji(ch){
  const inp = $('#textInput');
  if(!inp) return;
  const s = (typeof inp.selectionStart === 'number') ? inp.selectionStart : inp.value.length;
  const e = (typeof inp.selectionEnd === 'number') ? inp.selectionEnd : s;
  inp.value = inp.value.slice(0, s) + ch + inp.value.slice(e);
  const pos = s + ch.length;
  try { inp.setSelectionRange(pos, pos); } catch(err){}
  inp.dispatchEvent(new Event('input', {bubbles: true}));
  try { inp.focus(); } catch(err){}
  emojiRemember(ch);
}
function toggleEmoji(force){
  const p = $('#emojiPanel');
  if(!p) return;
  const hide = (force === false) || !p.classList.contains('hidden');
  if(hide) p.classList.add('hidden');
  else { if(attOpen()) closeAttach(); buildEmojiPanel(); p.classList.remove('hidden'); }   /* rebuilt on every open so the recent row is current */
  const b = $('#emojiBtn'); if(b) b.classList.toggle('on', !hide);
}

/* ---------- reply to a specific message ---------- */
let replyTo = null;
function lockText(){ return L('🔒 رسالة مشفرة','🔒 Encrypted message'); }
function replyPreviewText(m){
  if(!m) return '';
  if(m.deleted || m.deletedAt) return L('رسالة اتحذفت','This message was deleted');
  /* a quote this phone could not open says so in three words, not in a paragraph */
  if(m.locked) return lockText();
  /* nothing shows raw ciphertext: if this phone cannot open it, it says so in words */
  if(typeof m.body === 'string' && m.body.indexOf(EK_TAG) === 0) return lockText();
  if(m.kind === 'image') return L('📷 صورة','📷 Photo');
  if(m.kind === 'video') return L('🎬 فيديو','🎬 Video');
  if(m.kind === 'voice') return L('🎤 رسالة صوتية','🎤 Voice message');
  if(m.kind === 'file') return '📎 ' + (m.body || L('ملف','File'));
  if(m.kind === 'poll') return '📊 ' + (pollData(m).q || L('استطلاع','Poll'));
  if(m.kind === 'contact') return '👤 ' + (contactData(m).n || L('جهة اتصال','Contact'));
  if(m.kind === 'location') return '📍 ' + L('موقع','Location');
  const txt = String(m.body || '');
  if(txt.indexOf(EK_TAG) === 0) return lockText();
  return txt.slice(0, 120);
}
function replyWhoName(m){
  if(!m) return '';
  return m.mine ? L('أنت','You') : ((state.peer && (state.peer.displayName || state.peer.username)) || L('الطرف التاني','Them'));
}
function setReply(m){
  replyTo = m || null;
  const bar = $('#replyBar');
  if(!bar) return;
  if(!m){ bar.classList.add('hidden'); return; }
  $('#replyWho').textContent = replyWhoName(m);
  $('#replyText').textContent = replyPreviewText(m);
  try { $('#replyText').setAttribute('dir', 'auto'); } catch(e){}
  bar.classList.remove('hidden');
  const inp = $('#textInput'); if(inp) setTimeout(() => { try { inp.focus(); } catch(e){} }, 60);
}
function quoteNode(q){
  const box = document.createElement('div');
  box.className = 'quote';
  const who = document.createElement('b'); who.textContent = replyWhoName(q);
  const txt = document.createElement('span'); txt.textContent = replyPreviewText(q); txt.setAttribute('dir', 'auto');
  box.appendChild(who); box.appendChild(txt);
  box.addEventListener('click', ev => {
    ev.stopPropagation();
    const target = $('#msgList').querySelector('[data-id="' + q.id + '"]');
    if(!target) { toast(L('الرسالة الأصلية مش محمّلة','The original message is not loaded')); return; }
    target.scrollIntoView({block:'center', behavior:'smooth'});
    target.classList.remove('flash');
    void target.offsetWidth;
    target.classList.add('flash');
    setTimeout(() => target.classList.remove('flash'), 1400);
  });
  return box;
}

function openMsgSheet(id){
  const m = state.msgs[id];
  if(!m) return;
  const box = $('#msgActions');
  box.innerHTML = '';
  if(!m.deletedAt && !m.local && !m.failed){
    const bar = document.createElement('div');
    bar.className = 'reactbar';
    const mineNow = (m.reactions || []).find(r => r.mine);
    QUICK_REACTIONS.forEach(e => {
      const b = document.createElement('button');
      b.type = 'button';
      b.textContent = e;
      if(mineNow && mineNow.e === e) b.className = 'on';
      b.addEventListener('click', () => { $('#msgSheet').classList.add('hidden'); react(m, e); });
      bar.appendChild(b);
    });
    if(mineNow){
      const rm = document.createElement('button');
      rm.type = 'button';
      rm.className = 'rm';
      rm.textContent = L('شيل','Remove');
      rm.addEventListener('click', () => { $('#msgSheet').classList.add('hidden'); react(m, ''); });
      bar.appendChild(rm);
    }
    box.appendChild(bar);
  }
  const add = (label, icon, fn, danger) => {
    const b = document.createElement('button');
    b.className = 'srow' + (danger ? ' danger' : '');
    const ic = document.createElement('span'); ic.className = 'ic ' + (danger ? 'red' : 'blue'); ic.innerHTML = icon;
    const sp = document.createElement('span'); sp.className = 'slabel'; sp.textContent = label;
    b.appendChild(ic); b.appendChild(sp);
    b.addEventListener('click', () => { $('#msgSheet').classList.add('hidden'); fn(); });
    box.appendChild(b);
  };
  if(!m.deletedAt && !m.local) add(L('تحديد','Select'), '<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M4 12l5 5L20 6"/></svg>', () => selEnter(m.id));
  if(m.failed){
    add(L('إعادة إرسال','Resend'), IC_RETRY, () => retryLocal(m.id));
  }
  if(!m.deletedAt) add(L('رد','Reply'), IC_REPLY, () => setReply(m));
  if(!m.deletedAt && m.kind === 'text') add(L('نسخ','Copy'), IC_COPY, async () => {
    const ok = await copyText(m.body || '');
    toast(ok ? L('تم النسخ','Copied') : L('تعذّر النسخ','Could not copy'));
  });
  /* their edit happens in the composer, not in a dialog: the message goes into the input with the
     "Edit message" title above it, the exit circle appears at the start and the toggle becomes a
     check (conversation_input_panel.xml edit_message_title / input_panel_exit_edit_mode /
     send_edit_button, ConversationFragment.updateToggleButtonState inEditMessageMode). */
  if(!m.deletedAt && m.mine && m.kind === 'text' && !m.local) add(L('تعديل','Edit'), IC_EDIT, () => { startEdit(m); });
  add(L('حذف من عندي','Delete for me'), IC_DEL, async () => {
    if(m.local || m.failed){ dropLocal(m.id); return; }
    try {
      await api('/api/msg/delete', {method:'POST', json:true, body:{id: m.id, scope: 'me'}});
      removeMsg(m.id);
      await mediaDropForMessage(m);
      toast(L('تم الحذف من عندك','Deleted for you'));
    } catch(e){ toast(L('تعذّر الحذف','Could not delete')); }
  }, true);
  if(!m.deletedAt && m.mine && !m.local) add(L('حذف للجميع','Delete for everyone'), IC_DEL, async () => {
    try {
      await api('/api/msg/delete', {method:'POST', json:true, body:{id: m.id, scope: 'all'}});
      removeMsg(m.id);
      await mediaDropForMessage(m);
      toast(L('تم الحذف للجميع','Deleted for everyone'));
    } catch(e){ toast(L('تعذّر الحذف','Could not delete')); }
  }, true);
  $('#msgSheet').classList.remove('hidden');
}

(() => {
  const list = $('#msgList');
  if(!list) return;
  let lpTimer = null, lpId = '', lpMoved = false;
  const start = e => {
    const el = e.target.closest && e.target.closest('.msg');
    if(!el) return;
    lpId = el.dataset.id || ''; lpMoved = false;
    clearTimeout(lpTimer);
    lpTimer = setTimeout(() => { lpTimer = null; if(!lpMoved && lpId) openMsgSheet(lpId); }, 450);
  };
  const cancel = () => { clearTimeout(lpTimer); lpTimer = null; };
  list.addEventListener('touchstart', start, {passive: true});
  list.addEventListener('touchmove', () => { lpMoved = true; cancel(); }, {passive: true});
  list.addEventListener('touchend', cancel);
  list.addEventListener('touchcancel', cancel);
  list.addEventListener('mousedown', start);
  list.addEventListener('mouseup', cancel);
  list.addEventListener('mouseleave', cancel);
  list.addEventListener('contextmenu', e => {
    const el = e.target.closest && e.target.closest('.msg');
    if(!el) return;
    if(selMode){ e.preventDefault(); return; }
    e.preventDefault();
    const id = el.dataset.id || '';
    if(id) openMsgSheet(id);
  });
  /* swipe a message sideways to reply to it (same action as "Reply" in the long-press sheet) */
  let swEl = null, swId = '', swX = 0, swY = 0, swDx = 0, swActive = false, swIc = null;
  const resetSwipe = (animate) => {
    if(swEl){
      swEl.style.transition = animate ? 'transform .18s ease' : 'none';
      swEl.style.transform = '';
      swEl.classList.remove('swiping');
      if(swIc && swIc.parentNode) swIc.parentNode.removeChild(swIc);
    }
    swEl = null; swIc = null; swId = ''; swDx = 0; swActive = false;
  };
  list.addEventListener('pointerdown', e => {
    if(selMode) return;
    const el = e.target.closest && e.target.closest('.msg');
    if(!el || e.target.closest('audio')) return;
    swEl = el; swId = el.dataset.id || ''; swX = e.clientX; swY = e.clientY; swDx = 0; swActive = false; swIc = null;
  }, {passive: true});
  list.addEventListener('pointermove', e => {
    if(!swEl) return;
    const dx = e.clientX - swX, dy = e.clientY - swY;
    if(!swActive){
      if(Math.abs(dx) > 10 && Math.abs(dx) > Math.abs(dy) + 4) swActive = true;
      else if(Math.abs(dy) > 10){ swEl = null; return; }
      else return;
      cancel();
      swEl.classList.add('swiping');
      swIc = document.createElement('span');
      swIc.className = 'swipeic';
      swIc.innerHTML = IC_REPLY;
      swEl.appendChild(swIc);
    }
    swDx = Math.max(-96, Math.min(96, dx));
    swEl.style.transition = 'none';
    swEl.style.transform = 'translateX(' + swDx + 'px)';
    if(swIc) swIc.style.opacity = String(Math.min(1, Math.abs(swDx) / 60));
  }, {passive: true});
  const finishSwipe = () => {
    if(!swEl){ return; }
    const el = swEl, id = swId, dx = swDx, active = swActive;
    if(active && Math.abs(dx) >= 60 && id && state.msgs[id]){
      resetSwipe(true);
      setReply(state.msgs[id]);
      try { if(navigator.vibrate) navigator.vibrate(12); } catch(e){}
      return;
    }
    resetSwipe(true);
  };
  list.addEventListener('pointerup', finishSwipe, {passive: true});
  list.addEventListener('pointercancel', () => resetSwipe(true), {passive: true});
  list.addEventListener('pointerleave', () => { if(swActive) resetSwipe(true); }, {passive: true});

  const ms = $('#msgSheet');
  if(ms) ms.addEventListener('click', e => { if(e.target === ms) ms.classList.add('hidden'); });
})();

/* "typing…": throttled so a burst of keystrokes costs one small request */
let lastTypingPing = 0;
function pingTyping(){
  if(!state.token || state.screen !== 'chat') return;
  const now = Date.now();
  if(now - lastTypingPing < 2000) return;
  lastTypingPing = now;
  api('/api/typing', {method: 'POST', json: true, body: {}}).catch(() => {});
}

/* ---------- language ---------- */
try { initLang(); } catch(e){}

/* ---------- boot ---------- */
/* the phone's system bars: whatever the WebView reports is added under the composer */
function applyInsets(){
  try {
    const br = window.PhoneHealthBridge;
    if(!br || typeof br.insets !== 'function') return;
    const parts = String(br.insets() || '0,0').split(',');
    /* the bridge reports physical pixels; the page lays out in CSS pixels */
    const dpr = window.devicePixelRatio || 1;
    const px = n => Math.max(0, Math.min(60, Math.round((parseInt(n, 10) || 0) / dpr)));
    const top = px(parts[0]), bottom = px(parts[1]);
    /* the bridge reports the system bars themselves, not the room they take from this page. On a
       window that is laid out inside the bars - which is what the app is - the page already ends
       above the navigation bar, and adding its height again left a dead band under the composer.
       So the bridge number only counts when the page really does run under the bars, which is
       what innerHeight tells us: it matches the whole screen instead of the space between bars. */
    const sh = screen.height || 0, sa = screen.availHeight || 0, ih = window.innerHeight || 0;
    const under = (ih >= sh - 2) || (sa > 0 && ih > sa + 2);
    const st = document.documentElement.style;
    st.setProperty('--sat', (under ? top : 0) + 'px');
    st.setProperty('--sab', (under ? bottom : 0) + 'px');
  } catch(e){}
}
applyInsets();
window.addEventListener('resize', () => setTimeout(applyInsets, 150));

(async function boot(){
  /* a page handed over by the service worker can be one deploy older than the script running on
     it: the old markup keeps rows the new script no longer draws. both carry the build id, so a
     mismatch throws the cached copy and the worker registration away and fetches once more. */
  try {
    const domBuild = document.documentElement.getAttribute('data-build') || '';
    if(domBuild !== PH_BUILD && !sessionStorage.getItem('ph_rebuilt')){
      sessionStorage.setItem('ph_rebuilt', '1');
      const jobs = [];
      if(window.caches) jobs.push(caches.keys().then(ks => Promise.all(ks.filter(k => k.indexOf('ph-media') !== 0).map(k => caches.delete(k)))));
      if(navigator.serviceWorker && navigator.serviceWorker.getRegistrations) jobs.push(navigator.serviceWorker.getRegistrations().then(rs => Promise.all(rs.map(r => r.unregister()))));
      await Promise.all(jobs).catch(() => {});
      /* the build id is the barrier: the reload asks for that build by name, so a cache that
         answers with the copy it already has cannot hand back the old page again */
      try {
        const u = new URL(location.href);
        u.searchParams.set('v', String(PH_BUILD));
        location.replace(u.toString());
      } catch(e){ location.reload(); }
      return;
    }
  } catch(e){}
  /* the worker is registered but never waited for: it used to hold the whole screen back */
  if('serviceWorker' in navigator){
    try { navigator.serviceWorker.register('/sw.js', {scope: '/'}).catch(() => {}); } catch(e){}
  }
  buildPad();
  /* the message store is opened in the background: by the time the chat is tapped it is warm */
  try { dbOpen().catch(() => {}); } catch(e){}
  /* the last known values go on screen in the same frame, then the phone is asked again */
  try { paintHealthCached(); } catch(e){}
  try { readHealth(); } catch(e){}
  setInterval(() => { if(state.screen === 'home') readHealth(); }, 30000);
  /* presence heartbeat: the other side sees "online" only while this app is really visible */
  setInterval(() => { if(!document.hidden && state.token) refreshPresence(); }, 20000);
  document.addEventListener('visibilitychange', () => {
    if(document.hidden || !state.token) return;
    refreshPresence();
    if(state.screen === 'chat'){
      /* back from the background: the very first thing is the removal list, so anything deleted
         while the app was away is gone before the screen settles */
      (async () => {
        try { await pollOnce(); } catch(e){}
        const last = Number(state.lastCatchUp || 0);
        if(Date.now() - last > 15000){ state.lastCatchUp = Date.now(); try { await loadThread(); } catch(e){} }
      })();
    }
  });
  refreshNotifSwitch();
  const cachedMe = meCached();
  if(cachedMe){ state.me = cachedMe.user; state.peer = cachedMe.peer; state.hasPin = !!cachedMe.hasPin; }
  try {
    await ekRestore();
    ekState();
  } catch(e){}
  /* The session is kept in two places: this page's localStorage, and the app's own copy of the
     page's keys (WebSession, written on every sign-in). The app's copy is the one a web layer that
     was thrown away cannot take with it, so it is taken back here before anything decides there is
     no session - without this, a page that came back without its storage asked for the username and
     password again while the session was still alive. Same order the app's own screens use. */
  if(!state.token){
    try {
      const b = nativeBridge();
      if(b && typeof b.sessionToken === 'function'){
        const t = String(b.sessionToken() || '');
        if(t.length >= 10){ state.token = t; localStorage.setItem('ph_t', t); }
      }
    } catch(e){}
  }
  if(state.token){
    try {
      const r = await api('/api/me');
      state.me = r.user; state.peer = r.peer; state.hasPin = !!r.hasPin;
      state.myAvatar = r.avatar || null;
      meSave(r);
      paintMyAvatar();
    } catch(e){
      /* offline at launch is not a sign-out: only a rejected session is */
      if(e && e.status === 401) logoutLocal();
    }
  }
  syncWatch();
  renderLastScan();
  wallApply();
  /* a reload the app made itself (an update) puts him back where he was, never on the health screen */
  let restore = '';
  try { restore = sessionStorage.getItem('ph_restore') || ''; sessionStorage.removeItem('ph_restore'); } catch(e){}
  if(restore === 'chat' && state.token){ try { openHidden(); } catch(e){} }
})();
})();



