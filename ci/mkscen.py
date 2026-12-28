#!/usr/bin/env python3
"""Genera ci/scenario-clips.json (clip promozionali dei GUI staff). Uso: mkscen.py [--explore]
--explore aggiunge screenshot con la griglia degli slot dentro le clip (serve a verificare le coordinate; fermano il video 1-2 s)."""
import json, sys, os
EXPLORE = [a for a in sys.argv if a.startswith("--explore")]
EXP_SET = set(EXPLORE[0].split("=")[1].split(",")) if EXPLORE and "=" in EXPLORE[0] else (set() if not EXPLORE else {"*"})
CUR = [""]
steps = []


def S(n, **k): return dict(do="slot", n=n, **k)
def CUR_(c): CUR[0] = c
def Hv(n, **k): return dict(do="hover", n=n, **k)
def SL(s): return dict(do="sleep", s=s)
def CMD(t, wait=0.5): return dict(do="cmd", text=t, wait=wait)
def CON(t, wait=0.3): return dict(do="con", text=t, wait=wait)
def KEY(k, wait=0.3): return dict(do="key", key=k, wait=wait)
def G(name, rows=6): return [dict(do="grid", name=name, rows=rows)] if ("*" in EXP_SET or CUR[0] in EXP_SET) else []
def ANV(text, **k): return dict(do="anvil", text=text, **k)


# aspetto del mondo dietro le GUI + reset del client (nessuna GUI aperta, visuale ferma)
CLR = [CON('tellraw Tester {"text":" "}', 0.04) for _ in range(30)]
def prep(cmd, wait=3.0):
    return [dict(do="reset"), CON("execute as Tester at @s run tp @s 0.5 -60 8.5 180 12"), SL(1.0)] + CLR + [dict(do="cmd", text=cmd, wait=0.5, open=True), SL(wait)]


def clip(name, pre, actions, post=None, wait=2, **kw):
    steps.append(dict(name=name, clip=True, pre=pre, actions=actions, post=post or [], wait=wait, **kw))



# ---- impostazioni mondo (console del server: niente rumore nella chat del client)
steps.append(dict(name="setup", wait=2, noshot=True, actions=[
    CON("gamerule doDaylightCycle false"), CON("gamerule doWeatherCycle false"), CON("time set 6000"), CON("weather clear"),
    CON("gamerule sendCommandFeedback false"), CON("gamerule logAdminCommands false"), CON("gamerule announceAdvancements false"),
    CON("gamemode creative Tester"), CON("recipe give Tester *"), SL(4),
    CON("adminmania economy coin get 2500 DrakoBlu"), CON("adminmania economy blockcoin get 40 DrakoBlu"),
    CON("adminmania economy coin get 900 Zaffiro77"), SL(14)]))

# ---------------------------------------------------------------- 01a ticket lato player
CUR_("01a")
clip("01a_ticket_player", prep("/ticket"), [
    SL(1.0), Hv(49, hover=0.8), Hv(10, hover=0.9), Hv(13, hover=0.7), Hv(16, hover=0.7),
    S(10, hover=0.5, after=1.8),
    ANV("Ciao, come si cambia la skin del lanciapalle?", delay=45, after=2.6),
    SL(1.0), Hv(63, hover=0.8), S(63, hover=0.3, after=1.5),
    S(29, hover=0.5, after=1.8),
    Hv(68, hover=0.4), S(70, hover=0.4, after=0.8), S(71, hover=0.6, after=1.5),
    S(29, hover=0.5, after=2.6),
])

# ---------------------------------------------------------------- 01b ticket lato staff
CUR_("01b")
clip("01b_ticket_staff", prep("/adminmania ticket"), [
    SL(1.0), Hv(11, hover=0.9), Hv(16, hover=0.8), Hv(37, hover=0.8), Hv(41, hover=0.8),
    S(11, hover=0.4, after=2.0),
    Hv(10, hover=1.4), Hv(12, hover=0.9), Hv(10, hover=0.4),
    S(10, shift=True, hover=0.3, after=1.8),
    S(29, hover=0.5, after=1.8),
    S(10, hover=0.4, after=2.2),
    Hv(66, hover=1.0), S(66, hover=0.3, after=2.0),
    S(81, hover=0.6, after=2.0),
    ANV("Si sale di livello finendo le miniere e salendo di grado.", delay=40, after=2.6),
    SL(0.8), Hv(63, hover=0.8), S(63, hover=0.3, after=1.8),
    S(29, hover=0.5, after=2.6),
])

