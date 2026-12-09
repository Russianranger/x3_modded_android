# The X3 Modded app (Route B)

This is the first app build. It runs the Windows `X3AP.exe` from your own install, with LxXRM
already applied or applied in the app. The stack is Wine 10 WoW64, Box64 and DXVK on Turnip. It is
TRASC's proven RoF2 stack, trimmed to one game.

## How it fits together

```text
Android app (Java, io.github.russianranger.x3)
 ├─ MainActivity        Runtime / Game files / Launch / Tools cards
 ├─ GameImporter        SAF folder -> files/game/current (fresh copy or changed-files sync)
 ├─ RuntimeInstaller    TRASC client-runtime-v1 (Debian arm64 + Box64 + Wine), sha256-pinned
 ├─ GameRuntime         PRoot: binds game->/game, prefix->/prefix, runner->/opt/x3, sockets->/session
 ├─ AudioBridge         pcm_trasc socket -> AudioTrack (USAGE_GAME, 48 kHz S16 stereo)
 ├─ GameActivity        RFB view, gear menu, layer banner, help overlay
 ├─ ControllerInput     TRASC's layer engine + numpad/Pause keys + HelpOverlayToggle/TextInput
 └─ HelpOverlayView     draws the overlay cards from controls/generated/overlay-data.json
PRoot rootfs (TRASC client runtime)
 └─ /opt/x3/x3_runner.py
     Xtigervnc :7 -> x11-frame-bridge --input -> wineboot -> DXVK d3d9 (x86 + x64)
     -> D: = /game -> box64 wine explorer /desktop=X3,WxH D:\X3AP.exe [args]
```

**Copied from TRASC:**

- **Payload:** PRoot, the patched wineserver, Turnip 24.3.4 and 26.0.0, DXVK d3d9 2.5.3 (3.1.1 comes from upstream), the `pcm_trasc`
  ALSA plugin and the frame/input bridge. Each file is pinned by hash in
  `payload/trasc-payload.lock.json`.
- **Java:** the RFB client, controller engine and audio bridge.
- **Python runner helpers:** the presentation, metrics, Vulkan and audio modules.

**New in this repository:**

- the importer
- the X3 runner, with PE checks: architecture, Large Address Aware flag and Steam API import
- the 64-bit DXVK install
- Egosoft's `dsp0` ALSA alias
- the help overlay renderer
- the X3 controller profile

## Using it on the Thor

1. Install the APK from the
   [preview release](https://github.com/Russianranger/x3_modded_android/releases/tag/preview).
   The launcher has three pages (0.1.15): **Play**, **Options** and **Setup**. With the Thor's
   controls: the D-pad moves between controls (a blue ring marks the focused one), A selects,
   B returns to Play (or leaves the app from there), L1/R1 switch pages, and Start plays or
   resumes the game. Touch works too.
2. On the **Setup** page, **Runtime** card, tap **Download runtime (338 MB)**. Or use **Install from file…** if you
   already have `client-runtime-arm64.tar.gz`. The runtime is the same one TRASC uses, checked
   against the same SHA-256.
3. On the **Game files** card, tap **Import X3 folder…** and pick the folder that holds `X3AP.exe`.
   That is normally `X3 Terran Conflict`, with `addon/` inside it. You can also pick its parent
   folder if it holds nothing else.
   - The files are copied into app-private storage, so Wine never reads them through Android's
     slow FUSE layer. Expect 10–15 GB with LxXRM.
   - After you change files on shared storage, tap **Sync changed files**. It copies only the files
     whose size or date changed.
   - **Leave out LxXRM installer archives** is on by default. It skips any `_DOWNLOADS` folder:
     `SETUP.bat` unpacks from those archives, and the game never reads them once the mod is applied.
     That saves several GB and a lot of copy time. Turn it off only if you want to re-run `SETUP.bat`
     in the app.
   - After the import, the card reads `X3AP.exe` itself. It shows whether the exe is the NoSteam
     build, which it judges from the exe's imports. A Steam install keeps `steam_api.dll` in the
     folder even next to the NoSteam exe, so the folder alone doesn't tell. The card also shows
     whether the exe is Large Address Aware.
4. Launch the game:
   - On **Play**, check the readiness line, then tap **Play X3** (or press Start). **Program**
     below it picks `X3AP.exe` or another program from the game folder; everything else is on
     **Options**, and a line under the button sums up the current choices.
   - The defaults are Turnip 26.0.0, DXVK 2.5.3, the native surface display path, the **fast**
     CPU profile, `-skipintro`, a 1280×720 Wine desktop, the performance overlay showing FPS
     and DXVK's own HUD off (a choice you saved before is kept).
   - **Performance overlay** (Options, 0.1.15): top left in game. **FPS** shows frames
     reaching the screen; **Detailed** adds the game's own frame rate, the fastest core's clock
     against its current limit and top clock, how busy X3's main thread is, the GPU's load,
     clock and limit, and the driver and DXVK version. Switch it in game from the game menu
     (gear), or bind **Performance overlay** to a controller button in Controller mappings.
     DXVK's own HUD is still on Options (off, FPS or full), but it is fixed for the session.
   - **Second screen panel** (Options, 0.1.15, groundwork): on the Thor's lower screen, pages of
     X3 hotkeys (Flight, Info, Fleet, Views, Menus, Map), held while touched, a **Touchpad**
     page that drives X3's mouse (drag, tap to click, two fingers for the right button), and
     the overlay's numbers. The pages come from `controls/second-screen.json` and the keymap,
     so a key changed there changes here. The panel never takes the gamepad from the game. The
     Map page holds the map keys until a map view exists. Switch it in game from the game menu
     or a controller binding. Exported logs list the displays Android reports. Since 0.1.18 it is
     drawn as a ship console (`ConsoleStyle.java`, no game artwork): each key is a chamfered
     console button in its group's colour (navigation cyan, targeting red, weapons orange, fleet
     green, information blue, views violet, interface amber) with its name, what it does, its
     group and the X3 key it sends; its light comes on and its outline glows while held.
     Since 0.1.19 a circuit board lies behind the keys: traces, vias, chips and indicator
     lights drawn once, with light pulses running along traces, a data bus streaming now and
     then and lights that flash or breathe. It redraws at most 20 times a second and only
     while the panel shows; **Animated circuit-board background** in Options turns it off.
     The **STATS** key at the end of the tab row (or Options) shows or hides the status
     readout. The game draws one picture, and its map replaces the cockpit view in it, so the
     panel cannot show X3's live map; the Map page keeps the map keys.
   - **GPU rendering mode** (Options, Turnip only): Automatic, or Turnip forced to system
     memory or to tile memory (`TU_DEBUG=sysmem` / `gmem`), to compare frame rates when the GPU
     is the limit.
   - **Clocks and power:** the app works within whatever CPU and GPU limits your power mode or
     governor tool (ClusterTune and the like) sets, and never asks to raise them. The game
     menu's status notes the fastest core's ceiling (`clock_note`) so logs show whether a limit
     was a setting or heat, and the detailed overlay shows the clocks live.
   - **Performance hints** (Options > Power and clocks, off by default since 0.1.16): an Android
     performance hint session for X3's main thread, with one frame as its budget and the frame
     time reported each second. Within your limits, Android then clocks the thread up sooner
     when frames run long, which costs power and heat. The game menu shows its state.
   - **Sound resampling** (Options > Sound and controls, 0.1.16): **Efficient** (default) uses
     patch 0011's 16-tap filter for X3's 44.1 kHz sounds; **Wine** uses Wine's own 66-tap FIR.
   - The first launch creates the Wine prefix, so it takes longer than later ones.
   - **CPU emulation** sets Box64's code translator for X3AP.exe only:
     - **fast** (default since 0.1.11): bigger translated blocks that also cover Windows code,
       and direct call/return. Flag handling and code-change detection stay as in balanced. On
       the Thor, loads took 146 s against balanced's 183 s, and flight ran at 32 fps against 24.
     - **fastest** (experiment): fast without the x86 memory-ordering barriers.
     - **lean** (0.1.18 only): fastest with `BOX64_DYNAREC_SAFEFLAGS=0`. On the Thor X3's main
       thread then spun at 100 % without a system call after the launch window; removed in
       0.1.19 (a saved choice becomes fastest).
     - **balanced**: the settings the Thor runs up to 0.1.9 used.
     - **accurate**: balanced plus exact x87 and rounding.

     **Box64 build** (0.1.18): **December 2026** (default since 0.1.19): upstream `76a690cf`
     of 3 December 2026, four months and some 850 commits on, with the same X3 patch, built and
     tested the same way; or **0.4.4**, TRASC's pinned commit `2f130fab`, as the fallback. On the
     Thor (DXVK 2.5.3, fastest) the December build ran at a median 44 fps after loading against
     38, its slowest tenth at 28 against 20. Each keeps its own translated-code cache, so the
     first launch after switching loads slower.

     If X3 hangs on fastest, go back to fast; on fast, to balanced. The runner warns when X3's main thread
     has used a full core for a minute without any system call or page fault, which is what the
     0.1.7 hang looked like.
   - The in-game status line shows **last load N s**: the last stretch without a frame, taken from
     Wine's present trace. It's the number to compare between profiles.
   - **DXVK** (0.1.13): **2.5.3** (default again since 0.1.14), **2.7.1** (experiment, 0.1.16)
     or **3.1.1** (experiment). On the Thor, 2.7.1 crashed in Turnip's `vkCmdBindDescriptorSets`
     (reading descriptor memory already unmapped) and lost the GPU device after loading a save;
     3.1.1 crashed in `vkCreateGraphicsPipelines`. Both ran with the fastest CPU profile, which
     drops x86 memory ordering, so since 0.1.17 they run with `BOX64_DYNAREC_STRONGMEM=1`, and a
     lost device ends the session with a message instead of a frozen picture. 2.7.1 has DXVK's rewritten descriptor handling and newer D3D9
     paths, needs `VK_KHR_maintenance5` (Turnip 26 has it), and no longer has the state cache
     that lets 2.5.3 rebuild its pipelines at start, so expect more stutter in its first minutes. DXVK 3
     spends less CPU per Direct3D 9 call, and on the Thor that CPU time is X3's main thread. But
     in 0.1.13, 3.1.1 crashed X3 inside `vkCreateGraphicsPipelines` soon after the menu
     appeared. With 3.1.1 chosen, Box64 now logs any fault in X3 with native and emulated
     backtraces, and the launch stops with a message naming the Vulkan call. Each version keeps
     its own shader cache.
   - **Display path:** **Native surface** (default since 0.1.13; experimental in 0.1.12) has TRASC's `x11-frame-bridge` copy
     frames from the X server through shared memory straight to an Android surface. The RFB
     connection then carries keys and pointer only, and the app falls back to RFB frames if the
     surface stops. TRASC measured 59.7 frames/s delivered on the Thor this way against 40.7 for
     RFB at 60. **RFB** has the X server encode every frame for the app over its socket. The
     status line shows which path is active.
   - **CPU placement** (automatic since 0.1.12): X3's main thread runs on the fastest core (the
     Thor's Cortex-X3, CPU 7), and every other thread of the launch runs on the other cores.
     Android still decides: when it leaves CPU 7 out, the main thread goes to the other big cores
     (CPUs 3-6, since 0.1.14), not the 2 GHz little ones.
