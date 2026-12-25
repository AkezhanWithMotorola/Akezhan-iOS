"""The host sings the jingles: voice out of the mix (HT-Demucs), into her voice (RVC), back in. python sing.py sveta OUT a.wav b.wav …"""
import onnxruntime as ort; from common import *; torch.set_num_threads(4); h,out=sys.argv[1:3]; os.makedirs(out,exist_ok=True); E=Ears(); G=synth(0); G.load_state_dict({k:v.float() for k,v in torch.load(f'{S}rvc/{h}-G.pth',weights_only=True).items()}); G.eval(); torch.manual_seed(1)
o=ort.SessionOptions(); o.intra_op_num_threads=4; dm=ort.InferenceSession(S+'t3/m/demucs/htdemucs.onnx',o); N=343980
def split(y):
    """44.1 kHz [2,n] -> the voice"""
    L=y.shape[1]; v=np.zeros_like(y); w=np.zeros(L,'f4'); H=N//2; win=np.minimum(np.linspace(.01,3,N),np.linspace(3,.01,N)).clip(0,1).astype('f4'); mu,sd=y.mean(),y.std()+1e-6
    for a in range(0,max(1,L-H),H):
        z=y[:,a:a+N]; n=z.shape[1]; s=dm.run(None,{dm.get_inputs()[0].name:((np.pad(z,((0,0),(0,N-n)))-mu)/sd)[None].astype('f4')})[0][0]*sd; v[:,a:a+n]+=s[3][:,:n]*win[:n]; w[a:a+n]+=win[:n]
    return v/np.maximum(w,1e-3)
def rms(x,r,n): k=int(r*.03); e=np.sqrt(np.convolve(x**2,np.ones(k)/k,'same')+1e-9); return np.interp(np.arange(n)/n,np.arange(len(e))/len(e),e)
for f in sys.argv[3:]:
    x,r=sf.read(f,always_2d=True); y=resample_poly(x,147,160,axis=0).T.astype('f4') if r==48000 else x.T.astype('f4'); v=split(y); rest=y-v; m=v.mean(0); x16=resample_poly(m,160,441).astype('f4'); u,p=E(x16/max(1e-3,np.abs(x16).max())*.9); n=len(p)
    # single frames without a height inside a note are filled
    q=np.where(p>0)[0]; pf=p.copy()
    for a,b in zip(q,q[1:]):
        if 1<b-a<6: pf[a:b]=np.interp(np.arange(a,b),[a,b],[p[a],p[b]])
    with torch.no_grad(): s=G.infer(torch.tensor(u)[None],torch.tensor([n]),torch.tensor(coarse(pf))[None],torch.tensor(pf).float()[None],torch.tensor([0]))[0][0,0].numpy()
    s=resample_poly(s,441,400); s=np.pad(s,(0,max(0,len(m)-len(s))))[:len(m)]; e=rms(m,44100,len(m)); g=e/np.maximum(rms(s,44100,len(m)),e.max()*.02); s=s*g.clip(0,6)**.8; s*=np.sqrt((m**2).mean()/((s**2).mean()+1e-9))
    # her alone in the middle, the choir of before quietly at the sides
    d=int(.013*44100); side=np.stack([np.roll(s,d),np.roll(s,int(d*1.6))])*.28; mix=rest+(np.stack([s,s])*1.05+side+v*.32); mix*=.95/max(.95,np.abs(mix).max()); t=f'{out}/{os.path.basename(f)}'; sf.write(t,mix.T,44100); sf.write(t.replace('.wav','.voice'),s,44100,format='WAV'); print(os.path.basename(f),'height',round(float(np.median(p[p>0])) if (p>0).any() else 0),'sung',round(float((p>0).mean()),2),flush=True)
