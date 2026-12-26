"""What espeak-ng says with the rules of kokoro-ru, for text whose stresses are marked: the teacher of speech.onnx. RADIO_WORK is the folder with everything which was downloaded."""
import os,sys,re,types; K=os.environ['RADIO_WORK']+'/ko'; sys.path[:0]=[K+'/pk']; sys.path.append(K)
_s=types.ModuleType('segments'); _s.Tokenizer=_s.Rules=_s.Profile=object; sys.modules['segments']=_s
import espeakng_loader as _l; from phonemizer.backend.espeak.wrapper import EspeakWrapper as _w; _w.set_library(_l.get_library_path()); _w.set_data_path(K+'/espeak-data')
import ru_g2p
from pathlib import Path
class G(ru_g2p.RuG2P):
    def __init__(s):
        from phonemizer.backend.espeak.wrapper import EspeakWrapper; from misaki import espeak as m; import json; EspeakWrapper.set_data_path(K+'/espeak-data'); e=m.EspeakG2P(language='ru'); s._espeak=lambda t:(lambda q:q if isinstance(q,tuple) else (q,None))(e(t)); s.vocab=set(json.load(open(K+'/kokoro-config.json'))['vocab']); s.reduction=True
