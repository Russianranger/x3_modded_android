"""Test the patched Wine DLLs on the runtime's exact Wine build, stock against patched.

Usage (x86-64 Linux with GStreamer, under xvfb-run):
    python3 -I tests/wine/run_dll_tests.py WINE_ROOT DLLDIR FIXTURES
WINE_ROOT is the unpacked Kron4ek wine-10.0-amd64-wow64; DLLDIR holds the patched DLLs, the test
programs and wine-dlls.json from scripts/build_wine_dlls.sh; FIXTURES is tests/media/fixtures.

1. Wine's own conformance suites for each patched DLL run with the stock DLL and with ours. The
   patched run must not fail a test line the stock run passed. Where the patches carry their own
   regression test (amstream), at least one line failing with the stock DLL must pass with ours.
2. x3media.exe plays X3-like media through DirectShow media streams, in a prefix set up the way the
   device has it: created with winegstreamer disabled, then its filters registered as the runner
   does. With every patched DLL in place, all scenarios must pass. The stock results are printed
   for comparison and must show the problems the patches are for.
3. dstest.exe plays tones through DirectSound into an ALSA file sink shaped like the device's
   output (48 kHz, 16-bit stereo through ALSA's plug). Patch 0011's resampler must keep every tone
   at least 60 dB above everything else and use clearly less CPU time than the stock mixer; with
   WINEDSOUNDRESAMPLER=fir the patched DLL must sound no worse than the stock one.
DirectSound's suites and dstest run with that sink, so they have a device to play to.
"""
import array, json, math, os, pathlib, re, shutil, subprocess, sys, tempfile

root, dlls, fixtures = (pathlib.Path(p).resolve() for p in sys.argv[1:4])
wine = root / "bin" / "wine"
target = root / "lib" / "wine" / "i386-windows"
manifest = json.loads((dlls / "wine-dlls.json").read_text())

# DLL -> (test program, [test names] or None for the whole program, needs a fixed line)
SUITES = {
    "amstream": ("amstream_test.exe", ["amstream"], True),
    "winegstreamer": ("quartz_test.exe", ["mpegvideo", "mpegsplit", "mpegaudio", "mpeglayer3"], False),
    "dsound": ("dsound_test.exe", ["dsound", "dsound8", "ds3d", "ds3d8", "propset"], False),
}
# dstest tones (buffer rate:tone Hz) and the load for the CPU comparison: X3's 44.1 kHz voices
# X3's own mix (0.1.18's mixer summary): mono 16-bit voices pitched from 34 to 61 kHz, 44.1 kHz music
TONES = ["44100:1000", "44100:5000", "44100:10000", "44100:15000", "22050:5000", "61272:10000", "60000:15000"]
LOAD = ["61272:300", "42830:500", "37227:700", "60061:900", "44100:1000:2", "46242:400", "44100:600", "44100:3000"]
# a 27 kHz tone in a 60 kHz buffer lies above the 48 kHz device's Nyquist frequency: it must not fold back
ALIAS = "60000:27000"
SINK = pathlib.Path(tempfile.mkdtemp(prefix="alsa-"))
(SINK / ".asoundrc").write_text(
    'pcm.!default { type plug slave { pcm "capture" format S16_LE rate 48000 channels 2 } }\n'
    f'pcm.capture {{ type file slave.pcm "null" file "{SINK / "out.raw"}" format "raw" }}\n')
# name, arguments, what the stock DLLs are expected to do
SCENARIOS = [
    ("sector music (44.1 kHz MP3)", ["audio", "music-44k.mp3", "44100", "2"], "pass"),
    ("menu music (48 kHz MP3 into a 44.1 kHz stream)", ["audio", "music-48k.mp3", "44100", "2"], "fail"),
    ("speech (WMA 2 in ASF)", ["audio", "speech-wma2.dat", "44100", "2"], "fail"),
    ("unpositioned mono at 22 kHz into a 44.1 kHz stereo stream", ["audio", "speech-22k-mono-unpositioned.wav", "44100", "2"], "fail"),
    ("comms faces (seeking in one MPEG-1 movie)", ["seek", "faces-clips.mpg", "8"], "fail"),
    ("comms faces in a movie without time stamps, as X3's is", ["seek", "faces-clips-untimed.mpg", "8"], "fail"),
    ("comms faces when the demuxer's seeks land seconds off, as in X3's movie", ["seek", "faces-clips-skewed.mpg", "8"], "fail"),
    # Patch 0016: pack clocks out of order, so seeks land anywhere or nowhere (X3's movie in 0.1.20)
    ("comms faces when the demuxer's seeks land anywhere, as in X3's movie", ["seek", "faces-clips-scrambled.mpg", "8"], "fail"),
    # Patch 0015: amstream sent EC_COMPLETE under its filter lock while the graph took them the
    # other way round (hailing a station froze X3 on the Thor). Stock deadlocks within a second.
    ("the stream ending while the graph runs and pauses", ["endrace", "faces-clips.mpg", "3000"], "fail"),
    # Patch 0012: the decoders crashed when stopped while the splitter still delivered (a save
    # load on the Thor). Racy, so stock crashes in about half the runs: a "fail" there is likely,
    # not certain.
    ("sector music stopped and started 300 times", ["stops", "music-44k.mp3", "300"], "fail"),
    ("menu music stopped and started 300 times", ["stops", "music-48k.mp3", "300"], "fail"),
]


