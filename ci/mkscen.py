#!/usr/bin/env python3
"""Genera ci/scenario-clips.json (clip promozionali dei GUI staff). Uso: mkscen.py [--explore]
--explore aggiunge screenshot con la griglia degli slot dentro le clip (serve a verificare le coordinate; fermano il video 1-2 s)."""
import json, sys, os
EXPLORE = "--explore" in sys.argv
steps = []


def S(n, **k): return dict(do="slot", n=n, **k)
def Hv(n, **k): return dict(do="hover", n=n, **k)
def SL(s): return dict(do="sleep", s=s)
def CMD(t, wait=0.5): return dict(do="cmd", text=t, wait=wait)
def CON(t, wait=0.3): return dict(do="con", text=t, wait=wait)
def KEY(k, wait=0.3): return dict(do="key", key=k, wait=wait)
def G(name, rows=6): return [dict(do="grid", name=name, rows=rows)] if EXPLORE else []
def ANV(text, **k): return dict(do="anvil", text=text, **k)


# aspetto del mondo dietro le GUI + reset del client (nessuna GUI aperta, visuale ferma)
def prep(cmd, wait=3.0):
    return [dict(do="reset"), CON("execute as Tester at @s run tp @s 0.5 -60 8.5 180 12"), SL(1.0), CMD(cmd, 0.5), SL(wait)]


def clip(name, pre, actions, post=None, wait=2):
    steps.append(dict(name=name, clip=True, pre=pre, actions=actions, post=post or [], wait=wait))


# ---- impostazioni mondo (console del server: niente rumore nella chat del client)
steps.append(dict(name="setup", wait=2, noshot=True, actions=[
    CON("gamerule doDaylightCycle false"), CON("gamerule doWeatherCycle false"), CON("time set 6000"), CON("weather clear"),
    CON("gamerule sendCommandFeedback false"), CON("gamerule logAdminCommands false"), CON("gamerule announceAdvancements false"),
    CON("gamemode creative Tester"), CON("adminmania economy coin get 2500 DrakoBlu"), CON("adminmania economy blockcoin get 40 DrakoBlu"),
    CON("adminmania economy coin get 900 Zaffiro77"), SL(12)]))

# ---------------------------------------------------------------- 01a ticket lato player
clip("01a_ticket_player", prep("/ticket"), [
    SL(1.5), Hv(49, hover=1.2), Hv(10, hover=1.0), Hv(13, hover=0.9), Hv(16, hover=0.9),
    *G("g01a_main"),
    S(10, after=2.2), *G("g01a_anvil"),
    ANV("Ciao, come si cambia la skin del lanciapalle?", after=3.0), *G("g01a_chat"),
    SL(1.5), Hv(63, hover=1.2), S(63, after=2.0), *G("g01a_confirm"),
    S(29, after=2.5), *G("g01a_stars"),
    Hv(68, hover=0.6), S(70, hover=0.8, after=1.2), Hv(71, hover=0.8), S(71, after=2.0), *G("g01a_rateconf"),
    S(29, after=3.0), *G("g01a_done"),
])

# ---------------------------------------------------------------- 01b ticket lato staff
clip("01b_ticket_staff", prep("/adminmania ticket"), [
    SL(1.5), Hv(11, hover=1.2), Hv(16, hover=1.0), Hv(37, hover=1.0), Hv(41, hover=1.0),
    *G("g01b_main"),
    S(11, after=2.5), *G("g01b_list"),
    Hv(10, hover=1.5), Hv(11, hover=1.0), Hv(12, hover=1.0), Hv(10, hover=0.6),
    S(10, shift=True, after=2.2), *G("g01b_takeconf"),
    S(29, after=2.2), *G("g01b_afterTake"),
    S(10, after=2.8), *G("g01b_chat"),
    Hv(66, hover=1.2), Hv(67, hover=1.0), S(67, after=2.5),
    S(81, after=2.2), *G("g01b_anvil"),
    ANV("Ti ho rimesso la palla nell'inventario, controlla pure.", after=3.0), *G("g01b_chat2"),
    SL(1.0), Hv(63, hover=1.0), S(63, after=2.2), *G("g01b_closeconf"),
    S(29, after=3.0), *G("g01b_closed"),
])

# ---------------------------------------------------------------- 02 staffboard (pagine 1 e 2)
clip("02_staffboard", prep("/staffboard"), [
    SL(2.0), Hv(9, hover=1.6), Hv(14, hover=1.3), Hv(23, hover=1.3), Hv(32, hover=1.1), Hv(41, hover=1.1), Hv(50, hover=1.3),
    *G("g02_p1"),
    S(50, after=2.8), *G("g02_online"), Hv(10, hover=1.2), Hv(12, hover=1.0), S(1, after=1.8),
    S(6, after=1.8), *G("g02_p2"), Hv(14, hover=1.2), Hv(23, hover=1.3), Hv(32, hover=1.1), Hv(41, hover=1.3),
    S(41, after=3.0), *G("g02_rank"), S(6, after=2.2), S(6, after=2.2), S(1, after=1.5),
])

# ---------------------------------------------------------------- 02b staffboard pagina admin
clip("02b_staffboard_admin", prep("/staffboard"), [
    SL(1.5), S(6, after=1.6), S(6, after=2.0), *G("g02b_p3"),
    Hv(14, hover=1.2), Hv(23, hover=1.2), Hv(32, hover=1.4), Hv(41, hover=1.2),
    S(32, after=3.2), *G("g02b_andamento"), S(33, after=1.8),
    S(32, button=3, after=3.0), *G("g02b_resoconto"), Hv(10, hover=1.4), S(1, after=1.8),
    S(41, after=2.8), *G("g02b_archivio"), Hv(10, hover=1.4), S(10, after=3.0), *G("g02b_archday"),
    S(1, after=2.0),
])

