import math
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "assets"

BG = "#111b22"
BG_ALT = "#16232c"
OUTLINE = "#0a1116"
RING_DARK = "#1d8f77"
RING = "#35c9aa"
RING_LIGHT = "#6ff0d0"
RING_BRIGHT = "#a4ffe7"
GRASS_LIGHT = "#8ad14e"
GRASS = "#6abf4b"
GRASS_DARK = "#4c9636"
DIRT_LIGHT = "#a06b3f"
DIRT = "#8b5a34"
DIRT_DARK = "#6f4527"
DIRT_SHADOW = "#4e301c"
WHITE = "#f2f6f0"
MUTED = "#6d8a94"

FONT = {
    "A": ["01110", "10001", "10001", "11111", "10001", "10001", "10001"],
    "B": ["11110", "10001", "10001", "11110", "10001", "10001", "11110"],
    "C": ["01110", "10001", "10000", "10000", "10000", "10001", "01110"],
    "D": ["11110", "10001", "10001", "10001", "10001", "10001", "11110"],
    "E": ["11111", "10000", "10000", "11110", "10000", "10000", "11111"],
    "F": ["11111", "10000", "10000", "11110", "10000", "10000", "10000"],
    "G": ["01110", "10001", "10000", "10111", "10001", "10001", "01110"],
    "H": ["10001", "10001", "10001", "11111", "10001", "10001", "10001"],
    "I": ["11111", "00100", "00100", "00100", "00100", "00100", "11111"],
    "K": ["10001", "10010", "10100", "11000", "10100", "10010", "10001"],
    "L": ["10000", "10000", "10000", "10000", "10000", "10000", "11111"],
    "M": ["10001", "11011", "10101", "10101", "10001", "10001", "10001"],
    "N": ["10001", "11001", "10101", "10011", "10001", "10001", "10001"],
    "O": ["01110", "10001", "10001", "10001", "10001", "10001", "01110"],
    "P": ["11110", "10001", "10001", "11110", "10000", "10000", "10000"],
    "R": ["11110", "10001", "10001", "11110", "10100", "10010", "10001"],
    "S": ["01111", "10000", "10000", "01110", "00001", "00001", "11110"],
    "T": ["11111", "00100", "00100", "00100", "00100", "00100", "00100"],
    "U": ["10001", "10001", "10001", "10001", "10001", "10001", "01110"],
    "V": ["10001", "10001", "10001", "10001", "10001", "01010", "00100"],
    "W": ["10001", "10001", "10001", "10101", "10101", "11011", "10001"],
    "X": ["10001", "10001", "01010", "00100", "01010", "10001", "10001"],
    "Y": ["10001", "10001", "01010", "00100", "00100", "00100", "00100"],
    "0": ["01110", "10001", "10011", "10101", "11001", "10001", "01110"],
    "1": ["00100", "01100", "00100", "00100", "00100", "00100", "01110"],
    "2": ["01110", "10001", "00001", "00110", "01000", "10000", "11111"],
    "4": ["00010", "00110", "01010", "10010", "11111", "00010", "00010"],
    "6": ["01110", "10000", "10000", "11110", "10001", "10001", "01110"],
    "-": ["00000", "00000", "00000", "11111", "00000", "00000", "00000"],
    "/": ["00001", "00010", "00010", "00100", "01000", "01000", "10000"],
    ".": ["00000", "00000", "00000", "00000", "00000", "01100", "01100"],
    " ": ["00000", "00000", "00000", "00000", "00000", "00000", "00000"],
}


