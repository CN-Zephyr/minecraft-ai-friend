"""Deterministic Stage A/B texture and 3D model generator for QidengSky Spire assets."""
from __future__ import annotations

import argparse
import json
from pathlib import Path

from generate_icons import COMMON_OUTLINES, encode_png, merge_palette, render_grid, rgba

CLOUD_DIR = Path(__file__).resolve().parents[1]
BOSS_DIR = CLOUD_DIR / "art/boss"
SPIRE_DIR = CLOUD_DIR / "art/spire"
MODEL_DIR = CLOUD_DIR / "art/spire_models"

SPIRE_FLAT_FILES = ("cloak_midnight_star",)
SPIRE_3D_MODELS = (
    ("f1_axe", "boss/f1_axe"),
    ("f1_shield", "boss/f1_shield"),
    ("f1_nodachi", "boss/f1_nodachi"),
    ("f1_helm", "boss/f1_helm"),
    ("f1_pauldrons", "boss/f1_pauldrons"),
    ("f1_aura_ring", "boss/f1_aura_ring"),
    ("crystal_heal", "spire/crystal_heal"),
    ("crystal_antidote", "spire/crystal_antidote"),
    ("crystal_teleport", "spire/crystal_teleport"),
    ("wisp_core", "spire/wisp_core"),
    ("warden_crest", "spire/warden_crest"),
    ("boar_head", "spire/boar_head"),
    ("nepenthes_bloom", "spire/nepenthes_bloom"),
    ("anneal_blade", "spire/anneal_blade"),
    ("coat_midnight_cape", "spire/coat_midnight_cape"),
)
BOSS_SKINS = ("f1_cobalt_lord",)
ALLOWED_ANGLES = (-45, -22.5, 0, 22.5, 45)


def _rect(buf: bytearray, w: int, x0: int, y0: int, rw: int, rh: int, color: tuple[int, int, int, int]) -> None:
    for y in range(y0, y0 + rh):
        for x in range(x0, x0 + rw):
            off = (y * w + x) * 4
            buf[off : off + 4] = bytes(color)


def _px(buf: bytearray, w: int, x: int, y: int, color: tuple[int, int, int, int]) -> None:
    off = (y * w + x) * 4
    buf[off : off + 4] = bytes(color)


def build_boss_skin_f1() -> bytes:
    """Build deterministic 64x64 Minecraft wide-model skin tuned to deep cobalt and satin brass."""
    w = h = 64
    buf = bytearray(w * h * 4)

    plate_dark = rgba("#162038")
    plate_mid = rgba("#243359")
    plate_hi = rgba("#3C548A")
    steel_edge = rgba("#9AB4D6")
    brass_gold = rgba("#C99A49")
    brass_dark = rgba("#7E5B24")
    crimson = rgba("#D93B4E")
    crimson_glow = rgba("#FF8C96")
    under_suit = rgba("#101420")
    mail_dark = rgba("#1A2030")
    mail_light = rgba("#283148")
    leather = rgba("#3B2820")
    cape_dark = rgba("#260B15")
    cape_mid = rgba("#451626")

    def paint_box(ox: int, oy: int, bw: int, bh: int, bd: int, base: tuple, hi: tuple, edge: tuple) -> None:
        _rect(buf, w, ox + bd, oy, bw, bd, hi)
        _rect(buf, w, ox + bd + bw, oy, bw, bd, edge)
        _rect(buf, w, ox, oy + bd, bd, bh, edge)
        _rect(buf, w, ox + bd, oy + bd, bw, bh, base)
        _rect(buf, w, ox + bd + bw, oy + bd, bd, bh, edge)
        _rect(buf, w, ox + bd + bw + bd, oy + bd, bw, bh, edge)
        _rect(buf, w, ox + bd, oy + bd, bw, 1, hi)
        _rect(buf, w, ox + bd, oy + bd + bh - 1, bw, 1, edge)

    def chainmail_fill(x0: int, y0: int, rw: int, rh: int) -> None:
        for y in range(y0, y0 + rh):
            for x in range(x0, x0 + rw):
                _px(buf, w, x, y, mail_light if ((x + y) & 1) == 0 else mail_dark)

    paint_box(0, 0, 8, 8, 8, plate_mid, plate_hi, plate_dark)
    _rect(buf, w, 9, 10, 6, 3, under_suit)
    _rect(buf, w, 9, 11, 2, 1, crimson)
    _rect(buf, w, 13, 11, 2, 1, crimson)
    _px(buf, w, 10, 11, crimson_glow)
    _px(buf, w, 13, 11, crimson_glow)
    _rect(buf, w, 8, 9, 8, 1, brass_gold)
    _rect(buf, w, 8, 14, 8, 1, brass_dark)
    _px(buf, w, 8, 8, steel_edge)
    _px(buf, w, 15, 8, steel_edge)

    paint_box(16, 16, 8, 12, 4, plate_mid, plate_hi, plate_dark)
    _rect(buf, w, 20, 20, 8, 2, brass_gold)
    _rect(buf, w, 22, 22, 4, 4, plate_hi)
    _rect(buf, w, 23, 23, 2, 2, crimson)
    _px(buf, w, 23, 23, crimson_glow)
    _rect(buf, w, 20, 28, 8, 2, leather)
    _rect(buf, w, 23, 28, 2, 2, brass_gold)
    _rect(buf, w, 20, 36, 1, 6, brass_gold)
    _rect(buf, w, 27, 36, 1, 6, brass_gold)
    _rect(buf, w, 32, 36, 8, 11, cape_dark)
    _rect(buf, w, 33, 37, 6, 9, cape_mid)
    _rect(buf, w, 34, 45, 4, 1, brass_gold)

    paint_box(40, 16, 4, 12, 4, plate_dark, plate_mid, under_suit)
    chainmail_fill(44, 23, 4, 3)
    _rect(buf, w, 44, 20, 4, 3, plate_mid)
    _rect(buf, w, 44, 26, 4, 5, plate_hi)
    _rect(buf, w, 44, 28, 4, 1, brass_gold)

    paint_box(32, 48, 4, 12, 4, plate_dark, plate_mid, under_suit)
    chainmail_fill(36, 55, 4, 3)
    _rect(buf, w, 36, 52, 4, 3, plate_mid)
    _rect(buf, w, 36, 58, 4, 5, plate_hi)
    _rect(buf, w, 36, 60, 4, 1, brass_gold)

    paint_box(0, 16, 4, 12, 4, plate_dark, plate_mid, under_suit)
    chainmail_fill(4, 22, 4, 2)
    _rect(buf, w, 4, 24, 4, 2, steel_edge)
    _rect(buf, w, 4, 28, 4, 3, brass_dark)
    _rect(buf, w, 4, 39, 4, 2, brass_gold)

    paint_box(16, 48, 4, 12, 4, plate_dark, plate_mid, under_suit)
    chainmail_fill(20, 54, 4, 2)
    _rect(buf, w, 20, 56, 4, 2, steel_edge)
    _rect(buf, w, 20, 60, 4, 3, brass_dark)
    _rect(buf, w, 4, 55, 4, 2, brass_gold)

    return encode_png(w, h, bytes(buf))


