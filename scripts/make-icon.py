#!/usr/bin/env python3
"""Make the placeholder iOS app icon (a simple krill mark on deep water).

Pure standard library: no Pillow needed. Run from the repo root:
    python3 scripts/make-icon.py
Swap ios/Krillion/Assets.xcassets/AppIcon.appiconset/icon-1024.png (and the
Android vector drawables in android/app/src/main/res/drawable/) when the real
icon artwork is ready. The iOS workflow runs this script only when the PNG is
missing, so a committed icon-1024.png is never overwritten.
"""
import math
import os
import struct
import zlib

SIZE = 1024


def mix(c1, c2, t):
    return (
        int(round(c1[0] + (c2[0] - c1[0]) * t)),
        int(round(c1[1] + (c2[1] - c1[1]) * t)),
        int(round(c1[2] + (c2[2] - c1[2]) * t)),
    )


def seg_dist(px, py, ax, ay, bx, by):
    vx, vy = bx - ax, by - ay
    wx, wy = px - ax, py - ay
    length = vx * vx + vy * vy
    t = 0.0 if length == 0 else max(0.0, min(1.0, (wx * vx + wy * vy) / length))
    cx, cy = ax + vx * t, ay + vy * t
    return math.hypot(px - cx, py - cy)


def build_image():
    pixels = bytearray()
    bg_top = (14, 74, 110)
    bg_bottom = (5, 10, 20)

    for y in range(SIZE):
        base_row = mix(bg_top, bg_bottom, y / SIZE)
        base_row = (base_row[0] // 2, base_row[1] // 2, base_row[2] // 2)
        dy_body = y - 512
        for x in range(SIZE):
            r = base_row[0] * 2
            g = base_row[1] * 2
            b = base_row[2] * 2

            # Soft centre glow.
            dx = x - 512
            d = math.hypot(dx, y - 500) / 420.0
            if d < 1.0:
                k = (1.0 - d) * 0.55
                r = int(r + (24 - r) * k)
                g = int(g + (84 - g) * k)
                b = int(b + (122 - b) * k)

            # Bubble dots.
            for bx, by, br, alpha in ((408, 300, 16, 0.9), (352, 360, 10, 0.65), (462, 250, 8, 0.5)):
                if (x - bx) * (x - bx) + (y - by) * (y - by) <= br * br:
                    r = int(r + (77 - r) * alpha)
                    g = int(g + (227 - g) * alpha)
                    b = int(b + (255 - b) * alpha)

            # Tail fan (two triangles).
            if 176 <= x <= 330 and 400 <= y <= 624:
                in_a = (x - 176) * (512 - 616) - (330 - 176) * (y - 616) >= 0
                in_b = (x - 232) * (512 - 616) - (330 - 232) * (y - 616) <= 0
                in_c = (x - 330) * (408 - 512) - (176 - 330) * (y - 512) <= 0
                in_d = (x - 330) * (616 - 512) - (176 - 330) * (y - 512) >= 0
                if (in_a and in_b) or (in_c and in_d):
                    r, g, b = 255, 126, 154

            # Body: main ellipse + taper ellipse.
            if 360 <= x <= 810 and 396 <= y <= 628:
                t = ((x - 590) / 215.0) ** 2 + (dy_body / 108.0) ** 2
                t2 = ((x - 505) / 128.0) ** 2 + (dy_body / 84.0) ** 2
                if t <= 1.0 or t2 <= 1.0:
                    k = min(max((x - 380) / 430.0, 0.0), 1.0)
                    r = 255
                    g = int(201 + (157 - 201) * k)
                    b = int(187 + (176 - 187) * k)
                    for sx in (490, 550, 610, 670, 730):
                        if abs(x - sx) < 4 and abs(dy_body) < 70:
                            r = int(r + (255 - r) * 0.35)
                            g = int(g + (255 - g) * 0.35)
                            b = int(b + (255 - b) * 0.35)

            # Tail fan (a clean triangle on the left).
            if 176 <= x <= 386 and abs(y - 512) <= (x - 176) * 0.55 and (x - 176) * 0.55 <= 120:
                r, g, b = 255, 126, 154

            # Eye.
            if (x - 690) ** 2 + (y - 480) ** 2 <= 900:
                r, g, b = 255, 255, 255
            if (x - 700) ** 2 + (y - 480) ** 2 <= 256:
                r, g, b = 7, 26, 47

            # Antennae.
            if 730 <= x <= 880 and 420 <= y <= 560:
                d1 = seg_dist(x, y, 746, 494, 792, 434)
                d2 = seg_dist(x, y, 792, 434, 848, 452)
                d3 = seg_dist(x, y, 746, 516, 800, 546)
                d4 = seg_dist(x, y, 800, 546, 862, 492)
                if min(d1, d2, d3, d4) <= 9:
                    r, g, b = 255, 179, 193

            pixels.append(r)
            pixels.append(g)
            pixels.append(b)
    return bytes(pixels)


def write_png(path, rgb):
    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    raw = bytearray()
    stride = SIZE * 3
    for y in range(SIZE):
        raw.append(0)
        raw.extend(rgb[y * stride:(y + 1) * stride])
    header = struct.pack(">IIBBBBB", SIZE, SIZE, 8, 2, 0, 0, 0)
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(bytes(raw), 9)) + chunk(b"IEND", b"")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)


def main():
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    out = os.path.join(root, "ios", "Krillion", "Assets.xcassets", "AppIcon.appiconset", "icon-1024.png")
    write_png(out, build_image())
    print("wrote", out)


if __name__ == "__main__":
    main()
