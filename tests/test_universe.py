import gzip
import json
import os
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'runner'))
import x3_universe  # noqa: E402


def write_catalog(folder, number, files):
    """An X3 catalog pair holding files {path: bytes}, encoded as the game's are."""
    lines = ['%02d.dat' % number] + ['%s %d' % (path, len(data)) for path, data in files.items()]
    text = '\n'.join(lines).encode('latin-1')
    (folder / ('%02d.cat' % number)).write_bytes(bytes(b ^ ((0xDB + i) & 255) for i, b in enumerate(text)))
    (folder / ('%02d.dat' % number)).write_bytes(bytes(b ^ 0x33 for b in b''.join(files.values())))


def old_pck(data):
    """X3's older .pck form: a key byte, then gzip XOR'd with it."""
    magic = 0x5A
    packed = gzip.compress(data)
    return bytes([magic ^ 0xC8]) + bytes(b ^ magic for b in packed)


def texts(*pages):
    body = ''.join('<page id="%d">%s</page>' % (page, ''.join('<t id="%d">%s</t>' % item for item in items))
                   for page, items in pages)
    return ('<?xml version="1.0" encoding="UTF-8"?><language id="44">%s</language>' % body).encode('utf-8')


UNIVERSE = b'''<?xml version="1.0" encoding="UTF-8"?>
<universe>
<o f="1" x="0" y="0" r="1" size="20000000" t="1">
  <o t="2" s="3"/>
  <o t="3" s="7" x="1" y="2" z="3" color="1"/>
  <o t="18" s="3" x="5" y="0" z="0" gid="3" gx="1" gy="0" gtid="2"/>
  <o t="18" s="1" gid="1" gx="0" gy="1" gtid="0"/>
  <o t="6" s="SS_FAC_A" x="1" y="0" z="0"><o t="7" s="SS_SH_X"/></o>
  <o t="5" s="SS_DOCK_A"/>
</o>
<o x="1" y="0" r="5" t="1">
  <o t="18" s="2" gid="2" gx="0" gy="0" gtid="3"/>
  <o t="17" s="1"/><o t="17" s="2"/>
</o>
<o x="0" y="1" r="6" t="1">
  <o t="18" s="0" gid="0" gx="0" gy="0" gtid="1"/>
  <o t="18" s="4" gid="1" gx="9" gy="9" gtid="0"/>
  <o t="18" s="7" gid="2" gx="3" gy="2" gtid="3"/>
</o>
<o x="3" y="2" r="12" t="1"/>
</universe>
'''


class UniverseMapTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.game = Path(self.tmp.name) / 'game'
        addon = self.game / 'addon'
        (addon / 't').mkdir(parents=True)
        # TC's own files: a universe and names AP must not use
        write_catalog(self.game, 1, {'maps\\x3_universe.pck': gzip.compress(b'<universe><o t="1" x="7" y="7" r="1"/></universe>'),
                                     't\\0001-L044.pck': gzip.compress(texts((7, [(1020101, 'TC Name')])))})
        # AP: 01 has an older universe, 02 (higher, so it wins) the real one in the older .pck form
        write_catalog(addon, 1, {'maps\\x3_universe.pck': gzip.compress(b'<universe><o t="1" x="5" y="5" r="1"/></universe>'),
                                 't\\0001-L044.pck': gzip.compress(texts(
                                     (7, [(1020101, 'Kingdom End'), (1020102, 'Old Name'), (20000, 'Avarice (old)')]),
                                     (300007, [(20000, 'Avarice'), (1020102, 'Three Worlds')])))})
        write_catalog(addon, 2, {'maps\\x3_universe.pck': old_pck(UNIVERSE)})
        # a mod's loose text: a reference, a comment, an escaped bracket, a colour code and an entity
        (addon / 't' / '7027-L044.xml').write_bytes(texts((7, [(1020201, '{7,20000}'), (1020101, 'Kingdom End'),
                                                               (1020304, r'\033RHell \(Forge\) (comment) &amp; Co')])))

    def tearDown(self):
        self.tmp.cleanup()

    def test_catalogs_decode_and_higher_numbers_win(self):
        files = x3_universe.GameFiles(self.game)
        data, where = files.read('maps/x3_universe.xml')
        self.assertEqual(where, 'addon/02.cat:maps/x3_universe.pck')
        self.assertIn(b'<universe>', data)

    def test_loose_files_win_over_catalogs(self):
        (self.game / 'addon' / 'Maps').mkdir()
        (self.game / 'addon' / 'Maps' / 'X3_Universe.xml').write_bytes(b'<universe><o t="1" x="2" y="2" r="3"/></universe>')
        data, where = x3_universe.GameFiles(self.game).read('maps/x3_universe.xml')
        self.assertEqual(where, 'addon/maps/x3_universe.xml')
        self.assertEqual(len(x3_universe.read_sectors(data.decode())), 1)

    def test_sectors_gates_names_and_owners(self):
        result = x3_universe.build(self.game)
        sectors = {(s['x'], s['y']): s for s in result['sectors']}
        self.assertEqual(set(sectors), {(0, 0), (1, 0), (0, 1), (3, 2)})
        self.assertEqual(result['size'], [4, 3])
        home = sectors[(0, 0)]
        self.assertEqual((home['r'], home['suns'], home['stations']), (1, 1, 2))   # the ship docked inside is not counted
        self.assertEqual(home['name'], 'Kingdom End')
        self.assertEqual(sectors[(1, 0)]['name'], 'Three Worlds')       # page 300007 beats page 7
        self.assertEqual(sectors[(0, 1)]['name'], 'Avarice')            # {7,20000} resolves through 300007
        self.assertEqual(sectors[(3, 2)]['name'], 'Hell (Forge) & Co')
        self.assertEqual(sectors[(1, 0)]['asteroids'], 2)
        self.assertEqual(result['races']['12'], 'Unclaimed')
        # links are undirected, once each, only to sectors that exist and not through destroyed
        # gates; a trans-orbital accelerator (s 5-8) is marked
        self.assertEqual(result['links'], [[0, 0, 0, 1, 0], [0, 0, 1, 0, 0], [0, 1, 3, 2, 1]])
        self.assertEqual(sectors[(0, 1)]['gates'][0], [0, 0, 0, 0])
        self.assertEqual(len(result['text_files']), 2)

    def test_map_is_cached_until_the_game_files_change(self):
        target = Path(self.tmp.name) / 'cache' / 'x3-universe.json'
        first = x3_universe.write_map(self.game, target)
        self.assertEqual((first['cached'], first['sectors'], first['links'], first['error']), (False, 4, 3, None))
        self.assertTrue(x3_universe.write_map(self.game, target)['cached'])
        stamp = target.stat().st_mtime_ns
        (self.game / 'addon' / 't' / '7027-L044.xml').write_bytes(texts((7, [(1020201, 'Renamed')])))
        os.utime(self.game / 'addon' / 't' / '7027-L044.xml', ns=(stamp + 10**9, stamp + 10**9))
        self.assertFalse(x3_universe.write_map(self.game, target)['cached'])
        names = {(s['x'], s['y']): s['name'] for s in json.loads(target.read_text())['sectors']}
        self.assertEqual(names[(0, 1)], 'Renamed')

    def test_a_game_without_a_universe_is_reported_not_raised(self):
        empty = Path(self.tmp.name) / 'empty'
        empty.mkdir()
        summary = x3_universe.write_map(empty, Path(self.tmp.name) / 'out.json')
        self.assertIn('no maps/x3_universe', summary['error'])


if __name__ == '__main__':
    unittest.main()