# ---------------------------------------------------------------- 02 staffboard (pagine 1 e 2)
CUR_("02")
clip("02_staffboard", prep("/staffboard"), [
    SL(1.2), Hv(9, hover=1.3), Hv(14, hover=1.0), Hv(23, hover=1.0), Hv(32, hover=0.8), Hv(41, hover=0.8), Hv(50, hover=1.0),
    *G("g02_p1"),
    S(50, hover=0.3, after=2.2), *G("g02_online"), Hv(10, hover=1.0), Hv(12, hover=0.8), S(1, hover=0.4, after=1.4),
    S(6, hover=0.3, after=1.4), *G("g02_p2"), Hv(14, hover=0.9), Hv(23, hover=1.0), Hv(32, hover=0.8), Hv(41, hover=1.0),
    S(41, hover=0.3, after=2.2), *G("g02_rank"), Hv(6, hover=1.0), S(6, button=1, hover=0.3, after=1.8), S(6, hover=0.3, after=1.8), S(1, hover=0.4, after=1.4),
])

# ---------------------------------------------------------------- 02b staffboard pagina admin
CUR_("02b")
clip("02b_staffboard_admin", prep("/staffboard"), [
    SL(1.0), S(6, hover=0.3, after=1.2), S(6, hover=0.3, after=1.5), *G("g02b_p3"),
    Hv(14, hover=0.9), Hv(23, hover=0.9), Hv(32, hover=1.2), Hv(41, hover=0.9),
    S(32, hover=0.3, after=2.2), *G("g02b_andamento"),
    Hv(20, hover=1.0), Hv(21, hover=0.9), Hv(22, hover=0.9), Hv(23, hover=0.9), Hv(24, hover=0.9), S(47, hover=0.4, after=1.6),
    S(32, button=3, hover=0.3, after=2.4), *G("g02b_resoconto"), Hv(10, hover=1.2), Hv(12, hover=0.8), S(1, hover=0.4, after=1.6),
    S(23, hover=0.3, after=2.2), *G("g02b_lista"), Hv(10, hover=1.0), S(1, hover=0.4, after=1.4),
    S(41, hover=0.3, after=2.2), *G("g02b_archivio"), Hv(10, hover=1.0), S(10, hover=0.3, after=2.6), *G("g02b_archday"),
    Hv(14, hover=1.0), S(52, hover=0.4, after=1.8),
])

# ---------------------------------------------------------------- 03 userprofile
CUR_("03")
clip("03_userprofile", prep("/adminmania userprofile DrakoBlu"), [
    SL(1.5), Hv(9, hover=1.2), Hv(11, hover=1.1), Hv(15, hover=1.0), Hv(20, hover=1.0), Hv(27, hover=1.1), Hv(36, hover=0.9), Hv(45, hover=0.9),
    *G("g03_p1"),
    Hv(42, hover=0.9), Hv(43, hover=0.9), Hv(44, hover=0.9),
    S(11, button=3, hover=0.3, after=2.2), *G("g03_sanchist"), Hv(10, hover=1.2), Hv(11, hover=0.9), S(1, hover=0.4, after=1.4),
    S(43, hover=0.3, after=2.0), *G("g03_cron"), Hv(20, hover=0.9), Hv(22, hover=0.9), Hv(24, hover=0.9), S(20, hover=0.3, after=2.0), *G("g03_cron2"),
    Hv(10, hover=1.0), Hv(11, hover=0.9), S(1, hover=0.4, after=1.4),
    S(6, hover=0.3, after=1.8), *G("g03_p2"),
])

# ---------------------------------------------------------------- 04a sanzioni: AGGIUNGI mute con regola e messaggio
CUR_("04a")
clip("04a_sanzioni_aggiungi", prep("/adminmania userprofile Zaffiro77"), [
    SL(1.2), Hv(11, hover=1.0), S(11, hover=0.3, after=1.8), Hv(20, hover=1.0), Hv(22, hover=0.8), Hv(24, hover=0.8),
    S(20, hover=0.3, after=2.0), Hv(10, hover=1.4), Hv(11, hover=0.9), S(10, hover=0.3, after=1.8),
    S(29, hover=0.5, after=1.8),
    ANV("Hai disturbato in chat: e' l'ultimo avviso.", delay=45, after=2.0),
    S(29, hover=0.5, after=2.2), Hv(11, hover=1.4),
])

