#!/usr/bin/env python3
"""Copy an MPEG-1 program stream with its system clock references out of order, clip by clip.

X3's face movie (mov/00001.dat) seeks erratically under GStreamer's MPEG-PS demuxer, which seeks
by SCR: on the Thor (0.1.20) a seek to 2765.9 s landed on the GOP at 2840.3, one to 2833.4 on 2896.3
and one to 2828.3 on 2823.7, and a seek past about 3000 s found nothing at all. Its pack clocks do
not follow its pictures, not even in order. This moves every pack's SCR by its own clip's offset
(clips of CLIP seconds, offsets cycling through OFFSETS), so the clock jumps back and forth at
each clip boundary: seeks land in the wrong clip, before or after the target, or not at all.
The last clips' clocks end up below the rest, so the demuxer's clock ends at 5.7 s and a seek to
clip 6 or 7 finds nothing and ends the stream at once, as docking did in X3 with 0.1.21.

Usage: python3 -I tests/media/scramble_scr.py IN.mpg OUT.mpg
"""
import pathlib
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from skew_scr import packs, read_scr, write_scr  # noqa: E402

CLIP = 1.0
OFFSETS = [0.0, 2.6, -1.4, 1.5, -1.9, -0.3, -3.2, -4.4]


def scramble(data):
    data = bytearray(data)
    moved = 0
    for o in packs(data):
        scr = read_scr(data[o:o + 5])
        clip = int(scr / 90000 / CLIP)
        new = max(0, scr + round(OFFSETS[clip % len(OFFSETS)] * 90000))
        data[o:o + 5] = write_scr(new)
        moved += new != scr
    return bytes(data), moved


if __name__ == '__main__':
    with open(sys.argv[1], 'rb') as source:
        out, count = scramble(source.read())
    with open(sys.argv[2], 'wb') as target:
        target.write(out)
    print('%d pack clocks moved' % count)
