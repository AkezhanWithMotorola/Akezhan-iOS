"""Which of the 262144 words of Gemma 4 E2B the radio needs: those met in Russian, English, Ukrainian, Kazakh, German and Polish texts.
   words.py tokenizer.model kept.npy folder-with-<language>.parquet  [megabytes of each language]"""
import sys, re, numpy as np, sentencepiece, pyarrow.parquet as pq
from multiprocessing import Pool
tok, out, folder = sys.argv[1:4]
# How often a word must be met. Russian and English are what the hosts speak; of the others the common words are enough.
NEED = dict(ru=12, en=70, uk=40, kk=25, de=90, pl=90); MB = dict(ru=60, en=60, uk=25, kk=25, de=25, pl=25)
def count(l):
    sp = sentencepiece.SentencePieceProcessor(model_file=tok); n = np.zeros(sp.vocab_size(), np.int64); left = MB[l] * 1_000_000
    for batch in pq.ParquetFile(f'{folder}/{l}.parquet').iter_batches(256, columns=['text']):
        texts = [t[:6000] for t in batch.column(0).to_pylist()]
        # Songs and hosts also begin with small letters and shout.
        for ids in sp.encode(texts): n += np.bincount(ids, minlength=len(n))
        left -= sum(map(len, texts))
        if left < 0: break
    return l, n
if __name__ == '__main__':
    sp = sentencepiece.SentencePieceProcessor(model_file=tok); size = sp.vocab_size(); keep = np.zeros(size, bool)
    plain = re.compile(r'^[▁\sA-Za-zÀ-ɏЀ-ӿ0-9!-/:-@\[-`{-~«»„“”‘’…—–№°€£·•©®™♪♫×]*$')
    with Pool(4) as p:
        for l, n in p.imap_unordered(count, NEED):
            pieces = n >= NEED[l]; keep |= pieces; print(l, int(pieces.sum()), 'words; share of the text covered', round(n[pieces].sum() / n.sum(), 5), flush=True)
    for i in range(size):
        w = sp.id_to_piece(i)
        if sp.is_byte(i) or sp.is_control(i) or sp.is_unknown(i) or re.fullmatch(r"<.+>", w): keep[i] = True
        elif keep[i] and not plain.match(w): keep[i] = False
        elif len(w.strip('▁')) <= 2 and plain.match(w): keep[i] = True
    print('kept', int(keep.sum()), 'of', size); np.save(out, keep)
