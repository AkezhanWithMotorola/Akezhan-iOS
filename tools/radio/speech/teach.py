"""Teaches speech.onnx, a process for every core: python teach.py MINUTES CORES. Every fortieth family of words (the same first five letters) is kept aside."""
import sys,os,time,numpy as np,torch,torch.distributed as dist,torch.multiprocessing as mp; from torch import nn; from torch.nn import functional as F
K=os.environ['RADIO_WORK']+'/ko/'
RU='абвгдеёжзийклмнопрстуфхцчшщъыьэюя-'; EN="abcdefghijklmnopqrstuvwxyz'"; ID={c:i+1 for i,c in enumerate(RU+EN)}; MAX=24; Z=np.load(K+'teach.npz'); CH=list(Z['CH'])
class Net(nn.Module):
    def __init__(s,w=128,h=160):
        super().__init__(); s.e=nn.Embedding(len(ID)+1,w,padding_idx=0); s.s=nn.Embedding(2,w); s.g=nn.GRU(w,h,batch_first=True,bidirectional=True); s.k=nn.GRU(2*h,h,batch_first=True,bidirectional=True); s.o=nn.LayerNorm(2*h); s.a=nn.Linear(2*h,2); s.t=nn.Linear(2*h,len(CH))
    def forward(s,x,k):
        m=(x>0)[...,None].float(); h=(s.e(x)+s.s(k))*m; h=s.g(h)[0]; h=s.o(h+s.k(h*m)[0]); return s.a(h)*m-1e4*(1-m),s.t(h)
def work(rank,many,minutes):
    os.environ.update(MASTER_ADDR='127.0.0.1',MASTER_PORT='29517'); dist.init_process_group('gloo',rank=rank,world_size=many); torch.set_num_threads(1); torch.set_flush_denormal(True); torch.manual_seed(0); rng=np.random.default_rng(100+rank)
    P,Q,S,T,G,GS,GT,E,GH=(Z[k] for k in 'P Q S T G GS GT E GH'.split()); net=Net(); o=torch.optim.AdamW(net.parameters(),4e-3,weight_decay=.01); t0=time.time(); lim=minutes*60; te_rng=np.random.default_rng(1)
    tr=np.flatnonzero(~T); te=np.flatnonzero(T); te=te[te_rng.permutation(len(te))[:10000]]; gr=np.flatnonzero(~GH&~E); ge=np.flatnonzero(~GH&E); hr=np.flatnonzero(GH&~E)[:6000]; he=np.flatnonzero(GH&E)[:4000]; tt=lambda a:torch.tensor(a.astype('i8'))
    def test():
        net.eval()
        with torch.no_grad():
            a=net(tt(S[te]),tt(S[te]*0))[0]; b=(a.flatten(1).argmax(1)==tt(P[te]*2+Q[te])).float().mean(); r=[]
            for h in(hr,he): l=net(tt(G[h]),tt(GS[h]))[1].argmax(-1); y=tt(GT[h]); r.append((((l==y)|(y<0)).all(1)).float().mean().item())
        net.train(); return 'stress right %.4f, whole words said right: Russian %.4f, English %.4f'%(b,*r)
    LS=(S>0).sum(1); LG=(G>0).sum(1); k=0
    def like(pool,L,n,many=12):
        while True:
            i=pool[rng.integers(0,len(pool),n*many)]; i=i[np.argsort(L[i],kind='stable')].reshape(many,n)
            for c in rng.permutation(many): yield i[c],int(L[i[c]].max())
    f1,f2,f3=like(tr,LS,256),like(gr,LG,48),like(ge,LG,96)
    v=torch.zeros(1)
    while True:
        el=(time.time()-t0)/lim
        if float(v[-1])>=1: break
        for g in o.param_groups: g['lr']=5e-3*min(1,(k+1)/200)*(.5*(1+np.cos(np.pi*min(1,float(v[-1]))))+.01)
        i,n=next(f1); x=tt(S[i,:n]); l=F.cross_entropy(net(x,x*0)[0].flatten(1),tt(P[i]*2+Q[i])); l2=0
        for f,w in((f2,.5),(f3,1.5)): j,n=next(f); l2=l2+w*F.cross_entropy(net(tt(G[j,:n]),tt(GS[j,:n]))[1].flatten(0,1),tt(GT[j,:n]).flatten(),ignore_index=-1)
        (l+l2).backward(); v=torch.cat([p.grad.flatten() for p in net.parameters()]+[torch.tensor([el])]); dist.all_reduce(v); v/=many; at=0
        for p in net.parameters(): p.grad.copy_(v[at:at+p.numel()].view_as(p)); at+=p.numel()
        torch.nn.utils.clip_grad_norm_(net.parameters(),1.); o.step(); o.zero_grad(); k+=1
        if rank==0 and (k%2000==0 or k==200): print(k,round(time.time()-t0),'s',round(float(l),3),round(float(l2),4),test(),flush=True)
    if rank==0: print('end',k,test(),flush=True); torch.save(dict(net=net.state_dict(),ch=CH,id=ID),K+'udarenie.pt')

if __name__=='__main__': mp.spawn(work,args=(int(sys.argv[2]),float(sys.argv[1])),nprocs=int(sys.argv[2]))
