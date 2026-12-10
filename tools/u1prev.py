import sys, re, copy
sys.path.insert(0, '/home/claude/priv/tools')
import faces as F, texrender
STRAIGHT = re.compile(r'^(BodyUpper|BodyLower|Neck\d|Head|Jaw|Tail\d|Club)$')
WING = re.compile(r'^(arm[RL]\d|finger[RL].*|membrane[RL]\d|Claw[RL]\d?)$')
def straight(m):
    for n, c in F.index(m).items():
        if STRAIGHT.match(n): c['rotation'] = [0.0, 0.0, 0.0]
    return m
def tpose(t):
    m = straight(F.tbl(t)); Fl = F.index(F.tbl(t, 'flying')); D = F.index(m)
    for n, c in D.items():
        if WING.match(n) and n in Fl: c['rotation'] = list(Fl[n]['rotation'])
    D['armR1']['rotation'][2] -= 28; D['armL1']['rotation'][2] += 28
    return m
def folded(t): return straight(F.tbl(t))
def render(m, tex, view, size, hide=None, only=None):
    m = copy.deepcopy(m)
    for n, c in F.index(m).items():
        if hide and hide(n): c['hidden'] = True
        if only and not only(n): c['hidden'] = True
    return texrender.render(texrender.cube_quads(m, None), tex, view, size)
