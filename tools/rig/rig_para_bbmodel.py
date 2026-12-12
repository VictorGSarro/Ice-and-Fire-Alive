#!/usr/bin/env python3
"""
Devolve um rig (iafvivo-rig-1) ao Blockbench, por cima do .bbmodel de onde ele saiu (mesmos cubos, na mesma ordem):
pivôs, rotações, pais e lugar dos cubos vêm do rig; textura, faces e o resto ficam como estavam.
Ossos novos viram grupos novos.

Uso: python3 rig_para_bbmodel.py base.bbmodel rig.json saida.bbmodel
"""
import copy, json, sys, uuid

def main(base, rigf, out):
    m = json.load(open(base, encoding='utf-8')); rig = json.load(open(rigf, encoding='utf-8'))
    els = {e['uuid']: e for e in m['elements']}
    groups = {g['uuid']: g for g in m.get('groups', [])}
    order = []                                           # os cubos na ordem em que o conversor os leu
    def walk(nodes):
        for n in nodes:
            uid = n if isinstance(n, str) else n.get('uuid')
            if uid in els:
                if els[uid].get('type', 'cube') == 'cube': order.append(uid)
                continue
            g = groups.get(uid, n if isinstance(n, dict) else None)
            if g is None: continue
            walk(n.get('children', []) if isinstance(n, dict) else g.get('children', []))
    walk(m['outliner'])
    if len(order) != len(rig['cubes']): sys.exit(f"o .bbmodel tem {len(order)} cubos e o rig {len(rig['cubes'])}")
    by_name = {g['name']: g for g in m.get('groups', [])}
    model_g = next(iter(by_name.values()))
    for b in rig['bones']:
        g = by_name.get(b['name'])
        if g is None:
            g = copy.deepcopy(model_g); g['name'] = b['name']; g['uuid'] = str(uuid.uuid4())
            m['groups'].append(g); by_name[b['name']] = g
        g['origin'] = b['pivot']; g['rotation'] = b['rot']
    kids = {b['name']: [] for b in rig['bones']}
    for uid, c in zip(order, rig['cubes']):
        e = els[uid]; e['from'] = c['from']; e['to'] = c['to']
        e['origin'] = c.get('origin', by_name[c['bone']]['origin']); e['rotation'] = c.get('rot', [0, 0, 0])
        kids[c['bone']].append(uid)
    def node(name):
        return {'uuid': by_name[name]['uuid'], 'isOpen': True,
                'children': kids[name] + [node(b['name']) for b in rig['bones'] if b['parent'] == name]}
    m['outliner'] = [node(b['name']) for b in rig['bones'] if not b['parent']]
    json.dump(m, open(out, 'w', encoding='utf-8'), ensure_ascii=False)
    print(out, len(rig['bones']), 'grupos', len(order), 'cubos')

if __name__ == '__main__':
    main(*sys.argv[1:4])
