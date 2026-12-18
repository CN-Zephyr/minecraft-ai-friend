"""Deterministic 3D texture and model generator for all 16 T1-T4 Cloud City weapons."""
from __future__ import annotations

import argparse
import json
from pathlib import Path

from generate_icons import TIER_METALS
from generate_spire_assets import _atlas_png, _cube, _display_weapon, _model_json

CLOUD_DIR = Path(__file__).resolve().parents[1]
TEX_DIR = CLOUD_DIR / "art/weapon_textures"
MODEL_DIR = CLOUD_DIR / "art/weapon_models"

ARCHETYPES = ("greatsword", "spear", "staff", "crossbow")
WEAPON_IDS = tuple(f"t{tier}_{arch}" for arch in ARCHETYPES for tier in (1, 2, 3, 4))


def _hex(c: tuple[int, int, int, int]) -> str:
    return f"#{c[0]:02X}{c[1]:02X}{c[2]:02X}"


def _weapon_atlas(tier: int) -> bytes:
    """Derive a 32x32 4x4 PBR-like pixel-art atlas directly from TIER_METALS[tier]."""
    pal = TIER_METALS[tier]
    n_hex, m_hex, l_hex = _hex(pal["N"]), _hex(pal["M"]), _hex(pal["m"])
    t_hex, dt_hex, x_hex = _hex(pal["T"]), _hex(pal["t"]), _hex(pal["X"])
    w_hex, b_hex = _hex(pal["w"]), _hex(pal["b"])
    e_hex, de_hex = _hex(pal["E"]), _hex(pal["e"])
    grip_pat = "velvet" if tier >= 3 else "wood"
    tiles = [
        (0, 0, n_hex, m_hex, "#151B28", None, "metal"),        # (0,0) dark spine plate
        (1, 0, m_hex, l_hex, n_hex, None, "rivets"),           # (1,0) forged main body
        (2, 0, l_hex, "#FFFFFF", m_hex, None, "metal"),        # (2,0) bright sharpened edge
        (3, 0, t_hex, x_hex, dt_hex, None, "rivets"),          # (3,0) trim / collar / guard
        (0, 1, w_hex, t_hex, b_hex, None, grip_pat),           # (0,1) grip haft / stock
        (1, 1, e_hex, x_hex, de_hex, "#FFFFFF", "glow"),       # (1,1) arcane rune / gem
        (2, 1, e_hex, "#FFFFFF", de_hex, x_hex, "crystal"),    # (2,1) faceted crystal
        (3, 1, b_hex, w_hex, "#151B28", None, "wood"),         # (3,1) dark leather / bowstring
    ]
    return _atlas_png(tiles)


def _build_greatsword(tier: int) -> list[dict]:
    emissive = tier >= 3
    elements = [
        # Deep wrapped grip + collar rings + faceted pommel
        _cube([7.0, -7.0, 7.0], [9.0, 2.2, 9.0], 0, 1),
        _cube([6.6, -5.0, 6.6], [9.4, -3.8, 9.4], 3, 0),
        _cube([6.6, -1.6, 6.6], [9.4, -0.4, 9.4], 3, 0),
        _cube([5.8, -9.4, 5.8], [10.2, -6.8, 10.2], 3, 0),
        # Winged crossguard (4.8u deep)
        _cube([2.2, 2.0, 5.6], [13.8, 4.6, 10.4], 3, 0),
        _cube([5.8, 1.8, 5.2], [10.2, 5.2, 10.8], 0, 0),
        # Thick diamond-section broadblade (3.0u thick spine -> broad flats -> sharpened edges)
        _cube([7.0, 4.4, 6.5], [9.0, 25.5, 9.5], 0, 0),
        _cube([5.2, 4.6, 7.0], [10.8, 24.5, 9.0], 1, 0),
        _cube([4.4, 5.0, 7.45], [5.5, 23.8, 8.55], 2, 0),
        _cube([10.5, 5.0, 7.45], [11.6, 23.8, 8.55], 2, 0),
        # Stepped pyramidal tip
        _cube([5.6, 24.2, 7.2], [10.4, 27.2, 8.8], 2, 0),
        _cube([6.6, 26.8, 7.4], [9.4, 29.4, 8.6], 2, 0),
        _cube([7.4, 29.0, 7.6], [8.6, 31.0, 8.4], 2, 0),
    ]
    if tier >= 2:
        elements.extend([
            _cube([0.4, 2.6, 6.2], [3.2, 5.0, 9.8], 3, 0, rot={"origin": [2.8, 3.6, 8], "axis": "z", "angle": -22.5}),
            _cube([12.8, 2.6, 6.2], [15.6, 5.0, 9.8], 3, 0, rot={"origin": [13.2, 3.6, 8], "axis": "z", "angle": 22.5}),
            _cube([6.8, 2.4, 4.8], [9.2, 4.6, 11.2], 1, 1, shade=emissive),
        ])
    if tier >= 3:
        elements.extend([
            _cube([7.4, 6.5, 6.25], [8.6, 23.5, 9.75], 1, 1, shade=False),
            _cube([6.6, -9.8, 6.6], [9.4, -7.2, 9.4], 1, 1, shade=False),
        ])
    if tier >= 4:
        elements.extend([
            _cube([3.4, 4.8, 6.5], [5.8, 9.6, 9.5], 3, 0, rot={"origin": [5.4, 5.2, 8], "axis": "z", "angle": 22.5}),
            _cube([10.2, 4.8, 6.5], [12.6, 9.6, 9.5], 3, 0, rot={"origin": [10.6, 5.2, 8], "axis": "z", "angle": -22.5}),
        ])
    return elements


