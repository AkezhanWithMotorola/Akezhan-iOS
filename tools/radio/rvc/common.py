import sys,os,json,numpy as np,torch,soundfile as sf; from scipy.signal import resample_poly,butter,sosfiltfilt
S=os.environ['RADIO_WORK']+'/'; Q=os.environ['RVC_REPO']; sys.path.insert(0,Q); M=S+'rvc/m/'
from infer.rmvpe import RMVPE
from transformers import HubertModel,HubertConfig
C=json.load(open(Q+'/configs/v1/40k.json'))
class Ears:
    """What is said (HuBERT) and how high (RMVPE), a hundred times a second."""
    def __init__(s): s.h=HubertModel(HubertConfig(**json.load(open(M+'hubert_base_config.json')))).eval(); print(s.h.load_state_dict({k.removeprefix('hubert.'):v for k,v in torch.load(M+'hubert_base_pytorch_model.bin',map_location='cpu',weights_only=True).items() if not k.startswith('final_proj')},strict=False)); s.p=RMVPE(M+'rmvpe.pt',False,'cpu')
    @torch.no_grad()
    def __call__(s,x16):
        n=len(x16)//160; h=s.h(torch.tensor(np.pad(x16,(40,40+320)),dtype=torch.float32)[None]).last_hidden_state[0].numpy().repeat(2,0); f=s.p.infer_from_audio(x16.astype('f4'),thred=.03); n=min(n,len(h),len(f)); return h[:n],f[:n]
def coarse(f):
    lo,hi=1127*np.log(1+50/700),1127*np.log(1+1100/700); m=1127*np.log(1+f/700); m=np.where(m>0,(m-lo)*254/(hi-lo)+1,m); return np.rint(m.clip(1,255)).astype(int)
def synth(cls):
    m=C['model']; from infer.module import models; return models.SynthesizerTrnMs768NSFsid(C['data']['filter_length']//2+1,C['train']['segment_size']//C['data']['hop_length'],**m,is_half=False,sr=40000)