5. In X3's own settings, turn **EAX off**. Pick a resolution that matches the Wine desktop.

### Saves and settings

X3 keeps its saves and settings in `Documents\Egosoft\X3AP`. Before each launch, the runner
links `Documents\Egosoft` inside the Wine prefix to the app folder `files/game/saves/Egosoft`,
which the runtime sees as `/saves`. Saves therefore survive **Reset Wine prefix**, runtime updates
and APK updates. Uninstalling the app deletes them.

If the prefix already holds a real `Egosoft` folder, the runner moves it, never deletes it. It goes
into `/saves/Egosoft` when that folder is empty. Otherwise it goes beside it as
`Egosoft-from-<user>-<time>`. `x3-state.json` records what was linked or moved under `saves`.

### Applying LxXRM inside the app

You can run LxXRM's installer in the app if your folder doesn't already have the mod. If it
already has the mod, skip this section.

1. Copy `LxXRM/` (with `_DOWNLOADS/`) into the game folder on the Thor.
2. Untick **Leave out LxXRM installer archives**, then tap **Sync changed files**.
3. In the program list, pick `LxXRM/SETUP.bat`. It runs in a `cmd` window inside the Wine desktop.

The program list shows `.exe`, `.bat` and `.cmd` files in the game folder and one level down.
`X3AP.exe` is always first.

Steam's `X3AP.exe` imports `steam_api.dll`, and there is no Steam client inside the app. Use the
NoSteam `X3AP.exe`, either the one LxXRM's setup installs or Egosoft's own. The **Game files**
card and the runner both warn when they detect the Steam executable.

## Media add-on (music, voices, movies)

X3 plays sound effects through DirectSound, which works without the add-on. Music, comms voices
and the comms faces go through DirectShow instead. In Wine 10, DirectShow's WAV, MPEG audio and
AVI splitters, its MP3 decoder and its GStreamer splitter (which handles the MPEG-1 video and ASF
files) live in `winegstreamer`, which needs GStreamer.

- **What X3 plays** (survey of the Thor install, LxXRM):
  - `soundtrack/`: MP3.
  - `mov/` and `addon/mov/`: `.dat` files that are either MPEG-1 video (the comms faces) or ASF
    with WMA 2 audio (Betty and NPC speech).
- **Install:** on the **Runtime** card, tap **Download media add-on**. It unpacks native arm64
  GStreamer 1.22 from Debian Bookworm into the runtime: base, good, ugly and libav (FFmpeg's
  decoders, which bring WMA 2), plus `mpegpsdemux` and the MPEG video parser from bad.
  Version 2 adds libav. If the card shows an older add-on, tap the button again.
- **Effect:** the runner sees `/etc/x3-media-addon.json` and stops disabling `winegstreamer`.
  Box64 maps `winegstreamer.so` onto the native libraries. All 206 GStreamer and GLib functions it
  imports are among those Box64 `2f130fab` wraps, which was checked against the binary.
- **Testing:** CI builds the add-on inside the pinned runtime image and tests:
  - that the required elements exist;
  - native decodes of WAV, MP3, WMA 2 in ASF, and MPEG-1 video as an elementary stream and as a
    program stream (`tests/media/fixtures`, made from ffmpeg's test pattern);
  - the same decodes from an x86-64 program under the runtime's Box64, through the wrapped
    libraries, with a callback into emulated code.

  The archive is published once per version as a `media-addon-vN` release, and the APK pins its
  hash.
- **Reinstalling the runtime** removes the add-on. Download it again afterwards.

### Patched Wine DLLs

X3 plays its media through Wine's DirectShow media streams (`amstream.dll`) and Wine's GStreamer
filters (`winegstreamer.dll`), and its sound through DirectSound (`dsound.dll`). `patches/wine/`
holds fixes and savings for all three, found on the Thor:

- **0001, amstream:** X3 creates its comms face samples on its own surfaces after the video
  graph is already running, which changes the stream's pixel format. Wine 10.0 then tried to
  reconnect the running graph, which the decoder refuses, and read a format it had already freed.
  That was the crash when hailing an NPC in the sixth Thor run. Now, when the reconnect is
  refused, both sides stay connected, the call fails cleanly, and no frame is read without a
  format.
- **0002, amstream:** when both formats are 16, 24 or 32-bit RGB of the same size, accept the
  change instead and convert each frame's pixels while copying it into X3's surface.
- **0003, amstream:** X3 sets its mixer format on the audio stream before opening a file, and
  then the stream accepted nothing else. But it offered upstream filters a fixed 11025 Hz mono
  type with no subtype. Now it offers the format X3 set, then the same in mono (or stereo). It
  also accepts any 16-bit mono or stereo PCM and converts it on the way in: it remixes, and
  resamples linearly. That covers the 48 kHz menu track and the speech. It also asks upstream
  filters for buffers of a tenth of a second: the MP3 decoder sizes its buffers from the
  connected type, and sent X3's music 16 bytes at a time.
- **0005, winegstreamer:** the GStreamer splitter's audio output can change sample format but
  cannot resample. It also can't remix mono that has no channel position, which is how
  GStreamer's WMA decoder reports X3's speech. It still accepted any audio format, so the speech
  connected at X3's rate and channel count and then never played (the stream failed to
  negotiate). Now it refuses formats it cannot produce, and amstream gets the native format and
  converts it (0003).
