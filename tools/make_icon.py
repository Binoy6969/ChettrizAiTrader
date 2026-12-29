#!/usr/bin/env python3
"""Draw the Chettriz AI Trader legacy launcher PNGs (mdpi..xxxhdpi).

Same motif as the adaptive vector foreground: navy desk background,
rising cyan/green/gold candlesticks, circuit nodes top-right and an
upward white trend arrow. Drawn at 4x supersample, then downscaled.
"""
import os

from PIL import Image, ImageDraw

ROOT = os.path.join(os.path.dirname(__file__), "..")
RES = os.path.join(ROOT, "app", "src", "main", "res")

DENSITIES = {
    "mipmap-mdpi": 48,
    "mipmap-hdpi": 72,
    "mipmap-xhdpi": 96,
    "mipmap-xxhdpi": 144,
    "mipmap-xxxhdpi": 192,
}

NAVY = (11, 18, 32)
GLOW_BLUE = (20, 52, 77)
GLOW_GREEN = (15, 43, 34)
CYAN = (34, 211, 238)
GREEN = (52, 211, 153)
GOLD = (245, 158, 11)
TEAL = (45, 212, 191)
WHITE = (230, 238, 249)

SS = 4  # supersampling factor on a 108-unit grid


def s(v, size):
    return v / 108.0 * size


def draw_icon(size):
    big = size * SS
    img = Image.new("RGBA", (big, big), NAVY + (255,))
    d = ImageDraw.Draw(img)

    def P(x, y):
        return (s(x, big), s(y, big))

    def W(v):
        return s(v, big)

    def circle(cx, cy, r, fill):
        d.ellipse([s(cx - r, big), s(cy - r, big), s(cx + r, big), s(cy + r, big)], fill=fill + (255,))

    # soft glows (matching the adaptive background circles)
    circle(78, 8, 26, GLOW_BLUE)
    circle(18, 92, 24, GLOW_GREEN)

    # circuit traces + nodes, top-right
    d.line([P(60, 32), P(74, 32), P(74, 24)], fill=TEAL + (255,), width=max(2, int(W(2.5))), joint="curve")
    d.line([P(74, 32), P(86, 32)], fill=TEAL + (255,), width=max(2, int(W(2.5))))
    circle(60, 32, 3.2, CYAN)
    circle(74, 24, 3.2, GREEN)
    circle(86, 32, 3.2, GOLD)

    # rising candlesticks: (centre x, body top, body bottom, colour)
    candles = [
        (29.2, 60, 78, CYAN),
        (47.2, 52, 70, GREEN),
        (65.2, 44, 62, GOLD),
    ]
    for cx, top, bottom, col in candles:
        d.line([P(cx, top - 10), P(cx, bottom + 4)], fill=col + (255,), width=max(2, int(W(2.4))))
        r = W(2.2)
        d.rounded_rectangle(
            [s(cx - 4.2, big), s(top, big), s(cx + 4.2, big), s(bottom, big)],
            radius=r, fill=col + (255,),
        )

    # upward trend arrow with arrowhead
    d.line(
        [P(24, 84), P(44, 68), P(56, 75), P(82, 44)],
        fill=WHITE + (255,), width=max(3, int(W(4))), joint="curve",
    )
    d.line([P(70, 42), P(83, 42), P(83, 55)], fill=WHITE + (255,), width=max(3, int(W(4))), joint="curve")

    return img.resize((size, size), Image.LANCZOS)


def main():
    for folder, size in DENSITIES.items():
        out_dir = os.path.join(RES, folder)
        os.makedirs(out_dir, exist_ok=True)
        icon = draw_icon(size)
        for name in ("ic_launcher.png", "ic_launcher_round.png"):
            path = os.path.join(out_dir, name)
            icon.save(path)
            print(f"{path}  {size}x{size}  {os.path.getsize(path)} bytes")


if __name__ == "__main__":
    main()
