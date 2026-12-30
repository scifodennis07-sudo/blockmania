#!/usr/bin/env python3
"""Scenario fix-regola-221: scelta REGOLA di ban / warn / mute aperta SOPRA il popup sanzioni (come in gioco), piu' la lista diretta."""
import json, os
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
steps = [setup]
for k in ("ban", "warn", "mute"):
    steps.append(dict(name="regola_" + k, pre=prep("/bm guitest " + k), wait=2, post=[],
                      actions=[SH("rg_%s_popup" % k), S(20), SH("rg_%s_aggiungi" % k), S(51, after=2.0), SH("rg_%s_regola" % k), Hv(22), SH("rg_%s_regola_tooltip" % k),
                               S(51), SH("rg_%s_regola_p2" % k)]))
steps.append(dict(name="regola_diretta", pre=prep("/bm guitest regole"), wait=2, post=[], actions=[SH("rg_diretta"), Hv(22), SH("rg_diretta_tooltip")]))
json.dump({"player": "Tester", "steps": steps}, open(HERE + "/scenario-regola.json", "w"), indent=1)
print("passi", len(steps))
