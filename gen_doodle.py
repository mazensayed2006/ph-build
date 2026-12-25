import random
random.seed(7)

S = {
"bubble": '<path d="M3.5 4.5h17a1.5 1.5 0 0 1 1.5 1.5v9.5a1.5 1.5 0 0 1-1.5 1.5H10l-4.2 3.2v-3.2H3.5A1.5 1.5 0 0 1 2 15.5V6a1.5 1.5 0 0 1 1.5-1.5z"/>',
"phone": '<rect x="7" y="2.5" width="10" height="19" rx="2"/><path d="M10.5 18.5h3"/>',
"star": '<path d="M12 2.8l2.7 5.7 6.1.8-4.5 4.3 1.2 6.1L12 16.8l-5.5 2.9 1.2-6.1L3.2 9.3l6.1-.8z"/>',
"heart": '<path d="M12 20.5S4.5 15.8 4.5 10.6A3.9 3.9 0 0 1 12 8.3a3.9 3.9 0 0 1 7.5 2.3c0 5.2-7.5 9.9-7.5 9.9z"/>',
"camera": '<path d="M2.5 7.5h4l2-2.5h7l2 2.5h4v12h-19z"/><circle cx="12" cy="13.2" r="3.4"/>',
"clip": '<path d="M8.2 12.6l6.3-6.3a3.2 3.2 0 0 1 4.5 4.5l-7.4 7.4a4.6 4.6 0 0 1-6.5-6.5l6.6-6.6"/>',
"note": '<path d="M9 17.5V5.2l9.5-2.1v12.3"/><circle cx="6.7" cy="17.6" r="2.3"/><circle cx="16.2" cy="15.4" r="2.3"/>',
"pencil": '<path d="M3.5 20.5l1-3.6L15.6 5.8l2.6 2.6L7.1 19.5z"/><path d="M14.3 7.1l2.6 2.6"/>',
"gear": '<circle cx="12" cy="12" r="3.1"/><path d="M12 2.5v3M12 18.5v3M2.5 12h3M18.5 12h3M5.2 5.2l2.1 2.1M16.7 16.7l2.1 2.1M18.8 5.2l-2.1 2.1M7.3 16.7l-2.1 2.1"/>',
"mail": '<rect x="2.5" y="5.5" width="19" height="13" rx="1.6"/><path d="M3 6.5l9 6.4 9-6.4"/>',
"clock": '<circle cx="12" cy="12" r="8.6"/><path d="M12 6.8v5.6l3.6 2.2"/>',
"calendar": '<rect x="3.5" y="5.5" width="17" height="15" rx="1.6"/><path d="M3.5 10h17M8 2.8v4.4M16 2.8v4.4"/>',
"cup": '<path d="M4 7.5h11v6.6a5.4 5.4 0 0 1-5.4 5.4h-.2A5.4 5.4 0 0 1 4 14.1z"/><path d="M15 9.2h2.2a2.6 2.6 0 0 1 0 5.2H15"/>',
"book": '<path d="M3.5 4.5h6.8v16H3.5z"/><path d="M13.7 4.5h6.8v16h-6.8z"/>',
"moon": '<path d="M15.4 2.8a9.4 9.4 0 1 0 6.1 15.4A9.6 9.6 0 0 1 15.4 2.8z"/>',
"sun": '<circle cx="12" cy="12" r="4.3"/><path d="M12 1.8v2.6M12 19.6v2.6M1.8 12h2.6M19.6 12h2.6M4.8 4.8l1.8 1.8M17.4 17.4l1.8 1.8M19.2 4.8l-1.8 1.8M6.6 17.4l-1.8 1.8"/>',
"arrow": '<path d="M3.5 12h16"/><path d="M13.8 5.8L20 12l-6.2 6.2"/>',
"pin": '<path d="M12 21.2s7-6.6 7-11.3a7 7 0 1 0-14 0c0 4.7 7 11.3 7 11.3z"/><circle cx="12" cy="9.6" r="2.6"/>',
"bolt": '<path d="M13.4 2.2L5.2 13.6h5.6l-1.2 8.2 8.2-11.4h-5.6z"/>',
"wifi": '<path d="M3.2 8.6a13 13 0 0 1 17.6 0"/><path d="M6.4 12.2a8.6 8.6 0 0 1 11.2 0"/><path d="M9.6 15.8a4.2 4.2 0 0 1 4.8 0"/><circle cx="12" cy="19" r="1"/>',
"smiley": '<circle cx="12" cy="12" r="9"/><path d="M8.4 14.4a4.6 4.6 0 0 0 7.2 0"/><circle cx="9" cy="9.6" r=".9"/><circle cx="15" cy="9.6" r=".9"/>',
"bag": '<path d="M4.5 7.5h15l-1.4 13h-12.2z"/><path d="M8.8 7.5a3.2 3.2 0 0 1 6.4 0"/>',
"glasses": '<circle cx="7" cy="13" r="3.4"/><circle cx="17" cy="13" r="3.4"/><path d="M10.4 13h3.2"/><path d="M3.6 12L5 7.4M20.4 12L19 7.4"/>',
"cloud": '<path d="M6.8 18a4.3 4.3 0 0 1-.4-8.6 5.6 5.6 0 0 1 10.7-1.2A4.1 4.1 0 0 1 17.6 18z"/>',
"gift": '<rect x="3.5" y="9" width="17" height="11.5" rx="1.2"/><path d="M2.8 9h18.4M12 9v11.5"/><path d="M12 9c-1.4-3.4-3-4.6-4.6-4.2C5.6 5.4 6.6 9 12 9zM12 9c1.4-3.4 3-4.6 4.6-4.2C18.4 5.4 17.4 9 12 9z"/>',
"film": '<rect x="2.8" y="4.5" width="18.4" height="15" rx="1.6"/><path d="M7.2 4.5v15M16.8 4.5v15M2.8 9.4h4.4M2.8 14.6h4.4M16.8 9.4h4.4M16.8 14.6h4.4"/>',
}

names = list(S.keys())
CELL, GRID = 60, 6
out = ['<svg xmlns="http://www.w3.org/2000/svg" width="%d" height="%d" viewBox="0 0 %d %d">' % (CELL*GRID, CELL*GRID, CELL*GRID, CELL*GRID),
       '<g fill="none" stroke="#000" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round">']
i = 0
for gy in range(GRID):
    for gx in range(GRID):
        n = names[i % len(names)]; i += 1
        sc = random.uniform(0.82, 1.05)
        rot = random.uniform(-22, 22)
        ox = random.uniform(-6, 6); oy = random.uniform(-6, 6)
        cx = gx*CELL + CELL/2 + ox; cy = gy*CELL + CELL/2 + oy
        out.append('<g transform="translate(%.1f %.1f) rotate(%.1f) scale(%.2f) translate(-12 -12)">%s</g>' % (cx, cy, rot, sc, S[n]))
out.append('</g></svg>')
svg = "\n".join(out)
open("src/doodle.svg", "w").write(svg)
print("svg bytes", len(svg), "shapes", i)
