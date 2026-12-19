"""Build the habitat whales from the shared mineral whale rig and native block surfaces."""

import json
import math
from collections.abc import Callable
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / "main/resources/assets/sky_fauna"
GEOMETRY = ROOT / "geo/whales"
LAYOUT = ROOT / "whales/material_layout.json"


type Surface = dict[str, str]
type Box = Callable[[str | int, int, int, int, int, int, int], None]


def surface(side: str, top: str | None = None, bottom: str | None = None) -> Surface:
    def block(texture: str) -> str:
        namespace, _, path = texture.rpartition(":")
        return f"{namespace or 'minecraft'}:block/{path}"

    return {
        "side": block(side),
        "top": block(top or side),
        "bottom": block(bottom or top or side),
    }


def atlas(bones: list[dict]) -> None:
    faces = []
    for bone in bones:
        for cube in bone.get("cubes", []):
            w, h, d = map(int, cube["size"])
            cube["uv"] = {}
            for side, size in (
                ("north", [w, h]),
                ("south", [w, h]),
                ("east", [d, h]),
                ("west", [d, h]),
                ("up", [w, d]),
                ("down", [w, d]),
            ):
                face = cube["uv"][side] = {"uv_size": size}
                faces.append(face)
    x = y = height = 0
    for face in sorted(faces, key=lambda f: -f["uv_size"][1]):
        w, h = face["uv_size"]
        if x + w > 1024:
            x, y, height = 0, y + height + 1, 0
        if y + h > 1024:
            raise ValueError("Whale exceeds the atlas")
        face["uv"] = [x, y]
        x += w + 1
        height = max(height, h)


# Cross sections from keel to back. Embed the neck without matching the moving head's
# cheek widths or crown height. Coplanar patches shimmer as the whale turns.
TRUNKS = {
    "mangrove": [
        (-69, 44, [64, 90, 104, 82, 60], [30, 43, 58, 94, 108, 119]),
        (-25, 45, [54, 66, 80, 62, 50], [29, 42, 57, 87, 100, 112]),
        (20, 59, [34, 46, 56, 42, 28], [31, 42, 55, 75, 84, 91]),
    ],
    "cherry": [
        (-69, 44, [40, 66, 84, 68, 46], [25, 40, 58, 98, 114, 127]),
        (-25, 33, [46, 60, 74, 62, 40], [27, 42, 54, 87, 100, 110]),
        (8, 34, [34, 42, 58, 46, 30], [31, 37, 50, 76, 89, 98]),
        (42, 37, [20, 34, 44, 38, 22], [35, 41, 48, 72, 79, 86]),
    ],
    "badlands": [
        (-69, 44, [72, 90, 110, 74, 58], [18, 30, 48, 100, 116, 127]),
        (-25, 45, [54, 84, 98, 80, 52], [17, 32, 52, 85, 99, 112]),
        (20, 59, [42, 58, 70, 50, 36], [26, 39, 50, 78, 88, 100]),
    ],
    "soul_valley": [
        (-69, 44, [28, 56, 80, 74, 42], [15, 32, 59, 100, 109, 115]),
        (-25, 45, [24, 44, 68, 64, 34], [21, 35, 50, 89, 98, 104]),
        (20, 59, [18, 30, 52, 42, 26], [30, 39, 48, 76, 82, 88]),
    ],
    "redwood": [
        (-69, 44, [68, 84, 100, 78, 58], [8, 24, 47, 95, 117, 127]),
        (-25, 45, [62, 80, 96, 74, 58], [10, 25, 42, 84, 98, 112]),
        (20, 59, [40, 54, 68, 58, 44], [19, 30, 49, 75, 85, 93]),
    ],
    "umbrella": [
        (-69, 64, [56, 74, 100, 86, 52], [23, 36, 53, 99, 113, 127]),
        (-5, 49, [42, 60, 86, 74, 48], [24, 35, 50, 89, 100, 115]),
        (44, 35, [32, 46, 54, 42, 30], [33, 42, 55, 78, 91, 99]),
    ],
    "amber": [
        (-69, 44, [46, 68, 92, 70, 50], [20, 39, 56, 92, 113, 127]),
        (-25, 45, [34, 56, 76, 64, 48], [22, 32, 50, 89, 103, 112]),
        (20, 59, [22, 42, 58, 46, 28], [26, 38, 51, 76, 88, 96]),
    ],
    "upside_down": [
        (-69, 44, [66, 88, 98, 74, 56], [20, 32, 63, 94, 111, 127]),
        (-25, 45, [62, 78, 88, 70, 44], [13, 29, 60, 88, 101, 112]),
        (20, 59, [46, 58, 70, 54, 36], [22, 37, 52, 76, 85, 93]),
    ],
    "bone_reef": [
        (-69, 44, [56, 74, 96, 74, 52], [25, 40, 60, 100, 116, 127]),
        (-25, 45, [46, 64, 88, 64, 50], [24, 38, 56, 89, 101, 112]),
        (20, 59, [38, 56, 62, 50, 38], [29, 41, 52, 79, 86, 93]),
    ],
    "wisteria": [
        (-69, 41, [50, 68, 92, 74, 52], [20, 32, 57, 94, 109, 119]),
        (-28, 48, [38, 58, 76, 60, 44], [24, 35, 51, 82, 98, 106]),
        (20, 34, [28, 42, 56, 46, 32], [31, 38, 48, 75, 84, 92]),
        (54, 25, [22, 34, 44, 36, 24], [35, 41, 49, 68, 76, 82]),
    ],
    "ice_starfield": [
        (-69, 50, [52, 74, 100, 82, 52], [17, 34, 53, 103, 122, 134]),
        (-19, 48, [42, 64, 82, 68, 50], [15, 31, 50, 93, 105, 116]),
        (29, 50, [34, 48, 62, 50, 38], [22, 34, 50, 79, 93, 101]),
    ],
}


