"""Rebuild the relief on the original whales in place, retaining their painted UVs."""

import json
from pathlib import Path

ASSETS = Path(__file__).resolve().parents[1] / "main/resources/assets/sky_fauna"


class Surface:
    """Place one connected outcrop at a time, in model pixels on a single moving bone."""

    def __init__(self, bone, layout):
        self.name = bone["name"]
        self.cubes = bone["cubes"]
        self.layout = layout
        self.slots = {
            slot["side"].split("/")[-1]: i for i, slot in enumerate(layout["slots"])
        }
        previous = [
            d["cube"]
            for d in layout["decorations"]
            if d["bone"] == self.name and d.get("relief")
        ]
        if previous:
            if previous != list(range(previous[0], len(self.cubes))):
                raise ValueError(f"Unexpected edits after {self.name} relief")
            del self.cubes[previous[0] :]

    def __call__(self, material, x, y, z, w, h, d):
        cube = {"origin": [x, y, z], "size": [w, h, d]}
        if min(w, h, d) <= 0:
            raise ValueError(cube)
        supported = False
        for other in self.cubes:
            if "rotation" in other or not min(other["size"]):
                continue
            overlaps = [
                min(a + u, b + v) - max(a, b)
                for a, u, b, v in zip(
                    cube["origin"], cube["size"], other["origin"], other["size"]
                )
            ]
            if min(overlaps) > 0:
                raise ValueError(
                    f"{self.name} overlap {cube} with {other['origin']} {other['size']}"
                )
            if min(overlaps) == 0 and overlaps.count(0) == 1:
                supported = True
        if not supported:
            raise ValueError(f"Detached {self.name} {cube}")
        paint = {"bone": self.name, "cube": len(self.cubes), "relief": True}
        if material in ("skin", "coat", "growth", "edge"):
            paint["role"] = material
            if (
                material == "growth"
                and self.layout["variety"] == "rooted"
                and max(w, d) > h
            ):
                paint["axis"] = "x" if w > d else "z"
        else:
            paint["slot"] = self.slots[material]
        self.layout["decorations"].append(paint)
        self.cubes.append(cube)


def pack_faces(bones):
    # The original planes can have signed UVs. Preserve them and place new
    # rectangles in the remaining atlas gaps, with a one-pixel gutter.
    rows = [0] * 1024
    pending = []
    for bone in bones:
        for cube in bone["cubes"]:
            if "uv" in cube:
                for f in cube["uv"].values():
                    x, y = map(int, f["uv"])
                    w, h = map(int, f["uv_size"])
                    mask = ((1 << (abs(w) + 2)) - 1) << min(x, x + w)
                    for row in range(
                        max(0, min(y, y + h) - 1), min(1024, max(y, y + h) + 1)
                    ):
                        rows[row] |= mask
                continue
            w, h, d = cube["size"]
            cube["uv"] = {}
            for side, size in (
                ("north", [w, h]),
                ("south", [w, h]),
                ("east", [d, h]),
                ("west", [d, h]),
                ("up", [w, d]),
                ("down", [w, d]),
            ):
                cube["uv"][side] = {"uv_size": size}
                pending.append(cube["uv"][side])

    for f in sorted(pending, key=lambda face: -face["uv_size"][1]):
        w, h = f["uv_size"]
        span = ((1 << w) - 1) << 1
        for y in range(1024 - h, -1, -1):
            occupied = 0
            for row in rows[y : y + h]:
                occupied |= row
            x = 0
            while x + w <= 1024 and (collision := occupied & (span << x)):
                x = collision.bit_length() - 1
            if x + w <= 1024:
                f["uv"] = [x, y]
                for i in range(max(0, y - 1), min(1024, y + h + 1)):
                    rows[i] |= ((1 << (w + 2)) - 1) << x
                break
        else:
            raise ValueError("Insufficient room on texture atlas")


