"""Draws the icons of AkeHook: a note whose flag is a hook. One drawing gives the vector files of Android and SVG files to look at.

    python3 tools/icons/make.py [folder for the SVG files]
"""
import math, os, sys
from xml.sax.saxutils import quoteattr

HERE = os.path.dirname(os.path.abspath(__file__)); RES = os.path.join(HERE, '../../app/src/main/res')
HEAD = 'M31.6,73.6C29.7,68.2 33.6,61.9 40.3,59.6C47,57.3 53.7,59.7 55.6,65.1C57.500,70.5 53.6,76.8 46.9,79.1C40.2,81.4 33.5,79 31.6,73.6Z'
HOOK = 'M52,68V39.5C52,32.6 57.4,27.2 64.2,27.2C71,27.2 76.4,32.6 76.4,39.5V48.6C76.4,53.2 73.2,56.2 69.6,56.2'
# The point of the hook, with sharp corners.
BARB = 'M61.6,44.2L70.9,52.4L70.6,60C64.8,59.8 60.6,55.8 61.6,44.2Z'
SCALE = .86
W = 7.6

def circle(x, y, r): return f'M{x - r:.2f},{y:.2f}A{r},{r} 0 1,0 {x + r:.2f},{y:.2f}A{r},{r} 0 1,0 {x - r:.2f},{y:.2f}Z'
def arc(x, y, r, a, b):
    p = [(x + r * math.cos(math.radians(t)), y + r * math.sin(math.radians(t))) for t in (a, b)]
    return f'M{p[0][0]:.2f},{p[0][1]:.2f}A{r},{r} 0 {int(abs(b - a) > 180)},{int(b > a)} {p[1][0]:.2f},{p[1][1]:.2f}'
FULL = 'M0,0H108V108H0Z'

def lin(x1, y1, x2, y2, *stops): return ('linear', (x1, y1, x2, y2), stops)
def rad(x, y, r, *stops): return ('radial', (x, y, r), stops)
def fill(d, paint, alpha=1): return dict(d=d, fill=paint, alpha=alpha)
def line(d, paint, width, alpha=1): return dict(d=d, stroke=paint, width=width, alpha=alpha)
def note(paint, dy=0, alpha=1, more=0):
    """The note; `more` widens it, for a glow or an edge."""
    parts = [line(HOOK, paint, W + more, alpha), fill(BARB, paint, alpha), fill(HEAD, paint, alpha)]
    if more: parts.append(line(BARB, paint, more, alpha)); parts[2] = line(HEAD, paint, more, alpha); parts.append(fill(HEAD, paint, alpha))
    return [dict(p, dy=dy, note=True) for p in parts]
def shade(color, *alphas): return [q for i, a in enumerate(alphas) for q in note(color, 1.4 + i * .9, a, i * 2.2)]
def flake(x, y, r, c, a):
    out = ''
    for k in range(6):
        t = k * math.pi / 3; ex, ey = x + r * math.sin(t), y - r * math.cos(t); mx, my = x + r * .58 * math.sin(t), y - r * .58 * math.cos(t); out += f'M{x:.2f},{y:.2f}L{ex:.2f},{ey:.2f}'
        for s in (-1, 1): u = t + s * .75; out += f'M{mx:.2f},{my:.2f}L{mx + r * .34 * math.sin(u):.2f},{my - r * .34 * math.cos(u):.2f}'
    return line(out, c, max(.8, r * .13), a)

