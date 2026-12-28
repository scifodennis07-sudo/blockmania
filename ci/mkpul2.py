#!/usr/bin/env python3
"""Scenario CI 1.99.1 (fix-pulsanti-comandi): click sui PIXEL DISEGNATI dei popup comandi (tutte le varianti), BAN/MUTE/WARN con soli tasti utili, popup ricompense
(livelli: X, frecce pagina, INDIETRO; pass; giornaliera). Rettangoli e slot letti da GnCmdLayout.java. Uso: python3 ci/mkpul2.py -> ci/scenario-pulsanti2.json"""
import json, os, re
HERE = os.path.dirname(os.path.abspath(__file__))
src = open(HERE + "/../src/main/java/it/blockmania/GnCmdLayout.java", encoding="utf8").read()
RECT = {}
for m in re.finditer(r'r\("(\w+)", "(\w+)", (\d+), (\d+), (\d+), (\d+)((?:, \d+)*)\);', src):
    RECT.setdefault(m.group(1), {})[m.group(2)] = ([int(m.group(i)) for i in (3, 4, 5, 6)], [int(s) for s in re.findall(r"\d+", m.group(7))])
def CON(t, wait=0.3): return dict(do="con", text=t, wait=wait)
def SL(s): return dict(do="sleep", s=s)
def SH(n): return dict(do="shot", name=n)
def GR(n): return dict(do="grid", name=n, rows=6)
def S(n, **k): return dict(do="slot", n=n, hover=k.pop("hover", 0.5), after=k.pop("after", 1.5), **k)
def rects(pop): return [r + [sl] for (r, sl) in RECT[pop].values() if sl]
def SR(name, pop): return dict(do="shotrects", name=name, rects=rects(pop))
def P(pop, id_, where="c", **k):
    (x, y, w, h), _ = RECT[pop][id_]
    px = {"c": x + w // 2, "r": x + w - 3, "l": x + 3}[where]
    return dict(do="pxclick", x=px, y=y + h // 2, hover=k.pop("hover", 0.5), after=k.pop("after", 1.4), **k)
def XY(x, y, **k): return dict(do="pxclick", x=x, y=y, hover=k.pop("hover", 0.5), after=k.pop("after", 1.6), **k)
CLR = [CON('tellraw Tester {"text":" "}', 0.04) for _ in range(30)]
def prep(cmd, wait=3.0):
    return [dict(do="closeall"), CON("execute as Tester at @s run tp @s 0.5 -60 8.5 180 12"), SL(1.0)] + CLR + [dict(do="cmd", text=cmd, wait=0.5, open=False), SL(wait)]
def step(name, pre, acts): return dict(name=name, pre=pre, actions=acts, post=[], wait=2)
setup = dict(name="setup", wait=2, noshot=True, actions=[CON(c) for c in (
    "gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "time set 6000", "weather clear", "gamerule sendCommandFeedback false",
    "gamerule logAdminCommands false", "gamerule announceAdvancements false", "gamemode creative Tester", "clear Tester")] + [SL(14)])
steps = [setup]
# testata: la X disegnata (centro x43 y40) e' lo slot 1 della riga alta; la i (x146) lo slot 7
XC6, XC4 = XY(43, 40), XY(43, 58)   # X disegnata: riga slot alta (popup a 6 righe) / seconda riga (popup a 4 righe)
INV = CON("data get entity Tester Inventory", 1.0)
for n in ("warn", "warn0", "warn4"):
    pop = {"warn": "warn", "warn0": "warn_a", "warn4": "warn_r"}[n]
    acts = [SR("f_%s_variante" % n, pop)]
    if n == "warn": acts += [P("warn", "remove", "r"), P("warn", "t1"), SR("f_warn_rimuovi_tacca2", "warn")]
    steps.append(step("sanz_" + n, prep("/bm guitest " + n), acts + [XC6]))
steps.append(step("rw_livelli", prep("/bm ricompense"), [S(9, hover=0.4, after=2.0), SH("g0_livelli"), XY(128, 133), SH("g1_livelli_pagina2"), XY(58, 133), SH("g2_livelli_pagina1"),
    XY(43, 40), SH("g3_x_torna_alla_principale")]))
steps.append(step("rw_pass", prep("/bm ricompense"), [S(50, hover=0.4, after=2.0), SH("g4_pass"), XY(128, 133), SH("g5_pass_avanti"), XY(43, 40), SH("g6_pass_x")]))
steps.append(step("rw_day", prep("/bm ricompense"), [S(41, hover=0.4, after=2.0), SH("g7_giornaliera"), XY(43, 40), SH("g8_giornaliera_x")]))
# popup quantita': nessun limite (72 > 64), PRENDI consegna tutto (verifica sull'inventario nel log)
steps.append(step("qty", prep("/adminmania items list"), [S(47, hover=0.4, after=1.8), S(9, button=3, hover=0.5, after=2.0), SR("h0_qty_inizio", "qty")] +
    [P("qty", "p10", after=0.9) for _ in range(7)] + [SR("h1_qty_71_oltre_64", "qty"), P("qty", "p1", "r"), SH("h2_qty_72"), P("qty", "ok"), SH("h3_prendi_72"), INV]))
steps.append(dict(name="fine", wait=1, noshot=True, pre=[dict(do="closeall")], actions=[]))
json.dump({"player": "Tester", "steps": steps}, open(HERE + "/scenario-pulsanti2.json", "w"), indent=1)
print("passi", len(steps))
