#!/usr/bin/env python3
"""Genera gli scenari di verifica del ramo `rilascio` (unione di 4 rami):
 ci/scenario-rilascio.json      GUI (profilo p2, popup, deposito, items, miniere, regole, ricompense, potenziamenti)
 ci/scenario-rilascio-mani.json lanciapalle (mano base, mira, sparo, GUI potenziamenti dal lanciapalle)
Uso: python3 ci/mkpc.py && python3 ci/mkril.py"""
import json, os, copy
HERE = os.path.dirname(os.path.abspath(__file__))
audit = json.load(open(HERE + "/scenario-audit.json"))
pc = json.load(open(HERE + "/scenario-pc.json"))
dep = json.load(open(HERE + "/scenario-deposito.json"))
gn = json.load(open(HERE + "/scenario-gn.json"))
mani = json.load(open(HERE + "/scenario-mani.json"))

def CON(t, wait=0.3): return dict(do="con", text=t, wait=wait)
def SL(s): return dict(do="sleep", s=s)
def SH(n): return dict(do="shot", name=n)
def GR(n): return dict(do="grid", name=n, rows=6)
def S(n, **k): return dict(do="slot", n=n, hover=k.pop("hover", 0.5), after=k.pop("after", 1.5), **k)
def Hv(n, **k): return dict(do="hover", n=n, hover=k.pop("hover", 1.0), **k)
CLR = [CON('tellraw Tester {"text":" "}', 0.04) for _ in range(30)]
def prep(cmd, wait=3.0):
    return [dict(do="closeall"), CON("execute as Tester at @s run tp @s 0.5 -60 8.5 180 12"), SL(1.0)] + CLR + [dict(do="cmd", text=cmd, wait=0.5, open=False), SL(wait)]
def step(name, pre, acts): return dict(name=name, pre=pre, actions=acts, post=[], wait=2)

setup = copy.deepcopy([s for s in audit["steps"] if s["name"] == "setup"][0])
# oggetti per il deposito (shift+click dall'inventario)
setup["actions"] += [CON(c) for c in ("give Tester diamond_sword 1", "give Tester diamond 64", "give Tester emerald 32", "give Tester golden_apple 16",
                                      "give Tester netherite_ingot 12", "give Tester bow 1", "give Tester name_tag 3")] + [SL(3)]
steps = [setup]

# ---- 1. profilo player pagina 2 (8 tasti: miniere, potenziamenti, deposito, chiavi | ricompense, pass, assegni, buoni)
P2 = [("45", 45), ("46", 46), ("47", 47), ("48", 48), ("50", 50), ("51", 51), ("52", 52), ("53", 53)]
acts = [GR("p1_tester_profilo"), S(6, hover=0.4, after=1.8), GR("p2_profilo_pagina2")]
for nm, n in P2: acts += [Hv(n, hover=1.1), SH("p2_tip_slot%s" % nm)]
steps.append(step("prof_tester_p2", prep("/adminmania userprofile Tester"), acts))
acts = [GR("p1_drako_profilo"), S(6, hover=0.4, after=1.8), SH("p2_drako_profilo_pagina2"), Hv(47, hover=1.1), SH("p2_drako_tip_deposito")]
steps.append(step("prof_drako_p2", prep("/adminmania userprofile DrakoBlu"), acts))
# pulsanti della pagina 2: ognuno apre la sua GUI e poi si torna
for nm, n in (("potenz", 46), ("deposito", 47), ("chiavi", 48), ("ricomp", 50), ("pass", 51), ("assegni", 52), ("buoni", 53), ("miniere", 45)):
    steps.append(step("prof_p2_btn_" + nm, prep("/adminmania userprofile Tester"),
                      [S(6, hover=0.4, after=1.6), S(n, hover=0.4, after=2.0), SH("p2btn_" + nm)]))

# ---- 2. popup BAN/MUTE/WARN/regole/comandi/ridotto/quantita' (gui-popup-comandi)
for s in pc["steps"]:
    if s["name"] != "setup": steps.append(copy.deepcopy(s))

# ---- 3. deposito
d = [s for s in dep["steps"] if s["name"] != "setup" and not s["name"].startswith("profilo")]
first = True
for s in d:
    s = copy.deepcopy(s)
    if first:
        s["pre"] = prep("/deposito 1")[:-2] + [dict(do="cmd", text="/deposito", wait=0.5, open=False), SL(3)]
        s.pop("cmd", None); first = False
    steps.append(s)

# ---- 4. /bm items reale + popup quantita' (clic destro sulla prima scheda) + /adminmania items list
steps.append(step("bm_items", prep("/bm items"), [GR("i0_bm_items"), S(9, button=3, hover=0.5, after=1.8), GR("i1_popup_qty"),
                  S(34, hover=0.5, after=1.4), SH("i2_popup_p10")]))
steps.append(step("bm_items_cat", prep("/bm items"), [S(6, hover=0.4, after=1.6), SH("i3_cat2"), S(47, hover=0.4, after=1.6), SH("i4_cat3"),
                  S(49, hover=0.4, after=1.6), SH("i5_cat4"), S(51, hover=0.4, after=1.6), SH("i6_cat5"), S(53, hover=0.4, after=1.6), SH("i7_cat6")]))
for s in gn["steps"]:
    if s["name"] == "items": steps.append(copy.deepcopy(s))

# ---- 5. miniere, regole, task, ticket, ricompense (livelli, pass, giornaliera)
for s in audit["steps"]:
    if s["name"] in ("08_mines", "11_rules", "12_task", "14_ticketp"): steps.append(copy.deepcopy(s))
steps.append(step("mines_tester", prep("/mines"), [GR("m0_mines"), S(6, hover=0.4, after=1.5), SH("m1_mines2")]))
for s in gn["steps"]:
    if s["name"].startswith("rw"): steps.append(copy.deepcopy(s))
steps.append(step("potenz_staff", prep("/adminmania userprofile Tester"), [S(6, hover=0.4, after=1.6), S(46, hover=0.4, after=2.0), GR("up0_potenziamenti_staff"),
                  S(51, hover=0.4, after=1.6), SH("up1_pagina_succ")]))
json.dump({"player": "Tester", "steps": steps}, open(HERE + "/scenario-rilascio.json", "w"), indent=1)
print("A passi", len(steps))

# ---- lanciapalle
ms = [dict(name="setup", wait=2, noshot=True, actions=[CON("gamerule doDaylightCycle false"), CON("time set 6000"), CON("weather clear"),
        CON("gamerule sendCommandFeedback false"), CON("gamemode creative Tester"), SL(2)])]
ms += [copy.deepcopy(s) for s in mani["steps"] if s["name"] in ("spawn", "dai_lanciapalle", "mano_lanciapalle", "munizioni")]
ms.append(dict(name="lp_upgrade_gui", wait=2, gui=True, actions=[dict(do="click", n=1, button=3, gap=0.5), SL(2.0), GR("lp1_upgrade_gui"),
        S(51, hover=0.4, after=1.6), SH("lp2_upgrade_pag2"), S(47, hover=0.4, after=1.6), SH("lp3_upgrade_pag1"), dict(do="key", key="Escape", wait=1.0)]))
ms += [copy.deepcopy(s) for s in mani["steps"] if s["name"] in ("mani_base", "mani_azioni", "mani_fine")]
json.dump({"player": "Tester", "steps": ms}, open(HERE + "/scenario-rilascio-mani.json", "w"), indent=1)
print("B passi", len(ms))