def stone(head, body):
    # Recut the two repeated square stacks into a low fault and a high broken spine.
    head.cubes[96:99] = [
        {"origin": [-4, 116, -118], "size": [21, 6, 29]},
        {"origin": [9, 122, -112], "size": [18, 4, 17]},
        {"origin": [16, 116, -89], "size": [12, 4, 12]},
    ]
    body.cubes[60:63] = [
        {"origin": [-34, 121, -66], "size": [24, 16, 38]},
        {"origin": [-31, 137, -51], "size": [17, 21, 18]},
        {"origin": [-20, 121, -28], "size": [16, 8, 7]},
    ]
    # Break the paired inlaid veins without punching holes through the cheek.
    for face in head.layout["decorations"]:
        if face["cube"] in {
            "head": (102, 103, 104, 105, 108, 116, 117),
            "body": (66, 67, 70, 71, 75, 79),
        }.get(face["bone"], ()):
            face.pop("slot", None)
            face["role"] = "skin"
    head("iron_ore", 48, 65, -115, 5, 12, 16)
    head("andesite", 48, 74, -99, 6, 9, 13)
    head("copper_ore", -51, 71, -162, 4, 11, 11)
    body("copper_ore", -55, 66, -43, 4, 11, 16)
    body("andesite", -57, 77, -46, 6, 8, 11)
    body("iron_ore", 51, 70, -52, 5, 14, 17)
    body("andesite", -10, 121, -56, 9, 11, 22)
    body("skin", -23, 137, -62, 12, 9, 11)
    # The exposed copper seam breaks into smaller andesite scree towards the snout.
    head("andesite", 5, 101, -202, 21, 7, 24)
    head("copper_ore", 10, 108, -195, 15, 11, 17)
    head("skin", 13, 119, -192, 10, 5, 12)
    head("skin", 19, 101, -210, 9, 4, 8)
    head("cobblestone", -5, 101, -195, 10, 5, 13)
    head("andesite", -14, 101, -191, 8, 3, 6)
    head("copper_ore", 13, 113, -176, 17, 9, 14)
    head("andesite", 15, 122, -174, 11, 6, 10)
    head("skin", 28, 105, -162, 13, 15, 21)
    head("andesite", 30, 120, -157, 10, 4, 13)
    head("copper_ore", 37, 92, -150, 9, 10, 16)
    head("cobblestone", 41, 92, -161, 7, 7, 11)
    head("deepslate", -37, 108, -112, 9, 7, 28)
    head("coal_ore", -39, 115, -106, 11, 9, 15)
    head("andesite", -35, 124, -105, 9, 4, 10)

    body("deepslate", 21, 121, -60, 17, 9, 23)
    body("coal_ore", 24, 130, -54, 12, 12, 14)
    body("skin", 27, 142, -52, 9, 4, 10)
    body("andesite", 30, 111, -37, 11, 13, 12)
    body("coal_ore", 40, 93, -44, 9, 12, 18)
    body("deepslate", -37, 105, -14, 9, 10, 24)
    body("iron_ore", -39, 115, -9, 17, 18, 16)
    body("andesite", -37, 133, -7, 11, 6, 12)
    body("cobblestone", -24, 115, 7, 14, 10, 15)
    body("skin", -18, 125, 9, 6, 5, 8)
    body("andesite", -25, 101, 30, 16, 8, 18)
    body("iron_ore", -20, 109, 31, 8, 5, 13)
    body("andesite", -15, 101, 48, 12, 6, 12)
    body("cobblestone", -7, 101, 61, 8, 3, 7)