def wine_env(prefix, debug="-all", sound=False):
    env = dict(os.environ, WINEPREFIX=str(prefix), WINEDEBUG=debug, WINEDLLOVERRIDES="mscoree,mshtml=")
    if sound:   # ALSA reads ~/.asoundrc: the file sink. No PulseAudio server, so winealsa.drv plays.
        env.update(HOME=str(SINK), WINEDLLOVERRIDES="mscoree,mshtml=;winepulse.drv=d")
    return env


def new_prefix(device_like=False):
    prefix = pathlib.Path(tempfile.mkdtemp(prefix="prefix-"))
    env = wine_env(prefix)
    if device_like:
        # The device's prefix was made before the media add-on existed, with winegstreamer
        # disabled, so its DirectShow filters were never registered (seventh Thor run).
        env["WINEDLLOVERRIDES"] = "winegstreamer=;mscoree,mshtml="
    subprocess.run([str(wine), "wineboot", "-i"], env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=300)
    # A crash prints winedbg's backtrace and ends, instead of waiting on a crash dialog until the timeout.
    subprocess.run([str(wine), "reg", "add", r"HKCU\Software\Wine\WineDbg", "/v", "ShowCrashDialog", "/t", "REG_DWORD",
                    "/d", "0", "/f"], env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=300)
    subprocess.run([str(root / "bin" / "wineserver"), "-w"], env=env, timeout=120)
    return prefix


def finish(prefix):
    subprocess.run([str(root / "bin" / "wineserver"), "-k"], env=wine_env(prefix), timeout=60)
    shutil.rmtree(prefix, ignore_errors=True)


def in_prefix(prefix, program):
    """A copy of a test program on the prefix's C: drive. Next to the DLLs it would load the patched
    one from its own folder (dsound_test.exe imports dsound.dll), stock run or not."""
    copy = prefix / "drive_c" / program
    shutil.copy2(dlls / program, copy)
    return copy


def run_suite(program, test, dll):
    prefix = new_prefix()
    env = wine_env(prefix, "-all,trace+loaddll", sound=dll == "dsound")   # which DLL the test really loaded
    result = subprocess.run([str(wine), str(in_prefix(prefix, program)), test], env=env, capture_output=True, text=True,
                            errors="replace", timeout=900)
    finish(prefix)
    output = result.stdout + result.stderr
    loaded = sorted({line.split("Loaded ", 1)[1] for line in output.splitlines()
                     if "Loaded " in line and dll.lower() in line.lower()})
    print(f"{dll}/{test}: loaded {'; '.join(loaded) or 'nothing matching'}")
    failed = {m[1] for m in re.finditer(r"^\s*([\w.]+:\d+): Test failed", output, re.M)}
    summary = re.findall(r"^.*\d+ tests executed.*$", output, re.M)
    return failed, (summary[-1] if summary else f"no summary (exit {result.returncode})"), output


def install(patched):
    for name in manifest["dlls"]:
        shutil.copy2((dlls if patched else stock_dir) / name, target / name)


