"""Build the optional Java 26.3 client pack. No server, CE runtime or remote host required.

From paper/qideng after build.py pilot-check:
    python -B cloud/craftengine/pack.py --list
    python -B cloud/craftengine/pack.py --check
"""

import argparse
from hashlib import md5, sha1, sha256
from io import BytesIO
import json
from pathlib import Path
import re
import struct
import sys
from uuid import UUID
from zipfile import BadZipFile, ZipFile

import preview

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "integrations/qiandeng-hud-pilot"))
from pack26 import FRAMES, STRIPS, TEXTURES, encoded


CLOUD_DIR = Path(__file__).resolve().parents[1]
ART_DIR = CLOUD_DIR / "art"
CONTENT_YML = Path(__file__).resolve().parents[3] / "integrations/qiandeng-hud-pilot/content.yml"
OUTPUT = preview.SOURCE.with_name("qideng-sky-26.3.zip")
VFX = "qiandeng"
ICONS = preview.NS
BANNERS = ("plaza", "forge", "court", "spire")
BANNER_FONT = f"{ICONS}:banners"
BANNER_SPACE = "\ue70f"


def load_gear_specs():
    text = CONTENT_YML.read_text("utf-8")
    specs = []
    section = None
    for line in text.splitlines():
        m_sec = re.match(r"^(materials|weapons|armors|runes|consumables|enhance|commissions):", line)
        if m_sec:
            section = m_sec.group(1)
            continue
        if section in ("weapons", "armors", "runes", "consumables"):
            m_id = re.match(r"^  ([a-z0-9_]+):$", line)
            if m_id:
                item_id = m_id.group(1)
                parent = (
                    "minecraft:item/handheld"
                    if section == "weapons" and item_id.endswith(("_greatsword", "_spear", "_staff"))
                    else "minecraft:item/generated"
                )
                specs.append((item_id, parent))
    if len(specs) != 44 or len({item_id for item_id, _ in specs}) != 44:
        raise ValueError(f"expected 44 unique gear items in content.yml, got {len(specs)}")
    return tuple(specs)


GEAR_SPECS = load_gear_specs()
WEAPON_SUFFIXES = ("_greatsword", "_spear", "_staff", "_crossbow")
WEAPON_IDS = tuple(item_id for item_id, _ in GEAR_SPECS if item_id.endswith(WEAPON_SUFFIXES))
if len(WEAPON_IDS) != 16:
    raise ValueError(f"expected 16 player weapons in content.yml, got {len(WEAPON_IDS)}")

SPIRE_FLAT_SPECS = (
    ("spire/cloak_midnight_star", "minecraft:item/generated", ART_DIR / "spire/cloak_midnight_star.png"),
)
CUSTOM_3D_SPECS = (
    ("boss/f1_axe", ART_DIR / "spire/f1_axe.png", ART_DIR / "spire_models/f1_axe.json"),
    ("boss/f1_shield", ART_DIR / "spire/f1_shield.png", ART_DIR / "spire_models/f1_shield.json"),
    ("boss/f1_nodachi", ART_DIR / "spire/f1_nodachi.png", ART_DIR / "spire_models/f1_nodachi.json"),
    ("boss/f1_helm", ART_DIR / "spire/f1_helm.png", ART_DIR / "spire_models/f1_helm.json"),
    ("boss/f1_pauldrons", ART_DIR / "spire/f1_pauldrons.png", ART_DIR / "spire_models/f1_pauldrons.json"),
    ("boss/f1_aura_ring", ART_DIR / "spire/f1_aura_ring.png", ART_DIR / "spire_models/f1_aura_ring.json"),
    ("spire/crystal_heal", ART_DIR / "spire/crystal_heal.png", ART_DIR / "spire_models/crystal_heal.json"),
    ("spire/crystal_antidote", ART_DIR / "spire/crystal_antidote.png", ART_DIR / "spire_models/crystal_antidote.json"),
    ("spire/crystal_teleport", ART_DIR / "spire/crystal_teleport.png", ART_DIR / "spire_models/crystal_teleport.json"),
    ("spire/wisp_core", ART_DIR / "spire/wisp_core.png", ART_DIR / "spire_models/wisp_core.json"),
    ("spire/warden_crest", ART_DIR / "spire/warden_crest.png", ART_DIR / "spire_models/warden_crest.json"),
    ("spire/boar_head", ART_DIR / "spire/boar_head.png", ART_DIR / "spire_models/boar_head.json"),
    ("spire/nepenthes_bloom", ART_DIR / "spire/nepenthes_bloom.png", ART_DIR / "spire_models/nepenthes_bloom.json"),
    ("spire/anneal_blade", ART_DIR / "spire/anneal_blade.png", ART_DIR / "spire_models/anneal_blade.json"),
    ("spire/coat_midnight_cape", ART_DIR / "spire/coat_midnight_cape.png", ART_DIR / "spire_models/coat_midnight_cape.json"),
) + tuple(
    (f"gear/{item_id}", ART_DIR / f"weapon_textures/{item_id}.png", ART_DIR / f"weapon_models/{item_id}.json")
    for item_id in WEAPON_IDS
)
BOSS_SKINS = ("f1_cobalt_lord",)
FLAT_ITEM_SPECS = tuple(
    (f"gear/{item_id}", parent, ART_DIR / "items" / f"{item_id}.png")
    for item_id, parent in GEAR_SPECS
    if not item_id.endswith(WEAPON_SUFFIXES)
) + SPIRE_FLAT_SPECS
FLAT_ITEM_MODELS = {
    f"{ICONS}:{subkey}": (f"{ICONS}:item/{subkey}", parent, disk_path)
    for subkey, parent, disk_path in FLAT_ITEM_SPECS
}
CUSTOM_3D_MODELS = {
    f"{ICONS}:{subkey}": (f"{ICONS}:item/{subkey}", png_path, model_path)
    for subkey, png_path, model_path in CUSTOM_3D_SPECS
}

