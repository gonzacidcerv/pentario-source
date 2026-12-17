#!/usr/bin/env python3
"""Validate the PENTARIO MIT-derived audio bank without build dependencies."""
import argparse
import hashlib
import re
import struct
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_BANK = ROOT / 'app/src/main/assets/soundbank/pentario-samples-v1.psb'
DEFAULT_TRACE = ROOT / 'app/src/main/assets/soundbank/GENERATED_FROM.txt'


def check(bank: Path, trace: Path):
    info = trace.read_text(encoding='utf-8')
    if 'Source: FluidR3Mono_GM.sf3 (MIT)' not in info:
        raise ValueError('missing MIT source declaration')
    if 'Source package:' not in info:
        raise ValueError('missing source package/version declaration')
    recorded = re.search(r'Derived bank sha256: ([0-9a-f]{64})', info)
    if recorded is None:
        raise ValueError('missing generated-bank SHA-256')
    data = bank.read_bytes()
    if not (32 <= len(data) < 14 * 1024 * 1024):
        raise ValueError('sample bank size out of range')
    if data[:8] != b'PENTSM01':
        raise ValueError('unexpected sample format')
    version, rate, count = struct.unpack_from('<III', data, 8)
    if (version, rate, count) != (1, 22050, 104):
        raise ValueError(f'wrong bank header: {(version, rate, count)}')
    offset = 20
    counts = {}
    for _ in range(count):
        if offset + 24 > len(data):
            raise ValueError('truncated sample metadata')
        patch, root, vel, start, end, size = struct.unpack_from('<IIIIII', data, offset)
        offset += 24
        if not (patch < 13 and 0 < root <= 127 and vel in (64, 106) and size <= 22050 * 3 and size > 100):
            raise ValueError('invalid sample parameters')
        if (start, end) != (0, 0) and not (0 < start < end <= size):
            raise ValueError('invalid sample loop bounds')
        counts[patch] = counts.get(patch, 0) + 1
        offset += size * 2
        if offset > len(data):
            raise ValueError('truncated PCM samples')
    if offset != len(data):
        raise ValueError('unexpected appended bytes')
    if set(counts) != set(range(13)) or set(counts.values()) != {8}:
        raise ValueError('sample count is not eight per instrument')
    digest = hashlib.sha256(data).hexdigest()
    if digest != recorded.group(1):
        raise ValueError('bank SHA-256 does not match provenance')
    return len(data), digest


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--bank', type=Path, default=DEFAULT_BANK)
    p.add_argument('--trace', type=Path, default=DEFAULT_TRACE)
    p.add_argument('--quiet', action='store_true')
    args = p.parse_args()
    try:
        result = check(args.bank, args.trace)
        if not args.quiet:
            print(f'MIT bank validated: {result[0]} bytes, 104 notes, sha256 {result[1]}')
    except (OSError, ValueError, struct.error) as exc:
        if not args.quiet:
            p.exit(1, f'MIT bank validation failed: {exc}\n')
        raise SystemExit(1)