def chalk(head, body):
    # An undercut arch above a narrower strip of tuff.
    head("tuff", -23, 123, -209, 18, 5, 9)
    head("skin", -20, 128, -208, 11, 14, 8)
    head("tuff", -18, 123, -180, 15, 4, 12)
    head("skin", -16, 127, -180, 14, 15, 13)
    head("skin", -19, 142, -203, 10, 5, 8)
    head("skin", -18, 142, -185, 12, 5, 13)
    head("calcite", -21, 147, -207, 15, 7, 33)
    head("moss_block", -18, 154, -195, 10, 3, 20)
    head("skin", -15, 154, -205, 7, 4, 10)
    head("calcite", 17, 114, -198, 13, 7, 25)
    head("skin", 19, 121, -182, 11, 5, 13)
    head("tuff", 23, 100, -205, 8, 7, 29)
    head("skin", -30, 128, -143, 7, 5, 25)
    head("moss_block", -28, 133, -139, 5, 2, 14)

    body("tuff", 30, 110, -43, 9, 9, 17)
    body("skin", 30, 119, -42, 12, 7, 15)
    body("calcite", 23, 113, -9, 14, 6, 20)
    body("skin", 19, 119, -7, 16, 9, 17)
    body("moss_block", 21, 128, -4, 15, 3, 11)
    body("tuff", 12, 103, 24, 14, 5, 28)
    body("skin", 9, 108, 27, 17, 13, 17)
    body("skin", 11, 108, 44, 11, 8, 11)
    body("calcite", 7, 121, 24, 20, 5, 24)
    body("moss_block", 8, 126, 31, 12, 3, 15)
    body("skin", 4, 103, 55, 14, 7, 14)
    body("calcite", 1, 110, 56, 12, 3, 11)


def granite(head, body):
    # The geode rind wraps onto the brow. Its open side faces the flank.
    head("diorite", -26, 123, -190, 18, 8, 30)
    head("calcite", -30, 131, -187, 14, 4, 26)
    head("amethyst_block", -28, 135, -183, 11, 5, 17)
    head("calcite", -17, 135, -187, 5, 15, 26)
    head("amethyst_block", -22, 140, -177, 5, 9, 7)
    head("calcite", -27, 135, -187, 10, 10, 4)
    head("calcite", -29, 135, -166, 12, 14, 5)
    head("skin", -12, 135, -186, 7, 16, 25)
    head("skin", -17, 151, -181, 12, 5, 19)
    head("diorite", -7, 123, -178, 11, 5, 19)
    head("skin", -21, 99, -207, 14, 14, 12)
    head("calcite", -18, 113, -204, 11, 4, 9)
    head("skin", -10, 99, -215, 12, 8, 8)
    head("diorite", 27, 114, -179, 13, 11, 19)
    head("skin", 24, 125, -173, 11, 8, 14)

    body("diorite", 18, 121, -13, 17, 11, 29)
    body("calcite", 17, 132, -8, 17, 5, 22)
    body("amethyst_block", 22, 137, -7, 12, 8, 14)
    body("skin", 13, 137, -11, 9, 15, 21)
    body("diorite", 19, 145, 10, 8, 5, 5)
    body("calcite", 11, 121, 16, 15, 5, 13)
    body("amethyst_block", 15, 126, 16, 8, 7, 8)
    body("diorite", 7, 100, 30, 16, 12, 19)
    body("skin", 5, 112, 30, 18, 8, 14)
    body("calcite", 6, 120, 30, 14, 4, 9)
    body("skin", 3, 100, 49, 13, 6, 16)
    body("diorite", -3, 100, 57, 6, 4, 12)


