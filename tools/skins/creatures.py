"""Les textures des créatures et objets en volume qui ne sont pas des humanoïdes : chimères, golem,
lézard d'Envy, mains de la Porte, fauteuil roulant, automails.

Les boîtes reprennent les modèles vanilla (ours polaire, araignée, golem de fer, poisson d'argent)
ou ceux du mod (GateHandRenderer, WheelchairRenderer) : (u, v, largeur, hauteur, profondeur).
`python tools/skins/creatures.py [nom ...]`.
"""
from __future__ import annotations

import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
from skinlib import FACES, SIDES, Skin, mix, shade  # noqa: E402
from characters import OUT  # noqa: E402

CREATURES = {}


def creature(name, size, parts):
    def register(fn):
        CREATURES[name] = (fn, size, parts)
        return fn
    return register


def stitches(s, part, f, x, y, length, vertical=True, color="#5a1e1e"):
    """Une couture de chimère : des points sombres, un sur deux."""
    for n in range(length):
        xx, yy = (x, y + n) if vertical else (x + n, y)
        if n % 2 == 0:
            s.px(part, f, xx, yy, color)
        else:
            s.tint(part, f, xx, yy, 1, 1, 0.8)


# --- chimères -----------------------------------------------------------------------------------
@creature("chimera_beast", (128, 64), {
    "body": (0, 0, 10, 10, 18), "mane": (56, 0, 12, 12, 6), "head": (92, 0, 8, 8, 6), "snout": (92, 14, 5, 4, 3),
    "ear": (108, 14, 2, 2, 1), "fore": (0, 28, 4, 10, 4), "hind": (16, 28, 4, 10, 4),
    "tail1": (32, 28, 3, 3, 6), "tail2": (50, 28, 2, 2, 5), "tail3": (64, 28, 2, 2, 4), "snake": (76, 28, 3, 2, 4)})
