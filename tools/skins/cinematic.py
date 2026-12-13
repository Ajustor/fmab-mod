"""Les images des cinématiques de la Porte : l'œil qui s'ouvre derrière la Porte, et le bras d'ombre
qui rampe depuis les bords de l'écran quand le cercle happe l'alchimiste. L'œil du Jour promis, autour de
l'éclipse. Et l'œil qui s'ouvre dans le
sol sous une âme qu'on prend (textures/entity/soul_eye.png).
`python tools/skins/cinematic.py` les régénère dans textures/gui/cinematic.
"""
from __future__ import annotations

import math
import os
import random
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(__file__))
from skinlib import mix, rgb, shade  # noqa: E402

# Le rayon de la pupille de l'œil du Jour promis, en pixels : le jeu le recopie (Cinematics.PROMISED_PUPIL).
PROMISED_PUPIL = 13

OUT = os.path.join(os.path.dirname(__file__), "..", "..", "src", "main", "resources", "assets", "fmab", "textures",
                   "gui", "cinematic")


def eye():
    """L'œil de la Porte, 128x64 : une amande blanche ombrée sous la paupière, des veinules, un iris
    sombre cerclé de rouge, la pupille au centre exact de l'image (on zoome dedans)."""
    w, h = 128, 64
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    rng = random.Random("eye")
    cx, cy = w / 2 - 0.5, h / 2 - 0.5
    rx, ry = 60, 28
    iris_r, pupil_r = 19, 8
    for y in range(h):
        for x in range(w):
            # L'amande : deux arcs qui se rejoignent en pointe aux coins.
            nx = (x - cx) / rx
            if abs(nx) >= 1:
                continue
            half = ry * (1 - nx * nx) ** 0.8
            dy = y - cy
            if abs(dy) > half:
                continue
            edge = half - abs(dy)
            d = math.hypot(x - cx, y - cy)
            if d <= pupil_r:
                c = rgb("#030204")
            elif d <= iris_r:
                # L'iris : du noir près de la pupille au rouge sombre au bord, strié.
                t = (d - pupil_r) / (iris_r - pupil_r)
                ang = math.atan2(y - cy, x - cx)
                streak = 0.85 + 0.15 * math.sin(ang * 23)
                c = shade(mix("#140a10", "#7a121c", t ** 1.5), streak)
                if d > iris_r - 1.5:
                    c = rgb("#1a0c10")
            else:
                # Le blanc : ombré sous la paupière du haut et vers les coins.
                k = 1 - 0.35 * max(0, 1 - (dy + half) / (half * 0.9)) - 0.25 * abs(nx) ** 3
                c = shade("#ece8de", max(0.45, k))
            if edge < 1.6 and d > iris_r:
                c = rgb("#1c1418")
            img.putpixel((x, y), c)
    # Des veinules rouges qui partent des coins vers l'iris.
    for side in (-1, 1):
        for _ in range(4):
            x, y = cx + side * (rx - 6), cy + rng.uniform(-6, 6)
            for _ in range(rng.randint(10, 22)):
                x -= side * rng.uniform(0.6, 1.4)
                y += rng.uniform(-0.9, 0.9)
                xi, yi = int(round(x)), int(round(y))
                if 0 <= xi < w and 0 <= yi < h and img.getpixel((xi, yi))[3] and \
                        math.hypot(xi - cx, yi - cy) > iris_r + 1:
                    img.putpixel((xi, yi), mix(img.getpixel((xi, yi)), (150, 20, 30, 255), 0.6))
    # Le reflet, en haut à gauche de la pupille.
    for x, y in ((cx - 5, cy - 5), (cx - 4, cy - 5), (cx - 5, cy - 4), (cx - 4, cy - 4), (cx - 2, cy - 6)):
        img.putpixel((int(x), int(y)), rgb("#ffffff"))
    return img


