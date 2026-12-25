from PIL import Image, ImageDraw, ImageFilter
import math, os

TOP=(6,226,140); BOT=(0,190,104)

def rounded_mask(size, rad=0.32):
    m=Image.new("L",(size,size),0)
    ImageDraw.Draw(m).rounded_rectangle([0,0,size-1,size-1], radius=int(size*rad), fill=255)
    return m

def green_tile(size):
    grad=Image.new("RGB",(1,size))
    for y in range(size):
        t=y/(size-1)
        grad.putpixel((0,y), tuple(int(TOP[i]+(BOT[i]-TOP[i])*t) for i in range(3)))
    tile=grad.resize((size,size)).convert("RGBA")
    hl=Image.new("L",(size,size),0)
    ImageDraw.Draw(hl).ellipse([-size*0.25,-size*0.35,size*0.95,size*0.75], fill=40)
    hl=hl.filter(ImageFilter.GaussianBlur(max(1,size*0.10)))
    tile=Image.composite(Image.new("RGBA",(size,size),(255,255,255,255)), tile, hl)
    tile.putalpha(rounded_mask(size))
    return tile

def gauge(size, scale=1.0, color=(255,255,255,255)):
    g=Image.new("RGBA",(size,size),(0,0,0,0)); d=ImageDraw.Draw(g)
    cx=cy=size/2
    r=size*0.245*scale; lw=max(2,int(size*0.070*scale))
    d.arc([cx-r,cy-r,cx+r,cy+r], start=135, end=405, fill=color, width=lw)
    ang=math.radians(40)
    d.line([(cx,cy),(cx+math.cos(ang)*r*0.72, cy-math.sin(ang)*r*0.72)], fill=color, width=int(lw*0.8))
    d.ellipse([cx-lw*0.62,cy-lw*0.62,cx+lw*0.62,cy+lw*0.62], fill=color)
    return g

def app_icon(size):
    base=green_tile(size)
    base.alpha_composite(gauge(size, 1.0))
    return base

# web / PWA icons
os.makedirs("src/icons", exist_ok=True)
icon=app_icon(512)
icon.save("src/icons/icon-512.png")
icon.resize((192,192), Image.LANCZOS).save("src/icons/icon-192.png")
m=green_tile(512); m.alpha_composite(gauge(512, 0.78)); m.convert("RGB").save("src/icons/icon-maskable-512.png")

# android legacy launcher + adaptive foreground
dens={"mdpi":48,"hdpi":72,"xhdpi":96,"xxhdpi":144,"xxxhdpi":192}
fgdens={"mdpi":108,"hdpi":162,"xhdpi":216,"xxhdpi":324,"xxxhdpi":432}
for name,px in dens.items():
    d=f"android/res/mipmap-{name}"; os.makedirs(d,exist_ok=True)
    app_icon(px).save(f"{d}/ic_launcher.png")
for name,px in fgdens.items():
    d=f"android/res/mipmap-{name}"
    g=Image.new("RGBA",(px,px),(0,0,0,0))
    # visible glyph = 56% of the 72dp visible area of the 108dp adaptive canvas
    g.alpha_composite(gauge(px, 0.666))
    g.save(f"{d}/ic_fg.png")

os.makedirs("android/res/drawable", exist_ok=True)
open("android/res/drawable/ic_bg_grad.xml","w").write(
 '<?xml version="1.0" encoding="utf-8"?>\n'
 '<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">\n'
 '    <gradient android:type="linear" android:angle="270" android:startColor="#FF06E28C" android:endColor="#FF00BE68"/>\n'
 '</shape>\n')
open("android/res/mipmap-anydpi-v26/ic_launcher.xml","w").write(
 '<?xml version="1.0" encoding="utf-8"?>\n'
 '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
 '    <background android:drawable="@drawable/ic_bg_grad"/>\n'
 '    <foreground android:drawable="@mipmap/ic_fg"/>\n'
 '</adaptive-icon>\n')
c="android/res/values/colors.xml"; s=open(c).read().replace('<color name="ic_bg">#FFEDEFF2</color>','<color name="ic_bg">#FF02D07A</color>')
open(c,"w").write(s)
print("icon E installed into src/icons + android/res")
