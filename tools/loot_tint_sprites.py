"""Loot Tint tooltip sprites (rarity frames, ported from the Backrooms mod's design) recoloured from vanilla's tooltip
sprites. Writes src/main/resources/assets/little_chemistry/textures/gui/sprites/tooltip/rarity_<tier>_{background,frame}
.png (+ .mcmeta). Usage: python3 tools/loot_tint_sprites.py [minecraft-client.jar]"""
import io, os, sys, zipfile
from PIL import Image

TIERS = {'uncommon': (0x5E, 0xD8, 0x4E), 'rare': (0x45, 0x9C, 0xFF), 'epic': (0xB2, 0x5B, 0xFF),
         'legendary': (0xFF, 0x9B, 0x1C), 'mythical': (0xFF, 0x36, 0x6A)}
JAR = sys.argv[1] if len(sys.argv) > 1 else os.path.expanduser('~/.gradle/caches/fabric-loom/26.3/minecraft-client.jar')
SRC = 'assets/minecraft/textures/gui/sprites/tooltip/'
DST = os.path.join(os.path.dirname(__file__), '..', 'src/main/resources/assets/little_chemistry/textures/gui/sprites/tooltip')


def mul(c, k): return tuple(min(255, int(v * k)) for v in c)
def lerp(a, b, t): return tuple(int(round(x + (y - x) * t)) for x, y in zip(a, b))


with zipfile.ZipFile(JAR) as jar:
    bg = Image.open(io.BytesIO(jar.read(SRC + 'background.png'))).convert('RGBA')
    fr = Image.open(io.BytesIO(jar.read(SRC + 'frame.png'))).convert('RGBA')
    meta = {part: jar.read(SRC + part + '.png.mcmeta') for part in ('background', 'frame')}
os.makedirs(DST, exist_ok=True)
for i, (name, c) in enumerate(TIERS.items(), start=1):
    b = bg.copy(); p = b.load()
    for y in range(b.height):
        for x in range(b.width):
            if p[x, y][3]: p[x, y] = (14, 12, 12, 242)
    b.save(f'{DST}/rarity_{name}_background.png')
    f = fr.copy(); q = f.load()
    for y in range(f.height):
        for x in range(f.width):
            if q[x, y][3]: q[x, y] = lerp(c, mul(c, 0.35), (y - 9) / 81) + (230,)
    if i >= 4:  # corner studs for legendary and mythical
        for x, y in [(9, 9), (90, 9), (9, 90), (90, 90)]: q[x, y] = mul(c, 1.25) + (255,)
    f.save(f'{DST}/rarity_{name}_frame.png')
    for part in ('background', 'frame'):
        with open(f'{DST}/rarity_{name}_{part}.png.mcmeta', 'wb') as out: out.write(meta[part])
print('ok')
