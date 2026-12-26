"""Speech of a host to learn a voice from: every sentence at several heights and speeds. python voice.py sveta 2"""
import sys,os,types,json,torch,numpy as np,soundfile as sf,re,gzip; S=os.environ['RADIO_WORK']+'/'; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__))+'/../speech'); import g2p; K=g2p.K; torch.set_num_threads(int(sys.argv[2]))
_k=types.ModuleType('kokoro'); _k.__path__=[K+'/pk/kokoro']; sys.modules['kokoro']=_k
from kokoro.model import KModel
G=g2p.G(); A=json.load(gzip.open(K+'/ruacc/dictionary/accents.json.gz')); m=KModel(repo_id='x',config=K+'/config.json',model=f'{K}/kokoro-ru-v2-base.pth').eval(); h=sys.argv[1]; p=torch.load(f'{K}/voices/{h}.pt',map_location='cpu',weights_only=True); os.makedirs(S+f'rvc/wav/{h}',exist_ok=True)
A.update({'акежана':'акеж+ана','алматы':'алмат+ы'}); f0=[1.]; old=m.predictor.F0Ntrain
def raised(en,s): f,n=old(en,s); return f*f0[0],n
m.predictor.F0Ntrain=raised; total=0; lines=[l.strip() for l in open(S+'rvc/texts.txt') if l.strip()]
for v,(hi,sp) in enumerate(((1.,1.),(1.25,.9),(1.5,.75),(.85,.95))):
    for i,l in enumerate(lines):
        t=re.sub('[а-яё]+',lambda w:A.get(w[0],w[0]) if len(re.findall('[аеёиоуыэюя]',w[0]))>1 else w[0],l.lower()); ipa,_=G.phonemize_accented(t); f0[0]=hi
        with torch.inference_mode(): a=m(ipa,p[len(ipa)-1],sp,return_output=True).audio.numpy()
        sf.write(S+f'rvc/wav/{h}/{v}-{i:02d}.wav',a,24000); total+=len(a)/24000
    print(v,round(total),'s',flush=True)
