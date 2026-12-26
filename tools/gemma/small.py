"""Makes Gemma 4 E2B small enough for a phone without touching a single weight that the radio uses.
   small.py gemma-4-E2B-it.litertlm kept.npy out.litertlm folder-for-the-parts
Taken out are sight, hearing and the words of other languages: their rows in all word tables are cut away and the words are numbered anew. Words which went are still in the
word list, marked as unused, so that a rare one is cut into smaller words which stayed instead of vanishing."""
import sys, os, shutil, tomllib, pathlib, numpy as np, flatbuffers
from litert_lm_builder import litertlm_builder as L, tflite_schema_py_generated as T
from sentencepiece import sentencepiece_model_pb2 as P
src, kept, out, folder = sys.argv[1:5]
WORDS = 262144; keep = np.load(kept)
# A round number of words suits the graphics processor.
extra = np.where(~keep)[0][: -int(keep.sum()) % 64]; keep[extra] = True
ids = np.where(keep)[0]; N = len(ids)
first = int(np.argmin(keep)); print('words', N, '; the first', first, 'keep their numbers'); assert first > 110
folder = pathlib.Path(folder)
if not folder.exists(): L.LitertLmFileBuilder.unpack(src, str(folder))
plan = tomllib.load(open(folder / 'model.toml', 'rb'))
sections = plan['section'] if 'section' in plan else plan['sections']

def number(v): return N if v == WORDS else v
def cut(model_path, weights_path):
    m = T.ModelT.InitFromObj(T.Model.GetRootAs(bytearray(open(model_path, 'rb').read()), 0)); big = set(); shapes = 0
    for g in m.subgraphs:
        for t in g.tensors:
            if t.shape is None or WORDS not in list(t.shape): continue
            shapes += 1; table = len(t.shape) == 2 and t.shape[0] == WORDS and t.externalBuffer
            t.shape = np.array([number(int(v)) for v in t.shape], np.int32)
            if t.shapeSignature is not None: t.shapeSignature = np.array([number(int(v)) for v in t.shapeSignature], np.int32)
            q = t.quantization
            if q is not None:
                if q.scale is not None and len(q.scale) == WORDS: q.scale = np.asarray(q.scale)[ids]
                if q.zeroPoint is not None and len(q.zeroPoint) == WORDS: q.zeroPoint = np.asarray(q.zeroPoint)[ids]
            if table: big.add(t.externalBuffer)
        for o in g.operators:
            b = o.builtinOptions
            if b is not None and getattr(b, 'newShape', None) is not None: b.newShape = np.array([number(int(v)) for v in b.newShape], np.int32)
    consts = 0
    for b in m.buffers:
        if b.data is not None and 0 < len(b.data) <= 64 and len(b.data) % 4 == 0:
            v = np.frombuffer(np.asarray(b.data, np.uint8).tobytes(), np.int32)
            if (v == WORDS).any(): b.data = np.frombuffer(np.where(v == WORDS, N, v).astype(np.int32).tobytes(), np.uint8); consts += 1
    own = None; groups = [g.name for g in m.externalBufferGroups]
    if weights_path:
        w = np.memmap(weights_path, np.uint8, 'r'); order = sorted(m.externalBuffers, key=lambda b: (b.group, b.offset)); at = {}
        with open(str(weights_path) + '.new', 'wb') as f:
            for b in order:
                table = b.id in big
                # A table which another file holds only gets its new length.
                if table and shared(groups[b.group]): b.offset, b.length = b.offset // WORDS * N, b.length // WORDS * N; continue
                if shared(groups[b.group]): continue
                if b.offset in at: b.offset, b.length = at[b.offset]; continue
                was = b.offset; data = w[b.offset: b.offset + b.length]
                if table: data = data.reshape(WORDS, -1)[ids]
                while f.tell() % 64: f.write(b'\0')
                b.offset = f.tell(); data.tofile(f); b.length = f.tell() - b.offset; at[was] = (b.offset, b.length)
        del w; os.replace(str(weights_path) + '.new', weights_path)
    fb = flatbuffers.Builder(1 << 20); fb.Finish(m.Pack(fb), b'TFL3'); open(model_path, 'wb').write(fb.Output())
    print(os.path.basename(model_path), 'shapes', shapes, 'constants', consts, 'tables', len(big), 'groups', groups, os.path.getsize(model_path) // 1000, 'kB,', os.path.getsize(weights_path) // 1_000_000 if weights_path else 0, 'MB', flush=True)
def shared(name):
    """Groups like "tflite_weights:tf_lite_embedder" lie in the file of another model."""
    return b':' in (name.encode() if isinstance(name, str) else name or b'')
if __name__ == '__main__':
    stay = []
    for x in sections:
        kind = x.get('model_type', '')
        if any(k in kind for k in ('audio', 'vision')): (folder / x['data_path']).unlink(missing_ok=True); continue
        stay.append(x)
    of = lambda kind, t: next((str(folder / x['data_path']) for x in stay if x.get('model_type') == kind and x['section_type'] == t), None)
    for kind in ('embedder', 'per_layer_embedder', 'prefill_decode', 'mtp_drafter'): cut(of(kind, 'TFLiteModel'), of(kind, 'TFLiteWeights'))
    path = folder / next(x['data_path'] for x in stay if x['section_type'] == 'SP_Tokenizer')
    words = P.ModelProto(); words.ParseFromString(path.read_bytes()); old = [P.ModelProto.SentencePiece.FromString(w.SerializeToString()) for w in words.pieces]; kind = P.ModelProto.SentencePiece
    del words.pieces[:]; words.pieces.extend(old[i] for i in ids)
    for i in np.where(~keep)[0]:
        w = old[i]
        if w.type == kind.NORMAL: w.type = kind.UNUSED
        words.pieces.append(w)
    path.write_bytes(words.SerializeToString())
    b = L.LitertLmFileBuilder(); b.add_system_metadata(L.Metadata(key='author', value='The ODML Authors; words of other languages, sight and hearing taken out for AkeHook', dtype=L.DType.STRING))
    for x in stay:
        p, t, k = str(folder / x['data_path']), x['section_type'], x.get('model_type')
        if t == 'LlmMetadata': b.add_llm_metadata(p)
        elif t == 'SP_Tokenizer': b.add_sentencepiece_tokenizer(p)
        elif t == 'TFLiteModel': b.add_tflite_model(p, k, x.get('backend_constraint'), next((m['value'] for m in x.get('additional_metadata', []) if m['key'] == 'prefer_activation_type'), None))
        else: b.add_tflite_weights(p, k)
    with open(out, 'wb') as f: b.build(f)
    print(os.path.getsize(out) // 1_000_000, 'MB')
