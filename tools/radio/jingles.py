"""Jingles by ACE-Step on the processor: python jingles.py <ACE-Step repository> <its weights> <out> <seeds, 1,2,3> [<what lora.py made> [how much of it, 1.0]]"""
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
if len(sys.argv) > 5:
    from peft import LoraConfig; from peft.tuners.lora import LoraLayer; from safetensors.torch import load_file
    net = p.ace_step_transformer; net.add_adapter(LoraConfig(r=32, lora_alpha=32, target_modules=['linear_q', 'linear_k', 'linear_v', 'to_q', 'to_k', 'to_v', 'to_out.0']), adapter_name='jingle'); own = dict(net.named_parameters())
    for k, v in load_file(sys.argv[5] + '/pytorch_lora_weights.safetensors').items():
        q = own[k.removeprefix('transformer.').replace('.lora_A.weight', '.lora_A.jingle.weight').replace('.lora_B.weight', '.lora_B.jingle.weight')]; q.data.copy_(v.to(q.dtype))
    # Into the weights themselves, which is as quick as before.
    for m in net.modules():
        if isinstance(m, LoraLayer): m.scaling['jingle'] *= float((sys.argv + ['1'])[6]); m.merge()
os.makedirs(out, exist_ok=True)
# "taught" ones were made with what lora.py learned, the others without.
for job in json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'jingles.json'))):
    if job.get('taught', False) != (len(sys.argv) > 5): continue
    for seed in job.get('seeds', seeds):
        path = f"{out}/{job['name']}-{seed}.wav"
        if os.path.exists(path): continue
        t = time.time()
        p(audio_duration=job['len'], prompt=job['prompt'], lyrics=job.get('lyrics', '[instrumental]'), infer_step=job.get('steps', 27), guidance_scale=job.get('cfg', 15.0), manual_seeds=[seed], save_path=path)
        print(path, round(time.time() - t), 's', flush=True)
