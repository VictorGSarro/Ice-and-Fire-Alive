import numpy as np
def island(tx, dims):
    u,v=tx; w,h,d=[int(np.ceil(x)) for x in dims]
    return (u, v, 2*(w+d), d+h)
def faces(tx, dims):
    u,v=tx; w,h,d=[int(np.ceil(x)) for x in dims]
    return {'top':(u+d,v,w,d),'bottom':(u+d+w,v,w,d),
            'right':(u,v+d,d,h),'front':(u+d,v+d,w,h),'left':(u+d+w,v+d,d,h),'back':(u+2*d+w,v+d,w,h)}
def used_mask(model, W=256, H=128):
    m=np.zeros((H,W),bool)
    def f(cs):
        for c in cs:
            for (x,y,w,h) in faces(c['txOffset'],c['dimensions']).values():
                m[max(0,y):max(0,y+h),max(0,x):max(0,x+w)]=True
            f(c.get('children',[]))
    f(model['cubes']); return m
