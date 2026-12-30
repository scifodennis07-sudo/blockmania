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
 ("f_lista", prep("/bm guitest cronolista"), [SH("f1_lista"), Hv(10), SH("f1_lista_tooltip"), S(7), SH("f1_filtro"), S(42), SH("f1_pag2"), S(38), SH("f1_pag1"), S(1), SH("f1_dopo_x")]),
 ("f_assegni", prep("/bm guitest assegni"), [SH("f2_assegni"), S(21), SH("f2_assegni_sel"), S(37), SH("f2_assegni_m10"), S(1), SH("f2_dopo_x")]),
 ("f_chiavi", prep("/bm guitest chiavi"), [SH("f3_chiavi"), S(20), SH("f3_chiavi_sel")]),
 ("f_buoni", prep("/bm guitest buoni"), [SH("f4_buoni"), S(21), SH("f4_buoni_sel")]),
 ("f_cronologia", prep("/bm guitest cronologia"), [SH("f5_cronologia")]),
 ("f_vipinfo", prep("/bm guitest vipinfo"), [SH("f6_vipinfo")]),
 ("f_rankspec", prep("/bm guitest rankspec"), [SH("f7_rankspec")]),
 ("f_reset", prep("/bm guitest reset"), [SH("f8_reset")]),
 ("f_comandi", prep("/bm guitest comandi"), [SH("f9_comandi"), S(19), SH("f9_comandi_give"), S(1), SH("f9_comandi_dopo_x")]),
 ("f_ruoli", prep("/bm guitest ruoli"), [SH("fa_ruoli_approvato")]),
 ("f_regole", prep("/bm guitest regole"), [SH("fb_regole_approvata")]),
 ("f_qtyvar", prep("/bm guitest qtyvar"), [SH("fc_qtyvar")]),
 ("f_conferma", prep("/bm guitest confermaprofilo"), [SH("fd_conferma")]),
]
steps = [setup] + [dict(name=n, pre=p, actions=a, post=[], wait=2) for n, p, a in G]
json.dump({"player": "Tester", "steps": steps}, open(HERE + "/scenario-f.json", "w"), indent=1)
print("passi", len(steps))
