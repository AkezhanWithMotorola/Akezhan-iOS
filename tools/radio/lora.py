"""Teaches ACE-Step what jingles are like, a LoRA on the processor of a computer with 16 GB: python lora.py <ACE-Step repository> <its weights> <set.json> <out> STEPS

set.json is a list of {"file": 48 kHz stereo wav of 5 to 12 s, "prompt", "lyrics", "held": true for the ones which are only for checking}."""
import sys,time,json,os,gc,torch,soundfile as sf,numpy as np
REPO,ACE,SET,OUT=sys.argv[1:5]; sys.path.insert(0,REPO); torch.set_num_threads(4); torch.manual_seed(0); rng=np.random.default_rng(0)
from acestep.pipeline_ace_step import ACEStepPipeline
from acestep.schedulers.scheduling_flow_match_euler_discrete import FlowMatchEulerDiscreteScheduler
from peft import LoraConfig
os.makedirs(OUT,exist_ok=True); steps=int(sys.argv[5]); C=OUT+'/set.pt'
p=ACEStepPipeline(checkpoint_dir=ACE,dtype='bfloat16'); p.device=torch.device('cpu'); p.dtype=torch.bfloat16; p.load_checkpoint(ACE)
D=[]
if os.path.exists(C): D=torch.load(C,weights_only=False)
else:
    p.music_dcae.float()
    for j in json.load(open(SET)):
        x,r=sf.read(j['file'],dtype='float32',always_2d=True); assert r==48000
        with torch.no_grad(): z,_=p.music_dcae.encode(torch.tensor(x.T)[None]); h,m=p.get_text_embeddings([j['prompt']])
        t=p.tokenize_lyrics(j['lyrics']); D.append(dict(z=z.bfloat16(),h=h.bfloat16(),m=m,l=torch.tensor(t)[None],held=j['held'],name=j['file'].split('/')[-1])); print(D[-1]['name'],tuple(z.shape),len(t),flush=True)
    torch.save(D,C)
net=p.ace_step_transformer; del p.music_dcae,p.text_encoder_model; gc.collect(); net.requires_grad_(False)
net.add_adapter(LoraConfig(r=32,lora_alpha=32,target_modules=['linear_q','linear_k','linear_v','to_q','to_k','to_v','to_out.0'],use_rslora=False),adapter_name='jingle')
P=[q for q in net.parameters() if q.requires_grad]
for q in P: q.data=q.data.float()
print('numbers',sum(q.numel() for q in P)/1e6,'M',flush=True)
o=torch.optim.AdamW(P,1e-4,weight_decay=.01,betas=(.8,.9)); f=lambda k:min(1,(k+1)/30)*max(.05,1-k/steps); sc=torch.optim.lr_scheduler.LambdaLR(o,f)
s=FlowMatchEulerDiscreteScheduler(num_train_timesteps=1000,shift=3.0); spk=torch.zeros(1,512,dtype=torch.bfloat16)
def loss(d,k,noise,drop=(1,1)):
    z=d['z']; sg=float(s.sigmas[k]); x=(sg*noise+(1-sg)*z).bfloat16(); T=z.shape[-1]
    with torch.autocast('cpu',torch.bfloat16):
        v=net(hidden_states=x,attention_mask=torch.ones(1,T,dtype=torch.bfloat16),encoder_text_hidden_states=d['h']*drop[0],text_attention_mask=d['m'],speaker_embeds=spk,lyric_token_idx=d['l']*drop[1],lyric_mask=torch.ones_like(d['l'])*drop[1],timestep=s.timesteps[k:k+1].bfloat16()).sample
    return ((v.float()*-sg+x.float()-z.float())**2).mean()
held=[d for d in D if d['held']]; use=[d for d in D if not d['held']]; g=torch.Generator().manual_seed(1); probe=[(d,int(k),torch.randn(d['z'].shape,generator=g,dtype=torch.float32).bfloat16()) for d in held for k in(150,400,600,800)]; seen=[(d,int(k),torch.randn(d['z'].shape,generator=g,dtype=torch.float32).bfloat16()) for d in use[::6] for k in(150,400,600,800)]
def check(tag):
    net.eval()
    with torch.no_grad(): a,b=(np.mean([float(loss(*q)) for q in Q]) for Q in(probe,seen))
    print(f'== {tag} held {a:.4f} seen {b:.4f}',flush=True); net.train()
def save(k): os.makedirs(f'{OUT}/{k}',exist_ok=True); net.save_lora_adapter(f'{OUT}/{k}',adapter_name='jingle')
t=time.time(); check(0); print('check',round(time.time()-t),'s',flush=True); t=time.time(); order=[]; run=[]
for k in range(1,steps+1):
    if not order: order=list(rng.permutation(len(use)))
    d=use[order.pop()]; i=min(999,int(torch.sigmoid(torch.randn(1))*1000)); l=loss(d,i,torch.randn(d['z'].shape).bfloat16(),(int(rng.random()>.15),int(rng.random()>.15))); l.backward(); run.append(float(l))
    if k%2==0 or k==steps: torch.nn.utils.clip_grad_norm_(P,1.); o.step(); o.zero_grad(set_to_none=True)
    sc.step()
    if k%20==0: print(k,'loss %.4f'%np.mean(run[-20:]),'%.1f s a step'%((time.time()-t)/k),flush=True)
    if k%100==0: check(k); save(k)
save('last')
