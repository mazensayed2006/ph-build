from PIL import Image, ImageDraw

S = 512
img = Image.new("RGB", (S, S), "#EDEFF2")
d = ImageDraw.Draw(img)
d.rounded_rectangle([0, 0, S-1, S-1], radius=int(S*0.22), fill="#EDEFF2")

cx = S / 2
w = S * 0.50
h = S * 0.60
top = S * 0.20
pts = [
    (cx, top),
    (cx + w/2, top + h*0.11),
    (cx + w/2, top + h*0.54),
    (cx, top + h),
    (cx - w/2, top + h*0.54),
    (cx - w/2, top + h*0.11),
]
d.polygon(pts, fill="#5F6368")

lw = int(S * 0.055)
d.line([
    (cx - w*0.22, top + h*0.48),
    (cx - w*0.05, top + h*0.64),
    (cx + w*0.26, top + h*0.32),
], fill="#FFFFFF", width=lw, joint="curve")
for p in [(cx - w*0.22, top + h*0.48), (cx + w*0.26, top + h*0.32)]:
    d.ellipse([p[0]-lw/2, p[1]-lw/2, p[0]+lw/2, p[1]+lw/2], fill="#FFFFFF")

img.save("src/icons/icon-512.png")
img.resize((192, 192), Image.LANCZOS).save("src/icons/icon-192.png")

m = Image.new("RGB", (S, S), "#EDEFF2")
mark = Image.new("RGBA", (S, S), (0, 0, 0, 0))
tmp = img.resize((int(S*0.8), int(S*0.8)), Image.LANCZOS).convert("RGBA")
mark.paste(tmp, (int(S*0.1), int(S*0.1)))
m = Image.alpha_composite(m.convert("RGBA"), mark).convert("RGB")
m.save("src/icons/icon-maskable-512.png")

for dname, sz in [("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)]:
    img.resize((sz, sz), Image.LANCZOS).save(f"android/res/mipmap-{dname}/ic_launcher.png")
print("icons regenerated")