def arm():
    """Un bras d'ombre, 32x128, la main en haut : il part large du bord de l'écran et s'effile, les
    doigts écartés. Des bords flous, un reflet violacé sur un flanc."""
    w, h = 32, 128
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ink = rgb("#08060c")
    sheen = rgb("#2e2244")

    def put(x, y, a, c=ink):
        if 0 <= x < w and 0 <= y < h:
            old = img.getpixel((x, y))
            if a > old[3]:
                img.putpixel((x, y), (*c[:3], a))

    def blob(x, y, r, c=ink):
        for yy in range(int(y - r - 1), int(y + r + 2)):
            for xx in range(int(x - r - 1), int(x + r + 2)):
                d = math.hypot(xx - x, yy - y)
                if d <= r + 0.8:
                    put(xx, yy, int(255 * min(1, r + 0.8 - d)), c)

    # Le bras : une coulée ondulante, de 7 pixels de rayon en bas à 3 sous le poignet.
    for y in range(h - 1, 28, -1):
        t = (h - y) / (h - 28)
        x = w / 2 + math.sin(t * 5.5) * 3 * (1 - t * 0.5)
        r = 7 - 4 * t
        blob(x, y, r)
        if y % 2 == 0:
            put(int(x - r + 1.5), y, 200, sheen)
    # La paume, puis quatre doigts écartés et un pouce.
    px, py = w / 2 + math.sin(5.5) * 1.5, 24
    for k in range(5):
        blob(px, py - k * 0.8, 4.2)
    fingers = [(-0.55, 13), (-0.18, 16), (0.15, 15), (0.48, 12)]
    for angle, length in fingers:
        for s in range(length):
            x = px + math.sin(angle) * (s + 3) + math.sin(s * 0.5 + angle * 4) * 0.4
            y = py - 3 - math.cos(angle) * (s + 3)
            blob(x, y, 1.3 - s / length * 0.5)
    for s in range(9):
        blob(px - 4 - s * 0.85, py + 1 - s * 0.55, 1.2)
    return img


def soul_eye():
    """L'œil qui s'ouvre dans le sol sous une âme qu'on prend, 160x32 : l'œil de la Porte réduit à
    64x32, cerné d'une ombre, aux deux places où la plaque du modèle (64x0x32) cherche sa face du
    dessus et celle du dessous."""
    small = eye().resize((64, 32), Image.LANCZOS)
    plate = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    # L'ombre : l'amande élargie, noire, qui s'efface vers l'extérieur.
    cx, cy = 31.5, 15.5
    for y in range(32):
        for x in range(64):
            nx = (x - cx) / 32
            if abs(nx) >= 1:
                continue
            half = 15.5 * (1 - nx * nx) ** 0.6
            dy = abs(y - cy)
            if dy <= half:
                a = int(200 * min(1, (half - dy) / 3 + 0.2) * min(1, (1 - abs(nx)) * 6))
                plate.putpixel((x, y), (10, 4, 8, a))
    plate.alpha_composite(small)
    img = Image.new("RGBA", (160, 32), (0, 0, 0, 0))
    img.paste(plate, (32, 0))
    img.paste(plate, (96, 0))
    return img