- **0004, winegstreamer:** X3 keeps all comms faces in one MPEG-1 movie and seeks between pilots.
  Wine's DirectShow decoders ignored flushes, so after a seek two things went wrong:
  - GStreamer kept the old position's queued frames and reference pictures.
  - The decoder kept its pre-seek quality-of-service deadline and dropped every frame up to it.

  Now the decoders flush on a seek, reset that deadline, and (for video) wait for the next key
  frame.
- **0006, winegstreamer:** frames from before a seek target carry negative times, and the
  decoders handed those to GStreamer, whose timestamps are unsigned. They came back as times
  days in the future, and amstream waited for them forever: the face froze after a backward
  seek, and the window kept showing another pilot. Times now reach GStreamer on a base of
  10000 seconds. Also, GStreamer's video decoder dropped the next frame whenever amstream
  reported the last one even slightly late, so faces played at about a third of their frames;
  lateness under a frame now counts as on time.
- **0007, winegstreamer:** GStreamer's MPEG-PS demuxer seeks by system clock reference and lands
  up to a second either side of the target: the end of the previous face showed, or the start
  of the new one was skipped. When the MPEG-1 splitter plays video only, it now seeks
  1.5 seconds early, and the MPEG video decoder drops the frames before the target by their
  (now intact) negative times. Seeks land on the exact frame. That covers a seek on a running
  or paused movie and, since 0.1.11, the one that matters for X3: it stops the face movie,
  seeks, and runs it again, and the seek to the start position then happened without the
  preroll, landing on another pilot.
- **0008, amstream and winegstreamer (not for upstream):** an `x3media` debug channel, always on
  in the runner. It logs files opened, state changes and seeks (target, flags, state), the
  splitter's segments and video preroll, and the decoder's drops. It also logs the formats and
  samples X3 sets up, and the first frames and updates after each segment, flush or state
  change, then counts: a few lines per comms call. The comms face problems never showed up in a
  run with media traces, and those traces are far too heavy to leave on.
- **0016, winegstreamer:** 0.1.20 on the Thor showed no comms faces. The MPEG-PS demuxer seeks
  by pack clock, and in X3's face movie that clock is not even in order: a seek to 2765.9 s found
  the GOP at 2840.3, one to 2833.4 the GOP at 2896.3, and beyond about 3000 s nothing at all, so
  the stream ended at once. 0010's three corrections took a GOP 34-39 s late. Seeks now remember
  where every position landed in the file and start from one that landed in place before. If
  none did, they try up to sixteen positions (the difference, then a widening scan, never past a
  position that found nothing). An immediate end of stream counts as a landing nowhere, whether
  it came from X3's own seek or a probe (0.1.22: 0.1.21 missed the first case, so docking in
  the second sector showed no face). Out of probes, they take the latest landing up to 12 s
  early, and the decoder drops what comes before the target. CI scenario: a movie whose clips'
  clocks jump back and forth and end early (`faces-clips-scrambled.mpg`).
- **0015, amstream:** hailing a station froze X3, with its voice looping. A face seek ended the
  stream at once. The stream thread then held the media stream filter's lock while sending
  EC_COMPLETE, which needs the graph's event lock. X3's main thread held that event lock while
  the graph enumerated the filter's pins, which needs the filter's lock. EC_COMPLETE is now sent
  after the filter's lock is released. CI scenario: the stream ended from a second thread while
  the graph runs and pauses 3000 times. Stock deadlocks every time.
- **0014, dsound:** the 0.1.18 mixer summary showed what X3 plays: six or seven mono 16-bit
  voices whose rates it changes all the time, 34 to 61 kHz, plus 44.1 kHz stereo music. Above
  48 kHz a voice still went through the FIR at 85 taps or more, and the mixer's busy share rose
  from 4 % to 11 % with 1.7 such voices. Buffers up to twice the device rate now use a 24-tap
  kernel stretched by the ratio (cutoff at 0.45 of the device rate). Locally: tones 80-93 dB
  clean, content that would fold back around 24 kHz 78-100 dB down, and an X3-like mix of seven
  voices 0.44-0.56 s of mixer CPU against 0.94-0.98 s stock. CI adds pitched-up tones and a
  fold-back check.
- **0013, dsound:** after 0011 the mixer thread still took 11 % of a core in X3. Every sample
  went through two or three indirect calls (`dsb->get`, `dsb->put`, `put_aux`), which under
  Box64 cost more than the arithmetic. 16-bit PCM, mono or stereo, into the stereo device is now
  read and written directly, in the same-rate path and in the 16-tap path; the values are the
  same. Locally, ten buffers: 0.25-0.29 s of mixer CPU against 0.38-0.43 s. With the x3media
  channel (on in every run) the mixer also logs, every ten seconds, how busy it was and what it
  mixed: buffers playing and audible, at the device rate, slower or faster, and their formats.
- **0012, winegstreamer:** the MPEG audio, MP3 and MPEG video decoders crashed when stopped
  while the splitter was still delivering. `filter_Stop()` destroys the decoder's GStreamer
  transform and sample queue under the stream lock and only then marks the filter stopped; the
  splitter's thread could take the lock in between and push into a NULL queue
  (`EnterCriticalSection(NULL)`, "unhandled page fault on read access to 00000014"). X3 hit it
  on the Thor when loading a save stopped the menu music. The decoders now refuse samples once
  the transform is gone. x3media's `stops` scenario (300 run/stop cycles of each MP3) crashed in
  about half its runs of 100 cycles before, and never after.
- **0011, dsound:** X3 plays its sounds from 44.1 kHz buffers into a 48 kHz device, and
  DirectSound resamples every voice with a 7907-point FIR: about 66 taps per output sample and
  channel, with two 64-bit divisions per sample. On the Thor that runs as emulated x86 and the
  mixer took 13-48 % of a core. Buffers slower than the device rate now go through a 16-tap
  Kaiser-windowed sinc (cutoff 0.45 of the input rate, 256 phases with linear interpolation).
  In Wine's own mixer, tones from 1 to 15 kHz at 44.1 kHz come out 78-84 dB above everything
  else (the FIR: 83-87 dB), and the mixer uses about a third of the CPU time. Buffers faster
  than the device keep the FIR. `WINEDSOUNDRESAMPLER=fir` (or `Resampler`=`fir` under
  `HKCU\Software\Wine\DirectSound`) restores the FIR everywhere; the launcher's **Sound
  resampling** option sets it. CI plays tones through stock and patched DirectSound into an
  ALSA file sink shaped like the device output and checks quality and CPU time, and runs Wine's
  DirectSound suites with the same sink.
