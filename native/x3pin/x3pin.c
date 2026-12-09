/*
 * x3pin.exe: start a program and keep Wine's CryptoAPI DLLs loaded in it for its whole life.
 *
 * Why: while loading a game X3AP.exe opens and closes a CryptoAPI context for every script it
 * checks (1,467 times for one LxXRM new game on the AYN Thor). Each close lets rsaenh.dll,
 * crypt32.dll and bcrypt.dll unload, and each open loads them again together with their
 * emulated Unix libraries (crypt32.so, bcrypt.so, wrapped GnuTLS) under Box64: about 130 ms per
 * cycle, 208 s for that load. One extra reference per DLL stops the churn.
 *
 * How: CreateProcess the command line we were given, wait until the program is idle at its
 * first window (X3's launcher dialog), then run LoadLibraryW("<dll>") in it through
 * CreateRemoteThread for each DLL. Nothing else in the program is touched; if pinning fails
 * the program just runs as it would have. Waits for the program and returns its exit code.
 *
 * Profiler (0.1.20, opt-in): when X3PROF_LOG names a file, x3pin also samples the program's main
 * thread five times a second for its whole life (40 in 0.1.20, which held it too long under
 * Box64): suspend, read EIP, ESP and the stack top, resume.
 * Each sample is charged to the module EIP is in (and its nearest export, where the module has
 * any) and to the first return address on the stack that lies in another module, the caller.
 * Every 30 seconds a summary is appended to the file, then one for the whole run at the end,
 * each with how long the samples held the thread.
 * The question it answers: where does X3's main thread spend a 109 s world load under Box64?
 * Suspending a thread costs it a signal round trip, so this stays off unless asked for.
 *
 * Usage: x3pin.exe PROGRAM [ARGUMENTS...]
 * Diagnostics, prefixed "x3pin:", go to stderr and are appended to the file named by the
 * X3PIN_LOG environment variable if set; the app reads the file. Since 0.1.15 x3pin is a GUI
 * subsystem program (with the same wmain): a console program made Wine start conhost.exe, which
 * used 2.8 % of a core for the whole session on the Thor, and nobody read that console anyway.
 * Build: i686-w64-mingw32-gcc -municode -O2 -s -Wl,--subsystem,windows -o x3pin.exe x3pin.c -lpsapi
 */
#ifndef _WIN32_WINNT
#define _WIN32_WINNT 0x0601   /* GetTickCount64, EnumProcessModulesEx */
#endif
#include <windows.h>
#include <psapi.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <wchar.h>

static void say(const char *format, ...)
{
    wchar_t path[MAX_PATH];
    va_list args;
    FILE *log;
    va_start(args, format); vfprintf(stderr, format, args); va_end(args);
    fflush(stderr);
    if (!GetEnvironmentVariableW(L"X3PIN_LOG", path, MAX_PATH) || !(log = _wfopen(path, L"a"))) return;
    va_start(args, format); vfprintf(log, format, args); va_end(args);
    fclose(log);
}

static const wchar_t *const pin_dlls[] = { L"bcrypt.dll", L"crypt32.dll", L"rsaenh.dll" };

/* ---- profiler ---- */

static wchar_t profile_path[MAX_PATH];

/* profiler output: appended to X3PROF_LOG */
static void psay(const char *format, ...)
{
    va_list args;
    FILE *log = _wfopen(profile_path, L"a");
    if (!log) return;
    va_start(args, format); vfprintf(log, format, args); va_end(args);
    fclose(log);
}

#define MAX_MODULES 256
#define PROFILE_PERIOD_MS 200     /* five samples a second: each holds the main thread a while */
#define PROFILE_WINDOW_MS 30000
#define MAX_BUCKETS 4096

struct export_entry { DWORD rva; char name[48]; };
struct module_info
{
    BYTE *base; DWORD size; char name[64];
    struct export_entry *exports; int export_count; BOOL exports_read;
};
struct bucket { char key[112]; unsigned int window, total; };

static struct module_info modules_seen[MAX_MODULES];
static int module_count;
static struct bucket where[MAX_BUCKETS], callers[MAX_BUCKETS];
static int where_count, caller_count;
static unsigned int window_samples, total_samples, window_lost, total_lost;

