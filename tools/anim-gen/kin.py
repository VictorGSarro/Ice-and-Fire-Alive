import numpy as np, json, render
FOOT=np.array([0,6.5,1.0,1])
def pt(W,bone,local):
    w=W[bone]@np.append(np.array(local[:3],float),1)
    return np.array([-w[0],24.016-w[1],w[2]])
CLAWPOS={c['n']:c['pos'] for c in render.CUBES}
def ends(bones,lift):
    W=render.world(bones,lift)
    return {'footR':pt(W,'LegR',FOOT),'footL':pt(W,'LegL',FOOT),'handR':pt(W,'armR2',CLAWPOS['ClawR']),'handL':pt(W,'armL2',CLAWPOS['ClawL']),
            'hip':pt(W,'BodyLower',[0,0,7]),'chest':pt(W,'BodyUpper',[0,0,0]),'head':pt(W,'Head',[0,0,-4])}
