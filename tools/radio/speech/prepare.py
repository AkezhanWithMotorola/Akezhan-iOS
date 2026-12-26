"""What speech.onnx learns: where a word is stressed, and how every letter of it is said. python prepare.py"""
import os,sys,json,gzip,time,random,re,zlib,numpy as np
K=os.environ['RADIO_WORK']+'/ko/'; random.seed(0)
RU='абвгдеёжзийклмнопрстуфхцчшщъыьэюя-'; EN="abcdefghijklmnopqrstuvwxyz'"; ID={c:i+1 for i,c in enumerate(RU+EN)}; MAX=24
held=lambda w:zlib.crc32(w[:5].encode())%40==0
def enc(ws):
    a=np.zeros((len(ws),MAX),'i1')
    for i,w in enumerate(ws): a[i,:len(w)]=[ID[c] for c in w]
    return a
import pickle
if os.path.exists(K+'teach.pkl'): W,P,Q,S,T,R,G,GS,GT,E,GH,CH,ok,O,Y,A=pickle.load(open(K+'teach.pkl','rb'))
else:
    # stress: a word as people write it (without the dots of ё), the place of the stress, and whether ё is meant
    A=json.load(gzip.open(K+'ruacc/dictionary/accents.json.gz')); Y=json.load(gzip.open(K+'ruacc/dictionary/yo_words.json.gz')); O=json.load(gzip.open(K+'ruacc/dictionary/omographs.json.gz')); ok=set(RU); yo=set(Y.values()); W=[];P=[];Q=[]
    def add(w,p,q): W.append(w); P.append(p); Q.append(q)
    for w,s in A.items():
        if w in O or len(w)>MAX or not set(w)<=ok or sum(c in 'аеёиоуыэюя' for c in w)<2: continue
        p=s.find('+')
        if 'ё' in w:
            k=w.index('ё'); add(w,k,1)
            if w.count('ё')==1 and w.replace('ё','е') in Y: add(w.replace('ё','е'),k,1)
        elif p>=0 and s.count('+')==1 and w not in Y: add(w,p,0)
    S=enc(W); P=np.array(P); Q=np.array(Q); T=np.array([held(w.replace('ё','е')) for w in W]); print(len(W),'words with a stress,',T.sum(),'kept aside',flush=True)
    # sound
    R=[]; 
    for l in('ru','en'):
        for w,s in json.load(open(f'{K}{l}.json')):
            if len(w)<=MAX and set(w)<=set(ID): R.append((l,w,s))
    import collections; cnt=collections.Counter(c for l,w,s in R for c in s); CH=['']+[c for c,n in cnt.items() if n>=20 and c]; ci={c:i for i,c in enumerate(CH)}; R=[r for r in R if all(c in ci for c in r[2])]
    G=enc([r[1] for r in R]); GS=np.zeros(G.shape,'i1'); GT=np.full(G.shape,-1,'i2'); E=np.array([r[0]=='en' for r in R]); GH=np.array([held(r[1]) for r in R])
    D=json.load(open(K+'pairs_big.json')); st={w.replace('+',''):w.find('+') for w,_ in D}
    for i,(l,w,s) in enumerate(R):
        GT[i,:len(s)]=[ci[c] for c in s]
        if l=='ru':
            p=st.get(w,-1); p=w.find('ё') if p<0 else p
            if p>=0: GS[i,p]=1
    print(len(R),'words with sounds,',E.sum(),'English;',len(CH),'sounds of a letter',flush=True)
    pickle.dump((W,P,Q,S,T,R,G,GS,GT,E,GH,CH,ok,O,Y,A),open(K+'teach.pkl','wb'))
if __name__=='__main__': np.savez(K+'teach.npz',P=P,Q=Q,S=S,T=T,G=G,GS=GS,GT=GT,E=E,GH=GH,CH=np.array(CH))
