"""360000 words of the dictionary of stresses and how they sound: python pairs.py"""
import g2p,gzip,json,random; K=g2p.K; G=g2p.G(); random.seed(1)
A=json.load(gzip.open(K+'/ruacc/dictionary/accents.json.gz')); Y=json.load(gzip.open(K+'/ruacc/dictionary/yo_words.json.gz')); ws=[w for w in A.values() if w.count('+')==1 or 'ё' in w]; random.shuffle(ws); ws=ws[:360000]
import time; t=time.time(); out=[]
for i in range(0,len(ws),40):
    c=ws[i:i+40]; ps=G.phonemize_accented('. '.join(c))[0].split('. ')
    if len(ps)==len(c): out+=[(a,b.rstrip('.')) for a,b in zip(c,ps)]
json.dump(out,open(K+'/pairs_big.json','w'),ensure_ascii=False); print(len(out),time.time()-t)
for a,b in out[:3]: print(a,b,end=' | ')
