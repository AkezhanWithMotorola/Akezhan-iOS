"""Trains mixingbyakezhan, the AutoMix model of AkeHook.

python train.py PAIRS.npz MINIDJ_DIR KEY.json PHRASES.json OUT.json [--extra FOLDER]

It starts from the weights of johaness14/AI_MiniDJ (MIT) and learns from real DJ sets (djmix/transitions):
  * fits:   would a DJ put these two tracks side by side? (real neighbours against random pairs)
  * length: how many beats does the overlap last? (8, 16, 32 or 64 and more)
KEY.json comes from key.py, PHRASES.json from phrases.py; they are put into OUT.json as they are, and what they are checked by goes to check.json beside this script. FOLDER may hold styles.json (how the faders move) and *.csv of your own: bpm_prev,bpm_next,len_prev,len_next,beats — one transition per line, lengths in seconds.
"""
import argparse, copy, csv, glob, json, os, pickle
import numpy as np
import torch
from torch import nn
from torch.nn import functional as F

LENGTHS = [8, 16, 32, 64]


class Safe(pickle.Unpickler):
    """The scaler is a pickle from the net: only numbers may come out of it."""
    class Scaler:
        pass

    def find_class(self, module, name):
        if (module, name) == ("sklearn.preprocessing._data", "StandardScaler"):
            return Safe.Scaler
        if module in ("numpy.core.multiarray", "numpy._core.multiarray") and name in ("scalar", "_reconstruct") or (module, name) in (("numpy", "dtype"), ("numpy", "ndarray")):
            return getattr(np._core.multiarray if "multiarray" in module else np, name)
        raise pickle.UnpicklingError(f"{module}.{name}")


def inputs(x):
    """x: bpm_prev, bpm_next, len_prev, len_next. The app computes exactly the same seven numbers."""
    a, b, la, lb = x.T
    r = np.log2(b / a)
    # A track at 70 beats goes with one at 140.
    off = r - np.round(r)
    return np.stack([(np.log2(a) - 6.9) * 3, (np.log2(b) - 6.9) * 3, np.clip(np.abs(off) * 30, 0, 6), np.clip(off * 30, -6, 6), np.abs(np.round(r)),
                     np.log2(np.clip(la, 30, 1200) / 240), np.log2(np.clip(lb, 30, 1200) / 240)], 1).astype(np.float32)


class Net(nn.Module):
    """The body of MiniDJ with one more output layer."""
    def __init__(self, minidj=None):
        super().__init__()
        self.a, self.b, self.c = nn.Linear(7, 64), nn.Linear(64, 32), nn.Linear(32, 16)
        self.fits, self.length = nn.Linear(16, 1), nn.Linear(16, len(LENGTHS))
        if minidj is not None:
            for mine, n in ((self.a, 0), (self.b, 3), (self.c, 5), (self.fits, 7)):
                mine.load_state_dict({"weight": minidj[f"network.{n}.weight"], "bias": minidj[f"network.{n}.bias"]})
            with torch.no_grad():
                # The first two inputs are the tempos as there; the others mean something else here.
                self.a.weight[:, 2:] = nn.Linear(7, 64).weight[:, 2:]

    def forward(self, x, drop=0.):
        h = F.dropout(F.relu(self.a(x)), drop, self.training)
        h = F.relu(self.c(F.relu(self.b(h))))
        return self.fits(h)[:, 0], self.length(h)


def auc(score, y):
    order = np.argsort(score, kind="stable"); s = score[order]
    rank = np.empty(len(s)); rank[order] = np.arange(1, len(s) + 1)
    _, inverse, count = np.unique(score, return_inverse=True, return_counts=True)
    rank = (np.bincount(inverse, rank) / count)[inverse]
    p = y.sum(); return (rank[y == 1].sum() - p * (p + 1) / 2) / (p * (len(y) - p))


def negatives(x, rng):
    q = rng.permutation(len(x)); out = x.copy(); out[:, 1], out[:, 3] = x[q, 1], x[q, 3]; return out