# ---------------------------------------------------------------- 04b sanzioni: RIDUCI il mute di DrakoBlu
CUR_("04b")
clip("04b_sanzioni_riduci", prep("/adminmania userprofile DrakoBlu"), [
    SL(1.2), Hv(11, hover=1.2), S(11, hover=0.3, after=1.8), Hv(24, hover=1.0), S(24, hover=0.3, after=2.2),
    S(29, hover=0.5, after=1.8),
    ANV("30m", delay=80, after=2.2), Hv(11, hover=1.6),
])

# ---------------------------------------------------------------- 05a turni + pausa + bossbar staff
CUR_("05a")
clip("05a_turni", prep("/staffboard"), [
    SL(1.0), S(6, hover=0.3, after=1.4), Hv(23, hover=1.0), S(23, hover=0.3, after=2.0), *G("g05_shifts"),
    Hv(16, hover=0.9), S(16, hover=0.3, after=1.4), Hv(35, hover=0.9), S(35, hover=0.3, after=1.6), *G("g05_tomorrow"),
    Hv(21, hover=1.0), S(21, hover=0.3, after=1.8), *G("g05_booked"),
    Hv(44, hover=1.0), S(44, hover=0.3, after=2.4), *G("g05_pause"), SL(3.5),
    Hv(31, hover=0.9), S(31, hover=0.3, after=2.0), *G("g05_reason"),
    ANV("break caffe", delay=70, after=2.2), *G("g05_afterpause"),
    S(52, hover=0.4, after=1.6), dict(do="cursor", show=False), SL(4.5), *G("g05_bossbar"),
])

# ---------------------------------------------------------------- 05b info turni (7g / 30g / TOT)
CUR_("05b")
clip("05b_info_turni", prep("/adminmania staffprofile Tester"), [
    SL(1.5), *G("g05b_p1"), Hv(11, hover=1.0), Hv(15, hover=0.9), Hv(36, hover=0.9), S(6, hover=0.3, after=1.6), *G("g05b_p2"), S(6, hover=0.3, after=2.0), *G("g05b_p3"),
    Hv(11, hover=1.2), Hv(14, hover=1.0), Hv(20, hover=1.2), Hv(27, hover=1.6), Hv(33, hover=1.2), SL(0.8),
])

# ---------------------------------------------------------------- 06 tutorial staff (parte iniziale: Denny e Andrew, poi la staffboard e la bossbar)
CUR_("06")
clip("06_tutorial_staff", [dict(do="reset"), CON("execute as Tester at @s run tp @s 0.5 -60 8.5 180 12"), SL(11)] + CLR + [SL(1)], [
    CMD("/tutorial staff", 2.5), CMD("/tutorial staff", 0.5), SL(19), *G("g06_a"),
    dict(do="cmd", text="/staffboard", wait=0.5, open=True), SL(2.0), Hv(9, hover=1.2), SL(3.0), *G("g06_board"), Hv(1, hover=0.8), S(1, hover=0.3, after=2.0), *G("g06_confirm"),
    Hv(29, hover=0.8), S(29, hover=0.3, after=0.2), CMD("/tutorial staff stop", 0.5), dict(do="cursor", show=False), SL(10), *G("g06_c"),
], cursor0=False)

# ---------------------------------------------------------------- 07 altre funzioni staff
CUR_("07")
clip("07_altre_funzioni", [dict(do="reset", slots=[29, 1]), CMD("/tutorial staff stop", 0.5), SL(1.0)] + prep("/adminmania rules")[1:], [
    SL(2.2), *G("g07_rules"), Hv(10, hover=1.2), Hv(11, hover=0.9), S(1, hover=0.4, after=1.6),
    dict(do="cmd", text="/adminmania task", wait=0.5, open=True), SL(2.6), *G("g07_task"), Hv(10, hover=1.0), S(1, hover=0.4, after=1.4),
    dict(do="cmd", text="/adminmania items list", wait=0.5, open=True), SL(2.4), *G("g07_items"), Hv(20, hover=1.0), Hv(22, hover=0.9), S(1, hover=0.4, after=1.2),
    dict(do="cmd", text="/staffboard", wait=0.5, open=True), SL(1.8), S(6, hover=0.3, after=1.4), S(6, hover=0.3, after=1.6), S(23, hover=0.3, after=2.4), *G("g07_staffl"), Hv(10, hover=1.2), S(1, hover=0.4, after=1.2),
])

json.dump({"player": "Tester", "steps": steps}, open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "scenario-clips.json"), "w"), indent=1)
print("passi:", len(steps))
