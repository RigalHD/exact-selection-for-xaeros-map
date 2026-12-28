"""Renders the interface's own 16x16 item icons, the mod's icon and the window's nine-slice body to PNG sprites (no dependencies).

From the repository root:
    python3 tools/sprites/make_sprites.py src/main/resources/assets/xaero_exact_selection/textures/gui/sprites
"""
import json, os, random, struct, sys, zlib

HERE = os.path.dirname(os.path.abspath(__file__))
source = open(os.path.join(HERE, 'items.py'), encoding='utf-8').read().replace('from base import pix', '')
space = {}
exec(compile(source, 'items.py', 'exec'), space)
C, ICONS = space['C'], space['I']


def rgba(color, alpha=255):
    return tuple(int(color[i:i + 2], 16) for i in (1, 3, 5)) + (alpha,)


def png(path, rows):
    height, width = len(rows), len(rows[0])
    raw = b''.join(b'\0' + b''.join(bytes(p) for p in row) for row in rows)
    chunk = lambda kind, data: struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'wb') as out:
        out.write(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', width, height, 8, 6, 0, 0, 0))
                  + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))


def icon(name, palette):
    rows = [row.ljust(16, '.')[:16] for row in ICONS[name].split('/')]
    rows += ['.' * 16] * (16 - len(rows))
    return [[palette.get(ch, (0, 0, 0, 0)) for ch in row] for row in rows]


def main(out):
    base = {k: rgba(v) for k, v in C.items()}
    put = lambda name, rows: png(os.path.join(out, 'item', name + '.png'), rows)
    for name in ICONS:
        if name in ('dye', 'banner'):
            continue
        put(name, icon(name, base))
    put('water', icon('lava', {**base, 'O': rgba(C['U']), 'o': rgba(C['u'])}))
    put('eyeoff', icon('eye', {**base, 'c': rgba('#4A4A4A'), 'e': rgba('#6A6A6A'), 'E': rgba('#8E8E8E'), 'C': rgba('#B5B5B5')}))
    # Two layers: the first takes the color as a tint, the second lies over it as it is.
    put('dye', icon('dye', {'q': rgba('#FFFFFF'), 'Q': rgba('#FFFFFF'), 'z': rgba('#ADADAD')}))
    put('dye_over', icon('dye', {'k': base['k'], 'Q': (255, 255, 255, 115)}))
    put('banner', icon('banner', {'R': rgba('#FFFFFF'), 'r': rgba('#B3B3B3')}))
    put('banner_over', icon('banner', {**{k: v for k, v in base.items() if k not in 'Rr'}, 'w': base['k']}))

    # The button of the tool that is off is grey; the mod's icon is the same picture, 16 times larger.
    tool = icon('tool', base)
    put('tool_off', [[(round((.3 * r + .59 * g + .11 * b) * .72),) * 3 + (a,) for r, g, b, a in row] for row in tool])
    png(os.path.join(out, '..', '..', '..', 'icon.png'), [[p for p in row for _ in range(16)] for row in tool for _ in range(16)])

    size, last = 24, 23
    clear, edge = (0, 0, 0, 0), rgba('#08080A')
    light, dark, body = rgba('#55555F'), rgba('#15151A'), rgba('#2B2B31')
    grain, dice = [[body] * 16 for _ in range(16)], random.Random(7)
    for _ in range(13):
        x, y, n = dice.randrange(16), dice.randrange(16), dice.choice((1, 2, 3))
        color = rgba(dice.choice(('#303037', '#26262B')))
        for i in range(n):
            if x + i < 16:
                grain[y][x + i] = color
    rows = []
    for y in range(size):
        row = []
        for x in range(size):
            cx, cy = min(x, last - x), min(y, last - y)
            if cx + cy < 2 and not (cx == 1 and cy == 1):
                row.append(clear)
            elif cx == 0 or cy == 0 or (cx == 1 and cy == 1):
                row.append(edge)
            elif x < 3 or y < 3:
                row.append(light)
            elif x > last - 3 or y > last - 3:
                row.append(dark)
            else:
                row.append(grain[(y - 4) % 16][(x - 4) % 16])
        rows.append(row)
    png(os.path.join(out, 'window.png'), rows)
    with open(os.path.join(out, 'window.png.mcmeta'), 'w', encoding='utf-8') as meta:
        json.dump({'gui': {'scaling': {'type': 'nine_slice', 'width': size, 'height': size, 'border': 4}}}, meta, indent=2)
        meta.write('\n')


main(sys.argv[1])
