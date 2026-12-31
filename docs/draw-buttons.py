#!/usr/bin/env python3
"""Draws the README's buttons into docs/images, in the app's colours and font.

The words become shapes, because GitHub shows images without web fonts. Needs: pip install fonttools uharfbuzz
"""
import io, pathlib
import uharfbuzz as hb
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont

ROOT = pathlib.Path(__file__).resolve().parent.parent
INK, MARIGOLD, CREAM = "#14171C", "#FFB020", "#FFE6B3"
ICONS = {  # 24 x 24, drawn with lines
    "download": '<path d="M12 4v11M7 10.500l5 5 5-5M5 20h14"/>',
    "star": '<path d="M12 3.500l2.600 5.400 5.900.8-4.300 4.100 1 5.900-5.200-2.800-5.200 2.800 1-5.900L3.500 9.700l5.900-.8z"/>',
    "instagram": '<rect x="4" y="4" width="16" height="16" rx="5"/><circle cx="12" cy="12" r="3.600"/><path d="M16.400 7.600v.01"/>',
    "globe": '<circle cx="12" cy="12" r="8.500"/><path d="M3.500 12h17M12 3.500c5 5 5 12 0 17M12 3.500c-5 5-5 12 0 17"/>',
    "heart": '<path d="M12 20C5 15.500 3.500 12 3.500 9.200A4.400 4.400 0 0 1 12 7.600a4.400 4.400 0 0 1 8.500 1.600C20.500 12 19 15.500 12 20z"/>',
}


def face(weight):
    font = instantiateVariableFont(TTFont(ROOT / "app/src/main/res/font/google_sans.ttf"), {"wght": weight})
    data = io.BytesIO()
    font.save(data)
    return font, hb.Font(hb.Face(data.getvalue()))


FACES = {w: face(w) for w in (400, 600)}


def words(text, size, weight, x, y, colour):
    """The text as a shape, and its width."""
    font, shaper = FACES[weight]
    glyphs, order, scale = font.getGlyphSet(), font.getGlyphOrder(), size / font["head"].unitsPerEm
    buffer = hb.Buffer()
    buffer.add_str(text)
    buffer.guess_segment_properties()
    hb.shape(shaper, buffer)
    pen, at = SVGPathPen(glyphs, lambda v: f"{v:.2f}".rstrip("0").rstrip(".")), x
    for info, pos in zip(buffer.glyph_infos, buffer.glyph_positions):
        glyphs[order[info.codepoint]].draw(TransformPen(pen, (scale, 0, 0, -scale, at + pos.x_offset * scale, y)))
        at += pos.x_advance * scale
    return f'<path fill="{colour}" d="{pen.getCommands()}"/>', at - x


def button(name, icon, title, detail=None, main=False):
    height, pad, gap, side = (68, 26, 16, 30) if main else (48, 18, 10, 22)
    fill, line, text, soft = (MARIGOLD, MARIGOLD, INK, "#4A3508") if main else (INK, MARIGOLD, MARIGOLD, CREAM)
    x = pad + side + gap
    if detail:
        a, wa = words(title, 22, 600, x, 31, text)
        b, wb = words(detail, 14, 400, x, 51, soft)
    else:
        (a, wa), (b, wb) = words(title, 17, 600, x, height / 2 + 6, text), ("", 0)
    width = round(x + max(wa, wb) + pad + 4)
    label = f"{title}. {detail}" if detail else title
    svg = f'''<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}" role="img" aria-label="{label}">
<rect x="1" y="1" width="{width - 2}" height="{height - 2}" rx="{height / 2 - 1:g}" fill="{fill}" stroke="{line}" stroke-width="1.500"/>
<g transform="translate({pad} {(height - side) / 2:g}) scale({side / 24:g})" fill="none" stroke="{text}" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">{ICONS[icon]}</g>
{a}{b}
</svg>
'''
    (ROOT / f"docs/images/button-{name}.svg").write_text(svg, encoding="utf-8")


button("download", "download", "Download for Android", "Free · Android 9 or later", main=True)
button("star", "star", "Star it")
button("instagram", "instagram", "@sharadcodes")
button("website", "globe", "sharadraj.in")
button("sponsor", "heart", "Sponsor me")
