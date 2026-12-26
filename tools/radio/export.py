"""The voices of the hosts for the phone: python export.py sveta dima host.onnx; then small.py host.onnx voice.onnx table low"""
import sys,torch,json,types,onnx; import os; K=os.environ['RADIO_WORK']+'/ko'; sys.path.insert(0,K+'/pk')
_k=types.ModuleType('kokoro'); _k.__path__=[K+'/pk/kokoro']; sys.modules['kokoro']=_k
from kokoro.model import KModel
class Hosts(torch.nn.Module):
    """Text and the number of a host in, sound out: the style for every length of a text lies inside, and how much lower a host speaks."""
    def __init__(s,m,table,low):
        super().__init__(); s.m=m; s.register_buffer('table',table); s.register_buffer('low',torch.tensor(low)); old=m.predictor.F0Ntrain
        def height(en,st): f,n=old(en,st); return f*s.now,n
        m.predictor.F0Ntrain=height
    def forward(s,ids,host): s.now=s.low[host].view(1,1); return s.m.forward_with_tokens(ids,s.table[host,ids.shape[1]-3],1.0)[0]
m=KModel(repo_id='x',config=K+'/config.json',model=f'{K}/kokoro-ru-v2-base.pth',disable_complex=True).eval()
t=torch.stack([torch.load(f'{K}/voices/{v}.pt',map_location='cpu',weights_only=True)[:,0] for v in sys.argv[1:3]])
ids=torch.LongTensor([[0,*torch.randint(1,100,(48,)).tolist(),0]]); out=sys.argv[3]
torch.onnx.export(Hosts(m,t,[1.,.9]).eval(),(ids,torch.LongTensor([0])),out,opset_version=17,input_names=['input_ids','host'],output_names=['waveform'],dynamic_axes=dict(input_ids={1:'n'},waveform={0:'t'}),do_constant_folding=True,dynamo=False)
o=onnx.load(out); L=['·']*178
for c,i in json.load(open(K+'/config.json'))['vocab'].items(): L[i]=c
p=o.metadata_props.add(); p.key='letters'; p.value=''.join(L); onnx.save(o,out)
