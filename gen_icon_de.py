from PIL import Image, ImageDraw, ImageFilter
import math

S = 512
RAD = 0.32  # corner radius ratio measured from the vivo reference tile

def rounded_mask(size, rad_ratio=RAD):
    m = Image.new("L",(size,size),0)
    d = ImageDraw.Draw(m)
    r = int(size*rad_ratio)
    d.rounded_rectangle([0,0,size-1,size-1], radius=r, fill=255)
    return m

def green_tile(size):
    # vertical gradient #04E28A -> #00C46C with a soft top highlight
    grad = Image.new("RGB",(1,size))
    top=(6,226,140); bot=(0,190,104)
    for y in range(size):
        t=y/(size-1)
        grad.putpixel((0,y), tuple(int(top[i]+(bot[i]-top[i])*t) for i in range(3)))
    grad = grad.resize((size,size))
    tile = grad.convert("RGBA")
    # subtle radial highlight top-left
    hl = Image.new("L",(size,size),0)
    d=ImageDraw.Draw(hl)
    d.ellipse([-size*0.25,-size*0.35,size*0.95,size*0.75], fill=42)
    hl = hl.filter(ImageFilter.GaussianBlur(size*0.10))
    white = Image.new("RGBA",(size,size),(255,255,255,255))
    tile = Image.composite(white, tile, hl.point(lambda v:int(v*1.0)))
    tile.putalpha(rounded_mask(size))
    return tile

def shield_glyph(size, scale=1.0):
    """3D shield: white left facet, mint right facet, per the vivo reference."""
    g = Image.new("RGBA",(size,size),(0,0,0,0))
    d = ImageDraw.Draw(g)
    cx, cy = size/2, size/2
    w = size*0.56*scale
    h = size*0.62*scale
    top = cy - h*0.48
    bot = top + h
    L, R = cx-w/2, cx+w/2
    # right facet (mint)
    d.polygon([(cx,top),(R,top+h*0.11),(R,top+h*0.55),(cx,bot)], fill=(214,255,242,255))
    # left facet (white)
    d.polygon([(cx,top),(L,top+h*0.11),(L,top+h*0.55),(cx,bot)], fill=(255,255,255,255))
    # centre ridge line brightening
    d.line([(cx,top),(cx,bot)], fill=(236,255,250,255), width=max(2,int(size*0.006)))
    # rounded top corners: overlay tile-colored circles is messy; instead soften with a mask
    m = Image.new("L",(size,size),0)
    ImageDraw.Draw(m).polygon([(cx,top),(R,top+h*0.11),(R,top+h*0.55),(cx,bot),(L,top+h*0.55),(L,top+h*0.11)], fill=255)
    m = m.filter(ImageFilter.GaussianBlur(size*0.004))
    g.putalpha(Image.composite(g.getchannel("A"), Image.new("L",(size,size),0), m))
    return g

def gauge_glyph(size, scale=1.0):
    """Clean white gauge ring + needle."""
    g = Image.new("RGBA",(size,size),(0,0,0,0))
    d = ImageDraw.Draw(g)
    cx, cy = size/2, size/2
    r = size*0.245*scale
    lw = int(size*0.070*scale)
    box=[cx-r,cy-r,cx+r,cy+r]
    d.arc(box, start=135, end=405, fill=(255,255,255,255), width=lw)
    ang=math.radians(40)
    d.line([(cx,cy),(cx+math.cos(ang)*r*0.72, cy-math.sin(ang)*r*0.72)], fill=(255,255,255,255), width=int(lw*0.8))
    d.ellipse([cx-lw*0.62,cy-lw*0.62,cx+lw*0.62,cy+lw*0.62], fill=(255,255,255,255))
    return g

for name, fn, scale in [("D", shield_glyph, 1.0), ("E", gauge_glyph, 1.0)]:
    tile = green_tile(S)
    tile.alpha_composite(fn(S, scale=scale))
    tile.save(f"/downloads/icon-{name}-512.png")
    tile.resize((192,192), Image.LANCZOS).save(f"/downloads/icon-{name}-192.png")
    fg = Image.new("RGBA",(S,S),(0,0,0,0)); fg.alpha_composite(fn(S, scale=scale*0.70))
    fg.save(f"/downloads/icon-{name}-fg.png")
print("ok")
