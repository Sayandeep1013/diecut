"""Draws the launcher icon (a vector) and the widget picker previews (PNGs).

The previews follow the shapes in Shapes.kt. Run from the repo root:
    python tools/art.py
"""
import math
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

RES = Path(__file__).resolve().parent.parent / "app/src/main/res"
SS = 4  # supersampling


def stamp_vector_path(x0, y0, w, h, r):
    """The stamp outline as SVG path data: semicircle holes along each edge, quarter ones in the corners."""
    def stops(length):
        n = max(2, round(length / (r * 3.6)))
        return [length * i / n for i in range(n + 1)]

    d = []
    xs, ys = stops(w), stops(h)
    a = lambda x, y: f"A{r:.3f},{r:.3f} 0 0 0 {x:.3f},{y:.3f}"
    d.append(f"M{x0 + r:.3f},{y0:.3f}")
    for x in xs[1:-1]:  # top, left to right
        d += [f"L{x0 + x - r:.3f},{y0:.3f}", a(x0 + x + r, y0)]
    d += [f"L{x0 + w - r:.3f},{y0:.3f}", a(x0 + w, y0 + r)]
    for y in ys[1:-1]:  # right, downwards
        d += [f"L{x0 + w:.3f},{y0 + y - r:.3f}", a(x0 + w, y0 + y + r)]
    d += [f"L{x0 + w:.3f},{y0 + h - r:.3f}", a(x0 + w - r, y0 + h)]
    for x in reversed(xs[1:-1]):  # bottom, right to left
        d += [f"L{x0 + x + r:.3f},{y0 + h:.3f}", a(x0 + x - r, y0 + h)]
    d += [f"L{x0 + r:.3f},{y0 + h:.3f}", a(x0, y0 + h - r)]
    for y in reversed(ys[1:-1]):  # left, upwards
        d += [f"L{x0:.3f},{y0 + y + r:.3f}", a(x0, y0 + y - r)]
    d += [f"L{x0:.3f},{y0 + r:.3f}", a(x0 + r, y0), "Z"]
    return " ".join(d)


def _circle_meet(c1, r1, c2, r2):
    """The two points where circles (c1, r1) and (c2, r2) cross."""
    (x1, y1), (x2, y2) = c1, c2
    d = math.hypot(x2 - x1, y2 - y1)
    a = (r1 * r1 - r2 * r2 + d * d) / (2 * d)
    hh = math.sqrt(max(0.0, r1 * r1 - a * a))
    mx, my = x1 + a * (x2 - x1) / d, y1 + a * (y2 - y1) / d
    return [(mx + hh * (y2 - y1) / d, my - hh * (x2 - x1) / d), (mx - hh * (y2 - y1) / d, my + hh * (x2 - x1) / d)]


def brand_mark_path(x0, y0, s):
    """The mark beside "Diecut" on the app's Home (MainActivity.Brand): a rounded square with
    three half-round bites in its top edge, at 0.2, 0.5 and 0.8 of the width. The outer bites
    cut into the corner curves, so the path turns where each bite meets its corner."""
    R = s * 5 / 18  # corner radius, as 5 dp on 18 dp
    b = s * 1.6 / 18  # bite radius, as 1.6 dp on 18 dp
    f = lambda v: f"{v:.3f}"
    A = lambda r, sweep, x, y: f"A{f(r)},{f(r)} 0 0 {sweep} {f(x)},{f(y)}"
    cl, cr = (x0 + R, y0 + R), (x0 + s - R, y0 + R)
    bl, bm, br = x0 + s * 0.2, x0 + s * 0.5, x0 + s * 0.8
    # Where the left bite meets the top-left corner (the point up and to the left), and the mirror.
    pl = min(_circle_meet(cl, R, (bl, y0), b), key=lambda p: p[0] + p[1])
    pr = (2 * x0 + s - pl[0], pl[1])
    d = [
        f"M{f(x0)},{f(y0 + s - R)}",
        f"L{f(x0)},{f(y0 + R)}",
        A(R, 1, *pl),  # top-left corner, up to the bite
        A(b, 0, bl + b, y0),  # left bite
        f"L{f(bm - b)},{f(y0)}",
        A(b, 0, bm + b, y0),  # middle bite
        f"L{f(br - b)},{f(y0)}",
        A(b, 0, *pr),  # right bite, into the corner
        A(R, 1, x0 + s, y0 + R),  # top-right corner
        f"L{f(x0 + s)},{f(y0 + s - R)}",
        A(R, 1, x0 + s - R, y0 + s),
        f"L{f(x0 + R)},{f(y0 + s)}",
        A(R, 1, x0, y0 + s - R),
        "Z",
    ]
    return " ".join(d)