def sandstone(head, body):
    # Eroded ledges on opposite banks of a meandering wash.
    head("sand", -12, 82, -208, 12, 5, 22)
    head("sandstone_bottom", -8, 87, -202, 9, 4, 16)
    head("sand", -4, 91, -198, 6, 3, 12)
    head("sand", 2, 93, -207, 4, 4, 18)
    head("skin", 12, 102, -203, 12, 7, 10)
    head("sand", 10, 109, -201, 11, 3, 9)
    head("sandstone_bottom", 11, 97, -103, 19, 4, 27)
    head("skin", 17, 101, -107, 15, 10, 20)
    head("sand", 14, 111, -103, 17, 4, 15)
    head("skin", 6, 97, -84, 5, 5, 11)
    head("sand", 11, 101, -86, 12, 3, 10)
    head("sandstone_bottom", -23, 97, -97, 14, 5, 24)
    head("skin", -19, 102, -91, 14, 6, 15)

    body("sand", 17, 98, -59, 15, 6, 31)
    body("sandstone_bottom", 19, 104, -51, 15, 5, 18)
    body("skin", 24, 109, -52, 10, 8, 14)
    body("sand", 22, 117, -50, 11, 3, 11)
    body("sandstone_bottom", -28, 93, -7, 23, 6, 20)
    body("skin", -30, 99, -6, 16, 9, 17)
    body("sand", -27, 108, -4, 15, 4, 16)
    body("sand", -21, 93, 13, 19, 6, 15)
    body("sandstone_bottom", -19, 99, 13, 13, 5, 10)
    body("skin", -13, 85, 28, 15, 14, 23)
    body("sand", -14, 99, 28, 12, 4, 16)
    body("sand", -14, 85, 51, 11, 6, 12)
    body("skin", 12, 85, 36, 9, 8, 21)
    body("sand", 9, 93, 40, 12, 4, 13)


def dripstone(head, body):
    # Two unequal curtains leave a window around the hanging point.
    head("tuff", 3, 94, -212, 12, 5, 32)
    head("skin", 5, 99, -210, 11, 24, 7)
    head("skin", 2, 99, -187, 14, 24, 11)
    head("skin", 2, 123, -211, 16, 6, 32)
    head("tuff", 5, 129, -204, 14, 5, 21)
    head("skin", 7, 134, -196, 8, 5, 11)
    head("skin", 7, 117, -202, 8, 6, 9)
    head("skin", 9, 111, -200, 4, 6, 5)
    head("skin", 3, 99, -197, 6, 6, 6)
    head("skin", 4, 105, -195, 3, 4, 3)
    head("tuff", -17, 94, -194, 12, 6, 16)
    head("skin", -16, 100, -192, 7, 13, 8)
    head("skin", -15, 113, -191, 4, 7, 5)
    head("tuff", 19, 104, -114, 10, 7, 30)
    head("skin", 21, 111, -102, 9, 17, 14)
    head("skin", 23, 128, -99, 5, 8, 7)

    body("tuff", -29, 113, -54, 16, 8, 28)
    body("skin", -26, 121, -42, 10, 13, 12)
    body("skin", -24, 134, -38, 5, 6, 6)
    body("skin", -21, 121, -52, 7, 7, 8)
    body("tuff", -22, 104, -12, 14, 5, 30)
    body("skin", -23, 109, -8, 12, 12, 14)
    body("skin", -21, 121, -6, 8, 10, 9)
    body("skin", -20, 131, -5, 4, 5, 5)
    body("skin", -17, 109, 8, 7, 8, 9)
    body("tuff", -13, 90, 28, 13, 8, 25)
    body("skin", -10, 98, 32, 9, 10, 14)
    body("skin", -7, 108, 33, 5, 9, 7)
    body("skin", -6, 90, 53, 6, 5, 7)


def basalt(head, body):
    def col(surface, x, y, z, width, height):
        surface("skin", x, y, z, width, height, width)
        surface("smooth_basalt", x + 1, y + height, z + 1, width - 2, 4, width - 2)

    for x, y, z, width, height in (
        (-16, 96, -213, 11, 13),
        (-5, 96, -207, 8, 9),
        (-21, 123, -198, 13, 18),
        (-8, 123, -196, 11, 11),
        (-19, 123, -185, 14, 26),
        (-31, 114, -192, 9, 22),
        (24, 114, -181, 12, 29),
        (28, 128, -158, 10, 32),
        (33, 128, -147, 8, 12),
        (24, 146, -108, 13, 23),
        (22, 146, -95, 12, 11),
        (13, 146, -96, 9, 6),
    ):
        col(head, x, y, z, width, height)
    for x, y, z, width, height in (
        (-39, 135, -57, 9, 16),
        (-42, 135, -47, 11, 35),
        (-40, 135, -36, 9, 39),
        (-34, 117, -7, 9, 34),
        (-25, 128, -5, 12, 25),
        (-21, 128, 7, 11, 16),
        (-10, 128, 16, 8, 8),
        (17, 128, 3, 10, 12),
        (25, 117, 13, 9, 17),
        (6, 102, 25, 13, 22),
        (1, 102, 38, 12, 14),
        (7, 102, 50, 10, 9),
        (6, 102, 60, 7, 4),
    ):
        col(body, x, y, z, width, height)