def _paint_tile(
    buf: bytearray,
    w: int,
    col: int,
    row: int,
    base: str,
    hi: str,
    shade: str,
    accent: str | None = None,
    pattern: str = "metal",
) -> None:
    x0, y0 = col * 8, row * 8
    c_base, c_hi, c_shade = rgba(base), rgba(hi), rgba(shade)
    c_acc = rgba(accent) if accent else c_hi
    _rect(buf, w, x0, y0, 8, 8, c_base)

    if pattern == "velvet":
        for x in range(8):
            col_c = c_shade if (x % 3 == 2) else (c_hi if x == 0 else c_base)
            for y in range(8):
                _px(buf, w, x0 + x, y0 + y, c_shade if y == 7 else col_c)
        return

    if pattern == "wood":
        for x in range(8):
            col_c = c_shade if (x % 2 == 1) else c_base
            for y in range(8):
                _px(buf, w, x0 + x, y0 + y, c_hi if (x == 2 and 1 <= y <= 5) else col_c)
        return

    if pattern == "rune_thin":
        _rect(buf, w, x0, y0, 8, 8, c_shade)
        _rect(buf, w, x0, y0 + 1, 8, 6, c_base)
        _rect(buf, w, x0 + 1, y0 + 3, 6, 2, c_hi)
        _rect(buf, w, x0 + 2, y0 + 3, 4, 2, c_acc)
        return

    for y in range(8):
        _px(buf, w, x0, y0 + y, c_hi if y < 6 else c_shade)
        _px(buf, w, x0 + 7, y0 + y, c_shade)
    for x in range(8):
        _px(buf, w, x0 + x, y0, c_hi)
        _px(buf, w, x0 + x, y0 + 7, c_shade)

    if pattern == "metal":
        for d in range(2, 6):
            _px(buf, w, x0 + d, y0 + d - 1, c_hi)
    elif pattern == "rivets":
        for rx, ry in ((1, 1), (6, 1), (1, 6), (6, 6)):
            _px(buf, w, x0 + rx, y0 + ry, c_shade)
    elif pattern == "glow":
        _rect(buf, w, x0, y0, 8, 8, c_shade)
        _rect(buf, w, x0 + 1, y0 + 1, 6, 6, c_base)
        _rect(buf, w, x0 + 2, y0 + 2, 4, 4, c_hi)
        _rect(buf, w, x0 + 3, y0 + 3, 2, 2, c_acc)
    elif pattern == "crystal":
        _rect(buf, w, x0 + 1, y0 + 1, 2, 5, c_hi)
        _px(buf, w, x0 + 2, y0 + 2, c_acc)
        _rect(buf, w, x0 + 5, y0 + 2, 2, 4, c_shade)


def _atlas_png(tiles: list[tuple[int, int, str, str, str, str | None, str]]) -> bytes:
    """Render a deterministic 32x32 4x4 atlas of clean 8x8 material tiles."""
    w = 32
    buf = bytearray(w * w * 4)
    for tile in tiles:
        _paint_tile(buf, w, *tile)
    return encode_png(w, w, bytes(buf))


def _tile_uv(col: int, row: int) -> list[float]:
    return [col * 4 + 0.25, row * 4 + 0.25, (col + 1) * 4 - 0.25, (row + 1) * 4 - 0.25]


def _cube(
    from_pos: list[float],
    to_pos: list[float],
    col: int,
    row: int,
    *,
    rot: dict | None = None,
    shade: bool = True,
) -> dict:
    for i in range(3):
        lo, hi = from_pos[i], to_pos[i]
        if lo < -16 or hi > 32 or lo >= hi:
            raise ValueError(f"Element out of [-16, 32] or inverted bounds: {from_pos} -> {to_pos}")
    uv = _tile_uv(col, row)
    faces = {face_name: {"uv": uv, "texture": "#0"} for face_name in ("north", "south", "east", "west", "up", "down")}
    elem: dict = {"from": from_pos, "to": to_pos, "faces": faces}
    if not shade:
        elem["shade"] = False
    if rot is not None:
        if rot["angle"] not in ALLOWED_ANGLES:
            raise ValueError(f"Disallowed rotation angle: {rot['angle']}")
        elem["rotation"] = rot
    return elem


def _display_weapon(hand_scale: float = 0.85, gui_scale: float = 0.65, gui_rot: list[float] | None = None) -> dict:
    return {
        "thirdperson_righthand": {"rotation": [0, -90, 20], "translation": [0, 3.0, 1.5], "scale": [hand_scale] * 3},
        "thirdperson_lefthand": {"rotation": [0, 90, -20], "translation": [0, 3.0, 1.5], "scale": [hand_scale] * 3},
        "firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1.5, 2.5, 0.5], "scale": [0.72] * 3},
        "firstperson_lefthand": {"rotation": [0, 90, -25], "translation": [1.5, 2.5, 0.5], "scale": [0.72] * 3},
        "gui": {"rotation": gui_rot or [0, 0, -45], "translation": [0, -0.5, 0], "scale": [gui_scale] * 3},
        "ground": {"rotation": [0, 0, 45], "translation": [0, 2.0, 0], "scale": [0.5] * 3},
        "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.75] * 3},
    }


def _display_armor(gui_scale: float = 0.65, yaw: float = 205) -> dict:
    return {
        "gui": {"rotation": [18, yaw, 0], "translation": [0, -0.5, 0], "scale": [gui_scale] * 3},
        "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.75] * 3},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2.5, 0], "scale": [0.55] * 3},
    }


def _model_json(subkey: str, elements: list[dict], display: dict, gui_light: str = "side") -> bytes:
    tex = f"qideng_sky:item/{subkey}"
    obj = {
        "textures": {"0": tex, "particle": tex},
        "elements": elements,
        "display": display,
        "gui_light": gui_light,
    }
    return (json.dumps(obj, sort_keys=True, separators=(",", ":"), allow_nan=False) + "\n").encode("utf-8")