def chimera_beast(s):
    """Une chimère de Tucker : un torse de lion à crinière, un arrière-train de loup gris cousu en
    travers, et une queue de serpent écaillée qui finit en tête, langue fourchue."""
    lion, mane, wolf, scale = "#c08a44", "#6e4424", "#7d7a74", "#4e6a3a"
    s.fill("body", lion, "fur")
    # L'arrière (face du fond) et le dessus de la croupe passent au pelage de loup, une couture en travers.
    s.material("body", "back", wolf, "fur")
    w, h = s.size("body", "top")
    s.material("body", "top", wolf, "fur", y=h // 2, h=h - h // 2)
    stitches(s, "body", "top", 0, h // 2, w, vertical=False)
    for f in ("right", "left"):
        w, h = s.size("body", f)
        stitches(s, "body", f, w // 2, 0, h)
    s.material("body", "bottom", mix(lion, "#f0dcb0", 0.35), "fur")
    s.fill("mane", mane, "fur")
    s.material("mane", "front", shade(mane, 0.8), "fur")
    s.fill("head", lion, "fur")
    s.material("head", "top", mane, "fur")
    # Les yeux jaunes à pupille fendue, l'arcade sombre.
    s.rect("head", "front", 1, 3, 2, 1, "#e8c020")
    s.rect("head", "front", 5, 3, 2, 1, "#e8c020")
    s.px("head", "front", 2, 3, "#1a1208")
    s.px("head", "front", 5, 3, "#1a1208")
    s.tint("head", "front", 0, 2, 8, 1, 0.75)
    stitches(s, "head", "right", 0, 5, 6, vertical=False)
    stitches(s, "head", "left", 0, 5, 6, vertical=False)
    s.fill("snout", "#dcb27a", "fur")
    s.rect("snout", "front", 1, 0, 3, 1, "#2a1a14")
    s.rect("snout", "front", 0, 3, 5, 1, "#3a1a18")
    s.px("snout", "front", 0, 3, "#f0eadc")
    s.px("snout", "front", 4, 3, "#f0eadc")
    s.fill("ear", mane, "fur")
    # Les pattes : lion devant, loup derrière, des griffes claires.
    s.fill("fore", lion, "fur")
    s.fill("hind", wolf, "fur")
    for leg in ("fore", "hind"):
        s.band(leg, 9, 1, shade(s.pget(leg, "front", 1, 5), 0.75), "fur")
        for x in (0, 2):
            s.px(leg, "front", x, 9, "#e6dccb")
        s.material(leg, "bottom", "#3a2a22", "leather")
    # La queue de serpent : des écailles vertes, un ventre clair, la tête aux yeux rouges.
    for seg in ("tail1", "tail2", "tail3", "snake"):
        s.fill(seg, scale, "stone")
        s.material(seg, "bottom", "#c8c49a", "skin")
        for f in ("right", "left", "top"):
            w, h = s.size(seg, f)
            for x in range(0, w, 2):
                s.tint(seg, f, x, 0, 1, h, 0.8)
    stitches(s, "tail1", "top", 0, 0, 3, vertical=False)
    s.px("snake", "front", 0, 0, "#e02020")
    s.px("snake", "front", 2, 0, "#e02020")
    s.px("snake", "front", 1, 1, "#c03050")


@creature("chimera_crawler", (64, 64), {
    "head": (0, 0, 8, 8, 8), "neck": (32, 0, 4, 4, 4), "body": (0, 16, 8, 6, 12),
    "dog": (40, 16, 3, 8, 3), "arm": (52, 16, 3, 10, 3), "leg": (0, 34, 16, 2, 2)})
def chimera_crawler(s):
    """La chimère rampante : un tronc de chien pelé et cousu, une tête de chien aux orbites rouges,
    des pattes de chien, des bras d'homme et des pattes de chitine."""
    fur, skin, chitin = "#7a5a3e", "#b88a72", "#2a2420"
    s.fill("head", fur, "fur")
    s.fill("neck", fur, "fur")
    s.fill("body", fur, "fur")
    # Des plaques de peau nue là où le pelage est tombé, et des coutures.
    for part, f, x, y, w, h in (("body", "top", 2, 3, 3, 4), ("body", "top", 5, 8, 2, 3), ("body", "right", 3, 2, 3, 2),
                                ("body", "left", 6, 1, 2, 2), ("head", "top", 1, 2, 2, 2)):
        s.material(part, f, skin, "skin", x=x, y=y, w=w, h=h)
    for f in ("right", "left"):
        w, h = s.size("body", f)
        stitches(s, "body", f, 4, 0, h)
        stitches(s, "body", f, 8, 0, h)
    w, h = s.size("body", "top")
    stitches(s, "body", "top", 0, 4, w, vertical=False)
    stitches(s, "body", "top", 0, 8, w, vertical=False)
    # Le visage : un museau de chien, des orbites où brûle le rouge.
    s.material("head", "front", mix(fur, skin, 0.4), "fur")
    for x, y in ((1, 2), (2, 2), (5, 2), (6, 2)):
        s.px("head", "front", x, y, "#e02818")
    s.rect("head", "front", 1, 3, 2, 1, "#1a0e0c")
    s.rect("head", "front", 5, 3, 2, 1, "#1a0e0c")
    s.rect("head", "front", 2, 5, 4, 2, "#d8b8a0")
    s.rect("head", "front", 3, 5, 2, 1, "#1a1214")
    s.rect("head", "front", 2, 7, 4, 1, "#3a1416")
    s.px("head", "front", 2, 7, "#ece2d0")
    s.px("head", "front", 5, 7, "#ece2d0")
    s.material("head", "right", shade(fur, 0.7), "fur", x=3, w=3, y=0, h=4)
    s.material("head", "left", shade(fur, 0.7), "fur", x=2, w=3, y=0, h=4)
    # Pattes de chien, bras d'homme (une couture au coude), pattes de chitine luisantes.
    s.fill("dog", fur, "fur")
    s.material("dog", "bottom", "#2a1a14", "leather")
    s.fill("arm", skin, "skin")
    s.band("arm", 0, 2, fur, "fur")
    for f in SIDES:
        w, h = s.size("arm", f)
        stitches(s, "arm", f, 0, 5, w, vertical=False)
    s.material("arm", "bottom", shade(skin, 0.85), "skin")
    s.fill("leg", chitin, "metal")
    for f in ("front", "back", "top", "bottom"):
        w, h = s.size("leg", f)
        for x in (4, 9):
            if x < w:
                s.tint("leg", f, x, 0, 1, h, 1.6)


@creature("chimera_griffon", (128, 64), {
    "body": (0, 0, 10, 10, 18), "head": (56, 0, 7, 7, 6), "beak": (56, 13, 3, 3, 3), "crest": (68, 13, 2, 3, 5),
    "wing": (82, 0, 1, 9, 16), "tail": (32, 28, 3, 3, 8), "fore": (0, 28, 4, 10, 4), "hind": (16, 28, 4, 10, 4)})
def chimera_griffon(s):
    """Le griffon : un corps de fauve fauve, une tête et des ailes de rapace aux plumes brunes et
    blanches, un bec jaune crochu, des serres devant ; une couture là où les plumes rejoignent le poil."""
    fawn, feather, white, beak = "#b88a4e", "#6a4a30", "#ece4d4", "#e0b030"
    s.fill("body", fawn, "fur")
    s.material("body", "bottom", mix(fawn, white, 0.4), "fur")
    # Le poitrail et l'avant du dos sont emplumés ; une couture sépare les plumes du pelage.
    s.material("body", "front", feather, "hair")
    w, h = s.size("body", "top")
    s.material("body", "top", feather, "hair", h=h // 3)
    stitches(s, "body", "top", 0, h // 3, w, vertical=False)
    for f in ("right", "left"):
        w, h = s.size("body", f)
        x = 4 if f == "right" else w - 5
        s.material("body", f, feather, "hair", x=0 if f == "right" else w - 4, w=4, y=0, h=h)
        stitches(s, "body", f, x, 0, h)
    s.fill("head", white, "hair")
    s.material("head", "top", feather, "hair")
    for f in ("right", "left"):
        s.material("head", f, feather, "hair", y=0, h=2)
    # Les yeux de rapace : un iris orangé, une arcade sombre.
    s.rect("head", "front", 1, 2, 2, 1, "#f08a20")
    s.rect("head", "front", 4, 2, 2, 1, "#f08a20")
    s.px("head", "front", 2, 2, "#120a06")
    s.px("head", "front", 4, 2, "#120a06")
    s.tint("head", "front", 0, 1, 7, 1, 0.7)
    s.fill("beak", beak, "skin")
    s.material("beak", "bottom", shade(beak, 0.7), "skin")
    s.px("beak", "front", 1, 2, shade(beak, 0.55))
    s.fill("crest", feather, "hair")
    # Les ailes : des rémiges en bandes, plus sombres au bout.
    s.fill("wing", feather, "hair")
    for f in ("right", "left"):
        w, h = s.size("wing", f)
        for x in range(0, w, 3):
            s.tint("wing", f, x, 0, 1, h, 0.75)
        s.band_tint("wing", h - 3, 3, 0.7, faces=(f,))
        s.material("wing", f, white, "hair", x=0, w=w, y=0, h=2)
    s.fill("tail", fawn, "fur")
    s.material("tail", "back", shade(fawn, 0.6), "fur")
    # Des serres jaunes devant, des pattes de fauve derrière.
    s.fill("fore", beak, "skin")
    s.band("fore", 0, 4, feather, "hair")
    for x in (0, 2):
        s.px("fore", "front", x, 9, "#2a2018")
    s.fill("hind", fawn, "fur")
    s.material("hind", "bottom", "#3a2a22", "leather")


@creature("chimera_horned", (128, 64), {
    "body": (0, 0, 12, 12, 20), "head": (64, 0, 8, 8, 7), "horn": (94, 0, 4, 3, 3), "curl": (94, 6, 2, 4, 3),
    "beard": (108, 0, 2, 3, 1), "tail": (40, 32, 2, 7, 1), "fore": (0, 32, 5, 10, 5), "hind": (20, 32, 5, 10, 5)})
def chimera_horned(s):
    """La bête cornue : la robe pie d'une vache sur un avant de bélier laineux, des cornes enroulées
    couleur d'os, une barbe de bouc, et des coutures là où les bêtes se rejoignent."""
    hide, patch, wool, horn = "#e8e2d6", "#3a302a", "#d8d0c0", "#c8b48a"
    s.fill("body", hide, "fur")
    for f, x, y, w, h in (("top", 2, 4, 5, 6), ("top", 7, 12, 4, 5), ("right", 6, 2, 6, 5), ("left", 9, 4, 5, 4),
                          ("back", 3, 3, 5, 4)):
        s.material("body", f, patch, "fur", x=x, y=y, w=w, h=h)
    # L'avant est de laine épaisse ; une couture en travers.
    s.material("body", "front", wool, "hair")
    w, h = s.size("body", "top")
    s.material("body", "top", wool, "hair", h=4)
    stitches(s, "body", "top", 0, 4, w, vertical=False)
    for f in ("right", "left"):
        w, h = s.size("body", f)
        s.material("body", f, wool, "hair", x=0 if f == "right" else w - 4, w=4, y=0, h=h)
        stitches(s, "body", f, 4 if f == "right" else w - 5, 0, h)
    s.fill("head", wool, "hair")
    s.material("head", "front", mix(wool, "#a09080", 0.4), "fur")
    s.rect("head", "front", 1, 3, 2, 1, "#c8a040")
    s.rect("head", "front", 5, 3, 2, 1, "#c8a040")
    s.px("head", "front", 2, 3, "#120c08")
    s.px("head", "front", 5, 3, "#120c08")
    s.rect("head", "front", 2, 6, 4, 2, "#6a5a52")
    s.px("head", "front", 3, 6, "#1a1210")
    s.px("head", "front", 4, 6, "#1a1210")
    for part in ("horn", "curl"):
        s.fill(part, horn, "stone")
        for f in SIDES:
            w, h = s.size(part, f)
            for y in range(0, h, 2):
                s.tint(part, f, 0, y, w, 1, 0.8)
    s.fill("beard", "#8a7a6a", "hair")
    s.fill("tail", hide, "fur")
    s.material("tail", "front", patch, "hair", y=4, h=3)
    for leg in ("fore", "hind"):
        s.fill(leg, hide if leg == "hind" else wool, "fur")
        s.band(leg, 8, 2, "#2a2420", "stone")


@creature("chimera_salamander", (128, 64), {
    "body": (0, 0, 10, 6, 20), "head": (60, 0, 10, 5, 6), "eye": (92, 0, 3, 2, 3), "tongue": (60, 12, 2, 1, 10),
    "tail": (0, 30, 6, 4, 8), "tip": (28, 30, 4, 3, 8), "leg": (0, 44, 3, 4, 3)})
def chimera_salamander(s):
    """La salamandre : une peau humide vert sombre tachée de jaune, un ventre pâle, une tête de
    grenouille aux gros yeux dorés, une langue rose, et une couture sur la nuque."""
    green, spot, belly, pink = "#3e5a3a", "#d8b030", "#c8c8a0", "#d86878"
    for part in ("body", "head", "tail", "tip", "leg"):
        s.fill(part, green, "skin")
        s.material(part, "bottom", belly, "skin")
    rng = s.rng
    for part in ("body", "tail", "tip", "head"):
        for f in ("top", "right", "left"):
            w, h = s.size(part, f)
            for _ in range(max(2, w * h // 14)):
                s.px(part, f, rng.randrange(w), rng.randrange(h), spot)
    w, h = s.size("body", "top")
    stitches(s, "body", "top", 0, 2, w, vertical=False)
    s.material("head", "front", shade(green, 0.85), "skin")
    s.rect("head", "front", 1, 3, 8, 1, "#1a2418")
    s.fill("eye", "#e0b020", "flat")
    s.material("eye", "front", "#e0b020", "flat")
    s.px("eye", "front", 1, 0, "#0e0a06")
    s.px("eye", "front", 1, 1, "#0e0a06")
    s.material("eye", "top", green, "skin")
    s.fill("tongue", pink, "skin")
    s.material("tongue", "front", shade(pink, 0.8), "skin")
    for f in ("front", "right", "left", "back"):
        s.px("leg", f, 0, 3, "#1a2418")
        s.px("leg", f, 2, 3, "#1a2418")


@creature("chimera_human", (64, 64), {
    "head": (0, 0, 6, 6, 5), "hair": (22, 0, 7, 9, 4), "ear": (44, 0, 1, 5, 2), "body": (0, 16, 6, 6, 12),
    "mane": (0, 46, 7, 3, 12), "leg": (0, 36, 2, 7, 2), "tail": (24, 36, 2, 2, 7)})
def chimera_human(s):
    """La chimère humaine de Tucker : un pelage de chien long et clair, de longues mèches châtaines
    tombant de la tête comme des nattes, et un regard d'enfant, triste et doux."""
    fur, hair, skin = "#e8dcc4", "#8a5a3a", "#e0b8a0"
    s.fill("body", fur, "fur")
    s.fill("mane", hair, "hair")
    for f in SIDES:
        w, h = s.size("mane", f)
        for x in range(0, w, 2):
            s.tint("mane", f, x, 0, 1, h, 0.85)
    s.fill("leg", fur, "fur")
    s.material("leg", "bottom", "#6a5a4a", "leather")
    s.fill("tail", fur, "fur")
    s.fill("head", fur, "fur")
    # Le visage : des yeux bleus d'enfant, une petite truffe, presque un sourire.
    s.material("head", "front", mix(fur, skin, 0.5), "skin")
    s.rect("head", "front", 1, 2, 1, 1, "#3a6ab0")
    s.rect("head", "front", 4, 2, 1, 1, "#3a6ab0")
    s.px("head", "front", 1, 1, "#4a3020")
    s.px("head", "front", 4, 1, "#4a3020")
    s.rect("head", "front", 2, 4, 2, 1, "#3a2a24")
    s.px("head", "front", 2, 5, "#b07a6a")
    s.px("head", "front", 3, 5, "#b07a6a")
    # Les longues mèches, et les oreilles pendantes.
    s.fill("hair", hair, "hair")
    # Le devant reste ouvert : on y voit le visage.
    w, h = s.size("hair", "front")
    s.rect("hair", "front", 0, 0, w, h, None)
    for f in ("right", "left", "back"):
        w, h = s.size("hair", f)
        for x in range(0, w, 2):
            s.tint("hair", f, x, 0, 1, h, 0.82)
    s.fill("ear", hair, "hair")
    w, h = s.size("body", "top")
    stitches(s, "body", "top", 0, h // 2, w, vertical=False, color="#9a6a5a")


# --- le golem de pierre ---------------------------------------------------------------------------
GLOW = "#7fd8ff"


@creature("stone_golem", (128, 128), {
    "head": (0, 0, 8, 10, 8), "nose": (24, 0, 2, 4, 2), "body": (0, 40, 18, 12, 11), "waist": (0, 70, 9, 5, 6),
    "rarm": (60, 21, 4, 30, 6), "larm": (60, 58, 4, 30, 6), "rleg": (37, 0, 6, 16, 5), "lleg": (60, 0, 6, 16, 5)})
def stone_golem(s):
    """Un golem levé par l'alchimie : des blocs de pierre appareillés, un cercle gravé sur le torse,
    des lignes de transmutation qui luisent encore."""
    stone = "#8a8780"
    for part in s.parts:
        s.fill(part, stone, "stone")

    def masonry(part, f, course=4, offset=0):
        """Un appareil de pierres : des joints horizontaux, des joints verticaux décalés."""
        w, h = s.size(part, f)
        for y in range(course - 1, h, course):
            s.tint(part, f, 0, y, w, 1, 0.72)
        for row, y0 in enumerate(range(0, h, course)):
            for x in range((row * 3 + offset) % 5, w, 5):
                s.tint(part, f, x, y0, 1, min(course - 1, h - y0), 0.78)

    for part in ("body", "waist", "rarm", "larm", "rleg", "lleg"):
        for f in SIDES:
            masonry(part, f)
    # La tête : arcade lourde, deux yeux de lumière, le nez taillé.
    masonry("head", "back")
    s.tint("head", "front", 0, 3, 8, 1, 0.65)
    for x in (1, 5):
        s.rect("head", "front", x, 4, 2, 1, GLOW)
        s.px("head", "front", x, 5, shade(GLOW, 0.55))
    s.tint("head", "front", 0, 8, 8, 2, 0.85)
    s.fill("nose", shade(stone, 0.95), "stone")
    # Le cercle de transmutation qui l'a animé, gravé au milieu du torse.
    cx, cy, r = 8.5, 5.5, 4.6
    w, h = s.size("body", "front")
    for y in range(h):
        for x in range(w):
            d = ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5
            on_ring = abs(d - r) < 0.55
            on_tri = abs((y - (cy - r + 1)) - abs(x - cx) * 1.7) < 0.6 and y <= cy + 2.6
            on_base = abs(y - (cy + 2.5)) < 0.5 and abs(x - cx) <= 3.6
            if on_ring or on_tri or on_base:
                s.px("body", "front", x, y, GLOW if on_ring else mix(GLOW, stone, 0.25))
    s.px("body", "front", 8, 5, "#ffffff")
    # Les lignes d'alchimie descendent le long des bras jusqu'aux poings.
    for arm in ("rarm", "larm"):
        w, h = s.size(arm, "front")
        for y in range(4, h - 4):
            if y % 7 != 3:
                s.px(arm, "front", w // 2, y, mix(GLOW, stone, 0.35))
        s.band(arm, h - 4, 4, shade(stone, 0.85), "stone")
    # De la mousse et des cailloux dans les jointures, en bas des jambes.
    for leg in ("rleg", "lleg"):
        s.band(leg, 13, 3, shade(stone, 0.78), "stone")
        for f in SIDES:
            s.px(leg, f, 1, 12, "#5d7340")
            s.px(leg, f, 2, 12, "#4a5e33")


# --- le lézard d'Envy -----------------------------------------------------------------------------
@creature("envy_lizard", (64, 32), {
    "s0": (0, 0, 3, 2, 2), "s1": (0, 4, 4, 3, 2), "s2": (0, 9, 6, 4, 3), "s3": (0, 16, 3, 3, 3), "s4": (0, 22, 2, 2, 3),
    "s5": (11, 0, 2, 1, 2), "s6": (13, 4, 1, 1, 2), "l0": (20, 0, 10, 8, 3), "l1": (20, 11, 6, 4, 3),
    "l2": (20, 18, 6, 5, 2)})
def envy_lizard(s):
    """Envy réduit à sa vraie taille : un petit lézard vert sombre, les yeux rouges, l'ouroboros."""
    green, belly = "#3c6a34", "#a8b86a"
    for part in s.parts:
        s.fill(part, green, "stone")
        s.material(part, "bottom", belly, "skin")
        w, h = s.size(part, "top")
        for x in range(0, w, 2):
            s.tint(part, "top", x, 0, 1, h, 0.75)
    for part in ("l0", "l1", "l2"):
        s.fill(part, shade(green, 0.8), "stone")
        s.material(part, "top", shade(green, 0.7), "stone")
    # La tête : deux yeux rouges, l'ouroboros minuscule sur le dos.
    s.px("s0", "front", 0, 0, "#e0202a")
    s.px("s0", "front", 2, 0, "#e0202a")
    s.px("s0", "front", 1, 1, "#1a1010")
    s.px("s2", "top", 2, 1, "#c0182c")
    s.px("s2", "top", 3, 1, "#c0182c")
    s.px("s2", "top", 2, 2, "#c0182c")


# --- la Porte -------------------------------------------------------------------------------------
@creature("gate_hand", (64, 64), {"arm": (0, 0, 3, 3, 16), "palm": (0, 20, 4, 2, 3), "finger": (20, 20, 1, 1, 3),
                                  "fingertip": (30, 20, 1, 1, 2), "thumb": (20, 26, 1, 1, 2),
                                  "thumbtip": (30, 26, 1, 1, 2)})
def gate_hand(s):
    """Les bras noirs de la Porte : une encre épaisse et humide, des reflets violacés qui courent le
    long du bras, des doigts qui s'effilent en fumée."""
    ink, sheen, vein = "#0b0910", "#18122a", "#060509"
    for part in s.parts:
        s.fill(part, ink, "stone")
    # Le bras : des reflets en longues traînées sur le dessus et les côtés, des veines plus sombres.
    for f in ("top", "right", "left", "front", "back", "bottom"):
        w, h = s.size("arm", f)
        for i in range(0, max(w, h), 3):
            x, y = (i % w, (i * 5) % h) if h > w else ((i * 5) % w, i % h)
            s.px("arm", f, x, y, sheen if f == "top" or i % 2 else vein)
    # La paume et les doigts : un lustre sur le dessus, les bouts qui se dissolvent.
    s.material("palm", "top", shade(sheen, 0.8), "stone")
    for part in ("fingertip", "thumbtip"):
        s.material(part, "front", "#3a2c4e", "stone")
        s.material(part, "top", shade(sheen, 0.9), "stone")


# --- le fauteuil roulant --------------------------------------------------------------------------
@creature("wheelchair", (64, 64), {
    "seat": (0, 0, 10, 2, 10), "back": (0, 12, 10, 10, 1), "armrest": (24, 12, 1, 1, 8), "handle": (44, 12, 1, 1, 3),
    "caster": (44, 18, 1, 3, 3), "footrest": (24, 24, 8, 1, 3), "frame": (48, 24, 1, 6, 1), "wheel": (0, 24, 1, 10, 10)})
def wheelchair(s):
    """Un fauteuil d'hôpital d'Amestris : cadre d'acier, assise de cuir vert, roues à rayons."""
    steel, leather, wood = "#9aa0a8", "#3e5a44", "#7a5434"
    s.fill("seat", steel, "metal")
    s.material("seat", "top", leather, "leather")
    s.fill("back", steel, "metal")
    s.material("back", "front", leather, "leather")
    s.material("back", "back", leather, "leather")
    for y in (3, 6):
        s.tint("back", "front", 1, y, 8, 1, 0.82)
    for x, y in ((2, 2), (7, 2), (2, 7), (7, 7)):
        s.px("back", "front", x, y, "#c8c8c0")
    s.fill("armrest", wood, "leather")
    s.fill("handle", "#1c1a1c", "leather")
    s.fill("caster", "#2a2a2e", "metal")
    s.fill("footrest", steel, "metal")
    s.fill("frame", steel, "metal")
    # La roue : un pneu noir, une jante d'acier, des rayons et un moyeu.
    s.fill("wheel", "#1e1d22", "leather")
    for f in ("right", "left"):
        w, h = s.size("wheel", f)
        cx, cy = (w - 1) / 2, (h - 1) / 2
        for y in range(h):
            for x in range(w):
                d = ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5
                if d > 5.2:
                    s.px("wheel", f, x, y, None)
                elif d > 4.2:
                    s.px("wheel", f, x, y, "#1e1d22")
                elif d > 3.4:
                    s.px("wheel", f, x, y, shade(steel, 1.1))
                elif x in (4, 5) or y in (4, 5) or abs(x - y) < 0.6 or abs(x + y - 9) < 0.6:
                    s.px("wheel", f, x, y, steel)
                else:
                    s.px("wheel", f, x, y, None)
        s.rect("wheel", f, 4, 4, 2, 2, "#5a5e66")


# --- automails ------------------------------------------------------------------------------------
LIMBS = {"rarm": (40, 16, 4, 12, 4), "larm": (32, 48, 4, 12, 4), "rleg": (0, 16, 4, 12, 4), "lleg": (16, 48, 4, 12, 4),
         "rsleeve": (40, 32, 4, 12, 4), "lsleeve": (48, 48, 4, 12, 4), "rpants": (0, 32, 4, 12, 4),
         "lpants": (0, 48, 4, 12, 4)}


def automail(s, metal, joint, accent, bolts, heavy=False):
    """Un membre mécanique : plaques, articulations à nu, rivets ; la surcouche porte les blindages."""
    for part in ("rarm", "larm", "rleg", "lleg"):
        s.fill(part, metal, "metal")
        # L'épaule ou la hanche, le coude ou le genou : des joints sombres et des pistons.
        s.band(part, 0, 1, shade(metal, 0.7), "metal")
        s.band(part, 5, 1, joint, "metal")
        s.tint(part, "front", 1, 5, 2, 1, 1.6)
        # Le piston qui relie les deux segments, à l'arrière du coude ou du genou.
        s.rect(part, "back", 1, 4, 2, 3, shade(joint, 1.8))
        s.px(part, "back", 1, 5, shade(metal, 1.15))
        for f in SIDES:
            w, _ = s.size(part, f)
            s.px(part, f, 0, 2, bolts)
            s.px(part, f, w - 1, 9, bolts)
            s.seam(part, f, w // 2, 7, 4, None, k=0.75)
        s.material(part, "top", shade(metal, 0.6), "metal")
    for arm in ("rarm", "larm"):
        # La main articulée : des phalanges séparées par des lignes sombres.
        s.band(arm, 10, 2, shade(metal, 0.92), "metal")
        for x in range(0, 4):
            s.tint(arm, "front", x, 11, 1, 1, 0.7 if x % 2 else 1.1)
        s.material(arm, "bottom", joint, "metal")
    for leg in ("rleg", "lleg"):
        s.band(leg, 10, 2, shade(metal, 0.8), "metal")
        s.material(leg, "bottom", joint, "metal")
    # La surcouche : une plaque d'avant-bras ou de tibia, aux couleurs du fabricant.
    for over, rows in (("rsleeve", (7, 10)), ("lsleeve", (7, 10)), ("rpants", (7, 10)), ("lpants", (7, 10))):
        y0, y1 = rows
        s.material(over, "front", accent, "metal", y=y0, h=y1 - y0)
        s.material(over, "right" if over[0] == "r" else "left", accent, "metal", y=y0, h=y1 - y0)
        s.px(over, "front", 0, y0, bolts)
        s.px(over, "front", 3, y0, bolts)
        if heavy:
            for f in SIDES:
                s.material(over, f, accent, "metal", y=0, h=4)
                s.tint(over, f, 0, 3, 4, 1, 0.7)


@creature("automail/iron", (64, 64), LIMBS)
def automail_iron(s):
    """L'automail de série : acier brut, comme celui d'Edward."""
    automail(s, "#a9afb6", "#2c2e33", "#c3c8ce", "#5a5e66")


@creature("automail/briggs", (64, 64), LIMBS)
def automail_briggs(s):
    """L'automail de Briggs : alliage noirci contre le gel, plaques épaisses aux épaules et aux hanches."""
    automail(s, "#5d636b", "#16171a", "#3a3e44", "#b8bcc2", heavy=True)


@creature("automail/rush_valley", (64, 64), LIMBS)
def automail_rush_valley(s):
    """L'automail de Rush Valley : acier poli, liserés de laiton, la fierté des artisans."""
    automail(s, "#c8ccd2", "#34302a", "#c8a24a", "#e8d080")


# --- la lame transmutée d'un bras d'automail -------------------------------------------------------
@creature("automail/blade", (64, 32), {
    "cuff": (0, 0, 5, 5, 5), "blade1": (0, 10, 4, 6, 1), "blade2": (10, 10, 3, 3, 1), "blade3": (18, 10, 2, 2, 1),
    "tip": (24, 10, 1, 2, 1), "spine": (32, 0, 1, 12, 2)})
def automail_blade(s):
    """La lame qu'on transmute de l'avant-bras, comme Ed : le manchon riveté d'où elle sort, l'acier
    poli qui s'éclaircit du dos vers le fil, une gorge le long de la lame, le fil presque blanc."""
    steel, dark, edge = "#b8c0cc", "#6a7480", "#f6f9fc"
    # Le manchon : de l'acier brut, une bande sombre à chaque bout, des rivets, un trait de cercle.
    s.fill("cuff", "#a9afb6", "metal")
    s.band("cuff", 0, 1, "#5a5e66", "metal")
    s.band("cuff", 4, 1, "#5a5e66", "metal")
    for f in SIDES:
        s.px("cuff", f, 1, 2, "#e1e5ea")
        s.px("cuff", f, 3, 2, "#e1e5ea")
    s.material("cuff", "bottom", "#3a3e44", "metal")
    # La lame : chaque face plate passe du dos (sombre) au fil (clair).
    for part in ("blade1", "blade2", "blade3", "tip"):
        s.fill(part, steel, "metal")
        for f in ("front", "back"):
            w, h = s.size(part, f)
            for x in range(w):
                t = x / max(1, w - 1) if f == "front" else 1 - x / max(1, w - 1)
                for y in range(h):
                    s.px(part, f, x, y, mix(dark, edge, 0.25 + 0.7 * t))
            # Le fil : la colonne la plus éloignée du dos, presque blanche.
            s.rect(part, f, w - 1 if f == "front" else 0, 0, 1, h, edge)
        # La tranche du fil, côté intérieur, et celle du dos.
        s.material(part, "left", edge, "metal")
        s.material(part, "right", dark, "metal")
    # La gorge, au milieu de la lame large.
    for f in ("front", "back"):
        s.seam("blade1", f, 1 if f == "front" else 2, 0, 6, None, k=0.78)
    s.px("tip", "front", 0, 1, "#ffffff")
    # Le dos épaissi : un acier plus sombre, une ligne claire sur l'arête.
    s.fill("spine", "#5e6670", "metal")
    s.seam("spine", "front", 0, 0, 12, "#9aa4b0")
    s.material("spine", "bottom", "#3a3e44", "metal")


# --- transmutation humaine ----------------------------------------------------------------------
@creature("failed_transmutation", (128, 64), {
    "mass": (0, 0, 10, 6, 12), "hump": (44, 0, 6, 4, 6), "head": (68, 0, 6, 5, 6), "arm": (92, 0, 2, 8, 2),
    "forearm": (100, 0, 2, 9, 2), "hand": (108, 0, 3, 1, 3), "gut": (20, 20, 2, 2, 6),
    "vertebra": (40, 20, 2, 2, 2), "eye": (104, 20, 2, 2, 1), "jaw": (110, 20, 4, 2, 3)})
def failed_transmutation(s):
    """Ce qui sort d'une transmutation humaine : une masse de chair à vif sur six bras, rouge sombre et
    grise par plaques, suintante de noir, une crête de vertèbres, un œil jaune unique, des entrailles
    violacées."""
    flesh, raw, grey, ichor = "#8a4a46", "#b0605a", "#6a5a58", "#1a0c0e"
    bone, gut = "#d8cdb0", "#6a2a3e"
    for part in ("mass", "hump", "head", "arm", "forearm", "hand", "jaw"):
        s.fill(part, flesh, "skin")
    # Des plaques : chair à vif, peau grise et morte, et l'encre noire qui suinte.
    patches = [("mass", "top", 1, 2, 4, 5, raw), ("mass", "top", 6, 6, 3, 4, grey), ("mass", "right", 2, 1, 5, 3, raw),
               ("mass", "left", 6, 2, 4, 2, grey), ("mass", "front", 1, 1, 3, 3, grey), ("hump", "top", 1, 1, 3, 3, raw),
               ("head", "top", 1, 1, 3, 4, grey), ("head", "right", 1, 0, 3, 3, raw)]
    for part, f, x, y, w, h, c in patches:
        s.material(part, f, c, "skin", x=x, y=y, w=w, h=h)
    for part, f, x, y, h in (("mass", "right", 8, 2, 4), ("mass", "left", 3, 3, 3), ("mass", "front", 6, 2, 4),
                             ("hump", "right", 2, 1, 3),
                             ("head", "front", 0, 2, 3)):
        for n in range(h):
            s.px(part, f, x, y + n, ichor)
            if n % 2 == 0:
                s.tint(part, f, x + 1, y + n, 1, 1, 0.7)
    # Des veines sombres sur les membres, des ongles noirs.
    for part in ("arm", "forearm"):
        s.material(part, "front", grey, "skin", y=2, h=3)
        for f in SIDES:
            w, h = s.size(part, f)
            s.seam(part, f, w // 2, 0, h, shade(flesh, 0.6))
    s.material("hand", "bottom", shade(flesh, 0.75), "skin")
    for f in SIDES:
        w, h = s.size("hand", f)
        for x in range(0, w, 2):
            s.px("hand", f, x, h - 1, ichor)
    # Les vertèbres jaunies, plus sombres au sommet.
    s.fill("vertebra", bone, "stone")
    s.material("vertebra", "top", shade(bone, 0.8), "stone")
    s.fill("gut", gut, "skin")
    for f in SIDES:
        w, h = s.size("gut", f)
        for x in range(0, w, 2):
            s.tint("gut", f, x, 0, 1, h, 0.75)
    # La tête : l'orbite creuse et noire, la mâchoire édentée sauf deux crocs.
    s.rect("head", "front", 3, 1, 2, 2, ichor)
    s.rect("head", "front", 1, 4, 4, 1, shade(flesh, 0.5))
    s.fill("eye", "#e8d040", "flat")
    s.material("eye", "front", "#e8d040", "flat")
    s.px("eye", "front", 0, 0, "#f6ecb0")
    s.px("eye", "front", 1, 1, "#120808")
    s.material("jaw", "top", "#3a1418", "skin")
    s.px("jaw", "front", 0, 0, bone)
    s.px("jaw", "front", 3, 0, bone)


def build(names=None):
    for name in names or CREATURES:
        fn, size, parts = CREATURES[name]
        s = Skin(name, size=size)
        s.parts = dict(parts)
        fn(s)
        path = os.path.join(OUT, name + ".png")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        s.save(path)
        print("texture", name)


if __name__ == "__main__":
    build(sys.argv[1:] or None)
