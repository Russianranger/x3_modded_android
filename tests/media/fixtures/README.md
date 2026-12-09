# Media test fixtures

All made here with ffmpeg from its own test sources (no game or third-party content).

| File | What it stands in for | Made with |
|---|---|---|
| `comms.m1v` | MPEG-1 video elementary stream | `ffmpeg -f lavfi -i testsrc=size=160x120:rate=25 -t 1 -c:v mpeg1video -b:v 200k -g 12 -bf 0 -f mpeg1video comms.m1v` |
| `comms.mpg` | the same in an MPEG-1 program stream (`mov/*.dat` faces) | `ffmpeg -i comms.m1v -c copy -f mpeg comms.mpg` |
| `faces-clips.mpg` | `mov/00001.dat`: many faces in one MPEG-1 movie that X3 seeks around in | eight one-second clips (red, green, blue, yellow, cyan, magenta, white, black), each `color=c=COLOUR:s=128x96:r=25:d=1` under `noise=alls=40:allf=t`, concatenated, `-c:v mpeg1video -b:v 640k -minrate 640k -maxrate 640k -bufsize 300k -g 12 -bf 2 -f mpeg`. The noise keeps frames larger than a 2 KB pack, so they span several packets, as in X3's movie |
| `faces-clips-skewed.mpg` | X3's movie as GStreamer seeks it: pack clocks (SCR) that stray from the picture clock, so seeks land up to 1.5 s off | `faces-clips-untimed.mpg` through `tests/media/skew_scr.py` (1.5 s) |
| `faces-clips-scrambled.mpg` | X3's movie as GStreamer seeks it on the Thor in 0.1.20: pack clocks not even in order, so seeks land in another clip, before or after the target, or nowhere: the clocks end before the last clips do, so seeks to those find nothing (X3 docking in 0.1.21) | `faces-clips-untimed.mpg` through `tests/media/scramble_scr.py`, which moves each one-second clip's clocks by its own offset (0, +2.6, -1.4, +1.5, -1.9, -0.3, -3.2, -4.4 s) |
| `faces-clips-untimed.mpg` | `mov/00001.dat` as it really is: its video packets carry no time stamps, only GOP time codes | `faces-clips.mpg` through `tests/media/strip_pes_timestamps.py`, which turns each video packet's PTS/DTS field into stuffing |
| `music-44k.mp3` | sector music, at the rate X3 mixes at | `sine=frequency=440:sample_rate=44100:duration=3`, stereo, `-c:a libmp3lame -b:a 96k` |
| `music-48k.mp3` | the main menu track (`soundtrack/08404.mp3` is 48 kHz) | the same at `sample_rate=48000` |
| `speech-22k-mono-unpositioned.wav` | what libav's WMA decoder makes of mono speech: mono with no channel position | two seconds of a 330 Hz sine, 22050 Hz, 16-bit, `WAVE_FORMAT_EXTENSIBLE` with channel mask 0 (written by a few lines of Python) |
| `speech-wma2.dat` | `addon/mov/00144.dat`, `00244.dat`: speech, WMA 2 in ASF | `sine=frequency=330:sample_rate=22050:duration=3`, mono, `-c:a wmav2 -b:a 32k -f asf` |

`scripts/build_media_addon.sh` decodes `comms.*` natively and through Box64.
`tests/wine/x3media.c` plays the others through Wine's DirectShow media streams the way X3 does
(`tests/wine/run_dll_tests.py`).