static int compare_exports(const void *a, const void *b)
{
    DWORD x = ((const struct export_entry *)a)->rva, y = ((const struct export_entry *)b)->rva;
    return x < y ? -1 : x > y;
}

/* Read a module's export names from the target, sorted by address. Best effort. */
static void read_exports(HANDLE process, struct module_info *m)
{
    IMAGE_DOS_HEADER dos;
    IMAGE_NT_HEADERS32 nt;
    IMAGE_EXPORT_DIRECTORY dir;
    DWORD *names = NULL, *functions = NULL;
    WORD *ordinals = NULL;
    DWORD i, rva, count = 0;

    m->exports_read = TRUE;
    if (!ReadProcessMemory(process, m->base, &dos, sizeof(dos), NULL) || dos.e_magic != IMAGE_DOS_SIGNATURE) return;
    if (!ReadProcessMemory(process, m->base + dos.e_lfanew, &nt, sizeof(nt), NULL) || nt.Signature != IMAGE_NT_SIGNATURE) return;
    if (nt.OptionalHeader.NumberOfRvaAndSizes <= IMAGE_DIRECTORY_ENTRY_EXPORT) return;
    rva = nt.OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_EXPORT].VirtualAddress;
    if (!rva || !ReadProcessMemory(process, m->base + rva, &dir, sizeof(dir), NULL)) return;
    if (!dir.NumberOfNames || dir.NumberOfNames > 20000 || dir.NumberOfFunctions > 20000) return;
    names = malloc(dir.NumberOfNames * sizeof(DWORD));
    ordinals = malloc(dir.NumberOfNames * sizeof(WORD));
    functions = malloc(dir.NumberOfFunctions * sizeof(DWORD));
    m->exports = calloc(dir.NumberOfNames, sizeof(*m->exports));
    if (!names || !ordinals || !functions || !m->exports
            || !ReadProcessMemory(process, m->base + dir.AddressOfNames, names, dir.NumberOfNames * sizeof(DWORD), NULL)
            || !ReadProcessMemory(process, m->base + dir.AddressOfNameOrdinals, ordinals, dir.NumberOfNames * sizeof(WORD), NULL)
            || !ReadProcessMemory(process, m->base + dir.AddressOfFunctions, functions, dir.NumberOfFunctions * sizeof(DWORD), NULL))
        goto done;
    for (i = 0; i < dir.NumberOfNames; i++) {
        struct export_entry *e = &m->exports[count];
        if (ordinals[i] >= dir.NumberOfFunctions) continue;
        e->rva = functions[ordinals[i]];
        if (e->rva >= rva && e->rva < rva + nt.OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_EXPORT].Size) continue;  /* forwarder */
        if (!ReadProcessMemory(process, m->base + names[i], e->name, sizeof(e->name) - 1, NULL)) continue;
        e->name[sizeof(e->name) - 1] = 0;
        count++;
    }
    qsort(m->exports, count, sizeof(*m->exports), compare_exports);
    m->export_count = count;
done:
    free(names); free(ordinals); free(functions);
}

static void refresh_modules(HANDLE process)
{
    HMODULE list[MAX_MODULES];
    DWORD needed = 0, i;
    int j;

    if (!EnumProcessModulesEx(process, list, sizeof(list), &needed, LIST_MODULES_32BIT)) return;
    for (i = 0; i < needed / sizeof(HMODULE) && i < MAX_MODULES; i++) {
        MODULEINFO info;
        struct module_info *m = NULL;
        for (j = 0; j < module_count; j++) if (modules_seen[j].base == (BYTE *)list[i]) { m = &modules_seen[j]; break; }
        if (m || module_count >= MAX_MODULES) continue;
        if (!GetModuleInformation(process, list[i], &info, sizeof(info))) continue;
        m = &modules_seen[module_count];
        memset(m, 0, sizeof(*m));
        m->base = info.lpBaseOfDll; m->size = info.SizeOfImage;
        if (!GetModuleBaseNameA(process, list[i], m->name, sizeof(m->name))) strcpy(m->name, "?");
        module_count++;
    }
}

static struct module_info *module_at(DWORD address)
{
    int i;
    for (i = 0; i < module_count; i++)
        if (address >= (DWORD)(ULONG_PTR)modules_seen[i].base && address - (DWORD)(ULONG_PTR)modules_seen[i].base < modules_seen[i].size)
            return &modules_seen[i];
    return NULL;
}

