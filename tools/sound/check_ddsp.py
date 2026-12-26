import sys,json,numpy as np; sys.path.insert(0,'ddspref'); import core, tensorflow as tf
r=np.random.default_rng(1); x=r.uniform(-.5,.5,6000).astype('f4'); t=lambda v:tf.constant(np.asarray(v,'f4'))
out=dict(x=x.round(6).tolist()); x=np.array(out['x'],'f4')
out['sigmoid']=[[v,float(core.exp_sigmoid(t(v)))] for v in(-2.,0.,1.5)]
# ExpDecayReverb._get_ir with this noise, _mask_dry_ir, get_signal without the dry part
n=r.uniform(-1,1,3000).round(6); gain,decay=.3,1.1; ir=core.exp_sigmoid(t(gain))*tf.exp(-(2.+tf.exp(t(decay)))*tf.linspace(0.,1.,3000))*t(n); ir=tf.concat([[0.],ir[1:]],0)
out['noise']=n.tolist(); out['ir']=np.array(ir)[:60].tolist(); wet=core.fft_convolve(t(x)[None],ir[None],padding='same',delay_compensation=0)[0]; out['wet']=np.array(wet)[::97].tolist()
late=np.array(ir).copy(); late[:256]=0; out['late']=np.array(core.fft_convolve(t(x)[None],t(late)[None],padding='same',delay_compensation=0)[0])[::97].tolist()
m=r.uniform(0,1,17).round(4); out['magnitudes']=m.tolist(); out['filter']=np.array(core.frequency_impulse_response(t(m)[None]))[0].tolist()
sr=16000; ph=(.5+.5*np.sin(2*np.pi*1.3*np.arange(6000)/sr)); c,d=15.,10.; most=int(sr/1000*(c+d)); q=ph*d/(c+d)+c/(c+d)
out['delay']=np.array(core.variable_length_delay(audio=t(x)[None],phase=t(q)[None,:,None],max_length=most))[0][::97].tolist()
json.dump(out,open('check_ddsp.json','w'),separators=(',',':')); print({k:np.shape(v) for k,v in out.items()})
