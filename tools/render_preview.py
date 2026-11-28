#!/usr/bin/env python3
"""Turn the geometry dumps from GeometryPreviewTest into PNGs.

The dump is produced by the same IsoProjector the app runs, so the shapes here are the shapes on
the phone; this script only rasterises them (java.awt is not on the Android unit-test classpath,
which is why the dump is JSON in the first place).

    ./gradlew testDebugUnitTest
    python3 tools/render_preview.py app/build/geometry-preview docs/screenshots

It also reports the tightest gap between any label and the edge of the frame, so the label clamp in
IsoProjector is checked against real glyph metrics rather than trusted.

Requires Pillow and a DejaVu font, which any desktop Linux box already has.
"""
import json
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

BG = (10, 14, 19, 255)
FONT_BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
FONT_PLAIN = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
FONT_MONO = "/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf"

# The app draws axis names with 0.10 extra tracking, which Pillow cannot do in one call. Widening the
# measured string by that much keeps the margin report honest about what the phone will actually use.
BOLD_TRACKING = 1.10


def rgba(hex_string):
    """#AARRGGBB, which is how the Java side writes colours, to a Pillow tuple."""
    s = hex_string.lstrip("#")
    if len(s) == 6:
        s = "FF" + s
    return (int(s[2:4], 16), int(s[4:6], 16), int(s[6:8], 16), int(s[0:2], 16))


def font_for(text, size, bold):
    # Both sides mean the same thing by "size": the em height in pixels. Paint.setTextSize and
    # ImageFont.truetype are directly comparable, so there is no conversion factor here on purpose.
    path = FONT_MONO if text.startswith("P ") else (FONT_BOLD if bold else FONT_PLAIN)
    return ImageFont.truetype(path, max(8, int(round(size))))


def render(dump_path, out_path):
    scene = json.loads(Path(dump_path).read_text())
    width, height = scene["width"], scene["height"]
    img = Image.new("RGBA", (int(width), int(height)), BG)
    draw = ImageDraw.Draw(img)

    for line in scene["lines"]:
        draw.line(
            [(line["x1"], line["y1"]), (line["x2"], line["y2"])],
            fill=rgba(line["color"]),
            width=max(1, int(round(line["width"]))),
        )

    for circle in scene["circles"]:
        r = circle["r"]
        box = [circle["x"] - r, circle["y"] - r, circle["x"] + r, circle["y"] + r]
        color = rgba(circle["color"])
        if circle["filled"]:
            draw.ellipse(box, fill=color)
        else:
            draw.ellipse(box, outline=color, width=max(1, int(round(circle.get("width", 2)))))

    # Every text entry carries the baseline the app would have passed to Canvas.drawText, so the
    # preview lands where the phone does; anchor="middle" centres on it the same way Paint.Align.CENTER
    # does, with the vertical nudge below standing in for the baseline-to-centre offset.
    tightest, where = float("inf"), ""
    for text in scene["texts"]:
        size = text["size"]
        font = font_for(text["text"], size, text["bold"])
        y = text["y"] - size * 0.35
        fill = rgba(text["color"])
        if text.get("outline"):
            # The app strokes the readings dark and then fills them light so the label survives lying
            # on a wall grid or on the marker's own glow; Pillow strokes the same way.
            draw.text((text["x"], y), text["text"], font=font, fill=fill, anchor="mm",
                      stroke_width=int(text.get("outlineWidth", 4)),
                      stroke_fill=rgba(text["outline"]))
        else:
            draw.text((text["x"], y), text["text"], font=font, fill=fill, anchor="mm")

        tracking = BOLD_TRACKING if text.get("bold") else 1.0
        half_w = draw.textlength(text["text"], font=font) * tracking / 2.0
        box = font.getbbox(text["text"])
        half_h = (box[3] - box[1]) / 2.0
        edges = {"left": text["x"] - half_w, "right": width - (text["x"] + half_w),
                 "top": y - half_h, "bottom": height - (y + half_h)}
        for edge, gap in edges.items():
            if gap < tightest:
                tightest, where = gap, "'%s' at the %s edge" % (text["text"], edge)

    img.convert("RGB").save(out_path)
    return out_path, tightest, where


def main():
    src = Path(sys.argv[1] if len(sys.argv) > 1 else "app/build/geometry-preview")
    dest = Path(sys.argv[2] if len(sys.argv) > 2 else src)
    dest.mkdir(parents=True, exist_ok=True)
    written = []
    for dump_path in sorted(src.glob("preview-*.json")):
        out_path = dest / (dump_path.stem + ".png")
        written.append(render(dump_path, out_path))
    if not written:
        sys.exit(f"no preview-*.json under {src}; run ./gradlew testDebugUnitTest first")
    for path, gap, where in written:
        print(path)
        verdict = "OK" if gap >= 0 else "OVERFLOWS"
        print(f"   tightest label margin: {gap:+.0f}px ({where}) {verdict}")


if __name__ == "__main__":
    main()