def promised_eye():
    """L'œil du Jour promis, 256x128 : il s'ouvre autour de l'éclipse et la lune noire en est la
    pupille, la couronne du soleil son iris. Une amande d'un blanc sale injectée de sang, cernée d'une
    lueur rouge sombre qui se fond dans le ciel, des veines épaisses qui courent vers l'iris. La pupille
    (rayon {PUPIL}) est au centre exact de l'image : le jeu la pose sur la lune.""".replace("{PUPIL}", str(PROMISED_PUPIL))
    w, h = 256, 128
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    rng = random.Random("promised_eye")
    cx, cy = w / 2 - 0.5, h / 2 - 0.5
    rx, ry = 118, 50
    pupil_r, iris_r = PROMISED_PUPIL, 34
    for y in range(h):
        for x in range(w):
            nx = (x - cx) / rx
            if abs(nx) >= 1.06:
                continue
            half = ry * max(0.0, 1 - nx * nx) ** 0.75
            dy = y - cy
            edge = half - abs(dy)
            if edge < 0:
                # La lueur autour de l'amande : du rouge sombre qui s'efface en quelques pixels.
                glow = 1 + edge / 7
                if glow > 0 and abs(nx) < 1.04:
                    img.putpixel((x, y), (120, 8, 16, int(150 * glow ** 2)))
                continue
            d = math.hypot(x - cx, y - cy)
            ang = math.atan2(y - cy, x - cx)
            if d <= pupil_r - 1:
                c = rgb("#020103")
            elif d <= pupil_r + 0.6:
                # Le bord de la lune, à peine violacé.
                c = rgb("#2a1830")
            elif d <= iris_r:
                # La couronne : blanche et brûlante contre la lune, puis or, puis rouge, en rayons.
                t = (d - pupil_r) / (iris_r - pupil_r)
                rays = 0.78 + 0.22 * math.sin(ang * 31) * math.sin(ang * 7 + 1.3)
                if t < 0.35:
                    c = mix("#fffbe8", "#ffd27a", t / 0.35)
                elif t < 0.75:
                    c = mix("#ffd27a", "#e0581c", (t - 0.35) / 0.4)
                else:
                    c = mix("#e0581c", "#5a0a12", (t - 0.75) / 0.25)
                c = shade(c, rays if t > 0.2 else 1)
                if d > iris_r - 1.2:
                    c = rgb("#2a0408")
            else:
                # Le blanc, sali et rougi, assombri sous la paupière et vers les coins.
                k = 1 - 0.4 * max(0, 1 - (dy + half) / (half * 0.8)) - 0.3 * abs(nx) ** 3
                c = shade(mix("#e8dccb", "#d9a89a", 0.25 + 0.4 * abs(nx)), max(0.4, k))
            if edge < 2.2 and d > iris_r:
                c = rgb("#140608")
            img.putpixel((x, y), c)
    # Les veines : depuis les coins et le haut, épaisses puis fines, qui se ramifient vers l'iris.
    def vein(x, y, dx, dy, length, width):
        for step in range(length):
            x += dx + rng.uniform(-0.5, 0.5)
            y += dy + rng.uniform(-0.5, 0.5)
            r = width * (1 - step / length)
            for yy in range(int(y - r - 1), int(y + r + 2)):
                for xx in range(int(x - r - 1), int(x + r + 2)):
                    if not (0 <= xx < w and 0 <= yy < h):
                        continue
                    px = img.getpixel((xx, yy))
                    if px[3] < 255 or math.hypot(xx - cx, yy - cy) <= iris_r + 1.5:
                        continue
                    if math.hypot(xx - x, yy - y) <= r + 0.5:
                        img.putpixel((xx, yy), mix(px, (130, 6, 18, 255), 0.75))
            if length - step > 8 and rng.random() < 0.08:
                vein(x, y, dx + rng.uniform(-0.6, 0.6), dy + rng.uniform(-0.6, 0.6), (length - step) // 2,
                     r * 0.6)
    for side in (-1, 1):
        for _ in range(6):
            sx, sy = cx + side * (rx - 8), cy + rng.uniform(-14, 14)
            to = math.atan2(cy - sy, cx - sx) + rng.uniform(-0.35, 0.35)
            vein(sx, sy, math.cos(to) * 1.1, math.sin(to) * 1.1, rng.randint(45, 75), rng.uniform(1.0, 1.8))
    for _ in range(5):
        sx, sy = cx + rng.uniform(-70, 70), cy - rng.uniform(30, 40)
        to = math.atan2(cy - sy, cx - sx) + rng.uniform(-0.4, 0.4)
        vein(sx, sy, math.cos(to), math.sin(to), rng.randint(15, 25), rng.uniform(0.7, 1.2))
    return img


def build():
    os.makedirs(OUT, exist_ok=True)
    eye().save(os.path.join(OUT, "eye.png"))
    arm().save(os.path.join(OUT, "arm.png"))
    promised_eye().save(os.path.join(OUT, "promised_eye.png"))
    entity = os.path.join(OUT, "..", "..", "entity")
    soul_eye().save(os.path.join(entity, "soul_eye.png"))
    print("cinématique : eye, arm, promised_eye, soul_eye")


if __name__ == "__main__":
    build()
