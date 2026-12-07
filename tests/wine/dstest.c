/* Plays looping sine buffers through DirectSound and reports the process CPU time.
 * dstest SECONDS RATE:HZ[:CHANNELS] ...   e.g. dstest 5 22050:1000 44100:440:2 */
#define COBJMACROS
#include <windows.h>
#include <mmsystem.h>
#include <dsound.h>
#include <math.h>
#include <stdio.h>
#include <stdlib.h>

static double cpu_seconds(void)
{
    FILETIME c, e, k, u;
    GetProcessTimes(GetCurrentProcess(), &c, &e, &k, &u);
    return ((((ULONGLONG)k.dwHighDateTime << 32) | k.dwLowDateTime) +
            (((ULONGLONG)u.dwHighDateTime << 32) | u.dwLowDateTime)) / 1e7;
}

int main(int argc, char **argv)
{
    IDirectSound8 *ds;
    IDirectSoundBuffer *bufs[64];
    int n = 0, i;
    double seconds = argc > 1 ? atof(argv[1]) : 5, before, after;
    HRESULT hr = DirectSoundCreate8(NULL, &ds, NULL);
    if (FAILED(hr)) { printf("DirectSoundCreate8 failed %#lx\n", hr); return 1; }
    IDirectSound8_SetCooperativeLevel(ds, GetDesktopWindow(), DSSCL_PRIORITY);
    for (i = 2; i < argc && n < 64; i++) {
        int rate = 22050, hz = 1000, channels = 1, frames, f, c;
        DSBUFFERDESC desc = {sizeof(desc)};
        WAVEFORMATEX fmt = {WAVE_FORMAT_PCM};
        void *p1, *p2; DWORD l1, l2;
        short *s;
        sscanf(argv[i], "%d:%d:%d", &rate, &hz, &channels);
        fmt.nChannels = channels; fmt.nSamplesPerSec = rate; fmt.wBitsPerSample = 16;
        fmt.nBlockAlign = 2 * channels; fmt.nAvgBytesPerSec = rate * fmt.nBlockAlign;
        frames = rate * 2;  /* two seconds; whole periods of hz when hz divides rate*2 */
        desc.dwFlags = DSBCAPS_GLOBALFOCUS | DSBCAPS_CTRLVOLUME | DSBCAPS_CTRLFREQUENCY;
        desc.dwBufferBytes = frames * fmt.nBlockAlign; desc.lpwfxFormat = &fmt;
        hr = IDirectSound8_CreateSoundBuffer(ds, &desc, &bufs[n], NULL);
        if (FAILED(hr)) { printf("CreateSoundBuffer %s failed %#lx\n", argv[i], hr); return 1; }
        IDirectSoundBuffer_Lock(bufs[n], 0, 0, &p1, &l1, &p2, &l2, DSBLOCK_ENTIREBUFFER);
        s = p1;
        for (f = 0; f < frames; f++)
            for (c = 0; c < channels; c++)
                s[f * channels + c] = (short)(12000 * sin(2 * 3.14159265358979 * hz * f / rate));
        IDirectSoundBuffer_Unlock(bufs[n], p1, l1, p2, l2);
        n++;
    }
    before = cpu_seconds();
    for (i = 0; i < n; i++) IDirectSoundBuffer_Play(bufs[i], 0, 0, DSBPLAY_LOOPING);
    Sleep((DWORD)(seconds * 1000));
    after = cpu_seconds();
    for (i = 0; i < n; i++) { IDirectSoundBuffer_Stop(bufs[i]); IDirectSoundBuffer_Release(bufs[i]); }
    IDirectSound8_Release(ds);
    printf("buffers %d seconds %.1f cpu %.3f s (%.1f%% of one core)\n", n, seconds, after - before,
           100 * (after - before) / seconds);
    return 0;
}