- **0010, winegstreamer:** 0.1.14's logs showed the time codes right but GStreamer's MPEG-PS
  demuxer landing far from where it was sent: 2.8 s past the start of a preroll (the face came
  1.4 s late), and 12.6 s before another, which 0009 took for bad time codes, falling back to
  straight seeks for the session. The first GOP after a seek now says how far off the landing
  is. Unless it lies between 2.5 s and 0.15 s before the target, the splitter drops that buffer
  and seeks again by the difference, aiming a second early, up to three times. The corrective
  seek runs on the stream thread with the buffer released and changes nothing downstream.
  Time codes are judged by continuity alone now, and the first GOP after every seek is logged.
- **0009, winegstreamer:** X3's face movie has no time stamps in its video packets, so on the
  Thor every face frame came out of GStreamer untimed (0.1.13's logs). 0007's early seek then
  backfired: the decoder could not tell the 1.5 s before the target from the target, and showed
  it, so most of every call showed the end of the previous face or another one. MPEG-1 video
  has its own clock: the time code in each GOP header and each picture's place in display
  order. The splitter now times untimed MPEG-1 video from those, relative to the movie's first
  time code, while they check out: the first after a seek must lie within 2 s of where the seek
  went, and each later one must follow from the pictures of the GOP before it. If they do not,
  the stream stays untimed and is sought straight to the target from then on.

**Building and testing:** CI builds both DLLs (PE side only; `winegstreamer.dll` keeps using the
runtime's own `winegstreamer.so` from the same source) from the `wine-10.0` tag. It then runs, on
the runtime's exact Wine build (Kron4ek 10.0 WoW64) with GStreamer, stock DLLs against patched:

- Wine's amstream conformance suite. The patched DLL must pass a test the stock one fails, and
  must not fail one it passes.
- Wine's suites for the MPEG decoders and splitter (`quartz_test.exe mpegvideo`, `mpegsplit`,
  `mpegaudio`, `mpeglayer3`). No new failures allowed. 0004 makes one `mpegaudio` todo pass
  (timestamps after a flush), so the patch removes that todo.
- `tests/wine/x3media.c`, which plays media through amstream the way X3 does, in a prefix set up
  like the device's (made with winegstreamer disabled, then registered as the runner does it):
  - a 44.1 kHz MP3 (sector music);
  - a 48 kHz MP3 into a 44.1 kHz stream (the menu track);
  - WMA 2 in ASF (speech);
  - unpositioned mono at 22 kHz into a 44.1 kHz stereo stream (what GStreamer's WMA decoder
    makes of speech; a WAV file, so it runs without the ASF plugin too);
  - seeking back and forth in one MPEG-1 movie (the comms faces): eight one-second clips, each
    one colour under noise, at a constant 640 kbit/s so that frames span several packs, as in
    `mov/00001.dat`. The test first plays the movie to learn where each clip starts, and no
    frame may be lost doing so. Then it seeks in turn while the movie runs, after pausing it,
    and after stopping it (X3's way), backwards too. After each seek, every frame must show that
    clip, the first one at the target time, and no update may stall. Stock Wine loses two frames
    in three, then stalls after the first seek; 0.1.10's DLLs showed the wrong clip after every
    stopped seek.
  - the same movie with the time stamps taken out of its video packets
    (`tests/media/strip_pes_timestamps.py`), as X3's is. 0.1.13's DLLs showed another clip in
    110 of 120 frames, stock Wine in 39; with 0009, none.
  - the same, with its pack clocks bent up to 1.5 s from the pictures (`tests/media/skew_scr.py`),
    so the demuxer's seeks land off as they do in X3's movie: 0.1.14's DLLs showed another clip
    in 50 of 120 frames; with 0010, none.

  All seven must pass with the patched DLLs.

The app binds both DLLs over the runtime's copies, and the runner checks their hashes
(`wine_patches` in `x3-state.json`).

### Media filters in older prefixes

A Wine prefix made before the media add-on was installed has winegstreamer's COM classes, but
not its DirectShow filter entries. Those are written by `DllRegisterServer()`, which never ran
while winegstreamer was disabled. Without them DirectShow has no GStreamer splitter, so speech
and the menu track can't be rendered, while MPEG files still play through the MPEG-1 splitter.
With the add-on installed, the runner looks for the splitter's entry in `system.reg` before each
launch and runs `regsvr32 winegstreamer.dll` (32- and 64-bit) if it's missing. The
`gstreamer_filters` field in `x3-state.json` shows the result.

## Controls

The profile is the six-layer scheme in [04-controls.md](04-controls.md), loaded from
`controls/generated/x3app-controller.json`. The editor is under **Controller mappings**, and
**Reset controls to X3 default** restores the profile. The app adds three actions that TRASC lacks:

| Action | Default binding | What it does |
| --- | --- | --- |
| `HelpOverlayToggle` | Select + Start | Pins or unpins the help overlay. Holding Select alone shows it while held. |
| `TextInput` | Select + Y | Opens the Android keyboard dialog, for ship names and console text. |
| `ClientMenu` | Select + B | Opens the gear menu. |

By default, Wine's gamepad driver (`winebus.sys`) is switched off, so X3 sees only the
keyboard and mouse input the layered profile produces. Wine can see the Thor's built-in pad (SDL2
and udev), and X3 AP reads it through XInput with its own bindings. In the fourth device run, that
doubled actions and made the ship turn and accelerate on its own.

The launcher option **Let X3 also read the gamepad itself** turns Wine's gamepad driver back on.
Use it only with the app's controller profile cleared.

The keyboard can also send numpad and Pause keys (`NumpadEnter`, `Numpad0`–`9`, `NumpadAdd` and so
on), because X3 binds several actions to them.

When you rebind a control, the overlay shows "(custom)" for it instead of the default label.

## Logs

**Tools → Export logs…** writes a zip that contains:

- `x3-wine.log`: Wine and game output
- `x3-proot.log`: runner output; `x3-state.json`: the runner's last state
- `x3-prefix.log`, `x3-vulkan.log`, `x3-graphics.log`: prefix setup and the Turnip/DXVK preflight
- `x3-audio.log`
- `client-input.log`, `client-frame-bridge.log`
- `android-crash.log`
- the import record and launch status, in `metadata.json`

Attach the zip to an issue in this repository when something fails.

## Building

CI builds every push. See `.github/workflows/ci.yml`:

1. Run the runner unit tests, the controller generator check and the controller engine checks: the
   X3 app's engine, and TRASC's own engine through `tools/trasc_check`.
2. Fetch and verify the TRASC payload with `python3 -I scripts/fetch_trasc_payload.py`.
3. Build with `gradle :app:assembleDebug` (AGP 8.9.1, SDK 35, arm64-v8a only).
4. Check the APK against the pinned preview certificate.
5. On `main`, publish the APK, `build-info.json` and `launcher-sources.tar.gz` to the `preview`
   release.

To build locally, you need JDK 17, Android SDK platform 35 with build-tools 35.0.0, and Gradle
8.11:

```sh
python3 -I scripts/fetch_trasc_payload.py
gradle :app:assembleDebug
python3 -I -m unittest discover -s tests -v
```

## Known gaps

- **Display:** frames come over RFB only. TRASC's native presentation library is tied to TRASC's
  package name, so its zero-copy path is not available yet.
- **Music, comms voices and the comms faces** need the media add-on (see below). Without it, only
  sound effects play.
- **Loading** from the menu into a game took 180 s in the sixth Thor run. It is bound by
  emulating X3's own code, so settings alone are unlikely to reach 30 s.
- **Route A** (native Linux `X3AP_main` via BOX32) is not wired into the app.

## Device runs

### 13 November 2026, AYN Thor (Android 13, Adreno 740), build 0.1.1

**What worked:**

- **Import:** 5,952 files, 11.0 GB. The NoSteam `X3AP.exe` was detected, and it is Large Address
  Aware.
- **Startup:** the runtime probe passed, and seccomp acceleration was active. Building the Wine
  prefix took 68.5 s. DXVK 2.5.3 started on Turnip 24.3.4 (Adreno 740), and the ALSA to AudioTrack
  bridge opened at 48 kHz.

**Result:** a black screen.

**Cause:** `X3AP.exe` aborted about 8 s after start:

- It sets up DirectShow at start-up.
- DirectShow's `devenum` opens every installed video codec to list it.
- Wine's Indeo 5 codec (`ir50_32`) delay-loads `winegstreamer`, which is disabled.
- Wine aborts the whole process when a delay load fails.

**Fixes in 0.1.2:**

- `ir50_32` is disabled.
- The runner now reports this kind of abort as an error instead of sitting on an empty Wine
  desktop.
- The game-process marker matches the runner. 0.1.1 never found the game process, so it could not
  tell the game had gone.
- The session ends by itself when X3 exits.
- The right-stick mouse channel retries its connection. It had lost a start-up race and stayed off
  for the whole session.

### 13 November 2026, AYN Thor, build 0.1.2

**What worked:** the codec crash was gone. X3 got further, past DXVK device setup, DirectSound
and DirectShow, and the right-stick input channel connected.

**Result:** still a black screen.

**Cause:** X3AP.exe stopped about 7 s in, at `0x4F9975`. Box64 reported:

```text
Unimplemented 32bits Opcode ... 66 0F 01 E0
```

That instruction is `smsw ax`, part of the game's CPU and FPU check at start-up. Box64 knew
`smsw` but not this prefixed form. Wine then reported an "illegal instruction", which 0.1.2 did
not recognise as an error, and every Wine process exited 10 s later.

**Fixes in 0.1.3:**

- The app ships a patched build of the runtime's own Box64 commit
  ([patches/box64](../patches/box64/README.md)). It is tested in CI with the exact instruction
  bytes from the game.
- The runner names any "Unhandled …" crash, including the x86 instruction Box64 could not run.
- The runner ends the session with an error when Wine shuts down before the game window appears.

### 14 November 2026, AYN Thor, build 0.1.3

**What worked:**

- The patched Box64 passed the `smsw` check.
- X3's launcher opened.
- After **Start**, DXVK built the 1280×720 fullscreen device.

**Result:** a black screen. After the first frame, every X3 and DXVK thread was asleep, using no
CPU, until the session was stopped.

**Cause:**

- The game asks for vsync, so DXVK 2.5.3 switched the swapchain to `VK_PRESENT_MODE_FIFO_KHR`.
- In FIFO mode, DXVK's `dxvk-frame` thread waits for each frame with
  `vkWaitForPresentKHR(..., UINT64_MAX)`. On this display path (Wine X11 surface, Mesa software
  WSI, Xtigervnc) that wait never returns.
- The frame-latency limit then blocked the game thread.
- In IMMEDIATE mode DXVK skips that wait. TRASC's `vulkan-probe` never waits for a present, so
  it could not catch this.

**Fixes in 0.1.4:**

- `DXVK_CONFIG` sets `d3d9.presentInterval = 0`, which keeps DXVK in IMMEDIATE mode, and
  `d3d9.maxFrameRate` set to the display rate (30 or 60), which replaces vsync's pacing.
- `x3-state.json` records the configuration as `dxvk_configuration` and the chosen present mode as
  `dxvk_present_mode`.
- Thread samples now record each sleeping thread's kernel wait channel and syscall, when Android
  allows reading them. A future hang will show what the threads are waiting on.

### 14 November 2026, AYN Thor, build 0.1.4

**What worked:** X3 booted and reached gameplay at about 31 fps (median of Wine's present
counter). The present mode was IMMEDIATE, the frame cap 60, and audio ran through AudioTrack at
48 kHz.

**Problems:**

- **Only sound effects played.** DirectShow could not build a graph without `winegstreamer`. The
  media add-on fixes this.
- **Doubled inputs, and the ship turning and accelerating by itself.** `winexinput.sys` was
  loaded, so Wine had found the built-in pad. X3 read it through XInput on top of the app's
  mappings. Fixed in 0.1.5 by switching off `winebus.sys`, with an opt-in option to turn it back
  on.
- **The new game took about 3 minutes to load.** Most of that was crypto DLL churn: X3 opened and
  closed a CryptoAPI context 1,473 times while loading, apparently once per script it checks.
  Each cycle loaded and unloaded `rsaenh`, `crypt32` and `bcrypt`, together with their emulated
  Unix libraries and wrapped GnuTLS, at about 100–130 ms per cycle. Keeping those DLLs loaded for
  the life of the process would remove most of the delay. That fix is planned next.

### 14 November 2026, AYN Thor, build 0.1.5 (media add-on installed)

**What worked:**

- **Controls:** better, because Wine's gamepad driver was off.
- **GStreamer:** `winegstreamer` loaded with native GStreamer under Box64. The "Wave Parser",
  "MPEG-I Stream Splitter" and "AVI Splitter" failures were gone. Wine built an MP3 decode
  chain: `l3codecx.ax` and `mp3dmod`.
- **Frame rate:** 47 fps.

**Problems:**

- **Loading was still slow.** 1,467 crypto cycles took 208 s.
- **Music and voices were still silent.** About 14 s of audio after the MP3 decoder appeared,
  then silence.
- **Unregistered decoder class.** X3 asked COM 38 times for class
  `{874131cb-4ecc-443b-8948-746b89595d20}`, which Wine does not register. The only other trace
  of that GUID is Wine bug 48763, where X2 and X3 ask for `CLSID_CWMSPDecMediaObject`, the
  Windows Media Audio **Voice** decoder (format tag 0x000A). That suggests some speech is
  WMA Voice, which Wine has no decoder for.

**Changes in 0.1.6:**

- **`x3pin.exe`** (`native/x3pin`) now starts X3AP.exe. Once the launcher dialog is idle, it
  loads `bcrypt`, `crypt32` and `rsaenh` into the game with `CreateRemoteThread(LoadLibraryW)`.
  The extra reference stops them unloading, so the crypto cycles no longer reload them. CI
  builds it with MinGW and tests it under real Wine:
  - a control run shows the DLLs unloading;
  - with `x3pin`, they stay loaded;
  - arguments and the exit code pass through.

  `x3-state.json` records the result as `crypto_pin`.
- **Media diagnostics, for one run:**
  - A survey of `soundtrack/` and `mov/` records extensions and container/codec, including the
    codec tags of ASF audio streams, as `media_files`.
  - Media Wine channels are on: warn and fixme for amstream, quartz, strmbase, winegstreamer,
    qasf, wmvcore, dmo, msacm, mpeg3, mp3dmod and mfplat, plus trace for amstream, which names
    each file X3 opens.
  - The first 8 MB of the Wine log is kept as `x3-wine.start.log` when the log rotates.

### 14 November 2026, AYN Thor, build 0.1.6

**What worked:**

- **Crypto pinning:** the CryptoAPI reload churn was gone, one load instead of about 2,190.
  Menu to game went from 454 s in the run before (no pinning) to 180 s, measured as the pause
  in Wine's present trace.
  The `crypto_pin` field stayed empty only because `x3pin`'s report went to a console nobody
  read.
- **Media survey:** see the media add-on section for what X3's folders hold.

**Problems:**

- **Still too slow.** During the 180 s, X3's main thread ran at 80–100 % of one core, mostly
  the Cortex-X3. Nothing else was busy. That is emulated game code, not Wine or I/O.
- **No music.** The menu produced about 22 s of non-silent output through X3's single DirectSound
  stream, then silence. The MP3 chain (`l3codecx.ax`, `mp3dmod`) was built. Not explained yet.
- **No Betty or NPC voices.** They are WMA 2 in ASF, and add-on v1 had no WMA decoder.
- **Crash on hailing an NPC.** The game died with an unhandled page fault while the comms
  face video started:
  - X3 changes the DirectDraw stream's format while its graph is running, which needs a
    reconnect.
  - The upstream pin refuses to disconnect while running (`VFW_E_NOT_STOPPED`), but Wine's
    `ddraw_IDirectDrawMediaStream_SetFormat` went on and disconnected its own side, which frees
    the connection's media type.
  - The upstream filter kept delivering frames, and `ddraw_meminput_Receive` read the
    bit depth through the freed, NULL format block.

**Changes in 0.1.7:**

- **Media add-on v2** with libav, for WMA 2 voices. Tap **Download media add-on** again.
- **Patched `amstream.dll`** (`patches/wine/0001`, `0002`): a format change on the running comms
  video is now converted per frame instead of reconnecting. Where it can't be converted, it fails
  cleanly with both sides still connected. See "Patched Wine DLLs".
- **Load time:**
  - CPU profiles **fast** (default) and **fastest**, written into X3AP.exe's Box64 section.
  - A request to Android to keep the main thread on the biggest core (`uclamp.min`).
  - **last load N s** in the status line and `present_pauses_seconds` in `x3-state.json`.
  - `x3-threads.log` now records the main thread's user and system time, page faults and time
    spent waiting for a CPU.
- **Diagnostics:**
  - `x3pin` writes its report to a file the runner reads (`X3PIN_LOG`).
  - The media channels were traced on the wrong name in 0.1.6: amstream logs on Wine's
    `quartz` channel. **Sound diagnostics** now traces `quartz`, `dsound` and `msacm`.
  - `x3-audio.log` reports peak and RMS levels per interval, so silence and quiet music can be
    told apart.
  - The survey tells MPEG program streams from elementary video streams.

### 14 November 2026, AYN Thor, build 0.1.7

**What happened:** X3's launcher came up, but after it the screen stayed black until the run was
stopped 155 s later.

- X3 created its D3D9 device and presented one frame. Then its main thread ran at 100 % of a core
  for two minutes. Its system time and page-fault count didn't move once in that time, and its
  other threads and wineserver slept.
- In the 0.1.6 run, X3 set up DirectSound half a second after that same first frame. This time
  Wine logged nothing more at all, and amstream and the media add-on were not loaded yet. So the
  stall came before any of 0.1.7's media changes ran.
- What did change at that point was the CPU profile. 0.1.7's default **fast** was Box64's own
  "fast" profile: on top of bigger blocks and direct call/return, it treats CALL/RET as never
  needing flags (`SAFEFLAGS=0`) and keeps running translated code whose page was written to
  (`DIRTY=1`). Either can leave a loop that never ends.
- **Other results:**
  - The `uclamp.min` request was refused (`EPERM`): Android doesn't let an app raise its own
    threads' clamp.
  - `x3pin` reported through its log file this time (`crypto_pin` 3/3).
  - Add-on v2 and both amstream patches were installed and verified.
  - The survey showed the comms faces are MPEG-1 program streams (15 in `mov`, 2 in
    `addon/mov`), plus 2 elementary streams.

**Changes in 0.1.8:**

- **balanced** is the default again. The saved profile choice starts over, so the 0.1.7 **fast**
  pick doesn't carry over.
- **fast** no longer includes `SAFEFLAGS=0` and `DIRTY=1`. It only builds bigger blocks with direct
  call/return. Both fast profiles are marked as experiments.
- The runner warns about a main thread that spins without kernel work (`main_thread_spinning`).
- The `uclamp.min` request and its launcher option are gone.

### 15 November 2026, AYN Thor, build 0.1.8

Sound diagnostics were on for this run.

**What worked:**

- The game started and loaded, and sector music played.
- The comms face showed instead of crashing (patches 0001 and 0002).
- The load pauses were 10.7 s and 17.1 s at startup and 117 s into the game, with a longer
  302 s pause later.

**Problems:**

- **No main menu music, no Betty, no NPC voices.** X3 sets its mixer format on an amstream audio
  stream, then opens the file:
  - The menu track `soundtrack/08404.mp3` is 48 kHz. The MPEG-1 splitter and MP3 decoder offered
    only 48 kHz, and the stream refused anything but X3's format (`E_INVALIDARG`, then
    `VFW_E_CANNOT_CONNECT`).
  - Speech (`addon/mov/00144.dat`, `00244.dat`, WMA 2 in ASF) found no filter at all
    (`VFW_E_CANNOT_RENDER`). The GStreamer splitter wasn't among the registered DirectShow
    filters (see "Media filters in older prefixes").
  - Sector tracks are 44.1 kHz, which is why they played.
