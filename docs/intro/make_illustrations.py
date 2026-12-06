#!/usr/bin/env python3
"""Draws Hisab's "how it works" illustrations once and writes them two ways:
SVG files for the README and website (docs/intro/*.svg), and Compose ImageVectors for the
app's intro screen (composeApp/.../ui/Illustrations.kt). Run from the repo root after editing.

Shapes only, no text: captions live in the app and README, so they can be translated."""
import os

W, H = 320, 240

BG = "#E3F6EC"      # soft mint card
INK = "#0F2F24"     # deep green
MINT = "#89F8C7"
PRIMARY = "#006C4C"
SCREEN = "#FFFFFF"
BAR = "#CFE0D6"
AMBER = "#F2B84B"
CORAL = "#E07A5F"
BLUE = "#6C9BD2"
OWES = "#C9423A"


def rrect(x, y, w, h, r):
    r = min(r, w / 2, h / 2)
    return (f"M{x + r:g},{y:g}H{x + w - r:g}A{r:g},{r:g} 0 0 1 {x + w:g},{y + r:g}V{y + h - r:g}"
            f"A{r:g},{r:g} 0 0 1 {x + w - r:g},{y + h:g}H{x + r:g}A{r:g},{r:g} 0 0 1 {x:g},{y + h - r:g}"
            f"V{y + r:g}A{r:g},{r:g} 0 0 1 {x + r:g},{y:g}Z")


def circle(cx, cy, r):
    return f"M{cx - r:g},{cy:g}A{r:g},{r:g} 0 1 0 {cx + r:g},{cy:g}A{r:g},{r:g} 0 1 0 {cx - r:g},{cy:g}Z"


class Pic:
    def __init__(self, name):
        self.name = name
        self.parts = []  # (d, fill, stroke, width)
        self.fill(rrect(0, 0, W, H, 28), BG)

    def fill(self, d, color):
        self.parts.append((d, color, None, 0))

    def stroke(self, d, color, width):
        self.parts.append((d, None, color, width))

    def dots(self, pts, color, r=2.6):
        for (x, y) in pts:
            self.fill(circle(x, y, r), color)

    def phone(self, x, y, w=96, h=168, rows=(BAR, BAR, BAR), highlight=None):
        """A phone with expense rows; rows[i] is the avatar colour, highlight marks a new row."""
        self.fill(rrect(x, y, w, h, 16), INK)
        self.fill(rrect(x + 6, y + 14, w - 12, h - 22, 10), SCREEN)
        self.fill(rrect(x + w / 2 - 12, y + 5, 24, 4, 2), "#2C5A47")
        # a little coin header
        self.fill(circle(x + 18, y + 28, 6), MINT)
        self.fill(rrect(x + 28, y + 25, w - 46, 6, 3), BAR)
        ry = y + 44
        for i, avatar in enumerate(rows):
            if highlight == i:
                self.fill(rrect(x + 10, ry - 4, w - 20, 26, 7), MINT)
            amount = 16 if w >= 90 else 12
            text = w - 32 - amount - 20
            self.fill(circle(x + 21, ry + 9, 6.5), avatar)
            self.fill(rrect(x + 32, ry + 3, text, 5, 2.5), INK if highlight == i else "#9DB5A9")
            self.fill(rrect(x + 32, ry + 11, text * 0.6, 4, 2), "#B9CCC2")
            self.fill(rrect(x + w - 14 - amount, ry + 5, amount, 6, 3), INK if highlight == i else "#9DB5A9")
            ry += 30

    def person(self, cx, cy, color, scale=1.0):
        s = scale
        self.fill(circle(cx, cy - 14 * s, 11 * s), color)
        self.fill(f"M{cx - 20 * s:g},{cy + 22 * s:g}C{cx - 20 * s:g},{cy + 2 * s:g} {cx + 20 * s:g},{cy + 2 * s:g} "
                  f"{cx + 20 * s:g},{cy + 22 * s:g}Z", color)

    def coin(self, cx, cy, r):
        """The Hisab mark: a mint coin cut by an equals sign, on a dark rounded tile."""
        s = r / 31 * 100 / 2  # half the tile size, matching docs/mark.svg proportions
        u = 2 * s / 100
        x0, y0 = cx - s, cy - s
        self.fill(rrect(x0, y0, 2 * s, 2 * s, 23 * u), INK)
        self.fill(circle(cx, cy, r), MINT)
        self.fill(rrect(x0 + 12 * u, y0 + 40.5 * u, 76 * u, 6.5 * u, 0), INK)
        self.fill(rrect(x0 + 12 * u, y0 + 53 * u, 76 * u, 6.5 * u, 0), INK)

    def svg(self):
        out = [f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}" width="{W}" height="{H}">']
        for d, f, s, w in self.parts:
            if f:
                out.append(f'<path d="{d}" fill="{f}"/>')
            else:
                out.append(f'<path d="{d}" fill="none" stroke="{s}" stroke-width="{w:g}" stroke-linecap="round" stroke-linejoin="round"/>')
        out.append("</svg>")
        return "\n".join(out) + "\n"


pics = []