# Dark-fantasy cobalt, forged steel, satin antique brass, crimson visor, velvet cape
_BOSS_ATLAS_TILES = [
    (0, 0, "#243359", "#3C548A", "#162038", None, "metal"),       # (0,0) dark cobalt plate
    (1, 0, "#3D5587", "#6785C0", "#202F4F", None, "rivets"),      # (1,0) forged blue-steel
    (2, 0, "#B9C8DC", "#E6EFFA", "#6A7C99", None, "metal"),       # (2,0) tempered silver edge
    (3, 0, "#C99A49", "#E8C478", "#7E5B24", None, "rivets"),      # (3,0) satin antique brass
    (0, 1, "#D93B4E", "#FF7A88", "#5E131D", "#FFD9DE", "glow"),   # (0,1) crimson visor/core
    (1, 1, "#451626", "#632237", "#260B15", None, "velvet"),      # (1,1) midnight-crimson velvet
    (2, 1, "#2B3259", "#444F85", "#181C36", None, "velvet"),      # (2,1) indigo hilt silk
    (3, 1, "#452E22", "#593D2D", "#2B1B13", None, "wood"),        # (3,1) ironwood haft
    (0, 2, "#8C652D", "#D93B4E", "#3B2612", "#FF8A96", "rune_thin"),  # (0,2) dark-gold crimson rune segment
    (1, 2, "#2C354C", "#4D5C7E", "#181D2B", None, "metal"),       # (1,2) dark horn base
    (2, 2, "#611E33", "#91304C", "#360F1C", None, "velvet"),      # (2,2) crimson trim cloth
    (3, 2, "#9EAEC4", "#CFDCEF", "#58667D", None, "metal"),       # (3,2) horn ivory-steel tip
]


def _build_f1_axe() -> tuple[bytes, bytes]:
    elements = [
        # Thick octagonal ironwood haft + leather/brass grip rings + pommel finial
        _cube([7.0, -6.0, 7.0], [9.0, 25.5, 9.0], 3, 1),
        _cube([6.5, -3.2, 6.5], [9.5, -1.8, 9.5], 3, 0),
        _cube([6.5, 1.4, 6.5], [9.5, 2.8, 9.5], 3, 0),
        _cube([6.4, 12.6, 6.4], [9.6, 14.8, 9.6], 3, 0),
        _cube([5.8, -8.5, 5.8], [10.2, -5.8, 10.2], 3, 0),
        _cube([6.9, 25.0, 6.9], [9.1, 30.8, 9.1], 2, 0),
        # Deep forged socket head (5.6u thick) + cheek frames + protruding crimson rune gem
        _cube([5.4, 15.5, 5.2], [10.6, 24.8, 10.8], 0, 0),
        _cube([6.2, 16.5, 4.7], [9.8, 23.8, 11.3], 3, 0),
        _cube([6.9, 18.2, 4.4], [9.1, 22.1, 11.6], 0, 1, shade=False),
        # Right 3-step wedge-tapered axe wing + swept horn tips
        _cube([2.6, 15.2, 6.1], [5.8, 25.0, 9.9], 0, 0),
        _cube([0.2, 14.5, 6.7], [3.0, 25.8, 9.3], 1, 0),
        _cube([-2.2, 13.8, 7.3], [0.6, 26.4, 8.7], 2, 0),
        _cube([-3.4, 22.6, 7.5], [-0.8, 26.2, 8.5], 2, 0, rot={"origin": [-1.4, 24.4, 8.0], "axis": "z", "angle": 22.5}),
        _cube([-3.4, 14.0, 7.5], [-0.8, 17.6, 8.5], 2, 0, rot={"origin": [-1.4, 15.8, 8.0], "axis": "z", "angle": -22.5}),
        # Left 3-step wedge-tapered axe wing + swept horn tips
        _cube([10.2, 15.2, 6.1], [13.4, 25.0, 9.9], 0, 0),
        _cube([13.0, 14.5, 6.7], [15.8, 25.8, 9.3], 1, 0),
        _cube([15.4, 13.8, 7.3], [18.2, 26.4, 8.7], 2, 0),
        _cube([16.8, 22.6, 7.5], [19.4, 26.2, 8.5], 2, 0, rot={"origin": [17.4, 24.4, 8.0], "axis": "z", "angle": -22.5}),
        _cube([16.8, 14.0, 7.5], [19.4, 17.6, 8.5], 2, 0, rot={"origin": [17.4, 15.8, 8.0], "axis": "z", "angle": 22.5}),
    ]
    return _atlas_png(_BOSS_ATLAS_TILES), _model_json("boss/f1_axe", elements, _display_weapon(0.90, 0.48, [0, 0, -45]))


def _build_f1_shield() -> tuple[bytes, bytes]:
    # True V-angled volumetric tower shield wrapping backward around forearm.
    l_wing = {"origin": [8.0, 11.0, 8.2], "axis": "y", "angle": -22.5}
    r_wing = {"origin": [8.0, 11.0, 8.2], "axis": "y", "angle": 22.5}
    elements = [
        # Deep central vertical spine + brass lower spike
        _cube([6.4, 0.0, 6.4], [9.6, 22.2, 10.6], 1, 0),
        _cube([6.8, -2.5, 7.0], [9.2, 0.5, 9.6], 3, 0),
        # Angled Left Wing (-X) + hugging brass rims
        _cube([1.6, 3.6, 7.0], [8.2, 21.2, 9.2], 0, 0, rot=l_wing),
        _cube([3.4, 0.2, 7.1], [8.2, 4.0, 9.1], 1, 0, rot=l_wing),
        _cube([1.0, 3.4, 6.7], [2.2, 21.8, 9.6], 3, 0, rot=l_wing),
        _cube([1.2, 20.6, 6.7], [8.1, 22.0, 9.6], 3, 0, rot=l_wing),
        # Angled Right Wing (+X) + hugging brass rims
        _cube([7.8, 3.6, 7.0], [14.4, 21.2, 9.2], 0, 0, rot=r_wing),
        _cube([7.8, 0.2, 7.1], [12.6, 4.0, 9.1], 1, 0, rot=r_wing),
        _cube([13.8, 3.4, 6.7], [15.0, 21.8, 9.6], 3, 0, rot=r_wing),
        _cube([7.9, 20.6, 6.7], [14.8, 22.0, 9.6], 3, 0, rot=r_wing),
        # Deep embossed front medallion, brass bezel, & glowing crimson diamond gem
        _cube([5.4, 9.2, 9.2], [10.6, 15.2, 11.2], 3, 0),
        _cube([6.0, 9.8, 9.6], [10.0, 14.6, 11.6], 0, 0),
        _cube([6.9, 10.7, 10.2], [9.1, 13.7, 12.2], 0, 1, shade=False),
        # Sculpted rear forearm brace & leather grip
        _cube([6.8, 8.5, 3.6], [9.2, 15.5, 6.6], 3, 1),
        _cube([6.4, 14.0, 4.0], [9.6, 16.0, 6.8], 3, 0),
    ]
    display = {
        "thirdperson_righthand": {"rotation": [0, 90, 0], "translation": [2.0, -2.0, 2.0], "scale": [0.78] * 3},
        "thirdperson_lefthand": {"rotation": [0, -90, 0], "translation": [2.0, -2.0, 2.0], "scale": [0.78] * 3},
        "firstperson_righthand": {"rotation": [0, 14, 5], "translation": [-2.0, -1.0, 0], "scale": [0.56] * 3},
        "firstperson_lefthand": {"rotation": [0, -14, -5], "translation": [-2.0, -1.0, 0], "scale": [0.56] * 3},
        "gui": {"rotation": [14, 26, 0], "translation": [0, -1.5, 0], "scale": [0.56] * 3},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2.5, 0], "scale": [0.46] * 3},
        "fixed": {"rotation": [0, 0, 0], "translation": [0, -1.0, 0], "scale": [0.65] * 3},
    }
    return _atlas_png(_BOSS_ATLAS_TILES), _model_json("boss/f1_shield", elements, display)


