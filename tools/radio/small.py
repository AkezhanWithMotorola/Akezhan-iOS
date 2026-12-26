"""Weights as whole numbers of 8 bits, one scale for every channel; the sums stay floating point."""
import sys, numpy as np, onnx
from onnx import numpy_helper as H, helper as h
def small(src,dst,least=2000,skip=()):
    m=onnx.load(src); g=m.graph; init={i.name:i for i in g.initializer}
    # the same weights under another name
    same={n.output[0]:n.input[0] for n in g.node if n.op_type=='Identity' and n.input[0] in init}
    for n in list(g.node):
        if n.op_type=='Identity' and n.output[0] in same: g.node.remove(n); continue
        for k,i in enumerate(n.input):
            if i in same: n.input[k]=same[i]
    # constants inside nodes count, too
    for n in list(g.node):
        if n.op_type=='Constant' and n.attribute[0].name=='value' and np.prod(n.attribute[0].t.dims)>=least:
            t=n.attribute[0].t; t.name=n.output[0]; g.initializer.append(t); init[t.name]=g.initializer[-1]; g.node.remove(n)
    use={}
    for n in g.node:
        for k,i in enumerate(n.input): use.setdefault(i,[]).append((n.op_type,k))
    new=[]; before=after=0
    for name,t in list(init.items()):
        a=H.to_array(t)
        if a.dtype!=np.float32 or a.size<least or a.ndim<2 or name in skip: continue
        ops=use.get(name,[])
        ax=None
        if all(o in('Conv',) and k==1 for o,k in ops): ax=0
        elif all(o=='ConvTranspose' and k==1 for o,k in ops): ax=1
        elif all(o in('MatMul','Gemm') for o,k in ops): ax=a.ndim-1
        elif all(o=='Gather' and k==0 for o,k in ops): ax=0
        if ops and all(o=='LSTM' and k in(1,2) for o,k in ops): ax=1
        if ax is None or not ops: print('left',name,a.shape,ops[:2]); continue
        red=tuple(i for i in range(a.ndim) if i!=ax); s=np.maximum(np.abs(a).max(axis=red),1e-9)/127; sh=[1]*a.ndim; sh[ax]=-1
        q=np.clip(np.round(a/s.reshape(sh)),-127,127).astype(np.int8)
        g.initializer.remove(t); g.initializer.extend([H.from_array(q,name+'_q'),H.from_array(s.astype(np.float32),name+'_s'),H.from_array(np.zeros(len(s),np.int8),name+'_z')])
        new.append(h.make_node('DequantizeLinear',[name+'_q',name+'_s',name+'_z'],[name],axis=ax,name=name+'_dq')); before+=a.nbytes; after+=q.nbytes
    for n in reversed(new): g.node.insert(0,n)
    onnx.save(m,dst); print(src,before,'->',after)
if __name__=='__main__': small(sys.argv[1],sys.argv[2],skip=sys.argv[3:])