/* "module!export+0x12", or "module+0x123000" (4 KB page) where there is no export below. */
static void describe(HANDLE process, DWORD address, char *out, size_t size)
{
    struct module_info *m = module_at(address);
    DWORD rva;
    int lo, hi;

    if (!m) { snprintf(out, size, "(no module)"); return; }
    rva = address - (DWORD)(ULONG_PTR)m->base;
    if (!m->exports_read) read_exports(process, m);
    lo = 0; hi = m->export_count - 1;
    while (lo <= hi) { int mid = (lo + hi) / 2; if (m->exports[mid].rva <= rva) lo = mid + 1; else hi = mid - 1; }
    if (hi >= 0 && rva - m->exports[hi].rva < 0x4000) snprintf(out, size, "%s!%s", m->name, m->exports[hi].name);
    else snprintf(out, size, "%s+0x%05lx", m->name, (unsigned long)(rva & ~0xfffu));
}

/* Whether address follows a call instruction, as a return address does: E8 rel32, FF /2 with a
 * register, [register], [register+disp8], [register+disp32] or [disp32] operand. A stack holds
 * stale pointers too (a CI run named GetTickCount, whose address a loop had left there, as the
 * caller of strlen). */
static BOOL is_return_address(HANDLE process, DWORD address)
{
    BYTE code[8];
    int length;

    if (address < 8 || !ReadProcessMemory(process, (void *)(ULONG_PTR)(address - 8), code, sizeof(code), NULL)) return FALSE;
    if (code[3] == 0xe8) return TRUE;                                       /* call rel32 */
    for (length = 2; length <= 7; length++) {
        BYTE op = code[8 - length], modrm = code[8 - length + 1];
        int mod = modrm >> 6, reg = (modrm >> 3) & 7, rm = modrm & 7, need;
        if (op != 0xff || reg != 2) continue;
        need = 2 + (rm == 4 && mod != 3) + (mod == 1 ? 1 : mod == 2 ? 4 : (mod == 0 && rm == 5) ? 4 : 0);
        if (need == length) return TRUE;
    }
    return FALSE;
}

static void count(struct bucket *table, int *used, const char *key)
{
    int i;
    for (i = 0; i < *used; i++) if (!strcmp(table[i].key, key)) { table[i].window++; table[i].total++; return; }
    if (*used >= MAX_BUCKETS) return;
    snprintf(table[*used].key, sizeof(table[*used].key), "%s", key);
    table[*used].window = table[*used].total = 1;
    (*used)++;
}

static int by_window(const void *a, const void *b) { return (int)((const struct bucket *)b)->window - (int)((const struct bucket *)a)->window; }
static int by_total(const void *a, const void *b) { return (int)((const struct bucket *)b)->total - (int)((const struct bucket *)a)->total; }

/* Module shares, then the top functions and the top callers, for one window or the whole run. */
static void report(const char *title, BOOL whole)
{
    static struct bucket modules[MAX_MODULES];
    int used = 0, i, j, shown;
    unsigned int samples = whole ? total_samples : window_samples;
    static char line[2048];

    if (!samples) return;
    for (i = 0; i < where_count; i++) {
        char name[64]; unsigned int n = whole ? where[i].total : where[i].window;
        size_t k = strcspn(where[i].key, "!+");
        snprintf(name, sizeof(name), "%.*s", (int)k, where[i].key);
        for (j = 0; j < used; j++) if (!strcmp(modules[j].key, name)) break;
        if (j == used) { snprintf(modules[used].key, sizeof(modules[used].key), "%s", name); modules[used].window = modules[used].total = 0; used++; }
        modules[j].window += n; modules[j].total += n;
        if (used >= MAX_MODULES) break;
    }
    qsort(modules, used, sizeof(*modules), by_window);
    snprintf(line, sizeof(line), "x3prof: %s: %u samples (%u lost); modules:", title, samples, whole ? total_lost : window_lost);
    for (i = 0; i < used && i < 12; i++)
        snprintf(line + strlen(line), sizeof(line) - strlen(line), " %s %.1f%%", modules[i].key, 100.0 * modules[i].window / samples);
    psay("%s\n", line);
    qsort(where, where_count, sizeof(*where), whole ? by_total : by_window);
    snprintf(line, sizeof(line), "x3prof: %s: top:", title);
    for (i = 0, shown = 0; i < where_count && shown < 16; i++) {
        unsigned int n = whole ? where[i].total : where[i].window;
        if (!n) break;
        snprintf(line + strlen(line), sizeof(line) - strlen(line), " %s %.1f%%;", where[i].key, 100.0 * n / samples); shown++;
    }
    psay("%s\n", line);
    qsort(callers, caller_count, sizeof(*callers), whole ? by_total : by_window);
    snprintf(line, sizeof(line), "x3prof: %s: callers:", title);
    for (i = 0, shown = 0; i < caller_count && shown < 12; i++) {
        unsigned int n = whole ? callers[i].total : callers[i].window;
        if (!n) break;
        snprintf(line + strlen(line), sizeof(line) - strlen(line), " %s %.1f%%;", callers[i].key, 100.0 * n / samples); shown++;
    }
    psay("%s\n", line);
}

