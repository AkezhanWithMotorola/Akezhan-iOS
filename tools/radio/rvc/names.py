"""The name of the station alone, sung without any music, in all twelve keys and at two speeds: the phone lays it on the beat and into the key of the song which plays.

python names.py sveta OUT"""
import sys, os, json; from logo import *; import logo as L
L.hall = lambda x, r, *a: np.zeros((2, x.shape[1]))       # the room comes on the phone, the same as for everything else there
BEATS_PER_MINUTE = (104, 139); AT = .25          # when the first note begins
def main(h, out):
    os.makedirs(out, exist_ok=True); s = Singer(h); E = Ears(); G = synth(0); G.load_state_dict({k: v.float() for k, v in torch.load(f'{S}rvc/{h}-G.pth', weights_only=True).items()}); G.eval(); r = 44100
    for root in (0, 2, 4, 6, 8, 10, 1, 3, 5, 7, 9, 11):
        for bpm in BEATS_PER_MINUTE:
            f = f'{out}/name-{root}-{bpm}.wav'
            if os.path.exists(f): continue
            beat = 60 / bpm; n = int((AT + sum(BEATS) * beat + .5) * r); v = L.logo(G, s, E, np.zeros((2, n)), r, AT, beat, root)
            v[:, -r // 5:] *= np.linspace(1, 0, r // 5); sf.write(f, (v / np.abs(v).max() * .9).T, r); print(f, round(n / r, 2), flush=True)
if __name__ == '__main__': main(*sys.argv[1:3])
