"""Asks three large models about a folder of music; phrases.py learns from their answers.

python teach.py beat|cue|clap MUSIC MODELS OUT [--part I/N]

MUSIC holds NAME.RATE.raw: mono, 16 bit. MODELS holds what download.sh teachers brings:
  beat  Beat This! (CPJKU, MIT), as beat_this.onnx of ConceptualMachines/magda-beat-tracker: beats and first beats of bars
  cue   CUE-DETR (ETH DISCO, MIT), disco-eth/cue-detr: where DJs would put their cue points
  clap  CLAP (LAION, Apache 2.0), laion/clap-htsat-unfused: what the music sounds like
"""
import argparse, glob, os
import librosa
import numpy as np
import scipy.signal as ss
import torch


def load(path, rate):
    x = np.fromfile(path, "<i2").astype(np.float32) / 32768; own = int(path.split(".")[-2])
    if own == rate: return x
    g = np.gcd(own, rate); return ss.resample_poly(x, rate // g, own // g).astype(np.float32)


def beat(models):
    import onnxruntime
    options = onnxruntime.SessionOptions(); options.intra_op_num_threads = torch.get_num_threads()
    session = onnxruntime.InferenceSession(models + "/beat/beat_this.onnx", options); name = session.get_inputs()[0].name
    mel = librosa.filters.mel(sr=22050, n_fft=1024, n_mels=128, fmin=30, fmax=11000, htk=False, norm=None)

    def ask(path):
        s = np.abs(librosa.stft(load(path, 22050), n_fft=1024, hop_length=441, window="hann")) / np.sqrt(1024); m = np.log1p(1000 * mel @ s).T.astype(np.float32)
        n = len(m); b = np.full(n, np.nan, np.float32); d = b.copy(); step = 1488
        # Only what the app hears: the first and the last minute.
        for a in [0, step, n - 2 * step, n - step] if n > 4 * step else range(0, n, step):
            left = max(0, 6 - a); c = m[max(0, a - 6):a + step + 6]; c = np.pad(c, ((left, max(0, 1500 - len(c) - left)), (0, 0)))
            p = session.run(None, {name: c[None]}); e = min(step, n - a); b[a:a + e] = p[0][0][6:6 + e]; d[a:a + e] = p[1][0][6:6 + e]
        return dict(beat=b, down=d)
    return ask


def cue(models):
    import json
    from matplotlib import colormaps
    from transformers import DetrConfig, DetrForObjectDetection, TimmBackboneConfig
    config = json.load(open(models + "/cue/config.json"))
    for k in ("backbone", "backbone_kwargs", "use_pretrained_backbone", "use_timm_backbone", "dilation"): config.pop(k, None)
    config["backbone_config"] = TimmBackboneConfig(backbone="resnet50", num_channels=3, out_indices=[1, 2, 3, 4], use_pretrained_backbone=False, features_only=True, freeze_batch_norm_2d=True)
    model, info = DetrForObjectDetection.from_pretrained(models + "/cue", config=DetrConfig(**config), output_loading_info=True); model.eval()
    assert not info["missing_keys"], info["missing_keys"]
    colours = (colormaps["viridis"](np.arange(256))[:, :3] * 255).round().astype(np.uint8)
    mean, std = np.array([.485, .456, .406], np.float32), np.array([.229, .224, .225], np.float32); wide, pad = 355, 266

    def ask(path):
        x = load(path, 22050); s = librosa.power_to_db(librosa.feature.melspectrogram(y=x, sr=22050, n_fft=2048), ref=np.max)[::-1]
        image = colours[np.clip((s - s.min()) / (s.max() - s.min()) * 256, 0, 255).astype(int)]; n = int((image.shape[1] + pad) // (wide * .25)); far = image.shape[1]
        image = np.pad(image, ((0, 0), (pad, wide), (0, 0)), mode="linear_ramp"); at = [l for l in (int(i * wide * .25) for i in range(n)) if l < 2600 or l + wide > far - 2600]
        places, scores = [], []
        for i in range(0, len(at), 16):
            b = np.stack([(image[:, l:l + wide] / 255. - mean) / std for l in at[i:i + 16]]).transpose(0, 3, 1, 2).astype(np.float32)
            with torch.no_grad(): o = model(torch.tensor(b), pixel_mask=torch.ones(len(b), 128, wide, dtype=torch.long))
            places.append((o.pred_boxes[..., 0].numpy() * wide + np.array(at[i:i + 16])[:, None] - pad).ravel()); scores.append(o.logits.softmax(-1)[..., 0].numpy().ravel())
        places, scores = np.concatenate(places), np.concatenate(scores); keep = scores > .02
        return dict(pos=(places[keep] * 512 / 22050).astype(np.float32), score=scores[keep].astype(np.float32))
    return ask


def clap(models):
    from transformers import ClapFeatureExtractor, ClapModel
    model = ClapModel.from_pretrained(models + "/clap").eval(); extract = ClapFeatureExtractor.from_pretrained(models + "/clap")

    def ask(path):
        x = load(path, 48000); at = np.linspace(0, max(0, len(x) - 480000), min(6, max(1, len(x) // 480000))).astype(int)
        with torch.no_grad(): o = model.get_audio_features(**extract([x[a:a + 480000] for a in at], sampling_rate=48000, return_tensors="pt"))
        return dict(e=(o if torch.is_tensor(o) else o.pooler_output).numpy().astype(np.float32))
    return ask


if __name__ == "__main__":
    p = argparse.ArgumentParser(); p.add_argument("teacher", choices=["beat", "cue", "clap"]); p.add_argument("music"); p.add_argument("models"); p.add_argument("out"); p.add_argument("--part", default="0/1"); o = p.parse_args()
    torch.set_num_threads(int(os.environ.get("OMP_NUM_THREADS", "1"))); i, n = map(int, o.part.split("/")); os.makedirs(f"{o.out}/{o.teacher}", exist_ok=True)
    ask = globals()[o.teacher](o.models)
    for path in sorted(glob.glob(o.music + "/*.raw"))[i::n]:
        out = f"{o.out}/{o.teacher}/{os.path.basename(path)[:-4]}.npz"
        if not os.path.exists(out): np.savez(out, **ask(path))