def _build_f1_nodachi() -> tuple[bytes, bytes]:
    tip_rot = {"origin": [8.0, 23.5, 8.0], "axis": "z", "angle": -22.5}
    elements = [
        # Deep wrapped tsuka hilt + protruding silk/brass wrap rings + flared kashira pommel
        _cube([7.0, -8.0, 7.0], [9.0, 1.4, 9.0], 2, 1),
        _cube([6.7, -6.5, 6.7], [9.3, -5.6, 9.3], 3, 0),
        _cube([6.7, -4.0, 6.7], [9.3, -3.1, 9.3], 3, 0),
        _cube([6.7, -1.5, 6.7], [9.3, -0.6, 9.3], 3, 0),
        _cube([6.2, -9.8, 6.2], [9.8, -7.8, 9.8], 3, 0),
        # Multi-layer octagonal brass tsuba guard & habaki blade collar
        _cube([4.8, 1.2, 5.2], [11.2, 2.8, 10.8], 3, 0),
        _cube([5.4, 1.4, 5.4], [10.6, 2.6, 10.6], 0, 0, rot={"origin": [8, 2, 8], "axis": "y", "angle": 45}),
        _cube([6.5, 2.6, 6.5], [9.5, 4.6, 9.5], 3, 0),
        # True 3D diamond-section curved blade (2.4u thick spine -> silver slope -> crimson edge)
        _cube([6.8, 4.4, 6.8], [7.9, 23.6, 9.2], 0, 0),
        _cube([7.6, 4.4, 7.2], [8.6, 23.8, 8.8], 2, 0),
        _cube([8.4, 4.4, 7.55], [9.3, 23.6, 8.45], 0, 1, shade=False),
        # Stepped curved kissaki tip
        _cube([7.0, 23.2, 7.0], [7.9, 30.2, 9.0], 0, 0, rot=tip_rot),
        _cube([7.7, 23.2, 7.35], [8.6, 31.0, 8.65], 2, 0, rot=tip_rot),
        _cube([8.3, 23.2, 7.6], [9.0, 31.4, 8.4], 0, 1, shade=False, rot=tip_rot),
    ]
    return _atlas_png(_BOSS_ATLAS_TILES), _model_json("boss/f1_nodachi", elements, _display_weapon(0.84, 0.42, [0, 0, -45]))


def _build_f1_helm() -> tuple[bytes, bytes]:
    # FRONT = -Z in model space (renders toward +Z South when ItemDisplay has yaw=0).
    elements = [
        # Outer helm shell tightly enclosing head [3.5..12.5]
        _cube([3.5, 10.2, 3.5], [12.5, 12.6, 12.5], 0, 0),     # crown dome
        _cube([3.4, 4.2, 3.8], [4.6, 10.6, 12.2], 1, 0),      # right cheekplate
        _cube([11.4, 4.2, 3.8], [12.6, 10.6, 12.2], 1, 0),    # left cheekplate
        _cube([4.4, 4.0, 11.4], [11.6, 10.6, 12.6], 0, 0),    # rear nape guard (+Z)
        # Front (-Z) armored brow, nasal guard & twin glowing crimson visor slits
        _cube([4.2, 6.4, 3.5], [11.8, 10.0, 4.3], 1, 2),      # dark visor recess
        _cube([3.6, 9.6, 3.0], [12.4, 11.0, 4.4], 3, 0),      # antique brass brow ridge
        _cube([7.3, 6.2, 2.9], [8.7, 11.8, 4.4], 3, 0),       # brass nasal bridge
        _cube([4.8, 7.6, 3.2], [7.1, 8.7, 3.9], 0, 1, shade=False),
        _cube([8.9, 7.6, 3.2], [11.2, 8.7, 3.9], 0, 1, shade=False),
        # Central brass/crimson ridge crest embedded into crown
        _cube([7.4, 12.2, 4.5], [8.6, 14.3, 11.8], 2, 2),
        # Connected Right Bull Horn (-X): brass socket -> mid horn (z -22.5 up) -> swept tip (x -22.5 fwd)
        _cube([2.4, 9.8, 6.6], [4.2, 11.8, 9.0], 3, 0),
        _cube([0.2, 10.2, 6.7], [3.2, 12.0, 8.7], 1, 2, rot={"origin": [2.8, 11.0, 7.7], "axis": "z", "angle": -22.5}),
        _cube([-0.4, 11.6, 6.2], [1.2, 15.0, 7.8], 3, 2, rot={"origin": [0.4, 12.0, 7.1], "axis": "x", "angle": -22.5}),
        # Connected Left Bull Horn (+X): exact mirror
        _cube([11.8, 9.8, 6.6], [13.6, 11.8, 9.0], 3, 0),
        _cube([12.8, 10.2, 6.7], [15.8, 12.0, 8.7], 1, 2, rot={"origin": [13.2, 11.0, 7.7], "axis": "z", "angle": 22.5}),
        _cube([14.8, 11.6, 6.2], [16.4, 15.0, 7.8], 3, 2, rot={"origin": [15.6, 12.0, 7.1], "axis": "x", "angle": -22.5}),
    ]
    return _atlas_png(_BOSS_ATLAS_TILES), _model_json("boss/f1_helm", elements, _display_armor(0.65, 205))


