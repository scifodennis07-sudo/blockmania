#!/usr/bin/env python3
"""Scenario agente E: bossbar con sfondo unico, macchinetta, lista oggetti, slot machine. Genera ci/scenario-e.json"""
import json
def SL(s): return dict(do="sleep", s=s)
def CMD(t, wait=0.5): return dict(do="cmd", text=t, wait=wait)
def CON(t, wait=0.3): return dict(do="con", text=t, wait=wait)
def KEY(k, wait=0.3): return dict(do="key", key=k, wait=wait)
def SHOT(n): return dict(do="shot", name=n)
steps = []
steps.append(dict(name="setup", wait=2, noshot=True, actions=[
    CON("gamerule doDaylightCycle false"), CON("gamerule doWeatherCycle false"), CON("time set 6000"), CON("weather clear"),
    CON("gamerule sendCommandFeedback false"), CON("gamerule logAdminCommands false"), CON("gamerule announceAdvancements false"),
    CON("gamemode creative Tester"), CON("clear Tester"), SL(6)]))
def st(name, actions, pre=None):
    steps.append(dict(name=name, pre=pre if pre is not None else [], actions=actions, post=[], wait=1))
tp = lambda yaw, pitch: CON("execute as Tester at @s run tp @s 0.5 -60 0.5 %s %s" % (yaw, pitch), 0.5)
# bossbar: vendita livello 21 (220 blocchi), due livelli, e barra generica
st("b1_vendita", [CMD("/adminmania system bgtest vendita 40 21:220", 1.0), SL(2), SHOT("b1_vendita_21")])
st("b2_vendita_due", [CMD("/adminmania system bgtest vendita 75 3:15 21:220", 1.0), SL(2), SHOT("b2_vendita_3_21")])
st("b3_livello1", [CMD("/adminmania system bgtest vendita 100 1:7", 1.0), SL(2), SHOT("b3_vendita_1")])
st("b4_generica", [CMD("/adminmania system bgtest bar 50 &fciao &7mondo", 1.0), SL(2), SHOT("b4_barra_testo")])
# macchinetta: piazza il negozio e guardalo (icona del clic)
st("m1_macchinetta", [CON("bm shop ammo Tester"), CON("bm shop sell Tester"), KEY("1"), tp(0, 45), SL(1), dict(do="click", n=1, button=3, gap=0.5), SL(1),
                      CON("execute as Tester at @s run tp @s 0.5 -60 -3.5 0 3"), SL(3), SHOT("m1_macchinetta_scritta")])
# lista oggetti: stick, poi un click
st("i1_lista", [CMD("/adminmania items list", 0.5), SL(3), SHOT("i1_lista_aperta")], pre=[dict(do="closeall"), tp(180, 12), SL(1)])
st("i2_stick", [dict(do="slot", n=47, after=1.5), SHOT("i2_stick")], pre=[])
st("i3_piuma", [dict(do="slot", n=49, after=1.5), SHOT("i3_piuma")], pre=[])
st("i4_click", [dict(do="slot", n=9, after=1.2), SL(0.5), SHOT("i4_dopo_click")], pre=[])
# slot machine: assegno coin con valore fisso 473
st("s1_slot", [CON("adminmania items cheque coin 1 Tester 473"), SL(1), KEY("3"), SL(0.5), dict(do="click", n=1, button=3, gap=0.1),
               SL(0.4), SHOT("s1_t04"), SL(0.8), SHOT("s1_t12"), SL(0.8), SHOT("s1_t20"), SL(0.8), SHOT("s1_t28"), SL(0.6), SHOT("s1_t34"), SL(0.8), SHOT("s1_t42"),
               SL(1.0), SHOT("s1_t52"), SL(1.4), SHOT("s1_t66"), SL(1.0), SHOT("s1_fine")], pre=[dict(do="closeall"), tp(180, 5), SL(1)])
json.dump(dict(player="Tester", steps=steps), open("scenario-e.json", "w"), indent=1)
