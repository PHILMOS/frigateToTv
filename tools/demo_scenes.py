#!/usr/bin/env python3
"""Dessine les caméras fictives des captures du README.

    pip install pillow
    python3 demo_scenes.py DOSSIER

Écrit `camera.jpg` pour chaque caméra vide, et `camera-objet.jpg` avec chaque objet détecté.
"""
import random
import sys
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter

W, H = 1280, 720
S = 2  # Dessin deux fois plus grand, puis réduit pour lisser les bords.


class Scene:
    def __init__(self, top, bottom):
        """Le fond est un dégradé vertical : le ciel, ou le mur d'une pièce."""
        ramp = Image.linear_gradient("L").resize((W * S, H * S))
        self.image = Image.composite(Image.new("RGB", ramp.size, bottom), Image.new("RGB", ramp.size, top), ramp)
        self.draw = ImageDraw.Draw(self.image)

    def poly(self, color, *points):
        self.draw.polygon([(x * S, y * S) for x, y in points], fill=color)

    def rect(self, color, x, y, w, h, radius=0, outline=None, width=0):
        self.draw.rounded_rectangle([x * S, y * S, (x + w) * S, (y + h) * S], radius * S, fill=color, outline=outline, width=width * S)

    def oval(self, color, x, y, w, h):
        self.draw.ellipse([x * S, y * S, (x + w) * S, (y + h) * S], fill=color)

    def line(self, color, width, *points):
        self.draw.line([(x * S, y * S) for x, y in points], fill=color, width=round(width * S), joint="curve")

    def shadow(self, x, y, w, h, strength=90):
        """Une ombre douce, posée sur ce qui est déjà dessiné."""
        mask = Image.new("L", (W, H))
        ImageDraw.Draw(mask).ellipse([x, y, x + w, y + h], fill=strength)
        mask = mask.filter(ImageFilter.GaussianBlur(6)).resize(self.image.size)
        self.image.paste((12, 16, 20), mask=mask)

    def tree(self, x, ground, size, color=(62, 104, 62)):
        self.shadow(x - size * .6, ground - size * .1, size * 1.2, size * .22)
        self.rect((92, 70, 52), x - size * .06, ground - size * .8, size * .12, size * .8)
        dark, light = tuple(int(c * .8) for c in color), tuple(min(255, int(c * 1.2)) for c in color)
        for tone, dx, dy, r in ((dark, -.38, -.95, .36), (dark, .36, -1.0, .36), (color, 0, -1.2, .46), (light, -.12, -1.36, .26)):
            self.oval(tone, x + size * (dx - r), ground + size * (dy - r), size * r * 2, size * r * 2)

    def window(self, x, y, w, h, glass=(142, 172, 188)):
        self.rect((238, 236, 230), x - 6, y - 6, w + 12, h + 12)
        self.rect(glass, x, y, w, h)
        self.poly(tuple(min(255, c + 24) for c in glass), (x + w * .2, y), (x + w * .5, y), (x + w * .3, y + h), (x, y + h))
        self.line((238, 236, 230), 5, (x + w / 2, y), (x + w / 2, y + h))

    def finish(self):
        """Un peu de grain et des coins plus sombres, comme une vraie caméra."""
        image = self.image.resize((W, H), Image.LANCZOS)
        shade = ImageChops.invert(Image.radial_gradient("L")).resize((W, H)).point(lambda v: min(255, 150 + v))
        image = ImageChops.multiply(image, Image.merge("RGB", [shade] * 3))
        grain = Image.effect_noise((W, H), 9)
        return ImageChops.overlay(image, Image.merge("RGB", [grain] * 3))


# Les objets : [x], [y] sont le milieu et le bas, [h] la hauteur.