def build_grid():
    g = [[BG_ALT if (x + y) % 4 == 0 else BG for x in range(32)] for y in range(32)]
    for cx in range(32):
        g[0][cx] = RING_DARK if cx in (15, 16) else "#22333d"
        g[31][cx] = RING_DARK if cx in (15, 16) else "#22333d"
    for cy in range(32):
        g[cy][0] = RING_DARK if cy in (15, 16) else "#22333d"
        g[cy][31] = RING_DARK if cy in (15, 16) else "#22333d"

    for y in range(1, 31):
        for x in range(1, 31):
            dx = x + 0.5 - 16.0
            dy = y + 0.5 - 16.0
            r = math.hypot(dx, dy)
            a = math.degrees(math.atan2(dy, dx))
            in_arc = (-90.0 <= a <= 180.0) or (a <= -150.0)
            if 10.6 <= r <= 14.3 and in_arc:
                if r > 13.2:
                    g[y][x] = RING_LIGHT if (dx < 0 or dy < 0) else RING
                elif r < 11.7:
                    g[y][x] = RING_DARK
                else:
                    g[y][x] = RING

    tip_x, tip_y, base_x, half = 6.5, 4.9, 16.5, 3.8

    def arrow_span(px):
        t = (px - tip_x) / (base_x - tip_x)
        return half * t

    def in_arrow(px, py):
        if px < tip_x or px > base_x:
            return False
        return abs(py - tip_y) <= arrow_span(px)

    cells = {(x, y) for y in range(1, 31) for x in range(1, 31)
             if in_arrow(x + 0.5, y + 0.5)}
    outline = set()
    for x, y in cells:
        for ox, oy in ((-1, 0), (1, 0), (0, -1), (0, 1)):
            nb = (x + ox, y + oy)
            if nb not in cells and 1 <= nb[0] < 31 and 1 <= nb[1] < 31:
                outline.add(nb)
    for x, y in outline:
        if g[y][x] in (BG, BG_ALT):
            g[y][x] = OUTLINE
    for x, y in cells:
        px, py = x + 0.5, y + 0.5
        h = arrow_span(px)
        if py < tip_y - h + 1.1 or px < 10.0:
            g[y][x] = RING_BRIGHT
        elif py > tip_y + h - 1.1:
            g[y][x] = RING_DARK
        else:
            g[y][x] = RING_LIGHT

    for y in range(10, 22):
        for x in range(10, 22):
            if y == 10:
                c = GRASS_LIGHT if 11 <= x <= 20 else None
            elif y == 11:
                c = GRASS_LIGHT if x == 10 else (GRASS_DARK if x == 21 else GRASS)
            elif y == 12:
                c = GRASS if x < 21 else GRASS_DARK
            elif y == 13:
                c = GRASS if (x + y) % 3 != 0 else GRASS_DARK
                if x == 21:
                    c = GRASS_DARK
            elif y == 14:
                c = DIRT_LIGHT if (x + y) % 4 == 0 else (DIRT_DARK if x == 21 else DIRT)
                if (x + y) % 7 == 0:
                    c = GRASS_DARK
            elif y == 21:
                c = DIRT_SHADOW
            else:
                c = DIRT_LIGHT if (x * 3 + y * 5) % 11 == 0 else (
                    DIRT_DARK if (x + y * 2) % 7 == 0 or x == 21 else DIRT
                )
                if x == 10:
                    c = DIRT_LIGHT if y % 3 else DIRT
            if c:
                g[y][x] = c

    g[3][27] = RING_DARK
    g[3][28] = RING_DARK
    g[28][3] = RING_DARK
    g[28][4] = RING_DARK
    return g


def grid_image(grid, scale):
    w = len(grid[0]) * scale
    h = len(grid) * scale
    img = Image.new("RGB", (w, h), BG)
    d = ImageDraw.Draw(img)
    for y, row in enumerate(grid):
        for x, c in enumerate(row):
            if c:
                d.rectangle([x * scale, y * scale, (x + 1) * scale - 1, (y + 1) * scale - 1], fill=c)
    return img


def draw_text(d, text, x, y, scale, color, shadow="#080d11", gap=1):
    cursor = x
    for ch in text.upper():
        glyph = FONT.get(ch, FONT[" "])
        for gy, row in enumerate(glyph):
            for gx, bit in enumerate(row):
                if bit == "1":
                    d.rectangle(
                        [cursor + gx * scale + scale, y + gy * scale + scale,
                         cursor + (gx + 1) * scale + scale - 1, y + (gy + 1) * scale + scale - 1],
                        fill=shadow,
                    )
                    d.rectangle(
                        [cursor + gx * scale, y + gy * scale,
                         cursor + (gx + 1) * scale - 1, y + (gy + 1) * scale - 1],
                        fill=color,
                    )
        cursor += (5 + gap) * scale
    return cursor


grid = build_grid()
icon = grid_image(grid, 8)
icon.save(ASSETS / "icon.png")
grid_image(grid, 2).save(ASSETS / "icon_64.png")

banner = Image.new("RGB", (720, 216), BG)
bd = ImageDraw.Draw(banner)
for y in range(0, 216, 8):
    for x in range(0, 720, 8):
        if (x // 8 + y // 8) % 4 == 0:
            bd.rectangle([x, y, x + 7, y + 7], fill=BG_ALT)
bd.rectangle([0, 0, 719, 7], fill=RING_DARK)
bd.rectangle([0, 208, 719, 215], fill=RING_DARK)
bd.rectangle([0, 0, 7, 215], fill=RING_DARK)
bd.rectangle([712, 0, 719, 215], fill=RING_DARK)

icon32 = grid_image(grid, 4)
banner.paste(icon32, (32, 44))
bd.rectangle([28, 40, 28 + 128 + 3, 40 + 128 + 3], outline=RING_DARK, width=2)

draw_text(bd, "SANDBOX", 196, 40, 8, WHITE)
draw_text(bd, "ROLLBACK", 196, 112, 8, RING_LIGHT)
draw_text(bd, "26.1 - 26.4.1  FABRIC / FORGE", 196, 184, 2, MUTED)

banner.save(ASSETS / "logo.png")
print("generated pixel-art icon.png, icon_64.png, logo.png")
