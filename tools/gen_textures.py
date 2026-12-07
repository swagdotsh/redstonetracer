"""Draws every Redstone Tracer texture as 16x16 pixel art, plus blinking status-LED variants and the block
models/blockstates that use them. Run from the project root:  python3 tools/gen_textures.py
Each device front comes in three animated versions, one per status:
  booting  - orange, fast blink
  offline  - red, slow blink
  online   - green, flickering like network activity
"""
import json
import math
import os
import struct
import zlib

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "redstonetracer")
TEX = os.path.join(ROOT, "textures")
CLEAR = (0, 0, 0, 0)

def write_png(path, rows):
    raw = b"".join(b"\x00" + b"".join(bytes(p) for p in row) for row in rows)

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)

    header = struct.pack(">IIBBBBB", len(rows[0]), len(rows), 8, 6, 0, 0, 0)
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)

def grid(color):
    return [[color] * 16 for _ in range(16)]

def border(g, color):
    for i in range(16):
        g[0][i] = g[15][i] = g[i][0] = g[i][15] = color

STATUS = {
    "booting": ([1, 0], 4, (255, 150, 20, 255)),
    "offline": ([1, 0], 10, (235, 45, 40, 255)),
    "online": ([1, 1, 1, 0, 1, 1, 0, 1], 2, (70, 235, 90, 255)),
}
LED_OFF = (45, 40, 38, 255)

def write_status_fronts(name, base, led_pixels):
    for status, (pattern, frametime, color) in STATUS.items():
        frames = []
        for on in pattern:
            frame = [row[:] for row in base]
            for (x, y) in led_pixels:
                frame[y][x] = color if on else LED_OFF
            frames.extend(frame)
        path = os.path.join(TEX, "block", f"{name}_front_{status}.png")
        write_png(path, frames)
        with open(path + ".mcmeta", "w") as f:
            json.dump({"animation": {"frametime": frametime}}, f, indent=2)

def write_models(name, base_model):
    models = os.path.join(ROOT, "models", "block")
    os.makedirs(models, exist_ok=True)
    base_model["textures"]["front"] = f"redstonetracer:block/{name}_front_online"
    with open(os.path.join(models, f"{name}.json"), "w") as f:
        json.dump(base_model, f, indent=2)
    for status in STATUS:
        with open(os.path.join(models, f"{name}_{status}.json"), "w") as f:
            json.dump({"parent": f"redstonetracer:block/{name}",
                       "textures": {"front": f"redstonetracer:block/{name}_front_{status}"}}, f, indent=2)

    rotations = {"north": 0, "east": 90, "south": 180, "west": 270}
    variants = {}
    for facing, y in rotations.items():
        for status in STATUS:
            v = {"model": f"redstonetracer:block/{name}_{status}"}
            if y:
                v["y"] = y
            variants[f"facing={facing},status={status}"] = v
    with open(os.path.join(ROOT, "blockstates", f"{name}.json"), "w") as f:
        json.dump({"variants": variants}, f, indent=2)

def slim_model(name, height):
    side = {"uv": [0, 0, 16, height], "texture": "#side"}
    return {
        "parent": "minecraft:block/block",
        "textures": {"particle": f"redstonetracer:block/{name}_top", "front": "", "side": f"redstonetracer:block/{name}_side",
                     "top": f"redstonetracer:block/{name}_top"},
        "elements": [{"from": [0, 0, 0], "to": [16, height, 16], "faces": {
            "north": {"uv": [0, 0, 16, height], "texture": "#front"},
            "south": dict(side), "east": dict(side), "west": dict(side),
            "up": {"uv": [0, 0, 16, 16], "texture": "#top"},
            "down": {"uv": [0, 0, 16, 16], "texture": "#top", "cullface": "down"}}}],
    }

def cube_model(name):
    return {"parent": "minecraft:block/orientable",
            "textures": {"front": "", "side": f"redstonetracer:block/{name}_side", "top": f"redstonetracer:block/{name}_top"}}

