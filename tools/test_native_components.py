import json
import tempfile
import unittest
import zipfile
from pathlib import Path

import pack


class NativeComponentsTest(unittest.TestCase):
    root = Path(__file__).resolve().parents[1] / 'examples'

    def check(self, *nodes, **extra):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / 'layout.json'
            p.write_text(json.dumps(dict(widgets=list(nodes), **extra)), encoding='utf8')
            pack.validate_layout(p, [], {})

    def test_every_type_and_both_debug_states(self):
        with tempfile.TemporaryDirectory() as d:
            for name, debug in [('trailbook', True), ('quiet', False)]:
                p = Path(d) / f'{name}.integapp'
                pack.pack(self.root / name, p)
                with zipfile.ZipFile(p) as z:
                    self.assertIsNone(z.testzip())
                    manifest = json.loads(z.read('manifest.json'))
                    self.assertIs(manifest['debuggable'], debug)
                    self.assertEqual([], manifest['permissions'])
                    if debug:
                        layout = json.loads(z.read(manifest['entry']))
                        nodes = pack.walk_widgets(layout['widgets'], {p['id'] for p in layout['pages']})
                        self.assertEqual(pack.WIDGETS, {w['type'] for w in nodes})
                        for w in nodes:
                            if 'path' in w:
                                self.assertIn('data/' + w['path'], z.namelist())

    def test_styles_references_and_permissions(self):
        label = dict(type='text', source='n', style=dict(color='#334455', enabledWhen='n', equals='1'))
        field = dict(type='stepper', id='n', label='N')
        self.check(label, dict(type='flowRow', widgets=[field]))
        for style in [dict(visibleWhen='missing'), dict(height=0), dict(weight=True), dict(width=5, weight=1),
                      dict(background='#xyz'), dict(fontSize=97), dict(align='left'), dict(typo=True)]:
            with self.subTest(style=style), self.assertRaises(ValueError):
                self.check(dict(label, style=style), field)
        for kind in pack.BUTTONS:
            with self.subTest(kind=kind), self.assertRaises(ValueError):
                self.check(dict(type=kind, label='Open', path='cover.png', action='camera.preview'))

    def test_nested_limits_and_pinned_slots(self):
        leaf = dict(type='text', text='OK')
        node = leaf
        for _ in range(6):
            node = dict(type='row', widgets=[node])
        self.check(node)
        self.check(*([leaf] * 2000))
        bar = dict(type='toolbar', widgets=[leaf])
        group = dict(type='column', widgets=[leaf] * 32)
        for rows in [[bar, bar], [dict(type='row', widgets=[bar])], [dict(type='row', widgets=[node])],
                     [dict(type='row', widgets=[group] * 8)], [dict(type='column', widgets=[leaf] * 33)]]:
            with self.assertRaises(ValueError):
                self.check(*rows)
        pages = [dict(id=k, label=k) for k in ['home', 'about']]
        for mode in ['none', 'bottom', 'auto', 'drawer', 'rail', 'tabs']:
            self.check(dict(bar, page='home'), dict(bar, page='about'), pages=pages, navigation=mode)
        with self.assertRaises(ValueError):
            self.check(leaf, navigation='drawer')
        with self.assertRaises(ValueError):
            self.check(leaf, onRefresh='missing')

    def test_control_boundaries(self):
        opts = [dict(label=n, value=n) for n in ['a', 'b']]
        for row in [dict(type='rangeSlider', initial='2,1'), dict(type='numberPicker', max=10001),
                    dict(type='rating', max=11), dict(type='multiChoice', options=opts, initial='["b","a"]'),
                    dict(type='colorPicker', initial='#ffffee'), dict(type='timePicker', initial='10:60'),
                    dict(type='calendar', initial='2025-02-29'), dict(type='spinner', options=[]),
                    dict(type='input', inputType='pin', lines=3), dict(type='input', onSubmit='missing')]:
            with self.subTest(row=row), self.assertRaises(ValueError):
                self.check(dict(row, label='Control', id='x'))
