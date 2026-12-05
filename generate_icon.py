#!/usr/bin/env python3
"""Generate Player Trade's mod menu icon: two players, Steve and Alex, turned
toward each other, each holding out what they are offering, an emerald from
one and a diamond from the other, and over the pair a green check: both have
accepted, so the trade goes through.

The players are vanilla's player model drawn in the three-quarter view of an
inventory block, two screen pixels to a texel, cut from the default Steve and
Alex skins by the model's own UVs; the reaching arm is the model's own arm
swung forward at the shoulder. The emerald and diamond are vanilla's item
sprites at the same scale, the check vanilla's own checkmark sprite, each
with a dark rim so it holds against the sky at 32px.

Pure stdlib PNG reader and writer (zlib + struct) so it runs without Pillow,
the same script generated art approach as the rest of the suite.
Deterministic: re-running produces identical bytes.

Usage: python3 generate_icon.py [path/to/minecraft.jar]
"""

import glob
import math
import os
import struct
import sys
import zipfile
import zlib


HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "src/main/resources/assets/player-trade/icon.png")

_JAR = None


def minecraft_version():
    """The version this mod targets, so the icon is cut from the same jar the
    mod is built against rather than whatever happens to be cached."""
    path = os.path.join(HERE, "gradle.properties")
    if not os.path.exists(path):
        return None
    for line in open(path):
        key, sep, value = line.partition("=")
        if sep and key.strip() == "minecraft_version":
            return value.strip()
    return None


def find_jar():
    """Loom caches the remapped Minecraft jars after a build; that is where the
    vanilla art comes from. Override with an argument or $MINECRAFT_JAR."""
    global _JAR
    if _JAR:
        return _JAR
    if len(sys.argv) > 1:
        _JAR = sys.argv[1]
        return _JAR
    if os.environ.get("MINECRAFT_JAR"):
        _JAR = os.environ["MINECRAFT_JAR"]
        return _JAR
    cache = os.path.expanduser("~/.gradle/caches/fabric-loom")
    names = ("minecraft-merged.jar", "minecraft-client.jar")
    found = []
    version = minecraft_version()
    if version:
        for name in names:
            found += glob.glob(os.path.join(cache, version, name))
    if not found:
        for name in names:
            found += glob.glob(os.path.join(cache, "*", name))
    if not found:
        sys.exit("no cached Minecraft jar found: build the mod once, "
                 "or pass a jar path as the first argument")
    _JAR = max(found, key=os.path.getmtime)
    return _JAR


def vanilla(name):
    """Read assets/minecraft/textures/<name> out of the vanilla jar."""
    with zipfile.ZipFile(find_jar()) as jar:
        return decode_png(jar.read("assets/minecraft/textures/" + name))