def fins(name: str, part: str, box: Box) -> None:
    def pair(role: str | int, x: int, y: int, z: int, w: int, h: int, d: int) -> None:
        if not part.endswith("_left"):
            box(role, x, y, z, w, h, d)
        if not part.endswith("_right"):
            box(role, -x - w, y, z, w, h, d)

    if part == "tail_flukes":
        box("skin", -5, 44, 135, 10, 11, 30)
        if name == "wisteria":
            pair("skin", 5, 43, 139, 45, 14, 30)
            pair("edge", 50, 44, 145, 31, 12, 35)
            pair(2, 81, 46, 156, 16, 8, 30)
            pair("edge", 97, 47, 172, 10, 6, 21)
        elif name == "ice_starfield":
            pair("skin", 5, 41, 139, 72, 17, 35)
            pair("edge", 25, 45, 174, 50, 9, 12)
            pair("growth", 77, 45, 149, 14, 9, 28)
        elif name == "cherry":
            pair("skin", 5, 44, 141, 38, 12, 22)
            pair(1, 43, 45, 148, 29, 10, 31)
            pair("edge", 72, 46, 157, 20, 8, 32)
            pair(1, 92, 47, 174, 10, 6, 25)
        elif name == "mangrove":
            pair("skin", 5, 41, 138, 51, 17, 44)
            pair("edge", 56, 44, 141, 26, 12, 38)
            pair("skin", 82, 46, 146, 7, 8, 22)
            pair("coat", 22, 46, 182, 30, 8, 7)
        elif name == "redwood":
            pair("skin", 5, 40, 138, 58, 19, 39)
            pair(1, 63, 42, 145, 25, 15, 42)
            pair("skin", 88, 45, 158, 13, 9, 25)
            pair("edge", 22, 45, 177, 41, 9, 12)
        elif name == "umbrella":
            pair("skin", 5, 44, 139, 55, 12, 37)
            pair("edge", 60, 45, 144, 21, 10, 35)
            pair("skin", 81, 47, 151, 9, 6, 24)
            pair("growth", 15, 47, 176, 45, 6, 9)
            pair("growth", 29, 47, 185, 21, 6, 6)
        elif name == "soul_valley":
            pair("skin", 5, 44, 140, 47, 11, 19)
            pair("coat", 52, 45, 145, 27, 9, 23)
            pair("growth", 79, 46, 154, 16, 7, 29)
            pair("growth", 95, 47, 169, 7, 5, 25)
            pair("growth", 65, 47, 168, 7, 5, 12)
        elif name == "bone_reef":
            pair("skin", 5, 43, 139, 41, 15, 34)
            pair("edge", 46, 45, 142, 37, 11, 29)
            pair("coat", 83, 46, 147, 14, 8, 17)
            pair("edge", 17, 46, 173, 23, 8, 13)
            pair("skin", 48, 46, 171, 26, 8, 18)
        elif name == "amber":
            pair("skin", 5, 43, 139, 62, 15, 27)
            pair(2, 67, 45, 144, 8, 11, 34)
            pair("skin", 75, 46, 151, 21, 8, 34)
            for x, length in [(20, 9), (37, 14), (55, 17)]:
                pair("edge", x, 46, 166, 10, 8, length)
        elif name == "upside_down":
            pair("skin", 5, 41, 139, 36, 17, 24)
            pair("edge", 41, 43, 132, 30, 14, 38)
            pair("skin", 71, 44, 136, 18, 12, 33)
            pair("edge", 89, 47, 139, 13, 6, 19)
            pair("edge", 24, 46, 163, 17, 8, 17)
        elif name == "badlands":
            pair("skin", 5, 41, 139, 62, 16, 37)
            pair(1, 67, 43, 139, 12, 12, 37)
            pair(0, 79, 45, 139, 19, 8, 37)
            pair("edge", 35, 46, 176, 44, 7, 6)
    elif part.startswith("pectoral_fin"):
        if name in ("wisteria", "cherry", "soul_valley"):
            pair("skin", 26, 39, -53, 43, 12, 42)
            pair("edge" if name == "cherry" else "skin", 69, 40, -45, 37, 10, 45)
        elif name in ("ice_starfield", "redwood", "umbrella"):
            pair("skin", 26, 38, -55, 80, 13, 50)
            pair("edge", 54, 40, -5, 52, 8, 14)
        elif name == "badlands":
            pair("skin", 26, 38, -56, 44, 14, 52)
            pair(1, 70, 40, -56, 9, 10, 52)
            pair("edge", 79, 39, -56, 27, 12, 52)
        else:
            pair("skin", 26, 39, -56, 80, 11, 48)
            pair("edge", 41, 41, -8, 56, 7, 10)
    elif name == "wisteria":
        pair("edge", 105, 41, -32, 27, 8, 41)
        pair(2, 132, 42, -15, 19, 6, 32)
        pair("edge", 151, 43, 2, 11, 4, 24)
        pair("edge", 118, 42, 9, 14, 6, 12)
        pair("edge", 143, 43, 17, 8, 4, 12)
    elif name == "ice_starfield":
        pair("edge", 105, 39, -38, 26, 10, 49)
        pair("growth", 131, 41, -25, 14, 7, 27)
    elif name == "cherry":
        pair(1, 105, 40, -34, 22, 9, 42)
        pair("edge", 127, 41, -20, 18, 7, 45)
        pair(1, 145, 42, 0, 9, 5, 33)
        pair("edge", 111, 42, 8, 16, 5, 10)
    elif name == "mangrove":
        pair("edge", 105, 39, -44, 17, 11, 48)
        pair("skin", 122, 41, -39, 11, 7, 39)
        pair("coat", 105, 42, 4, 15, 5, 8)
    elif name == "redwood":
        pair(1, 105, 39, -44, 33, 11, 52)
        pair("skin", 138, 41, -36, 12, 7, 43)
        pair(1, 113, 41, 8, 25, 6, 9)
    elif name == "umbrella":
        pair("edge", 105, 39, -45, 17, 11, 59)
        pair("skin", 122, 40, -41, 14, 9, 49)
        pair("growth", 136, 42, -33, 8, 6, 30)
        pair("growth", 111, 42, 14, 13, 6, 9)
    elif name == "soul_valley":
        pair("coat", 105, 40, -31, 24, 8, 38)
        pair("growth", 129, 41, -13, 15, 6, 34)
        pair("growth", 144, 42, 4, 8, 5, 29)
        pair("growth", 113, 42, 7, 7, 5, 14)
    elif name == "bone_reef":
        pair("edge", 105, 39, -39, 20, 11, 42)
        pair("skin", 125, 40, -35, 17, 9, 35)
        pair("edge", 142, 42, -29, 9, 5, 19)
        pair("skin", 109, 41, 3, 13, 7, 17)
        pair("edge", 128, 42, 0, 10, 6, 12)
    elif name == "amber":
        pair(2, 105, 40, -37, 9, 9, 41)
        pair("skin", 114, 40, -31, 26, 9, 40)
        pair(2, 140, 42, -20, 10, 5, 33)
        pair("edge", 118, 42, 9, 8, 5, 10)
    elif name == "upside_down":
        pair("edge", 105, 39, -46, 25, 11, 45)
        pair("skin", 130, 41, -47, 16, 7, 33)
        pair("edge", 110, 42, -1, 13, 5, 11)
    elif name == "badlands":
        pair(0, 105, 39, -41, 18, 11, 45)
        pair(1, 123, 40, -41, 8, 9, 45)
        pair("edge", 131, 41, -37, 15, 7, 38)


def clearance(original: list[dict], replacements: list[dict], envelope: dict) -> dict:
    # Rotation preserves distances to the previous animated bone. Expand its
    # envelope by the furthest any new corner extends beyond its nearest host.
    def extension(cube: dict, host: dict) -> float:
        return math.hypot(
            *(
                max(0, b - a, a + width - b - span)
                for a, width, b, span in zip(
                    cube["origin"], cube["size"], host["origin"], host["size"]
                )
            )
        )

    extra = math.ceil(
        max(min(extension(c, host) for host in original) for c in replacements)
    )
    return {
        "min": [value - extra for value in envelope["min"]],
        "max": [value + extra for value in envelope["max"]],
    }