def fit(net, x, target, valid, seed, epochs=30):
    torch.manual_seed(seed); rng = np.random.default_rng(seed)
    optimizer = torch.optim.AdamW(net.parameters(), 2e-3, weight_decay=1e-3)
    schedule = torch.optim.lr_scheduler.CosineAnnealingLR(optimizer, epochs)
    best, kept = 1e9, None
    for _ in range(epochs):
        net.train()
        # The phone hears the tempo with an error of about half a percent.
        noisy = x.copy(); noisy[:, :2] *= np.exp(rng.normal(0, .005, (len(x), 2)))
        both = torch.tensor(np.concatenate([inputs(noisy), inputs(negatives(noisy, rng))]))
        y = torch.cat([torch.ones(len(x)), torch.zeros(len(x))]); t = torch.cat([torch.tensor(target), torch.full((len(x),), -1)])
        for i in torch.randperm(len(both)).split(256):
            f, l = net(both[i], .1)
            loss = F.binary_cross_entropy_with_logits(f, y[i])
            if (t[i] >= 0).any(): loss = loss + .5 * F.cross_entropy(l, t[i], ignore_index=-1)
            optimizer.zero_grad(); loss.backward(); optimizer.step()
        schedule.step(); net.eval()
        with torch.no_grad():
            f, l = net(valid[0]); v = (F.binary_cross_entropy_with_logits(f, valid[1]) + .5 * F.cross_entropy(l, valid[2], ignore_index=-1)).item()
        if v < best: best, kept = v, copy.deepcopy(net.state_dict())
    net.load_state_dict(kept); return net


def classes(beats):
    t = np.clip(np.round(np.log2(np.clip(beats, 1, None))) - 3, 0, 3).astype(np.int64)
    t[(beats < 4) | (beats > 256)] = -1
    return t