def _build_f1_pauldrons() -> tuple[bytes, bytes]:
    # FRONT = -Z, BACK CAPE = +Z. Pauldron layers share the shoulder origin so plates never float.
    r_rot = {"origin": [4.4, 10.8, 8.0], "axis": "z", "angle": 22.5}
    l_rot = {"origin": [11.6, 10.8, 8.0], "axis": "z", "angle": -22.5}
    skirt_rot = {"origin": [8.0, 3.0, 10.9], "axis": "x", "angle": -22.5}
    elements = [
        # Gorget collar & front (-Z) breastplate emblem
        _cube([4.0, 10.6, 5.2], [12.0, 12.0, 10.8], 3, 0),
        _cube([5.4, 6.2, 4.8], [10.6, 10.6, 6.2], 0, 0),
        _cube([6.8, 7.4, 4.3], [9.2, 9.4, 5.4], 3, 0),
        _cube([7.3, 7.8, 4.1], [8.7, 9.0, 4.8], 0, 1, shade=False),
        # Connected Right tiered pauldron (-X shoulder)
        _cube([0.2, 8.6, 5.0], [4.8, 12.2, 11.0], 0, 0, rot=r_rot),
        _cube([-0.3, 8.2, 5.2], [1.4, 11.8, 10.8], 3, 0, rot=r_rot),
        _cube([1.2, 11.6, 7.3], [3.6, 13.4, 8.7], 2, 0, rot=r_rot),
        # Connected Left tiered pauldron (+X shoulder)
        _cube([11.2, 8.6, 5.0], [15.8, 12.2, 11.0], 0, 0, rot=l_rot),
        _cube([14.6, 8.2, 5.2], [16.3, 11.8, 10.8], 3, 0, rot=l_rot),
        _cube([12.4, 11.6, 7.3], [14.8, 13.4, 8.7], 2, 0, rot=l_rot),
        # Sleek midnight-crimson velvet cape on BACK (+Z)
        _cube([3.2, 10.2, 9.8], [12.8, 11.8, 11.6], 2, 2),
        _cube([3.6, 2.5, 10.4], [12.4, 10.8, 11.4], 1, 1),
        _cube([3.2, -5.0, 10.4], [12.8, 3.2, 11.4], 1, 1, rot=skirt_rot),
        _cube([3.3, -5.2, 10.35], [12.7, -4.3, 11.45], 3, 0, rot=skirt_rot),
    ]
    return _atlas_png(_BOSS_ATLAS_TILES), _model_json("boss/f1_pauldrons", elements, _display_armor(0.55, 205))


def _build_f1_aura_ring() -> tuple[bytes, bytes]:
    # Razor-thin antique-gold and crimson runic floor ring (no chunky blocks or dice).
    rot45 = {"origin": [8, 8, 8], "axis": "y", "angle": 45}
    elements = [
        _cube([3.2, 7.88, -4.6], [12.8, 8.10, -3.7], 0, 2, shade=False),
        _cube([3.2, 7.88, 19.7], [12.8, 8.10, 20.6], 0, 2, shade=False),
        _cube([-4.6, 7.88, 3.2], [-3.7, 8.10, 12.8], 0, 2, shade=False),
        _cube([19.7, 7.88, 3.2], [20.6, 8.10, 12.8], 0, 2, shade=False),
        _cube([3.2, 7.88, -4.6], [12.8, 8.10, -3.7], 0, 2, shade=False, rot=rot45),
        _cube([3.2, 7.88, 19.7], [12.8, 8.10, 20.6], 0, 2, shade=False, rot=rot45),
        _cube([-4.6, 7.88, 3.2], [-3.7, 8.10, 12.8], 0, 2, shade=False, rot=rot45),
        _cube([19.7, 7.88, 3.2], [20.6, 8.10, 12.8], 0, 2, shade=False, rot=rot45),
        # Four flat cardinal crimson rune seals flush on floor plane
        _cube([7.4, 7.90, -5.4], [8.6, 8.15, -4.2], 0, 1, shade=False),
        _cube([7.4, 7.90, 20.2], [8.6, 8.15, 21.4], 0, 1, shade=False),
        _cube([-5.4, 7.90, 7.4], [-4.2, 8.15, 8.6], 0, 1, shade=False),
        _cube([20.2, 7.90, 7.4], [21.4, 8.15, 8.6], 0, 1, shade=False),
    ]
    display = {
        "gui": {"rotation": [55, 25, 0], "translation": [0, 0, 0], "scale": [0.42] * 3},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2.0, 0], "scale": [0.40] * 3},
        "fixed": {"rotation": [90, 0, 0], "translation": [0, 0, 0], "scale": [0.5] * 3},
    }
    return _atlas_png(_BOSS_ATLAS_TILES), _model_json("boss/f1_aura_ring", elements, display)


def _crystal_atlas(light: str, mid: str, dark: str, spark: str) -> bytes:
    tiles = [
        (0, 0, mid, light, dark, spark, "crystal"),
        (1, 0, light, spark, mid, "#FFFFFF", "glow"),
        (2, 0, "#C99A49", "#E8C478", "#7E5B24", None, "rivets"),
    ]
    return _atlas_png(tiles)


def _build_crystal(subkey: str, light: str, mid: str, dark: str, spark: str) -> tuple[bytes, bytes]:
    elements = [
        _cube([6.5, 0.5, 6.5], [9.5, 3.0, 9.5], 0, 0, shade=False),
        _cube([5.2, 2.8, 5.2], [10.8, 4.2, 10.8], 2, 0),
        _cube([4.4, 4.0, 4.4], [11.6, 13.0, 11.6], 0, 0, shade=False),
        _cube([4.5, 4.1, 4.5], [11.5, 12.9, 11.5], 1, 0, shade=False, rot={"origin": [8, 8, 8], "axis": "y", "angle": 45}),
        _cube([5.2, 12.8, 5.2], [10.8, 14.2, 10.8], 2, 0),
        _cube([6.2, 14.0, 6.2], [9.8, 17.5, 9.8], 1, 0, shade=False),
    ]
    display = {
        "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 1.5, 0], "scale": [0.55] * 3},
        "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 1.5, 0], "scale": [0.55] * 3},
        "firstperson_righthand": {"rotation": [10, 35, 0], "translation": [0.5, 1.5, 0], "scale": [0.55] * 3},
        "firstperson_lefthand": {"rotation": [10, 35, 0], "translation": [0.5, 1.5, 0], "scale": [0.55] * 3},
        "gui": {"rotation": [18, 35, -18], "translation": [0, -0.5, 0], "scale": [0.78] * 3},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2.0, 0], "scale": [0.5] * 3},
        "fixed": {"rotation": [0, 0, 0], "translation": [0, -0.5, 0], "scale": [0.8] * 3},
    }
    return _crystal_atlas(light, mid, dark, spark), _model_json(subkey, elements, display)


