"""Inspect local, trusted 26.2 Overworld region directories. Requires NumPy."""
import argparse
import collections
import csv
import io
from pathlib import Path
import sys
import zlib

import numpy as np


def read_chunk(region, x, z):
    with (region / f"r.{x >> 5}.{z >> 5}.mca").open("rb") as file:
        file.seek(((z & 31) * 32 + (x & 31)) * 4)
        sector = int.from_bytes(file.read(3), "big")
        if sector < 2:
            raise ValueError(f"Missing chunk at {x}, {z}")
        file.seek(sector * 4096)
        length = int.from_bytes(file.read(4), "big") - 1
        if not 1 <= length <= 255 * 4096 or file.read(1) != b"\x02":
            raise ValueError("Expected inline zlib region data")
        data = io.BytesIO(zlib.decompress(file.read(length)))

    def number(size):
        value = data.read(size)
        if len(value) != size:
            raise EOFError("Incomplete NBT data")
        return int.from_bytes(value, "big")

    def string():
        return data.read(number(2)).decode("utf-8", errors="replace")

    def tag(kind):
        if 1 <= kind <= 6:
            return number((1, 2, 4, 8, 4, 8)[kind - 1])
        if kind == 8:
            return string()
        if kind == 9:
            child = number(1)
            return [tag(child) for _ in range(number(4))]
        if kind == 10:
            obj = {}
            while child := number(1):
                key = string()
                obj[key] = tag(child)
            return obj
        if kind in (7, 11, 12):
            return data.read({7: 1, 11: 4, 12: 8}[kind] * number(4))
        raise ValueError(f"Unexpected type {kind}")

    if number(1) != 10:
        raise ValueError("Expected a compound root")
    string()
    return tag(10)


def block_counts(states, blocks):
    palette = [item["Name"] for item in states["palette"]]
    if len(palette) == 1:
        blocks[palette[0]] += 4096
        return
    bits = max(4, (len(palette) - 1).bit_length())
    shifts = np.arange(64 // bits, dtype=np.uint64) * bits
    words = np.frombuffer(states["data"], dtype=">u8")
    values = ((words[:, None] >> shifts) & ((1 << bits) - 1)).reshape(-1)[:4096]
    if values.size != 4096 or int(values.max()) >= len(palette):
        raise ValueError("Invalid section palette")
    counts = np.bincount(values.astype(int), minlength=len(palette))
    for name, n in zip(palette, counts):
        blocks[name] += int(n)


def inspect(region):
    blocks = collections.Counter()
    biomes = set()
    starts = chunks = 0
    for center in (65536, 65664, 65792):
        for x in range(center - 8, center + 8):
            for z in range(center - 8, center + 8):
                chunk = read_chunk(region, x, z)
                if chunk.get("Status") != "minecraft:full":
                    raise ValueError(f"Incomplete chunk at {x}, {z}")
                chunks += 1
                entries = chunk.get("structures", {}).get("starts", {})
                starts += sum(v.get("id") != "INVALID" for v in entries.values())
                for section in chunk["sections"]:
                    if "biomes" in section:
                        biomes.update(section["biomes"]["palette"])
                    if "block_states" in section:
                        block_counts(section["block_states"], blocks)

    def count(suffix):
        return sum(n for name, n in blocks.items() if name.endswith(suffix))

    return (chunks, len(biomes), starts, count("_ore"), count("_log"), count("_leaves"),
            blocks["minecraft:water"])


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("regions", nargs="+", help="BUILD=PATH to the saved Overworld region directory")
    output = csv.writer(sys.stdout, lineterminator="\n")
    output.writerow(("build", "chunks", "biome_names", "starts", "ore_blocks",
                     "log_blocks", "leaf_blocks", "water_blocks"))
    for arg in cli.parse_args().regions:
        label, folder = arg.split("=", 1)
        output.writerow((label, *inspect(Path(folder))))
