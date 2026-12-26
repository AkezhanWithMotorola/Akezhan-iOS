"""The logo of the station, sung by the host: her words from Kokoro, held on the notes, in the voice which RVC learned; a choir of herself around her; over a bed whose key and beat are found.

python logo.py sveta plan.json BEDS OUT; plan.json is a list of {"bed": wav without a voice, "name", "say": words spoken before (or none), "host": 0|1}. BEAT is small0.onnx of Beat This! (https://huggingface.co/jenila-ai/beat-this-small0-onnx)."""
import sys,os,types,json; from common import *; from scipy.signal import fftconvolve,butter,sosfilt; import librosa
from note import Singer,curve,NAME; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__))+'/..'); from say import Speech,Voice; from words import bright,AIR; APP=sys.path[0]+'/../../app/src/main/assets/radio'
R=40000; H=400; torch.set_num_threads(int(os.environ.get("CORES","4")))
# the tune of the name: do re mi of the pentatonic, so it fits major and minor; beats each note lasts
TUNE=[-5,-5,-3,-5,-3,0,0]; LOW=[-8,-8,-8,-8,-8,-5,-5]; HIGH=[0,0,0,0,0,4,4]; BEATS=[.5,.5,1,.5,.5,1,2]
# how much the music goes down for the voice, and how loud the voice is against it before that
DUCK=.55; NEAR=1.7
def sing(G,s,E,notes,starts,ends,cents=0,seed=0,own=False,crisp=True):
    """Kokoro says it on the notes, RVC sings what was said. → 40 kHz"""
    x=s(NAME,notes,starts,ends,cents,seed)
    if own: return resample_poly(x,5,3)
    x16=resample_poly(x,2,3).astype('f4'); x16=x16/np.abs(x16).max()*.9; u,f=E(x16); f=np.where(f>0,curve(notes,starts,ends,np.arange(len(f))*.01,cents,seed),0); torch.manual_seed(seed); L=len(f)
    with torch.no_grad(): y=G.infer(torch.tensor(u).float()[None],torch.tensor([L]),torch.tensor(coarse(f))[None],torch.tensor(f).float()[None],torch.tensor([0]))[0][0,0].numpy()
    t=np.arange(len(y))/R
    if crisp:
        # RVC softens what is not a vowel ("к" becomes "т"): there her own speech is heard
        z=resample_poly(x,5,3); z=np.pad(z,(0,max(0,len(y)-len(z))))[:len(y)]; k=np.zeros(len(y))
        for a,b in s.quiet: k=np.maximum(k,np.clip(np.minimum(t-a+.012,b+.012-t)/.012,0,1))
        v=k<.01; z*=np.sqrt((y[v]**2).mean()/((z[v]**2).mean()+1e-9))*1.15; y=y*np.sqrt(1-k)+z*np.sqrt(k)
    return y*np.interp(t,[0,starts[0]-.2,starts[0]-.16,ends[-1]-.16,ends[-1]-.02],[0,0,1,1,0])
def even(x,r,ms=160,to=.11):
    """A compressor: a voice in a jingle is always near."""
    n=int(r*ms/1000); e=np.sqrt(np.convolve(x**2,np.ones(n)/n,'same')+1e-9); return x*(to/np.maximum(e,to*.2))**.6
def hall(x,r,sec=1.6,seed=1):
    n=int(r*sec); g=np.random.default_rng(seed); i=g.normal(0,1,(2,n))*np.exp(-np.arange(n)/r*5.5/sec); i=sosfilt(butter(2,(350,6500),'band',fs=r,output='sos'),i); i/=np.sqrt((i**2).sum(1,keepdims=True)); i=np.pad(i,((0,0),(int(.022*r),0))); return np.stack([fftconvolve(x if x.ndim==1 else x[c],i[c]) for c in(0,1)])
