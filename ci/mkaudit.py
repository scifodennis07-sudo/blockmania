#!/usr/bin/env python3
"""Genera ci/scenario-audit.json: stessi percorsi di mkscen.py ma SENZA video, con uno screenshot dopo ogni click di slot
(e dopo gli hover marcati snap=1). Serve a controllare allineamenti/centrature di tutte le GUI. Uso: python3 ci/mkaudit.py"""
import json, os, re
HERE = os.path.dirname(os.path.abspath(__file__))
src = open(HERE + "/mkscen.py", encoding="utf8").read()
# andamento v1.91.2: indietro = slot 38 (pannello accorciato), icone turni = slot 30 / 32 (tooltip)
old = "Hv(20, hover=1.0), Hv(21, hover=0.9), Hv(22, hover=0.9), Hv(23, hover=0.9), Hv(24, hover=0.9), S(47, hover=0.4, after=1.6),"
assert old in src
src = src.replace(old, "Hv(20, hover=1.0, snap=1), Hv(30, hover=1.2, snap=1), Hv(32, hover=1.2, snap=1), S(38, hover=0.4, after=1.6),")

assert '[dict(do="reset"), CON(' in src
src = src.replace('[dict(do="reset"), CON(', '[dict(do="closeall"), CON(')
src = src.replace('os.path.join(os.path.dirname(os.path.abspath(__file__)), "scenario-clips.json")', '"/dev/null"')
# i comandi che aprono GUI senza scurire la zona di controllo non vanno ritentati (il retry scriverebbe dentro la GUI aperta)
src = src.replace('dict(do="cmd", text=cmd, wait=0.5, open=True)', 'dict(do="cmd", text=cmd, wait=0.5, open=not any(w in cmd for w in ("userprofile", "staffprofile", "rules", "adminmania task", "items list")))')
src = re.sub(r'(text="/adminmania (?:task|items list|rules)", wait=0.5), open=True', r'\1, open=False', src)

ns = {"__file__": HERE + "/mkscen.py"}
exec(compile(src, "mkscen", "exec"), ns)
steps = ns["steps"]
n = 0
out = []
for st in steps:
    st = dict(st)
    st.pop("clip", None); st.pop("cursor0", None)
    acts = []
    for a in st.get("actions", []):
        acts.append(a)
        if a.get("do") == "slot" or a.get("snap"):
            n += 1
            acts.append(dict(do="shot", name="a%02d_%s" % (n, st["name"][:14])))
    st["actions"] = acts
    out.append(st)
# GUI extra
def prep(cmd, wait=3.0):
    return ns["prep"](cmd, wait)
extra = [
    ("08_mines", "/mines", [dict(do="shot", name="b01_mines")]),
    ("09_ricompense", "/bm ricompense", [dict(do="shot", name="b02_ricompense")]),
]
for name, cmd, acts in extra:
    out.append(dict(name=name, pre=prep(cmd), actions=acts, post=[], wait=2))
json.dump({"player": "Tester", "steps": out}, open(HERE + "/scenario-audit.json", "w"), indent=1)
print("passi:", len(out), "screenshot:", n)