ROUTES = {f"{VFX}:vfx/{name}": f"{VFX}:vfx/{name}" for name in FRAMES.values()}
ROUTES.update({f"{ICONS}:{name}": f"{ICONS}:item/sky/{name}" for _, name, *_ in preview.ICONS})
SPRITES = {f"{VFX}:item/vfx/{name}" for name in TEXTURES}
SPRITES.update(f"{ICONS}:item/sky/{name}" for _, name, *_ in preview.ICONS)
BANNER_TILES = {f"{scene}{idx}" for scene in BANNERS for idx in range(3)}


def path(kind, key, suffix=".json"):
    namespace, name = key.split(":")
    return f"assets/{namespace}/{kind}/{name}{suffix}"


def route(model):
    return {"model": {"type": "minecraft:model", "model": model}}


def banner_font_payload():
    providers = []
    for i, scene in enumerate(BANNERS):
        for n in range(3):
            providers.append({
                "type": "bitmap",
                "file": f"{ICONS}:banner/{scene}{n}.png",
                "ascent": 7,
                "height": 96,
                "chars": [chr(0xe700 + i * 3 + n)],
            })
    providers.append({"type": "space", "advances": {BANNER_SPACE: -1}})
    return {"providers": providers}


def manifest():
    files = {"pack.mcmeta", path("font", BANNER_FONT)}
    for key, model in ROUTES.items():
        files.add(path("items", key))
        files.add(path("models", model))
    for key, (model, _, _) in FLAT_ITEM_MODELS.items():
        files.add(path("items", key))
        files.add(path("models", model))
        files.add(path("textures", model, ".png"))
    for key, (model, _, _) in CUSTOM_3D_MODELS.items():
        files.add(path("items", key))
        files.add(path("models", model))
        files.add(path("textures", model, ".png"))
    for key in SPRITES:
        files.add(path("textures", key, ".png"))
    for skin in BOSS_SKINS:
        files.add(f"assets/{ICONS}/textures/entity/boss/{skin}.png")
    for tile in BANNER_TILES:
        files.add(f"assets/{ICONS}/textures/banner/{tile}.png")
    for name in STRIPS:
        files.add(path("textures", f"{VFX}:item/vfx/{name}", ".png.mcmeta"))
    return files


def validate_png(png, key, exact_size=None):
    if len(png) < 33 or png[:16] != b"\x89PNG\r\n\x1a\n\0\0\0\rIHDR":
        raise ValueError(f"invalid PNG header {key}")
    width, height = struct.unpack_from(">II", png, 16)
    if exact_size is not None and (width, height) != exact_size:
        raise ValueError(f"unexpected PNG dimensions {key}: {width}x{height}, expected {exact_size}")
    return width, height