def lava(head, body):
    # Overflow at the broken west rim, cooling from lava into magma and blackstone.
    head("lava_flow", -25, 133, -152, 6, 6, 10)
    head("lava_flow", -40, 139, -152, 18, 3, 10)
    head("lava_flow", -47, 122, -151, 8, 17, 9)
    head("lava_flow", -50, 119, -149, 4, 3, 7)
    head("lava_flow", -53, 89, -149, 6, 30, 7)
    head("magma", -57, 89, -142, 10, 5, 13)
    head("blackstone", -55, 94, -141, 8, 9, 9)
    head("smooth_basalt", -56, 89, -156, 9, 12, 7)
    head("magma", -25, 122, -189, 12, 3, 9)
    head("blackstone", -34, 122, -188, 9, 6, 8)
    head("magma", -21, 101, -197, 7, 21, 8)
    head("blackstone", -18, 101, -202, 11, 8, 5)
    head("blackstone", 19, 113, -87, 15, 12, 14)
    head("smooth_basalt", 26, 125, -85, 9, 6, 9)

    body("blackstone", -16, 117, -63, 13, 4, 24)
    body("smooth_basalt", 9, 117, -47, 14, 4, 26)
    body("magma", 23, 117, -39, 11, 3, 10)
    body("lava_flow", -4, 106, -18, 9, 11, 8)
    body("lava_flow", -15, 106, -10, 18, 3, 9)
    body("magma", -20, 106, -5, 5, 4, 15)
    body("lava_flow", -15, 106, -1, 7, 3, 19)
    body("magma", -9, 106, 18, 18, 3, 9)
    body("blackstone", -28, 106, 10, 13, 7, 10)
    body("blackstone", -21, 113, 13, 8, 4, 6)
    body("smooth_basalt", -4, 106, 6, 16, 6, 12)
    body("magma", 2, 94, 27, 7, 14, 8)
    body("magma", -3, 94, 35, 12, 4, 12)
    body("blackstone", 9, 94, 32, 9, 10, 15)
    body("smooth_basalt", -7, 94, 47, 8, 6, 17)


def moss(head, body):
    # A moist low point between two uneven moss banks.
    head("mud", -15, 89, -201, 16, 3, 19)
    head("rooted_dirt", -27, 89, -204, 12, 7, 24)
    head("coat", -29, 96, -199, 15, 5, 19)
    head("mossy_cobblestone", -28, 101, -193, 9, 8, 12)
    head("coat", -27, 109, -191, 10, 3, 9)
    head("coat", -15, 89, -206, 17, 4, 5)
    head("mud", -9, 89, -182, 11, 2, 4)
    head("mossy_cobblestone", 25, 101, -156, 13, 13, 21)
    head("coat", 22, 114, -157, 16, 5, 18)
    head("azalea_leaves", 24, 119, -152, 13, 9, 14)
    head("azalea_leaves", 13, 119, -148, 11, 5, 8)
    head("coat", 17, 101, -124, 18, 6, 7)
    head("rooted_dirt", -31, 105, -100, 14, 8, 25)
    head("coat", -34, 113, -96, 16, 5, 16)
    head("azalea_leaves", -26, 118, -91, 12, 6, 12)

    body("rooted_dirt", -34, 101, -16, 18, 8, 33)
    body("coat", -35, 109, -13, 17, 6, 25)
    body("mossy_cobblestone", -31, 115, -6, 12, 9, 13)
    body("coat", -29, 124, -5, 11, 3, 9)
    body("mud", -16, 101, 8, 16, 3, 9)
    body("coat", -24, 101, 17, 18, 6, 9)
    body("coat", -23, 89, 27, 15, 8, 27)
    body("azalea_leaves", -21, 97, 30, 12, 9, 17)
    body("azalea_leaves", -11, 97, 47, 11, 6, 7)
    body("coat", -14, 89, 54, 14, 4, 11)


