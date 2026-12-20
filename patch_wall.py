import re

# ---------- index.html ----------
p = "src/index.html"
s = open(p).read()

# 1. wallpaper layer inside the chat screen
old = '''<section id="scrChat" class="screen hidden">
    <header class="chat-top">'''
new = '''<section id="scrChat" class="screen hidden" data-wall="doodle">
    <div id="wall"></div>
    <header class="chat-top">'''
assert old in s
s = s.replace(old, new, 1)

# 2. settings row
old = '<button class="srow" id="dispBtn">'
new = '''<button class="srow" id="wallBtn"><span class="ic blue"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="18" height="16" rx="3"/><circle cx="9" cy="9.5" r="1.6"/><path d="M4 17l4.5-4.5 3.5 3.5 3-3L20 18"/></svg></span><span class="slabel">خلفية الدردشة</span><span class="svalue" id="wallVal">دودل</span><span class="chev">›</span></button>
        <button class="srow" id="dispBtn">'''
assert old in s
s = s.replace(old, new, 1)

# 3. wallpaper picker sheet
old = '''  <!-- ============ FORM MODAL ============ -->'''
new = '''  <!-- ============ WALLPAPER PICKER ============ -->
  <div class="sheet hidden" id="wallSheet">
    <div class="sheet-in">
      <div class="sheet-head"><b>خلفية الدردشة</b><button class="iconbtn" id="wallClose">✕</button></div>
      <div class="wallgrid" id="wallGrid">
        <button class="wsw" data-wall="doodle"><i class="wsw-doodle"></i><b>دودل</b></button>
        <button class="wsw" data-wall="color" data-color="#0B141A"><i style="background:#0B141A"></i></button>
        <button class="wsw" data-wall="color" data-color="#111B21"><i style="background:#111B21"></i></button>
        <button class="wsw" data-wall="color" data-color="#0A2E24"><i style="background:#0A2E24"></i></button>
        <button class="wsw" data-wall="color" data-color="#0D1B2A"><i style="background:#0D1B2A"></i></button>
        <button class="wsw" data-wall="color" data-color="#241B2F"><i style="background:#241B2F"></i></button>
        <button class="wsw" data-wall="color" data-color="#EFEAE2"><i style="background:#EFEAE2"></i></button>
        <button class="wsw" data-wall="color" data-color="#F0F2F5"><i style="background:#F0F2F5"></i></button>
        <button class="wsw" data-wall="color" data-color="#E7F3E9"><i style="background:#E7F3E9"></i></button>
        <button class="wsw" data-wall="color" data-color="#F6ECEA"><i style="background:#F6ECEA"></i></button>
        <button class="wsw" data-wall="color" data-color="#FFFFFF"><i style="background:#FFFFFF"></i></button>
        <button class="wsw" id="wallPickImg"><i class="wsw-plus">+</i><b>من الجهاز</b></button>
      </div>
      <input id="wallFile" type="file" accept="image/*" hidden>
      <p class="wallnote">الخلفية بتتحفظ على الجهاز ده بس.</p>
    </div>
  </div>

  <!-- ============ FORM MODAL ============ -->'''
assert old in s
s = s.replace(old, new, 1)
open(p, "w").write(s)
print("html ok")

# ---------- styles.css ----------
p = "src/styles.css"
s = open(p).read()
old = '''#scrChat::before{content:"";position:absolute;inset:0;z-index:0;pointer-events:none;background:var(--wa-doodle);
  -webkit-mask-image:url(/doodle.svg);mask-image:url(/doodle.svg);
  -webkit-mask-repeat:repeat;mask-repeat:repeat;
  -webkit-mask-size:340px 340px;mask-size:340px 340px}'''
new = '''#scrChat::before{content:"";position:absolute;inset:0;z-index:0;pointer-events:none;background:var(--wa-doodle);display:none;
  -webkit-mask-image:url(/doodle.svg);mask-image:url(/doodle.svg);
  -webkit-mask-repeat:repeat;mask-repeat:repeat;
  -webkit-mask-size:340px 340px;mask-size:340px 340px}
#scrChat[data-wall="doodle"]::before{display:block}
#wall{position:absolute;inset:0;z-index:0;pointer-events:none;background-repeat:no-repeat;background-position:center;background-size:cover}
#wall::after{content:"";position:absolute;inset:0;opacity:0}
#scrChat[data-wall="image"] #wall::after{opacity:1;background:var(--wall-scrim)}
html[data-theme="dark"]{--wall-scrim:rgba(7,14,19,.45)}
html[data-theme="light"]{--wall-scrim:rgba(255,255,255,.30)}
.wallgrid{display:grid;grid-template-columns:repeat(4,1fr);gap:12px;padding:6px 16px 4px}
.wsw{position:relative;aspect-ratio:1;border:0;padding:0;background:none;cursor:pointer;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:4px;border-radius:14px}
.wsw i{width:100%;aspect-ratio:1;border-radius:12px;display:block;border:1px solid var(--outline);box-shadow:0 1px 2px rgba(0,0,0,.12)}
.wsw b{font-size:11px;font-weight:500;color:var(--muted)}
.wsw.on i{outline:2px solid var(--acc);outline-offset:2px}
.wsw-doodle{background-color:#0B141A;background-image:radial-gradient(circle at 6px 6px,rgba(255,255,255,.35) 1.2px,transparent 0),radial-gradient(circle at 18px 18px,rgba(255,255,255,.18) 1.2px,transparent 0);background-size:24px 24px}
.wsw-plus{display:grid!important;place-items:center;font-size:22px;color:var(--muted);background:var(--track)}
.wallnote{margin:10px 16px 0;font-size:12px;color:var(--muted);line-height:1.5}'''
assert old in s
s = s.replace(old, new, 1)
open(p, "w").write(s)
print("css ok")
