"""Letters -> one chunk of phonemes per letter, for Russian (espeak as Kokoro learned it) and English (CMUdict said by a Russian host)."""
import sys,gzip,json,random,re,numpy as np,collections,math
import os; K=os.environ['RADIO_WORK']+'/ko'; random.seed(0)
def align(pairs,maxk,rounds,cost0):
    """Each letter takes 0..maxk phonemes in order; probabilities learned by hard EM."""
    P=None
    for rd in range(rounds):
        C=collections.defaultdict(collections.Counter); out=[]
        for w,ps in pairs:
            n,m=len(w),len(ps); best=[[1e9]*(m+1) for _ in range(n+1)]; back=[[0]*(m+1) for _ in range(n+1)]; best[0][0]=0
            for i in range(n):
                for j in range(m+1):
                    b=best[i][j]
                    if b>=1e9: continue
                    for k in range(0,min(maxk,m-j)+1):
                        c=tuple(ps[j:j+k]); q=(P[w[i]].get(c,12.) if P else cost0(w[i],c,i/n,j/max(m,1)))+b
                        if q<best[i+1][j+k]: best[i+1][j+k]=q; back[i+1][j+k]=k
            if best[n][m]>=1e9: out.append(None); continue
            j=m; seq=[]
            for i in range(n,0,-1): k=back[i][j]; seq.append(tuple(ps[j-k:j])); j-=k
            seq.reverse(); out.append(seq)
            for l,c in zip(w,seq): C[l][c]+=1
        P={l:{c:-math.log(n/sum(cs.values())) for c,n in cs.items()} for l,cs in C.items()}
    return out,P
if __name__=='__main__':
    what=sys.argv[1]
    if what=='en':
        import os; sys.path.insert(0,K+'/pk'); import cmudict
        M=dict(AA='ɑ',AE='ɛ',AH='ə',AO='o',AW='ɑu',AY='ɑj',B='b',CH='ʧ',D='d',DH='z',EH='ɛ',ER='ər',EY='ɛj',F='f',G='ɡ',HH='x',IH='i',IY='i',JH='ʤ',K='k',L='l',M='m',N='n',NG='ŋ',OW='ou',OY='oj',P='p',R='r',S='s',SH='ʃ',T='t',TH='s',UH='u',UW='u',V='v',W='w',Y='j',Z='z',ZH='ʒ')
        D=[]
        for w,ps in cmudict.entries():
            if not re.fullmatch("[a-z']+",w) or len(w)>18: continue
            seq=[]
            for p in ps:
                b=re.sub(r'\d','',p); s=p[-1:]; v=M[b]
                if b=='AH' and s in '12': v='ɑ'
                if s=='1' or (s=='2' and False): v='ˈ'+v
                seq.append(v)
            D.append((w,seq))
        print(len(D),D[1000])
        V=set('aeiouy'); isv=lambda c:any(ch in 'ɑɛəoui' for ch in c)
        out,P=align(D,2,6,lambda l,c,a,b:len(c)*.3+(0 if not c else (0 if (l in V)==isv(c[0]) else 3))+abs(a-b)*2+(1.5 if not c else 0)+(len(c)>1)*2)
        R=[(w,[''.join(c) for c in s]) for (w,_),s in zip(D,out) if s]
    else:
        D=json.load(open(K+'/pairs_big.json')); C=[]
        for w,ps in D:
            w2=w.replace('+','').replace('́',''); seq=re.findall('ˈ?[^ˈʲː]ʲ?ː?|ˈ',ps); C.append((w2,seq))
        V=set('аеёиоуыэюя'); isv=lambda c:any(ch in 'ɑaɐəɪiyueoɛ' for ch in c)
        small=C[:40000]; _,P=align(small,2,4,lambda l,c,a,b:len(c)*.3+(0 if not c else (0 if (l in V)==isv(c[-1]) else 3))+abs(a-b)*4+(1.5 if not c else 0)+(len(c)>1)*(0 if l in 'еёюя' else 2))
        def one(w,ps):
            n,m=len(w),len(ps); best=[{0:(0,None)}]
            for i in range(n):
                q=P.get(w[i],{}); d={}
                for j,(b,_) in best[-1].items():
                    for k in range(0,min(2,m-j)+1):
                        c=tuple(ps[j:j+k]); x=b+q.get(c,12.)
                        if j+k not in d or x<d[j+k][0]: d[j+k]=(x,k)
                best.append(d)
            if m not in best[-1]: return None
            j=m; s=[]
            for i in range(n,0,-1): k=best[i][j][1]; s.append(''.join(ps[j-k:j])); j-=k
            return s[::-1]
        R=[(w,s) for w,ps in C if (s:=one(w,ps))]
    cnt=collections.Counter(c for _,s in R for c in s); print(what,len(R),'of',len(D),'chunks',len(cnt),cnt.most_common(12)); 
    for w,s in random.sample(R,6): print(w,s)
    json.dump(R,open(f'{K}/{what}.json','w'),ensure_ascii=False)