def habitat(
    layouts: dict[str, dict],
    name: str,
    decorate: Callable[[Box], None],
    skin: Surface,
    edge: Surface,
    coat: Surface,
    growth: Surface,
    *accents: Surface,
) -> None:
    model = json.loads((GEOMETRY / "end_crystal.geo.json").read_text())
    bones = model["minecraft:geometry"][0]["bones"]
    # Use only the mineral whale's underlying rig, excluding its local outcrops.
    for bone in bones:
        count = {"head": 54, "body": 37, "tail": 2}.get(bone["name"])
        if count is not None:
            del bone["cubes"][count:]
    layout = layouts[name] = dict(layouts["end_crystal"])
    layout.update(
        variety=name,
        skin=skin,
        edge=edge,
        coat=coat,
        growth=growth,
        slots=accents,
        decorations=[],
        eyes=[],
        spawn_clearance=layout["spawn_clearance"].copy(),
    )
    materials = {
        (d["bone"], d["cube"]): d for d in layouts["end_crystal"]["decorations"]
    }

    def paint(bone: str, index: int, material: str | int) -> None:
        key = "role" if isinstance(material, str) else "slot"
        layout["decorations"].append({"bone": bone, "cube": index, key: material})

    def add(role: str | int, x: int, y: int, z: int, w: int, h: int, d: int) -> None:
        paint(part, len(bone["cubes"]), role)
        # Keep upright trunks in the provider's native orientation.
        if (
            role == 0
            and accents[0]["side"].endswith(("_log", "_log_side"))
            and max(w, d) > h * 1.4
        ):
            layout["decorations"][-1]["axis"] = "x" if w > d else "z"
        if name == "wisteria" and role == 1:
            layout["decorations"][-1]["sampling"] = "pendant"
        bone["cubes"].append({"origin": [x, y, z], "size": [w, h, d]})

    def star(x: int, y: int, z: int, length: int, seed: int) -> None:
        # Spiral directions through solid angle. Each ray tapers from a dense
        # core to a translucent end. Bury the lowest rays in the ridge.
        for i in range(15):
            polar = math.degrees(math.acos(1 - (i + 0.5) / 10))
            spin = (seed + i * 137.508) % 360
            angles = [round(polar, 2), round(spin, 2), 0]
            start = 5
            end = length - (i * 7 + seed) % (length // 3)
            for size, tip, material in [
                (10, end // 2, "edge"),
                (6, end * 3 // 4, "growth"),
                (4, end, 0),
            ]:
                add(
                    material,
                    x - size // 2,
                    y + start,
                    z - size // 2,
                    size,
                    tip - start,
                    size,
                )
                bone["cubes"][-1].update(pivot=[x, y, z], rotation=angles)
                start = tip

    body = next(b for b in bones if b["name"] == "body")
    # The source envelope omits the two empty plant bones.
    for extent, bone in enumerate(b for b in bones if b.get("cubes")):
        part = bone["name"]
        cubes, bone["cubes"] = bone["cubes"], []
        if part == "body":
            continue
        if part.startswith(("tail_flukes", "pectoral_fin", "flipper_tip")):
            fins(name, part, add)
            layout["spawn_clearance"][extent] = clearance(
                cubes, bone["cubes"], layout["spawn_clearance"][extent]
            )
            continue
        for old, cube in enumerate(cubes):
            if part == "head" and old < 5:
                taper = {
                    "ice_starfield": 9,
                    "soul_valley": -3,
                    "redwood": 8,
                    "bone_reef": 3,
                    "badlands": 12,
                    "mangrove": 6,
                    "upside_down": 4,
                    "umbrella": 2,
                }.get(name, 0)
                cube["origin"][0] -= taper
                cube["size"][0] += 2 * taper
            if part == "head" and "rotation" in cube:
                continue
            index = len(bone["cubes"])
            bone["cubes"].append(cube)
            original = materials[part, old]
            role = (
                original.get("role")
                or {1: "growth", 2: "coat", 6: "edge"}[original["slot"]]
            )
            if (
                part == "head"
                and index == 42
                and name in ("mangrove", "redwood", "cherry", "wisteria", "upside_down")
            ):
                role = "edge"
            if name == "cherry" and part == "lower_jaw" and role == "skin":
                role = "edge"
            if name == "badlands" and part == "lower_jaw" and role == "skin":
                role = 1 if cube["origin"][0] % 2 else 0
            if name == "amber" and part == "head":
                if original.get("slot") == 6:
                    role = "growth"
                elif cube["origin"][1] in (88, 101, 102):
                    role = 2
            if part == "head" and index == 39:
                role = "skin"
            if name == "wisteria" and part == "head" and index == 38:
                role = 2
            paint(part, index, role)
            for eye in layouts["end_crystal"]["eyes"]:
                if eye["bone"] == part and eye["cube"] == old:
                    layout["eyes"].append(dict(eye, cube=index))

        if part == "head" and name in FORELANDS:
            FORELANDS[name](add)
        if name == "ice_starfield" and part == "head":
            add("skin", -19, 82, -238, 38, 13, 30)
            add("skin", -14, 95, -229, 28, 10, 21)
            add("coat", -17, 105, -203, 34, 11, 39)
            add("coat", -9, 116, -188, 18, 5, 24)
            add("edge", -24, 123, -147, 13, 17, 22)
            add("growth", -31, 115, -151, 8, 8, 24)
            add("growth", -22, 140, -145, 10, 7, 16)
            add("coat", 2, 129, -109, 16, 5, 21)
            add("skin", 19, 127, -111, 8, 9, 24)
            add("growth", 27, 118, -101, 18, 9, 16)
            add("edge", 36, 102, -106, 9, 16, 17)
            star(-18, 139, -136, 34, 21)

    def box(role: str | int, x: int, y: int, z: int, w: int, h: int, d: int) -> None:
        origin = [x, y, z]
        size = [w, h, d]
        if min(size) <= 0:
            raise ValueError((name, origin, size))
        for other in body["cubes"]:
            if all(
                a < b + n and b < a + m
                for a, b, m, n in zip(origin, other["origin"], size, other["size"])
            ):
                raise ValueError((name, origin, size, other))
        add(role, x, y, z, w, h, d)

    bone = body
    part = "body"
    for z, depth, spans, seams in TRUNKS[name]:
        for w, y, top, role in zip(
            spans, seams, seams[1:], ["edge", "edge", "skin", "skin", "coat"]
        ):
            if name == "badlands" and z == -69 and y == 48:
                mine(box)
            else:
                box(role, -w // 2, y, z, w, top - y, depth)

    decorate(box)
    if name == "badlands":
        # Block centers on the supporting face, in the parent bone's pixel grid.
        body["props"] = [
            ["rail", 36, 64, -47],
            ["rail", 52, 64, -47],
            ["rail", 68, 64, -47],
            ["minecart", 66, 64, -47],
            ["dead_bush", 45, 106, -46],
            ["dead_bush", -46, 108, -45],
            ["dead_bush", -32, 89, 44],
        ]
        head = next(b for b in bones if b["name"] == "head")
        head["props"] = [
            ["dead_bush", -7, 117, -172],
            ["dead_bush", -5, 134, -98],
            ["dead_bush", 41, 116, -102],
        ]
    if name == "ice_starfield":
        star(12, 155, -39, 51, 59)
        star(-12, 133, 19, 32, 18)
    atlas(bones)
    # Conservative envelope of the trunk during full roll and pitch, in model pixels.
    cubes = body["cubes"]
    low = [min(c["origin"][i] for c in cubes) for i in range(3)]
    high = [max(c["origin"][i] + c["size"][i] for c in cubes) for i in range(3)]
    for cube in cubes:
        if "rotation" in cube:
            radius = math.ceil(
                math.hypot(
                    cube["origin"][1] + cube["size"][1] - cube["pivot"][1],
                    cube["size"][2],
                )
            )
            for axis in (0, 1, 2):
                low[axis] = min(low[axis], cube["pivot"][axis] - radius)
                high[axis] = max(high[axis], cube["pivot"][axis] + radius)
    x, y, z = [max(abs(a - p), abs(b - p)) for a, b, p in zip(low, high, body["pivot"])]
    padding = (
        2 + 0.15 * y + 0.02 * z,
        2 + 0.15 * x + 0.05 * z,
        2 + 0.05 * y + 0.01 * x,
    )
    layout["spawn_clearance"][0] = {
        "min": [a - p for a, p in zip(low, padding)],
        "max": [b + p for b, p in zip(high, padding)],
    }
    layout["model_bounds"] = {
        key: [compare(c[key][i] for c in layout["spawn_clearance"]) for i in range(3)]
        for key, compare in (("min", min), ("max", max))
    }
    (GEOMETRY / f"{name}.geo.json").write_text(json.dumps(model, indent=2) + "\n")


def petals(box: Box, x: int, y: int, z: int, wind: int) -> None:
    # Broken drifts catch on the lips of terraces. Keep open moss between them.
    for dx, dz, w, d in [
        (0, 0, 5, 3),
        (2, 3, 6, 4),
        (8, 4, 2, 2),
        (7, 0, 3, 2),
        (1, 9, 2, 2),
        (5, 10, 4, 3),
        (8, 15, 2, 2),
        (0, 13, 2, 2),
    ]:
        box("growth", x + dx, y, z + (dz if wind > 0 else -dz - d), w, 1, d)


def cherry_grove(box: Box) -> None:
    box(0, -20, 123, -145, 9, 20, 10)
    box(0, -33, 139, -144, 13, 7, 7)
    box(0, -15, 143, -152, 8, 9, 14)
    box("growth", -28, 152, -172, 31, 12, 28)
    box("growth", -22, 164, -165, 18, 6, 16)
    box("growth", -45, 146, -154, 17, 12, 23)
    box("growth", -51, 143, -151, 6, 9, 11)
    box("growth", -28, 152, -144, 16, 10, 21)
    box("growth", -26, 145, -129, 11, 7, 12)
    box(0, 7, 105, -199, 7, 14, 7)
    box(0, 11, 119, -198, 12, 6, 6)
    box("growth", 4, 125, -209, 22, 10, 21)
    box("growth", 15, 135, -204, 9, 5, 12)
    box("growth", 26, 122, -200, 11, 11, 16)
    box("growth", 18, 121, -188, 8, 9, 8)
    box("coat", 27, 118, -108, 14, 9, 22)
    box(0, 30, 127, -102, 6, 10, 7)
    box("growth", 24, 137, -111, 20, 9, 19)
    box("growth", 36, 133, -92, 13, 10, 9)
    box("growth", 28, 146, -105, 9, 5, 9)
    petals(box, -14, 105, -173, -1)
    petals(box, 4, 124, -151, 1)
    petals(box, -9, 124, -116, -1)
    petals(box, 7, 129, -108, 1)
    petals(box, -14, 129, -80, -1)
    petals(box, -9, 82, -211, -1)
    petals(box, 1, 82, -247, 1)
    petals(box, -16, 105, -206, 1)
    petals(box, 1, 105, -166, -1)
    petals(box, -11, 124, -152, 1)
    petals(box, -23, 123, -117, -1)
    box("growth", -8, 82, -240, 8, 1, 12)
    box("growth", 1, 82, -224, 6, 1, 8)
    box("growth", -4, 105, -200, 9, 1, 12)
    box("growth", 1, 124, -131, 10, 1, 8)
    box("growth", -6, 129, -105, 11, 1, 7)
    box("growth", 26, 115, -154, 5, 2, 13)
    box("growth", 33, 101, -142, 6, 1, 8)
    box("growth", 31, 118, -86, 4, 1, 9)


def wisteria_bough(box: Box) -> None:
    box(0, 6, 124, -148, 10, 19, 11)
    box(0, 11, 143, -158, 10, 10, 18)
    box(0, 21, 145, -155, 23, 8, 10)
    box(0, 31, 143, -145, 9, 8, 17)
    box("growth", 5, 153, -170, 26, 12, 29)
    box("growth", 13, 165, -166, 15, 6, 17)
    box("growth", 31, 153, -166, 24, 16, 32)
    box("growth", 24, 151, -134, 26, 12, 21)
    box("growth", 50, 145, -134, 14, 13, 15)
    box("growth", 20, 146, -180, 22, 11, 10)
    box("growth", 28, 137, -189, 14, 12, 9)
    box("coat", -43, 115, -154, 20, 8, 27)
    box(0, -36, 123, -143, 11, 10, 12)
    box(0, -52, 129, -138, 16, 7, 9)
    box("growth", -57, 136, -148, 27, 9, 25)
    box("growth", -61, 127, -123, 17, 12, 21)
    box("growth", -48, 121, -102, 14, 13, 15)
    box("growth", -57, 129, -102, 9, 8, 14)
    box(2, -43, 102, -101, 7, 10, 14)
    box(2, 5, 105, -187, 11, 7, 12)
    box("coat", -16, 105, -179, 18, 6, 15)
    box("growth", -14, 111, -174, 11, 5, 10)
    box(2, -14, 129, -108, 10, 5, 18)
    box("growth", -16, 134, -106, 7, 6, 9)
    box("growth", -8, 129, -87, 8, 3, 9)
    box("growth", 2, 129, -93, 6, 2, 4)
    box("edge", 10, 129, -107, 8, 5, 14)
    box(2, 19, 127, -101, 6, 8, 10)
    box("growth", 14, 129, -88, 5, 3, 8)
    box("growth", -7, 124, -136, 6, 2, 10)
    box("growth", -9, 124, -144, 4, 2, 5)
    for x, z, y, drop, width in [
        (30, -187, 137, 41, 7),
        (22, -180, 146, 29, 6),
        (45, -164, 153, 73, 8),
        (41, -144, 153, 39, 7),
        (50, -132, 145, 62, 9),
        (59, -127, 145, 33, 5),
        (-57, -146, 136, 35, 7),
        (-49, -131, 129, 52, 6),
        (-60, -120, 127, 43, 9),
        (-56, -100, 129, 29, 6),
    ]:
        split = y - drop + 13
        box("growth", x, split, z, width, drop - 13, 8)
        box(1, x + 1, split - 13, z + 1, width - 2, 13, 6)


def cherry(box: Box) -> None:
    petals(box, 9, 127, -58, 1)
    petals(box, -21, 127, -29, -1)
    petals(box, 1, 110, -21, 1)
    petals(box, -14, 98, 38, -1)
    petals(box, 1, 86, 49, 1)
    petals(box, -10, 86, 75, -1)
    petals(box, 4, 98, 12, 1)
    box("growth", -11, 86, 44, 10, 1, 11)
    box("growth", 2, 86, 67, 7, 2, 6)
    box("growth", 0, 98, 30, 11, 1, 9)
    box("growth", -11, 110, -14, 9, 1, 13)
    box("growth", 20, 100, -8, 9, 2, 13)
    box("coat", -24, 89, 10, 9, 8, 18)
    box("growth", -34, 97, 12, 18, 8, 15)
    box("growth", -31, 105, 17, 9, 5, 13)
    # A low fork, a short upwind bough and a long off-centre spray aft.
    box(0, -10, 127, -56, 16, 19, 16)
    box(0, -7, 146, -49, 13, 11, 36)
    box(0, -31, 144, -51, 21, 10, 11)
    box(0, -32, 154, -53, 12, 7, 14)
    box(0, 6, 147, -31, 27, 9, 11)
    box(0, 24, 156, -30, 10, 8, 23)
    box(0, -5, 157, -24, 11, 8, 38)
    box("growth", -59, 161, -66, 52, 17, 38)
    box("growth", -49, 178, -61, 38, 8, 28)
    box("growth", -69, 157, -54, 10, 15, 20)
    box("growth", 14, 164, -46, 48, 17, 45)
    box("growth", 26, 155, -7, 29, 9, 18)
    box("growth", 23, 181, -36, 32, 9, 26)
    box("growth", 62, 160, -32, 12, 14, 23)
    box("growth", -30, 165, -25, 44, 19, 43)
    box("growth", -22, 184, -15, 37, 10, 25)
    box("growth", -15, 158, 18, 37, 16, 29)
    box("growth", 0, 153, 47, 16, 14, 14)
    box("growth", -42, 154, -17, 12, 17, 19)
    box("growth", -54, 146, -12, 12, 15, 16)
    box("growth", -30, 156, 18, 15, 11, 19)
    box("growth", -9, 174, 18, 25, 6, 16)
    box("growth", 16, 146, 47, 16, 17, 20)
    box("growth", 27, 144, 60, 11, 2, 16)
    box("growth", 42, 151, -27, 18, 13, 14)


def fossil_bank(box: Box) -> None:
    box("skin", -16, 105, -189, 21, 8, 25)
    box("edge", -15, 113, -188, 12, 5, 18)
    box("growth", -7, 118, -182, 13, 5, 9)
    box("growth", 6, 115, -188, 6, 7, 12)
    box("coat", 11, 105, -189, 7, 10, 18)
    box("coat", 23, 115, -151, 10, 12, 25)
    box("edge", 29, 127, -149, 9, 9, 19)
    box("skin", 31, 101, -152, 15, 14, 26)
    box("skin", 33, 115, -143, 9, 12, 12)
    box("growth", 21, 127, -140, 8, 8, 11)
    box("growth", 24, 135, -139, 5, 7, 6)
    box("growth", -27, 115, -156, 4, 18, 14)
    box("growth", -38, 125, -149, 11, 11, 9)
    box("growth", -36, 136, -147, 8, 17, 9)
    box("growth", -34, 153, -143, 12, 7, 8)
    box("growth", -29, 160, -140, 6, 5, 5)
    box("coat", -23, 123, -135, 9, 15, 14)
    box("edge", -11, 124, -135, 9, 4, 16)
    box("edge", 5, 124, -134, 11, 3, 16)
    for x, z in [(-14, -109), (-11, -96), (-5, -85)]:
        box("growth", x, 129, z, 13, 6, 9)
        box("growth", x + 5, 135, z + 2, 4, 5, 4)
        box("growth", x - 4, 131, z + 3, 4, 3, 4)
    box("skin", -36, 118, -101, 9, 9, 26)
    box("edge", -29, 127, -91, 11, 6, 12)
    box("growth", -5, 82, -230, 10, 4, 16)


def sponge(box: Box, x: int, y: int, z: int, h: int) -> None:
    # A hollow lip over a darker colony, with a break on one side.
    box(3, x, y, z, 12, h, 12)
    box("growth", x, y + h, z, 12, 6, 3)
    box("growth", x, y + h, z + 9, 12, 8, 3)
    box("growth", x, y + h, z + 3, 3, 4, 6)
    box("growth", x + 9, y + h, z + 3, 3, 7, 6)


def bone_outcrop(box: Box) -> None:
    box("edge", -11, 105, -193, 23, 6, 20)
    sponge(box, -7, 111, -190, 7)
    box(3, 9, 105, -173, 8, 9, 8)
    box("skin", 23, 115, -149, 24, 7, 29)
    box("growth", 31, 101, -136, 10, 14, 16)
    box(3, 20, 123, -127, 7, 6, 8)
    sponge(box, 33, 122, -134, 12)
    sponge(box, 28, 122, -148, 6)
    box("growth", -20, 123, -152, 9, 29, 10)
    box("growth", -19, 152, -151, 6, 12, 7)
    box("growth", -39, 135, -149, 19, 8, 8)
    box("growth", -40, 143, -150, 7, 17, 8)
    box("growth", -48, 151, -149, 8, 6, 7)
    box("growth", -49, 157, -149, 5, 9, 5)
    box("growth", -37, 160, -147, 5, 10, 5)
    box("growth", -27, 143, -149, 4, 8, 6)
    box("growth", -16, 144, -142, 8, 7, 18)
    box("growth", -15, 151, -129, 6, 9, 6)
    box(3, -42, 115, -146, 19, 7, 26)
    box("growth", -52, 109, -131, 13, 6, 15)
    box("growth", -63, 97, -112, 18, 8, 28)
    box("growth", -52, 86, -104, 7, 11, 15)
    sponge(box, -62, 105, -110, 6)
    box(2, 11, 129, -98, 8, 16, 9)
    box(1, 4, 145, -107, 23, 9, 23)
    box(1, 10, 154, -102, 12, 4, 14)
    box(0, 23, 133, -92, 4, 12, 4)
    box(0, 5, 137, -105, 3, 8, 4)
    box(3, -7, 129, -107, 8, 6, 12)


def hanging_bank(box: Box) -> None:
    box("coat", -22, 123, -145, 11, 9, 21)
    box("skin", -21, 132, -138, 8, 6, 12)
    box("coat", 5, 105, -186, 13, 6, 22)
    box("coat", 1, 129, -111, 10, 4, 16)
    box("edge", -51, 67, -152, 12, 16, 29)
    box(0, -48, 43, -149, 9, 24, 13)
    box(0, -50, 34, -148, 13, 9, 31)
    box(0, -54, 22, -128, 12, 12, 11)
    box(0, -46, 27, -164, 8, 7, 21)
    box("growth", -61, 11, -137, 36, 11, 28)
    box("growth", -64, 22, -129, 10, 12, 19)
    box("growth", -56, 16, -167, 25, 11, 26)
    box("growth", -49, 6, -161, 15, 10, 17)
    box(1, -57, -12, -130, 4, 23, 6)
    box(1, -37, -3, -117, 5, 14, 4)
    box(1, -41, -8, -159, 4, 14, 5)
    box("edge", 32, 52, -161, 7, 13, 20)
    box(0, 31, 33, -153, 8, 19, 8)
    box("growth", 26, 24, -158, 18, 9, 17)
    box(1, 36, 7, -155, 4, 17, 6)
    box(0, 10, 19, -105, 10, 11, 15)
    box(0, 18, 12, -104, 19, 7, 9)
    box("growth", 26, 3, -110, 21, 9, 15)
    box(1, 31, -11, -108, 5, 14, 6)
    box(1, -18, 12, -102, 5, 18, 5)
    box(1, -8, 20, -108, 4, 10, 5)


def bone_reef(box: Box) -> None:
    for x, y, z, width, rise in [
        (-22, 127, -60, 16, 30),
        (7, 127, -45, 14, 21),
        (-18, 112, -23, 11, 17),
        (3, 93, 31, 9, 13),
    ]:
        box("growth", x, y, z, width, rise, width)
        box("growth", x + 2, y + rise, z + 2, width - 4, 7, width - 4)
        box("growth", x + 4, y + rise + 7, z + 4, width - 8, 4, width - 8)
    box("growth", -36, 141, -54, 14, 7, 7)
    box("growth", -36, 148, -54, 6, 12, 7)
    box("growth", -11, 153, -44, 7, 7, 14)
    box("growth", -9, 160, -37, 6, 9, 6)
    sponge(box, -12, 93, 48, 10)
    box("growth", 25, 79, 38, 9, 9, 22)
    sponge(box, 23, 88, 41, 6)
    box("growth", 37, 100, -62, 25, 12, 20)
    box("growth", -59, 89, -9, 27, 12, 20)
    for x, y, z in [(55, 112, -56), (-52, 101, 1), (14, 112, 2)]:
        # The last three rows of the side texture are transparent. Keep the cap
        # on the opaque rows, with a solid stem through the fringed lower tier.
        top = (y + 48) // 16 * 16
        rim = top - 13
        box(2, x - 5, y, z - 5, 10, top - 5 - y, 10)
        box(1, x - 22, rim, z - 18, 44, 8, 13)
        box(1, x - 22, rim, z + 5, 44, 8, 13)
        box(1, x - 22, rim, z - 5, 17, 8, 10)
        box(1, x + 5, rim, z - 5, 17, 8, 10)
        box(1, x - 15, top - 5, z - 12, 30, 5, 24)
        for dx, dz, drop in [(-19, -14, 18), (16, 9, 23), (12, -14, 12), (-14, 10, 15)]:
            box(0, x + dx, rim - drop, z + dz, 4, drop, 4)


def flank(
    box: Box, role: str | int, sign: int
) -> Callable[[int, int, int, int, int, int], None]:
    def place(x: int, y: int, z: int, w: int, h: int, d: int) -> None:
        box(role, x if sign > 0 else -x - w, y, z, w, h, d)

    return place


def mangrove(box: Box) -> None:
    # One broad loop and a shallower fork on the opposite bank.
    root = flank(box, 0, -1)
    root(8, 112, -17, 31, 10, 14)
    root(31, 122, -11, 14, 8, 46)
    root(37, 107, 25, 13, 15, 10)
    root(45, 83, 28, 12, 24, 12)
    root(51, 64, 35, 10, 19, 11)
    root(56, 49, 41, 10, 15, 12)
    root(47, 33, 44, 12, 16, 10)
    box(1, -69, 40, 49, 5, 9, 5)
    box(1, -68, 32, 54, 4, 10, 9)
    box(1, -61, 53, 35, 5, 6, 6)
    root(41, 11, 41, 12, 22, 11)
    root(33, 5, 52, 12, 13, 11)
    root(28, 18, 56, 11, 38, 10)
    root(34, 7, 63, 6, 11, 7)
    root(45, 58, 46, 11, 8, 18)
    root(39, 49, 59, 6, 12, 9)
    # Aerial root across the near shoulder, forking toward the jaw.
    box(0, 8, 119, -45, 26, 9, 11)
    box(0, 34, 109, -58, 12, 16, 24)
    box(0, 41, 96, -66, 23, 13, 15)
    box(0, 55, 76, -83, 11, 20, 26)
    box(0, 56, 64, -107, 9, 14, 24)
    box(0, 54, 39, -113, 9, 25, 15)
    box(1, 53, 29, -123, 7, 14, 10)
    box(1, 58, 49, -98, 6, 9, 23)
    box(1, 60, 38, -82, 5, 11, 7)
    box(0, 52, 73, -54, 9, 23, 13)
    box("edge", 52, 65, -49, 7, 8, 19)
    box(1, 61, 79, -43, 7, 9, 22)
    box(1, 63, 70, -28, 5, 9, 7)
    box(0, 5, 112, -25, 12, 13, 28)
    box(0, -5, 119, -32, 18, 12, 7)
    box("edge", 17, 112, -15, 15, 8, 18)
    box(1, 25, 104, 3, 8, 13, 18)
    box("edge", 26, 88, 20, 10, 16, 11)
    box(1, 36, 70, 24, 6, 21, 6)
    box(1, 35, 65, 30, 6, 12, 19)
    box("edge", 28, 59, 44, 7, 13, 12)
    box("edge", -8, 91, 31, 18, 8, 24)
    box("coat", -9, 99, 40, 14, 4, 11)
    box(1, -7, 103, 43, 5, 14, 5)
    box("growth", -13, 117, 40, 16, 6, 9)
    box(1, 5, 99, 35, 4, 7, 5)
    box(1, -11, 91, 59, 5, 5, 5)
    box("edge", -10, 91, 64, 10, 4, 9)
    box(1, -7, 95, 68, 4, 10, 4)
    box(0, -11, 119, -50, 19, 21, 18)
    box(0, -5, 140, -47, 36, 10, 13)
    box(0, -24, 132, -32, 19, 11, 22)
    box("growth", -33, 150, -63, 49, 17, 39)
    box("growth", 16, 150, -48, 33, 18, 33)
    box("growth", -28, 167, -51, 34, 8, 27)
    box("growth", -40, 143, -24, 25, 13, 39)
    box("growth", -55, 138, -37, 15, 15, 29)
    box("growth", -17, 156, -24, 33, 11, 26)
    box("growth", 19, 135, -15, 23, 19, 27)
    box("growth", 49, 142, -39, 12, 18, 17)
    box("growth", -12, 132, 2, 24, 19, 24)
    box("growth", -25, 131, 15, 13, 15, 18)


def mine(box: Box) -> None:
    # Slice the broad terracotta band around a tunnel open on the right.
    box("skin", -55, 48, -69, 72, 52, 44)
    box("skin", 17, 48, -69, 38, 16, 44)
    box("skin", 17, 94, -69, 38, 6, 44)
    box("skin", 17, 64, -69, 38, 30, 6)
    box("skin", 17, 64, -30, 38, 30, 5)
    box(3, 17, 64, -63, 6, 30, 33)
    box(3, 23, 64, -63, 16, 30, 5)
    box(3, 23, 64, -35, 16, 30, 5)
    box(3, 23, 89, -58, 8, 5, 23)
    timber = 2
    for x in (31, 51):
        box(timber, x, 64, -58, 5, 25, 3)
        box(timber, x, 64, -39, 5, 25, 4)
        box(timber, x, 89, -58, 5, 5, 23)
    box(timber, 50, 64, -63, 7, 25, 5)
    box(timber, 50, 64, -35, 7, 25, 5)
    box(timber, 50, 89, -63, 7, 5, 5)
    box(timber, 50, 89, -35, 7, 5, 5)
    box("edge", 55, 59, -60, 23, 5, 27)
    box(0, 55, 54, -57, 10, 5, 18)
    box("growth", 55, 94, -62, 8, 5, 21)
    box(0, 56, 91, -42, 5, 3, 6)
    box("edge", 55, 94, -41, 6, 5, 8)


def badlands_rim(box: Box) -> None:
    box("edge", -17, 105, -186, 26, 7, 22)
    box("growth", -13, 112, -179, 13, 5, 15)
    box(0, 6, 105, -197, 8, 4, 10)
    box(1, -31, 115, -148, 8, 8, 29)
    box("skin", -32, 123, -144, 16, 13, 19)
    box(0, -30, 136, -142, 12, 4, 14)
    box("growth", -31, 140, -144, 16, 5, 17)
    box("growth", -13, 129, -107, 17, 5, 18)
    box("growth", 2, 129, -89, 9, 3, 6)
    box(4, 31, 101, -152, 7, 10, 12)
    box("edge", 36, 102, -112, 15, 10, 29)
    box("growth", 36, 112, -109, 11, 4, 15)
    box("growth", 0, 82, -234, 17, 8, 24)
    box(0, -9, 82, -221, 9, 4, 13)


def badlands(box: Box) -> None:
    box(0, -40, 78, 31, 15, 6, 26)
    box("growth", -38, 84, 34, 13, 5, 20)
    box(4, -58, 75, -58, 3, 12, 14)
    box(4, -59, 69, -44, 4, 10, 9)
    # Alternating hard and soft strata under a wider capstone.
    box(0, -24, 127, -63, 43, 10, 34)
    box("edge", -22, 137, -62, 28, 9, 27)
    box(1, -20, 146, -59, 19, 6, 21)
    box("skin", -21, 152, -56, 14, 13, 15)
    box(0, -22, 165, -59, 19, 6, 19)
    box("coat", -27, 171, -62, 27, 11, 27)
    box("growth", -23, 182, -57, 20, 4, 19)
    box("skin", 6, 137, -43, 10, 12, 12)
    box(1, 4, 149, -44, 14, 6, 15)
    box("growth", 1, 155, -45, 18, 5, 17)
    box("coat", -18, 112, -25, 33, 15, 37)
    box(1, -16, 127, -25, 25, 6, 28)
    box("growth", -15, 133, -23, 20, 6, 20)
    box("growth", 37, 100, -60, 16, 6, 26)
    box("growth", -54, 100, -55, 17, 8, 23)


def soul_valley(box: Box) -> None:
    # Only two ribs complete their arc. Opposite bones have fractured below the bend.
    for x, y, z, h in [(37, 100, -64, 36), (37, 100, -38, 27)]:
        box("growth", x, y, z, 13, h, 10)
        box("growth", x + 6, y + h, z + 4, 10, 13, 13)
        box("growth", x + 4, y + h + 13, z + 11, 10, 10, 18)
        box("growth", x - 2, y + h + 23, z + 22, 12, 6, 16)
        box("growth", x - 9, y + h + 29, z + 33, 12, 5, 9)
    box("growth", 32, 89, -10, 12, 19, 10)
    box("growth", 37, 108, -6, 9, 7, 6)
    box("skin", -49, 100, -64, 12, 9, 32)
    box("edge", -36, 109, -54, 14, 9, 17)
    box("growth", -48, 109, -51, 12, 16, 12)
    box("growth", -44, 125, -50, 7, 7, 7)
    box("growth", -42, 89, -18, 10, 33, 14)
    box("growth", -49, 122, -13, 14, 16, 11)
    box("growth", -47, 138, -9, 11, 10, 20)
    box("growth", -42, 148, 5, 14, 9, 9)
    box("growth", -34, 157, 8, 8, 4, 7)
    box("growth", -40, 89, 9, 8, 17, 11)
    box("growth", -42, 106, 15, 12, 10, 11)
    box("growth", -40, 116, 21, 8, 7, 5)
    box("edge", -26, 76, 29, 5, 12, 25)
    box("skin", -21, 82, 32, 8, 12, 20)
    box("growth", -17, 94, 37, 15, 6, 11)
    box("growth", -4, 88, 47, 6, 6, 16)
    box("edge", 8, 88, 36, 6, 7, 17)
    box("edge", -5, 115, -54, 17, 6, 22)
    box("skin", 9, 104, -18, 8, 8, 16)


def wisteria(box: Box) -> None:
    box("edge", -24, 119, -48, 10, 6, 18)
    box(2, -22, 125, -44, 7, 7, 8)
    box("growth", -18, 119, -61, 6, 3, 10)
    box("growth", 11, 119, -59, 12, 4, 15)
    box("growth", 7, 119, -40, 7, 2, 5)
    box("growth", 3, 106, -23, 13, 3, 16)
    box("growth", -11, 106, -11, 6, 2, 8)
    box(2, -21, 106, 3, 11, 7, 14)
    box("growth", -10, 92, 29, 8, 4, 13)
    box("growth", 5, 82, 59, 6, 5, 9)
    box(0, -12, 119, -59, 15, 21, 16)
    box(0, -8, 140, -56, 13, 12, 37)
    box(0, 5, 137, -28, 10, 11, 52)
    box(0, 15, 132, 10, 44, 11, 13)
    box(0, 43, 143, 13, 15, 9, 44)
    box(0, -58, 143, -33, 50, 10, 12)
    box(0, -57, 133, -21, 12, 12, 62)
    box(0, 49, 141, 57, 12, 11, 46)
    for branch in [
        (-36, 153, -67, 44, 15, 42),
        (-21, 168, -60, 26, 9, 27),
        (-66, 153, -43, 30, 14, 42),
        (-65, 145, -1, 36, 16, 39),
        (-78, 141, 21, 13, 13, 25),
        (-59, 135, 41, 29, 14, 18),
        (8, 148, -40, 35, 18, 41),
        (29, 143, 1, 14, 17, 33),
        (43, 152, 0, 29, 15, 38),
        (25, 152, 38, 41, 12, 27),
        (38, 152, 65, 27, 12, 18),
        (38, 152, 83, 22, 8, 24),
        (50, 136, 103, 28, 16, 14),
        (25, 138, 35, 13, 14, 27),
        (72, 131, 10, 20, 29, 23),
    ]:
        box("growth", *branch)
    for x, z, y, h, w in [
        (62, 4, 152, 42, 9),
        (46, 27, 143, 81, 12),
        (61, 28, 152, 63, 9),
        (38, 48, 143, 122, 11),
        (53, 52, 141, 101, 12),
        (45, 69, 141, 79, 10),
        (-73, 28, 141, 108, 8),
        (-61, 13, 133, 69, 10),
        (-47, 24, 133, 93, 9),
        (-56, 45, 135, 45, 12),
        (62, 104, 136, 107, 13),
        (39, 87, 152, 59, 10),
        (79, 12, 131, 60, 10),
        (85, 23, 131, 73, 7),
    ]:
        box("growth", x, y - h // 3, z, w, h // 3, 10)
        box("growth", x + 1, y - h + 13, z + 1, w - 2, h - h // 3 - 13, 8)
        box(1, x + 2, y - h, z + 2, w - 3, 13, 6)


def redwood_shelf(box: Box) -> None:
    # Splintered stump, exposed roots stepping down over the podzol.
    box("edge", -31, 115, -150, 8, 8, 29)
    box(0, -30, 123, -148, 19, 18, 22)
    box(0, -30, 141, -147, 4, 12, 10)
    box(0, -27, 141, -137, 8, 6, 8)
    box(0, -14, 141, -146, 3, 4, 6)
    box(0, -26, 123, -163, 9, 9, 15)
    box(0, -23, 113, -175, 8, 13, 11)
    box(0, -23, 123, -164, 7, 6, 1)
    box(0, -17, 105, -190, 7, 8, 23)
    box(0, -44, 123, -142, 14, 10, 9)
    box(0, -47, 94, -146, 8, 29, 11)
    box(0, -48, 84, -135, 9, 14, 17)
    box(0, -53, 78, -131, 5, 21, 6)
    box("edge", -53, 68, -130, 14, 10, 12)
    box(1, -40, 102, -132, 9, 13, 15)
    box("coat", -41, 115, -131, 10, 8, 12)
    box(0, 6, 105, -186, 8, 17, 9)
    box("growth", -2, 122, -194, 26, 12, 25)
    box("growth", 2, 134, -190, 17, 13, 16)
    box("growth", 7, 147, -187, 7, 8, 8)
    box("growth", 24, 118, -188, 6, 12, 13)
    box("growth", 0, 119, -199, 12, 9, 5)
    box(1, 3, 124, -143, 12, 6, 14)
    box(1, 12, 124, -129, 4, 4, 6)
    box(0, 8, 129, -108, 8, 20, 9)
    box("growth", 1, 149, -115, 23, 10, 21)
    box("growth", 4, 159, -109, 14, 9, 14)
    box("growth", 9, 168, -105, 7, 8, 8)
    box(0, -13, 129, -98, 10, 8, 13)
    box("edge", -16, 129, -85, 9, 4, 6)


def umbrella_bank(box: Box) -> None:
    box("coat", 13, 105, -194, 16, 8, 26)
    box(0, 16, 113, -192, 7, 12, 8)
    box(2, 8, 125, -196, 24, 5, 18)
    box(3, 12, 130, -192, 16, 3, 9)
    box(1, 25, 118, -194, 5, 7, 5)
    box("coat", -10, 105, -181, 18, 5, 17)
    box("coat", -38, 115, -154, 15, 9, 32)
    box("coat", -22, 123, -144, 11, 7, 25)
    box(0, -21, 130, -139, 9, 21, 10)
    box(0, -33, 145, -138, 12, 6, 7)
    box(3, -45, 151, -151, 40, 7, 32)
    box(4, -39, 158, -145, 26, 4, 21)
    box(2, -53, 148, -145, 8, 8, 22)
    box(2, -41, 147, -119, 26, 8, 7)
    box(1, -49, 136, -140, 7, 12, 9)
    box(1, -32, 139, -119, 6, 8, 7)
    box(0, -37, 124, -153, 6, 8, 7)
    box(4, -41, 132, -161, 17, 4, 16)
    box(1, -22, 123, -161, 7, 5, 6)
    box("coat", 2, 129, -107, 15, 4, 24)
    box("coat", 27, 118, -105, 22, 8, 24)
    box("coat", 37, 102, -113, 10, 16, 22)
    box(1, 43, 126, -95, 7, 8, 9)
    box(1, 31, 126, -101, 9, 6, 6)
    box(0, 8, 133, -96, 5, 8, 6)
    box(3, 4, 141, -102, 15, 4, 15)


def amber_bank(box: Box) -> None:
    box(2, -36, 101, -154, 5, 13, 24)
    box(2, -28, 115, -149, 5, 10, 12)
    box(2, -44, 90, -144, 5, 10, 14)
    box("coat", -19, 123, -156, 8, 8, 39)
    box("coat", -11, 124, -152, 7, 7, 35)
    box(0, -22, 131, -149, 18, 6, 7)
    box(0, -22, 137, -148, 7, 7, 19)
    box(0, -21, 144, -137, 18, 7, 8)
    box(0, -10, 151, -150, 7, 6, 21)
    box(1, -21, 157, -153, 25, 11, 25)
    box(1, -31, 150, -143, 10, 13, 14)
    box(1, -11, 168, -152, 12, 5, 12)
    box(1, -24, 152, -128, 16, 8, 10)
    box("growth", 3, 105, -192, 13, 9, 20)
    box("growth", 18, 99, -196, 9, 6, 13)
    box("growth", 24, 91, -198, 6, 8, 6)
    box("growth", 6, 114, -187, 7, 11, 8)
    box(1, 3, 125, -190, 18, 8, 14)
    box(1, 14, 133, -185, 8, 5, 8)
    box(2, 5, 129, -98, 13, 7, 17)
    box(2, 19, 127, -105, 8, 7, 17)
    box(2, 27, 118, -101, 11, 9, 11)
    box(2, 36, 102, -107, 6, 16, 15)
    box(2, 45, 89, -109, 5, 15, 16)
    box("coat", -16, 129, -111, 14, 4, 14)


def redwood(box: Box) -> None:
    box(0, -17, 127, -62, 35, 20, 29)
    box(0, -18, 147, -63, 14, 24, 18)
    box(0, -21, 171, -66, 12, 15, 15)
    box(0, 4, 147, -45, 14, 17, 15)
    box(0, 8, 164, -41, 10, 12, 14)
    box(0, -29, 127, -56, 12, 10, 15)
    box(0, 18, 127, -48, 14, 10, 14)
    box(0, 3, 127, -33, 10, 10, 19)
    box(0, 4, 112, -25, 12, 15, 22)
    box(1, -36, 117, -65, 7, 13, 16)
    box(1, -19, 112, -21, 16, 11, 17)
    box(0, -17, 112, 6, 8, 22, 8)
    box("growth", -31, 134, -2, 35, 12, 25)
    box("growth", -26, 146, 0, 22, 14, 19)
    box("growth", -21, 160, 4, 12, 11, 11)
    box("growth", -34, 131, 5, 3, 10, 15)
    box("growth", -18, 131, 23, 17, 11, 7)
    box(0, 6, 93, 37, 8, 14, 8)
    box("growth", -5, 107, 33, 28, 12, 19)
    box("growth", 3, 119, 36, 16, 9, 14)
    box("growth", 7, 128, 38, 8, 8, 9)
    box("growth", 10, 105, 52, 11, 9, 9)


def ice_starfield(box: Box) -> None:
    box("growth", -3, 134, -57, 26, 9, 34)
    box("edge", 1, 143, -50, 22, 22, 22)
    box("skin", -22, 116, 3, 21, 8, 24)
    box("edge", -21, 124, 7, 18, 17, 20)
    box("coat", -20, 141, 12, 13, 5, 13)
    box("growth", 4, 101, 53, 12, 16, 18)
    box(0, 8, 117, 57, 7, 8, 8)
    box("skin", 19, 93, 36, 12, 14, 18)
    box("coat", 20, 107, 40, 9, 5, 11)
    box("edge", -53, 103, -56, 12, 19, 21)
    box("growth", -47, 122, -55, 15, 11, 18)
    box("growth", 41, 103, -45, 11, 10, 21)
    box("coat", 42, 113, -40, 7, 4, 13)


def umbrella(box: Box) -> None:
    box("coat", -25, 115, 14, 16, 6, 22)
    box(1, -21, 121, 19, 8, 8, 10)
    box(1, -13, 121, 27, 5, 5, 7)
    box(0, 4, 99, 54, 8, 17, 9)
    box(3, -5, 116, 48, 29, 7, 21)
    box(2, 1, 123, 52, 17, 4, 13)
    box(1, 15, 108, 60, 6, 8, 7)
    box(0, -10, 127, -52, 19, 28, 19)
    box(0, -7, 155, -46, 16, 11, 52)
    box(0, -13, 166, -25, 24, 10, 36)
    box(0, -43, 166, -11, 30, 10, 13)
    box(0, 11, 166, -10, 39, 10, 13)
    box(0, -6, 166, 11, 14, 10, 22)
    # A continuous membrane covers the branching ribs and wraps over the rim.
    box("growth", -56, 176, -46, 112, 11, 84)
    box(2, -38, 187, -30, 72, 7, 51)
    box("growth", -40, 170, -66, 80, 12, 20)
    box("growth", -41, 170, 38, 82, 12, 22)
    for sign in (-1, 1):
        rim = flank(box, 3, sign)
        rim(56, 168, -35, 19, 14, 63)
        flank(box, 4, sign)(75, 163, -22, 9, 12, 38)
        rim(40, 171, -54, 16, 11, 8)
        rim(41, 171, 38, 15, 11, 10)
    for x, y, z, w, depth in [
        (-66, 168, -24, 14, 12),
        (-54, 176, 8, 15, 19),
        (-32, 170, 39, 16, 11),
        (19, 170, -60, 15, 15),
        (43, 176, -32, 12, 14),
        (58, 168, 7, 15, 17),
        (24, 170, 41, 12, 11),
    ]:
        box(1, x, y - depth, z, w, depth, 13)


def amber(box: Box) -> None:
    # Each section of the helix turns a quarter around the hollow centre.
    for y in (127, 151):
        box(0, -16, y, -60, 33, 6, 12)
        box(0, 5, y + 6, -60, 12, 6, 32)
        box(0, -16, y + 12, -40, 33, 6, 12)
        box(0, -16, y + 18, -60, 12, 6, 32)
    box(1, -34, 175, -65, 42, 14, 37)
    box(1, 8, 169, -53, 22, 16, 23)
    box(1, -19, 171, -28, 33, 11, 18)
    root = flank(box, "growth", -1)
    root(24, 103, -23, 17, 9, 24)
    root(33, 92, 1, 8, 18, 12)
    root(33, 89, 13, 8, 9, 28)
    root(34, 62, 34, 6, 27, 9)
    root(35, 56, 37, 5, 6, 24)
    root(35, 22, 54, 5, 34, 6)
    root(35, 16, 56, 5, 6, 10)
    root(36, 9, 63, 4, 7, 4)
    box("growth", 13, 112, -21, 20, 8, 12)
    box("growth", 33, 101, -20, 10, 14, 10)
    box("growth", 35, 92, -43, 11, 12, 18)
    box("growth", 36, 93, -25, 9, 8, 15)
    box("growth", 46, 76, -42, 9, 24, 9)
    box("growth", 46, 70, -57, 7, 9, 15)
    box("growth", 45, 91, -18, 7, 12, 9)
    box("growth", 42, 84, -11, 8, 7, 31)
    box(2, 26, 76, 29, 12, 12, 23)
    box(2, 29, 62, 40, 7, 14, 21)
    box(2, 29, 53, 61, 5, 12, 14)
    box(2, 14, 88, 36, 18, 8, 13)
    box(2, 7, 96, 41, 10, 6, 12)
    box(0, -7, 96, 54, 8, 13, 11)
    box(0, -6, 109, 48, 14, 6, 13)
    box(1, -1, 115, 42, 19, 12, 18)
    box(1, 8, 110, 60, 14, 10, 11)


def upside_down(box: Box) -> None:
    box("coat", -29, 127, -67, 34, 10, 37)
    box("skin", -26, 137, -62, 16, 7, 25)
    box("coat", -19, 112, -23, 21, 8, 26)
    box(0, 6, 93, 26, 45, 11, 21)
    box(0, 38, 71, 28, 17, 22, 17)
    box(0, 43, 28, 31, 16, 43, 16)
    box(0, 47, 20, 29, 38, 8, 14)
    box(0, 45, 12, 32, 14, 8, 31)
    box(0, 45, -4, 47, 14, 16, 14)
    box("growth", 22, -23, 34, 52, 19, 42)
    box("growth", 64, -4, 23, 33, 24, 36)
    box("growth", 38, -32, 42, 28, 9, 25)
    box("growth", 74, -11, 19, 17, 7, 29)
    box("growth", 15, -11, 27, 28, 13, 7)
    box(1, 31, -45, 41, 5, 22, 6)
    box(1, 79, -26, 29, 4, 15, 5)
    box(0, -29, 3, -22, 14, 10, 13)
    box(0, -46, -5, -21, 28, 8, 10)
    box("growth", -55, -16, -24, 29, 11, 24)
    box("growth", -41, -11, 0, 19, 9, 14)
    box(1, -47, -41, -15, 5, 25, 5)
    box(1, -29, -22, 5, 4, 11, 5)
    box(1, -7, 1, -53, 5, 19, 6)
    box(1, 3, 9, -48, 4, 11, 5)
    box(1, 11, -8, -17, 5, 21, 6)
    box(1, 7, 1, -5, 4, 12, 6)
    box("coat", -16, 93, 51, 23, 7, 16)
    box("edge", -18, 100, 57, 12, 4, 9)


def mangrove_bank(box: Box) -> None:
    box("edge", -19, 123, -162, 26, 7, 9)
    box("skin", -15, 105, -181, 22, 9, 17)
    box("edge", -16, 114, -171, 21, 8, 7)
    box(0, -17, 118, -182, 8, 18, 11)
    box(0, -17, 130, -171, 10, 8, 19)
    box(0, -22, 138, -166, 10, 13, 9)
    box("growth", -34, 151, -174, 28, 12, 22)
    box("growth", -42, 145, -161, 8, 13, 21)
    box("growth", -23, 146, -152, 17, 12, 12)
    box("growth", -15, 163, -171, 8, 5, 15)
    box(1, -39, 126, -154, 4, 19, 6)
    box(0, -33, 125, -176, 16, 9, 9)
    box(0, -39, 106, -180, 9, 19, 12)
    box(1, -37, 96, -187, 7, 13, 7)
    box(1, -32, 93, -194, 8, 8, 7)
    box(0, -38, 95, -168, 10, 11, 4)
    box(1, -12, 111, -196, 6, 12, 14)
    box("edge", -11, 105, -202, 10, 6, 14)
    box(1, 11, 105, -189, 4, 11, 5)
    box(1, 6, 105, -186, 3, 6, 3)
    box("edge", 23, 115, -148, 14, 8, 26)
    box("skin", 31, 101, -145, 11, 14, 19)
    box(1, 27, 123, -143, 6, 12, 6)
    box("growth", 24, 135, -148, 14, 7, 14)
    box(1, 23, 123, -131, 4, 7, 5)
    box("skin", -10, 129, -108, 16, 3, 14)
    box("edge", 6, 129, -106, 9, 4, 21)
    box(1, 9, 133, -93, 4, 12, 5)
    box(1, 9, 133, -101, 3, 7, 4)
    box(1, 1, 129, -87, 3, 4, 3)
    box("edge", -34, 118, -110, 7, 8, 18)
    box(1, -31, 126, -103, 4, 11, 7)
    box(1, -37, 126, -108, 6, 5, 6)
    box("edge", 1, 82, -222, 14, 9, 14)
    box(1, 6, 91, -216, 5, 7, 4)


FORELANDS = {
    "redwood": redwood_shelf,
    "umbrella": umbrella_bank,
    "amber": amber_bank,
    "upside_down": hanging_bank,
    "bone_reef": bone_outcrop,
    "soul_valley": fossil_bank,
    "cherry": cherry_grove,
    "wisteria": wisteria_bough,
    "badlands": badlands_rim,
    "mangrove": mangrove_bank,
}


def main() -> None:
    layouts = json.loads(LAYOUT.read_text())
    habitat(
        layouts,
        "cherry",
        cherry,
        surface("granite"),
        surface("calcite"),
        surface("moss_block"),
        surface("cherry_leaves"),
        surface("cherry_log"),
        surface("diorite"),
    )
    habitat(
        layouts,
        "bone_reef",
        bone_reef,
        surface("betternether:bone_block"),
        surface("bone_block_side", "bone_block_top"),
        surface("betternether:bone_block"),
        surface("bone_block_side", "bone_block_top"),
        surface("betternether:jellyfish_nether_mushroom_stem"),
        surface(
            "betternether:jellyfish_mushroom_side",
            "betternether:jellyfish_mushroom_top",
            "betternether:jellyfish_mushroom_bottom",
        ),
        surface("bone_block_side", "bone_block_top"),
        surface("betternether:bone_mycelium"),
    )
    habitat(
        layouts,
        "mangrove",
        mangrove,
        surface("mud"),
        surface("muddy_mangrove_roots_side", "muddy_mangrove_roots_top"),
        surface("moss_block"),
        surface("mangrove_leaves"),
        surface("mangrove_log"),
        surface("mangrove_roots_side", "mangrove_roots_top"),
    )
    habitat(
        layouts,
        "badlands",
        badlands,
        surface("terracotta"),
        surface("orange_terracotta"),
        surface("brown_terracotta"),
        surface("red_sand"),
        surface("red_terracotta"),
        surface("white_terracotta"),
        surface("dark_oak_log", "dark_oak_log_top"),
        surface("blackstone"),
        surface("gold_ore"),
    )
    habitat(
        layouts,
        "soul_valley",
        soul_valley,
        surface("soul_soil"),
        surface("soul_sand"),
        surface("basalt_side", "basalt_top"),
        surface("bone_block_side", "bone_block_top"),
    )
    habitat(
        layouts,
        "wisteria",
        wisteria,
        surface("tuff"),
        surface("calcite"),
        surface("moss_block"),
        surface("natures_spirit:purple_wisteria_leaves"),
        surface("natures_spirit:wisteria_log"),
        surface("natures_spirit:purple_wisteria_vines"),
        surface("amethyst_block"),
    )
    habitat(
        layouts,
        "redwood",
        redwood,
        surface("tuff"),
        surface("rooted_dirt"),
        surface("podzol_side", "podzol_top", "dirt"),
        surface("natures_spirit:redwood_leaves"),
        surface("natures_spirit:redwood_log", "natures_spirit:redwood_log_top"),
        surface("andesite"),
    )
    habitat(
        layouts,
        "ice_starfield",
        ice_starfield,
        surface("end_stone"),
        surface("betterend:ancient_emerald_ice"),
        surface("betterend:dense_snow"),
        surface("betterend:dense_emerald_ice"),
        surface("betterend:emerald_ice"),
    )
    habitat(
        layouts,
        "umbrella",
        umbrella,
        surface("end_stone"),
        surface("betterend:flavolite"),
        surface("betterend:jungle_moss_side", "betterend:jungle_moss_top", "end_stone"),
        surface("betterend:umbrella_tree_membrane_3"),
        surface("betterend:umbrella_tree_log_side"),
        surface("betterend:umbrella_tree_cluster"),
        surface("betterend:umbrella_tree_membrane_0"),
        surface("betterend:umbrella_tree_membrane_5"),
        surface("betterend:umbrella_tree_membrane_7"),
    )
    habitat(
        layouts,
        "amber",
        amber,
        surface("betterend:flavolite"),
        surface("end_stone"),
        surface("betterend:amber_moss_side_1", "betterend:amber_moss_top", "end_stone"),
        surface("betterend:helix_tree_log_side"),
        surface("betterend:helix_tree_log_side"),
        surface("betterend:helix_tree_leaves"),
        surface("betterend:amber_ore"),
    )
    habitat(
        layouts,
        "upside_down",
        upside_down,
        surface("netherrack"),
        surface("blackstone"),
        surface(
            "betternether:nether_moss_side",
            "betternether:nether_moss_top",
            "netherrack",
        ),
        surface("betternether:anchor_tree_leaves"),
        surface("betternether:anchor_tree_log_side"),
        surface("betternether:anchor_tree_vine"),
    )
    LAYOUT.write_text(json.dumps(layouts, indent=2) + "\n")


if __name__ == "__main__":
    main()
