"""Kokoro sings: its lengths and heights are replaced with those of the notes."""
import sys,os,types; from common import *; K=S+'ko'; sys.path[:0]=[K+'/pk']; _k=types.ModuleType('kokoro'); _k.__path__=[K+'/pk/kokoro']; sys.modules['kokoro']=_k
from kokoro.model import KModel
def curve(notes,starts,ends,t,cents=0,seed=0):
    """How high she is at the times t, in Hz: a short glide between notes, from below on the first of a word, vibrato on what is held, and never quite still."""
    p=np.full(len(t),float(notes[0])); step=t[1]-t[0]
    for i,n in enumerate(notes):
        k=t>=starts[i]-.03; p[k]=n
        if ends[i]-starts[i]>.55: p[k]+=(.28*np.clip((t-starts[i]-.3)/.35,0,1)*np.sin(2*np.pi*5.4*(t-starts[i])+seed))[k]
    h=np.hanning(max(3,int(.07/step))+2)[1:-1]; q=len(h)//2; p=np.convolve(np.pad(p,(q,len(h)-1-q),'edge'),h/h.sum(),'valid')
    for i in(0,3): a=starts[i]-.05; p-=.8*np.exp(-np.maximum(0,t-a)/.045)*(t>=a)*(t<a+.3)
    w=max(3,int(.4/step)); p+=np.convolve(np.random.default_rng(seed).normal(0,1,len(t)+w),np.ones(w)/w,'valid')[:len(t)]*.03*np.sqrt(w)+cents/100
    return 440*2**((p-69)/12)
class Singer:
    def __init__(s,h):
        s.m=KModel(repo_id='x',config=K+'/config.json',model=f'{K}/kokoro-ru-v2-base.pth').eval(); s.p=torch.load(f'{K}/voices/{h}.pt',map_location='cpu',weights_only=True)
    @torch.no_grad()
    def __call__(s,syl,notes,starts,ends,cents=0,seed=0,stretch=1.):
        """syl: [(consonants, vowel)], a space before a word as part of the consonants. → 24 kHz, whose vowel i begins at starts[i]"""
        m=s.m; ids=[0]; dur=[]; F=.025; lead=starts[0]; t=0.; own=[]
        for c,v in syl: own.append((list(c),list('ˈ'+v)))
        seq=[]; 
        for i,(c,v) in enumerate(own): seq+=[(x,i,'c') for x in c]+[(x,i,'v') for x in v]
        ids=torch.LongTensor([[0]+[m.vocab[x] for x,_,_ in seq]+[0]]); ref=s.p[len(seq)-1]
        L=torch.LongTensor([ids.shape[1]]); mask=torch.zeros(1,ids.shape[1],dtype=torch.bool); st=ref[:,128:]; d=m.predictor.text_encoder(m.bert_encoder(m.bert(ids,attention_mask=(~mask).int())).transpose(-1,-2),st,L,mask); x,_=m.predictor.lstm(d); nat=(torch.sigmoid(m.predictor.duration_proj(x)).sum(-1)/.8)[0].numpy()
        # when every sign ends, in frames: consonants keep their own length, before the beat
        need=[sum(max(2,nat[1+k]) for k,(x,i,w) in enumerate(seq) if i==j and w=='c' and x!=' ')+(1 if ' ' in own[j][0] else 0) for j in range(len(syl))]; need=[max(2,min(n,.38*(starts[j]-starts[j-1])/F)) if j and n else n for j,n in enumerate(need)]
        begin=[starts[j]/F-need[j] for j in range(len(syl))]; at=[begin[0]]; 
        for k,(x,i,w) in enumerate(seq):
            if w=='c':
                cs=[max(2,nat[1+q]) if y!=' ' else 1 for q,(y,a,b) in enumerate(seq) if a==i and b=='c']; q=sum(1 for y,a,b in seq[:k] if a==i and b=='c'); at.append(begin[i]+need[i]*sum(cs[:q+1])/sum(cs))
            else:
                e=begin[i+1] if i+1<len(syl) else ends[-1]/F; q=x!='ˈ'; at.append(e if q else starts[i]/F+1)
        tail=.35/F; b=np.rint(np.r_[0,at,at[-1]+tail]).astype(int); n=np.maximum(np.diff(b),0); n[0]=b[1]; pd=torch.tensor(n); T=int(pd.sum()); idx=torch.repeat_interleave(torch.arange(ids.shape[1]),pd); A=torch.zeros(1,ids.shape[1],T); A[0,idx,torch.arange(T)]=1
        en=d.transpose(-1,-2)@A; f0,N=m.predictor.F0Ntrain(en,st); M=f0.shape[-1]; tt=np.arange(M)*.0125; g=curve(notes,starts,ends,tt,cents,seed)
        keep=f0[0].numpy()>40; f=f0[0].numpy().copy(); N=N.clone(); ends_=np.cumsum(n)*2
        # every vowel is as loud and as voiced as the loud ones: left alone, the network lets a held one die
        V=[(ends_[k],ends_[k+1]) for k,(x,i,w) in enumerate(seq) if w=='v' and ends_[k+1]-ends_[k]>2]; loud=torch.cat([N[0,a:b] for a,b in V]).quantile(.7)
        if os.environ.get('SEE'): print([(round(a*.0125,2),round(b*.0125,2),round(float(N[0,a:b].median()),1)) for a,b in V],float(loud),N.min(),N.max())
        V=[(ends_[k],ends_[k+1]) for k,(x,i,w) in enumerate(seq) if w=='v' and ends_[k+1]>ends_[k]]
        for a,b in V: keep[a:b]=True; N[0,a:b]=torch.maximum(N[0,a:b],loud)
        f=torch.tensor(np.where(keep,g,f)).float()[None]
        torch.manual_seed(seed); s.quiet=[(ends_[k]*.0125,ends_[k+1]*.0125) for k,(x,i,w) in enumerate(seq) if w=='c' and x!=' ']; en2=m.text_encoder(ids,L,mask)@A; return m.decoder(en2,f,N,ref[:,:128]).squeeze().numpy()
NAME=[('r','ɑ'),('dʲ','i'),('j','o'),(' ','ɑ'),('kʲ','e'),('ʒ','ɑ'),('n','ɑ')]
