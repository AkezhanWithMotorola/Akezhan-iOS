# Makes app/src/main/assets/checkers/net.bin out of AlphaCheckers-Zero: python export.py <folder of the clone> <net.bin>. It prints reference answers for CheckersTest.
import torch,numpy as np,struct,sys
R=sys.argv[1]; out=sys.argv[2]
s=torch.load(R+'/checkers_master_final.pth',weights_only=True,map_location='cpu'); s={k:v.numpy().astype('float64') for k,v in s.items() if v.dim()>0}
def fold(c,b):
    w=s[c+'.weight']; g=s[b+'.weight']/np.sqrt(s[b+'.running_var']+1e-5)
    return w*g[:,None,None,None],(s[c+'.bias']-s[b+'.running_mean'])*g+s[b+'.bias']
parts=[]
for c,b in(('body.0','body.1'),('body.3','body.4'),('body.6','body.7'),('policy_head.0','policy_head.1')): parts+=fold(c,b)
parts+=[s['policy_head.4.weight'],s['policy_head.4.bias']]+list(fold('value_head.0','value_head.1'))+[s['value_head.4.weight'],s['value_head.4.bias'],s['value_head.6.weight'],s['value_head.6.bias']]
flat=np.concatenate([p.reshape(-1) for p in parts]).astype('<f2'); open(out,'wb').write(flat.tobytes()); print(len(flat),np.abs(flat).max())
# reference answers
import importlib.util
import torch.nn as nn
def cb(i,o,k): return [nn.Conv2d(i,o,k,padding=k//2),nn.BatchNorm2d(o),nn.ReLU()]
class N(nn.Module):
    def __init__(z):
        super().__init__(); z.body=nn.Sequential(*cb(5,64,3),*cb(64,64,3),*cb(64,64,3)); z.policy_head=nn.Sequential(*cb(64,4,1),nn.Flatten(),nn.Linear(256,64)); z.value_head=nn.Sequential(*cb(64,2,1),nn.Flatten(),nn.Linear(128,64),nn.ReLU(),nn.Linear(64,1),nn.Tanh())
    def forward(z,x): x=z.body(x); return z.policy_head(x),z.value_head(x)
n=N(); n.load_state_dict(torch.load(R+'/checkers_master_final.pth',weights_only=True,map_location='cpu')); n.eval()
b=np.zeros((8,8),int)
for r in range(8):
    for c in range(8):
        if (r+c)%2: b[r,c]=-1 if r<3 else 1 if r>4 else 0
def t(b,p): x=np.zeros((5,8,8),'f4'); x[0]=b==p; x[1]=b==2*p; x[2]=b==-p; x[3]=b==-2*p; x[4]=p==1; return torch.tensor(x)[None]
b2=b.copy(); b2[5,0]=0; b2[4,1]=1; b2[0,1]=-2
with torch.no_grad():
    for x,p in((b,1),(b2,-1)): q,v=n(t(x,p)); print(p,[round(float(z),3) for z in q[0][[1,8,10,12,40,42,44,46]]],round(float(v),4))