def _build_wisp_core() -> tuple[bytes, bytes]:
    tiles = [
        (0, 0, "#7FE3FF", "#E2FBFF", "#2C8AC9", "#FFFFFF", "glow"),
        (1, 0, "#4AD4C0", "#BDF7E8", "#1E7870", "#FFFFFF", "crystal"),
        (2, 0, "#C99A49", "#E8C478", "#7E5B24", None, "metal"),
    ]
    elements = [
        _cube([5.0, 4.6, 5.0], [11.0, 11.4, 11.0], 0, 0, shade=False, rot={"origin": [8, 8, 8], "axis": "y", "angle": 45}),
        _cube([5.4, 4.2, 5.4], [10.6, 11.8, 10.6], 0, 0, shade=False, rot={"origin": [8, 8, 8], "axis": "x", "angle": 45}),
        # Slender antique-gold gyroscope ring
        _cube([2.8, 7.6, 2.8], [13.2, 8.4, 3.5], 2, 0),
        _cube([2.8, 7.6, 12.5], [13.2, 8.4, 13.2], 2, 0),
        _cube([2.8, 7.6, 3.5], [3.5, 8.4, 12.5], 2, 0),
        _cube([12.5, 7.6, 3.5], [13.2, 8.4, 12.5], 2, 0),
        # Four slender angled cyan wind blades
        _cube([-0.6, 5.0, 7.2], [0.4, 12.2, 8.8], 1, 0, shade=False, rot={"origin": [-0.1, 8.5, 8], "axis": "x", "angle": 22.5}),
        _cube([15.6, 5.0, 7.2], [16.6, 12.2, 8.8], 1, 0, shade=False, rot={"origin": [16.1, 8.5, 8], "axis": "x", "angle": -22.5}),
        _cube([7.2, 5.0, -0.6], [8.8, 12.2, 0.4], 1, 0, shade=False, rot={"origin": [8, 8.5, -0.1], "axis": "z", "angle": -22.5}),
        _cube([7.2, 5.0, 15.6], [8.8, 12.2, 16.6], 1, 0, shade=False, rot={"origin": [8, 8.5, 16.1], "axis": "z", "angle": 22.5}),
    ]
    return _atlas_png(tiles), _model_json("spire/wisp_core", elements, _display_armor(0.62, 215))


def _build_warden_crest() -> tuple[bytes, bytes]:
    # FRONT = -Z, swept plume trails BACK (+Z) with overlapping socket.
    tiles = [
        (0, 0, "#476F9E", "#8DC3E8", "#233959", None, "metal"),
        (1, 0, "#C99A49", "#E8C478", "#7E5B24", None, "rivets"),
        (2, 0, "#6BE0FF", "#E2FCFF", "#227AB8", "#FFFFFF", "glow"),
    ]
    elements = [
        _cube([3.5, 10.0, 3.5], [12.5, 12.4, 12.5], 0, 0),
        _cube([3.4, 5.0, 4.0], [4.5, 10.6, 12.2], 0, 0),
        _cube([11.5, 5.0, 4.0], [12.6, 10.6, 12.2], 0, 0),
        _cube([4.4, 5.0, 11.4], [11.6, 10.6, 12.6], 0, 0),
        _cube([7.4, 6.4, 3.0], [8.6, 11.8, 4.3], 1, 0),
        _cube([4.8, 7.6, 3.3], [7.2, 8.8, 4.0], 2, 0, shade=False),
        _cube([8.8, 7.6, 3.3], [11.2, 8.8, 4.0], 2, 0, shade=False),
        # Brass crest socket embedded in crown -> swept azure plume (+Z)
        _cube([7.1, 11.8, 5.2], [8.9, 14.0, 11.6], 1, 0),
        _cube([7.2, 12.6, 9.6], [8.8, 15.8, 14.4], 2, 0, shade=False, rot={"origin": [8, 13.4, 10.5], "axis": "x", "angle": 22.5}),
    ]
    return _atlas_png(tiles), _model_json("spire/warden_crest", elements, _display_armor(0.62, 205))


def _build_boar_head() -> tuple[bytes, bytes]:
    # FRONT = -Z in model space. Sculpted Frenzy Boar head with snout, tusks, mane, and flared ears.
    tiles = [
        (0, 0, "#4B3022", "#694633", "#2E1C14", None, "velvet"),      # (0,0) coarse umber boar fur
        (1, 0, "#331F16", "#4D3123", "#1E110C", None, "velvet"),      # (1,0) dark bristle ridge
        (2, 0, "#D4848B", "#F0A8AE", "#99555C", None, "velvet"),      # (2,0) snout nose pad
        (3, 0, "#E7DEC8", "#FFF9EA", "#9E9279", None, "metal"),       # (3,0) curved ivory tusks
        (0, 1, "#E84C3D", "#FF8F75", "#7A1E16", "#FFE3BD", "glow"),   # (0,1) fierce amber-red eyes
    ]
    elements = [
        # Main cranium & jowl box hugging Mannequin head [3.4..12.6]
        _cube([3.4, 4.4, 3.2], [12.6, 12.4, 12.6], 0, 0),
        _cube([4.4, 3.8, 2.8], [11.6, 6.2, 6.8], 1, 0),
        # Protruding (-Z) snout bridge & pink nose disc
        _cube([5.2, 4.8, 0.2], [10.8, 8.6, 4.0], 0, 0),
        _cube([5.7, 5.2, -0.7], [10.3, 8.1, 0.6], 2, 0),
        _cube([6.5, 5.8, -0.9], [7.5, 6.9, -0.4], 1, 0),
        _cube([8.5, 5.8, -0.9], [9.5, 6.9, -0.4], 1, 0),
        # Pair of swept upward ivory tusks embedded in lower jaw
        _cube([3.9, 4.2, 0.5], [5.3, 6.2, 2.4], 3, 0),
        _cube([3.5, 5.4, -0.8], [4.9, 8.6, 1.0], 3, 0, rot={"origin": [4.2, 5.8, 0.8], "axis": "x", "angle": -22.5}),
        _cube([10.7, 4.2, 0.5], [12.1, 6.2, 2.4], 3, 0),
        _cube([11.1, 5.4, -0.8], [12.5, 8.6, 1.0], 3, 0, rot={"origin": [11.8, 5.8, 0.8], "axis": "x", "angle": -22.5}),
        # Fierce eyes set beneath bristled brow ridge
        _cube([4.0, 8.2, 2.9], [6.2, 9.6, 3.6], 0, 1, shade=False),
        _cube([9.8, 8.2, 2.9], [12.0, 9.6, 3.6], 0, 1, shade=False),
        _cube([3.6, 9.4, 2.4], [12.4, 10.6, 3.8], 1, 0),
        # Flared boar ears & dorsal dorsal bristle mane
        _cube([1.2, 9.6, 5.8], [4.0, 12.6, 8.2], 0, 0, rot={"origin": [3.6, 11.0, 7.0], "axis": "z", "angle": 22.5}),
        _cube([12.0, 9.6, 5.8], [14.8, 12.6, 8.2], 0, 0, rot={"origin": [12.4, 11.0, 7.0], "axis": "z", "angle": -22.5}),
        _cube([6.8, 12.0, 3.4], [9.2, 14.8, 12.4], 1, 0),
        _cube([7.2, 13.6, 7.2], [8.8, 15.8, 13.2], 1, 0, rot={"origin": [8.0, 14.2, 9.5], "axis": "x", "angle": 22.5}),
    ]
    return _atlas_png(tiles), _model_json("spire/boar_head", elements, _display_armor(0.62, 205))