_beat=[]
def beats(y):
    """The grid of a bed at 22050 Hz by Beat This! small: how long a beat is, when the first one comes, and which of four is the first of a bar."""
    if not _beat: import onnxruntime as ort; _beat.append(ort.InferenceSession(os.environ['BEAT']))
    m=librosa.filters.mel(sr=22050,n_fft=1024,n_mels=128,fmin=30,fmax=11000,htk=False,norm=None)@(np.abs(librosa.stft(y,n_fft=1024,hop_length=441,window='hann'))/32); b,d=(q.ravel() for q in _beat[0].run(None,{'input_spectrogram':np.log1p(1000*m).T.astype('f4')[None]}))
    # the grid which goes through the most of what was found
    p=1/(1+np.exp(-b)); p=np.convolve(p,[.5,1,.5],'same'); best=(-1,)
    for bpm in np.arange(84,168,.5):
        q=3000/bpm
        for a in np.arange(0,q,1.): k=np.rint(np.arange(a,len(p)-1,q)).astype(int); z=p[k].mean()-.5*p[np.rint(np.arange(a+q/2,len(p)-1,q)).astype(int)].mean()+.0004*(bpm<130); best=max(best,(z,q/50,a/50))
    _,q,a=best; w=1/(1+np.exp(-d)); w=np.convolve(w,[.5,1,.5],'same'); bar=int(np.argmax([w[np.rint((a+q*np.arange(c,(len(w)/50-a)/q-1,4))*50).astype(int)].mean() for c in range(4)])); return q,a,bar
def place(bed,r,after=0.):
    """Where the logo fits this bed: its beat, its key, and how high she sings."""
    y=librosa.resample(bed.mean(0),orig_sr=r,target_sr=22050); o=librosa.onset.onset_strength(y=y,sr=22050); beat,first,bar=beats(y)
    c=librosa.feature.chroma_cqt(y=librosa.effects.harmonic(y),sr=22050,hop_length=512); c=c/np.maximum(c.sum(0),1e-6)*12; tc=np.arange(c.shape[1])*512/22050; e=librosa.feature.rms(y=y,hop_length=512)[0]; e/=e.max(); dur=len(y)/22050; best=None; need=np.r_[0,np.cumsum(BEATS)]
    for number,s in enumerate(np.arange(first,dur,beat)):
        if s<max(.35,after) or s+need[-1]*beat>dur-.15: continue
        for root in range(12):
            z=1.2*(number%4==bar)
            for n,l,a,d in zip(TUNE,LOW,need,BEATS):
                m=(tc>=s+a*beat)&(tc<s+(a+min(d,1))*beat)
                if m.any(): h=c[:,m].mean(1); z+=min(d,1.5)*(h[(root+n)%12]+.6*h[(root+l)%12]-.7*max(h[(root+n+1)%12],h[(root+n-1)%12]))
            m=(tc>=s+need[5]*beat-.05)&(tc<s+need[5]*beat+.15); z+=1.5*float(o[np.clip(np.rint((s+need[5]*beat)*22050/512).astype(int),0,len(o)-1)]/o.max())+1.2*float(e[m].mean() if m.any() else 0)
            if best is None or z>best[0]: best=(z,s,root)
    return beat,best
