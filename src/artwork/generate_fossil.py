"""Write the editable coordinate layout as a Minecraft structure template."""

from argparse import ArgumentParser
from gzip import compress
from pathlib import Path
from struct import pack


def string(value: str) -> bytes:
    data = value.encode("utf-8")
    return pack(">H", len(data)) + data


def integer(value: int) -> bytes:
    return pack(">i", value)


def named(kind: int, name: str, payload: bytes) -> bytes:
    return bytes([kind]) + string(name) + payload


def compound(*parts: bytes) -> bytes:
    return b"".join(parts) + b"\x00"


def sequence(kind: int, items: list[bytes]) -> bytes:
    return bytes([kind]) + integer(len(items)) + b"".join(items)


def block_state(name: str, axis: str | None = None) -> bytes:
    return compound(
        named(8, "Name", string(name)),
        *(
            (named(10, "Properties", compound(named(8, "axis", string(axis)))),)
            if axis
            else ()
        ),
    )


def fossil_template() -> bytes:
    # The fossil has an offset broken jaw, seven interrupted ribs and a bent tail.
    bone_z, bone_x, bone_y, intact, cracked = range(5)
    blocks: dict[tuple[int, int, int], int] = {}
    for z in range(2, 20):
        blocks[(5 + (z > 15), 1 if z < 17 else 0, z)] = bone_z
    for side in (-1, 1):
        for z in range(6, 15, 2):
            extent = 3 if z < 10 else 2
            for distance in range(1, extent + 1):
                blocks[(5 + side * distance, 1 + (distance == 1), z)] = bone_x
            blocks[(5 + side * extent, 0, z + (side == 1))] = bone_y
        blocks[(5 + side * 2, 2, 3)] = bone_y
        blocks[(5 + side, 2, 2)] = bone_x
        blocks[(5 + side, 1, 1)] = bone_z
        blocks[(6 + side, 0, 19)] = bone_x
    blocks[(5, 2, 2)] = intact
    blocks[(5, 1, 4)] = cracked
    blocks[(3, 0, 3)] = cracked
    blocks[(7, 0, 8)] = cracked
    blocks[(5, 1, 12)] = cracked
    blocks[(2, 0, 4)] = bone_z
    blocks[(5, 1, 19)] = bone_x
    blocks[(7, 0, 20)] = bone_z

    palette = [block_state("minecraft:bone_block", axis) for axis in ("z", "x", "y")]
    palette += [
        block_state(f"sky_fauna:{name}")
        for name in ("whale_bone_block", "cracked_whale_bone_block")
    ]
    payload = compound(
        named(3, "DataVersion", integer(3955)),
        named(9, "size", sequence(3, [integer(v) for v in (11, 3, 21)])),
        named(9, "palette", sequence(10, palette)),
        named(
            9,
            "blocks",
            sequence(
                10,
                [
                    compound(
                        named(9, "pos", sequence(3, [integer(v) for v in position])),
                        named(3, "state", integer(state)),
                    )
                    for position, state in sorted(blocks.items())
                ],
            ),
        ),
        named(9, "entities", sequence(10, [])),
    )
    return compress(named(10, "", payload), mtime=0)


def main() -> None:
    parser = ArgumentParser(description=__doc__)
    default = (
        Path(__file__).resolve().parents[1]
        / "main/resources/data/sky_fauna/structure/ancient_whale_fossil.nbt"
    )
    parser.add_argument("--output", type=Path, default=default)
    args = parser.parse_args()
    args.output.write_bytes(fossil_template())


if __name__ == "__main__":
    main()
