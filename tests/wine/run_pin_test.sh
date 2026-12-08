#!/usr/bin/env bash
# x3pin.exe under real Wine (CI, x86-64, inside xvfb-run): the control run must show the crypto
# DLLs unloading, the pinned run must show them staying, with arguments and exit code intact.
set -euo pipefail
out=$(cd "${1:?usage: run_pin_test.sh OUTDIR}" && pwd)
export WINEPREFIX=$(mktemp -d)/prefix WINEDEBUG=-all WINEDLLOVERRIDES="mscoree,mshtml=" WINEARCH=win64
timeout 300 wineboot -i >/dev/null 2>&1 || true
wineserver -w
target=$(winepath -w "$out/pin_target.exe")
echo "control (no x3pin):"; timeout 90 wine "$out/pin_target.exe" --expect-unpinned
log=$(mktemp -d)/x3pin.log
echo "with x3pin:"; X3PIN_LOG=$(winepath -w "$log") timeout 120 wine "$out/x3pin.exe" "$target" --expect-pinned "two words"
grep -q "^x3pin: 3 of 3 DLLs pinned" "$log" || { echo "x3pin did not write its X3PIN_LOG report" >&2; cat "$log" >&2 || true; exit 1; }
echo "X3PIN_LOG report: $(tail -1 "$log")"
set +e; timeout 90 wine "$out/x3pin.exe" "$target" --exit7; code=$?; set -e
test "$code" = 7 || { echo "x3pin did not pass the exit code through (got $code)" >&2; exit 1; }
prof=$(mktemp -d)/x3-profile.log
echo "profiler:"; X3PROF_LOG=$(winepath -w "$prof") timeout 120 wine "$out/x3pin.exe" "$target" --burn
cat "$prof"
# both halves of the burn must show up with a real share: the program's own loop (no exports, so
# a 4 KB page) and msvcrt's strlen (an export), with the program named as strlen's caller
python3 - "$prof" <<'CHECK'
import re, sys
text = open(sys.argv[1]).read()
top = re.search(r'^x3prof: whole run: top: (.*)$', text, re.M)
shares = dict((name, float(share)) for name, share in re.findall(r' (\S+) ([0-9.]+)%;', ' ' + top.group(1) if top else ''))
own = sum(v for k, v in shares.items() if k.startswith('pin_target.exe+0x'))
assert own >= 5, ('own loop', shares)
assert shares.get('msvcrt.dll!strlen', 0) >= 5, ('strlen', shares)
assert re.search(r'msvcrt\.dll!strlen <- pin_target\.exe\+0x', text), 'caller of strlen'
print('profiler shares: own loop %.1f%%, strlen %.1f%%' % (own, shares['msvcrt.dll!strlen']))
CHECK
echo "x3pin: all checks passed"
