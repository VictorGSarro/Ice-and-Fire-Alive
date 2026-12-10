"""Move números fixos do código para o arquivo de números (Num.java / config/iafvivo-numeros.toml).
uso: python3 apply.py secao.py
secao.py define SECTION=(nome, descricao), FIELDS=[(tipo, nome, padrao, descricao[, min, max])], REPL={arquivo: [(antigo, novo[, quantas])]}
Só grava se todas as trocas forem encontradas exatamente."""
import sys, re, os
root = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../mod/src/main/java/dev/iafvivo/')
ns = {}; exec(open(sys.argv[1]).read(), ns)
num = open(root + 'Num.java').read()
lines = []; first = True
for f in ns['FIELDS']:
    t, name, default, desc = f[:4]; mn = f[4] if len(f) > 4 else None; mx = f[5] if len(f) > 5 else None
    if re.search(r'\b' + name + r'\s*=', num): raise SystemExit('dup field ' + name)
    ann = '@V(value = "%s"%s%s)' % (desc.replace('"', '\\"'), (', min = %s' % mn) if mn is not None else '', (', max = %s' % mx) if mx is not None else '')
    if first:
        sec = ns['SECTION']; lines.append('    @S(value = "%s", desc = "%s")' % (sec[0], sec[1].replace('"', '\\"'))); first = False
    if t in ('double[]', 'float[]', 'int[]'):
        val = '{' + ', '.join((repr(float(x)) + ('f' if t == 'float[]' else '')) if t != 'int[]' else str(int(x)) for x in default) + '}'
        lines.append('    %s public static %s %s = %s;' % (ann, t, name, val))
    else:
        dv = default
        if t == 'float': dv = repr(float(default)) + 'f'
        elif t == 'double': dv = repr(float(default))
        elif t == 'boolean': dv = 'true' if default else 'false'
        lines.append('    %s public static %s %s = %s;' % (ann, t, name, dv))
num = num.replace('    // NUMBERS-END', '\n'.join(lines) + '\n    // NUMBERS-END')
out = {}
for fn, reps in ns['REPL'].items():
    s = out.get(fn) or open(root + fn).read()
    for r in reps:
        old, new = r[0], r[1]; cnt = r[2] if len(r) > 2 else 1
        c = s.count(old)
        if c != cnt: raise SystemExit('%s: expected %d of %r, found %d' % (fn, cnt, old, c))
        s = s.replace(old, new)
    out[fn] = s
open(root + 'Num.java', 'w').write(num)
for fn, s in out.items(): open(root + fn, 'w').write(s)
print('ok', len(ns['FIELDS']), 'fields')
