from PIL import Image, ImageDraw, ImageFilter
import math

def base(size, pad_scale=1.0):
    S = size
    img = Image.new("RGB", (S, S), "#070b12")
    d = ImageDraw.Draw(img)
    # soft radial glow
    for i in range(60, 0, -1):
        r = int(S * 0.5 * i / 60)
        c = int(7 + (16 - 7) * (i / 60))
        col = (c, int(11 + 10 * (1 - i / 60)), int(18 + 18 * (1 - i / 60)))
        d.ellipse([S/2 - r, S/2 - r, S/2 + r, S/2 + r], fill=col)
    return img

def draw_mark(img, scale=1.0):
    S = img.size[0]
    d = ImageDraw.Draw(img)
    cx, cy = S / 2, S / 2
    w = S * 0.40 * scale
    h = S * 0.62 * scale
    lw = max(3, int(S * 0.028))
    # phone body
    x0, y0, x1, y1 = cx - w/2, cy - h/2, cx + w/2, cy + h/2
    d.rounded_rectangle([x0, y0, x1, y1], radius=int(w*0.28), outline="#22d3ee", width=lw)
    # pulse line inside phone
    mid = cy
    pts = [
        (cx - w*0.30, mid),
        (cx - w*0.12, mid),
        (cx - w*0.03, mid - h*0.12),
        (cx + w*0.08, mid + h*0.12),
        (cx + w*0.16, mid),
        (cx + w*0.30, mid),
    ]
    d.line(pts, fill="#34d399", width=max(3, int(S*0.032)), joint="curve")
    # speaker dot
    d.rounded_rectangle([cx - w*0.10, y0 + h*0.045, cx + w*0.10, y0 + h*0.045 + lw*0.9],
                        radius=lw, fill="#1f4b5c")
    return img

img = base(512)
draw_mark(img)
img.save("src/icons/icon-512.png")
img.resize((192, 192), Image.LANCZOS).save("src/icons/icon-192.png")

# maskable: keep art within central 80%
m = base(512)
mark = Image.new("RGBA", (512, 512), (0,0,0,0))
draw_mark(mark, scale=0.78)
m = Image.alpha_composite(m.convert("RGBA"), mark).convert("RGB")
m.save("src/icons/icon-maskable-512.png")
print("icons done")