def pc():
    case, edge, dark = (196, 192, 180, 255), (150, 146, 136, 255), (60, 60, 64, 255)
    screen, glow, text, vent = (16, 32, 64, 255), (70, 140, 220, 255), (120, 220, 140, 255), (110, 106, 98, 255)
    f = grid(case)
    border(f, edge)
    for y in range(2, 11):
        for x in range(2, 14):
            f[y][x] = dark
    for y in range(3, 10):
        for x in range(3, 13):
            f[y][x] = screen
    for x in range(4, 7):
        f[4][x] = text
    f[4][7] = glow
    for x in range(4, 10):
        f[6][x] = text
    for x in range(4, 6):
        f[8][x] = text
    for x in range(3, 10):
        f[12][x] = dark
    write_status_fronts("pc", f, [(12, 13), (13, 13)])
    s = grid(case)
    border(s, edge)
    for y in (4, 6, 8, 10):
        for x in range(4, 12):
            s[y][x] = vent
    write_png(os.path.join(TEX, "block", "pc_side.png"), s)
    t = grid(case)
    border(t, edge)
    for y in range(3, 13, 3):
        for x in range(3, 13):
            t[y][x] = vent
    write_png(os.path.join(TEX, "block", "pc_top.png"), t)
    write_models("pc", cube_model("pc"))

def switch():
    body, edge, port, vent, logo, port_led = (70, 74, 82, 255), (50, 53, 60, 255), (18, 18, 20, 255), (58, 61, 68, 255), (80, 150, 220, 255), (55, 70, 58, 255)
    f = grid(body)
    for x in range(16):
        f[0][x] = edge
        f[5][x] = edge
    for c in range(12):
        f[2][2 + c] = port
        f[4][2 + c] = port
        if c % 2 == 0:
            f[1][2 + c] = port_led
    f[3][0] = logo
    gig = (40, 60, 92, 255)
    f[2][14] = f[4][14] = port
    f[1][14] = f[3][14] = gig
    write_status_fronts("switch", f, [(15, 1), (15, 2)])
    s = grid(body)
    for x in range(16):
        s[0][x] = edge
        s[5][x] = edge
    for x in range(3, 13, 2):
        s[2][x] = vent
        s[3][x] = vent
    write_png(os.path.join(TEX, "block", "switch_side.png"), s)
    t = grid(body)
    border(t, edge)
    for y in range(3, 13, 2):
        for x in range(4, 12):
            t[y][x] = vent
    for x in range(2, 5):
        t[13][x] = logo
    write_png(os.path.join(TEX, "block", "switch_top.png"), t)
    write_models("switch", slim_model("switch", 6))

def router():
    body, edge, port, console, vent, silver = (38, 72, 128, 255), (26, 50, 92, 255), (16, 16, 18, 255), (120, 200, 240, 255), (30, 58, 104, 255), (170, 178, 190, 255)
    f = grid(body)
    for x in range(16):
        f[0][x] = edge
        f[7][x] = edge
    for c in (3, 5, 7, 9):
        f[4][c] = port
        f[3][c] = port
    serial, plate = (52, 54, 62, 255), (140, 148, 160, 255)
    for x in range(10, 15):
        f[1][x] = plate
        f[6][x] = plate
    for c in (11, 13):
        for y in range(2, 6):
            f[y][c] = serial
    f[4][15] = console
    f[3][15] = console
    for x in range(1, 3):
        f[5][x] = silver
    write_status_fronts("router", f, [(1, 2), (2, 2)])
    s = grid(body)
    for x in range(16):
        s[0][x] = edge
        s[7][x] = edge
    for x in range(2, 14, 2):
        s[3][x] = vent
        s[4][x] = vent
    write_png(os.path.join(TEX, "block", "router_side.png"), s)
    t = grid(body)
    border(t, edge)
    for y in range(3, 13, 2):
        for x in range(3, 13):
            t[y][x] = vent
    for x in range(2, 6):
        t[13][x] = silver
    write_png(os.path.join(TEX, "block", "router_top.png"), t)
    write_models("router", slim_model("router", 8))

