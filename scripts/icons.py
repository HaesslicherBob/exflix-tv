#!/usr/bin/env python3
"""Wandelt die Symbole der Weboberfläche (web/icons.js) in Android-Vektorgrafiken um."""
import re
import sys
from pathlib import Path

source, target = Path(sys.argv[1]), Path(__file__).parent.parent / "app/src/main/res/drawable"
TEN = ["M9 10.4l1.500-1.100v6", "M14.200 9.300a1.600 1.600 0 0 1 1.600 1.600v2.800a1.600 1.600 0 0 1 -3.200 0v-2.800a1.600 1.600 0 0 1 1.600 -1.600z"]


def attrs(tag):
    return {k: v for k, v in re.findall(r'([\w-]+)="([^"]*)"', tag)}


def data(name, a):
    f = lambda k, d=0.0: float(a.get(k, d))
    if name == "path":
        return a["d"]
    if name == "circle":
        x, y, r = f("cx"), f("cy"), f("r")
        return f"M{x - r} {y}a{r} {r} 0 1 0 {2 * r} 0a{r} {r} 0 1 0 {-2 * r} 0z"
    x, y, w, h, r = f("x"), f("y"), f("width"), f("height"), f("rx")
    c = lambda dx, dy: f"a{r} {r} 0 0 1 {dx} {dy}"
    return (f"M{x + r} {y}h{w - 2 * r}{c(r, r)}v{h - 2 * r}{c(-r, r)}h{-(w - 2 * r)}{c(-r, -r)}v{-(h - 2 * r)}{c(r, -r)}z")


def path(d, fill=False, stroke=True, color="#FFFFFFFF", width=2):
    out = f'    <path android:pathData="{d}"'
    out += f' android:fillColor="{color}"' if fill else ""
    out += (f' android:strokeColor="{color}" android:strokeWidth="{width}" android:strokeLineCap="round"'
            ' android:strokeLineJoin="round"') if stroke else ""
    return out + " />"


for key, svg in re.findall(r"^  (\w+): '(.*)',$", source.read_text(), re.M):
    parts = []
    for name, rest in re.findall(r"<(path|circle|rect|text)([^>]*)>", svg):
        a = attrs(rest)
        if name == "text":
            parts += [path(d, width=1.2) for d in TEN]
        else:
            # Ausschnitt im gefüllten Häkchen: dunkel, wird beim Einfärben nicht unterschieden -> siehe Icon() in Ui.kt
            parts.append(path(data(name, a), "fill" in a, a.get("stroke") != "none",
                              "#00000000" if a.get("class") == "cut" else "#FFFFFFFF"))
    if key == "checkFull":  # Häkchen als echte Aussparung, damit Einfärben funktioniert
        ring = data("circle", {"cx": "12", "cy": "12", "r": "10"})
        parts = [f'    <path android:fillType="evenOdd" android:fillColor="#FFFFFFFF" android:pathData="{ring}'
                 'M10.800 17.100L6.600 12.900L8.200 11.300L10.800 13.900L16.200 8.500L17.800 10.100z" />']
    file = "ic_" + re.sub(r"([A-Z])", lambda m: "_" + m.group(1).lower(), key) + ".xml"
    (target / file).write_text('<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp"'
                               ' android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">\n'
                               + "\n".join(parts) + "\n</vector>\n")
