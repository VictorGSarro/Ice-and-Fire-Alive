"""Tabula dragon (from the built jar) -> Blockbench .bbmodel (Modded Entity, box UV) + PNG skins.
Minecraft model space (y down) -> Blockbench (y up, feet at 0): x' = -x, y' = 24 - y, z' = z;
rotations (-rx, -ry, rz). Each Tabula cube becomes a group (pivot + rotation) holding its box."""
import sys, io, json, zipfile, uuid, base64, os, math
import numpy as np

def U(): return str(uuid.uuid4())

def box_faces(u, v, w, h, d, mirror):
    f = {'north': [u + d, v + d, u + d + w, v + d + h], 'east': [u, v + d, u + d, v + d + h],
         'south': [u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h], 'west': [u + d + w, v + d, u + 2 * d + w, v + d + h],
         'up': [u + d + w, v + d, u + d, v], 'down': [u + d + 2 * w, v, u + d + w, v + d]}
    if mirror:
        f['east'], f['west'] = f['west'], f['east']
        for k in f: f[k] = [f[k][2], f[k][1], f[k][0], f[k][3]]
    return {k: {'uv': [float(a) for a in val], 'texture': 0} for k, val in f.items()}

def convert(model, name, textures):
    elements, outliner = [], []
    def walk(cs, parent_abs, out):
        for c in cs:
            p = [parent_abs[i] + c['position'][i] for i in range(3)]
            lo = [p[i] + c['offset'][i] for i in range(3)]
            hi = [lo[i] + c['dimensions'][i] for i in range(3)]
            org = [-p[0], 24 - p[1], p[2]]
            cu = U()
            u, v = c['txOffset']; w, h, d = [int(round(x)) for x in c['dimensions']]
            elements.append({'name': c['name'], 'box_uv': True, 'rescale': False, 'locked': False, 'render_order': 'default',
                             'allow_mirror_modeling': True, 'from': [-hi[0], 24 - hi[1], lo[2]], 'to': [-lo[0], 24 - lo[1], hi[2]],
                             'autouv': 0, 'color': 0, 'origin': org, 'uv_offset': [u, v], 'mirror_uv': bool(c.get('txMirror')),
                             'inflate': float(c.get('mcScale', 0) or 0), 'faces': box_faces(u, v, w, h, d, c.get('txMirror')),
                             'type': 'cube', 'uuid': cu})
            r = c['rotation']
            grp = {'name': c['name'], 'origin': org, 'rotation': [-r[0], -r[1], r[2]], 'color': 0, 'uuid': U(), 'export': True,
                   'mirror_uv': False, 'isOpen': False, 'locked': False, 'visibility': True, 'autouv': 0, 'children': [cu]}
            walk(c.get('children', []), p, grp['children'])
            out.append(grp)
    walk(model['cubes'], [0.0, 0.0, 0.0], outliner)
    tex = []
    for i, (tn, data) in enumerate(textures):
        tex.append({'path': '', 'name': tn, 'folder': '', 'namespace': '', 'id': str(i), 'width': 1024, 'height': 512,
                    'uv_width': 256, 'uv_height': 128, 'particle': False, 'use_as_default': i == 0, 'layers_enabled': False,
                    'render_mode': 'default', 'render_sides': 'auto', 'frame_time': 1, 'visible': True, 'internal': True,
                    'saved': True, 'uuid': U(), 'source': 'data:image/png;base64,' + base64.b64encode(data).decode()})
    return {'meta': {'format_version': '4.10', 'model_format': 'modded_entity', 'box_uv': True}, 'name': name,
            'model_identifier': name, 'visible_box': [4, 4, 0], 'variable_placeholders': '', 'variable_placeholder_buttons': [],
            'timeline_setups': [], 'unhandled_root_fields': {}, 'resolution': {'width': 256, 'height': 128},
            'elements': elements, 'outliner': outliner, 'textures': tex}

if __name__ == '__main__':
    J, OUT = sys.argv[1], sys.argv[2]
    z = zipfile.ZipFile(J)
    COL = {'firedragon': ['red', 'green', 'bronze', 'gray'], 'icedragon': ['white', 'blue', 'sapphire', 'silver'],
           'lightningdragon': ['electric', 'amythest', 'copper', 'black']}
    for t, cols in COL.items():
        m = json.loads(zipfile.ZipFile(io.BytesIO(z.read(f'assets/iceandfire/models/tabula/{t}/{t}_ground.tbl'))).read('model.json'))
        texs = [(f'{c}_5.png', z.read(f'assets/iceandfire/textures/models/{t}/{c}_5.png')) for c in cols]
        bb = convert(m, t, texs)
        os.makedirs(OUT + '/blockbench', exist_ok=True)
        json.dump(bb, open(f'{OUT}/blockbench/{t}.bbmodel', 'w'))
        d = f'{OUT}/skins/{t}'; os.makedirs(d, exist_ok=True)
        for n in z.namelist():
            if n.startswith(f'assets/iceandfire/textures/models/{t}/') and n.endswith('.png'):
                open(f'{d}/{n.split("/")[-1]}', 'wb').write(z.read(n))
        print(t, len(bb['elements']), 'cubos')
