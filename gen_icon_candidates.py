from PIL import Image, ImageDraw, ImageFilter
import math

S = 512

def lerp(a,b,t): return tuple(int(a[i]+(b[i]-a[i])*t) for i in range(3))

def squircle(size, r=0.255):
    m = Image.new("L",(size,size),0)
    ImageDraw.Draw(m).rounded_rectangle([0,0,size-1,size-1], radius=int(size*r), fill=255)
    return m

def grad(size, top, bot, diag=0.35):
    g = Image.new("RGB",(size,size))
    d = ImageDraw.Draw(g)
    for y in range(size):
        t = y/(size-1)
        for_x = t*diag
        d.line([(0,y),(size,y)], fill=lerp(top,bot,min(1,t*(1-diag)+for_x)))
    return g

def base(size, top, bot):
    img = grad(size, top, bot).convert("RGBA")
    img.putalpha(squircle(size))
    # soft top highlight
    hl = Image.new("RGBA",(size,size),(0,0,0,0))
    ImageDraw.Draw(hl).rounded_rectangle([int(size*0.05),int(size*0.04),int(size*0.95),int(size*0.62)],
                                         radius=int(size*0.22), fill=(255,255,255,18))
    hl = hl.filter(ImageFilter.GaussianBlur(size*0.03))
    mask = squircle(size)
    hl.putalpha(Image.composite(hl.getchannel("A"), Image.new("L",(size,size),0), mask))
    img.alpha_composite(hl)
    return img

def A_gauge(size):
    img = base(size, (86,150,255), (26,109,255))
    d = ImageDraw.Draw(img)
    cx, cy = size/2, size/2
    r = size*0.255
    lw = int(size*0.058)
    box = [cx-r, cy-r, cx+r, cy+r]
    d.arc(box, start=140, end=400, fill=(255,255,255,255), width=lw)
    # needle
    ang = math.radians(38)
    d.line([(cx,cy),(cx+math.cos(ang)*r*0.72, cy-math.sin(ang)*r*0.72)], fill=(255,255,255,255), width=int(lw*0.82))
    d.ellipse([cx-lw*0.62,cy-lw*0.62,cx+lw*0.62,cy+lw*0.62], fill=(255,255,255,255))
    return img

def B_shield(size):
    img = base(size, (94,140,255), (58,84,220))
    d = ImageDraw.Draw(img)
    cx, cy = size/2, size/2
    w, h = size*0.42, size*0.50
    top = cy - h*0.52
    pts = [(cx,top),(cx+w/2,top+h*0.13),(cx+w/2,top+h*0.55),(cx,top+h),(cx-w/2,top+h*0.55),(cx-w/2,top+h*0.13)]
    d.polygon(pts, fill=(255,255,255,255))
    lw = int(size*0.045)
    chk = [(cx-w*0.19, top+h*0.44),(cx-w*0.05, top+h*0.57),(cx+w*0.21, top+h*0.30)]
    d.line(chk, fill=(58,84,220,255), width=lw, joint="curve")
    for q in (chk[0], chk[2]):
        d.ellipse([q[0]-lw/2,q[1]-lw/2,q[0]+lw/2,q[1]+lw/2], fill=(58,84,220,255))
    return img

def C_battery(size):
    img = base(size, (58,205,190), (26,109,255))
    d = ImageDraw.Draw(img)
    cx, cy = size/2, size/2
    r = size*0.285
    lw = int(size*0.052)
    d.ellipse([cx-r,cy-r,cx+r,cy+r], outline=(255,255,255,255), width=lw)
    bolt = [(cx+size*0.055, cy-size*0.165), (cx-size*0.085, cy+size*0.020),
            (cx-size*0.005, cy+size*0.020), (cx-size*0.050, cy+size*0.170),
            (cx+size*0.090, cy-size*0.020), (cx+size*0.008, cy-size*0.020)]
    d.polygon(bolt, fill=(255,255,255,255))
    return img

for name, fn in [("A", A_gauge), ("B", B_shield), ("C", C_battery)]:
    ic = fn(S)
    ic.save(f"/downloads/icon-{name}-512.png")
    ic.resize((192,192), Image.LANCZOS).save(f"/downloads/icon-{name}-192.png")
print("candidates done")
