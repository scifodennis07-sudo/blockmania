#!/usr/bin/env python3
"""Genera ci/scenario-f.json (agente F, 2.3.0): liste del profilo, assegni, popup senza INDIETRO, confronto con le GUI approvate."""
import json, os, sys
HERE = os.path.dirname(os.path.abspath(__file__))
base = json.load(open(HERE + "/scenario-audit.json"))
setup = [s for s in base["steps"] if s["name"] == "setup"][0]
def CON(t, wait=0.3): return dict(do="con", text=t, wait=wait)
def SL(s): return dict(do="sleep", s=s)
def SH(n): return dict(do="shot", name=n)
def S(n, **k): return dict(do="slot", n=n, hover=k.pop("hover", 0.5), after=k.pop("after", 1.5), **k)
def Hv(n, **k): return dict(do="hover", n=n, hover=k.pop("hover", 1.0), **k)
CLR = [CON('tellraw Tester {"text":" "}', 0.04) for _ in range(30)]
def prep(cmd, wait=3.0):
    return [dict(do="closeall"), CON("execute as Tester at @s run tp @s 0.5 -60 8.5 180 12"), SL(1.0)] + CLR + [dict(do="cmd", text=cmd, wait=0.5, open=False), SL(wait)]
G = [
 ("f_comandi", prep("/bm guitest comandi"), [SH("f9_comandi"), S(19), SH("f9_comandi_give"), S(1), SH("f9_comandi_dopo_x")]),
 ("f_regole", prep("/bm guitest regole"), [SH("fb_regole_approvata")]),
 ("f_ruoli", prep("/bm guitest ruoli"), [SH("fa_ruoli_approvato")]),
 ("f_ban", prep("/bm guitest ban"), [SH("fe_ban"), S(20), SH("fe_ban_aggiungi")]),
 ("f_lista", prep("/bm guitest cronolista"), [SH("f1_lista"), S(7), SH("f1_filtro"), S(42), SH("f1_pag2")]),
 ("f_assegni", prep("/bm guitest assegni"), [SH("f2_assegni"), S(21), SH("f2_assegni_sel")]),
 ("f_cronologia", prep("/bm guitest cronologia"), [SH("f5_cronologia")]),
 ("f_vipinfo", prep("/bm guitest vipinfo"), [SH("f6_vipinfo")]),
]
steps = [setup] + [dict(name=n, pre=p, actions=a, post=[], wait=2) for n, p, a in G]
json.dump({"player": "Tester", "steps": steps}, open(HERE + "/scenario-f.json", "w"), indent=1)
print("passi", len(steps))