- **The comms face flickered between pilots.** All faces are in `mov/00001.dat`: a 640 MB,
  51-minute MPEG-1 movie at 256×256 and 30 fps. X3 seeks to a pilot's clip with
  `IMediaSeeking::SetPositions`. The decoder kept the old position's frames and reference pictures
  across the seek.
- **The log lost the middle of the session.** Tracing dsound and dsound3d produced three
  quarters of the output and filled each 8 MB segment in seconds.

**Reproduced off the device:** `x3media.exe`, built locally with clang and Wine's headers, showed
all three problems on stock Kron4ek Wine 10.0 with the host's GStreamer. The patched PE DLLs
can be built the same way (clang, lld, Wine's headers via `widl`, Kron4ek's import libraries,
`winebuild --builtin`), which is how 0004's quality-of-service fix was found:

- `0x80040217` for the 48 kHz MP3 and for ASF;
- after seeks, 47 of 60 frames came from the wrong clip.

**Changes in 0.1.9:**

- The runner registers winegstreamer's filters when they are missing.
- Patches 0003 (amstream) and 0004 (winegstreamer), with the CI scenarios above.
- **Sound diagnostics** trace DirectShow only (`quartz`, `strmbase`, `msacm`). They leave out
  per-sample and reference-counting lines, and count what they leave out
  (`wine_log_dropped_lines`).


