#!/usr/bin/env python3
"""Genera ci/scenario-chiavi.json (1.98.3): popup chiavi / assegni / buoni del profilo, DAI, ritiro con /chiavi /buoni /assegni, uso col tasto destro."""
import json, os
HERE = os.path.dirname(os.path.abspath(__file__))
base = json.load(open(HERE + "/scenario-audit.json"))
setup = [s for s in base["steps"] if s["name"] == "setup"][0]
def CON(t, wait=0.4): return dict(do="con", text=t, wait=wait)
def SL(s): return dict(do="sleep", s=s)
def SH(n): return dict(do="shot", name=n)
def S(n, **k): return dict(do="slot", n=n, hover=k.pop("hover", 0.4), after=k.pop("after", 1.6), **k)
def Hv(n, **k): return dict(do="hover", n=n, hover=k.pop("hover", 0.9), **k)
CLR = [CON('tellraw Tester {"text":" "}', 0.04) for _ in range(30)]
def prep(cmd, wait=3.0):
    return [dict(do="closeall"), CON("execute as Tester at @s run tp @s 0.5 -60 8.5 180 12"), SL(1.0)] + CLR + [dict(do="cmd", text=cmd, wait=0.5, open=False), SL(wait)]
SEED = [CON("clear Tester"),
        CON("bm conto chiave comune 5 Tester"), CON("bm conto chiave rara 2 Tester"), CON("bm conto chiave epica 1 Tester"), CON("bm conto chiave mitica 1 Tester"),
        CON("bm conto assegno standardball 2 Tester"), CON("bm conto assegno coin 3 Tester"), CON("bm conto assegno blockcoin 1 Tester"),
        CON("bm conto buono coin100 2 Tester"), CON("bm conto buono vip7 1 Tester"), CON("bm conto buono coin500 1 Tester")]
PROF = "/adminmania userprofile Tester"
steps = [setup,
  dict(name="seed", pre=SEED, actions=[], post=[], wait=1, noshot=True),
  dict(name="chiavi", pre=prep(PROF), actions=[S(6), SH("k0_pagina2"), S(48), SH("k1_popup_chiavi"), Hv(21), SH("k2_tooltip_rara"), S(21), SH("k3_sel_rara"),
        S(42), SH("k4_qty2"), S(50), SH("k5_dai_rara")], post=[], wait=2),
  dict(name="assegni", pre=prep(PROF), actions=[S(6), S(52), SH("a1_popup_assegni"), Hv(23), SH("a2_tooltip_coin"), S(23), S(42), SH("a3_sel_coin"), S(50), SH("a4_dai_coin")], post=[], wait=2),
  dict(name="buoni", pre=prep(PROF), actions=[S(6), S(53), SH("b1_popup_buoni"), Hv(22), SH("b2_tooltip_vip7"), S(22), SH("b3_sel_vip7"), S(50), SH("b4_dai_vip7"), S(20), S(50), SH("b5_dai_coin100")], post=[], wait=2),
  dict(name="uso", pre=[dict(do="closeall"), CON("clear Tester"), CON("bm conto chiave comune 2 Tester"), CON("bm conto buono coin100 1 Tester"), CON("bm conto assegno coin 1 Tester")] + CLR +
        [dict(do="cmd", text="/chiavi ritira comune 2", wait=1.5, open=False), dict(do="cmd", text="/buoni ritira coin100 1", wait=1.5, open=False),
         dict(do="cmd", text="/assegni ritira coin 1", wait=1.5, open=False), SL(1.0)],
        actions=[SH("u0_hotbar"), dict(do="key", key="1", wait=0.5), SH("u1_chiave_in_mano"), dict(do="click", n=1, button=3, gap=1.5), SL(1.5), SH("u2_chiave_aperta"),
                 dict(do="key", key="2", wait=0.5), dict(do="click", n=1, button=3, gap=1.5), SL(1.5), SH("u3_buono_incassato"),
                 dict(do="key", key="3", wait=0.5), dict(do="click", n=1, button=3, gap=1.5), SL(5.0), SH("u4_assegno_incassato")], post=[], wait=2),
  dict(name="invalido", pre=[dict(do="closeall")] + CLR + [dict(do="cmd", text="/chiavi ritira comune 99", wait=1.5, open=False), dict(do="cmd", text="/buoni ritira vip7 1", wait=1.5, open=False), SL(1.0)],
        actions=[SH("v0_ritiro_conto")], post=[], wait=2)]
json.dump({"player": "Tester", "steps": steps}, open(HERE + "/scenario-chiavi.json", "w"), indent=1)
print("passi", len(steps))