def icon():
    # 108 x 108 adaptive icon: the app's own mark, white on black, inside the 66 dp safe zone
    # (its farthest point, on a corner curve, is about 0.59 of its side from the middle).
    s = 50
    x0 = y0 = (108 - s) / 2
    mark = brand_mark_path(x0, y0, s)
    fg = f"""<?xml version="1.0" encoding="utf-8"?>
<!-- Drawn by tools/art.py: the mark beside "Diecut" on the app's Home, white on black. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path android:fillColor="#FAFAFA" android:pathData="{mark}" />
</vector>
"""
    (RES / "drawable/ic_launcher_foreground.xml").write_text(fg, encoding="utf-8")
    mono = fg.replace('"#FAFAFA"', '"#FFFFFFFF"')
    (RES / "drawable/ic_launcher_monochrome.xml").write_text(mono, encoding="utf-8")
    (RES / "values/ic_launcher_colors.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n    <color name="ic_launcher_background">#000000</color>\n</resources>\n',
        encoding="utf-8",
    )
    adaptive = """<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
"""
    for name in ("ic_launcher", "ic_launcher_round"):
        (RES / f"mipmap-anydpi-v26/{name}.xml").write_text(adaptive, encoding="utf-8")


# ------------------------------------------------------------------ previews

def landscape(w, h):
    """A stand-in photo: an evening sky, a sun and two hills."""
    img = Image.new("RGB", (w, h))
    px = img.load()
    top, low = (63, 94, 150), (233, 160, 122)
    for y in range(h):
        t = y / max(1, h - 1)
        c = tuple(round(top[i] + (low[i] - top[i]) * t) for i in range(3))
        for x in range(w):
            px[x, y] = c
    d = ImageDraw.Draw(img)
    d.ellipse((w * 0.58, h * 0.30, w * 0.80, h * 0.52), fill=(255, 232, 196))
    d.polygon([(0, h)] + [(x, h * 0.70 - math.sin(x / w * 3.1) * h * 0.14) for x in range(0, w + 1, max(1, w // 60))] + [(w, h)], fill=(122, 92, 120))
    d.polygon([(0, h)] + [(x, h * 0.84 - math.sin(x / w * 2.2 + 1.4) * h * 0.08) for x in range(0, w + 1, max(1, w // 60))] + [(w, h)], fill=(59, 47, 70))
    return img


def save(img, name, w, h):
    img.resize((w, h), Image.LANCZOS).save(RES / f"drawable-nodpi/{name}.png", optimize=True)


def preview_photo():
    w, h = 300, 300
    W, H = w * SS, h * SS
    hole = max(2.6, min(4.2, 150 * 0.024)) * 2 * SS  # 2 px a dp in the preview
    mask = Image.new("L", (W, H), 255)
    md = ImageDraw.Draw(mask)
    for length, horizontal in ((W, True), (H, False)):
        n = max(2, round(length / (hole * 3.6)))
        for i in range(n + 1):
            p = length * i / n
            for edge in (0, H if horizontal else W):
                cx, cy = (p, edge) if horizontal else (edge, p)
                md.ellipse((cx - hole, cy - hole, cx + hole, cy + hole), fill=0)
    img = Image.new("RGBA", (W, H), (255, 253, 248, 255))
    m = int(hole * 2.7)
    img.paste(landscape(W - 2 * m, H - 2 * m), (m, m))
    img.putalpha(mask)
    save(img, "widget_preview_photo", w, h)


def preview_clock():
    w, h = 300, 300
    W, H = w * SS, h * SS
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.ellipse((0, 0, W - 1, H - 1), fill=(27, 27, 29, 255))
    ink = (242, 238, 232, 255)
    rim = W * 0.04
    d.ellipse((rim, rim, W - rim, H - rim), outline=(242, 238, 232, 46), width=SS * 2)
    try:
        big = ImageFont.truetype("C:/Windows/Fonts/segoeuil.ttf", int(W * 0.24))
        small = ImageFont.truetype("C:/Windows/Fonts/seguisb.ttf", int(W * 0.055))
    except OSError:
        big = small = ImageFont.load_default()
    d.text((W / 2, H * 0.47), "10:09", font=big, fill=ink, anchor="mm")
    d.text((W / 2, H * 0.64), "MON 26 OCT", font=small, fill=ink, anchor="mm")
    save(img, "widget_preview_clock", w, h)


def preview_note():
    """A cream stamp with a typed note on it (Shape.STAMP, Kind.NOTE)."""
    w, h = 300, 300
    W, H = w * SS, h * SS
    hole = max(2.6, min(4.2, 150 * 0.024)) * 2 * SS
    mask = Image.new("L", (W, H), 255)
    md = ImageDraw.Draw(mask)
    for length, horizontal in ((W, True), (H, False)):
        n = max(2, round(length / (hole * 3.6)))
        for i in range(n + 1):
            p = length * i / n
            for edge in (0, H if horizontal else W):
                cx, cy = (p, edge) if horizontal else (edge, p)
                md.ellipse((cx - hole, cy - hole, cx + hole, cy + hole), fill=0)
    img = Image.new("RGBA", (W, H), (243, 233, 210, 255))
    d = ImageDraw.Draw(img)
    try:
        font = ImageFont.truetype("C:/Windows/Fonts/cour.ttf", int(W * 0.1))
    except OSError:
        font = ImageFont.load_default()
    ink = (59, 47, 37, 255)
    for i, line in enumerate(("Call Nani", "on Sunday.")):
        d.text((W / 2, H * (0.43 + i * 0.15)), line, font=font, fill=ink, anchor="mm")
    img.putalpha(mask)
    save(img, "widget_preview_note", w, h)


def preview_apps():
    """A cream ticket with four apps spread along it (Shape.TICKET in Shapes.kt)."""
    w, h = 600, 150
    W, H = w * SS, h * SS
    s = min(W, H)
    corner, notch = s * 0.09, s * 0.11
    mask = Image.new("L", (W, H), 255)
    md = ImageDraw.Draw(mask)
    for cx, cy in ((0, 0), (W, 0), (0, H), (W, H)):
        md.ellipse((cx - corner, cy - corner, cx + corner, cy + corner), fill=0)
    for cx in (0, W):
        md.ellipse((cx - notch, H / 2 - notch, cx + notch, H / 2 + notch), fill=0)
    img = Image.new("RGBA", (W, H), (243, 233, 210, 255))
    d = ImageDraw.Draw(img)
    colours = [(200, 64, 47), (35, 50, 79), (169, 191, 161), (226, 177, 60)]
    left, right = notch + s * 0.1, W - notch - s * 0.1
    cell = (right - left) / 4
    size = min(cell, H) * 0.56
    for i, c in enumerate(colours):
        cx = left + cell * (i + 0.5)
        d.rounded_rectangle((cx - size / 2, H / 2 - size / 2, cx + size / 2, H / 2 + size / 2), radius=size * 0.3, fill=c + (255,))
    img.putalpha(mask)
    save(img, "widget_preview_apps", w, h)


def confetti(name, vw, vh, count, seed):
    """An animated vector of confetti falling for ever: each piece drifts down,
    sways and spins at its own pace, starting above the top at its own height,
    so the fall never pauses. Shown over a dates widget on someone's day."""
    import random
    rnd = random.Random(seed)
    colours = ["#E8483A", "#F2B33D", "#3DA35D", "#3B7DD8", "#B65FCF", "#F27BA3", "#FFFFFF"]
    groups, targets = [], []
    for i in range(count):
        x = rnd.uniform(2, vw - 2)
        w, h = rnd.uniform(2.2, 3.6), rnd.uniform(1.2, 1.8)
        colour = rnd.choice(colours)
        if rnd.random() < 0.3:
            path = f"M-{w/2:.2f},0 a{w/2:.2f},{w/2:.2f} 0 1,0 {w:.2f},0 a{w/2:.2f},{w/2:.2f} 0 1,0 -{w:.2f},0 Z"
        else:
            path = f"M-{w/2:.2f},-{h/2:.2f} h{w:.2f} v{h:.2f} h-{w:.2f} Z"
        groups.append(f"""        <group android:name="fall{i}" android:translateX="{x:.2f}" android:translateY="-10">
            <group android:name="spin{i}">
                <path android:fillColor="{colour}" android:pathData="{path}" />
            </group>
        </group>""")
        fall = rnd.randint(2400, 4200)
        start = -6 - rnd.uniform(0, vh)
        spin = rnd.randint(900, 2200)
        sway = rnd.uniform(1.5, 4)
        targets.append(f"""    <target android:name="fall{i}">
        <aapt:attr name="android:animation">
            <set>
                <objectAnimator android:propertyName="translateY" android:valueFrom="{start:.1f}" android:valueTo="{vh + 6}" android:duration="{fall}" android:repeatCount="infinite" android:interpolator="@android:anim/linear_interpolator" android:valueType="floatType" />
                <objectAnimator android:propertyName="translateX" android:valueFrom="{x - sway:.2f}" android:valueTo="{x + sway:.2f}" android:duration="{rnd.randint(700, 1400)}" android:repeatCount="infinite" android:repeatMode="reverse" android:valueType="floatType" />
            </set>
        </aapt:attr>
    </target>
    <target android:name="spin{i}">
        <aapt:attr name="android:animation">
            <objectAnimator android:propertyName="rotation" android:valueFrom="0" android:valueTo="{rnd.choice([360, -360])}" android:duration="{spin}" android:repeatCount="infinite" android:interpolator="@android:anim/linear_interpolator" android:valueType="floatType" />
        </aapt:attr>
    </target>""")
    xml = f"""<?xml version="1.0" encoding="utf-8"?>
<!-- Drawn by tools/art.py: confetti for a dates widget on someone's day. -->
<animated-vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt">
    <aapt:attr name="android:drawable">
    <vector
        android:width="{vw}dp"
        android:height="{vh}dp"
        android:viewportWidth="{vw}"
        android:viewportHeight="{vh}">
{chr(10).join(groups)}
    </vector>
    </aapt:attr>
{chr(10).join(targets)}
</animated-vector>
"""
    (RES / f"drawable/{name}.xml").write_text(xml, encoding="utf-8")


def preview_dates():
    """A blush scallop counting down: "3 days to go" (Shape.SCALLOP in Shapes.kt)."""
    w = h = 300
    W, H = w * SS, h * SS
    s = min(W, H)
    bump, radius = s * 0.055, s * 0.28
    mask = Image.new("L", (W, H), 0)
    md = ImageDraw.Draw(mask)
    md.rounded_rectangle((bump, bump, W - bump, H - bump), radius=radius, fill=255)
    # Bumps along the rounded rectangle's edge, about 1.75 bumps apart.
    import math as m
    x0, y0, x1, y1, r = bump, bump, W - bump, H - bump, radius
    sw, sh = (x1 - x0) - 2 * r, (y1 - y0) - 2 * r
    arc = m.pi * r / 2
    total = 2 * sw + 2 * sh + 4 * arc

    def at(t):
        # Clockwise from the top edge's left end: edge, corner, edge, corner...
        for length, kind, data in (
            (sw, "line", ((x0 + r, y0), (1, 0))), (arc, "arc", ((x1 - r, y1 - (y1 - y0) + r), -m.pi / 2)),
            (sh, "line", ((x1, y0 + r), (0, 1))), (arc, "arc", ((x1 - r, y1 - r), 0)),
            (sw, "line", ((x1 - r, y1), (-1, 0))), (arc, "arc", ((x0 + r, y1 - r), m.pi / 2)),
            (sh, "line", ((x0, y1 - r), (0, -1))), (arc, "arc", ((x0 + r, y0 + r), m.pi)),
        ):
            if t <= length:
                if kind == "line":
                    (sx, sy), (dx, dy) = data
                    return sx + dx * t, sy + dy * t
                (cx, cy), a0 = data
                a = a0 + t / r
                return cx + r * m.cos(a), cy + r * m.sin(a)
            t -= length
        return x0 + r, y0

    n = max(8, round(total / (bump * 1.75)))
    for i in range(n):
        cx, cy = at(total * i / n)
        md.ellipse((cx - bump, cy - bump, cx + bump, cy + bump), fill=255)
    img = Image.new("RGBA", (W, H), (239, 198, 193, 255))
    d = ImageDraw.Draw(img)
    ink = (74, 37, 34, 255)
    soft = (74, 37, 34, 176)
    try:
        big = ImageFont.truetype("C:/Windows/Fonts/segoeuil.ttf", int(H * 0.30))
        mid = ImageFont.truetype("C:/Windows/Fonts/seguisb.ttf", int(H * 0.075))
        small = ImageFont.truetype("C:/Windows/Fonts/segoeui.ttf", int(H * 0.058))
    except OSError:
        big = mid = small = ImageFont.load_default()
    d.text((W / 2, H * 0.36), "3", font=big, fill=ink, anchor="mm")
    d.text((W / 2, H * 0.55), "days to go", font=small, fill=soft, anchor="mm")
    d.text((W / 2, H * 0.66), "Priya's birthday", font=mid, fill=ink, anchor="mm")
    d.text((W / 2, H * 0.76), "Sat 5 Oct", font=small, fill=soft, anchor="mm")
    img.putalpha(mask)
    save(img, "widget_preview_dates", w, h)


def _stamp_card(w, h, pic_seed=0):
    """A paper stamp at w x h px with a stand-in photo in it (Shape.STAMP)."""
    hole = max(2.6, min(4.2, min(w, h) / SS / 2 * 0.024)) * 2 * SS
    mask = Image.new("L", (w, h), 255)
    md = ImageDraw.Draw(mask)
    for length, horizontal in ((w, True), (h, False)):
        n = max(2, round(length / (hole * 3.6)))
        for i in range(n + 1):
            p = length * i / n
            for edge in (0, h if horizontal else w):
                cx, cy = (p, edge) if horizontal else (edge, p)
                md.ellipse((cx - hole, cy - hole, cx + hole, cy + hole), fill=0)
    img = Image.new("RGBA", (w, h), (255, 253, 248, 255))
    m = int(hole * 2.7)
    img.paste(landscape(w - 2 * m, h - 2 * m), (m, m))
    img.putalpha(mask)
    return img


def _polaroid_card(w, h):
    """A polaroid at w x h px (Shape.POLAROID): a thin border and a deep band below."""
    img = Image.new("RGBA", (w, h), (255, 253, 248, 255))
    side = int(min(w, h) * 0.065)
    bottom = max(int(side * 2.6), int(h * 0.2))
    img.paste(landscape(w - 2 * side, h - side - bottom), (side, side))
    return img


def preview_collage():
    """Three photo cards laid on at a slant, with soft shadows (Kind.COLLAGE)."""
    from PIL import ImageFilter
    w, h = 600, 300
    W, H = w * SS, h * SS
    out = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    cards = [
        (_stamp_card(int(H * 0.62 * 1.3), int(H * 0.62)), 0.24, 0.47, 8),
        (_polaroid_card(int(H * 0.8 * 0.84), int(H * 0.8)), 0.5, 0.52, -5),
        (_stamp_card(int(H * 0.6 * 1.3), int(H * 0.6)), 0.77, 0.45, -9),
    ]
    for card, x, y, angle in cards:
        turned = card.rotate(angle, resample=Image.BICUBIC, expand=True)
        cx, cy = int(W * x - turned.width / 2), int(H * y - turned.height / 2)
        shadow = Image.new("RGBA", turned.size, (0, 0, 0, 0))
        shadow.putalpha(turned.getchannel("A").point(lambda a: a * 90 // 255))
        shadow = shadow.filter(ImageFilter.GaussianBlur(3 * SS))
        out.alpha_composite(shadow, (cx, cy + 3 * SS))
        out.alpha_composite(turned, (cx, cy))
    save(out, "widget_preview_collage", w, h)


if __name__ == "__main__":
    confetti("confetti", 100, 100, 34, 7)
    confetti("confetti_wide", 300, 100, 60, 11)
    preview_dates()
    icon()
    preview_photo()
    preview_clock()
    preview_apps()
    preview_note()
    preview_collage()
    print("ok")
