/* Phone Health — client */
(function(){
'use strict';
const $ = s => document.querySelector(s);

/* ---------- i18n: follow the device language ---------- */
const LANG = (() => {
  try {
    const q = new URLSearchParams(location.search).get('lang');
    if(q === 'ar' || q === 'en') return q;
  } catch(e){}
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
const L = (a, e) => EN ? e : a;
const LOCALE = EN ? 'en-GB' : 'ar-EG';
const DICT = {" أنوية": " cores", " جيجا": " GB", " جيجا · متاح ": " GB · free ", " د": " m", " س ": " h ", " ميجابت/ث": " Mbps", "--٪": "--%", "Phone Health 1.4.2 — مراقبة صحة الجهاز": "Phone Health 1.4.2 — device health monitor", "آخر فحص: ": "Last scan: ", "آمن": "Secure", "أدخل اسم المستخدم وكلمة المرور": "Enter username and password", "أدخل رقم PIN": "Enter PIN", "أمس": "Yesterday", "أنشئ حساب المزامنة. يُسمح بحسابين فقط على هذا الجهاز.": "Create the sync account. Only two accounts are allowed on this device.", "إخفاء": "Hide", "إدارة الحساب": "Account management", "إدارة حساب الطرف الآخر": "Manage the other account", "إرسال": "Send", "إشعارات عند تغيّر حالة الجهاز": "Alerts when device status changes", "إظهار": "Show", "إعادة الاتصال…": "Reconnecting…", "إعادة ترتيب الذاكرة": "Reordering memory", "إغلاق التطبيقات غير الضرورية": "Closing unnecessary apps", "إلغاء": "Cancel", "إنشاء الحساب": "Create account", "إنشاء حساب جديد": "Create new account", "اتركها فاضية لو مش عايز تغيّرها. لما تحفظ، صاحبك هيخرج ويدخل بالباسورد الجديد.": "Leave it empty to keep it. On save he signs out and back in with the new password.", "استرجاع القفل": "Recover lock", "اسم الطرف الآخر": "Other person's name", "اسم المستخدم": "Username", "اسم المستخدم الجديد": "New username", "اسمك": "Your name", "اكتب اسم المستخدم الجديد": "Enter the new username", "اكتب اسمك": "Enter your name", "اكتب كلمة المرور الأول": "Type the password first", "اكتمل": "Done", "الأمان": "Security", "الإشعارات غير مدعومة على هذا المتصفح": "Notifications are not supported in this browser", "الإصدار": "Version", "الإعدادات": "Settings", "الاسم الظاهر": "Display name", "الاسم الظاهر (اختياري)": "Display name (optional)", "البطارية": "Battery", "التأكيد لا يطابق": "Confirmation does not match", "التحسين التلقائي": "Auto optimisation", "التخزين": "Storage", "التطبيقات": "Apps", "الجهاز سليم": "Device is healthy", "الحالة العامة": "Overall status", "الحد الأقصى 25 ميجا": "Maximum 25 MB", "الحرارة": "Temperature", "الحساب المرتبط": "Linked account", "الحمل ": "Load ", "الخلفية بتتحفظ على الجهاز ده بس.": "Wallpaper is saved on this device only.", "الذاكرة": "Memory", "الرقم الحالي": "Current PIN", "الرقم السري": "PIN", "الرقم السري (٤-٦ أرقام)": "PIN (4-6 digits)", "الرقم غير صحيح": "Wrong PIN", "الرقم لازم ٤-٦ أرقام": "PIN must be 4-6 digits", "الرقم ماتسجلش صح، جرب تاني": "PIN didn't save correctly, try again", "الشبكة": "Network", "العناية بالجهاز": "Device care", "المزامنة": "Sync", "المساحة مش كافية للصورة": "Not enough space for the image", "المظهر": "Appearance", "المعالج": "Processor", "المكالمات الصوتية هتتضاف في التحديث الجاي": "Voice calls are coming in the next update", "اليوم": "Today", "انتهت الجلسة": "Session expired", "انتهت الجلسة، سجّل الدخول من جديد": "Session expired, sign in again", "تأكيد الرقم": "Confirm PIN", "تأكيد كلمة المرور الجديدة": "Confirm new password", "تحتاج شحن": "Needs charging", "تحديد رقم سري للدردشة": "Set a chat PIN", "تحسين استهلاك البطارية": "Optimising battery use", "تحسين الجهاز": "Optimise device", "تسجيل الخروج": "Sign out", "تسجيل صوتي": "Record voice", "تعذر الاتصال، جرب تاني": "Could not connect, try again", "تعذر قراءة الصورة": "Could not read the image", "تعذّر الإرسال: ": "Send failed: ", "تعذّر الاتصال": "Could not connect", "تعذّر التحميل": "Could not load", "تعذّر الحفظ": "Could not save", "تغيير اسم المستخدم": "Change username", "تغيير الاسم الظاهر": "Change display name", "تغيير رقم قفل الدردشة": "Change chat lock PIN", "تغيير كلمة المرور": "Change password", "تلقائي": "Automatic", "تم": "Done", "تم إلغاء القفل": "Lock removed", "تم إيقاف تنبيهات الجهاز": "Device alerts turned off", "تم الحفظ": "Saved", "تم الحفظ. صاحبك هيدخل من جديد بالباسورد الجديد": "Saved. He will sign in again with the new password", "تم تحسين الجهاز · تحرير ١٫٢ جيجا من الملفات المؤقتة": "Device optimised · 1.2 GB of cache freed", "تم تغيير اسم المستخدم إلى ": "Username changed to ", "تم تغيير الاسم الظاهر": "Display name changed", "تم تغيير الخلفية": "Wallpaper changed", "تم تغيير كلمة المرور": "Password changed", "تم تفعيل تنبيهات الجهاز": "Device alerts turned on", "تم تفعيل تنبيهات صحة الجهاز": "Device health alerts turned on", "تم تفعيل قفل الدردشة": "Chat lock turned on", "تنبيهات الجهاز": "Device alerts", "تنظيف الملفات المؤقتة يوميًا": "Clean cache daily", "جارٍ الإرسال…": "Sending…", "جارٍ الاتصال…": "Connecting…", "جارٍ الرفع…": "Uploading…", "جارٍ الفحص…": "Checking…", "جارٍ تحسين الجهاز…": "Optimising device…", "جارٍ فحص النظام": "Scanning the system", "جيدة": "Good", "حفظ": "Save", "خلفية الدردشة": "Chat wallpaper", "خيارات": "Options", "داكن": "Dark", "دودل": "Doodle", "ربط الجهاز": "Link device", "رجوع": "Back", "رسالة": "Message", "سجّل الدخول لمزامنة بيانات الجهاز بين أجهزتك.": "Sign in to sync device data across your devices.", "سجّل الدخول لمزامنة بيانات صحة الجهاز بين أجهزتك.": "Sign in to sync device health data across your devices.", "سليمة": "OK", "شاومي": "Xiaomi", "شبه ممتلئ": "Almost full", "شكل الواجهة": "Look", "شكل الواجهة: ": "Look: ", "صوتية · ": "Voice · ", "صورة": "Image", "ضغط عالٍ": "High pressure", "ضمن المعدل الطبيعي": "Within normal range", "طبيعية": "Normal", "عن التطبيق": "About", "فاتح": "Light", "فحص الجهاز": "Device scan", "فشل إرسال الصوت": "Voice send failed", "فشل الرفع: ": "Upload failed: ", "قاعدة البيانات": "Database", "قفل الجهاز": "Device lock", "قفل الدردشة برقم سري": "Chat lock with a PIN", "قيد الاستخدام": "In use", "قيد الشحن": "Charging", "كاميرا": "Camera", "كلمة المرور": "Password", "كلمة المرور الجديدة (٨ أحرف على الأقل)": "New password (8 characters or more)", "كلمة المرور الجديدة قصيرة": "New password is too short", "كلمة المرور الحالية": "Current password", "كلمة المرور غير صحيحة": "Wrong password", "كلمة مرور الحساب": "Account password", "كلمة مرور جديدة": "New password", "لا أخطاء": "No errors", "لا توجد تهديدات": "No threats", "لا يمكن الوصول للميكروفون": "Cannot access the microphone", "لديّ حساب بالفعل": "I already have an account", "لم يتم العثور على مشاكل": "No problems found", "لم يتم الفحص بعد": "Not scanned yet", "لم يتم تفعيل الإشعارات": "Notifications were not enabled", "لون": "Colour", "م": "M", "مالك": "Owner", "متبقي ": "Left ", "متزامنة مع الجهاز": "Synced with device", "متصل الآن": "Online now", "متصلة": "Connected", "محدّثة": "Up to date", "محمي": "Protected", "مرتفعة": "High", "مرتفعة قليلًا": "Slightly high", "مرفق": "Attach", "مزامنة": "Sync", "مزامنة الجهاز": "Device sync", "مسح الملفات المؤقتة": "Clearing cache", "مفيش تغيير": "Nothing changed", "مقفل": "Locked", "مكالمة صوتية (قريبًا)": "Voice call (soon)", "مكتملة": "Complete", "ملفات النظام": "System files", "ممتازة": "Excellent", "من أصل ": "of ", "من الجهاز": "From device", "منخفضة": "Low", "منذ آخر إعادة تشغيل": "Since last reboot", "نسخ": "Copy", "نسيت الرقم؟": "Forgot PIN?", "وقت التشغيل": "Uptime", "يتبع إعداد النظام": "Follows system setting", "يتم تحليل مكونات الجهاز…": "Analysing device components…", "يعمل": "Working", "يكتمل الشحن قريبًا": "Charging almost complete", "يمكنك إيقافها من إعدادات المتصفح": "You can turn it off in browser settings", "٤ أرقام على الأقل": "At least 4 digits", "٪": "%", "الملف الشخصي": "Profile", "لا توجد عناصر": "Nothing here", "ميديا": "Media", "ملفات": "Files", "روابط": "Links", "كتم": "Mute", "إلغاء الكتم": "Unmute", "خدمة المراقبة": "Monitoring service", "محتاجة إذن": "Needs permission", "الرسايل بتوصل والتطبيق مقفول": "Messages arrive while the app is closed", "خدمة الطرف التاني": "Other phone service", "محتاجة ضبط": "Needs setup", "فتح ببصمة الصباع": "Fingerprint unlock", "افتح ببصمة الصباع": "Unlock with fingerprint"};
function trText(s){
  if(!EN || !s) return s;
  const t = s.trim();
  if(!t) return s;
  let out = Object.prototype.hasOwnProperty.call(DICT, t) ? DICT[t] : t;
  out = out.replace(/[\u0660-\u0669]/g, d => String(d.charCodeAt(0) - 0x0660)).replace(/\u066B/g, '.').replace(/\u066A/g, '%');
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
  if(v !== n.nodeValue) n.nodeValue = v;
}
function trAll(root){
  if(!EN || !root) return;
  if(root.nodeType === 3){ trNode(root); return; }
  const w = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  let n; while((n = w.nextNode())) trNode(n);
  if(root.querySelectorAll){
    root.querySelectorAll('[placeholder],[aria-label],[title]').forEach(el => {
      ['placeholder','aria-label','title'].forEach(a => {
        const v = el.getAttribute(a);
        if(v){ const t = trText(v); if(t !== v) el.setAttribute(a, t); }
      });
    });
  }
}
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
function fmtHours(h){ const H = Math.floor(h), M = Math.round((h-H)*60); return EN ? (H + ' h ' + M + ' m') : (H + ' س ' + M + ' د'); }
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
async function api(path, opts){
  opts = opts || {};
  const headers = Object.assign({'Authorization': 'Bearer ' + state.token}, opts.headers || {});
  if(opts.body && !(opts.body instanceof Blob) && typeof opts.body !== 'string'){ opts.body = JSON.stringify(opts.body); }
  if(opts.json && typeof opts.body === 'string'){ headers['content-type'] = 'application/json'; }
  let r = await fetch(path, Object.assign({}, opts, {headers}));
  if(r.status === 401){
    if(!(await sessionAlive())){ logoutLocal(); throw new Error('auth'); }
    r = await fetch(path, Object.assign({}, opts, {headers}));
    if(r.status === 401){ logoutLocal(); throw new Error('auth'); }
  }
  const txt = await r.text();
  let data = null; try { data = txt ? JSON.parse(txt) : null; } catch(e){ data = {raw: txt}; }
  if(!r.ok){ const e = new Error((data && (data.error || data.message)) || ('HTTP ' + r.status)); e.status = r.status; throw e; }
  return data;
}

/* ---------- peer profile ---------- */
let profItems = { media: [], files: [], links: [] };
let viewerMsg = null;
let profTab = 'media';

function mutedPeer(){ try { return localStorage.getItem('ph_mute') === '1'; } catch(e){ return false; } }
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
      const v = document.createElement('video');
      v.muted = true; v.playsInline = true; v.preload = 'metadata';
      mediaSrc(m.mediaKey).then(u => { v.src = u; }).catch(() => {});
      d.appendChild(v);
      const bd = document.createElement('span'); bd.className = 'pbadge'; bd.textContent = '▶'; d.appendChild(bd);
    } else if(/^audio\//.test(t)){
      d.classList.add('paud');
      const ic = document.createElement('span'); ic.className = 'paudic'; ic.innerHTML = MIC_SVG; d.appendChild(ic);
      const bd = document.createElement('span'); bd.className = 'pbadge'; bd.textContent = '▶'; d.appendChild(bd);
    } else {
      const img = document.createElement('img');
      img.loading = 'lazy'; img.alt = '';
      mediaSrc(m.mediaKey).then(u => { img.src = u; }).catch(() => {});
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
  const list = profItems[profTab] || [];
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
        const r = await fetch(mediaUrl(m.mediaKey));
        if(!r.ok) throw new Error('HTTP ' + r.status);
        const plain = await decBytes(await r.arrayBuffer());
        b.saveMediaB64(ekB64(plain), mediaName(m), mime);
      } catch(e){ toast(L('تعذّر الحفظ','Could not save')); }
    })();
    return;
  }
  if(b && b.saveMedia){
    try { b.saveMedia(mediaUrl(m.mediaKey), mediaName(m), mime); return; } catch(e){}
  }
  toast(L('الحفظ متاح من داخل التطبيق','Saving works inside the app'));
}