def _build_nepenthes_bloom() -> tuple[bytes, bytes]:
    # Floating carnivorous Little Nepenthes pitcher plant (render standalone on invisible Mannequin).
    tiles = [
        (0, 0, "#2E7D46", "#4FB86D", "#184727", None, "velvet"),      # (0,0) emerald stem & collar leaves
        (1, 0, "#8E284B", "#C74C75", "#52132A", None, "velvet"),      # (1,0) crimson-plum pitcher body
        (2, 0, "#B85C2A", "#F0904F", "#6B2E12", None, "velvet"),      # (2,0) spotted calyx hood & rim
        (3, 0, "#75E67A", "#C9FF9E", "#2F8A3A", "#FFFFFF", "glow"),   # (3,0) glowing toxic nectar & stamens
    ]
    elements = [
        # Coiled basal root stalk & lower pitcher bulb
        _cube([6.2, 1.2, 6.2], [9.8, 3.6, 9.8], 0, 0),
        _cube([5.2, 3.2, 5.2], [10.8, 6.2, 10.8], 1, 0),
        _cube([4.2, 5.6, 4.2], [11.8, 11.4, 11.8], 1, 0),
        # Fluted rim collar + glowing toxic nectar core
        _cube([4.6, 10.8, 4.6], [11.4, 12.6, 11.4], 2, 0),
        _cube([5.8, 11.4, 5.8], [10.2, 13.0, 10.2], 3, 0, shade=False),
        # Four fanned serrated emerald leaves around waist
        _cube([-0.4, 6.8, 6.6], [5.2, 8.2, 9.4], 0, 0, rot={"origin": [5.0, 7.5, 8.0], "axis": "z", "angle": 22.5}),
        _cube([10.8, 6.8, 6.6], [16.4, 8.2, 9.4], 0, 0, rot={"origin": [11.0, 7.5, 8.0], "axis": "z", "angle": -22.5}),
        _cube([6.6, 6.8, -0.4], [9.4, 8.2, 5.2], 0, 0, rot={"origin": [8.0, 7.5, 5.0], "axis": "x", "angle": -22.5}),
        _cube([6.6, 6.8, 10.8], [9.4, 8.2, 16.4], 0, 0, rot={"origin": [8.0, 7.5, 11.0], "axis": "x", "angle": 22.5}),
        # Curved hooded petal lid hovering above pitcher (+Z hinge leaning over -Z)
        _cube([5.4, 12.2, 9.6], [10.6, 14.8, 12.2], 0, 0),
        _cube([4.8, 14.4, 5.0], [11.2, 16.0, 11.6], 2, 0, rot={"origin": [8.0, 14.6, 10.8], "axis": "x", "angle": -22.5}),
        # Hanging bioluminescent spore tendrils
        _cube([3.2, 2.2, 7.5], [4.2, 7.2, 8.5], 3, 0, shade=False),
        _cube([11.8, 2.2, 7.5], [12.8, 7.2, 8.5], 3, 0, shade=False),
    ]
    return _atlas_png(tiles), _model_json("spire/nepenthes_bloom", elements, _display_armor(0.66, 215))


def _build_anneal_blade() -> tuple[bytes, bytes]:
    # Canonical SAO Floor 1 side-quest straight sword: Anneal Blade (tempered blue-steel blade & winged guard).
    tiles = [
        (0, 0, "#A9C4E4", "#E6F3FF", "#557194", None, "metal"),       # (0,0) tempered cobalt-silver edge
        (1, 0, "#4F6C94", "#7C9EC9", "#283B57", None, "metal"),       # (1,0) forged blue fuller spine
        (2, 0, "#354059", "#5B6D94", "#1B2130", None, "rivets"),      # (2,0) dark steel crossguard
        (3, 0, "#C99A49", "#E8C478", "#7E5B24", None, "metal"),       # (3,0) brass guard rivets & pommel
        (0, 1, "#263B6E", "#3B59A3", "#142040", None, "velvet"),      # (0,1) cobalt leather grip
        (1, 1, "#6BE0FF", "#E2FCFF", "#227AB8", "#FFFFFF", "glow"),   # (1,1) hilt jewel inlay
    ]
    elements = [
        # Wrapped cobalt grip + brass pommel & jewel
        _cube([7.15, -5.8, 7.15], [8.85, 2.0, 8.85], 0, 1),
        _cube([6.5, -7.8, 6.5], [9.5, -5.5, 9.5], 3, 0),
        _cube([7.0, -8.8, 7.0], [9.0, -7.6, 9.0], 1, 1, shade=False),
        # Swept winged crossguard + brass collar & blue heart gem
        _cube([3.2, 1.8, 6.6], [12.8, 3.8, 9.4], 2, 0),
        _cube([1.6, 2.3, 7.0], [4.0, 4.4, 9.0], 2, 0, rot={"origin": [3.5, 3.2, 8.0], "axis": "z", "angle": 22.5}),
        _cube([12.0, 2.3, 7.0], [14.4, 4.4, 9.0], 2, 0, rot={"origin": [12.5, 3.2, 8.0], "axis": "z", "angle": -22.5}),
        _cube([6.7, 1.5, 6.2], [9.3, 4.2, 9.8], 3, 0),
        _cube([7.3, 2.2, 5.9], [8.7, 3.6, 10.1], 1, 1, shade=False),
        # Multi-step volumetric straight sword blade (thick fuller core + wide bright edges)
        _cube([7.1, 4.0, 6.95], [8.9, 24.4, 9.05], 1, 0),
        _cube([6.2, 4.0, 7.45], [9.8, 24.2, 8.55], 0, 0),
        # Tapered double-bevel point
        _cube([6.7, 24.0, 7.45], [9.3, 27.6, 8.55], 0, 0),
        _cube([7.3, 27.2, 7.55], [8.7, 30.8, 8.45], 0, 0),
    ]
    return _atlas_png(tiles), _model_json("spire/anneal_blade", elements, _display_weapon(0.86, 0.56, [0, 0, -45]))


