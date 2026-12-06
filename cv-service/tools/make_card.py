"""Generates the printable A4 sheet: the reference card + the demo samples.

    cd cv-service
    .venv\\Scripts\\python.exe -m tools.make_card        -> docs/card/FDL-CARD-1-print.svg

The card's layout comes from app/cards/FDL-CARD-1.json, the same file the
detector reads. SVG uses real millimetres, so it prints at exact size.

Printing: open the SVG in a browser, print at 100% / "actual size" (never
"fit to page"), on MATTE paper (gloss reflects glare). Check that the ruler
on the card measures exactly 50 mm.

Card and demo samples are on ONE page on purpose: the demo works because
the samples and the card come out of the same printer, with the same colour
errors, so after calibration they match the DEMO profiles.
"""

from pathlib import Path

from app.card import load_card, marker_cells

OUT = Path(__file__).resolve().parents[2] / "docs" / "card" / "FDL-CARD-1-print.svg"

# Demo samples. Must match backend V7__demo_profiles.sql and tests/test_pipeline.py.
DEMO_SWATCHES = [("#5B2A86", "DEMO positive"), ("#EFE6C4", "DEMO negative"),
                 ("#A77FA0", "DEMO in-between (expect INCONCLUSIVE)")]
STRIP_LINE = "#B0306A"
# Per panel (THC, MOR, AMP): (control line?, test line?)
DEMO_STRIPS = [("DEMO strip A: THC neg, MOR pos, AMP neg", [(True, True), (True, False), (True, True)]),
               ("DEMO strip B: no control line on MOR (expect INVALID)", [(True, True), (False, True), (True, True)])]

CARD_X, CARD_Y = 30, 15          # where the card sits on the A4 page (mm)


def rect(x, y, w, h, fill, extra=""):
    return f'<rect x="{x:.2f}" y="{y:.2f}" width="{w:.2f}" height="{h:.2f}" fill="{fill}" {extra}/>'


def text(x, y, s, size=2.6, anchor="start", weight="normal"):
    return (f'<text x="{x}" y="{y}" font-family="Arial, sans-serif" font-size="{size}" '
            f'text-anchor="{anchor}" font-weight="{weight}">{s}</text>')


def card_svg() -> list[str]:
    card = load_card()
    W, H = card.width_mm, card.height_mm
    parts = [f'<g transform="translate({CARD_X},{CARD_Y})">',
             rect(0, 0, W, H, "#FFFFFF", 'stroke="#BBBBBB" stroke-width="0.2"')]   # cut line

    for m in card.markers:
        cells = marker_cells(card, m.id)
        n = cells.shape[0]
        cell = m.size / n
        # A solid black square, then only the WHITE cells on top: no hairline
        # gaps can appear between neighbouring black cells.
        parts.append(rect(m.x, m.y, m.size, m.size, "#000000"))
        for r in range(n):
            for c in range(n):
                if not cells[r, c]:
                    parts.append(rect(m.x + c * cell, m.y + r * cell, cell, cell, "#FFFFFF"))

    for p in card.patches:
        parts.append(rect(p.rect.x, p.rect.y, p.rect.w, p.rect.h, p.hex))

    z = card.sample_zone
    parts.append(rect(z.x, z.y, z.w, z.h, "none",
                      'stroke="#888888" stroke-width="0.3" stroke-dasharray="1.5,1"'))
    parts.append(text(z.x + z.w / 2, z.y + 4, "PLACE SAMPLE HERE", 2.4, "middle", "bold"))
    # Corner ticks just OUTSIDE the default read area, so nothing printed is inside it.
    r = card.default_roi
    for cx, cy, dx, dy in [(r.x, r.y, -1, -1), (r.x + r.w, r.y, 1, -1),
                           (r.x + r.w, r.y + r.h, 1, 1), (r.x, r.y + r.h, -1, 1)]:
        x, y = cx + dx, cy + dy
        parts.append(f'<path d="M {x} {y + -dy * 2.5} L {x} {y} L {x + -dx * 2.5} {y}" '
                     'fill="none" stroke="#555555" stroke-width="0.3"/>')

    parts.append(text(W / 2, 11, f"Field Drug Logger reference card &#183; {card.card_id} v{card.version}",
                      3.2, "middle", "bold"))
    parts.append(text(W / 2, 16, "Keep flat, clean and out of direct glare. Don't laminate (gloss).",
                      2.2, "middle"))
    # 50 mm ruler: proves the print scale.
    parts.append(f'<path d="M 50 88 L 100 88 M 50 86.5 L 50 89.5 M 100 86.5 L 100 89.5" '
                 'stroke="#000000" stroke-width="0.3"/>')
    parts.append(text(75, 93, "This bar must measure exactly 50 mm (print at 100%, matte paper)",
                      2.2, "middle"))
    parts.append("</g>")
    return parts


def demo_svg(top: float) -> list[str]:
    parts = [text(CARD_X, top, "DEMO SAMPLES (not drug tests). Cut out and place one in the "
                               "sample zone, then photograph the whole card.", 3.0, "start", "bold")]
    x = CARD_X
    for hex_colour, label in DEMO_SWATCHES:
        parts.append(rect(x, top + 5, 30, 30, hex_colour, 'stroke="#BBBBBB" stroke-width="0.2"'))
        parts.append(text(x, top + 39, label, 2.2))
        x += 50

    y = top + 50
    for label, panels in DEMO_STRIPS:
        wx, wy, ww, wh = CARD_X + 4, y + 4, 22, 30      # result window
        parts.append(rect(CARD_X, y, 30, 38, "#FFFFFF", 'stroke="#BBBBBB" stroke-width="0.2"'))
        parts.append(rect(wx - 1, wy - 1, ww + 2, wh + 2, "none", 'stroke="#999999" stroke-width="0.25"'))
        col = ww / len(panels)
        for i, (control, test) in enumerate(panels):
            for frac, present in ((0.25, control), (0.75, test)):
                if present:
                    parts.append(rect(wx + i * col + 1, wy + frac * wh - 0.6, col - 2, 1.2, STRIP_LINE))
            parts.append(text(wx + (i + 0.5) * col, wy + wh + 2.6, ["THC", "MOR", "AMP"][i], 1.8, "middle"))
        parts.append(text(CARD_X + 34, y + 20, label, 2.4))
        parts.append(text(CARD_X + 34, y + 24, "C line at top, T line at bottom. Mark the window "
                                               "(grey frame) as the read area.", 2.0))
        y += 45
    return parts


def main():
    card = load_card()
    body = card_svg() + demo_svg(CARD_Y + card.height_mm + 15)
    svg = ('<?xml version="1.0" encoding="UTF-8"?>\n'
           '<svg xmlns="http://www.w3.org/2000/svg" width="210mm" height="297mm" viewBox="0 0 210 297">\n'
           + "\n".join(body) + "\n</svg>\n")
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(svg, encoding="utf-8")
    print(f"Wrote {OUT}")


if __name__ == "__main__":
    main()