def decode_png(data):
    """Minimal PNG reader: no interlacing, every colour type and bit depth
    vanilla actually ships. Returns rows of RGBA tuples."""
    pos = 8
    idat = b""
    width = height = depth = ctype = None
    palette = trns = None
    while pos < len(data):
        (length,) = struct.unpack(">I", data[pos:pos + 4])
        tag = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if tag == b"IHDR":
            width, height, depth, ctype, _, _, interlace = struct.unpack(">IIBBBBB", body)
            assert interlace == 0, "interlaced PNG not supported"
        elif tag == b"PLTE":
            palette = body
        elif tag == b"tRNS":
            trns = body
        elif tag == b"IDAT":
            idat += body
        elif tag == b"IEND":
            break

    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ctype]
    stride = (width * channels * depth + 7) // 8
    step = max(1, (channels * depth) // 8)
    raw = zlib.decompress(idat)
    out = bytearray(stride * height)
    prev = bytearray(stride)
    p = 0
    for y in range(height):
        filt = raw[p]
        p += 1
        line = bytearray(raw[p:p + stride])
        p += stride
        if filt == 1:
            for i in range(step, stride):
                line[i] = (line[i] + line[i - step]) & 0xFF
        elif filt == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 0xFF
        elif filt == 3:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                line[i] = (line[i] + ((a + prev[i]) >> 1)) & 0xFF
        elif filt == 4:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                b = prev[i]
                c = prev[i - step] if i >= step else 0
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[i] = (line[i] + pr) & 0xFF
        out[y * stride:(y + 1) * stride] = line
        prev = line

    pixels = []
    if depth < 8:
        per = 8 // depth
        mask = (1 << depth) - 1
        for y in range(height):
            base = y * stride
            row = []
            for x in range(width):
                i = x * channels
                value = (out[base + i // per] >> (8 - depth * (i % per + 1))) & mask
                if ctype == 3:
                    r, g, b = palette[value * 3:value * 3 + 3]
                    a = trns[value] if trns and value < len(trns) else 255
                    row.append((r, g, b, a))
                else:
                    v = value * 255 // mask
                    row.append((v, v, v, 255))
            pixels.append(row)
        return pixels

    for y in range(height):
        base = y * stride
        row = []
        for x in range(width):
            i = base + x * channels
            if ctype == 6:
                row.append(tuple(out[i:i + 4]))
            elif ctype == 2:
                row.append((out[i], out[i + 1], out[i + 2], 255))
            elif ctype == 4:
                row.append((out[i], out[i], out[i], out[i + 1]))
            elif ctype == 0:
                row.append((out[i], out[i], out[i], 255))
            else:
                r, g, b = palette[out[i] * 3:out[i] * 3 + 3]
                a = trns[out[i]] if trns and out[i] < len(trns) else 255
                row.append((r, g, b, a))
        pixels.append(row)
    return pixels


def write_png(path, pixels):
    """pixels: rows of RGBA tuples."""
    height = len(pixels)
    width = len(pixels[0])
    raw = b"".join(b"\x00" + b"".join(bytes(px) for px in row) for row in pixels)

    def chunk(tag, body):
        c = tag + body
        return struct.pack(">I", len(body)) + c + struct.pack(">I", zlib.crc32(c))

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
           + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)
    print("wrote %s (%dx%d)" % (path, width, height))


SIZE = 128
SCALE = 2
BG = (0x8E, 0xB4, 0xEC, 0xFF)
RIM = (0x10, 0x10, 0x14, 0xFF)
TOP, LEFT, RIGHT = 1.0, 0.82, 0.62


def shade(px, f):
    return (min(255, int(px[0] * f)), min(255, int(px[1] * f)),
            min(255, int(px[2] * f)), px[3])


def add(a, b):
    return (a[0] + b[0], a[1] + b[1], a[2] + b[2])


def sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


class Scene:
    """The isometric view of a Minecraft inventory block: x runs down to the
    right, z down to the left, y up, SCALE screen pixels to a texel. Faces
    are textured parallelograms, so a lid can swing open; a depth buffer
    sorts what hides what."""

    def __init__(self, ox, oy):
        self.ox, self.oy = ox, oy
        self.px = [[BG] * SIZE for _ in range(SIZE)]
        self.depth = [[None] * SIZE for _ in range(SIZE)]

    def proj(self, p):
        x, y, z = p
        return ((x - z) * SCALE + self.ox, ((x + z) / 2 - y) * SCALE + self.oy)

    def quad(self, o, u, v, tex, rect, light):
        """The face o + a*u + b*v for a, b in [0, 1); rect = (u0, v0, w, h)
        is its texture region, a running along w and b down h."""
        p0 = self.proj(o)
        pu = self.proj(add(o, u))
        pv = self.proj(add(o, v))
        ux, uy = pu[0] - p0[0], pu[1] - p0[1]
        vx, vy = pv[0] - p0[0], pv[1] - p0[1]
        det = ux * vy - uy * vx
        if abs(det) < 1e-9:
            return
        d0, du, dv = sum(o), sum(u), sum(v)
        xs = (p0[0], pu[0], pv[0], pu[0] + vx)
        ys = (p0[1], pu[1], pv[1], pu[1] + vy)
        u0, v0, w, h = rect
        for sy in range(max(0, math.floor(min(ys))), min(SIZE, math.ceil(max(ys)) + 1)):
            for sx in range(max(0, math.floor(min(xs))), min(SIZE, math.ceil(max(xs)) + 1)):
                X, Y = sx + 0.5 - p0[0], sy + 0.5 - p0[1]
                a = (X * vy - Y * vx) / det
                b = (ux * Y - uy * X) / det
                if not (0 <= a < 1 and 0 <= b < 1):
                    continue
                c = tex[v0 + min(h - 1, int(b * h))][u0 + min(w - 1, int(a * w))]
                if c[3] < 128:
                    continue
                d = d0 + a * du + b * dv
                if self.depth[sy][sx] is None or d >= self.depth[sy][sx] - 1e-6:
                    self.depth[sy][sx] = d
                    self.px[sy][sx] = shade(c, light)

    def bounds(self):
        cells = [(x, y) for y in range(SIZE) for x in range(SIZE)
                 if self.depth[y][x] is not None]
        xs = [c[0] for c in cells]
        ys = [c[1] for c in cells]
        return min(xs), min(ys), max(xs), max(ys)

    def rimmed(self):
        """A dark rim round everything drawn, so it holds at 32px."""
        out = [row[:] for row in self.px]
        for y in range(SIZE):
            for x in range(SIZE):
                if self.depth[y][x] is None and any(
                        0 <= y + dy < SIZE and 0 <= x + dx < SIZE
                        and self.depth[y + dy][x + dx] is not None
                        for dy, dx in ((-1, 0), (1, 0), (0, -1), (0, 1))):
                    out[y][x] = RIM
        return out


def turn(at, yaw, pitch=0.0, pivot=(0, 0, 0)):
    """Model space to world space: first swing by pitch degrees about the
    model's x axis through pivot (an arm lifting forward is negative), then
    turn by yaw degrees about the vertical (0 faces +z), then stand at at."""
    c, s = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    cp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))

    def to_world(p):
        x, y, z = p
        y, z = y - pivot[1], z - pivot[2]
        y, z = y * cp - z * sp + pivot[1], y * sp + z * cp + pivot[2]
        return (x * c + z * s + at[0], y + at[1], -x * s + z * c + at[2])
    return to_world


