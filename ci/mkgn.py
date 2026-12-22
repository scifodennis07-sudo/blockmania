#!/usr/bin/env python3
"""Genera ci/scenario-gn.json (gui-nuove): scenari a gruppi. Uso: python3 ci/mkgn.py [gruppi...]  (default tutti)
Gruppi: g0 (guitest), mines, rules, items, upg, rw (ricompense/livelli/pass/daily), prof (profilo pag.2 e popup)."""
import json, os, sys
HERE = os.path.dirname(os.path.abspath(__file__))
base = json.load(open(HERE + "/scenario-audit.json"))
setup = [s for s in base["steps"] if s["name"] == "setup"][0]
def CON(t, wait=0.3): return dict(do="con", text=t, wait=wait)
def SL(s): return dict(do="sleep", s=s)
def SH(n): return dict(do="shot", name=n)
def S(n, **k): return dict(do="slot", n=n, hover=k.pop("hover", 0.4), after=k.pop("after", 1.6), **k)
def Hv(n, **k): return dict(do="hover", n=n, hover=k.pop("hover", 0.9), **k)
CLR = [CON('tellraw Tester {"text":" "}', 0.04) for _ in range(30)]
def prep(cmd, wait=3.0):
    return [dict(do="closeall"), CON("execute as Tester at @s run tp @s 0.5 -60 8.5 180 12"), SL(1.0)] + CLR + [dict(do="cmd", text=cmd, wait=0.5, open=False), SL(wait)]
G = {}
G["g0"] = [("g0_guitest", prep("/bm guitest"), [SH("g0_guitest")])]
G["mines"] = [("mines", [CON("bm mine get 8 Tester")] + prep("/mines"), [SH("m1_pag1"), S(6), SH("m1_pag2"), S(6), S(6), SH("m1_pag4")])]
G["rules"] = [("rules", prep("/adminmania rules"), [SH("r1_regole"), S(6, hover=0.4), SH("r1_regole_p2")])]
G["items"] = [("items", prep("/adminmania items list"), [SH("i1_notebloc"), S(6), SH("i1_notebloc_p2"), S(47), SH("i2_stick"), S(49), SH("i3_piuma"), S(51), SH("i4_pannello"), S(53), SH("i5_palla")])]
G["rw"] = [("rw", prep("/bm ricompense"), [SH("w0_main")]),
  ("rw_lv", prep("/bm ricompense"), [S(9, after=2.0), SH("w1_livelli")]),
  ("rw_pass", prep("/bm ricompense"), [S(50, after=2.0), SH("w2_pass")]),
  ("rw_day", prep("/bm ricompense"), [S(41, after=2.0), SH("w3_daily")])]
G["prof"] = [("prof", prep("/adminmania userprofile Tester"), [SH("p0_pag1"), S(6), SH("p1_pag2"), S(47), SH("p2_deposito")]),
  ("prof2", prep("/adminmania userprofile Tester"), [S(6), S(48), SH("p3_chiavi")])]
want = sys.argv[1:] or list(G)
steps = [setup]
for k in want:
    for name, pre, acts in G[k]:
        steps.append(dict(name=name, pre=pre, actions=acts, post=[], wait=2))
json.dump({"player": "Tester", "steps": steps}, open(HERE + "/scenario-gn.json", "w"), indent=1)
print("passi", len(steps))