def server():
    body, edge, bay, bay_edge, handle, vent, label = (34, 36, 40, 255), (22, 23, 26, 255), (58, 62, 68, 255), (44, 47, 52, 255), (150, 155, 165, 255), (26, 28, 31, 255), (200, 60, 60, 255)
    f = grid(body)
    border(f, edge)
    for i, y in enumerate((2, 5, 8)):
        for x in range(2, 14):
            f[y][x] = bay_edge
            f[y + 1][x] = bay
        f[y + 1][12] = handle
        f[y + 1][3] = (90, 200, 110, 255)
    for x in range(2, 14):
        f[11][x] = vent
    f[13][2] = label
    f[13][3] = label
    write_status_fronts("server", f, [(12, 13), (13, 13)])
    s = grid(body)
    border(s, edge)
    for y in range(3, 13, 2):
        for x in range(3, 13):
            s[y][x] = vent
    write_png(os.path.join(TEX, "block", "server_side.png"), s)
    t = grid(body)
    border(t, edge)
    for y in range(2, 14, 2):
        for x in range(2, 14):
            t[y][x] = vent
    write_png(os.path.join(TEX, "block", "server_top.png"), t)
    write_models("server", cube_model("server"))

def coil(name, main, dark, plug, pin, dashed=False):
    i = grid(CLEAR)
    for a in range(0, 360, 4):
        for r, col in ((5.0, main), (3.6, dark)):
            x = int(round(7 + r * math.cos(math.radians(a))))
            y = int(round(8 + r * math.sin(math.radians(a))))
            if 0 <= x < 16 and 0 <= y < 16:
                i[y][x] = (240, 240, 240, 255) if dashed and r == 5.0 and (a // 24) % 2 == 0 else col
    for y in range(2, 6):
        i[y][12] = main
    for y in range(0, 3):
        for x in range(11, 15):
            i[y][x] = plug
    for x in range(11, 15):
        i[0][x] = pin
    write_png(os.path.join(TEX, "item", f"{name}.png"), i)

def cable():
    rj45, gold = (210, 225, 235, 255), (200, 160, 60, 255)
    coil("ethernet_cable", (45, 105, 215, 255), (28, 70, 160, 255), rj45, gold)
    coil("crossover_cable", (215, 70, 45, 255), (150, 45, 28, 255), rj45, gold, dashed=True)
    coil("fiber_cable", (255, 140, 26, 255), (190, 95, 10, 255), (60, 120, 220, 255), (235, 235, 235, 255))
    coil("console_cable", (140, 203, 242, 255), (90, 150, 200, 255), (70, 72, 80, 255), (170, 170, 175, 255))
    red, dred, db60 = (176, 30, 40, 255), (120, 18, 26, 255), (60, 62, 70, 255)
    coil("serial_dte_cable", red, dred, db60, (160, 160, 168, 255))
    coil("serial_dce_cable", red, dred, db60, (160, 160, 168, 255))
    dce = os.path.join(TEX, "item", "serial_dce_cable.png")
    i = grid(CLEAR)
    bolt, edge = (255, 214, 40, 255), (190, 130, 0, 255)
    rows = [(9, 12), (8, 11), (7, 10), (6, 9), (5, 8), (4, 11), (7, 10), (6, 9), (5, 8), (4, 7), (3, 6)]
    for y, (a, b) in enumerate(rows, start=2):
        for x in range(a, b):
            i[y][x] = bolt
        i[y][a] = edge
    write_png(os.path.join(TEX, "item", "auto_cable.png"), i)
    items = os.path.join(ROOT, "items")
    models = os.path.join(ROOT, "models", "item")
    os.makedirs(items, exist_ok=True)
    os.makedirs(models, exist_ok=True)
    clock = grid(CLEAR)
    for a in range(0, 360, 6):
        for r, col in ((5.0, red), (3.6, dred)):
            x = int(round(7 + r * math.cos(math.radians(a))))
            y = int(round(8 + r * math.sin(math.radians(a))))
            clock[y][x] = col
    for y in range(2, 6):
        clock[y][12] = red
    for y in range(0, 3):
        for x in range(11, 15):
            clock[y][x] = db60
    for x, y in ((6, 7), (7, 7), (8, 7), (6, 8), (8, 8), (6, 9), (7, 9), (8, 9)):
        clock[y][x] = (245, 245, 245, 255)
    clock[8][7] = (30, 30, 30, 255)
    write_png(dce, clock)
    for name in ("ethernet_cable", "crossover_cable", "fiber_cable", "console_cable", "serial_dce_cable", "serial_dte_cable", "auto_cable"):
        with open(os.path.join(items, f"{name}.json"), "w") as f:
            json.dump({"model": {"type": "minecraft:model", "model": f"redstonetracer:item/{name}"}}, f, indent=2)
        with open(os.path.join(models, f"{name}.json"), "w") as f:
            json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": f"redstonetracer:item/{name}"}}, f, indent=2)

def laptop():
    case, edge, bezel, screen, text, glow = (60, 64, 72, 255), (40, 43, 49, 255), (24, 25, 28, 255), (18, 40, 78, 255), (120, 220, 140, 255), (80, 150, 230, 255)
    f = grid(bezel)
    for y in range(1, 14):
        for x in range(1, 15):
            f[y][x] = screen
    for x in range(3, 7):
        f[3][x] = text
    f[3][7] = glow
    for x in range(3, 11):
        f[5][x] = text
    for x in range(3, 9):
        f[7][x] = (200, 200, 210, 255)
    for x in range(3, 6):
        f[9][x] = text
    write_status_fronts("laptop", f, [(12, 14), (13, 14), (14, 14)])
    k = grid(case)
    border(k, edge)
    for y in range(7, 13):
        for x in range(2, 14):
            k[y][x] = (34, 36, 40, 255) if (x + y) % 2 == 0 else (46, 48, 54, 255)
    for x in range(5, 11):
        for y in range(3, 6):
            k[y][x] = (74, 78, 88, 255)
    write_png(os.path.join(TEX, "block", "laptop_keys.png"), k)
    c = grid(case)
    border(c, edge)
    c[7][7] = c[7][8] = c[8][7] = c[8][8] = (170, 175, 185, 255)
    write_png(os.path.join(TEX, "block", "laptop_case.png"), c)
    model = {
        "parent": "minecraft:block/block",
        "textures": {"particle": "redstonetracer:block/laptop_case", "front": "", "keys": "redstonetracer:block/laptop_keys",
                     "case": "redstonetracer:block/laptop_case"},
        "elements": [
            {"from": [1, 0, 1], "to": [15, 1, 12], "faces": {
                "up": {"uv": [1, 2, 15, 13], "texture": "#keys"},
                "down": {"uv": [1, 1, 15, 12], "texture": "#case", "cullface": "down"},
                "north": {"uv": [1, 15, 15, 16], "texture": "#case"}, "south": {"uv": [1, 15, 15, 16], "texture": "#case"},
                "east": {"uv": [1, 15, 12, 16], "texture": "#case"}, "west": {"uv": [1, 15, 12, 16], "texture": "#case"}}},
            {"from": [1, 0, 12], "to": [15, 10, 13], "faces": {
                "north": {"uv": [1, 3, 15, 16], "texture": "#front"},
                "south": {"uv": [1, 3, 15, 13], "texture": "#case"},
                "up": {"uv": [1, 0, 15, 1], "texture": "#case"},
                "east": {"uv": [0, 6, 1, 16], "texture": "#case"}, "west": {"uv": [0, 6, 1, 16], "texture": "#case"}}},
        ],
    }
    write_models("laptop", model)

def access_point():
    body, edge, logo, antenna = (232, 234, 238, 255), (190, 194, 202, 255), (60, 140, 210, 255), (50, 52, 58, 255)
    f = grid(body)
    for x in range(16):
        f[2][x] = edge
    write_status_fronts("access_point", f, [(5, 1), (6, 1), (9, 1), (10, 1)])
    s = grid(body)
    for x in range(16):
        s[2][x] = edge
    s[1][7] = s[1][8] = (40, 40, 44, 255)
    write_png(os.path.join(TEX, "block", "access_point_side.png"), s)
    t = grid(body)
    border(t, edge)
    for (x, y) in ((7, 6), (8, 6), (6, 7), (9, 7), (7, 8), (8, 8), (5, 5), (10, 5), (7, 10), (8, 10)):
        t[y][x] = logo
    write_png(os.path.join(TEX, "block", "access_point_top.png"), t)
    write_png(os.path.join(TEX, "block", "access_point_antenna.png"), grid(antenna))
    side = lambda: {"uv": [2, 0, 14, 3], "texture": "#side"}
    ant = lambda u: {"uv": [u, 0, u + 1, 9], "texture": "#antenna"}
    model = {
        "parent": "minecraft:block/block",
        "textures": {"particle": "redstonetracer:block/access_point_top", "front": "", "side": "redstonetracer:block/access_point_side",
                     "top": "redstonetracer:block/access_point_top", "antenna": "redstonetracer:block/access_point_antenna"},
        "elements": [
            {"from": [2, 0, 2], "to": [14, 3, 14], "faces": {
                "north": {"uv": [2, 0, 14, 3], "texture": "#front"}, "south": side(), "east": side(), "west": side(),
                "up": {"uv": [2, 2, 14, 14], "texture": "#top"}, "down": {"uv": [2, 2, 14, 14], "texture": "#top", "cullface": "down"}}},
            {"from": [3, 3, 11], "to": [4, 12, 12], "faces": {d: ant(0) for d in ("north", "south", "east", "west", "up")}},
            {"from": [12, 3, 11], "to": [13, 12, 12], "faces": {d: ant(0) for d in ("north", "south", "east", "west", "up")}},
        ],
    }
    write_models("access_point", model)

def cloud():
    sky, sky2, white, shade, port, frame = (90, 160, 230, 255), (110, 178, 240, 255), (248, 250, 252, 255), (210, 222, 236, 255), (20, 22, 26, 255), (60, 120, 190, 255)

    def cloud_face():
        g = grid(sky)
        for y in range(16):
            for x in range(16):
                if (x * 7 + y * 3) % 11 == 0:
                    g[y][x] = sky2
        for (cx, cy, r) in ((5, 8, 3.2), (9, 6, 3.8), (12, 9, 2.6), (8, 9, 3.0)):
            for y in range(16):
                for x in range(16):
                    if (x - cx) ** 2 + (y - cy) ** 2 <= r * r:
                        g[y][x] = white if y < cy + 1 else shade
        return g

    f = cloud_face()
    for x in range(16):
        f[11][x] = frame
        for y in range(12, 16):
            f[y][x] = (40, 80, 140, 255)
    for c in (3, 6, 9, 12):
        f[12][c] = port
        f[13][c] = port
    write_status_fronts("cloud", f, [(14, 14), (15, 14)])
    write_png(os.path.join(TEX, "block", "cloud_side.png"), cloud_face())
    write_png(os.path.join(TEX, "block", "cloud_top.png"), cloud_face())
    write_models("cloud", cube_model("cloud"))

def printer():
    body, edge, dark, panel, lcd, paper = (226, 226, 222, 255), (176, 176, 172, 255), (52, 54, 58, 255), (92, 96, 104, 255), (120, 190, 230, 255), (250, 250, 246, 255)
    f = grid(body)
    for x in range(16):
        f[4][x] = edge
        f[15][x] = edge
    for x in range(3, 13):
        f[7][x] = dark
        f[8][x] = paper
    for x in range(3, 13):
        f[12][x] = edge
    for x in range(9, 13):
        f[10][x] = panel
    f[10][10] = f[10][11] = lcd
    write_status_fronts("printer", f, [(13, 10), (13, 13)])
    s = grid(body)
    for x in range(16):
        s[4][x] = edge
        s[15][x] = edge
    for x in range(1, 15):
        s[12][x] = edge
    for y in range(6, 11, 2):
        for x in range(5, 11):
            s[y][x] = edge
    write_png(os.path.join(TEX, "block", "printer_side.png"), s)
    t = grid(body)
    border(t, edge)
    for x in range(3, 13):
        for y in range(9, 13):
            t[y][x] = dark
    for x in range(4, 12):
        t[10][x] = paper
    for x in range(10, 14):
        t[3][x] = panel
    write_png(os.path.join(TEX, "block", "printer_top.png"), t)
    write_png(os.path.join(TEX, "block", "printer_paper.png"), grid(paper))
    model = {
        "parent": "minecraft:block/block",
        "textures": {"particle": "redstonetracer:block/printer_side", "front": "", "side": "redstonetracer:block/printer_side",
                     "top": "redstonetracer:block/printer_top", "paper": "redstonetracer:block/printer_paper"},
        "elements": [
            {"from": [1, 0, 2], "to": [15, 12, 14], "faces": {
                "north": {"uv": [1, 4, 15, 16], "texture": "#front"},
                "south": {"uv": [1, 4, 15, 16], "texture": "#side"},
                "east": {"uv": [2, 4, 14, 16], "texture": "#side"}, "west": {"uv": [2, 4, 14, 16], "texture": "#side"},
                "up": {"uv": [1, 2, 15, 14], "texture": "#top"},
                "down": {"uv": [1, 2, 15, 14], "texture": "#side", "cullface": "down"}}},
            {"from": [4, 12, 10], "to": [12, 15, 11], "faces": {
                "north": {"uv": [0, 0, 8, 3], "texture": "#paper"}, "south": {"uv": [0, 0, 8, 3], "texture": "#paper"},
                "east": {"uv": [0, 0, 1, 3], "texture": "#paper"}, "west": {"uv": [0, 0, 1, 3], "texture": "#paper"},
                "up": {"uv": [0, 0, 8, 1], "texture": "#paper"}}},
            {"from": [3, 7, 0], "to": [13, 8, 2], "faces": {
                "north": {"uv": [3, 0, 13, 1], "texture": "#side"}, "up": {"uv": [3, 0, 13, 2], "texture": "#paper"},
                "down": {"uv": [3, 0, 13, 2], "texture": "#side"},
                "east": {"uv": [0, 0, 2, 1], "texture": "#side"}, "west": {"uv": [0, 0, 2, 1], "texture": "#side"}}},
        ],
    }
    write_models("printer", model)

def ip_phone():
    body, edge, key, handset, lcd, lcd_text = (44, 46, 52, 255), (30, 32, 36, 255), (150, 154, 162, 255), (30, 31, 34, 255), (150, 200, 160, 255), (40, 70, 48, 255)
    f = grid(body)
    for y in range(9, 13):
        for x in range(7, 12):
            f[y][x] = lcd
    f[10][8] = f[10][9] = f[10][10] = lcd_text
    f[11][8] = lcd_text
    write_status_fronts("ip_phone", f, [(12, 9), (12, 10)])
    k = grid(body)
    border(k, edge)
    for y in (4, 6, 8):
        for x in (8, 10, 12):
            k[y][x] = key
    k[5][7] = k[5][13] = (90, 170, 90, 255)
    k[7][7] = (200, 70, 60, 255)
    write_png(os.path.join(TEX, "block", "ip_phone_keys.png"), k)
    write_png(os.path.join(TEX, "block", "ip_phone_handset.png"), grid(handset))
    model = {
        "parent": "minecraft:block/block",
        "textures": {"particle": "redstonetracer:block/ip_phone_keys", "front": "", "keys": "redstonetracer:block/ip_phone_keys",
                     "handset": "redstonetracer:block/ip_phone_handset"},
        "elements": [
            {"from": [3, 0, 3], "to": [13, 2, 13], "faces": {
                "up": {"uv": [3, 3, 13, 13], "texture": "#keys"},
                "down": {"uv": [3, 3, 13, 13], "texture": "#keys", "cullface": "down"},
                "north": {"uv": [3, 0, 13, 2], "texture": "#handset"}, "south": {"uv": [3, 0, 13, 2], "texture": "#handset"},
                "east": {"uv": [3, 0, 13, 2], "texture": "#handset"}, "west": {"uv": [3, 0, 13, 2], "texture": "#handset"}}},
            {"from": [7, 2, 9], "to": [12, 4, 12], "faces": {
                "up": {"uv": [7, 9, 12, 12], "texture": "#front"},
                "north": {"uv": [7, 12, 12, 14], "texture": "#keys"}, "south": {"uv": [7, 12, 12, 14], "texture": "#keys"},
                "east": {"uv": [0, 0, 3, 2], "texture": "#keys"}, "west": {"uv": [0, 0, 3, 2], "texture": "#keys"}}},
            {"from": [3.5, 2, 4], "to": [6, 4, 12], "faces": {
                "up": {"uv": [0, 0, 3, 8], "texture": "#handset"}, "north": {"uv": [0, 0, 3, 2], "texture": "#handset"},
                "south": {"uv": [0, 0, 3, 2], "texture": "#handset"},
                "east": {"uv": [0, 0, 8, 2], "texture": "#handset"}, "west": {"uv": [0, 0, 8, 2], "texture": "#handset"}}},
        ],
    }
    write_models("ip_phone", model)

def lab_board():
    wood, wood_dark, board, chalk, box_off, tick = (150, 108, 64, 255), (112, 78, 44, 255), (38, 74, 52, 255), (220, 226, 214, 255), (120, 140, 126, 255), (90, 230, 100, 255)
    cross = (230, 80, 70, 255)

    def front(done):
        f = grid(board)
        for i in range(16):
            f[0][i] = f[15][i] = f[i][0] = f[i][15] = wood
            f[1][i] = f[14][i] = f[i][1] = f[i][14] = wood_dark if i not in (0, 15) else wood
        for i in range(2, 14):
            f[2][i] = f[13][i] = f[i][2] = f[i][13] = board
        for x in range(4, 12):
            f[3][x] = chalk
        for n, y in enumerate((5, 8, 11)):
            mark = tick if done or n == 0 else (cross if n == 2 else box_off)
            f[y][3] = f[y][4] = f[y + 1][3] = f[y + 1][4] = mark
            for x in range(6, 12 - n):
                f[y][x] = chalk
        return f

    write_png(os.path.join(TEX, "block", "lab_board_front.png"), front(False))
    write_png(os.path.join(TEX, "block", "lab_board_front_complete.png"), front(True))
    side = grid(wood)
    border(side, wood_dark)
    for y in (4, 8, 12):
        for x in range(1, 15):
            side[y][x] = wood_dark
    write_png(os.path.join(TEX, "block", "lab_board_side.png"), side)
    top = grid(wood)
    border(top, wood_dark)
    for x in range(3, 13):
        top[7][x] = (200, 200, 200, 255)
        top[8][x] = (60, 90, 200, 255)
    write_png(os.path.join(TEX, "block", "lab_board_top.png"), top)

    models = os.path.join(ROOT, "models", "block")
    base = cube_model("lab_board")
    base["textures"]["front"] = "redstonetracer:block/lab_board_front"
    with open(os.path.join(models, "lab_board.json"), "w") as f:
        json.dump(base, f, indent=2)
    with open(os.path.join(models, "lab_board_complete.json"), "w") as f:
        json.dump({"parent": "redstonetracer:block/lab_board",
                   "textures": {"front": "redstonetracer:block/lab_board_front_complete"}}, f, indent=2)
    variants = {}
    for facing, y in {"north": 0, "east": 90, "south": 180, "west": 270}.items():
        for done in ("false", "true"):
            v = {"model": "redstonetracer:block/lab_board" + ("_complete" if done == "true" else "")}
            if y:
                v["y"] = y
            variants[f"complete={done},facing={facing}"] = v
    with open(os.path.join(ROOT, "blockstates", "lab_board.json"), "w") as f:
        json.dump({"variants": variants}, f, indent=2)

def item_models():
    items = os.path.join(ROOT, "items")
    os.makedirs(items, exist_ok=True)
    for name in ("pc", "switch", "router", "server", "laptop", "access_point", "cloud", "printer", "ip_phone", "lab_board"):
        with open(os.path.join(items, f"{name}.json"), "w") as f:
            json.dump({"model": {"type": "minecraft:model", "model": f"redstonetracer:block/{name}"}}, f, indent=2)

if __name__ == "__main__":
    pc()
    switch()
    router()
    server()
    cable()
    laptop()
    access_point()
    cloud()
    printer()
    ip_phone()
    lab_board()
    item_models()
    for old in ("pc_front.png", "switch_front.png", "router_front.png"):
        path = os.path.join(TEX, "block", old)
        if os.path.exists(path):
            os.remove(path)
    print("Textures, models and blockstates written to", os.path.normpath(ROOT))
