"""What the network says wrong of the known words, as a sorted list; and the network for the phone. python lists.py OUT_DIR"""
import os,sys,json,gzip,re,torch,numpy as np; sys.argv=[sys.argv[0],'0','4']+sys.argv[1:]; from teach import *; import pickle,zlib; W,P,Q,S,T,R,G,GS,GT,E,GH,_c,ok,O,Y,A=pickle.load(open(K+"teach.pkl","rb")); del W,S,R,G,GS,GT
def enc(ws):
    a=np.zeros((len(ws),MAX),"i1")
    for i,w in enumerate(ws): a[i,:len(w)]=[ID[c] for c in w]
    return a
import g2p; from wordfreq import top_n_list
out=sys.argv[3]; c=torch.load(K+'udarenie.pt',weights_only=False); net=Net(); net.load_state_dict(c['net']); net.eval(); G2=g2p.G(); VO='аеёиоуыэюя'
def run(ws,ks,head):
    r=[]
    for a in range(0,len(ws),2000):
        w=ws[a:a+2000]; n=max(len(x) for x in w); x=torch.tensor(enc(w)[:,:n].astype('i8')); k=torch.zeros_like(x)
        for i,p in enumerate(ks[a:a+2000] if ks else []):
            if p is not None and p>=0: k[i,p]=1
        with torch.no_grad(): r+=list(net(x,k)[head].numpy())
    return r
def accent(ws):
    res=[]
    for w,h in zip(ws,run(ws,None,0)):
        best=max(((h[i,y],i,y) for i in range(len(w)) if w[i] in VO for y in((0,1) if w[i] in 'её' else (0,)))); res.append((best[1],best[2]))
    return res
put=lambda w,p,y: w[:p]+'+'+('ё' if y else w[p])+w[p+1:]
def sound(marked):
    ws=[m.replace('+','') for m in marked]; return [''.join(CH[j] for j in h[:len(w)].argmax(-1)) for w,h in zip(ws,run(ws,[m.find('+') for m in marked],1))]
E_={}   # word -> value
# 1. stresses: the words which people use, right by the dictionary, by hand where a word has two of them
hand={w.replace('+','').replace('ё','е'):w for w in open(os.path.dirname(os.path.abspath(__file__))+'/../stress.txt').read().split()}; hand|={'акежана':'акеж+ана','акежан':'акеж+ан','алматы':'алмат+ы','автомикс':'автом+икс','ремикс':'р+емикс','плейлист':'плейл+ист','сеулхан':'сеулх+ан'}
top=[w for w in top_n_list('ru',300000) if set(w)<=ok and 1<len(w)<=MAX]; omo=[w for w in top if w in O][:900]; want={}
for w in top:
    if sum(c in VO for c in w)<2 or 'ё' in w: continue
    if w in hand: s=hand[w]
    elif w in Y and w not in O: s=Y[w]; s=s.replace('ё','+ё',1) if '+' not in s else s
    elif w in O: s=O[w][0] if w in omo else None
    else: s=A.get(w)
    if s and s.count('+')==1 and s.find('+')<len(s)-1 and s[s.find('+')+1] in VO and len(s)==len(w)+1: want[w]=s
for w in hand: want.setdefault(w,hand[w])
W_=list(want); wrong=0
for w,(p,y) in zip(W_,accent(W_)):
    if put(w,p,y)!=want[w]: q=want[w].find('+'); E_[w]=str(q)+('ё' if want[w][q+1]=='ё' and w[q]!='ё' else ''); wrong+=1
print('stresses',len(W_),'wrong',wrong,flush=True)
# 2. sounds of the same words, espeak with the rules of kokoro-ru says how
def truth(ws):
    r=[]
    for i in range(0,len(ws),40):
        c=ws[i:i+40]; p=G2.phonemize_accented('. '.join(c))[0].split('. ')
        r+= [x.rstrip('.') for x in p] if len(p)==len(c) else [G2.phonemize_accented(x)[0] for x in c]
    return r
mono=[w for w in top if sum(c in VO for c in w)==1]; M=[want[w] for w in W_[:200000]]+[re.sub(f'[{VO}]',r'+\g<0>',w) for w in mono]; T=truth(M); bad=0
for m,a,b in zip(M,sound(M),T):
    if a!=b and '+' in m: E_['='+m]=b; bad+=1
print('sounds',len(M),'wrong',bad,flush=True)
# 3. short words which lean on others, as espeak says them without a mark
F='и а но да ни не бы ли же то что как в к с о у на за по до от из об со ко во без для при про над под изо ото обо надо перед через чтоб если или либо я ты он мы вы их ей ему мне нам вам им нас вас мой твой свой наш ваш кто чем там тут так вот уж все всё тот та те ту'.split()
for w in F: E_['='+w]=G2.phonemize_accented(w+' м+ама')[0].split(' ')[0]   # alone they would be stressed
E_['=в']='v'
# the name of the station: the first letter is clear, or it is lost behind the o of "радио"
E_|={'=р+адио':'rˈɑdʲijo','=акеж+ана':'ˈɑkʲeʒˈɑnə','=акеж+ан':'ˈɑkʲeʒˈɑn'}
# 4. English
P={w:''.join(s) for w,s in json.load(open(K+'en.json'))[::-1]}; seen=set(top_n_list('en',80000)); ew=[w for w in P if len(w)<=MAX]; bad=0; n=0; t60=0; e60=0
for w,a in zip(ew,sound(ew)):
    n+=1; t60+=w in seen
    if a!=P[w]: bad+=1; e60+=w in seen; E_[w]=P[w]
print('English',n,'wrong',bad,'; of the used ones',t60,'wrong',e60)
for l in open(os.path.dirname(os.path.abspath(__file__))+'/../names.txt',encoding='utf-8'):   # names as a Russian host says them
    w,t=l.strip().split(' ',1); E_[w]=G2.phonemize_accented(t)[0].strip()
E_['the']='zɛ'
L=sorted((k.encode(),v) for k,v in E_.items() if v); open(out+'/words.txt','wb').write(b'\n'.join(k+b'\t'+v.encode() for k,v in L)); import os; d=open(out+'/words.txt','rb').read(); print(len(L),'lines',len(d)/1e6,'MB, packed',len(gzip.compress(d,9))/1e6)
# the network for the phone
class Out(torch.nn.Module):
    def __init__(s): super().__init__(); s.n=net
    def forward(s,x,k): a,t=s.n(x,k); return a,t
x=torch.tensor(enc(['привет','hello'])[:,:9].astype('i8')); torch.onnx.export(Out().eval(),(x,x*0),out+'/speech.onnx',opset_version=17,input_names=['letters','stress_in'],output_names=['stress','sound'],dynamic_axes=dict(letters={0:'n',1:'t'},stress_in={0:'n',1:'t'},stress={0:'n',1:'t'},sound={0:'n',1:'t'}),dynamo=False)
import onnx; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__))+'/..'); from small import small; small(out+'/speech.onnx',out+'/speech.onnx'); m=onnx.load(out+'/speech.onnx'); q=m.metadata_props.add(); q.key='sounds'; q.value='|'.join(CH); onnx.save(m,out+'/speech.onnx'); print(os.path.getsize(out+'/speech.onnx')/1e6,'MB; letters',RU+EN)
