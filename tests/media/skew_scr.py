#!/usr/bin/env python3
"""Copy an MPEG-1 program stream with its system clock references bent away from the pictures.

GStreamer's MPEG-PS demuxer seeks by SCR. In X3's face movie the SCR strays seconds from the
GOP time codes (0.1.14 on the Thor: a seek landed 2.8 s late, another 12.6 s early), so a seek
lands somewhere else than asked. This adds SECONDS * sin(pi * scr / last_scr) to every SCR:
the first and last stay put, the middle moves by up to SECONDS, and the clock still only goes up
(for SECONDS below last_scr / pi).

Usage: python3 -I tests/media/skew_scr.py IN.mpg OUT.mpg [SECONDS]
"""
import math
import sys


def read_scr(b):
    return (((b[0] >> 1) & 7) << 30) | (b[1] << 22) | ((b[2] >> 1) << 15) | (b[3] << 7) | (b[4] >> 1)


def write_scr(scr):
    return bytes([0x21 | ((scr >> 29) & 0x0E), (scr >> 22) & 0xFF, 0x01 | ((scr >> 14) & 0xFE),
                  (scr >> 7) & 0xFF, 0x01 | ((scr << 1) & 0xFE)])


def packs(data):
    i = data.find(b'\0\0\1\xba')
    while i >= 0:
        if data[i + 4] >> 4 == 2:          # MPEG-1 pack header
            yield i + 4
        i = data.find(b'\0\0\1\xba', i + 4)


def skew(data, seconds):
    data = bytearray(data)
    offsets = list(packs(data))
    last = max(read_scr(data[o:o + 5]) for o in offsets)
    amplitude = seconds * 90000
    if amplitude * math.pi >= last:
        raise SystemExit('too much skew for a %.1f s stream' % (last / 90000))
    for o in offsets:
        scr = read_scr(data[o:o + 5])
        new = scr + round(amplitude * math.sin(math.pi * scr / last))
        data[o:o + 5] = write_scr(new)
        assert read_scr(data[o:o + 5]) == new
    return bytes(data), len(offsets)


if __name__ == '__main__':
    with open(sys.argv[1], 'rb') as source:
        out, count = skew(source.read(), float(sys.argv[3]) if len(sys.argv) > 3 else 1.5)
    with open(sys.argv[2], 'wb') as target:
        target.write(out)
    print('%d pack clocks moved' % count)