def rooted(head, body):
    # A washed-out root fan, with soil still hanging under the bent trunk.
    head("coarse_dirt", 20, 124, -158, 12, 9, 28)
    head("growth", 21, 133, -154, 8, 17, 10)
    head("growth", 18, 150, -151, 11, 7, 22)
    head("growth", 16, 124, -130, 8, 26, 8)
    head("stripped_oak_log", 23, 157, -146, 8, 8, 12)
    head("growth", 28, 133, -143, 14, 6, 7)
    head("growth", 36, 114, -143, 6, 19, 7)
    head("growth", 36, 108, -139, 12, 6, 15)
    head("growth", 45, 91, -135, 5, 17, 8)
    head("coarse_dirt", 18, 129, -106, 14, 9, 23)
    head("coat", 21, 138, -102, 14, 5, 15)
    head("growth", 25, 143, -99, 6, 17, 6)
    head("azalea_leaves", 17, 160, -109, 20, 12, 21)
    head("flowering_azalea_leaves", 21, 172, -104, 13, 6, 12)

    body("coarse_dirt", -31, 116, -15, 22, 9, 35)
    body("growth", -25, 125, -9, 11, 25, 13)
    body("growth", -26, 150, -8, 7, 8, 6)
    body("stripped_oak_log", -19, 150, -4, 5, 4, 8)
    body("growth", -19, 125, 4, 7, 8, 16)
    body("growth", -15, 116, 20, 9, 13, 6)
    body("growth", -12, 109, 26, 6, 14, 8)
    body("growth", -12, 98, 29, 7, 11, 16)
    body("growth", -5, 98, 36, 11, 7, 8)
    body("growth", 2, 98, 44, 5, 5, 15)
    body("growth", -38, 125, -5, 13, 8, 7)
    body("growth", -40, 114, -6, 9, 11, 7)
    body("growth", -43, 103, -13, 7, 11, 14)
    body("growth", -47, 91, -15, 8, 12, 8)
    body("coat", -28, 125, 6, 9, 5, 10)
    body("azalea_leaves", -33, 130, 7, 14, 9, 11)


def fungal(head, body):
    def toadstool(s, x, y, z, h, r, color):
        s("growth", x - 2, y, z - 2, 5, h, 5)
        s("mushroom_block_inside", x - r + 2, y + h, z - r + 2, 2 * r - 4, 3, 2 * r - 4)
        s(color, x - r, y + h + 3, z - r, 2 * r, 5, 2 * r)
        s(color, x - r + 3, y + h + 8, z - r + 2, 2 * r - 6, 4, 2 * r - 5)

    toadstool(head, -14, 97, -195, 20, 10, "brown_mushroom_block")
    toadstool(head, -6, 97, -178, 9, 6, "red_mushroom_block")
    toadstool(head, 19, 111, -128, 15, 9, "red_mushroom_block")
    toadstool(head, 26, 110, -97, 22, 12, "brown_mushroom_block")
    toadstool(head, 8, 118, -83, 8, 6, "brown_mushroom_block")
    toadstool(body, -18, 119, -51, 24, 12, "red_mushroom_block")
    toadstool(body, -21, 119, -34, 10, 6, "brown_mushroom_block")
    toadstool(body, 18, 109, 9, 16, 9, "red_mushroom_block")
    toadstool(body, 8, 90, 38, 19, 11, "brown_mushroom_block")
    toadstool(body, -1, 90, 53, 7, 6, "red_mushroom_block")