# ---------------------------------------------------------------- 03 userprofile
clip("03_userprofile", prep("/adminmania userprofile DrakoBlu"), [
    SL(2.2), Hv(9, hover=1.4), Hv(11, hover=1.3), Hv(15, hover=1.2), Hv(20, hover=1.2), Hv(27, hover=1.3), Hv(36, hover=1.2), Hv(45, hover=1.2),
    *G("g03_p1"),
    S(11, button=3, after=2.8), *G("g03_sanchist"), Hv(10, hover=1.4), S(1, after=1.8),
    S(6, after=2.2), *G("g03_p2"), Hv(27, hover=1.2), Hv(36, hover=1.2), Hv(45, hover=1.1), Hv(32, hover=1.1),
    S(36, after=2.5), *G("g03_cron"), SL(1.0),
])

# ---------------------------------------------------------------- 04a sanzioni: AGGIUNGI mute con regola e messaggio
clip("04a_sanzioni_aggiungi", prep("/adminmania userprofile Zaffiro77"), [
    SL(1.8), Hv(11, hover=1.2), S(11, after=2.2), *G("g04a_menu"), Hv(20, hover=1.1), Hv(22, hover=0.9), Hv(24, hover=0.9),
    S(20, after=2.4), *G("g04a_rules"), Hv(10, hover=1.6), Hv(11, hover=1.0), S(10, after=2.2), *G("g04a_ask"),
    S(29, after=2.2), *G("g04a_anvil"),
    ANV("Hai disturbato in chat: e' l'ultimo avviso.", after=2.4), *G("g04a_final"),
    S(29, after=3.0), *G("g04a_done"), Hv(11, hover=1.6),
])

# ---------------------------------------------------------------- 04b sanzioni: RIDUCI il mute di DrakoBlu
clip("04b_sanzioni_riduci", prep("/adminmania userprofile DrakoBlu"), [
    SL(1.8), Hv(11, hover=1.4), S(11, after=2.2), Hv(24, hover=1.2), S(24, after=2.6), *G("g04b_info"),
    S(29, after=2.4), *G("g04b_anvil"),
    ANV("30m", after=2.6), *G("g04b_done"), Hv(11, hover=1.8),
])

# ---------------------------------------------------------------- 05a turni + pausa + bossbar staff
clip("05a_turni", prep("/staffboard"), [
    SL(1.5), S(6, after=1.8), Hv(23, hover=1.2), S(23, after=2.8), *G("g05_shifts"),
    Hv(16, hover=1.0), S(16, after=1.8), Hv(35, hover=1.0), S(35, after=2.0), *G("g05_tomorrow"),
    Hv(21, hover=1.2), S(21, after=2.2), *G("g05_booked"),
    Hv(44, hover=1.2), S(44, after=3.0), *G("g05_pause"), SL(3.0),
    Hv(31, hover=1.0), S(31, after=2.2), *G("g05_reason"),
    ANV("pausa caffe", after=2.5), *G("g05_afterpause"),
    KEY("Escape", 1.0), KEY("Escape", 0.5), SL(5.0), *G("g05_bossbar"),
])

# ---------------------------------------------------------------- 05b info turni (7g / 30g / TOT)
clip("05b_info_turni", prep("/adminmania staffprofile Tester"), [
    SL(2.0), *G("g05b_p1"), Hv(11, hover=1.2), Hv(37, hover=1.0), S(6, after=2.0), *G("g05b_p2"), S(6, after=2.4), *G("g05b_p3"),
    Hv(11, hover=1.5), Hv(14, hover=1.3), Hv(20, hover=1.5), Hv(27, hover=1.8), Hv(33, hover=1.5), SL(1.0),
])

# ---------------------------------------------------------------- 06 tutorial staff
clip("06_tutorial_staff", prep("", 0.5)[:-2] + [SL(1.0)], [
    CMD("/tutorial staff", 0.5), SL(14), *G("g06_a"), SL(8), *G("g06_b"),
    CMD("/staffboard", 0.5), SL(5), *G("g06_board"), KEY("Escape", 0.5), SL(12), *G("g06_c"),
], post=[CMD("/tutorial staff stop", 1.0)])

# ---------------------------------------------------------------- 07 altre funzioni staff
clip("07_altre_funzioni", prep("/adminmania rules"), [
    SL(2.6), *G("g07_rules"), Hv(10, hover=1.3), Hv(11, hover=1.0), S(1, after=1.6),
    CMD("/adminmania task", 0.5), SL(3.0), *G("g07_task"), S(1, after=1.5),
    CMD("/bm items", 0.5), SL(2.8), *G("g07_items"), Hv(20, hover=1.2), Hv(22, hover=1.0), S(1, after=1.0),
    CMD("/staffboard", 0.5), SL(2.0), S(6, after=1.6), S(6, after=1.8), S(23, after=3.0), *G("g07_staffl"), Hv(10, hover=1.4), S(1, after=1.2),
], post=[])

json.dump({"player": "Tester", "steps": steps}, open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "scenario-clips.json"), "w"), indent=1)
print("passi:", len(steps))
