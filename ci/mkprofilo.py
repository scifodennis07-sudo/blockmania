#!/usr/bin/env python3
"""Scenario di verifica profilo utente: pagina 1 e pagina 2 (griglia slot) + hover sui tasti. Uso: python3 ci/mkprofilo.py"""
import json, os
HERE = os.path.dirname(os.path.abspath(__file__))
def CON(t, wait=0.3): return dict(do="con", text=t, wait=wait)
def SL(s): return dict(do="sleep", s=s)
def SH(n): return dict(do="shot", name=n)
def GR(n): return dict(do="grid", name=n, rows=6)
def S(n, **k): return dict(do="slot", n=n, hover=k.pop("hover", 0.5), after=k.pop("after", 1.5), **k)
CLR = [CON('tellraw Tester {"text":" "}', 0.04) for _ in range(30)]
def prep(cmd, wait=3.0):
    return [dict(do="closeall"), CON("execute as Tester at @s run tp @s 0.5 -60 8.5 180 12"), SL(1.0)] + CLR + [dict(do="cmd", text=cmd, wait=0.5, open=False), SL(wait)]
setup = dict(name="setup", wait=2, noshot=True, actions=[CON(c) for c in ("gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "time set 6000", "weather clear",
    "gamerule sendCommandFeedback false", "gamerule logAdminCommands false", "gamerule announceAdvancements false", "gamemode creative Tester")] + [SL(14)])
steps = [setup]
AWAY = dict(do="move", x=1270, y=715, dur=0.3)
def Hv(n, **k): return dict(do="hover", n=n, hover=k.pop("hover", 1.0), **k)
steps.append(dict(name="profilo_apertura", pre=prep("/adminmania userprofile Tester"), actions=[AWAY, SL(0.6), SH("apertura"), GR("apertura")], post=[], wait=2))
steps.append(dict(name="profilo_freccia", pre=[], actions=[S(6, hover=0.4, after=1.8), AWAY, SL(0.6), SH("dopo_freccia_destra"), GR("dopo_freccia_destra"),
                                                          Hv(42, hover=1.2), SH("tip_reset"), Hv(36, hover=1.2), SH("tip_grado"), Hv(46, hover=1.2), SH("tip_rank"), Hv(53, hover=1.2), SH("tip_ranks"),
                                                          S(2, hover=0.4, after=1.8), AWAY, SL(0.6), SH("dopo_freccia_sinistra")], post=[], wait=2))
steps.append(dict(name="staff_apertura", pre=prep("/adminmania staffprofile Tester"), actions=[AWAY, SL(0.6), SH("staff_apertura"),
                                                          S(6, hover=0.4, after=1.8), AWAY, SL(0.6), SH("staff_pagina2")], post=[], wait=2))
json.dump(dict(player="Tester", steps=steps), open(HERE + "/scenario-profilo.json", "w"), indent=1)
