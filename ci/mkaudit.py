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

# le G() di mkscen diventano screenshot normali
src = re.sub(r'def G\(name, rows=6\): return .*', 'def G(name, rows=6): return [dict(do="shot", name=name)]', src)
src = src.replace('dict(do="cmd", text="/staffboard", wait=0.5, open=True)', 'dict(do="cmd", text="/staffboard", wait=0.5, open=True)')

old2 = "S(10, hover=0.4, after=2.2),\n    Hv(66, hover=1.0)"
assert old2 in src
src = src.replace(old2, "S(10, hover=0.4, after=2.2),\n    S(64, hover=0.4, after=2.0, snap=1), S(19, hover=0.4, after=1.8),\n    Hv(66, hover=1.0)")

# shot pulito dell'ANDAMENTO: mouse fuori dal popup (niente tooltip)
assert '*G("g02b_andamento"),' in src
src = src.replace('*G("g02b_andamento"),', 'dict(do="move", x=1200, y=680, dur=0.3), SL(0.8), *G("g02b_andamento"),')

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
    if st["name"][:2] not in ("06", "07"):
        out.append(st)
# GUI extra
def prep(cmd, wait=3.0):
    return ns["prep"](cmd, wait)
SH = lambda n: dict(do="shot", name=n)
extra = [
    ("08_mines", "/mines", [SH("b01_mines"), ns["S"](6, hover=0.3, after=1.5), SH("b01_mines2")]),
    ("09_ricompense", "/bm ricompense", [SH("b02_ricompense")]),
    ("11_rules", "/adminmania rules", [SH("d01_rules"), ns["Hv"](10, hover=1.0, snap=1)]),
    ("12_task", "/adminmania task", [SH("d02_task"), ns["Hv"](10, hover=1.0, snap=1)]),
    ("13_items", "/adminmania items list", [SH("d03_items")]),
    ("14_ticketp", "/ticket", [SH("d04_ticket_player")]),
]
for name, cmd, acts in extra:
    pr = prep(cmd)
    if "ricompense" in cmd:
        for a in pr:
            if a.get("do") == "cmd": a["open"] = False
    out.append(dict(name=name, pre=pr, actions=acts, post=[], wait=2))
json.dump({"player": "Tester", "steps": out}, open(HERE + "/scenario-audit.json", "w"), indent=1)
print("passi:", len(out), "screenshot:", n)
