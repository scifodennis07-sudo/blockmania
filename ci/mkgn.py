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
G["items"] = [("items", prep("/adminmania items list"), [SH("i1_items")])]
want = sys.argv[1:] or list(G)
steps = [setup]
for k in want:
    for name, pre, acts in G[k]:
        steps.append(dict(name=name, pre=pre, actions=acts, post=[], wait=2))
json.dump({"player": "Tester", "steps": steps}, open(HERE + "/scenario-gn.json", "w"), indent=1)
print("passi", len(steps))