def end_fungal(head, body):
    def conk(s, x, y, z, w, d):
        s("mossy_glowshroom_hymenophore_1", x + 2, y, z + 2, w - 4, 4, d - 4)
        s("growth", x, y + 4, z, w, 6, d)
        s("coat", x + 3, y + 10, z + 2, w - 7, 3, d - 6)

    head("skin", 15, 104, -207, 11, 22, 28)
    conk(head, 11, 126, -202, 29, 21)
    head("skin", 26, 108, -197, 6, 4, 16)
    conk(head, 26, 112, -198, 19, 22)
    conk(head, 10, 104, -179, 17, 9)
    conk(head, -34, 104, -202, 25, 30)
    conk(head, -9, 104, -194, 16, 17)
    conk(head, 25, 122, -141, 24, 21)
    conk(head, 21, 122, -158, 18, 17)

    body("skin", -34, 136, -57, 12, 4, 26)
    conk(body, -48, 140, -58, 30, 22)
    conk(body, -18, 136, -52, 19, 14)
    conk(body, -43, 131, -23, 24, 35)
    body("growth", -33, 144, -9, 23, 6, 21)
    body("coat", -30, 150, -5, 15, 3, 12)
    conk(body, -19, 131, 5, 16, 14)
    conk(body, 9, 109, 28, 29, 25)
    conk(body, 16, 122, 35, 17, 14)
    conk(body, 4, 109, 53, 19, 14)


def reef(head, body):
    # Horn coral antlers alternate with broad encrusting shelves.
    def antler(s, x, y, z, color, h):
        s(color, x, y, z, 6, h, 6)
        s(color, x - 9, y + h - 8, z + 1, 9, 5, 5)
        s(color, x - 9, y + h - 3, z + 1, 4, 10, 5)
        s(color, x + 6, y + 6, z, 7, 5, 5)
        s(color, x + 10, y + 11, z - 2, 4, 8, 7)
        s(color, x, y + h, z - 4, 4, 6, 8)

    antler(head, -14, 95, -197, "horn_coral_block", 21)
    antler(head, 11, 121, -98, "bubble_coral_block", 17)
    head("clay", -31, 113, -105, 10, 7, 28)
    head("brain_coral_block", -45, 120, -102, 24, 6, 21)
    head("fire_coral_block", -39, 126, -97, 15, 5, 17)
    head("growth", -33, 131, -92, 11, 6, 9)
    antler(body, 14, 124, -59, "fire_coral_block", 27)
    body("clay", -16, 92, 27, 18, 11, 26)
    body("growth", -24, 103, 29, 21, 7, 23)
    body("bubble_coral_block", -23, 110, 33, 15, 4, 14)
    antler(body, -14, 114, 37, "horn_coral_block", 18)
    body("brain_coral_block", -9, 92, 53, 20, 5, 15)
    body("fire_coral_block", -5, 97, 55, 12, 6, 8)


def snow(head, body):
    # Wind slab, blue ice fracture and the teeth beneath its lee edge.
    head("skin", -29, 115, -207, 18, 10, 32)
    head("edge", -33, 125, -201, 23, 5, 28)
    head("edge", -32, 130, -192, 17, 5, 20)
    head("blue_ice", -44, 107, -201, 17, 6, 23)
    head("edge", -50, 113, -198, 21, 5, 18)
    head("skin", -49, 96, -194, 4, 17, 6)
    head("blue_ice", -49, 102, -186, 4, 11, 4)
    head("skin", 31, 124, -162, 16, 15, 40)
    head("edge", 29, 139, -155, 20, 7, 35)
    head("edge", 27, 146, -143, 15, 6, 20)

    body("skin", 24, 119, -16, 17, 11, 34)
    body("blue_ice", 35, 130, -11, 19, 8, 24)
    body("edge", 27, 138, -7, 29, 7, 19)
    body("edge", 24, 145, -5, 22, 4, 13)
    body("skin", 48, 107, -8, 6, 23, 7)
    body("blue_ice", 49, 98, -6, 4, 9, 4)
    body("skin", 47, 117, 3, 5, 13, 6)
    body("skin", 9, 100, 32, 15, 11, 31)
    body("edge", 6, 111, 33, 20, 6, 23)
    body("edge", 3, 117, 35, 18, 4, 15)
    body("edge", 1, 100, 63, 17, 5, 9)