def person(s, x, y, h, coat=(188, 74, 58)):
    s.shadow(x - h * .22, y - h * .05, h * .5, h * .1)
    trousers, skin = (44, 54, 74), (214, 168, 138)
    s.line(trousers, h * .085, (x - h * .03, y - h * .47), (x - h * .08, y - h * .22), (x - h * .1, y - h * .02))
    s.line(trousers, h * .085, (x + h * .03, y - h * .47), (x + h * .07, y - h * .24), (x + h * .11, y - h * .02))
    for foot in (-.13, .08):
        s.rect((28, 28, 32), x + h * foot, y - h * .035, h * .09, h * .035, h * .012)
    s.line(coat, h * .065, (x - h * .09, y - h * .76), (x - h * .15, y - h * .6), (x - h * .12, y - h * .46))
    s.line(coat, h * .065, (x + h * .09, y - h * .76), (x + h * .15, y - h * .6), (x + h * .17, y - h * .46))
    s.oval(skin, x - h * .15, y - h * .48, h * .05, h * .05)
    s.oval(skin, x + h * .15, y - h * .48, h * .05, h * .05)
    s.rect(coat, x - h * .115, y - h * .82, h * .23, h * .4, h * .06)
    s.rect(skin, x - h * .03, y - h * .87, h * .06, h * .07)
    s.oval(skin, x - h * .065, y - h, h * .13, h * .155)
    s.draw.pieslice([(x - h * .072) * S, (y - h * 1.01) * S, (x + h * .072) * S, (y - h * .87) * S], 180, 360, fill=(58, 42, 34))


def car(s, x, y, h, color=(52, 96, 148)):
    w = h * 2.9
    left = x - w / 2
    s.shadow(left - 10, y - h * .14, w + 20, h * .24, 130)
    s.poly(color, (left + w * .2, y - h * .58), (left + w * .32, y - h), (left + w * .66, y - h), (left + w * .82, y - h * .58))
    s.poly((168, 194, 206), (left + w * .24, y - h * .58), (left + w * .335, y - h * .92), (left + w * .48, y - h * .92), (left + w * .48, y - h * .58))
    s.poly((168, 194, 206), (left + w * .505, y - h * .58), (left + w * .505, y - h * .92), (left + w * .64, y - h * .92), (left + w * .77, y - h * .58))
    s.rect(color, left, y - h * .62, w, h * .44, h * .13)
    s.rect(tuple(int(c * .75) for c in color), left + w * .02, y - h * .3, w * .96, h * .12, h * .05)
    s.rect((250, 236, 190), left + w * .955, y - h * .52, w * .045, h * .11, 3)
    s.rect((196, 52, 44), left, y - h * .52, w * .035, h * .11, 3)
    s.line(tuple(int(c * .75) for c in color), 2, (left + w * .492, y - h * .56), (left + w * .492, y - h * .22))
    for wheel in (.2, .8):
        r = h * .2
        cx = left + w * wheel
        s.oval((26, 28, 32), cx - r, y - 2 * r, 2 * r, 2 * r)
        s.oval((168, 174, 180), cx - r * .55, y - r * 1.55, r * 1.1, r * 1.1)


def animal(s, x, y, h, color, cat):
    """Un chat, ou un chien selon les oreilles et la queue, tourné vers la droite."""
    s.shadow(x - h * .9, y - h * .1, h * 1.8, h * .2)
    dark = tuple(int(c * .75) for c in color)
    for leg, tone in ((-.42, dark), (.3, dark), (-.54, color), (.42, color)):
        s.line(tone, h * .12, (x + h * leg, y - h * .45), (x + h * leg, y - h * .02))
    s.rect(color, x - h * .62, y - h * .72, h * 1.2, h * .38, h * .18)
    if cat:
        s.line(color, h * .09, (x - h * .56, y - h * .6), (x - h * .8, y - h * .75), (x - h * .84, y - h * 1.05), (x - h * .72, y - h * 1.18))
    else:
        s.line(color, h * .1, (x - h * .56, y - h * .62), (x - h * .8, y - h * .95))
    s.oval(color, x + h * .42, y - h * 1.02, h * .46, h * .42)
    if cat:
        for ear in (.45, .68):
            s.poly(color, (x + h * ear, y - h * .92), (x + h * (ear + .03), y - h * 1.17), (x + h * (ear + .18), y - h * .96))
    else:
        s.rect(color, x + h * .7, y - h * .86, h * .32, h * .2, h * .08)
        s.oval((28, 26, 26), x + h * .96, y - h * .86, h * .08, h * .08)
        s.oval(dark, x + h * .44, y - h * 1.0, h * .16, h * .36)
    s.oval((30, 28, 26), x + h * .72, y - h * .86, h * .055, h * .07)


