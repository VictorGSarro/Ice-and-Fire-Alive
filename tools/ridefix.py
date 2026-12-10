"""Patch EntityDragonBase.getRideHeightBase() constants so the rider sits on the reshaped back."""
import struct, json
OLD=(0.00223789,0.23313718,1.7179043)
def patch(data, new=None):
    new=new or json.load(open('/home/claude/priv/ride_consts.json'))
    for o,n in zip(OLD,new):
        a=b'\x04'+struct.pack('>f',o); assert data.count(a)==1, o
        data=data.replace(a,b'\x04'+struct.pack('>f',n))
    return data
