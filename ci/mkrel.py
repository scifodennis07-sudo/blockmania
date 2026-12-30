#!/usr/bin/env python3
"""Genera ci/scenario-rel.json (rilascio 2.1.0): toast con testo italiano, popup assegni 7 celle con +-, profilo grado non VIP, conferma 2 righe."""
import json, os
HERE = os.path.dirname(os.path.abspath(__file__))
base = json.load(open(HERE + "/scenario-messaggi.json"))
steps = [s for s in base["steps"] if s["name"] == "setup" or s["name"].startswith("t0")]
def CON(t, wait=0.3): return dict(do="con", text=t, wait=wait)
def SL(s): return dict(do="sleep", s=s)
def SH(n): return dict(do="shot", name=n)
def S(n, **k): return dict(do="slot", n=n, hover=k.pop("hover", 0.5), after=k.pop("after", 1.5), **k)
CLR = [CON('tellraw Tester {"text":" "}', 0.04) for _ in range(30)]
def prep(cmd, wait=3.0):
    return [dict(do="closeall"), CON("execute as Tester at @s run tp @s 0.5 -60 8.5 180 12"), SL(1.0)] + CLR + [dict(do="cmd", text=cmd, wait=0.5, open=False), SL(wait)]
def add(name, pre, acts): steps.append(dict(name=name, pre=pre, actions=acts, post=[], wait=2))
add("rel_assegni", prep("/bm guitest assegni"), [SH("rel_assegni_aperto"), S(19), S(43), SH("rel_assegni_p10"), S(42), S(42), SH("rel_assegni_p12")])
add("rel_profilo_nonvip", prep("/bm guitest gradonessuno"), [SH("rel_profilo_grado_nonvip")])
add("rel_profilo_main", prep("/adminmania userprofile Tester"), [SH("rel_profilo_pagina1")])
add("rel_conferma", prep("/bm guitest comandi"), [S(34), SH("rel_comandi_maxa"), S(50), SH("rel_conferma_2righe")])
json.dump({"player": "Tester", "steps": steps}, open(HERE + "/scenario-rel.json", "w"), indent=1)
print("passi", len(steps))