def package(s, x, y, h):
    s.shadow(x - h * .8, y - h * .12, h * 1.6, h * .24)
    s.rect((186, 140, 92), x - h * .7, y - h, h * 1.4, h)
    s.poly((206, 164, 116), (x - h * .7, y - h), (x - h * .5, y - h * 1.25), (x + h * .9, y - h * 1.25), (x + h * .7, y - h))
    s.poly((158, 116, 74), (x + h * .7, y - h), (x + h * .9, y - h * 1.25), (x + h * .9, y - h * .22), (x + h * .7, y))
    s.rect((226, 206, 166), x - h * .1, y - h, h * .2, h)


OBJECTS = {
    "person": person,
    "car": car,
    "cat": lambda s, x, y, h: animal(s, x, y, h, (206, 134, 72), True),
    "dog": lambda s, x, y, h: animal(s, x, y, h, (112, 82, 60), False),
    "package": package,
}


# Les lieux.

def entree():
    s = Scene((214, 206, 192), (188, 178, 162))
    for y in range(0, 470, 42):
        s.line((176, 166, 150), 2, (0, y), (W, y))
    s.poly((132, 134, 136), (0, 470), (W, 470), (W, H), (0, H))
    s.poly((162, 162, 160), (400, 470), (880, 470), (1080, H), (200, H))
    for i in range(1, 5):
        y = 470 + i * i * 14
        s.line((140, 140, 140), 3, (400 - (y - 470) * .8, y), (880 + (y - 470) * .8, y))
    s.rect((240, 238, 232), 520, 110, 240, 366)
    s.rect((46, 84, 82), 536, 126, 208, 350)
    for y in (150, 310):
        for x in (556, 650):
            s.rect((58, 100, 98), x, y, 74, 130, 4, (36, 68, 66), 3)
    s.oval((222, 190, 110), 716, 296, 16, 16)
    s.rect((120, 92, 66), 510, 476, 260, 22, 4)
    s.window(170, 170, 200, 190)
    s.window(910, 170, 200, 190)
    s.rect((60, 62, 66), 794, 150, 28, 52, 6)
    s.oval((255, 236, 178), 798, 160, 20, 30)
    for x in (440, 840):
        s.poly((164, 92, 62), (x - 34, 440), (x + 34, 440), (x + 24, 506), (x - 24, 506))
        s.oval((70, 118, 72), x - 52, 340, 104, 112)
        s.oval((94, 146, 90), x - 34, 346, 56, 56)
    return s


def allee():
    s = Scene((150, 186, 214), (218, 226, 226))
    s.poly((104, 146, 88), (0, 330), (W, 330), (W, H), (0, H))
    for x, size in ((90, 170), (250, 130), (1180, 180)):
        s.tree(x, 350, size)
    s.poly((226, 216, 198), (420, 130), (860, 130), (860, 380), (420, 380))
    s.poly((146, 78, 62), (380, 140), (640, 20), (900, 140))
    s.rect((206, 208, 210), 500, 210, 280, 170)
    for y in range(232, 380, 28):
        s.line((172, 176, 180), 3, (500, y), (780, y))
    s.poly((150, 150, 152), (480, 380), (800, 380), (1100, H), (120, H))
    s.line((128, 128, 130), 3, (640, 380), (616, H))
    for x in range(0, 470, 40):
        s.oval((66, 112, 64), x - 60 - x * .1, 400 + (470 - x) * .1, 84, 72)
    return s


def jardin():
    s = Scene((140, 182, 214), (222, 230, 226))
    for x in range(0, W, 44):
        s.rect((150, 114, 80), x, 210, 38, 150, 3)
    s.rect((128, 94, 64), 0, 240, W, 12)
    s.rect((128, 94, 64), 0, 320, W, 12)
    s.poly((102, 152, 82), (0, 350), (W, 350), (W, H), (0, H))
    for i, y in enumerate((372, 412, 472, 560)):
        s.poly((112, 164, 90), (0, y), (W, y), (W, y + 16 + i * 12), (0, y + 16 + i * 12))
    s.tree(230, 470, 260)
    s.tree(1090, 420, 190, (88, 122, 60))
    s.rect((172, 122, 80), 820, 250, 150, 130)
    s.poly((108, 60, 50), (800, 256), (895, 190), (990, 256))
    s.rect((112, 76, 50), 868, 290, 52, 90)
    rnd = random.Random(3)
    for _ in range(46):
        x, y = rnd.randint(480, 800), rnd.randint(356, 384)
        s.oval(rnd.choice([(232, 96, 92), (246, 204, 92), (240, 236, 240)]), x, y, 11, 11)
    return s