struct profile_args { HANDLE process, thread; };

/* Suspending a thread and reading its context: done on a worker, so that the profiler can give
 * up waiting. Under Box64 a suspend is a signal the thread must take and answer through the
 * wineserver; 0.1.20's first run on the Thor showed each sample holding the main thread for tens
 * of milliseconds, and after 20 s the samples stopped, the profiler waiting for a context that
 * never came. In 0.1.21 a context did not come within 0.5 s after 41 s, and the profiler
 * stopped there. Now such a worker is left to its wait, the thread is resumed, the sample is
 * counted as "no context", and a fresh worker takes the next one (up to MAX_WORKERS). */
#define MAX_WORKERS 16
struct sampler
{
    HANDLE process, thread, request, suspended, done;
    CONTEXT context;
    DWORD stack[24];
    SIZE_T got;
    BOOL suspend_failed, ok;
};

static DWORD WINAPI sample_worker(void *param)
{
    struct sampler *s = param;

    while (WaitForSingleObject(s->request, INFINITE) == WAIT_OBJECT_0) {
        s->ok = FALSE; s->got = 0;
        s->suspend_failed = SuspendThread(s->thread) == (DWORD)-1;
        SetEvent(s->suspended);
        if (!s->suspend_failed) {
            s->context.ContextFlags = CONTEXT_CONTROL | CONTEXT_INTEGER;
            if ((s->ok = GetThreadContext(s->thread, &s->context)))
                ReadProcessMemory(s->process, (void *)(ULONG_PTR)s->context.Esp, s->stack, sizeof(s->stack), &s->got);
        }
        SetEvent(s->done);
    }
    return 0;
}

static double held_ms, held_max_ms, window_held_ms;
static unsigned int no_context, window_no_context;

static struct sampler *new_sampler(HANDLE process, HANDLE thread)
{
    struct sampler *s = calloc(1, sizeof(*s));
    HANDLE worker;

    if (!s) return NULL;
    s->process = process; s->thread = thread;
    s->request = CreateEventW(NULL, FALSE, FALSE, NULL);
    s->suspended = CreateEventW(NULL, FALSE, FALSE, NULL);
    s->done = CreateEventW(NULL, FALSE, FALSE, NULL);
    if (!s->request || !s->suspended || !s->done || !(worker = CreateThread(NULL, 0, sample_worker, s, 0, NULL))) return NULL;
    CloseHandle(worker);
    return s;
}

