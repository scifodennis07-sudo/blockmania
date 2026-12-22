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

setup = dict(name="setup", wait=2, noshot=True, actions=[CON(c) for c in ("gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "time set 6000", "weather clear", "gamerule sendCommandFeedback false", "gamerule logAdminCommands false", "gamerule announceAdvancements false", "gamemode creative Tester", "recipe give Tester *")] + [SL(14)])
# oggetti per il deposito (shift+click dall'inventario)
setup["actions"] = setup["actions"][:-1] + [CON(c) for c in ("give Tester diamond_sword 1", "give Tester diamond 64", "give Tester emerald 32", "give Tester golden_apple 16",
                                      "give Tester netherite_ingot 12", "give Tester bow 1", "give Tester name_tag 3")] + [SL(3)]
steps = [setup]
byname = {s["name"]: s for s in pc["steps"]}
# popup comandi: qtyvar/qty per primi (un popup di conferma aperto impedisce di riaprirne altri); ridotto per ultimo + recupero
for n in ("pc_qtyvar", "pc_qty", "pc_ban", "pc_regole", "pc_real", "pc_comandi", "pc_ridotto"):
    steps.append(copy.deepcopy(byname[n]))
steps.append(dict(name="recupero", wait=1, noshot=True, pre=[dict(do="closeall"), dict(do="closeall")], actions=[]))

# profilo player pagina 2 + potenziamenti staff (con titolo/sfondo del config di produzione, vedi server-config.yml)
steps.append(step("prof_tester_p2", prep("/adminmania userprofile Tester"), [S(6, hover=0.4, after=1.8), GR("p2_profilo_pagina2"), Hv(47, hover=1.1), SH("p2_tip_deposito")]))
steps.append(step("potenz_staff", prep("/adminmania userprofile Tester"), [S(6, hover=0.4, after=1.6), S(46, hover=0.4, after=2.0), GR("up0_potenziamenti_staff"),
                  S(51, hover=0.4, after=1.6), SH("up1_pagina_succ")]))
steps.append(step("potenz_staff_livello", prep("/adminmania userprofile Tester"), [S(6, hover=0.4, after=1.6), S(46, hover=0.4, after=2.0), S(20, hover=0.4, after=1.8), GR("up2_popup_livello")]))

# deposito (vault 1 e pagine bloccate)
d = [s for s in dep["steps"] if s["name"] in ("apri_pagina1_vuota", "deposita_shift_click", "pagina3_bloccata", "pagina5_bloccata")]
for i, s in enumerate(d):
    s = copy.deepcopy(s)
    if i == 0:
        s["pre"] = prep("/deposito 1")[:-2] + [dict(do="cmd", text="/deposito", wait=0.5, open=False), SL(3)]
        s.pop("cmd", None)
    steps.append(s)

# /adminmania items list (il vecchio /bm items rimanda li'): popup quantita' reale (note block con frecce varianti, e oggetto normale)
steps.append(step("items_nb_qtyvar", prep("/adminmania items list"), [GR("ir0_items"), S(9, button=3, hover=0.5, after=2.0), GR("ir1_popup_notebloc"),
                  S(43, hover=0.4, after=1.3), SH("ir2_popup_notebloc_freccia"), S(34, hover=0.4, after=1.3), SH("ir3_popup_notebloc_p10")]))
steps.append(step("items_stick_qty", prep("/adminmania items list"), [S(47, hover=0.4, after=1.8), S(9, button=3, hover=0.5, after=2.0), GR("ir4_popup_stick"),
                  S(34, hover=0.4, after=1.3), SH("ir5_popup_stick_p10")]))

# miniere, regole, ricompense (livelli di piu' tipi, pass, giornaliera)
steps.append(step("mines", prep("/mines"), [SH("m0_mines")]))
steps.append(step("rules", prep("/adminmania rules"), [SH("d01_rules")]))
steps.append(step("rw_main", prep("/bm ricompense"), [GR("w0_main")]))
for n in (9, 18, 27, 36, 45, 14, 23, 32):
    steps.append(step("rw_lv_%d" % n, prep("/bm ricompense"), [S(n, hover=0.4, after=2.0), SH("w1_livelli_slot%d" % n), SL(2.5), SH("w1_livelli_slot%d_bis" % n)]))
steps.append(step("rw_pass", prep("/bm ricompense"), [S(50, hover=0.4, after=2.0), SH("w2_pass")]))
steps.append(step("rw_day", prep("/bm ricompense"), [S(41, hover=0.4, after=2.0), SH("w3_daily")]))

# lanciapalle: GUI potenziamenti (tasto sinistro), mano base, mira, sparo
steps.append(dict(name="lp_chiudi", wait=1, noshot=True, pre=[dict(do="closeall")], actions=[]))
steps += [copy.deepcopy(s) for s in mani["steps"] if s["name"] in ("dai_lanciapalle", "mano_lanciapalle", "munizioni")]
steps.append(dict(name="lp_upgrade_gui", wait=2, gui=True, actions=[dict(do="click", n=1, button=1, gap=0.5), SL(2.5), GR("lp1_upgrade_gui"),
        S(51, hover=0.4, after=1.6), SH("lp2_upgrade_pag2"), S(47, hover=0.4, after=1.6), SH("lp3_upgrade_pag1"), dict(do="key", key="Escape", wait=1.0)]))
steps += [copy.deepcopy(s) for s in mani["steps"] if s["name"] in ("mani_base", "mani_azioni", "mani_fine")]
json.dump({"player": "Tester", "steps": steps}, open(HERE + "/scenario-rilascio.json", "w"), indent=1)
print("passi", len(steps))
