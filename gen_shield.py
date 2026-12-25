from PIL import Image, ImageDraw, ImageFilter
import math

def bez(p0,p1,p2,p3,n=40):
    out=[]
    for i in range(n+1):
        t=i/n; mt=1-t
        x=mt**3*p0[0]+3*mt*mt*t*p1[0]+3*mt*t*t*p2[0]+t**3*p3[0]
        y=mt**3*p0[1]+3*mt*mt*t*p1[1]+3*mt*t*t*p2[1]+t**3*p3[1]
        out.append((x,y))
    return out

def shield_points(size, scale=1.0):
    cx,cy=size/2,size/2
    w=size*0.56*scale; h=size*0.62*scale
    top=cy-h*0.50; bot=top+h
    L,R=cx-w/2,cx+w/2
    rr=w*0.17
    pts=[(L+rr,top),(R-rr,top)]
    for a in range(0,91,5):                      # top-right corner
        t=math.radians(-90+a)
        pts.append((R-rr+math.cos(t)*rr, top+rr+math.sin(t)*rr))
    right=bez((R,top+h*0.44),(R,top+h*0.74),(cx+w*0.24,top+h*0.88),(cx,bot))
    pts+=right[1:]
    left=bez((L,top+h*0.44),(L,top+h*0.74),(cx-w*0.24,top+h*0.88),(cx,bot))
    pts+=left[::-1][1:]
    for a in range(0,91,5):                      # top-left corner
        t=math.radians(180+a)
        pts.append((L+rr+math.cos(t)*rr, top+rr+math.sin(t)*rr))
    return pts

def shield_glyph(size, scale=1.0, white=(255,255,255,255), mint=(216,255,243,255)):
    m=Image.new("L",(size,size),0)
    ImageDraw.Draw(m).polygon(shield_points(size,scale), fill=255)
    m=m.filter(ImageFilter.GaussianBlur(size*0.0025))
    split=Image.new("L",(size,size),0); ImageDraw.Draw(split).rectangle([0,0,int(size/2),size], fill=255)
    g=Image.composite(Image.new("RGBA",(size,size),white), Image.new("RGBA",(size,size),mint), split)
    g.putalpha(m)
    return g

def rounded_mask(size, rad=0.32):
    m=Image.new("L",(size,size),0); ImageDraw.Draw(m).rounded_rectangle([0,0,size-1,size-1], radius=int(size*rad), fill=255); return m

def green_tile(size):
    grad=Image.new("RGB",(1,size)); top=(6,226,140); bot=(0,190,104)
    for y in range(size):
        t=y/(size-1); grad.putpixel((0,y), tuple(int(top[i]+(bot[i]-top[i])*t) for i in range(3)))
    tile=grad.resize((size,size)).convert("RGBA")
    hl=Image.new("L",(size,size),0); ImageDraw.Draw(hl).ellipse([-size*0.25,-size*0.35,size*0.95,size*0.75], fill=40)
    hl=hl.filter(ImageFilter.GaussianBlur(size*0.10))
    tile=Image.composite(Image.new("RGBA",(size,size),(255,255,255,255)), tile, hl)
    tile.putalpha(rounded_mask(size)); return tile

if __name__=="__main__":
    S=512
    t=green_tile(S); t.alpha_composite(shield_glyph(S))
    t.save("/downloads/icon-D-512.png"); t.resize((192,192), Image.LANCZOS).save("/downloads/icon-D-192.png")
    fg=Image.new("RGBA",(S,S),(0,0,0,0)); fg.alpha_composite(shield_glyph(S,0.70)); fg.save("/downloads/icon-D-fg.png")
    print("ok")
