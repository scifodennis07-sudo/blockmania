#!/usr/bin/env python3
"""Genera ci/scenario-pc.json (gui-popup-comandi): popup BAN/MUTE/WARN, regole, comandi, numero, scrivi, quantita'. Uso: python3 ci/mkpc.py [gruppi...]
Gruppi: p1, p2, p3. Il client vero clicca gli slot (rawSlot) come in gioco: gli slot sono quelli di GnCmdLayout."""
import json, os, sys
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
G = {}
G["p1"] = [
    ("pc_ban", prep("/bm guitest ban"), [SH("pc1_ban"), Hv(20), SH("pc1_ban_tooltip"), S(20), SH("pc1_ban_aggiungi"), S(31), SH("pc1_ban_riduci"),
                                          S(43), S(52), SH("pc1_ban_riduci_giorni"), S(24), SH("pc1_ban_rimuovi")]),
    ("pc_mute", prep("/bm guitest mute"), [SH("pc1_mute"), S(31), SH("pc1_mute_riduci")]),
    ("pc_warn", prep("/bm guitest warn"), [SH("pc1_warn"), S(24), SH("pc1_warn_rimuovi"), S(30), SH("pc1_warn_tacca"), S(20), SH("pc1_warn_aggiungi")]),
    ("pc_regole", prep("/bm guitest regole"), [SH("pc1_regole"), Hv(22), SH("pc1_regole_tooltip"), S(51), SH("pc1_regole_p2")]),
]
G["p1r"] = [
    ("pc_real", prep("/adminmania userprofile Tester"), [SH("pc4_real_profilo"), S(20), SH("pc4_real_ban"), S(20), SH("pc4_real_regole_o_sub"), S(42), SH("pc4_real_dopo")]),
]
G["p2"] = [
    ("pc_comandi", prep("/bm guitest comandi"), [SH("pc2_comandi"), Hv(34), SH("pc2_comandi_tooltip"), S(19), SH("pc2_comandi_give"), S(34), SH("pc2_comandi_maxa"),
                                                  S(50), SH("pc2_conferma"), S(37), SH("pc2_comandi_ritorno"), S(30), S(50), SH("pc2_numero"), S(34), SH("pc2_numero_p10"),
                                                  S(31), SH("pc2_scrivi"), S(19), S(19), SH("pc2_scrivi_11"), S(50), SH("pc2_numero_dopo_scrivi"), S(41), SH("pc2_fatto")]),
    ("pc_ridotto", prep("/bm guitest ridotto"), [SH("pc2_ridotto"), S(32), SH("pc2_ridotto_azzera"), S(50), SH("pc2_ridotto_conferma")]),
]
G["p3"] = [
    ("pc_qtyvar", prep("/bm guitest qtyvar"), [SH("pc3_qtyvar"), S(23), SH("pc3_qtyvar_ra"), S(43), S(43), SH("pc3_qtyvar_p10"), S(31), SH("pc3_qtyvar_scrivi"), S(47), SH("pc3_qtyvar_ritorno"), S(51), SH("pc3_qtyvar_prendi")]),
    ("pc_qty", prep("/bm guitest qty"), [SH("pc3_qty"), S(34), SH("pc3_qty_p10"), S(51), SH("pc3_qty_prendi")]),
]
want = sys.argv[1:] or list(G)
steps = [setup]
for k in want:
    for name, pre, acts in G[k]:
        steps.append(dict(name=name, pre=pre, actions=acts, post=[], wait=2))
json.dump({"player": "Tester", "steps": steps}, open(HERE + "/scenario-pc.json", "w"), indent=1)
print("passi", len(steps))
