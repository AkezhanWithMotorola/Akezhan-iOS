"""A jingle without its voice, as a bed: python bed.py OUT wavs… DEMUCS is htdemucs.onnx (https://huggingface.co/StemSplitio)."""
import sys,onnxruntime as ort; from common import *; out=sys.argv[1]; os.makedirs(out,exist_ok=True)
o=ort.SessionOptions(); o.intra_op_num_threads=4; dm=ort.InferenceSession(os.environ['DEMUCS'],o); N=343980
def split(y):
    L=y.shape[1]; v=np.zeros_like(y); w=np.zeros(L,'f4'); H=N//2; win=np.minimum(np.linspace(.01,3,N),np.linspace(3,.01,N)).clip(0,1).astype('f4'); mu,sd=y.mean(),y.std()+1e-6
    for a in range(0,max(1,L-H),H):
        z=y[:,a:a+N]; n=z.shape[1]; s=dm.run(None,{dm.get_inputs()[0].name:((np.pad(z,((0,0),(0,N-n)))-mu)/sd)[None].astype('f4')})[0][0]; s=s*sd; v[:,a:a+n]+=s[:3].sum(0)[:,:n]*win[:n]; w[a:a+n]+=win[:n]
    return v/np.maximum(w,1e-3)
for f in sys.argv[2:]:
    x,r=sf.read(f,always_2d=True); y=resample_poly(x,147,160,axis=0).T.astype('f4') if r==48000 else x.T.astype('f4'); b=split(y); print(os.path.basename(f),'voice was %.2f of it'%(1-(b**2).sum()/(y**2).sum()),flush=True); sf.write(f'{out}/{os.path.basename(f)}',b.T,44100)