def _build_spear(tier: int) -> list[dict]:
    emissive = tier >= 3
    elements = [
        # Long octagonal shaft + trim ferrule rings + steel butt spike
        _cube([7.1, -9.0, 7.1], [8.9, 15.8, 8.9], 0, 1),
        _cube([6.5, -5.0, 6.5], [9.5, -3.6, 9.5], 3, 0),
        _cube([6.5, 4.0, 6.5], [9.5, 5.4, 9.5], 3, 0),
        _cube([6.5, 11.8, 6.5], [9.5, 13.4, 9.5], 3, 0),
        _cube([6.8, -12.0, 6.8], [9.2, -8.8, 9.2], 2, 0),
        # Sculpted spear socket & thick diamond spear blade
        _cube([5.8, 15.2, 5.8], [10.2, 18.4, 10.2], 3, 0),
        _cube([7.1, 18.0, 6.6], [8.9, 28.4, 9.4], 0, 0),
        _cube([5.4, 18.2, 7.1], [10.6, 23.6, 8.9], 1, 0),
        _cube([4.8, 18.8, 7.45], [5.8, 22.8, 8.55], 2, 0),
        _cube([10.2, 18.8, 7.45], [11.2, 22.8, 8.55], 2, 0),
        _cube([6.2, 23.2, 7.3], [9.8, 26.8, 8.7], 2, 0),
        _cube([7.2, 26.5, 7.55], [8.8, 31.2, 8.45], 2, 0),
    ]
    if tier >= 2:
        elements.extend([
            _cube([2.8, 15.8, 7.0], [6.0, 18.2, 9.0], 3, 0, rot={"origin": [5.8, 17.0, 8], "axis": "z", "angle": 22.5}),
            _cube([10.0, 15.8, 7.0], [13.2, 18.2, 9.0], 3, 0, rot={"origin": [10.2, 17.0, 8], "axis": "z", "angle": -22.5}),
        ])
    if tier >= 3:
        elements.extend([
            _cube([6.8, 16.0, 5.4], [9.2, 18.2, 10.6], 1, 1, shade=False),
            _cube([7.5, 19.2, 6.4], [8.5, 25.0, 9.6], 1, 1, shade=False),
        ])
    if tier >= 4:
        elements.extend([
            _cube([2.4, 18.2, 7.4], [5.0, 22.4, 8.6], 2, 0, rot={"origin": [4.8, 19.2, 8], "axis": "z", "angle": -22.5}),
            _cube([11.0, 18.2, 7.4], [13.6, 22.4, 8.6], 2, 0, rot={"origin": [11.2, 19.2, 8], "axis": "z", "angle": 22.5}),
        ])
    return elements


