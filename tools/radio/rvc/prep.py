import glob; from common import *; torch.set_num_threads(int(sys.argv[2])); E=Ears(); D=[]; h=sys.argv[1]; hp=butter(5,48,'high',fs=40000,output='sos')
for f in sorted(glob.glob(f'{S}rvc/wav/{h}/*.wav')):
    x,r=sf.read(f); assert r==24000; y=resample_poly(x,5,3); y=sosfiltfilt(hp,y); y=y/np.abs(y).max()*.9*.75+.25*y; x16=resample_poly(y,2,5); u,p=E(x16.astype('f4')); n=min(len(u),len(y)//400,900); D.append(dict(u=torch.tensor(u[:n]),f=torch.tensor(p[:n]).float(),y=torch.tensor(y[:n*400]).float(),name=os.path.basename(f)))
torch.save(D,f'{S}rvc/{h}.pt'); v=np.concatenate([d['f'][d['f']>0].numpy() for d in D]); print(len(D),sum(len(d['y']) for d in D)/40000,'s; height from',*np.percentile(v,[5,50,95]).round())
