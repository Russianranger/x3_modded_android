"""X3 addition (0.1.20): the universe map for the second screen's Map page.

Reads the game's own files the way X3: Albion Prelude does and writes the sectors, who owns them,
their names and the gate links between them as JSON for the app to draw. It is the map as the game
files define it at a new game, mods included; nothing here is live.

Where X3AP finds a file (after the X3 Customizer's notes, which match the game):
  * AP's own files (maps/, t/ and the like) live under addon/; the game folder itself is TC's.
  * In each folder, loose files win over catalogs, and catalogs numbered higher win over lower.
    A catalog NN.cat lists "path size" lines after its .dat name, XOR'd with a running key that
    starts at 0xDB; NN.dat holds the files back to back, each byte XOR'd with 0x33.
  * A .pck file is gzip, or X3's older form where the first byte XOR 0xC8 is a key for the rest.
  * Text: addon/t/NNNN-L044 (English), higher file numbers override lower; within a file pages
    30xxxx, 35xxxx and 38xxxx stand in for page xxxx, in that order. Sector names are page 7, id
    102YYXX with both counted from 1. A text may refer to another as {page,id}; (parentheses)
    are comments; a backslash escapes. (x3art/x3t and garveen/x3tcmap read them the same way.)
  * Gates (<o t="18">): gid is the side (N, S, W, E), gx/gy the sector it leads to, and s the
    kind: 0-3 a gate, 4 destroyed, 5-8 a trans-orbital accelerator, 9-20 a Xenon hub gate.
"""

import gzip
import hashlib
import html
import json
import os
import re
import time
import zlib
from pathlib import Path

VERSION = 1
RACES = {0: 'None', 1: 'Argon', 2: 'Boron', 3: 'Split', 4: 'Paranid', 5: 'Teladi', 6: 'Xenon', 7: "Kha'ak",
         8: 'Pirates', 9: 'Goner', 11: 'Enemy', 12: 'Unclaimed', 13: 'Friendly', 14: 'Unknown',
         17: 'ATF', 18: 'Terran', 19: 'Yaki'}
XOR33 = bytes(b ^ 0x33 for b in range(256))
SECTOR_NAMES = 7
UNIVERSE = 'maps/x3_universe.xml'
TEXT_FILE = re.compile(r'^(?:(\d{4})-l044|44(\d{4}))\.(?:xml|pck)$')