# 1. One account book for the group: a phone with expenses, the coin, people around it.
p = Pic("book")
p.fill(circle(160, 120, 92), "#CDEEDD")
p.phone(112, 36, rows=(AMBER, CORAL, BLUE))
p.coin(236, 70, 15)
p.person(60, 150, CORAL, 0.9)
p.person(262, 168, BLUE, 0.8)
p.person(70, 72, AMBER, 0.7)
pics.append(p)

# 2. Phones update each other nearby: two phones, Wi-Fi and Bluetooth waves, a new row arriving.
p = Pic("nearby")
p.phone(28, 40, rows=(AMBER, CORAL, BLUE), highlight=0)
p.phone(196, 40, rows=(AMBER, CORAL, BLUE), highlight=0)
for i, r in enumerate((14, 26, 38)):
    p.stroke(f"M{160 - r * 0.8:g},{112 - r * 0.45:g}A{r:g},{r:g} 0 0 1 {160 + r * 0.8:g},{112 - r * 0.45:g}", PRIMARY, 5)
p.fill(circle(160, 116, 5), PRIMARY)
p.dots([(140 + 10 * i, 150) for i in range(5)], PRIMARY)
p.stroke("M186,144L194,150L186,156", PRIMARY, 4)
pics.append(p)

# 3. Changes pass along: A → B → C, each phone getting the same new row.
p = Pic("relay")
for i, (x, color) in enumerate(((22, AMBER), (122, CORAL), (222, BLUE))):
    p.phone(x, 22, w=78, h=136, rows=(color, BAR, BAR), highlight=0)
    p.person(x + 38, 196, color, 0.85)
for x in (102, 202):
    p.dots([(x + 2, 90), (x + 9, 90), (x + 16, 90)], PRIMARY, 2.2)
    p.stroke(f"M{x + 14:g},{84:g}L{x + 20:g},{90:g}L{x + 14:g},{96:g}", PRIMARY, 3)
pics.append(p)

# 4. Settle up: one payment from one person to another, done.
p = Pic("settle")
p.fill(circle(160, 124, 88), "#CDEEDD")
p.person(78, 136, CORAL, 1.5)
p.person(242, 136, BLUE, 1.5)
p.stroke("M108,96C136,52 184,52 212,96", PRIMARY, 6)
p.stroke("M200,92L212,98L214,84", PRIMARY, 6)
p.coin(160, 60, 13)
p.fill(circle(160, 186, 20), PRIMARY)
p.stroke("M150,186L157,193L171,179", "#FFFFFF", 5)
pics.append(p)

root = os.path.dirname(os.path.abspath(__file__))
for p in pics:
    with open(os.path.join(root, f"{p.name}.svg"), "w") as f:
        f.write(p.svg())

kt = os.path.join(root, "..", "..", "composeApp", "src", "commonMain", "kotlin", "com", "yogeshpaliyal", "hisab", "ui", "Illustrations.kt")
lines = [
    "// Generated by docs/intro/make_illustrations.py: edit that and run it, not this file.",
    "package com.yogeshpaliyal.hisab.ui",
    "",
    "import androidx.compose.ui.graphics.Color",
    "import androidx.compose.ui.graphics.SolidColor",
    "import androidx.compose.ui.graphics.StrokeCap",
    "import androidx.compose.ui.graphics.StrokeJoin",
    "import androidx.compose.ui.graphics.vector.ImageVector",
    "import androidx.compose.ui.graphics.vector.addPathNodes",
    "import androidx.compose.ui.unit.dp",
    "",
    "private class Part(val d: String, val fill: Long?, val stroke: Long?, val width: Float)",
    "",
    "private fun picture(parts: List<Part>): ImageVector =",
    f"    ImageVector.Builder(defaultWidth = {W}.dp, defaultHeight = {H}.dp, viewportWidth = {W}f, viewportHeight = {H}f).apply {{",
    "        parts.forEach { p ->",
    "            addPath(",
    "                pathData = addPathNodes(p.d),",
    "                fill = p.fill?.let { SolidColor(Color(it)) },",
    "                stroke = p.stroke?.let { SolidColor(Color(it)) },",
    "                strokeLineWidth = p.width,",
    "                strokeLineCap = StrokeCap.Round,",
    "                strokeLineJoin = StrokeJoin.Round,",
    "            )",
    "        }",
    "    }.build()",
    "",
    "/** The intro and README illustrations, in order. */",
    "object Illustrations {",
]


def hexl(c):
    return f"0xFF{c[1:].upper()}" if c else "null"


for p in pics:
    prop = p.name[0].upper() + p.name[1:]
    lines.append(f"    val {prop}: ImageVector by lazy {{")
    lines.append("        picture(")
    lines.append("            listOf(")
    for d, f, s, w in p.parts:
        lines.append(f'                Part("{d}", {hexl(f)}, {hexl(s)}, {w:g}f),')
    lines.append("            ),")
    lines.append("        )")
    lines.append("    }")
lines.append("}")
with open(kt, "w") as f:
    f.write("\n".join(lines) + "\n")
print("wrote", [p.name for p in pics])
