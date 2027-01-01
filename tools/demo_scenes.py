#!/usr/bin/env python3
"""Prépare les caméras fictives des captures du README, à partir de photos libres (voir docs/captures/CREDITS.md).

    pip install numpy opencv-python-headless
    python3 demo_scenes.py DOSSIER

Télécharge les photos d'Open Images, puis écrit `camera.jpg` pour chaque caméra et `camera-objet.jpg` avec chaque
objet détecté. Aucune personne n'est ajoutée à un lieu : la seule visible, de dos, était sur la photo.
"""
import sys
import urllib.request
from pathlib import Path

import cv2
import numpy as np

W, H = 1280, 720
PHOTOS = "https://open-images-dataset.s3.amazonaws.com/{}/{}.jpg"


def photo(name, part):
    request = urllib.request.urlopen(PHOTOS.format(part, name), timeout=30)
    return cv2.imdecode(np.frombuffer(request.read(), np.uint8), cv2.IMREAD_COLOR)


def frame(image, top):
    """Recadre en 16:9 à la largeur de la photo ; [top] vaut 0 pour garder le haut et 1 pour garder le bas."""
    h, w = image.shape[:2]
    high, wide = min(h, w * 9 // 16), min(w, h * 16 // 9)
    y, x = int((h - high) * top), (w - wide) // 2
    return cv2.resize(image[y:y + high, x:x + wide], (W, H), interpolation=cv2.INTER_CUBIC)


def hide(image, *boxes):
    """Rend illisibles les plaques et les panneaux."""
    for x, y, w, h in boxes:
        area = image[y:y + h, x:x + w]
        image[y:y + h, x:x + w] = cv2.GaussianBlur(cv2.resize(cv2.resize(area, (4, 2), interpolation=cv2.INTER_AREA), (w, h)), (0, 0), 4)
    return image


def erase(image, x, y, w, h):
    """Efface un numéro de maison en prolongeant le mur."""
    mask = np.zeros(image.shape[:2], np.uint8)
    mask[y:y + h, x:x + w] = 255
    return cv2.inpaint(image, mask, 5, cv2.INPAINT_TELEA)


def cut(image, box):
    """Détoure l'objet contenu dans la boîte, donnée en proportions de la photo."""
    h, w = image.shape[:2]
    x0, y0, x1, y1 = (int(v * s) for v, s in zip(box, (w, h, w, h)))
    mask = np.zeros((h, w), np.uint8)
    cv2.grabCut(image, mask, (x0, y0, x1 - x0, y1 - y0), np.zeros((1, 65)), np.zeros((1, 65)), 8, cv2.GC_INIT_WITH_RECT)
    alpha = ((mask == cv2.GC_FGD) | (mask == cv2.GC_PR_FGD)).astype(np.uint8)
    # Seulement le plus gros morceau, sans les brins d'herbe isolés.
    alpha = cv2.morphologyEx(alpha, cv2.MORPH_OPEN, np.ones((3, 3), np.uint8))
    _, labels, stats, _ = cv2.connectedComponentsWithStats(alpha)
    alpha = (labels == 1 + stats[1:, cv2.CC_STAT_AREA].argmax()).astype(np.float32)
    y, x = np.where(alpha > 0)
    crop = slice(y.min(), y.max() + 1), slice(x.min(), x.max() + 1)
    return image[crop], alpha[crop]


def put(scene, thing, x, y, height, light=1.0, flip=False):
    """Pose un objet détouré : [x] est son milieu et [y] le sol, avec une ombre."""
    image, alpha = thing
    size = (max(1, round(image.shape[1] * height / image.shape[0])), height)
    image = cv2.resize(image, size, interpolation=cv2.INTER_AREA).astype(np.float32) * light
    alpha = cv2.GaussianBlur(cv2.resize(alpha, size, interpolation=cv2.INTER_AREA), (0, 0), .8)[..., None]
    if flip:
        image, alpha = image[:, ::-1], alpha[:, ::-1]
    result = scene.astype(np.float32)
    shade = np.zeros((H, W), np.float32)
    cv2.ellipse(shade, (x, y - height // 30), (size[0] // 2, height // 9), 0, 0, 360, .5, -1)
    result *= 1 - cv2.GaussianBlur(shade, (0, 0), height / 18)[..., None]
    left, top = x - size[0] // 2, y - height
    spot = result[top:top + height, left:left + size[0]]
    spot[:] = spot * (1 - alpha) + image * alpha
    return result.clip(0, 255).astype(np.uint8)


def finish(image, night=False, seed=0):
    """L'image d'une caméra de surveillance : grand angle, couleurs ternes, contours durcis, grain et compression."""
    x, y = np.meshgrid(np.arange(W, dtype=np.float32), np.arange(H, dtype=np.float32))
    u, v = (x - W / 2) / (W / 2), (y - H / 2) / (W / 2)
    r2 = u * u + v * v
    zoom = (1 + .16 * r2) / (1 + .16 * (1 + (H / W) ** 2))
    image = cv2.remap(image, u * zoom * W / 2 + W / 2, v * zoom * W / 2 + H / 2, cv2.INTER_CUBIC).astype(np.float32)
    gray = image @ np.array([.114, .587, .299], np.float32)
    image = gray[..., None] + (image - gray[..., None]) * (0 if night else .78)
    if night:
        # Éclairage infrarouge : clair au centre, noir autour.
        image = 255 * (image / 255) ** .8 * np.clip(1.25 - .75 * r2, .25, 1.2)[..., None]
    image = 12 + image * .93 * np.clip(1.04 - .16 * r2, 0, 1)[..., None]
    image += 1.1 * (image - cv2.GaussianBlur(image, (0, 0), 1.6))
    noise = np.random.default_rng(seed).normal(0, 7 if night else 3.5, (H // 2, W // 2)).astype(np.float32)
    image += cv2.resize(noise, (W, H))[..., None]
    _, small = cv2.imencode(".jpg", image.clip(0, 255).astype(np.uint8), [cv2.IMWRITE_JPEG_QUALITY, 55])
    return cv2.imdecode(small, cv2.IMREAD_COLOR)


def scenes():
    """Chaque caméra : son image, puis celles de ce qu'elle a vu."""
    dog = cut(photo("fa16e014aad0eef5", "test"), (.47, .14, .76, .61))
    white_dog = cut(photo("749c18d934cb7358", "test"), (.38, .13, .63, .74))
    cat = cut(photo("d428059f03412517", "test"), (.33, .40, .88, .87))
    walking_cat = cut(photo("0b21383186fb9f81", "test"), (.34, .29, .83, .88))
    parcel = cut(photo("fef817805b4d939b", "validation"), (.13, .03, .89, .98))

    door = erase(frame(photo("56cf28a24726bdc0", "validation"), 1), 412, 106, 80, 60)
    yield "entree", door, {"person": door}
    drive = hide(frame(photo("11f399f4aa46b261", "validation"), 1), (118, 438, 68, 40), (612, 306, 30, 38), (46, 214, 152, 42))
    yield "allee", drive, {"car": drive}
    lawn = frame(photo("861435f3689d783c", "validation"), 1)
    yield "jardin", lawn, {"cat": put(lawn, cat, 590, 318, 58, .95), "dog": put(lawn, dog, 470, 560, 170, .85)}
    patio = frame(photo("4407ec44f2327ca7", "test"), 1)
    yield "terrasse", patio, {"cat": put(patio, walking_cat, 870, 690, 120, .9)}
    garage = hide(frame(photo("844adfe06e003c09", "validation"), 1), (738, 406, 76, 48))
    yield "garage", garage, {"car": garage}
    gate = frame(photo("3cc54c27ab7e8e77", "test"), 0)
    yield "portail", gate, {"package": put(gate, parcel, 420, 655, 90, .8)}
    street = hide(frame(photo("7e707e89289aaac6", "test"), .4), (216, 442, 52, 38), (546, 380, 40, 28), (112, 402, 60, 54))
    yield "rue", street, {"car": street}
    room = frame(photo("ee248bd9c09cba0c", "validation"), 1)
    yield "salon", room, {"dog": put(room, white_dog, 700, 620, 190, .75)}
    yield "atelier", frame(photo("aacb8a19c8b517be", "test"), .6), {}


def main():
    folder = Path(sys.argv[1])
    folder.mkdir(parents=True, exist_ok=True)
    for seed, (name, empty, seen) in enumerate(scenes()):
        for label, image in {None: empty, **seen}.items():
            path = folder / (f"{name}-{label}.jpg" if label else f"{name}.jpg")
            cv2.imwrite(str(path), finish(image, name == "garage", seed), [cv2.IMWRITE_JPEG_QUALITY, 90])


if __name__ == "__main__":
    main()
