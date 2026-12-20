p = "src/app.js"
s = open(p).read()

anchor = "/* chat pin */"
code = '''/* chat wallpaper (per device) */
const WALL_DEFAULT = { k: 'doodle' };
function wallGet(){
  try { const w = JSON.parse(localStorage.getItem('ph_wall') || 'null'); if(w && w.k) return w; } catch(e){}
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

/* chat pin */'''
assert anchor in s
s = s.replace(anchor, code, 1)

# apply the stored wallpaper at boot, after the app is wired
old = "  syncWatch();\n  renderLastScan();"
new = "  syncWatch();\n  renderLastScan();\n  wallApply();"
assert old in s
s = s.replace(old, new, 1)
open(p, "w").write(s)
print("app.js ok")
