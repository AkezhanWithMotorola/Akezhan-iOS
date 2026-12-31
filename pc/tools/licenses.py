"""Writes the licences of everything which is linked into the program, for whoever gets the program. python3 tools/licenses.py > LICENSES.txt"""
import json, os, subprocess, sys
here = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
target = sys.argv[1] if len(sys.argv) > 1 else "x86_64-pc-windows-gnu"
meta = json.loads(subprocess.run(["cargo", "metadata", "--format-version", "1", "--filter-platform", target], cwd=here, capture_output=True, check=True).stdout)
nodes = {n["id"]: n for n in meta["resolve"]["nodes"]}
packages = {p["id"]: p for p in meta["packages"]}
seen, todo = set(), [meta["resolve"]["root"]]
while todo:
    i = todo.pop()
    if i in seen:
        continue
    seen.add(i)
    todo += [d["pkg"] for d in nodes[i]["deps"] if any(k["kind"] is None for k in d["dep_kinds"])]
seen.discard(meta["resolve"]["root"])
texts = {}
print("AkeHook for the desktop, GPL-3.0-or-later. Its source: https://github.com/AkezhanWithMotorola/Akezhan-iOS/tree/main/pc\n\nIt contains:\n")
print("- miniaudio 0.11.22, public domain or MIT No Attribution, https://miniaud.io\n- Inter, SIL Open Font License 1.1, https://github.com/rsms/inter\n- Phosphor Icons, MIT, https://phosphoricons.com\n- mixingbyakezhan and the voices of the radio: see THIRD_PARTY_NOTICES.md of the project")
for i in sorted(seen, key=lambda i: packages[i]["name"]):
    p = packages[i]
    print(f"- {p['name']} {p['version']}, {p['license'] or p['license_file']}, {p['repository'] or ''}")
    d = os.path.dirname(p["manifest_path"])
    for f in sorted(os.listdir(d)):
        if f.upper().startswith(("LICENSE", "LICENCE", "COPYING", "NOTICE", "COPYRIGHT", "UNLICENSE")) and os.path.isfile(os.path.join(d, f)):
            t = open(os.path.join(d, f), errors="replace").read().strip()
            texts.setdefault(t, []).append(p["name"])
ofl = os.path.join(here, "../app/src/main/assets/licenses/Inter-OFL-1.1.txt")
if os.path.exists(ofl):
    texts.setdefault(open(ofl).read().strip(), []).append("Inter")
for t, names in texts.items():
    print("\n" + "=" * 100 + "\n" + ", ".join(sorted(set(names))) + "\n\n" + t)