function openViewer(m){
  const box = $('#viewerBody'); const v = $('#viewer');
  if(!box || !v) return;
  viewerMsg = m;
  const sv = $('#viewerSave'); if(sv) sv.classList.toggle('hidden', !!(m && m.avatarOnly));
  box.innerHTML = '';
  if(/^video\//.test(String(m.mediaType || ''))){
    const el = document.createElement('video');
    el.controls = true; el.autoplay = true; el.playsInline = true;
    mediaSrc(m.mediaKey).then(u => { el.src = u; });
    box.appendChild(el);
  } else if(/^audio\//.test(String(m.mediaType || ''))){
    const el = document.createElement('audio');
    el.controls = true; el.autoplay = true;
    mediaSrc(m.mediaKey).then(u => { el.src = u; });
    box.appendChild(el);
  } else {
    const el = document.createElement('img');
    el.alt = '';
    mediaSrc(m.mediaKey).then(u => { el.src = u; });
    box.appendChild(el);
  }
  v.classList.remove('hidden');
}
function closeViewer(){
  const v = $('#viewer'); const box = $('#viewerBody');
  if(box) box.innerHTML = '';
  if(v) v.classList.add('hidden');
  viewerMsg = null;
}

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
async function openProfile(){
  try {
    show('profile');
    const p = state.peer || {};
    const nm = p.displayName || p.username || '';
    const nmEl = $('#profName'); if(nmEl) nmEl.textContent = nm || '—';
    paintPeerAvatar();
    const uEl = $('#profUser'); if(uEl) uEl.textContent = p.username ? '@' + p.username : '—';
    setProfSeen(state.peerPresence);
    refreshMute();
    /* what the server already indexed last time is on the phone: the tabs are full before the call */
    if(!profLoad()) paintProfTab(); else paintProfTab();
    try { const pr = await api('/api/presence'); if(pr && pr.peer){ state.peerPresence = pr.peer; setProfSeen(pr.peer); } } catch(e){}
    const r = await api('/api/profile');
    buildProfData(r || {});
  } catch(e){}
}