WHITE = lin(54, 26, 54, 80, (0, '#FFFFFF'), (1, '#D9E8FF'))
ICONS = {
    'hook': ([fill(FULL, lin(20, 8, 88, 104, (0, '#4DB5FF'), (.5, '#0A72FF'), (1, '#0726A8')))] + [line(circle(67.6, 54.9, r), '#FFFFFF', 3.2, a) for r, a in ((20, .15), (34, .11), (48, .075), (63, .05))],
             shade('#03186E', .16, .08) + note(WHITE)),
    'night': ([fill(FULL, rad(58, 46, 66, (0, '#1B2350'), (.55, '#0B0F26'), (1, '#04050D')))] + [fill(circle(x, y, r), '#BFD4FF', a) for x, y, r, a in ((27, 32, .9, .8), (37, 23, .6, .6), (87, 66, .8, .7), (80, 83, .6, .6), (24, 54, .6, .5), (63, 88, .9, .6), (90, 36, .7, .5), (46, 18, .5, .5))],
              [q for m, a in ((13, .05), (8.5, .08), (4.5, .13)) for q in note('#5E7BFF', 0, a, m)] + note(lin(34, 80, 76, 28, (0, '#B56CFF'), (.5, '#5C8DFF'), (1, '#4CE6FF')))),
    'snow': ([fill(FULL, lin(54, 0, 54, 108, (0, '#FFFFFF'), (1, '#B9D8FA'))), flake(30, 34, 9, '#6FB0F4', .55), flake(85, 72, 7.500, '#6FB0F4', .5), flake(72, 88, 4, '#6FB0F4', .45), flake(90, 28, 5, '#6FB0F4', .4), flake(24, 88, 6, '#FFFFFF', .9)],
             shade('#3E7CC4', .14, .07) + note(lin(54, 26, 54, 80, (0, '#3C9CFF'), (1, '#0B4FD6')))),
    'sunset': ([fill(FULL, lin(54, 6, 54, 104, (0, '#3A1682'), (.42, '#C2338F'), (.74, '#FF6B57'), (1, '#FFB24A'))), fill(circle(54, 62, 30), lin(54, 32, 54, 92, (0, '#FFE27A'), (1, '#FF5C7A')), .92)] + [fill(f'M20,{y}H88V{y + h}H20Z', '#E8506F', .75) for y, h in ((68, 1.6), (74, 2.4), (81, 3.4))],
               shade('#4A0F55', .2, .1) + note('#FFFFFF')),
    'mint': ([fill(FULL, lin(16, 4, 92, 106, (0, '#C9FBE6'), (1, '#35CFA0'))), fill('M0,78C22,66 34,92 58,82C78,74 88,60 108,66V108H0Z', '#0FA67C', .5), fill('M0,92C24,82 44,100 66,94C84,89 94,80 108,82V108H0Z', '#067A5B', .5)],
             shade('#0B6B50', .14, .07) + note(lin(54, 26, 54, 80, (0, '#0B5A45'), (1, '#022B21')))),
    'vinyl': ([fill(FULL, rad(54, 54, 70, (0, '#2A2C33'), (1, '#0C0D11')))] + [line(circle(54, 54, r), '#FFFFFF', .7, a) for r, a in ((33, .16), (37, .1), (41, .16), (45, .1), (49, .14), (53, .1), (58, .12))] + [fill('M54,54L22,-8H50Z', '#FFFFFF', .07), fill('M54,54L86,116H58Z', '#FFFFFF', .07), fill(circle(54, 54, 29.5), lin(34, 32, 74, 76, (0, '#FF8A5C'), (1, '#E0263F')))],
              shade('#6B0A1C', .2, .1) + note('#FFFFFF')),
    'flat': ([fill(FULL, '#FFD426')], note('#14120A')),
    'glass': ([fill(FULL, lin(0, 0, 108, 108, (0, '#7FD4FF'), (.5, '#9C8CFF'), (1, '#FF8FC7'))), fill(circle(30, 82, 30), rad(30, 82, 30, (0, '#FFF7C9'), (1, '#00FFF7C9')), .8), fill(circle(86, 26, 32), rad(86, 26, 32, (0, '#FFFFFF'), (1, '#00FFFFFF')), .55)],
              shade('#3B2A8C', .1, .06) + note('#FFFFFF', 0, .3, 3.2) + note(lin(40, 26, 66, 82, (0, '#FFFFFF'), (.55, '#D9CCFF'), (1, '#FFFFFF')))),
}
# A splash has no background of its own; the note alone, on the color of the window.
SPLASH = note(lin(34, 80, 76, 28, (0, '#0A72FF'), (1, '#7CCBFF')))