def cloud(head, body):
    def bank(s, x, y, z, w, h, d):
        s("coat", x + 3, y, z + 3, w - 7, h, d - 6)
        s("skin", x, y + h, z, w, 6, d)
        s("skin", x + 6, y + h + 6, z + 5, w - 9, 5, d - 12)

    bank(head, 6, 115, -227, 34, 9, 30)
    bank(head, -29, 115, -217, 31, 4, 22)
    head("skin", -47, 137, -161, 26, 5, 34)
    head("skin", -42, 142, -156, 18, 4, 18)
    bank(head, -26, 117, -90, 24, 6, 20)
    body("skin", 14, 139, -44, 30, 4, 28)
    body("skin", 21, 143, -42, 18, 3, 17)
    bank(body, -42, 112, 1, 26, 13, 19)
    bank(body, 9, 99, 23, 32, 10, 28)
    bank(body, -19, 99, 26, 27, 4, 33)
    bank(body, 8, 92, 57, 20, 6, 15)


def end_crystal(head, body):
    def vein(s, x, y, z, h):
        s("skin", x, y, z, 19, 7, 24)
        s("edge", x + 2, y + 7, z - 2, 15, 5, 22)
        s("growth", x + 4, y + 12, z + 1, 7, h, 8)
        s("growth", x + 5, y + 12 + h, z + 2, 4, 6, 5)
        s("growth", x + 11, y + 12, z + 7, 8, 13, 9)
        s("growth", x + 16, y + 25, z + 9, 6, 8, 5)
        s("growth", x + 2, y + 12, z + 11, 6, 9, 8)
        s("growth", x - 2, y + 21, z + 13, 7, 5, 5)

    vein(head, -23, 105, -198, 24)
    head("coat", 12, 105, -191, 14, 4, 22)
    head("growth", 17, 109, -183, 6, 9, 8)
    vein(head, -35, 127, -105, 18)
    vein(body, 21, 127, -63, 34)
    body("edge", 17, 112, -20, 13, 9, 28)
    body("growth", 19, 121, -14, 7, 16, 9)
    body("growth", 25, 121, -5, 6, 9, 7)
    vein(body, -18, 93, 31, 22)
    body("coat", -12, 93, 55, 15, 6, 10)


def generate():
    layout_file = ASSETS / "whales/material_layout.json"
    layouts = json.loads(layout_file.read_text())
    for build in (
        stone,
        chalk,
        granite,
        sandstone,
        dripstone,
        basalt,
        lava,
        moss,
        rooted,
        fungal,
        end_fungal,
        reef,
        snow,
        cloud,
        end_crystal,
    ):
        name = build.__name__
        layout = layouts[name]
        path = ASSETS / f"geo/whales/{name}.geo.json"
        document = json.loads(path.read_text())
        bones = document["minecraft:geometry"][0]["bones"]
        surfaces = {
            b["name"]: Surface(b, layout)
            for b in bones
            if b["name"] in ("head", "body")
        }
        layout["decorations"] = [
            d for d in layout["decorations"] if not d.get("relief")
        ]
        build(surfaces["head"], surfaces["body"])
        pack_faces(bones)
        path.write_text(json.dumps(document, indent=2) + "\n")
    layout_file.write_text(json.dumps(layouts, indent=2) + "\n")


if __name__ == "__main__":
    generate()