def cuboid(sc, to_world, lo, dims, tex, uv):
    """One of the model's boxes in Minecraft's cube layout: uv is the corner
    of its net, dims (w, h, d), lo its low corner, front toward +z. Each face
    is lit by where it ends up facing, like an inventory block."""
    U, V = uv
    w, h, d = dims
    x0, y0, z0 = lo
    x1, y1, z1 = x0 + w, y0 + h, z0 + d
    faces = (
        ((x0, y1, z0), (x1, y1, z0), (x0, y1, z1), (U + d, V, w, d)),              # top
        ((x0, y1, z1), (x1, y1, z1), (x0, y0, z1), (U + d, V + d, w, h)),          # front
        ((x0, y1, z0), (x0, y1, z1), (x0, y0, z0), (U, V + d, d, h)),              # right
        ((x1, y1, z1), (x1, y1, z0), (x1, y0, z1), (U + d + w, V + d, d, h)),      # left
        ((x1, y1, z0), (x0, y1, z0), (x1, y0, z0), (U + 2 * d + w, V + d, w, h)),  # back
        ((x0, y0, z1), (x1, y0, z1), (x0, y0, z0), (U + d + w, V, w, d)),          # bottom
    )
    for o, pu, pv, rect in faces:
        a = to_world(o)
        u, v = sub(to_world(pu), a), sub(to_world(pv), a)
        n = (v[1] * u[2] - v[2] * u[1], v[2] * u[0] - v[0] * u[2], v[0] * u[1] - v[1] * u[0])
        size = math.sqrt(n[0] ** 2 + n[1] ** 2 + n[2] ** 2)
        nx, ny, nz = (k / size for k in n)
        light = 1.0 if ny > 0.7 else 0.5 if ny < -0.7 else 0.72 + 0.1 * (nz - nx)
        sc.quad(a, u, v, tex, rect, light)


def player(sc, skin, at, yaw, right_arm=0.0, left_arm=0.0):
    """Vanilla's player model standing at at; each arm swings forward by its
    pitch about the shoulder, as the model's own arms do."""
    to_world = turn(at, yaw)
    cuboid(sc, to_world, (-4, 0, -2), (4, 12, 4), skin, (0, 16))     # right leg
    cuboid(sc, to_world, (0, 0, -2), (4, 12, 4), skin, (16, 48))     # left leg
    cuboid(sc, to_world, (-4, 12, -2), (8, 12, 4), skin, (16, 16))   # body
    cuboid(sc, turn(at, yaw, right_arm, (-6, 22, 0)), (-8, 12, -2), (4, 12, 4), skin, (40, 16))
    cuboid(sc, turn(at, yaw, left_arm, (6, 22, 0)), (4, 12, -2), (4, 12, 4), skin, (32, 48))
    cuboid(sc, to_world, (-4, 24, -4), (8, 8, 8), skin, (0, 0))      # head


def sprite_at(px, sprite, x0, y0, k):
    """A flat sprite at k pixels to its pixel, with a one pixel dark rim."""
    cells = set()
    for y, row in enumerate(sprite):
        for x, c in enumerate(row):
            if c[3] >= 128:
                for yy in range(k):
                    for xx in range(k):
                        cells.add((x0 + x * k + xx, y0 + y * k + yy))
    for x, y in cells:
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            if (x + dx, y + dy) not in cells and 0 <= x + dx < SIZE and 0 <= y + dy < SIZE:
                px[y + dy][x + dx] = RIM
    for y, row in enumerate(sprite):
        for x, c in enumerate(row):
            if c[3] >= 128:
                for yy in range(k):
                    for xx in range(k):
                        px[y0 + y * k + yy][x0 + x * k + xx] = c[:3] + (255,)


def build_icon():
    sc = Scene(64, 132)
    # Steve on the left faces +x, Alex on the right faces +z: both turned in
    # toward each other, the inner arm of each reaching across.
    player(sc, vanilla("entity/player/wide/steve.png"), (-17, 0, 3), 90, left_arm=-70)
    player(sc, vanilla("entity/player/wide/alex.png"), (3, 0, -17), 0, right_arm=-70)
    px = sc.rimmed()
    sprite_at(px, vanilla("item/emerald.png"), 30, 72, SCALE)
    sprite_at(px, vanilla("item/diamond.png"), 66, 72, SCALE)
    sprite_at(px, vanilla("gui/sprites/icon/checkmark.png"), 46, 8, 4)
    return px


if __name__ == "__main__":
    icon = build_icon()
    assert len(icon) == SIZE and len(icon[0]) == SIZE, "mod menu icons are 128x128"
    write_png(OUT, icon)
