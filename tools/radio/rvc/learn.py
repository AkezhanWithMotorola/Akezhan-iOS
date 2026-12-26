"""RVC v2 learns one voice. python learn.py sveta STEPS THREADS"""
import time,sys; from common import *; from infer.module import models,commons; from train.losses import *; from train.mel_processing import mel_spectrogram_torch,spec_to_mel_torch,spectrogram_torch
h,steps,th=sys.argv[1],int(sys.argv[2]),int(sys.argv[3]); torch.set_num_threads(th); torch.manual_seed(0); rng=np.random.default_rng(0); D=torch.load(f'{S}rvc/{h}.pt',weights_only=False); D=[d for d in D if len(d['f'])>80]
G=synth(0); print(G.load_state_dict(torch.load(M+'pretrained_v2_f0G40k.pth',map_location='cpu',weights_only=True)['model'])); N=models.MultiPeriodDiscriminatorV2(False); print(N.load_state_dict(torch.load(M+'pretrained_v2_f0D40k.pth',map_location='cpu',weights_only=True)['model']))
og=torch.optim.AdamW(G.parameters(),1e-4,betas=(.8,.99),eps=1e-9); od=torch.optim.AdamW(N.parameters(),1e-4,betas=(.8,.99),eps=1e-9); d=C['data']; mel=(d['n_mel_channels'],d['sampling_rate']); B=4; t0=time.time(); R=[]
half=lambda: torch.autocast('cpu',torch.bfloat16,enabled=len(sys.argv)<5)
held=D[7::25]; use=[x for i,x in enumerate(D) if i%25!=7]
def batch(xs,T=300):
    u=torch.zeros(len(xs),T,768); f=torch.zeros(len(xs),T); y=torch.zeros(len(xs),1,T*400); L=[]
    for i,x in enumerate(xs):
        n=len(x['f']); a=0 if n<=T else int(rng.integers(0,n-T)); k=min(n,T); u[i,:k]=x['u'][a:a+k]; f[i,:k]=x['f'][a:a+k]; y[i,0,:k*400]=x['y'][a*400:(a+k)*400]; L.append(k)
    L=torch.tensor(L); return u,torch.tensor(coarse(f.numpy())),f,y,spectrogram_torch(y[:,0],2048,40000,400,2048),L
def test():
    G.eval(); r=[]
    with torch.no_grad():
        for x in held:
            n=len(x['f']); o=G.infer(x['u'][None],torch.tensor([n]),torch.tensor(coarse(x['f'].numpy()))[None],x['f'][None],torch.tensor([0]))[0][0]; a=mel_spectrogram_torch(o,2048,125,40000,400,2048,0.,None); b=mel_spectrogram_torch(x['y'][None],2048,125,40000,400,2048,0.,None); k=min(a.shape[-1],b.shape[-1]); r.append(float((a[...,:k]-b[...,:k]).abs().mean()))
    G.train(); return round(float(np.mean(r)),3)
print('held before',test(),flush=True)
for k in range(1,steps+1):
    lr=1e-4*min(1,k/20)*(1-.8*k/steps)
    for o in(og,od):
        for g in o.param_groups: g['lr']=lr
    u,p,f,y,sp,L=batch([use[i] for i in rng.integers(0,len(use),B)]); 
    with half(): o,ids,xm,zm,(z,zp,mp,lp,mq,lq)=G(u,L,p,f,sp,L,torch.zeros(B,dtype=torch.long))
    o,z,zp,mp,lp,mq,lq=(q.float() for q in(o,z,zp,mp,lp,mq,lq)); m=commons.slice_segments(spec_to_mel_torch(sp,2048,*mel,0.,None),ids,32); mh=mel_spectrogram_torch(o.squeeze(1),2048,*mel,400,2048,0.,None); w=commons.slice_segments(y,ids*400,12800)
    with half(): a,b,_,_=N(w,o.detach())
    a,b=[[q.float() for q in v] for v in(a,b)]; ld,_,_=discriminator_loss(a,b); od.zero_grad(); ld.backward(); od.step()

    with half(): a,b,fr,fg=N(w,o)
    a,b=[[q.float() for q in v] for v in(a,b)]; fr,fg=[[[q.float() for q in l] for l in v] for v in(fr,fg)]; lm=(m-mh).abs().mean(); kl=kl_loss(zp,lq,mp,lp,zm); lg,_=generator_loss(b); loss=lm*45+kl+feature_loss(fr,fg)+lg; og.zero_grad(); loss.backward(); og.step(); R.append((float(lm),float(kl),float(ld)))
    if k in(5,25) or k%50==0: print(k,'mel %.3f kl %.2f d %.2f'%tuple(np.mean(R[-50:],0)),round((time.time()-t0)/k,1),'s a step',('held',test()) if k%100==0 else '',flush=True)
    if k%100==0 or k==steps: torch.save({n:v.half() for n,v in G.state_dict().items()},f'{S}rvc/{h}-G.pth')