def decode_catalog(data):
    stream = bytes((0xDB + i) & 255 for i in range(256))
    key = (stream * (len(data) // 256 + 1))[:len(data)]
    return (int.from_bytes(data, 'little') ^ int.from_bytes(key, 'little')).to_bytes(len(data), 'little')


def unpack(data):
    """A .pck file's contents."""
    try: return gzip.decompress(data)
    except (OSError, EOFError, zlib.error): pass
    magic = data[0] ^ 0xC8
    return gzip.decompress(data[1:].translate(bytes(b ^ magic for b in range(256))))


def children(folder):
    """A folder's entries by lower-case name: the game was made for Windows."""
    if folder is None: return {}
    try: return {entry.name.lower(): Path(entry.path) for entry in os.scandir(folder)}
    except OSError: return {}


def find(folder, relative):
    for part in relative.split('/'):
        folder = children(folder).get(part.lower()) if folder else None
    return folder if folder and folder.is_file() else None


class GameFiles:
    """X3AP's view of its files: addon/ first, then the base folder; in each, loose over catalogs."""

    def __init__(self, game):
        self.game = Path(game)
        self.folders = {'base': self.game, 'addon': children(self.game).get('addon')}
        self.catalogs = []   # (catalog, entries): highest priority first
        for space in ('addon', 'base'):
            folder = self.folders[space]
            if folder is None: continue
            names = children(folder)
            numbered = []
            for number in range(1, 100):
                catalog = names.get('%02d.cat' % number)
                if catalog is None: break
                numbered.append(catalog)
            for catalog in reversed(numbered):
                self.catalogs.append((catalog, self.read_catalog(catalog, space)))

    @staticmethod
    def read_catalog(catalog, space):
        lines = decode_catalog(catalog.read_bytes()).decode('latin-1').splitlines()
        entries, offset = {}, 0
        for line in lines[1:]:
            name, _, size = line.rstrip('\r').rpartition(' ')
            if not name or not size.isdigit(): break   # the offsets after a bad line would be wrong
            path, where = name.replace('\\', '/').lower().lstrip('/'), space
            if path.startswith('addon/'): path, where = path[6:], 'addon'
            entries[(where, path)] = (offset, int(size))
            offset += int(size)
        return entries

    def read_entry(self, catalog, offset, size):
        dat = children(catalog.parent).get(catalog.stem.lower() + '.dat')
        if dat is None: return None
        with open(dat, 'rb') as file:
            file.seek(offset)
            data = file.read(size)
        return data.translate(XOR33) if len(data) == size else None

    def read(self, path):
        """The file the game would load for path ('maps/x3_universe.xml'), as (bytes, where from):
        its .pck form or itself, from addon/ and then the base folder. None if there is none."""
        path = path.lower()
        stem, _, extension = path.rpartition('.')
        names = [stem + '.pck', path] if extension != 'pck' else [path]
        for space in ('addon', 'base'):
            folder = self.folders[space]
            if folder is None: continue
            prefix = 'addon/' if space == 'addon' else ''
            for name in names:
                loose = find(folder, name)
                if loose:
                    data = loose.read_bytes()
                    return (unpack(data) if name.endswith('.pck') else data), prefix + name
            for catalog, entries in self.catalogs:
                for name in names:
                    hit = entries.get((space, name))
                    if hit is None: continue
                    data = self.read_entry(catalog, *hit)
                    if data is None: continue
                    where = os.path.relpath(catalog, self.game).replace(os.sep, '/') + ':' + name
                    return (unpack(data) if name.endswith('.pck') else data), where
        return None

    def listing(self, space, folder):
        """File names in a game folder (lower case), loose or in any catalog."""
        names = set()
        if self.folders[space] is not None:
            loose = self.folders[space]
            for part in folder.split('/'): loose = children(loose).get(part) if loose else None
            if loose: names.update(children(loose))
        for _, entries in self.catalogs:
            names.update(path[len(folder) + 1:] for where, path in entries
                         if where == space and path.startswith(folder + '/') and '/' not in path[len(folder) + 1:])
        return names


def decode_text(data):
    if data.startswith(b'\xef\xbb\xbf'): return data[3:].decode('utf-8', 'replace')
    if data.startswith((b'\xff\xfe', b'\xfe\xff')): return data.decode('utf-16', 'replace')
    try: return data.decode('utf-8')
    except UnicodeDecodeError: return data.decode('cp1252', 'replace')


PAGE = re.compile(r'<page\b([^>]*)>(.*?)</page>', re.S)
ENTRY = re.compile(r'<t\b[^>]*?\bid\s*=\s*"(\d+)"[^>]*>(.*?)</t>', re.S)
PAGE_ID = re.compile(r'\bid\s*=\s*"(\d+)"')
REFERENCE = re.compile(r'(?<!\\)\{\s*(\d+)\s*,\s*(\d+)\s*\}')
COLOUR = re.compile(r'\\033[A-Za-z]')


def page_number(page):
    """(page, rank): pages 30xxxx, 35xxxx and 38xxxx stand in for xxxx, each over the one before."""
    for rank, base in ((3, 380000), (2, 350000), (1, 300000)):
        if base <= page < base + (220000 if rank == 3 else 50000): return page - base, rank
    return page, 0


def read_texts(files):
    """Every English text entry, {(page, id): raw}, with X3's override rules applied."""
    space = 'addon' if any(TEXT_FILE.match(n) for n in files.listing('addon', 't')) else 'base'
    numbered = []
    for name in files.listing(space, 't'):
        match = TEXT_FILE.match(name)
        if match: numbered.append((int(match.group(1) or match.group(2)), name))
    texts, used = {}, []
    for _, name in sorted(set((n, name.rsplit('.', 1)[0]) for n, name in numbered)):
        found = files.read('t/' + name + '.xml')
        if found is None: continue
        used.append(found[1])
        pages = []
        for page in PAGE.finditer(decode_text(found[0])):
            number = PAGE_ID.search(page.group(1))
            if number: pages.append((page_number(int(number.group(1))), page.group(2)))
        for (base, _), body in sorted(pages, key=lambda item: item[0][1]):
            for entry in ENTRY.finditer(body):
                texts[(base, int(entry.group(1)))] = entry.group(2)
    return texts, used


def resolve(texts, page, number, depth=0):
    raw = texts.get((page_number(page)[0], number))
    if raw is None or depth > 6: return None
    return REFERENCE.sub(lambda m: resolve(texts, int(m.group(1)), int(m.group(2)), depth + 1) or '', raw)


def clean(raw):
    """What the game shows for a text: entities decoded, colours, comments and escapes removed."""
    text, out, i, depth = COLOUR.sub('', html.unescape(raw)), [], 0, 0
    while i < len(text):
        c = text[i]
        if c == '\\' and i + 1 < len(text):
            if not depth: out.append(text[i + 1])
            i += 2; continue
        if c == '(': depth += 1
        elif c == ')' and depth: depth -= 1
        elif not depth: out.append(c)
        i += 1
    return ' '.join(''.join(out).split())


OBJECT = re.compile(r'<(/?)o\b([^>]*?)(/?)>')
ATTRIBUTE = re.compile(r'(\w+)\s*=\s*"([^"]*)"')
CONTENTS = {'3': 'suns', '4': 'planets', '5': 'stations', '6': 'stations', '17': 'asteroids'}


def number(value, default=0):
    try: return int(value)
    except (TypeError, ValueError): return default


def read_sectors(text):
    """Sectors (<o t="1" x y r>) with their gates as [kind s, side gid, gx, gy] and a count of
    what is in them."""
    sectors, depth, current = [], 0, None
    for match in OBJECT.finditer(text):
        closing, attributes, empty = match.groups()
        if closing:
            depth = max(0, depth - 1)
            if depth == 0: current = None
            continue
        values = dict(ATTRIBUTE.findall(attributes))
        if depth == 0:
            if values.get('t') == '1' and 'x' in values and 'y' in values:
                current = {'x': number(values['x']), 'y': number(values['y']), 'r': number(values.get('r')),
                           'suns': 0, 'planets': 0, 'stations': 0, 'asteroids': 0, 'gates': []}
                sectors.append(current)
        elif depth == 1 and current is not None:
            kind = values.get('t')
            if kind == '18' and 'gx' in values and 'gy' in values:
                current['gates'].append([number(values.get('s'), -1), number(values.get('gid'), -1),
                                         number(values['gx']), number(values['gy'])])
            elif kind in CONTENTS:
                current[CONTENTS[kind]] += 1
        if not empty: depth += 1
    return sectors


def build(game):
    files = GameFiles(game)
    found = files.read(UNIVERSE)
    if found is None: raise FileNotFoundError('no maps/x3_universe in the game files')
    sectors = read_sectors(decode_text(found[0]))
    if not sectors: raise ValueError('no sectors in ' + found[1])
    texts, used = read_texts(files)
    places = {(s['x'], s['y']) for s in sectors}
    links = set()
    for sector in sectors:
        raw = resolve(texts, SECTOR_NAMES, 1020000 + (sector['y'] + 1) * 100 + sector['x'] + 1)
        sector['name'] = clean(raw) if raw else ''
        for kind, _, x, y in sector['gates']:
            if kind == 4 or (x, y) not in places or (x, y) == (sector['x'], sector['y']): continue   # 4: destroyed
            ends = tuple(sorted([(sector['x'], sector['y']), (x, y)]))
            links.add(ends + ((1 if 5 <= kind <= 8 else 0),))
    return {'universe': found[1], 'text_files': used,
            'size': [max(s['x'] for s in sectors) + 1, max(s['y'] for s in sectors) + 1],
            'races': {str(k): v for k, v in RACES.items()},
            'sectors': sectors, 'links': [[a[0], a[1], b[0], b[1], toa] for a, b, toa in sorted(links)]}


def fingerprint(game):
    """Changes when any catalog, or a loose map or text file, does."""
    digest = hashlib.sha256(str(VERSION).encode())
    game = Path(game)
    addon = children(game).get('addon')
    for folder in (game, addon, find_folder(game, 'maps'), find_folder(game, 't'),
                   find_folder(addon, 'maps'), find_folder(addon, 't')):
        if folder is None: continue
        for name, path in sorted(children(folder).items()):
            if folder in (game, addon) and not re.match(r'^\d\d\.(cat|dat)$', name): continue
            try: info = path.stat()
            except OSError: continue
            digest.update(f'{path.relative_to(game)}:{info.st_size}:{info.st_mtime_ns}\n'.encode())
    return digest.hexdigest()[:24]


def find_folder(folder, name):
    found = children(folder).get(name) if folder else None
    return found if found and found.is_dir() else None


def write_map(game, target):
    """Build the map unless the cached one matches the game files. Returns a short summary."""
    started, target = time.monotonic(), Path(target)
    key = fingerprint(game)
    try:
        old = json.loads(target.read_text())
        if old.get('fingerprint') == key:
            return {'cached': True, 'sectors': len(old.get('sectors', ())), 'error': old.get('error')}
    except (OSError, ValueError): pass
    try: result = build(game)
    except Exception as error: result = {'error': f'{type(error).__name__}: {error}'}
    result.update(version=VERSION, fingerprint=key, seconds=round(time.monotonic() - started, 2))
    target.parent.mkdir(parents=True, exist_ok=True)
    partial = target.with_name(target.name + '.partial')
    partial.write_text(json.dumps(result, separators=(',', ':'), ensure_ascii=False))
    os.replace(partial, target)
    return {'cached': False, 'sectors': len(result.get('sectors', ())), 'links': len(result.get('links', ())),
            'seconds': result['seconds'], 'universe': result.get('universe'), 'error': result.get('error')}
