#!/usr/bin/env python3
"""Scenari agente G (2.3.0): popup numero con stato visibile, VIP (tooltip con icone mouse, info con ora), rank speciali, toast, alert.
Uso: mkg.py  -> scenario-g1080.json (1920x1080, tutto) e scenario-g720.json (1280x720, toast e numero)."""
import json, os, re
HERE = os.path.dirname(os.path.abspath(__file__))
LAY = open(HERE + "/../src/main/java/it/blockmania/GnCmdLayout.java", encoding="utf8").read()
SL_ = {}
for m in re.finditer(r'r\("([a-z0-9_]+)", "([a-z0-9_]+)", \d+, \d+, \d+, \d+, ([0-9, ]+)\);', LAY):
    SL_[m.group(1) + "." + m.group(2)] = [int(x) for x in m.group(3).split(",")]
def slot(pop, id_):
    s = SL_[pop + "." + id_]
    return s[len(s) // 2]
base = json.load(open(HERE + "/scenario-audit.json"))
setup = [s for s in base["steps"] if s["name"] == "setup"][0]
def CON(t, wait=0.3): return dict(do="con", text=t, wait=wait)
def SL(s): return dict(do="sleep", s=s)
def SH(n): return dict(do="shot", name=n)
def S(n, **k): return dict(do="slot", n=n, hover=k.pop("hover", 0.5), after=k.pop("after", 1.6), **k)
def Hv(n, **k): return dict(do="hover", n=n, hover=k.pop("hover", 1.0), **k)
CLR = [CON('tellraw Tester {"text":" "}', 0.04) for _ in range(30)]
def prep(cmd, wait=3.0):
    return [dict(do="reset", slots=[1, 10]), dict(do="closeall"), CON("execute as Tester at @s run tp @s 0.5 -60 8.5 180 12"), SL(1.0)] + CLR + [dict(do="cmd", text=cmd, wait=0.5, open=False), SL(wait)]

def build(w, h, steps_fn, out):
    steps = [setup]; steps_fn(steps)
    json.dump({"player": "Tester", "width": w, "height": h, "steps": steps}, open(HERE + "/" + out, "w"), indent=1)
    print(out, len(steps), "passi")

NUM_FIRST = ("give", "remove", "set", "slots")
POPS = [("comandi", "completo"), ("cmd5", "cmd5"), ("liv", "liv"), ("colpo", "colpo"), ("ridotto", "ridotto"), ("cmdstam", "cmdstam"),
        ("cmdset", "cmdset"), ("cmdsolo", "cmdsolo"), ("passv", "passv")]
IDS = {"completo": ("give", "remove", "set", "full", "infinite", "reset"), "cmd5": ("give", "remove", "set", "full", "reset"),
       "liv": ("give", "remove", "set", "infinite", "reset"), "colpo": ("give", "remove", "set", "full", "reset", "slots"),
       "ridotto": ("give", "remove", "set", "reset"), "cmdstam": ("set", "full", "infinite", "reset"), "cmdset": ("set", "reset"),
       "cmdsolo": ("set",), "passv": ("unlock", "set", "reset")}

def numeri(steps):
    for test, pop in POPS:
        first = next(i for i in IDS[pop] if i in NUM_FIRST)
        acts = [SH("n_%s_base" % pop), S(slot(pop, first), after=2.0), Hv(0, hover=0.5), SH("n_%s_ext" % pop)]
        if pop == "cmd5":
            acts += [Hv(slot(pop + "_n", "num"), hover=1.2), SH("n_cmd5_tip_num"), Hv(slot(pop + "_n", "ok"), hover=1.2), SH("n_cmd5_tip_ok"),
                     Hv(slot(pop + "_n", "back"), hover=1.2), SH("n_cmd5_tip_back"), Hv(slot(pop + "_n", "m10"), hover=1.0), SH("n_cmd5_tip_m10"),
                     Hv(slot(pop + "_n", "give"), hover=1.2), SH("n_cmd5_tip_give")]
        steps.append(dict(name="n_" + pop, pre=prep("/bm guitest " + test), wait=1, post=[], actions=acts))

def vip(steps):
    P = lambda n, acts: steps.append(dict(name=n, pre=prep("/bm guitest " + n.split("@")[0]), wait=1, post=[], actions=acts))
    P("vipinfo", [SH("v_info"), Hv(slot("vipinfo", "ric"), hover=1.2), SH("v_info_ric"), Hv(slot("vipinfo", "togli"), hover=1.2), SH("v_info_togli"),
                  Hv(slot("vipinfo", "back"), hover=1.2), SH("v_info_back"), Hv(slot("vipinfo", "info"), hover=1.2), SH("v_info_i")])
    P("viprankmod", [SH("v_mod"), Hv(slot("viprank", "vip"), hover=1.3), SH("v_mod_vip_basso"), Hv(slot("viprank", "deluxe"), hover=1.3), SH("v_mod_deluxe_attuale"),
                     Hv(slot("viprank", "elite"), hover=1.3), SH("v_mod_elite_alto"), Hv(slot("viprank", "royal"), hover=1.3), SH("v_mod_royal_alto")])
    P("viprank", [SH("v_add"), Hv(slot("viprank", "mvp"), hover=1.3), SH("v_add_mvp")])
    P("vipdurataperm", [SH("v_dur_perm"), Hv(slot("vipdurata", "perm"), hover=1.3), SH("v_dur_perm_tip"), Hv(slot("vipdurata", "ok"), hover=1.2), SH("v_dur_ok_tip")])
    P("vipdurata", [SH("v_dur_giorni")])
    P("rankspec", [SH("r_spec"), Hv(slot("rankspec", "youtuber"), hover=1.3), SH("r_spec_yt"), Hv(slot("rankspec", "streamer"), hover=1.3), SH("r_spec_str"),
                   Hv(slot("rankspec", "info"), hover=1.2), SH("r_spec_i")])

def toast(steps, names, wait=2.0):
    for n in names:
        steps.append(dict(name="t_" + n, pre=prep("/bm guitest " + n, wait=wait), wait=1, post=[], actions=[SH("t_" + n)]))

def alert(steps):
    for n in ("alert-err", "alert-ok", "alert-warn", "alert-info"):
        steps.append(dict(name="a_" + n, pre=[dict(do="reset", slots=[1, 10]), dict(do="closeall"), CON("execute as Tester at @s run tp @s 0.5 -60 8.5 180 12"), SL(1.0)] + CLR
                          + [dict(do="cmd", text="/bm guitest " + n, wait=0.5, open=False), SL(0.6)], wait=0, post=[], actions=[SH("a_" + n)]))

def f1080(steps):
    numeri(steps); vip(steps)
    toast(steps, ["toast-alto-err", "toast-alto-lungo", "toast-alto-ok", "toast-alto-warn", "toast-alto-info"])
    alert(steps)
def f720(steps):
    toast(steps, ["toast-alto-err", "toast-basso-err", "toast-basso-lungo"])
    alert(steps)
    steps.append(dict(name="n_cmd5", pre=prep("/bm guitest cmd5"), wait=1, post=[], actions=[SH("n720_cmd5_base"), S(slot("cmd5", "give"), after=2.0), SH("n720_cmd5_ext")]))
    steps.append(dict(name="vipinfo", pre=prep("/bm guitest vipinfo"), wait=1, post=[], actions=[SH("v720_info"), Hv(slot("vipinfo", "togli"), hover=1.2), SH("v720_info_togli")]))
build(1920, 1080, f1080, "scenario-g1080.json")
build(1280, 720, f720, "scenario-g720.json")