def _build_staff(tier: int) -> list[dict]:
    emissive = tier >= 2
    elements = [
        # Arcane staff pole + metallic bands + butt cap + flared head crown
        _cube([7.1, -9.0, 7.1], [8.9, 16.2, 8.9], 0, 1),
        _cube([6.4, -10.8, 6.4], [9.6, -8.6, 9.6], 3, 0),
        _cube([6.5, 1.0, 6.5], [9.5, 2.6, 9.5], 3, 0),
        _cube([6.5, 9.5, 6.5], [9.5, 11.2, 9.5], 3, 0),
        _cube([5.5, 15.2, 5.5], [10.5, 17.8, 10.5], 3, 0),
        # Four curved cradle prongs holding the crystal
        _cube([4.4, 17.2, 7.1], [6.2, 23.8, 8.9], 1, 0, rot={"origin": [5.6, 17.5, 8], "axis": "z", "angle": 22.5}),
        _cube([9.8, 17.2, 7.1], [11.6, 23.8, 8.9], 1, 0, rot={"origin": [10.4, 17.5, 8], "axis": "z", "angle": -22.5}),
        _cube([7.1, 17.2, 4.4], [8.9, 23.8, 6.2], 1, 0, rot={"origin": [8, 17.5, 5.6], "axis": "x", "angle": -22.5}),
        _cube([7.1, 17.2, 9.8], [8.9, 23.8, 11.6], 1, 0, rot={"origin": [8, 17.5, 10.4], "axis": "x", "angle": 22.5}),
        # Floating dual-rotated crystal octahedron core
        _cube([5.8, 19.2, 5.8], [10.2, 23.6, 10.2], 2, 1, shade=not emissive),
        _cube([6.0, 19.4, 6.0], [10.0, 23.4, 10.0], 1, 1, shade=not emissive, rot={"origin": [8, 21.4, 8], "axis": "y", "angle": 45}),
    ]
    if tier >= 2:
        elements.append(_cube([6.8, 25.0, 6.8], [9.2, 27.6, 9.2], 3, 0))
    if tier >= 3:
        elements.extend([
            _cube([1.8, 18.6, 7.3], [4.6, 25.2, 8.7], 3, 0, rot={"origin": [4.4, 19.0, 8], "axis": "z", "angle": 22.5}),
            _cube([11.4, 18.6, 7.3], [14.2, 25.2, 8.7], 3, 0, rot={"origin": [11.6, 19.0, 8], "axis": "z", "angle": -22.5}),
        ])
    if tier >= 4:
        elements.extend([
            _cube([3.2, 21.0, 7.4], [12.8, 22.2, 8.6], 1, 1, shade=False, rot={"origin": [8, 21.6, 8], "axis": "z", "angle": 45}),
            _cube([3.2, 21.0, 7.4], [12.8, 22.2, 8.6], 1, 1, shade=False, rot={"origin": [8, 21.6, 8], "axis": "z", "angle": -45}),
            _cube([7.0, 26.8, 7.0], [9.0, 30.2, 9.0], 2, 1, shade=False),
        ])
    return elements