def terrasse():
    s = Scene((236, 190, 150), (250, 222, 184))
    s.poly((112, 128, 112), (0, 300), (220, 230), (460, 290), (760, 220), (1040, 286), (W, 240), (W, 380), (0, 380))
    s.rect((82, 118, 78), 0, 330, W, 60)
    s.poly((168, 126, 90), (0, 380), (W, 380), (W, H), (0, H))
    for i in range(-10, 28):
        s.line((142, 102, 70), 3, (640 + (i * 74 - 640) * .62, 380), (i * 74 * 1.5 - 320, H))
    s.poly((226, 222, 212), (760, 100), (1160, 100), (1210, 150), (710, 150))
    s.rect((120, 90, 64), 952, 100, 16, 400)
    s.shadow(760, 520, 420, 70)
    s.rect((90, 66, 48), 800, 450, 16, 110)
    s.rect((90, 66, 48), 1100, 450, 16, 110)
    s.oval((126, 90, 62), 770, 420, 380, 66)
    for x in (710, 1150):
        s.rect((66, 72, 80), x, 380, 60, 110, 10)
        s.rect((54, 60, 68), x - 4, 478, 68, 18, 6)
        s.line((54, 60, 68), 7, (x + 4, 490), (x, 580))
        s.line((54, 60, 68), 7, (x + 56, 490), (x + 60, 580))
    s.oval((244, 244, 240), 930, 414, 48, 26)
    return s


def garage():
    s = Scene((92, 96, 102), (122, 126, 130))
    s.poly((86, 88, 92), (0, 500), (W, 500), (W, H), (0, H))
    s.poly((98, 100, 104), (240, 500), (1040, 500), (W, H), (0, H))
    for x in (90, 1000):
        for y in (150, 250, 350):
            s.rect((150, 116, 78), x, y, 200, 12)
            for i, c in enumerate(((176, 72, 58), (64, 108, 138), (206, 172, 84), (104, 128, 98))):
                s.rect(c, x + 10 + i * 47, y - 44 + i % 2 * 12, 38, 44 - i % 2 * 12, 4)
    s.rect((156, 160, 164), 380, 120, 520, 370)
    for y in range(160, 490, 46):
        s.line((130, 134, 138), 4, (380, y), (900, y))
    s.rect((250, 246, 224), 500, 40, 280, 16, 8)
    return s


def portail():
    s = Scene((26, 34, 54), (56, 66, 88))
    s.oval((232, 230, 214), 1050, 60, 58, 58)
    s.poly((42, 48, 56), (0, 430), (W, 430), (W, H), (0, H))
    s.poly((74, 78, 86), (440, 430), (840, 430), (1120, H), (160, H))
    for x in (0, 860):
        s.rect((92, 90, 94), x, 270, 420, 180)
        s.rect((112, 110, 112), x, 258, 420, 16)
    for x in (400, 836):
        s.rect((122, 118, 116), x, 210, 48, 250)
        s.oval((255, 226, 150), x + 8, 170, 32, 36)
    for x in range(456, 836, 24):
        s.line((30, 34, 40), 6, (x, 262), (x, 446))
    s.line((30, 34, 40), 9, (448, 284), (836, 284))
    s.line((30, 34, 40), 9, (448, 430), (836, 430))
    s.tree(170, 270, 170, (30, 50, 46))
    s.tree(1190, 270, 150, (30, 50, 46))
    return s


def rue():
    s = Scene((156, 190, 214), (224, 228, 226))
    x = 0
    for w, h, c in ((230, 250, (206, 170, 134)), (190, 300, (178, 112, 92)), (260, 230, (214, 202, 178)),
                    (200, 310, (148, 160, 170)), (230, 260, (196, 142, 108)), (200, 290, (218, 206, 188))):
        s.rect(c, x, 400 - h, w, h)
        s.rect(tuple(int(v * .7) for v in c), x, 392 - h, w, 14)
        for wy in range(400 - h + 40, 330, 84):
            for wx in range(int(x + 24), int(x + w - 50), 68):
                s.window(wx, wy, 36, 48, (112, 140, 156))
        x += w
    s.rect((176, 174, 170), 0, 400, W, 50)
    s.rect((82, 86, 92), 0, 450, W, 270)
    s.rect((206, 204, 198), 0, 446, W, 8)
    for x in range(20, W, 170):
        s.poly((230, 230, 224), (x, 560), (x + 90, 560), (x + 84, 572), (x - 6, 572))
    s.line((60, 64, 68), 9, (1080, 446), (1080, 130), (1010, 118))
    s.rect((250, 240, 200), 976, 112, 46, 14, 6)
    return s