def validate(files):
    expected_manifest = manifest()
    total_routes = len(ROUTES) + len(FLAT_ITEM_MODELS) + len(CUSTOM_3D_MODELS)
    if set(files) != expected_manifest or len(files) != 311 or total_routes != 97:
        raise ValueError("unexpected paths or incomplete model manifest")
    if any(p.startswith("assets/minecraft/") for p in files):
        raise ValueError("forbidden assets/minecraft/ override detected")

    used = set()
    for item, model in ROUTES.items():
        if json.loads(files[path("items", item)]) != route(model):
            raise ValueError(f"invalid item model route {item}")
        obj = json.loads(files[path("models", model)])
        keys = {"textures", "elements"}
        if model.startswith(ICONS + ":"):
            keys.update(("display", "gui_light"))
        if set(obj) != keys or not obj["elements"]:
            raise ValueError(f"invalid model structure {model}")
        textures = obj["textures"]
        if textures.get("0") != model.replace(":vfx/", ":item/vfx/"):
            raise ValueError(f"unexpected primary texture {model}")
        refs = set()
        for element in obj["elements"]:
            if not element["faces"]:
                raise ValueError(f"missing faces {model}")
            refs.update(face["texture"] for face in element["faces"].values())
        if refs != {"#" + slot for slot in textures}:
            raise ValueError(f"unresolved texture slot {model}")
        used.update(textures.values())
    if used != SPRITES:
        raise ValueError("external, missing or unused VFX/compass textures")

    for item, (model, parent, disk_path) in FLAT_ITEM_MODELS.items():
        if json.loads(files[path("items", item)]) != route(model):
            raise ValueError(f"invalid flat item model route {item}")
        expected_model = {
            "parent": parent,
            "textures": {"layer0": model},
        }
        if json.loads(files[path("models", model)]) != expected_model:
            raise ValueError(f"invalid flat item model {model}")
        png = files[path("textures", model, ".png")]
        validate_png(png, model, exact_size=(16, 16))
        if png != disk_path.read_bytes():
            raise ValueError(f"sprite mismatch vs {disk_path}")

    allowed_angles = {-45, -22.5, 0, 22.5, 45}
    for item, (model, png_path, model_path) in CUSTOM_3D_MODELS.items():
        if json.loads(files[path("items", item)]) != route(model):
            raise ValueError(f"invalid 3D item model route {item}")
        raw_model = files[path("models", model)]
        if raw_model != model_path.read_bytes():
            raise ValueError(f"3D model mismatch vs {model_path}")
        obj = json.loads(raw_model)
        if (set(obj) != {"textures", "elements", "display", "gui_light"}
                or not obj["elements"]
                or "ground" not in obj["display"]
                or obj["gui_light"] not in ("front", "side")):
            raise ValueError(f"invalid 3D model structure {model}")
        if obj["textures"] != {"0": model, "particle": model}:
            raise ValueError(f"invalid 3D model textures {model}")
        for elem in obj["elements"]:
            if any(v < -16 or v > 32 for v in elem["from"] + elem["to"]):
                raise ValueError(f"element bounds outside [-16, 32] in {model}")
            if any(elem["from"][i] >= elem["to"][i] for i in range(3)):
                raise ValueError(f"inverted element bounds in {model}")
            rot = elem.get("rotation")
            if rot is not None and rot.get("angle") not in allowed_angles:
                raise ValueError(f"disallowed rotation angle in {model}: {rot}")
            if not elem["faces"] or any(f.get("texture") != "#0" for f in elem["faces"].values()):
                raise ValueError(f"invalid face texture reference in {model}")
            if any(c < 0 or c > 16 for f in elem["faces"].values() for c in f.get("uv", ())):
                raise ValueError(f"invalid face UV in {model}")
        png = files[path("textures", model, ".png")]
        validate_png(png, model, exact_size=(32, 32))
        if png != png_path.read_bytes():
            raise ValueError(f"3D texture mismatch vs {png_path}")

    for key in SPRITES:
        texture = path("textures", key, ".png")
        png = files[texture]
        width, height = validate_png(png, key)
        frames, ticks = STRIPS.get(key.rsplit("/", 1)[1], (1, 0))
        if not 0 < width <= 256 or height != width * frames:
            raise ValueError(f"invalid sprite dimensions {key}")
        if ticks and json.loads(files[texture + ".mcmeta"]) != {
                "animation": {"frametime": ticks, "interpolate": True}}:
            raise ValueError(f"invalid animation metadata {key}")

    for skin in BOSS_SKINS:
        png = files[f"assets/{ICONS}/textures/entity/boss/{skin}.png"]
        validate_png(png, skin, exact_size=(64, 64))
        if png != (ART_DIR / "boss" / f"{skin}.png").read_bytes():
            raise ValueError(f"boss skin mismatch vs art/boss/{skin}.png")

    seen_tiles = set()
    for tile in sorted(BANNER_TILES):
        png = files[f"assets/{ICONS}/textures/banner/{tile}.png"]
        validate_png(png, tile, exact_size=(192, 192))
        seen_tiles.add(png)
    if len(seen_tiles) != 12:
        raise ValueError("expected 12 unique 192x192 banner tiles")

    font_obj = json.loads(files[path("font", BANNER_FONT)])
    providers = font_obj.get("providers", [])
    bitmaps = providers[:-1]
    if (len(bitmaps) != 12 or providers[-1] != {"type": "space", "advances": {BANNER_SPACE: -1}}
            or {p["chars"][0] for p in bitmaps} != {chr(0xe700 + k) for k in range(12)}
            or {p["file"] for p in bitmaps} != {f"{ICONS}:banner/{t}.png" for t in BANNER_TILES}):
        raise ValueError("invalid Cloud City banners font definition")