static DWORD WINAPI profile(void *param)
{
    struct profile_args *args = param;
    ULONGLONG start = GetTickCount64(), last_report = start, last_refresh = 0;
    struct sampler *sampler = new_sampler(args->process, args->thread);
    LARGE_INTEGER frequency, before, after;
    unsigned int workers = 1;
    char title[64];
    int i;

    QueryPerformanceFrequency(&frequency);
    if (!sampler) { psay("x3prof: could not start a sampling worker\n"); return 0; }

    for (;;) {
        char key[112], caller[112], here[112];
        struct module_info *own;
        ULONGLONG now = GetTickCount64();
        DWORD waited;
        double ms;

        if (WaitForSingleObject(args->process, PROFILE_PERIOD_MS) != WAIT_TIMEOUT) break;
        if (now - last_refresh > 2000) { refresh_modules(args->process); last_refresh = now; }
        QueryPerformanceCounter(&before);
        SetEvent(sampler->request);
        WaitForSingleObject(sampler->suspended, INFINITE);
        if (sampler->suspend_failed) break;
        waited = WaitForSingleObject(sampler->done, 500);
        /* the suspend is always undone here, context or not */
        ResumeThread(args->thread);
        QueryPerformanceCounter(&after);
        ms = (after.QuadPart - before.QuadPart) * 1000.0 / frequency.QuadPart;
        if (waited != WAIT_OBJECT_0) {
            /* the thread had not stopped, so it was not held */
            no_context++; window_no_context++;
            psay("x3prof: %lu s: no context for the suspended main thread within 0.5 s; it runs on%s\n",
                 (unsigned long)(DWORD)(now - start) / 1000, workers >= MAX_WORKERS ? "; stopping" : "");
            if (workers >= MAX_WORKERS || !(sampler = new_sampler(args->process, args->thread))) break;
            workers++;
            continue;
        }
        held_ms += ms; window_held_ms += ms;
        if (ms > held_max_ms) held_max_ms = ms;
        if (!sampler->ok) { window_lost++; total_lost++; continue; }
        describe(args->process, sampler->context.Eip, key, sizeof(key));
        count(where, &where_count, key);
        /* the first return address on the stack in another module: who called in here */
        own = module_at(sampler->context.Eip);
        snprintf(caller, sizeof(caller), "%s <- ?", key);
        for (i = 0; i < (int)(sampler->got / sizeof(DWORD)); i++) {
            struct module_info *m = module_at(sampler->stack[i]);
            if (m && m != own && is_return_address(args->process, sampler->stack[i])) { describe(args->process, sampler->stack[i], here, sizeof(here)); snprintf(caller, sizeof(caller), "%.48s <- %.60s", key, here); break; }
        }
        /* callers only for samples outside the program itself (module 0 is its image) */
        if (own && own != &modules_seen[0]) count(callers, &caller_count, caller);
        window_samples++; total_samples++;
        if (now - last_report >= PROFILE_WINDOW_MS) {
            snprintf(title, sizeof(title), "%lu-%lu s", (unsigned long)(DWORD)(last_report - start) / 1000,
                     (unsigned long)(DWORD)(now - start) / 1000);
            report(title, FALSE);
            psay("x3prof: %s: the main thread was held %.1f ms per sample, %.1f%% of its time; %u samples without a context\n", title,
                 window_samples ? window_held_ms / (window_samples + window_lost) : 0.0, window_held_ms / (now - last_report) * 100.0,
                 window_no_context);
            for (i = 0; i < where_count; i++) where[i].window = 0;
            for (i = 0; i < caller_count; i++) callers[i].window = 0;
            window_samples = window_lost = window_no_context = 0; window_held_ms = 0;
            last_report = now;
        }
    }
    report("whole run", TRUE);
    if (total_samples + total_lost)
        psay("x3prof: whole run: the main thread was held %.1f ms per sample (at most %.0f ms); %u samples without a context\n",
             held_ms / (total_samples + total_lost), held_max_ms, no_context);
    return 0;
}

/* Our command line minus our own program name, respecting the quoting CreateProcess uses. */
static wchar_t *rest_of_command_line(void)
{
    wchar_t *p = GetCommandLineW();
    if (*p == L'"') { p++; while (*p && *p != L'"') p++; if (*p) p++; }
    else while (*p && *p != L' ' && *p != L'\t') p++;
    while (*p == L' ' || *p == L'\t') p++;
    return p;
}

/* kernel32 base in the target; WoW64 Wine normally maps it at the same address, but check. */
static BYTE *remote_kernel32(HANDLE process)
{
    HMODULE modules[512];
    DWORD needed = 0, i;
    wchar_t name[MAX_PATH];
    if (!EnumProcessModulesEx(process, modules, sizeof(modules), &needed, LIST_MODULES_32BIT)) return NULL;
    for (i = 0; i < needed / sizeof(HMODULE) && i < 512; i++)
        if (GetModuleBaseNameW(process, modules[i], name, MAX_PATH) && !_wcsicmp(name, L"kernel32.dll"))
            return (BYTE *)modules[i];
    return NULL;
}

