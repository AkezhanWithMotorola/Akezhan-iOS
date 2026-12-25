"""Phrases of the station in the voices of the two hosts, by ESpeech, a Russian F5-TTS:

python words.py <espeech_tts_rlv2.pt> <vocab.txt> <folder of vocos-mel-24khz> <references> <out> <seeds, 1,2>

The references are ALIYA.wav and TIMUR.wav, 24 kHz: the sentences of REF, said by voice.onnx, so that a host keeps the voice. Needs f5-tts and vocos."""
import sys, os, numpy as np, torch, soundfile as sf
from f5_tts.model.cfm import CFM
from f5_tts.model.backbones.dit import DiT
from vocos import Vocos

WORDS = {
    'ALIYA': ["Ты слушаешь Р+адио Акеж+ана. Здесь только твоя м+узыка.", "Оставайся с нами. Дальше будет ещё лучше.", "Сделай погр+омче. Сейч+ас ст+анет интер+есно!", "Один трек перетекает в другой. Так и задумано.", "Р+адио Акеж+ана. Играет то, что любишь ты.", "Это Алия. И у нас снова хорошая музыка.", "Никаких пауз. Просто закрой глаза и слушай."],
    'TIMUR': ["Р+адио Акеж+ана. Меньше слов, больше музыки.", "Тимур в эфире. Держим темп!", "Не переключай. Дальше будет жарко!", "Это Р+адио Акеж+ана. Твоя личная волна.", "Без рекламы и без остановок. Поехали дальше!", "Хорошая музыка не заканчивается. Она просто меняет ритм.", "Эту песню можно слушать бесконечно. Но следующая не хуже."]}
REF = {'ALIYA': (0, "Привет, меня зовут Алия. Сегодня отличный день, чтобы послушать хорошую музыку и никуда не торопиться."),'TIMUR': (1, "Привет, меня зовут Тимур. Сегодня отличный день, чтобы послушать хорошую музыку и никуда не торопиться.")}


def main(weights, letters, vocoder, references, out, seeds):
    vocab = {l[:-1]: i for i, l in enumerate(open(letters, encoding='utf-8'))}
    net = CFM(transformer=DiT(dim=1024, depth=22, heads=16, ff_mult=2, text_dim=512, conv_layers=4, text_num_embeds=len(vocab), mel_dim=100), vocab_char_map=vocab, odeint_kwargs=dict(method='euler'),
              mel_spec_kwargs=dict(n_fft=1024, hop_length=256, win_length=1024, n_mel_channels=100, target_sample_rate=24000, mel_spec_type='vocos'))
    state = torch.load(weights, map_location='cpu', weights_only=True, mmap=True); state = state.get('ema_model_state_dict', state)
    net.load_state_dict({k.replace('ema_model.', ''): v.float() for k, v in state.items() if k not in ('initted', 'step', 'update') and 'mel_spec' not in k}, strict=False); net.eval()
    voc = Vocos.from_hparams(vocoder + '/config.yaml'); voc.load_state_dict(torch.load(vocoder + '/pytorch_model.bin', weights_only=True), strict=False); voc.eval(); os.makedirs(out, exist_ok=True)
    for host, (_, text) in REF.items():
        w = sf.read(f'{references}/{host}.wav')[0]; w = w / np.sqrt((w ** 2).mean()) * .1; n = len(w) // 256; mel = net.mel_spec(torch.tensor(w, dtype=torch.float32)[None]).permute(0, 2, 1)
        for i, words in enumerate(WORDS[host]):
            for seed in seeds:
                length = n + int(n / len((text + ' ').encode()) * len(words.encode()) * 1.08)
                with torch.inference_mode(), torch.autocast('cpu', torch.bfloat16):
                    mels, _ = net.sample(cond=mel, text=[list(text + ' ' + words)], duration=length, steps=16, cfg_strength=2.0, sway_sampling_coef=-1.0, seed=seed)
                with torch.inference_mode(): sf.write(f'{out}/{host}-{i}-{seed}.wav', voc.decode(mels[:, n:].float().permute(0, 2, 1))[0].numpy(), 24000)


if __name__ == '__main__': main(*sys.argv[1:6], [int(x) for x in sys.argv[6].split(',')])