### 15 November 2026, AYN Thor, build 0.1.9

Media diagnostics were on for this run.

**What worked:** the main menu music, sector music, Betty and NPC voices. The filters were
registered on the first launch (13.5 s, once).

**Problems:**

- **The menu music restarted a couple of times.** X3 reads music two seconds at a time. Each of
  those reads took seven to nine seconds to fill: the MP3 decoder connected with amstream's PCM
  type, sized its buffers from it, and sent 16 bytes per sample. That made about 22,000 samples
  per read. Fixed by 0003's allocator requirements: about 20 samples per read.
- **The comms face still cycled between pilots.** The log lost the comms part of the session
  (see below), but a movie built like `mov/00001.dat` showed what happens:
  - the demuxer landed up to 0.8 s after the target (0007);
  - after a backward seek, frames with negative times froze the stream (0006);
  - GStreamer dropped two frames in three for QoS (0006).
- **Slow loading and play.** X3's main thread ran at 91% of a core for the whole session: X3's
  own code and DXVK's 32-bit d3d9, both under emulation. The other main costs, each on its own
  core, were DirectSound's mixer (16%: it resamples X3's 44.1 kHz buffers to the 48 kHz output),
  the X server and the swapchain thread (16% each), and wineserver (15%). The diagnostics
  themselves wrote 4.4 GB of trace, almost all of it the 16-byte music samples, so this run's
  load times (a 179 s pause) are not representative.

**Changes in 0.1.10:**

- Patches 0003 (allocator requirements), 0006 and 0007; the face-seek scenario uses a realistic
  movie and checks every frame.
- Verbose logging and media diagnostics now apply to the next launch only.


### 15 November 2026, AYN Thor, build 0.1.10 (CPU profile fast)