/* ---------- native bridge (APK wrapper) ---------- */
function nativeBridge(){
  try { if(window.PhoneHealthBridge && typeof window.PhoneHealthBridge.startWatch === 'function') return window.PhoneHealthBridge; } catch(e){}
  return null;
}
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
  try { const b = nativeBridge(); if(b && typeof b.openSettings === 'function') { b.openSettings(what); return true; } } catch(e){}
  return false;
}
function healthIssue(h){
  if(!h) return null;
  if(!h.notif) return {kind:'notif',
    msg:L('الإشعارات مقفولة — الرسايل مش هتوصلك غير لما تفتح التطبيق','Notifications are off — messages will not arrive until you open the app'),
    act:L('افتح إعدادات الإشعارات','Open notification settings'),
    sub:L('الإشعارات مقفولة','Notifications are off')};
  if(!h.battery) return {kind:'battery',
    msg:L('التطبيق مش مستثنى من تحسين البطارية — خدمة الخلفية ممكن تتوقف والرسايل تتأخر','Battery optimisation is on — the background service can be stopped and messages will be late'),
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
document.addEventListener('visibilitychange', () => { if(!document.hidden) setTimeout(paintHealth, 800); });

/* background reset that tolerates system overlays (autofill sheet, keyboard, permission dialog):
   on pause we hide the hidden screen immediately (so Recents never shows it), but if the activity
   never actually stops within the grace window we restore the screen the user was on. */
let phGraceScreen = null, phGraceTimer = null;
function phClearGrace(){ clearTimeout(phGraceTimer); phGraceTimer = null; phGraceScreen = null; }
window.__phPause = function(){
  try {
    const s = state.screen;
    if(s === 'chat' || s === 'pin' || s === 'auth'){
      phGraceScreen = s;
      setChatNative(false);
      show('home');
      /* no timer: the grace record survives until onStop proves the app really went to
         background. An autofill sheet or dialog can stay open as long as the user likes. */
    } else {
      phClearGrace();
      setChatNative(false);
      show('home');
    }
  } catch(e){}
};
window.__phStopped = function(){ phClearGrace(); };
window.__phResume = function(){
  const s = phGraceScreen;
  phClearGrace();
  if(!s) return;
  try {
    if(s === 'chat') openChat();
    else if(s === 'pin') showPin();
    else show('auth');
  } catch(e){}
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
  const tn = document.querySelector('#themeName');
  if(tn) tn.textContent = t === 'dark' ? L('داكن','Dark') : L('فاتح','Light');
}
function applyLook(){ applySkin(); applyTheme(); }
window.__phTheme = function(){ try { applyTheme(); } catch(e){} };
try { applyLook(); } catch(e){}
try { if(window.matchMedia){ matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => { try { applyTheme(); } catch(e){} }); } } catch(e){}


/* ---------- navigation ---------- */
window.phBack = function(){
  try {
    /* an open overlay swallows the back press first */
    const overlays = [
      ['searchBar', () => closeSearch()],
      ['vidPrev', () => vpClose()],
      ['editor', () => edClose()],
      ['galSheet', () => closeGallery()],
      ['camView', () => camStop()],
      ['viewer', () => closeViewer()],
      ['attachSheet', () => closeAttach()],
      ['pollSheet', () => closePoll()],
      ['formSheet', () => closeForm()],
      ['msgSheet', () => $('#msgSheet').classList.add('hidden')],
      ['wallSheet', () => $('#wallSheet').classList.add('hidden')],
      ['sheet', () => $('#sheet').classList.add('hidden')]
    ];
    for(const [id, close] of overlays){
      const el = document.getElementById(id);
      if(el && !el.classList.contains('hidden')){ try { close(); } catch(e){} return 'handled'; }
    }
    const cur = state.screen;
    /* back from the chat leaves the app, exactly like a normal messenger: never the PIN or
       sign-in screen, and never a sign-out */
    if(cur === 'chat') return 'exit';
    if(cur === 'profile'){ navSilent = true; show('chat'); navSilent = false; return 'handled'; }
    if(cur === 'manage'){ navSilent = true; show('settings'); navSilent = false; return 'handled'; }
    if(cur === 'settings' || cur === 'scan'){ navSilent = true; show('home'); navSilent = false; return 'handled'; }
    return 'exit';
  } catch(e){ return 'exit'; }
};
const SCREENS = { home:'#scrHome', scan:'#scrScan', settings:'#scrSettings', auth:'#scrAuth', chat:'#scrChat', pin:'#scrPin', manage:'#scrManage', profile:'#scrProfile' };
/* a real back stack: Profile -> the chat it came from -> the health screen -> out of the app */
const navStack = [];
let navSilent = false;
function show(name){
  const prev = state.screen;
  if(!navSilent && prev && prev !== name) navStack.push(prev);
  state.screen = name;
  Object.entries(SCREENS).forEach(([k, sel]) => $(sel).classList.toggle('hidden', k !== name));
  const tabbar = $('#tabbar');
  if(tabbar) tabbar.classList.add('hidden');
  try { syncBars(); } catch(e){}
  if(name !== 'chat'){ stopPolling(); try { setReply(null); } catch(e){} }
  if(name === 'chat') startPolling();
  window.scrollTo(0,0);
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
  if(!window.__hTold){ window.__hTold = 1; try { toast('\u23F1 health ' + Math.round(performance.now()) + ' ms'); } catch(e){} }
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
  setTxt('#memSub', EN ? (h.memTotal + ' GB total · ' + (h.memTotal - h.memUsed).toFixed(1) + ' GB free') : ('من أصل ' + h.memTotal + ' جيجا · متاح ' + (h.memTotal - h.memUsed).toFixed(1) + ' جيجا'));

  setTxt('#stoVal', h.stoPct + L('٪','%'));
  setW('#stoBar', h.stoPct + '%');
  setTxt('#stoSub', EN ? (h.stoTotal + ' GB total') : ('من أصل ' + h.stoTotal + ' جيجا'));

  setTxt('#cpuVal', h.cores + L(' أنوية',' cores'));
  setW('#cpuBar', h.cpuPct + '%');
  setTxt('#cpuSub', L('الحمل ','Load ') + h.cpuPct + L('٪','%'));

  setTxt('#tmpVal', h.temp + '\u2066°C\u2069');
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

function meCached(){
  try { const o = JSON.parse(localStorage.getItem('ph_me') || 'null'); return (o && o.user) ? o : null; } catch(e){ return null; }
}
function meSave(r){
  const av = (r && r.avatar !== undefined) ? (r.avatar || null) : (state.myAvatar || null);
  try { localStorage.setItem('ph_me', JSON.stringify({user: (r && r.user) || state.me, peer: (r && r.peer) || state.peer, hasPin: !!(r && r.hasPin), avatar: av})); } catch(e){}
}
async function openHidden(){
  if(!state.token){ show('auth'); return; }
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
    state.myAvatar = r.avatar || null;
    meSave(r);
    paintMyAvatar();
    ekState();
  } catch(e){
    /* only a real "session ended" sends him to the sign-in screen; no connection opens the chat
       from this phone's own copy instead */
    if(e && e.status === 401){ show('auth'); return; }
    if(!cached) { openChat(); return; }
  }
  if(state.hasPin){ showPin(); return; }
  openChat();
}

/* ---------- last scan time ---------- */
function fmtWhen(ts){
  try { return new Date(ts).toLocaleString(LOCALE, {day:'numeric', month:'long', year:'numeric', hour:'2-digit', minute:'2-digit', hour12: true}); }
  catch(e){ return new Date(ts).toLocaleString(); }
}
function renderLastScan(){
  const t = parseInt(localStorage.getItem('ph_last_scan') || '0', 10);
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
function pinHex(buf){ return Array.prototype.map.call(new Uint8Array(buf), b => ('0' + b.toString(16)).slice(-2)).join(''); }
async function pinBits(pin, salt){
  const key = await crypto.subtle.importKey('raw', new TextEncoder().encode(String(pin)), 'PBKDF2', false, ['deriveBits']);
  return await crypto.subtle.deriveBits({name: 'PBKDF2', salt: salt, iterations: 120000, hash: 'SHA-256'}, key, 256);
}
async function pinLocalSave(pin){
  try {
    const salt = crypto.getRandomValues(new Uint8Array(16));
    const h = pinHex(await pinBits(pin, salt));
    localStorage.setItem(PIN_LOCAL, JSON.stringify({s: pinHex(salt), h: h}));
  } catch(e){}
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
  if(v) v.textContent = BIO.enabled ? L('مفعّل','On') : (BIO.invalidated ? L('محتاج الرقم السري','Needs the PIN') : L('مش مفعّل','Off'));
}
function bioShowButton(){ const b = $('#pinBio'); if(b) b.classList.toggle('hidden', !bioCanOpen()); }
function bioAsk(){
  const br = bioBridge();
  if(!br || typeof br.bioAsk !== 'function'){ toast(L('البصمة محتاجة تحديث التطبيق','Fingerprint needs the app update')); return; }
  try { br.bioAsk(); } catch(e){ toast(L('تعذّر فتح البصمة','Fingerprint could not open')); }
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
function showPin(){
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
    await api('/api/pin/verify', {method:'POST', json:true, body:{pin: pin}});
    pinLocalSave(pin);                 /* remembered on this phone for the next offline unlock */
    bioReArm();                        /* a new fingerprint on the phone: the key is made again */
    pinBuf = '';
    openChat();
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
      show('auth');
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
$('#pinBack').addEventListener('click', () => { pinBuf = ''; show('home'); });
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
    if(state.token) openChat(); else show('auth');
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
$('#scanBtn').addEventListener('click', openScan);
const sysMore = $('#sysMore');
if(sysMore) sysMore.addEventListener('click', () => show('settings'));
const setBack = $('#setBack');
if(setBack) setBack.addEventListener('click', () => show('home'));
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
$('#scanBack').addEventListener('click', () => show('home'));
$('#scanDone').addEventListener('click', () => show('home'));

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
$('#aboutBtn').addEventListener('click', () => toast('Phone Health 1.4.2 — مراقبة صحة الجهاز'));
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
$('#authBack').addEventListener('click', () => show('home'));
$('#authToggle').addEventListener('click', () => {
  state.authMode = state.authMode === 'login' ? 'register' : 'login';
  const reg = state.authMode === 'register';
  $('#fDisplay').classList.toggle('hidden', !reg);
  $('#authGo').textContent = reg ? 'إنشاء الحساب' : 'ربط الجهاز';
  $('#authToggle').textContent = reg ? 'لديّ حساب بالفعل' : 'إنشاء حساب جديد';
  $('#authNote').textContent = reg ? 'أنشئ حساب المزامنة. يُسمح بحسابين فقط على هذا الجهاز.' : 'سجّل الدخول لمزامنة بيانات صحة الجهاز بين أجهزتك.';
  $('#authErr').classList.add('hidden');
});
$('#authGo').addEventListener('click', doAuth);
$('#uPass').addEventListener('keydown', e => { if(e.key === 'Enter') doAuth(); });
['uName','uPass','uDisp'].forEach(id => { const el = document.getElementById(id); if(el){ el.setAttribute('name', id === 'uName' ? 'username' : (id === 'uPass' ? 'password' : 'nickname')); el.setAttribute('autocorrect','off'); } });

async function doAuth(){
  const username = $('#uName').value.trim();
  const password = $('#uPass').value;
  const err = $('#authErr');
  err.classList.add('hidden');
  if(!username || !password){ err.textContent = 'أدخل اسم المستخدم وكلمة المرور'; err.classList.remove('hidden'); return; }
  $('#authGo').disabled = true;
  try {
    const path = state.authMode === 'register' ? '/api/register' : '/api/login';
    const body = {username, password};
    if(state.authMode === 'register') body.displayName = $('#uDisp').value.trim() || username;
    const r = await api(path, {method:'POST', json:true, body});
    state.token = r.token; localStorage.setItem('ph_t', r.token);
    state.me = r.user; state.lastId = 0; localStorage.setItem('ph_last', '0');
    try { const m = await api('/api/me'); state.me = m.user; state.peer = m.peer; state.hasPin = !!m.hasPin; } catch(e){}
    $('#uPass').value = '';
    if(('Notification' in window) && Notification.permission === 'granted') ensurePush().catch(()=>{});
    syncWatch();
    if(state.hasPin){ showPin(); } else { openChat(); }
  } catch(e){
    err.textContent = e.message === 'auth' ? 'انتهت الجلسة' : (e.message || 'تعذّر الاتصال');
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
  if(diff===1) return L('أمس','Yesterday');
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
    try { br.pickGallery('image'); return; } catch(e){ avPicking = false; }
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
function syncJumpBtn(){
  const b = $('#jumpBtn'), l = $('#msgList');
  if(!b || !l) return;
  const away = (l.scrollHeight - l.scrollTop - l.clientHeight) > 140;
  b.classList.toggle('hidden', !away);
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

function openChat(){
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

(() => { const ti = $('#textInput'), c = $('#composer');
  if(!ti || !c) return;
  const sync = () => {
    c.classList.toggle('empty', !ti.value.trim());
    syncInputDir();
    autoGrow(ti);
  };
  ti.addEventListener('input', () => { sync(); pingTyping(); });
  ti.addEventListener('change', sync);
  /* any code path that clears or fills the box can call this, so the mic/send swap never sticks */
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
$('#chatBack').addEventListener('click', () => { setChatNative(false); show('home'); });
$('#profBack').addEventListener('click', () => { try { window.phBack(); } catch(e){} });
$('#chatTitleWrap').addEventListener('click', () => { setChatNative(false); show('home'); });
$('#chatMenu').addEventListener('click', () => {
  const n = state.me ? (state.me.displayName || '') + (state.me.username ? ' · ' + state.me.username : '') : '';
  $('#sheetUser').textContent = n || '—';
  const owner = !!(state.me && state.me.isOwner);
  ['#userBtn','#passBtn','#manageBtn','#clearAllBtn'].forEach(sel => { const el = document.querySelector(sel); if(el) el.classList.toggle('hidden', !owner); });
  $('#sheet').classList.remove('hidden');
  try { bioRefresh(); bioRow(); } catch(e){}
});
$('#sheetClose').addEventListener('click', () => $('#sheet').classList.add('hidden'));
$('#sheetAvatar').addEventListener('click', pickAvatar);
if($('#avBadge')) $('#avBadge').addEventListener('click', pickAvatar);
$('#profAv').addEventListener('click', () => {
  const key = state.peer && state.peer.avatar;
  if(key){ openViewer({mediaKey: key, mediaType: 'image/jpeg', mine: false, avatarOnly: true}); return; }
  toast(L('مفيش صورة للطرف التاني','The other person has no picture yet'));
});
$('#chatAvatar').addEventListener('click', () => {
  const key = state.peer && state.peer.avatar;
  if(key) openViewer({mediaKey: key, mediaType: 'image/jpeg', mine: false, avatarOnly: true});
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

$('#ekOldBtn') && $('#ekOldBtn').addEventListener('click', async () => {
  if(ekOldBusy){ toast(L('شغال خلاص — استنى','Already running — wait')); return; }
  if(!ekHasKey()){ toast(L('شغّل التشفير الأول','Turn encryption on first')); return; }
  const btn = $('#ekOldBtn');
  let st;
  try { btn.disabled = true; st = await ekOldStats(); }
  catch(e){ btn.disabled = false; toast(L('تعذّر العد — النت؟','Could not count — network?')); return; }
  btn.disabled = false;
  if(!st.plain && !st.plainMedia){ ekOldProgressSave(null); ekOldLabel(); toast(L('كله متشفر خلاص','Everything is already encrypted')); return; }
  const line = L('هيتشفر ' + st.plain + ' رسالة و' + st.plainMedia + ' ميديا. مفيش حذف، ولو النت قطع يكمّل من حيث وقف.',
                 st.plain + ' messages and ' + st.plainMedia + ' media will be encrypted. Nothing is deleted, and it carries on from where it stopped.');
  openForm(line, [], async () => {
    setTimeout(() => { ekMigrateOld(); }, 60);
  }, L('شغّل', 'Start'));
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
    await wipeLocal();
    $('#clearSheet').classList.add('hidden');
    toast(L('اتمسح كل الشات', 'All chats cleared'));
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
  const __t0 = performance.now();      /* temporary: the open time is reported on screen */
  /* the phone's own copy is painted first: opening the chat never waits for the network */
  if(!$('#msgList').children.length){
    try { await cacheRender(); } catch(e){}
  }
  try { if(state.screen === 'chat') toast('\u23F1 open ' + Math.round(performance.now() - __t0) + ' ms'); } catch(e){}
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
    try { if(state.screen === 'chat') toast('\u23F1 chat ' + Math.round(performance.now() - __t0) + ' ms'); } catch(e){}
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

function audioBar(m, opts){
  opts = opts || {};
  const wrap = document.createElement('div');
  wrap.className = 'abar' + (opts.flat ? ' flat' : '');
  wrap.dir = 'ltr';
  const audio = document.createElement('audio');
  audio.preload = 'metadata';
  mediaSrc(m.mediaKey).then(u => { audio.src = u; });
  wrap._audio = audio;

  const play = document.createElement('button');
  play.type = 'button'; play.className = 'abtn aplay'; play.innerHTML = AUD_ICONS.play;
  const time = document.createElement('span'); time.className = 'atime';
  const track = document.createElement('div'); track.className = 'atrack';
  const dot = document.createElement('span'); dot.className = 'adot';
  track.appendChild(dot);
  const spk = document.createElement('button');
  spk.type = 'button'; spk.className = 'abtn aspk'; spk.innerHTML = AUD_ICONS.spk;
  const more = document.createElement('button');
  more.type = 'button'; more.className = 'abtn amore'; more.innerHTML = AUD_ICONS.more;

  const total = m.durationMs ? m.durationMs / 1000 : 0;
  const dur = () => (isFinite(audio.duration) && audio.duration > 0) ? audio.duration : total;
  const paint = () => {
    const d = dur();
    const pct = d ? Math.min(100, (audio.currentTime / d) * 100) : 0;
    dot.style.left = pct + '%';
    time.textContent = fmtClock(audio.currentTime || 0) + ' / ' + fmtClock(d);
  };
  paint();

  play.addEventListener('click', e => {
    e.stopPropagation();
    if(audio.paused){
      document.querySelectorAll('audio').forEach(a => { if(a !== audio) a.pause(); });
      audio.play().catch(() => toast(L('تعذّر التشغيل','Could not play')));
    } else audio.pause();
  });
  audio.addEventListener('play', () => { play.innerHTML = AUD_ICONS.pause; });
  audio.addEventListener('pause', () => { play.innerHTML = AUD_ICONS.play; });
  audio.addEventListener('timeupdate', paint);
  audio.addEventListener('loadedmetadata', paint);
  audio.addEventListener('ended', () => { play.innerHTML = AUD_ICONS.play; try { audio.currentTime = 0; } catch(e){} paint(); });

  let dragging = false;
  const seekTo = ev => {
    const r = track.getBoundingClientRect();
    const x = (ev.touches ? ev.touches[0].clientX : ev.clientX) - r.left;
    const ratio = Math.min(1, Math.max(0, x / Math.max(1, r.width)));
    const d = dur();
    if(d){ try { audio.currentTime = ratio * d; } catch(e){} paint(); }
  };
  track.addEventListener('pointerdown', ev => { dragging = true; try { track.setPointerCapture(ev.pointerId); } catch(e){} seekTo(ev); ev.stopPropagation(); });
  track.addEventListener('pointermove', ev => { if(dragging){ seekTo(ev); ev.stopPropagation(); } });
  track.addEventListener('pointerup', ev => { dragging = false; ev.stopPropagation(); });
  track.addEventListener('pointercancel', () => { dragging = false; });

  spk.addEventListener('click', e => {
    e.stopPropagation();
    audio.muted = !audio.muted;
    spk.innerHTML = audio.muted ? AUD_ICONS.mute : AUD_ICONS.spk;
    spk.classList.toggle('off', audio.muted);
  });

  more.addEventListener('click', e => { e.stopPropagation(); openAudioMenu(more, audio, m); });

  wrap.appendChild(play); wrap.appendChild(time); wrap.appendChild(track);
  wrap.appendChild(spk); wrap.appendChild(more); wrap.appendChild(audio);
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
    b.addEventListener('click', ev => { ev.stopPropagation(); audio.playbackRate = sp; closeAudioMenu(); });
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
        try { await api('/api/msg/delete', {method:'POST', json:true, body:{id:m.id, scope:scope}}); removeMsg(m.id); }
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
    try { if(b.openUrl(u)) return true; } catch(e){}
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
function fillMsg(el, m){
  el.innerHTML = '';
  el.classList.remove('deleted');
  const q = m.reply || (m.replyTo ? state.msgs[m.replyTo] : null);
  if(m.replyTo && !m.deletedAt) el.appendChild(quoteNode(q || {id: m.replyTo, deleted: true}));
  if(m.kind === 'text'){
    const s = document.createElement('span'); linkifyInto(s, m.body || ''); s.setAttribute('dir', 'auto'); el.appendChild(s);
  } else if(m.kind === 'image'){
    const img = document.createElement('img'); img.loading = 'lazy'; img.alt = '';
    mediaSrc(m.mediaKey).then(u => { img.src = u; });
    img.addEventListener('click', () => openViewer(m));
    el.appendChild(img);
  } else if(m.kind === 'video'){
    const v = document.createElement('video'); v.controls = true; v.preload = 'metadata'; v.playsInline = true;
    mediaSrc(m.mediaKey).then(u => { v.src = u; });
    /* the bubble takes the shape of the clip itself, so a portrait recording is never boxed like a wide one */
    v.addEventListener('loadedmetadata', () => {
      if(v.videoWidth && v.videoHeight){
        v.style.aspectRatio = v.videoWidth + ' / ' + v.videoHeight;
        v.style.maxHeight = '58vh';
        v.style.objectFit = 'contain';
      }
    });
    el.appendChild(v);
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
  if(m.failed){ const k = document.createElement('span'); k.className = 'ticks fail'; k.textContent = '!'; t.appendChild(k); }
  else if(m.pending){ const k = document.createElement('span'); k.className = 'ticks pend'; k.textContent = '\u25CB'; t.appendChild(k); }
  else if(m.mine && !m.deletedAt){
    const k = document.createElement('span');
    k.className = 'tick ' + (m.readAt ? 'read' : (m.deliveredAt ? 'two' : 'one'));
    k.setAttribute('role','img');
    k.setAttribute('aria-label', m.readAt ? L('اتقريت','Read') : (m.deliveredAt ? L('وصلت','Delivered') : L('اتبعتت','Sent')));
    t.appendChild(k);
  }
  el.appendChild(t);
  if(!m.deletedAt && (m.reactions || []).length){
    const rb = document.createElement('div');
    rb.className = 'reacts';
    m.reactions.forEach(r => {
      const b = document.createElement('button');
      b.type = 'button';
      b.className = 'rx' + (r.mine ? ' mine' : '');
      b.textContent = r.e + (r.n > 1 ? ' ' + r.n : '');
      b.addEventListener('click', ev => { ev.stopPropagation(); react(m, r.e); });
      rb.appendChild(b);
    });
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
  try { await caches.delete(MEDIA_CACHE); } catch(e){}
  try { localStorage.removeItem('ph_pending'); localStorage.removeItem('ph_last'); } catch(e){}
  state.msgs = {}; state.lastId = 0; state.chgTs = 0;
  try {
    const l = $('#msgList');
    if(l){ l.innerHTML = ''; l.dataset.day = ''; }
  } catch(e){}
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
  list.innerHTML = '';
  list.dataset.day = '';
  const n = Math.min(all.length, Math.max(80, winCount));
  const slice = all.slice(-n);
  rendering = true;
  try { slice.forEach(m => addMsg(m, false)); } finally { rendering = false; }
  pinBottom();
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
document.addEventListener('scroll', e => {
  const list = e.target;
  if(list && list.id === 'msgList'){
    const away = list.scrollHeight - list.scrollTop - list.clientHeight;
    if(away > 200) stickBottom = false;
    if(away < 40) stickBottom = true;
  }
  if(list && list.id === 'msgList' && list.scrollTop < 300 && !olderBusy){
    showOlder();
  }
}, true);

/* ---------- keep every picture, voice note, video and file on the phone ----------
   each one is downloaded exactly once and then served from the phone's own cache; a slow background
   pass, two at a time, so the app never freezes and the progress is visible */
const MEDIA_CACHE = 'ph-media-v1';
const mediaDone = new Set();
let pfBusy = false;
function mediaPath(key){ return '/api/media/' + encodeURIComponent(key); }
async function prefetchMedia(){
  if(pfBusy || navigator.onLine === false || !state.token) return;
  pfBusy = true;
  try {
    let cache = null;
    try { cache = await caches.open(MEDIA_CACHE); } catch(e){}
    const list = Object.keys(state.msgs).map(k => state.msgs[k])
      .filter(m => m && m.mediaKey && !m.deletedAt && !mediaDone.has(m.mediaKey));
    const bar = $('#dlBar');
    if(!list.length){ if(bar) bar.classList.add('hidden'); return; }
    let done = 0;
    const total = list.length;
    if(bar){ bar.classList.remove('hidden'); bar.textContent = L('جارٍ تحميل الميديا… ','Saving media… ') + done + '/' + total; }
    const queue = list.slice();
    const run = async () => {
      while(queue.length){
        if(navigator.onLine === false) return;
        const m = queue.shift();
        try {
          /* already on the phone? nothing to download */
          const have = cache ? await cache.match(mediaPath(m.mediaKey)) : null;
          if(have){ mediaDone.add(m.mediaKey); }
          else {
            const r = await fetch(mediaUrl(m.mediaKey));
            if(r && r.ok) mediaDone.add(m.mediaKey);
          }
        } catch(e){}
        done++;
        if(bar) bar.textContent = L('جارٍ تحميل الميديا… ','Saving media… ') + done + '/' + total;
        await new Promise(z => setTimeout(z, 30));
      }
    };
    await Promise.all([run(), run()]);
    try { await sweepMedia(); } catch(e){}
    if(bar && !queue.length){
      bar.textContent = L('كل الميديا محفوظة على التليفون','All media saved on this phone');
      setTimeout(() => { if(bar) bar.classList.add('hidden'); }, 2500);
    }
  } finally { pfBusy = false; }
}
/* no copies pile up: media belonging to a message that no longer exists is dropped */
async function sweepMedia(){
  let cache = null;
  try { cache = await caches.open(MEDIA_CACHE); } catch(e){ return; }
  const keep = new Set(Object.keys(state.msgs).map(k => state.msgs[k]).filter(m => m && m.mediaKey && !m.deletedAt).map(m => mediaPath(m.mediaKey)));
  if(!keep.size) return;
  const reqs = await cache.keys();
  for(const req of reqs){
    try {
      const p = new URL(req.url).pathname;
      if(p.indexOf('/api/media/') === 0 && !keep.has(p)) await cache.delete(req);
    } catch(e){}
  }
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
  if(animate && stickBottom){ list.scrollTop = list.scrollHeight; }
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
  const c = $('#searchCount'); if(c) c.textContent = '0/0';
}
function searchJump(i){
  searchHits = searchHits.filter(id => $('#msgList').querySelector('[data-id="' + id + '"]'));
  if(!searchHits.length) return;
  if(i < 0) i = searchHits.length - 1;
  if(i >= searchHits.length) i = 0;
  searchIdx = i;
  document.querySelectorAll('#msgList .msg.hit').forEach(el => el.classList.remove('hit'));
  const el = $('#msgList').querySelector('[data-id="' + searchHits[i] + '"]');
  if(el){
    el.classList.add('hit');
    try { el.scrollIntoView({block: 'center'}); } catch(e){}
  }
  const c = $('#searchCount');
  if(c) c.textContent = (i + 1) + '/' + searchHits.length;
}
function runSearch(q){
  clearSearchHits();
  const term = String(q || '').trim().toLowerCase();
  if(!term) return;
  const all = Object.keys(state.msgs).map(k => state.msgs[k])
    .filter(m => m && typeof m.id === 'number' && !m.deletedAt)
    .sort((a, b) => a.id - b.id);
  const list = $('#msgList');
  all.forEach(m => {
    if(!list.querySelector('[data-id="' + m.id + '"]')) return;
    if(searchTextOf(m).toLowerCase().indexOf(term) >= 0) searchHits.push(m.id);
  });
  const c = $('#searchCount');
  if(!searchHits.length){ if(c) c.textContent = L('لا نتايج','none'); return; }
  searchJump(searchHits.length - 1);   /* newest match first, like WhatsApp */
}
function openSearch(){
  const bar = $('#searchBar');
  if(!bar) return;
  bar.classList.remove('hidden');
  const i = $('#searchInput');
  i.value = '';
  setTimeout(() => { try { i.focus(); } catch(e){} }, 60);
  clearSearchHits();
}
function closeSearch(){
  const bar = $('#searchBar');
  if(bar) bar.classList.add('hidden');
  clearSearchHits();
  try { $('#textInput').blur(); } catch(e){}
}
$('#chatSearchBtn').addEventListener('click', openSearch);
$('#searchClose').addEventListener('click', closeSearch);
$('#searchNext').addEventListener('click', () => searchJump(searchIdx + 1));
$('#searchPrev').addEventListener('click', () => searchJump(searchIdx - 1));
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
async function encBytes(buf){
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ct = new Uint8Array(await crypto.subtle.encrypt({name: 'AES-GCM', iv: iv}, EK, new Uint8Array(buf)));
  const all = new Uint8Array(2 + iv.length + ct.length);
  all[0] = 0x45; all[1] = 0x31;               /* 'E','1' */
  all.set(iv, 2); all.set(ct, 2 + iv.length);
  return all.buffer;
}
async function decBytes(buf){
  const u = new Uint8Array(buf);
  if(u.length < 14 || u[0] !== 0x45 || u[1] !== 0x31) return buf;   /* not ours: send it through as it is */
  const iv = u.slice(2, 14);
  const pt = await crypto.subtle.decrypt({name: 'AES-GCM', iv: iv}, EK, u.slice(14));
  return pt;
}
/* a displayable address for a media key: decrypts once, then reuses the blob */
async function mediaSrc(key){
  if(!key) return '';
  if(!EK) return mediaUrl(key);
  if(mediaBlobs.has(key)) return mediaBlobs.get(key);
  try {
    const r = await fetch(mediaUrl(key));
    if(!r.ok) return mediaUrl(key);
    const buf = await r.arrayBuffer();
    const plain = await decBytes(buf);
    const type = (r.headers.get('content-type') || 'application/octet-stream').split(';')[0];
    const url = URL.createObjectURL(new Blob([plain], {type: type}));
    mediaBlobs.set(key, url);
    return url;
  } catch(e){ return mediaUrl(key); }
}

function startPolling(){
  stopPolling();
  state.pollAlive = true;
  if(!state.threadLoaded) return;      /* the first load sets lastId; polling before it would replay the start */
  pollLoop();
  state.pollTimer = setInterval(() => { if(state.pollAlive && !state.pollBusy) pollLoop(); }, 5000);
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
    const r = await fetch('/api/ping', {cache: 'no-store'});
    const d = await r.json();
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
    if(state.pollFails === 3 && state.screen === 'chat' && navigator.onLine !== false){
      try { await loadThread(); } catch(e2){}
    }
    await new Promise(z => setTimeout(z, 2000));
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
  if(diff === 1) return L('آخر ظهور أمس ','Last seen yesterday ') + time;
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
function ekB64(buf){ const u = new Uint8Array(buf); let s = ''; for(let i = 0; i < u.length; i++) s += String.fromCharCode(u[i]); return btoa(s); }
function ekBuf(b64){ const s = atob(b64); const u = new Uint8Array(s.length); for(let i = 0; i < s.length; i++) u[i] = s.charCodeAt(i); return u; }
function ekHex(h){ const u = new Uint8Array(h.length / 2); for(let i = 0; i < u.length; i++) u[i] = parseInt(h.substr(i * 2, 2), 16); return u; }
function ekHasKey(){ return !!EK; }
function ekTurnOff(){
  EK = null;
  try { localStorage.removeItem('ph_ek'); } catch(e){}
  const b = window.PhoneHealthBridge;
  if(b && typeof b.ekClear === 'function'){ try { b.ekClear(); } catch(e){} }
  ekState();
  toast(L('التشفير اتقفل — اللي جاي هيتبعت عادي', 'Encryption is off — new messages go out plain'));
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
  return true;
}
async function ekEnc(text){
  if(!EK || typeof text !== 'string' || !text) return text;
  try {
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const ct = new Uint8Array(await crypto.subtle.encrypt({name: 'AES-GCM', iv: iv}, EK, new TextEncoder().encode(text)));
    const all = new Uint8Array(iv.length + ct.length); all.set(iv, 0); all.set(ct, iv.length);
    return EK_TAG + ekB64(all);
  } catch(e){ return text; }
}
async function ekDec(body){
  if(typeof body !== 'string' || body.indexOf(EK_TAG) !== 0) return body;
  if(!EK) return null;
  try {
    const all = ekBuf(body.slice(EK_TAG.length));
    const pt = await crypto.subtle.decrypt({name: 'AES-GCM', iv: all.slice(0, 12)}, EK, all.slice(12));
    return new TextDecoder().decode(pt);
  } catch(e){ return null; }
}
/* a message that arrives encrypted is opened here, once, and kept open in this phone's copy */
async function decMsg(m){
  if(!m) return m;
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

/* encryption is being taken out: whatever was sealed gets opened once, here, from this phone's key,
   and put back on the server as it was */
async function ekUndoAll(){
  if(!EK) return {done: 0, media: 0};
  let since = 0, all = [];
  for(let g = 0; g < 40; g++){
    const r = await api('/api/thread?since=' + since + '&limit=400');
    const ms = r.messages || [];
    all = all.concat(ms);
    if(ms.length < 400) break;
    since = ms[ms.length - 1].id;
  }
  let done = 0, media = 0;
  for(const m of all){
    try {
      if(typeof m.body === 'string' && m.body.indexOf(EK_TAG) === 0){
        const t = await ekDec(m.body);
        if(t !== null){
          await api('/api/msg/rewrite', {method: 'POST', json: true, body: {id: m.id, body: t}});
          done++;
        }
      }
      if(m.mediaKey){
        const r = await fetch(mediaUrl(m.mediaKey));
        if(r.ok){
          const buf = await r.arrayBuffer();
          const u = new Uint8Array(buf);
          if(u[0] === 0x45 && u[1] === 0x31){
            const plain = await decBytes(buf);
            const type = (r.headers.get('content-type') || 'application/octet-stream').split(';')[0];
            const up = await uploadPlain(new Blob([plain], {type: type}), 'restored');
            await api('/api/msg/media', {method: 'POST', json: true, body: {id: m.id, key: up.key}});
            media++;
          }
        }
      }
    } catch(e){}
  }
  try { localStorage.setItem('ph_ek_off', '1'); localStorage.removeItem('ph_ek'); } catch(e){}
  const b = window.PhoneHealthBridge;
  if(b && typeof b.ekClear === 'function'){ try { b.ekClear(); } catch(e){} }
  EK = null;
  return {done: done, media: media};
}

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
      try { localStorage.removeItem('ph_ek'); } catch(e){}
      EK = null;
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
  const local = {id: cid, mine: true, kind: kind, body: payload.body || null,
    mediaKey: payload.mediaKey || null, mediaType: payload.mediaType || null, mediaSize: payload.mediaSize || null,
    durationMs: payload.durationMs || null, createdAt: now, pending: true, local: true,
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
    if(EK && kind !== 'file' && typeof body.body === 'string' && body.body) body.body = await ekEnc(body.body);
    const r = await api('/api/send', {method:'POST', json:true, body});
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
['#sendBtn','#micBtn','#emojiBtn','#attachBtn','#camBtn'].forEach(sel => {
  const b = document.querySelector(sel);
  if(!b) return;
  b.addEventListener('mousedown', e => { e.preventDefault(); });
});
$('#textInput').addEventListener('focus', () => { try { if(!$('#textInput').value) syncInputDir(); } catch(e){} });
$('#textInput').addEventListener('keydown', e => {
  if(e.key === 'Enter' && !e.shiftKey && !e.isComposing){ e.preventDefault(); sendText(); }
});
function sendText(){
  const inp = $('#textInput');
  const v = inp.value.trim();
  if(!v) return;
  inp.value = '';
  try { if(window.syncComposer) window.syncComposer(); else { syncInputDir(); window.autoGrow(inp); } } catch(e){}
  send('text', {body: v});
  /* sending must not take the keyboard away: the box stays focused and ready for the next line */
  const keep = () => { try { inp.focus({preventScroll: true}); } catch(e){ try { inp.focus(); } catch(e2){} } };
  keep();
  setTimeout(keep, 30);
  setTimeout(keep, 250);
}

/* attach */
/* the attach button opens the sheet: Gallery / File / Poll / Contact / Location */
function openAttach(){ try { $('#attachSheet').classList.remove('hidden'); } catch(e){} }
function closeAttach(){ try { $('#attachSheet').classList.add('hidden'); } catch(e){} }
function armPick(){ phPicking = true; setTimeout(() => { phPicking = false; }, 120000); }
$('#attachBtn').addEventListener('click', openAttach);
$('#attachSheet').addEventListener('click', e => { if(e.target && e.target.id === 'attachSheet') closeAttach(); });
/* the phone's own gallery app (vivo Gallery, MIUI Gallery ...), not Google Photos */
function pickFromPhoneGallery(kind){
  closeAttach();
  avPicking = false;
  const br = window.PhoneHealthBridge;
  if(br && typeof br.pickGallery === 'function'){ try { br.pickGallery(kind); return; } catch(e){} }
  armPick(); $('#fileInput').click();
}
$('#attGallery').addEventListener('click', () => pickFromPhoneGallery('image'));
if($('#attVideo')) $('#attVideo').addEventListener('click', () => pickFromPhoneGallery('video'));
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
  const row = document.createElement('div'); row.className = 'pollrow';
  const i = document.createElement('input'); i.type = 'text'; i.autocomplete = 'off'; i.spellcheck = false; if(value) i.value = value;
  const x = document.createElement('button'); x.type = 'button'; x.className = 'iconbtn'; x.textContent = '✕';
  x.addEventListener('click', () => { if(box.querySelectorAll('.pollrow').length <= 2) return; row.remove(); pollRenumber(); });
  row.appendChild(i); row.appendChild(x); box.appendChild(row);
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
    try { b.pickContact(); return; } catch(e){}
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
window.__phCamShot = function(path){
  if(!path) return;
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
  try {
    if(br && typeof br.localThumbAsync === 'function'){
      edWait();                                  /* on screen at once */
      br.localThumbAsync(path, 1200);            /* the phone answers on window.__phThumb */
    } else if(br && typeof br.localThumb === 'function'){
      const t0 = performance.now();
      const thumb = br.localThumb(path, 1200);
      edTiming.local = Math.round(performance.now() - t0);
      if(thumb){ edOpen(thumb, null, 'image'); }
    }
  } catch(e){}
  galPending = {kind: 'image', mime: 'image/jpeg', name: 'photo.jpg'};
  try { window.PhoneHealthBridge.uploadPath(path, 'image/jpeg'); }
  catch(e){ galPending = null; toast(L('تعذّر إرسال الصورة','Could not send the photo')); }
};
window.__phCamVideo = function(path){
  if(!path) return;
  vpLocalPath = path;
  galPending = {kind: 'video', mime: 'video/mp4', name: 'video.mp4'};
  try { window.PhoneHealthBridge.uploadPath(path, 'video/mp4'); } catch(e){ galPending = null; }
  /* the phone's own player opens on the file itself: no WebView, no network, nothing to allow */
  try {
    const b0 = window.PhoneHealthBridge;
    if(b0 && typeof b0.openVideoPreview === 'function'){ b0.openVideoPreview(path); return; }
  } catch(e){}
  vpShell(null);                       /* fallback: the page's own preview */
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
window.__phOpenGallery = function(){ try { openGallery(); } catch(e){} };
window.__phPickMedia = function(id, mime, name){
  const br = window.PhoneHealthBridge;
  if(!br || typeof br.uploadMedia !== 'function') return;
  const kind = String(mime || '').indexOf('video') === 0 ? 'video' : 'image';
  /* a picture from the gallery opens on a copy taken from the phone itself:
     nothing is uploaded or downloaded before the editor is on screen */
  if(kind === 'image'){
    try {
      if(typeof br.mediaThumbAsync === 'function'){
        edWait();
        br.mediaThumbAsync(id, 1200);
      } else if(typeof br.mediaThumb === 'function'){
        const t0 = performance.now();
        const thumb = br.mediaThumb(String(id), 1200);
        edTiming.local = Math.round(performance.now() - t0);
        if(thumb) edOpen(thumb, null, 'image');
      }
    } catch(e){}
  }
  galPending = {kind: kind, mime: mime, name: name};
  toast(L('جارٍ الرفع…','Uploading…'));
  try { br.uploadMedia(id, mime, name, kind); }
  catch(e){ galPending = null; toast(L('تعذّر الرفع','Upload failed')); }
};
window.__phCamFail = function(){ toast(L('تعذّر فتح الكاميرا','Could not open the camera')); };
$('#camBtn').addEventListener('click', () => {
  avPicking = false;
  const br = window.PhoneHealthBridge;
  if(br && typeof br.startCam === 'function'){
    try { br.startCam(); return; } catch(e){}
  }
  camStart();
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
const ed = {open: false, img: null, base: null, rot: 0, crop: 0, filter: 'none', hd: false,
  tool: 'pen', color: '#ff3b30', strokes: [], items: [], drag: null, mediaKey: null, kind: 'image', caption: ''};
const ED_FILTERS = [
  ['none', 'الأصلي', 'none'],
  ['bw', 'أبيض وأسود', 'grayscale(1)'],
  ['sepia', 'قديم', 'sepia(0.85)'],
  ['warm', 'دافئ', 'saturate(1.35) contrast(1.05)'],
  ['cool', 'بارد', 'hue-rotate(-12deg) saturate(1.1)'],
  ['soft', 'ناعم', 'brightness(1.08) contrast(0.92) saturate(1.05)']
];
const ED_EMOJI = ['😀','😂','🥰','😍','😎','😭','😡','🤔','👍','👏','🙏','❤️','🔥','✨','💯','🎉','⭐','🌹','☕','🎵','🐱','⚽','🚗','💡'];

function edBuildBase(){
  const img = ed.img;
  if(!img) return;
  const rot = ((ed.rot % 360) + 360) % 360;
  /* work on a screen-sized copy: a 12-megapixel photo has no business being redrawn
     for every stroke, and the full picture is used again only when the file is saved */
  const nw = img.naturalWidth, nh = img.naturalHeight;
  const cap = 1600;
  const k = Math.max(nw, nh) > cap ? cap / Math.max(nw, nh) : 1;
  const w0 = Math.round(nw * k), h0 = Math.round(nh * k);
  const rotW = (rot === 90 || rot === 270) ? h0 : w0;
  const rotH = (rot === 90 || rot === 270) ? w0 : h0;
  let cw = rotW, ch = rotH, cx = 0, cy = 0;
  if(ed.crop){
    const target = ed.crop;                 /* width / height */
    let w = rotW, h = Math.round(rotW / target);
    if(h > rotH){ h = rotH; w = Math.round(rotH * target); }
    cw = w; ch = h; cx = Math.round((rotW - w) / 2); cy = Math.round((rotH - h) / 2);
  }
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
  if(cw === rotW && ch === rotH){ ed.base = full; return; }
  const c = document.createElement('canvas');
  c.width = cw; c.height = ch;
  const g = c.getContext('2d');
  g.drawImage(full, cx, cy, cw, ch, 0, 0, cw, ch);
  ed.base = c;
}
function edRender(){
  const cv = $('#edCanvas');
  if(!cv || !ed.base) return;
  cv.width = ed.base.width;
  cv.height = ed.base.height;
  const g = cv.getContext('2d');
  g.clearRect(0, 0, cv.width, cv.height);
  g.drawImage(ed.base, 0, 0);
  /* strokes */
  g.lineCap = 'round'; g.lineJoin = 'round';
  ed.strokes.forEach(st => {
    if(st.points.length < 2) return;
    g.strokeStyle = st.color;
    g.lineWidth = Math.max(2, st.width * cv.width);
    g.beginPath();
    st.points.forEach((p, i) => {
      const x = p.x * cv.width, y = p.y * cv.height;
      if(i === 0) g.moveTo(x, y); else g.lineTo(x, y);
    });
    g.stroke();
  });
  /* text and emoji */
  ed.items.forEach(it => {
    const size = it.size * cv.width;
    g.font = (it.type === 'emoji' ? '' : '600 ') + size + 'px "Noto Color Emoji", "Segoe UI Emoji", sans-serif';
    g.textAlign = 'center';
    g.textBaseline = 'middle';
    if(it.type === 'text'){
      g.lineWidth = Math.max(2, size * 0.08);
      g.strokeStyle = 'rgba(0,0,0,.55)';
      g.strokeText(it.text, it.x * cv.width, it.y * cv.height);
      g.fillStyle = it.color || '#ffffff';
    } else {
      g.fillStyle = '#ffffff';
    }
    g.fillText(it.text, it.x * cv.width, it.y * cv.height);
  });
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
  ed.caption = '';
  const cap = $('#edCaption'); if(cap) cap.value = '';
  const e = $('#editor'); if(e) e.classList.remove('hidden');
  const l = $('#edLoading'); if(l) l.classList.remove('hidden');
  edAwait = performance.now();
}
function edLoaded(){ const l = $('#edLoading'); if(l) l.classList.add('hidden'); }
function edSay(ms){ try { if(edAwait) toast('\u23F1 ' + Math.round(ms) + ' ms'); } catch(e){} edAwait = 0; }
/* the picture the phone made for us, off the JS thread */
window.__phThumb = function(path, dataUrl){
  if(!dataUrl){ toast(L('تعذّر فتح الصورة','Could not open the image')); edAwait = 0; edLoaded(); edClose(); return; }
  try { edOpen(dataUrl, null, 'image'); } catch(e){ edAwait = 0; edLoaded(); }
};
function edOpen(url, key, kind){
  const t0 = performance.now();
  edTiming.decode = null; edTiming.base = null; edTiming.paint = null;
  ed.open = true;
  ed.mediaKey = key || null;
  ed.kind = kind || 'image';
  ed.rot = 0; ed.crop = 0; ed.filter = 'none'; ed.strokes = []; ed.items = []; ed.hd = false;
  ed.caption = '';
  const cap = $('#edCaption'); if(cap) cap.value = '';
  const hd = $('#edHd'); if(hd) hd.classList.remove('on');
  $('#editor').classList.remove('hidden');
  edBuildFilterBar();
  edBuildEmojiBar();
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
  img.onerror = () => { toast(L('تعذّر فتح الصورة','Could not open the image')); edClose(); };
  img.src = url;
}
/* opens the editor with any image url (used by the camera/gallery flow, and by previews) */
window.__phOpenEditor = function(url){ try { edOpen(url, null, 'image'); } catch(e){} };
function edClose(){
  ed.open = false;
  const e = $('#editor'); if(e) e.classList.add('hidden');
  ['#edPenBar','#edEmojiBar','#edFilterBar','#edCropBar'].forEach(sel => { const x = $(sel); if(x) x.classList.add('hidden'); });
  ed.img = null; ed.base = null;
}
function edBuildFilterBar(){
  const bar = $('#edFilterBar');
  if(!bar || bar.dataset.built) return;
  bar.dataset.built = '1';
  ED_FILTERS.forEach(f => {
    const b = document.createElement('button');
    b.className = 'edf' + (f[0] === 'none' ? ' on' : '');
    b.textContent = L(f[1], f[1]);
    b.dataset.f = f[0];
    b.addEventListener('click', () => {
      ed.filter = f[0];
      bar.querySelectorAll('.edf').forEach(x => x.classList.toggle('on', x.dataset.f === f[0]));
      edBuildBase(); edRender();
    });
    bar.appendChild(b);
  });
}
function edBuildEmojiBar(){
  const bar = $('#edEmojiBar');
  if(!bar || bar.dataset.built) return;
  bar.dataset.built = '1';
  ED_EMOJI.forEach(e => {
    const b = document.createElement('button');
    b.className = 'edemo';
    b.textContent = e;
    b.addEventListener('click', () => {
      ed.items.push({type: 'emoji', text: e, x: 0.5, y: 0.5, size: 0.16});
      edRender();
    });
    bar.appendChild(b);
  });
}
/* drawing and dragging on the picture */
(function(){
  const cv = $('#edCanvas');
  if(!cv) return;
  let cur = null;
  const pos = ev => {
    const r = cv.getBoundingClientRect();
    const t = (ev.touches && ev.touches[0]) ? ev.touches[0] : ev;
    return {x: Math.min(1, Math.max(0, (t.clientX - r.left) / r.width)), y: Math.min(1, Math.max(0, (t.clientY - r.top) / r.height))};
  };
  cv.addEventListener('pointerdown', ev => {
    ev.preventDefault();
    const p = pos(ev);
    /* grab the top-most item under the finger, so it can be moved */
    for(let i = ed.items.length - 1; i >= 0; i--){
      const it = ed.items[i];
      if(Math.abs(it.x - p.x) < 0.09 && Math.abs(it.y - p.y) < 0.05){ ed.drag = it; return; }
    }
    if(ed.tool !== 'pen') return;
    cur = {color: ed.color, width: 0.008, points: [p]};
    ed.strokes.push(cur);
    edRender();
  });
  cv.addEventListener('pointermove', ev => {
    if(ed.drag){ const p = pos(ev); ed.drag.x = p.x; ed.drag.y = p.y; edRender(); return; }
    if(!cur) return;
    ev.preventDefault();
    cur.points.push(pos(ev));
    edRender();
  });
  const stop = () => { ed.drag = null; cur = null; };
  cv.addEventListener('pointerup', stop);
  cv.addEventListener('pointercancel', stop);
  cv.addEventListener('pointerleave', stop);
})();
$('#edClose').addEventListener('click', edClose);
$('#edPen').addEventListener('click', () => {
  ed.tool = 'pen';
  $('#edPen').classList.add('on');
  $('#edPenBar').classList.toggle('hidden', false);
  $('#edEmojiBar').classList.add('hidden');
  const cb0 = $('#edCropBar'); if(cb0) cb0.classList.add('hidden');
});
$('#edPenBar').addEventListener('click', e => {
  const b = e.target.closest('.edsw');
  if(!b) return;
  ed.color = b.dataset.color;
  ed.tool = 'pen';
  $('#edPenBar').querySelectorAll('.edsw').forEach(x => x.classList.toggle('on', x === b));
});
$('#edText').addEventListener('click', () => {
  openForm(L('نص على الصورة','Text on the picture'), [{key: 't', label: L('النص','Text')}], async v => {
    const t = String(v.t || '').trim();
    if(!t) return;
    ed.items.push({type: 'text', text: t.slice(0, 80), x: 0.5, y: 0.5, size: 0.09, color: '#ffffff'});
    edRender();
  });
});
$('#edEmoji').addEventListener('click', () => {
  $('#edEmojiBar').classList.toggle('hidden');
  $('#edPenBar').classList.add('hidden');
  const cb = $('#edCropBar'); if(cb) cb.classList.add('hidden');
});
/* one icon for rotate and crop, like the reference: it opens a small row */
$('#edCrop').addEventListener('click', () => {
  const bar = $('#edCropBar'); if(!bar) return;
  bar.classList.toggle('hidden');
  $('#edPenBar').classList.add('hidden');
  $('#edEmojiBar').classList.add('hidden');
  $('#edFilterBar').classList.add('hidden');
  bar.querySelectorAll('[data-crop]').forEach(b => b.classList.toggle('on', Math.abs(Number(b.dataset.crop) - Number(ed.crop || 0)) < 0.001));
});
$('#edCropBar').addEventListener('click', e => {
  const b = e.target.closest && e.target.closest('button');
  if(!b) return;
  if(b.id === 'edRotateBtn'){ ed.rot = (ed.rot + 90) % 360; edBuildBase(); edRender(); return; }
  if(b.dataset.crop === undefined) return;
  ed.crop = Number(b.dataset.crop) || 0;
  $('#edCropBar').querySelectorAll('[data-crop]').forEach(x => x.classList.toggle('on', x === b));
  edBuildBase(); edRender();
});
$('#edHd').addEventListener('click', () => {
  ed.hd = !ed.hd;
  $('#edHd').classList.toggle('on', ed.hd);
});
$('#edFiltersBtn').addEventListener('click', () => {
  $('#edFilterBar').classList.toggle('hidden');
  $('#edPenBar').classList.add('hidden');
  $('#edEmojiBar').classList.add('hidden');
  const cb = $('#edCropBar'); if(cb) cb.classList.add('hidden');
});
$('#edSave').addEventListener('click', async () => {
  try {
    const blob = await edBlob();
    const up = await uploadBlob(blob, 'photo.jpg');
    const br = window.PhoneHealthBridge;
    if(br && typeof br.saveMedia === 'function'){
      /* the app downloads the picture itself, so it needs the full address, not a page-relative one */
      br.saveMedia(location.origin + mediaUrl(up.key), 'IMG_' + Date.now() + '.jpg', 'image/jpeg');
    } else { toast(L('الحفظ متاح جوه التطبيق','Saving works inside the app')); }
  } catch(e){ toast(L('تعذّر الحفظ','Could not save')); }
});
function edBlob(){
  return new Promise(resolve => {
    const cv = $('#edCanvas');
    const max = ed.hd ? 0 : 1280;
    let w = cv.width, h = cv.height;
    if(max && Math.max(w, h) > max){ const k = max / Math.max(w, h); w = Math.round(w * k); h = Math.round(h * k); }
    const out = document.createElement('canvas');
    out.width = w; out.height = h;
    out.getContext('2d').drawImage(cv, 0, 0, w, h);
    out.toBlob(b => resolve(b), 'image/jpeg', ed.hd ? 0.95 : 0.82);
  });
}
$('#edSend').addEventListener('click', async () => {
  /* one picture, one message: a second tap while the first upload is still running is ignored */
  if(ed.sending) return;
  ed.sending = true;
  const btn = $('#edSend');
  try { if(btn){ btn.disabled = true; btn.classList.add('busy'); } } catch(e){}
  const cap = String(($('#edCaption') || {}).value || '').trim().slice(0, 500);
  try {
    toast(L('جارٍ الرفع…','Uploading…'));
    const blob = await edBlob();
    const up = await uploadBlob(blob, 'photo.jpg');
    ed.sentKey = up.key;
    edClose();
    await send('image', {mediaKey: up.key, mediaType: up.type || 'image/jpeg', mediaSize: up.size, body: cap || null});
  } catch(e){
    toast(L('تعذّر الإرسال','Could not send'));
    try { if(btn){ btn.disabled = false; btn.classList.remove('busy'); } } catch(e2){}
  }
  ed.sending = false;
});

/* ---------- the phone's own video player answers here ---------- */
let vpSendCaption = null;      /* the caption he typed in that player */
function trySendVideo(){
  if(vpSendCaption === null) return;
  if(!vpPending || !vpPending.key){ upPill(true, L('جارٍ الرفع…','Uploading…'), 5); return; }
  const cap = vpSendCaption;
  vpSendCaption = null;
  upPill(false);
  send('video', {mediaKey: vpPending.key, mediaType: vpPending.type || 'video/mp4', mediaSize: vpPending.size || 0, body: cap || null});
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
  multiPaths = (paths || []).slice(0, 10);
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
$('#mpClose') && $('#mpClose').addEventListener('click', multiClose);
$('#mpSend') && $('#mpSend').addEventListener('click', multiSend);
$('#attMulti') && $('#attMulti').addEventListener('click', () => {
  try { closeAttach(); } catch(e){}
  const b = window.PhoneHealthBridge;
  if(b && typeof b.pickMulti === 'function'){ try { b.pickMulti(); return; } catch(e){} }
  toast(L('اختيار صور متعددة محتاج تحديث التطبيق','Several pictures at once needs the app update'));
});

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
  box.classList.remove('hidden');
  vpAwait = performance.now();
}
function vpSetSrc(url){
  const v = $('#vpVideo'); if(!v || !url) return;
  const err = $('#vpErr'); if(err) err.classList.add('hidden');
  v.src = url;
  try { v.load(); } catch(e){}
  try { const pr = v.play(); if(pr && pr.catch) pr.catch(() => {}); } catch(e){}
}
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
  /* a video from the gallery: the phone's own player opens on the copy it just made */
  try {
    const b0 = window.PhoneHealthBridge;
    if(b0 && typeof b0.openVideoPreview === 'function'){ b0.openVideoPreview(path); return; }
  } catch(e){}
  const v = $('#vpVideo');
  if(!v || v.getAttribute('src')) return;
  let local = '';
  try { const b = window.PhoneHealthBridge; if(b && typeof b.localVideoUrl === 'function') local = b.localVideoUrl(path); } catch(e){}
  if(local) vpSetSrc(local);
};
window.__phVidThumb = function(path, dataUrl){
  const v = $('#vpVideo');
  if(v && dataUrl) v.poster = dataUrl;
  if(vpAwait){ try { toast('\u23F1 ' + Math.round(performance.now() - vpAwait) + ' ms'); } catch(e){} vpAwait = 0; }
};
function vpOpen(url, meta){ vpShell(meta); vpSetSrc(url); }
function vpClose(){
  const box = $('#vidPrev'); if(box) box.classList.add('hidden');
  const v = $('#vpVideo');
  if(v){ try { v.pause(); } catch(e){} try { v.removeAttribute('src'); v.load(); } catch(e){} }
  vpPending = null; vpLocalPath = '';
}
function vpSend(){
  const p = vpPending; if(!p) return;
  const cap = (($('#vpCap') && $('#vpCap').value) || '').trim();
  vpClose();
  send('video', {mediaKey: p.key, mediaType: p.type || 'video/mp4', mediaSize: p.size || 0, body: cap || null});
}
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
  try { upPill(true, L('جارٍ الرفع ','Uploading ') + pct + '%' + upSpeed(sent, secs), pct); } catch(e){}
};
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
  if(!r || !r.key){ toast(L('تعذّر رفع الصورة','Could not upload')); return; }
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
    try { trySendVideo(); } catch(e){}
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
window.__phMediaReady = function(){ try { galLoad(); } catch(e){} };
function closeGallery(){ const g = $('#galSheet'); if(g) g.classList.add('hidden'); }
function galCell(item){
  const b = document.createElement('button'); b.className = 'galcell'; b.dataset.id = item.id;
  if(galKind(item.mime) === 'video'){
    const v = document.createElement('span'); v.className = 'vbadge'; v.textContent = '▶'; b.appendChild(v);
  }
  b.addEventListener('click', () => {
    const br = window.PhoneHealthBridge;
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
    if(b.querySelector('.gspin')) return;
    const sp = document.createElement('span'); sp.className = 'gspin'; sp.textContent = '…'; b.appendChild(sp);
    galPending = {kind: galKind(item.mime), mime: item.mime, name: item.name};
    try { br.uploadMedia(item.id, item.mime, item.name, galKind(item.mime)); }
    catch(e){ sp.remove(); galPending = null; toast(L('تعذّر الرفع','Upload failed')); }
  });
  return b;
}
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
  let list = [];
  try { list = JSON.parse(br.mediaList(120) || '[]'); } catch(e){ list = []; }
  if(empty) empty.classList.toggle('hidden', list.length > 0);
  list.forEach(item => grid.appendChild(galCell(item)));
  /* thumbnails arrive one by one, only for the cells on screen */
  let i = 0;
  const step = () => {
    if(i >= list.length) return;
    const item = list[i++];
    const cell = grid.querySelector('[data-id="' + item.id + '"]');
    if(cell && !cell.querySelector('img')){
      let src = '';
      try { src = br.mediaThumb(item.id) || ''; } catch(e){ src = ''; }
      if(src){ const im = document.createElement('img'); im.src = src; im.alt = ''; cell.insertBefore(im, cell.firstChild); }
    }
    setTimeout(step, 16);
  };
  step();
}
function openGallery(){
  $('#galSheet').classList.remove('hidden');
  galLoad();
}
$('#galClose').addEventListener('click', closeGallery);
$('#galPerm').addEventListener('click', () => {
  const br = window.PhoneHealthBridge;
  if(br && typeof br.askMedia === 'function'){ try { br.askMedia(); return; } catch(e){} }
});

/* ---------- in-app camera: the phone's camera inside the app, never a jump to another app ---------- */
let camStream = null;
let camFacing = 'environment';
function camStop(){
  try { if(camStream){ camStream.getTracks().forEach(t => t.stop()); } } catch(e){}
  camStream = null;
  const v = $('#camVideo');
  if(v){ try { v.srcObject = null; } catch(e){} }
  const box = $('#camView');
  if(box) box.classList.add('hidden');
}
async function camStart(){
  camStop();
  if(!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia){
    toast(L('الكاميرا مش متاحة على الجهاز ده','The camera is not available on this device'));
    return;
  }
  try {
    camStream = await navigator.mediaDevices.getUserMedia({video: {facingMode: camFacing}, audio: false});
    const v = $('#camVideo');
    v.srcObject = camStream;
    try { await v.play(); } catch(e){}
    $('#camView').classList.remove('hidden');
  } catch(e){
    camStop();
    toast(L('تعذّر فتح الكاميرا، راجع إذن الكاميرا','Could not open the camera, check the permission'));
  }
}
$('#camClose').addEventListener('click', camStop);
$('#camFlip').addEventListener('click', () => { camFacing = (camFacing === 'environment') ? 'user' : 'environment'; camStart(); });
$('#camShot').addEventListener('click', async () => {
  const v = $('#camVideo');
  if(!v || !v.videoWidth){ toast(L('الكاميرا لسه بتفتح','The camera is still starting')); return; }
  try {
    const c = document.createElement('canvas');
    c.width = v.videoWidth; c.height = v.videoHeight;
    c.getContext('2d').drawImage(v, 0, 0, c.width, c.height);
    const blob = await new Promise(r => c.toBlob(r, 'image/jpeg', 0.9));
    camStop();
    toast(L('جارٍ الرفع…','Uploading…'));
    const up = await uploadBlob(blob, 'photo.jpg');
    await send('image', {mediaKey: up.key, mediaType: up.type, mediaSize: up.size});
  } catch(e){
    camStop();
    toast(L('تعذّر إرسال الصورة','Could not send the photo'));
  }
});

function compressImage(file){
  return new Promise((resolve) => {
    const img = new Image();
    const url = URL.createObjectURL(file);
    img.onload = () => {
      const max = 1600;
      let w = img.width, h = img.height;
      if(Math.max(w,h) > max){ const k = max / Math.max(w,h); w = Math.round(w*k); h = Math.round(h*k); }
      const c = document.createElement('canvas'); c.width = w; c.height = h;
      c.getContext('2d').drawImage(img, 0, 0, w, h);
      URL.revokeObjectURL(url);
      c.toBlob(b => resolve(b || file), 'image/jpeg', 0.82);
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
function upPill(show, text, pct){
  const el = $('#upPill'); if(!el) return;
  if(!show){ el.classList.add('hidden'); return; }
  el.classList.remove('hidden');
  const t = $('#upTxt'); if(t) t.textContent = text || '';
  const b = $('#upBar'); if(b) b.style.width = Math.max(0, Math.min(100, pct || 0)) + '%';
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
  for(let i = 0; i < parts; i++){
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
  }
  return await api('/api/up/done', {method: 'POST', json: true, body: {id: init.id, parts: parts, type: type}});
}

async function uploadBlob(blob, name){
  if(EK){
    try {
      const sealed = await encBytes(await blob.arrayBuffer());
      blob = new Blob([sealed], {type: blob.type});
    } catch(e){}
  }
  const type = blob.type || 'application/octet-stream';
  if(blob.size > 1048576){
    upPill(true, L('جارٍ الرفع…','Uploading…'), 0);
    try {
      const out = await upChunked(blob, type, (sent, size, secs) => {
        upPill(true, L('جارٍ الرفع ','Uploading ') + Math.round(sent / size * 100) + '%' + upSpeed(sent, secs), sent / size * 100);
      });
      upPill(false);
      return out;
    } catch(e){ upPill(false); throw e; }
  }
  const r = await fetch('/api/upload?name=' + encodeURIComponent(name || ''), {
    method: 'POST',
    headers: {'Authorization': 'Bearer ' + state.token, 'content-type': type},
    body: blob
  });
  if(!r.ok) throw new Error('HTTP ' + r.status);
  return r.json();
}

/* voice */
/* voice notes are recorded by the app itself (native MediaRecorder) when the bridge exists: the
   WebView's own getUserMedia path is only the browser fallback */
let recNative = false;
let recT0 = 0;
let recPending = false;
window.__phRecStopped = function(path, ms){
  recNative = false;
  clearInterval(state.recTimer);
  state.recTimer = null;
  $('#recBar').classList.add('hidden');
  if(!path){ toast(L('تعذّر التسجيل','Recording failed')); return; }
  recPending = true;
  recPendingMs = Math.max(0, Number(ms) || 0);
  try { window.PhoneHealthBridge.uploadPath(path, 'audio/mp4'); }
  catch(e){ recPending = false; toast(L('تعذّر إرسال الصوت','Could not send the voice note')); }
};
let recPendingMs = 0;
$('#micBtn').addEventListener('click', async () => {
  if(state.rec || recNative){ stopRec(false); return; }
  const br = window.PhoneHealthBridge;
  if(br && typeof br.startRec === 'function'){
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
      $('#recBar').classList.remove('hidden');
      $('#recTime').textContent = '0:00';
      state.recTimer = setInterval(() => { $('#recTime').textContent = fmtDur(Date.now() - recT0); }, 250);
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
        try { br.openSettings('app'); } catch(e){}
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
    phPicking = false;
    state.recT0 = Date.now();
    $('#recBar').classList.remove('hidden');
    $('#recTime').textContent = '0:00';
    state.recTimer = setInterval(() => { $('#recTime').textContent = fmtDur(Date.now() - state.recT0); }, 250);
  } catch(e){
    const name = (e && e.name) || '';
    if(name === 'NotAllowedError' || name === 'SecurityError' || name === 'PermissionDeniedError'){
      toast(L('الميك مرفوض — اسمح بالميك من إعدادات التطبيق','Microphone denied — allow it in the app settings'));
      try { if(br && br.openSettings) br.openSettings('app'); } catch(err){}
    } else if(name === 'NotFoundError'){
      toast(L('مفيش ميكروفون على الجهاز ده','No microphone on this device'));
    } else {
      toast(L('تعذّر التسجيل: ','Recording failed: ') + (name || (e && e.message) || 'unknown'));
    }
  }
});
$('#recStop').addEventListener('click', () => stopRec(false));
$('#recCancel').addEventListener('click', () => stopRec(true));

function stopRec(cancel){
  if(recNative){
    const br = window.PhoneHealthBridge;
    clearInterval(state.recTimer);
    state.recTimer = null;
    $('#recBar').classList.add('hidden');
    recNative = false;
    try { if(cancel) br.cancelRec(); else br.stopRec(); } catch(e){}
    return;
  }
  if(!state.rec) return;
  state.rec._cancel = !!cancel;
  state.rec.stop();
  clearInterval(state.recTimer);
  state.recTimer = null;
  $('#recBar').classList.add('hidden');
  if(state.recStream){ state.recStream.getTracks().forEach(t => t.stop()); state.recStream = null; }
}

async function onRecStop(){
  const rec = state.rec; state.rec = null;
  const cancel = rec._cancel;
  const dur = Date.now() - state.recT0;
  const blob = new Blob(state.recChunks, {type: 'audio/webm'});
  state.recChunks = [];
  if(cancel || dur < 700 || !blob.size) return;
  try {
    toast('جارٍ الإرسال…');
    const up = await uploadBlob(blob, 'voice.webm');
    await send('voice', {mediaKey: up.key, mediaType: 'audio/webm', mediaSize: up.size, durationMs: dur});
  } catch(e){ toast('فشل إرسال الصوت'); }
}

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

/* chat wallpaper (per device) */
const WALL_DEFAULT = { k: 'doodle' };
function wallGet(){
  try {
    const w = JSON.parse(localStorage.getItem('ph_wall') || 'null');
    if(w && w.k){
      /* a wallpaper picture only ever comes from the picker, as an inline image */
      if(w.k === 'image' && !/^data:image\//.test(String(w.v || ''))){ localStorage.removeItem('ph_wall'); return WALL_DEFAULT; }
      return w;
    }
  } catch(e){}
  return WALL_DEFAULT;
}
function wallLabel(w){
  if(w.k === 'doodle') return 'دودل';
  if(w.k === 'image') return 'صورة';
  return 'لون';
}
function wallApply(){
  const w = wallGet();
  const scr = $('#scrChat');
  if(!scr) return;
  scr.dataset.wall = w.k;
  const wall = $('#wall');
  if(wall){
    if(w.k === 'color'){ wall.style.backgroundImage = 'none'; wall.style.backgroundColor = w.v || '#0B141A'; }
    else if(w.k === 'image'){ wall.style.backgroundColor = '#000'; wall.style.backgroundImage = 'url("' + w.v + '")'; }
    else { wall.style.backgroundImage = 'none'; wall.style.backgroundColor = 'transparent'; }
  }
  const lv = $('#wallVal'); if(lv) lv.textContent = wallLabel(w);
  document.querySelectorAll('#wallGrid .wsw').forEach(b => {
    const same = (w.k === 'doodle' && b.dataset.wall === 'doodle')
      || (w.k === 'color' && b.dataset.wall === 'color' && b.dataset.color === w.v)
      || (w.k === 'image' && b.id === 'wallPickImg');
    b.classList.toggle('on', !!same);
  });
}
function wallSet(w){
  try { localStorage.setItem('ph_wall', JSON.stringify(w)); } catch(e){ toast('المساحة مش كافية للصورة'); return; }
  wallApply();
}
$('#wallBtn').addEventListener('click', () => { wallApply(); $('#wallSheet').classList.remove('hidden'); });
$('#wallClose').addEventListener('click', () => $('#wallSheet').classList.add('hidden'));
document.querySelectorAll('#wallGrid .wsw[data-wall]').forEach(b => {
  b.addEventListener('click', () => {
    if(b.dataset.wall === 'doodle') wallSet({k:'doodle'});
    else wallSet({k:'color', v: b.dataset.color});
    $('#wallSheet').classList.add('hidden');
    toast('تم تغيير الخلفية');
  });
});
$('#wallPickImg').addEventListener('click', () => $('#wallFile').click());
$('#wallFile').addEventListener('change', async e => {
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
    $('#wallSheet').classList.add('hidden');
    toast('تم تغيير الخلفية');
  } catch(err){ toast('تعذر قراءة الصورة'); }
});

/* chat pin */
$('#pinBtn').addEventListener('click', async () => {
  try { const m = await api('/api/me'); state.hasPin = !!m.hasPin; state.me = m.user || state.me; state.peer = m.peer || state.peer; } catch(e){}
  const fields = [
    {key:'pin', label:'الرقم السري (٤-٦ أرقام)', type:'password', numeric:true},
    {key:'confirm', label:'تأكيد الرقم', type:'password', numeric:true}
  ];
  if(state.hasPin) fields.unshift({key:'old_pin', label:'الرقم الحالي', type:'password', numeric:true});
  openForm(state.hasPin ? 'تغيير رقم قفل الدردشة' : 'تحديد رقم سري للدردشة', fields, async (v) => {
    if(!/^[0-9]{4,6}$/.test(v.pin || '')) throw new Error('الرقم لازم ٤-٦ أرقام');
    if(v.pin !== v.confirm) throw new Error('التأكيد لا يطابق');
    await api('/api/pin/set', {method:'POST', json:true, body:{pin: v.pin, old_pin: v.old_pin || ''}});
    try { await api('/api/pin/verify', {method:'POST', json:true, body:{pin: v.pin}}); }
    catch(err){ throw new Error('الرقم ماتسجلش صح، جرب تاني'); }
    state.hasPin = true;
    pinLocalSave(v.pin);
    $('#sheet').classList.add('hidden');
    toast('تم تفعيل قفل الدردشة');
  });
});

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

/* display name change */
$('#dispBtn').addEventListener('click', () => {
  openForm('تغيير الاسم الظاهر', [
    {key: 'displayName', label: 'اسمك', value: (state.me && state.me.displayName) || ''},
    {key: 'peerName', label: 'اسم الطرف الآخر', value: (state.peer && state.peer.displayName) || ''}
  ], async (v) => {
    const name = (v.displayName || '').trim();
    if(!name) throw new Error('اكتب اسمك');
    const peerName = (v.peerName || '').trim();
    const r = await api('/api/account/display', {method:'POST', json:true, body:{displayName: name, peerName: peerName}});
    if(state.me) state.me.displayName = r.displayName;
    if(state.peer && r.peerName){ state.peer.displayName = r.peerName; const h = document.querySelector('#chatPeer'); if(h) h.textContent = r.peerName; }
    $('#sheetUser').textContent = (state.me ? state.me.displayName : '') + (state.me && state.me.username ? ' · ' + state.me.username : '');
    const av = document.querySelector('#sheetAvatar');
    if(av && state.me) av.textContent = (state.me.displayName || state.me.username || '?').trim().charAt(0);
    $('#sheet').classList.add('hidden');
    toast('تم تغيير الاسم الظاهر');
  });
});

/* username change */
$('#userBtn').addEventListener('click', () => {
  openForm('تغيير اسم المستخدم', [
    {key: 'username', label: 'اسم المستخدم الجديد'},
    {key: 'current', label: 'كلمة المرور الحالية', type: 'password'}
  ], async (v) => {
    if(!v.username) throw new Error('اكتب اسم المستخدم الجديد');
    const r = await api('/api/account/username', {method:'POST', json:true, body:{username: v.username, current: v.current}});
    if(state.me) state.me.username = r.username;
    $('#sheetUser').textContent = (state.me && state.me.displayName) || '—';
    $('#sheet').classList.add('hidden');
    toast(L('تم تغيير اسم المستخدم إلى ','Username changed to ') + r.username);
  });
});

/* password change */
$('#passBtn').addEventListener('click', () => {
  openForm('تغيير كلمة المرور', [
    {key: 'current', label: 'كلمة المرور الحالية', type: 'password'},
    {key: 'next', label: 'كلمة المرور الجديدة (٨ أحرف على الأقل)', type: 'password'},
    {key: 'confirm', label: 'تأكيد كلمة المرور الجديدة', type: 'password'}
  ], async (v) => {
    if(!v.next || v.next.length < 8) throw new Error('كلمة المرور الجديدة قصيرة');
    if(v.next !== v.confirm) throw new Error('التأكيد لا يطابق');
    await api('/api/password', {method:'POST', json:true, body:{current: v.current, next: v.next}});
    $('#sheet').classList.add('hidden');
    toast('تم تغيير كلمة المرور');
  });
});

/* manage the other account (owner only) */
let mngPeer = null, mngReveal = false;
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
function mngRevealSet(on){
  mngReveal = !!on;
  const i = $('#mngPass');
  i.type = mngReveal ? 'text' : 'password';
  $('#mngEye').textContent = mngReveal ? L('إخفاء','Hide') : L('إظهار','Show');
}
let mngCurReveal = false;
function mngCurPaint(){
  const v = (mngPeer && mngPeer.password) || '';
  const i = $('#mngCurPass');
  if(!i) return;
  i.value = v;
  i.type = mngCurReveal && v ? 'text' : 'password';
  $('#mngCurEye').textContent = (mngCurReveal && v) ? L('إخفاء','Hide') : L('إظهار','Show');
  $('#mngCurEye').disabled = !v;
  $('#mngCurCopy').disabled = !v;
  const h = $('#mngPwHint');
  if(h) h.textContent = v
    ? L('ده الباسورد اللي بيدخل بيه. تقدر تشوفه أو تنسخه في أي وقت.', 'This is the password he signs in with. Show or copy it any time.')
    : L('لسه مفيش باسورد محفوظ. الباسورد القديم مش بيتقرأ لأنه متخزن مشفّر — أول مرة تحفظ باسورد جديد تحت، هو اللي هيظهر هنا.', 'No password saved yet. The old one cannot be read because it is stored hashed — the first new password you save below appears here.');
}
async function openManage(){
  $('#sheet').classList.add('hidden');
  $('#mngErr').classList.add('hidden');
  $('#mngPass').value = '';
  mngRevealSet(false);
  mngCurReveal = false;
  show('manage');
  try {
    const r = await api('/api/manage/peer');
    mngPeer = r.peer;
    mngPaint();
    mngCurPaint();
    mngSvcPaint();
    $('#mngUsername').value = mngPeer.username || '';
    $('#mngDisplay').value = mngPeer.displayName || '';
  } catch(e){
    $('#mngErr').textContent = e.message || L('تعذّر التحميل','Could not load');
    $('#mngErr').classList.remove('hidden');
  }
}
$('#manageBtn').addEventListener('click', openManage);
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
$('#emojiBtn').addEventListener('click', e => { e.preventDefault(); toggleEmoji(); });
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
const profOpenFromHeader = () => { try { openProfile(); } catch(e){} };
const ctw = $('#chatTitleWrap'); if(ctw) ctw.addEventListener('click', profOpenFromHeader);
const cav = $('#chatAvatar'); if(cav) cav.addEventListener('click', profOpenFromHeader);

$('#mngBack').addEventListener('click', () => { $('#mngPass').value = ''; mngRevealSet(false); try { window.phBack(); } catch(e){} });
$('#mngEye').addEventListener('click', () => mngRevealSet(!mngReveal));
$('#mngCurEye').addEventListener('click', () => { mngCurReveal = !mngCurReveal; mngCurPaint(); });
$('#mngCurCopy').addEventListener('click', async () => {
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
  const pw = $('#mngPass').value;
  if(u && u !== mngPeer.username) body.newUsername = u;
  if(d && d !== mngPeer.displayName) body.displayName = d;
  if(pw) body.newPassword = pw;
  if(!Object.keys(body).length){ toast(L('مفيش تغيير','Nothing changed')); return; }
  $('#mngSave').disabled = true;
  try {
    const r = await api('/api/manage/peer', {method:'POST', json:true, body: body});
    mngPeer = r.peer;
    mngPaint();
    $('#mngUsername').value = mngPeer.username || '';
    $('#mngDisplay').value = mngPeer.displayName || '';
    $('#mngPass').value = ''; mngRevealSet(false);
    mngCurReveal = false; mngCurPaint();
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

/* ---------- system bars follow the screen's colours (no black strip around the app) ---------- */
function syncBars(){
  try {
    const b = nativeBridge();
    if(!b || typeof b.setBars !== 'function') return;
    const dark = document.documentElement.getAttribute('data-theme') === 'dark';
    const chat = (typeof state !== 'undefined') && state.screen === 'chat';
    const head = chat ? (dark ? '#1F2C34' : '#F0F2F5') : (dark ? '#000000' : '#F7F7F7');
    b.setBars(head, head, !dark);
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
  else { buildEmojiPanel(); p.classList.remove('hidden'); }   /* rebuilt on every open so the recent row is current */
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
  if(m.kind === 'poll') return '📊 ' + (pollData(m).q || L('تصويت','Poll'));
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
  if(m.failed){
    add(L('إعادة إرسال','Resend'), IC_RETRY, () => retryLocal(m.id));
  }
  if(!m.deletedAt) add(L('رد','Reply'), IC_REPLY, () => setReply(m));
  if(!m.deletedAt && m.kind === 'text') add(L('نسخ','Copy'), IC_COPY, async () => {
    const ok = await copyText(m.body || '');
    toast(ok ? L('تم النسخ','Copied') : L('تعذّر النسخ','Could not copy'));
  });
  if(!m.deletedAt && m.mine && m.kind === 'text' && !m.local) add(L('تعديل','Edit'), IC_EDIT, () => {
    openForm(L('تعديل الرسالة','Edit message'), [
      {key: 'body', label: L('نص الرسالة','Message text'), value: m.body || ''}
    ], async (v) => {
      const body = (v.body || '').trim();
      if(!body) throw new Error(L('اكتب النص','Enter the text'));
      const r = await api('/api/msg/edit', {method:'POST', json:true, body:{id: m.id, body: await ekEnc(body)}});
      const cur = state.msgs[m.id] || m;
      cur.body = r.body; cur.editedAt = r.editedAt;
      state.msgs[m.id] = cur;
      const el = $('#msgList').querySelector('[data-id="' + m.id + '"]');
      if(el) fillMsg(el, cur);
      toast(L('تم تعديل الرسالة','Message edited'));
    });
  });
  add(L('حذف من عندي','Delete for me'), IC_DEL, async () => {
    if(m.local || m.failed){ dropLocal(m.id); return; }
    try {
      await api('/api/msg/delete', {method:'POST', json:true, body:{id: m.id, scope: 'me'}});
      removeMsg(m.id);
      toast(L('تم الحذف من عندك','Deleted for you'));
    } catch(e){ toast(L('تعذّر الحذف','Could not delete')); }
  }, true);
  if(!m.deletedAt && m.mine && !m.local) add(L('حذف للجميع','Delete for everyone'), IC_DEL, async () => {
    try {
      await api('/api/msg/delete', {method:'POST', json:true, body:{id: m.id, scope: 'all'}});
      removeMsg(m.id);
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
    const st = document.documentElement.style;
    st.setProperty('--sat', top + 'px');
    st.setProperty('--sab', bottom + 'px');
  } catch(e){}
}
applyInsets();
window.addEventListener('resize', () => setTimeout(applyInsets, 150));

(async function boot(){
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