def salon():
    s = Scene((222, 212, 196), (204, 192, 174))
    s.poly((170, 128, 92), (0, 480), (W, 480), (W, H), (0, H))
    for y in (520, 580, 660):
        s.line((148, 108, 76), 3, (0, y), (W, y))
    s.window(130, 100, 290, 240, (164, 200, 218))
    s.rect((108, 136, 128), 90, 80, 46, 330)
    s.rect((108, 136, 128), 414, 80, 46, 330)
    s.oval((196, 176, 150), 330, 590, 660, 110)
    s.rect((86, 106, 126), 560, 330, 440, 130, 24)
    s.rect((100, 122, 144), 540, 420, 480, 100, 20)
    s.rect((86, 106, 126), 520, 390, 54, 140, 18)
    s.rect((86, 106, 126), 986, 390, 54, 140, 18)
    s.rect((224, 160, 82), 620, 370, 74, 66, 12)
    s.rect((60, 54, 50), 640, 130, 250, 140)
    s.poly((132, 164, 150), (648, 262), (740, 176), (800, 226), (836, 196), (882, 262))
    s.line((70, 66, 62), 7, (1130, 250), (1130, 520))
    s.poly((250, 226, 170), (1090, 170), (1170, 170), (1200, 254), (1060, 254))
    return s


def atelier():
    s = Scene((178, 150, 118), (154, 126, 96))
    for x in range(0, W, 92):
        s.line((134, 108, 82), 3, (x, 0), (x, 490))
    s.rect((118, 112, 106), 0, 490, W, 230)
    s.rect((92, 74, 56), 300, 90, 460, 210, 6)
    for i, x in enumerate(range(340, 740, 64)):
        s.rect((178, 74, 58) if i % 2 else (222, 176, 78), x - 7, 116, 14, 62, 5)
        s.rect((176, 182, 188), x - (4 if i % 2 else 16), 176, 8 if i % 2 else 32, 70 if i % 2 else 26, 3)
    s.window(890, 110, 240, 170)
    s.rect((116, 82, 52), 250, 400, 580, 28)
    s.rect((96, 66, 42), 280, 428, 30, 170)
    s.rect((96, 66, 42), 770, 428, 30, 170)
    s.rect((70, 84, 98), 600, 350, 120, 50, 6)
    s.oval((190, 194, 198), 392, 340, 60, 60)
    s.rect((60, 64, 70), 408, 374, 30, 28)
    return s


# Chaque lieu, avec ce que sa caméra a vu : le milieu, le bas et la hauteur de l'objet.
PLACES = {
    "entree": (entree, {"person": (640, 640, 330), "package": (690, 540, 62)}),
    "allee": (allee, {"car": (620, 640, 170), "person": (760, 600, 230)}),
    "jardin": (jardin, {"cat": (640, 560, 92), "dog": (600, 600, 130), "person": (680, 580, 240)}),
    "terrasse": (terrasse, {"cat": (420, 600, 100), "person": (440, 640, 300)}),
    "garage": (garage, {"car": (640, 640, 200), "person": (560, 640, 310)}),
    "portail": (portail, {"person": (640, 600, 260), "car": (640, 640, 160)}),
    "rue": (rue, {"car": (520, 610, 140), "person": (330, 450, 150)}),
    "salon": (salon, {"dog": (460, 640, 130), "person": (330, 650, 340)}),
    "atelier": (atelier, {"person": (560, 650, 340), "cat": (930, 640, 90)}),
}


def main():
    folder = Path(sys.argv[1])
    folder.mkdir(parents=True, exist_ok=True)
    for name, (place, seen) in PLACES.items():
        place().finish().save(folder / f"{name}.jpg", quality=88)
        for label, where in seen.items():
            scene = place()
            OBJECTS[label](scene, *where)
            scene.finish().save(folder / f"{name}-{label}.jpg", quality=88)


if __name__ == "__main__":
    main()