def _build_crossbow(tier: int) -> list[dict]:
    l_limb = {"origin": [5.8, 8.0, 0.0], "axis": "y", "angle": 22.5}
    r_limb = {"origin": [10.2, 8.0, 0.0], "axis": "y", "angle": -22.5}
    elements = [
        # Deep 3D carved stock, barrel, raised rail, trigger guard & grip
        _cube([6.3, 5.8, 0.0], [9.7, 9.0, 17.5], 0, 1),
        _cube([6.6, 1.5, 11.0], [9.4, 6.4, 14.0], 0, 1, rot={"origin": [8.0, 6.0, 12.2], "axis": "x", "angle": -22.5}),
        _cube([6.8, 8.8, -1.5], [9.2, 9.8, 14.0], 1, 0),
        _cube([7.3, 4.2, 7.8], [8.7, 6.0, 11.2], 3, 0),
        # Thick metal prod nose + angled bow limbs + brass tip nock caps
        _cube([5.0, 6.2, -2.0], [11.0, 9.6, 1.6], 3, 0),
        _cube([-4.2, 6.8, -1.2], [6.0, 9.0, 1.0], 1, 0, rot=l_limb),
        _cube([10.0, 6.8, -1.2], [20.2, 9.0, 1.0], 1, 0, rot=r_limb),
        _cube([-4.6, 6.6, 3.5], [-2.5, 9.4, 5.7], 3, 0),
        _cube([18.5, 6.6, 3.5], [20.6, 9.4, 5.7], 3, 0),
        # Taut bowstring spanning nocks to trigger latch
        _cube([-3.8, 7.75, 9.6], [8.1, 8.25, 10.2], 3, 1, rot={"origin": [8.0, 8.0, 9.9], "axis": "y", "angle": -22.5}),
        _cube([7.9, 7.75, 9.6], [19.8, 8.25, 10.2], 3, 1, rot={"origin": [8.0, 8.0, 9.9], "axis": "y", "angle": 22.5}),
        # Loaded 3D bolt resting on top rail
        _cube([7.55, 9.7, -3.2], [8.45, 10.6, 9.8], 1 if tier >= 3 else 2, 1 if tier >= 3 else 0, shade=tier < 3),
        _cube([7.0, 9.5, -4.6], [9.0, 10.9, -2.8], 2, 0),
    ]
    if tier >= 2:
        elements.extend([
            _cube([6.0, 6.8, -4.2], [10.0, 8.6, -1.6], 3, 0),
            _cube([6.8, 5.5, 16.5], [9.2, 9.4, 18.5], 3, 0),
        ])
    if tier >= 3:
        elements.extend([
            _cube([-3.4, 9.6, -0.8], [6.2, 11.0, 0.8], 3, 0, rot=l_limb),
            _cube([9.8, 9.6, -0.8], [19.4, 11.0, 0.8], 3, 0, rot=r_limb),
            _cube([7.3, 10.6, 5.5], [8.7, 12.2, 7.8], 1, 1, shade=False),
        ])
    if tier >= 4:
        elements.extend([
            _cube([6.1, 7.2, 0.5], [9.9, 8.6, 13.5], 1, 1, shade=False),
            _cube([1.0, 6.0, 1.5], [4.0, 9.8, 3.6], 2, 1, shade=False, rot=l_limb),
            _cube([12.0, 6.0, 1.5], [15.0, 9.8, 3.6], 2, 1, shade=False, rot=r_limb),
        ])
    return elements


def _display_crossbow() -> dict:
    return {
        "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 2.0, 0.5], "scale": [0.72] * 3},
        "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 2.0, 0.5], "scale": [0.72] * 3},
        "firstperson_righthand": {"rotation": [0, 0, 0], "translation": [1.0, 1.5, 0.5], "scale": [0.64] * 3},
        "firstperson_lefthand": {"rotation": [0, 0, 0], "translation": [1.0, 1.5, 0.5], "scale": [0.64] * 3},
        "gui": {"rotation": [28, 35, -18], "translation": [-0.5, -0.5, 0], "scale": [0.54] * 3},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2.0, 0], "scale": [0.50] * 3},
        "fixed": {"rotation": [0, 90, 0], "translation": [0, 0, 0], "scale": [0.68] * 3},
    }


def build_all_outputs() -> dict[Path, bytes]:
    outputs: dict[Path, bytes] = {}
    atlases = {t: _weapon_atlas(t) for t in (1, 2, 3, 4)}
    for arch in ARCHETYPES:
        for tier in (1, 2, 3, 4):
            wid = f"t{tier}_{arch}"
            if arch == "greatsword":
                elems, disp = _build_greatsword(tier), _display_weapon(0.86, 0.44, [0, 0, -45])
            elif arch == "spear":
                elems, disp = _build_spear(tier), _display_weapon(0.88, 0.42, [0, 0, -45])
            elif arch == "staff":
                elems, disp = _build_staff(tier), _display_weapon(0.84, 0.44, [0, 0, -45])
            else:
                elems, disp = _build_crossbow(tier), _display_crossbow()
            outputs[TEX_DIR / f"{wid}.png"] = atlases[tier]
            outputs[MODEL_DIR / f"{wid}.json"] = _model_json(f"gear/{wid}", elems, disp, gui_light="side")
    return outputs


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="verify all 16 3D player weapon textures and models")
    args = parser.parse_args()

    expected = build_all_outputs()
    if args.check:
        for path, data in expected.items():
            if not path.is_file() or path.read_bytes() != data:
                raise ValueError(f"3D weapon asset missing or differs: {path}")
        print(f"OK: {len(expected)} deterministic 3D player weapon files (16 textures + 16 models) verified", flush=True)
    else:
        for path, data in expected.items():
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
        print(f"Generated {len(expected)} 3D player weapon files (16 textures + 16 models)", flush=True)


if __name__ == "__main__":
    main()
