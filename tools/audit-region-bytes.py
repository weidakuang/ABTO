#!/usr/bin/env python3
"""Check each uncompressed snapshot byte and index it independently of the game."""
import argparse
import gzip
import hashlib
import sys
from pathlib import Path


def regions(root, width, center):
    x0, z0 = (v - width // 2 for v in center)
    for phase in ("pristine", "authority"):
        for x in range(x0, x0 + width):
            for z in range(z0, z0 + width):
                data = []
                for side in ("server", "client"):
                    file = root / f"{side}-{phase}-{x}-{z}.snapshot.gz"
                    with gzip.open(file, "rb") as stream:
                        item = stream.read(16 * 1024 * 1024 + 1)
                    if not item.startswith(b"ABT1") or len(item) > 16 * 1024 * 1024:
                        raise ValueError(f"invalid snapshot {file.name}")
                    data.append(item)
                yield phase, x, z, data


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    parser.add_argument("--center", type=int, nargs=2, default=[65536, 65536])
    parser.add_argument("--square", type=int, choices=range(1, 33), default=32)
    args = parser.parse_args()
    failed = 0
    print("phase", "x", "z", "bytes", "server_sha256", "client_sha256", "equal", sep="\t")
    for phase, x, z, data in regions(args.directory, args.square, args.center):
        same = data[0] == data[1]
        failed += int(not same)
        print(phase, x, z, len(data[0]), *(hashlib.sha256(d).hexdigest() for d in data), int(same), sep="\t")
    print(f"{2 * args.square ** 2} pairs, {failed} differences", file=sys.stderr)
    return int(failed != 0)


if __name__ == "__main__":
    raise SystemExit(main())