**What worked:** audio throughout. Loading felt faster: the two game loads took 146 s each,
against 183 s and 180 s in the two earlier runs on the balanced profile. In flight the median
was 32 frames per second, against 24 and 29.

**Problems:**

- **The comms window was still wrong.** The run had no media traces, but the previous run's
  showed X3's pattern: it stops a movie (or pauses it), seeks, then runs it. 0007 only moved
  seeks on a running or paused movie. On a stopped one, the splitter seeks when streaming
  starts, and that seek went to the plain target. `x3media.exe`, extended to seek all three
  ways, showed 0.1.10's DLLs landing on the wrong clip after every stopped seek (white sought,
  black shown).
- **Performance.** X3's main thread ran at 95% of a core in flight and about 86% while
  loading, of which 10–23% was kernel time. In 3 of 32 samples taken during loads, it was
  stopped by PRoot. Nothing else was near a full core: the swapchain thread 28%, the X server
  23%, DirectSound's mixer 17%.

**Changes in 0.1.11:**

- 0007 also moves the seek made when streaming starts, and the MPEG video decoder drops frames
  from before the start position after a start as well as after a flush.
- `fast` is the default CPU profile.
- `main_thread_profile` in `x3-state.json`: the game's main thread sampled 20 times a second,
  shares of running, waiting and stopped by PRoot, and the commonest system calls, kept apart
  for loading (no frame presented for 4 s) and playing.


### 15 November 2026, AYN Thor, build 0.1.11 (CPU profile fastest)

**What worked:** loading took 143 s, and play ended at 42 frames per second (fast in the run
before: 146 s, median 32).

**Problems:**

- **The comms face video still glitched.** The run had no media traces, and the previous
  diagnostic run lost the comms part of its log to rotation. So 0008 adds a light media log
  that is always on.
- **The main thread lost the prime core.** The new main-thread profile split time like this:

  | | Running | Asleep | Stopped by PRoot | Disk |
  |---|---:|---:|---:|---:|
  | Loading | 73% | 15% | 7.5% | 4.3% |
  | Playing | 72% | 26% | 1.8% | |

  Asleep while playing was almost all in `futex` (19%): waiting for other threads, mostly the
  presentation chain. The swapchain thread used 31% of a core and the X server 23%.

  The 10 s thread samples explained part of the loading time. The supervisor's own CPU mask
  changed every few seconds (0-5, 0-6, 0-4,6-7, 0-5,7, 0-7). `allow_game_cpus` copied it onto
  every game thread, 12 to 59 threads a time. Whenever it lacked CPU 7, X3's main thread ran on
  the A715/A710 cores (CPUs 3-5) for the next stretch: most of the loads.
- **Box64's DynaCache** (0.4.4 caches translated code in `$HOME/.cache/box64` by default) left
  no trace in the logs. Two balanced runs both loaded in about 180 s, so whether it holds X3's
  32-bit code is unknown.

**Changes in 0.1.12:**

- Patch 0008 and `trace+x3media` in every run.
- CPU placement `prime` (new default, `cpu_affinity`): the main thread goes on the fastest
  core, re-checked every second, and other launch threads go off it. The supervisor's mask is
  no longer copied. `affinity_update`, `android_cpuset`, `prime_cpus` and `main_thread_repins`
  are in the state.
- `dynacache_at_launch` and `dynacache` (each minute): Box64's cache folder, files and bytes.
- Display path option: native surface (TRASC's frame bridge and its pinned
  `libtrasc-presentation.so`).

### 21 November 2026, AYN Thor, build 0.1.12 (native surface; then also Turnip 26.0.0)

**What worked:** both runs were faster than 0.1.11 (143 s, 42 fps):

| | Load | Median fps | 75th / 90th percentile |
|---|---:|---:|---:|
| Native surface, Turnip 24.3.4 | 98.5 s | 44 | |
| Native surface, Turnip 26.0.0 | 94.8 s | 50 | 59 / 60 |

- Prime placement held: the main thread stayed on CPU 7 (5 re-pins in the run).
- Box64's DynaCache works: 240 files, 69 MB, `X3AP.exe` and `d3d9.dll` among them.

**Where the time goes now:**

- X3's main thread was busy 83% of the playing time, and 85-94% in the 42-48 fps stretches.
  Most of its sleep was in `futex` (9%), which includes waiting at the 60 fps cap.
- Other threads: DXVK's command thread 8-16% of a core, the swapchain thread 3% (31% on
  RFB), the X server 12-16%, the frame bridge 8%. DirectSound's mixer used 15-48%: it
  resamples every voice to 48 kHz with a 66-tap filter, in emulated x86 code. These all run on
  other cores.
- The game rendered at 1280×720, so the GPU is unlikely to be the limit. The run could not
  show it either way.
- So 60 fps in busy scenes needs about a quarter less work on the main thread per frame. That
  work is X3's own code plus DXVK's Direct3D 9 front end, both translated by Box64.
- **Comms faces:** neither run played a face clip. The face stream opened, paused and
  stopped with 0 frames and 0 updates, so there is nothing to compare yet.

**Changes in 0.1.13:**

- DXVK 3.1.1 option (default), pinned by SHA-256 from the upstream release. 2.5.3 stays
  available. The frame cap goes in `dxvk.maxFrameRate` for 3.x. The state gains
  `dxvk_requested`, `dxvk_loaded` and `dxvk_binding_model`.
- New defaults: Turnip 26.0.0 and the native surface.
- `main_thread_profile.below_cap`: the playing samples taken while Wine reported more than 3 fps
  under the cap.
- `clock_profile`: once a second while playing, at the cap and below it, CPU 7's clock and
  limit and, when Android allows it, kgsl's GPU busy share and clock.

### 21 November 2026, AYN Thor, build 0.1.13 (DXVK 3.1.1, then 2.5.3)

**What happened:**

- **DXVK 3.1.1 crashed X3** about 8 s after the menu appeared. The device came up without
  complaint: Vulkan 1.3 features all present, legacy binding model, IMMEDIATE present. Then
  DXVK's command thread hit `assert(!status && "vkCreateGraphicsPipelines")` in winevulkan.
  That means a fault inside the call: in Wine's 32-to-64-bit conversion, Box64's Vulkan bridge
  or Turnip's shader compiler. The log cannot say which. That run used the **fastest** CPU
  profile, which drops Box64's x86 memory ordering, and DXVK 3's new multithreaded code may
  depend on it.
- **The comms faces were wrong, and now we know why.** This run played faces: 391 frames
  over several calls. Every frame of X3's face movie arrived untimed: its video packets carry no
  time stamps. So after each of X3's seeks the decoder could not drop the 1.5 s that 0007
  seeks early by, and showed them. The same thing happens with the test movie once its time
  stamps are stripped: another clip in 110 of 120 frames.
- **The fastest core was capped.** CPU 7's limit stayed at 2477 MHz for the whole run, against
  its 3187 MHz maximum, and it averaged about 2100 MHz. The GPU ran at its lowest step
  (401 MHz) and was about 40% busy, so it is not the limit.
- **Android left CPU 7 out about a quarter of the time,** and X3's main thread then ran on any
  core, the little ones included.
- **Start-of-game stutter:** after the 153 s load, presenting stopped for 12 s, 5 s and 9 s.
  X3's main thread was busy throughout and its memory was growing, so this is X3 loading
  the sector, slowed by the capped core. 0.1.12's runs had pauses of the same size.

**Changes in 0.1.14:**

- Patch 0009: untimed MPEG-1 video timed from its GOP time codes (see above), and a new
  x3media scenario with a movie without time stamps.
- DXVK 2.5.3 is the default again. With 3.1.1, Box64 reports faults with backtraces
  (`BOX64_SHOWSEGV`, `BOX64_SHOWBT`), and a winevulkan assert stops the launch with a message.
