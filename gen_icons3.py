from PIL import Image, ImageDraw
import os

S = 512

def lerp(a, b, t): return tuple(int(a[i] + (b[i]-a[i])*t) for i in range(3))

def squircle_mask(size, radius_ratio=0.26):
    m = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(m)
    d.rounded_rectangle([0, 0, size-1, size-1], radius=int(size*radius_ratio), fill=255)
    return m

def gradient(size, top=(110,139,255), bot=(61,90,254)):
    g = Image.new("RGB", (size, size))
    d = ImageDraw.Draw(g)
    for y in range(size):
        d.line([(0, y), (size, y)], fill=lerp(top, bot, y/(size-1)))
    return g

def glyph(size, color=(255,255,255), scale=1.0):
    """battery outline + check, drawn on transparent RGBA"""
    im = Image.new("RGBA", (size, size), (0,0,0,0))
    d = ImageDraw.Draw(im)
    cx, cy = size/2, size/2
    bw, bh = size*0.46*scale, size*0.24*scale
    lw = max(2, int(size*0.052*scale))
    x0, y0, x1, y1 = cx-bw/2, cy-bh/2, cx+bw/2, cy+bh/2
    d.rounded_rectangle([x0, y0, x1, y1], radius=int(bh*0.34), outline=color, width=lw)
    # terminal nub
    nw, nh = size*0.055*scale, size*0.10*scale
    d.rounded_rectangle([x1+lw*0.35, cy-nh/2, x1+lw*0.35+nw, cy+nh/2], radius=int(nw*0.4), fill=color)
    # check inside
    pts = [(cx-bw*0.20, cy+bh*0.02), (cx-bw*0.04, cy+bh*0.17), (cx+bw*0.22, cy-bh*0.17)]
    d.line(pts, fill=color, width=int(lw*0.92), joint="curve")
    for p in (pts[0], pts[2]):
        r = lw*0.46
        d.ellipse([p[0]-r, p[1]-r, p[0]+r, p[1]+r], fill=color)
    return im

def app_icon(size):
    base = gradient(size).convert("RGBA")
    base.putalpha(squircle_mask(size))
    base.alpha_composite(glyph(size, scale=0.92))
    return base

os.makedirs("src/icons", exist_ok=True)
icon = app_icon(S)
icon.save("src/icons/icon-512.png")
icon.resize((192,192), Image.LANCZOS).save("src/icons/icon-192.png")

# maskable: glyph smaller inside safe zone
m = gradient(S).convert("RGBA")
m.alpha_composite(glyph(S, scale=0.66))
m.convert("RGB").save("src/icons/icon-maskable-512.png")

dens = {"mdpi":48, "hdpi":72, "xhdpi":96, "xxhdpi":144, "xxxhdpi":192}
fgdens = {"mdpi":108, "hdpi":162, "xhdpi":216, "xxhdpi":324, "xxxhdpi":432}
for name, px in dens.items():
    d = f"android/res/mipmap-{name}"
    os.makedirs(d, exist_ok=True)
    app_icon(px).save(f"{d}/ic_launcher.png")
for name, px in fgdens.items():
    d = f"android/res/mipmap-{name}"
    g = Image.new("RGBA", (px, px), (0,0,0,0))
    gl = glyph(px, scale=0.60)
    g.alpha_composite(gl)
    g.save(f"{d}/ic_fg.png")
print("icons done")