def register_filters(prefix):
    """What the runner does on the device once the media add-on is there."""
    env = wine_env(prefix)
    for regsvr32 in (r"C:\windows\syswow64\regsvr32.exe", "regsvr32"):
        subprocess.run([str(wine), regsvr32, "/s", "winegstreamer.dll"], env=env, timeout=300,
                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    subprocess.run([str(root / "bin" / "wineserver"), "-w"], env=env, timeout=120)
    registry = (prefix / "system.reg").read_text(errors="replace").lower()
    return "instance\\\\{f9d8d64e-a144-47dc-8ee0-f53498372c29}" in registry


def run_scenarios(label):
    prefix = new_prefix(device_like=True)
    registered = register_filters(prefix)
    drive = prefix / "drive_c"
    for fixture in fixtures.iterdir():
        if fixture.is_file(): shutil.copy2(fixture, drive / fixture.name)
    results = {}
    for name, arguments, _ in SCENARIOS:
        try:
            result = subprocess.run([str(wine), str(dlls / "x3media.exe"), *arguments], env=wine_env(prefix),
                                    cwd=drive, capture_output=True, text=True, errors="replace", timeout=300)
        except subprocess.TimeoutExpired as timeout:   # a hang fails the scenario, not the whole run
            subprocess.run([str(root / "bin" / "wineserver"), "-k"], env=wine_env(prefix), timeout=60)
            out = timeout.stdout.decode(errors="replace") if isinstance(timeout.stdout, bytes) else (timeout.stdout or "")
            result = subprocess.CompletedProcess(timeout.cmd, 124, out, "")
        lines = [line for line in result.stdout.splitlines() if line.startswith("x3media:")]
        crash = re.search(r"Unhandled (?:page fault|exception)[^\n]*", result.stdout + result.stderr)
        if crash: lines.append("x3media: crash: " + crash[0])
        trace = [line for line in result.stderr.splitlines() if re.match(r"(=>| +)\d+ 0x", line)]
        lines += ["x3media: " + line.strip()[:200] for line in trace[:12]]
        results[name] = result.returncode == 0
        print(f"--- {label}: {name}: {'passed' if results[name] else 'FAILED (exit %d)' % result.returncode}")
        print("\n".join(lines[-26:]))
        if not results[name] and label.startswith("patched"):
            # Once more with DirectShow and GStreamer traces, for the reason.
            env = dict(wine_env(prefix, "+quartz,+strmbase,+loaddll"), GST_DEBUG="2,WINE:4")
            traced = subprocess.run([str(wine), str(dlls / "x3media.exe"), *arguments], env=env, cwd=drive,
                                    capture_output=True, text=True, errors="replace", timeout=300)
            noise = re.compile(r"AddRef|Release|StdMediaSample2_|BaseMemAllocator_|enum_pins|pin_Query|FM2_Read"
                               r"|QueryInterface|DllGetClassObject|DSCF_|filter_mapper|AMFilterData|SystemClockImpl")
            text = [line for line in (traced.stdout + traced.stderr).splitlines() if not noise.search(line)]
            print(f"--- {label}: {name}: trace (last 160 of {len(text)} lines)")
            print("\n".join(line[:240] for line in text[-160:]))
    finish(prefix)
    print(f"--- {label}: GStreamer splitter registered by regsvr32: {registered}")
    return results, registered


def tone_snr(path, hz):
    """Tone level against everything else, in dB, over one second from half a second in."""
    data = path.read_bytes()
    samples = array.array("h"); samples.frombytes(data[: len(data) // 4 * 4])
    left = samples[0::2]
    start = next((i for i, v in enumerate(left) if abs(v) > 8), None)
    if start is None or len(left) < start + 72000: return None
    x = left[start + 24000: start + 72000]
    n, w = len(x), 2 * math.pi * hz / 48000
    c = [math.cos(w * i) for i in range(n)]; s = [math.sin(w * i) for i in range(n)]
    a = 2 * sum(v * k for v, k in zip(x, c)) / n; b = 2 * sum(v * k for v, k in zip(x, s)) / n
    mean = sum(x) / n
    tone = sum((a * ci + b * si) ** 2 for ci, si in zip(c, s))
    rest = sum((v - mean - a * ci - b * si) ** 2 for v, ci, si in zip(x, c, s))
    return 10 * math.log10(tone / max(rest, 1e-9))


def run_dstest(prefix, mode, seconds, specs):
    (SINK / "out.raw").unlink(missing_ok=True)
    env = dict(wine_env(prefix, sound=True), WINEDSOUNDRESAMPLER=mode)
    result = subprocess.run([str(wine), str(in_prefix(prefix, "dstest.exe")), str(seconds), *specs], env=env,
                            capture_output=True, text=True, errors="replace", timeout=300)
    cpu = re.search(r"cpu ([\d.]+) s", result.stdout)
    return (float(cpu[1]) if cpu else None), result.stdout.strip()


def residue_db(path):
    """Level of what came out, in dB below the test tone's own level (12000 of 32768)."""
    data = path.read_bytes()
    samples = array.array("h"); samples.frombytes(data[: len(data) // 4 * 4])
    left = samples[0::2][24000:72000]
    rms = math.sqrt(sum(v * v for v in left) / max(1, len(left)))
    return 20 * math.log10(max(rms, 1e-3) / (12000 / math.sqrt(2)))


def run_resampler(label, mode):
    prefix = new_prefix()
    snrs = {}
    for spec in TONES:
        run_dstest(prefix, mode, 2, [spec])
        out = SINK / "out.raw"
        snrs[spec] = tone_snr(out, int(spec.split(":")[1])) if out.is_file() else None
    run_dstest(prefix, mode, 2, [ALIAS])
    snrs[ALIAS] = residue_db(SINK / "out.raw") if (SINK / "out.raw").is_file() else None
    cpus = [run_dstest(prefix, mode, 5, LOAD)[0] for _ in range(2)]
    finish(prefix)
    cpu = min((c for c in cpus if c is not None), default=None)
    print(f"--- dstest {label}: " + ", ".join(f"{k} {'%.1f dB' % v if v is not None else 'no sound'}" for k, v in snrs.items())
          + f"; mixing CPU {cpu} s over 5 s ({cpus})")
    return snrs, cpu


stock_dir = pathlib.Path(tempfile.mkdtemp(prefix="stock-"))   # outside lib/wine: wineboot registers what it finds there
for name in manifest["dlls"]:
    shutil.copy2(target / name, stock_dir / name)

ok = True
try:
    for name in manifest["dlls"]:
        dll = name[:-4]
        program, tests, needs_fix = SUITES[dll]
        any_fixed = False
        for test in tests:
            install(False)
            stock_failed, stock_summary, stock_output = run_suite(program, test, dll)
            install(True)
            patched_failed, patched_summary, output = run_suite(program, test, dll)
            new = sorted(patched_failed - stock_failed)
            fixed = sorted(stock_failed - patched_failed)
            any_fixed = any_fixed or bool(fixed)
            print(f"{dll}/{test}: stock   {stock_summary}\n{dll}/{test}: patched {patched_summary}")
            print(f"{dll}/{test}: fixed by the patches: {', '.join(fixed) or 'none'}")
            if patched_failed:
                print(f"{dll}/{test}: still failing (failed with stock too): {', '.join(sorted(patched_failed & stock_failed))}")
            if "no summary" in patched_summary:
                ok = False
                print(f"{dll}/{test}: the patched run did not finish")
            if new:
                ok = False
                print(f"{dll}/{test}: NEW failures with the patches: {', '.join(new)}")
                for label, text in (("stock", stock_output), ("patched", output)):
                    print(f"--- {dll}/{test}: {label} failures")
                    print("\n".join(line for line in text.splitlines() if "Test failed" in line)[:6000])
        if needs_fix and not any_fixed:
            ok = False
            print(f"{dll}: the patches' regression tests did not fail with the stock DLL")

    if "dsound.dll" in manifest["dlls"]:
        install(False)
        stock_snr, stock_cpu = run_resampler("stock", "sinc")
        install(True)
        patched_snr, patched_cpu = run_resampler("patched", "sinc")
        fir_snr, _ = run_resampler("patched, WINEDSOUNDRESAMPLER=fir", "fir")
        if patched_snr[ALIAS] is None or patched_snr[ALIAS] > -60:
            ok = False
            print(f"dstest: {ALIAS}: what lies above the device's Nyquist frequency folds back ({patched_snr[ALIAS]} dB)")
        for spec in TONES:
            if patched_snr[spec] is None or patched_snr[spec] < 60:
                ok = False
                print(f"dstest: {spec}: the patched resampler is too noisy or silent ({patched_snr[spec]})")
            # Same FIR, other compiler flags: a dB or two either way, never clearly worse than stock
            if fir_snr[spec] is None or stock_snr[spec] is None or fir_snr[spec] < stock_snr[spec] - 1.5:
                ok = False
                print(f"dstest: {spec}: WINEDSOUNDRESAMPLER=fir sounds worse than the stock DLL ({fir_snr[spec]} vs {stock_snr[spec]})")
        if stock_cpu is None or patched_cpu is None or patched_cpu > 0.7 * stock_cpu:
            ok = False
            print(f"dstest: the patched mixer did not save CPU time ({patched_cpu} s against {stock_cpu} s)")

    install(False)
    stock_results, _ = run_scenarios("stock DLLs")
    install(True)
    patched_results, registered = run_scenarios("patched DLLs")
    if not registered:
        ok = False
        print("x3media: regsvr32 did not register the GStreamer splitter")
    for name, _, stock_expected in SCENARIOS:
        if not patched_results[name]:
            ok = False
            print(f"x3media: {name}: fails with the patched DLLs")
        if stock_results[name] != (stock_expected == "pass"):
            print(f"x3media: note: {name}: stock DLLs {'passed' if stock_results[name] else 'failed'}, "
                  f"expected to {stock_expected}")
finally:
    install(False)
sys.exit(0 if ok else 1)