def android(parts, size=108):
    out = ['<?xml version="1.0" encoding="utf-8"?>', '<!-- Made by tools/icons/make.py. -->', f'<vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt" android:width="{size}dp" android:height="{size}dp" android:viewportWidth="108" android:viewportHeight="108">']
    for p in parts:
        kind = 'fill' if 'fill' in p else 'stroke'; paint = p[kind]; a = f'android:pathData="{p["d"]}" android:{kind}Alpha="{p["alpha"]}"'
        if kind == 'stroke': a += f' android:strokeWidth="{p["width"]:.2f}" android:strokeLineCap="round" android:strokeLineJoin="round"'
        pad = '    '
        if 'note' in p: out.append(f'    <group android:pivotX="54" android:pivotY="53" android:scaleX="{SCALE}" android:scaleY="{SCALE}" android:translateY="{p["dy"]:.2f}">'); pad += '    '
        if isinstance(paint, str): out.append(f'{pad}<path {a} android:{kind}Color="{paint}"/>')
        else:
            t, at, stops = paint; names = ('startX', 'startY', 'endX', 'endY') if t == 'linear' else ('centerX', 'centerY', 'gradientRadius')
            out += [f'{pad}<path {a}>', f'{pad}    <aapt:attr name="android:{kind}Color"><gradient android:type="{t}" ' + ' '.join(f'android:{n}="{v}"' for n, v in zip(names, at)) + '>'] + [f'{pad}        <item android:offset="{o}" android:color="{c}"/>' for o, c in stops] + [f'{pad}    </gradient></aapt:attr>', f'{pad}</path>']
        if 'note' in p: out.append('    </group>')
    return '\n'.join(out + ['</vector>', ''])

def svg(parts, crop=True):
    defs, body = [], []
    def color(c): return (c, 1) if len(c) == 7 else ('#' + c[3:], int(c[1:3], 16) / 255)
    for i, p in enumerate(parts):
        kind = 'fill' if 'fill' in p else 'stroke'; paint = p[kind]
        if not isinstance(paint, str):
            t, at, stops = paint; tag = t + 'Gradient'; names = ('x1', 'y1', 'x2', 'y2') if t == 'linear' else ('cx', 'cy', 'r')
            defs.append(f'<{tag} id="g{i}" gradientUnits="userSpaceOnUse" ' + ' '.join(f'{n}="{v}"' for n, v in zip(names, at)) + '>' + ''.join(f'<stop offset="{o}" stop-color="{color(c)[0]}" stop-opacity="{color(c)[1]}"/>' for o, c in stops) + f'</{tag}>'); paint = f'url(#g{i})'
        body.append(f'<path d="{p["d"]}" transform="{f"translate(54 {53 + p['dy']}) scale({SCALE}) translate(-54 -53)" if 'note' in p else ''}" ' + (f'fill="{paint}" fill-opacity="{p["alpha"]}"' if kind == 'fill' else f'fill="none" stroke="{paint}" stroke-opacity="{p["alpha"]}" stroke-width="{p["width"]}" stroke-linecap="round" stroke-linejoin="round"') + '/>')
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{"18 18 72 72" if crop else "0 0 108 108"}"><defs>{"".join(defs)}</defs>{"".join(body)}</svg>'

if __name__ == '__main__':
    def put(path, text): open(os.path.join(RES, path), 'w').write(text)
    for name, (back, front) in ICONS.items():
        put(f'drawable/icon_{name}_back.xml', android(back)); put(f'drawable/icon_{name}_front.xml', android(front))
        put(f'mipmap-anydpi-v26/icon_{name}.xml', f'<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n    <background android:drawable="@drawable/icon_{name}_back"/>\n    <foreground android:drawable="@drawable/icon_{name}_front"/>\n    <monochrome android:drawable="@drawable/icon_mono"/>\n</adaptive-icon>\n')
    put('drawable/icon_mono.xml', android(note('#FFFFFF'))); put('drawable/splash_note.xml', android(SPLASH, 288))
    # Small signs in the status bar have no room to spare: the same note, larger.
    sign = android(note('#FFFFFF'), 24).replace('android:viewportWidth="108" android:viewportHeight="108">', 'android:viewportWidth="60" android:viewportHeight="60">\n<group android:translateX="-24" android:translateY="-23.5">').replace('</vector>', '</group>\n</vector>')
    put('drawable/ic_note_hook.xml', sign)
    if len(sys.argv) > 1:
        for name, (back, front) in ICONS.items(): open(os.path.join(sys.argv[1], name + '.svg'), 'w').write(svg(back + front))
        open(os.path.join(sys.argv[1], 'splash.svg'), 'w').write(svg([fill(FULL, '#070B18')] + SPLASH, False))