def build(source):
    with ZipFile(source) as z:
        preview.unique(z)
        allowed = {f"assets/{VFX}/" + p.removeprefix(f"assets/{VFX}/")
                   for p in manifest() if p.startswith(f"assets/{VFX}/")} | {"pack.mcmeta"}
        if set(z.namelist()) != allowed:
            raise ValueError("expected only the 34 original VFX and their assets")
        files = {name: preview.read_file(z, name) for name in allowed}
        header = json.loads(files["pack.mcmeta"])["pack"]
        if any(header[k] != [97, 1] for k in ("min_format", "max_format")):
            raise ValueError("requires the 26.3 (97.1) VFX preview")
        files["pack.mcmeta"] = encoded({"pack": {
            "min_format": [97, 1], "max_format": [97, 1],
            "description": "栖灯云城 · 图标、场景横幅与特效 · 26.3",
        }})
        for stem, name, _, size, span in preview.ICONS:
            assets = preview.icon_assets(z, stem, name, size, span)
            for entry, data in assets.items():
                files[entry.removeprefix("resourcepack/")] = data
            key = f"{ICONS}:{name}"
            files[path("items", key)] = encoded(route(ROUTES[key]))
    for item, (model, parent, disk_path) in FLAT_ITEM_MODELS.items():
        files[path("items", item)] = encoded(route(model))
        files[path("models", model)] = encoded({
            "parent": parent,
            "textures": {"layer0": model},
        })
        files[path("textures", model, ".png")] = disk_path.read_bytes()
    for item, (model, png_path, model_path) in CUSTOM_3D_MODELS.items():
        files[path("items", item)] = encoded(route(model))
        files[path("models", model)] = model_path.read_bytes()
        files[path("textures", model, ".png")] = png_path.read_bytes()
    for skin in BOSS_SKINS:
        files[f"assets/{ICONS}/textures/entity/boss/{skin}.png"] = (ART_DIR / "boss" / f"{skin}.png").read_bytes()
    for tile in sorted(BANNER_TILES):
        files[f"assets/{ICONS}/textures/banner/{tile}.png"] = (ART_DIR / "banners" / f"{tile}.png").read_bytes()
    files[path("font", BANNER_FONT)] = encoded(banner_font_payload())
    validate(files)
    data = preview.archive(files)
    preview.verify(BytesIO(data), files)
    return data


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=preview.SOURCE)
    parser.add_argument("--out", type=Path, default=OUTPUT)
    parser.add_argument("--force", action="store_true", help="overwrite --out if a fresh build differs")
    parser.add_argument("--check", action="store_true", help="compare with an existing output, no writes")
    parser.add_argument("--list", action="store_true", help="show all minecraft:item_model IDs and paths")
    args = parser.parse_args()
    try:
        data = build(args.source)
        if args.out.suffix.lower() != ".zip":
            raise ValueError("expected a ZIP output")
        if not args.check and (not args.out.exists() or args.force):
            tmp = args.out.with_suffix(".zip.tmp")
            tmp.write_bytes(data)
            tmp.replace(args.out)
        if args.out.stat().st_size != len(data) or args.out.read_bytes() != data:
            raise ValueError("existing ZIP differs from a fresh build; choose a new --out or pass --force")
    except (OSError, BadZipFile, ValueError, TypeError, KeyError, AttributeError, IndexError) as exc:
        parser.error(str(exc))
    # Same ID as Java UUID.nameUUIDFromBytes(("qideng-sky-" + sha1Hex).getBytes(US_ASCII)).
    digest = sha1(data).hexdigest()
    uid = UUID(bytes=md5(("qideng-sky-" + digest).encode("ascii"), usedforsecurity=False).digest(), version=3)
    print(f"97.1 | 34 VFX + 47 icons + 16 spire + 16 3D weapons (31 3D + 29 flat items) + 1 boss skin + 4 banners | "
          f"{len(SPRITES) + len(FLAT_ITEM_MODELS) + len(CUSTOM_3D_MODELS)} item textures | "
          f"{len(BANNER_TILES)} banner tiles | {len(STRIPS)} animations | "
          f"{len(manifest())} files | {len(data)} bytes")
    print("SHA-1", digest)
    print("SHA-256", sha256(data).hexdigest())
    print("Pack UUID", uid)
    if args.list:
        flat = {k: m for k, (m, _, _) in FLAT_ITEM_MODELS.items()}
        three_d = {k: m for k, (m, _, _) in CUSTOM_3D_MODELS.items()}
        for key, model in {**ROUTES, **flat, **three_d}.items():
            print(key, "->", model)


if __name__ == "__main__":
    main()