static int pin(HANDLE process, DWORD pid)
{
    BYTE *local_k32 = (BYTE *)GetModuleHandleW(L"kernel32.dll");
    BYTE *local_load = (BYTE *)GetProcAddress((HMODULE)local_k32, "LoadLibraryW");
    BYTE *target_k32 = remote_kernel32(process);
    LPTHREAD_START_ROUTINE load;
    int pinned = 0;
    size_t i;

    if (!local_load) return 0;
    if (!target_k32) { say("x3pin: kernel32 not found in pid %lu (error %lu), assuming same base\n", pid, GetLastError()); target_k32 = local_k32; }
    load = (LPTHREAD_START_ROUTINE)(target_k32 + (local_load - local_k32));

    for (i = 0; i < sizeof(pin_dlls) / sizeof(pin_dlls[0]); i++) {
        SIZE_T bytes = (wcslen(pin_dlls[i]) + 1) * sizeof(wchar_t);
        void *name = VirtualAllocEx(process, NULL, bytes, MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE);
        HANDLE thread;
        DWORD module = 0;
        if (!name || !WriteProcessMemory(process, name, pin_dlls[i], bytes, NULL)) {
            say("x3pin: cannot write into pid %lu (error %lu)\n", pid, GetLastError());
            if (name) VirtualFreeEx(process, name, 0, MEM_RELEASE);
            break;
        }
        thread = CreateRemoteThread(process, NULL, 0, load, name, 0, NULL);
        if (!thread) { say("x3pin: CreateRemoteThread failed (error %lu)\n", GetLastError()); VirtualFreeEx(process, name, 0, MEM_RELEASE); break; }
        if (WaitForSingleObject(thread, 30000) == WAIT_OBJECT_0) GetExitCodeThread(thread, &module);
        CloseHandle(thread);
        VirtualFreeEx(process, name, 0, MEM_RELEASE);
        if (module) pinned++;
        say("x3pin: %ls %s in pid %lu\n", pin_dlls[i], module ? "pinned" : "NOT pinned", pid);
    }
    return pinned;
}

int wmain(void)
{
    wchar_t *command = rest_of_command_line();
    STARTUPINFOW startup = { sizeof(startup) };
    PROCESS_INFORMATION child;
    DWORD idle, code = 1;
    int pinned;
    HANDLE profiler = NULL;
    static struct profile_args args;

    if (!*command) { fwprintf(stderr, L"usage: x3pin.exe PROGRAM [ARGUMENTS...]\n"); return 2; }
    command = _wcsdup(command);   /* CreateProcessW may write to its command line */
    if (!CreateProcessW(NULL, command, NULL, NULL, TRUE, 0, NULL, NULL, &startup, &child)) {
        say("x3pin: cannot start %ls (error %lu)\n", command, GetLastError());
        return 1;
    }
    if (GetEnvironmentVariableW(L"X3PROF_LOG", profile_path, MAX_PATH)) {
        args.process = child.hProcess; args.thread = child.hThread;
        profiler = CreateThread(NULL, 0, profile, &args, 0, NULL);
        SetThreadPriority(profiler, THREAD_PRIORITY_ABOVE_NORMAL);
        psay("x3prof: sampling the main thread (tid %lu) every %d ms\n", child.dwThreadId, PROFILE_PERIOD_MS);
    }
    idle = WaitForInputIdle(child.hProcess, 60000);
    if (WaitForSingleObject(child.hProcess, 0) == WAIT_TIMEOUT) {
        pinned = pin(child.hProcess, child.dwProcessId);
        say("x3pin: %d of %u DLLs pinned (%s)\n", pinned, (unsigned)(sizeof(pin_dlls) / sizeof(pin_dlls[0])),
                idle == 0 ? "program idle" : idle == WAIT_TIMEOUT ? "idle wait timed out" : "idle wait failed");
    }
    WaitForSingleObject(child.hProcess, INFINITE);
    if (profiler) { WaitForSingleObject(profiler, 10000); CloseHandle(profiler); }
    GetExitCodeProcess(child.hProcess, &code);
    CloseHandle(child.hThread);
    CloseHandle(child.hProcess);
    return (int)code;
}