- The main thread falls back to the big cores (`big_cpus`, `main_thread_big_core_fallbacks`).
- `performance_hint` on the status line when the prime core is held below 92% of its top clock
  (0.1.16: `clock_note`, a neutral note).

### 6 December 2026, AYN Thor, build 0.1.14 (DXVK 2.5.3, fastest CPU profile)

**What happened:**

- **Comms faces improved but still went wrong at times.** The time codes worked: the first
  seek's frames were timed exactly. But GStreamer's demuxer landed 2.8 s past the preroll start,
  so the face appeared 1.4 s late, and on the next seek 12.6 s early. 0009 took that for bad
  time codes and fell back to straight seeks for the rest of the session.
- **Clocks:** CPU 7 was held at 2477 of 3187 MHz again and averaged about 2270 MHz. The GPU
  was 78 % busy while below 60 fps, at 400-550 MHz (it can reach 680). X3's main thread ran
  only half the time on CPU 7: Android took the core away for the rest, and the main thread
  then ran on CPUs 3-6. The frame rate was below 60 for 85 % of the samples, with a median of
  31 fps over 20 minutes of play, so both the CPU and the GPU were near their limits at the
  clocks they were given.
- **Other threads:** DirectSound's mixer used 13 % of a core on average, the X server 7 %, the
  frame bridge 7 %, wineserver 5 %, DXVK's threads 13 % together, and `conhost.exe` 2.8 %:
  a console for `x3pin.exe` that nobody reads.
- The DXVK 3.1.1 log in this bundle is 0.1.13's crash, carried along by log rotation: 3.1.1
  was not tried again.

**Changes in 0.1.15:**

- Launcher: Play / Options / Setup pages, gamepad navigation with a visible focus ring, L1/R1
  page switching, Start to play.
- Performance overlay at top left (off / FPS / detailed), switchable in game; DXVK's own HUD
  now off by default and offered as off / FPS / full.
- Second-screen companion panel (groundwork): hotkey pages, touchpad, live stats.
  `SecondScreen` uses a Presentation where the display allows one, otherwise an activity on
  that display, and never takes key focus.
- Patch 0010 (corrective seeks for the face movie) and the skewed-clock test.
- Performance: an Android performance hint session for X3's main thread; the app is marked as a
  game; `x3pin.exe` is built as a GUI program, so no `conhost.exe` runs beside X3; an option to
  force Turnip's rendering mode; `clock_now` (this second's clocks, GPU limit and main-thread
  load) in the state for the overlay.
- Exported logs carry the device's performance-related settings, Android's thermal status and
  the displays it reports.

**Changes in 0.1.16:**

- The app no longer recommends High Performance mode. It runs within the limits you set (a
  power mode or a governor tool such as ClusterTune); the status line only notes the fastest
  core's ceiling (`clock_note`).
- Android performance hints are opt-in (Options > Power and clocks), off by default: within
  your limits they make Android clock X3's thread up sooner, for more power and heat.
- Patch 0011: DirectSound resamples X3's 44.1 kHz voices with a 16-tap polyphase filter instead
  of Wine's 66-tap FIR: about a third of the mixer's CPU time, near-identical sound. The
  launcher's **Sound resampling** option switches back. CI checks tone quality and CPU time
  against the stock DLL and runs Wine's DirectSound suites.
- `dsound.dll` is compiled with SSE2 maths, like the runtime's own Kron4ek DLLs: as x87 code
  (gcc's i686 default), which Box64 also runs slower, Wine's own FIR took 1.5 times the stock
  DLL's CPU time in CI. amstream and winegstreamer stay as built for the Thor runs: built with
  SSE2, the untimed-movie seek scenario hung in CI.
- DXVK 2.7.1 as a third choice (pinned upstream release, checked against its hash).

**Changes in 0.1.17:**

- Patch 0012 fixes the crash when loading a save (the same crash that sometimes ended the
  faces seek scenario): winegstreamer's decoders no longer take samples after stopping has
  destroyed their transform. CI runs 300 run/stop cycles of each MP3 through amstream.
- DXVK 2.7.1 and 3.1.1 run X3 with Box64's strict memory ordering, and DXVK reporting
  `VK_ERROR_DEVICE_LOST` ends the session with advice instead of a frozen game.
- The DLL tests no longer hang on a crash (winedbg prints its backtrace without a dialog) and
  report a hung scenario as failed instead of aborting the run.

**Changes in 0.1.18:**

- The second screen is drawn as a ship console: chamfered console buttons in each group's
  colour, with name, description, group and key, a light that comes on while held, console
  tabs, a status readout and a grid-lined touchpad.
- Patch 0013: DirectSound mixes 16-bit voices without per-sample indirect calls (about a third
  less mixer CPU locally) and logs a ten-second mixer summary, so the next logs show what X3
  plays and what it costs.
- Options > CPU emulation: a **lean** profile (fastest plus `SAFEFLAGS=0`) and a **Box64
  build** choice between TRASC's 0.4.4 and upstream of December 2026, both experiments for
  X3's main thread, the limit at about 38 fps.
- DXVK's **Full** HUD adds draw calls, submissions and its worker thread's statistics.

**Changes in 0.1.19:**

- Second screen: an animated circuit board behind the console keys (pulses along traces, a data
  bus, flashing and breathing lights; off in Options), the keys slightly translucent over it,
  and a STATS key that shows or hides the status readout.
- The December 2026 Box64 is the default (44 against 38 fps median in the Thor test); 0.4.4
  stays as the fallback. The lean CPU profile is gone: it hung X3 after the launch window.
- Patch 0014: DirectSound resamples X3's pitched-up voices (up to 61 kHz) with a stretched
  24-tap filter instead of Wine's FIR, about half the mixer CPU for X3's mix.

**Changes in 0.1.20:**

- Second screen, Map page: the universe drawn from the game's own files, mods included (sector
  owners in colour, names, gate links, suns, planets, stations and asteroids per sector; pinch
  or double-tap to zoom, drag to pan, tap for details), with the map keys in a strip below. The
  runner builds it at the lowest CPU priority when X3 starts (runner/x3_universe.py) and only
  again when the game's catalogs or loose map and text files change. It is the universe as
  defined at a new game, not live.
- Options > Diagnostics: **Profile X3's main thread**. x3pin samples X3's main thread 40 times
  a second and writes ten-second summaries to `x3-profile.log`: the share of each module, the
  hottest functions (a module's nearest export, or a 4 KB page of X3AP.exe) and which module
  called into each library. It is for finding where the world load and the in-flight pauses go.
- The runner reports the DynaCache folder the active Box64 build uses.

**Changes in 0.1.21:**

- Patch 0015: hailing a station no longer freezes X3. That was a lock-order deadlock between
  amstream and the filter graph.
- Patch 0016: comms faces find their place in X3's face movie again, even where the demuxer's
  seeks land anywhere or nowhere.
- The main-thread profiler samples five times a second instead of 40. In 0.1.20 each sample held
  X3's main thread for tens of milliseconds, and after 20 s the sampling stopped altogether.
  Each summary now says how long the samples held the thread. Sampling stops, with a note, if a
  context does not arrive within half a second, and the thread always resumes.

**Changes in 0.1.22:**

- Patch 0016: a face seek that ends the stream at once, before any picture, now starts the
  search too. In 0.1.21 only the search's own probes did that, so the docking face in the second
  sector never came. Probes also skip positions at or past one that found nothing, and the
  search has sixteen of them.
- The profiler no longer stops when a sample's context does not arrive (in 0.1.21 it stopped
  after 41 s). It counts the sample as "without a context", moves on with a fresh worker, and
  only counts a sample's hold when the thread really stopped. A caller must now be an address
  just after a call instruction, so that stale pointers left on the stack are not taken for one.
