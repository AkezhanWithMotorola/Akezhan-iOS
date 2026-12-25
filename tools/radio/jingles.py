"""Jingles by ACE-Step on the processor: python jingles.py <ACE-Step repository> <its weights> <out> <seeds, 1,2,3>"""
import sys, time, json, os, torch, torchaudio, soundfile as sf
repo, weights, out, seeds = sys.argv[1], sys.argv[2], sys.argv[3], [int(x) for x in sys.argv[4].split(',')]
sys.path.insert(0, repo)
torchaudio.save = lambda path, wav, sample_rate=48000, **k: sf.write(path, wav.detach().float().cpu().numpy().T, sample_rate)
from acestep.pipeline_ace_step import ACEStepPipeline
p = ACEStepPipeline(checkpoint_dir=weights, dtype='bfloat16'); p.device = torch.device('cpu'); p.dtype = torch.bfloat16
p.load_checkpoint(weights)
# The decoder of the sound needs all digits.
p.music_dcae.float(); decode = p.music_dcae.decode
p.music_dcae.decode = lambda l, **k: decode(l.float(), **k)
os.makedirs(out, exist_ok=True)
for seed in seeds:
    for job in json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'jingles.json'))):
        path = f"{out}/{job['name']}-{seed}.wav"
        if os.path.exists(path): continue
        t = time.time()
        p(audio_duration=job['len'], prompt=job['prompt'], lyrics=job.get('lyrics', '[instrumental]'), infer_step=job.get('steps', 27), guidance_scale=job.get('cfg', 15.0), manual_seeds=[seed], save_path=path)
        print(path, round(time.time() - t), 's', flush=True)