def _build_coat_midnight_cape() -> tuple[bytes, bytes]:
    # FRONT = -Z, BACK = +Z. Layered midnight-black leather/cloth longcoat worn on the back.
    tiles = [
        (0, 0, "#1C1F2A", "#2E3345", "#0E1017", None, "velvet"),      # (0,0) obsidian coat cloth
        (1, 0, "#2B3040", "#424961", "#181B26", None, "velvet"),      # (1,0) charcoal upper yoke & collar
        (2, 0, "#6E7B91", "#A8B8D0", "#38404F", None, "metal"),       # (2,0) silver buckle & hem trim
        (3, 0, "#3D2B24", "#593F35", "#241813", None, "velvet"),      # (3,0) dark leather belt & straps
    ]
    flare_back = {"origin": [8.0, 4.0, 10.6], "axis": "x", "angle": -22.5}
    r_shoulder = {"origin": [4.2, 11.2, 8.2], "axis": "z", "angle": 22.5}
    l_shoulder = {"origin": [11.8, 11.2, 8.2], "axis": "z", "angle": -22.5}
    elements = [
        # High upturned collar framing back/sides of neck (leaves front chest/face open)
        _cube([3.8, 11.0, 8.8], [12.2, 13.8, 10.8], 1, 0),
        _cube([3.2, 10.8, 5.4], [4.6, 13.2, 9.6], 1, 0),
        _cube([11.4, 10.8, 5.4], [12.8, 13.2, 9.6], 1, 0),
        # Fitted shoulder mantle & silver chest-clasp buckles
        _cube([0.8, 9.6, 5.8], [4.8, 11.8, 10.6], 1, 0, rot=r_shoulder),
        _cube([11.2, 9.6, 5.8], [15.2, 11.8, 10.6], 1, 0, rot=l_shoulder),
        _cube([3.4, 10.2, 4.8], [5.2, 11.4, 6.2], 2, 0),
        _cube([10.8, 10.2, 4.8], [12.6, 11.4, 6.2], 2, 0),
        # Upper back torso coat + cross leather baldric & waist belt
        _cube([3.6, 3.8, 9.6], [12.4, 11.4, 11.2], 0, 0),
        _cube([3.4, 3.6, 9.4], [12.6, 5.2, 11.4], 3, 0),
        _cube([6.8, 3.4, 10.8], [9.2, 5.4, 11.8], 2, 0),
        # Split flowing three-panel lower coat tails flared backward (-Y .. -6.5)
        _cube([3.2, -5.8, 9.8], [6.4, 4.2, 11.3], 0, 0, rot=flare_back),
        _cube([6.2, -6.4, 10.1], [9.8, 4.2, 11.5], 1, 0, rot=flare_back),
        _cube([9.6, -5.8, 9.8], [12.8, 4.2, 11.3], 0, 0, rot=flare_back),
        # Silver border trim along split lower hem
        _cube([3.3, -6.0, 9.75], [6.3, -5.0, 11.35], 2, 0, rot=flare_back),
        _cube([6.3, -6.6, 10.05], [9.7, -5.6, 11.55], 2, 0, rot=flare_back),
        _cube([9.7, -6.0, 9.75], [12.7, -5.0, 11.35], 2, 0, rot=flare_back),
    ]
    return _atlas_png(tiles), _model_json("spire/coat_midnight_cape", elements, _display_armor(0.56, 205))


def build_cloak_icon() -> bytes:
    c_cloak = merge_palette(
        COMMON_OUTLINES,
        {
            "A": rgba("#4D5694"),
            "B": rgba("#2D3466"),
            "C": rgba("#1A1F42"),
            "R": rgba("#83E3CC"),
        },
    )
    cloak_grid = [
        ".....oooooo.....",
        "....oGGGGGGoo...",
        "...oGAAABAAAGo..",
        "...oGABRBRBAGo..",
        "..ooAAABBBAAAoo.",
        ".oAABBBBBBBBBAAo",
        ".oABBBBBBBBBBBBo",
        ".oABBCBBBBBCBBBo",
        ".oABBCBBBBBCBBBo",
        "..oABCBBBBBCBAo.",
        "..oABCBBBBBCBAo.",
        "..oACCBBBBBCCAo.",
        "..oGCCBBBBBCGGo.",
        "...oGGCCCCCGGo..",
        "....oGGGGGGGo...",
        ".....ooooooo....",
    ]
    return encode_png(16, 16, render_grid(cloak_grid, c_cloak))


def build_all_outputs() -> dict[Path, bytes]:
    outputs: dict[Path, bytes] = {
        BOSS_DIR / "f1_cobalt_lord.png": build_boss_skin_f1(),
        SPIRE_DIR / "cloak_midnight_star.png": build_cloak_icon(),
    }
    models = {
        "f1_axe": _build_f1_axe(),
        "f1_shield": _build_f1_shield(),
        "f1_nodachi": _build_f1_nodachi(),
        "f1_helm": _build_f1_helm(),
        "f1_pauldrons": _build_f1_pauldrons(),
        "f1_aura_ring": _build_f1_aura_ring(),
        "crystal_heal": _build_crystal("spire/crystal_heal", "#96FFD0", "#34B883", "#1A6B4F", "#EBFFF6"),
        "crystal_antidote": _build_crystal("spire/crystal_antidote", "#DFBEFF", "#905CE6", "#442685", "#F9F0FF"),
        "crystal_teleport": _build_crystal("spire/crystal_teleport", "#9AEFFF", "#389AD9", "#1D4E87", "#EBFCFF"),
        "wisp_core": _build_wisp_core(),
        "warden_crest": _build_warden_crest(),
        "boar_head": _build_boar_head(),
        "nepenthes_bloom": _build_nepenthes_bloom(),
        "anneal_blade": _build_anneal_blade(),
        "coat_midnight_cape": _build_coat_midnight_cape(),
    }
    for stem, _ in SPIRE_3D_MODELS:
        png_bytes, json_bytes = models[stem]
        outputs[SPIRE_DIR / f"{stem}.png"] = png_bytes
        outputs[MODEL_DIR / f"{stem}.json"] = json_bytes
    return outputs


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="verify existing Stage B Spire textures and 3D models match deterministic output")
    args = parser.parse_args()

    expected = build_all_outputs()
    if args.check:
        for path, data in expected.items():
            if not path.is_file() or path.read_bytes() != data:
                raise ValueError(f"Spire asset missing or differs: {path}")
        print(f"OK: {len(expected)} deterministic Stage B Spire assets (textures + 3D models) verified", flush=True)
    else:
        for path, data in expected.items():
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
        print(f"Generated {len(expected)} Stage B Spire assets (textures + 3D models)", flush=True)


if __name__ == "__main__":
    main()
