"""Makes assets/cover/upscale.onnx: Real-ESRGAN (BSD-3) as ONNX with weights of 16 bits.

    python upscale.py <folder with realesr-general-x4v3.pth as general.pth>
"""
import sys
import torch,torch.nn as nn,onnx,numpy as np,time,onnxruntime as ort
D=sys.argv[1].rstrip('/')+'/'
class Net(nn.Module):
    def __init__(s,f=64,n=32,u=4):
        super().__init__(); b=[nn.Conv2d(3,f,3,1,1),nn.PReLU(f)]
        for _ in range(n): b+=[nn.Conv2d(f,f,3,1,1),nn.PReLU(f)]
        b+=[nn.Conv2d(f,3*u*u,3,1,1)]; s.body=nn.ModuleList(b); s.up=nn.PixelShuffle(u); s.u=u
    def forward(s,x):
        o=x
        for l in s.body: o=l(o)
        return s.up(o)+nn.functional.interpolate(x,scale_factor=s.u,mode='nearest')
m=Net(); w=torch.load(D+'general.pth',map_location='cpu',weights_only=True); m.load_state_dict(w.get('params',w)); m.eval()
torch.onnx.export(m,torch.rand(1,3,64,64),D+'up32.onnx',input_names=['x'],output_names=['y'],dynamic_axes={'x':{2:'h',3:'w'},'y':{2:'h4',3:'w4'}},opset_version=17,dynamo=False)
g=onnx.load(D+'up32.onnx')
# weights are kept in half precision and are made whole when the net is opened
from onnx import numpy_helper,helper,TensorProto
new=[];casts=[]
for t in list(g.graph.initializer):
    a=numpy_helper.to_array(t)
    if a.dtype==np.float32 and a.size>32:
        h=numpy_helper.from_array(a.astype(np.float16),t.name+'_h'); new.append(h); casts.append(helper.make_node('Cast',[t.name+'_h'],[t.name],to=TensorProto.FLOAT)); g.graph.initializer.remove(t)
g.graph.initializer.extend(new)
for c in reversed(casts): g.graph.node.insert(0,c)
onnx.checker.check_model(g); onnx.save(g,D+'upscale.onnx')
x=np.random.rand(1,3,128,128).astype('f'); a=ort.InferenceSession(D+'up32.onnx').run(None,{'x':x})[0]; b=ort.InferenceSession(D+'upscale.onnx').run(None,{'x':x})[0]; print('diff',abs(a-b).max(),abs(a-torch.jit.trace(m,torch.from_numpy(x))(torch.from_numpy(x)).detach().numpy()).max())