def logo(G,s,E,bed,r,at,beat,root):
    top=root+60
    while top>71: top-=12
    while top<60: top+=12      # the highest note of the lead: C4 to B4
    st=at+np.r_[0,np.cumsum(BEATS)[:-1]]*beat; en=st+np.array(BEATS)*beat*np.r_[np.ones(6)*.97,.92]; n=bed.shape[1]; mix=np.zeros((2,n))
    # the choir joins on the notes which are held; the quick ones are hers alone, or nobody understands the name
    tt=np.arange(n)/r; held=np.convolve(np.pad(np.max([(tt>a+.04)&(tt<b+.3) for a,b,q in zip(st,en,BEATS) if q>=1],0)*1.,1500,'edge'),np.ones(3001)/3001,'valid')*.88+.12
    def put(x,gain,pan,air=0,dull=None):
        x=resample_poly(even(x,R),441,400)[:n]; x=np.pad(x,(0,n-len(x))); x=sosfilt(butter(2,130,'high',fs=r,output='sos'),x)
        if dull: x=held*sosfilt(butter(2,dull,'low',fs=r,output='sos'),x)
        if air: x=x+air*sosfilt(butter(2,5000,'high',fs=r,output='sos'),x)
        mix[0]+=x*gain*np.cos((pan+1)*np.pi/4)*1.414; mix[1]+=x*gain*np.sin((pan+1)*np.pi/4)*1.414
    N=lambda t,o=0:[top+q+o for q in t]
    put(sing(G,s,E,N(TUNE),st,en),1.,0,.9)
    # the choir gives width and harmony, and leaves the consonants to her
    for g,p,(t,o),c,l,sd in((.3,-.75,(TUNE,0),-8,.004,1),(.3,.75,(TUNE,0),8,.007,2),(.3,-.55,(LOW,0),5,.003,3),(.3,.55,(LOW,0),-6,.006,4),(.2,-.3,(HIGH,0),4,.005,5),(.2,.35,(HIGH,0),-5,.003,6),(.26,0,(TUNE,-12),0,.004,7)): put(sing(G,s,E,N(t,o),st+l,en+l,c,sd),g,p,0,3200)
    wet=hall(mix,r)[:,:n]; return mix+.13*wet
def main(h,plan,beds,out):
    os.makedirs(out,exist_ok=True); s=Singer(h); E=Ears(); speech,voice=Speech(APP),Voice(APP,4); G=synth(0); G.load_state_dict({k:v.float() for k,v in torch.load(f'{S}rvc/{h}-G.pth',weights_only=True).items()}); G.eval()
    for j in json.load(open(plan)):
        x,r=sf.read(f"{beds}/{j['bed']}",always_2d=True); x=resample_poly(x,147,160,axis=0) if r==48000 else x; r=44100; bed=x.T; bed=bed/np.abs(bed).max()*.8; n=bed.shape[1]; talk=np.zeros((2,n)); after=0.
        if j.get('say'):
            # words of a host at the beginning, clear and near, with a little of the hall
            t=resample_poly(even(bright(voice.say(speech.write(j['say']),j['host']),AIR[('ALIYA','TIMUR')[j['host']]],24000),24000),147,80); q=np.where(np.abs(t)>.02)[0]; t=t[q[0]:q[-1]+800][:n-r//4]; talk[:,r//4:r//4+len(t)]=t; talk+=.1*hall(talk,r)[:,:n]; after=.25+len(t)/r+.05
        beat,best=place(bed,r,after)
        if best is None: print(j['name'],'too short'); continue
        z,at,root=best; v=logo(G,s,E,bed,r,at,beat,root); w=np.convolve(np.ones(3000)/3000,np.clip(np.convolve(np.abs(v+talk).mean(0),np.ones(2205)/2205,'same')/.05,0,1),'same')
        L=lambda q,k:np.sqrt((q[:,k]**2).mean()); y=bed*(1-DUCK*w); k=np.abs(v).mean(0)>.03; y=y+v*(L(bed,w>.8)*NEAR/L(v,k))
        if after: y=y+talk*(L(bed,w>.8)*NEAR*1.05/L(talk,np.abs(talk).mean(0)>.03))
        
        # without words before it, a bar of music leads to the name, and half a bar follows
        a,b=(0,n) if after else (max(0,int((at-4*beat)*r)),min(n,int((at+8*beat)*r))); y,v=y[:,a:b],v[:,a:b]; y[:,:r//50]*=np.linspace(0,1,r//50)
        y=np.tanh(y/np.abs(y).max()*1.5)/np.tanh(1.5)*.95; sf.write(f"{out}/{j['name']}.wav",y.T,r); sf.write(f"{out}/{j['name']}.voice",(v/np.abs(v).max()*.9).T,r,format='WAV')
        print(j['name'],'%.0f bpm, logo at %.2f s, do = %s, fit %.1f'%(60/beat,at,'C C# D D# E F F# G G# A A# B'.split()[root],z),flush=True)
if __name__=='__main__': main(*sys.argv[1:5])
