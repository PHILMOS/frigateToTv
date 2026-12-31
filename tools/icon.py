#!/usr/bin/env python3
"""Dessine l'icône et la bannière de l'application (une seule source pour Android et le README).

    pip install fonttools
    python3 tools/icon.py chemin/vers/Inter-SemiBold.otf dossier-des-svg

Écrit les dessins Android dans app/src/main/res et les mêmes images en SVG dans le dossier donné.
"""
import sys
from pathlib import Path

from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont

RES = Path(__file__).resolve().parent.parent / "app/src/main/res"
DARK, LIGHT, AMBER = "#0E1316", "#F1F5F6", "#FFC247"


def rect(x, y, w, h, tl=0, tr=0, br=0, bl=0):
    return (f"M{x + tl:g},{y:g}h{w - tl - tr:g}a{tr},{tr} 0 0 1 {tr},{tr}v{h - tr - br:g}"
            f"a{br},{br} 0 0 1 {-br},{br}h{-(w - br - bl):g}a{bl},{bl} 0 0 1 {-bl},{-bl}"
            f"v{-(h - bl - tl):g}a{tl},{tl} 0 0 1 {tl},{-tl}z")


def rounded(x, y, w, h, r):
    return rect(x, y, w, h, r, r, r, r)


def circle(x, y, r):
    return f"M{x - r:g},{y:g}a{r},{r} 0 1 0 {2 * r:g},0a{r},{r} 0 1 0 {-2 * r:g},0z"


# Une télévision, quatre caméras à l'écran (jour, soir, rue, nuit), un objectif au centre.
# Dessin sur 108 x 108 ; launcher_foreground le réduit pour tenir dans le cercle que les lanceurs ne rognent pas.
ART = [
    (LIGHT, rounded(23, 29, 62, 42, 5)),
    (LIGHT, rounded(42, 74, 24, 4, 2)),
    (DARK, rounded(26, 32, 56, 36, 2.5)),
    ("#8CC4EA", rect(26, 32, 27, 17, tl=2.5)),
    ("#5FA052", "M26,43q8,-5 16,-1.5t11,0.5v7h-27z"),
    ("#F6A66B", rect(55, 32, 27, 17, tr=2.5)),
    ("#9A5A55", "M55,49v-6l9,-3 7,3 6,-5 5,4v7z"),
    ("#7D939D", rect(26, 51, 27, 17, bl=2.5)),
    ("#4A5A62", "M26,61h27v7h-24.5a2.5,2.5 0 0 1 -2.5,-2.5z"),
    ("#2F4C7A", rect(55, 51, 27, 17, br=2.5)),
    ("#1C2F50", "M55,63q9,-4 15,-1.5t12,-1v5a2.5,2.5 0 0 1 -2.5,2.5h-24.5z"),
    (LIGHT, circle(76, 56, 2)),
    (DARK, circle(54, 50, 14)),
    (AMBER, circle(54, 50, 12)),
    (DARK, circle(54, 50, 8.5)),
    ("#2E7FA8", circle(54, 50, 5.5)),
    (LIGHT, circle(52, 48, 1.8)),
]


def text(font_path, words, x, baseline, size):
    font = TTFont(font_path)
    glyphs, cmap, scale = font.getGlyphSet(), font.getBestCmap(), size / font["head"].unitsPerEm
    pen = SVGPathPen(glyphs, ntos=lambda v: f"{v:.2f}".rstrip("0").rstrip("."))
    for char in words:
        glyph = glyphs[cmap[ord(char)]]
        glyph.draw(TransformPen(pen, (scale, 0, 0, -scale, x, baseline)))
        x += glyph.width * scale
    return pen.getCommands()


def paths(shapes, indent="    "):
    return "".join(f'{indent}<path android:fillColor="{c}" android:pathData="{d}" />\n' for c, d in shapes)


def group(scale, x, y):
    return (f'    <group android:scaleX="{scale}" android:scaleY="{scale}" '
            f'android:translateX="{x}" android:translateY="{y}">\n{paths(ART, " " * 8)}    </group>\n')


def vector(name, w, h, vw, vh, body):
    (RES / f"drawable/{name}.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n<!-- Produit par tools/icon.py -->\n'
        '<vector xmlns:android="http://schemas.android.com/apk/res/android" '
        f'android:width="{w}dp" android:height="{h}dp" android:viewportWidth="{vw}" android:viewportHeight="{vh}">\n'
        f"{body}</vector>\n")


def svg(path, w, h, body):
    path.write_text(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}">{body}</svg>\n')


def svg_paths(shapes):
    return "".join(f'<path fill="{c}" d="{d}"/>' for c, d in shapes)


font, out = sys.argv[1], Path(sys.argv[2])
out.mkdir(parents=True, exist_ok=True)

square, zoom, shift = [(DARK, "M0,0h96v96h-96z")], 1.24, -18.96
vector("icon", 96, 96, 96, 96, paths(square) + group(zoom, shift, shift + 1))
vector("launcher_foreground", 108, 108, 108, 108, group(0.9, 5.4, 5.9))
svg(out / "icon.svg", 96, 96, f'<path fill="{DARK}" d="{rounded(0, 0, 96, 96, 20)}"/>'
    f'<g transform="translate({shift} {shift + 1}) scale({zoom})">{svg_paths(ART)}</g>')

name = [(DARK, "M0,0h320v180h-320z"), (LIGHT, text(font, "Frigate", 160, 88, 38)), (AMBER, text(font, "TV", 160, 126, 38))]
vector("banner", 320, 180, 320, 180, paths(name) + group(1.9, -20, -11.5))
svg(out / "banner.svg", 320, 180, svg_paths(name) + f'<g transform="translate(-20 -11.5) scale(1.9)">{svg_paths(ART)}</g>')