def main():
    p = argparse.ArgumentParser(); p.add_argument("pairs"); p.add_argument("minidj"); p.add_argument("key"); p.add_argument("phrases"); p.add_argument("out"); p.add_argument("--extra"); o = p.parse_args()
    d = np.load(o.pairs); x, target = d["x"][:, :4], classes(d["beats"])
    mixes = np.unique(d["mix"]); np.random.default_rng(7).shuffle(mixes)
    # Whole sets are kept aside: neighbours within a set know too much about each other.
    part = {m: 0 if i < .8 * len(mixes) else 1 if i < .9 * len(mixes) else 2 for i, m in enumerate(mixes)}
    part = np.array([part[m] for m in d["mix"]])
    trained = set(d["prev"][part == 0]) | set(d["next"][part == 0])
    unseen = np.array([a not in trained and b not in trained for a, b in zip(d["prev"], d["next"])])
    tx, tt = x[part == 0], target[part == 0]
    if o.extra:
        own = [[float(r[k]) for k in ("bpm_prev", "bpm_next", "len_prev", "len_next", "beats")] for f in sorted(glob.glob(o.extra + "/*.csv")) for r in csv.DictReader(open(f))]
        if own:
            own = np.array(own, np.float32)
            # Your own mixes count for more than a stranger's, but cannot drown the rest.
            mine = own; own = np.repeat(own, min(200, max(1, len(tx) // (10 * len(own)))), 0)
            tx, tt = np.concatenate([tx, own[:, :4]]), np.concatenate([tt, classes(own[:, 4])]); print(len(own), "lines of your own")

    def pack(mask, seed):
        real = x[mask]; n = negatives(real, np.random.default_rng(seed))
        return torch.tensor(np.concatenate([inputs(real), inputs(n)])), torch.cat([torch.ones(len(real)), torch.zeros(len(real))]), torch.cat([torch.tensor(target[mask]), torch.full((len(real),), -1)]), np.concatenate([real, n])

    valid, test, fresh = pack(part == 1, 1), pack(part == 2, 2), pack((part == 2) & unseen, 3)
    minidj = torch.load(o.minidj + "/model_checkpoint.pth", map_location="cpu", weights_only=True)["model_state_dict"]
    scaler = Safe(open(o.minidj + "/scaler.pkl", "rb")).load().__dict__
    prior = np.bincount(tt[tt >= 0], minlength=4) / (tt >= 0).sum()

    def report(name, f, l, s):
        y = s[1].numpy(); t = s[2].numpy(); k = t >= 0; q = l[k]; q = q / q.sum(1, keepdims=True)
        print(f"  {name:28s} fits: AUC {auc(f, y):.3f}   length: right {np.mean(q.argmax(1) == t[k]):.3f}, log loss {-np.log(q[np.arange(k.sum()), t[k]]).mean():.3f}")
        return auc(f, y)

    results = {}
    nets = {}
    for name, start in (("from MiniDJ", minidj), ("from scratch", None)):
        nets[name] = []
        for seed in range(3):
            torch.manual_seed(seed); nets[name].append(fit(Net(start), tx, tt, valid, seed))
    for title, s in (("test sets", test), ("test sets, tracks never seen", fresh)):
        print(title, len(s[1]) // 2, "transitions")
        raw = np.full((len(s[3]), 7), np.nan); raw[:, :2] = s[3][:, :2]
        z = np.nan_to_num((raw - scaler["mean_"]) / scaler["scale_"]).astype(np.float32); h = torch.tensor(z)
        for n in (0, 3, 5, 7):
            h = h @ minidj[f"network.{n}.weight"].T + minidj[f"network.{n}.bias"]; h = F.relu(h) if n < 7 else h
        flat = np.tile(prior, (len(z), 1))
        report("MiniDJ as downloaded", h[:, 0].numpy(), flat, s)
        report("rule: difference of tempo", -inputs(s[3])[:, 2], flat, s)
        for name, group in nets.items():
            for net in group[:3]:
                with torch.no_grad(): f, l = net(s[0])
                results[(title, name)] = results.get((title, name), []) + [report(name, f.numpy(), l.softmax(1).numpy(), s)]
    if o.extra and len(own):
        # What the model says of transitions chosen by hand, with and without having learned from them.
        def expect(net, rows):
            with torch.no_grad(): return 2 ** (net(torch.tensor(inputs(rows[:, :4])))[1].softmax(1).numpy() @ np.log2(LENGTHS))
        x0, t0 = x[part == 0], target[part == 0]
        print("chosen by hand, beats:", mine[:, 4]); torch.manual_seed(0); print("  model without them:", expect(fit(Net(minidj), x0, t0, valid, 0, 12), mine).round(1))
        print("  model with them:   ", expect(nets["from MiniDJ"][0], mine).round(1))
        left = []
        for i in range(len(mine)):
            rest = np.repeat(np.delete(mine, i, 0), len(own) // len(mine), 0); torch.manual_seed(0)
            net = fit(Net(minidj), np.concatenate([x0, rest[:, :4]]), np.concatenate([t0, classes(rest[:, 4])]), valid, 0, 12); left.append(expect(net, mine[i:i + 1])[0])
        print("  each one hidden:   ", np.round(left, 1))
    # The choice is made on the validation sets, never on the test ones.
    def loss(net):
        with torch.no_grad(): f, l = net(valid[0]); return (F.binary_cross_entropy_with_logits(f, valid[1]) + .5 * F.cross_entropy(l, valid[2], ignore_index=-1)).item()
    for name in nets: print("validation loss", name, [round(loss(n), 4) for n in nets[name]])
    net = min(nets["from MiniDJ"], key=loss)
    layers = [{"w": [[round(v, 5) for v in r] for r in m.weight.tolist()], "b": [round(v, 5) for v in m.bias.tolist()]} for m in (net.a, net.b, net.c, net.fits, net.length)]
    check = x[part == 2][:6]
    key, phrases = json.load(open(o.key)), json.load(open(o.phrases))
    json.dump({"key": key.pop("check"), "phrases": phrases.pop("check")}, open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "check.json"), "w"), separators=(",", ":"))
    with torch.no_grad(): f, l = net(torch.tensor(inputs(check)))
    json.dump({"name": "mixingbyakezhan", "version": 3, "lengths": LENGTHS, "layers": layers, "key": key, "phrases": phrases["phrases"], "style": phrases["style"], "styles": json.load(open((o.extra or "chosen") + "/styles.json")),
               "check": [{"x": [round(float(v), 4) for v in c], "fits": float(a), "length": [float(v) for v in b]} for c, a, b in zip(check, f.sigmoid(), l.softmax(1))]}, open(o.out, "w"), separators=(",", ":"))
    for a, b in ((124, 125), (124, 90), (70, 140), (100, 108), (100, 104)):
        with torch.no_grad(): f, l = net(torch.tensor(inputs(np.array([[a, b, 210, 210]], np.float32))))
        print(a, b, "fits", round(f.sigmoid().item(), 2), "length", l.softmax(1).numpy().round(2)[0])


if __name__ == "__main__":
    main()
